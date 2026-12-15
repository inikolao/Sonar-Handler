package iniko.apps.sonarhandler;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Scanner;

public class ConsoleMenu {

    private static final String SEPARATOR = "=".repeat(72);

    private static final String DIVIDER = "-".repeat(72);

    private static final String APPLICATION_NAME = "SonarHandler";

    private static final String APPLICATION_DESCRIPTION =
            "SonarQube Issue Reporting & Branch Comparison Tool";

    public static final List<String> SEVERITIES = List.of(
            "BLOCKER",
            "HIGH",
            "MEDIUM",
            "LOW",
            "INFO"
    );

    private final Scanner scanner;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ConsoleMenu(Scanner scanner) {

        this.scanner = scanner;
    }

    // =====================================================
    // APPLICATION VERSION
    // =====================================================

    public static String getApplicationVersion() {

        String version = ConsoleMenu.class
                .getPackage()
                .getImplementationVersion();

        return version == null || version.isBlank()
                ? "development"
                : version;
    }

    // =====================================================
    // APPLICATION BANNER
    // =====================================================

    public void printBanner() {

        System.out.println();

        System.out.println(SEPARATOR);

        System.out.println("""
                  ____                         _   _                 _ _
                 / ___|  ___  _ __   __ _ _ __| | | | __ _ _ __   __| | | ___ _ __
                 \\___ \\ / _ \\| '_ \\ / _` | '__| |_| |/ _` | '_ \\ / _` | |/ _ \\ '__|
                  ___) | (_) | | | | (_| | |  |  _  | (_| | | | | (_| | |  __/ |
                 |____/ \\___/|_| |_|\\__,_|_|  |_| |_|\\__,_|_| |_|\\__,_|_|\\___|_|
                """);

        System.out.printf(
                " %s v%s%n",
                APPLICATION_NAME,
                getApplicationVersion()
        );

        System.out.println(
                " " + APPLICATION_DESCRIPTION
        );

        System.out.println(SEPARATOR);

        System.out.println();
    }

    // =====================================================
    // MAIN MENU
    // =====================================================

    public int selectOperation() {

        printSection("MAIN MENU");

        printOption(
                1,
                "Generate issue reports"
        );

        printOption(
                2,
                "Compare branches"
        );

        printBackOption("Exit");

        return readChoice(
                "Select operation",
                0,
                2
        );
    }

    // =====================================================
    // BRANCH SELECTION - STANDARD REPORTS
    // =====================================================

    public List<JsonNode> selectBranches(
            List<JsonNode> branches
    ) {

        printSection("AVAILABLE BRANCHES");

        if (branches.isEmpty()) {

            printInformation(
                    "No branches available."
            );

            return List.of();
        }

        printBranches(branches);

        int allOption = branches.size() + 1;

        System.out.println();

        printOption(
                allOption,
                "All branches"
        );

        printBackOption("Back");

        int choice = readChoice(
                "Select branch",
                0,
                allOption
        );

        if (choice == 0) {

            return List.of();
        }

        if (choice == allOption) {

            return List.copyOf(branches);
        }

        return List.of(
                branches.get(choice - 1)
        );
    }

    // =====================================================
    // BASELINE BRANCH SELECTION
    // =====================================================

    public JsonNode selectBaselineBranch(
            List<JsonNode> branches
    ) {

        return selectSingleBranch(

                "SELECT BASELINE BRANCH",

                "Reference branch against which changes "
                        + "will be evaluated.",

                "Select baseline branch",

                branches
        );
    }

    // =====================================================
    // TARGET BRANCH SELECTION
    // =====================================================

    public JsonNode selectTargetBranch(
            List<JsonNode> branches,
            String baselineBranch
    ) {

        List<JsonNode> availableBranches =
                branches.stream()

                        .filter(branch ->
                                !baselineBranch.equals(
                                        branch.path("name")
                                                .asText()
                                )
                        )

                        .toList();

        return selectSingleBranch(

                "SELECT TARGET BRANCH",

                "Branch to evaluate against the selected baseline.",

                "Select target branch",

                availableBranches
        );
    }

