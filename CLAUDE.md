# Agent instructions

Working rules for automated contributors. Humans: [CONTRIBUTING.md](CONTRIBUTING.md) is the
fuller version and takes precedence where the two overlap.

## The one command

```bash
./mvnw -B -ntp verify      # mvnw.cmd on Windows PowerShell
```

This is the gate. It compiles with `-Xlint` and `failOnWarning`, runs the enforcer rules,
runs 1184 tests, and builds `dpp-auth/consumer-fixture/*` as standalone projects against an
isolated repository. CI runs the same command on every branch and pull request
(`.github/workflows/build.yml`).

Add `clean` only when you intend to discard `target/`. For one module,
`./mvnw -pl <module> -am verify` builds it with its upstream modules.

## The fast loop

`verify` takes about 17 minutes. While iterating, run the static guardrails on their own:

```bash
./mvnw -B -ntp -q -DskipTests test-compile                     # whole repo
./mvnw -B -ntp -q -DskipTests -pl <module> -am test-compile     # one module
```

Measured: about 1 minute for the whole repo with a warm `target/`, 2.5 minutes after a
`clean`, and a few seconds for a single module. It runs the enforcer rules and compiles main
**and** test sources with lint, so every static rule in the table below fails here exactly as
it does in `verify`.

It does **not** run the tests or the consumer fixtures. It is the inner loop, not the gate:
run the full `verify` before handing work over, and never report its result as though the
tests had passed.

## What is enforced, and where to change it

Do not restate these rules in prose — they fail the build on their own.

| Rule | Config | What it means |
|---|---|---|
| Compiler warnings are errors | `maven-compiler-plugin` in the root, `dpp-datamodel`, `dpp-postgres`, `dpp-sdk-clients` and `dpp-auth` POMs | `deprecation` and `serial` are deferred: [docs/LINT_BACKLOG.md](docs/LINT_BACKLOG.md). Do not add new suppressions to widen them. |
| SDK libraries stay framework-independent | `maven-enforcer-plugin` `bannedDependencies` in the same POMs | `dpp-datamodel`, `dpp-postgres`, `dpp-sdk-clients` and `dpp-auth` must not pull in Spring, directly or transitively. Spring belongs in `dpp-repository` and `mock-eu-registry`. |
| One version per dependency | `maven-enforcer-plugin` `dependencyConvergence` | Pin through `dependencyManagement`, not per module. |
| Published-artifact contract | `maven-invoker-plugin` in `dpp-auth` | The two consumer fixtures resolve `dpp-auth` from an isolated repository, exactly as a downstream application would. |
| No secrets in the working tree | `maven-antrun-plugin` `secret-scan` in the root POM, `.gitleaks.toml` | gitleaks (Docker) scans the whole checkout, untracked files included, in `validate`. Read credentials from environment variables or placeholders. Without Docker it prints `skipped: secret scan` and passes; on CI it fails. |

When a mistake recurs, add a rule, a type or a test — not a paragraph here. The levels, best
first: make it unexpressible (types, visibility, module boundaries), then a static check,
then a test, and only then prose.

## Module ownership

Keep a change in the module that owns the behaviour:

| Module | Owns |
|---|---|
| `dpp-datamodel/dpp-core` | DPP models, validation, JSON transport |
| `dpp-datamodel/dpp4fun` | The DPP4Fun semantic profile and typed furniture models |
| `dpp-auth` | Framework-independent access policy, disclosure, guarded mutation |
| `dpp-postgres/*` | PostgreSQL persistence, events, projections |
| `dpp-sdk-clients/*` | Generic HTTP clients and their payload types |
| `dpp-repository` | The repository service API (Spring) |
| `mock-eu-registry` | The registry service API (Spring) |
| `integration-tests` | Cross-module journeys only |

`dpp-repository` and `mock-eu-registry` are demo services, not production deployments. The
libraries are the product.

## Docker, and what "green" means

Ten test classes are `@Testcontainers(disabledWithoutDocker = true)`. **Without a Docker
daemon they skip and `verify` still reports success.** That is a false green. CI runs
`docker info` before the build so this cannot pass unnoticed there.

If you cannot run Docker, say which tier you did not run. Never present a skipped test as a
passing one. The same goes for any step you were unable to run — report it as blocked.

## Before you finish

- Update `CHANGELOG.md` for user-visible behaviour, public API, compatibility or setup changes.
- Preserve public API and JSON compatibility. For an intentional break, include migration
  guidance and flag the release impact.
- When changing models, mappers, codecs or semantic profiles, update the owning
  documentation and the canonical JSON fixtures. Do not infer new semantic rules from
  examples alone.
- Report the exact command you ran and its result.

## After changing a guardrail

If you touch a POM rule or `.github/workflows/build.yml`, re-run the probes that prove the
rules still fire:

```bash
python3 scripts/probe.py guardrail-probes.json
```

Probes write temporary files into the source tree, so do not run them alongside a watch or
dev process. They are slow on a Windows drive under WSL; CI runs them on rule changes
(`.github/workflows/probes.yml`).
