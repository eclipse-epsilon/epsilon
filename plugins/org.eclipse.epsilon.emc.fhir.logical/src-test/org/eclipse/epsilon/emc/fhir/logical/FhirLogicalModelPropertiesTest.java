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
package org.eclipse.epsilon.emc.fhir.logical;

import static org.junit.jupiter.api.Assertions.*;

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.eol.models.IRelativePathResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Loading through {@code load(StringProperties, ...)}, as the Ant task and the dialog do: an unset
 * {@code logicalModelDirectory} reads as the empty string and must count as absent, so that
 * {@code store()} reports {@code false} instead of writing to the working directory.
 */
public class FhirLogicalModelPropertiesTest {

	private FhirLogicalModelDriver model;

	@AfterEach
	public void tearDown() {
		if (model != null) model.dispose();
	}

	private void load(StringProperties properties) throws Exception {
		model = new FhirLogicalModelDriver();
		model.setName("LM");
		model.load(properties, (IRelativePathResolver) null);
	}

	@Test
	public void storeReturnsFalseWithoutADirectory() throws Exception {
		StringProperties p = new StringProperties();
		p.setProperty("name", "LM");
		load(p);
		assertFalse(model.store());
	}

	@Test
	public void emptyOrBlankDirectoryIsAbsent() throws Exception {
		StringProperties p = new StringProperties();
		p.setProperty("name", "LM");
		p.setProperty(FhirLogicalModelDriver.PROPERTY_LOGICAL_MODEL_DIRECTORY, "  ");
		load(p);
		assertFalse(model.store());
	}

	/**
	 * {@code packageId} is read by the conformance model this driver extends: the logical models of a package
	 * of the FHIR package cache enter the model, everything else in the package is filtered out.
	 */
	@Test
	public void packageIdLoadsTheLogicalModelsOfAPackage() throws Exception {
		java.io.File cached = new java.io.File(System.getProperty("user.home"), ".fhir/packages/hl7.fhir.uv.tools.r4#1.1.2");
		org.junit.jupiter.api.Assumptions.assumeTrue(cached.isDirectory(), "package hl7.fhir.uv.tools.r4#1.1.2 not in the FHIR package cache");
		StringProperties p = new StringProperties();
		p.setProperty("name", "LM");
		p.setProperty("packageId", "hl7.fhir.uv.tools.r4");
		p.setProperty("packageVersion", "1.1.2");
		p.setProperty("useBaseSpec", "false");
		load(p);
		var logical = model.getAllOfType("LogicalModel");
		assertFalse(logical.isEmpty());
		assertEquals(logical.size(), model.getAllOfType("StructureDefinition").size(),
			"only kind=logical definitions are kept");
		assertTrue(model.getAllOfType("ValueSet").isEmpty());
	}

	@Test
	public void packageIdIsIgnoredWithoutReadOnLoad() throws Exception {
		StringProperties p = new StringProperties();
		p.setProperty("name", "LM");
		p.setProperty("packageId", "hl7.fhir.uv.tools.r4");
		p.setProperty("readOnLoad", "false");
		load(p);
		assertTrue(model.getAllOfType("StructureDefinition").isEmpty());
	}
}
