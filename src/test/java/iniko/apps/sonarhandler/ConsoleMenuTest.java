package iniko.apps.sonarhandler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.*;

@ResourceLock(Resources.SYSTEM_OUT)
class ConsoleMenuTest {

    private static final ObjectMapper MAPPER =
            new ObjectMapper();

    private PrintStream originalOutput;

    private PrintStream capturedOutput;

    private ByteArrayOutputStream output;

    private final List<Scanner> scanners =
            new ArrayList<>();

    private List<JsonNode> branches;

    private List<String> files;

    // =====================================================
    // TEST LIFECYCLE
    // =====================================================

    @BeforeEach
    void setUp() {

        originalOutput = System.out;

        output = new ByteArrayOutputStream();

        capturedOutput = new PrintStream(
                output,
                true,
                StandardCharsets.UTF_8
        );

        System.setOut(capturedOutput);

        branches = List.of(
                branch("main", true, "OK"),
                branch("development", false, "ERROR"),
                branch("feature/test", false, "OK")
        );

        files = List.of(
                "src/main/java/App.java",
                "src/main/java/service/UserService.java",
                "src/test/java/AppTest.java"
        );
    }

    @AfterEach
    void tearDown() {

        System.setOut(originalOutput);

        scanners.forEach(Scanner::close);

        scanners.clear();

        capturedOutput.close();
    }

    // =====================================================
    // APPLICATION VERSION
    // =====================================================

    @Test
    @DisplayName("Application version must not be blank")
    void shouldProvideApplicationVersion() {

        String version =
                ConsoleMenu.getApplicationVersion();

        assertNotNull(version);

        assertFalse(version.isBlank());
    }

    @Test
    @DisplayName("Use development version when manifest is unavailable")
    void shouldResolveApplicationVersion() {

        String implementationVersion =
                ConsoleMenu.class
                        .getPackage()
                        .getImplementationVersion();

        String expected =
                implementationVersion == null
                        || implementationVersion.isBlank()

                        ? "development"

                        : implementationVersion;

        assertEquals(
                expected,
                ConsoleMenu.getApplicationVersion()
        );
    }

    // =====================================================
    // APPLICATION BANNER
    // =====================================================

    @Test
    @DisplayName("Display application banner and version")
    void shouldPrintApplicationBanner() {

        menu("").printBanner();

        assertOutputContains("SonarHandler");

        assertOutputContains(
                "SonarHandler v"
                        + ConsoleMenu.getApplicationVersion()
        );

        assertOutputContains(
                "SonarQube Issue Reporting & Branch Comparison Tool"
        );
    }

    // =====================================================
    // MAIN MENU
    // =====================================================

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    @DisplayName("Accept valid main menu selections")
    void shouldAcceptValidOperations(int choice) {

        assertEquals(

                choice,

                menu(choice + "\n").selectOperation()
        );
    }

    @Test
    @DisplayName("Display available main menu operations")
    void shouldDisplayMainMenu() {

        menu("0\n").selectOperation();

        assertOutputContains("MAIN MENU");

        assertOutputContains("[1] Generate issue reports");

        assertOutputContains("[2] Compare branches");

        assertOutputContains("[0] Exit");
    }

    // =====================================================
    // INPUT VALIDATION
    // =====================================================

    @ParameterizedTest
    @ValueSource(strings = {
            "abc",
            "-1",
            "3",
            "999",
            "1.5",
            "",
            "   ",
            "2147483648"
    })
    @DisplayName("Reject invalid input and request another selection")
    void shouldRejectInvalidInput(String invalidInput) {

        ConsoleMenu menu = menu(
                invalidInput + "\n1\n"
        );

        assertEquals(
                1,
                menu.selectOperation()
        );

        assertOutputContains(
                "Invalid selection. Enter a number between 0 and 2."
        );
    }

    @Test
    @DisplayName("Accept input with surrounding whitespace")
    void shouldStripInputWhitespace() {

        assertEquals(

                2,

                menu("   2   \n").selectOperation()
        );
    }

    @Test
    @DisplayName("Recover after multiple invalid selections")
    void shouldRecoverAfterRepeatedInvalidInput() {

        ConsoleMenu menu = menu(
                "abc\n-1\n99\n2\n"
        );

        assertEquals(
                2,
                menu.selectOperation()
        );

        long invalidSelections = consoleOutput()
                .lines()
                .filter(line ->
                        line.contains("Invalid selection.")
                )
                .count();

        assertEquals(3, invalidSelections);
    }

