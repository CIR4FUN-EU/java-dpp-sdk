# Agent instructions

Working rules for automated contributors. Humans: [CONTRIBUTING.md](CONTRIBUTING.md) is the
fuller version and takes precedence where the two overlap.

## The one command

```bash
./mvnw -B -ntp verify      # mvnw.cmd on Windows PowerShell
```

This is the gate. It compiles with `-Xlint` and `failOnWarning`, runs the enforcer rules,
runs 592 tests in 128 classes, and builds `dpp-auth/consumer-fixture/*` as standalone projects
against an isolated repository. CI runs the same command on every pull request
(`.github/workflows/build.yml`) and on `main` before publishing (`publish-images.yml`).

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
| Service layering | `ArchitectureTest` in `dpp-repository` and `mock-eu-registry` | Requests flow `api -> service -> repository`, and the web layer never names a `repository` type. Data returned by both layers comes from the SDK: lifecycle events are `dppsdk.core.lifecycle.DppLifecycleEventRecord` (`dpp-core`), registry entries are `dpp.registry.payloads.RegistryRecord`. **Search the SDK modules for an existing type before adding a record to a service; if none fits, add it to the owning SDK module rather than writing a service-local copy.** A backend implementation is wired only in `config`. No package cycles, no field injection, no `System.out`. |
| No secrets in the working tree | `maven-antrun-plugin` `secret-scan` in the root POM, `.gitleaks.toml` | gitleaks (Docker) scans the whole checkout, untracked files included, in `validate`. Read credentials from environment variables or placeholders. Without Docker it prints `skipped: secret scan` and passes; on CI it fails. |
| Time comes from the `Clock` bean | the same `ArchitectureTest` classes | A service must not call `Instant.now()`; inject `Clock` and call `Instant.now(clock)` so a test can fix time. |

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
| `dpp-repository` | The repository service API (Spring). Returns SDK types directly; it has no model package of its own |
| `mock-eu-registry` | The registry service API (Spring). Returns SDK types directly; it has no model package of its own |
| `integration-tests` | Cross-module journeys only |

`dpp-repository` is a configurable, deployable service built on the SDK libraries.
`mock-eu-registry` only simulates the EU registry for integration; it is not a deployment target.
The libraries are the product.

## Docker, and what "green" means

Eleven test classes are `@Testcontainers(disabledWithoutDocker = true)` — the PostgreSQL
backend, events, projection and end-to-end tests.

**Without a Docker daemon all eleven skip and `verify` still reports success.** That is
accepted: CI always has Docker (`ubuntu-latest` ships it) and runs the full tier on every
pull request and on `main`, with `docker info` in front of the build so a runner without Docker
fails loudly instead of going green with a silent gap.

So a local green without Docker is fine — but it is not the same green as CI's.
**If you ran without Docker, say so and name the tier you skipped:**

> Ran `./mvnw verify` without Docker: 11 Testcontainers classes skipped (PostgreSQL tier
> untested locally); CI covers them.

Check which applies before reporting, because the two look identical in the final line:

```bash
docker info >/dev/null 2>&1 && echo "docker: OK" || echo "docker: MISSING - Postgres tier will skip"
```

Never present a skipped test as a passing one. The same goes for any step you were unable to
run — report it as blocked.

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
