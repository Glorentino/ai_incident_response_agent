package com.incidentresponse.githubmcp.tools;

import java.util.List;

public record RecentCommitsResult(String repository, int days, List<CommitSummary> commits, String summary) {
}
