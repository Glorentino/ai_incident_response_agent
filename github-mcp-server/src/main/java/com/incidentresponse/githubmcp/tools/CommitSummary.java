package com.incidentresponse.githubmcp.tools;

import java.time.Instant;

/** One commit in a list: enough to decide whether to look closer. release is null if it isn't in a release yet. */
public record CommitSummary(String sha, String release, Instant time, String author, String message) {
}
