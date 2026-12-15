package iniko.apps.sonarhandler;

import com.fasterxml.jackson.databind.JsonNode;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;

import java.net.InetSocketAddress;
import java.net.URLDecoder;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class SonarClientTest {

    private static final String TOKEN =
            "synthetic-test-token";

    private static final String PROJECT =
            "example-project";

    private static final String BRANCH =
            "development";

    private HttpServer server;

    private SonarClient client;

    private String baseUrl;

    private List<CapturedRequest> requests;

    private volatile Function<CapturedRequest, TestResponse>
            responseHandler;

    @BeforeEach
    void setUp() throws IOException {

        requests = new CopyOnWriteArrayList<>();

        responseHandler = request ->
                new TestResponse(
                        404,
                        "{}"
                );

        server = HttpServer.create(
                new InetSocketAddress(
                        "127.0.0.1",
                        0
                ),
                0
        );

        server.createContext(
                "/",
                this::handleRequest
        );

        server.start();

        baseUrl =
                "http://127.0.0.1:"
                        + server.getAddress().getPort();

        client = new SonarClient(
                baseUrl,
                TOKEN
        );
    }

    @AfterEach
    void tearDown() {

        if (server != null) {

            server.stop(0);
        }
    }

    // =====================================================
    // CONSTRUCTOR VALIDATION
    // =====================================================

    @Test
    @DisplayName("Reject null server URL")
    void shouldRejectNullUrl() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new SonarClient(null, TOKEN)
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    @DisplayName("Reject blank server URL")
    void shouldRejectBlankUrl(String url) {

        assertThrows(
                IllegalArgumentException.class,
                () -> new SonarClient(url, TOKEN)
        );
    }

    @Test
    @DisplayName("Reject null token")
    void shouldRejectNullToken() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new SonarClient(baseUrl, null)
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    @DisplayName("Reject blank token")
    void shouldRejectBlankToken(String token) {

        assertThrows(
                IllegalArgumentException.class,
                () -> new SonarClient(baseUrl, token)
        );
    }

    @Test
    @DisplayName("Normalize trailing server URL slashes")
    void shouldNormalizeServerUrl() throws Exception {

        respondWith(
                200,
                """
                {"valid": true}
                """
        );

        SonarClient normalizedClient =
                new SonarClient(
                        "  " + baseUrl + "///  ",
                        TOKEN
                );

        assertTrue(
                normalizedClient.validateAuthentication()
        );

        assertEquals(
                "/api/authentication/validate",
                requests.getFirst().path()
        );
    }

    // =====================================================
    // HTTP REQUEST HEADERS
    // =====================================================

    @Test
    @DisplayName("Send correct HTTP method and headers")
    void shouldSendCorrectHeaders() throws Exception {

        respondWith(
                200,
                """
                {"valid": true}
                """
        );

        client.validateAuthentication();

        CapturedRequest request =
                requests.getFirst();

        assertAll(

                () -> assertEquals(
                        "GET",
                        request.method()
                ),

                () -> assertEquals(
                        "Bearer " + TOKEN,
                        request.authorization()
                ),

                () -> assertEquals(
                        "application/json",
                        request.accept()
                )
        );
    }

    // =====================================================
    // AUTHENTICATION
    // =====================================================

    @Test
    @DisplayName("Accept successful authentication")
    void shouldAuthenticateSuccessfully() throws Exception {

        respondWith(
                200,
                """
                {"valid": true}
                """
        );

        assertTrue(
                client.validateAuthentication()
        );

        assertEquals(1, requests.size());
    }

    @Test
    @DisplayName("Reject invalid authentication")
    void shouldRejectInvalidAuthentication() throws Exception {

        respondWith(
                200,
                """
                {"valid": false}
                """
        );

        assertFalse(
                client.validateAuthentication()
        );
    }

    @Test
    @DisplayName("HTTP 401 returns false during authentication")
    void shouldHandleUnauthorizedAuthentication()
            throws Exception {

        respondWith(
                401,
                """
                {"errors": [{"msg": "Unauthorized"}]}
                """
        );

        assertFalse(
                client.validateAuthentication()
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"valid\": null}",
            "{\"valid\": \"true\"}",
            "{\"valid\": 1}"
    })
    @DisplayName("Reject invalid authentication response")
    void shouldRejectInvalidAuthenticationResponse(
            String response
    ) {

        respondWith(200, response);

        assertIOException(

                "Invalid authentication response from SonarQube.",

                client::validateAuthentication
        );
    }

    // =====================================================
    // HTTP ERROR HANDLING
    // =====================================================

    @ParameterizedTest
    @ValueSource(ints = {
            400,
            403,
            404,
            405,
            408,
            429,
            500,
            502,
            503,
            504
    })
    @DisplayName("Handle unsuccessful HTTP responses")
    void shouldHandleHttpErrors(int status) {

        respondWith(
                status,
                """
                {"errors": [{"msg": "Synthetic error"}]}
                """
        );

        assertIOException(

                "SonarQube API error: HTTP " + status,

                client::validateAuthentication
        );

        assertEquals(1, requests.size());
    }

    @Test
    @DisplayName("HTTP 401 outside authentication throws IOException")
    void shouldRejectUnauthorizedApiRequest() {

        respondWith(401, "{}");

        assertIOException(

                "SonarQube API error: HTTP 401",

                () -> client.getBranches(PROJECT)
        );
    }

    @Test
    @DisplayName("Do not follow HTTP redirects")
    void shouldNotFollowRedirects() {

        responseHandler = request -> {

            if (request.path().equals(
                    "/api/authentication/validate"
            )) {

                return new TestResponse(
                        302,
                        "{}",
                        Map.of(
                                "Location",
                                baseUrl + "/redirect-target"
                        )
                );
            }

            return new TestResponse(
                    200,
                    """
                    {"valid": true}
                    """
            );
        };

        assertIOException(

                "Unexpected redirect.",

                client::validateAuthentication
        );

        assertEquals(
                1,
                requests.size()
        );
    }

    @Test
    @DisplayName("HTTP errors must not expose token or query parameters")
    void shouldSanitizeHttpErrors() {

        respondWith(
                403,
                """
                {"errors": [{"msg": "synthetic-test-token"}]}
                """
        );

        IOException exception = assertThrows(

                IOException.class,

                () -> client.getBranches(
                        "confidential-test-project"
                )
        );

        String message =
                exception.getMessage();

        assertAll(

                () -> assertTrue(
                        message.contains(
                                "[/api/project_branches/list]"
                        )
                ),

                () -> assertFalse(
                        message.contains(TOKEN)
                ),

                () -> assertFalse(
                        message.contains(
                                "confidential-test-project"
                        )
                ),

                () -> assertFalse(
                        message.contains("?project=")
                )
        );
    }

    // =====================================================
    // JSON RESPONSE VALIDATION
    // =====================================================

    @Test
    @DisplayName("Reject malformed JSON")
    void shouldRejectMalformedJson() {

        respondWith(
                200,
                "{invalid-json"
        );

        assertIOException(

                "Invalid JSON response from SonarQube.",

                client::validateAuthentication
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[]",
            "null",
            "true",
            "123",
            "\"text\""
    })
    @DisplayName("Reject non-object JSON responses")
    void shouldRejectUnexpectedJsonStructure(
            String response
    ) {

        respondWith(200, response);

        assertIOException(

                "Unexpected JSON response structure.",

                client::validateAuthentication
        );
    }

    // =====================================================
    // ISSUE REQUEST VALIDATION
    // =====================================================

    @Test
    @DisplayName("Reject null project")
    void shouldRejectNullProject() {

        assertThrows(

                IllegalArgumentException.class,

                () -> client.getAllIssues(
                        null,
                        BRANCH,
                        100
                )
        );

        assertTrue(requests.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    @DisplayName("Reject blank project")
    void shouldRejectBlankProject(String project) {

        assertThrows(

                IllegalArgumentException.class,

                () -> client.getAllIssues(
                        project,
                        BRANCH,
                        100
                )
        );

        assertTrue(requests.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 501, 1000})
    @DisplayName("Reject invalid page size")
    void shouldRejectInvalidPageSize(int pageSize) {

        assertThrows(

                IllegalArgumentException.class,

                () -> client.getAllIssues(
                        PROJECT,
                        BRANCH,
                        pageSize
                )
        );

        assertTrue(requests.isEmpty());
    }

    // =====================================================
    // ISSUE FILTERS
    // =====================================================

    @Test
    @DisplayName("All issues request does not restrict issue status")
    void shouldRequestAllIssues() throws Exception {

        respondWith(
                200,
                emptyIssuesResponse()
        );

        client.getAllIssues(
                PROJECT,
                BRANCH,
                100
        );

        CapturedRequest request =
                requests.getFirst();

        assertAll(

                () -> assertEquals(
                        "/api/issues/search",
                        request.path()
                ),

                () -> assertEquals(
                        PROJECT,
                        request.query().get("componentKeys")
                ),

                () -> assertEquals(
                        BRANCH,
                        request.query().get("branch")
                ),

                () -> assertEquals(
                        "100",
                        request.query().get("ps")
                ),

                () -> assertEquals(
                        "1",
                        request.query().get("p")
                ),

                () -> assertFalse(
                        request.query().containsKey("resolved")
                ),

                () -> assertFalse(
                        request.query().containsKey("issueStatuses")
                )
        );
    }

    @Test
    @DisplayName("Outstanding issues include accepted and sandboxed")
    void shouldRequestOutstandingIssues() throws Exception {

        respondWith(
                200,
                emptyIssuesResponse()
        );

        client.getOutstandingIssues(
                PROJECT,
                BRANCH,
                100
        );

        CapturedRequest request =
                requests.getFirst();

        assertEquals(

                "OPEN,IN_SANDBOX,ACCEPTED",

                request.query().get("issueStatuses")
        );

        assertFalse(
                request.query().containsKey("resolved")
        );
    }

    @Test
    @DisplayName("Apply unresolved issue filter")
    void shouldRequestUnresolvedIssues() throws Exception {

        respondWith(
                200,
                emptyIssuesResponse()
        );

        client.getIssues(
                PROJECT,
                BRANCH,
                100,
                false
        );

        assertEquals(

                "false",

                requests.getFirst()
                        .query()
                        .get("resolved")
        );
    }

    @Test
    @DisplayName("Apply resolved issue filter")
    void shouldRequestResolvedIssues() throws Exception {

        respondWith(
                200,
                emptyIssuesResponse()
        );

        client.getIssues(
                PROJECT,
                BRANCH,
                100,
                true
        );

        assertEquals(

                "true",

                requests.getFirst()
                        .query()
                        .get("resolved")
        );
    }

    @Test
    @DisplayName("Omit null branch filter")
    void shouldOmitNullBranch() throws Exception {

        respondWith(
                200,
                emptyIssuesResponse()
        );

        client.getAllIssues(
                PROJECT,
                null,
                100
        );

        assertFalse(

                requests.getFirst()
                        .query()
                        .containsKey("branch")
        );
    }

    @Test
    @DisplayName("Omit blank branch filter")
    void shouldOmitBlankBranch() throws Exception {

        respondWith(
                200,
                emptyIssuesResponse()
        );

        client.getAllIssues(
                PROJECT,
                "   ",
                100
        );

        assertFalse(

                requests.getFirst()
                        .query()
                        .containsKey("branch")
        );
    }

    // =====================================================
    // URL ENCODING
    // =====================================================

    @Test
    @DisplayName("Encode special characters in query parameters")
    void shouldEncodeQueryParameters() throws Exception {

        String project =
                "example:project & test";

        String branch =
                "feature/δοκιμή+test";

        respondWith(
                200,
                emptyIssuesResponse()
        );

        client.getAllIssues(
                project,
                branch,
                100
        );

        CapturedRequest request =
                requests.getFirst();

        assertEquals(

                project,

                request.query().get("componentKeys")
        );

        assertEquals(

                branch,

                request.query().get("branch")
        );

        assertEquals(
                4,
                request.query().size()
        );
    }

    // =====================================================
    // PAGINATION
    // =====================================================

    @Test
    @DisplayName("Collect issues across multiple pages")
    void shouldCollectAllPages() throws Exception {

        responseHandler = request -> {

            String page =
                    request.query().get("p");

            return switch (page) {

                case "1" -> new TestResponse(
                        200,
                        """
                        {
                          "paging": {"total": 5},
                          "issues": [
                            {"key": "issue-1"},
                            {"key": "issue-2"}
                          ]
                        }
                        """
                );

                case "2" -> new TestResponse(
                        200,
                        """
                        {
                          "paging": {"total": 5},
                          "issues": [
                            {"key": "issue-3"},
                            {"key": "issue-4"}
                          ]
                        }
                        """
                );

                case "3" -> new TestResponse(
                        200,
                        """
                        {
                          "paging": {"total": 5},
                          "issues": [
                            {"key": "issue-5"}
                          ]
                        }
                        """
                );

                default -> new TestResponse(
                        500,
                        "{}"
                );
            };
        };

        List<JsonNode> issues =
                client.getAllIssues(
                        PROJECT,
                        BRANCH,
                        2
                );

        assertEquals(5, issues.size());

        assertEquals(3, requests.size());

        List<String> keys = issues.stream()

                .map(issue ->
                        issue.path("key").asText()
                )

                .toList();

        assertEquals(

                List.of(
                        "issue-1",
                        "issue-2",
                        "issue-3",
                        "issue-4",
                        "issue-5"
                ),

                keys
        );

        assertEquals(

                List.of("1", "2", "3"),

                requests.stream()

                        .map(request ->
                                request.query().get("p")
                        )

                        .toList()
        );
    }

    @Test
    @DisplayName("Empty issue collection requires one request")
    void shouldHandleEmptyIssueCollection() throws Exception {

        respondWith(
                200,
                emptyIssuesResponse()
        );

        List<JsonNode> issues =
                client.getAllIssues(
                        PROJECT,
                        BRANCH,
                        100
                );

        assertTrue(issues.isEmpty());

        assertEquals(1, requests.size());
    }

    @Test
    @DisplayName("Reject changing issue totals during pagination")
    void shouldRejectChangingIssueTotal() {

        responseHandler = request -> {

            if ("1".equals(request.query().get("p"))) {

                return new TestResponse(
                        200,
                        """
                        {
                          "paging": {"total": 3},
                          "issues": [{"key": "issue-1"}]
                        }
                        """
                );
            }

            return new TestResponse(
                    200,
                    """
                    {
                      "paging": {"total": 4},
                      "issues": [{"key": "issue-2"}]
                    }
                    """
            );
        };

        assertIOException(

                "Issue total changed during pagination:",

                () -> client.getAllIssues(
                        PROJECT,
                        BRANCH,
                        1
                )
        );
    }

    @Test
    @DisplayName("Reject duplicate issue keys across pages")
    void shouldRejectDuplicateIssues() {

        respondWith(
                200,
                """
                {
                  "paging": {"total": 2},
                  "issues": [{"key": "duplicate-issue"}]
                }
                """
        );

        assertIOException(

                "Duplicate issue detected during pagination:",

                () -> client.getAllIssues(
                        PROJECT,
                        BRANCH,
                        1
                )
        );

        assertEquals(2, requests.size());
    }

    @Test
    @DisplayName("Reject issues without a key")
    void shouldRejectMissingIssueKey() {

        respondWith(
                200,
                """
                {
                  "paging": {"total": 1},
                  "issues": [{"message": "Missing key"}]
                }
                """
        );

        assertIOException(

                "Issue without key detected.",

                () -> client.getAllIssues(
                        PROJECT,
                        BRANCH,
                        100
                )
        );
    }

    @Test
    @DisplayName("Reject incomplete issue collection")
    void shouldRejectIncompleteCollection() {

        responseHandler = request -> {

            if ("1".equals(request.query().get("p"))) {

                return new TestResponse(
                        200,
                        """
                        {
                          "paging": {"total": 3},
                          "issues": [{"key": "issue-1"}]
                        }
                        """
                );
            }

            return new TestResponse(
                    200,
                    """
                    {
                      "paging": {"total": 3},
                      "issues": []
                    }
                    """
            );
        };

        assertIOException(

                "Incomplete issue collection: 1 / 3",

                () -> client.getAllIssues(
                        PROJECT,
                        BRANCH,
                        1
                )
        );
    }

    @Test
    @DisplayName("Reject more issues than reported total")
    void shouldRejectExcessIssues() {

        respondWith(
                200,
                """
                {
                  "paging": {"total": 1},
                  "issues": [
                    {"key": "issue-1"},
                    {"key": "issue-2"}
                  ]
                }
                """
        );

        assertIOException(

                "Incomplete issue collection: 2 / 1",

                () -> client.getAllIssues(
                        PROJECT,
                        BRANCH,
                        100
                )
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"issues\": []}",
            "{\"paging\": {\"total\": 0}}",
            "{\"paging\": {\"total\": \"0\"}, \"issues\": []}",
            "{\"paging\": {\"total\": 0}, \"issues\": {}}"
    })
    @DisplayName("Reject invalid issue response structure")
    void shouldRejectInvalidIssuesResponse(
            String response
    ) {

        respondWith(200, response);

        assertIOException(

                "Invalid issues response.",

                () -> client.getAllIssues(
                        PROJECT,
                        BRANCH,
                        100
                )
        );
    }

    // =====================================================
    // RULE RETRIEVAL
    // =====================================================

    @Test
    @DisplayName("Retrieve rule information")
    void shouldRetrieveRule() throws Exception {

        respondWith(
                200,
                """
                {
                  "rule": {
                    "key": "java:S1000",
                    "name": "Example rule"
                  }
                }
                """
        );

        JsonNode rule =
                client.getRule("java:S1000");

        assertEquals(

                "Example rule",

                rule.path("name").asText()
        );

        assertEquals(

                "/api/rules/show",

                requests.getFirst().path()
        );

        assertEquals(

                "java:S1000",

                requests.getFirst()
                        .query()
                        .get("key")
        );
    }

    @Test
    @DisplayName("Reuse cached rule information")
    void shouldCacheRuleInformation() throws Exception {

        respondWith(
                200,
                """
                {
                  "rule": {
                    "key": "java:S1000",
                    "name": "Example rule"
                  }
                }
                """
        );

        JsonNode first =
                client.getRule("java:S1000");

        JsonNode second =
                client.getRule("java:S1000");

        assertEquals(first, second);

        assertEquals(1, requests.size());
    }

    @Test
    @DisplayName("Cache different rules independently")
    void shouldCacheRulesIndependently() throws Exception {

        respondWith(
                200,
                """
                {"rule": {"name": "Example rule"}}
                """
        );

        client.getRule("java:S1000");

        client.getRule("java:S2000");

        client.getRule("java:S1000");

        client.getRule("java:S2000");

        assertEquals(2, requests.size());
    }

    @Test
    @DisplayName("Failed rule requests must not populate cache")
    void shouldNotCacheFailedRuleRequests() throws Exception {

        AtomicInteger counter =
                new AtomicInteger();

        responseHandler = request -> {

            if (counter.incrementAndGet() == 1) {

                return new TestResponse(
                        500,
                        "{}"
                );
            }

            return new TestResponse(
                    200,
                    """
                    {"rule": {"name": "Recovered rule"}}
                    """
            );
        };

        assertThrows(

                IOException.class,

                () -> client.getRule("java:S1000")
        );

        JsonNode rule =
                client.getRule("java:S1000");

        assertEquals(

                "Recovered rule",

                rule.path("name").asText()
        );

        client.getRule("java:S1000");

        assertEquals(2, requests.size());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"rule\": null}",
            "{\"rule\": []}",
            "{\"rule\": \"invalid\"}"
    })
    @DisplayName("Reject invalid rule response")
    void shouldRejectInvalidRuleResponse(
            String response
    ) {

        respondWith(200, response);

        assertIOException(

                "Invalid rule response:",

                () -> client.getRule("java:S1000")
        );
    }

    // =====================================================
    // SOURCE CODE RETRIEVAL
    // =====================================================

    @Test
    @DisplayName("Retrieve source lines from selected branch")
    void shouldRetrieveSourceLines() throws Exception {

        respondWith(
                200,
                """
                {
                  "sources": [
                    {"line": 42, "code": "int value = 1;"}
                  ]
                }
                """
        );

        JsonNode sources =
                client.getSourceLines(
                        PROJECT + ":src/App.java",
                        BRANCH,
                        37,
                        47
                );

        assertTrue(sources.isArray());

        assertEquals(1, sources.size());

        assertEquals(

                42,

                sources.get(0)
                        .path("line")
                        .asInt()
        );

        CapturedRequest request =
                requests.getFirst();

        assertAll(

                () -> assertEquals(
                        "/api/sources/lines",
                        request.path()
                ),

                () -> assertEquals(
                        PROJECT + ":src/App.java",
                        request.query().get("key")
                ),

                () -> assertEquals(
                        BRANCH,
                        request.query().get("branch")
                ),

                () -> assertEquals(
                        "37",
                        request.query().get("from")
                ),

                () -> assertEquals(
                        "47",
                        request.query().get("to")
                )
        );
    }

    @Test
    @DisplayName("Source line range starts at minimum line one")
    void shouldNormalizeSourceStartLine() throws Exception {

        respondWith(
                200,
                """
                {"sources": []}
                """
        );

        client.getSourceLines(
                PROJECT + ":src/App.java",
                BRANCH,
                -5,
                10
        );

        assertEquals(

                "1",

                requests.getFirst()
                        .query()
                        .get("from")
        );
    }

    @Test
    @DisplayName("Preserve source HTML for report generator")
    void shouldPreserveHighlightedSource() throws Exception {

        respondWith(
                200,
                """
                {
                  "sources": [
                    {
                      "line": 42,
                      "code": "    <span>if</span> (a &lt; b)"
                    }
                  ]
                }
                """
        );

        JsonNode sources =
                client.getSourceLines(
                        PROJECT + ":src/App.java",
                        BRANCH,
                        42,
                        42
                );

        assertEquals(

                "    <span>if</span> (a &lt; b)",

                sources.get(0)
                        .path("code")
                        .asText()
        );
    }

    @Test
    @DisplayName("Source requests are not cached")
    void shouldNotCacheSourceRequests() throws Exception {

        respondWith(
                200,
                """
                {"sources": []}
                """
        );

        for (int index = 0; index < 2; index++) {

            client.getSourceLines(
                    PROJECT + ":src/App.java",
                    BRANCH,
                    37,
                    47
            );
        }

        assertEquals(2, requests.size());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"sources\": null}",
            "{\"sources\": {}}",
            "{\"sources\": \"invalid\"}"
    })
    @DisplayName("Reject invalid source response")
    void shouldRejectInvalidSourceResponse(
            String response
    ) {

        respondWith(200, response);

        assertIOException(

                "Invalid source lines response.",

                () -> client.getSourceLines(
                        PROJECT + ":src/App.java",
                        BRANCH,
                        1,
                        10
                )
        );
    }

    // =====================================================
    // PROJECT BRANCHES
    // =====================================================

    @Test
    @DisplayName("Retrieve project branches")
    void shouldRetrieveBranches() throws Exception {

        respondWith(
                200,
                """
                {
                  "branches": [
                    {"name": "main", "isMain": true},
                    {"name": "development", "isMain": false}
                  ]
                }
                """
        );

        List<JsonNode> branches =
                client.getBranches(PROJECT);

        assertEquals(2, branches.size());

        assertEquals(

                "main",

                branches.getFirst()
                        .path("name")
                        .asText()
        );

        assertTrue(

                branches.getFirst()
                        .path("isMain")
                        .asBoolean()
        );

        assertEquals(

                "development",

                branches.get(1)
                        .path("name")
                        .asText()
        );

        assertEquals(

                "/api/project_branches/list",

                requests.getFirst().path()
        );

        assertEquals(

                PROJECT,

                requests.getFirst()
                        .query()
                        .get("project")
        );
    }

    @Test
    @DisplayName("Accept empty branch collection")
    void shouldHandleEmptyBranches() throws Exception {

        respondWith(
                200,
                """
                {"branches": []}
                """
        );

        assertTrue(

                client.getBranches(PROJECT)
                        .isEmpty()
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"branches\": null}",
            "{\"branches\": {}}",
            "{\"branches\": \"invalid\"}"
    })
    @DisplayName("Reject invalid branch response")
    void shouldRejectInvalidBranchesResponse(
            String response
    ) {

        respondWith(200, response);

        assertIOException(

                "Invalid branches response.",

                () -> client.getBranches(PROJECT)
        );
    }

    // =====================================================
    // UTF-8 RESPONSE
    // =====================================================

    @Test
    @DisplayName("Decode UTF-8 API response correctly")
    void shouldDecodeUnicodeResponse() throws Exception {

        respondWith(
                200,
                """
                {
                  "rule": {
                    "name": "Δοκιμαστικός κανόνας — 日本語"
                  }
                }
                """
        );

        JsonNode rule =
                client.getRule("java:S1000");

        assertEquals(

                "Δοκιμαστικός κανόνας — 日本語",

                rule.path("name").asText()
        );
    }

    // =====================================================
    // HTTP SERVER HANDLER
    // =====================================================

    private void handleRequest(
            HttpExchange exchange
    ) throws IOException {

        try (exchange) {

            CapturedRequest request =
                    new CapturedRequest(

                            exchange.getRequestMethod(),

                            exchange.getRequestURI()
                                    .getPath(),

                            parseQuery(
                                    exchange.getRequestURI()
                                            .getRawQuery()
                            ),

                            exchange.getRequestHeaders()
                                    .getFirst("Authorization"),

                            exchange.getRequestHeaders()
                                    .getFirst("Accept")
                    );

            requests.add(request);

            TestResponse response =
                    responseHandler.apply(request);

            exchange.getResponseHeaders().set(

                    "Content-Type",

                    "application/json; charset=UTF-8"
            );

            response.headers().forEach(

                    (name, value) ->
                            exchange.getResponseHeaders()
                                    .set(name, value)
            );

            byte[] body = response.body()
                    .getBytes(StandardCharsets.UTF_8);

            exchange.sendResponseHeaders(
                    response.status(),
                    body.length
            );

            exchange.getResponseBody().write(body);
        }
    }

    // =====================================================
    // RESPONSE HELPERS
    // =====================================================

    private void respondWith(
            int status,
            String body
    ) {

        responseHandler = request ->
                new TestResponse(
                        status,
                        body
                );
    }

    private String emptyIssuesResponse() {

        return """
                {
                  "paging": {"total": 0},
                  "issues": []
                }
                """;
    }

    // =====================================================
    // QUERY PARAMETER DECODING
    // =====================================================

    private Map<String, String> parseQuery(
            String rawQuery
    ) {

        Map<String, String> parameters =
                new HashMap<>();

        if (rawQuery == null || rawQuery.isBlank()) {

            return parameters;
        }

        for (String parameter : rawQuery.split("&")) {

            String[] parts =
                    parameter.split("=", 2);

            String key = URLDecoder.decode(

                    parts[0],

                    StandardCharsets.UTF_8
            );

            String value = parts.length == 2

                    ? URLDecoder.decode(
                    parts[1],
                    StandardCharsets.UTF_8
            )

                    : "";

            parameters.put(
                    key,
                    value
            );
        }

        return Map.copyOf(parameters);
    }

    // =====================================================
    // ASSERTION HELPER
    // =====================================================

    private void assertIOException(

            String expectedMessage,

            org.junit.jupiter.api.function.Executable executable

    ) {

        IOException exception = assertThrows(

                IOException.class,

                executable
        );

        assertTrue(

                exception.getMessage()
                        .contains(expectedMessage),

                exception.getMessage()
        );
    }

    // =====================================================
    // TEST RECORDS
    // =====================================================

    private record CapturedRequest(

            String method,

            String path,

            Map<String, String> query,

            String authorization,

            String accept

    ) {
    }

    private record TestResponse(

            int status,

            String body,

            Map<String, String> headers

    ) {

        TestResponse(
                int status,
                String body
        ) {

            this(
                    status,
                    body,
                    Map.of()
            );
        }
    }
}