    // =====================================================
    // SINGLE BRANCH SELECTION
    // =====================================================

    private JsonNode selectSingleBranch(
            String title,
            String description,
            String prompt,
            List<JsonNode> branches
    ) {

        printSection(title);

        printInformation(description);

        System.out.println();

        if (branches.isEmpty()) {

            printInformation(
                    "No eligible branches available."
            );

            return null;
        }

        printBranches(branches);

        printBackOption("Back");

        int choice = readChoice(
                prompt,
                0,
                branches.size()
        );

        return choice == 0

                ? null

                : branches.get(choice - 1);
    }

    // =====================================================
    // PRINT AVAILABLE BRANCHES
    // =====================================================

    private void printBranches(
            List<JsonNode> branches
    ) {

        for (int i = 0; i < branches.size(); i++) {

            JsonNode branch = branches.get(i);

            String name =
                    branch.path("name").asText();

            String qualityGate =
                    branch.path("status")
                            .path("qualityGateStatus")
                            .asText("UNKNOWN");

            boolean isMain =
                    branch.path("isMain")
                            .asBoolean(false);

            printOption(

                    i + 1,

                    name + (isMain ? " [MAIN]" : "")
            );

            printOptionDescription(
                    "Quality Gate: " + qualityGate
            );
        }
    }

    // =====================================================
    // COMPARISON CONFIRMATION
    // =====================================================

    public boolean confirmComparison(
            String baselineBranch,
            String targetBranch
    ) {

        printSection("CONFIRM BRANCH COMPARISON");

        printField(
                "Baseline",
                baselineBranch
        );

        printField(
                "Target",
                targetBranch
        );

        printField(
                "Scope",
                "ALL ISSUE STATUSES"
        );

        System.out.println();

        printInformation(
                "The comparison includes all available issue statuses:"
        );

        System.out.println();

        printInformation("  - Open");
        printInformation("  - Fixed");
        printInformation("  - Accepted");
        printInformation("  - False positives");
        printInformation("  - Sandboxed");
        printInformation("  - Other available statuses");

        System.out.println();

        System.out.println(DIVIDER);

        printInformation(
                "Accepted issues are not considered fixed."
        );

        printInformation(
                "Unmatched issues are not proof of correction."
        );

        printInformation(
                "Ambiguous matches require manual review."
        );

        System.out.println(DIVIDER);

        System.out.println();

        printOption(
                1,
                "Start comparison"
        );

        printBackOption("Back");

        return readChoice(
                "Select option",
                0,
                1
        ) == 1;
    }

    // =====================================================
    // REPORT TYPE
    // =====================================================

    public int selectReportType() {

        printSection("REPORT TYPE");

        printOption(
                1,
                "Full report"
        );

        printOptionDescription(
                "Detailed issues, root causes and source code."
        );

        System.out.println();

        printOption(
                2,
                "Report by severity"
        );

        printOptionDescription(
                "Individual or grouped severity reports."
        );

        System.out.println();

        printOption(
                3,
                "Report by file"
        );

        printOptionDescription(
                "Issues associated with a selected file."
        );

        printBackOption("Back");

        return readChoice(
                "Select report type",
                0,
                3
        );
    }

    // =====================================================
    // ISSUE SCOPE
    // =====================================================

    public int selectIssueScope() {

        printSection("ISSUE SCOPE");

        printOption(
                1,
                "All outstanding issues"
        );

        printOptionDescription(
                "Open, sandboxed and accepted issues."
        );

        System.out.println();

        printOption(
                2,
                "Non-sandboxed issues only"
        );

        printOptionDescription(
                "Open and accepted issues."
        );

        System.out.println();

        printOption(
                3,
                "Sandboxed issues only"
        );

        printOptionDescription(
                "Issues currently marked as IN_SANDBOX."
        );

        System.out.println();

        printOption(
                4,
                "Accepted issues only"
        );

        printOptionDescription(
                "Accepted issues that are not marked as fixed."
        );

        System.out.println();

        printOption(
                5,
                "Active issues only"
        );

        printOptionDescription(
                "Excludes accepted and sandboxed issues."
        );

        printBackOption("Back");

        return readChoice(
                "Select issue scope",
                0,
                5
        );
    }

