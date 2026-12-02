/*******************************************************************************
 * Copyright (c) 2026 Commonwealth Scientific and Industrial Research Organisation (CSIRO).
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Jörn Guy Süß (CSIRO) - initial API and implementation
 ******************************************************************************/
package org.eclipse.epsilon.emc.fhir.logical;

import static org.eclipse.epsilon.emc.fhir.logical.LogicalTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.Test;

/**
 * Writing logical models (fold-in group 5): the snapshot of a derived model, the reporting of a failed
 * write, and the reporting of files skipped on load.
 */
public class LogicalModelStoreTest {

	private static final Path CORPUS = GoldenSupport.CORPUS;
	private static final String BASE = "http://example.org/StructureDefinition/BloodPressure";
	private static final String DERIVED = "http://example.org/StructureDefinition/StrictBloodPressure";

	/** Collects the log records of the logical driver and the conformance loader while it is installed. */
	static final class Records extends Handler implements AutoCloseable {
		final List<LogRecord> records = new ArrayList<>();
		private final List<Logger> loggers = List.of(
			Logger.getLogger(FhirLogicalModelDriver.class.getName()),
			Logger.getLogger("org.eclipse.epsilon.emc.fhir.conformance.ConformanceLoader"));
		private final boolean[] useParent = new boolean[2];

		Records() {
			for (int i = 0; i < loggers.size(); i++) {
				useParent[i] = loggers.get(i).getUseParentHandlers();
				loggers.get(i).setUseParentHandlers(false); // keep the expected warnings out of the build log
				loggers.get(i).addHandler(this);
			}
		}

		@Override public void publish(LogRecord record) { records.add(record); }
		@Override public void flush() {}
		@Override public void close() {
			for (int i = 0; i < loggers.size(); i++) {
				loggers.get(i).removeHandler(this);
				loggers.get(i).setUseParentHandlers(useParent[i]);
			}
		}

		String text() {
			StringBuilder sb = new StringBuilder();
			for (LogRecord r : records) sb.append(r.getLevel()).append(' ').append(r.getMessage()).append('\n');
			return sb.toString();
		}
	}

	private static Path corpusDirectory(Path temp, String... cases) throws Exception {
		Path dir = Files.createDirectories(temp.resolve("models"));
		for (String c : cases) {
			try (var files = Files.list(CORPUS.resolve(c))) {
				for (Path f : files.toList()) Files.copy(f, dir.resolve(f.getFileName()));
			}
		}
		return dir;
	}

	private static IBaseResource find(FhirLogicalModelDriver driver, String url) throws Exception {
		for (Object o : driver.getAllOfType("LogicalModel")) {
			if (url.equals(access((IBase) o).url((IBaseResource) o))) return (IBaseResource) o;
		}
		return null;
	}

	private static IBaseResource read(FhirLogicalModelDriver driver, Path file) throws Exception {
		return (IBaseResource) driver.getFhirContext().newJsonParser().parseResource(Files.readString(file));
	}

	private static List<String> ids(FhirLogicalModelDriver driver, IBaseResource sd, boolean differential) {
		List<String> result = new ArrayList<>();
		for (IBase e : access(sd).elements(sd, differential)) result.add(access(sd).id(e));
		return result;
	}

	private static int minOf(IBaseResource sd, String id) {
		return minOfHeld(sd, id);
	}

	private static int minOfHeld(IBaseResource sd, String id) {
		IBase e = access(sd).elements(sd, false).stream().filter(x -> id.equals(access(sd).id(x))).findFirst().orElseThrow(() -> new AssertionError("no " + id + " in the snapshot"));
		return view(e).min();
	}

	private static List<String> sorted(List<String> list) {
		return list.stream().sorted().toList();
	}

	// ---- 5.2: the snapshot of a derived model ----

