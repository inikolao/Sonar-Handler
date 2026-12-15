package iniko.apps;

import com.fasterxml.jackson.databind.JsonNode;

import iniko.apps.sonarhandler.AppConfig;
import iniko.apps.sonarhandler.ConsoleMenu;
import iniko.apps.sonarhandler.SonarClient;
import iniko.apps.sonarhandler.ReportGenerator;
import iniko.apps.sonarhandler.IssueComparator;
import iniko.apps.sonarhandler.ComparisonReportGenerator;

import java.io.IOException;

import java.net.URLEncoder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;

public class Main {

    private static final String SEPARATOR = "=".repeat(72);

    private static final int EXIT_SUCCESS = 0;
    private static final int EXIT_ERROR = 1;
    private static final int EXIT_CONFIGURATION_ERROR = 2;
    private static final int EXIT_AUTHENTICATION_ERROR = 3;
    private static final int EXIT_INTERRUPTED = 130;

    // =====================================================
    // MAIN
    // =====================================================

    public static void main(String[] args) {

        System.exit(run());
    }

    // =====================================================
    // APPLICATION
    // =====================================================

    private static int run() {

        AppConfig config;

        try {

            config = AppConfig.load();

        } catch (IOException | IllegalArgumentException e) {

            printError("Configuration error: " + e.getMessage());

            return EXIT_CONFIGURATION_ERROR;

        } catch (RuntimeException e) {

            printError("Unable to initialize application configuration.");

            return EXIT_ERROR;
        }

        try {

            return runApplication(config);

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

            printError("Operation interrupted.");

            return EXIT_INTERRUPTED;

        } catch (IOException e) {

            printError(e.getMessage());

            return EXIT_ERROR;

        } catch (RuntimeException e) {

            printError(
                    "Unexpected application error: "
                            + e.getClass().getSimpleName()
            );

            return EXIT_ERROR;
        }
    }

    // =====================================================
    // APPLICATION SESSION
    // =====================================================

    private static int runApplication(
            AppConfig config
    ) throws IOException, InterruptedException {

        SonarClient client = new SonarClient(
                config.getUrl(),
                config.getToken()
        );

        boolean operationFailed = false;

        try (Scanner scanner = new Scanner(System.in)) {

            ConsoleMenu menu = new ConsoleMenu(scanner);

            menu.printBanner();

            printInformation("Validating authentication...");

            if (!client.validateAuthentication()) {

                printError(
                        "Authentication failed. Check your SonarQube token."
                );

                return EXIT_AUTHENTICATION_ERROR;
            }

            printSuccess("Authentication successful.");

            System.out.println();

            System.out.println(
                    "Server:  " + config.getUrl()
            );

            System.out.println(
                    "Project: " + config.getProject()
            );

            System.out.println(
                    "Reports: " + config.getReportsDirectory()
            );

            // =============================================
            // MAIN APPLICATION LOOP
            // =============================================

            while (true) {

                int operation = menu.selectOperation();

                if (operation == 0) {

                    break;
                }

                try {

                    boolean successful = switch (operation) {

                        case 1 -> handleIssueReports(
                                client,
                                menu,
                                config
                        );

                        case 2 -> handleBranchComparison(
                                client,
                                menu,
                                config
                        );

                        default -> {

                            printError("Invalid operation.");

                            yield false;
                        }
                    };

                    if (!successful) {

                        operationFailed = true;
                    }

                } catch (IOException e) {

                    operationFailed = true;

                    printError(
                            "Operation failed: " + e.getMessage()
                    );

                } catch (RuntimeException e) {

                    operationFailed = true;

                    printError(
                            "Unexpected operation error: "
                                    + e.getClass().getSimpleName()
                    );
                }
            }

            // =============================================
            // APPLICATION TERMINATION
            // =============================================

            printSection("SESSION COMPLETED");

            if (operationFailed) {

                printWarning(
                        "One or more operations failed during this session."
                );

                printInformation("Exit code: " + EXIT_ERROR);

                return EXIT_ERROR;
            }

            printSuccess("SonarHandler terminated successfully.");

            return EXIT_SUCCESS;
        }
    }

