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

import java.io.File;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

import org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ca.uhn.fhir.context.FhirContext;

/**
 * Tests for the FHIR Logical Model EMC driver: a configuration of the conformance model holding
 * HAPI {@code kind=logical} StructureDefinitions (fold-in group 2).
 */
public class FhirLogicalModelDriverTest {

	private FhirLogicalModelDriver model;
	private static final String RESOURCES_DIR = "resources/logical-models";

	@BeforeEach
	public void setUp() throws Exception {
		model = load(Path.of(RESOURCES_DIR), "R4");
	}

	@AfterEach
	public void tearDown() {
		if (model != null) model.dispose();
	}

	@Test
	public void testIsAConformanceModelHoldingHapiObjects() throws Exception {
		assertInstanceOf(FhirConformanceModel.class, model);
		Object sd = model.getAllOfType("LogicalModel").iterator().next();
		assertInstanceOf(org.hl7.fhir.r4.model.StructureDefinition.class, sd);
		for (Object e : model.getAllOfType("ElementNode")) assertInstanceOf(org.hl7.fhir.r4.model.ElementDefinition.class, e);
	}

	@Test
	public void testHasType() {
		assertTrue(model.hasType("LogicalModel"));
		assertTrue(model.hasType("ElementNode"));
		assertTrue(model.hasType("StructureDefinition"));
		assertTrue(model.hasType("ElementDefinition"));
		assertFalse(model.hasType("TypeRef"), "TypeRef is dropped without alias: element.type");
		assertFalse(model.hasType("BindingRef"), "BindingRef is dropped without alias: element.binding");
		assertFalse(model.hasType("MappingDeclaration"), "MappingDeclaration is dropped without alias: sd.mapping");
		assertTrue(model.hasType("Patient"), "the conformance model knows the HAPI resource types");
	}

	@Test
	public void testLoadLogicalModel() throws Exception {
		Collection<?> models = model.getAllOfType("LogicalModel");
		assertEquals(1, models.size());

		IBaseResource lm = (IBaseResource) models.iterator().next();
		assertEquals("BloodPressure", access(lm).name(lm));
		assertEquals("http://example.org/StructureDefinition/BloodPressure", access(lm).url(lm));
		assertEquals("Blood Pressure Logical Model", access(lm).title(lm));
	}

	@Test
	public void testOnlyLogicalDefinitionsAreLoaded() throws Exception {
		for (String version : VERSIONS) onlyLogicalDefinitionsAreLoaded(version);
	}

	private void onlyLogicalDefinitionsAreLoaded(String version) throws Exception {
		Path dir = java.nio.file.Files.createTempDirectory(Path.of("target"), "mixed-kinds");
		for (String kind : List.of("resource", "logical", "complex-type")) {
			String json = "{\"resourceType\":\"StructureDefinition\",\"url\":\"http://example.org/StructureDefinition/K" + kind.length()
					+ "\",\"name\":\"K" + kind.length() + "\",\"status\":\"draft\",\"kind\":\"" + kind + "\",\"abstract\":false,\"type\":\"K"
					+ kind.length() + "\",\"snapshot\":{\"element\":[{\"id\":\"K" + kind.length() + "\",\"path\":\"K" + kind.length() + "\"}]}}";
			java.nio.file.Files.writeString(dir.resolve(kind + ".json"), json);
		}
		java.nio.file.Files.writeString(dir.resolve("patient.json"), "{\"resourceType\":\"Patient\",\"id\":\"p\"}");
		java.nio.file.Files.writeString(dir.resolve("broken.json"), "{\"resourceType\":\"StructureDefinition\", this is not json");
		FhirLogicalModelDriver driver = load(dir, version);
		try {
			assertEquals(1, driver.getAllOfType("LogicalModel").size());
			IBaseResource only = single(driver);
			assertEquals("K7", access(only).name(only));
			assertEquals(1, driver.allContents().size(), "only the logical StructureDefinition enters the model; the broken file is skipped");
			assertEquals(1, driver.getAllOfType("ElementNode").size());
		} finally {
			driver.dispose();
		}
	}

