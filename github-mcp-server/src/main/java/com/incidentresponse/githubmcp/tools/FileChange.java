package com.incidentresponse.githubmcp.tools;

/**
 * One changed file. patch is the diff, cut to its first lines (patchLinesOmitted says how many were
 * left out), or null when GitHub shows none, as for binary files.
 */
public record FileChange(
    String path,
    String status,
    String previousPath,
    int additions,
    int deletions,
    String patch,
    int patchLinesOmitted) {
}