    // =====================================================
    // STANDARD ISSUE REPORTS
    // =====================================================

    private static boolean handleIssueReports(
            SonarClient client,
            ConsoleMenu menu,
            AppConfig config
    ) throws IOException, InterruptedException {

        String project = config.getProject();

        List<JsonNode> branches =
                client.getBranches(project);

        if (branches.isEmpty()) {

            printWarning("No branches available.");

            return true;
        }

        List<JsonNode> selectedBranches =
                menu.selectBranches(branches);

        if (selectedBranches.isEmpty()) {

            return true;
        }

        int reportType = menu.selectReportType();

        if (reportType == 0) {

            return true;
        }

        int scope = menu.selectIssueScope();

        if (scope == 0) {

            return true;
        }

        String severity = null;
        String file = null;

        // -------------------------------------------------
        // SEVERITY SELECTION
        // -------------------------------------------------

        if (reportType == 2) {

            severity = menu.selectSeverity();

            if (severity == null) {

                return true;
            }
        }

        // -------------------------------------------------
        // COLLECT OUTSTANDING BRANCH ISSUES
        // -------------------------------------------------

        Map<String, List<JsonNode>> branchIssues =
                collectBranchIssues(
                        client,
                        project,
                        selectedBranches,
                        config.getPageSize(),
                        scope
                );

        boolean successful =
                branchIssues.size() == selectedBranches.size();

        if (branchIssues.isEmpty()) {

            printError("No branch data could be collected.");

            return false;
        }

        if (!successful) {

            printWarning(
                    "Some branches could not be collected. "
                            + "Reports will be generated for available branches."
            );
        }

        // -------------------------------------------------
        // FILE SELECTION
        // -------------------------------------------------

        if (reportType == 3) {

            List<String> files =
                    branchIssues.values()
                            .stream()
                            .flatMap(List::stream)
                            .map(issue ->
                                    ReportGenerator.extractFilePath(
                                            issue,
                                            project
                                    )
                            )
                            .filter(path -> !path.isBlank())
                            .distinct()
                            .sorted()
                            .toList();

            file = menu.selectFile(files);

            if (file == null) {

                return successful;
            }
        }

        // -------------------------------------------------
        // GENERATE REPORTS PER BRANCH
        // -------------------------------------------------

        Instant generatedAt = Instant.now();

        for (Map.Entry<String, List<JsonNode>> entry :
                branchIssues.entrySet()) {

            String branch = entry.getKey();

            List<JsonNode> issues = entry.getValue();

            try {

                generateReport(
                        client,
                        config,
                        branch,
                        issues,
                        reportType,
                        scope,
                        severity,
                        file,
                        generatedAt
                );

            } catch (IOException e) {

                successful = false;

                printError(
                        "Report generation failed for branch: "
                                + branch
                );

                printError(e.getMessage());
            }
        }

        if (successful) {

            printSuccess("Report operation completed.");

        } else {

            printWarning(
                    "Report operation completed with errors."
            );
        }

        return successful;
    }

    // =====================================================
    // BRANCH COMPARISON
    // =====================================================

