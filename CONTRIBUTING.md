# Contributing to the Java DPP SDK

Thanks for helping improve the SDK. This guide covers development contributions to the Java repository. For SDK usage, start with the [README](README.md). Automated contributors should read [CLAUDE.md](CLAUDE.md), the short version of this guide.

## Development setup

The project targets JDK 17 and includes the Maven Wrapper, so a separate Maven installation is
not required. From the repository root:

```bash
git clone https://github.com/CIR4FUN-EU/java-dpp-sdk.git
cd java-dpp-sdk
./mvnw verify
```

On Windows PowerShell, run `.\mvnw.cmd verify` instead. Add `clean` only when you intend to remove existing `target/` build output. The full build and test commands are documented in the [deployment guide](deploy/README.md#build-from-source).

The full reactor requires JDK 17. PostgreSQL integration tests use Testcontainers and require a
working Docker-compatible runtime; Compose-based demos require Docker Compose v2. If Docker is
unavailable, the eleven `@Testcontainers(disabledWithoutDocker = true)` classes skip and `verify`
still reports success; CI always has Docker and runs them. Record the skipped tier explicitly
rather than treating skipped tests as passed.

The reactor contains the independently parented `dpp-datamodel`, `dpp-postgres`, and
`dpp-sdk-clients` projects, plus `dpp-auth`, root services (`dpp-repository` and
`mock-eu-registry`), and the test-only `integration-tests` module. `deploy/` contains local Compose
assets and `postman/` contains collections. The root POM aggregates the projects and parents
`dpp-auth`, the root services and integration tests. See each module
README for module-specific setup.

`./mvnw verify` is the gate, and CI runs it on every pull request
(`.github/workflows/build.yml`) and on `main` before publishing. It also enforces, so you do not have to remember:

- compiler warnings as errors (`-Xlint`, minus the categories tracked in
  [docs/LINT_BACKLOG.md](docs/LINT_BACKLOG.md));
- that `dpp-datamodel`, `dpp-postgres`, `dpp-sdk-clients` and `dpp-auth` pull in no Spring;
- one version per dependency (`dependencyConvergence`);
- that `dpp-auth/consumer-fixture/*` still build against the SDK as published artifacts;
- the layering of both demo services (`ArchitectureTest`): `api -> service -> repository`, the
  web layer never naming a `repository` type (data both layers return is an SDK type; if none
  fits, add one to the owning SDK module instead of a service-local copy),
  a backend implementation wired only in `config`, no package cycles, no field injection, and
  services taking the `Clock` bean instead of calling `Instant.now()`.

While iterating, `./mvnw -B -ntp -DskipTests test-compile` runs the enforcer rules and
compiles main and test sources with lint in about a minute, without the test suite. It is an
inner loop, not a substitute for `verify`.

Each rule lives in the POM that owns it. After changing one, re-run
`python3 scripts/probe.py guardrail-probes.json` to prove it still fires. When a mistake
recurs, add a rule, a type or a test rather than a paragraph here.

The repository currently has no Maven artifact publishing workflow or documented Maven release
procedure; `.github/workflows/publish-images.yml` publishes container images only. Do not infer a
Maven publication process from that workflow.

## Making changes

- Keep changes in the module that owns the behavior: `dpp-datamodel` for DPP models and validation, `dpp-auth` for framework-independent access functions, `dpp-postgres` for PostgreSQL persistence, `dpp-sdk-clients` for generic HTTP clients, `dpp-repository` and `mock-eu-registry` for their service APIs, and `integration-tests` for cross-module journeys.
- Add or update focused tests for changed behavior. Preserve existing tests and public API and JSON
  compatibility; for intentional breaking changes, include migration guidance and coordinate the
  release impact with maintainers.
- When changing models, mappers, codecs, or semantic profiles, update the owning model/profile
  documentation and relevant canonical JSON fixtures or tests. Do not infer new semantic rules
  from examples alone.
- Update `CHANGELOG.md` for user-visible behavior, public API, compatibility, or setup changes.
- For focused validation, use the owning module's Maven Wrapper command and include required upstream modules with `-am`. For changes contained in one module, run its focused tests with required upstream modules; use the full root `clean verify` when a change spans modules.
- Keep examples free of credentials and other secrets. Describe limitations accurately; demo services are not production deployments.

## Pull requests

Before opening a pull request:

1. Run the relevant tests and record the exact command and result.
2. Review the diff for unrelated files, generated artifacts, and secrets.
3. Explain the behavior change and any compatibility impact in the pull request description.
4. Update user-facing documentation when behavior or setup changes.

Maintainers review pull requests for scope, tests, API/JSON compatibility, documentation, and
changelog coverage. Respond to requested changes in the pull request; do not merge your own
contribution unless repository permissions and the project's review rules explicitly allow it.

## License and contributions

The repository is licensed under the [Apache License, Version 2.0](LICENSE). Contributions
intentionally submitted for inclusion are governed by Section 5 of that license unless a separate
written agreement applies. Submit only work that you are authorized to contribute, and preserve
required third-party license and attribution notices. For security concerns, follow
[SECURITY.md](SECURITY.md); do not report vulnerabilities in a public issue.
