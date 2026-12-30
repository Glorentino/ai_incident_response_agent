package com.incidentresponse.logsmcp.tools;

import java.util.List;

/**
 * @param logql        the exact query that ran, so a reader can repeat it
 * @param totalMatches every matching line in the window, even beyond those returned. 0 means none
 * @param entries      the newest matching lines, newest first
 * @param summary      one sentence a model can read without parsing the rest
 */
public record LogSearchResult(
    String service,
    int minutes,
    String logql,
    long totalMatches,
    List<LogEntry> entries,
    String summary) {
}
