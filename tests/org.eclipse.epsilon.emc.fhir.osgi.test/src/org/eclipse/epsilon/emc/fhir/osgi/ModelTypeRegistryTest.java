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
package org.eclipse.epsilon.emc.fhir.osgi;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.Platform;
import org.eclipse.epsilon.common.dt.launching.dialogs.AbstractModelConfigurationDialog;
import org.eclipse.epsilon.eol.models.IModel;
import org.junit.jupiter.api.Test;

/**
 * The {@code org.eclipse.epsilon.common.dt.modelType} registry as Equinox read it from the packaged
 * bundles: each FHIR type is declared exactly once (a second declaration would list it twice in the
 * launch configuration's model picker), by the dt bundle, and names a dialog class that loads and is a
 * model configuration dialog. The dialogs are not instantiated: their constructor needs a workbench.
 */
public class ModelTypeRegistryTest {

	private static final String DT_BUNDLE = "org.eclipse.epsilon.emc.fhir.dt";
	private static final Map<String, String> TYPE_TO_MODEL = Map.of(
		"FHIR", "org.eclipse.epsilon.emc.fhir.FhirModel",
		"FHIRConformance", "org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel",
		"FHIRLogicalModel", "org.eclipse.epsilon.emc.fhir.logical.FhirLogicalModelDriver");

	private static List<IConfigurationElement> elementsOfType(String type) {
		List<IConfigurationElement> found = new ArrayList<>();
		for (IConfigurationElement e : Platform.getExtensionRegistry()
				.getConfigurationElementsFor("org.eclipse.epsilon.common.dt.modelType")) {
			if (type.equals(e.getAttribute("type"))) found.add(e);
		}
		return found;
	}

	@Test
	public void eachTypeIsDeclaredExactlyOnceByTheDtBundle() {
		for (String type : TYPE_TO_MODEL.keySet()) {
			List<IConfigurationElement> elements = elementsOfType(type);
			assertEquals(1, elements.size(), type + " must be registered exactly once, found " + elements.size());
			assertEquals(DT_BUNDLE, elements.get(0).getContributor().getName(), type);
		}
	}

	@Test
	public void eachTypeNamesALoadableDialogAndModel() throws Exception {
		for (var entry : TYPE_TO_MODEL.entrySet()) {
			IConfigurationElement e = elementsOfType(entry.getKey()).get(0);
			assertEquals(entry.getValue(), e.getAttribute("class"), entry.getKey());
			String dialog = e.getAttribute("dialog");
			assertNotNull(dialog, entry.getKey() + " names no dialog");
			assertFalse(dialog.isBlank(), entry.getKey() + " names no dialog");
			var bundle = Platform.getBundle(DT_BUNDLE);
			assertNotNull(bundle, "the dt bundle is in the runtime");
			assertTrue(AbstractModelConfigurationDialog.class.isAssignableFrom(bundle.loadClass(dialog)), dialog);
			// the model class is loaded by the declaring (dt) bundle, so it must see the driver
			assertTrue(IModel.class.isAssignableFrom(bundle.loadClass(e.getAttribute("class"))), entry.getKey());
			assertNotNull(e.getAttribute("label"), entry.getKey());
			assertNotNull(bundle.getEntry(e.getAttribute("icon")), entry.getKey() + " icon " + e.getAttribute("icon") + " is packaged in the dt bundle");
		}
	}
}
