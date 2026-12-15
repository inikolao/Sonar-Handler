package iniko.apps.sonarhandler;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

public class IssueComparator {

    // =====================================================
    // CLASSIFICATION
    // =====================================================

    public enum Classification {

        REMAINING,

        FIXED_IN_TARGET,
        ALREADY_FIXED,

        ACCEPTED_IN_BASELINE,
        ACCEPTED_IN_TARGET,
        ACCEPTED_IN_BOTH,

        RESOLVED_IN_TARGET,

        BASELINE_ONLY,
        TARGET_ONLY,

        STATUS_CHANGED,
        AMBIGUOUS,
        UNCHANGED
    }

    // =====================================================
    // MATCH CONFIDENCE
    // =====================================================

    public enum MatchConfidence {

        HIGH,
        MEDIUM,
        LOW,
        NONE
    }

    // =====================================================
    // MATCH METHOD
    // =====================================================

    public enum MatchMethod {

        RULE_COMPONENT_HASH_OFFSETS,
        RULE_COMPONENT_HASH,
        RULE_COMPONENT_MESSAGE,
        NONE
    }

    // =====================================================
    // ISSUE FINGERPRINTS
    // =====================================================

    private record PrimaryFingerprint(
            String rule,
            String component,
            String hash,
            int startOffset,
            int endOffset
    ) {
    }

    private record SecondaryFingerprint(
            String rule,
            String component,
            String hash
    ) {
    }

    private record MessageFingerprint(
            String rule,
            String component,
            String message
    ) {
    }

    // =====================================================
    // COMPARISON ENTRY
    // =====================================================

    public record ComparisonEntry(

            JsonNode baselineIssue,

            JsonNode targetIssue,

            Classification classification,

            MatchConfidence confidence,

            MatchMethod matchMethod,

            List<JsonNode> candidates

    ) {

        public ComparisonEntry {

            candidates = List.copyOf(candidates);
        }

        public String baselineStatus() {

            return extractStatus(baselineIssue);
        }

        public String targetStatus() {

            return extractStatus(targetIssue);
        }

        public boolean hasAcceptedWarning() {

            return isAccepted(baselineIssue)
                    || isAccepted(targetIssue)
                    || candidates.stream()
                    .anyMatch(IssueComparator::isAccepted);
        }

        public boolean hasSandboxWarning() {

            return isSandboxed(baselineIssue)
                    || isSandboxed(targetIssue)
                    || candidates.stream()
                    .anyMatch(IssueComparator::isSandboxed);
        }

        public String highestSeverity() {

            List<String> severityOrder = List.of(
                    "BLOCKER",
                    "HIGH",
                    "MEDIUM",
                    "LOW",
                    "INFO"
            );

            for (String severity : severityOrder) {

                if (hasSeverity(baselineIssue, severity)
                        || hasSeverity(targetIssue, severity)
                        || candidates.stream().anyMatch(
                        issue -> hasSeverity(
                                issue,
                                severity
                        )
                )) {

                    return severity;
                }
            }

            return "UNCLASSIFIED";
        }
    }

    // =====================================================
    // COMPARISON RESULT
    // =====================================================

    public record ComparisonResult(

            int baselineTotal,

            int targetTotal,

            List<ComparisonEntry> entries

    ) {

        public ComparisonResult {

            entries = List.copyOf(entries);
        }

        public List<ComparisonEntry> getByClassification(
                Classification classification) {

            return entries.stream()
                    .filter(entry ->
                            entry.classification() == classification
                    )
                    .toList();
        }

        public long count(Classification classification) {

            return entries.stream()
                    .filter(entry ->
                            entry.classification() == classification
                    )
                    .count();
        }

        public long matchedCount() {

            return entries.stream()
                    .filter(entry ->
                            entry.baselineIssue() != null
                                    && entry.targetIssue() != null
                    )
                    .count();
        }

        public List<ComparisonEntry> acceptedEntries() {

            return entries.stream()
                    .filter(ComparisonEntry::hasAcceptedWarning)
                    .toList();
        }

        public List<ComparisonEntry> sandboxedEntries() {

            return entries.stream()
                    .filter(ComparisonEntry::hasSandboxWarning)
                    .toList();
        }
    }

    // =====================================================
    // MAIN COMPARISON
    // =====================================================

