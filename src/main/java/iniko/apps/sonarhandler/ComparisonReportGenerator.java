package iniko.apps.sonarhandler;

import com.fasterxml.jackson.databind.JsonNode;
import org.jsoup.Jsoup;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Objects;
import java.util.Comparator;
import java.util.List;

import static iniko.apps.sonarhandler.IssueComparator.*;

public class ComparisonReportGenerator {

    private static final String SEPARATOR = "=".repeat(80);

    private static final String WARNING_SEPARATOR = "!".repeat(80);

    private static final List<String> SEVERITY_ORDER = List.of(
            "BLOCKER",
            "HIGH",
            "MEDIUM",
            "LOW",
            "INFO",
            "UNCLASSIFIED"
    );

    private final SonarClient client;

    private final String project;

    private final String baselineBranch;

    private final String targetBranch;

    private final int contextLines;

    private final Instant generatedAt;

    public ComparisonReportGenerator(
            SonarClient client,
            String project,
            String baselineBranch,
            String targetBranch,
            int contextLines
    ) {
        this(client, project, baselineBranch, targetBranch,
                contextLines, Instant.now());
    }

    public ComparisonReportGenerator(
            SonarClient client,
            String project,
            String baselineBranch,
            String targetBranch,
            int contextLines,
            Instant generatedAt
    ) {

        if (contextLines < 0) {

            throw new IllegalArgumentException(
                    "Context lines cannot be negative."
            );
        }

        this.client = client;
        this.project = project;
        this.baselineBranch = baselineBranch;
        this.targetBranch = targetBranch;
        this.contextLines = contextLines;
        this.generatedAt = Objects.requireNonNull(generatedAt, "generatedAt");
    }

    // =====================================================
    // GENERATE ALL REPORTS
    // =====================================================

    public void generateReports(
            ComparisonResult result,
            Path outputDirectory
    ) throws IOException, InterruptedException {

        Files.createDirectories(outputDirectory);

        generateSummary(
                result,
                outputDirectory.resolve(
                        "comparison-summary.txt"
                )
        );

        generateDetailedReport(
                "FULL COMPARISON REPORT",
                result.entries(),
                outputDirectory.resolve(
                        "comparison-full.txt"
                )
        );

        generateDetailedReport(
                "REMAINING ISSUES",
                result.getByClassification(
                        Classification.REMAINING
                ),
                outputDirectory.resolve(
                        "remaining-issues.txt"
                )
        );

        generateDetailedReport(
                "FIXED IN TARGET",
                result.getByClassification(
                        Classification.FIXED_IN_TARGET
                ),
                outputDirectory.resolve(
                        "fixed-in-target.txt"
                )
        );

        generateDetailedReport(
                "RESOLVED IN TARGET - NOT FIXED",
                result.entries().stream()
                        .filter(entry ->
                                entry.classification()
                                        == Classification.RESOLVED_IN_TARGET
                                        || entry.classification()
                                        == Classification.ACCEPTED_IN_TARGET
                        )
                        .toList(),
                outputDirectory.resolve(
                        "resolved-in-target.txt"
                )
        );

        generateDetailedReport(
                "BASELINE ONLY ISSUES",
                result.getByClassification(
                        Classification.BASELINE_ONLY
                ),
                outputDirectory.resolve(
                        "baseline-only-issues.txt"
                )
        );

        generateDetailedReport(
                "TARGET ONLY ISSUES",
                result.getByClassification(
                        Classification.TARGET_ONLY
                ),
                outputDirectory.resolve(
                        "target-only-issues.txt"
                )
        );

        generateDetailedReport(
                "STATUS CHANGED ISSUES",
                result.entries().stream()
                        .filter(entry ->
                                entry.baselineIssue() != null
                                        && entry.targetIssue() != null
                                        && !entry.baselineStatus()
                                        .equals(entry.targetStatus())
                        )
                        .toList(),
                outputDirectory.resolve(
                        "status-changed.txt"
                )
        );

        generateDetailedReport(
                "AMBIGUOUS MATCHES",
                result.getByClassification(
                        Classification.AMBIGUOUS
                ),
                outputDirectory.resolve(
                        "ambiguous-matches.txt"
                )
        );

        generateDetailedReport(
                "ACCEPTED ISSUES - WARNING",
                result.acceptedEntries(),
                outputDirectory.resolve(
                        "accepted-issues.txt"
                )
        );

        generateDetailedReport(
                "SANDBOXED ISSUES",
                result.sandboxedEntries(),
                outputDirectory.resolve(
                        "sandboxed-issues.txt"
                )
        );
    }

