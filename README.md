# DPP SDK (Java)

Java 17 / Maven SDK for building, validating, serializing and exchanging Digital Product Passports. Contains an EN 18223-oriented core model, a typed Cir4Fun furniture profile, field-level EN 18239 access control, optional PostgreSQL persistence, generic HTTP clients, a deployable repository service and a mock EU registry for integration.

<p align="center">
  <img src="docs/dpp-sdk-components.drawio.png" width="520"
       alt="DPP SDK components: datamodels, access control, repository, registry, clients and example code as ready-made building blocks around your own business logic and UI">
</p>

The SDK gives you the datamodels, access policy, repository persistence, HTTP clients and a deployable repository service as ready-made blocks that plug together. Your business logic and UI are the only part you build yourself.

`dpp-repository` is a configurable service you can deploy as is or extend. `mock-eu-registry` only simulates the EU registry so the integration flow can run end to end; it is not meant for deployment.

The SDK is developed in [Cir4Fun](https://cir4fun.eu), a Horizon Europe project that moves the furniture sector towards circularity through Digital Product Passports and EcoDesign ([CORDIS 101182081](https://cordis.europa.eu/project/id/101182081)). [c4f-project-main](https://github.com/CIR4FUN-EU/c4f-project-main) links to the project's other repositories, including the [Python SDK](https://github.com/CIR4FUN-EU/python-dpp-sdk), the [DPP4Fun data models](https://github.com/CIR4FUN-EU/DPP4Fun) and the [public deliverables](https://github.com/CIR4FUN-EU/c4f-project-deliverables).

Source and releases: [CIR4FUN-EU/java-dpp-sdk](https://github.com/CIR4FUN-EU/java-dpp-sdk) · [changelog](CHANGELOG.md) · [license](LICENSE) · [contributing](CONTRIBUTING.md) · [security policy](SECURITY.md)

## Standards alignment

Coverage is partial throughout. No validation result in this SDK proves legal compliance or certification.

- **EN 18219 — identifiers:** local checks for selected GS1 Digital Link, GLN and Identification Link methods, when the caller supplies a validation context. No issuance, online resolution or global uniqueness.
- **EN 18221 — persistence:** canonical JSONB revisions with history and point-in-time reads. Retention, backup, security and deployment are out of scope.
- **EN 18222 — APIs:** both the repository and the registry expose the standardised API as specified — EN 18222 routes, operation names, result envelopes and FULL/COMPRESSED representations — not a bespoke interface. Client code written against the standard works against them unchanged. The implemented set of operations is a selected subset, route availability depends on the security mode, and conformance is not certified.
- **EN 18223 — DPP content:** passport header, five DataElement forms, expanded and compressed JSON, local semantic and format validation.
- **EN 18239 — access rights:** all 13 actor roles with organization scope, field-level read and write grants, explicit public disclosure and default-deny access; see [`dpp-auth`](dpp-auth/README.md). Consumer-owned identity governance, approved disclosure policies and infrastructure hardening are out of scope.
- **EN 18246 — data authentication:** JWT signatures authenticate access tokens. Authentication and integrity of the passport data itself are out of scope.
- **OAuth 2.0 and JWT (RFC 6749, 6750, 7515, 7517, 7519, 8725):** secured mode is an OAuth 2.0 resource server — bearer JWTs, JWS verification (RS256 by default), keys from a configured JWKS endpoint, issuer, time, audience and optional purpose validation, and roles and organizations read from configurable claims, so any compliant provider works. Token issuance, refresh and provider operation are out of scope; see [configure security](deploy/README.md#configure-security).
- **Cir4Fun D4.1:** 19 general aspects and six Characteristics variants as typed immutable views.

Known limitations and unresolved source disagreements are recorded in the [model guide](dpp-datamodel/MODEL_GUIDE.md#source-decisions-and-model-limitations). In short: compressed JSON omits some semantic metadata, so expansion is best-effort; the generic clients transport JSON without validating domain content; the demo services establish no production security or durability; and the registry records supplied identifiers without fetching repository content.

> Commands below use Bash/forward slashes, which also work in PowerShell. On Windows, use `mvnw.cmd` where a command says `./mvnw`.

## Quick start

Needs Docker with Compose v2 — no local Java or Maven. Run from the repository root:

```bash
docker compose -f deploy/compose.yaml --env-file deploy/configs/cir4fun-secure.env up -d --wait --pull always
```

This pulls the published repository and registry images and starts each with its own PostgreSQL 16 database, plus a local Keycloak with synthetic demo identities. Then:

| Service | Health | Swagger UI |
| --- | --- | --- |
| Repository API | [:8080/health](http://localhost:8080/health) | [:8080/swagger-ui/index.html](http://localhost:8080/swagger-ui/index.html) |
| Registry API | [:8081/health](http://localhost:8081/health) | [:8081/swagger-ui/index.html](http://localhost:8081/swagger-ui/index.html) |
| Keycloak (secured presets) | [:8180](http://localhost:8180) | — |

Both health endpoints return JSON with `status` `UP`. Stop with `down` (add `-v` to delete the database volumes and their data):

```bash
docker compose -f deploy/compose.yaml --env-file deploy/configs/cir4fun-secure.env down
```

The command above needs no configuration; the preset carries working defaults. Four presets in `deploy/configs/` cover the DPP4Fun furniture model and the generic Core model, each in open or secured mode. To change ports, image tag, storage backend, validation profile or identity provider, copy a preset and edit it — see the [deployment guide](deploy/README.md) for those settings, for [obtaining a local token](deploy/README.md#obtain-a-local-token) and [reading a protected passport](deploy/README.md#read-a-protected-passport), and for [using the images in your own project](deploy/README.md#use-the-images-in-your-own-project).

## Build from source

Needs JDK 17 with `JAVA_HOME` set. The Maven wrapper is included.

```bash
./mvnw clean verify              # build and test everything
./mvnw clean install             # also install the artifacts locally
```

To build and run the demo API images from this checkout instead of the published ones:

```bash
./mvnw clean verify
docker build -t cir4fun-local/dpp-repo-api:candidate -f dpp-repository/Dockerfile .
docker build -t cir4fun-local/dpp-registry-api:candidate -f mock-eu-registry/Dockerfile .
docker compose -f deploy/compose.yaml --env-file deploy/configs/cir4fun-secure.env --env-file deploy/configs/local-images.env up -d --wait
```

Keep the local image override last on every Compose command for that stack — see [build from source](deploy/README.md#build-from-source).

## Architecture

The detailed module view behind the component overview above:

![Java DPP SDK architecture](docs/dpp-sdk-architecture.drawio.png)

The canonical passport belongs to `dpp-core`; `dpp4fun` supplies immutable typed views over that same model. The PostgreSQL modules store complete revisions plus derived query data and optional lifecycle events. The HTTP clients accept JSON without depending on domain models. The repository uses `dpp-auth` for access decisions and public projection, and stores full passports; the mock registry stores only metadata, in its own backend.

[Editable Draw.io source](docs/dpp-sdk-architecture.drawio) — both diagrams are pages in this one file.

## Modules

| Module | Responsibility | Start here |
| --- | --- | --- |
| `dpp-datamodel` | Canonical core model, validation, codecs, typed DPP4Fun profile | [README](dpp-datamodel/README.md) · [model guide](dpp-datamodel/MODEL_GUIDE.md) |
| `dpp-auth` | Framework-independent access policy, EN 18239 roles, field-level grants, public disclosure | [README](dpp-auth/README.md) |
| `dpp-postgres` | Optional PostgreSQL persistence, projections, lifecycle events | [README](dpp-postgres/README.md) |
| `dpp-sdk-clients` | Model-independent repository and registry HTTP clients | [README](dpp-sdk-clients/README.md) |
| `dpp-repository` | Repository API service with memory/PostgreSQL backends and secured mode | [README](dpp-repository/README.md) · [demo guide](dpp-repository/DEMO_GUIDE.md) |
| `mock-eu-registry` | Mock of the EU registry for local integration; stores registration metadata only | [README](mock-eu-registry/README.md) |
| `integration-tests` | Test-only integration journeys across SDK, repository and registry | [README](integration-tests/README.md) |
| `deploy` | Compose presets and Keycloak configuration for the demo stack | [README](deploy/README.md) |

`dpp-repository`, `mock-eu-registry` and `deploy` are services and deployment configuration, not consumer libraries. For a working end-to-end flow — build a typed passport, validate, serialize, create/read/update/register over HTTP, with or without a token — see the [client README](dpp-sdk-clients/README.md).

In secured mode the repository is an OAuth 2.0 resource server: every authenticated read is filtered to the fields the caller's EN 18239 roles may read, changes are accepted only within the caller's write grant, and anything not granted is denied, apart from explicitly public disclosure. The decisions live in `dpp-auth`, so the same policy can be reused outside this repository.

## Consumer Maven artifacts

All artifacts share one version per release. Set it once and use `${dpp.version}` in every dependency:

```xml
<properties>
  <dpp.version>X.Y.Z</dpp.version> <!-- latest release tag -->
</properties>
```

The [changelog](CHANGELOG.md) lists what each release changed.

| Purpose | Maven coordinate |
| --- | --- |
| Generic DPP core | `dpp.datamodel:dpp-core` |
| Typed DPP4Fun model | `dpp.datamodel:dpp4fun` |
| Access policy and public projection | `dpp.datamodel:dpp-auth` |
| PostgreSQL persistence | `dpp.postgres:dpp-postgres-core`, `dpp.postgres:dpp4fun-postgres` |
| Repository client | `dpp.client:dpp-repo-client`, `dpp.client:dpp-repo-payloads` |
| Registry client | `dpp.client:dpp-registry-client`, `dpp.client:dpp-registry-payloads` |
| Shared by both clients (transitive) | `dpp.client:dpp-api-payloads`, `dpp.client:dpp-api-client-common` |

The module READMEs show which to pick and give usage examples. `./mvnw clean install` resolves them from this checkout.

## Funding acknowledgement

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/eu-funded-by-neg.png">
  <img src="docs/eu-funded-by-pos.png" width="300" alt="Funded by the European Union">
</picture>

This project has received funding from the European Union’s Horizon Europe research and innovation programme under grant agreement No 101182081. Views and opinions expressed are however those of the author(s) only and do not necessarily reflect those of the European Union or the European Research Executive Agency (REA). Neither the European Union nor the granting authority can be held responsible for them.

This work has received funding from the Swiss State Secretariat for Education, Research and Innovation (SERI).
