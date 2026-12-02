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

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.emc.fhir.dt.LogicalModelConfigurationDialog;
import org.eclipse.epsilon.emc.fhir.logical.FhirLogicalModelDriver;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.Test;

/** The {@code FHIRLogicalModel} dialog, opened in a workbench. */
public class LogicalDialogTest {

	private static LogicalModelConfigurationDialog open(StringProperties p) {
		return DialogHarness.open(LogicalModelConfigurationDialog::new, p);
	}

	@Test
	public void fillingTheFieldsAndPressingOkStoresTheProperties() {
		LogicalModelConfigurationDialog d = open(null);
		Shell s = d.getShell();
		type(text(s, "Name:"), "airport");
		type(text(s, "Aliases:"), "ap");
		type(text(s, "Directory:"), "/models/logical");
		type(text(s, "Package id:"), "hl7.fhir.uv.tools.r4");
		type(text(s, "Package version:"), "1.1.2");
		choose(combo(s, "FHIR version:"), "R5");
		check(button(s, "Store on disposal"), true);

		StringProperties p = pressOk(d);
		assertEquals("FHIRLogicalModel", p.getProperty("type"));
		assertEquals("airport", p.getProperty("name"));
		assertEquals("ap", p.getProperty("aliases"));
		assertEquals("/models/logical", p.getProperty(FhirLogicalModelDriver.PROPERTY_LOGICAL_MODEL_DIRECTORY));
		assertEquals("R5", p.getProperty(FhirLogicalModelDriver.PROPERTY_FHIR_VERSION));
		assertEquals("hl7.fhir.uv.tools.r4", p.getProperty(FhirLogicalModelDriver.PROPERTY_PACKAGE_ID));
		assertEquals("1.1.2", p.getProperty(FhirLogicalModelDriver.PROPERTY_PACKAGE_VERSION));
		assertEquals("true", p.getProperty(FhirLogicalModelDriver.PROPERTY_READ_ON_LOAD));
		assertEquals("true", p.getProperty("storeOnDisposal"));
	}

	@Test
	public void aNewModelReadsOnLoadAndDoesNotStoreOnDisposal() {
		LogicalModelConfigurationDialog d = open(null);
		Shell s = d.getShell();
		assertTrue(button(s, "Read on load").getSelection());
		assertFalse(button(s, "Store on disposal").getSelection());
		assertEquals("R4", combo(s, "FHIR version:").getText());
	}

	@Test
	public void existingPropertiesAreShownAndRoundTrip() {
		StringProperties in = props("type", "FHIRLogicalModel", "name", "lm", "aliases", "", "fhirVersion", "R5",
			"logicalModelDirectory", "/lm", "packageId", "p.id", "packageVersion", "2.0", "readOnLoad", "false", "storeOnDisposal", "true");
		LogicalModelConfigurationDialog d = open(in);
		Shell s = d.getShell();
		assertEquals("/lm", text(s, "Directory:").getText());
		assertEquals("R5", combo(s, "FHIR version:").getText());
		assertEquals("p.id", text(s, "Package id:").getText());
		assertEquals("2.0", text(s, "Package version:").getText());
		assertFalse(button(s, "Read on load").getSelection());
		assertTrue(button(s, "Store on disposal").getSelection());
		StringProperties out = pressOk(d);
		assertEquals(in.stringPropertyNames(), out.stringPropertyNames());
		for (String key : in.stringPropertyNames()) assertEquals(in.getProperty(key), out.getProperty(key), key);
	}

	@Test
	public void readingOnLoadNeedsADirectoryButNotReadingDoesNot() {
		LogicalModelConfigurationDialog d = open(null);
		try {
			Shell s = d.getShell();
			assertFalse(ok(s).isEnabled());
			assertTrue(showsMessage(s, "directory or a package id is required"), "title area shows: " + labels(s));
			check(button(s, "Read on load"), false);
			assertTrue(ok(s).isEnabled(), "an empty model needs no directory");
			assertTrue(text(s, "Directory:").isEnabled(), "store on disposal writes to the directory");
			check(button(s, "Read on load"), true);
			assertFalse(ok(s).isEnabled());
			type(text(s, "Directory:"), "/lm");
			assertTrue(ok(s).isEnabled());
		} finally {
			close(d);
		}
	}

	@Test
	public void anUnreadModelWithoutDirectoryStoresNoDirectoryKey() {
		LogicalModelConfigurationDialog d = open(null);
		Shell s = d.getShell();
		type(text(s, "Name:"), "empty");
		check(button(s, "Read on load"), false);
		StringProperties p = pressOk(d);
		assertFalse(p.hasProperty(FhirLogicalModelDriver.PROPERTY_LOGICAL_MODEL_DIRECTORY));
		assertEquals("false", p.getProperty(FhirLogicalModelDriver.PROPERTY_READ_ON_LOAD));
	}

	@Test
	public void aPackageIdAloneSatisfiesTheSourceRequirement() {
		LogicalModelConfigurationDialog d = open(null);
		try {
			Shell s = d.getShell();
			assertFalse(ok(s).isEnabled());
			type(text(s, "Package id:"), "hl7.fhir.uv.tools.r4");
			assertTrue(ok(s).isEnabled());
			type(text(s, "Package id:"), "");
			assertFalse(ok(s).isEnabled());
		} finally {
			close(d);
		}
	}

	@Test
	public void anUnsetPackageStoresNoPackageKeys() {
		LogicalModelConfigurationDialog d = open(null);
		Shell s = d.getShell();
		type(text(s, "Directory:"), "/lm");
		StringProperties p = pressOk(d);
		assertFalse(p.hasProperty(FhirLogicalModelDriver.PROPERTY_PACKAGE_ID));
		assertFalse(p.hasProperty(FhirLogicalModelDriver.PROPERTY_PACKAGE_VERSION));
	}
}
