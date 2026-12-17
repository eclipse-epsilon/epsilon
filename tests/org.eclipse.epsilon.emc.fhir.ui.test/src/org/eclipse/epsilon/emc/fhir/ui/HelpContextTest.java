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

import java.util.Map;
import java.util.function.Supplier;

import org.eclipse.epsilon.common.dt.launching.dialogs.AbstractModelConfigurationDialog;
import org.eclipse.epsilon.emc.fhir.dt.ConformanceModelConfigurationDialog;
import org.eclipse.epsilon.emc.fhir.dt.FhirModelConfigurationDialog;
import org.eclipse.epsilon.emc.fhir.dt.LogicalModelConfigurationDialog;
import org.eclipse.help.HelpSystem;
import org.eclipse.help.IContext;
import org.eclipse.help.IHelpResource;
import org.eclipse.core.runtime.Platform;
import org.junit.jupiter.api.Test;

/**
 * F1 on a configuration dialog: the context id a dialog registers with the help system must be one that
 * {@code contexts.xml} of the doc bundle defines (the id is {@code <plugin id>.<context id>}), with a text
 * and a topic whose page exists in the doc bundle. Not a rendering of the help view, only the chain up to it.
 */
public class HelpContextTest {

	private static final String DOC_BUNDLE = "org.eclipse.epsilon.emc.fhir.doc";
	/** the HelpSystem key under which setHelp stores a context id in a control's data */
	private static final String HELP_KEY = "org.eclipse.ui.help";

	private static final Map<String, Supplier<? extends AbstractModelConfigurationDialog>> DIALOGS = Map.of(
		DOC_BUNDLE + ".fhir_dialog", FhirModelConfigurationDialog::new,
		DOC_BUNDLE + ".conformance_dialog", ConformanceModelConfigurationDialog::new,
		DOC_BUNDLE + ".logical_dialog", LogicalModelConfigurationDialog::new);

	@Test
	public void eachDialogNamesAContextTheDocBundleDefines() {
		assertNotNull(Platform.getBundle(DOC_BUNDLE), "the doc bundle is in the runtime");
		for (var entry : DIALOGS.entrySet()) {
			String id = entry.getKey();
			AbstractModelConfigurationDialog d = open(entry.getValue(), null);
			try {
				assertEquals(id, d.getShell().getData(HELP_KEY), "the dialog shell's help context");
				IContext context = HelpSystem.getContext(id);
				assertNotNull(context, "contexts.xml defines no context " + id);
				assertFalse(context.getText() == null || context.getText().isBlank(), id + " has no description");
				IHelpResource[] topics = context.getRelatedTopics();
				assertEquals(1, topics.length, id + " topics");
				String href = topics[0].getHref();
				// the href is /<plugin id>/<path>
				assertTrue(href.startsWith("/" + DOC_BUNDLE + "/"), href);
				assertNotNull(Platform.getBundle(DOC_BUNDLE).getEntry(href.substring(DOC_BUNDLE.length() + 2)),
					"the page " + href + " is not packaged in the doc bundle");
			} finally {
				close(d);
			}
		}
	}
}
