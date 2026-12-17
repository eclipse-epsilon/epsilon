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

import java.util.Collection;

import org.eclipse.epsilon.emc.fhir.FhirModel;
import org.eclipse.epsilon.eol.exceptions.models.EolEnumerationValueNotFoundException;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.TestScript;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class FhirModelTest {

	private FhirModel model;

	@Before
	public void setUp() throws Exception {
		model = new FhirModel();
		model.setName("TestFHIR");
		model.setFhirVersion("R4");
		model.setDirectory(getResourcesPath());
		model.load();
	}

	@After
	public void tearDown() {
		if (model != null) model.dispose();
	}

	@Test
	public void testAllContents() {
		Collection<?> all = model.allContents();
		assertNotNull(all);
		assertEquals(4, all.size()); // 3 Patients + 1 Observation
	}

	@Test
	public void testGetAllOfTypePatient() throws Exception {
		Collection<?> patients = model.getAllOfType("Patient");
		assertEquals(3, patients.size());
	}

	@Test
	public void testGetAllOfTypeObservation() throws Exception {
		Collection<?> observations = model.getAllOfType("Observation");
		assertEquals(1, observations.size());
	}

	@Test
	public void testGetAllOfKindResource() throws Exception {
		Collection<?> all = model.getAllOfKind("Resource");
		assertEquals(4, all.size());
	}

	@Test
	public void testGetAllOfKindDomainResource() throws Exception {
		Collection<?> all = model.getAllOfKind("DomainResource");
		assertEquals(4, all.size());
	}

	@Test
	public void testIsTypeOf() throws Exception {
		Collection<?> patients = model.getAllOfType("Patient");
		Object patient = patients.iterator().next();
		assertTrue(model.isOfType(patient, "Patient"));
		assertFalse(model.isOfType(patient, "Observation"));
	}

	@Test
	public void testIsKindOf() throws Exception {
		Collection<?> patients = model.getAllOfType("Patient");
		Object patient = patients.iterator().next();
		assertTrue(model.isOfKind(patient, "Patient"));
		assertTrue(model.isOfKind(patient, "Resource"));
		assertTrue(model.isOfKind(patient, "DomainResource"));
	}

	@Test
	public void testCreateInstance() throws Exception {
		Object newPatient = model.createInstance("Patient");
		assertNotNull(newPatient);
		assertTrue(newPatient instanceof Patient);
		assertEquals(5, model.allContents().size());
	}

	@Test
	public void testDeleteElement() throws Exception {
		Object newPatient = model.createInstance("Patient");
		assertEquals(5, model.allContents().size());
		model.deleteElement(newPatient);
		assertEquals(4, model.allContents().size());
	}

	@Test
	public void testGetElementById() {
		Object patient = model.getElementById("example-1");
		assertNotNull(patient);
		assertTrue(patient instanceof Patient);
	}

	@Test
	public void testCreateInstanceBackboneElement() throws Exception {
		Object assertion = model.createInstance("TestScript.SetupActionAssertComponent");
		assertNotNull(assertion);
		assertTrue(assertion instanceof TestScript.SetupActionAssertComponent);
		// Non-resource elements aren't top-level model contents.
		assertEquals(4, model.allContents().size());
	}

	@Test
	public void testGetEnumerationValueResolvesRealBoundEnum() throws Exception {
		Object status = model.getEnumerationValue("ServiceRequest.status", "active");
		assertEquals(ServiceRequest.ServiceRequestStatus.ACTIVE, status);
	}

	@Test(expected = EolEnumerationValueNotFoundException.class)
	public void testGetEnumerationValueInvalidLabelThrows() throws Exception {
		model.getEnumerationValue("ServiceRequest.status", "not-a-real-status");
	}

	@Test(expected = EolEnumerationValueNotFoundException.class)
	public void testGetEnumerationValueUnknownFieldThrows() throws Exception {
		model.getEnumerationValue("ServiceRequest.notAField", "active");
	}

	@Test
	public void testHasType() {
		assertTrue(model.hasType("Patient"));
		assertTrue(model.hasType("Observation"));
		assertFalse(model.hasType("NonExistentType"));
	}

	@Test
	public void testOwns() throws Exception {
		Collection<?> patients = model.getAllOfType("Patient");
		Object patient = patients.iterator().next();
		assertTrue(model.owns(patient));
		assertFalse(model.owns(new Object()));
	}

	private String getResourcesPath() {
		return FhirTestResources.dir();
	}
}