    @Test
    @DisplayName("Return exit when input reaches EOF")
    void shouldExitOnEndOfInput() {

        assertEquals(

                0,

                menu("").selectOperation()
        );
    }

    @Test
    @DisplayName("Return exit after invalid input followed by EOF")
    void shouldExitAfterInvalidInputAndEof() {

        assertEquals(

                0,

                menu("invalid\n").selectOperation()
        );

        assertOutputContains("Invalid selection.");
    }

    // =====================================================
    // STANDARD BRANCH SELECTION
    // =====================================================

    @ParameterizedTest
    @CsvSource({
            "1, main",
            "2, development",
            "3, feature/test"
    })
    @DisplayName("Select an individual branch")
    void shouldSelectIndividualBranch(
            int choice,
            String expectedBranch
    ) {

        List<JsonNode> selected =
                menu(choice + "\n")
                        .selectBranches(branches);

        assertEquals(1, selected.size());

        assertEquals(

                expectedBranch,

                selected.getFirst()
                        .path("name")
                        .asText()
        );
    }

    @Test
    @DisplayName("Select all available branches")
    void shouldSelectAllBranches() {

        List<JsonNode> selected =
                menu("4\n")
                        .selectBranches(branches);

        assertEquals(
                branches,
                selected
        );

        assertEquals(3, selected.size());
    }

    @Test
    @DisplayName("Return empty selection when going back")
    void shouldCancelBranchSelection() {

        List<JsonNode> selected =
                menu("0\n")
                        .selectBranches(branches);

        assertTrue(selected.isEmpty());
    }

    @Test
    @DisplayName("Handle empty branch collection")
    void shouldHandleEmptyBranches() {

        List<JsonNode> selected =
                menu("")
                        .selectBranches(List.of());

        assertTrue(selected.isEmpty());

        assertOutputContains(
                "No branches available."
        );
    }

    @Test
    @DisplayName("Display main branch and quality gate information")
    void shouldDisplayBranchMetadata() {

        menu("0\n")
                .selectBranches(branches);

        assertOutputContains(
                "[1] main [MAIN]"
        );

        assertOutputContains(
                "[2] development"
        );

        assertOutputContains(
                "[3] feature/test"
        );

        assertOutputContains(
                "Quality Gate: OK"
        );

        assertOutputContains(
                "Quality Gate: ERROR"
        );

        assertOutputContains(
                "[4] All branches"
        );
    }

    @Test
    @DisplayName("Display UNKNOWN when quality gate is missing")
    void shouldHandleMissingQualityGate() {

        ObjectNode branch = MAPPER.createObjectNode();

        branch.put("name", "example-branch");

        branch.put("isMain", false);

        menu("0\n")
                .selectBranches(List.of(branch));

        assertOutputContains(
                "Quality Gate: UNKNOWN"
        );
    }

    @Test
    @DisplayName("All branches selection returns an immutable list")
    void shouldReturnImmutableBranchSelection() {

        List<JsonNode> selected =
                menu("4\n")
                        .selectBranches(branches);

        assertThrows(

                UnsupportedOperationException.class,

                () -> selected.add(
                        branch("another", false, "OK")
                )
        );
    }

    // =====================================================
    // BASELINE BRANCH
    // =====================================================

    @Test
    @DisplayName("Select baseline branch")
    void shouldSelectBaselineBranch() {

        JsonNode baseline =
                menu("1\n")
                        .selectBaselineBranch(branches);

        assertNotNull(baseline);

        assertEquals(

                "main",

                baseline.path("name").asText()
        );

        assertOutputContains(
                "SELECT BASELINE BRANCH"
        );
    }

    @Test
    @DisplayName("Cancel baseline branch selection")
    void shouldCancelBaselineSelection() {

        assertNull(

                menu("0\n")
                        .selectBaselineBranch(branches)
        );
    }

    @Test
    @DisplayName("Handle missing baseline branches")
    void shouldHandleEmptyBaselineBranches() {

        assertNull(

                menu("")
                        .selectBaselineBranch(List.of())
        );

        assertOutputContains(
                "No eligible branches available."
        );
    }

    // =====================================================
    // TARGET BRANCH
    // =====================================================

