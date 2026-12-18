# DPP SDK Clients
## Purpose and model independence

`dpp-sdk-clients` provides generic Java HTTP clients and transport DTOs for DPP repository and registry APIs. Repository clients operate on JSON payloads. Domain validation and DPP encoding are handled by the datamodel/profile components before invoking the HTTP client.

```mermaid
flowchart TB
    subgraph REPOSITORY["Repository JSON flow"]
        direction LR
        A1["Application<br/>optional model, validation and codec"] -->|"JsonNode"| R["dpp-repo-client"]
        R <-->|"HTTP JSON"| REPO["External repository API"]
        R -. "Maven dependency" .-> RP["dpp-repo-payloads"]
        R -. "Maven dependency" .-> CC1["dpp-api-client-common"]
    end
    subgraph REGISTRY["Registry metadata flow"]
        direction LR
        A2["Application<br/>registration metadata"] -->|"RegisterDppRequest"| RC["dpp-registry-client"]
        RC <-->|"HTTP JSON"| REG["External registry API"]
        RC -. "Maven dependency" .-> GP["dpp-registry-payloads"]
        RC -. "Maven dependency" .-> CC2["dpp-api-client-common"]
    end
    A1 ~~~ A2
```

The application may validate and encode a core or DPP4Fun passport before passing JSON to the repository client, and it may decode the JSON response afterward. Each generic HTTP client depends on its matching payload artifact and talks to its external API; neither client depends on the domain model. The registry request carries registration metadata, not a complete passport.

```xml
<dependency>
    <groupId>dpp.client</groupId>
    <artifactId>dpp-repo-client</artifactId>
    <version>${dpp.version}</version>
</dependency>

<dependency>
    <groupId>dpp.client</groupId>
    <artifactId>dpp-registry-client</artifactId>
    <version>${dpp.version}</version>
</dependency>
```

