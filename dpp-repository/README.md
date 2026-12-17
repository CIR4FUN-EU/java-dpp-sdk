# DPP Repository Service

The DPP Repository exposes a REST API for storing and retrieving complete Digital Product Passport revisions. Choose a model profile at startup: `core` for generic passports, or `dpp4fun` for the furniture model of the Cir4Fun project and its validation. Both profiles use the same canonical passport model.

## Quickstart

Start the Repository and its PostgreSQL database in `demo-open` mode, which needs no tokens:

```bash
docker compose -f deploy/compose.yaml --env-file deploy/configs/cir4fun-open.env up -d --wait dpp-repo-api
curl http://localhost:8080/health
```

`demo-open` seeds eight demo passports. Read one, with no `Authorization` header:

```bash
curl http://localhost:8080/v1/dpps/49192c87-20c8-4b6f-88de-48b56ca4c211
```

Browse the rest at [Swagger UI](http://localhost:8080/swagger-ui/index.html). Compose binds loopback only: the Repository on `127.0.0.1:8080` and PostgreSQL on `127.0.0.1:5433`. When you are done:

```bash
docker compose -f deploy/compose.yaml --env-file deploy/configs/cir4fun-open.env down    # add -v to drop the database
```

This preset pulls the published release images. To run a candidate built from this checkout instead, add the local image override described under [Run with Docker](#run-with-docker). For the secured mode, the Swagger sign-in walkthrough and the Postman collections, follow the [API and demonstration guide](DEMO_GUIDE.md).

## Architecture

```mermaid
flowchart LR
  HTTP["HTTP callers<br/>including Java and Python SDKs"] --> Auth["Spring Security<br/>JWT checks in secured mode"]
  Auth --> API["Lifecycle, lookup, element,<br/>public disclosure and internal controllers"]
  API --> Payloads["dpp-repo-payloads"]
  API --> Service["DppRepoService"]
  Service --> Access["dpp-auth<br/>policy, projection and leaf guard"]
  Service --> Models["dpp-core and DPP4Fun<br/>validation and JSON"]
  Service --> Port["DppRepoBackend"]
  Port --> Memory["In-memory revisions"]
  Port --> Postgres["Core or DPP4Fun PostgreSQL backend"]
  Postgres --> DB[("Repository PostgreSQL")]
```

`dpp-core` provides the canonical model and JSON codecs. DPP4Fun adds furniture validation and semantic resolution. The Repository uses `dpp-postgres-core` for canonical JSONB revisions and the DPP4Fun adapter for furniture-specific persistence. `dpp-repo-payloads` supplies HTTP DTOs shared with the Java client. Memory storage keeps revisions only for the lifetime of the process.

## API

| Method and route | Purpose |
| --- | --- |
| `GET /health` | Anonymous health check |
| `POST /v1/dpps` | Create a passport |
| `GET /v1/dpps/{dppId}` | Read a passport; without a token, the approved public disclosure |
| `PATCH /v1/dpps/{dppId}` | Whole-DPP merge patch |
| `DELETE /v1/dpps/{dppId}` | Soft delete |
| `GET /v1/dpps/{dppId}/elements/{selector}` | Read one element |
| `PATCH /v1/dpps/{dppId}/elements/{selector}` | Update one element |
| `GET /v1/dppsByProductId/{productId}` | Look up by unique product identifier |
| `GET /v1/dppsByIdAndDate/{dppId}` | Read the revision valid at a date |
| `POST /v1/dppsByProductIds` | Batch lookup by product identifiers |
| `GET /internal/dpps` | List passport IDs |
| `GET /internal/dpps/{dppId}/events` | Read lifecycle events |

The `representation` query parameter selects `compressed` (EN 18223 compressed JSON, the default) or `full` (expanded JSON) on create, read and patch. Element selectors are a JSONPath subset addressing the caller's filtered view, such as `$.elements[1].elements[0]`; URL-encode them in the path segment. `$.elements[*]` and negative indices return 501, and a selector without the leading `$.` returns 400.

- Swagger UI and the OpenAPI document are served in `demo-open` and in the supplied secure stack; secured mode hides them unless `DPP_REPO_SECURITY_SWAGGER_ENABLED` is set. The [Quickstart](#quickstart) links both.
- Start with the [Java client examples](../dpp-sdk-clients/README.md) for `demo-open`, or [read with a bearer token](../deploy/README.md#read-a-protected-passport) for secured mode.
- The implemented routes and representations cover a subset of EN 18222. See the [SDK standards alignment](../README.md#standards-alignment).

## Security modes

- **`demo-open`** enables the local lifecycle, lookup and element APIs without bearer authentication. Use the explicit `demo-open` Spring profile and keep the demo on loopback.
- **`secured`** is the application default. Spring Security validates bearer JWT signatures, issuer, audience, time bounds (including a required `exp` claim) and, if configured, an access-token purpose claim. The EN 18239 actor roles and the organizations come from configurable token claims, so any OAuth 2.0 provider can be used. [DPP Auth](../dpp-auth/README.md) evaluates the per-role field grants, filters reads, produces the anonymous allowlisted view and checks that updates stay within the write grant.

In secured mode the policy grants each EN 18239 role a scope (`OWN_ORGANIZATION` or `ANY`) and the fields it may read and write; operations follow from these grants:

| Operation | Requires, for a role whose scope covers the passport | Otherwise |
| --- | --- | --- |
| Read (`GET /v1/dpps/{dppId}`, element, history, product lookup) | Any read grant; the response contains the header and only the granted fields | 404, as if the passport did not exist |
| Whole-DPP or element PATCH | Every changed field lies within the write grant; header fields need `header.<field>` | 403 without a new revision |
| Create | An owning role whose write grant covers every element of the new passport, for one of the caller's organizations | 403 |
| Soft delete | An owning role with write `*` | 403 |
| Lifecycle events | An owning role with read `*` | 403 |
| ID listing and batch lookup | An owning role with read access; results cover only the caller's organizations | 403 |

`GET /v1/dpps/{dppId}` without an `Authorization` header returns the approved public disclosure. Invalid bearer tokens return 401, and tokens without a known EN 18239 role return 403. The Repository validates the merged passport and writes against the authorized revision.

The bundled DPP4Fun policy grants `MANUFACTURER` everything for its own organization, `AUTHORIZED_REPRESENTATIVE` full reads plus the brand field, and `DISTRIBUTOR` full reads — all three within their own organization. `PROFESSIONAL_REPAIRER`, `RECYCLER`, `CUSTOMS_AUTHORITY` and `MARKET_SURVEILLANCE_AUTHORITY` read selected or all fields on every passport. See the [access-level walkthrough](DEMO_GUIDE.md#walk-through-the-access-levels) for the demo identities and sign-in steps, and the [configuration checklist](../deploy/README.md#production-configuration-checklist) for your own deployment.

These initial controls cover one configured issuer and the listed operations. Production security and formal DPP standards certification require separate assessment. Multi-issuer federation and custom role/action vocabularies remain future work.

## Run with Docker

For a Docker-only setup, follow the [deployment presets](../deploy/README.md#deployment-presets). Presets without the `local-images.env` override select the published release images; the [Quickstart](#quickstart) uses those.

To test the current Java checkout instead, run all commands below from the SDK root with JDK 17 and Docker Compose. In PowerShell, use `.\mvnw.cmd` in place of `./mvnw`.

```bash
./mvnw -pl dpp-repository -am package     # add -DskipTests when you only want the jar; the full run takes over 10 minutes
docker build -t cir4fun-local/dpp-repo-api:candidate -f dpp-repository/Dockerfile .
```

Then start one of the two modes:

```bash
# demo-open: no authentication
docker compose -f deploy/compose.yaml --env-file deploy/configs/cir4fun-open.env --env-file deploy/configs/local-images.env up -d --wait dpp-repo-api

# secured: also starts the bundled local Keycloak on 127.0.0.1:8180
docker compose -f deploy/compose.yaml --env-file deploy/configs/cir4fun-secure.env --env-file deploy/configs/local-images.env up -d --wait dpp-repo-api
```

For Core, substitute `deploy/configs/core-open.env` or `deploy/configs/core-secure.env`. To start both current services, follow [Build from source](../deploy/README.md#build-from-source) and select the open or secure preset there.

To customize the Repository, copy the chosen preset to `deploy/.env` if you do not already have one. Keep the preset's project name to reuse its storage. Edit settings such as `DPP_REPO_PORT`, `DPP_REPO_BACKEND` or `DPP_REPO_EVENTS_ENABLED`, then apply them:

```bash
docker compose -f deploy/compose.yaml --env-file deploy/.env --env-file deploy/configs/local-images.env up -d --wait dpp-repo-api
```

See [all Compose settings](../deploy/README.md#customize-configuration) and [safe restarts](../deploy/README.md#apply-changes-and-restart-safely). Stop the first preset before starting another on the same ports. Use separate PostgreSQL storage when switching model profiles.

## Run standalone

Build with JDK 17 from the repository root. The jar is named for the release version shared by all SDK artifacts; the commands below glob it, so name it explicitly in PowerShell.

```bash
./mvnw -pl dpp-repository -am package
java -jar dpp-repository/target/dpp-repository-*-exec.jar --spring.profiles.active=demo-open --dpp.repo.backend=memory
```

This starts DPP4Fun with memory storage and events enabled. The next command runs Core with events disabled using the [bundled Core demo policy](../deploy/security/core-local-access-policy.json).

```bash
java -jar dpp-repository/target/dpp-repository-*-exec.jar --spring.profiles.active=demo-open --dpp.repo.profile=core --dpp.repo.events.enabled=false --dpp.repo.security.policy=file:./deploy/security/core-local-access-policy.json
```

The Core adapter uses policy profile ID `core` and version `1.0.0`. Its resolver registers one semantic path: the `label` leaf of its synthetic content specification. The Core demo policy projects only the passport ID.

For a standalone PostgreSQL run, supply the datasource variables and add `--dpp.repo.backend=postgres`. For secured mode, provide the issuer, JWKS URL, audience, claim locations and a profile-matched policy before launching; the application fails to start without them. The bundled synthetic policy, local HTTP issuer/JWKS, and seeded demo passports require both the `secure-demo` profile and `dpp.repo.security.local-demo=true`. Set a deployment-specific policy with local-demo disabled and use HTTPS issuer and JWKS URLs outside the local demo. Your identity provider supplies roles and organizations in the access token.

### Configuration

These are standalone application defaults. Compose supplies its own settings; see [all Compose settings](../deploy/README.md#customize-configuration).

| Property | Environment variable | Values or purpose | Default |
| --- | --- | --- | --- |
| `server.port` | `DPP_REPO_PORT` | HTTP port | `8080` |
| `dpp.repo.backend` | `DPP_REPO_BACKEND` | `memory`, `postgres` | `memory` |
| `dpp.repo.security.mode` | `DPP_REPO_SECURITY_MODE` | `secured`, `demo-open` | `secured` |
| `dpp.repo.profile` | `DPP_REPO_PROFILE` | `core`, `dpp4fun` | `dpp4fun` |
| `dpp.repo.events.enabled` | `DPP_REPO_EVENTS_ENABLED` | `true`, `false` | `true` |
| `spring.profiles.active` | `SPRING_PROFILES_ACTIVE` | Local profiles `demo-open` and `secure-demo` | Unset |
| `server.address` | `DPP_REPO_BIND_ADDRESS` in the two local profiles | Bind address | Loopback in the local profiles |
| `spring.datasource.url`, `spring.datasource.username`, `spring.datasource.password` | `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Connection settings for `postgres` | Empty |
| `dpp.repo.security.issuer`, `dpp.repo.security.jwk-set-uri`, `dpp.repo.security.audience` | `DPP_REPO_SECURITY_ISSUER`, `DPP_REPO_SECURITY_JWK_SET_URI`, `DPP_REPO_SECURITY_AUDIENCE` | Trusted JWT issuer, JWKS URL and audience in `secured` mode | Unset |
| `dpp.repo.security.policy` | `DPP_REPO_SECURITY_POLICY` | Spring resource location for the profile-matched JSON policy | `classpath:security/demo-access-policy.json` |
| `dpp.repo.security.claims.roles`, `dpp.repo.security.claims.organization` | `DPP_REPO_SECURITY_CLAIMS_ROLES`, `DPP_REPO_SECURITY_CLAIMS_ORGANIZATION` | Token claim (name or dot-separated path) holding the EN 18239 roles and the organizations | `roles`, `organization` |
| `dpp.repo.security.token-purpose-claim`, `dpp.repo.security.token-purpose-value` | `DPP_REPO_SECURITY_TOKEN_PURPOSE_CLAIM`, `DPP_REPO_SECURITY_TOKEN_PURPOSE_VALUE` | Optional access-token claim and expected value; leave both empty to skip the check | Unset |
| `dpp.repo.security.jws-algorithms` | `DPP_REPO_SECURITY_JWS_ALGORITHMS` | Accepted JWS algorithms, comma-separated | `RS256` |
| `dpp.repo.security.local-demo`, `dpp.repo.security.swagger.enabled` | `DPP_REPO_SECURITY_LOCAL_DEMO`, `DPP_REPO_SECURITY_SWAGGER_ENABLED` | Local HTTP issuer/JWKS allowance in `secure-demo` and documentation opt-in | `false`, `false` |

## Lifecycle events

Optional lifecycle events record repository changes alongside canonical revisions. Set `DPP_REPO_EVENTS_ENABLED=false` and recreate the application to stop recording new events; revisions, demo-open history and existing event records stay available. While recording is disabled, the events endpoint returns 501 to callers who can access that passport's events. See [read-only PostgreSQL inspection](../deploy/README.md#inspect-postgresql-revisions-and-events).

## Tests and troubleshooting

Run service tests with `./mvnw -pl dpp-repository -am test`. PostgreSQL Testcontainers cases require Docker, and the full run takes over ten minutes.

If startup fails after a profile change, check the policy's semantic profile and the Repository's stored database profile in the logs. For secured requests, check the token issuer and audience before the role and organization claims and the policy grant. See [deployment troubleshooting](../deploy/README.md#troubleshoot) for the exact checks and recovery commands.