    @Test
    @DisplayName("Exclude baseline from target branch selection")
    void shouldExcludeBaselineFromTargetSelection() {

        JsonNode target =
                menu("1\n")
                        .selectTargetBranch(
                                branches,
                                "main"
                        );

        assertNotNull(target);

        assertEquals(

                "development",

                target.path("name").asText()
        );

        assertOutputContains(
                "[1] development"
        );

        assertOutputContains(
                "[2] feature/test"
        );

        assertFalse(

                consoleOutput().contains("main [MAIN]")
        );
    }

    @Test
    @DisplayName("Exclude a non-main baseline branch")
    void shouldExcludeNonMainBaseline() {

        JsonNode target =
                menu("2\n")
                        .selectTargetBranch(
                                branches,
                                "development"
                        );

        assertNotNull(target);

        assertEquals(

                "feature/test",

                target.path("name").asText()
        );

        assertFalse(

                consoleOutput().contains("] development")
        );
    }

    @Test
    @DisplayName("Cancel target branch selection")
    void shouldCancelTargetSelection() {

        assertNull(

                menu("0\n")
                        .selectTargetBranch(
                                branches,
                                "main"
                        )
        );
    }

    @Test
    @DisplayName("Handle project containing only baseline branch")
    void shouldHandleNoEligibleTargetBranches() {

        List<JsonNode> singleBranch =
                List.of(branches.getFirst());

        assertNull(

                menu("")
                        .selectTargetBranch(
                                singleBranch,
                                "main"
                        )
        );

        assertOutputContains(
                "No eligible branches available."
        );
    }

    // =====================================================
    // COMPARISON CONFIRMATION
    // =====================================================

    @Test
    @DisplayName("Confirm branch comparison")
    void shouldConfirmComparison() {

        assertTrue(

                menu("1\n")
                        .confirmComparison(
                                "main",
                                "development"
                        )
        );
    }

    @Test
    @DisplayName("Cancel branch comparison")
    void shouldCancelComparison() {

        assertFalse(

                menu("0\n")
                        .confirmComparison(
                                "main",
                                "development"
                        )
        );
    }

    @Test
    @DisplayName("Display comparison scope and interpretation warnings")
    void shouldDisplayComparisonWarnings() {

        menu("0\n")
                .confirmComparison(
                        "main",
                        "development"
                );

        assertOutputContains(
                "CONFIRM BRANCH COMPARISON"
        );

        assertOutputContains("Baseline");

        assertOutputContains("main");

        assertOutputContains("Target");

        assertOutputContains("development");

        assertOutputContains(
                "ALL ISSUE STATUSES"
        );

        assertOutputContains(
                "Accepted issues are not considered fixed."
        );

        assertOutputContains(
                "Unmatched issues are not proof of correction."
        );

        assertOutputContains(
                "Ambiguous matches require manual review."
        );

        assertOutputContains(
                "[1] Start comparison"
        );
    }

    // =====================================================
    // REPORT TYPE
    // =====================================================

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    @DisplayName("Accept valid report type selections")
    void shouldSelectReportType(int choice) {

        assertEquals(

                choice,

                menu(choice + "\n")
                        .selectReportType()
        );
    }

    @Test
    @DisplayName("Display all available report types")
    void shouldDisplayReportTypes() {

        menu("0\n").selectReportType();

        assertOutputContains(
                "[1] Full report"
        );

        assertOutputContains(
                "[2] Report by severity"
        );

        assertOutputContains(
                "[3] Report by file"
        );

        assertOutputContains(
                "[0] Back"
        );
    }

    @Test
    @DisplayName("Reject invalid report type")
    void shouldRejectInvalidReportType() {

        assertEquals(

                3,

                menu("4\n3\n")
                        .selectReportType()
        );

        assertOutputContains(
                "Invalid selection. Enter a number between 0 and 3."
        );
    }

    // =====================================================
    // ISSUE SCOPE
    // =====================================================

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    @DisplayName("Accept valid issue scope selections")
    void shouldSelectIssueScope(int choice) {

        assertEquals(

                choice,

                menu(choice + "\n")
                        .selectIssueScope()
        );
    }

