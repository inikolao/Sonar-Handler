# SonarHandler

![Version](https://img.shields.io/badge/version-0.2.0--beta-orange)
![Java](https://img.shields.io/badge/Java-25-blue)
![Maven](https://img.shields.io/badge/Maven-3.9+-red)
![Status](https://img.shields.io/badge/status-beta-yellow)

**SonarQube Issue Reporting & Branch Comparison Tool**

SonarHandler is a standalone Java command-line application designed
to retrieve, analyze, export and compare issues from SonarQube projects.

It provides structured, human-readable reports containing issue details,
rule descriptions, root causes, source code context and branch comparison
results.

The application communicates directly with the SonarQube Web API and
does not require a database, application server or external runtime
framework.

---

## Table of Contents

- Features
- Requirements
- Installation
- Configuration
- Usage
- Issue Reporting
- Branch Comparison
- Report Structure
- Exit Codes
- Architecture
- Testing
- Security
- Limitations
- Roadmap
- Contributing
- License
- Disclaimer

---

## Features

### Issue Reporting

- Retrieve issues directly from the SonarQube Web API.
- Generate detailed plain-text reports.
- Select individual branches or all available branches.
- Filter issues by severity.
- Filter issues by source file.
- Generate individual severity reports.
- Generate consolidated reports grouped by severity.
- Include rule descriptions and root causes.
- Include source code surrounding affected lines.
- Highlight affected source code lines.
- Identify accepted and sandboxed issues.
- Preserve UTF-8 source code and report content.
- Include application version and generation timestamp.

### Branch Comparison

- Compare two branches of the same SonarQube project.
- Identify matching issues across branches.
- Identify issues reported as fixed in the target branch.
- Identify remaining issues.
- Identify baseline-only and target-only issues.
- Detect issue status changes.
- Detect ambiguous issue matches.
- Highlight accepted and sandboxed issues.
- Assign confidence levels to issue matches.
- Generate detailed comparison reports and statistical summaries.

### Technical Features

- Native Java HTTP client.
- Bearer token authentication.
- HTTPS configuration enforcement.
- External configuration file.
- Environment variable support.
- Configurable pagination.
- Configurable source code context.
- Configurable report output directory.
- In-memory rule caching.
- HTTP response validation.
- Pagination consistency checks.
- Duplicate issue detection.
- Executable standalone JAR.
- Automated regression test suite.

---

## Requirements

### Runtime

- Java 25 or later.
- Network access to a SonarQube server.
- A valid SonarQube authentication token.
- Appropriate permissions to access the selected project,
  branches, issues, rules and source code.

### Development

- JDK 25 or later.
- Apache Maven 3.9.0 or later.
- Git.

SonarHandler does not require:

- Spring Boot.
- A database.
- Docker.
- Node.js.
- An application server.

---

## Installation

### Option 1: Release Package

Obtain the executable JAR from the project releases when a release
package becomes available.

Expected release artifact:

```text
SonarHandler-0.2.0-beta.jar
```

Copy the example configuration file:

```bash
cp config.example.properties config.properties
```

Edit `config.properties` before starting the application.

Run:

```bash
java -jar SonarHandler-0.2.0-beta.jar
```

### Option 2: Build from Source

Clone the project repository and navigate to its root directory.

Build the application:

```bash
mvn clean verify
```

The executable JAR will be generated at:

```text
target/SonarHandler-0.2.0-beta.jar
```

Run:

```bash
java -jar target/SonarHandler-0.2.0-beta.jar
```

The executable JAR includes the required runtime dependencies.

---

## Configuration

SonarHandler supports external configuration through:

1. Environment variables.
2. A `config.properties` file.
3. Built-in default values for optional settings.

Non-blank environment variables take precedence over values defined
in the configuration file.

### Configuration File

Create a file named `config.properties` in the current working
directory.

```properties
# SonarQube server
sonar.url=https://sonarqube.example.com

# Authentication
sonar.token=

# Project configuration
sonar.project=example-project

# API pagination
sonar.pageSize=100

# Source code context
sonar.contextLines=5

# Report output
reports.directory=reports
```

### Configuration Reference

| Property | Environment Variable | Required | Default |
|---|---|---|---|
| `sonar.url` | `SONAR_URL` | Yes | None |
| `sonar.token` | `SONAR_TOKEN` | Yes | None |
| `sonar.project` | `SONAR_PROJECT` | Yes | None |
| `sonar.pageSize` | `SONAR_PAGE_SIZE` | No | `100` |
| `sonar.contextLines` | `SONAR_CONTEXT_LINES` | No | `5` |
| `reports.directory` | `SONAR_REPORTS_DIRECTORY` | No | `reports` |

### Configuration Validation

The application validates configuration before establishing
a connection to SonarQube.

Validation includes:

- Required configuration values.
- HTTPS server URL.
- Valid server hostname.
- Absence of embedded URL credentials.
- Absence of URL query parameters and fragments.
- Page size between 1 and 500.
- Non-negative source context line count.
- Valid report output directory.

Relative paths are resolved against the current working directory.

### Environment Variables

On Linux and macOS:

```bash
export SONAR_URL="https://sonarqube.example.com"
export SONAR_PROJECT="example-project"
export SONAR_PAGE_SIZE="100"
export SONAR_CONTEXT_LINES="5"
export SONAR_REPORTS_DIRECTORY="reports"

read -rs -p "SonarQube token: " SONAR_TOKEN
export SONAR_TOKEN
echo

java -jar SonarHandler-0.2.0-beta.jar

unset SONAR_TOKEN
```

The token input example requires a Bash-compatible shell.

On Windows PowerShell:

```powershell
$env:SONAR_URL = "https://sonarqube.example.com"
$env:SONAR_PROJECT = "example-project"
$env:SONAR_PAGE_SIZE = "100"
$env:SONAR_CONTEXT_LINES = "5"
$env:SONAR_REPORTS_DIRECTORY = "reports"

$env:SONAR_TOKEN = Read-Host "SonarQube token" -MaskInput

java -jar SonarHandler-0.2.0-beta.jar

Remove-Item Env:SONAR_TOKEN
```

The masked input example requires a PowerShell version supporting
the `-MaskInput` parameter.

Environment-only configuration is supported. A configuration file
is not required when all mandatory values are provided through
environment variables.

---

## Usage

Start the application:

```bash
java -jar SonarHandler-0.2.0-beta.jar
```

After successful configuration validation and authentication,
the main menu is displayed.

```text
========================================================================
 MAIN MENU
------------------------------------------------------------------------

  [1] Generate issue reports
  [2] Compare branches

  [0] Exit
```

The application is interactive and does not currently require
command-line arguments.

---

## Issue Reporting

Select:

```text
[1] Generate issue reports
```

### Branch Selection

Reports can be generated for an individual branch or all
available branches.

```text
[1] main [MAIN]
[2] development
[3] feature/example
[4] All branches
[0] Back
```

When multiple branches are selected, separate reports are
generated for each successfully retrieved branch.

### Report Types

```text
[1] Full report
[2] Report by severity
[3] Report by file
[0] Back
```

### Issue Scope

```text
[1] All outstanding issues
[2] Non-sandboxed issues only
[3] Sandboxed issues only
[4] Accepted issues only
[5] Active issues only
[0] Back
```

| Scope | Included Statuses |
|---|---|
| All outstanding | OPEN, IN_SANDBOX, ACCEPTED |
| Non-sandboxed | OPEN, ACCEPTED |
| Sandboxed | IN_SANDBOX |
| Accepted | ACCEPTED |
| Active | OPEN |

Standard reporting retrieves issues using the supported
SonarQube issue status filters.

Fixed and false-positive issues are not included in the standard
outstanding issue collection.

### Accepted Issues

Accepted issues are explicitly identified throughout the reports.

```text
!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!

!!! WARNING: ACCEPTED ISSUE - NOT FIXED !!!
!!! ACCEPTANCE DOES NOT IMPLY CORRECTION !!!

!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!
```

An accepted issue must not be interpreted as a corrected issue.

### Severity Reporting

Severity filtering is based on software quality impact severity,
rather than the legacy SonarQube severity field.

Supported impact severities:

```text
BLOCKER
HIGH
MEDIUM
LOW
INFO
```

The severity menu provides:

```text
[1] BLOCKER
[2] HIGH
[3] MEDIUM
[4] LOW
[5] INFO
[6] All severities
[0] Back
```

Selecting `All severities` generates:

- One individual report for each supported severity.
- One consolidated report grouped by severity.

An issue with multiple software quality impacts may appear in
multiple individual severity reports.

In the consolidated report, each issue appears once, under its
highest impact severity.

Issues without a recognized impact severity are included in
the `UNCLASSIFIED` group.

### File Reporting

File reports contain issues associated with a selected source file.

Full component paths are used to distinguish files with identical
filenames located in different directories.

---

## Branch Comparison

Select:

```text
[2] Compare branches
```

The application requests:

1. A baseline branch.
2. A target branch.
3. Confirmation before comparison.

For example:

```text
Baseline: main
Target:   development
```

The baseline represents the reference branch.

The target represents the branch being evaluated against
that reference.

Unlike standard reporting, branch comparison retrieves all
available issue statuses exposed by the API.

### Issue Matching

Issue keys may differ between branches. Therefore, SonarHandler
does not rely exclusively on issue keys for cross-branch matching.

The comparison algorithm uses multiple matching stages.

| Confidence | Matching Criteria |
|---|---|
| HIGH | Rule, component, hash and source offsets |
| MEDIUM | Rule, component and hash |
| LOW | Potential matches requiring manual review |
| NONE | No matching candidate identified |

Automatic matching requires a unique fingerprint on both sides
at the corresponding matching stage.

Potential matches based on rule, component and issue message
are not automatically confirmed.

Matching confidence represents a heuristic assessment and
does not constitute proof of issue identity.

### Comparison Classifications

| Classification | Description |
|---|---|
| `REMAINING` | Matched issues remain unresolved in both branches. |
| `FIXED_IN_TARGET` | A high-confidence matched issue is reported as fixed in the target but not in the baseline. |
| `ALREADY_FIXED` | Matched issues are reported as fixed in both branches. |
| `ACCEPTED_IN_BASELINE` | Matched issue is accepted in the baseline, subject to classification precedence. |
| `ACCEPTED_IN_TARGET` | Matched issue is accepted in the target, subject to classification precedence. |
| `ACCEPTED_IN_BOTH` | Matched issues are accepted in both branches. |
| `RESOLVED_IN_TARGET` | A previously unresolved issue has a recognized resolved status in the target. |
| `BASELINE_ONLY` | No matching candidate was identified in the target. |
| `TARGET_ONLY` | No matching candidate was identified in the baseline. |
| `STATUS_CHANGED` | A status transition was detected without a more specific classification. |
| `AMBIGUOUS` | Potential matches require manual review. |
| `UNCHANGED` | Matched issues have no applicable status transition. |

Classifications are mutually exclusive per comparison entry.
Additional warnings and report filters may overlap.

### Important Interpretation Rules

- Accepted issues are not fixed issues.
- Sandboxed issues are not fixed issues.
- An unmatched issue is not proof of correction.
- A target-only issue is not necessarily a newly introduced issue.
- A baseline-only issue is not necessarily a removed issue.
- Ambiguous matches require manual review.
- Medium-confidence matches do not confirm a fixed transition.
- Historical issue availability depends on SonarQube retention.
- Fixed status reflects SonarQube's reported analysis result,
  not independent verification by SonarHandler.

---

## Report Structure

Reports are generated as UTF-8 plain-text files.

### Standard Reports

Example output:

```text
reports/
└── example-project/
    ├── main/
    │   ├── full-report.txt
    │   ├── severity-blocker.txt
    │   ├── severity-high.txt
    │   ├── severity-medium.txt
    │   ├── severity-low.txt
    │   ├── severity-info.txt
    │   ├── severity-all.txt
    │   └── files/
    └── development/
        ├── full-report.txt
        └── files/
```

Depending on the selected issue scope, report filenames may
include the following suffixes:

```text
-non-sandboxed
-sandboxed
-accepted
-active
```

For example:

```text
full-report-accepted.txt
severity-high-active.txt
severity-medium-non-sandboxed.txt
```

### Comparison Reports

```text
reports/
└── example-project/
    └── comparisons/
        └── main-vs-development/
            ├── comparison-summary.txt
            ├── comparison-full.txt
            ├── remaining-issues.txt
            ├── fixed-in-target.txt
            ├── resolved-in-target.txt
            ├── baseline-only-issues.txt
            ├── target-only-issues.txt
            ├── status-changed.txt
            ├── ambiguous-matches.txt
            ├── accepted-issues.txt
            └── sandboxed-issues.txt
```

Comparison reports are complementary views of the comparison
result and may contain overlapping entries.

Their individual totals must not be added together to calculate
the total number of unique issues.

### Report Metadata

Each report contains identifying metadata.

```text
Application Version : 0.2.0-beta
Generated At        : 2026-01-01T12:00:00Z
Project             : example-project
Branch              : main
Report Type         : FULL
Issue Scope         : ALL OUTSTANDING
```

Comparison reports identify both the baseline and target branches.

Generation timestamps are expressed in UTC and represent report
generation time, not SonarQube analysis time.

### Source Code Context

When source code is available, reports include surrounding
source lines.

Affected lines are identified using the `>>` marker.

Illustrative example:

```text
Source Code:

[Current analyzed snapshot: main]

      40 | public void process() {
      41 |     String value = getValue();
>>    42 |     System.out.println(value);
      43 | }
```

The source code represents the currently available analyzed
snapshot of the selected branch.

It must not be interpreted as a historical snapshot of an issue
before correction.

---

## Exit Codes

| Exit Code | Description |
|---|---|
| `0` | Successful execution or normal exit |
| `1` | Application or operation failure |
| `2` | Invalid configuration |
| `3` | Authentication failure |
| `130` | Interrupted execution detected by the application |

An operation failure may result in a non-zero exit code even
when the application continues to display the interactive menu.

Source code retrieval warnings do not necessarily result in
an application failure.

---

## Architecture

SonarHandler uses a lightweight, framework-free architecture.

```text
                       +----------------+
                       |      Main      |
                       +-------+--------+
                               |
                +--------------+--------------+
                |                             |
        +-------+--------+           +--------+-------+
        |   AppConfig    |           |  ConsoleMenu   |
        +----------------+           +----------------+
                               |
                       +-------+--------+
                       |  SonarClient   |
                       +-------+--------+
                               |
                       SonarQube Web API

        +----------------+     +----------------------+
        | ReportGenerator|     |   IssueComparator    |
        +----------------+     +----------+-----------+
                                          |
                               +----------+-----------+
                               |ComparisonReportGenerator|
                               +----------------------+
```

### Components

| Component | Responsibility |
|---|---|
| `Main` | Application lifecycle and workflow orchestration |
| `AppConfig` | Configuration loading and validation |
| `ConsoleMenu` | Interactive command-line interface |
| `SonarClient` | SonarQube Web API communication |
| `ReportGenerator` | Standard issue report generation |
| `IssueComparator` | Cross-branch issue matching and classification |
| `ComparisonReportGenerator` | Comparison report generation |

### Project Structure

```text
SonarHandler/
├── pom.xml
├── README.md
├── CHANGELOG.md
├── LICENSE
├── SECURITY.md
├── config.example.properties
├── .gitignore
└── src/
    ├── main/
    │   └── java/
    │       └── iniko/
    │           └── apps/
    │               ├── Main.java
    │               └── sonarhandler/
    │                   ├── AppConfig.java
    │                   ├── ConsoleMenu.java
    │                   ├── SonarClient.java
    │                   ├── ReportGenerator.java
    │                   ├── IssueComparator.java
    │                   └── ComparisonReportGenerator.java
    └── test/
        └── java/
            └── iniko/
                └── apps/
                    └── sonarhandler/
                        ├── AppConfigTest.java
                        ├── ConsoleMenuTest.java
                        ├── SonarClientTest.java
                        ├── ReportGeneratorTest.java
                        ├── IssueComparatorTest.java
                        └── ComparisonReportGeneratorTest.java
```

### SonarQube API Endpoints

The application uses the following SonarQube Web API endpoints:

```text
/api/authentication/validate
/api/project_branches/list
/api/issues/search
/api/rules/show
/api/sources/lines
```

Endpoint availability and response structures may vary between
SonarQube versions and editions.

### Dependencies

| Dependency | Purpose |
|---|---|
| Java HTTP Client | HTTP communication |
| Jackson Databind | JSON processing |
| Jsoup | HTML parsing and source code extraction |
| JUnit Jupiter | Automated testing |

Maven Shade Plugin is used to create the executable JAR.

---

## Testing

The project includes automated regression tests covering
configuration, HTTP communication, issue matching, reporting
and console interaction.

Run all tests:

```bash
mvn clean test
```

Run a specific test class:

```bash
mvn -Dtest=IssueComparatorTest test
```

Run the complete build and verification lifecycle:

```bash
mvn clean verify
```

### Test Suite

| Test Class | Coverage Area |
|---|---|
| `AppConfigTest` | Configuration and environment variables |
| `ConsoleMenuTest` | Interactive menu behavior |
| `SonarClientTest` | HTTP requests, API responses and pagination |
| `ReportGeneratorTest` | Standard report generation |
| `IssueComparatorTest` | Issue matching and classification |
| `ComparisonReportGeneratorTest` | Comparison report generation |

The tests are designed to use synthetic data, temporary files,
isolated processes and local HTTP endpoints.

A live SonarQube server and production credentials are not
required for the automated test suite.

---

## Security

SonarHandler uses Bearer token authentication when communicating
with SonarQube.

### Security Recommendations

- Use HTTPS for all SonarQube connections.
- Use authentication tokens with the minimum required permissions.
- Never commit authentication tokens to version control.
- Keep local configuration files outside distributed artifacts.
- Restrict access to configuration files.
- Revoke compromised or unused authentication tokens.
- Review generated reports before sharing them.
- Keep Java and application dependencies updated.

### Sensitive Files

The following files and directories should not be committed:

```text
config.properties
config.local.properties
.env
reports/
release/
target/
```

Custom report directories must also be excluded from version
control when they contain sensitive information.

Generated reports may contain:

- Proprietary source code.
- Internal project names.
- Internal branch names.
- Source file paths.
- Security findings.
- Issue descriptions.
- Software architecture information.

Reports must be handled according to the security requirements
of the analyzed project.

### Vulnerability Reporting

See `SECURITY.md` for the project's vulnerability reporting
policy when available.

---

## Limitations

SonarHandler is currently beta software.

Known limitations include:

- SonarQube version and edition compatibility is not guaranteed.
- API pagination limits may restrict very large issue collections.
- Issue data may change while pagination is in progress.
- Branch matching is heuristic rather than definitive.
- File renames are not explicitly matched across branches.
- Historical fixed issues may no longer be available.
- Source code represents the current analyzed snapshot.
- Source code retrieval is not cached.
- API requests are processed sequentially.
- Reports may overwrite existing reports with identical names.
- Interrupted or failed report generation may leave partial files.
- Automatic HTTP retries are not currently implemented.
- Extremely long encoded filenames may exceed filesystem limits.

The application does not modify SonarQube issues, issue statuses
or source code.

---

## Roadmap

Potential future improvements include:

- Source code caching.
- Improved handling of very large issue collections.
- Additional issue matching strategies.
- File rename detection.
- Additional report export formats.
- Non-interactive command-line execution.
- CI/CD integration.
- Expanded compatibility testing.
- Additional security hardening.
- Improved release automation.

Roadmap items are not guaranteed features or release commitments.

---

## Contributing

Contributions, bug reports and improvement suggestions are welcome,
subject to the project's published contribution and licensing terms.

When reporting an issue, include:

- SonarHandler version.
- Java version.
- SonarQube version and edition.
- Operating system.
- Steps to reproduce.
- Expected behavior.
- Actual behavior.
- Sanitized error messages.

Do not include authentication tokens, confidential source code
or internal infrastructure information.

Before submitting code changes, run:

```bash
mvn clean verify
```

Changes should preserve existing functionality and include
appropriate regression tests.

---

## License

Copyright 2026 Algographic Engineering.

SonarHandler is licensed under the Apache License, Version 2.0.

See the [LICENSE](LICENSE) and [NOTICE](NOTICE) files for details.

---

## Disclaimer

SonarHandler is an independent utility that communicates with
the SonarQube Web API.

It is not an official SonarSource product and is not affiliated
with or endorsed by SonarSource.

SonarHandler does not perform static code analysis itself.
It retrieves and processes analysis results provided by SonarQube.

Generated reports and branch comparison results are intended
to support engineering review and decision-making.

They do not replace manual code review, security assessment
or independent verification of issue correction.