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
package org.eclipse.epsilon.emc.fhir.test;

import static org.junit.Assert.*;


import org.eclipse.epsilon.emc.fhir.FhirModel;
import org.eclipse.epsilon.eol.EolModule;
import org.junit.After;
import org.junit.Test;

/**
 * {@code hasType}, {@code createInstance} and the type queries agree for datatypes and backbone
 * elements, so that {@code new FHIR!HumanName} works from EOL.
 */
public class FhirDatatypeTypesTest {

	private FhirModel model;

	private FhirModel load(String version) throws Exception {
		model = new FhirModel();
		model.setName("FHIR");
		model.setFhirVersion(version);
		model.setDirectory(FhirTestResources.dir());
		model.load();
		return model;
	}

	@After
	public void tearDown() {
		if (model != null) model.dispose();
	}

	private Object eol(String program) throws Exception {
		EolModule module = new EolModule();
		module.parse(program);
		assertTrue(module.getParseProblems().toString(), module.getParseProblems().isEmpty());
		module.getContext().getModelRepository().addModel(model);
		return module.execute();
	}

	@Test
	public void hasTypeForDatatypesAndBackboneElementsR4() throws Exception {
		load("R4");
		assertTrue(model.hasType("HumanName"));
		assertTrue(model.hasType("Identifier"));
		assertTrue(model.hasType("CodeableConcept"));
		assertTrue(model.hasType("Patient.PatientCommunicationComponent"));
		assertTrue(model.hasType("Patient.Communication"));
		assertFalse(model.hasType("Patient.NoSuchThing"));
		assertFalse(model.hasType("NoSuchDatatype"));
	}

	@Test
	public void hasTypeForDatatypesAndBackboneElementsR5() throws Exception {
		load("R5");
		assertTrue(model.hasType("HumanName"));
		assertTrue(model.hasType("Identifier"));
		assertTrue(model.hasType("Patient.PatientCommunicationComponent"));
		assertTrue(model.hasType("Patient.Communication"));
		assertTrue(model.createInstance("HumanName") instanceof org.hl7.fhir.r5.model.HumanName);
		assertTrue(model.createInstance("Patient.Communication") instanceof org.hl7.fhir.r5.model.Patient.PatientCommunicationComponent);
	}

	@Test
	public void hapiClassNameOfPrimitiveDatatypes() throws Exception {
		load("R4");
		assertTrue(model.hasType("DateType"));
		assertTrue(model.createInstance("DateType") instanceof org.hl7.fhir.r4.model.DateType);
		assertTrue(model.createInstance("BooleanType") instanceof org.hl7.fhir.r4.model.BooleanType);
		assertFalse(model.hasType("Bundle.NoSuchThing"));
		assertFalse(model.hasType("ArrayList"));
		assertFalse(model.hasType("lowercase"));
		load("R5");
		assertTrue(model.createInstance("DateType") instanceof org.hl7.fhir.r5.model.DateType);
	}

	@Test
	public void aliasAndHapiNameResolveToTheSameClass() throws Exception {
		load("R4");
		assertEquals(org.hl7.fhir.r4.model.Patient.PatientCommunicationComponent.class,
			model.createInstance("Patient.Communication").getClass());
		assertEquals(org.hl7.fhir.r4.model.Patient.PatientCommunicationComponent.class,
			model.createInstance("Patient.PatientCommunicationComponent").getClass());
		assertEquals(org.hl7.fhir.r4.model.Patient.ContactComponent.class,
			model.createInstance("Patient.Contact").getClass());
	}

	@Test
	public void typeQueriesOnInstances() throws Exception {
		load("R4");
		Object name = model.createInstance("HumanName");
		assertTrue(model.isOfType(name, "HumanName"));
		assertTrue(model.isOfKind(name, "HumanName"));
		assertFalse(model.isOfType(name, "Identifier"));
		assertEquals("HumanName", model.getTypeNameOf(name));
		Object comm = model.createInstance("Patient.Communication");
		assertEquals("Patient.PatientCommunicationComponent", model.getTypeNameOf(comm));
		assertTrue(model.hasType(model.getTypeNameOf(comm)));
		assertTrue(model.isOfType(comm, "Patient.Communication"));
		assertFalse(model.owns(name));
		assertTrue(model.getAllOfType("HumanName").isEmpty());
		assertEquals(3, model.getAllOfType("Patient").size());
	}

	/** A dotted nested name does not parse as a bare EOL type name; it is written in backticks. */
	@Test
	public void newDatatypeFromEol() throws Exception {
		load("R4");
		Object r = eol(
			"var n = new FHIR!HumanName; n.family = 'Added'; n.addGiven('G');"
			+ "var c = new FHIR!`Patient.Communication`; c.preferred = true;"
			+ "var p = new FHIR!Patient; p.name.add(n); p.communication.add(c);"
			+ "return p.name.first().family + ':' + p.communication.size();");
		assertEquals("Added:1", r);
		// the HAPI nested class name in backticks, and a datatype's own getAllOfType, work too
		assertTrue(eol("return new FHIR!`Patient.PatientCommunicationComponent`;")
			instanceof org.hl7.fhir.r4.model.Patient.PatientCommunicationComponent);
		assertEquals(0, ((Number) eol("return FHIR!HumanName.all.size();")).intValue());
	}
}