    private static boolean handleBranchComparison(
            SonarClient client,
            ConsoleMenu menu,
            AppConfig config
    ) throws IOException, InterruptedException {

        String project = config.getProject();

        int pageSize = config.getPageSize();

        int contextLines = config.getContextLines();

        List<JsonNode> branches =
                client.getBranches(project);

        if (branches.size() < 2) {

            printWarning(
                    "At least two branches are required for comparison."
            );

            return true;
        }

        // -------------------------------------------------
        // SELECT BASELINE
        // -------------------------------------------------

        JsonNode baselineNode =
                menu.selectBaselineBranch(branches);

        if (baselineNode == null) {

            return true;
        }

        String baselineBranch =
                baselineNode.path("name").asText();

        // -------------------------------------------------
        // SELECT TARGET
        // -------------------------------------------------

        JsonNode targetNode =
                menu.selectTargetBranch(
                        branches,
                        baselineBranch
                );

        if (targetNode == null) {

            return true;
        }

        String targetBranch =
                targetNode.path("name").asText();

        if (baselineBranch.equals(targetBranch)) {

            printError(
                    "Baseline and target branches must differ."
            );

            return false;
        }

        // -------------------------------------------------
        // CONFIRM COMPARISON
        // -------------------------------------------------

        if (!menu.confirmComparison(
                baselineBranch,
                targetBranch
        )) {

            return true;
        }

        // -------------------------------------------------
        // COLLECT BASELINE ISSUES
        // -------------------------------------------------

        printSection(
                "COLLECTING BASELINE: " + baselineBranch
        );

        List<JsonNode> baselineIssues =
                client.getAllIssues(
                        project,
                        baselineBranch,
                        pageSize
                );

        printIssueStatistics(baselineIssues);

        // -------------------------------------------------
        // COLLECT TARGET ISSUES
        // -------------------------------------------------

        printSection(
                "COLLECTING TARGET: " + targetBranch
        );

        List<JsonNode> targetIssues =
                client.getAllIssues(
                        project,
                        targetBranch,
                        pageSize
                );

        printIssueStatistics(targetIssues);

        // -------------------------------------------------
        // COMPARE ISSUES
        // -------------------------------------------------

        printSection("COMPARING BRANCHES");

        System.out.println(
                "Baseline: " + baselineBranch
        );

        System.out.println(
                "Target:   " + targetBranch
        );

        System.out.println();

        IssueComparator comparator =
                new IssueComparator();

        IssueComparator.ComparisonResult result =
                comparator.compare(
                        baselineIssues,
                        targetIssues
                );

        printComparisonStatistics(result);

        // -------------------------------------------------
        // OUTPUT DIRECTORY
        // -------------------------------------------------

        Path outputDirectory =
                config.getReportsDirectory()
                        .resolve(safePathSegment(project))
                        .resolve("comparisons")
                        .resolve(
                                safePathSegment(baselineBranch)
                                        + "-vs-"
                                        + safePathSegment(targetBranch)
                        );

        // -------------------------------------------------
        // GENERATE COMPARISON REPORTS
        // -------------------------------------------------

        printSection("GENERATING COMPARISON REPORTS");

        Instant generatedAt = Instant.now();

        ComparisonReportGenerator generator =
                new ComparisonReportGenerator(
                        client,
                        project,
                        baselineBranch,
                        targetBranch,
                        contextLines,
                        generatedAt
                );

        generator.generateReports(
                result,
                outputDirectory
        );

        // -------------------------------------------------
        // COMPLETION
        // -------------------------------------------------

        printSection("COMPARISON COMPLETED");

        System.out.println(
                "Baseline: " + baselineBranch
        );

        System.out.println(
                "Target:   " + targetBranch
        );

        System.out.println();

        System.out.println("Reports directory:");

        System.out.println(
                outputDirectory.toAbsolutePath()
        );

        printSuccess("Branch comparison completed successfully.");

        return true;
    }

    // =====================================================
    // COMPARISON ISSUE STATISTICS
    // =====================================================

    private static void printIssueStatistics(
            List<JsonNode> issues
    ) {

        long unresolved = issues.stream()
                .filter(IssueComparator::isUnresolved)
                .count();

        long resolved = issues.stream()
                .filter(IssueComparator::isResolved)
                .count();

        long fixed = issues.stream()
                .filter(IssueComparator::isFixed)
                .count();

        long accepted = issues.stream()
                .filter(IssueComparator::isAccepted)
                .count();

        long sandboxed = issues.stream()
                .filter(IssueComparator::isSandboxed)
                .count();

        long unknown = issues.size()
                - unresolved
                - resolved;

        System.out.println();

        System.out.printf(
                "%-30s : %d%n",
                "Total issues",
                issues.size()
        );

        System.out.printf(
                "%-30s : %d%n",
                "Unresolved issues",
                unresolved
        );

        System.out.printf(
                "%-30s : %d%n",
                "Resolved issues",
                resolved
        );

        System.out.printf(
                "%-30s : %d%n",
                "Fixed issues",
                fixed
        );

        System.out.printf(
                "%-30s : %d%n",
                "Sandboxed issues",
                sandboxed
        );

        System.out.printf(
                "%-30s : %d%n",
                "Accepted issues",
                accepted
        );

        System.out.printf(
                "%-30s : %d%n",
                "Unknown status",
                unknown
        );

        if (accepted > 0) {

            printAcceptedWarning(accepted);
        }
    }

