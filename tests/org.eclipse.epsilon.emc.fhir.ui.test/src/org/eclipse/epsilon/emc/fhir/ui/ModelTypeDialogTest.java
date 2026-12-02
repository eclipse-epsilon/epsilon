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
package org.eclipse.epsilon.emc.fhir.ui;

import static org.eclipse.epsilon.emc.fhir.ui.DialogHarness.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.Platform;
import org.eclipse.epsilon.common.dt.launching.dialogs.AbstractModelConfigurationDialog;
import org.eclipse.epsilon.common.dt.launching.dialogs.ModelTypeSelectionDialog;
import org.eclipse.epsilon.common.dt.launching.extensions.ModelTypeExtension;
import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;

/**
 * What the launch configuration's model picker works from: the {@code common.dt.modelType} registry of the
 * running workbench. Each FHIR type is listed once, and the dialog it names opens (in a workbench, which
 * the headless OSGi test cannot do) and stores a model of that very type.
 */
public class ModelTypeDialogTest {

	private static final String DT_BUNDLE = "org.eclipse.epsilon.emc.fhir.dt";

	/** type to a configuration that is valid for its dialog. */
	private static final Map<String, StringProperties> VALID = Map.of(
		"FHIR", props("directory", "/d"),
		"FHIRConformance", props("packageId", "a.b"),
		"FHIRLogicalModel", props("logicalModelDirectory", "/d"));

	private static List<IConfigurationElement> elementsOfType(String type) {
		List<IConfigurationElement> found = new ArrayList<>();
		for (IConfigurationElement e : Platform.getExtensionRegistry()
				.getConfigurationElementsFor("org.eclipse.epsilon.common.dt.modelType")) {
			if (type.equals(e.getAttribute("type"))) found.add(e);
		}
		return found;
	}

	@Test
	public void eachTypeIsListedOnceInTheWorkbenchRegistry() {
		for (String type : VALID.keySet()) {
			assertEquals(1, elementsOfType(type).size(), type + " must be listed exactly once");
			assertEquals(DT_BUNDLE, elementsOfType(type).get(0).getContributor().getName(), type);
		}
	}

	@Test
	public void eachRegisteredDialogInstantiatesOpensAndStoresItsOwnType() throws Exception {
		Bundle dt = Platform.getBundle(DT_BUNDLE);
		for (String type : VALID.keySet()) {
			IConfigurationElement e = elementsOfType(type).get(0);
			// the way the launch configuration tab does it
			AbstractModelConfigurationDialog dialog = ModelTypeExtension.forType(type).createDialog();
			assertEquals(dt.loadClass(e.getAttribute("dialog")), dialog.getClass(), type);

			StringProperties p = new StringProperties();
			p.putAll(VALID.get(type));
			p.put("type", type);
			p.put("name", "m");
			dialog.setBlockOnOpen(false);
			dialog.setProperties(p);
			dialog.open();
			pump();
			StringProperties stored = pressOk(dialog);
			assertEquals(type, stored.getProperty("type"), "the dialog registered for " + type);
		}
	}

	/**
	 * The "Select type of model" dialog of Models > Add, the real class of the launch configuration tab, lists
	 * each FHIR model type once without "Show all model types" being ticked.
	 */
	@Test
	public void thePickerListsEachFhirTypeOnce() {
		var window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
		ModelTypeSelectionDialog picker = new ModelTypeSelectionDialog(window.getShell());
		picker.setBlockOnOpen(false);
		picker.open();
		pump();
		try {
			List<String> labels = new ArrayList<>();
			for (Control c : all(picker.getShell())) {
				if (c instanceof Table t) {
					for (TableItem item : t.getItems()) labels.add(item.getText());
				}
			}
			for (String label : List.of("FHIR", "FHIR Conformance", "FHIR Logical Model")) {
				assertEquals(1, labels.stream().filter(label::equals).count(), label + " in the picker: " + labels);
			}
		} finally {
			picker.close();
			pump();
		}
	}
}
