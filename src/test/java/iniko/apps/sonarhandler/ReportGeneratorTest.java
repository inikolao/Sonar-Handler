package iniko.apps.sonarhandler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReportGeneratorTest {

    private static final ObjectMapper MAPPER =
            new ObjectMapper();

    private static final String PROJECT =
            "example-project";

    private static final String BRANCH =
            "main";

    private static final String SCOPE =
            "ALL OUTSTANDING";

    private static final Instant GENERATED_AT =
            Instant.parse("2026-01-01T12:00:00Z");

    private static final int CONTEXT_LINES = 5;

    @TempDir
    Path tempDirectory;

    private TestSonarClient client;

    private ReportGenerator generator;

    @BeforeEach
    void setUp() {

        client = new TestSonarClient();

        generator = new ReportGenerator(
                client,
                BRANCH,
                CONTEXT_LINES,
                SCOPE,
                GENERATED_AT
        );
    }

    // =====================================================
    // ISSUE STATUS
    // =====================================================

    @ParameterizedTest
    @CsvSource({
            "OPEN, true, false, false",
            "CONFIRMED, true, false, false",
            "REOPENED, true, false, false",
            "ACCEPTED, false, true, false",
            "IN_SANDBOX, false, false, true",
            "FIXED, false, false, false",
            "FALSE_POSITIVE, false, false, false",
            "REMOVED, false, false, false",
            "UNKNOWN, false, false, false"
    })
    @DisplayName("Classify issue status correctly")
    void shouldClassifyIssueStatus(
            String status,
            boolean active,
            boolean accepted,
            boolean sandboxed
    ) {

        JsonNode issue = issue(
                "issue-1",
                status,
                "MEDIUM"
        );

        assertAll(

                () -> assertEquals(
                        active,
                        ReportGenerator.isActive(issue)
                ),

                () -> assertEquals(
                        accepted,
                        ReportGenerator.isAccepted(issue)
                ),

                () -> assertEquals(
                        sandboxed,
                        ReportGenerator.isSandboxed(issue)
                )
        );
    }

    @Test
    @DisplayName("Status helpers safely handle null issues")
    void shouldHandleNullIssue() {

        assertAll(

                () -> assertFalse(
                        ReportGenerator.isActive(null)
                ),

                () -> assertFalse(
                        ReportGenerator.isAccepted(null)
                ),

                () -> assertFalse(
                        ReportGenerator.isSandboxed(null)
                ),

                () -> assertFalse(
                        ReportGenerator.hasSeverity(
                                null,
                                "HIGH"
                        )
                ),

                () -> assertEquals(
                        "UNCLASSIFIED",
                        ReportGenerator.getHighestSeverity(null)
                )
        );
    }

    // =====================================================
    // SEVERITY
    // =====================================================

    @ParameterizedTest
    @ValueSource(strings = {
            "BLOCKER",
            "HIGH",
            "MEDIUM",
            "LOW",
            "INFO"
    })
    @DisplayName("Recognize supported impact severities")
    void shouldRecognizeSeverity(String severity) {

        JsonNode issue = issue(
                "issue-1",
                "OPEN",
                severity
        );

        assertTrue(
                ReportGenerator.hasSeverity(
                        issue,
                        severity
                )
        );

        assertEquals(
                severity,
                ReportGenerator.getHighestSeverity(issue)
        );
    }

    @Test
    @DisplayName("Severity filtering uses impacts instead of legacy severity")
    void shouldUseImpactSeverity() {

        ObjectNode issue = issue(
                "issue-1",
                "OPEN",
                "LOW"
        );

        issue.put("severity", "BLOCKER");

        assertAll(

                () -> assertTrue(
                        ReportGenerator.hasSeverity(
                                issue,
                                "LOW"
                        )
                ),

                () -> assertFalse(
                        ReportGenerator.hasSeverity(
                                issue,
                                "BLOCKER"
                        )
                ),

                () -> assertEquals(
                        "LOW",
                        ReportGenerator.getHighestSeverity(issue)
                )
        );
    }

    @Test
    @DisplayName("Recognize multiple impact severities")
    void shouldRecognizeMultipleImpacts() {

        ObjectNode issue = issue(
                "issue-1",
                "OPEN",
                "LOW",
                "HIGH",
                "MEDIUM"
        );

        assertAll(

                () -> assertTrue(
                        ReportGenerator.hasSeverity(
                                issue,
                                "LOW"
                        )
                ),

                () -> assertTrue(
                        ReportGenerator.hasSeverity(
                                issue,
                                "HIGH"
                        )
                ),

                () -> assertTrue(
                        ReportGenerator.hasSeverity(
                                issue,
                                "MEDIUM"
                        )
                ),

                () -> assertFalse(
                        ReportGenerator.hasSeverity(
                                issue,
                                "BLOCKER"
                        )
                ),

                () -> assertEquals(
                        "HIGH",
                        ReportGenerator.getHighestSeverity(issue)
                )
        );
    }

    @Test
    @DisplayName("Blocker is the highest impact severity")
    void shouldPrioritizeBlockerSeverity() {

        JsonNode issue = issue(
                "issue-1",
                "OPEN",
                "INFO",
                "LOW",
                "HIGH",
                "BLOCKER",
                "MEDIUM"
        );

        assertEquals(
                "BLOCKER",
                ReportGenerator.getHighestSeverity(issue)
        );
    }

    @Test
    @DisplayName("Missing impacts produce unclassified severity")
    void shouldHandleMissingImpacts() {

        ObjectNode issue = issue(
                "issue-1",
                "OPEN",
                "MEDIUM"
        );

        issue.remove("impacts");

        assertEquals(
                "UNCLASSIFIED",
                ReportGenerator.getHighestSeverity(issue)
        );
    }

    @Test
    @DisplayName("Empty impacts produce unclassified severity")
    void shouldHandleEmptyImpacts() {

        JsonNode issue = issue(
                "issue-1",
                "OPEN"
        );

        assertEquals(
                "UNCLASSIFIED",
                ReportGenerator.getHighestSeverity(issue)
        );
    }

    @Test
    @DisplayName("Unknown impact severity remains unclassified")
    void shouldHandleUnknownSeverity() {

        JsonNode issue = issue(
                "issue-1",
                "OPEN",
                "UNKNOWN"
        );

        assertEquals(
                "UNCLASSIFIED",
                ReportGenerator.getHighestSeverity(issue)
        );
    }

    // =====================================================
    // FILE PATH
    // =====================================================

    @ParameterizedTest
    @CsvSource({
            "example-project:src/Service.java, src/Service.java",
            "example-project:src/main/App.java, src/main/App.java",
            "other-project:src/App.java, other-project:src/App.java",
            "src/App.java, src/App.java",
            "example-project, example-project"
    })
    @DisplayName("Extract file path without removing unrelated prefixes")
    void shouldExtractFilePath(
            String component,
            String expected
    ) {

        ObjectNode issue = MAPPER.createObjectNode();

        issue.put("component", component);

        assertEquals(
                expected,
                ReportGenerator.extractFilePath(
                        issue,
                        PROJECT
                )
        );
    }

    @Test
    @DisplayName("Missing component produces empty file path")
    void shouldHandleMissingComponent() {

        ObjectNode issue = MAPPER.createObjectNode();

        assertEquals(
                "",
                ReportGenerator.extractFilePath(
                        issue,
                        PROJECT
                )
        );
    }

    // =====================================================
    // CONSTRUCTOR VALIDATION
    // =====================================================

    @Test
    @DisplayName("Reject negative context lines")
    void shouldRejectNegativeContextLines() {

        assertThrows(

                IllegalArgumentException.class,

                () -> new ReportGenerator(
                        client,
                        BRANCH,
                        -1,
                        SCOPE,
                        GENERATED_AT
                )
        );
    }

    @Test
    @DisplayName("Reject null issue scope")
    void shouldRejectNullScope() {

        assertThrows(

                NullPointerException.class,

                () -> new ReportGenerator(
                        client,
                        BRANCH,
                        CONTEXT_LINES,
                        null,
                        GENERATED_AT
                )
        );
    }

    @Test
    @DisplayName("Reject null generation timestamp")
    void shouldRejectNullTimestamp() {

        assertThrows(

                NullPointerException.class,

                () -> new ReportGenerator(
                        client,
                        BRANCH,
                        CONTEXT_LINES,
                        SCOPE,
                        null
                )
        );
    }

    // =====================================================
    // EMPTY REPORT
    // =====================================================

    @Test
    @DisplayName("Generate valid report for empty issue collection")
    void shouldGenerateEmptyReport() throws Exception {

        Path outputFile = tempDirectory
                .resolve("empty")
                .resolve("full-report.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(),
                outputFile
        );

        assertTrue(Files.isRegularFile(outputFile));

        String report = readReport(outputFile);

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "SONARHANDLER - FULL ISSUE REPORT"
                        )
                ),

                () -> assertMetric(
                        report,
                        "Total issues",
                        0
                ),

                () -> assertMetric(
                        report,
                        "Active issues",
                        0
                ),

                () -> assertMetric(
                        report,
                        "Accepted issues",
                        0
                ),

                () -> assertFalse(
                        report.contains("ISSUE #")
                ),

                () -> assertFalse(
                        report.contains(
                                "ACCEPTED ISSUE(S) INCLUDED"
                        )
                ),

                () -> assertEquals(
                        0,
                        client.ruleRequests
                ),

                () -> assertEquals(
                        0,
                        client.sourceRequests
                )
        );
    }

    // =====================================================
    // REPORT METADATA
    // =====================================================

    @Test
    @DisplayName("Include complete metadata in full report")
    void shouldIncludeReportMetadata() throws Exception {

        Path outputFile =
                tempDirectory.resolve("metadata.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(),
                outputFile
        );

        String report = readReport(outputFile);

        assertMetadata(report, "FULL");
    }

    @Test
    @DisplayName("Preserve timestamp across all generated report types")
    void shouldPreserveCommonTimestamp() throws Exception {

        Path full =
                tempDirectory.resolve("full.txt");

        Path severity =
                tempDirectory.resolve("severity.txt");

        Path file =
                tempDirectory.resolve("file.txt");

        Path grouped =
                tempDirectory.resolve("grouped.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(),
                full
        );

        generator.generateSeverityReport(
                PROJECT,
                "HIGH",
                List.of(),
                severity
        );

        generator.generateFileReport(
                PROJECT,
                "src/App.java",
                List.of(),
                file
        );

        generator.generateGroupedSeverityReport(
                PROJECT,
                List.of(),
                grouped
        );

        assertMetadata(readReport(full), "FULL");

        assertMetadata(readReport(severity), "SEVERITY");

        assertMetadata(readReport(file), "FILE");

        assertMetadata(
                readReport(grouped),
                "GROUPED SEVERITY"
        );
    }

    @Test
    @DisplayName("Legacy constructor retains unspecified scope")
    void shouldSupportLegacyConstructor() throws Exception {

        ReportGenerator legacyGenerator =
                new ReportGenerator(
                        client,
                        BRANCH,
                        CONTEXT_LINES
                );

        Path outputFile =
                tempDirectory.resolve("legacy.txt");

        legacyGenerator.generateFullReport(
                PROJECT,
                List.of(),
                outputFile
        );

        assertTrue(

                readReport(outputFile).contains(
                        "Issue Scope         : UNSPECIFIED"
                )
        );
    }

    // =====================================================
    // FULL REPORT
    // =====================================================

    @Test
    @DisplayName("Generate complete issue details")
    void shouldGenerateFullIssueDetails() throws Exception {

        JsonNode issue = issue(
                "issue-1",
                "OPEN",
                "HIGH"
        );

        Path outputFile =
                tempDirectory.resolve("full.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(issue),
                outputFile
        );

        String report = readReport(outputFile);

        assertAll(

                () -> assertTrue(
                        report.contains("ISSUE #001")
                ),

                () -> assertTrue(
                        report.contains("Rule: java:S1000")
                ),

                () -> assertTrue(
                        report.contains("Title: Example rule")
                ),

                () -> assertTrue(
                        report.contains("Severity: MAJOR")
                ),

                () -> assertTrue(
                        report.contains("Impact Severity: HIGH")
                ),

                () -> assertTrue(
                        report.contains(
                                "Software Quality: MAINTAINABILITY"
                        )
                ),

                () -> assertTrue(
                        report.contains("Type: CODE_SMELL")
                ),

                () -> assertTrue(
                        report.contains("Status: OPEN")
                ),

                () -> assertTrue(
                        report.contains("Sandboxed: NO")
                ),

                () -> assertTrue(
                        report.contains("Accepted: NO")
                ),

                () -> assertTrue(
                        report.contains("src/ExampleService.java")
                ),

                () -> assertTrue(
                        report.contains("Line 42, offsets 4-12")
                ),

                () -> assertTrue(
                        report.contains("Root Cause:")
                ),

                () -> assertTrue(
                        report.contains("Example root cause.")
                ),

                () -> assertTrue(
                        report.contains("Source Code:")
                )
        );
    }

    // =====================================================
    // ACCEPTED ISSUES
    // =====================================================

    @Test
    @DisplayName("Accepted issues produce summary and individual warnings")
    void shouldGenerateAcceptedWarnings() throws Exception {

        ObjectNode issue = issue(
                "issue-1",
                "ACCEPTED",
                "HIGH"
        );

        issue.put("resolution", "WONTFIX");

        Path outputFile =
                tempDirectory.resolve("accepted.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(issue),
                outputFile
        );

        String report = readReport(outputFile);

        assertAll(

                () -> assertMetric(
                        report,
                        "Accepted issues",
                        1
                ),

                () -> assertMetric(
                        report,
                        "Active issues",
                        0
                ),

                () -> assertTrue(
                        report.contains(
                                "!!! WARNING: 1 ACCEPTED ISSUE(S) INCLUDED !!!"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "!!! WARNING: ACCEPTED ISSUE - NOT FIXED !!!"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "!!! ACCEPTANCE DOES NOT IMPLY CORRECTION !!!"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "!!! ACCEPTED ISSUES MUST NOT BE COUNTED AS FIXED !!!"
                        )
                ),

                () -> assertTrue(
                        report.contains("Status: ACCEPTED")
                ),

                () -> assertTrue(
                        report.contains("Accepted: YES")
                ),

                () -> assertTrue(
                        report.contains("Resolution: WONTFIX")
                )
        );
    }

    // =====================================================
    // SANDBOXED ISSUES
    // =====================================================

    @Test
    @DisplayName("Sandboxed issues remain separately identified")
    void shouldGenerateSandboxedInformation() throws Exception {

        JsonNode issue = issue(
                "issue-1",
                "IN_SANDBOX",
                "MEDIUM"
        );

        Path outputFile =
                tempDirectory.resolve("sandboxed.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(issue),
                outputFile
        );

        String report = readReport(outputFile);

        assertAll(

                () -> assertMetric(
                        report,
                        "Sandboxed issues",
                        1
                ),

                () -> assertMetric(
                        report,
                        "Active issues",
                        0
                ),

                () -> assertMetric(
                        report,
                        "Non-sandboxed issues",
                        0
                ),

                () -> assertTrue(
                        report.contains("Status: IN_SANDBOX")
                ),

                () -> assertTrue(
                        report.contains("Sandboxed: YES")
                ),

                () -> assertTrue(
                        report.contains("Accepted: NO")
                )
        );
    }

    // =====================================================
    // ISSUE STATISTICS
    // =====================================================

    @Test
    @DisplayName("Calculate mixed issue statistics correctly")
    void shouldCalculateMixedStatistics() throws Exception {

        List<JsonNode> issues = List.of(

                issue("issue-1", "OPEN", "HIGH"),

                issue("issue-2", "ACCEPTED", "MEDIUM"),

                issue("issue-3", "IN_SANDBOX", "LOW"),

                issue("issue-4", "FIXED", "INFO")
        );

        Path outputFile =
                tempDirectory.resolve("statistics.txt");

        generator.generateFullReport(
                PROJECT,
                issues,
                outputFile
        );

        String report = readReport(outputFile);

        assertAll(

                () -> assertMetric(report, "Total issues", 4),

                () -> assertMetric(report, "Active issues", 1),

                () -> assertMetric(report, "Accepted issues", 1),

                () -> assertMetric(report, "Sandboxed issues", 1),

                () -> assertMetric(report, "Non-sandboxed issues", 3),

                () -> assertMetric(report, "Other statuses", 1)
        );
    }

    // =====================================================
    // SEVERITY REPORT
    // =====================================================

    @Test
    @DisplayName("Severity report omits repeated severity and root cause")
    void shouldGenerateSeverityReport() throws Exception {

        JsonNode issue = issue(
                "issue-1",
                "OPEN",
                "HIGH"
        );

        Path outputFile =
                tempDirectory.resolve("severity-high.txt");

        generator.generateSeverityReport(
                PROJECT,
                "HIGH",
                List.of(issue),
                outputFile
        );

        String report = readReport(outputFile);

        assertAll(

                () -> assertMetadata(report, "SEVERITY"),

                () -> assertTrue(
                        report.contains("Severity: HIGH")
                ),

                () -> assertTrue(
                        report.contains("Title: Example rule")
                ),

                () -> assertTrue(
                        report.contains("Software Quality:")
                ),

                () -> assertTrue(
                        report.contains("Source Code:")
                ),

                () -> assertFalse(
                        report.contains("Severity: MAJOR")
                ),

                () -> assertFalse(
                        report.contains("Impact Severity:")
                ),

                () -> assertFalse(
                        report.contains("Root Cause:")
                ),

                () -> assertFalse(
                        report.contains("Rule: java:S1000")
                )
        );
    }

    // =====================================================
    // FILE REPORT
    // =====================================================

    @Test
    @DisplayName("Generate file-specific report")
    void shouldGenerateFileReport() throws Exception {

        JsonNode issue = issue(
                "issue-1",
                "OPEN",
                "MEDIUM"
        );

        Path outputFile =
                tempDirectory.resolve("file-report.txt");

        generator.generateFileReport(
                PROJECT,
                "src/ExampleService.java",
                List.of(issue),
                outputFile
        );

        String report = readReport(outputFile);

        assertAll(

                () -> assertMetadata(report, "FILE"),

                () -> assertTrue(
                        report.contains(
                                "File: src/ExampleService.java"
                        )
                ),

                () -> assertTrue(
                        report.contains("Impact Severity: MEDIUM")
                ),

                () -> assertTrue(
                        report.contains("Source Code:")
                ),

                () -> assertFalse(
                        report.contains("Root Cause:")
                ),

                () -> assertFalse(
                        report.contains("Location:")
                ),

                () -> assertFalse(
                        report.contains("Type: CODE_SMELL")
                )
        );
    }

    // =====================================================
    // GROUPED SEVERITY REPORT
    // =====================================================

    @Test
    @DisplayName("Group each issue exactly once by highest severity")
    void shouldGroupIssuesWithoutDuplicates() throws Exception {

        ObjectNode blocker = issue(
                "blocker",
                "OPEN",
                "BLOCKER",
                "LOW"
        );

        ObjectNode high = issue(
                "high",
                "OPEN",
                "HIGH",
                "MEDIUM"
        );

        ObjectNode medium = issue(
                "medium",
                "ACCEPTED",
                "MEDIUM"
        );

        ObjectNode low = issue(
                "low",
                "IN_SANDBOX",
                "LOW"
        );

        ObjectNode info = issue(
                "info",
                "OPEN",
                "INFO"
        );

        ObjectNode unclassified = issue(
                "unclassified",
                "OPEN"
        );

        Path outputFile =
                tempDirectory.resolve("severity-all.txt");

        generator.generateGroupedSeverityReport(

                PROJECT,

                List.of(
                        info,
                        low,
                        unclassified,
                        medium,
                        high,
                        blocker
                ),

                outputFile
        );

        String report = readReport(outputFile);

        assertMetadata(
                report,
                "GROUPED SEVERITY"
        );

        assertEquals(

                6L,

                report.lines()
                        .filter(line ->
                                line.startsWith("ISSUE #")
                        )
                        .count()
        );

        List<String> groups = List.of(
                "BLOCKER",
                "HIGH",
                "MEDIUM",
                "LOW",
                "INFO",
                "UNCLASSIFIED"
        );

        int previousPosition = -1;

        for (String severity : groups) {

            int position = report.indexOf(
                    "SEVERITY GROUP: " + severity
            );

            assertTrue(
                    position > previousPosition,
                    "Incorrect severity group order: " + severity
            );

            previousPosition = position;

            assertMetric(report, severity, 1);
        }

        for (int index = 1; index <= 6; index++) {

            String issueHeader =
                    "ISSUE #%03d".formatted(index);

            assertEquals(

                    1L,

                    report.lines()
                            .filter(issueHeader::equals)
                            .count()
            );
        }

        for (String key : List.of(
                "blocker",
                "high",
                "medium",
                "low",
                "info",
                "unclassified"
        )) {

            String message =
                    "Example issue: " + key;

            assertEquals(

                    1L,

                    report.lines()
                            .filter(message::equals)
                            .count()
            );
        }
    }

    // =====================================================
    // SOURCE CODE
    // =====================================================

    @Test
    @DisplayName("Decode highlighted source and mark issue lines")
    void shouldGenerateReadableSourceCode() throws Exception {

        JsonNode issue = issue(
                "issue-1",
                "OPEN",
                "HIGH"
        );

        Path outputFile =
                tempDirectory.resolve("source.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(issue),
                outputFile
        );

        String report = readReport(outputFile);

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "[Current analyzed snapshot: main]"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                ">>    42 |     if (a < b) {"
                        )
                ),

                () -> assertFalse(
                        report.contains("<span")
                ),

                () -> assertFalse(
                        report.contains("&lt;")
                ),

                () -> assertEquals(
                        37,
                        client.lastFrom
                ),

                () -> assertEquals(
                        47,
                        client.lastTo
                ),

                () -> assertEquals(
                        BRANCH,
                        client.lastBranch
                ),

                () -> assertEquals(
                        PROJECT + ":src/ExampleService.java",
                        client.lastComponent
                )
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "FIXED",
            "REMOVED"
    })
    @DisplayName("Historical issues must not request current source")
    void shouldOmitHistoricalSource(
            String status
    ) throws Exception {

        JsonNode issue = issue(
                "issue-1",
                status,
                "HIGH"
        );

        Path outputFile =
                tempDirectory.resolve("historical.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(issue),
                outputFile
        );

        String report = readReport(outputFile);

        assertAll(

                () -> assertEquals(
                        0,
                        client.sourceRequests
                ),

                () -> assertTrue(
                        report.contains(
                                "Historical issue source is not available."
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Source omitted to avoid misleading output."
                        )
                )
        );
    }

    @Test
    @DisplayName("Source failure does not abort report generation")
    void shouldHandleSourceFailure() throws Exception {

        client.failSourceRequest = true;

        JsonNode issue = issue(
                "issue-1",
                "OPEN",
                "HIGH"
        );

        Path outputFile =
                tempDirectory.resolve("source-error.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(issue),
                outputFile
        );

        assertTrue(

                readReport(outputFile).contains(
                        "Source code unavailable: Synthetic source failure."
                )
        );
    }

    @Test
    @DisplayName("Missing location does not request source code")
    void shouldHandleMissingSourceLocation() throws Exception {

        ObjectNode issue = issue(
                "issue-1",
                "OPEN",
                "HIGH"
        );

        issue.remove("line");
        issue.remove("textRange");

        Path outputFile =
                tempDirectory.resolve("missing-location.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(issue),
                outputFile
        );

        String report = readReport(outputFile);

        assertAll(

                () -> assertEquals(
                        0,
                        client.sourceRequests
                ),

                () -> assertTrue(
                        report.contains(
                                "No specific source location."
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "No valid source code location available."
                        )
                )
        );
    }

    // =====================================================
    // ROOT CAUSE
    // =====================================================

    @Test
    @DisplayName("Root cause takes precedence over other sections")
    void shouldPrioritizeRootCause() throws Exception {

        client.rule.putArray("descriptionSections")

                .addObject()
                .put("key", "introduction")
                .put("content", "<p>Introduction text.</p>");

        ArrayNode sections =
                (ArrayNode) client.rule.get("descriptionSections");

        sections.addObject()
                .put("key", "default")
                .put("content", "<p>Default explanation.</p>");

        sections.addObject()
                .put("key", "root_cause")
                .put("content", "<p>Preferred root cause.</p>");

        Path outputFile =
                tempDirectory.resolve("root-cause.txt");

        generator.generateFullReport(

                PROJECT,

                List.of(
                        issue("issue-1", "OPEN", "HIGH")
                ),

                outputFile
        );

        String report = readReport(outputFile);

        assertAll(

                () -> assertTrue(
                        report.contains("Preferred root cause.")
                ),

                () -> assertFalse(
                        report.contains("Default explanation.")
                ),

                () -> assertFalse(
                        report.contains("Introduction text.")
                )
        );
    }

    @Test
    @DisplayName("Use issue message when rule explanation is missing")
    void shouldUseRootCauseFallback() throws Exception {

        client.rule.remove("descriptionSections");

        Path outputFile =
                tempDirectory.resolve("fallback.txt");

        generator.generateFullReport(

                PROJECT,

                List.of(
                        issue("issue-1", "OPEN", "MEDIUM")
                ),

                outputFile
        );

        String report = readReport(outputFile);

        assertTrue(

                report.contains(
                        "[Fallback: issue message]"
                )
        );
    }

    // =====================================================
    // UTF-8
    // =====================================================

    @Test
    @DisplayName("Preserve Unicode text in UTF-8 reports")
    void shouldPreserveUnicodeText() throws Exception {

        ObjectNode issue = issue(
                "issue-1",
                "OPEN",
                "MEDIUM"
        );

        String message =
                "Δοκιμαστικό μήνυμα — Ελληνικά — 日本語";

        issue.put("message", message);

        Path outputFile =
                tempDirectory.resolve("unicode.txt");

        generator.generateFullReport(
                PROJECT,
                List.of(issue),
                outputFile
        );

        assertTrue(

                readReport(outputFile).contains(message)
        );
    }

    // =====================================================
    // ASSERTION HELPERS
    // =====================================================

    private void assertMetadata(
            String report,
            String reportType
    ) {

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "Application Version : "
                                        + ConsoleMenu.getApplicationVersion()
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Generated At        : "
                                        + GENERATED_AT
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Project             : "
                                        + PROJECT
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Branch              : "
                                        + BRANCH
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Report Type         : "
                                        + reportType
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Issue Scope         : "
                                        + SCOPE
                        )
                )
        );
    }

    private void assertMetric(
            String report,
            String label,
            long expected
    ) {

        String expectedLine =
                "%-30s : %d".formatted(
                        label,
                        expected
                );

        assertTrue(

                report.lines()
                        .anyMatch(expectedLine::equals),

                "Missing metric: " + expectedLine
        );
    }

    private String readReport(
            Path outputFile
    ) throws IOException {

        return Files.readString(
                outputFile,
                StandardCharsets.UTF_8
        );
    }

    // =====================================================
    // SYNTHETIC ISSUE FACTORY
    // =====================================================

    private ObjectNode issue(
            String key,
            String status,
            String... severities
    ) {

        ObjectNode issue =
                MAPPER.createObjectNode();

        issue.put("key", key);

        issue.put("rule", "java:S1000");

        issue.put(
                "component",
                PROJECT + ":src/ExampleService.java"
        );

        issue.put("hash", "synthetic-hash");

        issue.put("issueStatus", status);

        issue.put("severity", "MAJOR");

        issue.put("type", "CODE_SMELL");

        issue.put("line", 42);

        issue.put(
                "message",
                "Example issue: " + key
        );

        ObjectNode range =
                issue.putObject("textRange");

        range.put("startLine", 42);
        range.put("endLine", 42);
        range.put("startOffset", 4);
        range.put("endOffset", 12);

        ArrayNode impacts =
                issue.putArray("impacts");

        for (String severity : severities) {

            impacts.addObject()

                    .put(
                            "softwareQuality",
                            "MAINTAINABILITY"
                    )

                    .put(
                            "severity",
                            severity
                    );
        }

        return issue;
    }

    // =====================================================
    // SONAR CLIENT TEST STUB
    // =====================================================

    private static class TestSonarClient extends SonarClient {

        private final ObjectNode rule;

        private final ArrayNode sources;

        private int ruleRequests;

        private int sourceRequests;

        private int lastFrom;

        private int lastTo;

        private String lastBranch;

        private String lastComponent;

        private boolean failSourceRequest;

        TestSonarClient() {

            super(
                    "https://sonarqube.example.com",
                    "synthetic-test-token"
            );

            rule = MAPPER.createObjectNode();

            rule.put("name", "Example rule");

            rule.putArray("descriptionSections")

                    .addObject()

                    .put("key", "root_cause")

                    .put(
                            "content",
                            "<p>Example root cause.</p>"
                    );

            sources = MAPPER.createArrayNode();

            sources.addObject()

                    .put("line", 41)

                    .put(
                            "code",
                            "    int a = 1;"
                    );

            sources.addObject()

                    .put("line", 42)

                    .put(
                            "code",
                            "    <span>if</span> (a &lt; b) {"
                    );

            sources.addObject()

                    .put("line", 43)

                    .put(
                            "code",
                            "        return;"
                    );
        }

        @Override
        public JsonNode getRule(
                String ruleKey
        ) {

            ruleRequests++;

            return rule.deepCopy();
        }

        @Override
        public JsonNode getSourceLines(
                String component,
                String branch,
                int from,
                int to
        ) throws IOException {

            sourceRequests++;

            lastComponent = component;

            lastBranch = branch;

            lastFrom = from;

            lastTo = to;

            if (failSourceRequest) {

                throw new IOException(
                        "Synthetic source failure."
                );
            }

            return sources.deepCopy();
        }
    }
}