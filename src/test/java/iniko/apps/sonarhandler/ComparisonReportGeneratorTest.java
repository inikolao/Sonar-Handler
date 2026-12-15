package iniko.apps.sonarhandler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class ComparisonReportGeneratorTest {

    private static final ObjectMapper MAPPER =
            new ObjectMapper();

    private static final String PROJECT =
            "example-project";

    private static final String BASELINE =
            "main";

    private static final String TARGET =
            "development";

    private static final int CONTEXT_LINES = 5;

    private static final Instant GENERATED_AT =
            Instant.parse("2026-01-01T12:00:00Z");

    private static final Map<String, String> REPORTS =
            Map.ofEntries(

                    Map.entry(
                            "comparison-summary.txt",
                            "BRANCH COMPARISON SUMMARY"
                    ),

                    Map.entry(
                            "comparison-full.txt",
                            "FULL COMPARISON REPORT"
                    ),

                    Map.entry(
                            "remaining-issues.txt",
                            "REMAINING ISSUES"
                    ),

                    Map.entry(
                            "fixed-in-target.txt",
                            "FIXED IN TARGET"
                    ),

                    Map.entry(
                            "resolved-in-target.txt",
                            "RESOLVED IN TARGET - NOT FIXED"
                    ),

                    Map.entry(
                            "baseline-only-issues.txt",
                            "BASELINE ONLY ISSUES"
                    ),

                    Map.entry(
                            "target-only-issues.txt",
                            "TARGET ONLY ISSUES"
                    ),

                    Map.entry(
                            "status-changed.txt",
                            "STATUS CHANGED ISSUES"
                    ),

                    Map.entry(
                            "ambiguous-matches.txt",
                            "AMBIGUOUS MATCHES"
                    ),

                    Map.entry(
                            "accepted-issues.txt",
                            "ACCEPTED ISSUES - WARNING"
                    ),

                    Map.entry(
                            "sandboxed-issues.txt",
                            "SANDBOXED ISSUES"
                    )
            );

    @TempDir
    Path tempDirectory;

    private TestSonarClient client;

    private IssueComparator comparator;

    private ComparisonReportGenerator generator;

    @BeforeEach
    void setUp() {

        client = new TestSonarClient();

        comparator = new IssueComparator();

        generator = new ComparisonReportGenerator(
                client,
                PROJECT,
                BASELINE,
                TARGET,
                CONTEXT_LINES,
                GENERATED_AT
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

                () -> new ComparisonReportGenerator(
                        client,
                        PROJECT,
                        BASELINE,
                        TARGET,
                        -1,
                        GENERATED_AT
                )
        );
    }

    @Test
    @DisplayName("Reject null generation timestamp")
    void shouldRejectNullTimestamp() {

        assertThrows(

                NullPointerException.class,

                () -> new ComparisonReportGenerator(
                        client,
                        PROJECT,
                        BASELINE,
                        TARGET,
                        CONTEXT_LINES,
                        null
                )
        );
    }

    // =====================================================
    // REPORT GENERATION
    // =====================================================

    @Test
    @DisplayName("Generate exactly eleven comparison reports")
    void shouldGenerateAllReports() throws Exception {

        generate(List.of(), List.of());

        Set<String> actualFiles;

        try (var files = Files.list(tempDirectory)) {

            actualFiles = files

                    .filter(Files::isRegularFile)

                    .map(path ->
                            path.getFileName().toString()
                    )

                    .collect(Collectors.toSet());
        }

        assertEquals(
                REPORTS.keySet(),
                actualFiles
        );
    }

    @Test
    @DisplayName("Create missing output directories")
    void shouldCreateOutputDirectory() throws Exception {

        Path outputDirectory = tempDirectory
                .resolve("comparisons")
                .resolve("main-vs-development");

        var result = comparator.compare(
                List.of(),
                List.of()
        );

        generator.generateReports(
                result,
                outputDirectory
        );

        assertTrue(
                Files.isDirectory(outputDirectory)
        );

        assertTrue(
                Files.isRegularFile(
                        outputDirectory.resolve(
                                "comparison-summary.txt"
                        )
                )
        );
    }

    // =====================================================
    // METADATA
    // =====================================================

    @Test
    @DisplayName("All reports share consistent metadata")
    void shouldPreserveReportMetadata() throws Exception {

        generate(List.of(), List.of());

        for (var entry : REPORTS.entrySet()) {

            String report = readReport(
                    entry.getKey()
            );

            assertMetadata(
                    report,
                    entry.getValue()
            );
        }
    }

    // =====================================================
    // EMPTY COMPARISON
    // =====================================================

    @Test
    @DisplayName("Empty branches produce valid empty reports")
    void shouldGenerateEmptyComparison() throws Exception {

        generate(List.of(), List.of());

        String summary = readReport(
                "comparison-summary.txt"
        );

        assertAll(

                () -> assertMetric(
                        summary,
                        "Baseline total issues",
                        0
                ),

                () -> assertMetric(
                        summary,
                        "Target total issues",
                        0
                ),

                () -> assertMetric(
                        summary,
                        "Matched issue pairs",
                        0
                ),

                () -> assertMetric(
                        summary,
                        "Total comparison entries",
                        0
                ),

                () -> assertMetric(
                        summary,
                        "Accepted in baseline",
                        0
                ),

                () -> assertMetric(
                        summary,
                        "Accepted in target",
                        0
                )
        );

        for (String filename : REPORTS.keySet()) {

            if (filename.equals(
                    "comparison-summary.txt"
            )) {
                continue;
            }

            String report = readReport(filename);

            assertMetric(
                    report,
                    "Total comparison entries",
                    0
            );

            assertEquals(
                    0,
                    countEntries(report)
            );
        }

        assertEquals(0, client.ruleRequests);

        assertTrue(client.sourceRequests.isEmpty());
    }

    // =====================================================
    // REMAINING ISSUES
    // =====================================================

    @Test
    @DisplayName("Remaining issues appear in remaining report")
    void shouldGenerateRemainingIssues() throws Exception {

        generate(

                List.of(
                        issue("baseline-1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(
                        issue("target-1", "OPEN", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "remaining-issues.txt"
        );

        assertAll(

                () -> assertMetric(
                        report,
                        "Total comparison entries",
                        1
                ),

                () -> assertTrue(
                        report.contains(
                                "Classification: REMAINING"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Match Confidence: HIGH"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Baseline Status: OPEN"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Target Status: OPEN"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Issue Key: baseline-1"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Issue Key: target-1"
                        )
                )
        );

        assertReportCount(
                "fixed-in-target.txt",
                0
        );
    }

    // =====================================================
    // FIXED ISSUES
    // =====================================================

    @Test
    @DisplayName("Confirmed fixed issue appears in fixed report")
    void shouldGenerateFixedIssues() throws Exception {

        generate(

                List.of(
                        issue("baseline-1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(
                        issue("target-1", "FIXED", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "fixed-in-target.txt"
        );

        assertAll(

                () -> assertMetric(
                        report,
                        "Total comparison entries",
                        1
                ),

                () -> assertTrue(
                        report.contains(
                                "Classification: FIXED_IN_TARGET"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Target Status: FIXED"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "RESULT: REPORTED AS FIXED BY SONARQUBE."
                        )
                )
        );

        assertReportCount(
                "remaining-issues.txt",
                0
        );

        assertReportCount(
                "status-changed.txt",
                1
        );
    }

    @Test
    @DisplayName("Already fixed issues are not newly fixed")
    void shouldNotCountAlreadyFixedIssues() throws Exception {

        generate(

                List.of(
                        issue("baseline-1", "FIXED", "HIGH", "hash-1")
                ),

                List.of(
                        issue("target-1", "FIXED", "HIGH", "hash-1")
                )
        );

        assertMetric(

                readReport("comparison-summary.txt"),

                "ALREADY_FIXED",

                1
        );

        assertReportCount(
                "fixed-in-target.txt",
                0
        );

        assertTrue(
                client.sourceRequests.isEmpty()
        );
    }

    // =====================================================
    // ACCEPTED ISSUES
    // =====================================================

    @Test
    @DisplayName("Accepted target issue is not a fixed issue")
    void shouldReportAcceptedTargetIssue() throws Exception {

        generate(

                List.of(
                        issue("baseline-1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(
                        issue("target-1", "ACCEPTED", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "accepted-issues.txt"
        );

        assertAll(

                () -> assertMetric(
                        report,
                        "Accepted warning entries",
                        1
                ),

                () -> assertTrue(
                        report.contains(
                                "Classification: ACCEPTED_IN_TARGET"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "!!! ACCEPTED ISSUE DETECTED !!!"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "ACCEPTED IN TARGET: development"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "ACCEPTANCE DOES NOT IMPLY CORRECTION."
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Comparison Severity: HIGH"
                        )
                )
        );

        assertReportCount(
                "fixed-in-target.txt",
                0
        );

        assertReportCount(
                "resolved-in-target.txt",
                1
        );
    }

    @Test
    @DisplayName("Accepted baseline issue remains visible")
    void shouldReportAcceptedBaselineIssue() throws Exception {

        generate(

                List.of(
                        issue("baseline-1", "ACCEPTED", "MEDIUM", "hash-1")
                ),

                List.of(
                        issue("target-1", "OPEN", "MEDIUM", "hash-1")
                )
        );

        String report = readReport(
                "accepted-issues.txt"
        );

        assertTrue(
                report.contains(
                        "Classification: ACCEPTED_IN_BASELINE"
                )
        );

        assertTrue(
                report.contains(
                        "ACCEPTED IN BASELINE: main"
                )
        );

        String summary = readReport(
                "comparison-summary.txt"
        );

        assertMetric(
                summary,
                "Baseline accepted / Target unresolved",
                1
        );

        assertReportCount(
                "fixed-in-target.txt",
                0
        );
    }

    @Test
    @DisplayName("Calculate accepted issue statistics")
    void shouldCalculateAcceptedStatistics() throws Exception {

        generate(

                List.of(

                        issue("b1", "ACCEPTED", "HIGH", "hash-1"),

                        issue("b2", "OPEN", "HIGH", "hash-2"),

                        issue("b3", "ACCEPTED", "HIGH", "hash-3")
                ),

                List.of(

                        issue("t1", "OPEN", "HIGH", "hash-1"),

                        issue("t2", "ACCEPTED", "HIGH", "hash-2"),

                        issue("t3", "ACCEPTED", "HIGH", "hash-3")
                )
        );

        String summary = readReport(
                "comparison-summary.txt"
        );

        assertAll(

                () -> assertMetric(
                        summary,
                        "Accepted in baseline",
                        2
                ),

                () -> assertMetric(
                        summary,
                        "Accepted in target",
                        2
                ),

                () -> assertMetric(
                        summary,
                        "Accepted in both",
                        1
                ),

                () -> assertMetric(
                        summary,
                        "Baseline accepted / Target unresolved",
                        1
                ),

                () -> assertMetric(
                        summary,
                        "Baseline unresolved / Target accepted",
                        1
                ),

                () -> assertMetric(
                        summary,
                        "Entries with accepted warnings",
                        3
                ),

                () -> assertTrue(
                        summary.contains(
                                "IMPORTANT: ACCEPTANCE IS NOT CORRECTION."
                        )
                )
        );

        assertReportCount(
                "accepted-issues.txt",
                3
        );
    }

    // =====================================================
    // RESOLVED BUT NOT FIXED
    // =====================================================

    @Test
    @DisplayName("False-positive issue is resolved but not fixed")
    void shouldReportFalsePositiveIssue() throws Exception {

        generate(

                List.of(
                        issue("b1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(
                        issue("t1", "FALSE_POSITIVE", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "resolved-in-target.txt"
        );

        assertTrue(
                report.contains(
                        "Classification: RESOLVED_IN_TARGET"
                )
        );

        assertTrue(
                report.contains(
                        "Target Status: FALSE_POSITIVE"
                )
        );

        assertReportCount(
                "fixed-in-target.txt",
                0
        );
    }

    // =====================================================
    // SANDBOXED ISSUES
    // =====================================================

    @Test
    @DisplayName("Sandboxed issue remains unresolved")
    void shouldReportSandboxedIssues() throws Exception {

        generate(

                List.of(
                        issue("b1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(
                        issue("t1", "IN_SANDBOX", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "sandboxed-issues.txt"
        );

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "!!! SANDBOXED ISSUE DETECTED !!!"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Classification: REMAINING"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Target Status: IN_SANDBOX"
                        )
                )
        );

        assertMetric(

                readReport("comparison-summary.txt"),

                "Target sandboxed issues",

                1
        );

        assertReportCount(
                "remaining-issues.txt",
                1
        );

        assertReportCount(
                "status-changed.txt",
                1
        );

        assertReportCount(
                "fixed-in-target.txt",
                0
        );
    }

    // =====================================================
    // UNMATCHED ISSUES
    // =====================================================

    @Test
    @DisplayName("Missing target issue is not proof of correction")
    void shouldReportBaselineOnlyIssue() throws Exception {

        generate(

                List.of(
                        issue("b1", "OPEN", "HIGH", "hash-1")
                ),

                List.of()
        );

        String report = readReport(
                "baseline-only-issues.txt"
        );

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "Classification: BASELINE_ONLY"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Target Status: NOT_FOUND"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "FIX STATUS CANNOT BE VERIFIED."
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "No confirmed matching issue."
                        )
                )
        );

        assertReportCount(
                "fixed-in-target.txt",
                0
        );
    }

    @Test
    @DisplayName("Target-only issue is not necessarily new")
    void shouldReportTargetOnlyIssue() throws Exception {

        generate(

                List.of(),

                List.of(
                        issue("t1", "OPEN", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "target-only-issues.txt"
        );

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "Classification: TARGET_ONLY"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Baseline Status: NOT_FOUND"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "THIS IS NOT NECESSARILY A NEW ISSUE."
                        )
                )
        );
    }

    // =====================================================
    // AMBIGUOUS MATCHES
    // =====================================================

    @Test
    @DisplayName("Ambiguous matches require manual review")
    void shouldReportAmbiguousMatches() throws Exception {

        generate(

                List.of(
                        issue("b1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(

                        issue("t1", "OPEN", "HIGH", "hash-1"),

                        issue("t2", "ACCEPTED", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "ambiguous-matches.txt"
        );

        assertAll(

                () -> assertMetric(
                        report,
                        "Total comparison entries",
                        3
                ),

                () -> assertTrue(
                        report.contains(
                                "!!! AMBIGUOUS MATCH - MANUAL REVIEW REQUIRED !!!"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "POSSIBLE TARGET MATCHES"
                        )
                ),

                () -> assertMetric(
                        report,
                        "Candidate count",
                        2
                ),

                () -> assertTrue(
                        report.contains(
                                "Candidate #1"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Candidate #2"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "!!! CANDIDATE STATUS IS ACCEPTED !!!"
                        )
                )
        );

        assertReportCount(
                "fixed-in-target.txt",
                0
        );
    }

    // =====================================================
    // MEDIUM CONFIDENCE
    // =====================================================

    @Test
    @DisplayName("Medium confidence does not confirm correction")
    void shouldWarnAboutMediumConfidence() throws Exception {

        ObjectNode baseline =
                issue("b1", "OPEN", "HIGH", "hash-1");

        ObjectNode target =
                issue("t1", "FIXED", "HIGH", "hash-1");

        ObjectNode range =
                (ObjectNode) target.get("textRange");

        range.put("startOffset", 10);

        range.put("endOffset", 20);

        generate(
                List.of(baseline),
                List.of(target)
        );

        String report = readReport(
                "status-changed.txt"
        );

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "Match Confidence: MEDIUM"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "!!! MEDIUM CONFIDENCE MATCH !!!"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "The correspondence requires caution."
                        )
                )
        );

        assertReportCount(
                "fixed-in-target.txt",
                0
        );
    }

    // =====================================================
    // STATUS CHANGES
    // =====================================================

    @Test
    @DisplayName("Status changes are reported independently")
    void shouldReportStatusChanges() throws Exception {

        generate(

                List.of(

                        issue("b1", "OPEN", "HIGH", "hash-1"),

                        issue("b2", "OPEN", "HIGH", "hash-2"),

                        issue("b3", "OPEN", "HIGH", "hash-3")
                ),

                List.of(

                        issue("t1", "FIXED", "HIGH", "hash-1"),

                        issue("t2", "IN_SANDBOX", "HIGH", "hash-2"),

                        issue("t3", "OPEN", "HIGH", "hash-3")
                )
        );

        String report = readReport(
                "status-changed.txt"
        );

        assertEquals(
                2,
                countEntries(report)
        );

        assertTrue(
                report.contains(
                        "Classification: FIXED_IN_TARGET"
                )
        );

        assertTrue(
                report.contains(
                        "Classification: REMAINING"
                )
        );

        assertFalse(
                report.contains(
                        "Issue Key: b3"
                )
        );
    }

    // =====================================================
    // SUMMARY STATISTICS
    // =====================================================

    @Test
    @DisplayName("Summary statistics remain consistent")
    void shouldGenerateConsistentSummary() throws Exception {

        ObjectNode baselineOnly =
                issue("b4", "OPEN", "LOW", "hash-4");

        baselineOnly.put("rule", "java:S2000");

        ObjectNode targetOnly =
                issue("t4", "OPEN", "LOW", "hash-5");

        targetOnly.put("rule", "java:S3000");

        generate(

                List.of(

                        issue("b1", "OPEN", "HIGH", "hash-1"),

                        issue("b2", "OPEN", "HIGH", "hash-2"),

                        issue("b3", "ACCEPTED", "MEDIUM", "hash-3"),

                        baselineOnly
                ),

                List.of(

                        issue("t1", "OPEN", "HIGH", "hash-1"),

                        issue("t2", "FIXED", "HIGH", "hash-2"),

                        issue("t3", "OPEN", "MEDIUM", "hash-3"),

                        targetOnly
                )
        );

        String summary = readReport(
                "comparison-summary.txt"
        );

        assertAll(

                () -> assertMetric(
                        summary,
                        "Baseline total issues",
                        4
                ),

                () -> assertMetric(
                        summary,
                        "Target total issues",
                        4
                ),

                () -> assertMetric(
                        summary,
                        "Matched issue pairs",
                        3
                ),

                () -> assertMetric(
                        summary,
                        "Unmatched baseline issues",
                        1
                ),

                () -> assertMetric(
                        summary,
                        "Unmatched target issues",
                        1
                ),

                () -> assertMetric(
                        summary,
                        "Total comparison entries",
                        5
                ),

                () -> assertMetric(
                        summary,
                        "REMAINING",
                        1
                ),

                () -> assertMetric(
                        summary,
                        "FIXED_IN_TARGET",
                        1
                ),

                () -> assertMetric(
                        summary,
                        "ACCEPTED_IN_BASELINE",
                        1
                ),

                () -> assertMetric(
                        summary,
                        "BASELINE_ONLY",
                        1
                ),

                () -> assertMetric(
                        summary,
                        "TARGET_ONLY",
                        1
                )
        );

        assertReportCount(
                "comparison-full.txt",
                5
        );
    }

    // =====================================================
    // SEVERITY GROUPING
    // =====================================================

    @Test
    @DisplayName("Group entries from blocker to unclassified")
    void shouldGroupEntriesBySeverity() throws Exception {

        List<String> severities = List.of(

                "INFO",

                "LOW",

                "MEDIUM",

                "HIGH",

                "BLOCKER",

                "UNCLASSIFIED"
        );

        List<JsonNode> baseline = new ArrayList<>();

        List<JsonNode> target = new ArrayList<>();

        for (String severity : severities) {

            baseline.add(

                    issue(
                            "b-" + severity,
                            "OPEN",
                            severity,
                            "hash-" + severity
                    )
            );

            target.add(

                    issue(
                            "t-" + severity,
                            "OPEN",
                            severity,
                            "hash-" + severity
                    )
            );
        }

        generate(baseline, target);

        String report = readReport(
                "comparison-full.txt"
        );

        assertEquals(
                6,
                countEntries(report)
        );

        int previousPosition = -1;

        for (String severity : List.of(

                "BLOCKER",

                "HIGH",

                "MEDIUM",

                "LOW",

                "INFO",

                "UNCLASSIFIED"
        )) {

            int position = report.indexOf(
                    "SEVERITY GROUP: " + severity
            );

            assertTrue(
                    position > previousPosition,
                    "Incorrect severity group order: " + severity
            );

            previousPosition = position;

            assertTrue(
                    report.contains(
                            "Comparison Severity: " + severity
                    )
            );
        }

        for (int index = 1; index <= 6; index++) {

            String header =
                    "COMPARISON ENTRY #%04d".formatted(index);

            assertEquals(

                    1L,

                    report.lines()
                            .filter(header::equals)
                            .count()
            );
        }
    }

    // =====================================================
    // SOURCE CODE
    // =====================================================

    @Test
    @DisplayName("Retrieve source from the correct branches")
    void shouldRetrieveBranchSpecificSource() throws Exception {

        generate(

                List.of(
                        issue("b1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(
                        issue("t1", "OPEN", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "comparison-full.txt"
        );

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "[Current analyzed snapshot: main]"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "[Current analyzed snapshot: development]"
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
                )
        );

        assertTrue(

                client.sourceRequests.stream()

                        .anyMatch(request ->
                                request.branch().equals(BASELINE)
                        )
        );

        assertTrue(

                client.sourceRequests.stream()

                        .anyMatch(request ->
                                request.branch().equals(TARGET)
                        )
        );

        for (SourceRequest request : client.sourceRequests) {

            assertEquals(
                    37,
                    request.from()
            );

            assertEquals(
                    47,
                    request.to()
            );

            assertEquals(

                    PROJECT + ":src/ExampleService.java",

                    request.component()
            );
        }
    }

    @Test
    @DisplayName("Do not display current source for historical issues")
    void shouldOmitHistoricalSource() throws Exception {

        generate(

                List.of(
                        issue("b1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(
                        issue("t1", "FIXED", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "fixed-in-target.txt"
        );

        assertTrue(
                report.contains(
                        "Source omitted to avoid misleading output."
                )
        );

        assertFalse(

                client.sourceRequests.stream()

                        .anyMatch(request ->
                                request.branch().equals(TARGET)
                        )
        );

        assertFalse(
                client.sourceRequests.isEmpty()
        );
    }

    @Test
    @DisplayName("Source failure does not abort comparison reports")
    void shouldHandleSourceFailure() throws Exception {

        client.failSourceRequest = true;

        generate(

                List.of(
                        issue("b1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(
                        issue("t1", "OPEN", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "comparison-full.txt"
        );

        assertTrue(
                report.contains(
                        "Source code unavailable: Synthetic source failure."
                )
        );

        assertReportCount(
                "remaining-issues.txt",
                1
        );
    }

    // =====================================================
    // RULE INFORMATION
    // =====================================================

    @Test
    @DisplayName("Include rule information and root cause")
    void shouldIncludeRuleInformation() throws Exception {

        generate(

                List.of(
                        issue("b1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(
                        issue("t1", "OPEN", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "comparison-full.txt"
        );

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "Rule: java:S1000"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Title: Example rule"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Root Cause:"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Example root cause."
                        )
                )
        );
    }

    @Test
    @DisplayName("Rule retrieval failure uses issue message fallback")
    void shouldHandleRuleFailure() throws Exception {

        client.failRuleRequest = true;

        generate(

                List.of(
                        issue("b1", "OPEN", "HIGH", "hash-1")
                ),

                List.of(
                        issue("t1", "OPEN", "HIGH", "hash-1")
                )
        );

        String report = readReport(
                "comparison-full.txt"
        );

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "Rule information unavailable: Synthetic rule failure."
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "[Fallback: issue message]"
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Example issue: b1"
                        )
                )
        );
    }

    // =====================================================
    // UTF-8
    // =====================================================

    @Test
    @DisplayName("Preserve Unicode issue messages")
    void shouldPreserveUnicodeText() throws Exception {

        ObjectNode baseline =
                issue("b1", "OPEN", "HIGH", "hash-1");

        ObjectNode target =
                issue("t1", "OPEN", "HIGH", "hash-1");

        String message =
                "Δοκιμαστικό μήνυμα — Ελληνικά — 日本語";

        baseline.put("message", message);

        target.put("message", message);

        generate(
                List.of(baseline),
                List.of(target)
        );

        assertTrue(

                readReport("comparison-full.txt")

                        .contains(message)
        );
    }

    // =====================================================
    // GENERATION HELPERS
    // =====================================================

    private void generate(

            List<JsonNode> baseline,

            List<JsonNode> target

    ) throws IOException, InterruptedException {

        var result = comparator.compare(
                baseline,
                target
        );

        generator.generateReports(
                result,
                tempDirectory
        );
    }

    private String readReport(
            String filename
    ) throws IOException {

        return Files.readString(

                tempDirectory.resolve(filename),

                StandardCharsets.UTF_8
        );
    }

    private long countEntries(String report) {

        return report.lines()

                .filter(line ->
                        line.startsWith(
                                "COMPARISON ENTRY #"
                        )
                )

                .count();
    }

    private void assertReportCount(

            String filename,

            long expected

    ) throws IOException {

        String report = readReport(filename);

        assertMetric(

                report,

                "Total comparison entries",

                expected
        );

        assertEquals(

                expected,

                countEntries(report),

                filename
        );
    }

    private void assertMetric(

            String report,

            String label,

            long expected

    ) {

        String expectedLine =
                "%-45s : %d".formatted(
                        label,
                        expected
                );

        assertTrue(

                report.lines()
                        .anyMatch(expectedLine::equals),

                "Missing metric: " + expectedLine
        );
    }

    private void assertMetadata(

            String report,

            String title

    ) {

        assertAll(

                () -> assertTrue(
                        report.contains(
                                "SONARHANDLER - " + title
                        )
                ),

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
                                "Baseline Branch     : "
                                        + BASELINE
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Target Branch       : "
                                        + TARGET
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Report Type         : "
                                        + title
                        )
                ),

                () -> assertTrue(
                        report.contains(
                                "Issue Scope         : ALL AVAILABLE STATUSES"
                        )
                )
        );
    }

    // =====================================================
    // SYNTHETIC ISSUE FACTORY
    // =====================================================

    private ObjectNode issue(

            String key,

            String status,

            String severity,

            String hash

    ) {

        ObjectNode issue =
                MAPPER.createObjectNode();

        issue.put("key", key);

        issue.put("rule", "java:S1000");

        issue.put(
                "component",
                PROJECT + ":src/ExampleService.java"
        );

        issue.put("hash", hash);

        issue.put("issueStatus", status);

        issue.put("severity", "MAJOR");

        issue.put("type", "CODE_SMELL");

        issue.put("line", 42);

        issue.put(
                "message",
                "Example issue: " + key
        );

        switch (status) {

            case "FIXED" -> issue.put(
                    "resolution",
                    "FIXED"
            );

            case "ACCEPTED" -> issue.put(
                    "resolution",
                    "WONTFIX"
            );

            case "FALSE_POSITIVE" -> issue.put(
                    "resolution",
                    "FALSE-POSITIVE"
            );

            default -> {
            }
        }

        ObjectNode range =
                issue.putObject("textRange");

        range.put("startLine", 42);

        range.put("endLine", 42);

        range.put("startOffset", 4);

        range.put("endOffset", 12);

        ArrayNode impacts =
                issue.putArray("impacts");

        if (!"UNCLASSIFIED".equals(severity)) {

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
    // SOURCE REQUEST RECORD
    // =====================================================

    private record SourceRequest(

            String component,

            String branch,

            int from,

            int to

    ) {
    }

    // =====================================================
    // SONAR CLIENT TEST STUB
    // =====================================================

    private static class TestSonarClient extends SonarClient {

        private final ObjectNode rule;

        private final ArrayNode sources;

        private final List<SourceRequest> sourceRequests =
                new ArrayList<>();

        private int ruleRequests;

        private boolean failRuleRequest;

        private boolean failSourceRequest;

        TestSonarClient() {

            super(

                    "https://sonarqube.example.com",

                    "synthetic-test-token"
            );

            rule = MAPPER.createObjectNode();

            rule.put(
                    "name",
                    "Example rule"
            );

            rule.putArray("descriptionSections")

                    .addObject()

                    .put(
                            "key",
                            "root_cause"
                    )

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

        ) throws IOException {

            ruleRequests++;

            if (failRuleRequest) {

                throw new IOException(
                        "Synthetic rule failure."
                );
            }

            return rule.deepCopy();
        }

        @Override
        public JsonNode getSourceLines(

                String component,

                String branch,

                int from,

                int to

        ) throws IOException {

            sourceRequests.add(

                    new SourceRequest(
                            component,
                            branch,
                            from,
                            to
                    )
            );

            if (failSourceRequest) {

                throw new IOException(
                        "Synthetic source failure."
                );
            }

            return sources.deepCopy();
        }
    }
}