	@Test
	public void testMissingDirectoryGivesAnEmptyModel() throws Exception {
		FhirLogicalModelDriver driver = load(Path.of("target/does-not-exist-" + System.nanoTime()), "R4");
		try {
			assertTrue(driver.getAllOfType("LogicalModel").isEmpty());
		} finally {
			driver.dispose();
		}
	}

	@Test
	public void testElementTree() throws Exception {
		IBaseResource lm = single(model);
		assertEquals(1, roots(model, lm).size());

		IBase root = roots(model, lm).get(0);
		assertEquals("BloodPressure", path(root));
		assertEquals(4, children(model, root).size());
	}

	@Test
	public void testElementProperties() throws Exception {
		IBase systolic = findElement(model, "BloodPressure.systolic");
		assertNotNull(systolic);
		assertEquals(1, view(systolic).min());
		assertEquals("1", view(systolic).max());
		assertEquals("Systolic", view(systolic).shortText());
	}

	@Test
	public void testTypes() throws Exception {
		IBase systolic = findElement(model, "BloodPressure.systolic");
		assertEquals(List.of("Quantity"), view(systolic).typeCodes());
	}

	@Test
	public void testBinding() throws Exception {
		IBase position = findElement(model, "BloodPressure.position");
		assertNotNull(position);
		assertEquals("http://example.org/ValueSet/body-position", view(position).bindingValueSet());
	}

	@Test
	public void testBackboneElement() throws Exception {
		IBase device = findElement(model, "BloodPressure.device");
		assertNotNull(device);
		assertTrue(model.isBackbone(device));
		assertEquals(2, children(model, device).size());
		assertFalse(model.isBackbone(findElement(model, "BloodPressure.systolic")));
	}

	@Test
	public void testMappingDeclarations() throws Exception {
		IBaseResource lm = single(model);
		var declarations = access(lm).mappings(lm);
		assertEquals(1, declarations.size());
		assertEquals("fhir", declarations.get(0).identity());
	}

	@Test
	public void testElementMappings() throws Exception {
		IBase systolic = findElement(model, "BloodPressure.systolic");
		var mappings = view(systolic).mappings();
		assertEquals(1, mappings.size());
		assertEquals("fhir", mappings.get(0).identity());
		assertEquals("Observation.component.valueQuantity", mappings.get(0).map());
	}

	@Test
	public void testFshSerialization() throws Exception {
		File tempDir = new File("target/test-output-fsh");
		tempDir.mkdirs();
		assertTrue(model.storeFsh(tempDir.getAbsolutePath()));

		File fshFile = new File(tempDir, "BloodPressure.fsh");
		assertTrue(fshFile.exists());

		String fsh = new String(java.nio.file.Files.readAllBytes(fshFile.toPath()));
		assertTrue(fsh.contains("Logical: BloodPressure"));
		assertTrue(fsh.contains("systolic"));
		assertTrue(fsh.contains("diastolic"));
		assertTrue(fsh.contains("1..1 Quantity"));
		assertTrue(fsh.contains("from http://example.org/ValueSet/body-position (required)"));
		assertTrue(fsh.contains("Mapping:"));
		assertTrue(fsh.contains("Observation.component.valueQuantity"));
	}

	@Test
	public void testFshSerializationWithFlatSiblingRoots() throws Exception {
		// tadpole's uml2logical.etl emits each state/transition as its own root —
		// no single wrapper root named after the model, unlike BloodPressure's
		// fixture (one root literally named "BloodPressure"). Guards against a
		// real regression found this way: toFsh() used to unconditionally skip
		// straight to roots' children, so a model shaped like this printed
		// nothing but its mappings — every element silently vanished from the
		// FSH output.
		FhirLogicalModelDriver target = emptyDriver("R4");
		try {
			var lm = (org.hl7.fhir.r4.model.StructureDefinition) target.createInstance("LogicalModel");
			lm.setUrl("http://test.org/FlatMachine");
			lm.setName("FlatMachine");

			LogicalModelAuthoring authoring = new LogicalModelAuthoring(target);
			authoring.setTarget(lm);
			authoring.addChild("draft", "string", 0, "1");
			authoring.addChild("active", "string", 0, "1");

			File tempDir = new File("target/test-output-fsh-flat-roots");
			tempDir.mkdirs();
			assertTrue(target.storeFsh(tempDir.getAbsolutePath()));

			File fshFile = new File(tempDir, "FlatMachine.fsh");
			assertTrue(fshFile.exists());
			String fsh = new String(java.nio.file.Files.readAllBytes(fshFile.toPath()));
			assertTrue(fsh.contains("* draft"), "expected a 'draft' element line, got:\n" + fsh);
			assertTrue(fsh.contains("* active"), "expected an 'active' element line, got:\n" + fsh);
		} finally {
			target.dispose();
		}
	}

