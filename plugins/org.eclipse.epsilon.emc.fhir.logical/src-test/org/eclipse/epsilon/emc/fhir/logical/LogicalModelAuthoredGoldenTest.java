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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.Test;

/**
 * Golden tests (fold-in task 1.1, ported in 3.5) for models built through the authoring surface the
 * way the examples' ETL scripts build them: a StructureDefinition created through the driver, its
 * properties assigned the way EOL assigns them, and the operations of {@link LogicalModelAuthoring}
 * ({@code addRoot}, {@code addChild}, {@code addBackbone}, {@code declareMappingIdentity}) and of the
 * shared conformance surface ({@code bindTo}, {@code addMapping}, {@code addElement}). The expected files are
 * those recorded before the fold-in, for R4 and R5.
 */
public class LogicalModelAuthoredGoldenTest {

	@Test
	public void ddlStyleModel() throws IOException {
		// examples/logical-model-from-csv/ddl-to-logical-model.etl: root, columns via
		// addChild, a DDL mapping on every column.
		check("authored-ddl", (driver, authoring) -> {
			IBaseResource model = newModel(driver, "http://example.org/StructureDefinition/Patient", "Patient");
			set(driver, model, "title", "Patient (from DDL)");
			set(driver, model, "status", "active");
			set(driver, model, "description", "Logical model generated from relational table: patient");
			authoring.setTarget(model);
			authoring.declareMappingIdentity("ddl", "urn:ddl:schema", "Source DDL Schema");

			IBase root = authoring.addRoot("Patient", 0, "*");

			set(driver, column(driver, authoring, root, "patient_id", "integer", 1, "patient.patient_id : INTEGER"), "short", "Primary key");
			column(driver, authoring, root, "family_name", "string", 1, "patient.family_name : VARCHAR(100)");
			column(driver, authoring, root, "birth_date", "date", 0, "patient.birth_date : DATE");
			column(driver, authoring, root, "gp_id", "Reference", 0, "patient.gp_id : INTEGER");
		});
	}

	@Test
	public void dakStyleModelWithBindingsAndBackbone() throws IOException {
		// examples/logical-model-from-csv/dak-to-logical-model.etl: root definition, short/definition on
		// children, bindTo, FHIR mappings; plus a backbone with children.
		check("authored-dak", (driver, authoring) -> {
			IBaseResource model = newModel(driver, "http://example.org/StructureDefinition/Registration", "Registration");
			set(driver, model, "title", "Registration Data Dictionary");
			set(driver, model, "status", "active");
			set(driver, model, "description", "Logical model for the Registration activity.");
			authoring.setTarget(model);
			authoring.declareMappingIdentity("fhir", "http://hl7.org/fhir", "FHIR Resource Mapping");

			IBase root = authoring.addRoot("Registration", 0, "*");
			set(driver, root, "definition", "Root element for Registration");

			authoring.setTarget(root);
			IBase sex = authoring.addChild("sex", "CodeableConcept", 1, "1");
			set(driver, sex, "short", "Sex");
			set(driver, sex, "definition", "Administrative sex");
			bind(driver, sex, "http://example.org/ValueSet/sex", "required");
			mapping(driver, sex, "fhir", "Patient.gender");

			authoring.setTarget(root);
			IBase language = authoring.addChild("language", "CodeableConcept", 0, "*");
			set(driver, language, "short", "Language");
			bind(driver, language, "http://example.org/ValueSet/language", "preferred");

			authoring.setTarget(root);
			IBase contact = authoring.addBackbone("contact", 0, "*");
			set(driver, contact, "short", "Contact");
			authoring.setTarget(contact);
			IBase phone = authoring.addChild("phone", "string", 0, "1");
			set(driver, phone, "short", "Phone");
			mapping(driver, phone, "fhir", "Patient.contact.telecom");
		});
	}

