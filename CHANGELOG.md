# Changelog

All notable changes to SonarHandler will be documented in this file.

The format is based on Keep a Changelog 1.1.0,
and this project follows Semantic Versioning 2.0.0.

## [Unreleased]

## [0.2.0-beta] - Unreleased

### Added
#### Licensing

- Apache License 2.0 licensing.
- Copyright attribution to Algographic Engineering.
- LICENSE and NOTICE files.
- Maven licensing metadata.

#### Issue Reporting

- Interactive SonarQube project branch selection.
- Support for reporting across all available branches.
- Detailed full issue reports.
- Individual severity-based reports.
- Consolidated reports grouped by impact severity.
- File-based issue reports.
- Support for multiple software quality impacts.
- UNCLASSIFIED severity grouping.
- Explicit accepted issue identification and warning banners.
- Explicit sandboxed issue identification.
- Configurable issue scope selection:
    - All outstanding issues.
    - Non-sandboxed issues.
    - Sandboxed issues.
    - Accepted issues.
    - Active issues.
- Issue statistics and severity distributions.
- Rule descriptions and root cause extraction.
- Source code context with affected line markers.
- UTF-8 report generation.

#### Branch Comparison

- Interactive baseline and target branch selection.
- Retrieval of all available issue statuses for comparison.
- Multi-stage issue fingerprint matching.
- One-to-one matching of unique issue fingerprints.
- HIGH, MEDIUM, LOW and NONE matching confidence levels.
- Detection of ambiguous issue matches.
- Detection of remaining issues.
- Detection of issues reported as fixed in the target branch.
- Detection of issues already fixed in both branches.
- Detection of baseline-only and target-only issues.
- Detection of issue status transitions.
- Accepted issue warnings across both branches.
- Sandboxed issue warnings across both branches.
- Severity-based grouping of comparison entries.
- Dedicated branch comparison summary.
- Detailed branch comparison reports.
- Fixed cross-platform UTF-8 encoding in configuration
    regression test subprocesses.

#### Configuration

- External configuration file support.
- Environment variable configuration.
- Environment variable precedence over property values.
- Environment-only configuration.
- Configurable API page size.
- Configurable source code context.
- Configurable report output directory.
- Required configuration validation.
- HTTPS server URL validation.
- Configuration value normalization.
- Example configuration file for distribution.

#### Reporting Metadata

- Application version in generated reports.
- UTC report generation timestamps.
- Project and branch identification.
- Baseline and target branch identification.
- Report type identification.
- Issue scope identification.
- Consistent generation timestamps across reports
  produced by the same operation.

#### Console Interface

- Application startup banner.
- Application version displayed at startup.
- Interactive main menu.
- Branch quality gate information.
- Main branch identification.
- Comparison confirmation screen.
- Comparison interpretation warnings.
- Input validation and recovery.
- End-of-input handling.
- Structured application status messages.

#### Error Handling

- HTTP status-specific error messages.
- Authentication response validation.
- JSON response structure validation.
- Pagination consistency validation.
- Duplicate issue detection.
- Incomplete issue collection detection.
- Connection timeout handling.
- Request timeout handling.
- TLS error handling.
- Interrupted execution handling.
- Partial branch collection handling.
- Application exit codes.

#### Testing

- JUnit Jupiter regression test suite.
- Issue matching and classification tests.
- Standard report generation tests.
- Branch comparison report tests.
- Configuration validation tests.
- Environment variable isolation tests.
- Local HTTP server component tests.
- Authentication and pagination tests.
- Rule caching tests.
- Console interaction tests.
- Synthetic test fixtures without production credentials.
- Successfully executed the complete automated regression test suite.

#### Build and Distribution

- Java 25 build configuration.
- Maven Enforcer configuration.
- Maven Surefire configuration.
- Executable standalone JAR packaging.
- Application version embedded in the JAR manifest.
- Runtime dependency packaging.
- Maven build timestamp configuration.

### Changed

- Standard reporting retrieves OPEN, IN_SANDBOX and
  ACCEPTED issues.
- Severity filtering uses software quality impact severity
  instead of legacy issue severity.
- Consolidated severity reports classify each issue
  according to its highest recognized impact severity.
- Reports are organized by project and branch.
- File reports use full component paths to distinguish
  identical filenames.
- Branch comparisons use structured issue data instead
  of generated text reports.
- Rule information is reused through an in-memory cache.
- Configuration is loaded externally rather than from
  bundled application resources.
- Report generation continues for successfully retrieved
  branches when another branch fails to load.
- Source code retrieval failures are reported without
  necessarily aborting report generation.

### Fixed

- Source code indentation preservation during HTML parsing.
- HTML entity decoding in source code excerpts.
- Identification of affected source code line ranges.
- Handling of missing source code locations.
- Handling of empty issue collections.
- Handling of invalid interactive menu selections.
- Handling of end-of-input conditions.
- Prevention of automatic fixed classification for
  medium-confidence issue matches.

### Security

- Bearer token authentication.
- HTTPS enforcement at application configuration level.
- HTTP redirect prevention.
- Rejection of credentials embedded in server URLs.
- Rejection of URL query parameters and fragments.
- Sanitized HTTP error messages.
- Authentication token exclusion from report metadata.
- External storage of authentication credentials.
- Configuration file exclusions from shaded JAR packaging.
- Git exclusions for local configuration and generated reports.
- Explicit warnings concerning accepted security findings.

### Known Limitations

- SonarQube compatibility across versions and editions
  has not been comprehensively verified.
- Cross-branch issue matching is heuristic.
- File renames are not explicitly matched.
- Historical issue availability depends on SonarQube retention.
- API pagination limits may affect large projects.
- Source code represents the current analyzed snapshot.
- Source code retrieval is not cached.
- API requests are processed sequentially.
- Automatic HTTP retries are not implemented.
- Existing reports may be overwritten.
- Failed or interrupted report generation may leave partial files.
- Extremely long encoded filenames may exceed filesystem limits.