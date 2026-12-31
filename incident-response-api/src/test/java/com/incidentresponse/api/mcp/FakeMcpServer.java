package com.incidentresponse.api.mcp;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Just enough of an MCP server, over Streamable HTTP at /mcp, for the API's real MCP client to
 * connect, list and call tools: initialize (which starts a session), the initialized notification,
 * tools/list and tools/call. A call answers with the tool's name and the arguments it got, so a test
 * can see exactly what arrived; "service": "nope" gets an error, written twice over the way Spring
 * AI's MCP server writes it, and "sleepSeconds": n makes the call that slow.
 */
class FakeMcpServer implements AutoCloseable {

    private final HttpServer server;
    private final List<String> tools;
    private final JsonMapper json = JsonMapper.builder().build();

    private FakeMcpServer(int port, List<String> tools) throws IOException {
        this.tools = tools;
        this.server = HttpServer.create(new InetSocketAddress("localhost", port), 0);
        server.createContext("/mcp", this::handle);
        // One thread per request: by default the JDK server answers one at a time, so a slow call would hold up the rest
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
    }

    static FakeMcpServer start(String... tools) {
        return startOn(0, tools);
    }

    /** On a given port, to play a server that was down and comes back where the API expects it. */
    static FakeMcpServer startOn(int port, String... tools) {
        try {
            return new FakeMcpServer(port, List.of(tools));
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** A port with nothing listening on it, for a server that is down. */
    static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private Map<String, Object> call(JsonNode params) {
        String tool = params.path("name").asString();
        Object arguments = json.treeToValue(params.path("arguments"), Object.class);
        if ("nope".equals(params.path("arguments").path("service").asString())) {
            String error = "Unknown service 'nope'. Available: shop";
            return Map.of("content", List.of(Map.of("type", "text", "text", error + "\n" + error)), "isError", true);
        }
        int sleepSeconds = params.path("arguments").path("sleepSeconds").asInt(0);
        if (sleepSeconds > 0) {
            try {
                Thread.sleep(sleepSeconds * 1000L);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
        String text = json.writeValueAsString(Map.of("tool", tool, "arguments", arguments));
        return Map.of("content", List.of(Map.of("type", "text", "text", text)), "isError", false);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!"POST".equals(exchange.getRequestMethod())) {
                // GET would open a stream for messages from the server, DELETE ends the session: neither is needed
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            JsonNode request = json.readTree(exchange.getRequestBody());
            String method = request.path("method").asString();
            if (!request.has("id")) {
                exchange.sendResponseHeaders(202, -1); // a notification, such as notifications/initialized
                return;
            }
            Object result = switch (method) {
                case "initialize" -> {
                    exchange.getResponseHeaders().add("Mcp-Session-Id", UUID.randomUUID().toString());
                    yield Map.of(
                        "protocolVersion", request.path("params").path("protocolVersion").asString(),
                        "capabilities", Map.of("tools", Map.of()),
                        "serverInfo", Map.of("name", "fake-mcp-server", "version", "1.0.0"));
                }
                case "tools/list" -> Map.of("tools", tools.stream()
                    .map(name -> Map.of("name", name, "description", "A fake tool",
                        "inputSchema", Map.of("type", "object")))
                    .toList());
                case "tools/call" -> call(request.path("params"));
                default -> null;
            };
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("jsonrpc", "2.0");
            response.put("id", json.treeToValue(request.get("id"), Object.class));
            if (result == null) {
                response.put("error", Map.of("code", -32601, "message", "Method not found: " + method));
            } else {
                response.put("result", result);
            }
            byte[] body = json.writeValueAsBytes(response);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }
}
