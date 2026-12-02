# FHIR EMC driver — tests

Developer guide for the FHIR EMC test suites inside Epsilon. Short and practical.

## Prerequisites

- **Maven 3.9.x only.** Epsilon uses Tycho 5.0.4, which does not run on Maven
  3.10+ (you get `IllegalArgumentException: Invalid Collect Request: null`).
  Use e.g. Maven 3.9.9.
- **JDK 21.**
- Before the first build, install the Jena uber-JAR and the plain parent, as the
  normal Epsilon build does:
  ```
  mvn -f pom-plain.xml -N install
  mvn -f releng/org.eclipse.epsilon.jena.uberjar install
  ```

## The `.deps` bundle (temporary)

`org.eclipse.epsilon.emc.fhir.deps` supplies HAPI FHIR 8.0.0, HL7 core 6.4.0 and
their transitive jars (48 artifacts, about **90 MB**). It is a **stopgap**: the
jars are **not** tracked in git — they are fetched into `lib/` at build time by
`maven-dependency-plugin` and excluded via `.git/info/exclude`. The real
dependency strategy (target platform vs a shaded uber-JAR) is still undecided
(decision D2). Expect the first build to download the jars once.

## Test groups

### Default (run in the normal Epsilon build)

| Group | Bundle | Framework | Notes |
|-------|--------|-----------|-------|
| Core driver | `tests/org.eclipse.epsilon.emc.fhir.test` | JUnit 4 | `FhirTestSuite`; fixtures load from the bundle via the Eclipse resource URI |
| `dt` settings | same bundle, package `...dt.settings` | JUnit 4 | settings validation; no FHIR packages needed |

These run with the standard Epsilon commands:
```
# unit (headless) — includes FhirTestSuite via EpsilonJenkinsTestSuite
mvn -f tests/org.eclipse.epsilon.test surefire:test -P unit

# plugged (SWT/Equinox, needs a display)
xvfb-run -a mvn -f tests/org.eclipse.epsilon.test verify -P plugged
```
All `FhirEnumLiteralTest` methods now pass in the Epsilon runtime (the earlier
`Can't find child 'extensionExtension'` failures were fixed by tolerating HAPI's
assertion when resolving enum factories under `-ea`).

### Extended tests (JUnit 5)

The logical, conformance, OSGi and UI tests are written in **JUnit 5 (Jupiter)**.
JUnit 4 and JUnit 5 sit side by side: the existing Epsilon suites are unchanged.

| Group | Where | How it runs | Needs |
|-------|-------|-------------|-------|
| Logical model driver | `plugins/org.eclipse.epsilon.emc.fhir.logical/src-test` | `maven-surefire-plugin` in the `test` phase of the normal build | FHIR package cache |
| Conformance model driver | `plugins/org.eclipse.epsilon.emc.fhir.conformance/src-test` | same | FHIR package cache |
| OSGi | `tests/org.eclipse.epsilon.emc.fhir.osgi.test` | `tycho-surefire-plugin` inside Equinox, in the normal build | FHIR package cache |
| UI dialogs | `tests/org.eclipse.epsilon.emc.fhir.ui.test` | `tycho-surefire-plugin` with the UI harness, profile `fhir-ui-tests` only | a display |

The two driver bundles follow Tycho's documented layout for plain unit tests in an
`eclipse-plugin` (see [Testing Bundles](https://tycho.eclipseprojects.io/doc/latest/TestingBundles.html)):
a test source folder `src-test` marked `test=true` in `.classpath`, the
`JUNIT_CONTAINER/5` classpath container, and an execution of `maven-surefire-plugin:test`
with the `surefire-junit-platform` provider selected explicitly. The JUnit 5 bundles come
from the 2026-06 release repository. Hamcrest 2.2 is added to the target platform because
Tycho's JUnit 5 container needs `org.hamcrest` [2,3) and the release repository has 3.0.

**FHIR package cache.** The logical, conformance and OSGi tests read FHIR packages
(R4 and R5 core, AU Core and others) from `~/.fhir/packages`. Fill it once before
building:
```
bash tests/org.eclipse.epsilon.emc.fhir.test/scripts/populate-fhir-package-cache.sh
```
The list is in `scripts/fhir-packages.txt` (about 170 MB, from `packages.fhir.org`).
The GitHub workflow and the Jenkinsfile run this script before the build.

Commands:
```
mvn -pl plugins/org.eclipse.epsilon.emc.fhir.logical,plugins/org.eclipse.epsilon.emc.fhir.conformance -am verify
mvn -pl tests/org.eclipse.epsilon.emc.fhir.osgi.test -am verify
xvfb-run -a mvn -P fhir-ui-tests -pl tests/org.eclipse.epsilon.emc.fhir.ui.test -am verify
```

### Integration tests (`.it`) — in the fhir-emc repo

The Testcontainers-based integration tests (`org.eclipse.epsilon.emc.fhir.it`)
are **intentionally not brought into Epsilon**: they vendor 11 Testcontainers /
docker-java jars and need Docker at runtime, which would add libraries to the
Eclipse IP review. They stay in the fhir-emc repository and are run there:
```
cd ~/git/fhir-emc
mvn -f tests/org.eclipse.epsilon.emc.fhir.it verify   # needs Docker
```
The driver's own `FhirServerIntegrationTest` (in the core bundle that *is* in
this branch) self-skips unless `FHIR_SERVER_URL` is set, so it is safe in the
default run.

## Support statement

All the test groups above are supported. Only the Docker-based `.it` tests stay in
the fhir-emc repository, for the reason given above.