The [root README](../README.md#consumer-maven-artifacts) gives the current version. Each client brings its payload artifact transitively; depend on `dpp-repo-payloads` or `dpp-registry-payloads` directly only for DTOs without the HTTP clients.

Both clients share `dpp-api-client-common` (`dpp.api.client.exception` and the internal `HttpSupport`), and both payload modules share `dpp-api-payloads` (`dpp.api.payloads`: `DppApiResponse`, `DppApiMessage`, `DppStatusCode`, `MessageType`). They arrive transitively.
## Payload DTOs without HTTP

The `*-payloads` modules, including the shared `dpp-api-payloads` envelope, expose the request/response contracts independently of the HTTP clients. Use these only when another framework owns the transport. They contain no concrete domain model, validator or persistence code.
## Prepare JSON before repository calls

Use the datamodel/profile validator and codec before calling the HTTP client.
## Repository client setup

```java
import dpp.repo.client.HttpDppRepoClient;

var repoClient = new HttpDppRepoClient("http://localhost:8080");
```

The base URL must be an absolute HTTP or HTTPS URL with a host, must not embed credentials, and is normalized by removing trailing slashes. For a [secured-mode repository](../dpp-repository/README.md#security-modes), use `new HttpDppRepoClient(baseUrl, tokenSupplier)` with a `Supplier<Optional<String>>` that supplies the current unprefixed bearer token. The client calls it for each request and adds the `Authorization` header when a token is present. Your application obtains and refreshes tokens.

This program reads one passport from a secured-mode repository with a token taken from the environment, as the [deployment guide](../deploy/README.md#obtain-a-local-token) supplies it. Save it as `src/main/java/SecureRead.java` in a Maven project with the client dependencies above.

```java
import dpp.repo.client.HttpDppRepoClient;
import dpp.repo.payloads.DppRepresentation;
import java.util.Optional;

public class SecureRead {
    public static void main(String[] args) {
        var repo = new HttpDppRepoClient("http://localhost:8080",
                () -> Optional.ofNullable(System.getenv("DPP_ACCESS_TOKEN")));
        var passport = repo.readDppById(args[0], DppRepresentation.FULL);
        System.out.println(passport.getStatusCode());
    }
}
```

Run it from the SDK root with the passport ID as the argument.

```bash
./mvnw -f ../dpp-quick-example/pom.xml compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java '-Dexec.mainClass=SecureRead' '-Dexec.args=49192c87-20c8-4b6f-88de-48b56ca4c211'
```
## Registry client setup

```java
import dpp.registry.client.DppRegistryClient;
import dpp.registry.client.HttpDppRegistryClient;

// Registry registration uses metadata DTOs and needs no DPP codec or validator.
DppRegistryClient registryClient = new HttpDppRegistryClient("http://localhost:8081");
```

`HttpDppRegistryClient` uses the same base URL rules and also offers `HttpDppRegistryClient(String, ObjectMapper)`. Neither Registry constructor takes a bearer-token supplier.
## Repository client API

`DppRepoClient` has the following public methods:

```java
CreateDppResponse createDpp(JsonNode dpp);
CreateDppResponse createDpp(JsonNode dpp, DppRepresentation representation);
DppApiResponse<JsonNode> readDppById(String dppId);
DppApiResponse<JsonNode> readDppById(String dppId, DppRepresentation representation);
DppApiResponse<JsonNode> readDppById(String dppId, DppRepresentation representation, boolean includeAuthorization);
DppApiResponse<JsonNode> readDppList();
DppApiResponse<JsonNode> readDppEvents(String dppId);
DppApiResponse<JsonNode> readDppByProductId(String productId);
DppApiResponse<JsonNode> readDppByProductId(String productId, DppRepresentation representation);
JsonNode readPublicDisclosure(String dppId);
DppApiResponse<JsonNode> readDppVersionByIdAndDate(String dppId, Instant date);
DppApiResponse<JsonNode> readDppVersionByIdAndDate(String dppId, Instant date, DppRepresentation representation);
ReadDppIdsResponse readDppIdsByProductIds(List<String> productIds, Integer limit, String cursor);
DppApiResponse<JsonNode> updateDppById(String dppId, JsonNode partialDpp);
DppApiResponse<JsonNode> updateDppById(String dppId, JsonNode partialDpp, DppRepresentation representation);
DeleteDppResponse deleteDppById(String dppId);
DppApiResponse<JsonNode> readDataElement(String dppId, String elementIdPath);
DppApiResponse<JsonNode> readDataElement(String dppId, String elementIdPath, DppRepresentation representation);
DppApiResponse<JsonNode> updateDataElement(String dppId, String elementIdPath, JsonNode dataElement);
DppApiResponse<JsonNode> updateDataElement(String dppId, String elementIdPath, JsonNode dataElement,
        DppRepresentation representation);
```

Create accepts a neutral `JsonNode`. The caller supplies JSON in the requested
representation; omitted/null representation and `COMPRESSED` omit the query
parameter, while `FULL` sends `representation=full`.

```java
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dpp.repo.payloads.CreateDppResponse;
import dpp.repo.payloads.DeleteDppResponse;
import dpp.repo.payloads.DppRepresentation;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.transport.json.DppJsonCodec;
import dppsdk.dpp4fun.model.Dpp4Fun;
import dppsdk.dpp4fun.transport.Dpp4FunJsonCodec;

ObjectMapper objectMapper = new ObjectMapper();
JsonNode prepared = objectMapper.readTree(new Dpp4FunJsonCodec().toJson(dpp));
CreateDppResponse created = repoClient.createDpp(prepared, DppRepresentation.FULL);
String createdDppId = created.getDigitalProductPassportId();
if (createdDppId == null)
    throw new IllegalStateException("Create response omitted the DPP ID; check the repository's ID contract");
var fullResponse = repoClient.readDppById(createdDppId, DppRepresentation.FULL);
DigitalProductPassport expanded = new DppJsonCodec().fromExpandedJson(fullResponse.getPayload().toString());
var header = new DppJsonCodec().readHeader(fullResponse.getPayload());
Dpp4Fun stored = Dpp4Fun.from(expanded);

// Merge-patch arrays replace the whole property. Build the changed profile,
// serialize it through the canonical codec, then patch its complete elements array.
Dpp4Fun changed = stored.toBuilder().nameplate(
        stored.getNameplate().toBuilder().brand("Updated via client").build()
).build();
ObjectNode patch = objectMapper.createObjectNode();
patch.set("elements", objectMapper.readTree(new Dpp4FunJsonCodec().toJson(changed)).get("elements"));

var updated = repoClient.updateDppById(
        stored.getDigitalProductPassportId(), patch, DppRepresentation.FULL);
DeleteDppResponse deleted = repoClient.deleteDppById(stored.getDigitalProductPassportId());
```

Delete returns an empty HTTP 204 response on the wire. `DeleteDppResponse` is a
Java-side convenience containing the synthesized `SuccessNoContent` status;
it is not parsed from a response body.

For object-root updates, the repository follows RFC 7396 JSON Merge Patch
behavior: `null` removes a property, nested objects merge recursively, and
arrays or other non-object values replace the existing value. The API accepts
object-root patches as `application/json`.
## Full and compressed reads

GET/PATCH default to COMPRESSED unless explicitly requested FULL. The client does not decode a DPP; use `DppJsonCodec` to read FULL payloads. Compressed expansion is best-effort because some metadata is omitted.

EN 18222 permits DPP payloads and create/registration identifiers to be absent on successful responses (cardinality 0..1). DPP operations preserve that optional payload in the response envelope; fine-granular DataElement responses require a non-null payload. Create and registration keep operation-specific results with status and their respective optional identifier.

```java
import com.fasterxml.jackson.databind.JsonNode;
import dppsdk.core.model.DigitalProductPassport;
import dppsdk.core.transport.json.DppJsonCodec;
import dpp.api.payloads.DppApiResponse;
import dpp.repo.payloads.DppRepresentation;

DppApiResponse<JsonNode> compressed = repoClient.readDppById(dpp.getDigitalProductPassportId());
DppApiResponse<JsonNode> full = repoClient.readDppById(
        dpp.getDigitalProductPassportId(), DppRepresentation.FULL
);
DigitalProductPassport expanded = new DppJsonCodec().fromExpandedJson(full.getPayload().toString());
DigitalProductPassport bestEffort = new DppJsonCodec()
        .expandCompressedJson(compressed.getPayload().toString()).passport();
```
## Fine-granular operations

Fine-granular path support uses the documented singular JSONPath subset. Calls
without a representation use compressed operational values; pass
`DppRepresentation.FULL` to read or amend expanded DataElement JSON. The connected demo repository validates the complete DPP before persisting a revision. Unsupported
JSONPath features return a bodyless 501. The client percent-encodes the DPP ID
and element path.

```java
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dpp.repo.payloads.DppRepresentation;

// Example path from the demo repository test sample; the method returns the selected DataElement JSON.
DppApiResponse<JsonNode> brand = repoClient.readDataElement(
        dpp.getDigitalProductPassportId(), "$.elements[1].elements[0]", DppRepresentation.FULL
);
((ObjectNode) brand.getPayload()).put("value", "Updated element value");
DppApiResponse<JsonNode> changed = repoClient.updateDataElement(
        dpp.getDigitalProductPassportId(),
        "$.elements[1].elements[0]",
        brand.getPayload(),
        DppRepresentation.FULL
);
```

The connected demo repository supports only this documented singular subset of
RFC 9535 JSONPath:

- root: `$`
- dot member selectors, for example `$.elements[3].elements[0]`
- quoted bracket member selectors, for example `$['elements'][4]`
- non-negative array indexes, for example `$.elements[4].elements[0].elements[0]`

It does not implement wildcards, descendants, unions, slices, filters, functions, or negative indexes. The endpoint returns HTTP 400 for malformed paths, HTTP 404 when a supported path selects no node, and HTTP 501 for a valid JSONPath feature outside that subset. Replacing the root is also a 400. The client parses structured API errors and otherwise preserves non-2xx responses as `DppHttpClientException`; it does not pre-evaluate paths.
## Registry registration

`DppRegistryClient` also provides `readDppList()`, `readDppByRegistryId(String)`, and `readDppByDppId(String)` for the metadata-only mock-registry routes `GET /internal/dpps`, `GET /internal/dpps/{registryId}`, and `GET /internal/dpps/by-dpp-id/{dppId}`. `readDppList()` returns the registered DPP IDs as `List<String>`; the two lookups return `Optional<RegistryRecord>`, empty when the registry answers 404.

`postNewDppToRegistry(RegisterDppRequest)` calls `POST /v1/registerDPP` and returns `RegisterDppResponse`.
`RegisterDppResponse` exposes the returned status code, optional `registrationId`,
and optional diagnostic `message` list.

```java
import dpp.registry.payloads.RegisterDppRequest;
import dpp.registry.payloads.RegisterDppResponse;

RegisterDppResponse registered = registryClient.postNewDppToRegistry(
        new RegisterDppRequest(
                dpp.getUniqueProductIdentifier(),
                dpp.getDigitalProductPassportId(),
                "operator-123",
                "http://localhost:8080"
        )
);
String registrationId = registered.getRegistrationId();
```

Outbound request JSON uses `uniqueProductIdentifier`, `digitalProductPassportId`, `uniqueEconomicOperatorIdentifier`, and `dppApiEndpoint`. The response field is `registrationId`. The DTOs accept legacy aliases (`productIdentifier`, `dppIdentifier`, `operatorIdentifier`, `repoUrl`, and `registryIdentifier`) during deserialization/source transition, but those names are not emitted as current JSON fields. The backup economic-operator identifier is not modeled by the current SDK or stored by the mock registry.

`dppApiEndpoint` has the EN `Uri` type. The mock registry validates URI syntax
and stores the endpoint as metadata; it does not resolve or contact it during
registration.
## Exception handling

Repository and registry clients share one exception package,
`dpp.api.client.exception`. Catch the `DppClientException` base class, or catch
a specific subtype:

- `DppApiClientException` for a structured API error, including non-2xx responses (exposes HTTP status, DPP status, messages, and raw body)
- `DppHttpClientException` for a non-2xx response that is not a structured API error (exposes HTTP status, raw body, and parsing cause)
- `DppMappingClientException` for JSON mapping failures or missing required response fields
- `DppNetworkClientException` for I/O or interrupted HTTP requests

```java
try {
    repoClient.createDpp(preparedJson);
} catch (dpp.api.client.exception.DppClientException exception) {
    System.err.println(exception.getMessage());
}
```
## Endpoint coverage

The `/v1` methods expose the Repository and Registry API operations represented by these clients.
Public disclosure, Repository list/events, and mock-registry list/lookups are implementation-specific
usability extensions. Repository calls use the configured optional bearer-token supplier by default.
`readDppById(String, DppRepresentation, boolean)` can omit it for an anonymous canonical GET;
`readPublicDisclosure(String)` always omits it and returns the unwrapped allowlisted compatibility view.
Registry endpoints currently have no bearer-authentication contract.

| Public Java method | HTTP operation and options | Result |
| --- | --- | --- |
| `createDpp(JsonNode)`; `createDpp(JsonNode, DppRepresentation)` | `POST /v1/dpps`; JSON body; COMPRESSED by default, FULL via `representation=full` | `CreateDppResponse` |
| `readDppById(String)`; `readDppById(String, DppRepresentation)`; `readDppById(String, DppRepresentation, boolean)` | `GET /v1/dpps/{dppId}`; COMPRESSED by default; final flag controls bearer authorization | `DppApiResponse<JsonNode>` |
| `readPublicDisclosure(String)` | `GET /v1/dpps/{dppId}`; always anonymous | Unwrapped `payload` as `JsonNode` object |
| `readDppByProductId(String)`; `readDppByProductId(String, DppRepresentation)` | `GET /v1/dppsByProductId/{productId}`; COMPRESSED by default | `DppApiResponse<JsonNode>` |
| `readDppVersionByIdAndDate(String, Instant)`; `readDppVersionByIdAndDate(String, Instant, DppRepresentation)` | `GET /v1/dppsByIdAndDate/{dppId}?date={instant}`; date required; COMPRESSED by default | `DppApiResponse<JsonNode>` |
| `readDppIdsByProductIds(List<String>, Integer, String)` | `POST /v1/dppsByProductIds`; product IDs required; optional `limit` and `cursor` in the JSON body | `ReadDppIdsResponse` |
| `readDppList()` | `GET /internal/dpps`; secured mode checks LIST | `DppApiResponse<JsonNode>` |
| `readDppEvents(String)` | `GET /internal/dpps/{dppId}/events`; secured mode checks EVENTS_READ and ownership | `DppApiResponse<JsonNode>` |
| `updateDppById(String, JsonNode)`; `updateDppById(String, JsonNode, DppRepresentation)` | `PATCH /v1/dpps/{dppId}`; partial JSON body; COMPRESSED by default | `DppApiResponse<JsonNode>` |
| `deleteDppById(String)` | `DELETE /v1/dpps/{dppId}` | `DeleteDppResponse` |
| `readDataElement(String, String)`; `readDataElement(String, String, DppRepresentation)` | `GET /v1/dpps/{dppId}/elements/{elementIdPath}`; COMPRESSED by default | `DppApiResponse<JsonNode>` |
| `updateDataElement(String, String, JsonNode)`; `updateDataElement(String, String, JsonNode, DppRepresentation)` | `PATCH /v1/dpps/{dppId}/elements/{elementIdPath}`; DataElement JSON body; COMPRESSED by default | `DppApiResponse<JsonNode>` |
| `postNewDppToRegistry(RegisterDppRequest)` | `POST /v1/registerDPP`; metadata JSON body | `RegisterDppResponse` |
| `readDppList()` (Registry client) | `GET /internal/dpps` | `List<String>` (registered DPP IDs) |
| `readDppByRegistryId(String)` | `GET /internal/dpps/{registryId}` | `Optional<RegistryRecord>` (metadata only; empty on 404) |
| `readDppByDppId(String)` | `GET /internal/dpps/by-dpp-id/{dppId}` | `Optional<RegistryRecord>` (metadata only; empty on 404) |

COMPRESSED is the default representation; the clients omit the representation query for it and send
`representation=full` only for FULL. Dynamic path values are encoded as individual path segments.
`HEAD /internal/dpps/{dppId}` is not exposed: the current Repository has no matching controller
operation, and its route tests assert that OpenAPI does not define that HEAD operation. Health,
administrative, and infrastructure-only endpoints also remain outside the client API.
## Boundaries and standards alignment

These modules own generic HTTP, wrapper parsing, DTOs and exception mapping — not models, codecs, validators, persistence or demo runtime behavior. The Repository client forwards an optional caller-supplied bearer token; it does not acquire tokens or authorize access. The clients add no retries, async API or cache and make no production-operational guarantee.

They implement **selected EN 18222:2026** API shapes, not a complete lifecycle specification, and only the singular RFC 9535 JSONPath subset documented above. EN Result uses `message` on output (legacy `messages` accepted on input); HTTP 501 has no Result body.
## Build and test

Requires JDK 17. Run from the repository root; on Windows use `mvnw.cmd`.

```bash
./mvnw -f dpp-sdk-clients/pom.xml clean test                     # whole reactor
./mvnw -f dpp-sdk-clients/pom.xml clean install                  # install all artifacts locally
./mvnw -f dpp-sdk-clients/pom.xml -pl dpp-repo-client -am test   # one module only
```

## Related documentation

- [DPP datamodel](../dpp-datamodel/README.md) — concrete `Dpp4Fun` model, codec, and validation
- [Local services and deployment assets](../deploy/README.md#deployment-presets) — repository and registry services
- [Root README](../README.md) — Docker quick start and repository overview
