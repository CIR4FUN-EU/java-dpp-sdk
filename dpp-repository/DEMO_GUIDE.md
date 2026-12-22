# Repository API and Demonstration Guide

This guide walks through the bundled local demonstrations: signing in to Swagger as the synthetic demo identities, and running the Postman collections. For the API itself and its security model, see the [Repository README](README.md). For deployment commands, presets, environment settings, PostgreSQL operations and troubleshooting, see the [deployment guide](../deploy/README.md).

## Before you start

A Repository must already be running in the mode and model profile you want to demonstrate, started from the [deployment guide](../deploy/README.md). The examples below use the checkout's default local ports.

- The Swagger walkthrough needs **secured mode**, which also starts the bundled local Keycloak. Swagger is enabled by the secure presets; the application default keeps it disabled.
- The Lifecycle, Fine-granular and Mock Registry collections need **demo-open mode**. Mock Registry additionally needs the Registry service running.
- Postman Desktop (or Newman) is needed for the collections. The [Java client examples](../dpp-sdk-clients/README.md) cover the same flow in code.

Everything here is synthetic. The demo usernames, passwords and client secrets work only with the bundled local Keycloak realm. Never use them against an external identity provider or a real deployment.

## Walk through the access levels

In secured mode the Repository is an OAuth 2.0 resource server: it validates bearer JWTs against the configured JWKS endpoint, issuer, token time, audience and, if configured, access-token purpose. The bundled local example uses Keycloak, whose [realm fixture](../deploy/keycloak/realm-export.json) issues the EN 18239 actor role in `realm_access.roles` and the organization in an `organization` claim. OAuth scopes do not grant Repository permissions.

