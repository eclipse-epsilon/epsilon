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
Known open failures: 5 `FhirEnumLiteralTest` methods fail in the Epsilon runtime
(`Can't find child 'extensionExtension'`) though they pass in the standalone
fhir-emc build — a driver/HAPI-under-OSGi issue under investigation, not a test
defect. See `task-7.3-and-enum-investigation.md`.

### Extended tests — currently maintained in the fhir-emc repo, not in this branch

The extended coverage — the **logical**, **conformance**, `.osgi` and `.ui`
tests — is **not part of this Epsilon branch yet.** It is written in **JUnit 5**,
and Epsilon's target platform currently provides **JUnit 4 only** (no Jupiter /
JUnit Platform), so those bundles cannot compile or run in the Epsilon reactor
today.

For now they stay in the fhir-emc repository, where JUnit 5 is available, and are
run there:
```
cd ~/git/fhir-emc
./ci/populate-fhir-package-cache.sh                     # logical/conformance/osgi need the FHIR package cache
mvn -f bundles/org.eclipse.epsilon.emc.fhir.logical verify
mvn -f bundles/org.eclipse.epsilon.emc.fhir.conformance verify
mvn -f tests/org.eclipse.epsilon.emc.fhir.osgi verify
xvfb-run -a mvn -P ui-tests -f tests/org.eclipse.epsilon.emc.fhir.ui verify   # .ui needs a display
```

**Plan:** the first Epsilon PR ships the default set only (core driver + `dt`
settings, JUnit 4) plus this README. Once it is decided whether Epsilon accepts
JUnit 5 + the JUnit Platform in its target platform, the extended bundles will be
moved here in a second PR, gated behind a single switch
(`-Dfhir.extended.tests=true` / Maven profile `fhir-extended-tests`) so the
package-cache / Docker / display dependencies stay out of the default CI. That
switch design is recorded in the openspec change
(`task-7.3-and-enum-investigation.md`); it is not applied in this branch.

### Integration tests (`.it`) — also in the fhir-emc repo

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

The extended tests (logical, conformance, `.osgi`, `.ui`) are **supported** and
kept working in the fhir-emc repo. They are not abandoned: the intent is to bring
them into Epsilon behind the default-off switch once JUnit 5 is available in the
target platform. Do not delete them.
