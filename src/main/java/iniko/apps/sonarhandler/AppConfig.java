package iniko.apps.sonarhandler;

import java.io.IOException;
import java.io.Reader;

import java.net.URI;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.Properties;

public final class AppConfig {

    private static final String DEFAULT_CONFIG_FILE =
            "config.properties";

    private final String url;
    private final String token;
    private final String project;

    private final int pageSize;
    private final int contextLines;

    private final Path reportsDirectory;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    private AppConfig(
            String url,
            String token,
            String project,
            int pageSize,
            int contextLines,
            Path reportsDirectory
    ) {

        this.url = url;
        this.token = token;
        this.project = project;

        this.pageSize = pageSize;
        this.contextLines = contextLines;

        this.reportsDirectory = reportsDirectory;
    }

    // =====================================================
    // LOAD DEFAULT CONFIGURATION
    // =====================================================

    public static AppConfig load() throws IOException {

        return load(
                Path.of(DEFAULT_CONFIG_FILE)
        );
    }

    // =====================================================
    // LOAD EXTERNAL CONFIGURATION
    // =====================================================

    public static AppConfig load(Path configFile)
            throws IOException {

        Properties properties = new Properties();

        Path absolutePath = configFile
                .toAbsolutePath()
                .normalize();

        if (Files.exists(absolutePath)) {

            if (!Files.isRegularFile(absolutePath)) {

                throw new IOException(
                        "Invalid configuration file: "
                                + absolutePath
                );
            }

            try (Reader reader = Files.newBufferedReader(
                    absolutePath,
                    StandardCharsets.UTF_8
            )) {

                properties.load(reader);
            }

        } else {

            System.out.println(
                    "Configuration file not found: "
                            + absolutePath
            );

            System.out.println(
                    "Using environment variables and defaults."
            );
        }

        // -------------------------------------------------
        // REQUIRED CONFIGURATION
        // -------------------------------------------------

        String url = requiredValue(
                properties,
                "sonar.url",
                "SONAR_URL"
        );

        String token = requiredValue(
                properties,
                "sonar.token",
                "SONAR_TOKEN"
        );

        String project = requiredValue(
                properties,
                "sonar.project",
                "SONAR_PROJECT"
        );

        // -------------------------------------------------
        // OPTIONAL CONFIGURATION
        // -------------------------------------------------

        int pageSize = integerValue(
                properties,
                "sonar.pageSize",
                "SONAR_PAGE_SIZE",
                100
        );

        int contextLines = integerValue(
                properties,
                "sonar.contextLines",
                "SONAR_CONTEXT_LINES",
                5
        );

        String reportsPath = resolveValue(
                properties,
                "reports.directory",
                "SONAR_REPORTS_DIRECTORY",
                "reports"
        );

        Path reportsDirectory = Path.of(reportsPath)
                .toAbsolutePath()
                .normalize();

        // -------------------------------------------------
        // VALIDATION
        // -------------------------------------------------

        validateUrl(url);

        if (pageSize < 1 || pageSize > 500) {

            throw new IllegalArgumentException(
                    "sonar.pageSize must be between 1 and 500."
            );
        }

        if (contextLines < 0) {

            throw new IllegalArgumentException(
                    "sonar.contextLines cannot be negative."
            );
        }

        if (Files.exists(reportsDirectory)
                && !Files.isDirectory(reportsDirectory)) {

            throw new IllegalArgumentException(
                    "Report output path is not a directory: "
                            + reportsDirectory
            );
        }

        // -------------------------------------------------
        // CREATE CONFIGURATION
        // -------------------------------------------------

        return new AppConfig(
                url,
                token,
                project,
                pageSize,
                contextLines,
                reportsDirectory
        );
    }

    // =====================================================
    // RESOLVE CONFIGURATION VALUE
    // =====================================================

    private static String resolveValue(
            Properties properties,
            String propertyName,
            String environmentName,
            String defaultValue
    ) {

        String environmentValue =
                System.getenv(environmentName);

        if (environmentValue != null
                && !environmentValue.isBlank()) {

            return environmentValue.strip();
        }

        String propertyValue =
                properties.getProperty(propertyName);

        if (propertyValue != null
                && !propertyValue.isBlank()) {

            return propertyValue.strip();
        }

        return defaultValue;
    }

    // =====================================================
    // REQUIRED VALUE
    // =====================================================

    private static String requiredValue(
            Properties properties,
            String propertyName,
            String environmentName
    ) {

        String value = resolveValue(
                properties,
                propertyName,
                environmentName,
                null
        );

        if (value == null || value.isBlank()) {

            throw new IllegalArgumentException(
                    "Missing required configuration: "
                            + propertyName
                            + " (or environment variable "
                            + environmentName
                            + ")"
            );
        }

        return value;
    }

    // =====================================================
    // INTEGER VALUE
    // =====================================================

    private static int integerValue(
            Properties properties,
            String propertyName,
            String environmentName,
            int defaultValue
    ) {

        String value = resolveValue(
                properties,
                propertyName,
                environmentName,
                Integer.toString(defaultValue)
        );

        try {

            return Integer.parseInt(value);

        } catch (NumberFormatException e) {

            throw new IllegalArgumentException(
                    "Invalid integer configuration: "
                            + propertyName
            );
        }
    }

    // =====================================================
    // VALIDATE SONARQUBE URL
    // =====================================================

    private static void validateUrl(String url) {

        URI uri;

        try {

            uri = URI.create(url);

        } catch (IllegalArgumentException e) {

            throw new IllegalArgumentException(
                    "Invalid SonarQube server URL."
            );
        }

        if (!"https".equalsIgnoreCase(uri.getScheme())) {

            throw new IllegalArgumentException(
                    "SonarQube server URL must use HTTPS."
            );
        }

        if (uri.getHost() == null) {

            throw new IllegalArgumentException(
                    "SonarQube server URL must contain a valid host."
            );
        }

        if (uri.getUserInfo() != null
                || uri.getQuery() != null
                || uri.getFragment() != null) {

            throw new IllegalArgumentException(
                    "SonarQube server URL must not contain "
                            + "credentials, query parameters or fragments."
            );
        }
    }

    // =====================================================
    // GETTERS
    // =====================================================

    public String getUrl() {

        return url;
    }

    public String getToken() {

        return token;
    }

    public String getProject() {

        return project;
    }

    public int getPageSize() {

        return pageSize;
    }

    public int getContextLines() {

        return contextLines;
    }

    public Path getReportsDirectory() {

        return reportsDirectory;
    }
}