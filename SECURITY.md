# Security Policy

## Project Information

- Project: SonarHandler
- Maintainer: Algographic Engineering
- License: Apache License 2.0
- SPDX License Identifier: Apache-2.0

## Supported Versions

SonarHandler is currently under active development.

Security fixes are intended to target the latest maintained version.

| Version | Security Support |
|---------|------------------|
| 0.2.0-beta | Active development |
| Earlier development versions | Not supported |

Beta versions may contain undiscovered defects and should not be
considered independently security-certified.

## Reporting a Vulnerability

If you discover a security vulnerability in SonarHandler, please
report it responsibly.

Do not disclose security vulnerabilities through public issues,
pull requests, discussions or social media before the maintainers
have had an opportunity to investigate.

Where available, use the repository's private vulnerability
reporting mechanism.

If private vulnerability reporting is unavailable, contact the
maintainer through a verified private communication channel.

### Information to Include

A vulnerability report should contain, where applicable:

- SonarHandler version.
- Java version.
- Operating system.
- SonarQube version and edition.
- Description of the vulnerability.
- Affected application component.
- Steps to reproduce the issue.
- Expected behavior.
- Actual behavior.
- Potential security impact.
- Sanitized logs or error messages.
- Suggested mitigation, if available.

Use synthetic data whenever possible.

Do not include:

- Authentication tokens.
- Passwords.
- Private keys.
- Proprietary source code.
- Confidential project information.
- Internal infrastructure details.
- Unredacted production reports.

## Responsible Disclosure

Security reports will be evaluated according to their technical
impact, reproducibility and affected application versions.

The maintainers intend to:

1. Review the submitted vulnerability report.
2. Investigate the reported behavior.
3. Assess the potential security impact.
4. Identify appropriate remediation.
5. Prepare and validate a correction where applicable.
6. Coordinate disclosure when appropriate.

Response and remediation times may vary depending on severity,
complexity and maintainer availability.

No guaranteed response time or remediation deadline is provided.

## Security Scope

Security reports concerning the following areas are relevant
to SonarHandler:

- Authentication token exposure.
- Unauthorized disclosure of sensitive information.
- Insecure HTTP communication.
- TLS certificate validation issues.
- Unsafe redirect handling.
- Configuration handling vulnerabilities.
- Path traversal.
- Unsafe report file generation.
- Unexpected file modification or overwrite.
- Malicious API response handling.
- Resource exhaustion.
- Dependency vulnerabilities.
- Executable JAR packaging vulnerabilities.
- Sensitive information exposure through logs or error messages.
- Terminal control sequence injection.

## Out of Scope

The following are generally outside the direct security scope
of SonarHandler:

- Vulnerabilities in the SonarQube server itself.
- Vulnerabilities in analyzed third-party source code.
- SonarQube server permission misconfiguration.
- Compromised user authentication tokens.
- Unsupported modifications of SonarHandler.
- Operating system vulnerabilities unrelated to SonarHandler.
- Expected access to reports by authorized local users.

Issues involving these areas may still be relevant if SonarHandler
introduces or amplifies the associated security risk.

## Authentication and Authorization

SonarHandler communicates with the SonarQube Web API using
Bearer token authentication.

The application relies on the permissions associated with the
provided authentication token.

SonarHandler does not implement its own authentication or
authorization server.

Users should:

- Use tokens with the minimum required permissions.
- Avoid administrative tokens unless strictly necessary.
- Revoke compromised or unused tokens.
- Follow their organization's credential rotation policy.
- Never share authentication tokens with unauthorized parties.

## Network Security

SonarHandler requires HTTPS server URLs through its application
configuration.

The application uses the native Java HTTP client and relies on
the Java runtime's TLS certificate validation mechanisms.

Automatic HTTP redirects are disabled.

Users should:

- Maintain an updated Java runtime.
- Use trusted server certificates.
- Verify the configured SonarQube server URL.
- Avoid disabling TLS certificate validation.
- Maintain an appropriate Java trust store.
- Use trusted network environments.

SonarHandler does not implement certificate pinning or mutual
TLS authentication.

## Configuration Security

SonarHandler supports external configuration through:

- Environment variables.
- External properties files.

Authentication credentials must not be embedded in distributed
application artifacts.

The following files may contain sensitive information:

    config.properties
    config.local.properties
    .env

These files must not be committed to public repositories.

The distributed example configuration must not contain valid
authentication credentials.

On Unix-like operating systems, access to local configuration
files can be restricted using:

    chmod 600 config.properties

Environment variables should also be treated as sensitive
runtime configuration.

Environment variables are not a substitute for a dedicated
secret management system.

## Report Security

Generated reports may contain sensitive information, including:

- Proprietary source code.
- Security vulnerabilities.
- Software quality findings.
- Internal project identifiers.
- Branch names.
- Source file paths.
- Issue identifiers.
- Software architecture information.
- Accepted and sandboxed issue information.

Reports are generated as unencrypted UTF-8 plain-text files.

SonarHandler does not provide:

- Report encryption.
- Report access control.
- Automatic report sanitization.
- Secure report deletion.
- Automatic report retention policies.

Users are responsible for protecting generated reports according
to their organization's information security requirements.

Reports must be reviewed before being shared externally.

## Data Handling

SonarHandler retrieves information from the configured SonarQube
server and processes it locally.

The application is designed to:

- Retrieve issue information.
- Retrieve rule information.
- Retrieve branch information.
- Retrieve available source code context.
- Process issue comparisons in memory.
- Write generated reports to the configured output directory.

SonarHandler does not implement:

- Application telemetry.
- Usage analytics.
- Cloud report storage.
- Automatic report uploads.
- External crash reporting.
- Automatic software updates.

SonarHandler does not intentionally modify SonarQube issues,
issue statuses, project settings or source code.

## Accepted and Sandboxed Issues

Accepted issues must not be interpreted as corrected issues.

Sandboxed issues must not be interpreted as corrected issues.

Branch comparison results represent heuristic matching of
available SonarQube issue data.

An unmatched issue does not establish that a vulnerability
has been corrected.

Security-related findings should be independently reviewed
before remediation is considered complete.

## Dependency Security

SonarHandler uses third-party libraries and build tools.

Dependencies should be reviewed regularly for:

- Known security vulnerabilities.
- Unsupported versions.
- Transitive dependency risks.
- Supply chain risks.
- Licensing obligations.

Users should obtain application artifacts from trusted
distribution channels.

Dependency vulnerability scanning reduces risk but does not
guarantee the absence of vulnerabilities.

## Build and Distribution Security

Before publishing a release, maintainers should:

- Execute the automated regression test suite.
- Review dependency vulnerabilities.
- Review dependency licensing requirements.
- Inspect the packaged executable JAR.
- Verify that authentication credentials are not included.
- Verify that local configuration files are not included.
- Verify that generated reports are not included.
- Review release artifacts for sensitive information.
- Generate artifact integrity checksums.

## Security Limitations

SonarHandler is an independent reporting and comparison utility.

It does not replace:

- Static application security testing.
- Dynamic application security testing.
- Manual security code review.
- Penetration testing.
- Vulnerability management systems.
- Security information and event management systems.
- Independent verification of vulnerability remediation.

No security certification or guarantee of vulnerability-free
operation is provided.

## Bug Bounty

SonarHandler does not currently operate a paid bug bounty program.

Responsible vulnerability reports are welcome.

## Legal

SonarHandler is distributed under the Apache License, Version 2.0.

See the LICENSE and NOTICE files for additional information.

Copyright 2026 Algographic Engineering.