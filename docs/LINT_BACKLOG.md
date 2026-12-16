# Lint backlog

`-Xlint:all` minus two categories is enforced with `failOnWarning` (see the
`maven-compiler-plugin` configuration in the root POM and in the `dpp-datamodel`,
`dpp-postgres`, `dpp-sdk-clients` and `dpp-auth` POMs). Everything that is enabled is at
zero warnings and the build fails on the first new one.

Two categories are suppressed, with 36 known findings in 21 files. They were left out so
the guardrails change stayed reviewable, not because they are acceptable. Clearing them is
mechanical and belongs in its own change.

To see the current list:

```bash
./mvnw -B -ntp -DskipTests -Dmaven.compiler.failOnWarning=false clean test-compile
```

(The `-Xlint` argument still hides the two categories; drop `,-deprecation,-serial` from
the POMs locally to see them.)

## `-deprecation` — 18 findings

`ObjectNode.fields()` and `JsonNode.fields()` (16 of the 18) are deprecated in Jackson
2.22 and are **removed in Jackson 3**, so this blocks that upgrade. Replace each with
`properties()`, which returns the same entries as a `Set` rather than an `Iterator`.

| File | Count |
|---|---|
| `dpp-core` `DppJsonCodec.java` | 4 |
| `dpp-sdk-clients` `DppApiClientException.java` | 4 |
| `dpp-sdk-clients` `DppPayloadConverter.java` | 2 |
| `dpp-repository` `DppRepoControllerTest.java` | 3 |
| `mock-eu-registry` `DppRegistryControllerTest.java` | 3 |
| `dpp-repository` `SecureRepositoryControllerTest.java`, `dpp-sdk-clients` `HttpDppRegistryClientTest.java` | 1 each |

The two test-only ones are `MockMvc` `content().json(String, boolean)`; the fix is
`json(String, JsonCompareMode)`.

## `-serial` — 18 findings

16 serializable classes without a `serialVersionUID`, and 2 non-transient fields of a
non-serializable type. All are exception types:

`AccessDeniedException` (dpp-auth), `DppJsonException` (dpp-core), `DppClientException`,
`DppHttpClientException`, `DppMappingClientException`, `DppNetworkClientException`,
`DppApiClientException` (dpp-sdk-clients), `RepoApiException`, `RegistryApiException`,
`PostgresDppNotFoundException`, `PostgresDppVersionConflictException` (services and
persistence), plus `FieldAccess`, `DppMergePatchService`, `Dpp4FunSemanticProfile` and
`AuthorizationPolicyLoader`.

Adding `private static final long serialVersionUID = 1L;` is safe for types that have
never been serialized across versions. The 2 non-transient findings need a decision per
field rather than a blanket fix: either mark it `transient` or make the type serializable.

## Three accepted suppressions

`Jackson2MvcConfiguration` carries `@SuppressWarnings("removal")`. This service serves
Jackson 2 on purpose through `spring-boot-jackson2`, so both
`MappingJackson2HttpMessageConverter` and `WebMvcConfigurer.extendMessageConverters` are
expected to be deprecated for removal. These go away with the Jackson 3 migration, and
should not be silenced one call site at a time before then.