    public ComparisonResult compare(

            List<JsonNode> baselineIssues,

            List<JsonNode> targetIssues

    ) {

        Objects.requireNonNull(
                baselineIssues,
                "Baseline issues are required."
        );

        Objects.requireNonNull(
                targetIssues,
                "Target issues are required."
        );

        Map<String, JsonNode> unmatchedBaseline =
                indexIssues(baselineIssues);

        Map<String, JsonNode> unmatchedTarget =
                indexIssues(targetIssues);

        List<ComparisonEntry> entries =
                new ArrayList<>();

        // -------------------------------------------------
        // PASS 1 - HIGH CONFIDENCE
        // -------------------------------------------------

        matchUnique(

                unmatchedBaseline,

                unmatchedTarget,

                entries,

                IssueComparator::primaryFingerprint,

                MatchConfidence.HIGH,

                MatchMethod.RULE_COMPONENT_HASH_OFFSETS
        );

        // -------------------------------------------------
        // PASS 2 - MEDIUM CONFIDENCE
        // -------------------------------------------------

        matchUnique(

                unmatchedBaseline,

                unmatchedTarget,

                entries,

                IssueComparator::secondaryFingerprint,

                MatchConfidence.MEDIUM,

                MatchMethod.RULE_COMPONENT_HASH
        );

        // -------------------------------------------------
        // PASS 3 - AMBIGUOUS / LOW CONFIDENCE
        // -------------------------------------------------

        Set<String> ambiguousTargetKeys =
                new LinkedHashSet<>();

        for (JsonNode baselineIssue :
                unmatchedBaseline.values()) {

            List<JsonNode> candidates =
                    findCandidates(
                            baselineIssue,
                            unmatchedTarget.values()
                    );

            if (!candidates.isEmpty()) {

                for (JsonNode candidate : candidates) {

                    ambiguousTargetKeys.add(
                            extractKey(candidate)
                    );
                }

                entries.add(

                        new ComparisonEntry(

                                baselineIssue,

                                null,

                                Classification.AMBIGUOUS,

                                MatchConfidence.LOW,

                                determineCandidateMethod(
                                        baselineIssue,
                                        candidates
                                ),

                                candidates
                        )
                );

            } else {

                entries.add(

                        new ComparisonEntry(

                                baselineIssue,

                                null,

                                Classification.BASELINE_ONLY,

                                MatchConfidence.NONE,

                                MatchMethod.NONE,

                                List.of()
                        )
                );
            }
        }

        // -------------------------------------------------
        // PASS 4 - UNMATCHED TARGET ISSUES
        // -------------------------------------------------

        for (JsonNode targetIssue :
                unmatchedTarget.values()) {

            String key = extractKey(targetIssue);

            boolean ambiguous =
                    ambiguousTargetKeys.contains(key);

            entries.add(

                    new ComparisonEntry(

                            null,

                            targetIssue,

                            ambiguous
                                    ? Classification.AMBIGUOUS
                                    : Classification.TARGET_ONLY,

                            ambiguous
                                    ? MatchConfidence.LOW
                                    : MatchConfidence.NONE,

                            MatchMethod.NONE,

                            List.of()
                    )
            );
        }

        return new ComparisonResult(

                baselineIssues.size(),

                targetIssues.size(),

                entries
        );
    }

    // =====================================================
    // UNIQUE MATCHING
    // =====================================================

    private <T> void matchUnique(

            Map<String, JsonNode> unmatchedBaseline,

            Map<String, JsonNode> unmatchedTarget,

            List<ComparisonEntry> entries,

            Function<JsonNode, T> fingerprintFunction,

            MatchConfidence confidence,

            MatchMethod matchMethod

    ) {

        Map<T, List<JsonNode>> baselineGroups =
                groupByFingerprint(
                        unmatchedBaseline.values(),
                        fingerprintFunction
                );

        Map<T, List<JsonNode>> targetGroups =
                groupByFingerprint(
                        unmatchedTarget.values(),
                        fingerprintFunction
                );

        for (Map.Entry<T, List<JsonNode>> group :
                baselineGroups.entrySet()) {

            List<JsonNode> baselineMatches =
                    group.getValue();

            List<JsonNode> targetMatches =
                    targetGroups.get(group.getKey());

            if (baselineMatches.size() != 1
                    || targetMatches == null
                    || targetMatches.size() != 1) {

                continue;
            }

            JsonNode baselineIssue =
                    baselineMatches.getFirst();

            JsonNode targetIssue =
                    targetMatches.getFirst();

            Classification classification =
                    classify(
                            baselineIssue,
                            targetIssue,
                            confidence
                    );

            entries.add(

                    new ComparisonEntry(

                            baselineIssue,

                            targetIssue,

                            classification,

                            confidence,

                            matchMethod,

                            List.of()
                    )
            );

            unmatchedBaseline.remove(
                    extractKey(baselineIssue)
            );

            unmatchedTarget.remove(
                    extractKey(targetIssue)
            );
        }
    }

