package com.incidentresponse.githubmcp.github;

import java.net.URI;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Where GitHub's API is, the token to call it with, and which repositories ("owner/name") the tools may read. */
@ConfigurationProperties("github")
public record GitHubProperties(URI apiUrl, String token, List<String> allowedRepositories) {

    public boolean hasToken() {
        return token != null && !token.isBlank();
    }

    /** Never print the token, even by accident: records put every field in toString() by default. */
    @Override
    public String toString() {
        return "GitHubProperties[apiUrl=" + apiUrl + ", token=" + (hasToken() ? "(set)" : "(none)")
            + ", allowedRepositories=" + allowedRepositories + "]";
    }
}
