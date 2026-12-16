# Deployment Guide

Run a DPP Repository and a metadata-only mock Registry, either as a self-contained demo or against your own identity provider and access policy. Each service uses its own storage, and the supplied stacks publish their ports on loopback.

## Who this guide is for

| Your goal | Start at |
| --- | --- |
| See the services running, with working identities and data, configuring nothing | [Part 1 — Run the bundled demo](#part-1--run-the-bundled-demo) |
| Point the Repository at your own OAuth 2.0 provider and your own access policy | [Part 2 — Configure your own deployment](#part-2--configure-your-own-deployment) |
| Restart, inspect, upgrade or debug a running stack | [Part 3 — Operate the stack](#part-3--operate-the-stack) |

Everything in Part 1 is disposable: the bundled Keycloak, the synthetic identities, the published demo secrets and the sample policies exist to demonstrate behavior and are not a starting point for real data. Part 2 lists exactly which settings you replace and which demo-only switches you remove.

Install Docker with Compose v2.23.1 or later; the stacks here were verified with 2.29.2. Run Compose from the folder containing your Compose file and environment file. Part 1 needs nothing else. The optional steps use `curl` and `jq` for tokens, JDK 17 to build from source, and Node with [newman](https://www.npmjs.com/package/newman) for the Postman collections.

---

# Part 1 — Run the bundled demo

Nothing here needs configuration. Pick a preset, start it, and all identities, policies and seed data come from the images and the bundled realm.

## Deployment presets

All deployments use [`compose.yaml`](compose.yaml) with one of the presets below. All enable Repository events and start both applications with independent PostgreSQL 16 databases. The secure presets also start local Keycloak.

| Preset | Model | Repository security | What it demonstrates |
| --- | --- | --- | --- |
| [cir4fun-open](configs/cir4fun-open.env) | DPP4Fun furniture | Local demo-open | The API and data model with authentication switched off |
| [cir4fun-secure](configs/cir4fun-secure.env) | DPP4Fun furniture | Secured | Token verification, EN 18239 roles and field-level grants |
| [core-open](configs/core-open.env) | Generic Core | Local demo-open | The same API with the profile-neutral Core adapter |
| [core-secure](configs/core-secure.env) | Generic Core | Secured | Secured mode against a Core policy |

Start the DPP4Fun secure preset from `deploy/`:

```bash
docker compose --env-file configs/cir4fun-secure.env up -d --wait --pull always
```

Substitute any of the four preset names. The presets have distinct project names and database volumes, but every preset publishes the same host ports — 8080, 8081, 8180 and the PostgreSQL ports 5433 and 5434 — so stop one stack or configure different host ports before starting another. For locally built candidates, see [Build from source](#build-from-source) and keep the local image override last on every Compose command.

The image publication workflow tests all four configurations before it publishes images.

### Versioned release images

`compose.yaml` defaults to the current release tags of `ghcr.io/cir4fun-eu/dpp-repo-api` and `ghcr.io/cir4fun-eu/dpp-registry-api`, which match the SDK version in the root `pom.xml`. Set `DPP_IMAGE_TAG` to select another published tag. To run a locally built candidate instead, see [Build from source](#build-from-source).

## Check the services

| Service | Health | Swagger UI | OpenAPI |
| --- | --- | --- | --- |
| Repository | [8080/health](http://localhost:8080/health) | [Swagger](http://localhost:8080/swagger-ui/index.html) | [JSON](http://localhost:8080/v3/api-docs) |
| Registry | [8081/health](http://localhost:8081/health) | [Swagger](http://localhost:8081/swagger-ui/index.html) | [JSON](http://localhost:8081/v3/api-docs) |
| Local Keycloak | [Realm discovery](http://localhost:8180/realms/cir4fun/.well-known/openid-configuration) | | |

Both health routes are public in every mode and answer with their service name:

```bash
curl -fsS http://localhost:8080/health && curl -fsS http://localhost:8081/health
```

```json
{"status":"UP","service":"dpp-repo-api"}
{"status":"UP","service":"dpp-registry-api"}
```

In demo-open their base URLs redirect to Swagger UI. Secured mode exposes the documentation routes only when enabled, as in the two secure presets; the application default is to hide them.

```bash
docker compose --env-file configs/cir4fun-secure.env ps
docker compose --env-file configs/cir4fun-secure.env logs --tail 100 dpp-repo-api dpp-registry-api
```

For a local candidate, add `--env-file configs/local-images.env` after the preset on both commands.

## Use the APIs

See the [Repository demonstration guide](../dpp-repository/DEMO_GUIDE.md) for the local Swagger accounts, identity switching, the access-level walkthroughs and Postman import. For the Java client walkthrough, see the [client README](../dpp-sdk-clients/README.md).

Append `dpp-repo-api` or `dpp-registry-api` to a preset startup command to select a single service and its dependencies. Appending `dpp-repo-db dpp-registry-db` runs only the databases for local JARs. The [Repository](../dpp-repository/README.md#run-with-docker) and [Registry](../mock-eu-registry/README.md#docker-quick-start) guides also show how to build and run each image locally.

The secure presets ship these synthetic identities in the [realm fixture](keycloak/realm-export.json). Roles are Keycloak realm roles and the organization is an attribute of the `cir4fun` or `foreign` group, mapped to the `organization` claim.

| Demo client | Role | Organization |
| --- | --- | --- |
| `dpp-editor` | `MANUFACTURER` | `urn:example:operator:cir4fun` |
| `dpp-field-editor` | `AUTHORIZED_REPRESENTATIVE` | `urn:example:operator:cir4fun` |
| `dpp-reader` | `DISTRIBUTOR` | `urn:example:operator:cir4fun` |
| `foreign-reader` | `DISTRIBUTOR` | `urn:example:operator:foreign` |
| `dpp-recycler` | `RECYCLER` | none |
| `dpp-market-surveillance` | `MARKET_SURVEILLANCE_AUTHORITY` | none |

### Obtain a local token

The following commands use the disposable local `dpp-editor` service account. The demo client secret comes from the bundled realm fixture. Keep real credentials and tokens out of logs and source control. This command uses Bash and `jq`.

```bash
DPP_ACCESS_TOKEN="$(curl -fsS \
  --data grant_type=client_credentials --data client_id=dpp-editor \
  --data client_secret=demo-only-editor-secret \
  http://localhost:8180/realms/cir4fun/protocol/openid-connect/token | jq -er .access_token)" &&
  export DPP_ACCESS_TOKEN
```

This version uses PowerShell.

```powershell
$tokenEndpoint = 'http://localhost:8180/realms/cir4fun/protocol/openid-connect/token'
$env:DPP_ACCESS_TOKEN = (Invoke-RestMethod -Method Post -Uri $tokenEndpoint -Body @{
    grant_type = 'client_credentials'
    client_id = 'dpp-editor'
    client_secret = 'demo-only-editor-secret'
}).access_token
```

Use the token for API clients, or paste it into **Authorize** when Swagger is configured for bearer input. For another local identity, use its client ID and disposable secret from the [realm fixture](keycloak/realm-export.json).

### Read a protected passport

Every preset seeds the passport `49192c87-20c8-4b6f-88de-48b56ca4c211`, owned by `urn:example:operator:cir4fun`, so the commands below run as written on a fresh stack. The DPP4Fun presets seed a bed passport under that ID and the Core presets a Core passport, so only the response body differs. With `DPP_ACCESS_TOKEN` set from the step above, read it as the editor:

```bash
curl -fsS -H "Authorization: Bearer $DPP_ACCESS_TOKEN" \
  http://localhost:8080/v1/dpps/49192c87-20c8-4b6f-88de-48b56ca4c211 | jq .
```

```powershell
Invoke-RestMethod -Uri 'http://localhost:8080/v1/dpps/49192c87-20c8-4b6f-88de-48b56ca4c211' `
    -Headers @{ Authorization = "Bearer $env:DPP_ACCESS_TOKEN" } | ConvertTo-Json -Depth 20
```

The response contains only the fields the caller's EN 18239 roles may read. Repeat it with a token for `dpp-recycler` or `foreign-reader` to see the same passport filtered differently, or missing entirely. Without the header the same URL returns the public view, which carries only the policy's disclosure allowlist.

To do the same from Java, see the [repository client setup](../dpp-sdk-clients/README.md#repository-client-setup), which shows the bearer-token supplier. The [live security journey](../integration-tests/README.md#live-security-journey) exercises DPP4Fun creation, public disclosure, FULL and COMPRESSED access, and fine-grained mutation.

## Build from source

Run these commands from the Java checkout root with JDK 17 and Docker. `clean verify` removes previous Maven outputs and gives you a fresh full build and test run. The committed Dockerfiles copy the resulting executable JARs from `target/`. Use `clean install` instead if you also want to run the Java examples or the integration tests below: they resolve the SDK artifacts from `~/.m2`, which `verify` does not populate.

```bash
./mvnw clean verify
docker build -t cir4fun-local/dpp-repo-api:candidate -f dpp-repository/Dockerfile .
docker build -t cir4fun-local/dpp-registry-api:candidate -f mock-eu-registry/Dockerfile .
```

Use `mvnw.cmd` on Windows. From `deploy/`, add the local image override after your chosen preset, and keep both environment file arguments for this local stack.

```bash
docker compose --env-file configs/cir4fun-secure.env --env-file configs/local-images.env up -d --wait
```

After rebuilding an image with the same `candidate` tag, explicitly replace the running API containers.

```bash
docker compose --env-file configs/cir4fun-secure.env --env-file configs/local-images.env up -d --wait --force-recreate dpp-repo-api dpp-registry-api
```

To remove only this stack's containers and network while keeping its PostgreSQL data, run `docker compose --env-file configs/cir4fun-secure.env --env-file configs/local-images.env down` from `deploy/`.

After a source change, repeat the build and force-recreate the services using the same preset and override, as in [Apply changes and restart safely](#apply-changes-and-restart-safely). To transfer the images, run `save` on the build host, copy the archive and deployment directory, then run `load` and use the local override on the Docker-only host.

```bash
docker save -o dpp-candidate.tar cir4fun-local/dpp-repo-api:candidate cir4fun-local/dpp-registry-api:candidate
docker load -i dpp-candidate.tar
```

## Stop the demo

Stop the stack with the same environment files you started it with, from `deploy/`:

```bash
docker compose --env-file configs/cir4fun-secure.env down
```

This removes that project's containers and network and keeps its PostgreSQL volumes, so the next `up` finds the same data. Append `-v` to delete the two database volumes as well and start from empty storage. To keep the containers and resume them later, use `stop` and `start` instead; `start` returns before the services are ready, so re-check the [health routes](#check-the-services). See [Apply changes and restart safely](#apply-changes-and-restart-safely) for the full set.

# Part 2 — Configure your own deployment

This part replaces the demo's identity provider, policy and storage with your own. Read [Configure security](#configure-security) first: it defines what your provider has to deliver. [Customize configuration](#customize-configuration) then lists every setting, separating the ones you own from the demo-only switches you remove.

## Configure security

The Repository is an OAuth 2.0 resource server that works with **any provider issuing JWT access tokens**. There is no provider-specific code: you configure a JWKS endpoint, an issuer, an audience and the two claim locations that carry the caller's EN 18239 roles and organizations. OpenID Connect discovery is not used, so even a plain JWT issuer works. Keycloak appears here only as the bundled local example.

### How a request is authorized

```mermaid
sequenceDiagram
    autonumber
    participant C as Client application
    participant I as Your identity provider
    participant R as DPP Repository
    participant A as dpp-auth library

    C->>I: Request an access token
    I-->>C: Signed JWT (iss, aud, exp, sub, roles, organizations)
    C->>R: GET /v1/dpps/{id} with Authorization: Bearer token
    R->>I: Fetch signing keys from the JWKS endpoint (cached)
    I-->>R: Public keys
    Note over R: Verify signature, issuer, audience,<br/>expiry and the optional purpose claim
    Note over R: Map the roles and organization claims<br/>to EN 18239 actor roles
    R->>A: Trusted actor + passport ID and its economic operator
    A-->>R: Access grant (readable and writable field paths)
    Note over R: Filter the response to granted fields,<br/>or reject a write outside the grant
    R-->>C: Filtered passport, or 401 / 403 / 404
```

Two details decide whether your provider works:

- **Role names must match exactly.** The roles claim must carry the literal EN 18239 names (`MANUFACTURER`, `RECYCLER`, `MARKET_SURVEILLANCE_AUTHORITY`, and the others listed in the [policy reference](../dpp-auth/README.md#configure-an-access-policy)). Other values are ignored, and a token with no recognized role is denied. OAuth scopes confer no grants.
- **Organization values must match your passport data.** For roles scoped to `OWN_ORGANIZATION`, the Repository compares the organization claim against the `economicOperatorId` stored in the passport header. The comparison is exact, with no normalization, so the provider has to emit the same operator identifiers your passports use.

The [access policy](../dpp-auth/README.md#configure-an-access-policy) then decides per role which passports (own organization or any) and which fields the caller may read and write; reads are filtered to the granted fields. Public disclosure uses its own field allowlist and needs no token.

### What your provider must support

| Requirement | Why | Setting |
| --- | --- | --- |
| JWT access tokens | There is no token introspection path, so opaque tokens cannot be verified | — |
| A JWKS endpoint reachable **from the Repository container** | Signature keys are fetched and cached from it | `DPP_REPO_SECURITY_JWK_SET_URI` |
| An `iss` claim equal to the configured issuer | Tokens from other issuers are rejected; exactly one issuer is supported per instance | `DPP_REPO_SECURITY_ISSUER` |
| An `aud` claim containing the configured audience, as a string or array | Confirms the token was issued for this Repository | `DPP_REPO_SECURITY_AUDIENCE` |
| An `exp` claim | Tokens without an expiry are rejected | — |
| A supported signature algorithm | `RS256` by default; set others explicitly | `DPP_REPO_SECURITY_JWS_ALGORITHMS` |
| A `sub` claim, or `azp` for service accounts | Identifies the caller | — |
| A claim carrying the EN 18239 role names | Supplies the actor roles | `DPP_REPO_SECURITY_CLAIMS_ROLES` |
| A claim carrying the organization identifiers | Supplies the economic operators the caller acts for | `DPP_REPO_SECURITY_CLAIMS_ORGANIZATION` |
| HTTPS issuer and JWKS URLs | Enforced outside the local demo | — |

A claim location is either a claim name (including names that contain dots, such as Auth0 namespaces) or a dot-separated path into nested claims such as `realm_access.roles`. A claim may hold a string or an array of strings.

No OpenID Connect discovery, userinfo endpoint, refresh token, specific grant type or scope layout is required. Authorities and other role holders that act for no organization simply carry no organization claim.

| Provider | Typical roles claim | Organization claim | Purpose check |
| --- | --- | --- | --- |
| Keycloak | `realm_access.roles` (realm roles) or `resource_access.<client>.roles` | `organization` via a user or group attribute mapper | `typ` = `Bearer` |
| Microsoft Entra ID | `roles` (app roles) | a custom claim, for example via a directory extension | leave empty |
| Auth0 | a namespaced custom claim set by an Action, for example `https://dpp.example/roles` | a namespaced custom claim | leave empty |
| Okta | a custom claim of the authorization server, for example `dpp_roles` | a custom claim | leave empty |

### Use your own policy and identity provider

Copy the example policy to a local directory. In your environment file set `DPP_REPO_SECURITY_CONFIG_DIR=./my-security` and `DPP_REPO_SECURITY_POLICY=file:/app/security-config/policy.json`. The directory is relative to Compose and mounted read-only. Grant each EN 18239 role its scope and the fields it may read and write, and set the public allowlists; see the [policy reference](../dpp-auth/README.md#configure-an-access-policy). Keep the policy's semantic profile ID and version compatible with the selected adapter, and give a custom policy its own ID and version. The policy is a static file validated at startup; an invalid policy prevents startup, and a restart applies edits.

Then set these values for your provider, and **remove the demo-only switches**:

| Set | To |
| --- | --- |
| `DPP_REPO_SECURITY_MODE` | `secured` |
| `DPP_REPO_SECURITY_ISSUER` | your HTTPS issuer URL |
| `DPP_REPO_SECURITY_JWK_SET_URI` | your HTTPS JWKS URL, reachable from the Repository container |
| `DPP_REPO_SECURITY_AUDIENCE` | the audience your provider puts in `aud` for this Repository |
| `DPP_REPO_SECURITY_CLAIMS_ROLES` | the claim location carrying the EN 18239 role names |
| `DPP_REPO_SECURITY_CLAIMS_ORGANIZATION` | the claim location carrying the organization identifiers |
| `DPP_REPO_SECURITY_JWS_ALGORITHMS` | your signature algorithms, if not `RS256` |
| `DPP_REPO_SECURITY_TOKEN_PURPOSE_CLAIM`, `..._VALUE` | your provider's access-token marker, or an empty value for both to switch the check off |

| Remove or disable | Reason |
| --- | --- |
| `COMPOSE_PROFILES=local-idp` | Stops starting the bundled Keycloak |
| `SPRING_PROFILES_ACTIVE` | Clears the `secure-demo` profile and its synthetic seeding |
| `DPP_REPO_SECURITY_LOCAL_DEMO` | Set `false`; it is the only switch that permits non-HTTPS trust endpoints |
| `DPP_REPO_SECURITY_SWAGGER_ENABLED` | Set `false` to close the documentation routes |
| The bundled synthetic policy | Use a non-synthetic policy ID of your own |

If the local Keycloak stack is already running, use `down` with the old configuration before switching.

### Test with a second identity provider

[mock-oauth2-server](https://github.com/navikt/mock-oauth2-server) acts as a non-Keycloak provider for local tests, which is the quickest way to confirm the claim settings for your own provider before you point at it. [`mock-idp/mock-oauth2-server.json`](mock-idp/mock-oauth2-server.json) issues client-credentials tokens for the demo clients in Auth0 style: ES256 signatures, roles in `https://dpp.example/roles`, the organization in `https://dpp.example/organization`, and no purpose claim. Any client secret is accepted. Run these commands from the Java checkout root after `./mvnw clean install`, and stop any stack that uses ports 8080 or 8180 first:

```bash
docker run -d --name mock-idp -p 127.0.0.1:8180:8080 \
  -e JSON_CONFIG_PATH=/config/mock-oauth2-server.json \
  -v "$PWD/deploy/mock-idp/mock-oauth2-server.json:/config/mock-oauth2-server.json:ro" \
  ghcr.io/navikt/mock-oauth2-server:2.1.10

java -jar dpp-repository/target/dpp-repository-*-exec.jar --spring.profiles.active=secure-demo \
  --dpp.repo.backend=memory --dpp.repo.security.local-demo=true \
  --dpp.repo.security.issuer=http://localhost:8180/dpp \
  --dpp.repo.security.jwk-set-uri=http://localhost:8180/dpp/jwks \
  --dpp.repo.security.audience=dpp-repository --dpp.repo.security.jws-algorithms=ES256 \
  --dpp.repo.security.claims.roles=https://dpp.example/roles \
  --dpp.repo.security.claims.organization=https://dpp.example/organization
```

In a second shell, run the live security journey and the Postman security collection against it:

```bash
DPP_SECURITY_TOKEN_URL=http://localhost:8180/dpp/token \
  ./mvnw -pl integration-tests test -Dtest=SecurityDemoJourneyIT -Dsurefire.failIfNoSpecifiedTests=false
newman run postman/dpp-security-secured-mode.fixed.postman_collection.json \
  -e postman/cir4fun-secure.postman_environment.json --env-var tokenUrl=http://localhost:8180/dpp/token
```

Stop the Repository with Ctrl+C and the provider with `docker rm -f mock-idp`. The same commands work for a real provider: replace the issuer, JWKS URL, algorithm and claim locations, and supply that provider's token URL and client secrets.

### Production configuration checklist

- Use `secured` with a trusted issuer. Verify the signature keys and algorithms, issuer, audience and an unexpired required `exp` claim, and enable the purpose check if your provider marks access tokens. Configure the issuer to issue short-lived access tokens.
- Let only your identity provider assign EN 18239 roles and organizations, and approve the disclosure and access policy. Remove the demo accounts, credentials and policy. Keep `secure-demo` and `demo-open` inactive. Secured-mode synthetic Postman seeding runs only when both `secure-demo` is active and `DPP_REPO_SECURITY_LOCAL_DEMO=true`; ordinary secured-mode deployments with the flag unset or false do not seed demo passports.
- Manage secrets outside the checkout. Restrict PostgreSQL access and service networks, use HTTPS and disable Swagger or restrict it at the network boundary.

This security implementation covers the operations described here. Comprehensive production security and formal DPP standards certification require separate assessment.

## Customize configuration

Copy a preset to a local file, for example `cp configs/core-open.env .env`, or start with [the environment example](.env.example), which lists every variable with empty values, including the `SPRING_DATASOURCE_*` trio the standalone-JAR route needs. Preserve any existing `.env`. To customize an existing stack, carry over its project name. To start a separate deployment, use a new `COMPOSE_PROJECT_NAME` and free host ports. Use `--env-file .env` throughout for the customized stack. For local images, keep `--env-file configs/local-images.env` after it. Shell environment values take precedence.

The tables show preset defaults. See [Apply changes and restart safely](#apply-changes-and-restart-safely) for commands.

### Settings for your own deployment

| Setting | Preset value or default | Effect | Apply the change |
| --- | --- | --- | --- |
| `COMPOSE_PROJECT_NAME` | One name per preset | Selects the project and volumes | Use a new project for separate storage. |
| `DPP_REPO_PROFILE` | `dpp4fun` or `core`, as selected | Enables the profile adapter and compatible policy. Use separate storage when changing profiles. | Choose a separate project and matching policy, or explicitly migrate the existing storage. |
| `DPP_REPO_BACKEND`, `DPP_REGISTRY_BACKEND` | `postgres` | Use `memory` for process-local data that resets on restart. Compose still starts the database dependencies. | Recreate the affected application. A switch to memory leaves the PostgreSQL volume in place. |
| `DPP_REPO_EVENTS_ENABLED` | `true` | Set `false` to stop recording repository lifecycle events. Revisions still work. In demo-open the internal events endpoint then returns 501. | Recreate the Repository. Keep existing compatible revisions and audit entries. |
| `DPP_IMAGE_REGISTRY`, `DPP_IMAGE_TAG` | `ghcr.io/cir4fun-eu`, current release tag | Selects the shared prefix and tag. Optional `DPP_REPO_IMAGE_NAME` and `DPP_REGISTRY_IMAGE_NAME` default to `dpp-repo-api` and `dpp-registry-api`. | Pull the remote images, or use the local override and rebuild. Recreate explicitly when reusing a local tag. |
| `DPP_REPO_PORT`, `DPP_REGISTRY_PORT` | `8080`, `8081` | API host ports | Recreate affected services and update client URLs. |
| `DPP_REPO_POSTGRES_PORT`, `DPP_REGISTRY_POSTGRES_PORT` | `5433`, `5434` | Host-side JDBC ports. Compose applications connect to separate database services on container port 5432. | Recreate the affected database container on the new host port. Keep the named volume. |
| `DPP_REPO_POSTGRES_DB`, `DPP_REPO_POSTGRES_USER`, `DPP_REPO_POSTGRES_PASSWORD` | Local defaults `dpp_repo` | Repository database and connection settings. Initialization applies to new volumes. | Initialization applies to new volumes. For existing volumes, coordinate database administration with changed connection settings. |
| `DPP_REGISTRY_POSTGRES_DB`, `DPP_REGISTRY_POSTGRES_USER`, `DPP_REGISTRY_POSTGRES_PASSWORD` | Local defaults `dpp_registry` | The corresponding Registry settings. | Same rule as for the Repository database. |
| `DPP_REPO_SECURITY_MODE` | `demo-open` in open presets, `secured` in secure presets | `secured` enforces token verification and policy grants. `demo-open` disables authentication and needs the matching Spring profile. | Recreate with matching policy and trust settings. |
| `DPP_REPO_SECURITY_CONFIG_DIR`, `DPP_REPO_SECURITY_POLICY` | `./security`; bundled DPP4Fun or mounted Core JSON | Mount directory and profile-matched policy resource. | Recreate for setting changes or restart for edits visible at the same mounted paths. |
| `DPP_REPO_SECURITY_ISSUER`, `DPP_REPO_SECURITY_JWK_SET_URI`, `DPP_REPO_SECURITY_AUDIENCE` | `http://localhost:8180/realms/cir4fun`, `http://keycloak:8080/realms/cir4fun/protocol/openid-connect/certs`, `dpp-repository` | Secured-mode JWT trust configuration. The JWKS address must be reachable by the Repository container. | Recreate the Repository and coordinate the values with the provider. |
| `DPP_REPO_SECURITY_CLAIMS_ROLES`, `DPP_REPO_SECURITY_CLAIMS_ORGANIZATION` | `realm_access.roles`, `organization` in the Keycloak presets; `roles`, `organization` without them | Token claims carrying the EN 18239 roles and the organizations. A claim name, or a dot-separated path into nested claims. | Recreate the Repository and coordinate the claims with the provider. |
| `DPP_REPO_SECURITY_TOKEN_PURPOSE_CLAIM`, `DPP_REPO_SECURITY_TOKEN_PURPOSE_VALUE` | `typ`, `Bearer` when unset | Optional claim and value that identify an access token. Set both to an empty value for providers without such a claim; leaving them out of the file keeps the Keycloak defaults. | Recreate the Repository. |
| `DPP_REPO_SECURITY_JWS_ALGORITHMS` | `RS256` | Comma-separated JWS algorithms accepted from the JWKS keys, for example `RS256,ES256`. | Recreate the Repository. |

### Demo-only switches

Leave these out of a deployment that uses your own identity provider. Each one exists to make the bundled local demo work and relaxes a production default.

| Setting | Preset value | What it relaxes |
| --- | --- | --- |
| `COMPOSE_PROFILES` | `local-idp` in secure presets | Starts the bundled Keycloak alongside the services. |
| `SPRING_PROFILES_ACTIVE` | `demo-open` or `secure-demo` | Unlocks `demo-open` mode, the local-demo trust exception and synthetic Postman seeding. |
| `DPP_REPO_SECURITY_LOCAL_DEMO` | `true` in secure presets | Permits non-HTTPS issuer and JWKS endpoints, and only for loopback and the local Keycloak host. |
| `DPP_REPO_SECURITY_SWAGGER_ENABLED` | `true` in secure presets | Opens the Swagger and OpenAPI routes in secured mode. |
| `DPP_REPO_SECURITY_SWAGGER_OAUTH_ENABLED` | `true` in secure presets | Enables local Keycloak sign-in in Swagger. When disabled, enabled Swagger accepts a pasted bearer token. |
| `DPP_IDP_PORT` | `8180` | Host port of the bundled Keycloak. |

Standalone defaults are `dpp4fun`, memory for both services, events enabled and repository security `secured`. Secured standalone instances need explicit trust settings. Set `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD` for a standalone PostgreSQL backend. For the bundled databases from the host, use `jdbc:postgresql://localhost:5433/dpp_repo` or `jdbc:postgresql://localhost:5434/dpp_registry` with the respective database credentials.

## Use the images in your own project

Copy this `deploy` folder into your project, for example as `dpp/`. It holds `compose.yaml`, the presets in `configs/`, the Keycloak realm in `keycloak/` and the Core policy in `security/`. The DPP4Fun demo policy is bundled in the Repository image. Copy one preset to `.env` in that folder, edit the [settings](#customize-configuration), and run Compose there.

```bash
docker compose up -d --wait --pull always
```

Append `dpp-repo-api` or `dpp-registry-api` to start just that service and its dependencies. For a deployment with your own provider, start from a secure preset and follow [Use your own policy and identity provider](#use-your-own-policy-and-identity-provider). For local candidates, use [Build from source](#build-from-source) and keep the local override last on each Compose command.

---

# Part 3 — Operate the stack

## Apply changes and restart safely

These commands use a customized local candidate. For an unchanged preset, replace `.env` with its `configs/<preset>.env` and keep the local image override last. For a published preset, omit the local override. Use the same environment files throughout.

| To do this | Run from `deploy/` |
| --- | --- |
| Restart the Repository with its current settings | `docker compose --env-file .env --env-file configs/local-images.env restart dpp-repo-api` |
| Apply edited environment variables or start the customized stack | `docker compose --env-file .env --env-file configs/local-images.env up -d --wait` |
| Reload policy or identity file edits visible at the same mounted paths | `docker compose --env-file .env --env-file configs/local-images.env restart dpp-repo-api` |
| Pull a published image | Repeat the [published image pull and startup commands](#versioned-release-images). For a preset customized to use remote images, run `docker compose --env-file .env pull dpp-repo-api dpp-registry-api` followed by the same options with `up -d --wait`. |
| Replace containers after rebuilding a reused tag | `docker compose --env-file .env --env-file configs/local-images.env up -d --wait --force-recreate dpp-repo-api dpp-registry-api` |
| Pause and resume | `docker compose --env-file .env --env-file configs/local-images.env stop`, then `docker compose --env-file .env --env-file configs/local-images.env start`. `start` takes no `--wait`, so re-check the [health routes](#check-the-services). |
| Remove and recreate containers with the same databases | `docker compose --env-file .env --env-file configs/local-images.env down`, then `docker compose --env-file .env --env-file configs/local-images.env up -d --wait` |

Use the same preset and project options used at startup. `down` removes only that Compose project's containers and network; it retains the named database volumes. Do not use `down -v` unless you intend to delete that project's persisted database data. Rebuilding an image tag does not change a running container; use `up -d --wait --force-recreate` for the affected services.

A restart keeps the original container environment. The Repository loads policy and identity files at startup. Use a restart for edits visible at the same mounted paths, and recreate the Repository to apply changed environment settings or mounts. PostgreSQL volumes survive both stop/start and ordinary down/up. If the security change adds or removes Keycloak, bring the stack down with the old environment file before editing it.

Core and DPP4Fun persistence record the profile in the Repository database. Starting the other profile against that volume fails. Use its separate preset or a new Compose project with the desired profile and matching policy. Reusing the existing data with a different profile requires an explicit migration.

**Disposable data only.** `docker compose --env-file .env --env-file configs/local-images.env down -v` deletes both project database volumes and their persisted data. Use it only when you intend to erase those records. Then run `docker compose --env-file .env --env-file configs/local-images.env up -d --wait` to initialize empty storage.

## Inspect PostgreSQL revisions and events

Connect to the local demo database using the same Compose options as at startup. This example uses a customized local candidate. Substitute your database role and name if you changed the defaults.

```bash
docker compose --env-file .env --env-file configs/local-images.env exec dpp-repo-db psql -U dpp_repo -d dpp_repo
```

Run these read-only queries with the synthetic ID returned by Create. PostgreSQL stores the complete canonical JSON. The Repository application decides what API callers can read and change. Restrict direct database access independently.

```sql
\set passport_id 'PASTE-SYNTHETIC-DPP-ID'
SELECT v.version_no, v.status, v.content_hash, v.content
FROM dpp_versions v JOIN dpp_passports p ON p.id = v.passport_id
WHERE p.dpp_id = :'passport_id' ORDER BY v.version_no;

SELECT count(*) AS revisions
FROM dpp_versions v JOIN dpp_passports p ON p.id = v.passport_id
WHERE p.dpp_id = :'passport_id';

SELECT version_no, event_type, occurred_at
FROM dpp_lifecycle_events
WHERE dpp_id = :'passport_id' ORDER BY occurred_at, id;
```

Compare the counts and hashes before and after a DPP4Fun brand correction. A changed value adds one revision. A denied write leaves revisions and events unchanged. With events enabled, Create and the correction record lifecycle events. Set `DPP_REPO_EVENTS_ENABLED=false` and recreate the Repository to verify that another authorized write adds a revision without adding an event. Existing events stay in place. A fresh Core database initialized with events off may lack the event table. Lifecycle events record repository changes and cover only part of a security audit.

## Troubleshoot

Use the same Compose options as at startup. For a customized local candidate, start with `docker compose --env-file .env --env-file configs/local-images.env ps` and `docker compose --env-file .env --env-file configs/local-images.env logs --tail 100 dpp-repo-api dpp-registry-api`.

| Symptom | Check and recovery |
| --- | --- |
| Repository says the database was initialized for another profile | Compare the configured profile with the profile in the log. Restore the original profile or use a separate project with a matching policy. Keep the existing volumes. |
| Repository reports an invalid policy or profile mismatch | Check the loader error. Compare `DPP_REPO_PROFILE` with the policy's `semanticProfileId` and verify the configured file resource. Restore a valid matching policy and recreate the Repository. |
| Startup fails with a message about issuer, JWKS or audience | All three are required in `secured` mode, and both must be absolute HTTP(S) URLs. Outside the local demo they must use HTTPS. Set the purpose claim and value together, or neither. |
| Token request fails | Check the realm discovery link and `docker compose --env-file .env --env-file configs/local-images.env logs --tail 50 keycloak`. Verify the realm, client credentials and configured Keycloak port. |
| The protected API returns 401 | Retry with a current bearer access token. Compare issuer, audience, purpose and expiry with the configured trust settings. The default issuer uses the host-visible `http://localhost:8180/realms/cir4fun`. The Repository must fetch keys at the container-reachable `http://keycloak:8080/realms/cir4fun/protocol/openid-connect/certs`. |
| A protected operation returns 403 or the resource appears missing (404) | Check the token's role and organization claims, the claim settings, the policy grant and the route. Role values must be the literal EN 18239 names, and organization values must equal the passport's `economicOperatorId`. Secured mode conceals foreign resources and unavailable routes. Test a known same-organization record to check the mapping. |
| Repository Swagger or OpenAPI returns 404 in secured mode | Check `DPP_REPO_SECURITY_SWAGGER_ENABLED`. Set it to `true` and recreate the Repository for local documentation access. |
| Keycloak rejects the Swagger redirect or does not recognize the demo users | Use `localhost` and the configured Repository port. Recreate Keycloak with the matching realm, then recreate the Repository. An existing Keycloak database can keep its original realm, so import the updated client and users there or use a fresh disposable demo project. |
| The Swagger token exchange returns `invalid_code` or Bad Request | Close the OAuth popup and start a fresh **Authorize** from the configured `localhost` Swagger URL. Check that the realm's redirect URI and web origin match that port and that the client requires S256 PKCE. |
| Demo-open events endpoint returns 501 | Check `DPP_REPO_EVENTS_ENABLED`. To resume recording, set it to `true` and recreate. Revisions made while events were off remain available. |
| A changed setting or image seems to be ignored | Check the selected file and `docker compose --env-file .env --env-file configs/local-images.env images`. Use `up -d --wait` for settings. Pull the remote tag or rebuild the candidate, then explicitly recreate when reusing a tag. |
| Bind or port-allocation error | Check published ports with `docker ps`. In PowerShell, `Get-NetTCPConnection -LocalPort 8080 -State Listen` also finds host listeners. Substitute the port in the error. Stop the conflicting stack with its own options or select free ports and update clients. |
| Data disappears on restart | Check the selected backend. Memory data is process-local. Switch back to the same compatible PostgreSQL storage if it contains the records, or choose PostgreSQL before writing new persistent data. |

## Scope and limits

The stacks demonstrate the first security iteration. Local Keycloak, synthetic identities and sample policies are illustrative. Secured mode enforces the documented Repository operations. Production use requires consumer-owned identity governance, approved disclosure rules, secured infrastructure and deployment hardening. Local tests establish the documented behavior. Comprehensive security assurance, live EU Registry interoperability and formal standards conformity remain outside the demo scope. The open mock Registry stores supplied registration metadata independently. See the [client endpoint coverage](../dpp-sdk-clients/README.md#endpoint-coverage) and the [repository guide](../dpp-repository/README.md#api).
