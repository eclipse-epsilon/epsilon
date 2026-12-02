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

import java.io.File;
import java.nio.file.Files;

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.emc.fhir.FhirModel;
import org.eclipse.epsilon.eol.models.IRelativePathResolver;
import org.junit.After;
import org.junit.Test;

/**
 * Loading through {@code load(StringProperties, ...)}, the path the Ant task and the dialogs use:
 * an unset key reads as the empty string, which must count as absent.
 */
public class FhirModelPropertiesTest {

	private FhirModel model;

	@After
	public void tearDown() {
		if (model != null) model.dispose();
	}

	private FhirModel load(StringProperties properties) throws Exception {
		model = new FhirModel();
		model.setName("FHIR");
		model.load(properties, (IRelativePathResolver) null);
		return model;
	}

	@Test
	public void storeReturnsFalseWithoutADirectoryOrServer() throws Exception {
		StringProperties p = new StringProperties();
		p.setProperty("name", "FHIR");
		p.setProperty(FhirModel.PROPERTY_FHIR_VERSION, "R4");
		load(p);
		assertFalse(model.store());
		assertTrue(model.allContents().isEmpty());
	}

	@Test
	public void emptyStringsAreAbsent() throws Exception {
		StringProperties p = new StringProperties();
		p.setProperty("name", "FHIR");
		p.setProperty(FhirModel.PROPERTY_DIRECTORY, "");
		p.setProperty(FhirModel.PROPERTY_SERVER_URL, "  ");
		p.setProperty(FhirModel.PROPERTY_RESOURCE_TYPES, "");
		load(p);
		assertFalse(model.store());
	}

	@Test
	public void emptyServerUrlWithServerSourceDoesNotConnect() throws Exception {
		StringProperties p = new StringProperties();
		p.setProperty("name", "FHIR");
		p.setProperty(FhirModel.PROPERTY_SOURCE_TYPE, FhirModel.SOURCE_TYPE_SERVER);
		p.setProperty(FhirModel.PROPERTY_SERVER_URL, "");
		load(p); // used to try to read "" as a server base URL
		assertFalse(model.store());
	}

	@Test
	public void aDirectoryStillStoresBack() throws Exception {
		File dir = Files.createTempDirectory("fhir-emc-store").toFile();
		StringProperties p = new StringProperties();
		p.setProperty("name", "FHIR");
		p.setProperty(FhirModel.PROPERTY_DIRECTORY, dir.getAbsolutePath());
		load(p);
		model.createInstance("Patient");
		assertTrue(model.store());
		assertEquals(1, dir.list().length);
		for (File f : dir.listFiles()) f.delete();
		dir.delete();
	}
}
