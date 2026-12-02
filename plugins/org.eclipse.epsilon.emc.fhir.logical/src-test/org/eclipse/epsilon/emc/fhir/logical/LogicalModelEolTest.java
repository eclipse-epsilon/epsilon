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
import java.util.List;

import org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring;
import org.eclipse.epsilon.emc.fhir.conformance.ConformanceEngineContributor;
import org.eclipse.epsilon.emc.fhir.conformance.ConformanceOperationContributor;
import org.eclipse.epsilon.emc.fhir.conformance.ConformanceValidationContributor;
import org.eclipse.epsilon.eol.EolModule;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.Test;

/**
 * The logical driver driven from real EOL, the way the example ETL scripts use it: {@code new LogicalModel},
 * property assignments, the authoring operations of {@link LogicalModelAuthoring} and of the conformance
 * contributors registered next to it. The script of the DAK case reproduces the
 * {@code authored-dak} golden files byte for byte, for R4 and R5, which also shows that the operation
 * names of the two authoring contributors do not collide.
 */
public class LogicalModelEolTest {

	/** examples/logical-model-from-csv/dak-to-logical-model.etl, minus the CSV source. */
	private static final String DAK = """
		var lm = new Target!LogicalModel;
		lm.url = "http://example.org/StructureDefinition/Registration";
		lm.name = "Registration";
		lm.title = "Registration Data Dictionary";
		lm.status = "active";
		lm.description = "Logical model for the Registration activity.";
		lm.declareMappingIdentity("fhir", "http://hl7.org/fhir", "FHIR Resource Mapping");

		var root = lm.addRoot("Registration", 0, "*");
		root.definition = "Root element for Registration";

		var sex = root.addChild("sex", "CodeableConcept", 1, "1");
		sex.short = "Sex";
		sex.definition = "Administrative sex";
		sex.bindTo("http://example.org/ValueSet/sex", "required");
		sex.addMapping("fhir", "Patient.gender");

		var language = root.addChild("language", "CodeableConcept", 0, "*");
		language.short = "Language";
		language.bindTo("http://example.org/ValueSet/language", "preferred");

		var contact = root.addBackbone("contact", 0, "*");
		contact.short = "Contact";
		var phone = contact.addChild("phone", "string", 0, "1");
		phone.short = "Phone";
		phone.addMapping("fhir", "Patient.contact.telecom");
		return lm;
		""";

	private static Object run(FhirLogicalModelDriver driver, String program) throws Exception {
		EolModule module = new EolModule();
		module.parse(program);
		assertTrue(module.getParseProblems().isEmpty(), module.getParseProblems().toString());
		driver.setName("Target");
		module.getContext().getModelRepository().addModel(driver);
		module.getContext().getOperationContributorRegistry().add(new LogicalModelAuthoring());
		module.getContext().getOperationContributorRegistry().add(new ConformanceAuthoring());
		module.getContext().getOperationContributorRegistry().add(new ConformanceOperationContributor());
		module.getContext().getOperationContributorRegistry().add(new ConformanceEngineContributor());
		module.getContext().getOperationContributorRegistry().add(new ConformanceValidationContributor());
		return module.execute();
	}

