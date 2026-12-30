package com.incidentresponse.logsmcp.tools;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * One log line, trimmed to what helps an investigation.
 *
 * @param fields     any extra structured fields the line carried, such as a release version
 * @param stackTrace the exception and its top frames, if the line had one
 */
public record LogEntry(
    Instant time,
    String level,
    String logger,
    String message,
    Map<String, Object> fields,
    List<String> stackTrace) {
}
