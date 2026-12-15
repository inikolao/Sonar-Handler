package iniko.apps.sonarhandler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.Writer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.List;
import java.util.Map;
import java.util.Properties;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AppConfigTest {

    private static final String URL =
            "https://sonarqube.example.com";

    private static final String TOKEN =
            "synthetic-test-token";

    private static final String PROJECT =
            "example-project";

    private static final List<String> ENVIRONMENT_KEYS =
            List.of(
                    "SONAR_URL",
                    "SONAR_TOKEN",
                    "SONAR_PROJECT",
                    "SONAR_PAGE_SIZE",
                    "SONAR_CONTEXT_LINES",
                    "SONAR_REPORTS_DIRECTORY"
            );

    @TempDir
    Path tempDirectory;

    private Path configFile;

    private Properties properties;

    @BeforeEach
    void setUp() {

        configFile =
                tempDirectory.resolve("config.properties");

        properties = new Properties();

        properties.setProperty("sonar.url", URL);

        properties.setProperty("sonar.token", TOKEN);

        properties.setProperty("sonar.project", PROJECT);
    }

    // =====================================================
    // VALID CONFIGURATION
    // =====================================================

    @Test
    @DisplayName("Load valid configuration")
    void shouldLoadValidConfiguration() throws Exception {

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertAll(

                () -> assertValue(
                        result,
                        "url",
                        URL
                ),

                () -> assertValue(
                        result,
                        "project",
                        PROJECT
                ),

                () -> assertValue(
                        result,
                        "tokenMatches",
                        "true"
                )
        );
    }

    // =====================================================
    // DEFAULT VALUES
    // =====================================================

    @Test
    @DisplayName("Use default optional configuration values")
    void shouldUseDefaultValues() throws Exception {

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertAll(

                () -> assertValue(
                        result,
                        "pageSize",
                        "100"
                ),

                () -> assertValue(
                        result,
                        "contextLines",
                        "5"
                ),

                () -> assertValue(
                        result,
                        "reportsDirectory",
                        tempDirectory
                                .resolve("reports")
                                .toAbsolutePath()
                                .normalize()
                                .toString()
                )
        );
    }

    @Test
    @DisplayName("Load custom optional configuration")
    void shouldLoadCustomValues() throws Exception {

        Path reportsDirectory =
                tempDirectory.resolve("custom-reports");

        properties.setProperty(
                "sonar.pageSize",
                "250"
        );

        properties.setProperty(
                "sonar.contextLines",
                "10"
        );

        properties.setProperty(
                "reports.directory",
                reportsDirectory.toString()
        );

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertAll(

                () -> assertValue(
                        result,
                        "pageSize",
                        "250"
                ),

                () -> assertValue(
                        result,
                        "contextLines",
                        "10"
                ),

                () -> assertValue(
                        result,
                        "reportsDirectory",
                        reportsDirectory.toString()
                )
        );
    }

    @Test
    @DisplayName("Blank optional properties use defaults")
    void shouldUseDefaultsForBlankValues() throws Exception {

        properties.setProperty(
                "sonar.pageSize",
                "   "
        );

        properties.setProperty(
                "sonar.contextLines",
                ""
        );

        properties.setProperty(
                "reports.directory",
                "   "
        );

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertValue(result, "pageSize", "100");

        assertValue(result, "contextLines", "5");

        assertValue(
                result,
                "reportsDirectory",
                tempDirectory.resolve("reports").toString()
        );
    }

    // =====================================================
    // REQUIRED CONFIGURATION
    // =====================================================

    @ParameterizedTest
    @ValueSource(strings = {
            "sonar.url",
            "sonar.token",
            "sonar.project"
    })
    @DisplayName("Reject missing required configuration")
    void shouldRejectMissingRequiredValue(
            String property
    ) throws Exception {

        properties.remove(property);

        writeConfiguration();

        var result = executeConfig();

        assertConfigurationError(

                result,

                "Missing required configuration: "
                        + property
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "sonar.url",
            "sonar.token",
            "sonar.project"
    })
    @DisplayName("Reject blank required configuration")
    void shouldRejectBlankRequiredValue(
            String property
    ) throws Exception {

        properties.setProperty(
                property,
                "   "
        );

        writeConfiguration();

        var result = executeConfig();

        assertConfigurationError(

                result,

                "Missing required configuration: "
                        + property
        );
    }

    // =====================================================
    // URL VALIDATION
    // =====================================================

    @ParameterizedTest
    @ValueSource(strings = {
            "https://sonarqube.example.com",
            "https://sonarqube.example.com:8443",
            "https://sonarqube.example.com/sonarqube",
            "https://sonarqube.example.com/",
            "https://localhost",
            "HTTPS://sonarqube.example.com"
    })
    @DisplayName("Accept valid HTTPS server URLs")
    void shouldAcceptValidUrls(
            String url
    ) throws Exception {

        properties.setProperty(
                "sonar.url",
                url
        );

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertValue(
                result,
                "url",
                url
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://sonarqube.example.com",
            "ftp://sonarqube.example.com",
            "sonarqube.example.com",
            "/sonarqube"
    })
    @DisplayName("Reject non-HTTPS URLs")
    void shouldRejectNonHttpsUrls(
            String url
    ) throws Exception {

        properties.setProperty(
                "sonar.url",
                url
        );

        writeConfiguration();

        assertConfigurationError(

                executeConfig(),

                "SonarQube server URL must use HTTPS."
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://",
            "https://invalid host",
            "https://example.com/%invalid"
    })
    @DisplayName("Reject malformed URLs")
    void shouldRejectMalformedUrls(
            String url
    ) throws Exception {

        properties.setProperty(
                "sonar.url",
                url
        );

        writeConfiguration();

        assertConfigurationError(

                executeConfig(),

                "Invalid SonarQube server URL."
        );
    }

    @Test
    @DisplayName("Reject HTTPS URL without host")
    void shouldRejectMissingHost() throws Exception {

        properties.setProperty(
                "sonar.url",
                "https:/sonarqube"
        );

        writeConfiguration();

        assertConfigurationError(

                executeConfig(),

                "SonarQube server URL must contain a valid host."
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://user@example.com",
            "https://user:password@example.com",
            "https://example.com?parameter=value",
            "https://example.com#fragment"
    })
    @DisplayName("Reject credentials, query parameters and fragments")
    void shouldRejectUnsafeUrlComponents(
            String url
    ) throws Exception {

        properties.setProperty(
                "sonar.url",
                url
        );

        writeConfiguration();

        assertConfigurationError(

                executeConfig(),

                "SonarQube server URL must not contain "
                        + "credentials, query parameters or fragments."
        );
    }

    // =====================================================
    // PAGE SIZE VALIDATION
    // =====================================================

    @ParameterizedTest
    @ValueSource(ints = {
            1,
            100,
            250,
            500
    })
    @DisplayName("Accept valid page size including boundaries")
    void shouldAcceptValidPageSize(
            int pageSize
    ) throws Exception {

        properties.setProperty(
                "sonar.pageSize",
                Integer.toString(pageSize)
        );

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertValue(

                result,

                "pageSize",

                Integer.toString(pageSize)
        );
    }

    @ParameterizedTest
    @ValueSource(ints = {
            -100,
            -1,
            0,
            501,
            1000
    })
    @DisplayName("Reject page size outside allowed range")
    void shouldRejectInvalidPageSize(
            int pageSize
    ) throws Exception {

        properties.setProperty(
                "sonar.pageSize",
                Integer.toString(pageSize)
        );

        writeConfiguration();

        assertConfigurationError(

                executeConfig(),

                "sonar.pageSize must be between 1 and 500."
        );
    }

    // =====================================================
    // INTEGER VALIDATION
    // =====================================================

    @ParameterizedTest
    @CsvSource({
            "sonar.pageSize, abc",
            "sonar.pageSize, 10.5",
            "sonar.pageSize, 2147483648",
            "sonar.contextLines, abc",
            "sonar.contextLines, 5.5",
            "sonar.contextLines, 2147483648"
    })
    @DisplayName("Reject invalid integer configuration")
    void shouldRejectInvalidInteger(
            String property,
            String value
    ) throws Exception {

        properties.setProperty(
                property,
                value
        );

        writeConfiguration();

        assertConfigurationError(

                executeConfig(),

                "Invalid integer configuration: "
                        + property
        );
    }

    // =====================================================
    // CONTEXT LINES
    // =====================================================

    @ParameterizedTest
    @ValueSource(ints = {
            0,
            1,
            5,
            10,
            100
    })
    @DisplayName("Accept non-negative context lines")
    void shouldAcceptValidContextLines(
            int contextLines
    ) throws Exception {

        properties.setProperty(

                "sonar.contextLines",

                Integer.toString(contextLines)
        );

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertValue(

                result,

                "contextLines",

                Integer.toString(contextLines)
        );
    }

    @ParameterizedTest
    @ValueSource(ints = {
            -1,
            -5,
            -100
    })
    @DisplayName("Reject negative context lines")
    void shouldRejectNegativeContextLines(
            int contextLines
    ) throws Exception {

        properties.setProperty(

                "sonar.contextLines",

                Integer.toString(contextLines)
        );

        writeConfiguration();

        assertConfigurationError(

                executeConfig(),

                "sonar.contextLines cannot be negative."
        );
    }

    // =====================================================
    // REPORT DIRECTORY
    // =====================================================

    @Test
    @DisplayName("Normalize relative report directory")
    void shouldNormalizeReportsDirectory() throws Exception {

        properties.setProperty(

                "reports.directory",

                "output/../reports/./generated"
        );

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertValue(

                result,

                "reportsDirectory",

                tempDirectory
                        .resolve("reports")
                        .resolve("generated")
                        .normalize()
                        .toString()
        );
    }

    @Test
    @DisplayName("Accept existing report directory")
    void shouldAcceptExistingDirectory() throws Exception {

        Path directory = Files.createDirectory(

                tempDirectory.resolve("existing-reports")
        );

        properties.setProperty(

                "reports.directory",

                directory.toString()
        );

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertValue(

                result,

                "reportsDirectory",

                directory.toString()
        );
    }

    @Test
    @DisplayName("Accept missing report directory without creating it")
    void shouldAcceptMissingDirectory() throws Exception {

        Path directory =
                tempDirectory.resolve("future-reports");

        properties.setProperty(

                "reports.directory",

                directory.toString()
        );

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertFalse(Files.exists(directory));

        assertValue(

                result,

                "reportsDirectory",

                directory.toString()
        );
    }

    @Test
    @DisplayName("Reject regular file as report directory")
    void shouldRejectFileAsReportsDirectory() throws Exception {

        Path file = Files.createFile(

                tempDirectory.resolve("reports.txt")
        );

        properties.setProperty(

                "reports.directory",

                file.toString()
        );

        writeConfiguration();

        assertConfigurationError(

                executeConfig(),

                "Report output path is not a directory:"
        );
    }

    // =====================================================
    // CONFIGURATION FILE
    // =====================================================

    @Test
    @DisplayName("Load default configuration from working directory")
    void shouldLoadDefaultConfigurationFile() throws Exception {

        writeConfiguration();

        var result = executeConfig(
                Map.of(),
                true
        );

        assertSuccess(result);

        assertValue(result, "url", URL);

        assertValue(result, "project", PROJECT);
    }

    @Test
    @DisplayName("Reject directory used as configuration file")
    void shouldRejectInvalidConfigurationFile() throws Exception {

        Files.createDirectory(configFile);

        var result = executeConfig();

        assertEquals(2, result.exitCode());

        assertTrue(

                result.output().contains(
                        "ERROR_TYPE=IOException"
                )
        );

        assertTrue(

                result.output().contains(
                        "Invalid configuration file:"
                )
        );
    }

    @Test
    @DisplayName("Missing file without environment fails validation")
    void shouldRejectMissingConfiguration() throws Exception {

        assertFalse(Files.exists(configFile));

        var result = executeConfig();

        assertConfigurationError(

                result,

                "Missing required configuration: sonar.url"
        );
    }

    // =====================================================
    // ENVIRONMENT VARIABLES
    // =====================================================

    @Test
    @DisplayName("Load configuration entirely from environment")
    void shouldLoadEnvironmentOnly() throws Exception {

        assertFalse(Files.exists(configFile));

        var result = executeConfig(

                Map.of(

                        "SONAR_URL", URL,

                        "SONAR_TOKEN", TOKEN,

                        "SONAR_PROJECT", PROJECT
                )
        );

        assertSuccess(result);

        assertAll(

                () -> assertValue(
                        result,
                        "url",
                        URL
                ),

                () -> assertValue(
                        result,
                        "project",
                        PROJECT
                ),

                () -> assertValue(
                        result,
                        "tokenMatches",
                        "true"
                ),

                () -> assertValue(
                        result,
                        "pageSize",
                        "100"
                ),

                () -> assertValue(
                        result,
                        "contextLines",
                        "5"
                )
        );
    }

    @Test
    @DisplayName("Environment variables override properties")
    void shouldPrioritizeEnvironmentVariables() throws Exception {

        properties.setProperty(
                "sonar.token",
                "property-test-token"
        );

        properties.setProperty(
                "sonar.pageSize",
                "100"
        );

        properties.setProperty(
                "sonar.contextLines",
                "5"
        );

        properties.setProperty(
                "reports.directory",
                "property-reports"
        );

        writeConfiguration();

        var result = executeConfig(

                Map.of(

                        "SONAR_URL",
                        "https://override.example.com",

                        "SONAR_TOKEN",
                        TOKEN,

                        "SONAR_PROJECT",
                        "override-project",

                        "SONAR_PAGE_SIZE",
                        "300",

                        "SONAR_CONTEXT_LINES",
                        "15",

                        "SONAR_REPORTS_DIRECTORY",
                        "environment-reports"
                )
        );

        assertSuccess(result);

        assertAll(

                () -> assertValue(
                        result,
                        "url",
                        "https://override.example.com"
                ),

                () -> assertValue(
                        result,
                        "project",
                        "override-project"
                ),

                () -> assertValue(
                        result,
                        "tokenMatches",
                        "true"
                ),

                () -> assertValue(
                        result,
                        "pageSize",
                        "300"
                ),

                () -> assertValue(
                        result,
                        "contextLines",
                        "15"
                ),

                () -> assertValue(
                        result,
                        "reportsDirectory",
                        tempDirectory
                                .resolve("environment-reports")
                                .toString()
                )
        );
    }

    @Test
    @DisplayName("Blank environment variables fall back to properties")
    void shouldIgnoreBlankEnvironmentVariables() throws Exception {

        writeConfiguration();

        var result = executeConfig(

                Map.of(

                        "SONAR_URL", "   ",

                        "SONAR_TOKEN", "   ",

                        "SONAR_PROJECT", "   ",

                        "SONAR_PAGE_SIZE", "   "
                )
        );

        assertSuccess(result);

        assertValue(result, "url", URL);

        assertValue(result, "project", PROJECT);

        assertValue(result, "tokenMatches", "true");

        assertValue(result, "pageSize", "100");
    }

    @Test
    @DisplayName("Invalid environment value overrides valid property")
    void shouldValidateEnvironmentOverrides() throws Exception {

        properties.setProperty(
                "sonar.pageSize",
                "100"
        );

        writeConfiguration();

        var result = executeConfig(

                Map.of(
                        "SONAR_PAGE_SIZE",
                        "999"
                )
        );

        assertConfigurationError(

                result,

                "sonar.pageSize must be between 1 and 500."
        );
    }

    // =====================================================
    // WHITESPACE
    // =====================================================

    @Test
    @DisplayName("Strip whitespace from property values")
    void shouldStripPropertyWhitespace() throws Exception {

        properties.setProperty(
                "sonar.url",
                "  " + URL + "  "
        );

        properties.setProperty(
                "sonar.token",
                "  " + TOKEN + "  "
        );

        properties.setProperty(
                "sonar.project",
                "  " + PROJECT + "  "
        );

        properties.setProperty(
                "sonar.pageSize",
                "  200  "
        );

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertValue(result, "url", URL);

        assertValue(result, "project", PROJECT);

        assertValue(result, "tokenMatches", "true");

        assertValue(result, "pageSize", "200");
    }

    @Test
    @DisplayName("Strip whitespace from environment values")
    void shouldStripEnvironmentWhitespace() throws Exception {

        var result = executeConfig(

                Map.of(

                        "SONAR_URL",
                        "  " + URL + "  ",

                        "SONAR_TOKEN",
                        "  " + TOKEN + "  ",

                        "SONAR_PROJECT",
                        "  " + PROJECT + "  ",

                        "SONAR_PAGE_SIZE",
                        "  250  "
                )
        );

        assertSuccess(result);

        assertValue(result, "url", URL);

        assertValue(result, "project", PROJECT);

        assertValue(result, "tokenMatches", "true");

        assertValue(result, "pageSize", "250");
    }

    // =====================================================
    // UTF-8 CONFIGURATION
    // =====================================================

    @Test
    @DisplayName("Read UTF-8 configuration values")
    void shouldReadUnicodeConfiguration() throws Exception {

        String project =
                "Δοκιμαστικό-project";

        properties.setProperty(
                "sonar.project",
                project
        );

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertValue(
                result,
                "project",
                project
        );
    }

    // =====================================================
    // TOKEN CONFIDENTIALITY
    // =====================================================

    @Test
    @DisplayName("Configuration toString must not expose token")
    void shouldNotExposeTokenInToString() throws Exception {

        writeConfiguration();

        var result = executeConfig();

        assertSuccess(result);

        assertValue(

                result,

                "tokenExposedInToString",

                "false"
        );

        assertFalse(

                result.output().contains(TOKEN),

                "Token must not appear in process output."
        );
    }

    @Test
    @DisplayName("Validation errors must not expose token")
    void shouldNotExposeTokenInValidationError() throws Exception {

        properties.setProperty(

                "sonar.pageSize",

                "invalid"
        );

        writeConfiguration();

        var result = executeConfig();

        assertConfigurationError(

                result,

                "Invalid integer configuration: sonar.pageSize"
        );

        assertFalse(

                result.output().contains(TOKEN),

                "Token must not appear in validation errors."
        );
    }

    // =====================================================
    // CONFIGURATION FILE HELPER
    // =====================================================

    private void writeConfiguration() throws IOException {

        try (Writer writer = Files.newBufferedWriter(

                configFile,

                StandardCharsets.UTF_8

        )) {

            properties.store(

                    writer,

                    "Synthetic test configuration"
            );
        }
    }

    // =====================================================
    // ISOLATED PROCESS EXECUTION
    // =====================================================

    private ProcessResult executeConfig() throws Exception {

        return executeConfig(
                Map.of(),
                false
        );
    }

    private ProcessResult executeConfig(

            Map<String, String> environment

    ) throws Exception {

        return executeConfig(
                environment,
                false
        );
    }

    private ProcessResult executeConfig(

            Map<String, String> environment,

            boolean useDefaultFile

    ) throws Exception {

        String executableName =

                System.getProperty("os.name")
                        .startsWith("Windows")

                        ? "java.exe"

                        : "java";

        Path javaExecutable = Path.of(

                System.getProperty("java.home"),

                "bin",

                executableName
        );

        Path testClasses = Path.of(

                ConfigProbe.class
                        .getProtectionDomain()
                        .getCodeSource()
                        .getLocation()
                        .toURI()
        );

        Path mainClasses = Path.of(

                AppConfig.class
                        .getProtectionDomain()
                        .getCodeSource()
                        .getLocation()
                        .toURI()
        );

        String classpath =

                testClasses

                        + System.getProperty("path.separator")

                        + mainClasses;

        ProcessBuilder builder = new ProcessBuilder(
                javaExecutable.toString(),
                "-Dfile.encoding=UTF-8",
                "-Dstdout.encoding=UTF-8",
                "-Dstderr.encoding=UTF-8",
                "-cp",
                classpath,
                ConfigProbe.class.getName(),
                useDefaultFile
                        ? "--default"
                        : configFile.toString()
        );

        builder.directory(
                tempDirectory.toFile()
        );

        builder.redirectErrorStream(true);

        // Remove inherited SonarHandler configuration.

        for (String key : ENVIRONMENT_KEYS) {

            builder.environment().remove(key);
        }

        // Prevent inherited JVM options from affecting tests.

        builder.environment().remove("JAVA_TOOL_OPTIONS");

        builder.environment().remove("JDK_JAVA_OPTIONS");

        builder.environment().remove("_JAVA_OPTIONS");

        // Add only explicitly supplied test values.

        builder.environment().putAll(environment);

        Path processOutput = Files.createTempFile(

                tempDirectory,

                "config-probe-",

                ".log"
        );

        builder.redirectOutput(
                processOutput.toFile()
        );

        Process process = builder.start();

        try {

            boolean completed = process.waitFor(

                    15,

                    TimeUnit.SECONDS
            );

            if (!completed) {

                fail("Configuration probe timed out.");
            }

            String output = Files.readString(

                    processOutput,

                    StandardCharsets.UTF_8
            );

            return new ProcessResult(

                    process.exitValue(),

                    output
            );

        } finally {

            if (process.isAlive()) {

                process.destroyForcibly();

                process.waitFor(
                        5,
                        TimeUnit.SECONDS
                );
            }
        }
    }

    // =====================================================
    // ASSERTION HELPERS
    // =====================================================

    private void assertSuccess(

            ProcessResult result

    ) {

        assertEquals(

                0,

                result.exitCode(),

                result.output()
        );
    }

    private void assertConfigurationError(

            ProcessResult result,

            String expectedMessage

    ) {

        assertEquals(

                2,

                result.exitCode(),

                result.output()
        );

        assertTrue(

                result.output().contains(

                        "ERROR_TYPE=IllegalArgumentException"
                ),

                result.output()
        );

        assertTrue(

                result.output().contains(expectedMessage),

                result.output()
        );
    }

    private void assertValue(

            ProcessResult result,

            String key,

            String expected

    ) {

        String expectedLine =

                key + "=" + expected;

        assertTrue(

                result.output()
                        .lines()
                        .anyMatch(expectedLine::equals),

                "Missing expected value: " + expectedLine
        );
    }

    // =====================================================
    // PROCESS RESULT
    // =====================================================

    private record ProcessResult(

            int exitCode,

            String output

    ) {
    }

    // =====================================================
    // CONFIGURATION PROBE
    // =====================================================

    public static final class ConfigProbe {

        public static void main(String[] args) {

            try {

                AppConfig config =

                        "--default".equals(args[0])

                                ? AppConfig.load()

                                : AppConfig.load(
                                Path.of(args[0])
                        );

                System.out.println(

                        "url=" + config.getUrl()
                );

                System.out.println(

                        "project=" + config.getProject()
                );

                System.out.println(

                        "pageSize=" + config.getPageSize()
                );

                System.out.println(

                        "contextLines=" + config.getContextLines()
                );

                System.out.println(

                        "reportsDirectory="
                                + config.getReportsDirectory()
                );

                // Never print the actual token.

                System.out.println(

                        "tokenMatches="
                                + TOKEN.equals(config.getToken())
                );

                System.out.println(

                        "tokenExposedInToString="
                                + config.toString()
                                .contains(config.getToken())
                );

            } catch (
                    IOException |
                    IllegalArgumentException e
            ) {

                System.out.println(

                        "ERROR_TYPE="
                                + e.getClass().getSimpleName()
                );

                System.out.println(

                        "ERROR_MESSAGE="
                                + e.getMessage()
                );

                System.exit(2);
            }
        }
    }
}