    // =====================================================
    // COMPARISON STATISTICS
    // =====================================================

    private static void printComparisonStatistics(
            IssueComparator.ComparisonResult result
    ) {

        printSection("COMPARISON RESULTS");

        System.out.printf(
                "%-35s : %d%n",
                "Baseline total issues",
                result.baselineTotal()
        );

        System.out.printf(
                "%-35s : %d%n",
                "Target total issues",
                result.targetTotal()
        );

        System.out.printf(
                "%-35s : %d%n",
                "Matched issue pairs",
                result.matchedCount()
        );

        System.out.printf(
                "%-35s : %d%n",
                "Unmatched baseline issues",
                result.baselineTotal()
                        - result.matchedCount()
        );

        System.out.printf(
                "%-35s : %d%n",
                "Unmatched target issues",
                result.targetTotal()
                        - result.matchedCount()
        );

        System.out.println();

        for (IssueComparator.Classification classification :
                IssueComparator.Classification.values()) {

            System.out.printf(
                    "%-35s : %d%n",
                    classification.name(),
                    result.count(classification)
            );
        }

        System.out.println();

        System.out.printf(
                "%-35s : %d%n",
                "Accepted warning entries",
                result.acceptedEntries().size()
        );

        System.out.printf(
                "%-35s : %d%n",
                "Sandboxed warning entries",
                result.sandboxedEntries().size()
        );

        if (!result.acceptedEntries().isEmpty()) {

            System.out.println();

            System.out.println("!".repeat(72));

            System.out.println(
                    "!!! ACCEPTED ISSUES WARNING !!!"
            );

            System.out.println(
                    "Accepted issues must not be counted as fixed."
            );

            System.out.println("!".repeat(72));
        }

        if (result.count(
                IssueComparator.Classification.AMBIGUOUS
        ) > 0) {

            System.out.println();

            System.out.println("!".repeat(72));

            System.out.println(
                    "!!! AMBIGUOUS MATCHES DETECTED !!!"
            );

            System.out.println(
                    "Manual review is required."
            );

            System.out.println("!".repeat(72));
        }
    }

    // =====================================================
    // COLLECT STANDARD BRANCH ISSUES
    // =====================================================

    private static Map<String, List<JsonNode>> collectBranchIssues(
            SonarClient client,
            String project,
            List<JsonNode> selectedBranches,
            int pageSize,
            int scope
    ) throws InterruptedException {

        Map<String, List<JsonNode>> result =
                new LinkedHashMap<>();

        for (JsonNode branchNode : selectedBranches) {

            String branch =
                    branchNode.path("name").asText();

            printSection(
                    "COLLECTING OUTSTANDING ISSUES: " + branch
            );

            try {

                List<JsonNode> issues =
                        client.getOutstandingIssues(
                                project,
                                branch,
                                pageSize
                        );

                printOutstandingStatistics(issues);

                List<JsonNode> filteredIssues =
                        filterByScope(
                                issues,
                                scope
                        );

                System.out.println();

                System.out.println(
                        "Selected scope: " + scopeName(scope)
                );

                System.out.println(
                        "Issues after filtering: "
                                + filteredIssues.size()
                );

                result.put(
                        branch,
                        filteredIssues
                );

            } catch (IOException e) {

                printError(
                        "Issue collection failed for branch: "
                                + branch
                );

                printError(e.getMessage());
            }
        }

        return result;
    }

    // =====================================================
    // OUTSTANDING ISSUE STATISTICS
    // =====================================================

