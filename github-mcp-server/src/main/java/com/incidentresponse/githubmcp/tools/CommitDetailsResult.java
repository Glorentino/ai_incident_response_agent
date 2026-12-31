package com.incidentresponse.githubmcp.tools;

import java.time.Instant;
import java.util.List;

public record CommitDetailsResult(
    String repository,
    String sha,
    Instant time,
    String author,
    String message,
    int additions,
    int deletions,
    int filesChanged,
    List<FileChange> files,
    int filesOmitted,
    String summary) {
}