    // =====================================================
    // GROUP BY FINGERPRINT
    // =====================================================

    private <T> Map<T, List<JsonNode>> groupByFingerprint(

            Iterable<JsonNode> issues,

            Function<JsonNode, T> fingerprintFunction

    ) {

        Map<T, List<JsonNode>> groups =
                new LinkedHashMap<>();

        for (JsonNode issue : issues) {

            T fingerprint =
                    fingerprintFunction.apply(issue);

            if (fingerprint == null) {
                continue;
            }

            groups.computeIfAbsent(

                    fingerprint,

                    ignored -> new ArrayList<>()

            ).add(issue);
        }

        return groups;
    }

    // =====================================================
    // PRIMARY FINGERPRINT
    // =====================================================

    private static PrimaryFingerprint primaryFingerprint(
            JsonNode issue) {

        String rule = issue.path("rule").asText();

        String component =
                issue.path("component").asText();

        String hash = issue.path("hash").asText();

        JsonNode range = issue.path("textRange");

        if (rule.isBlank()
                || component.isBlank()
                || hash.isBlank()
                || !range.path("startOffset").isIntegralNumber()
                || !range.path("endOffset").isIntegralNumber()) {

            return null;
        }

        return new PrimaryFingerprint(

                rule,

                component,

                hash,

                range.path("startOffset").asInt(),

                range.path("endOffset").asInt()
        );
    }

    // =====================================================
    // SECONDARY FINGERPRINT
    // =====================================================

    private static SecondaryFingerprint secondaryFingerprint(
            JsonNode issue) {

        String rule = issue.path("rule").asText();

        String component =
                issue.path("component").asText();

        String hash = issue.path("hash").asText();

        if (rule.isBlank()
                || component.isBlank()
                || hash.isBlank()) {

            return null;
        }

        return new SecondaryFingerprint(

                rule,

                component,

                hash
        );
    }

    // =====================================================
    // MESSAGE FINGERPRINT
    // =====================================================

    private static MessageFingerprint messageFingerprint(
            JsonNode issue) {

        String rule = issue.path("rule").asText();

        String component =
                issue.path("component").asText();

        String message =
                issue.path("message").asText();

        if (rule.isBlank()
                || component.isBlank()
                || message.isBlank()) {

            return null;
        }

        return new MessageFingerprint(

                rule,

                component,

                message
        );
    }

    // =====================================================
    // FIND AMBIGUOUS CANDIDATES
    // =====================================================

    private List<JsonNode> findCandidates(

            JsonNode baselineIssue,

            Iterable<JsonNode> targetIssues

    ) {

        List<JsonNode> candidates =
                new ArrayList<>();

        SecondaryFingerprint baselineSecondary =
                secondaryFingerprint(baselineIssue);

        MessageFingerprint baselineMessage =
                messageFingerprint(baselineIssue);

        for (JsonNode targetIssue : targetIssues) {

            SecondaryFingerprint targetSecondary =
                    secondaryFingerprint(targetIssue);

            MessageFingerprint targetMessage =
                    messageFingerprint(targetIssue);

            boolean sameHash =

                    baselineSecondary != null
                            && baselineSecondary.equals(
                            targetSecondary
                    );

            boolean sameMessage =

                    baselineMessage != null
                            && baselineMessage.equals(
                            targetMessage
                    );

            if (sameHash || sameMessage) {

                candidates.add(targetIssue);
            }
        }

        return candidates;
    }

    private MatchMethod determineCandidateMethod(

            JsonNode baselineIssue,

            List<JsonNode> candidates

    ) {

        SecondaryFingerprint fingerprint =
                secondaryFingerprint(baselineIssue);

        if (fingerprint != null) {

            boolean hashMatch = candidates.stream()
                    .anyMatch(candidate ->

                            fingerprint.equals(
                                    secondaryFingerprint(candidate)
                            )
                    );

            if (hashMatch) {

                return MatchMethod.RULE_COMPONENT_HASH;
            }
        }

        return MatchMethod.RULE_COMPONENT_MESSAGE;
    }

    // =====================================================
    // CLASSIFICATION LOGIC
    // =====================================================