	@Test
	public void testAuthoringStoreFsh() throws Exception {
		// Unit-level only: constructs the contributor and sets its target directly,
		// bypassing OperationContributorRegistry entirely. Does NOT prove this is
		// reachable from an actual EOL/ETL script — it isn't, under the headless
		// org.eclipse.epsilon.workflow Ant tasks (epsilon.eol/epsilon.etl) unless
		// FhirOperationContributors is installed; see LogicalModelAuthoring.storeFsh's
		// own javadoc, and FshExportCli for the headless-safe entry point.
		IBaseResource lm = single(model);
		File tempDir = new File("target/test-output-fsh-contributor");
		tempDir.mkdirs();

		LogicalModelAuthoring contributor = new LogicalModelAuthoring(model);
		contributor.setTarget(lm);
		contributor.storeFsh(tempDir.getAbsolutePath());

		File fshFile = new File(tempDir, "BloodPressure.fsh");
		assertTrue(fshFile.exists());
		String fsh = new String(java.nio.file.Files.readAllBytes(fshFile.toPath()));
		assertTrue(fsh.contains("Logical: BloodPressure"));
	}

	@Test
	public void testRoundTrip() throws Exception {
		File tempDir = new File("target/test-output-logical");
		tempDir.mkdirs();
		assertTrue(model.store(tempDir.getAbsolutePath()));

		File outputFile = new File(tempDir, "StructureDefinition-BloodPressure.json");
		assertTrue(outputFile.exists());
		assertTrue(outputFile.length() > 100);

		FhirLogicalModelDriver reloaded = load(tempDir.toPath(), "R4");
		try {
			IBaseResource rlm = single(reloaded);
			assertEquals("BloodPressure", access(rlm).name(rlm));
		} finally {
			reloaded.dispose();
		}
	}

	@Test
	public void testStoreProducesGenuineR4Json() throws Exception {
		// model (from setUp) is configured with fhirVersion=R4 (the default). Verify the
		// stored output is actually R4-shaped, not silently R5 — independent of the driver's
		// own reload path, which would happily "round-trip" even a wrong-but-consistent version.
		File tempDir = new File("target/test-output-r4-genuine");
		tempDir.mkdirs();
		assertTrue(model.store(tempDir.getAbsolutePath()));

		File outputFile = new File(tempDir, "StructureDefinition-BloodPressure.json");
		assertTrue(outputFile.exists());

		Object parsed;
		try (var reader = new java.io.FileReader(outputFile)) {
			parsed = FhirContext.forR4().newJsonParser().parseResource(reader);
		}
		assertTrue(parsed instanceof org.hl7.fhir.r4.model.StructureDefinition,
				"Expected genuine R4 StructureDefinition, got " + parsed.getClass());

		var sd = (org.hl7.fhir.r4.model.StructureDefinition) parsed;
		assertEquals("BloodPressure", sd.getName());
		assertEquals("logical", sd.getKind().toCode());
		assertTrue(sd.getSnapshot().getElement().size() >= 4);
		assertEquals(sd.getSnapshot().getElement().size(), sd.getDifferential().getElement().size());
	}