    private static void printOutstandingStatistics(
            List<JsonNode> issues
    ) {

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

        System.out.println();

        System.out.printf(
                "%-30s : %d%n",
                "Total outstanding issues",
                issues.size()
        );

        System.out.printf(
                "%-30s : %d%n",
                "Active issues",
                activeCount
        );

        System.out.printf(
                "%-30s : %d%n",
                "Sandboxed issues",
                sandboxedCount
        );

        System.out.printf(
                "%-30s : %d%n",
                "Accepted issues",
                acceptedCount
        );

        System.out.printf(
                "%-30s : %d%n",
                "Non-sandboxed issues",
                nonSandboxedCount
        );

        if (otherCount > 0) {

            System.out.printf(
                    "%-30s : %d%n",
                    "Other statuses",
                    otherCount
            );
        }

        if (acceptedCount > 0) {

            printAcceptedWarning(acceptedCount);
        }
    }

    // =====================================================
    // GENERATE STANDARD REPORT
    // =====================================================

    private static void generateReport(
            SonarClient client,
            AppConfig config,
            String branch,
            List<JsonNode> issues,
            int reportType,
            int scope,
            String severity,
            String file,
            Instant generatedAt
    ) throws IOException, InterruptedException {

        String project = config.getProject();

        ReportGenerator generator =
                new ReportGenerator(
                        client,
                        branch,
                        config.getContextLines(),
                        scopeName(scope),
                        generatedAt
                );

        Path outputDirectory =
                config.getReportsDirectory()
                        .resolve(safePathSegment(project))
                        .resolve(safePathSegment(branch));

        String suffix = scopeSuffix(scope);

        Path outputFile;

        printSection(
                "GENERATING REPORT: " + branch
        );

        System.out.println(
                "Issue scope: " + scopeName(scope)
        );

        System.out.println(
                "Issues in selected scope: " + issues.size()
        );

        switch (reportType) {

            // =============================================
            // FULL REPORT
            // =============================================

            case 1 -> {

                outputFile = outputDirectory.resolve(
                        "full-report" + suffix + ".txt"
                );

                generator.generateFullReport(
                        project,
                        issues,
                        outputFile
                );
            }

            // =============================================
            // SEVERITY REPORT
            // =============================================

            case 2 -> {

                boolean allSeverities =
                        "ALL".equals(severity);

                List<String> selectedSeverities =
                        allSeverities
                                ? ConsoleMenu.SEVERITIES
                                : List.of(severity);

                for (String selectedSeverity :
                        selectedSeverities) {

                    List<JsonNode> filteredIssues =
                            issues.stream()
                                    .filter(issue ->
                                            ReportGenerator.hasSeverity(
                                                    issue,
                                                    selectedSeverity
                                            )
                                    )
                                    .toList();

                    Path severityOutputFile =
                            outputDirectory.resolve(
                                    "severity-"
                                            + selectedSeverity.toLowerCase(
                                            Locale.ROOT
                                    )
                                            + suffix
                                            + ".txt"
                            );

                    System.out.printf(
                            "Severity: %s | Issues: %d%n",
                            selectedSeverity,
                            filteredIssues.size()
                    );

                    generator.generateSeverityReport(
                            project,
                            selectedSeverity,
                            filteredIssues,
                            severityOutputFile
                    );

                    printGenerated(severityOutputFile);
                }

                // -----------------------------------------
                // GROUPED SEVERITY REPORT
                // -----------------------------------------

                if (allSeverities) {

                    Path groupedOutputFile =
                            outputDirectory.resolve(
                                    "severity-all"
                                            + suffix
                                            + ".txt"
                            );

                    printInformation(
                            "Generating grouped severity report..."
                    );

                    generator.generateGroupedSeverityReport(
                            project,
                            issues,
                            groupedOutputFile
                    );

                    printGenerated(groupedOutputFile);
                }

                return;
            }

            // =============================================
            // FILE REPORT
            // =============================================

            case 3 -> {

                List<JsonNode> filteredIssues =
                        issues.stream()
                                .filter(issue ->
                                        file.equals(
                                                ReportGenerator.extractFilePath(
                                                        issue,
                                                        project
                                                )
                                        )
                                )
                                .toList();

                outputFile = outputDirectory
                        .resolve("files")
                        .resolve(
                                safePathSegment(file)
                                        + suffix
                                        + ".txt"
                        );

                generator.generateFileReport(
                        project,
                        file,
                        filteredIssues,
                        outputFile
                );
            }

            default -> throw new IllegalArgumentException(
                    "Invalid report type: " + reportType
            );
        }

        printGenerated(outputFile);
    }

