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
import org.eclipse.epsilon.eol.EolModule;
import org.hl7.fhir.r4.model.HumanName;
import org.hl7.fhir.r4.model.Patient;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Multi-valued properties (HAPI accessor is a {@code List}, max cardinality greater than one)
 * always read as an EOL collection: empty when absent, one element when single, so that
 * {@code self.name.size() > 0} and {@code self.name.first()} behave the same for every count.
 */
public class FhirMultiValuedPropertyTest {

	private FhirModel model;

	@Before
	public void setUp() throws Exception {
		model = new FhirModel();
		model.setName("FHIR");
		model.setFhirVersion("R4");
		model.setDirectory(FhirTestResources.dir());
		model.load();
	}

	@After
	public void tearDown() {
		model.dispose();
	}

	private Object eol(String program) throws Exception {
		EolModule module = new EolModule();
		module.parse(program);
		assertTrue(module.getParseProblems().toString(), module.getParseProblems().isEmpty());
		module.getContext().getModelRepository().addModel(model);
		try {
			return module.execute();
		} finally {
			module.getContext().getModelRepository().removeModel(model);
		}
	}

	@Test
	public void absentValueIsAnEmptyCollection() throws Exception {
		Patient p = (Patient) model.createInstance("Patient");
		Object v = eol("return FHIR!Patient.all.last().name.size();");
		assertEquals(0, ((Number) v).intValue());
		assertTrue(p.getName().isEmpty());
	}

	@Test
	public void singleValueIsACollectionOfOne() throws Exception {
		Object v = eol("return FHIR!Patient.all.selectOne(p | p.id.toString().endsWith('example-1')).name.first().family;");
		assertEquals("Smith", v);
	}

	@Test
	public void sizeConstraintCountsValues() throws Exception {
		assertEquals(1, ((Number) eol(
			"return FHIR!Patient.all.selectOne(p | p.id.toString().endsWith('example-1')).name.size();")).intValue());
	}

	@Test
	public void nestedMultiValuedPropertyIsACollection() throws Exception {
		Object v = eol("return FHIR!Patient.all.selectOne(p | p.id.toString().endsWith('example-1')).name.first().given.first().getValue();");
		assertEquals("John", v);
	}

	@Test
	public void returnedCollectionIsLiveSoAddingWorks() throws Exception {
		Patient p = (Patient) model.createInstance("Patient");
		HumanName n = new HumanName();
		n.setFamily("Added");
		Object result = model.getPropertyGetter().invoke(p, "name");
		assertTrue(result instanceof Collection);
		@SuppressWarnings("unchecked")
		Collection<Object> c = (Collection<Object>) result;
		c.add(n);
		assertEquals(1, p.getName().size());
		// and again when values are already present (the terser path used to hand back a copy)
		@SuppressWarnings("unchecked")
		Collection<Object> again = (Collection<Object>) model.getPropertyGetter().invoke(p, "name");
		again.add(new HumanName());
		assertEquals(2, p.getName().size());
	}

	@Test
	public void singleValuedPropertiesAreUnchanged() throws Exception {
		Object p = model.getElementById("example-1");
		assertFalse(model.getPropertyGetter().invoke(p, "birthDate") instanceof Collection);
		Patient fresh = (Patient) model.createInstance("Patient");
		assertNull(model.getPropertyGetter().invoke(fresh, "birthDate"));
	}
}
