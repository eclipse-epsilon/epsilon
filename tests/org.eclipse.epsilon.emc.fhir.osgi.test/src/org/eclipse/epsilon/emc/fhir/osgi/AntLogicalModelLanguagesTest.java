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
package org.eclipse.epsilon.emc.fhir.osgi;

import static org.eclipse.epsilon.emc.fhir.osgi.AntSupport.run;
import static org.eclipse.epsilon.emc.fhir.osgi.ConformanceOsgiFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A logical model in the Epsilon language tasks of the headless Ant runner, inside Equinox with the bundles as
 * packaged (scenarios "Use as ETL target", "Use in EGL for FSH generation" and "Use in EVL for validation" of
 * {@code logical-model-ant-tasks}): an {@code epsilon.etl} that builds a logical model from another one with the authoring
 * operations, {@code epsilon.storeModel}, and the EGL template and EVL constraints of
 * {@code examples/logical-model-from-csv} (the files themselves, not copies) on the result. The example's own ETL
 * scripts read CSV, whose driver is not in this runtime, so the ETL here is the same kind of script over a logical model.
 */
public class AntLogicalModelLanguagesTest {

	/** The documented headless preamble (see FhirOperationContributors). */
	private static final String INSTALL = "new Native(\"org.eclipse.epsilon.emc.fhir.FhirOperationContributors\").install();";

	/** A model with one coded element that has its binding, and a string. */
	private static final String REGISTRATION = """
		{"resourceType":"StructureDefinition","url":"http://example.org/StructureDefinition/Registration","name":"Registration",
		 "title":"Registration","description":"Registration data","status":"active","kind":"logical","abstract":false,
		 "type":"http://example.org/StructureDefinition/Registration",
		 "baseDefinition":"http://hl7.org/fhir/StructureDefinition/Base","derivation":"specialization",
		 "snapshot":{"element":[
		  {"id":"Registration","path":"Registration","min":0,"max":"*"},
		  {"id":"Registration.sex","path":"Registration.sex","short":"Sex","min":1,"max":"1","type":[{"code":"CodeableConcept"}],
		   "binding":{"strength":"required","valueSet":"http://example.org/ValueSet/sex"},
		   "mapping":[{"identity":"fhir","map":"Patient.gender"}]},
		  {"id":"Registration.nickname","path":"Registration.nickname","min":0,"max":"1","type":[{"code":"string"}]}]}}
		""";

	/** The same, with a coded element that has no binding (which the example's EVL constraint CodedElementHasBinding reports). */
	private static final String UNBOUND = REGISTRATION
		.replace("Registration\"", "Unbound\"").replace("Registration.", "Unbound.")
		.replace("StructureDefinition/Registration", "StructureDefinition/Unbound")
		.replace("\"binding\":{\"strength\":\"required\",\"valueSet\":\"http://example.org/ValueSet/sex\"},", "");

	private Path dir;

	@BeforeEach
	public void setUp() throws Exception {
		dir = tempDir();
		Files.createDirectories(dir.resolve("in"));
		Files.writeString(dir.resolve("in/Registration.json"), REGISTRATION);
		Files.createDirectories(dir.resolve("bad"));
		Files.writeString(dir.resolve("bad/Unbound.json"), UNBOUND);
	}

	@AfterEach
	public void tearDown() throws Exception {
		delete(dir);
	}

	private String out(String file) throws Exception {
		return Files.readString(dir.resolve(file)).trim();
	}

	/** A file of the example, which this test runs as it is. */
	private static Path example(String file) {
		for (String base : new String[] { System.getProperty("basedir"), System.getProperty("user.dir") }) {
			if (base == null) continue;
			Path candidate = Path.of(base).resolve("resources/logical-model-from-csv").resolve(file).normalize();
			if (Files.exists(candidate)) return candidate;
		}
		throw new AssertionError("resources/logical-model-from-csv/" + file + " not found from basedir " + System.getProperty("basedir")
			+ " or user.dir " + System.getProperty("user.dir"));
	}

