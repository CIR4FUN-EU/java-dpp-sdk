# Integration Tests

This Maven module is test only. It contains SDK producer examples and cross-module flows that exercise the repository and Registry clients against the root service applications.

```mermaid
flowchart LR
  Tests[integration-tests] --> Repo[dpp-repository]
  Tests --> Registry[mock-eu-registry]
  Tests --> Clients[dpp-sdk-clients]
  Tests --> Models[dpp-datamodel]
```

Run the module and required reactor dependencies from the repository root:

```bash
./mvnw -pl integration-tests -am test
```

This module has no executable application JAR. Docker-backed cases require a working Docker engine. See [deployment](../deploy/README.md) for running the services outside the test suite.

## Live security journey

Start the DPP4Fun [`cir4fun-secure` preset](../deploy/README.md#deployment-presets). From the Java checkout root, with JDK 17, run:

```bash
./mvnw -pl integration-tests -am '-Dtest=SecurityDemoJourneyIT' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

On Windows use `mvnw.cmd`. The test acquires disposable tokens from the bundled local realm and checks anonymous disclosure, FULL and COMPRESSED reads, creation, targeted and whole-document updates, Reader mutation denials, ownership protection, Editor soft delete and deleted-resource concealment. For alternate ports set `DPP_SECURITY_REPO_URL` and `DPP_SECURITY_TOKEN_URL` to the loopback URLs. Run on a disposable project; the test removes its passport through soft delete after the checks.