    // =====================================================
    // SUMMARY REPORT
    // =====================================================

    private void generateSummary(
            ComparisonResult result,
            Path outputFile
    ) throws IOException {

        try (BufferedWriter writer =
                     Files.newBufferedWriter(
                             outputFile,
                             StandardCharsets.UTF_8
                     )) {

            writeHeader(
                    writer,
                    "BRANCH COMPARISON SUMMARY"
            );

            writeSection(writer, "GENERAL STATISTICS");

            writeMetric(
                    writer,
                    "Baseline total issues",
                    result.baselineTotal()
            );

            writeMetric(
                    writer,
                    "Target total issues",
                    result.targetTotal()
            );

            writeMetric(
                    writer,
                    "Matched issue pairs",
                    result.matchedCount()
            );

            writeMetric(
                    writer,
                    "Unmatched baseline issues",
                    result.baselineTotal()
                            - result.matchedCount()
            );

            writeMetric(
                    writer,
                    "Unmatched target issues",
                    result.targetTotal()
                            - result.matchedCount()
            );

            writeMetric(
                    writer,
                    "Total comparison entries",
                    result.entries().size()
            );

            writeSection(
                    writer,
                    "BASELINE STATUS DISTRIBUTION"
            );

            writeStatusDistribution(
                    writer,
                    result.entries().stream()
                            .map(ComparisonEntry::baselineIssue)
                            .filter(issue -> issue != null)
                            .toList()
            );

            writeSection(
                    writer,
                    "TARGET STATUS DISTRIBUTION"
            );

            writeStatusDistribution(
                    writer,
                    result.entries().stream()
                            .map(ComparisonEntry::targetIssue)
                            .filter(issue -> issue != null)
                            .toList()
            );

            writeSection(
                    writer,
                    "COMPARISON CLASSIFICATIONS"
            );

            for (Classification classification :
                    Classification.values()) {

                writeMetric(
                        writer,
                        classification.name(),
                        result.count(classification)
                );
            }

            writeSection(
                    writer,
                    "MATCH CONFIDENCE DISTRIBUTION"
            );

            for (MatchConfidence confidence :
                    MatchConfidence.values()) {

                long count = result.entries().stream()
                        .filter(entry ->
                                entry.confidence() == confidence
                        )
                        .count();

                writeMetric(
                        writer,
                        confidence.name(),
                        count
                );
            }

            writeSection(
                    writer,
                    "SEVERITY DISTRIBUTION"
            );

            for (String severity : SEVERITY_ORDER) {

                long count = result.entries().stream()
                        .filter(entry ->
                                severity.equals(
                                        entry.highestSeverity()
                                )
                        )
                        .count();

                writeMetric(writer, severity, count);
            }

            writeAcceptedSummary(writer, result);

            writeSection(
                    writer,
                    "SANDBOXED ISSUES"
            );

            writeMetric(
                    writer,
                    "Baseline sandboxed issues",
                    result.entries().stream()
                            .filter(entry ->
                                    isSandboxed(
                                            entry.baselineIssue()
                                    )
                            )
                            .count()
            );

            writeMetric(
                    writer,
                    "Target sandboxed issues",
                    result.entries().stream()
                            .filter(entry ->
                                    isSandboxed(
                                            entry.targetIssue()
                                    )
                            )
                            .count()
            );

            writeSection(
                    writer,
                    "INTERPRETATION NOTES"
            );

            writeLine(
                    writer,
                    "FIXED_IN_TARGET means SonarQube reports "
                            + "the matched target issue as FIXED."
            );

            writeLine(
                    writer,
                    "ACCEPTED does not mean FIXED."
            );

            writeLine(
                    writer,
                    "An unmatched issue is not proof of correction."
            );

            writeLine(
                    writer,
                    "Matching confidence is heuristic."
            );

            writeLine(
                    writer,
                    "Ambiguous entries may represent both sides "
                            + "of the same unresolved match."
            );

            writeLine(
                    writer,
                    "Detailed reports may overlap."
            );

            writeLine(
                    writer,
                    "Source code represents the currently "
                            + "analyzed branch snapshot."
            );
        }

        printGenerated(outputFile);
    }

