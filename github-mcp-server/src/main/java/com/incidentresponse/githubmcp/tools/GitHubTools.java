package com.incidentresponse.githubmcp.tools;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import com.incidentresponse.githubmcp.github.GitHubApi;
import com.incidentresponse.githubmcp.github.GitHubClient;
import com.incidentresponse.githubmcp.github.GitHubException;
import com.incidentresponse.githubmcp.github.GitHubProperties;

/**
 * Read-only tools over a repository's history. Every GitHub request is built here from validated
 * inputs, so the model can only read the allowed repositories, and big commits are cut down
 * before they reach it.
 */
@Component
public class GitHubTools {

    static final int DEFAULT_DAYS = 14;
    static final int MAX_DAYS = 90;
    static final int DEFAULT_LIMIT = 10;
    static final int MAX_LIMIT = 30;
    static final int MAX_FILES = 10;
    static final int MAX_PATCH_LINES = 60;
    static final int MAX_MESSAGE_CHARS = 2_000;
    static final int SHORT_SHA = 7;

    /** Hex only: a commit SHA can't contain '/', '.' or anything else that would change the URL. */
    private static final Pattern SHA = Pattern.compile("[0-9a-f]{7,40}");

    private final GitHubClient github;
    private final GitHubProperties properties;

    public GitHubTools(GitHubClient github, GitHubProperties properties) {
        this.github = github;
        this.properties = properties;
    }

    @McpTool(
        name = "get_recent_commits",
        description = """
            Lists the latest commits on a repository's main branch, newest first, with the release \
            each one shipped in (for example v1.4.1). release is null for commits that are not in a \
            release yet. Use it to find what changed before an incident began, then \
            get_commit_details to read a commit's changes.""",
        annotations = @McpTool.McpAnnotations(
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = true))
    public RecentCommitsResult getRecentCommits(
        @McpToolParam(description = "Repository as owner/name") String repository,
        @McpToolParam(description = "How many days back to look: 1 to 90. Default 14", required = false) Integer days,
        @McpToolParam(description = "Most commits to return: 1 to 30. Default 10", required = false) Integer limit) {

        String repo = allowed(repository);
        int window = inRange("days", days, DEFAULT_DAYS, MAX_DAYS);
        int max = inRange("limit", limit, DEFAULT_LIMIT, MAX_LIMIT);
        String[] ownerAndName = repo.split("/");
        Instant since = Instant.now().minus(Duration.ofDays(window));

        // One more than asked for, to know whether there were more
        List<GitHubApi.Commit> commits = github.listCommits(ownerAndName[0], ownerAndName[1], since, max + 1);
        Map<String, String> releaseBySha = releases(commits, github.listTags(ownerAndName[0], ownerAndName[1]));

        List<CommitSummary> shown = commits.stream().limit(max)
            .map(c -> new CommitSummary(shortSha(c.sha()), releaseBySha.get(c.sha()), c.commit().author().date(),
                c.commit().author().name(), firstLine(c.commit().message())))
            .toList();
        return new RecentCommitsResult(repo, window, shown, summarizeCommits(shown, commits.size() > max, window));
    }

