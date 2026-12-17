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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A logical model authored and stored under the headless Ant runner inside Equinox, with the
 * bundles as packaged: the {@code FHIRLogicalModel} type as an ETL-style target ({@code readOnLoad=false}),
 * the authoring operations of {@code LogicalModelAuthoring} and the shared conformance operations
 * ({@code bindTo}, {@code addMapping}) after the headless install preamble, the {@code note-*} properties,
 * {@code storeModel}, and a reload of what was stored. They catch manifest, {@code plugin.xml} and
 * Import/Export-Package mistakes of the logical bundle's dependence on the conformance bundle that the plain
 * classpath tests cannot (fold-in groups 2-4).
 */
public class AntLogicalModelTest {

	/** The documented headless preamble (see FhirOperationContributors). */
	private static final String INSTALL = "new Native(\"org.eclipse.epsilon.emc.fhir.FhirOperationContributors\").install();";

	private Path dir;

	@BeforeEach
	public void setUp() throws Exception {
		dir = tempDir();
	}

	@AfterEach
	public void tearDown() throws Exception {
		delete(dir);
	}

	private String out(String file) throws Exception {
		return Files.readString(dir.resolve(file)).trim();
	}

	private void authorAndStore(String version) throws Exception {
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="L" type="FHIRLogicalModel">
					<parameter name="readOnLoad" value="false"/>
					<parameter name="fhirVersion" value="%s"/>
					<parameter name="logicalModelDirectory" value="${dir}/out"/>
				</epsilon.loadModel>
				<epsilon.eol setBeans="true">
					<![CDATA[
					%s
					var lm = new LogicalModel;
					lm.url = "http://example.org/StructureDefinition/Registration";
					lm.name = "Registration";
					lm.status = "active";
					lm.declareMappingIdentity("fhir", "http://hl7.org/fhir", "FHIR Resource Mapping");
					lm.purpose = "Register a patient";
					var root = lm.addRoot("Registration", 0, "*");
					var sex = root.addChild("sex", "CodeableConcept", 1, "1");
					sex.bindTo("http://example.org/ValueSet/sex", "required");
					sex.addMapping("fhir", "Patient.gender");
					sex.comment = "Administrative sex";
					var contact = root.addBackbone("contact", 0, "*");
					contact.addChild("phone", "string", 0, "1");
					project.setProperty("summary", LogicalModel.all.size() + "/" + ElementNode.all.size() + "/" + contact.isBackbone());
					]]>
					<model ref="L"/>
				</epsilon.eol>
				<echo file="${dir}/summary.txt">${summary}</echo>
				<epsilon.storeModel model="L"/>
				<epsilon.disposeModels/>
			</target></project>
			""".formatted(version, INSTALL));
	}

	private void reloadAndCount(String version) throws Exception {
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="R" type="FHIRLogicalModel">
					<parameter name="logicalModelDirectory" value="${dir}/out"/>
					<parameter name="fhirVersion" value="%s"/>
				</epsilon.loadModel>
				<epsilon.eol setBeans="true">
					<![CDATA[
					var lm = LogicalModel.all.first();
					project.setProperty("reloaded", lm.name.value + "/" + lm.rootElements.size() + "/" + lm.rootElements.first().children.size()
						+ "/" + lm.purpose + "/" + lm.rootElements.first().children.first().considerations);
					]]>
					<model ref="R"/>
				</epsilon.eol>
				<echo file="${dir}/reloaded.txt">${reloaded}</echo>
				<epsilon.disposeModels/>
			</target></project>
			""".formatted(version));
	}

	@Test
	public void authoredUnderAntStoredAndReloadedR4() throws Exception {
		authorAndStore("R4");
		assertEquals("1/4/true", out("summary.txt"));
		reloadAndCount("R4");
		assertEquals("Registration/1/2/Register a patient/Administrative sex", out("reloaded.txt"));
		assertTrue(Files.readString(dir.resolve("out/StructureDefinition-Registration.json")).contains("note-purpose"));
	}

	@Test
	public void authoredUnderAntStoredAndReloadedR5() throws Exception {
		authorAndStore("R5");
		assertEquals("1/4/true", out("summary.txt"));
		reloadAndCount("R5");
		assertEquals("Registration/1/2/Register a patient/Administrative sex", out("reloaded.txt"));
	}

	/**
	 * The authoring operations of {@code LogicalModelAuthoring} with no install preamble (fold-in task 6.2, design D7).
	 * Where the Epsilon of the target platform discovers the contributors registered at
	 * {@code org.eclipse.epsilon.common.dt.operationContributor} itself (2.9.0.202610022019 and later) this
	 * proves that the logical bundle's {@code plugin.xml} registers the contributor at the right extension point;
	 * with an older Epsilon the operations are not found, the test is skipped, and the preamble of the other tests
	 * is the way.
	 */
	@Test
	public void authoringOperationsNeedNoPreambleWhereEpsilonDiscoversContributors() throws Exception {
		try {
			run(dir, """
				<project default="main"><target name="main">
					<epsilon.loadModel name="L" type="FHIRLogicalModel">
						<parameter name="readOnLoad" value="false"/>
						<parameter name="fhirVersion" value="R4"/>
					</epsilon.loadModel>
					<epsilon.eol setBeans="true">
						<![CDATA[
						var lm = new LogicalModel;
						lm.url = "http://example.org/StructureDefinition/Discovered";
						lm.name = "Discovered";
						lm.declareMappingIdentity("fhir", "http://hl7.org/fhir", "FHIR");
						var root = lm.addRoot("Discovered", 0, "*");
						root.addChild("code", "string", 1, "1");
						project.setProperty("summary", ElementNode.all.size().asString());
						]]>
						<model ref="L"/>
					</epsilon.eol>
					<echo file="${dir}/summary.txt">${summary}</echo>
					<epsilon.disposeModels/>
				</target></project>
				""");
		} catch (CoreException e) {
			assertTrue(String.valueOf(e.getMessage()).contains("not found"), e.getMessage());
			assumeTrue(false, "this Epsilon does not discover operation contributors in the Ant tasks: the install preamble is needed");
		}
		assertEquals("2", out("summary.txt"));
	}

	/** A derived logical model gets its snapshot generated by {@code storeModel} inside Equinox (fold-in task 5.2 with the packaged HAPI validator). */
	@Test
	public void derivedModelIsStoredWithAGeneratedSnapshotUnderAnt() throws Exception {
		Files.createDirectories(dir.resolve("in"));
		Files.writeString(dir.resolve("in/Vitals.json"), """
			{"resourceType":"StructureDefinition","url":"http://example.org/StructureDefinition/Vitals","name":"Vitals",
			 "status":"active","kind":"logical","abstract":false,"type":"http://example.org/StructureDefinition/Vitals",
			 "baseDefinition":"http://hl7.org/fhir/StructureDefinition/Base","derivation":"specialization",
			 "snapshot":{"element":[
			  {"id":"Vitals","path":"Vitals","min":0,"max":"*"},
			  {"id":"Vitals.pulse","path":"Vitals.pulse","min":0,"max":"1","type":[{"code":"integer"}]},
			  {"id":"Vitals.note","path":"Vitals.note","min":0,"max":"1","type":[{"code":"string"}]}]}}
			""");
		Files.writeString(dir.resolve("in/StrictVitals.json"), """
			{"resourceType":"StructureDefinition","url":"http://example.org/StructureDefinition/StrictVitals","name":"StrictVitals",
			 "status":"active","kind":"logical","abstract":false,"type":"http://example.org/StructureDefinition/Vitals",
			 "baseDefinition":"http://example.org/StructureDefinition/Vitals","derivation":"constraint",
			 "differential":{"element":[{"id":"Vitals.pulse","path":"Vitals.pulse","min":1,"max":"1"}]}}
			""");
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="L" type="FHIRLogicalModel">
					<parameter name="logicalModelDirectory" value="${dir}/in"/>
					<parameter name="fhirVersion" value="R4"/>
				</epsilon.loadModel>
				<epsilon.storeModel model="L"/>
				<epsilon.disposeModels/>
			</target></project>
			""");
		var written = org.hl7.fhir.r4.model.StructureDefinition.class.cast(
			ca.uhn.fhir.context.FhirContext.forR4Cached().newJsonParser().parseResource(Files.readString(dir.resolve("in/StructureDefinition-StrictVitals.json"))));
		assertEquals(1, written.getDifferential().getElement().size());
		var ids = written.getSnapshot().getElement().stream().map(e -> e.getId()).toList();
		assertTrue(ids.containsAll(java.util.List.of("Vitals", "Vitals.pulse", "Vitals.note")), ids.toString());
		assertEquals(1, written.getSnapshot().getElement().stream().filter(e -> "Vitals.pulse".equals(e.getId())).findFirst().orElseThrow().getMin());
	}
}
