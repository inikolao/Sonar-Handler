package iniko.apps.sonarhandler;

import com.fasterxml.jackson.databind.JsonNode;
import org.jsoup.Jsoup;

import java.io.BufferedWriter;
import java.io.IOException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.time.Instant;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ReportGenerator {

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

    private final String branch;

    private final int contextLines;

    private final String issueScope;

    private final Instant generatedAt;

    private enum ReportType {

        FULL,
        SEVERITY,
        FILE
    }

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ReportGenerator(
            SonarClient client,
            String branch,
            int contextLines
    ) {
        this(client, branch, contextLines, "UNSPECIFIED", Instant.now());
    }

    public ReportGenerator(
            SonarClient client,
            String branch,
            int contextLines,
            String issueScope,
            Instant generatedAt
    ) {

        if (contextLines < 0) {

            throw new IllegalArgumentException(
                    "Context lines cannot be negative."
            );
        }

        this.client = client;
        this.branch = branch;
        this.contextLines = contextLines;
        this.issueScope = java.util.Objects.requireNonNull(issueScope);
        this.generatedAt = java.util.Objects.requireNonNull(generatedAt);
    }

    // =====================================================
    // ISSUE STATUS HELPERS
    // =====================================================

    private static String extractStatus(JsonNode issue) {

        return IssueComparator.extractStatus(issue);
    }

    public static boolean isSandboxed(JsonNode issue) {

        return IssueComparator.isSandboxed(issue);
    }

    public static boolean isAccepted(JsonNode issue) {

        return IssueComparator.isAccepted(issue);
    }

    public static boolean isActive(JsonNode issue) {

        return IssueComparator.isUnresolved(issue)
                && !isSandboxed(issue)
                && !isAccepted(issue);
    }

    // =====================================================
    // SEVERITY HELPERS
    // =====================================================

    public static boolean hasSeverity(
            JsonNode issue,
            String severity
    ) {

        if (issue == null) {

            return false;
        }

        for (JsonNode impact : issue.path("impacts")) {

            if (severity.equals(
                    impact.path("severity").asText()
            )) {

                return true;
            }
        }

        return false;
    }

    public static String getHighestSeverity(JsonNode issue) {

        for (String severity : SEVERITY_ORDER) {

            if ("UNCLASSIFIED".equals(severity)) {

                continue;
            }

            if (hasSeverity(issue, severity)) {

                return severity;
            }
        }

        return "UNCLASSIFIED";
    }

    // =====================================================
    // GROUP ISSUES BY HIGHEST SEVERITY
    // =====================================================

    private Map<String, List<JsonNode>> groupBySeverity(
            List<JsonNode> issues
    ) {

        Map<String, List<JsonNode>> groups =
                new LinkedHashMap<>();

        for (String severity : SEVERITY_ORDER) {

            groups.put(
                    severity,
                    new ArrayList<>()
            );
        }

        for (JsonNode issue : issues) {

            String severity =
                    getHighestSeverity(issue);

            groups.get(severity).add(issue);
        }

        return groups;
    }

    // =====================================================
    // EXTRACT FILE PATH
    // =====================================================

    public static String extractFilePath(
            JsonNode issue,
            String project
    ) {

        String component =
                issue.path("component").asText();

        String prefix = project + ":";

        if (component.startsWith(prefix)) {

            return component.substring(
                    prefix.length()
            );
        }

        return component;
    }

    // =====================================================
    // FULL REPORT
    // =====================================================

    public void generateFullReport(
            String project,
            List<JsonNode> issues,
            Path outputFile
    ) throws IOException, InterruptedException {

        generateReport(

                project,

                issues,

                outputFile,

                ReportType.FULL,

                null
        );
    }

    // =====================================================
    // SEVERITY REPORT
    // =====================================================

    public void generateSeverityReport(
            String project,
            String severity,
            List<JsonNode> issues,
            Path outputFile
    ) throws IOException, InterruptedException {

        generateReport(

                project,

                issues,

                outputFile,

                ReportType.SEVERITY,

                severity
        );
    }

    // =====================================================
    // FILE REPORT
    // =====================================================

    public void generateFileReport(
            String project,
            String file,
            List<JsonNode> issues,
            Path outputFile
    ) throws IOException, InterruptedException {

        generateReport(

                project,

                issues,

                outputFile,

                ReportType.FILE,

                file
        );
    }

    // =====================================================
    // COMMON REPORT GENERATOR
    // =====================================================

    private void generateReport(
            String project,
            List<JsonNode> issues,
            Path outputFile,
            ReportType reportType,
            String filterValue
    ) throws IOException, InterruptedException {

        Files.createDirectories(
                outputFile.toAbsolutePath().getParent()
        );

        try (BufferedWriter writer =
                     Files.newBufferedWriter(

                             outputFile,

                             StandardCharsets.UTF_8
                     )) {

            writeHeader(

                    writer,

                    project,

                    issues,

                    reportType,

                    filterValue
            );

            int index = 1;

            for (JsonNode issue : issues) {

                System.out.printf(

                        "Generating report: %d / %d%n",

                        index,

                        issues.size()
                );

                writeIssue(

                        writer,

                        issue,

                        project,

                        index,

                        reportType
                );

                index++;
            }
        }
    }

    // =====================================================
    // GROUPED SEVERITY REPORT
    // =====================================================

    public void generateGroupedSeverityReport(
            String project,
            List<JsonNode> issues,
            Path outputFile
    ) throws IOException, InterruptedException {

        Files.createDirectories(
                outputFile.toAbsolutePath().getParent()
        );

        Map<String, List<JsonNode>> groups =
                groupBySeverity(issues);

        try (BufferedWriter writer =
                     Files.newBufferedWriter(

                             outputFile,

                             StandardCharsets.UTF_8
                     )) {

            writeLine(writer, SEPARATOR);

            writeLine(
                    writer,
                    "SONARHANDLER - GROUPED SEVERITY REPORT"
            );

            writeLine(writer, SEPARATOR);

            writeMetadata(writer, project, "GROUPED SEVERITY");

            writeLine(writer, "");

            // ---------------------------------------------
            // GLOBAL ISSUE STATISTICS
            // ---------------------------------------------

            writeLine(writer, SEPARATOR);
            writeLine(writer, "ISSUE STATISTICS");
            writeLine(writer, SEPARATOR);

            writeIssueStatistics(
                    writer,
                    issues
            );

            writeAcceptedSummaryWarning(
                    writer,
                    issues
            );

            // ---------------------------------------------
            // SEVERITY DISTRIBUTION
            // ---------------------------------------------

            writeLine(writer, SEPARATOR);

            writeLine(
                    writer,
                    "SEVERITY DISTRIBUTION"
            );

            writeLine(writer, SEPARATOR);

            writeLine(writer, "");

            for (Map.Entry<String, List<JsonNode>> entry :
                    groups.entrySet()) {

                writeMetric(

                        writer,

                        entry.getKey(),

                        entry.getValue().size()
                );
            }

            writeLine(writer, "");

            int index = 1;

            // ---------------------------------------------
            // GENERATE SEVERITY GROUPS
            // ---------------------------------------------

            for (Map.Entry<String, List<JsonNode>> entry :
                    groups.entrySet()) {

                String severity =
                        entry.getKey();

                List<JsonNode> groupIssues =
                        entry.getValue();

                writeLine(writer, SEPARATOR);

                writeLine(
                        writer,
                        "SEVERITY GROUP: " + severity
                );

                writeLine(writer, SEPARATOR);

                writeLine(writer, "");

                // -----------------------------------------
                // GROUP ISSUE STATISTICS
                // -----------------------------------------

                writeIssueStatistics(

                        writer,

                        groupIssues
                );

                writeAcceptedSummaryWarning(

                        writer,

                        groupIssues
                );

                if (groupIssues.isEmpty()) {

                    writeLine(
                            writer,
                            "No issues in this severity group."
                    );

                    writeLine(writer, "");

                    continue;
                }

                for (JsonNode issue : groupIssues) {

                    System.out.printf(

                            "Grouped report [%s]: %d / %d%n",

                            severity,

                            index,

                            issues.size()
                    );

                    writeIssue(

                            writer,

                            issue,

                            project,

                            index,

                            ReportType.FULL
                    );

                    index++;
                }
            }
        }
    }

    // =====================================================
    // REPORT HEADER
    // =====================================================

    private void writeMetadata(
            BufferedWriter writer,
            String project,
            String reportType
    ) throws IOException {

        writeLine(writer, "");
        writeLine(writer, "Application Version : " + ConsoleMenu.getApplicationVersion());
        writeLine(writer, "Generated At        : " + generatedAt);
        writeLine(writer, "Project             : " + project);
        writeLine(writer, "Branch              : " + branch);
        writeLine(writer, "Report Type         : " + reportType);
        writeLine(writer, "Issue Scope         : " + issueScope);
    }

    private void writeHeader(
            BufferedWriter writer,
            String project,
            List<JsonNode> issues,
            ReportType reportType,
            String filterValue
    ) throws IOException {

        String title = switch (reportType) {

            case FULL -> "FULL ISSUE REPORT";

            case SEVERITY -> "SEVERITY REPORT";

            case FILE -> "FILE REPORT";
        };

        writeLine(writer, SEPARATOR);

        writeLine(
                writer,
                "SONARHANDLER - " + title
        );

        writeLine(writer, SEPARATOR);

        writeMetadata(writer, project, reportType.name());

        if (reportType == ReportType.SEVERITY) {

            writeLine(
                    writer,
                    "Severity: " + filterValue
            );
        }

        if (reportType == ReportType.FILE) {

            writeLine(
                    writer,
                    "File: " + filterValue
            );
        }

        writeLine(writer, "");

        writeIssueStatistics(

                writer,

                issues
        );

        writeAcceptedSummaryWarning(

                writer,

                issues
        );
    }

    // =====================================================
    // ISSUE STATISTICS
    // =====================================================

    private void writeIssueStatistics(
            BufferedWriter writer,
            List<JsonNode> issues
    ) throws IOException {

        long activeCount = issues.stream()

                .filter(ReportGenerator::isActive)

                .count();

        long sandboxedCount = issues.stream()

                .filter(ReportGenerator::isSandboxed)

                .count();

        long acceptedCount = issues.stream()

                .filter(ReportGenerator::isAccepted)

                .count();

        long nonSandboxedCount =
                issues.size() - sandboxedCount;

        long otherCount =
                issues.size()
                        - activeCount
                        - sandboxedCount
                        - acceptedCount;

        writeMetric(
                writer,
                "Total issues",
                issues.size()
        );

        writeMetric(
                writer,
                "Active issues",
                activeCount
        );

        writeMetric(
                writer,
                "Sandboxed issues",
                sandboxedCount
        );

        writeMetric(
                writer,
                "Accepted issues",
                acceptedCount
        );

        writeMetric(
                writer,
                "Non-sandboxed issues",
                nonSandboxedCount
        );

        if (otherCount > 0) {

            writeMetric(
                    writer,
                    "Other statuses",
                    otherCount
            );
        }

        writeLine(writer, "");
    }

    // =====================================================
    // ACCEPTED SUMMARY WARNING
    // =====================================================

    private void writeAcceptedSummaryWarning(
            BufferedWriter writer,
            List<JsonNode> issues
    ) throws IOException {

        long acceptedCount = issues.stream()

                .filter(ReportGenerator::isAccepted)

                .count();

        if (acceptedCount == 0) {

            return;
        }

        writeLine(writer, WARNING_SEPARATOR);

        writeLine(
                writer,
                "!!! WARNING: "
                        + acceptedCount
                        + " ACCEPTED ISSUE(S) INCLUDED !!!"
        );

        writeLine(
                writer,
                "!!! ACCEPTANCE DOES NOT IMPLY CORRECTION !!!"
        );

        writeLine(
                writer,
                "!!! ACCEPTED ISSUES MUST NOT BE COUNTED AS FIXED !!!"
        );

        writeLine(writer, WARNING_SEPARATOR);

        writeLine(writer, "");
    }

    // =====================================================
    // WRITE INDIVIDUAL ISSUE
    // =====================================================

    private void writeIssue(
            BufferedWriter writer,
            JsonNode issue,
            String project,
            int index,
            ReportType reportType
    ) throws IOException, InterruptedException {

        String ruleKey =
                issue.path("rule").asText();

        JsonNode rule = client.getRule(ruleKey);

        writeLine(writer, SEPARATOR);

        writeLine(
                writer,
                "ISSUE #%03d".formatted(index)
        );

        writeLine(writer, SEPARATOR);

        // ---------------------------------------------
        // ISSUE WARNINGS
        // ---------------------------------------------

        writeIssueWarnings(
                writer,
                issue
        );

        // ---------------------------------------------
        // RULE
        // ---------------------------------------------

        if (reportType == ReportType.FULL) {

            writeLine(
                    writer,
                    "Rule: " + ruleKey
            );
        }

        writeLine(
                writer,
                "Title: " + rule.path("name").asText()
        );

        // ---------------------------------------------
        // SEVERITY
        // ---------------------------------------------

        if (reportType != ReportType.SEVERITY) {

            writeLine(
                    writer,
                    "Severity: "
                            + issue.path("severity").asText()
            );
        }

        writeImpacts(

                writer,

                issue,

                reportType != ReportType.SEVERITY
        );

        // ---------------------------------------------
        // ISSUE TYPE
        // ---------------------------------------------

        if (reportType != ReportType.FILE) {

            writeLine(
                    writer,
                    "Type: "
                            + issue.path("type").asText()
            );
        }

        // ---------------------------------------------
        // ISSUE STATUS
        // ---------------------------------------------

        writeLine(
                writer,
                "Status: " + extractStatus(issue)
        );

        writeLine(
                writer,
                "Sandboxed: "
                        + (isSandboxed(issue) ? "YES" : "NO")
        );

        writeLine(
                writer,
                "Accepted: "
                        + (isAccepted(issue) ? "YES" : "NO")
        );

        if (isAccepted(issue)) {

            writeLine(
                    writer,
                    "Resolution: "
                            + issue.path("resolution")
                            .asText("N/A")
            );
        }

        writeLine(writer, "");

        // ---------------------------------------------
        // FILE AND LOCATION
        // ---------------------------------------------

        if (reportType != ReportType.FILE) {

            writeLine(writer, "File:");

            writeLine(

                    writer,

                    extractFilePath(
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
        }

        // ---------------------------------------------
        // ISSUE MESSAGE
        // ---------------------------------------------

        writeLine(writer, "Issue:");

        writeLine(
                writer,
                issue.path("message").asText()
        );

        writeLine(writer, "");

        // ---------------------------------------------
        // ROOT CAUSE
        // ---------------------------------------------

        if (reportType == ReportType.FULL) {

            writeLine(writer, "Root Cause:");

            writeLine(

                    writer,

                    extractRootCause(
                            rule,
                            issue
                    )
            );

            writeLine(writer, "");
        }

        // ---------------------------------------------
        // SOURCE CODE
        // ---------------------------------------------

        writeLine(writer, "Source Code:");

        writeSourceCode(
                writer,
                issue
        );

        writeLine(writer, "");

        writeLine(writer, SEPARATOR);

        writeLine(writer, "");
    }

    // =====================================================
    // INDIVIDUAL ISSUE WARNINGS
    // =====================================================

    private void writeIssueWarnings(
            BufferedWriter writer,
            JsonNode issue
    ) throws IOException {

        if (isAccepted(issue)) {

            writeLine(writer, WARNING_SEPARATOR);

            writeLine(
                    writer,
                    "!!! WARNING: ACCEPTED ISSUE - NOT FIXED !!!"
            );

            writeLine(
                    writer,
                    "!!! ACCEPTANCE DOES NOT IMPLY CORRECTION !!!"
            );

            writeLine(writer, WARNING_SEPARATOR);

            writeLine(writer, "");
        }
    }

    // =====================================================
    // WRITE IMPACTS
    // =====================================================

    private void writeImpacts(
            BufferedWriter writer,
            JsonNode issue,
            boolean includeSeverity
    ) throws IOException {

        for (JsonNode impact : issue.path("impacts")) {

            if (includeSeverity) {

                writeLine(
                        writer,
                        "Impact Severity: "
                                + impact.path("severity")
                                .asText()
                );
            }

            writeLine(
                    writer,
                    "Software Quality: "
                            + impact.path("softwareQuality")
                            .asText()
            );
        }
    }

    // =====================================================
    // EXTRACT LOCATION
    // =====================================================

    private String extractLocation(JsonNode issue) {

        JsonNode range =
                issue.path("textRange");

        if (range.hasNonNull("startLine")) {

            int startLine =
                    range.path("startLine").asInt();

            int endLine =
                    range.path("endLine").asInt(startLine);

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

        if (issue.hasNonNull("line")) {

            return "Line "
                    + issue.path("line").asInt();
        }

        return "No specific source location.";
    }

    // =====================================================
    // EXTRACT ROOT CAUSE
    // =====================================================

    private String extractRootCause(
            JsonNode rule,
            JsonNode issue
    ) {

        JsonNode sections =
                rule.path("descriptionSections");

        List<String> priorities = List.of(

                "root_cause",

                "default",

                "introduction"
        );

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
    // WRITE SOURCE CODE
    // =====================================================

    private void writeSourceCode(
            BufferedWriter writer,
            JsonNode issue
    ) throws IOException, InterruptedException {

        if (IssueComparator.isFixed(issue)
                || "REMOVED".equals(extractStatus(issue))) {

            writeLine(
                    writer,
                    "Historical issue source is not available."
            );

            writeLine(
                    writer,
                    "Source omitted to avoid misleading output."
            );

            return;
        }

        JsonNode range =
                issue.path("textRange");

        int startLine = range.path("startLine")

                .asInt(
                        issue.path("line").asInt(0)
                );

        int endLine = range.path("endLine")

                .asInt(startLine);

        if (startLine <= 0 || endLine < startLine) {

            writeLine(
                    writer,
                    "No valid source code location available."
            );

            return;
        }

        int from = Math.max(

                1,

                startLine - contextLines
        );

        int to =
                endLine + contextLines;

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

            String marker = lineNumber >= startLine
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
    // WRITE METRIC
    // =====================================================

    private void writeMetric(
            BufferedWriter writer,
            String label,
            long value
    ) throws IOException {

        writeLine(

                writer,

                "%-30s : %d".formatted(

                        label,

                        value
                )
        );
    }

    // =====================================================
    // WRITE LINE
    // =====================================================

    private void writeLine(
            BufferedWriter writer,
            String text
    ) throws IOException {

        writer.write(text);

        writer.newLine();
    }
}
