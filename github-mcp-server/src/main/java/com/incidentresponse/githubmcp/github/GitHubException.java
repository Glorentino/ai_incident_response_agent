package com.incidentresponse.githubmcp.github;

/** A GitHub call that failed. The message is shown to the model, so it must never contain the token. */
public class GitHubException extends RuntimeException {

    private final int status;

    public GitHubException(int status, String message) {
        super(message);
        this.status = status;
    }

    /** GitHub's HTTP status, or 0 if GitHub couldn't be reached. */
    public int status() {
        return status;
    }
}
