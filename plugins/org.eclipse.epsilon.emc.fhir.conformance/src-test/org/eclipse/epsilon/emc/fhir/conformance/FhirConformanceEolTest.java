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
package org.eclipse.epsilon.emc.fhir.conformance;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.eol.EolModule;
import org.eclipse.epsilon.eol.models.IModel;
import org.hl7.fhir.instance.model.api.IBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import org.hl7.fhir.r4.model.ElementDefinition;
import org.hl7.fhir.r4.model.StructureDefinition;

import static org.eclipse.epsilon.emc.fhir.conformance.ConformanceFixtures.*;

/**
 * The model and {@link ConformanceOperationContributor} driven from real EOL, the
 * contributor used directly, and the registrations the Ant model type lookup relies on.
 */
public class FhirConformanceEolTest {

	private static final String BASE = "http://hl7.org/fhir/StructureDefinition/Patient";

	private Path dir;
	private FhirConformanceModel model;

	@BeforeEach
	public void setUp() throws Exception {
		dir = tempDir();
		StructureDefinition base = r4Profile("Base", BASE);
		addR4Elements(base, true, ELEMENT_IDS);
		writeJson(dir, "StructureDefinition-Base.json", base, R4);
		StructureDefinition derived = r4Profile("Derived", base.getUrl());
		addR4Elements(derived, false, "Patient", "Patient.name");
		writeJson(dir, "StructureDefinition-Derived.json", derived, R4);
		model = new FhirConformanceModel();
		model.setName("M");
		model.setConformanceDirectory(dir.toString());
		model.load();
	}

	@AfterEach
	public void tearDown() throws Exception {
		model.dispose();
		delete(dir);
	}

	private Object eol(String program) throws Exception {
		EolModule module = new EolModule();
		module.parse(program);
		assertTrue(module.getParseProblems().isEmpty(), module.getParseProblems().toString());
		module.getContext().getModelRepository().addModel(model);
		module.getContext().getOperationContributorRegistry().add(new ConformanceOperationContributor());
		return module.execute();
	}

	@Test
	public void queriesByTypeAndAlias() throws Exception {
		assertEquals(2, ((Number) eol("return StructureDefinition.all.size();")).intValue());
		assertEquals(2, ((Number) eol("return Profile.all.size();")).intValue());
		assertEquals(11, ((Number) eol("return ElementDefinition.all.size();")).intValue());
		assertEquals(11, ((Number) eol("return ElementDef.allInstances().size();")).intValue());
		assertEquals(Boolean.TRUE, eol("return Profile.all.forAll(p | p.isKindOf(StructureDefinition));"));
	}

	@Test
	public void propertyAccessIsTheCoreDriversOwn() throws Exception {
		// HAPI values are returned as the core driver returns them
		Object url = eol("return StructureDefinition.all.selectOne(s | s.getName() = 'Base').url;");
		assertEquals("http://example.org/StructureDefinition/Base", ((org.hl7.fhir.instance.model.api.IPrimitiveType<?>) url).getValueAsString());
		assertEquals(Boolean.TRUE, eol("return StructureDefinition.all.forAll(s | s.kind.getValueAsString() = 'resource');"));
	}

	@Test
	@SuppressWarnings("unchecked")
	public void childrenAndParentAsPropertiesAndOperations() throws Exception {
		String find = "var base = StructureDefinition.all.selectOne(s | s.getName() = 'Base');"
			+ "var patient = base.snapshot.element.selectOne(e | e.getId() = 'Patient');";
		Collection<IBase> viaProperty = (Collection<IBase>) eol(find + "return patient.children;");
		Collection<IBase> viaOperation = (Collection<IBase>) eol(find + "return patient.getChildren();");
		assertEquals(3, viaProperty.size());
		assertEquals(List.copyOf(viaProperty), List.copyOf(viaOperation));
		assertEquals("Patient", ((ElementDefinition) eol(find + "return patient.children.first().parent;")).getId());
		assertEquals("Patient", ((ElementDefinition) eol(find + "return patient.children.first().getParent();")).getId());
		assertNull(eol(find + "return patient.parent;"));
	}

	@Test
	public void mustSupportCanBeUsedAsAPredicate() throws Exception {
		// the spec's own expression; unset booleans count as false as in HAPI's getMustSupport()
		assertEquals(2, ((Collection<?>) eol("return ElementDefinition.allInstances().select(e | e.mustSupport);")).size());
		assertEquals(2, ((Collection<?>) eol("return ElementDefinition.all.select(e | e.mustSupport = true);")).size());
		assertEquals(9, ((Collection<?>) eol("return ElementDefinition.all.reject(e | e.mustSupport);")).size());
	}