    // =====================================================
    // STATUS DISTRIBUTION
    // =====================================================

    private void writeStatusDistribution(
            BufferedWriter writer,
            List<JsonNode> issues
    ) throws IOException {

        List<String> statuses = issues.stream()
                .map(IssueComparator::extractStatus)
                .distinct()
                .sorted()
                .toList();

        for (String status : statuses) {

            long count = issues.stream()
                    .filter(issue ->
                            status.equals(
                                    extractStatus(issue)
                            )
                    )
                    .count();

            writeMetric(writer, status, count);
        }

        writeMetric(
                writer,
                "TOTAL",
                issues.size()
        );
    }

    // =====================================================
    // ACCEPTED SUMMARY
    // =====================================================

    private void writeAcceptedSummary(
            BufferedWriter writer,
            ComparisonResult result
    ) throws IOException {

        writeLine(writer, "");

        writeLine(writer, WARNING_SEPARATOR);

        writeLine(
                writer,
                "!!! ACCEPTED ISSUES WARNING !!!"
        );

        writeLine(writer, WARNING_SEPARATOR);

        long baselineAccepted = result.entries().stream()
                .filter(entry ->
                        isAccepted(entry.baselineIssue())
                )
                .count();

        long targetAccepted = result.entries().stream()
                .filter(entry ->
                        isAccepted(entry.targetIssue())
                )
                .count();

        long acceptedInBoth = result.entries().stream()
                .filter(entry ->
                        isAccepted(entry.baselineIssue())
                                && isAccepted(entry.targetIssue())
                )
                .count();

        long baselineAcceptedTargetUnresolved =
                result.entries().stream()
                        .filter(entry ->
                                isAccepted(entry.baselineIssue())
                                        && isUnresolved(
                                        entry.targetIssue()
                                )
                        )
                        .count();

        long baselineUnresolvedTargetAccepted =
                result.entries().stream()
                        .filter(entry ->
                                isUnresolved(entry.baselineIssue())
                                        && isAccepted(
                                        entry.targetIssue()
                                )
                        )
                        .count();

        writeMetric(
                writer,
                "Accepted in baseline",
                baselineAccepted
        );

        writeMetric(
                writer,
                "Accepted in target",
                targetAccepted
        );

        writeMetric(
                writer,
                "Accepted in both",
                acceptedInBoth
        );

        writeMetric(
                writer,
                "Baseline accepted / Target unresolved",
                baselineAcceptedTargetUnresolved
        );

        writeMetric(
                writer,
                "Baseline unresolved / Target accepted",
                baselineUnresolvedTargetAccepted
        );

        writeMetric(
                writer,
                "Entries with accepted warnings",
                result.acceptedEntries().size()
        );

        writeLine(writer, "");

        writeLine(
                writer,
                "IMPORTANT: ACCEPTANCE IS NOT CORRECTION."
        );

        writeLine(writer, WARNING_SEPARATOR);
    }

    // =====================================================
    // DETAILED REPORT
    // =====================================================

