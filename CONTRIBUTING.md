# Contributing

Thanks for helping with GhostNet.

## Ground rules

- Be honest in code and docs. A feature that is not finished is marked *experimental* or *planned*.
- No fake networking, simulated peers, placeholder encryption or misleading indicators.
- No third-party backends, analytics, ads or mandatory accounts.
- Use established cryptographic libraries and protocols; do not invent algorithms.
- Do not claim a test passed unless you ran it.

## Getting started

See [DEVELOPMENT.md](DEVELOPMENT.md) for the build, test and device setup.

## Workflow

1. Open an issue to discuss larger changes first.
2. Fork, create a branch, make focused commits.
3. Run `gradle :app:testDebugUnitTest :app:assembleDebug`.
4. Add or update tests for behavior you change, and update the docs ([PROTOCOL.md](PROTOCOL.md),
   [SECURITY.md](SECURITY.md)) when the protocol or threat model changes.
5. Open a pull request using the template and say exactly how you tested it.

## Code style

Kotlin official style (see `.editorconfig`). Keep protocol code free of Android dependencies where
possible so it can be unit-tested on the JVM.

## Licensing

By contributing you agree that your contribution is licensed under the Apache License 2.0.
