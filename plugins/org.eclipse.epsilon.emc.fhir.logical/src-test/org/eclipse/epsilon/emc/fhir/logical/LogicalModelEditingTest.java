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

import org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.Test;

/**
 * Editing, navigating and loading models that came from files, for R4 and R5: the cases beyond the authoring of a
 * new model (those are in {@link LogicalModelAuthoringTest}). Covers adding to a loaded model with
 * {@code addElement}, authoring into a model derived from another one (a specialization, and below the elements of a
 * snapshot), trees of elements whose ids are not their paths, and the source files the driver reads.
 */
public class LogicalModelEditingTest {

	private static final Path CORPUS = Path.of("test-resources/logical-golden/corpus");
	private static final String PARENT = "http://example.org/StructureDefinition/Parent";
	private static final String CHILD = "http://example.org/StructureDefinition/Child";

	private static Path copy(Path temp, String name, String... cases) throws Exception {
		Path dir = Files.createDirectories(temp.resolve(name));
		for (String c : cases) {
			try (var files = Files.list(CORPUS.resolve(c))) {
				for (Path f : files.toList()) Files.copy(f, dir.resolve(f.getFileName()));
			}
		}
		return dir;
	}

	private static List<String> ids(IBaseResource sd, boolean differential) {
		List<String> result = new ArrayList<>();
		for (IBase e : access(sd).elements(sd, differential)) result.add(access(sd).id(e));
		return result;
	}

	private static IBaseResource find(FhirLogicalModelDriver driver, String url) throws Exception {
		for (Object o : driver.getAllOfType("LogicalModel")) {
			if (url.equals(access((IBase) o).url((IBaseResource) o))) return (IBaseResource) o;
		}
		return null;
	}

	/** A model Parent (root Parent, child a) and a model Child based on it, as the ETL authors them, stored in a directory. */
	private static Path parentAndChild(String version, Path dir, String derivation) throws Exception {
		FhirLogicalModelDriver driver = emptyDriver(version);
		try {
			LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
			IBaseResource parent = authoring.createLogicalModel(PARENT, "Parent");
			authoring.setTarget(parent);
			IBase root = authoring.addRoot();
			authoring.setTarget(root);
			authoring.addChild("a", "string", 1, "1");
			IBaseResource child = authoring.createLogicalModel(CHILD, "Child");
			// a constraint has the type of its base, a specialization a type of its own
			access(child).initDefinition(child, CHILD, "Child", "constraint".equals(derivation) ? PARENT : CHILD, PARENT, "logical", derivation);
			driver.invalidate();
			authoring.setTarget(child);
			if ("constraint".equals(derivation)) {
				authoring.addChild("a", "string", 1, "1");
			} else {
				authoring.setTarget(authoring.addRoot());
				authoring.addChild("b", "string", 0, "1");
			}
			assertTrue(driver.store(dir.toString()), version);
		} finally {
			driver.dispose();
		}
		return dir;
	}

	// ---- addElement on a model that has a snapshot ----