    private void generateDetailedReport(
            String title,
            List<ComparisonEntry> entries,
            Path outputFile
    ) throws IOException, InterruptedException {

        List<ComparisonEntry> sortedEntries =
                entries.stream()
                        .sorted(
                                Comparator.comparingInt(
                                        entry -> severityRank(
                                                entry.highestSeverity()
                                        )
                                )
                        )
                        .toList();

        try (BufferedWriter writer =
                     Files.newBufferedWriter(
                             outputFile,
                             StandardCharsets.UTF_8
                     )) {

            writeHeader(writer, title);

            writeMetric(
                    writer,
                    "Total comparison entries",
                    sortedEntries.size()
            );

            writeMetric(
                    writer,
                    "Accepted warning entries",
                    sortedEntries.stream()
                            .filter(
                                    ComparisonEntry::hasAcceptedWarning
                            )
                            .count()
            );

            writeLine(writer, "");

            int index = 1;

            for (String severity : SEVERITY_ORDER) {

                List<ComparisonEntry> severityEntries =
                        sortedEntries.stream()
                                .filter(entry ->
                                        severity.equals(
                                                entry.highestSeverity()
                                        )
                                )
                                .toList();

                writeSection(
                        writer,
                        "SEVERITY GROUP: " + severity
                );

                writeMetric(
                        writer,
                        "Total entries",
                        severityEntries.size()
                );

                writeLine(writer, "");

                if (severityEntries.isEmpty()) {

                    writeLine(
                            writer,
                            "No entries in this severity group."
                    );

                    continue;
                }

                for (ComparisonEntry entry :
                        severityEntries) {

                    System.out.printf(
                            "%s | Entry %d / %d%n",
                            title,
                            index,
                            sortedEntries.size()
                    );

                    writeEntry(
                            writer,
                            entry,
                            index
                    );

                    index++;
                }
            }
        }

        printGenerated(outputFile);
    }

    // =====================================================
    // COMPARISON ENTRY
    // =====================================================

    private void writeEntry(
            BufferedWriter writer,
            ComparisonEntry entry,
            int index
    ) throws IOException, InterruptedException {

        writeLine(writer, SEPARATOR);

        writeLine(
                writer,
                "COMPARISON ENTRY #%04d".formatted(index)
        );

        writeLine(writer, SEPARATOR);

        writeWarnings(writer, entry);

        writeLine(
                writer,
                "Classification: " + entry.classification()
        );

        writeLine(
                writer,
                "Match Confidence: " + entry.confidence()
        );

        writeLine(
                writer,
                "Match Method: " + entry.matchMethod()
        );

        writeLine(
                writer,
                "Comparison Severity: "
                        + entry.highestSeverity()
        );

        writeLine(
                writer,
                "Baseline Status: " + entry.baselineStatus()
        );

        writeLine(
                writer,
                "Target Status: " + entry.targetStatus()
        );

        writeLine(writer, "");

        JsonNode referenceIssue =
                entry.baselineIssue() != null
                        ? entry.baselineIssue()
                        : entry.targetIssue();

        if (referenceIssue != null) {

            writeRuleInformation(
                    writer,
                    referenceIssue
            );
        }

        writeBranchIssue(
                writer,
                "BASELINE",
                baselineBranch,
                entry.baselineIssue()
        );

        writeBranchIssue(
                writer,
                "TARGET",
                targetBranch,
                entry.targetIssue()
        );

        if (!entry.candidates().isEmpty()) {

            writeCandidates(
                    writer,
                    entry.candidates()
            );
        }

        writeLine(writer, SEPARATOR);
        writeLine(writer, "");
    }

    // =====================================================
    // WARNINGS
    // =====================================================