    @Test
    @DisplayName("Display all issue scopes")
    void shouldDisplayIssueScopes() {

        menu("0\n").selectIssueScope();

        assertOutputContains(
                "[1] All outstanding issues"
        );

        assertOutputContains(
                "[2] Non-sandboxed issues only"
        );

        assertOutputContains(
                "[3] Sandboxed issues only"
        );

        assertOutputContains(
                "[4] Accepted issues only"
        );

        assertOutputContains(
                "[5] Active issues only"
        );

        assertOutputContains(
                "Open, sandboxed and accepted issues."
        );

        assertOutputContains(
                "Accepted issues that are not marked as fixed."
        );

        assertOutputContains(
                "Excludes accepted and sandboxed issues."
        );
    }

    @Test
    @DisplayName("Reject invalid issue scope")
    void shouldRejectInvalidIssueScope() {

        assertEquals(

                4,

                menu("6\n4\n")
                        .selectIssueScope()
        );

        assertOutputContains(
                "Invalid selection. Enter a number between 0 and 5."
        );
    }

    // =====================================================
    // SEVERITY SELECTION
    // =====================================================

    @ParameterizedTest
    @CsvSource({
            "1, BLOCKER",
            "2, HIGH",
            "3, MEDIUM",
            "4, LOW",
            "5, INFO",
            "6, ALL"
    })
    @DisplayName("Select individual or all severities")
    void shouldSelectSeverity(
            int choice,
            String expectedSeverity
    ) {

        assertEquals(

                expectedSeverity,

                menu(choice + "\n")
                        .selectSeverity()
        );
    }

    @Test
    @DisplayName("Cancel severity selection")
    void shouldCancelSeveritySelection() {

        assertNull(

                menu("0\n")
                        .selectSeverity()
        );
    }

    @Test
    @DisplayName("Preserve severity ordering")
    void shouldPreserveSeverityOrder() {

        assertEquals(

                List.of(
                        "BLOCKER",
                        "HIGH",
                        "MEDIUM",
                        "LOW",
                        "INFO"
                ),

                ConsoleMenu.SEVERITIES
        );
    }

    @Test
    @DisplayName("Severity list must be immutable")
    void shouldPreventSeverityModification() {

        assertThrows(

                UnsupportedOperationException.class,

                () -> ConsoleMenu.SEVERITIES.add(
                        "INVALID"
                )
        );
    }

    @Test
    @DisplayName("Display impact-based severity explanation")
    void shouldDisplaySeverityInformation() {

        menu("0\n").selectSeverity();

        assertOutputContains(
                "Severity is based on software quality impacts."
        );

        assertOutputContains("[1] BLOCKER");

        assertOutputContains("[2] HIGH");

        assertOutputContains("[3] MEDIUM");

        assertOutputContains("[4] LOW");

        assertOutputContains("[5] INFO");

        assertOutputContains("[6] All severities");

        assertOutputContains(
                "Individual severity reports and one grouped report."
        );
    }

    @Test
    @DisplayName("Reject invalid severity selection")
    void shouldRejectInvalidSeverity() {

        assertEquals(

                "MEDIUM",

                menu("7\n3\n")
                        .selectSeverity()
        );

        assertOutputContains(
                "Invalid selection. Enter a number between 0 and 6."
        );
    }

    // =====================================================
    // FILE SELECTION
    // =====================================================

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    @DisplayName("Select file by its menu index")
    void shouldSelectFile(int choice) {

        assertEquals(

                files.get(choice - 1),

                menu(choice + "\n")
                        .selectFile(files)
        );
    }

    @Test
    @DisplayName("Cancel file selection")
    void shouldCancelFileSelection() {

        assertNull(

                menu("0\n")
                        .selectFile(files)
        );
    }

    @Test
    @DisplayName("Handle empty file collection")
    void shouldHandleEmptyFiles() {

        assertNull(

                menu("")
                        .selectFile(List.of())
        );

        assertOutputContains(
                "No files with matching issues."
        );
    }

    @Test
    @DisplayName("Display full file paths")
    void shouldDisplayFullFilePaths() {

        menu("0\n").selectFile(files);

        assertOutputContains("Available files");

        for (String file : files) {

            assertOutputContains(file);
        }
    }

    @Test
    @DisplayName("Distinguish files with identical filenames")
    void shouldDistinguishDuplicateFilenames() {

        List<String> duplicateNames = List.of(

                "src/main/java/admin/UserService.java",

                "src/main/java/publicapi/UserService.java"
        );

        assertEquals(

                duplicateNames.get(1),

                menu("2\n")
                        .selectFile(duplicateNames)
        );
    }

