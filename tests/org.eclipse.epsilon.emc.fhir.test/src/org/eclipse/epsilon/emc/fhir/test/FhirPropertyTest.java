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
import org.eclipse.epsilon.emc.fhir.FhirPropertyGetter;
import org.eclipse.epsilon.emc.fhir.FhirPropertySetter;
import org.hl7.fhir.r4.model.CodeType;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.Patient;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class FhirPropertyTest {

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
	public void testGetName() throws Exception {
		Object patient = model.getElementById("example-1");
		assertNotNull(patient);
		Object name = model.getPropertyGetter().invoke(patient, "name");
		assertNotNull(name);
	}

	@Test
	public void testGetBirthDate() throws Exception {
		Object patient = model.getElementById("example-1");
		assertNotNull(patient);
		Object birthDate = model.getPropertyGetter().invoke(patient, "birthDate");
		assertNotNull(birthDate);
	}

	@Test
	public void testGetGender() throws Exception {
		Object patient = model.getElementById("example-1");
		assertNotNull(patient);
		Object gender = model.getPropertyGetter().invoke(patient, "gender");
		assertNotNull(gender);
	}

	@Test
	public void testSetBirthDate() throws Exception {
		Patient patient = (Patient) model.createInstance("Patient");
		DateType date = new DateType("2000-01-01");
		model.getPropertySetter().invoke(patient, "birthDate", date);
		assertEquals("2000-01-01", patient.getBirthDateElement().getValueAsString());
	}

	/**
	 * {@code resource.id} is backed by an {@code IdType}-typed field, not a
	 * {@code String}-typed one. Assigning a plain Java string to it &mdash; exactly what an
	 * EOL statement like {@code resource.id = "example-123"} does &mdash; must be coerced
	 * the same way HAPI's own fluent {@code setId(String)} would coerce it, rather than
	 * failing with an {@code IllegalArgumentException} from a raw {@code Field.set()}.
	 */
	@Test
	public void testSetIdFromString() throws Exception {
		Patient patient = (Patient) model.createInstance("Patient");
		model.getPropertySetter().invoke(patient, "id", "example-123");
		assertEquals("example-123", patient.getIdElement().getIdPart());
	}

	/**
	 * The same coercion applies to other HAPI primitive-typed fields, e.g. a
	 * {@code CodeType}-typed field such as {@code Coding.code}.
	 */
	@Test
	public void testSetCodeFromString() throws Exception {
		Coding coding = new Coding();
		model.getPropertySetter().invoke(coding, "code", "final");
		assertEquals("final", coding.getCode());
		assertTrue(coding.getCodeElement() instanceof CodeType);
	}

	/**
	 * Assigning an already-constructed element of the field's own declared type must keep
	 * working via the direct field-assignment fallback, since HAPI does not generate a
	 * {@code setId(IdType)} overload (only {@code setIdElement(IdType)} and the coercing
	 * {@code setId(String)}).
	 */
	@Test
	public void testSetIdFromIdTypeInstance() throws Exception {
		Patient patient = (Patient) model.createInstance("Patient");
		IdType id = new IdType("Patient", "example-456");
		model.getPropertySetter().invoke(patient, "id", id);
		assertEquals("example-456", patient.getIdElement().getIdPart());
	}

	private String getResourcesPath() {
		return FhirTestResources.dir();
	}
}