    private Classification classify(

            JsonNode baselineIssue,

            JsonNode targetIssue,

            MatchConfidence confidence

    ) {

        String baselineStatus =
                extractStatus(baselineIssue);

        String targetStatus =
                extractStatus(targetIssue);

        // Already fixed in both branches.

        if (isFixed(baselineIssue)
                && isFixed(targetIssue)) {

            return Classification.ALREADY_FIXED;
        }

        // Fixed in target.
        // Requires high-confidence matching.

        if (!isFixed(baselineIssue)
                && isFixed(targetIssue)) {

            return confidence == MatchConfidence.HIGH

                    ? Classification.FIXED_IN_TARGET

                    : Classification.STATUS_CHANGED;
        }

        // Accepted in both branches.

        if (isAccepted(baselineIssue)
                && isAccepted(targetIssue)) {

            return Classification.ACCEPTED_IN_BOTH;
        }

        // Accepted in target.

        if (isAccepted(targetIssue)) {

            return Classification.ACCEPTED_IN_TARGET;
        }

        // Accepted in baseline.

        if (isAccepted(baselineIssue)) {

            return Classification.ACCEPTED_IN_BASELINE;
        }

        // Still unresolved in both branches.

        if (isUnresolved(baselineIssue)
                && isUnresolved(targetIssue)) {

            return Classification.REMAINING;
        }

        // Other resolved statuses.

        if (isUnresolved(baselineIssue)
                && isResolved(targetIssue)) {

            return Classification.RESOLVED_IN_TARGET;
        }

        // Other status changes.

        if (!baselineStatus.equals(targetStatus)) {

            return Classification.STATUS_CHANGED;
        }

        return Classification.UNCHANGED;
    }

    // =====================================================
    // STATUS HELPERS
    // =====================================================

    public static String extractStatus(JsonNode issue) {

        if (issue == null) {

            return "NOT_FOUND";
        }

        String issueStatus =
                issue.path("issueStatus").asText();

        if (!issueStatus.isBlank()) {

            return issueStatus;
        }

        String resolution =
                issue.path("resolution").asText();

        return switch (resolution) {

            case "FIXED" -> "FIXED";

            case "WONTFIX" -> "ACCEPTED";

            case "FALSE-POSITIVE",
                 "FALSE_POSITIVE" -> "FALSE_POSITIVE";

            case "REMOVED" -> "REMOVED";

            default -> issue.path("status")
                    .asText("UNKNOWN");
        };
    }

    public static boolean isFixed(JsonNode issue) {

        return "FIXED".equals(
                extractStatus(issue)
        );
    }

    public static boolean isAccepted(JsonNode issue) {

        return "ACCEPTED".equals(
                extractStatus(issue)
        );
    }

    public static boolean isSandboxed(JsonNode issue) {

        return "IN_SANDBOX".equals(
                extractStatus(issue)
        );
    }

    public static boolean isUnresolved(JsonNode issue) {

        return switch (extractStatus(issue)) {

            case "OPEN",
                 "CONFIRMED",
                 "REOPENED",
                 "IN_SANDBOX" -> true;

            default -> false;
        };
    }

    public static boolean isResolved(JsonNode issue) {

        return switch (extractStatus(issue)) {

            case "FIXED",
                 "ACCEPTED",
                 "FALSE_POSITIVE",
                 "REMOVED",
                 "RESOLVED",
                 "CLOSED" -> true;

            default -> false;
        };
    }

    // =====================================================
    // SEVERITY
    // =====================================================

    private static boolean hasSeverity(

            JsonNode issue,

            String severity

    ) {

        if (issue == null) {

            return false;
        }

        return ReportGenerator.hasSeverity(
                issue,
                severity
        );
    }

    // =====================================================
    // ISSUE INDEX
    // =====================================================

    private Map<String, JsonNode> indexIssues(
            List<JsonNode> issues) {

        Map<String, JsonNode> result =
                new LinkedHashMap<>();

        for (JsonNode issue : issues) {

            String key = extractKey(issue);

            if (key.isBlank()) {

                throw new IllegalArgumentException(
                        "Issue without key detected."
                );
            }

            JsonNode previous =
                    result.putIfAbsent(key, issue);

            if (previous != null) {

                throw new IllegalArgumentException(
                        "Duplicate issue key: " + key
                );
            }
        }

        return result;
    }

    private static String extractKey(JsonNode issue) {

        return issue.path("key").asText();
    }
}