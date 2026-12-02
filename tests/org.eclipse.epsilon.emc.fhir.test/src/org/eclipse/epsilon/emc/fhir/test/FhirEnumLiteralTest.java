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
import org.eclipse.epsilon.eol.exceptions.models.EolEnumerationValueNotFoundException;
import org.hl7.fhir.r4.model.Enumerations;
import org.hl7.fhir.r4.model.HumanName;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.junit.After;
import org.junit.Test;

/**
 * Enum literals from EOL: {@code FHIR!ServiceRequestStatus#active} passes only the type name to
 * {@code getEnumerationValue}, so the driver resolves a bare Java enum name, an
 * {@code Owner.EnumName} pair, and the {@code Owner.field} form.
 */
public class FhirEnumLiteralTest {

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
	public void typeOnlyForm() throws Exception {
		load("R4");
		assertEquals(ServiceRequest.ServiceRequestStatus.ACTIVE, model.getEnumerationValue("ServiceRequestStatus", "active"));
		assertEquals(Enumerations.AdministrativeGender.FEMALE, model.getEnumerationValue("AdministrativeGender", "female"));
	}

	@Test
	public void ownerAndEnumNameForm() throws Exception {
		load("R4");
		assertEquals(HumanName.NameUse.OFFICIAL, model.getEnumerationValue("HumanName.NameUse", "official"));
		assertEquals(ServiceRequest.ServiceRequestStatus.ACTIVE, model.getEnumerationValue("ServiceRequest.ServiceRequestStatus", "active"));
	}

	@Test
	public void ownerAndFieldFormStillWorks() throws Exception {
		load("R4");
		assertEquals(ServiceRequest.ServiceRequestStatus.ACTIVE, model.getEnumerationValue("ServiceRequest.status", "active"));
		assertEquals(HumanName.NameUse.OFFICIAL, model.getEnumerationValue("HumanName.use", "official"));
	}

	@Test
	public void r5() throws Exception {
		load("R5");
		assertEquals(org.hl7.fhir.r5.model.Enumerations.RequestStatus.ACTIVE, model.getEnumerationValue("RequestStatus", "active"));
		assertEquals(org.hl7.fhir.r5.model.HumanName.NameUse.OFFICIAL, model.getEnumerationValue("HumanName.NameUse", "official"));
	}

	@Test(expected = EolEnumerationValueNotFoundException.class)
	public void unknownEnumNameThrows() throws Exception {
		load("R4");
		model.getEnumerationValue("NoSuchEnum", "active");
	}

	@Test(expected = EolEnumerationValueNotFoundException.class)
	public void unknownCodeThrows() throws Exception {
		load("R4");
		model.getEnumerationValue("ServiceRequestStatus", "not-a-real-status");
	}

	@Test(expected = EolEnumerationValueNotFoundException.class)
	public void unknownMemberThrows() throws Exception {
		load("R4");
		model.getEnumerationValue("ServiceRequest.notAField", "active");
	}

	@Test
	public void fromEol() throws Exception {
		load("R4");
		assertEquals(ServiceRequest.ServiceRequestStatus.ACTIVE, eol("return FHIR!ServiceRequestStatus#active;"));
		assertEquals(HumanName.NameUse.OFFICIAL, eol("return FHIR!`HumanName.NameUse`#official;"));
		assertEquals(ServiceRequest.ServiceRequestStatus.ACTIVE, eol("return FHIR!`ServiceRequest.status`#active;"));
		assertEquals(ServiceRequest.ServiceRequestStatus.ACTIVE, eol(
			"var r = new FHIR!ServiceRequest; r.status = FHIR!ServiceRequestStatus#active; return r.status.getValue();"));
	}
}