	@Test
	public void childrenAndParentOfDifferentialElementsAsProperties() throws Exception {
		StructureDefinition both = r4Profile("Both", BASE);
		addR4Elements(both, true, "Patient", "Patient.name");
		addR4Elements(both, false, "Patient", "Patient.name");
		writeJson(dir, "StructureDefinition-Both.json", both, R4);
		model.load();
		String find = "var both = StructureDefinition.all.selectOne(s | s.getName() = 'Both');"
			+ "var name = both.differential.element.at(1);";
		assertEquals("Patient", ((ElementDefinition) eol(find + "return name.parent;")).getId());
		assertTrue(((Collection<?>) eol(find + "return name.children;")).isEmpty());
		assertEquals("Patient", ((ElementDefinition) eol(find + "return name.getParent();")).getId());
	}

	@Test
	public void resolveOnCanonicalAndStringValues() throws Exception {
		String find = "var derived = StructureDefinition.all.selectOne(s | s.getName() = 'Derived');";
		// a HAPI canonical value (as returned by property access) and a plain String
		assertEquals("Base", ((StructureDefinition) eol(find + "return derived.baseDefinition.resolve();")).getName());
		assertEquals("Base", ((StructureDefinition) eol(find + "return derived.getBaseDefinition().resolve();")).getName());
		assertNull(eol("return 'http://example.org/nothing'.resolve();"));
		// the base of the root profile is not loaded
		assertNull(eol("return StructureDefinition.all.selectOne(s | s.getName() = 'Base').getBaseDefinition().resolve();"));
	}

	@Test
	public void contributorCanBeUsedDirectly() throws Exception {
		StructureDefinition base = (StructureDefinition) model.getElementById("Base");
		ElementDefinition patient = base.getSnapshot().getElement().get(0);
		ConformanceOperationContributor contributor = new ConformanceOperationContributor(model);

		assertTrue(contributor.contributesTo(patient));
		assertTrue(contributor.contributesTo(new org.hl7.fhir.r4.model.CanonicalType("http://x")));
		assertFalse(contributor.contributesTo(base));

		contributor.setTarget(patient);
		assertEquals(3, contributor.getChildren().size());
		assertNull(contributor.getParent());
		contributor.setTarget(contributor.getChildren().get(0));
		assertSame(patient, contributor.getParent());

		contributor.setTarget(base.getUrl());
		assertSame(base, contributor.resolve());
		contributor.setTarget(new org.hl7.fhir.r4.model.CanonicalType(base.getUrl() + "|9"));
		assertNull(contributor.resolve());
		// an element no model owns has no relatives
		contributor.setTarget(new ElementDefinition());
		assertTrue(contributor.getChildren().isEmpty());
		assertNull(contributor.getParent());
	}

	// ---- registrations ----

	@Test
	public void loadTaskCreatesAWorkingModel() throws Exception {
		StringProperties props = new StringProperties();
		props.setProperty(FhirConformanceModel.PROPERTY_CONFORMANCE_DIRECTORY, dir.toString());
		props.setProperty(FhirConformanceModel.PROPERTY_FHIR_VERSION, "R4");
		IModel created = FhirConformanceModelLoadTask.createModel("Ant", props);
		assertEquals("Ant", created.getName());
		assertEquals(2, created.getAllOfType("StructureDefinition").size());
		created.dispose();
	}

	@Test
	public void pluginXmlRegistersTheEolModelTypeAndTheContributor() throws Exception {
		var doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File("plugin.xml"));
		NodeList extensions = doc.getElementsByTagName("extension");
		boolean eolModelTypes = false, antModelType = false, contributor = false;
		for (int i = 0; i < extensions.getLength(); i++) {
			Element ext = (Element) extensions.item(i);
			String point = ext.getAttribute("point");
			NodeList kids = ext.getElementsByTagName("*");
			for (int j = 0; j < kids.getLength(); j++) {
				Element e = (Element) kids.item(j);
				String clazz = e.getAttribute("class");
				if (clazz.isEmpty()) continue;
				Class<?> c = Class.forName(clazz); // the registered classes exist
				if (point.equals("org.eclipse.epsilon.eol.modelTypes") && clazz.endsWith("FhirConformanceModel")) {
					assertEquals("FHIRConformance", e.getAttribute("name"));
					assertTrue(IModel.class.isAssignableFrom(c));
					eolModelTypes = true;
				}
				// the common.dt.modelType registration (the lookup the epsilon.loadModel Ant task performs and the
				// launch-configuration picker) lives in the dt bundle, next to its dialog; declaring it here as well
				// would list the type twice (AntModelTypeTest, in the OSGi module, checks the registry)
				if (point.equals("org.eclipse.epsilon.common.dt.modelType")) antModelType = true;
				if (point.equals("org.eclipse.epsilon.common.dt.operationContributor") && clazz.endsWith("ConformanceOperationContributor")) {
					assertNotNull(c.getDeclaredConstructor().newInstance());
					contributor = true;
				}
			}
		}
		assertTrue(eolModelTypes, "eol.modelTypes registration");
		assertFalse(antModelType, "common.dt.modelType is registered by the dt bundle, not here");
		assertTrue(contributor, "operationContributor registration in plugin.xml");
	}
}