	@Test
	public void aDerivedModelIsWrittenWithItsDifferentialAndAGeneratedSnapshot() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		for (String version : VERSIONS) {
			Path in = corpusDirectory(temp.resolve(version + "-in"), "blood-pressure", "derived");
			Path out = temp.resolve(version + "-out");
			FhirLogicalModelDriver driver = load(in, version);
			try {
				assertTrue(driver.store(out.toString()), version);
				IBaseResource written = read(driver, out.resolve("StructureDefinition-StrictBloodPressure.json"));
				assertEquals(List.of("BloodPressure.position", "BloodPressure.systolic"), sorted(ids(driver, written, true)),
					version + ": the author's differential is kept (in the base's order, which the snapshot generator needs)");
				List<String> snapshot = ids(driver, written, false);
				assertTrue(snapshot.containsAll(List.of("BloodPressure", "BloodPressure.systolic", "BloodPressure.diastolic", "BloodPressure.position")),
					version + ": the snapshot has the inherited elements too: " + snapshot);
				IBase systolic = access(written).elements(written, false).stream()
					.filter(e -> "BloodPressure.systolic".equals(access(written).id(e))).findFirst().orElseThrow();
				assertEquals(1, view(systolic).min(), version + ": the constraint is applied in the snapshot");
				assertEquals("constraint", access(written).derivation(written));
				assertEquals(BASE, access(written).baseDefinition(written));

				IBaseResource held = find(driver, DERIVED);
				assertTrue(access(held).elements(held, false).isEmpty(), version + ": storing leaves the held definition without a snapshot");
				assertEquals(List.of("BloodPressure.position", "BloodPressure.systolic"), ids(driver, held, true), version + ": the held differential is as loaded");
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void theBaseOfADerivedModelThatIsAuthoredNeedsNoSnapshotOfItsOwn() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				IBaseResource base = authoring.createLogicalModel("http://example.org/StructureDefinition/Base1", "Base1");
				authoring.setTarget(base);
				IBase root = authoring.addRoot();
				authoring.setTarget(root);
				authoring.addChild("code", "string", 1, "1");
				authoring.addChild("note", "string", 0, "1");

				IBaseResource derived = authoring.createLogicalModel("http://example.org/StructureDefinition/Derived1", "Derived1");
				access(derived).initDefinition(derived, "http://example.org/StructureDefinition/Derived1", "Derived1",
					"http://example.org/StructureDefinition/Base1", "http://example.org/StructureDefinition/Base1", "logical", "constraint");
				driver.invalidate();
				authoring.setTarget(derived);
				// a constraint can only tighten what the base has: note 0..1 becomes 1..1
				IBase note = authoring.addChild("note", "string", 1, "1");
				assertNotNull(note);
				assertTrue(access(derived).elements(derived, false).isEmpty(), version + ": a derived model is authored in its differential");
				assertEquals(List.of("Base1.note"), ids(driver, derived, true));

				Path out = temp.resolve(version);
				assertTrue(driver.store(out.toString()), version);
				IBaseResource written = read(driver, out.resolve("StructureDefinition-Derived1.json"));
				assertEquals(List.of("Base1.note"), ids(driver, written, true), version);
				assertTrue(ids(driver, written, false).containsAll(List.of("Base1.code", "Base1.note", "Base1")),
					version + ": inherited elements in the snapshot: " + ids(driver, written, false));
				assertEquals(1, minOf(written, "Base1.note"), version + ": the snapshot has the constraint");
				assertEquals(1, minOf(written, "Base1.code"), "inherited as it is");
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void storeNamesTheElementsWithoutADefinitionOrCardinalityAndDoesNotMakeOneUp() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try (Records log = new Records()) {
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				IBaseResource model = authoring.createLogicalModel("http://example.org/StructureDefinition/Demo2", "Demo2");
				authoring.setTarget(model);
				IBase root = authoring.addRoot();
				authoring.setTarget(root);
				IBase described = authoring.addChild("described", "string", 0, "1");
				authoring.setTarget(root);
				authoring.addChild("bare", "string", 0, "1");
				// "described" gets its definition; "bare" and the root do not
				if (described instanceof org.hl7.fhir.r4.model.ElementDefinition r4) r4.setDefinition("A described element");
				else ((org.hl7.fhir.r5.model.ElementDefinition) described).setDefinition("A described element");
				assertTrue(driver.store(temp.resolve(version).toString()), version);
				String text = log.text();
				assertTrue(text.contains("without a definition") && text.contains("[Demo2, Demo2.bare]"),
					version + ": " + text);
				assertFalse(text.contains("Demo2.described"), version + ": the element with a definition is not named: " + text);
				assertFalse(text.contains("without a cardinality"), version + ": " + text);
				IBaseResource written = read(driver, temp.resolve(version).resolve("StructureDefinition-Demo2.json"));
				assertFalse(access(written).elements(written, false).stream().filter(e -> access(written).id(e).equals("Demo2.bare"))
					.allMatch(e -> access(written).hasDefinition(e)), version + ": no definition was made up");
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void aDerivedModelWhoseBaseIsNotLoadedIsWrittenWithoutASnapshotAndWithAWarning() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		for (String version : VERSIONS) {
			Path in = corpusDirectory(temp.resolve(version + "-in"), "derived");
			Path out = temp.resolve(version + "-out");
			FhirLogicalModelDriver driver = load(in, version);
			try (Records log = new Records()) {
				assertTrue(driver.store(out.toString()), version + ": the file is written, so the call succeeds");
				IBaseResource written = read(driver, out.resolve("StructureDefinition-StrictBloodPressure.json"));
				assertEquals(List.of("BloodPressure.position", "BloodPressure.systolic"), sorted(ids(driver, written, true)), version);
				assertTrue(access(written).elements(written, false).isEmpty(), version + ": no snapshot");
				assertTrue(log.text().contains("StrictBloodPressure") && log.text().contains("without a snapshot") && log.text().contains(BASE),
					version + ": the reason is logged: " + log.text());
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void aStaleSnapshotIsRegeneratedAndNeverWrittenOutOfDate() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		for (String version : VERSIONS) {
			// first write: the derived model with its generated snapshot, as a loadable directory with its base
			Path in = corpusDirectory(temp.resolve(version + "-in"), "blood-pressure", "derived");
			Path first = temp.resolve(version + "-first");
			FhirLogicalModelDriver driver = load(in, version);
			try {
				assertTrue(driver.store(first.toString()));
			} finally {
				driver.dispose();
			}
			// reload what was written: the derived model has a snapshot now; author a new element in it
			FhirLogicalModelDriver reloaded = load(first, version);
			try {
				IBaseResource derived = find(reloaded, DERIVED);
				assertFalse(access(derived).elements(derived, false).isEmpty(), version + ": loaded with its snapshot");
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(reloaded);
				authoring.setTarget(derived);
				authoring.addChild("device", "BackboneElement", 1, "1"); // base: 0..1
				assertTrue(reloaded.isSnapshotStale(derived), version + ": the edit of the differential marks the snapshot stale");

				Path second = temp.resolve(version + "-second");
				assertTrue(reloaded.store(second.toString()), version);
				IBaseResource written = read(reloaded, second.resolve("StructureDefinition-StrictBloodPressure.json"));
				assertTrue(ids(reloaded, written, true).contains("BloodPressure.device"), version + ": " + ids(reloaded, written, true));
				assertEquals(1, minOf(written, "BloodPressure.device"), version + ": the regenerated snapshot has the edit");
				IBaseResource heldBefore = find(reloaded, DERIVED);
				assertEquals(0, minOfHeld(heldBefore, "BloodPressure.device"), version + ": the held snapshot is left as it was");
			} finally {
				reloaded.dispose();
			}
		}
	}

	// ---- 5.1: a failed write is reported ----

	@Test
	public void aFailedWriteIsLoggedAndReturnedAsFalseWhileTheOtherFilesAreWritten() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		for (String version : VERSIONS) {
			Path in = corpusDirectory(temp.resolve(version + "-in"), "blood-pressure", "backbone");
			Path out = Files.createDirectories(temp.resolve(version + "-out"));
			// a directory where one of the files should go: it cannot be written, whoever runs the test
			Files.createDirectory(out.resolve("StructureDefinition-BloodPressure.json"));
			FhirLogicalModelDriver driver = load(in, version);
			try (Records log = new Records()) {
				assertFalse(driver.store(out.toString()), version + ": a failed write is reported to the caller");
				assertTrue(log.text().contains("StructureDefinition-BloodPressure.json"), version + ": the file is named: " + log.text());
				assertTrue(log.records.stream().anyMatch(r -> r.getLevel() == Level.SEVERE));
				try (var files = Files.list(out)) {
					assertTrue(files.anyMatch(f -> f.getFileName().toString().startsWith("StructureDefinition-") && Files.isRegularFile(f)),
						version + ": the other model is still written");
				}
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void aLocationThatIsAFileFailsToo() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		Path in = corpusDirectory(temp.resolve("in"), "blood-pressure");
		Path notADirectory = Files.writeString(temp.resolve("out"), "a file");
		FhirLogicalModelDriver driver = load(in, "R4");
		try (Records log = new Records()) {
			assertFalse(driver.store(notADirectory.toString()));
			assertFalse(log.records.isEmpty());
		} finally {
			driver.dispose();
		}
	}

	@Test
	public void aFailedFshWriteIsReportedToo() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		Path in = corpusDirectory(temp.resolve("in"), "blood-pressure");
		Path out = Files.createDirectories(temp.resolve("out"));
		Files.createDirectory(out.resolve("BloodPressure.fsh"));
		FhirLogicalModelDriver driver = load(in, "R4");
		try (Records log = new Records()) {
			assertFalse(driver.storeFsh(out.toString()));
			assertTrue(log.text().contains("BloodPressure"), log.text());
		} finally {
			driver.dispose();
		}
	}

	@Test
	public void aSuccessfulStoreReturnsTrueAndLogsNothing() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		Path in = corpusDirectory(temp.resolve("in"), "blood-pressure");
		FhirLogicalModelDriver driver = load(in, "R4");
		try (Records log = new Records()) {
			assertTrue(driver.store(temp.resolve("out").toString()));
			assertTrue(driver.storeFsh(temp.resolve("fsh").toString()));
			assertTrue(log.records.isEmpty(), log.text());
		} finally {
			driver.dispose();
		}
	}

	// ---- skipped files on load ----

	@Test
	public void filesSkippedOnLoadAreLoggedWithNameAndReasonAndTheRestLoads() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		for (String version : VERSIONS) {
			Path in = corpusDirectory(temp.resolve(version), "blood-pressure");
			Files.writeString(in.resolve("broken.json"), "{ \"resourceType\": \"StructureDefinition\", \"kind\": [ 1, 2 }");
			Files.writeString(in.resolve("notes.json"), "{ \"not\": \"a FHIR resource\" }");
			try (Records log = new Records()) {
				FhirLogicalModelDriver driver = load(in, version);
				try {
					assertEquals(1, driver.getAllOfType("LogicalModel").size(), version + ": the load itself is unchanged");
				} finally {
					driver.dispose();
				}
				assertTrue(log.text().contains("broken.json"), version + ": the unparseable file is named: " + log.text());
				assertTrue(log.records.stream().anyMatch(r -> r.getLevel() == Level.WARNING));
				assertFalse(log.text().contains("notes.json"), version + ": a JSON file that is no FHIR resource is not an error");
			}
		}
	}

	@Test
	public void aCleanLoadLogsNothing() throws Exception {
		Path temp = Files.createTempDirectory("logical-store-test");
		Path in = corpusDirectory(temp.resolve("in"), "blood-pressure", "backbone");
		try (Records log = new Records()) {
			FhirLogicalModelDriver driver = load(in, "R4");
			driver.dispose();
			assertTrue(log.records.isEmpty(), log.text());
		}
	}
}