    private void writeWarnings(
            BufferedWriter writer,
            ComparisonEntry entry
    ) throws IOException {

        if (entry.hasAcceptedWarning()) {

            writeWarning(
                    writer,
                    "ACCEPTED ISSUE DETECTED"
            );

            if (isAccepted(entry.baselineIssue())) {

                writeLine(
                        writer,
                        "ACCEPTED IN BASELINE: "
                                + baselineBranch
                );
            }

            if (isAccepted(entry.targetIssue())) {

                writeLine(
                        writer,
                        "ACCEPTED IN TARGET: "
                                + targetBranch
                );
            }

            if (entry.candidates().stream()
                    .anyMatch(IssueComparator::isAccepted)) {

                writeLine(
                        writer,
                        "ACCEPTED STATUS FOUND "
                                + "IN AMBIGUOUS CANDIDATES."
                );
            }

            writeLine(
                    writer,
                    "ACCEPTANCE DOES NOT IMPLY CORRECTION."
            );

            writeLine(writer, WARNING_SEPARATOR);
            writeLine(writer, "");
        }

        if (entry.hasSandboxWarning()) {

            writeWarning(
                    writer,
                    "SANDBOXED ISSUE DETECTED"
            );
        }

        if (entry.classification()
                == Classification.AMBIGUOUS) {

            writeWarning(
                    writer,
                    "AMBIGUOUS MATCH - MANUAL REVIEW REQUIRED"
            );
        }

        if (entry.classification()
                == Classification.BASELINE_ONLY) {

            writeWarning(
                    writer,
                    "ISSUE NOT MATCHED IN TARGET BRANCH"
            );

            writeLine(
                    writer,
                    "FIX STATUS CANNOT BE VERIFIED."
            );

            writeLine(writer, "");
        }

        if (entry.classification()
                == Classification.TARGET_ONLY) {

            writeWarning(
                    writer,
                    "ISSUE NOT MATCHED IN BASELINE BRANCH"
            );

            writeLine(
                    writer,
                    "THIS IS NOT NECESSARILY A NEW ISSUE."
            );

            writeLine(writer, "");
        }

        if (entry.confidence() == MatchConfidence.MEDIUM) {

            writeWarning(
                    writer,
                    "MEDIUM CONFIDENCE MATCH"
            );

            writeLine(
                    writer,
                    "The correspondence requires caution."
            );

            writeLine(writer, "");
        }

        if (entry.classification()
                == Classification.FIXED_IN_TARGET) {

            writeLine(
                    writer,
                    "RESULT: REPORTED AS FIXED BY SONARQUBE."
            );

            writeLine(writer, "");
        }
    }

    // =====================================================
    // RULE INFORMATION
    // =====================================================

    private void writeRuleInformation(
            BufferedWriter writer,
            JsonNode issue
    ) throws IOException, InterruptedException {

        String ruleKey = issue.path("rule").asText();

        writeLine(writer, "Rule: " + ruleKey);

        if (ruleKey.isBlank()) {

            writeLine(writer, "Rule information unavailable.");

            return;
        }

        JsonNode rule;

        try {

            rule = client.getRule(ruleKey);

        } catch (IOException e) {

            writeLine(
                    writer,
                    "Rule information unavailable: "
                            + e.getMessage()
            );

            writeLine(writer, "Root Cause:");

            writeLine(
                    writer,
                    "[Fallback: issue message]"
            );

            writeLine(
                    writer,
                    issue.path("message").asText()
            );

            return;
        }

        writeLine(
                writer,
                "Title: " + rule.path("name").asText()
        );

        writeLine(writer, "");

        writeLine(writer, "Root Cause:");

        writeLine(
                writer,
                extractRootCause(rule, issue)
        );

        writeLine(writer, "");
    }

    // =====================================================
    // BRANCH ISSUE
    // =====================================================

    private void writeBranchIssue(
            BufferedWriter writer,
            String side,
            String branch,
            JsonNode issue
    ) throws IOException, InterruptedException {

        writeSection(
                writer,
                side + " BRANCH: " + branch
        );

        if (issue == null) {

            writeLine(
                    writer,
                    "No confirmed matching issue."
            );

            writeLine(writer, "");

            return;
        }

        writeLine(
                writer,
                "Issue Key: " + issue.path("key").asText()
        );

        writeLine(
                writer,
                "Status: " + extractStatus(issue)
        );

        writeLine(
                writer,
                "Resolution: "
                        + issue.path("resolution")
                        .asText("N/A")
        );

        writeLine(
                writer,
                "Legacy Severity: "
                        + issue.path("severity")
                        .asText("N/A")
        );

        for (JsonNode impact : issue.path("impacts")) {

            writeLine(
                    writer,
                    "Impact Severity: "
                            + impact.path("severity").asText()
            );

            writeLine(
                    writer,
                    "Software Quality: "
                            + impact.path("softwareQuality").asText()
            );
        }

        writeLine(
                writer,
                "Type: "
                        + issue.path("type").asText("N/A")
        );

        writeLine(
                writer,
                "Created: "
                        + issue.path("creationDate")
                        .asText("N/A")
        );

        writeLine(
                writer,
                "Updated: "
                        + issue.path("updateDate")
                        .asText("N/A")
        );

        writeLine(
                writer,
                "Closed: "
                        + issue.path("closeDate")
                        .asText("N/A")
        );

        writeLine(
                writer,
                "Hash: "
                        + issue.path("hash").asText("N/A")
        );

        writeLine(writer, "");

        writeLine(writer, "File:");

        writeLine(
                writer,
                ReportGenerator.extractFilePath(
                        issue,
                        project
                )
        );

        writeLine(writer, "");

        writeLine(writer, "Location:");

        writeLine(
                writer,
                extractLocation(issue)
        );

        writeLine(writer, "");

        writeLine(writer, "Issue:");

        writeLine(
                writer,
                issue.path("message").asText()
        );

        writeLine(writer, "");

        writeLine(writer, "Source Code:");

        writeSourceCode(
                writer,
                branch,
                issue
        );

        writeLine(writer, "");
    }