The [policy](../dpp-auth/README.md#configure-an-access-policy) grants each role a scope and the fields it may read and write, and the [operation rules](README.md#security-modes) follow from those grants: reads are filtered to the granted fields, and a passport the caller may not read returns 404. The secured-mode OpenAPI document shows each business operation with its security scheme, operation grant, and the applicable 401/403/404 responses; events-disabled configurations document the 501 response.

Two demo policies ship with the SDK. The [DPP4Fun policy](src/main/resources/security/demo-access-policy.json) exposes `nameplate.brand` publicly and lets `AUTHORIZED_REPRESENTATIVE` correct exactly that leaf, while the seed's `nameplate.internalArticleNumber` stays business-only. The [Core policy](../deploy/security/core-local-access-policy.json) exposes only `digitalProductPassportId` and lets `AUTHORIZED_REPRESENTATIVE` update the synthetic `label` leaf.

| Identity | What it demonstrates |
| --- | --- |
| Public | Health and allowlisted disclosure from `GET /v1/dpps/{dppId}` without a token |
| `DISTRIBUTOR` | Complete reads, lookups, history, ID listing and events within its organization; no writes |
| `AUTHORIZED_REPRESENTATIVE` | Distributor operations plus the DPP4Fun brand or Core synthetic `label` correction |
| `MANUFACTURER` | Everything for its organization: create, any field update, `dppStatus`, soft delete |
| `RECYCLER` (client `dpp-recycler`) | DPP4Fun brand, bill of materials, recyclability and waste management of every passport; cannot list |
| `MARKET_SURVEILLANCE_AUTHORITY` (client `dpp-market-surveillance`) | All fields of every passport, read-only |
| Foreign organization distributor | A passport of another organization appears missing (404) |

### Demo accounts

These disposable username/password pairs work only with the bundled local Keycloak realm.

| Demo access | Username | Password | EN 18239 role in the token |
| --- | --- | --- | --- |
| Public only | No sign-in | — | Allowlisted public disclosure from the canonical GET route |
| Reader | `swagger-reader` | `swagger-reader-demo` | `DISTRIBUTOR`: reads of its organization's passports |
| Field editor | `swagger-field-editor` | `swagger-field-editor-demo` | `AUTHORIZED_REPRESENTATIVE`: reads plus the DPP4Fun brand or Core synthetic `label` correction |
| Editor | `swagger-editor` | `swagger-editor-demo` | `MANUFACTURER`: create, update and soft delete its organization's passports |
| Foreign organization reader | `swagger-foreign-reader` | `swagger-foreign-reader-demo` | `DISTRIBUTOR` for a different organization; its view of local passports is 404 |

### Sign in to Swagger

1. Open [Repository Swagger](http://localhost:8080/swagger-ui/index.html) using the host name `localhost` and your configured port.
2. Click **Authorize**, then **Authorize** again in the dialog. Leave the client-secret field blank: Swagger uses the authorization-code flow with S256 PKCE.
3. Keycloak opens in a browser window. Enter one of the pairs above and sign in. Authorization returns to Swagger, and the protected requests are now callable.

To change identity, use the demo-only **Sign out** control beside **Authorize**. It starts Keycloak logout and returns to Swagger; Keycloak may ask for confirmation, because Swagger does not send an ID-token hint. Returning reloads the Swagger tab and clears its in-memory token.

Notes on the demo sign-in:

- Access tokens live five minutes and are **not** revoked by signing out. Already-issued tokens and other open Swagger tabs can stay usable until they expire.
- A 401 on a protected operation means this tab has no active token — authorization did not complete, or the five-minute token expired. Click **Authorize** again.
- The redirect needs the exact URI `http://localhost:8080/swagger-ui/index.html` registered in the `dpp-swagger-demo` client. The supplied realm configuration adds it, which is why the host name must be `localhost`.

### The walkthrough

Each step builds on the previous one. The passports these steps create are disposable, so run DELETE last.

1. **Public.** Without signing in, execute `GET /v1/dpps/{dppId}`. Expect 200 with only the approved public fields, even when `representation=full` is selected.
2. **Reader.** Sign in as Reader and execute the same GET with `representation=full` for the complete authorized read. Try **Create**, whole-DPP **PATCH** and **DELETE** to see 403.
3. **Field editor: the one permitted leaf.** Sign in as Field editor and run the [prefilled targeted PATCH](src/main/java/dpp/repository/api/openapi/RunnableSwaggerExamples.java) against the [seeded passport](src/main/java/dpp/repository/bootstrap/PostmanSeedData.java), keeping `representation=compressed` and submitting the string example. In DPP4Fun, keep the brand selector. In Core, use the prefilled seed ID with selector `$.elements[0]` and a JSON string such as `"Updated label"`. The seeded example needs no create permission.
4. **Field editor: the refused leaf.** Repeat the targeted PATCH with selector `$.elements[1].elements[1]`, which selects `internalArticleNumber` in the DPP4Fun example. Expect 403.
5. **Editor.** Sign in as Editor and execute **Create** with the prefilled expanded body and `representation=full`. Use the returned ID for a whole-DPP PATCH with `{"dppStatus":"retired"}`, then DELETE. A patch that changes `economicOperatorId` must return 400 and leave the stored revision unchanged. Copy the returned ID again after any identity change or reload.
6. **Foreign organization.** Sign in as `swagger-foreign-reader` and repeat the protected GET for a known local passport. Expect 404: passports the caller may not read are concealed rather than refused. Sign out, then retry the GET from the same tab to get the public disclosure back.

### Manual Core example

For a manual Core request, use an Editor token and send this expanded JSON to `POST /v1/dpps?representation=full`. Choose fresh passport and product IDs on repeat runs.

```json
{
  "digitalProductPassportId": "urn:example:dpp:core-secure-chair",
  "uniqueProductIdentifier": "urn:example:product:core-secure-chair",
  "granularity": "item",
  "dppSchemaVersion": "EN18223:2026",
  "dppStatus": "active",
  "lastUpdated": "2026-11-27T12:00:00Z",
  "economicOperatorId": "urn:example:operator:cir4fun",
  "contentSpecificationIds": ["urn:cir4fun:synthetic:core:1"],
  "elements": [
    {"elementId": "label", "objectType": "SingleValuedDataElement", "dictionaryReference": "urn:cir4fun:synthetic:core:field:label", "valueDataType": "xsd:string", "value": "Chair"}
  ]
}
```

Use the returned ID in the public GET route without a token, and in the full GET route with the Editor token.

## Postman collections

| Collection | Mode | Environment to select |
| --- | --- | --- |
| [Lifecycle](../postman/dpp-lifecycle-api.fixed.postman_collection.json) | demo-open | `cir4fun-demo-open` or `core-demo-open` |
| [Fine-granular](../postman/dpp-fine-granular-api.import-safe.postman_collection.json) | demo-open | `cir4fun-demo-open` or `core-demo-open` |
| [Mock Registry](../postman/dpp-registry-api.verified-export-shape.postman_collection.json) | demo-open, with the Registry service also running | `cir4fun-demo-open` or `core-demo-open` |
| [Security](../postman/dpp-security-secured-mode.fixed.postman_collection.json) | secured | `cir4fun-secure` or `core-secure` |

Pick the environment matching the `DPP_REPO_PROFILE` of the running Repository. The three demo-open collections pass against both model profiles; the DPP4Fun fixtures contain EN-style passport data and are supported by the Core runtime adapter.

To import, choose **Use resources or import** → **Import** → **files** in Postman Desktop, and select the collection together with its environment from `postman/`.

Run each collection in order: setup requests populate the IDs that later requests use. To send a dependent request on its own, run its setup requests first or supply their IDs.

- The **Security** collection covers the anonymous public projection on the canonical GET route, authorized full and compressed reads, invalid-bearer and Basic-header rejection, foreign-organization refusal, element access, create, exact-leaf updates, full update, product/batch/history lookups, ID listing, events, delete and the side-effect checks. It obtains short-lived client-credentials tokens from the bundled local Keycloak for each protected request, using the synthetic reader, editor, field-editor and foreign-reader identities, and keeps them in runner variables rather than exported environments. A few items are profile-specific and skip on the profile they do not apply to.
- The **Lifecycle** and **Fine-granular** collections delete the Repository DPP they generate during cleanup.
- The **Mock Registry** mock stores registration metadata separately and has no delete-record endpoint. Use a fresh local Registry database when you need a clean registry state.

### Run with Newman

```powershell
newman run postman/dpp-security-secured-mode.fixed.postman_collection.json -e postman/cir4fun-secure.postman_environment.json
newman run postman/dpp-lifecycle-api.fixed.postman_collection.json -e postman/cir4fun-demo-open.postman_environment.json
newman run postman/dpp-fine-granular-api.import-safe.postman_collection.json -e postman/cir4fun-demo-open.postman_environment.json
newman run postman/dpp-registry-api.verified-export-shape.postman_collection.json -e postman/cir4fun-demo-open.postman_environment.json
```

Substitute the matching Core environment to run against the Core profile. These commands assume the corresponding services are already running and healthy.
