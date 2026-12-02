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

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.parser.IParser;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.Patient;
import org.junit.Test;

/**
 * Tests FHIR resource serialization/parsing as a proxy for validation.
 * Full schema validation requires classpath resources not available in OSGi;
 * use the integration tests with a real FHIR server for full validation.
 */
public class FhirValidationTest {

	private final FhirContext ctx = FhirContext.forR4();

	@Test
	public void testPatientRoundTrip() {
		Patient patient = new Patient();
		patient.addName().setFamily("Smith").addGiven("John");
		patient.setGender(Enumerations.AdministrativeGender.MALE);

		IParser parser = ctx.newJsonParser();
		String json = parser.encodeResourceToString(patient);
		assertNotNull(json);
		assertTrue(json.contains("Smith"));

		Patient parsed = parser.parseResource(Patient.class, json);
		assertEquals("Smith", parsed.getNameFirstRep().getFamily());
		assertEquals(Enumerations.AdministrativeGender.MALE, parsed.getGender());
	}

	@Test
	public void testXmlRoundTrip() {
		Patient patient = new Patient();
		patient.addName().setFamily("Doe");

		IParser parser = ctx.newXmlParser();
		String xml = parser.encodeResourceToString(patient);
		assertNotNull(xml);

		Patient parsed = parser.parseResource(Patient.class, xml);
		assertEquals("Doe", parsed.getNameFirstRep().getFamily());
	}
}
