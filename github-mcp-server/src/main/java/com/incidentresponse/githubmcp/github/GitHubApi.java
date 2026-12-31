package com.incidentresponse.githubmcp.github;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

/** The parts of GitHub's REST API responses that the tools use. Every other field is ignored. */
public final class GitHubApi {

    private GitHubApi() {
    }

    /** GET /repos/{owner}/{repo}/commits (no files) and /commits/{sha} (with files and stats). */
    public record Commit(String sha, CommitInfo commit, List<FileEntry> files, Stats stats) {
    }

    public record CommitInfo(String message, Person author) {
    }

    /** The git author: who wrote the change, and when. */
    public record Person(String name, Instant date) {
    }

    public record FileEntry(
        String filename,
        String status,
        int additions,
        int deletions,
        String patch,
        @JsonProperty("previous_filename") String previousFilename) {
    }

    public record Stats(int additions, int deletions) {
    }

    /** GET /repos/{owner}/{repo}/tags */
    public record Tag(String name, TagCommit commit) {
    }

    public record TagCommit(String sha) {
    }

    /** GitHub explains every error in a "message" field. */
    public record Error(String message) {
    }
}