    @Test
    @DisplayName("Support Unicode file paths")
    void shouldSupportUnicodeFilePaths() {

        String file =
                "src/δοκιμή/Example.java";

        assertEquals(

                file,

                menu("1\n")
                        .selectFile(List.of(file))
        );

        assertOutputContains(file);
    }

    @Test
    @DisplayName("Reject invalid file selection")
    void shouldRejectInvalidFileSelection() {

        assertEquals(

                files.get(1),

                menu("4\n2\n")
                        .selectFile(files)
        );

        assertOutputContains(
                "Invalid selection. Enter a number between 0 and 3."
        );
    }

    // =====================================================
    // EOF HANDLING
    // =====================================================

    @Test
    @DisplayName("Treat EOF as cancellation across all menus")
    void shouldCancelMenusOnEndOfInput() {

        assertAll(

                () -> assertEquals(
                        0,
                        menu("").selectOperation()
                ),

                () -> assertEquals(
                        0,
                        menu("").selectReportType()
                ),

                () -> assertEquals(
                        0,
                        menu("").selectIssueScope()
                ),

                () -> assertTrue(
                        menu("")
                                .selectBranches(branches)
                                .isEmpty()
                ),

                () -> assertNull(
                        menu("")
                                .selectBaselineBranch(branches)
                ),

                () -> assertNull(
                        menu("")
                                .selectTargetBranch(
                                        branches,
                                        "main"
                                )
                ),

                () -> assertNull(
                        menu("").selectSeverity()
                ),

                () -> assertNull(
                        menu("").selectFile(files)
                ),

                () -> assertFalse(
                        menu("")
                                .confirmComparison(
                                        "main",
                                        "development"
                                )
                )
        );
    }

    // =====================================================
    // STANDARD REPORT MENU WORKFLOW
    // =====================================================

    @Test
    @DisplayName("Navigate standard severity reporting workflow")
    void shouldNavigateStandardReportWorkflow() {

        ConsoleMenu menu = menu("""
                1
                4
                2
                1
                6
                """);

        assertEquals(
                1,
                menu.selectOperation()
        );

        assertEquals(
                branches,
                menu.selectBranches(branches)
        );

        assertEquals(
                2,
                menu.selectReportType()
        );

        assertEquals(
                1,
                menu.selectIssueScope()
        );

        assertEquals(
                "ALL",
                menu.selectSeverity()
        );
    }

    // =====================================================
    // COMPARISON MENU WORKFLOW
    // =====================================================

    @Test
    @DisplayName("Navigate branch comparison workflow")
    void shouldNavigateComparisonWorkflow() {

        ConsoleMenu menu = menu("""
                2
                1
                1
                1
                """);

        assertEquals(
                2,
                menu.selectOperation()
        );

        JsonNode baseline =
                menu.selectBaselineBranch(branches);

        assertNotNull(baseline);

        String baselineName =
                baseline.path("name").asText();

        JsonNode target =
                menu.selectTargetBranch(
                        branches,
                        baselineName
                );

        assertNotNull(target);

        String targetName =
                target.path("name").asText();

        assertEquals(
                "main",
                baselineName
        );

        assertEquals(
                "development",
                targetName
        );

        assertTrue(

                menu.confirmComparison(
                        baselineName,
                        targetName
                )
        );
    }

    // =====================================================
    // TEST HELPERS
    // =====================================================

    private ConsoleMenu menu(String input) {

        Scanner scanner = new Scanner(input);

        scanners.add(scanner);

        return new ConsoleMenu(scanner);
    }

    private ObjectNode branch(
            String name,
            boolean isMain,
            String qualityGate
    ) {

        ObjectNode branch =
                MAPPER.createObjectNode();

        branch.put("name", name);

        branch.put("isMain", isMain);

        branch.putObject("status")
                .put(
                        "qualityGateStatus",
                        qualityGate
                );

        return branch;
    }

    private String consoleOutput() {

        capturedOutput.flush();

        return output.toString(
                StandardCharsets.UTF_8
        );
    }

    private void assertOutputContains(
            String expected
    ) {

        assertTrue(

                consoleOutput().contains(expected),

                () -> "Expected console output: "
                        + expected
                        + System.lineSeparator()
                        + "Actual console output:"
                        + System.lineSeparator()
                        + consoleOutput()
        );
    }
}