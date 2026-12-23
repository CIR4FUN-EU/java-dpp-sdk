# Mock EU Registry Service

This Spring Boot application implements the registration and metadata lookup used by the local integration flow. It stores registration metadata, including the supplied repository URL. It neither contacts the repository nor stores or validates passport content. It is a mock that simulates the EU registry for integration, not a registry to deploy.

```mermaid
flowchart LR
  SDK["Java or Python Registry client"] --> Registration["Registration controller"]
  Registration --> Payloads["dpp-registry-payloads"]
  Registration --> Service["DppRegistryService"]
  HTTP["Direct HTTP caller"] --> Lookup["Internal lookup controller"]
  Lookup --> Service
  Service --> Port["RegistryBackend"]
  Port --> Memory["In-memory registration records"]
  Port --> Postgres["Registry PostgreSQL backend"]
  Postgres --> DB[("Registry metadata database")]
```

The registration controller uses DTOs from `dpp-registry-payloads`. The service uses its own memory or PostgreSQL backend. Its PostgreSQL database is separate from the repository database.

## Docker quick start

For a Docker-only setup, follow the [deployment presets](../deploy/README.md#deployment-presets). For a local build, run all commands below from the Java SDK root with JDK 17 and Docker Compose. In PowerShell, use `.\mvnw.cmd` in place of `./mvnw`.

```bash
./mvnw -pl mock-eu-registry -am package
docker build -t cir4fun-local/dpp-registry-api:candidate -f mock-eu-registry/Dockerfile .
docker compose -f deploy/compose.yaml --env-file deploy/configs/cir4fun-open.env --env-file deploy/configs/local-images.env up -d --wait dpp-registry-api
```

Copy the preset to `deploy/.env` if you do not already have one. Set `DPP_REGISTRY_PORT`, choose `DPP_REGISTRY_BACKEND=memory` or `postgres`, or edit the Registry database settings in the [Compose configuration table](../deploy/README.md#customize-configuration). Apply the changes from the SDK root:

```bash
docker compose -f deploy/compose.yaml --env-file deploy/.env --env-file deploy/configs/local-images.env up -d --wait dpp-registry-api
```

To run it alongside the Repository, [choose a full-stack preset](../deploy/README.md#deployment-presets) or [build both images locally](../deploy/README.md#build-from-source). Open and secure presets use the same Registry image. Secured mode protects the Repository API, and the local mock Registry remains open.

## Local configuration

| Property | Environment variable | Values or purpose | Default |
| --- | --- | --- | --- |
| `dpp.registry.backend` | `DPP_REGISTRY_BACKEND` | `memory`, `postgres` | `memory` |
| `server.port` | `DPP_REGISTRY_PORT` | HTTP port | `8081` |
| `server.address` | `DPP_REGISTRY_BIND_ADDRESS` | Interface to bind; use loopback for direct local runs | `127.0.0.1` |
| `demo.repo.public-base-url` | `DPP_REPO_PORT` sets the port in the default URL | Repository URL recorded in seeded metadata | `http://localhost:8080` |
| `spring.datasource.url`, `spring.datasource.username`, `spring.datasource.password` | `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Connection settings for `postgres` | Empty |

From the repository root, build with JDK 17 and start the memory backend. Use `mvnw.cmd` on Windows.

```bash
./mvnw -pl mock-eu-registry -am package
java -jar mock-eu-registry/target/mock-eu-registry-0.7.0-exec.jar --dpp.registry.backend=memory
```

For a standalone PostgreSQL run, set the datasource variables and use `--dpp.registry.backend=postgres`. See the deployment guide for [versioned image tags](../deploy/README.md#versioned-release-images) and [safe restarts](../deploy/README.md#apply-changes-and-restart-safely).

Direct JAR launches bind to loopback by default. The Compose deployment sets the Registry container listener to `0.0.0.0` so other Compose services can reach it; its host-published port remains bound to `127.0.0.1`. The mock Registry has no authentication and is for isolated local demonstrations only.

## API and tests

- Register metadata with `POST /v1/registerDPP`. Use `GET /internal/dpps` to list registrations, `GET /internal/dpps/{registryId}` for Registry ID lookup, or `GET /internal/dpps/by-dpp-id/{dppId}` for DPP ID lookup.
- See [health](http://localhost:8081/health), [Swagger UI](http://localhost:8081/swagger-ui/index.html), [OpenAPI](http://localhost:8081/v3/api-docs) and the [Registry Postman collection](../postman/dpp-registry-api.verified-export-shape.postman_collection.json). Use the full demo-open stack for collection steps that also call the repository.

Run `./mvnw -pl mock-eu-registry -am test`. PostgreSQL Testcontainers cases require Docker. The mock provides local registration and lookup only, with no live EU Registry integration.
