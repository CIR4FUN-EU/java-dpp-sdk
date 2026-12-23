# Todo

## Group 3 — one shared module for the two client/payload libraries

`dpp-repo-*` and `dpp-registry-*` duplicate their common types. Move them into one new module
(working name `dpp-sdk-clients/dpp-api-common`) that both payload libraries and both clients
depend on. This is a breaking change for client consumers: imports move, so it needs its own
CHANGELOG section and migration guide.

- [x] Byte-identical in both libraries: `DppApiMessage`, `DppStatusCode`, `MessageType`,
      `DppClientException`, `DppHttpClientException`, `DppMappingClientException`,
      `DppNetworkClientException`.
- [x] Nearly identical: `DppApiResponse` and `DppApiClientException` (the registry copies keep
      `@Deprecated` compatibility shims), `HttpSupport` (only the repo client supports a bearer
      token).
- [x] Decide: the module name, and whether to drop the `@Deprecated` shims (`getMessages()`,
      `setMessages()`, `messages()`). Imports break anyway, so dropping them is the natural choice.
      → `dpp-api-payloads` + `dpp-api-client-common`, packages `dpp.api.*`; shims dropped.
- [x] Decide: one module, or contract types (envelope, status codes, message type) separate from
      client plumbing (exceptions, `HttpSupport`), so services that only produce the envelope do
      not see client classes.
- [x] Delete `ApiContractAlignmentTest.repoAndRegistryStatusEnumsStayAligned` and
      `repoAndRegistryMessageTypesStayAligned`. They only keep the duplicated copies in sync and
      become obsolete once there is one copy.

### Carried over from Group 2: typed registry lookups

- [x] `DppRegistryClient.readDppByRegistryId`, `readDppByDppId` and `readDppList` return
      `DppApiResponse<JsonNode>`. Return `dpp.registry.payloads.RegistryRecord` instead. This
      changes the published client's signatures, so it ships with Group 3 and consumers migrate
      once rather than twice.
- [x] Then delete `integration-tests/.../demo/producer/MockRegistryLookupClient.java`. It is a
      hand-written client that exists only because the SDK client returns raw JSON.

## Other

- [x] Update the draw.io diagrams: `docs/dpp-sdk-architecture.drawio` with its exported
      `docs/dpp-sdk-architecture.drawio.png`, and `docs/dpp-sdk-components.drawio.png` (no
      `.drawio` source in the repo for this one).
      → The components diagram is page 2 of `dpp-sdk-architecture.drawio`; it stays accurate
      ("+ payloads"), so only the architecture page changed.
- [x] Remove `demo` from the `dpp-repository` directory structure:
      `src/main/java/demo/repo` and `src/test/java/demo/repo`, i.e. the Java package `demo.repo`. → now `dpp.repository`.

## Later

- [ ] `DppLifecycleEventRecord` lives in `dpp-core` since Group 1. Watch whether more
      lifecycle types arrive. If they do, `dppsdk.core.lifecycle` is their home, not a service.
- [ ] Optional: turn the duplicate-type scan into a CI check that fails when a byte-identical
      type appears in two modules, with the demo service plumbing (`CorrelationIdHolder`,
      `HealthPayload`) on an allowlist.
- [x] `build` is not yet a required status check on the `protect-main` ruleset.
      → `verify` (GitHub Actions) is now required; branches must be up to date with `main`.
- [ ] At v1.0.0: untrack `CLAUDE.md`, `Todo.md` and `docs/LINT_BACKLOG.md` and add them to
      `.gitignore`. First drop the links to them from `CONTRIBUTING.md`, the POM comments and
      `guardrail-probes.json`, then re-run the probes.