	@Test
	public void multiRootStateMachineModel() throws IOException {
		// tadpole's uml2logical.etl: every state and transition is a root with a model-name prefix,
		// composite state children added with explicit paths, a mapping used as a reference.
		check("authored-multi-root", (driver, authoring) -> {
			IBaseResource model = newModel(driver, "https://tadpole.aehrc.csiro.au/fhir/logical-models/Machine", "Machine");
			set(driver, model, "status", "draft");
			authoring.setTarget(model);
			authoring.declareMappingIdentity("tadpole-transition-ref", null, "Tadpole transition source/target reference");

			IBase init = explicit(driver, model, "Machine.init", 0, "1");
			IBase composite = explicit(driver, model, "Machine.busy", 0, "1");
			explicit(driver, model, "Machine.busy.working", 0, "1");

			IBase go = explicit(driver, model, "Machine.go", 1, "1");
			mapping(driver, go, "tadpole-transition-ref", "source:" + path(init));
			mapping(driver, go, "tadpole-transition-ref", "target:" + path(composite));
		});
	}

	@Test
	public void authoringBehaviourPinned() throws Exception {
		// Three behaviours of the authoring that the fold-in is documented to change or keep
		// (design.md notes on stage 2); pinned here so any change is noticed. Two of them are
		// the improvements the design announces, and differ from what the Ecore driver did.
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				IBaseResource model = newModel(driver, "http://example.org/StructureDefinition/Probe", "Probe");
				authoring.setTarget(model);
				IBase root = authoring.addRoot();
				authoring.setTarget(root);

				// a duplicate child name used to be silently accepted (two children, one name); it is an error now
				IBase e = authoring.addChild("dup", "string", 0, "1");
				assertThrows(IllegalArgumentException.class, () -> authoring.addChild("dup", "string", 0, "1"), version);
				assertEquals(1, children(driver, root).size(), version);

				// an unknown binding strength used to become 'required' silently (the EMF enum default); it is an error now
				org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring conformance = new org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring(driver);
				conformance.setTarget(e);
				assertThrows(IllegalArgumentException.class, () -> conformance.bindTo("http://example.org/ValueSet/x", "bogus"), version);
				assertNull(view(e).bindingValueSet(), version);

				// addChild sets the path from the parent's path
				assertEquals("Probe.dup", path(e));
			} finally {
				driver.dispose();
			}
		}
	}

	// --- helpers ---

	@FunctionalInterface
	private interface Builder {
		void build(FhirLogicalModelDriver driver, LogicalModelAuthoring authoring) throws Exception;
	}

	private void check(String caseName, Builder builder) throws IOException {
		for (String version : VERSIONS) {
			Path out = Files.createDirectories(Path.of("target/test-output-golden", caseName, version));
			try (Stream<Path> s = Files.list(out)) {
				for (Path p : s.toList()) Files.delete(p);
			}
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				builder.build(driver, new LogicalModelAuthoring(driver));
				assertTrue(driver.store(out.toString()));
				assertTrue(driver.storeFsh(out.toString()));
			} catch (Exception e) {
				throw new AssertionError(caseName + " " + version + ": " + e, e);
			} finally {
				driver.dispose();
			}
			GoldenSupport.assertMatchesGolden(GoldenSupport.EXPECTED.resolve(caseName).resolve(version), out,
					caseName + " " + version);
		}
	}

	private static IBaseResource newModel(FhirLogicalModelDriver driver, String url, String name) throws Exception {
		IBaseResource model = (IBaseResource) driver.createInstance("LogicalModel");
		set(driver, model, "url", url);
		set(driver, model, "name", name);
		return model;
	}

	private static void bind(FhirLogicalModelDriver driver, IBase element, String valueSet, String strength) {
		var conformance = new org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring(driver);
		conformance.setTarget(element);
		conformance.bindTo(valueSet, strength);
	}

	private static void mapping(FhirLogicalModelDriver driver, IBase element, String identity, String map) {
		var conformance = new org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring(driver);
		conformance.setTarget(element);
		conformance.addMapping(identity, map);
	}

	/** A child with a DDL mapping, the way ddl-to-logical-model.etl does it. */
	private static IBase column(FhirLogicalModelDriver driver, LogicalModelAuthoring authoring, IBase root, String name, String type, int min, String ddl) {
		authoring.setTarget(root);
		IBase element = authoring.addChild(name, type, min, "1");
		mapping(driver, element, "ddl", ddl);
		return element;
	}

	/** An element with an explicit path, as tadpole's ETL adds the roots of a multi-root model. */
	private static IBase explicit(FhirLogicalModelDriver driver, IBaseResource model, String path, int min, String max) {
		var conformance = new org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring(driver);
		conformance.setTarget(model);
		IBase element = conformance.addElement(path);
		conformance.setTarget(element);
		conformance.constrain(min, max);
		return element;
	}
}
