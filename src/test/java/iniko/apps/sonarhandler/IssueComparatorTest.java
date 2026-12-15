package iniko.apps.sonarhandler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

import static iniko.apps.sonarhandler.IssueComparator.Classification.*;
import static iniko.apps.sonarhandler.IssueComparator.MatchConfidence.*;
import static iniko.apps.sonarhandler.IssueComparator.MatchMethod.*;

class IssueComparatorTest {

    private static final ObjectMapper MAPPER =
            new ObjectMapper();

    private IssueComparator comparator;

    @BeforeEach
    void setUp() {

        comparator = new IssueComparator();
    }

    // =====================================================
    // STATUS CLASSIFICATION
    // =====================================================

    @ParameterizedTest
    @CsvSource({
            "OPEN, OPEN, REMAINING",
            "OPEN, FIXED, FIXED_IN_TARGET",
            "FIXED, FIXED, ALREADY_FIXED",
            "ACCEPTED, OPEN, ACCEPTED_IN_BASELINE",
            "OPEN, ACCEPTED, ACCEPTED_IN_TARGET",
            "ACCEPTED, ACCEPTED, ACCEPTED_IN_BOTH",
            "OPEN, IN_SANDBOX, REMAINING",
            "IN_SANDBOX, OPEN, REMAINING",
            "IN_SANDBOX, IN_SANDBOX, REMAINING",
            "IN_SANDBOX, FIXED, FIXED_IN_TARGET",
            "OPEN, FALSE_POSITIVE, RESOLVED_IN_TARGET",
            "OPEN, REMOVED, RESOLVED_IN_TARGET",
            "FIXED, OPEN, STATUS_CHANGED",
            "FALSE_POSITIVE, FALSE_POSITIVE, UNCHANGED"
    })
    @DisplayName("Classify matched issues by status")
    void shouldClassifyMatchedIssues(
            String baselineStatus,
            String targetStatus,
            IssueComparator.Classification expected
    ) {

        JsonNode baseline =
                issue("baseline-1", baselineStatus);

        JsonNode target =
                issue("target-1", targetStatus);

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertEquals(1, result.matchedCount());

        assertEquals(1, result.entries().size());

        var entry = result.entries().getFirst();

        assertAll(

                () -> assertEquals(
                        expected,
                        entry.classification()
                ),

                () -> assertEquals(
                        HIGH,
                        entry.confidence()
                ),

                () -> assertEquals(
                        RULE_COMPONENT_HASH_OFFSETS,
                        entry.matchMethod()
                ),

                () -> assertEquals(
                        baselineStatus,
                        entry.baselineStatus()
                ),

                () -> assertEquals(
                        targetStatus,
                        entry.targetStatus()
                )
        );
    }

    // =====================================================
    // HIGH CONFIDENCE MATCHING
    // =====================================================

    @Test
    @DisplayName("Match identical fingerprints with different keys")
    void shouldMatchDifferentIssueKeys() {

        JsonNode baseline =
                issue("baseline-uuid", "OPEN");

        JsonNode target =
                issue("target-uuid", "OPEN");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertEquals(1, result.matchedCount());

        var entry = result.entries().getFirst();

        assertAll(

                () -> assertEquals(
                        REMAINING,
                        entry.classification()
                ),

                () -> assertEquals(
                        HIGH,
                        entry.confidence()
                ),

                () -> assertEquals(
                        RULE_COMPONENT_HASH_OFFSETS,
                        entry.matchMethod()
                ),

                () -> assertEquals(
                        baseline,
                        entry.baselineIssue()
                ),

                () -> assertEquals(
                        target,
                        entry.targetIssue()
                )
        );
    }

    @Test
    @DisplayName("Line number changes do not prevent fingerprint matching")
    void shouldMatchAfterLineNumberChanges() {

        ObjectNode baseline =
                issue("baseline-1", "OPEN");

        ObjectNode target =
                issue("target-1", "OPEN");

        target.put("line", 150);

        ObjectNode range =
                (ObjectNode) target.get("textRange");

        range.put("startLine", 150);
        range.put("endLine", 150);

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertEquals(1, result.matchedCount());

        assertEquals(
                HIGH,
                result.entries().getFirst().confidence()
        );
    }

    // =====================================================
    // MEDIUM CONFIDENCE MATCHING
    // =====================================================

