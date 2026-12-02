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
import org.eclipse.epsilon.eol.models.IModel;
import org.junit.jupiter.api.Test;

/**
 * {@link FhirLogicalModelLoadTask} is dead code in this repository (the Ant {@code type="FHIRLogicalModel"}
 * goes through the {@code dt} bundle's model-type registration), kept for its API (fold-in task 6.1):
 * this pins that API.
 */
public class FhirLogicalModelLoadTaskTest {

	@Test
	public void createModelStillLoadsADriverFromProperties() throws Exception {
		StringProperties properties = new StringProperties();
		properties.put(FhirLogicalModelDriver.PROPERTY_LOGICAL_MODEL_DIRECTORY, "test-resources/logical-golden/corpus/blood-pressure" /* relative: to the working directory, as for store */);
		properties.put(FhirLogicalModelDriver.PROPERTY_FHIR_VERSION, "R5");
		IModel model = FhirLogicalModelLoadTask.createModel("Loaded", properties);
		try {
			assertEquals("Loaded", model.getName());
			assertInstanceOf(FhirLogicalModelDriver.class, model);
			assertEquals(1, model.getAllOfType("LogicalModel").size());
			assertEquals("R5", ((FhirLogicalModelDriver) model).getFhirVersion());
		} finally {
			model.dispose();
		}
	}
}