	@Test
	public void addElementToALoadedModelIsVisibleStoredAndReloaded() throws Exception {
		Path temp = Files.createTempDirectory("logical-editing-test");
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = load(copy(temp, version + "-in", "bare-root-encounter"), version);
			try {
				IBaseResource sd = single(driver);
				List<String> before = ids(sd, false);
				assertFalse(before.isEmpty(), version);
				ConformanceAuthoring conformance = new ConformanceAuthoring(driver);
				conformance.setTarget(sd);
				IBase extra = conformance.addElement("Encounter.extra", "string");
				assertNotNull(findElement(driver, "Encounter.extra"), version + ": the new element is a navigable ElementNode");
				assertTrue(children(driver, roots(driver, sd).get(0)).contains(extra), version + ": and a child of the root");
				assertEquals(before.size() + 1, ids(sd, false).size(), version + ": in the snapshot, the list the model is read from");

				Path out = temp.resolve(version + "-out");
				assertTrue(driver.store(out.toString()), version);
				FhirLogicalModelDriver reloaded = load(out, version);
				try {
					assertNotNull(findElement(reloaded, "Encounter.extra"), version + ": survives store and load");
					IBaseResource written = single(reloaded);
					assertTrue(ids(written, true).contains("Encounter.extra"), version + ": differential: " + ids(written, true));
					assertTrue(ids(written, false).contains("Encounter.extra"), version + ": snapshot: " + ids(written, false));
				} finally {
					reloaded.dispose();
				}
			} finally {
				driver.dispose();
			}
		}
	}

	// ---- derived models ----

	@Test
	public void aSpecializationOfAnotherLoadedModelGetsItsOwnPathsAndAGeneratedSnapshot() throws Exception {
		Path temp = Files.createTempDirectory("logical-editing-test");
		for (String version : VERSIONS) {
			Path dir = parentAndChild(version, temp.resolve(version), "specialization");
			FhirLogicalModelDriver driver = load(dir, version);
			try {
				IBaseResource child = find(driver, CHILD);
				assertEquals("specialization", access(child).derivation(child));
				assertEquals(List.of("Child", "Child.b"), ids(child, true).stream().sorted().toList(), version + ": " + ids(child, true));
				assertFalse(ids(child, false).isEmpty(), version + ": the snapshot was generated on store");
				assertTrue(ids(child, false).contains("Child.b"), version + ": " + ids(child, false));
				assertEquals(List.of("Child"), paths(roots(driver, child)), version);
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void aConstraintOfAnotherModelKeepsThePathsOfItsBase() throws Exception {
		Path temp = Files.createTempDirectory("logical-editing-test");
		for (String version : VERSIONS) {
			Path dir = parentAndChild(version, temp.resolve(version), "constraint");
			FhirLogicalModelDriver driver = load(dir, version);
			try {
				IBaseResource child = find(driver, CHILD);
				assertEquals(List.of("Parent.a"), ids(child, true), version);
				assertTrue(ids(child, false).containsAll(List.of("Parent", "Parent.a")), version + ": " + ids(child, false));
			} finally {
				driver.dispose();
			}
		}
	}

	/** The finding of task 5.2, diagnosed: the snapshot generator keeps to the base for a constraint, which only a specialization may extend. */
	@Test
	public void onlyASpecializationCanAddAnElementThatItsBaseDoesNotHave() throws Exception {
		Path temp = Files.createTempDirectory("logical-editing-test");
		for (String version : VERSIONS) {
			Path constraint = parentAndChild(version, temp.resolve(version + "-constraint"), "constraint");
			FhirLogicalModelDriver driver = load(constraint, version);
			try {
				IBaseResource child = find(driver, CHILD);
				// a constraint adds an element of its own below the root of its base
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				authoring.setTarget(child);
				authoring.addChild("extra", "string", 0, "1");
				Path out = temp.resolve(version + "-constraint-out");
				Files.copy(constraint.resolve("StructureDefinition-Parent.json"), Files.createDirectories(out).resolve("StructureDefinition-Parent.json"));
				try (LogicalModelStoreTest.Records log = new LogicalModelStoreTest.Records()) {
					assertTrue(driver.store(out.toString()), version);
					assertTrue(log.text().contains("does not have [Parent.extra]") && log.text().contains("derivation=specialization"),
						version + ": the loss is reported, not silent: " + log.text());
				}
				FhirLogicalModelDriver reloaded = load(out, version);
				try {
					IBaseResource written = find(reloaded, CHILD);
					assertTrue(ids(written, true).contains("Parent.extra"), version + ": the differential keeps it: " + ids(written, true));
					assertFalse(ids(written, false).contains("Parent.extra"), version + ": the snapshot of a constraint does not: " + ids(written, false));
				} finally {
					reloaded.dispose();
				}
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void anElementAddedBelowAnElementOfTheSnapshotOfADerivedModelGoesIntoItsDifferential() throws Exception {
		Path temp = Files.createTempDirectory("logical-editing-test");
		for (String version : VERSIONS) {
			Path dir = parentAndChild(version, temp.resolve(version + "-in"), "specialization");
			FhirLogicalModelDriver driver = load(dir, version);
			try {
				IBaseResource child = find(driver, CHILD);
				IBase root = roots(driver, child).get(0);
				assertTrue(ids(child, false).contains("Child"), version + ": the root is an element of the snapshot");
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				authoring.setTarget(root);
				IBase c = authoring.addChild("c", "string", 0, "1");
				assertEquals("Child.c", path(c), version);
				assertTrue(ids(child, true).contains("Child.c"), version + ": the author's differential has it: " + ids(child, true));
				assertTrue(driver.isSnapshotStale(child), version + ": and the snapshot is stale");

				Path out = temp.resolve(version + "-out");
				Files.copy(dir.resolve("StructureDefinition-Parent.json"), Files.createDirectories(out).resolve("StructureDefinition-Parent.json"));
				assertTrue(driver.store(out.toString()), version);
				FhirLogicalModelDriver reloaded = load(out, version);
				try {
					IBaseResource written = find(reloaded, CHILD);
					assertTrue(ids(written, true).contains("Child.c"), version + ": differential: " + ids(written, true));
					assertTrue(ids(written, false).contains("Child.c"), version + ": snapshot regenerated: " + ids(written, false));
				} finally {
					reloaded.dispose();
				}
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void aNestedElementAddedBelowTheSnapshotOfADerivedModelGetsItsAncestorsInTheDifferential() throws Exception {
		Path temp = Files.createTempDirectory("logical-editing-test");
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				IBaseResource parent = authoring.createLogicalModel(PARENT, "Parent");
				authoring.setTarget(parent);
				IBase root = authoring.addRoot();
				authoring.setTarget(root);
				IBase address = authoring.addBackbone("address", 0, "1");
				authoring.setTarget(address);
				authoring.addChild("city", "string", 0, "1");
				IBaseResource child = authoring.createLogicalModel(CHILD, "Child");
				access(child).initDefinition(child, CHILD, "Child", CHILD, PARENT, "logical", "specialization");
				driver.invalidate();
				authoring.setTarget(child);
				authoring.addRoot();
				driver.store(temp.resolve(version).toString());
			} finally {
				driver.dispose();
			}
			FhirLogicalModelDriver loaded = load(temp.resolve(version), version);
			try {
				IBaseResource child = find(loaded, CHILD);
				IBase childAddress = findElementIn(child, "Child.address");
				assertNotNull(childAddress, version + ": the snapshot has the inherited element: " + ids(child, false));
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(loaded);
				authoring.setTarget(childAddress);
				authoring.addChild("zip", "string", 0, "1");
				assertTrue(ids(child, true).containsAll(List.of("Child.address", "Child.address.zip")), version + ": " + ids(child, true));
			} finally {
				loaded.dispose();
			}
		}
	}

	private static IBase findElementIn(IBaseResource sd, String id) {
		for (IBase e : access(sd).elements(sd, false)) if (id.equals(access(sd).id(e))) return e;
		return null;
	}

	// ---- trees ----

	@Test
	public void theTreeFollowsThePathsNotTheIds() throws Exception {
		Path temp = Files.createTempDirectory("logical-editing-test");
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				IBaseResource sd = (IBaseResource) driver.createInstance("LogicalModel");
				set(driver, sd, "url", "http://example.org/StructureDefinition/Odd");
				set(driver, sd, "name", "Odd");
				SdAccessHolder.addWithOddIds(driver, sd);
				driver.invalidate();
				assertEquals(List.of("Odd"), paths(roots(driver, sd)), version + ": ids e1, e2, e3 do not make three roots");
				IBase a = children(driver, roots(driver, sd).get(0)).get(0);
				assertEquals("Odd.a", path(a), version);
				assertEquals(List.of("Odd.a.b"), paths(children(driver, a)), version);
				String fsh = Files.readString(writeFsh(driver, temp.resolve(version)).resolve("Odd.fsh"));
				assertTrue(fsh.contains("* a 1..1 string") && fsh.contains("* a.b 1..1 string"), version + ": nested in FSH: " + fsh);
			} finally {
				driver.dispose();
			}
		}
	}

	private static Path writeFsh(FhirLogicalModelDriver driver, Path dir) {
		assertTrue(driver.storeFsh(dir.toString()));
		return dir;
	}

	/** Fills a definition by hand with element ids that are not the paths. */
	private static final class SdAccessHolder {
		static void addWithOddIds(FhirLogicalModelDriver driver, IBaseResource sd) {
			org.eclipse.epsilon.emc.fhir.conformance.SdAccess access = access(sd);
			String[][] elements = { { "e1", "Odd" }, { "e2", "Odd.a" }, { "e3", "Odd.a.b" } };
			for (String[] e : elements) {
				IBase element = access.addElement(sd, false, access.elements(sd, false).size(), e[0], e[1]);
				if (e[1].contains(".")) {
					access.setType(element, "string");
					access.setCardinality(element, 1, "1");
				}
			}
		}
	}

	@Test
	public void anElementWhoseParentIsMissingIsAChildOfItsNearestPresentAncestor() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				IBaseResource sd = (IBaseResource) driver.createInstance("LogicalModel");
				set(driver, sd, "url", "http://example.org/StructureDefinition/Gap");
				set(driver, sd, "name", "Gap");
				var access = access(sd);
				access.addElement(sd, false, 0, "Gap", "Gap");
				access.addElement(sd, false, 1, "Gap.a.b", "Gap.a.b");
				driver.invalidate();
				assertEquals(List.of("Gap"), paths(roots(driver, sd)), version + ": the documented rule of the computed tree");
				assertEquals(List.of("Gap.a.b"), paths(children(driver, roots(driver, sd).get(0))), version);
			} finally {
				driver.dispose();
			}
		}
	}

	// ---- source files ----

	@Test
	public void xmlStructureDefinitionsInTheDirectoryAreLoadedLikeJson() throws Exception {
		Path temp = Files.createTempDirectory("logical-editing-test");
		for (String version : VERSIONS) {
			Path jsonDir = copy(temp, version + "-json", "multi-root");
			FhirLogicalModelDriver fromJson = load(jsonDir, version);
			Path xmlDir = Files.createDirectories(temp.resolve(version + "-xml"));
			try {
				for (Object o : fromJson.getAllOfType("LogicalModel")) {
					IBaseResource sd = (IBaseResource) o;
					Files.writeString(xmlDir.resolve("StructureDefinition-" + access(sd).name(sd) + ".xml"),
						fromJson.getFhirContext().newXmlParser().encodeResourceToString(sd));
				}
				Files.writeString(xmlDir.resolve("notes.txt"), "not a resource");
				FhirLogicalModelDriver fromXml = load(xmlDir, version);
				try {
					IBaseResource json = single(fromJson);
					IBaseResource xml = single(fromXml);
					assertEquals(access(json).url(json), access(xml).url(xml), version);
					assertEquals(ids(json, false), ids(xml, false), version + ": the same elements");
					assertEquals(paths(roots(fromJson, json)), paths(roots(fromXml, xml)), version + ": and the same roots");
				} finally {
					fromXml.dispose();
				}
			} finally {
				fromJson.dispose();
			}
		}
	}

	@Test
	public void readOnLoadFalseReadsNothingEvenWithADirectory() throws Exception {
		Path temp = Files.createTempDirectory("logical-editing-test");
		for (String version : VERSIONS) {
			Path dir = copy(temp, version, "blood-pressure");
			FhirLogicalModelDriver driver = new FhirLogicalModelDriver();
			driver.setName("Target");
			driver.setFhirVersion(version);
			driver.setLogicalModelDirectory(dir.toString());
			driver.setReadOnLoad(false);
			driver.load();
			try {
				assertTrue(driver.getAllOfType("LogicalModel").isEmpty(), version + ": the directory is not read");
				assertEquals(dir.toString(), driver.getLogicalModelDirectory(), version + ": but it is where store() writes");
			} finally {
				driver.dispose();
			}
		}
	}
}
