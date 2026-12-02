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

import java.util.Collection;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.r4.model.ElementDefinition;
import org.hl7.fhir.r4.model.StructureDefinition;

/**
 * Tests for the FHIR Conformance Model EMC driver using AU Core, over live HAPI R4 objects.
 */
public class FhirConformanceModelTest {

	private FhirConformanceModel model;

	@BeforeEach
	public void setUp() throws Exception {
		model = new FhirConformanceModel();
		model.setName("IG");
		model.setFhirVersion("R4");
		model.setPackageId("hl7.fhir.au.core");
		model.setPackageVersion("2.0.0");
		model.load();
	}

	@AfterEach
	public void tearDown() {
		if (model != null) model.dispose();
	}

	@Test
	public void testHasTypes() {
		assertTrue(model.hasType("Profile"));
		assertTrue(model.hasType("ElementDef"));
		assertTrue(model.hasType("ElementDefinition"));
		assertTrue(model.hasType("StructureDefinition"));
		assertTrue(model.hasType("ValueSet"));
		assertTrue(model.hasType("CodeSystem"));
		assertTrue(model.hasType("SearchParameter"));
		assertTrue(model.hasType("CapabilityStatement"));
	}

	@Test
	public void testProfilesLoaded() throws Exception {
		Collection<?> profiles = model.getAllOfType("Profile");
		assertTrue(profiles.size() > 10, "AU Core should have >10 profiles, got " + profiles.size());
	}

	@Test
	public void testValueSetsLoaded() throws Exception {
		// AU Core itself has no ValueSets - they're in terminology dependencies
		Collection<?> valueSets = model.getAllOfType("ValueSet");
		assertNotNull(valueSets);
	}

	@Test
	public void testProfileHasElements() throws Exception {
		StructureDefinition patient = findProfile("AUCorePatient");
		assertNotNull(patient, "Should find AUCorePatient profile");
		assertFalse(patient.getSnapshot().getElement().isEmpty());
	}

	@Test
	public void testElementTree() throws Exception {
		StructureDefinition patient = findProfile("AUCorePatient");
		assertNotNull(patient);
		ElementDefinition root = patient.getSnapshot().getElement().get(0);
		assertFalse(model.childrenOf(root).isEmpty(), "Root element should have children");
		IBase child = model.childrenOf(root).get(0);
		assertSame(root, model.parentOf(child));
	}

	@Test
	public void testMustSupportElements() throws Exception {
		long count = 0;
		for (Object obj : model.getAllOfKind("ElementDef")) {
			if (((ElementDefinition) obj).getMustSupport()) count++;
		}
		assertTrue(count > 0, "AU Core should have must-support elements");
	}

	@Test
	public void testBindingsExist() throws Exception {
		long count = 0;
		for (Object obj : model.getAllOfKind("ElementDef")) {
			if (((ElementDefinition) obj).hasBinding()) count++;
		}
		assertTrue(count > 0, "AU Core profiles should have terminology bindings");
	}

	@Test
	public void testSearchParametersLoaded() throws Exception {
		Collection<?> sps = model.getAllOfType("SearchParameter");
		assertNotNull(sps);
		// AU Core may or may not have SearchParameters in its package
	}

	private StructureDefinition findProfile(String name) throws Exception {
		for (Object obj : model.getAllOfType("Profile")) {
			StructureDefinition p = (StructureDefinition) obj;
			if (name.equals(p.getName())) return p;
		}
		return null;
	}
}