    // =====================================================
    // SEVERITY SELECTION
    // =====================================================

    public String selectSeverity() {

        printSection("SELECT SEVERITY");

        printInformation(
                "Severity is based on software quality impacts."
        );

        System.out.println();

        for (int i = 0; i < SEVERITIES.size(); i++) {

            printOption(
                    i + 1,
                    SEVERITIES.get(i)
            );
        }

        int allOption = SEVERITIES.size() + 1;

        System.out.println();

        printOption(
                allOption,
                "All severities"
        );

        printOptionDescription(
                "Individual severity reports and one grouped report."
        );

        printBackOption("Back");

        int choice = readChoice(
                "Select severity",
                0,
                allOption
        );

        if (choice == 0) {

            return null;
        }

        if (choice == allOption) {

            return "ALL";
        }

        return SEVERITIES.get(choice - 1);
    }

    // =====================================================
    // FILE SELECTION
    // =====================================================

    public String selectFile(
            List<String> files
    ) {

        printSection("SELECT FILE");

        if (files.isEmpty()) {

            printInformation(
                    "No files with matching issues."
            );

            return null;
        }

        printField(
                "Available files",
                Integer.toString(files.size())
        );

        System.out.println();

        for (int i = 0; i < files.size(); i++) {

            printOption(
                    i + 1,
                    files.get(i)
            );
        }

        printBackOption("Back");

        int choice = readChoice(
                "Select file",
                0,
                files.size()
        );

        return choice == 0

                ? null

                : files.get(choice - 1);
    }

    // =====================================================
    // SECTION FORMATTING
    // =====================================================

    private void printSection(String title) {

        System.out.println();

        System.out.println(SEPARATOR);

        System.out.println(" " + title);

        System.out.println(DIVIDER);

        System.out.println();
    }

    // =====================================================
    // MENU OPTION
    // =====================================================

    private void printOption(
            int number,
            String description
    ) {

        System.out.printf(
                "  [%d] %s%n",
                number,
                description
        );
    }

    // =====================================================
    // OPTION DESCRIPTION
    // =====================================================

    private void printOptionDescription(
            String description
    ) {

        System.out.println(
                "      " + description
        );
    }

    // =====================================================
    // BACK / EXIT OPTION
    // =====================================================

    private void printBackOption(String description) {

        System.out.println();

        printOption(
                0,
                description
        );
    }

    // =====================================================
    // INFORMATION MESSAGE
    // =====================================================

    private void printInformation(String message) {

        System.out.println(
                "  " + message
        );
    }

    // =====================================================
    // KEY-VALUE FIELD
    // =====================================================

    private void printField(
            String label,
            String value
    ) {

        System.out.printf(
                "  %-18s : %s%n",
                label,
                value
        );
    }

    // =====================================================
    // INPUT VALIDATION
    // =====================================================

    private int readChoice(
            String message,
            int min,
            int max
    ) {

        System.out.println();

        System.out.println(DIVIDER);

        while (true) {

            System.out.print(
                    " " + message + ": "
            );

            System.out.flush();

            if (!scanner.hasNextLine()) {

                return 0;
            }

            String input =
                    scanner.nextLine().strip();

            try {

                int choice =
                        Integer.parseInt(input);

                if (choice >= min && choice <= max) {

                    return choice;
                }

            } catch (NumberFormatException ignored) {

                // Invalid input.
            }

            System.out.printf(
                    " Invalid selection. Enter a number between %d and %d.%n",
                    min,
                    max
            );
        }
    }
}