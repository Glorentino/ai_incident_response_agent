package com.incidentresponse.logsmcp.tools;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import com.incidentresponse.logsmcp.loki.LokiClient;
import com.incidentresponse.logsmcp.loki.LokiProperties;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class LogSearchTools {

    static final int DEFAULT_MINUTES = 15;
    static final int MAX_MINUTES = 60;
    static final int DEFAULT_LIMIT = 20;
    static final int MAX_LIMIT = 50;
    static final int MAX_CONTAINS_LENGTH = 200;
    static final int STACK_TRACE_LINES = 6;

    /** Fields every line has, or that only matter to machines: left out of "fields". */
    private static final Set<String> STANDARD_FIELDS = Set.of(
        "@timestamp", "@version", "message", "logger_name", "thread_name",
        "level", "level_value", "stack_trace", "service", "tags");

    private final LokiClient loki;
    private final LokiProperties properties;
    private final JsonMapper jsonMapper;

    public LogSearchTools(LokiClient loki, LokiProperties properties, JsonMapper jsonMapper) {
        this.loki = loki;
        this.properties = properties;
        this.jsonMapper = jsonMapper;
    }

    @McpTool(
        name = "search_application_logs",
        description = """
            Searches a service's application logs. Returns the newest matching lines (newest first), \
            each with time, level, logger, message, any extra fields (such as a release version) and \
            the top of its stack trace, plus the total number of matches in the time window. \
            Use level=ERROR or WARN to find problems, and 'contains' to follow one message.""",
        annotations = @McpTool.McpAnnotations(
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public LogSearchResult searchApplicationLogs(
        @McpToolParam(description = "Service whose logs to search, for example 'shop'") String service,
        @McpToolParam(description = "Only lines at this level", required = false) LogLevel level,
        @McpToolParam(description = "Only lines containing this exact text (case-sensitive)", required = false) String contains,
        @McpToolParam(description = "How far back to search, in minutes: 1 to 60. Default 15", required = false) Integer minutes,
        @McpToolParam(description = "Most lines to return: 1 to 50. Default 20", required = false) Integer limit) {

        int window = inRange("minutes", minutes, DEFAULT_MINUTES, MAX_MINUTES);
        int maxLines = inRange("limit", limit, DEFAULT_LIMIT, MAX_LIMIT);
        if (!properties.allowedServices().contains(service)) {
            throw new IllegalArgumentException(
                "Unknown service '" + service + "'. Available: " + String.join(", ", properties.allowedServices()));
        }

        String selector = buildSelector(service, level, contains);
        Instant end = Instant.now();
        Instant start = end.minus(window, ChronoUnit.MINUTES);

        List<LogEntry> entries = loki.queryLines(selector, start, end, maxLines).stream()
            .map(line -> toEntry(line.time(), line.line()))
            .toList();
        long total = loki.queryCount("sum(count_over_time(" + selector + " [" + window + "m]))");

        return new LogSearchResult(service, window, selector, total, entries, summarize(total, entries.size(), window));
    }

    /** Builds the LogQL. Text filters run before JSON parsing, because they are much cheaper. */
    static String buildSelector(String service, LogLevel level, String contains) {
        StringBuilder logql = new StringBuilder("{service=\"").append(service).append("\"}");
        if (contains != null && !contains.isBlank()) {
            logql.append(" |= ").append(quote(contains));
        }
        logql.append(" | json");
        if (level != null) {
            logql.append(" | level=\"").append(level.name()).append('"');
        }
        return logql.toString();
    }

    /**
     * Turns user text into a LogQL string literal that matches it inside a stored JSON log line.
     *
     * Escaped twice, in this order:
     * 1. As JSON: the shop's lines are JSON, so a quote in a message is stored as \" and a
     *    backslash as \\. Without this, searching for said "hello" would never match.
     * 2. As LogQL: so the text can only ever be searched for. It can't end the string early
     *    and add query syntax of its own.
     */
    static String quote(String text) {
        if (text.length() > MAX_CONTAINS_LENGTH) {
            throw new IllegalArgumentException("'contains' is limited to " + MAX_CONTAINS_LENGTH + " characters");
        }
        if (text.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("'contains' can't include line breaks or other control characters");
        }
        String asStoredInJson = escape(text);
        return '"' + escape(asStoredInJson) + '"';
    }

    /** Puts a backslash before every backslash and quote. JSON and LogQL strings both use this rule. */
    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static int inRange(String name, Integer value, int defaultValue, int max) {
        if (value == null) {
            return defaultValue;
        }
        if (value < 1 || value > max) {
            throw new IllegalArgumentException("'" + name + "' must be between 1 and " + max + ", got " + value);
        }
        return value;
    }

    /** One raw JSON log line → a trimmed LogEntry. Lines that aren't JSON are kept as plain text. */
    private LogEntry toEntry(Instant time, String line) {
        Map<String, Object> json;
        try {
            json = jsonMapper.readValue(line, Map.class);
        } catch (JacksonException notJson) {
            return new LogEntry(time, null, null, line, Map.of(), List.of());
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        json.forEach((key, value) -> {
            if (!STANDARD_FIELDS.contains(key)) {
                extra.put(key, value);
            }
        });
        Object stack = json.get("stack_trace");
        List<String> stackTrace = stack == null ? List.of()
            : Arrays.stream(stack.toString().split("\\R")).limit(STACK_TRACE_LINES).map(String::strip).toList();
        return new LogEntry(time, (String) json.get("level"), (String) json.get("logger_name"),
            (String) json.get("message"), extra, stackTrace);
    }

    private static String summarize(long total, int returned, int window) {
        if (total == 0) {
            return "No matching log lines in the last " + window + " minutes.";
        }
        if (total > returned) {
            return total + " matching lines in the last " + window + " minutes; showing the newest " + returned + ".";
        }
        return total + " matching lines in the last " + window + " minutes.";
    }
}
