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

### Extended (disabled by default)

Logical, conformance, `.osgi` and `.ui` tests are **off by default** because they
need the FHIR package cache, or a display. They are still compiled in every
build and must be kept working. Enable them with one switch:
```
-Dfhir.extended.tests=true     (or the Maven profile: -P fhir-extended-tests)
```
When the switch is off, each extended test skips itself with a message saying
why (package cache / display) and how to enable it.

> Status: the extended bundles stay on **JUnit 5** and run through a separate
> gated JUnit-Platform execution. This requires JUnit 5 + the JUnit Platform in
> Epsilon's target platform, which is **not yet present** (see
> `task-7.3-and-enum-investigation.md`). Until the target platform is updated,
> the extended bundles cannot be wired into the Epsilon reactor.

#### FHIR package cache
Logical, conformance and `.osgi` read FHIR core packages from the local package
cache (`$FHIR_PACKAGE_CACHE`, default `~/.fhir/packages`). Populate it first
(needs network):
```
~/git/fhir-emc/ci/populate-fhir-package-cache.sh
```
(The package list is `~/git/fhir-emc/ci/fhir-packages.txt`.)

#### `.ui`
Needs only a display; run under `xvfb-run`.

### Integration tests (`.it`) — live in the fhir-emc repo, not here

The Testcontainers-based integration tests (`org.eclipse.epsilon.emc.fhir.it`)
are **intentionally not ported** into Epsilon: they vendor 11 Testcontainers /
docker-java jars and need Docker at runtime, which would add libraries to the
Eclipse IP review. They remain in the fhir-emc repository and are run there:
```
cd ~/git/fhir-emc
mvn -f tests/org.eclipse.epsilon.emc.fhir.it verify   # needs Docker
```
The driver's own `FhirServerIntegrationTest` (in the core bundle) self-skips
unless `FHIR_SERVER_URL` is set, so it is safe in the default run.

## Support statement

The extended tests (logical, conformance, `.osgi`, `.ui`) are **supported** and
must be kept compiling and passing when enabled. Do not delete or permanently
disable them; the default-off switch is only to keep the network/Docker/display
dependencies out of the standard CI, not to abandon the coverage.
