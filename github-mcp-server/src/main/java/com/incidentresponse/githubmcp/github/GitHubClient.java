package com.incidentresponse.githubmcp.github;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.json.JsonMapper;

/** Calls GitHub's REST API. Knows nothing about tools; it only fetches commits and tags. */
@Component
public class GitHubClient {

    private static final Logger log = LoggerFactory.getLogger(GitHubClient.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final RestClient restClient;

    public GitHubClient(RestClient.Builder builder, GitHubProperties properties, JsonMapper jsonMapper) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        requestFactory.setReadTimeout(TIMEOUT);

        builder
            .baseUrl(properties.apiUrl().toString())
            .requestFactory(requestFactory)
            .defaultHeader(HttpHeaders.ACCEPT, "application/vnd.github+json")
            .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
            .defaultHeader(HttpHeaders.USER_AGENT, "github-mcp-server") // GitHub rejects requests without one
            .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
                throw toException(response, jsonMapper);
            });
        if (properties.hasToken()) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.token());
        } else {
            log.warn("GITHUB_TOKEN is not set: calling GitHub without a token, limited to 60 requests an hour");
        }
        this.restClient = builder.build();
    }

    /** Commits on the default branch since the given time, newest first. */
    public List<GitHubApi.Commit> listCommits(String owner, String repo, Instant since, int perPage) {
        return call(() -> restClient.get()
            // Template variables, so the values are encoded as data and can't change the path
            .uri("/repos/{owner}/{repo}/commits?since={since}&per_page={perPage}", owner, repo, since.toString(), perPage)
            .retrieve()
            .body(new ParameterizedTypeReference<List<GitHubApi.Commit>>() {
            }));
    }

    /** One commit with its changed files. The sha may be shortened. */
    public GitHubApi.Commit getCommit(String owner, String repo, String sha) {
        return call(() -> restClient.get()
            .uri("/repos/{owner}/{repo}/commits/{sha}", owner, repo, sha)
            .retrieve()
            .body(GitHubApi.Commit.class));
    }

    /** The repository's tags, newest first as GitHub sorts them; 100 is plenty for release lookups. */
    public List<GitHubApi.Tag> listTags(String owner, String repo) {
        return call(() -> restClient.get()
            .uri("/repos/{owner}/{repo}/tags?per_page=100", owner, repo)
            .retrieve()
            .body(new ParameterizedTypeReference<List<GitHubApi.Tag>>() {
            }));
    }

    private static <T> T call(java.util.function.Supplier<T> request) {
        try {
            T body = request.get();
            if (body == null) {
                throw new GitHubException(0, "GitHub returned an empty answer");
            }
            return body;
        } catch (ResourceAccessException ex) {
            throw new GitHubException(0, "GitHub is unreachable: " + ex.getMessage());
        }
    }

    /** Turns GitHub's error into words the model can act on. Built from the response only, never the request. */
    private static GitHubException toException(ClientHttpResponse response, JsonMapper jsonMapper) throws IOException {
        int status = response.getStatusCode().value();
        String body = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
        String message;
        try {
            message = jsonMapper.readValue(body, GitHubApi.Error.class).message();
        } catch (RuntimeException notJson) {
            message = null;
        }
        if (message == null || message.isBlank()) {
            message = body.isBlank() ? "no details" : abbreviate(body.strip(), 200);
        }

        if ((status == 403 || status == 429) && "0".equals(response.getHeaders().getFirst("x-ratelimit-remaining"))) {
            String reset = response.getHeaders().getFirst("x-ratelimit-reset");
            String when = reset == null ? "later" : "at " + Instant.ofEpochSecond(Long.parseLong(reset)).truncatedTo(ChronoUnit.SECONDS);
            return new GitHubException(status, "GitHub rate limit reached; it resets " + when + ".");
        }
        if (status == 401) {
            return new GitHubException(status,
                "GitHub rejected the token: it may have expired or been revoked. Check GITHUB_TOKEN.");
        }
        return new GitHubException(status, "GitHub returned " + status + ": " + message);
    }

    private static String abbreviate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }
}
