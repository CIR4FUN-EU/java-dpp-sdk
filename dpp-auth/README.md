# DPP Auth

Use `dpp-auth` when your application needs to decide which fields of a Digital Product Passport (DPP) an actor may read or write, or to build a public view from selected passport fields. Actors are the life-cycle roles of EN 18239 (manufacturer, importer, recycler, market surveillance authority and others).

The library depends only on `dpp-core` and Jackson. Authentication, reading roles and organizations from token claims, route enforcement and persistence belong to your application, so the library needs no Spring Security, Keycloak or PostgreSQL and works with any OAuth 2.0 provider. You hand it a canonical `DigitalProductPassport`, the roles and organizations from a verified access token, and a `SemanticResolver` for your data profile; it hands back which field paths that caller may read and write.

## What it does per request

```mermaid
flowchart TB
    start(["Request, with or without a verified access token"]) --> which{"Caller"}
    which -->|"Anonymous"| proj["PublicDisclosureProjector.project(passport, policy, profile)"]
    proj --> out1["Public view: allowlisted fields only"]
    which -->|"Authenticated"| eval["AuthorizationEvaluator.evaluate(actor, resource, policy)"]
    eval --> grant["AccessGrant<br/>readable and writable field paths"]
    grant -->|"Read"| retain["FieldAccess.retain(json, grant.read())"]
    retain --> out2["Response limited to granted fields"]
    grant -->|"Write"| check["FieldAccess.requireChangesWithin(before, after, grant.write())"]
    check --> out3["Persist the revision, or AccessDeniedException"]
```

| You call | When |
| --- | --- |
| `AuthorizationPolicyLoader.load` | Once at startup, to validate the policy and keep the immutable result. |
| `AuthorizationEvaluator.evaluate` | Per authenticated request, to turn a token's roles into an `AccessGrant`. |
| `FieldAccess.retain` | Before answering a read, to strip fields outside the grant. |
| `FieldAccess.requireChangesWithin` | Before persisting a write, to reject changes outside the grant. |
| `PublicDisclosureProjector.project` | For anonymous callers, who get the public allowlist and no grant. |

## Maven dependency

```xml
<dependency>
    <groupId>dpp.datamodel</groupId>
    <artifactId>dpp-auth</artifactId>
    <version>${dpp.version}</version>
</dependency>
```

