package com.incidentresponse.metricsmcp.tools;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpServer;

/**
 * A stand-in for the shop's /actuator/prometheus page, for Prometheus to scrape during tests.
 *
 * Counters grow with time at fixed rates, so any window gives known proportions:
 * per second, 3 successful orders, 1 failed order (503) and 4 successful inventory lookups,
 * so 1 in 8 requests fails (12.5%). The pool is full and 2 requests a second time out waiting.
 * "/quiet" is a second service that has handled requests in the past but gets none now.
 */
class FakeShopMetrics implements AutoCloseable {

    private final HttpServer server;
    private final long startNanos = System.nanoTime();

    FakeShopMetrics() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/metrics", exchange -> respond(exchange, busyShop(elapsedSeconds())));
        server.createContext("/quiet", exchange -> respond(exchange, quietShop()));
        server.start();
    }

    int port() {
        return server.getAddress().getPort();
    }

    private double elapsedSeconds() {
        return (System.nanoTime() - startNanos) / 1e9;
    }

    private static String busyShop(double t) {
        return requests("POST", "/api/orders", "201", "none", 3 * t, 0.020)
            + requests("POST", "/api/orders", "503", "none", 1 * t, 3.000)
            + requests("GET", "/api/inventory/{sku}", "200", "none", 4 * t, 0.005)
            + requests("GET", "/actuator/health", "200", "none", 50 * t, 0.001)
            + pool(10, 10, 0, 6, 2 * t, 2 * t, 2.0 * 2 * t);
    }

    private static String quietShop() {
        return requests("GET", "/api/inventory/{sku}", "200", "none", 100, 0.005)
            + pool(10, 0, 10, 0, 0, 100, 0.1);
    }

    /** One endpoint's timer, as Spring publishes it: a request count, their total seconds, and the slowest. */
    private static String requests(String method, String uri, String status, String exception, double count, double seconds) {
        String labels = "{method=\"%s\",uri=\"%s\",status=\"%s\",exception=\"%s\"}".formatted(method, uri, status, exception);
        return "http_server_requests_seconds_count" + labels + " " + count + "\n"
            + "http_server_requests_seconds_sum" + labels + " " + (count * seconds) + "\n"
            + "http_server_requests_seconds_max" + labels + " " + (count > 0 ? seconds : 0) + "\n";
    }

    private static String pool(int max, int active, int idle, int pending, double timeouts, double acquired, double waitSeconds) {
        String pool = "{pool=\"HikariPool-1\"}";
        return "hikaricp_connections_max" + pool + " " + max + "\n"
            + "hikaricp_connections_active" + pool + " " + active + "\n"
            + "hikaricp_connections_idle" + pool + " " + idle + "\n"
            + "hikaricp_connections_pending" + pool + " " + pending + "\n"
            + "hikaricp_connections_timeout_total" + pool + " " + timeouts + "\n"
            + "hikaricp_connections_acquire_seconds_count" + pool + " " + acquired + "\n"
            + "hikaricp_connections_acquire_seconds_sum" + pool + " " + waitSeconds + "\n";
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "text/plain; version=0.0.4");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
