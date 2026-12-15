package iniko.apps.sonarhandler;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.net.ssl.SSLException;

import java.io.IOException;

import java.net.ConnectException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;

import java.nio.charset.StandardCharsets;

import java.time.Duration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SonarClient {

    private static final String OUTSTANDING_STATUSES =
            "OPEN,IN_SANDBOX,ACCEPTED";

    private static final Duration CONNECTION_TIMEOUT =
            Duration.ofSeconds(15);

    private static final Duration REQUEST_TIMEOUT =
            Duration.ofSeconds(60);

    private final String baseUrl;

    private final String token;

    private final HttpClient httpClient;

    private final ObjectMapper objectMapper;

    private final Map<String, JsonNode> ruleCache =
            new HashMap<>();

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public SonarClient(String baseUrl, String token) {

        if (baseUrl == null || baseUrl.isBlank()) {

            throw new IllegalArgumentException(
                    "SonarQube URL is required."
            );
        }

        if (token == null || token.isBlank()) {

            throw new IllegalArgumentException(
                    "SonarQube token is required."
            );
        }

        this.baseUrl = baseUrl.strip()
                .replaceAll("/+$", "");

        this.token = token;

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECTION_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        this.objectMapper = new ObjectMapper();
    }

    // =====================================================
    // HTTP GET
    // =====================================================

    private JsonNode get(String endpoint)
            throws IOException, InterruptedException {

        HttpResponse<String> response =
                executeRequest(endpoint);

        if (response.statusCode() != 200) {

            throw createHttpError(
                    response.statusCode(),
                    endpoint
            );
        }

        return parseResponse(
                response.body(),
                endpoint
        );
    }

    // =====================================================
    // EXECUTE HTTP REQUEST
    // =====================================================

    private HttpResponse<String> executeRequest(
            String endpoint
    ) throws IOException, InterruptedException {

        HttpRequest request;

        try {

            request = HttpRequest.newBuilder()

                    .uri(URI.create(baseUrl + endpoint))

                    .header(
                            "Authorization",
                            "Bearer " + token
                    )

                    .header(
                            "Accept",
                            "application/json"
                    )

                    .timeout(REQUEST_TIMEOUT)

                    .GET()

                    .build();

        } catch (IllegalArgumentException e) {

            throw new IOException(
                    "Unable to construct SonarQube API request."
            );
        }

        try {

            return httpClient.send(

                    request,

                    HttpResponse.BodyHandlers.ofString(
                            StandardCharsets.UTF_8
                    )
            );

        } catch (HttpConnectTimeoutException e) {

            throw new IOException(
                    "Connection to the SonarQube server timed out."
            );

        } catch (HttpTimeoutException e) {

            throw new IOException(
                    "SonarQube API request timed out."
            );

        } catch (SSLException e) {

            throw new IOException(
                    "TLS connection failed. Check the server "
                            + "certificate and Java trust store."
            );

        } catch (UnknownHostException e) {

            throw new IOException(
                    "Unable to resolve the SonarQube server hostname."
            );

        } catch (ConnectException e) {

            throw new IOException(
                    "Unable to connect to the SonarQube server. "
                            + "Check the server URL and network connection."
            );

        } catch (IOException e) {

            throw new IOException(
                    "Communication with the SonarQube server failed."
            );
        }
    }

    // =====================================================
    // HTTP ERROR HANDLING
    // =====================================================

    private static IOException createHttpError(
            int statusCode,
            String endpoint
    ) {

        return new IOException(

                "SonarQube API error: HTTP "
                        + statusCode
                        + " - "
                        + describeHttpError(statusCode)
                        + " ["
                        + extractEndpointPath(endpoint)
                        + "]"
        );
    }

    // =====================================================
    // HTTP STATUS DESCRIPTION
    // =====================================================

    private static String describeHttpError(
            int statusCode
    ) {

        return switch (statusCode) {

            case 301, 302, 303, 307, 308 ->
                    "Unexpected redirect. Check the SonarQube server URL.";

            case 400 ->
                    "Invalid SonarQube API request.";

            case 401 ->
                    "Authentication failed. Check your token.";

            case 403 ->
                    "Access denied. Check your permissions.";

            case 404 ->
                    "Requested SonarQube resource was not found.";

            case 405 ->
                    "HTTP method is not supported.";

            case 408 ->
                    "The server timed out while processing the request.";

            case 429 ->
                    "Too many requests. Please try again later.";

            case 500 ->
                    "SonarQube internal server error.";

            case 502 ->
                    "Bad gateway.";

            case 503 ->
                    "SonarQube service unavailable.";

            case 504 ->
                    "Gateway timeout.";

            default ->
                    "Unexpected HTTP response.";
        };
    }

    // =====================================================
    // SAFE ENDPOINT DESCRIPTION
    // =====================================================

    private static String extractEndpointPath(
            String endpoint
    ) {

        int queryIndex = endpoint.indexOf('?');

        return queryIndex >= 0

                ? endpoint.substring(0, queryIndex)

                : endpoint;
    }

    // =====================================================
    // JSON RESPONSE VALIDATION
    // =====================================================

    private JsonNode parseResponse(
            String responseBody,
            String endpoint
    ) throws IOException {

        JsonNode response;

        try {

            response = objectMapper.readTree(responseBody);

        } catch (JsonProcessingException e) {

            throw new IOException(
                    "Invalid JSON response from SonarQube. ["
                            + extractEndpointPath(endpoint)
                            + "]"
            );
        }

        if (response == null || !response.isObject()) {

            throw new IOException(
                    "Unexpected JSON response structure. ["
                            + extractEndpointPath(endpoint)
                            + "]"
            );
        }

        return response;
    }

    // =====================================================
    // AUTHENTICATION
    // =====================================================

    public boolean validateAuthentication()
            throws IOException, InterruptedException {

        String endpoint = "/api/authentication/validate";

        HttpResponse<String> response =
                executeRequest(endpoint);

        if (response.statusCode() == 401) {

            return false;
        }

        if (response.statusCode() != 200) {

            throw createHttpError(
                    response.statusCode(),
                    endpoint
            );
        }

        JsonNode authentication = parseResponse(
                response.body(),
                endpoint
        );

        JsonNode valid = authentication.path("valid");

        if (!valid.isBoolean()) {

            throw new IOException(
                    "Invalid authentication response from SonarQube."
            );
        }

        return valid.asBoolean();
    }

    // =====================================================
    // GET ISSUES - RESOLVED FILTER
    // =====================================================

    public List<JsonNode> getIssues(
            String project,
            String branch,
            int pageSize,
            Boolean resolved
    ) throws IOException, InterruptedException {

        return fetchIssues(
                project,
                branch,
                pageSize,
                resolved,
                null
        );
    }

    // =====================================================
    // GET ALL ISSUES - BRANCH COMPARISON
    // =====================================================

    public List<JsonNode> getAllIssues(
            String project,
            String branch,
            int pageSize
    ) throws IOException, InterruptedException {

        return fetchIssues(
                project,
                branch,
                pageSize,
                null,
                null
        );
    }

    // =====================================================
    // GET OUTSTANDING ISSUES - STANDARD REPORTS
    // =====================================================

    public List<JsonNode> getOutstandingIssues(
            String project,
            String branch,
            int pageSize
    ) throws IOException, InterruptedException {

        return fetchIssues(
                project,
                branch,
                pageSize,
                null,
                OUTSTANDING_STATUSES
        );
    }

    // =====================================================
    // COMMON ISSUE FETCHING AND PAGINATION
    // =====================================================

    private List<JsonNode> fetchIssues(
            String project,
            String branch,
            int pageSize,
            Boolean resolved,
            String issueStatuses
    ) throws IOException, InterruptedException {

        if (project == null || project.isBlank()) {

            throw new IllegalArgumentException(
                    "SonarQube project is required."
            );
        }

        if (pageSize < 1 || pageSize > 500) {

            throw new IllegalArgumentException(
                    "Page size must be between 1 and 500."
            );
        }

        if (resolved != null && issueStatuses != null) {

            throw new IllegalArgumentException(
                    "Resolved and issueStatuses filters "
                            + "cannot be combined by this client."
            );
        }

        List<JsonNode> issues = new ArrayList<>();

        Set<String> collectedKeys = new HashSet<>();

        int page = 1;

        int total = -1;

        do {

            StringBuilder endpoint =
                    new StringBuilder("/api/issues/search");

            endpoint.append("?componentKeys=")
                    .append(encode(project));

            endpoint.append("&ps=")
                    .append(pageSize);

            endpoint.append("&p=")
                    .append(page);

            // ---------------------------------------------
            // BRANCH FILTER
            // ---------------------------------------------

            if (branch != null && !branch.isBlank()) {

                endpoint.append("&branch=")
                        .append(encode(branch));
            }

            // ---------------------------------------------
            // RESOLVED FILTER
            // ---------------------------------------------

            if (resolved != null) {

                endpoint.append("&resolved=")
                        .append(resolved);
            }

            // ---------------------------------------------
            // ISSUE STATUS FILTER
            // ---------------------------------------------

            if (issueStatuses != null
                    && !issueStatuses.isBlank()) {

                endpoint.append("&issueStatuses=")
                        .append(encode(issueStatuses));
            }

            // ---------------------------------------------
            // EXECUTE REQUEST
            // ---------------------------------------------

            JsonNode response = get(endpoint.toString());

            JsonNode pageIssues = response.path("issues");

            JsonNode paging = response.path("paging");

            if (!pageIssues.isArray()
                    || !paging.path("total").isIntegralNumber()) {

                throw new IOException(
                        "Invalid issues response."
                );
            }

            int reportedTotal =
                    paging.path("total").asInt();

            // ---------------------------------------------
            // VERIFY TOTAL CONSISTENCY
            // ---------------------------------------------

            if (total == -1) {

                total = reportedTotal;

            } else if (total != reportedTotal) {

                throw new IOException(
                        "Issue total changed during pagination: "
                                + total
                                + " -> "
                                + reportedTotal
                );
            }

            // ---------------------------------------------
            // COLLECT ISSUES
            // ---------------------------------------------

            for (JsonNode issue : pageIssues) {

                String key = issue.path("key").asText();

                if (key.isBlank()) {

                    throw new IOException(
                            "Issue without key detected."
                    );
                }

                if (!collectedKeys.add(key)) {

                    throw new IOException(
                            "Duplicate issue detected "
                                    + "during pagination: "
                                    + key
                    );
                }

                issues.add(issue);
            }

            System.out.printf(
                    "Page %d | Collected %d / %d issues%n",
                    page,
                    issues.size(),
                    total
            );

            if (pageIssues.isEmpty()) {

                break;
            }

            page++;

        } while (issues.size() < total);

        // -------------------------------------------------
        // VERIFY COLLECTION COMPLETENESS
        // -------------------------------------------------

        if (issues.size() != total) {

            throw new IOException(
                    "Incomplete issue collection: "
                            + issues.size()
                            + " / "
                            + total
            );
        }

        return issues;
    }

    // =====================================================
    // GET RULE
    // =====================================================

    public JsonNode getRule(String ruleKey)
            throws IOException, InterruptedException {

        if (ruleCache.containsKey(ruleKey)) {

            return ruleCache.get(ruleKey);
        }

        JsonNode response = get(
                "/api/rules/show?key="
                        + encode(ruleKey)
        );

        JsonNode rule = response.path("rule");

        if (!rule.isObject()) {

            throw new IOException(
                    "Invalid rule response: " + ruleKey
            );
        }

        ruleCache.put(ruleKey, rule);

        return rule;
    }

    // =====================================================
    // GET SOURCE LINES
    // =====================================================

    public JsonNode getSourceLines(
            String component,
            String branch,
            int from,
            int to
    ) throws IOException, InterruptedException {

        StringBuilder endpoint =
                new StringBuilder("/api/sources/lines");

        endpoint.append("?key=")
                .append(encode(component));

        endpoint.append("&from=")
                .append(Math.max(1, from));

        endpoint.append("&to=")
                .append(to);

        if (branch != null && !branch.isBlank()) {

            endpoint.append("&branch=")
                    .append(encode(branch));
        }

        JsonNode response = get(endpoint.toString());

        JsonNode sources = response.path("sources");

        if (!sources.isArray()) {

            throw new IOException(
                    "Invalid source lines response."
            );
        }

        return sources;
    }

    // =====================================================
    // GET PROJECT BRANCHES
    // =====================================================

    public List<JsonNode> getBranches(String project)
            throws IOException, InterruptedException {

        String endpoint =
                "/api/project_branches/list?project="
                        + encode(project);

        JsonNode response = get(endpoint);

        JsonNode branches = response.path("branches");

        if (!branches.isArray()) {

            throw new IOException(
                    "Invalid branches response."
            );
        }

        List<JsonNode> result = new ArrayList<>();

        for (JsonNode branch : branches) {

            result.add(branch);
        }

        return result;
    }

    // =====================================================
    // URL ENCODING
    // =====================================================

    private String encode(String value) {

        return URLEncoder.encode(
                value,
                StandardCharsets.UTF_8
        );
    }
}