Set `dpp.version` as shown in the [root README](../README.md#consumer-maven-artifacts). Add `dpp.datamodel:dpp4fun` at the same version when using the furniture model and its ready-made resolver. Core consumers implement the resolver interface that already comes with `dpp-core`.

## Quickstart

### 1. Describe your data profile

`SemanticProfileContext` tells the library which passports it understands and how to look up a field's semantics. The resolver is the one piece a Core consumer writes:

```java
public interface SemanticResolver {
    Optional<SemanticDefinition> resolve(List<String> contentSpecificationIds, SemanticPath path);
}
```

Return a `SemanticDefinition` for every path your profile defines, and `Optional.empty()` for everything else. Your resolver is the authority on which fields exist: the library never infers a field from an arbitrary path, so a policy path your resolver does not recognize fails at load time. Furniture applications use `Dpp4FunSemanticResolver` instead of writing one.

```java
var profile = new SemanticProfileContext(
        "dpp4fun",                              // profile ID, must match the policy
        "1.0.0",                                // profile version, must match the policy
        List.of("urn:example:content-spec:1"),  // content specification IDs this profile covers
        new Dpp4FunSemanticResolver());
```

### 2. Load the policy at startup

```java
AuthorizationPolicy policy = AuthorizationPolicyLoader.load(policyJson, profile);
AuthorizationEvaluator evaluator = new AuthorizationEvaluator();
```

`policyJson` is a `String` or an `InputStream`. Keep the immutable result for request-time evaluation; changes take effect on restart. Malformed JSON, unknown fields, roles or scopes, and paths your resolver does not recognize raise `IllegalArgumentException`, so an invalid policy stops startup rather than silently granting less. See [Configure an access policy](#configure-an-access-policy) for the schema.

### 3. Authorize each request

Build the actor from your verified access token and the resource from the stored passport. How a token carries roles and organizations differs per provider, so read them from configurable claims; see the [provider prerequisites and claim settings](../deploy/README.md#what-your-provider-must-support).

```java
var actor = new TrustedAuthorizationContext(
        issuer, subject,                        // from the verified token
        Set.of("urn:example:operator:acme"),    // organizations the actor acts for
        Set.of(ActorRole.MANUFACTURER));        // EN 18239 roles from the token

var resource = new AuthorizationResource(dppId, storedEconomicOperatorId);
AccessGrant grant = evaluator.evaluate(actor, resource, policy);

if (!grant.canRead()) return notFound();        // conceal passports the actor may not see
JsonNode visible = FieldAccess.retain(canonicalJson, grant.read());
```

An actor acts for several organizations as a DPP service provider, and for none as an authority. The organization values must equal the passport's `economicOperatorId` exactly, since that comparison decides `OWN_ORGANIZATION` scope.

For writes, check the candidate against the stored revision before persisting:

```java
FieldAccess.requireChangesWithin(before, after, grant.write());   // throws AccessDeniedException
```

[Authorization workflows](#authorization-workflows) covers create, delete, enumeration and lifecycle events.

## Configure an access policy

This [synthetic DPP4Fun policy](consumer-fixture/dpp4fun/src/main/resources/dpp4fun-policy.json) demonstrates the schema. Review and approve your own disclosure and field grants before using a policy with real data.

```json
{
  "schemaVersion": "1",
  "policyId": "synthetic-furniture-consumer",
  "policyVersion": "1.0.0",
  "semanticProfileId": "dpp4fun",
  "semanticProfileVersion": "1.0.0",
  "public": {
    "allowedHeaderPaths": ["digitalProductPassportId"],
    "allowedSemanticPaths": ["nameplate.brand"]
  },
  "roles": {
    "MANUFACTURER": {"scope": "OWN_ORGANIZATION", "read": ["*"], "write": ["nameplate.brand", "header.dppStatus"]},
    "RECYCLER": {"scope": "ANY", "read": ["nameplate.brand", "billOfMaterials.materialSet.*.name"]},
    "MARKET_SURVEILLANCE_AUTHORITY": {"scope": "ANY", "read": ["*"]}
  }
}
```

| Field | How to configure it |
| --- | --- |
| `schemaVersion` | Use the string `"1"`. |
| `policyId`, `policyVersion` | Choose a policy identifier and a version of the form `major.minor.patch`. These identify your policy revision. |
| `semanticProfileId`, `semanticProfileVersion` | Match the ID and version of the `SemanticProfileContext` you pass to the loader. The context also supplies supported content specification IDs and the resolver. |
| `public.allowedHeaderPaths` | Choose from `digitalProductPassportId`, `uniqueProductIdentifier`, `economicOperatorId`, `granularity`, `dppSchemaVersion`, `dppStatus` and `lastUpdated`. Use an empty array to expose none. |
| `public.allowedSemanticPaths` | Dotted element-ID paths such as `nameplate.brand` that resolve to single-valued fields. The anonymous public view contains only these. |
| `roles` | One entry per EN 18239 actor role (`ActorRole`): `MANUFACTURER`, `AUTHORIZED_REPRESENTATIVE`, `IMPORTER`, `DISTRIBUTOR`, `DEALER`, `FULFILMENT_SERVICE_PROVIDER`, `PROFESSIONAL_REPAIRER`, `INDEPENDENT_OPERATOR`, `RECYCLER`, `MARKET_SURVEILLANCE_AUTHORITY`, `CUSTOMS_AUTHORITY`, `MAIN_DPP_SERVICE_PROVIDER`, `BACKUP_DPP_SERVICE_PROVIDER`. A role without an entry has no access. Consumers use the public view and have no role. |
| `roles.<ROLE>.scope` | `OWN_ORGANIZATION`: only passports whose economic operator is one of the actor's organizations. `ANY`: every passport, for example for authorities, repairers and recyclers. |
| `roles.<ROLE>.read`, `roles.<ROLE>.write` | Field paths the role may read and change. Both are optional and default to none. |

A field path addresses either one field or a whole branch:

| Path | Covers |
| --- | --- |
| `"nameplate.brand"` | Exactly that field (leaf). |
| `"nameplate"` | The element and every field below it, including fields added later. |
| `"billOfMaterials.materialSet.*.name"` | `*` as a segment matches every element at that level, such as repeated items. |
| `"*"` | All elements. |
| `"header.dppStatus"` | One header field. Only in `write`, because readers always see the header. Allowed: `granularity`, `dppSchemaVersion`, `dppStatus`, `lastUpdated`; identifiers and the economic operator stay immutable. |

Every path must resolve in the semantic profile, or loading fails. Element paths only apply to passports whose content specifications the profile supports; for other passports only `"*"` and header grants apply (`AccessGrant.wholeDocumentOnly()`).

## Authorization workflows

`AuthorizationEvaluator.evaluate(actor, resource, policy)` returns an `AccessGrant` that combines the `read` and `write` paths of every actor role whose scope covers the passport. The `ownerRead` and `ownerWrite` sets contain only `OWN_ORGANIZATION` grants. Operations follow from these sets:

1. **Read.** Require `grant.canRead()`; otherwise answer as if the passport did not exist. Return `FieldAccess.retain(canonicalJson, grant.read())`, which keeps the header and only the granted fields.
2. **Update.** Build the candidate without modifying the stored revision and call `FieldAccess.requireChangesWithin(before, after, grant.write())` on the complete expanded JSON. It throws `AccessDeniedException` when anything outside the write grant differs. Persist with concurrency control against the revision you checked.
3. **Create.** `evaluator.mayCreate(actor, policy)` is a cheap preflight before decoding. Then require `FieldAccess.covers(newPassportJson, grant.ownerWrite())` for the decoded passport, so only an owning role allowed to write every element can create it.
4. **Delete and lifecycle events.** `grant.canDelete()` requires an owning role with write `"*"`; `grant.canReadEvents()` an owning role with read `"*"`.
5. **List and batch lookup.** `evaluator.lookupOrganizations(actor, policy)` returns the organizations whose passports the actor may enumerate; roles scoped to `ANY` cannot enumerate the whole repository.
6. **Public disclosure.** `new PublicDisclosureProjector(objectMapper).project(passport, policy, context)` returns the detached `disclosureVersion` and `data` object for anonymous callers.

## Runnable examples

Two standalone projects under `consumer-fixture/` depend on the published artifacts exactly as your application would, so they also prove that `dpp-auth` pulls in nothing beyond `dpp-core` and Jackson. Each builds a passport, loads the policy next to it, and exercises evaluation, public disclosure and a guarded edit. Run them from the Java SDK root with JDK 17 or later, and use `mvnw.cmd` on Windows.

| Example | SDK dependencies | Run |
| --- | --- | --- |
| [Furniture](consumer-fixture/dpp4fun/src/main/java/fixture/FurnitureAuthorizationExample.java) | `dpp-core`, `dpp-auth`, `dpp4fun` | `./mvnw -pl dpp-auth,dpp-datamodel/dpp4fun -am install`, then the command below |
| [Generic Core](consumer-fixture/base/src/main/java/fixture/CoreAuthorizationExample.java) | `dpp-core`, `dpp-auth` only | `./mvnw -pl dpp-auth -am install`, then the command below |

```bash
./mvnw -f dpp-auth/consumer-fixture/dpp4fun/pom.xml test org.codehaus.mojo:exec-maven-plugin:3.5.0:java '-Dexec.mainClass=fixture.FurnitureAuthorizationExample'
./mvnw -f dpp-auth/consumer-fixture/base/pom.xml test org.codehaus.mojo:exec-maven-plugin:3.5.0:java '-Dexec.mainClass=fixture.CoreAuthorizationExample'
```

Skip the `install` step if you already installed the SDK artifacts.

**Furniture.** Builds and validates a typed furniture passport and supplies two synthetic trusted actors against the [DPP4Fun policy](consumer-fixture/dpp4fun/src/main/resources/dpp4fun-policy.json). The same-organization manufacturer may read everything and write the brand and status; a manufacturer of another organization gets no access. The recycler (scope `ANY`) sees only the brand. The public view contains the passport ID and `nameplate.brand`. Updating the brand passes `FieldAccess.requireChangesWithin`; changing the manufacturer name at the same time is rejected.

**Generic Core.** Declares one content specification and a hand-written `SemanticResolver` for a single `label` field, then loads a [matching Core policy](consumer-fixture/base/src/main/resources/core-policy.json). It is the smaller of the two and the better starting point for a non-furniture profile: it shows the minimum a resolver has to answer. Expect a public view containing only `label` and confirmation that the canonical label-only edit passed verification. The same projection and mutation APIs operate on canonical passports for both profiles.

## Security boundaries

This library implements field-level authorization and disclosure controls. EN 18239 actor roles, organization scope and explicit field grants support least privilege and default deny. The EN 18239 informed these access-rights and confidentiality controls. Formal conformity is outside the library's scope. In the [reference repository](../deploy/README.md#configure-security), OAuth 2.0 bearer JWT verification and claim mapping happen before authorization. Your application owns authentication, identity governance, disclosure policy approval and enforcement on every relevant execution path.

## Build and tests

Run from the Java SDK root. The example commands above also run each project's independent consumer test.

```bash
./mvnw -pl dpp-auth -am verify
```