    // =====================================================
    // SCOPE FILTER
    // =====================================================

    private static List<JsonNode> filterByScope(
            List<JsonNode> issues,
            int scope
    ) {

        return switch (scope) {

            case 1 -> issues;

            case 2 -> issues.stream()
                    .filter(issue ->
                            !ReportGenerator.isSandboxed(issue)
                    )
                    .toList();

            case 3 -> issues.stream()
                    .filter(ReportGenerator::isSandboxed)
                    .toList();

            case 4 -> issues.stream()
                    .filter(ReportGenerator::isAccepted)
                    .toList();

            case 5 -> issues.stream()
                    .filter(ReportGenerator::isActive)
                    .toList();

            default -> throw new IllegalArgumentException(
                    "Invalid issue scope: " + scope
            );
        };
    }

    // =====================================================
    // SCOPE NAME
    // =====================================================

    private static String scopeName(int scope) {

        return switch (scope) {

            case 1 -> "ALL OUTSTANDING";

            case 2 -> "NON-SANDBOXED";

            case 3 -> "SANDBOXED ONLY";

            case 4 -> "ACCEPTED ONLY";

            case 5 -> "ACTIVE ONLY";

            default -> throw new IllegalArgumentException(
                    "Invalid issue scope: " + scope
            );
        };
    }

    // =====================================================
    // REPORT SUFFIX
    // =====================================================

    private static String scopeSuffix(int scope) {

        return switch (scope) {

            case 1 -> "";

            case 2 -> "-non-sandboxed";

            case 3 -> "-sandboxed";

            case 4 -> "-accepted";

            case 5 -> "-active";

            default -> throw new IllegalArgumentException(
                    "Invalid issue scope: " + scope
            );
        };
    }

    // =====================================================
    // SAFE PATH SEGMENT
    // =====================================================

    private static String safePathSegment(String value) {

        if (value == null || value.isBlank()) {

            throw new IllegalArgumentException(
                    "Path segment cannot be empty."
            );
        }

        String encoded = URLEncoder.encode(
                value,
                StandardCharsets.UTF_8
        );

        if (encoded.equals(".") || encoded.equals("..")) {

            throw new IllegalArgumentException(
                    "Invalid path segment: " + value
            );
        }

        return encoded;
    }

    // =====================================================
    // ACCEPTED WARNING
    // =====================================================

    private static void printAcceptedWarning(long acceptedCount) {

        System.out.println();

        System.out.println("!".repeat(72));

        System.out.println(
                "!!! WARNING: "
                        + acceptedCount
                        + " ACCEPTED ISSUE(S) DETECTED !!!"
        );

        System.out.println(
                "!!! ACCEPTANCE DOES NOT IMPLY CORRECTION !!!"
        );

        System.out.println(
                "!!! ACCEPTED ISSUES MUST NOT BE COUNTED AS FIXED !!!"
        );

        System.out.println("!".repeat(72));
    }

    // =====================================================
    // CONSOLE FORMATTING
    // =====================================================

    private static void printSection(String title) {

        System.out.println();

        System.out.println(SEPARATOR);

        System.out.println(" " + title);

        System.out.println(SEPARATOR);
    }

    private static void printGenerated(Path outputFile) {

        printSuccess("Report generated successfully.");

        System.out.println(
                "     " + outputFile.toAbsolutePath()
        );
    }

    private static void printInformation(String message) {

        System.out.println("[INFO] " + message);
    }

    private static void printSuccess(String message) {

        System.out.println("[OK] " + message);
    }

    private static void printWarning(String message) {

        System.out.println("[WARN] " + message);
    }

    private static void printError(String message) {

        System.err.println("[ERROR] " + message);
    }
}