    // =====================================================
    // AMBIGUOUS CANDIDATES
    // =====================================================

    private void writeCandidates(
            BufferedWriter writer,
            List<JsonNode> candidates
    ) throws IOException {

        writeSection(
                writer,
                "POSSIBLE TARGET MATCHES"
        );

        writeMetric(
                writer,
                "Candidate count",
                candidates.size()
        );

        int index = 1;

        for (JsonNode candidate : candidates) {

            writeLine(writer, "");

            writeLine(
                    writer,
                    "Candidate #" + index++
            );

            writeLine(
                    writer,
                    "Issue Key: "
                            + candidate.path("key").asText()
            );

            writeLine(
                    writer,
                    "Rule: "
                            + candidate.path("rule").asText()
            );

            writeLine(
                    writer,
                    "Status: "
                            + extractStatus(candidate)
            );

            writeLine(
                    writer,
                    "File: "
                            + ReportGenerator.extractFilePath(
                            candidate,
                            project
                    )
            );

            writeLine(
                    writer,
                    "Location: "
                            + extractLocation(candidate)
            );

            writeLine(
                    writer,
                    "Hash: "
                            + candidate.path("hash").asText()
            );

            writeLine(
                    writer,
                    "Message: "
                            + candidate.path("message").asText()
            );

            if (isAccepted(candidate)) {

                writeWarning(
                        writer,
                        "CANDIDATE STATUS IS ACCEPTED"
                );
            }
        }
    }

    // =====================================================
    // SOURCE CODE
    // =====================================================

    private void writeSourceCode(
            BufferedWriter writer,
            String branch,
            JsonNode issue
    ) throws IOException, InterruptedException {

        // A fixed issue may refer to a historical location.
        // Do not display current code as the original issue.

        if (isFixed(issue)
                || "REMOVED".equals(extractStatus(issue))) {

            writeLine(
                    writer,
                    "Historical issue source is not available "
                            + "through the current source snapshot."
            );

            writeLine(
                    writer,
                    "Source omitted to avoid misleading output."
            );

            return;
        }

        JsonNode range = issue.path("textRange");

        int startLine = range.path("startLine")
                .asInt(issue.path("line").asInt(0));

        int endLine = range.path("endLine")
                .asInt(startLine);

        if (startLine <= 0 || endLine < startLine) {

            writeLine(
                    writer,
                    "No valid source location available."
            );

            return;
        }

        int from = Math.max(
                1,
                startLine - contextLines
        );

        int to = endLine + contextLines;

        JsonNode sources;

        try {

            sources = client.getSourceLines(
                    issue.path("component").asText(),
                    branch,
                    from,
                    to
            );

        } catch (IOException e) {

            writeLine(
                    writer,
                    "Source code unavailable: "
                            + e.getMessage()
            );

            return;
        }

        if (!sources.isArray() || sources.isEmpty()) {

            writeLine(
                    writer,
                    "No source code returned."
            );

            return;
        }

        writeLine(
                writer,
                "[Current analyzed snapshot: "
                        + branch + "]"
        );

        for (JsonNode source : sources) {

            int lineNumber =
                    source.path("line").asInt();

            String html =
                    source.path("code").asText();

            String code = Jsoup.parseBodyFragment(html)
                    .body()
                    .wholeText();

            String marker =
                    lineNumber >= startLine
                            && lineNumber <= endLine
                            ? ">>"
                            : "  ";

            writeLine(
                    writer,
                    "%s %5d | %s".formatted(
                            marker,
                            lineNumber,
                            code
                    )
            );
        }
    }