	@Test
	public void testLoadAndStoreExplicitR5() throws Exception {
		// Same fixture directory as the R4-default tests, but with fhirVersion explicitly
		// set to R5 — the model holds R5 objects natively, nothing goes through R4 or a pivot.
		FhirLogicalModelDriver r5Model = load(Path.of(RESOURCES_DIR), "R5");
		try {
			Collection<?> models = r5Model.getAllOfType("LogicalModel");
			assertEquals(1, models.size());
			Object lm = models.iterator().next();
			assertInstanceOf(org.hl7.fhir.r5.model.StructureDefinition.class, lm);
			assertEquals("BloodPressure", ((org.hl7.fhir.r5.model.StructureDefinition) lm).getName());

			File tempDir = new File("target/test-output-r5-genuine");
			tempDir.mkdirs();
			assertTrue(r5Model.store(tempDir.getAbsolutePath()));

			File outputFile = new File(tempDir, "StructureDefinition-BloodPressure.json");
			assertTrue(outputFile.exists());

			Object parsed;
			try (var reader = new java.io.FileReader(outputFile)) {
				parsed = FhirContext.forR5().newJsonParser().parseResource(reader);
			}
			assertTrue(parsed instanceof org.hl7.fhir.r5.model.StructureDefinition,
					"Expected genuine R5 StructureDefinition, got " + parsed.getClass());
		} finally {
			r5Model.dispose();
		}
	}

	@Test
	public void testAnyVersionOtherThanR5IsR4() throws Exception {
		FhirLogicalModelDriver driver = new FhirLogicalModelDriver();
		driver.setName("V");
		driver.setFhirVersion("R3");
		driver.setReadOnLoad(false);
		driver.load();
		try {
			assertEquals("R4", driver.getFhirVersion());
		} finally {
			driver.dispose();
		}
	}

	@Test
	public void testRoundTripWithMultipleModelNamePrefixedRootElements() throws Exception {
		// Reproduces a real bug (fhir-emc#3): a schema with MULTIPLE root
		// elements, each path prefixed with the LogicalModel's own name (e.g.
		// tadpole's state-machine schema: "TaskLifecycle.init",
		// "TaskLifecycle.cancel"), used to have every one of those roots
		// silently dropped on reload — the root/child split assumed any path
		// containing a dot must have a real parent, but "TaskLifecycle" (the
		// truncated prefix) was never itself an element. This fixture also
		// includes a genuine nested child under one of the roots, to prove real
		// parent/child resolution still works alongside the fix, not just that
		// everything falls back to being a root.
		FhirLogicalModelDriver source = emptyDriver("R4");
		File tempDir = new File("target/test-output-multiroot");
		tempDir.mkdirs();
		try {
			var lm = (org.hl7.fhir.r4.model.StructureDefinition) source.createInstance("LogicalModel");
			lm.setUrl("http://test.org/MultiRoot");
			lm.setName("MultiRoot");

			LogicalModelAuthoring authoring = new LogicalModelAuthoring(source);
			authoring.setTarget(lm);
			authoring.addChild("stateA", "string", 0, "1");
			IBase compositeB = authoring.addBackbone("compositeB", 0, "1");
			authoring.setTarget(compositeB);
			authoring.addChild("child1", "string", 0, "1");
			assertTrue(source.store(tempDir.getAbsolutePath()));
		} finally {
			source.dispose();
		}

		FhirLogicalModelDriver reloaded = load(tempDir.toPath(), "R4");
		try {
			IBaseResource rlm = single(reloaded);
			assertEquals("MultiRoot", access(rlm).name(rlm));
			assertEquals(2, roots(reloaded, rlm).size(),
					"Both model-name-prefixed root elements must survive reload, not be silently dropped");

			IBase reloadedStateA = findElement(reloaded, "MultiRoot.stateA");
			assertNotNull(reloadedStateA);
			assertEquals(0, children(reloaded, reloadedStateA).size());

			IBase reloadedCompositeB = findElement(reloaded, "MultiRoot.compositeB");
			assertNotNull(reloadedCompositeB);
			assertEquals(1, children(reloaded, reloadedCompositeB).size(),
					"compositeB's genuine child must still be attached as a child, not dropped or promoted to root");
			assertEquals("MultiRoot.compositeB.child1", path(children(reloaded, reloadedCompositeB).get(0)));
		} finally {
			reloaded.dispose();
		}
	}
}
