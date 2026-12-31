package com.incidentresponse.githubmcp.tools;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import tools.jackson.databind.json.JsonMapper;

/** Calls the GitHub tools over MCP, the way the incident API will, against FakeGitHub. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GitHubToolsIntegrationTest {

    static final FakeGitHub GITHUB = startFakeGitHub();

    @DynamicPropertySource
    static void github(DynamicPropertyRegistry registry) {
        registry.add("github.api-url", GITHUB::url);
        registry.add("github.token", () -> FakeGitHub.TOKEN);
        registry.add("github.allowed-repositories", () -> "acme/shop,acme/busy");
    }

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper jsonMapper;

    McpSyncClient client;

    private static FakeGitHub startFakeGitHub() {
        try {
            return new FakeGitHub();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @AfterAll
    static void stopFakeGitHub() {
        GITHUB.close();
    }

    @BeforeEach
    void connect() {
        GITHUB.reset();
        client = McpClient.sync(HttpClientStreamableHttpTransport.builder("http://localhost:" + port).endpoint("/mcp").build())
            .requestTimeout(Duration.ofSeconds(20))
            .build();
        client.initialize();
    }

    @AfterEach
    void disconnect() {
        client.closeGracefully();
    }

    @Test
    void listsTwoReadOnlyTools() {
        assertThat(client.listTools().tools()).extracting(tool -> tool.name())
            .containsExactlyInAnyOrder("get_recent_commits", "get_commit_details");
        assertThat(client.listTools().tools()).allSatisfy(tool -> {
            assertThat(tool.annotations().readOnlyHint()).isTrue();
            assertThat(tool.annotations().destructiveHint()).isFalse();
        });
    }

    // --- get_recent_commits ---

    /** A tagged commit starts its release; older commits belong to it until the next tag. */
    @Test
    void recentCommits_showWhichReleaseEachCommitShippedIn() {
        RecentCommitsResult result = call("get_recent_commits", Map.of("repository", "acme/shop"), RecentCommitsResult.class);

        assertThat(result.commits()).extracting(CommitSummary::sha)
            .containsExactly("aaaaaaa", "bbbbbbb", "ccccccc", "ddddddd"); // the 20-day-old commit is outside 14 days
        assertThat(result.commits()).extracting(CommitSummary::release)
            .containsExactly(null, "v2.1.0", "v2.1.0", "v2.0.0");
        assertThat(result.summary()).isEqualTo("4 commits in the last 14 days. Newest: aaaaaaa \"Update README\" "
            + "(not released yet, " + result.commits().get(0).time() + "). Releases: v2.1.0, v2.0.0.");
    }

    @Test
    void recentCommits_showOnlyTheFirstLineOfEachMessage() {
        RecentCommitsResult result = call("get_recent_commits", Map.of("repository", "acme/shop"), RecentCommitsResult.class);

        assertThat(result.commits().get(1).message()).isEqualTo("Add discounts");
        assertThat(result.commits().get(1).author()).isEqualTo("Dev");
    }

    @Test
    void recentCommits_respectDaysAndLimit() {
        RecentCommitsResult all = call("get_recent_commits", Map.of("repository", "acme/shop", "days", 30),
            RecentCommitsResult.class);
        assertThat(all.commits()).hasSize(5);
        assertThat(all.commits().get(4).release()).isEqualTo("v1.0.0");

        RecentCommitsResult two = call("get_recent_commits", Map.of("repository", "acme/shop", "days", 30, "limit", 2),
            RecentCommitsResult.class);
        assertThat(two.commits()).extracting(CommitSummary::sha).containsExactly("aaaaaaa", "bbbbbbb");
        assertThat(two.summary()).startsWith("Showing the newest 2 commits in the last 30 days.");
    }

    /** The repository name is matched without case, as GitHub does, and reported as configured. */
    @Test
    void recentCommits_acceptTheRepositoryInAnyCase() {
        RecentCommitsResult result = call("get_recent_commits", Map.of("repository", "ACME/Shop", "days", 1),
            RecentCommitsResult.class);

        assertThat(result.repository()).isEqualTo("acme/shop");
        assertThat(result.commits()).isEmpty();
        assertThat(result.summary()).isEqualTo("No commits in the last day.");
    }

    // --- get_commit_details ---

    @Test
    void commitDetails_cutLongDiffsAndExtraFiles() {
        CommitDetailsResult result = call("get_commit_details", Map.of("repository", "acme/shop", "sha", "BBBBBBB"),
            CommitDetailsResult.class);

        assertThat(result.sha()).isEqualTo(FakeGitHub.V2_1_0);
        assertThat(result.message()).isEqualTo("Add discounts\n\nKeyboards 10% off.");
        assertThat(result.filesChanged()).isEqualTo(12);
        assertThat(result.files()).hasSize(10);
        assertThat(result.filesOmitted()).isEqualTo(2);
        assertThat(result.summary()).isEqualTo("bbbbbbb by Dev at " + result.time()
            + ": \"Add discounts\". 12 files changed (+109 -1); showing the first 10.");

        FileChange longDiff = result.files().get(0);
        assertThat(longDiff.patch().lines()).hasSize(60);
        assertThat(longDiff.patchLinesOmitted()).isEqualTo(40);
    }

    @Test
    void commitDetails_keepBinaryFilesAndRenames() {
        CommitDetailsResult result = call("get_commit_details", Map.of("repository", "acme/shop", "sha", FakeGitHub.V2_1_0),
            CommitDetailsResult.class);

        FileChange binary = result.files().get(1);
        assertThat(binary.path()).isEqualTo("docs/logo.png");
        assertThat(binary.patch()).isNull();
        assertThat(binary.patchLinesOmitted()).isZero();

        FileChange renamed = result.files().get(2);
        assertThat(renamed.status()).isEqualTo("renamed");
        assertThat(renamed.previousPath()).isEqualTo("src/OldCheckout.java");
        assertThat(renamed.patch()).isEqualTo("@@ -1 +1 @@\n-old\n+new");
    }

    @Test
    void commitDetails_forAnUnknownSha_sayNoSuchCommit() {
        assertThat(callExpectingError("get_commit_details", Map.of("repository", "acme/shop", "sha", "1234567")))
            .isEqualTo("No commit '1234567' in acme/shop.");
    }

    // --- validation: refused before GitHub is called ---

    @Test
    void shaThatIsNotHex_isRefused_beforeCallingGitHub() {
        for (String sha : List.of("../../user", "abc", "HEAD~1", "1234567/../../x", "g".repeat(7), "a".repeat(41))) {
            assertThat(callExpectingError("get_commit_details", Map.of("repository", "acme/shop", "sha", sha)))
                .startsWith("'sha' must be 7 to 40 hexadecimal characters");
        }
        assertThat(GITHUB.requests()).isEmpty();
    }

    @Test
    void repositoryOutsideTheAllowList_isRefused_byBothTools() {
        assertThat(callExpectingError("get_recent_commits", Map.of("repository", "acme/secrets")))
            .isEqualTo("Unknown repository 'acme/secrets'. Available: acme/shop, acme/busy");
        assertThat(callExpectingError("get_commit_details", Map.of("repository", "acme/shop/../secrets", "sha", "aaaaaaa")))
            .startsWith("Unknown repository");
        assertThat(GITHUB.requests()).isEmpty();
    }

    @Test
    void outOfRangeDaysAndLimit_areRefused() {
        assertThat(callExpectingError("get_recent_commits", Map.of("repository", "acme/shop", "days", 91)))
            .isEqualTo("'days' must be between 1 and 90, got 91");
        assertThat(callExpectingError("get_recent_commits", Map.of("repository", "acme/shop", "limit", 0)))
            .isEqualTo("'limit' must be between 1 and 30, got 0");
    }

    @Test
    void missingRequiredArguments_areRefusedByTheSchema() {
        assertThat(callExpectingError("get_commit_details", Map.of("repository", "acme/shop")))
            .contains("required property 'sha' not found");
    }

    // --- GitHub's own errors ---

    @Test
    void rejectedToken_isExplained_withoutRevealingIt() {
        GITHUB.rejectToken();

        String error = callExpectingError("get_recent_commits", Map.of("repository", "acme/shop"));

        assertThat(error).isEqualTo("GitHub rejected the token: it may have expired or been revoked. Check GITHUB_TOKEN.");
        assertThat(error).doesNotContain(FakeGitHub.TOKEN);
    }

    @Test
    void rateLimit_saysWhenItResets() {
        assertThat(callExpectingError("get_recent_commits", Map.of("repository", "acme/busy")))
            .isEqualTo("GitHub rate limit reached; it resets at 2030-01-01T00:00:00Z.");
    }

    // --- helpers ---

    private <T> T call(String tool, Map<String, Object> arguments, Class<T> type) {
        CallToolResult result = client.callTool(new CallToolRequest(tool, new HashMap<>(arguments)));
        assertThat(result.isError()).as(text(result)).isFalse();
        return jsonMapper.readValue(text(result), type);
    }

    /**
     * The error the model sees. Spring AI writes the message, a line break, then the message of its
     * root cause, which for our exceptions is the same sentence again, so only the first line counts.
     */
    private String callExpectingError(String tool, Map<String, Object> arguments) {
        CallToolResult result = client.callTool(new CallToolRequest(tool, new HashMap<>(arguments)));
        assertThat(result.isError()).as(text(result)).isTrue();
        return text(result).lines().findFirst().orElse("");
    }

    private static String text(CallToolResult result) {
        return ((TextContent) result.content().get(0)).text();
    }
}
