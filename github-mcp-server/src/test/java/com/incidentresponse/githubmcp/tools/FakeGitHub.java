package com.incidentresponse.githubmcp.tools;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/**
 * Answers the three GitHub API calls the tools make, for a repository acme/shop whose history the
 * tests know, so the tests never call the real GitHub or need a real token. acme/busy always
 * answers as if the rate limit were used up.
 */
class FakeGitHub implements AutoCloseable {

    static final String TOKEN = "test-token-123";

    static final String UNRELEASED = sha('a');
    static final String V2_1_0 = sha('b');
    static final String FIX_TYPO = sha('c');
    static final String V2_0_0 = sha('d');
    static final String V1_0_0 = sha('e');

    private static final Pattern COMMITS = Pattern.compile("/repos/acme/shop/commits");
    private static final Pattern COMMIT = Pattern.compile("/repos/acme/shop/commits/([^/]+)");
    private static final Pattern TAGS = Pattern.compile("/repos/acme/shop/tags");

    private final HttpServer server;
    private final JsonMapper json = JsonMapper.builder().build();
    private final List<Map<String, Object>> commits = new ArrayList<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private volatile String acceptedToken = TOKEN;

    FakeGitHub() throws IOException {
        Instant now = Instant.now();
        // Newest first, the way GitHub lists them
        commits.add(commit(UNRELEASED, "Update README", now.minus(Duration.ofDays(1)), List.of()));
        commits.add(commit(V2_1_0, "Add discounts\n\nKeyboards 10% off.", now.minus(Duration.ofDays(2)), bigCommitFiles()));
        commits.add(commit(FIX_TYPO, "Fix typo", now.minus(Duration.ofDays(5)), List.of()));
        commits.add(commit(V2_0_0, "Rewrite checkout", now.minus(Duration.ofDays(6)), List.of()));
        commits.add(commit(V1_0_0, "Initial commit", now.minus(Duration.ofDays(20)), List.of()));

        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** Every path asked for, so a test can prove a refused input never reached GitHub. */
    List<String> requests() {
        return requests;
    }

    /** From now on, reject the token the server sends, as GitHub does once a token expires. */
    void rejectToken() {
        acceptedToken = "some-other-token";
    }

    void reset() {
        acceptedToken = TOKEN;
        requests.clear();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        requests.add(path);
        Map<String, String> query = query(exchange.getRequestURI().getRawQuery());

        if (path.startsWith("/repos/acme/busy/")) {
            exchange.getResponseHeaders().add("x-ratelimit-remaining", "0");
            exchange.getResponseHeaders().add("x-ratelimit-reset", "1893456000"); // 2030-01-01T00:00:00Z
            send(exchange, 403, Map.of("message", "API rate limit exceeded"));
            return;
        }
        if (!("Bearer " + acceptedToken).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            send(exchange, 401, Map.of("message", "Bad credentials"));
            return;
        }

        Matcher one = COMMIT.matcher(path);
        if (COMMITS.matcher(path).matches()) {
            Instant since = Instant.parse(query.get("since"));
            int perPage = Integer.parseInt(query.get("per_page"));
            send(exchange, 200, commits.stream()
                .filter(c -> !Instant.parse(date(c)).isBefore(since))
                .limit(perPage)
                .map(c -> withoutFiles(c))
                .toList());
        } else if (one.matches()) {
            String ref = one.group(1);
            commits.stream().filter(c -> ((String) c.get("sha")).startsWith(ref)).findFirst().ifPresentOrElse(
                c -> send(exchange, 200, c),
                () -> send(exchange, 422, Map.of("message", "No commit found for SHA: " + ref)));
        } else if (TAGS.matcher(path).matches()) {
            send(exchange, 200, List.of(tag("v2.1.0", V2_1_0), tag("v2.0.0", V2_0_0), tag("v1.0.0", V1_0_0)));
        } else {
            send(exchange, 404, Map.of("message", "Not Found"));
        }
    }

    /** 12 files: a 100-line diff, a binary file with no diff, a rename and 9 small changes. */
    private static List<Map<String, Object>> bigCommitFiles() {
        List<Map<String, Object>> files = new ArrayList<>();
        StringBuilder longPatch = new StringBuilder("@@ -0,0 +1,99 @@");
        for (int line = 1; line <= 99; line++) {
            longPatch.append("\n+line ").append(line);
        }
        files.add(file("src/Discounts.java", "added", 99, 0, longPatch.toString(), null));
        files.add(file("docs/logo.png", "added", 0, 0, null, null));
        files.add(file("src/Checkout.java", "renamed", 1, 1, "@@ -1 +1 @@\n-old\n+new", "src/OldCheckout.java"));
        for (int i = 1; i <= 9; i++) {
            files.add(file("src/Small" + i + ".java", "modified", 1, 0, "@@ -1 +1,2 @@\n+x", null));
        }
        return files;
    }

    private static Map<String, Object> commit(String sha, String message, Instant date, List<Map<String, Object>> files) {
        Map<String, Object> commit = new LinkedHashMap<>();
        commit.put("sha", sha);
        commit.put("commit", Map.of("message", message, "author", Map.of("name", "Dev", "date", date.toString())));
        commit.put("files", files);
        int additions = files.stream().mapToInt(f -> (int) f.get("additions")).sum();
        int deletions = files.stream().mapToInt(f -> (int) f.get("deletions")).sum();
        commit.put("stats", Map.of("additions", additions, "deletions", deletions, "total", additions + deletions));
        return commit;
    }

    private static Map<String, Object> file(String name, String status, int additions, int deletions, String patch,
        String previous) {
        Map<String, Object> file = new HashMap<>();
        file.put("filename", name);
        file.put("status", status);
        file.put("additions", additions);
        file.put("deletions", deletions);
        if (patch != null) {
            file.put("patch", patch);
        }
        if (previous != null) {
            file.put("previous_filename", previous);
        }
        return file;
    }

    private static Map<String, Object> tag(String name, String sha) {
        return Map.of("name", name, "commit", Map.of("sha", sha));
    }

    /** GitHub's list endpoint doesn't include files or stats. */
    private static Map<String, Object> withoutFiles(Map<String, Object> commit) {
        Map<String, Object> copy = new LinkedHashMap<>(commit);
        copy.remove("files");
        copy.remove("stats");
        return copy;
    }

    @SuppressWarnings("unchecked")
    private static String date(Map<String, Object> commit) {
        return (String) ((Map<String, Object>) ((Map<String, Object>) commit.get("commit")).get("author")).get("date");
    }

    private static String sha(char c) {
        return String.valueOf(c).repeat(40);
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> params = new HashMap<>();
        if (raw != null) {
            for (String pair : raw.split("&")) {
                String[] kv = pair.split("=", 2);
                params.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                    kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
            }
        }
        return params;
    }

    private void send(HttpExchange exchange, int status, Object body) {
        try (exchange) {
            byte[] bytes = json.writeValueAsBytes(body);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