    @Test
    @DisplayName("Use secondary fingerprint when offsets change")
    void shouldMatchWithMediumConfidence() {

        ObjectNode baseline =
                issue("baseline-1", "OPEN");

        ObjectNode target =
                issue("target-1", "OPEN");

        ObjectNode range =
                (ObjectNode) target.get("textRange");

        range.put("startOffset", 10);
        range.put("endOffset", 20);

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertEquals(1, result.matchedCount());

        var entry = result.entries().getFirst();

        assertAll(

                () -> assertEquals(
                        REMAINING,
                        entry.classification()
                ),

                () -> assertEquals(
                        MEDIUM,
                        entry.confidence()
                ),

                () -> assertEquals(
                        RULE_COMPONENT_HASH,
                        entry.matchMethod()
                )
        );
    }

    @Test
    @DisplayName("Medium confidence must not confirm a fixed issue")
    void shouldNotConfirmFixedWithMediumConfidence() {

        ObjectNode baseline =
                issue("baseline-1", "OPEN");

        ObjectNode target =
                issue("target-1", "FIXED");

        ObjectNode range =
                (ObjectNode) target.get("textRange");

        range.put("startOffset", 15);
        range.put("endOffset", 25);

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        var entry = result.entries().getFirst();

        assertAll(

                () -> assertEquals(
                        MEDIUM,
                        entry.confidence()
                ),

                () -> assertEquals(
                        STATUS_CHANGED,
                        entry.classification()
                ),

                () -> assertEquals(
                        0,
                        result.count(FIXED_IN_TARGET)
                )
        );
    }

    @Test
    @DisplayName("Missing offsets permit only secondary matching")
    void shouldUseSecondaryFingerprintWithoutOffsets() {

        ObjectNode baseline =
                issue("baseline-1", "OPEN");

        ObjectNode target =
                issue("target-1", "OPEN");

        target.remove("textRange");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertEquals(1, result.matchedCount());

        assertEquals(
                MEDIUM,
                result.entries().getFirst().confidence()
        );
    }

    // =====================================================
    // AMBIGUOUS MATCHING
    // =====================================================