    // =====================================================
    // ROOT CAUSE
    // =====================================================

    private String extractRootCause(
            JsonNode rule,
            JsonNode issue
    ) {

        List<String> priorities = List.of(
                "root_cause",
                "default",
                "introduction"
        );

        JsonNode sections =
                rule.path("descriptionSections");

        for (String priority : priorities) {

            for (JsonNode section : sections) {

                if (!priority.equals(
                        section.path("key").asText()
                )) {

                    continue;
                }

                String html =
                        section.path("content").asText();

                if (html.isBlank()) {
                    continue;
                }

                String text = Jsoup.parseBodyFragment(html)
                        .body()
                        .wholeText()
                        .strip();

                if (!text.isBlank()) {

                    return text;
                }
            }
        }

        return "[Fallback: issue message]\n"
                + issue.path("message").asText();
    }

    // =====================================================
    // LOCATION
    // =====================================================

    private String extractLocation(JsonNode issue) {

        JsonNode range = issue.path("textRange");

        int startLine = range.path("startLine")
                .asInt(issue.path("line").asInt(0));

        int endLine = range.path("endLine")
                .asInt(startLine);

        if (startLine <= 0) {

            return "No specific source location.";
        }

        String location = startLine == endLine

                ? "Line " + startLine

                : "Lines " + startLine + "-" + endLine;

        if (range.hasNonNull("startOffset")
                && range.hasNonNull("endOffset")) {

            location += ", offsets "
                    + range.path("startOffset").asInt()
                    + "-"
                    + range.path("endOffset").asInt();
        }

        return location;
    }

    // =====================================================
    // SEVERITY RANK
    // =====================================================

    private int severityRank(String severity) {

        int index = SEVERITY_ORDER.indexOf(severity);

        return index >= 0
                ? index
                : SEVERITY_ORDER.size();
    }

    // =====================================================
    // REPORT FORMATTING
    // =====================================================

    private void writeHeader(
            BufferedWriter writer,
            String title
    ) throws IOException {

        writeLine(writer, SEPARATOR);

        writeLine(
                writer,
                "SONARHANDLER - " + title
        );

        writeLine(writer, SEPARATOR);

        writeLine(writer, "");
        writeLine(writer, "Application Version : " + ConsoleMenu.getApplicationVersion());
        writeLine(writer, "Generated At        : " + generatedAt);
        writeLine(writer, "Project             : " + project);
        writeLine(writer, "Baseline Branch     : " + baselineBranch);
        writeLine(writer, "Target Branch       : " + targetBranch);
        writeLine(writer, "Report Type         : " + title);
        writeLine(writer, "Issue Scope         : ALL AVAILABLE STATUSES");
        writeLine(writer, "");
    }

    private void writeSection(
            BufferedWriter writer,
            String title
    ) throws IOException {

        writeLine(writer, "");
        writeLine(writer, SEPARATOR);
        writeLine(writer, title);
        writeLine(writer, SEPARATOR);
        writeLine(writer, "");
    }

    private void writeWarning(
            BufferedWriter writer,
            String message
    ) throws IOException {

        writeLine(writer, WARNING_SEPARATOR);

        writeLine(
                writer,
                "!!! " + message + " !!!"
        );

        writeLine(writer, WARNING_SEPARATOR);
    }

    private void writeMetric(
            BufferedWriter writer,
            String label,
            long value
    ) throws IOException {

        writeLine(
                writer,
                "%-45s : %d".formatted(label, value)
        );
    }

    private void writeLine(
            BufferedWriter writer,
            String text
    ) throws IOException {

        writer.write(text);
        writer.newLine();
    }

    private void printGenerated(Path outputFile) {

        System.out.println(
                "Report generated: "
                        + outputFile.toAbsolutePath()
        );
    }
}
