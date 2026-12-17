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

import java.util.Set;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.model.api.annotation.ResourceDef;
import org.eclipse.epsilon.emc.fhir.FhirTypeResolver;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.r4.model.Address;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.TestScript;
import org.junit.Before;
import org.junit.Test;

public class FhirTypeResolverTest {

	private FhirTypeResolver resolver;
	private FhirContext ctx;

	@Before
	public void setUp() {
		ctx = FhirContext.forR4();
		resolver = new FhirTypeResolver(ctx);
	}

	@Test
	public void testGetTypeNames() {
		Set<String> types = resolver.getTypeNames();
		assertNotNull(types);
		assertTrue("Should contain Resource", types.contains("Resource"));
		assertTrue("Should contain DomainResource", types.contains("DomainResource"));
		assertTrue("Should have resource types", types.size() > 2);
	}

	@Test
	public void testHasType() {
		assertTrue(resolver.hasType("Patient"));
		assertTrue(resolver.hasType("Observation"));
		assertFalse(resolver.hasType("FakeResource"));
	}

	@Test
	public void testGetTypeNameOf() {
		Patient patient = new Patient();
		assertEquals("Patient", resolver.getTypeNameOf(patient));
	}

	@Test
	public void testIsTypeOf() {
		Patient patient = new Patient();
		assertTrue(resolver.isTypeOf(patient, "Patient"));
		assertFalse(resolver.isTypeOf(patient, "Observation"));
	}

	@Test
	public void testIsKindOf() {
		Patient patient = new Patient();
		assertTrue(resolver.isKindOf(patient, "Patient"));
		assertTrue(resolver.isKindOf(patient, "DomainResource"));
		assertTrue(resolver.isKindOf(patient, "Resource"));
	}

	@Test
	public void testIsKindOfDomainResourceInR5() {
		FhirTypeResolver r5Resolver = new FhirTypeResolver(FhirContext.forR5());
		org.hl7.fhir.r5.model.Patient patient = new org.hl7.fhir.r5.model.Patient();
		assertTrue(r5Resolver.isKindOf(patient, "DomainResource"));
		assertTrue(r5Resolver.isKindOf(patient, "Resource"));
		assertFalse(r5Resolver.isKindOf(new org.hl7.fhir.r5.model.Bundle(), "DomainResource"));
	}

	@Test
	public void testResolveClass() {
		assertEquals(Patient.class, resolver.resolveClass("Patient"));
		assertNull(resolver.resolveClass("FakeResource"));
	}

	@Test
	public void testRegisterProfileType() {
		resolver.registerProfileType("MyPatient", MyTestPatient.class);
		assertTrue(resolver.hasType("MyPatient"));
		assertEquals(MyTestPatient.class, resolver.resolveClass("MyPatient"));
	}

	@Test
	public void testResolveElementClassForResource() {
		assertEquals(Patient.class, resolver.resolveElementClass("Patient"));
	}

	@Test
	public void testResolveElementClassForStandaloneDatatype() {
		assertEquals(Address.class, resolver.resolveElementClass("Address"));
	}

	@Test
	public void testResolveElementClassForNestedBackboneElement() {
		Class<? extends IBase> clazz = resolver.resolveElementClass("TestScript.SetupActionAssertComponent");
		assertEquals(TestScript.SetupActionAssertComponent.class, clazz);
	}

	@Test
	public void testResolveElementClassForShortNestedName() {
		assertEquals(Patient.PatientCommunicationComponent.class, resolver.resolveElementClass("Patient.Communication"));
		assertEquals(Patient.PatientCommunicationComponent.class, resolver.resolveElementClass("Patient.communication"));
		assertEquals(Patient.ContactComponent.class, resolver.resolveElementClass("Patient.Contact"));
	}

	@Test
	public void testHasTypeCoversEverythingResolveElementClassResolves() {
		assertTrue(resolver.hasType("Address"));
		assertTrue(resolver.hasType("HumanName"));
		assertTrue(resolver.hasType("TestScript.SetupActionAssertComponent"));
		assertTrue(resolver.hasType("Patient.Communication"));
		assertFalse(resolver.hasType("TestScript.NotARealNestedType"));
	}

	@Test
	public void testTypeQuestionsForNonResources() {
		org.hl7.fhir.r4.model.HumanName name = new org.hl7.fhir.r4.model.HumanName();
		assertEquals("HumanName", resolver.getTypeNameOf(name));
		assertTrue(resolver.isTypeOf(name, "HumanName"));
		assertTrue(resolver.isKindOf(name, "HumanName"));
		assertFalse(resolver.isTypeOf(name, "Address"));
		assertFalse(resolver.isKindOf(name, "Patient"));
		Patient.PatientCommunicationComponent comm = new Patient.PatientCommunicationComponent();
		assertEquals("Patient.PatientCommunicationComponent", resolver.getTypeNameOf(comm));
		assertTrue(resolver.isTypeOf(comm, "Patient.Communication"));
		assertFalse(resolver.isTypeOf("a string", "HumanName"));
	}

	@Test
	public void testResolveElementClassReturnsNullForUnknownType() {
		assertNull(resolver.resolveElementClass("NotARealType"));
		assertNull(resolver.resolveElementClass("TestScript.NotARealNestedType"));
	}

	@Test
	public void testGetPropertyNames() {
		var names = resolver.getPropertyNames("Patient");
		assertNotNull(names);
		assertTrue(names.size() > 0);
	}

	@ResourceDef(name = "Patient", profile = "http://example.com/StructureDefinition/test-patient")
	public static class MyTestPatient extends Patient {
		private static final long serialVersionUID = 1L;
	}
}