    @McpTool(
        name = "get_commit_details",
        description = """
            Shows one commit in full: its message, author, time and each changed file with its diff. \
            Long diffs are cut to their first 60 lines per file (patchLinesOmitted says how many were \
            left out), and at most 10 files are shown (filesOmitted says how many more there were).""",
        annotations = @McpTool.McpAnnotations(
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = true))
    public CommitDetailsResult getCommitDetails(
        @McpToolParam(description = "Repository as owner/name") String repository,
        @McpToolParam(description = "Commit SHA, full or its first 7 or more characters, as get_recent_commits shows it") String sha) {

        String repo = allowed(repository);
        String ref = sha == null ? "" : sha.strip().toLowerCase(Locale.ROOT);
        if (!SHA.matcher(ref).matches()) {
            throw new IllegalArgumentException("'sha' must be 7 to 40 hexadecimal characters, got '" + sha + "'");
        }
        String[] ownerAndName = repo.split("/");

        GitHubApi.Commit commit;
        try {
            commit = github.getCommit(ownerAndName[0], ownerAndName[1], ref);
        } catch (GitHubException ex) {
            if (ex.status() == 404 || ex.status() == 422) {
                throw new IllegalArgumentException("No commit '" + ref + "' in " + repo + ".");
            }
            throw ex;
        }

        List<GitHubApi.FileEntry> allFiles = commit.files() == null ? List.of() : commit.files();
        List<FileChange> files = allFiles.stream().limit(MAX_FILES).map(GitHubTools::toFileChange).toList();
        int additions = commit.stats() == null ? 0 : commit.stats().additions();
        int deletions = commit.stats() == null ? 0 : commit.stats().deletions();
        String message = commit.commit().message();
        if (message.length() > MAX_MESSAGE_CHARS) {
            message = message.substring(0, MAX_MESSAGE_CHARS) + "…";
        }

        String summary = shortSha(commit.sha()) + " by " + commit.commit().author().name() + " at "
            + commit.commit().author().date() + ": \"" + firstLine(message) + "\". " + allFiles.size()
            + (allFiles.size() == 1 ? " file" : " files") + " changed (+" + additions + " -" + deletions + ")"
            + (allFiles.size() > MAX_FILES ? "; showing the first " + MAX_FILES + "." : ".");
        return new CommitDetailsResult(repo, commit.sha(), commit.commit().author().date(),
            commit.commit().author().name(), message, additions, deletions, allFiles.size(), files,
            Math.max(0, allFiles.size() - MAX_FILES), summary);
    }

    // --- releases ---

    /**
     * Which release each commit shipped in: the nearest tag at or after it. Walking the history
     * newest first, a tagged commit starts its release, and every older commit belongs to it until
     * the next tag. Commits newer than the newest tag are in no release yet.
     */
    static Map<String, String> releases(List<GitHubApi.Commit> newestFirst, List<GitHubApi.Tag> tags) {
        Map<String, String> tagBySha = new HashMap<>();
        for (GitHubApi.Tag tag : tags) {
            tagBySha.putIfAbsent(tag.commit().sha(), tag.name());
        }
        Map<String, String> releaseBySha = new HashMap<>();
        String current = null;
        for (GitHubApi.Commit commit : newestFirst) {
            current = tagBySha.getOrDefault(commit.sha(), current);
            if (current != null) {
                releaseBySha.put(commit.sha(), current);
            }
        }
        return releaseBySha;
    }

    private static String summarizeCommits(List<CommitSummary> shown, boolean more, int days) {
        String period = days == 1 ? "day" : days + " days";
        if (shown.isEmpty()) {
            return "No commits in the last " + period + ".";
        }
        CommitSummary newest = shown.get(0);
        Set<String> releases = new LinkedHashSet<>();
        shown.forEach(c -> {
            if (c.release() != null) {
                releases.add(c.release());
            }
        });
        return (more ? "Showing the newest " + shown.size() + " commits" : shown.size() + (shown.size() == 1 ? " commit" : " commits"))
            + " in the last " + period + ". Newest: " + newest.sha() + " \"" + newest.message() + "\" ("
            + (newest.release() == null ? "not released yet" : newest.release()) + ", " + newest.time() + ")."
            + (releases.isEmpty() ? " None of them is in a release yet." : " Releases: " + String.join(", ", releases) + ".");
    }

    // --- files ---

    private static FileChange toFileChange(GitHubApi.FileEntry file) {
        String patch = file.patch();
        int omitted = 0;
        if (patch != null) {
            String[] lines = patch.split("\n", -1);
            if (lines.length > MAX_PATCH_LINES) {
                omitted = lines.length - MAX_PATCH_LINES;
                patch = String.join("\n", Arrays.copyOf(lines, MAX_PATCH_LINES));
            }
        }
        return new FileChange(file.filename(), file.status(), file.previousFilename(),
            file.additions(), file.deletions(), patch, omitted);
    }

    // --- validation ---

    /** The repository as configured, if the model asked for one on the allow-list (ignoring case, as GitHub does). */
    private String allowed(String repository) {
        for (String repo : properties.allowedRepositories()) {
            if (repo.equalsIgnoreCase(repository == null ? "" : repository.strip())) {
                return repo;
            }
        }
        throw new IllegalArgumentException("Unknown repository '" + repository + "'. Available: "
            + String.join(", ", properties.allowedRepositories()));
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

    private static String shortSha(String sha) {
        return sha.length() > SHORT_SHA ? sha.substring(0, SHORT_SHA) : sha;
    }

    private static String firstLine(String message) {
        return message.lines().findFirst().orElse("").strip();
    }
}