	@Test
	public void theDakScriptReproducesTheGoldenFiles() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			Path out = Files.createDirectories(Path.of("target/test-output-eol", version));
			try (var files = Files.list(out)) {
				for (Path p : files.toList()) Files.delete(p);
			}
			try {
				assertNotNull(run(driver, DAK), version);
				assertTrue(driver.store(out.toString()));
				assertTrue(driver.storeFsh(out.toString()));
			} finally {
				driver.dispose();
			}
			GoldenSupport.assertMatchesGolden(GoldenSupport.EXPECTED.resolve("authored-dak").resolve(version), out, "eol " + version);
		}
	}

	/**
	 * Neither an authored model, nor the one stored from it and read back, is reported as an error by validate() (sdf-8b among
	 * them). Every element has a definition, which sdf-3 requires of a snapshot element and the DAK script leaves out for three.
	 */
	@Test
	public void authoredAndStoredModelsValidateWithoutErrors() throws Exception {
		String errors = "return lm.validate().select(i | i.severity = 'error').collect(i | i.message);";
		String dak = DAK.replace("language.short = \"Language\";", "language.short = \"Language\"; language.definition = \"Language\";")
			.replace("contact.short = \"Contact\";", "contact.short = \"Contact\"; contact.definition = \"Contact\";")
			.replace("phone.short = \"Phone\";", "phone.short = \"Phone\"; phone.definition = \"Phone\";");
		for (String version : VERSIONS) {
			Path out = Files.createTempDirectory("logical-validate-" + version);
			FhirLogicalModelDriver authored = emptyDriver(version);
			try {
				assertEquals(List.of(), List.copyOf((java.util.Collection<?>) run(authored, dak.replace("return lm;", errors))), version + ": authored");
				assertNotNull(run(authored, dak));
				assertTrue(authored.store(out.toString()));
			} finally {
				authored.dispose();
			}
			FhirLogicalModelDriver reread = load(out, version);
			try {
				assertEquals(List.of(), List.copyOf((java.util.Collection<?>) run(reread,
					"var lm = LogicalModel.all.first(); " + errors)), version + ": stored and read back");
			} finally {
				reread.dispose();
			}
		}
	}

	@Test
	public void typesQueriesAndNavigationFromEol() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = load(Path.of("resources/logical-models"), version);
			try {
				assertEquals(1, ((Number) run(driver, "return LogicalModel.all.size();")).intValue(), version);
				assertEquals(1, ((Number) run(driver, "return StructureDefinition.all.size();")).intValue(), version);
				assertEquals(7, ((Number) run(driver, "return ElementNode.all.size();")).intValue(), version);
				assertEquals(7, ((Number) run(driver, "return ElementDefinition.all.size();")).intValue(), version);
				assertEquals("BloodPressure", ((org.hl7.fhir.instance.model.api.IPrimitiveType<?>) run(driver, "return LogicalModel.all.first().name;")).getValueAsString(), version);
				assertEquals(1, ((Number) run(driver, "return LogicalModel.all.first().rootElements.size();")).intValue(), version);
				assertEquals(4, ((Number) run(driver, "return LogicalModel.all.first().rootElements.first().children.size();")).intValue(), version);
				assertEquals("BloodPressure", run(driver, "return LogicalModel.all.first().rootElements.first().name;"), version);
				assertEquals("systolic", run(driver, "return ElementNode.all.selectOne(e | e.path.value = 'BloodPressure.systolic').name;"), version);
				assertEquals(Boolean.TRUE, run(driver, "return ElementNode.all.selectOne(e | e.path.value = 'BloodPressure.device').isBackbone();"), version);
				assertEquals(Boolean.TRUE, run(driver, "return LogicalModel.all.first().isKindOf(StructureDefinition);"), version);
			} finally {
				driver.dispose();
			}
		}
	}

	/** How the creating operations are called from EOL: an operation needs a target, so there is no target-less call. */
	@Test
	public void creatingFromEolNeedsATargetOrTheNewKeyword() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				assertEquals("Q", ((org.hl7.fhir.instance.model.api.IPrimitiveType<?>)
					run(driver, "return 'x'.createLogicalModel('http://example.org/StructureDefinition/Q', 'Q').name;")).getValueAsString(), version + ": any string as target");
				assertEquals("R", ((org.hl7.fhir.instance.model.api.IPrimitiveType<?>)
					run(driver, "return 'http://example.org/StructureDefinition/R'.createLogicalModel('R').name;")).getValueAsString(), version + ": the url as target");
				assertEquals(2, ((Number) run(driver, "return LogicalModel.all.size();")).intValue(), version);
				Exception noTarget = assertThrows(Exception.class,
					() -> run(driver, "return createLogicalModel('http://example.org/StructureDefinition/S', 'S');"), version);
				assertTrue(String.valueOf(noTarget.getMessage()).contains("createLogicalModel"), version + ": " + noTarget);
				assertThrows(Exception.class, () -> run(driver, "return createInstance('ElementNode');"), version + ": createInstance is Java only");
				assertNotNull(run(driver, "return new Target!ElementNode;"), version + ": in EOL it is new Target!ElementNode");
			} finally {
				driver.dispose();
			}
		}
	}

	/** Scenario "Conformance operations apply" of logical-model-core: resolve(), snapshot() and validate() on a logical model. */
	@Test
	public void conformanceOperationsApplyToALogicalModel() throws Exception {
		Path temp = Files.createTempDirectory("logical-eol-conformance");
		for (String version : VERSIONS) {
			Path dir = Files.createDirectories(temp.resolve(version));
			for (String c : List.of("blood-pressure", "derived")) {
				try (var files = Files.list(GoldenSupport.CORPUS.resolve(c))) {
					for (Path f : files.toList()) Files.copy(f, dir.resolve(f.getFileName()));
				}
			}
			FhirLogicalModelDriver driver = load(dir, version);
			try {
				String derived = "var d = LogicalModel.all.selectOne(m | m.name.value = 'StrictBloodPressure'); ";
				// resolve(): the canonical of the base definition (a property of the model) and a plain url
				assertEquals("BloodPressure", ((org.hl7.fhir.instance.model.api.IPrimitiveType<?>)
					run(driver, derived + "return d.baseDefinition.resolve().name;")).getValueAsString(), version);
				assertEquals(Boolean.TRUE, run(driver, derived + "return d.baseDefinition.resolve().isKindOf(LogicalModel);"), version + ": a logical model");
				assertEquals(Boolean.TRUE, run(driver, "return 'http://example.org/StructureDefinition/BloodPressure'.resolve() = LogicalModel.all.selectOne(m | m.name.value = 'BloodPressure');"), version);
				assertNull(run(driver, "return 'http://example.org/StructureDefinition/Nothing'.resolve();"), version);
				// snapshot(): generated for the derived model, from the loaded base
				assertEquals(Boolean.TRUE, run(driver, derived + "return d.snapshot().element.size() >= 4;"), version);
				assertEquals(Boolean.TRUE, run(driver, derived + "d.snapshot(); return d.snapshot.element.exists(e | e.path.value = 'BloodPressure.diastolic');"), version + ": it is the model's snapshot afterwards");
				// validate(): a list of issues, and none of them an error for a well-formed model: its snapshot elements
				// carry a base (the element itself, for a model that is its own snapshot), so sdf-8b is not reported
				Object issues = run(driver, "return LogicalModel.all.selectOne(m | m.name.value = 'BloodPressure').validate();");
				assertInstanceOf(java.util.Collection.class, issues, version);
				assertEquals(0, ((Number) run(driver, "return LogicalModel.all.selectOne(m | m.name.value = 'BloodPressure').validate().select(i | i.severity = 'error').size();")).intValue(), version + ": " + issues);
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void noteProperties() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = load(GoldenSupport.CORPUS.resolve("note-extensions"), version);
			try {
				assertEquals("Purpose text on the root", run(driver, "return LogicalModel.all.first().purpose;"), version);
				assertEquals("Considerations text on the root", run(driver, "return LogicalModel.all.first().rootElements.first().comment;"), version);
				assertEquals("Misuse text on a child", run(driver, "return ElementNode.all.selectOne(e | e.path.value = 'NoteBearer.item').misuse;"), version);
				run(driver, "var m = LogicalModel.all.first(); m.purpose = 'changed'; m.rootElements.first().misuse = 'new misuse';");
				assertEquals("changed", run(driver, "return LogicalModel.all.first().purpose;"), version);
				assertEquals("new misuse", run(driver, "return LogicalModel.all.first().misuse;"), version);
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void logimomoStyleRootAndNotes() throws Exception {
		// adl2fhir.etl: the root created, purpose/comment assigned, misuse as a note (was addMapping("note:misuse", ...))
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			Path out = Files.createDirectories(Path.of("target/test-output-eol-logimomo", version));
			try {
				run(driver, """
					var lm = new Target!LogicalModel;
					lm.url = "https://jgsuess.dev/fhir/logical-models/Encounter";
					lm.name = "Encounter";
					lm.title = "Encounter";
					lm.status = "active";
					var root = lm.addRoot("Encounter", 0, "*");
					root.short = "Encounter";
					root.mustSupport = true;
					lm.purpose = "Record an encounter";
					root.comment = "Use for every contact";
					root.misuse = "Do not use for admin only events";
					var items = root.addBackbone("Items", 0, "1");
					items.addChild("Reason", "CodeableConcept", 0, "*");
					""");
				assertTrue(driver.store(out.toString()));
			} finally {
				driver.dispose();
			}
			FhirLogicalModelDriver reloaded = load(out, version);
			try {
				IBaseResource sd = single(reloaded);
				assertEquals("Record an encounter", get(reloaded, sd, "purpose"), version);
				assertEquals("Do not use for admin only events", get(reloaded, sd, "misuse"), version);
				assertEquals("Use for every contact", get(reloaded, roots(reloaded, sd).get(0), "considerations"), version);
				assertEquals(List.of("Encounter.Items"), paths(children(reloaded, roots(reloaded, sd).get(0))), version);
			} finally {
				reloaded.dispose();
			}
		}
	}
}