    @Test
    @DisplayName("Multiple identical candidates remain ambiguous")
    void shouldDetectAmbiguousMatches() {

        JsonNode baseline =
                issue("baseline-1", "OPEN");

        JsonNode target1 =
                issue("target-1", "OPEN");

        JsonNode target2 =
                issue("target-2", "OPEN");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target1, target2)
        );

        assertAll(

                () -> assertEquals(
                        0,
                        result.matchedCount()
                ),

                () -> assertEquals(
                        3,
                        result.count(AMBIGUOUS)
                ),

                () -> assertEquals(
                        0,
                        result.count(FIXED_IN_TARGET)
                )
        );

        var baselineEntry = result.entries()
                .stream()
                .filter(entry ->
                        entry.baselineIssue() != null
                )
                .findFirst()
                .orElseThrow();

        assertAll(

                () -> assertEquals(
                        LOW,
                        baselineEntry.confidence()
                ),

                () -> assertEquals(
                        2,
                        baselineEntry.candidates().size()
                ),

                () -> assertNull(
                        baselineEntry.targetIssue()
                ),

                () -> assertEquals(
                        RULE_COMPONENT_HASH,
                        baselineEntry.matchMethod()
                )
        );
    }

    @Test
    @DisplayName("Missing hash must not produce a confirmed match")
    void shouldNotConfirmMatchWithoutHash() {

        ObjectNode baseline =
                issue("baseline-1", "OPEN");

        ObjectNode target =
                issue("target-1", "FIXED");

        baseline.remove("hash");
        target.remove("hash");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertAll(

                () -> assertEquals(
                        0,
                        result.matchedCount()
                ),

                () -> assertEquals(
                        2,
                        result.count(AMBIGUOUS)
                ),

                () -> assertEquals(
                        0,
                        result.count(FIXED_IN_TARGET)
                )
        );

        var entry = result.entries()
                .stream()
                .filter(value ->
                        value.baselineIssue() != null
                )
                .findFirst()
                .orElseThrow();

        assertEquals(
                RULE_COMPONENT_MESSAGE,
                entry.matchMethod()
        );
    }

    // =====================================================
    // UNMATCHED ISSUES
    // =====================================================

    @Test
    @DisplayName("Missing target issue must not be classified as fixed")
    void shouldClassifyBaselineOnlyIssue() {

        JsonNode baseline =
                issue("baseline-1", "OPEN");

        var result = comparator.compare(
                List.of(baseline),
                List.of()
        );

        assertAll(

                () -> assertEquals(
                        1,
                        result.count(BASELINE_ONLY)
                ),

                () -> assertEquals(
                        0,
                        result.count(FIXED_IN_TARGET)
                ),

                () -> assertEquals(
                        0,
                        result.matchedCount()
                ),

                () -> assertEquals(
                        "NOT_FOUND",
                        result.entries()
                                .getFirst()
                                .targetStatus()
                )
        );
    }

    @Test
    @DisplayName("Classify issue existing only in target")
    void shouldClassifyTargetOnlyIssue() {

        JsonNode target =
                issue("target-1", "OPEN");

        var result = comparator.compare(
                List.of(),
                List.of(target)
        );

        assertAll(

                () -> assertEquals(
                        1,
                        result.count(TARGET_ONLY)
                ),

                () -> assertEquals(
                        0,
                        result.matchedCount()
                ),

                () -> assertEquals(
                        "NOT_FOUND",
                        result.entries()
                                .getFirst()
                                .baselineStatus()
                )
        );
    }

    // =====================================================
    // FINGERPRINT ISOLATION
    // =====================================================

    @Test
    @DisplayName("Identical hashes with different rules must not match")
    void shouldNotMatchDifferentRules() {

        ObjectNode baseline =
                issue("baseline-1", "OPEN");

        ObjectNode target =
                issue("target-1", "OPEN");

        target.put("rule", "java:S9999");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertAll(

                () -> assertEquals(
                        0,
                        result.matchedCount()
                ),

                () -> assertEquals(
                        1,
                        result.count(BASELINE_ONLY)
                ),

                () -> assertEquals(
                        1,
                        result.count(TARGET_ONLY)
                ),

                () -> assertEquals(
                        0,
                        result.count(AMBIGUOUS)
                )
        );
    }

    @Test
    @DisplayName("Identical fingerprints in different files must not match")
    void shouldNotMatchDifferentComponents() {

        ObjectNode baseline =
                issue("baseline-1", "OPEN");

        ObjectNode target =
                issue("target-1", "OPEN");

        target.put(
                "component",
                "example-project:src/OtherService.java"
        );

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertAll(

                () -> assertEquals(
                        0,
                        result.matchedCount()
                ),

                () -> assertEquals(
                        1,
                        result.count(BASELINE_ONLY)
                ),

                () -> assertEquals(
                        1,
                        result.count(TARGET_ONLY)
                )
        );
    }

    // =====================================================
    // ACCEPTED ISSUES
    // =====================================================

    @Test
    @DisplayName("Accepted issue must not be counted as fixed")
    void shouldWarnAboutAcceptedIssues() {

        JsonNode baseline =
                issue("baseline-1", "OPEN");

        JsonNode target =
                issue("target-1", "ACCEPTED");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertAll(

                () -> assertEquals(
                        1,
                        result.count(ACCEPTED_IN_TARGET)
                ),

                () -> assertEquals(
                        1,
                        result.acceptedEntries().size()
                ),

                () -> assertEquals(
                        0,
                        result.count(FIXED_IN_TARGET)
                ),

                () -> assertTrue(
                        result.entries()
                                .getFirst()
                                .hasAcceptedWarning()
                )
        );
    }

    @Test
    @DisplayName("Accepted baseline issue remains visible in comparison")
    void shouldWarnAboutAcceptedBaseline() {

        JsonNode baseline =
                issue("baseline-1", "ACCEPTED");

        JsonNode target =
                issue("target-1", "OPEN");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertEquals(
                1,
                result.count(ACCEPTED_IN_BASELINE)
        );

        assertEquals(
                1,
                result.acceptedEntries().size()
        );
    }

    @Test
    @DisplayName("Accepted ambiguous candidate must produce warning")
    void shouldWarnAboutAcceptedCandidate() {

        JsonNode baseline =
                issue("baseline-1", "OPEN");

        JsonNode target1 =
                issue("target-1", "ACCEPTED");

        JsonNode target2 =
                issue("target-2", "OPEN");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target1, target2)
        );

        var entry = result.entries()
                .stream()
                .filter(value ->
                        value.baselineIssue() != null
                )
                .findFirst()
                .orElseThrow();

        assertEquals(
                AMBIGUOUS,
                entry.classification()
        );

        assertTrue(entry.hasAcceptedWarning());
    }

    // =====================================================
    // SANDBOXED ISSUES
    // =====================================================

    @Test
    @DisplayName("Sandboxed issue remains unresolved")
    void shouldDetectSandboxedIssue() {

        JsonNode baseline =
                issue("baseline-1", "OPEN");

        JsonNode target =
                issue("target-1", "IN_SANDBOX");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertAll(

                () -> assertEquals(
                        1,
                        result.count(REMAINING)
                ),

                () -> assertEquals(
                        1,
                        result.sandboxedEntries().size()
                ),

                () -> assertTrue(
                        result.entries()
                                .getFirst()
                                .hasSandboxWarning()
                ),

                () -> assertEquals(
                        0,
                        result.count(FIXED_IN_TARGET)
                )
        );
    }

    // =====================================================
    // SEVERITY
    // =====================================================

    @Test
    @DisplayName("Use highest impact severity across both branches")
    void shouldReturnHighestSeverity() {

        ObjectNode baseline =
                issue("baseline-1", "OPEN");

        ObjectNode target =
                issue("target-1", "OPEN");

        setSeverity(baseline, "LOW");

        setSeverity(target, "HIGH");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertEquals(
                "HIGH",
                result.entries()
                        .getFirst()
                        .highestSeverity()
        );
    }

    @Test
    @DisplayName("Missing impacts produce unclassified severity")
    void shouldReturnUnclassifiedSeverity() {

        ObjectNode baseline =
                issue("baseline-1", "OPEN");

        ObjectNode target =
                issue("target-1", "OPEN");

        baseline.remove("impacts");
        target.remove("impacts");

        var result = comparator.compare(
                List.of(baseline),
                List.of(target)
        );

        assertEquals(
                "UNCLASSIFIED",
                result.entries()
                        .getFirst()
                        .highestSeverity()
        );
    }

    // =====================================================
    // STATUS HELPERS
    // =====================================================

    @ParameterizedTest
    @CsvSource({
            "FIXED, FIXED",
            "WONTFIX, ACCEPTED",
            "FALSE-POSITIVE, FALSE_POSITIVE",
            "FALSE_POSITIVE, FALSE_POSITIVE",
            "REMOVED, REMOVED"
    })
    @DisplayName("Support legacy resolution values")
    void shouldExtractLegacyResolution(
            String resolution,
            String expectedStatus
    ) {

        ObjectNode issue =
                issue("issue-1", "OPEN");

        issue.remove("issueStatus");

        issue.put("resolution", resolution);

        assertEquals(
                expectedStatus,
                IssueComparator.extractStatus(issue)
        );
    }

    @Test
    @DisplayName("Modern issueStatus takes precedence")
    void shouldPreferModernIssueStatus() {

        ObjectNode issue =
                issue("issue-1", "ACCEPTED");

        issue.put("status", "RESOLVED");

        issue.put("resolution", "WONTFIX");

        assertEquals(
                "ACCEPTED",
                IssueComparator.extractStatus(issue)
        );
    }

    @Test
    @DisplayName("Null issue produces NOT_FOUND status")
    void shouldHandleNullIssue() {

        assertAll(

                () -> assertEquals(
                        "NOT_FOUND",
                        IssueComparator.extractStatus(null)
                ),

                () -> assertFalse(
                        IssueComparator.isFixed(null)
                ),

                () -> assertFalse(
                        IssueComparator.isAccepted(null)
                ),

                () -> assertFalse(
                        IssueComparator.isSandboxed(null)
                ),

                () -> assertFalse(
                        IssueComparator.isResolved(null)
                ),

                () -> assertFalse(
                        IssueComparator.isUnresolved(null)
                )
        );
    }

    // =====================================================
    // INPUT VALIDATION
    // =====================================================

    @Test
    @DisplayName("Reject duplicate baseline issue keys")
    void shouldRejectDuplicateBaselineKeys() {

        JsonNode first =
                issue("duplicate-key", "OPEN");

        JsonNode second =
                issue("duplicate-key", "FIXED");

        assertThrows(
                IllegalArgumentException.class,
                () -> comparator.compare(
                        List.of(first, second),
                        List.of()
                )
        );
    }

    @Test
    @DisplayName("Reject duplicate target issue keys")
    void shouldRejectDuplicateTargetKeys() {

        JsonNode first =
                issue("duplicate-key", "OPEN");

        JsonNode second =
                issue("duplicate-key", "FIXED");

        assertThrows(
                IllegalArgumentException.class,
                () -> comparator.compare(
                        List.of(),
                        List.of(first, second)
                )
        );
    }

    @Test
    @DisplayName("Reject issues without a key")
    void shouldRejectMissingIssueKey() {

        ObjectNode issue =
                issue("issue-1", "OPEN");

        issue.remove("key");

        assertThrows(
                IllegalArgumentException.class,
                () -> comparator.compare(
                        List.of(issue),
                        List.of()
                )
        );
    }

    @Test
    @DisplayName("Reject null baseline collection")
    void shouldRejectNullBaseline() {

        assertThrows(
                NullPointerException.class,
                () -> comparator.compare(
                        null,
                        List.of()
                )
        );
    }

    @Test
    @DisplayName("Reject null target collection")
    void shouldRejectNullTarget() {

        assertThrows(
                NullPointerException.class,
                () -> comparator.compare(
                        List.of(),
                        null
                )
        );
    }

    // =====================================================
    // EMPTY COMPARISON
    // =====================================================

    @Test
    @DisplayName("Empty branches produce empty comparison")
    void shouldHandleEmptyCollections() {

        var result = comparator.compare(
                List.of(),
                List.of()
        );

        assertAll(

                () -> assertEquals(
                        0,
                        result.baselineTotal()
                ),

                () -> assertEquals(
                        0,
                        result.targetTotal()
                ),

                () -> assertEquals(
                        0,
                        result.matchedCount()
                ),

                () -> assertTrue(
                        result.entries().isEmpty()
                ),

                () -> assertTrue(
                        result.acceptedEntries().isEmpty()
                ),

                () -> assertTrue(
                        result.sandboxedEntries().isEmpty()
                )
        );
    }

    // =====================================================
    // MIXED COMPARISON
    // =====================================================

    @Test
    @DisplayName("Compare mixed issue collections without losing issues")
    void shouldCompareMixedCollections() {

        ObjectNode baselineRemaining =
                issue("baseline-1", "OPEN");

        ObjectNode targetRemaining =
                issue("target-1", "OPEN");

        ObjectNode baselineFixed =
                issue("baseline-2", "OPEN");

        ObjectNode targetFixed =
                issue("target-2", "FIXED");

        baselineFixed.put("hash", "hash-fixed");
        targetFixed.put("hash", "hash-fixed");

        ObjectNode baselineAccepted =
                issue("baseline-3", "ACCEPTED");

        ObjectNode targetAccepted =
                issue("target-3", "OPEN");

        baselineAccepted.put("hash", "hash-accepted");
        targetAccepted.put("hash", "hash-accepted");

        ObjectNode baselineOnly =
                issue("baseline-4", "OPEN");

        baselineOnly.put("hash", "hash-baseline-only");
        baselineOnly.put("rule", "java:S2000");

        ObjectNode targetOnly =
                issue("target-4", "OPEN");

        targetOnly.put("hash", "hash-target-only");
        targetOnly.put("rule", "java:S3000");

        var result = comparator.compare(

                List.of(
                        baselineRemaining,
                        baselineFixed,
                        baselineAccepted,
                        baselineOnly
                ),

                List.of(
                        targetRemaining,
                        targetFixed,
                        targetAccepted,
                        targetOnly
                )
        );

        assertAll(

                () -> assertEquals(
                        4,
                        result.baselineTotal()
                ),

                () -> assertEquals(
                        4,
                        result.targetTotal()
                ),

                () -> assertEquals(
                        3,
                        result.matchedCount()
                ),

                () -> assertEquals(
                        5,
                        result.entries().size()
                ),

                () -> assertEquals(
                        1,
                        result.count(REMAINING)
                ),

                () -> assertEquals(
                        1,
                        result.count(FIXED_IN_TARGET)
                ),

                () -> assertEquals(
                        1,
                        result.count(ACCEPTED_IN_BASELINE)
                ),

                () -> assertEquals(
                        1,
                        result.count(BASELINE_ONLY)
                ),

                () -> assertEquals(
                        1,
                        result.count(TARGET_ONLY)
                ),

                () -> assertEquals(
                        0,
                        result.count(AMBIGUOUS)
                )
        );
    }

    // =====================================================
    // SYNTHETIC ISSUE FACTORY
    // =====================================================

    private ObjectNode issue(
            String key,
            String status
    ) {

        ObjectNode issue =
                MAPPER.createObjectNode();

        issue.put("key", key);

        issue.put("rule", "java:S1000");

        issue.put(
                "component",
                "example-project:src/ExampleService.java"
        );

        issue.put("hash", "example-hash-001");

        issue.put("issueStatus", status);

        issue.put("line", 42);

        issue.put(
                "message",
                "Example static analysis issue."
        );

        issue.put("type", "CODE_SMELL");

        ObjectNode range =
                issue.putObject("textRange");

        range.put("startLine", 42);
        range.put("endLine", 42);
        range.put("startOffset", 4);
        range.put("endOffset", 12);

        setSeverity(issue, "MEDIUM");

        return issue;
    }

    private void setSeverity(
            ObjectNode issue,
            String severity
    ) {

        issue.putArray("impacts")
                .addObject()
                .put(
                        "softwareQuality",
                        "MAINTAINABILITY"
                )
                .put(
                        "severity",
                        severity
                );
    }
}