	private void etlEglEvl() throws Exception {
		Files.writeString(dir.resolve("copy.etl"), """
			pre { %s }
			rule Copy transform s : Source!LogicalModel to t : Target!LogicalModel {
				t.url = s.getUrl() + "Copy";
				t.name = s.getName() + "Copy";
				t.title = s.getTitle() + " copy";
				t.description = s.getDescription();
				t.status = "active";
				t.declareMappingIdentity("fhir", "http://hl7.org/fhir", "FHIR Resource Mapping");
				var root = t.addRoot(t.getName(), 0, "*");
				for (c in s.rootElements.first().children) {
					var e = root.addChild(c.name, c.getType().first().getCode(), c.getMin(), c.getMax());
					if (c.hasBinding()) e.bindTo(c.getBinding().getValueSet(), c.getBinding().getStrength().toCode());
					for (m in c.getMapping()) e.addMapping(m.getIdentity(), m.getMap());
				}
			}
			post { ("copied " + Target!LogicalModel.all.size() + " model(s) with " + Target!ElementNode.all.size() + " elements").println(); }
			""".formatted(INSTALL));
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="S" type="FHIRLogicalModel">
					<parameter name="logicalModelDirectory" value="${dir}/in"/>
					<parameter name="fhirVersion" value="R4"/>
				</epsilon.loadModel>
				<epsilon.loadModel name="T" type="FHIRLogicalModel">
					<parameter name="readOnLoad" value="false"/>
					<parameter name="fhirVersion" value="R4"/>
					<parameter name="logicalModelDirectory" value="${dir}/out"/>
				</epsilon.loadModel>
				<epsilon.etl src="${dir}/copy.etl">
					<model ref="S" as="Source"/>
					<model ref="T" as="Target"/>
				</epsilon.etl>
				<epsilon.storeModel model="T"/>
				<mkdir dir="${dir}/fsh"/>
				<epsilon.egl src="%s" target="fsh/models.fsh">
					<model ref="T"/>
				</epsilon.egl>
				<epsilon.evl src="%s" failOnErrors="true">
					<model ref="T"/>
				</epsilon.evl>
				<epsilon.disposeModels/>
			</target></project>
			""".formatted(example("logical-model-to-fsh.egl"), example("validate-logical-model.evl")));
	}

	@Test
	public void etlBuildsALogicalModelThatIsStoredGeneratedAsFshAndValidated() throws Exception {
		etlEglEvl();
		String json = Files.readString(dir.resolve("out/StructureDefinition-RegistrationCopy.json"));
		assertTrue(json.contains("\"kind\": \"logical\"") && json.contains("Registration.sex".replace("Registration", "RegistrationCopy")), "the ETL target is stored: " + json);
		assertTrue(json.contains("http://example.org/ValueSet/sex") && json.contains("Patient.gender"), "binding and mapping were authored by the ETL");
		String fsh = out("fsh/models.fsh");
		assertTrue(fsh.contains("Logical: RegistrationCopy"), "EGL iterates LogicalModel.allInstances(): " + fsh);
		assertTrue(fsh.contains("* sex 1..1 CodeableConcept"), fsh);
		assertTrue(fsh.contains("* sex from http://example.org/ValueSet/sex (required)"), fsh);
		assertTrue(fsh.contains("* nickname 0..1 string"), fsh);
		// reaching here, the EVL (failOnErrors) passed: its constraints ran on a model that satisfies them
	}

	@Test
	public void evlConstraintsRunAgainstTheElementNodesOfALogicalModel() throws Exception {
		CoreException failure = assertThrows(CoreException.class, () -> run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="B" type="FHIRLogicalModel">
					<parameter name="logicalModelDirectory" value="${dir}/bad"/>
					<parameter name="fhirVersion" value="R4"/>
				</epsilon.loadModel>
				<epsilon.evl src="%s" failOnErrors="true">
					<model ref="B"/>
				</epsilon.evl>
				<epsilon.disposeModels/>
			</target></project>
			""".formatted(example("validate-logical-model.evl"))),
			"the coded element without a binding is an unsatisfied constraint of the example's EVL");
		// the model declares no mapping identity (HasMappingDeclaration) and its coded element has no binding (CodedElementHasBinding)
		assertTrue(String.valueOf(failure.getMessage()).contains("2 error(s)"), failure.getMessage());
	}
}
