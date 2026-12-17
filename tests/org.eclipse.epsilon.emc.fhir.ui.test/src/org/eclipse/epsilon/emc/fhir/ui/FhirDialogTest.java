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
import org.eclipse.epsilon.emc.fhir.FhirModel;
import org.eclipse.epsilon.emc.fhir.dt.FhirModelConfigurationDialog;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.Test;

/** The {@code FHIR} model dialog, opened in a workbench. */
public class FhirDialogTest {

	private static FhirModelConfigurationDialog open(StringProperties p) {
		return DialogHarness.open(FhirModelConfigurationDialog::new, p);
	}

	@Test
	public void fillingTheServerSourceAndPressingOkStoresTheProperties() {
		FhirModelConfigurationDialog d = open(null);
		Shell s = d.getShell();
		type(text(s, "Name:"), "patients");
		type(text(s, "Aliases:"), "p, pts");
		choose(combo(s, "FHIR version:"), "R5");
		select(button(s, "Server"));
		type(text(s, "Server URL:"), "http://localhost:8080/fhir");
		type(text(s, "Resource types:"), "Patient,Observation");
		check(button(s, "Store on disposal"), true);

		StringProperties p = pressOk(d);
		assertEquals("FHIR", p.getProperty("type"));
		assertEquals("patients", p.getProperty("name"));
		assertEquals("p, pts", p.getProperty("aliases"));
		assertEquals("R5", p.getProperty(FhirModel.PROPERTY_FHIR_VERSION));
		assertEquals("server", p.getProperty(FhirModel.PROPERTY_SOURCE_TYPE));
		assertEquals("http://localhost:8080/fhir", p.getProperty(FhirModel.PROPERTY_SERVER_URL));
		assertEquals("Patient,Observation", p.getProperty(FhirModel.PROPERTY_RESOURCE_TYPES));
		assertEquals("true", p.getProperty("storeOnDisposal"));
		assertFalse(p.hasProperty(FhirModel.PROPERTY_DIRECTORY), "an empty optional field is not stored");
	}

	@Test
	public void theFileSourceStoresTheDirectoryAndTheDefaults() {
		FhirModelConfigurationDialog d = open(null);
		Shell s = d.getShell();
		type(text(s, "Name:"), "files");
		type(text(s, "Directory:"), "/data/fhir");

		StringProperties p = pressOk(d);
		assertEquals("R4", p.getProperty(FhirModel.PROPERTY_FHIR_VERSION));
		assertEquals("file", p.getProperty(FhirModel.PROPERTY_SOURCE_TYPE));
		assertEquals("/data/fhir", p.getProperty(FhirModel.PROPERTY_DIRECTORY));
		assertEquals("false", p.getProperty("storeOnDisposal"), "a new model does not store on disposal");
		assertFalse(p.hasProperty(FhirModel.PROPERTY_SERVER_URL));
		assertFalse(p.hasProperty(FhirModel.PROPERTY_RESOURCE_TYPES));
	}

	/** An empty list does not load every type: the server source falls back to Patient and Observation. */
	@Test
	public void resourceTypesTooltipStatesTheServerDefault() {
		FhirModelConfigurationDialog d = open(new StringProperties());
		String tip = text(d.getShell(), "Resource types:").getToolTipText();
		assertTrue(tip.contains("Patient and Observation only"), tip);
		assertFalse(tip.contains("Empty loads every type"), tip);
	}

	@Test
	public void existingPropertiesAreShownAndRoundTrip() {
		StringProperties in = props("type", "FHIR", "name", "srv", "aliases", "a,b", "fhirVersion", "R5",
			"sourceType", "server", "serverUrl", "https://example.org/fhir", "resourceTypes", "Patient",
			"storeOnDisposal", "true", "readOnLoad", "false");
		FhirModelConfigurationDialog d = open(in);
		Shell s = d.getShell();
		assertEquals("srv", text(s, "Name:").getText());
		assertEquals("R5", combo(s, "FHIR version:").getText());
		assertTrue(button(s, "Server").getSelection());
		assertFalse(button(s, "Files").getSelection());
		assertEquals("https://example.org/fhir", text(s, "Server URL:").getText());
		assertEquals("Patient", text(s, "Resource types:").getText());
		assertTrue(button(s, "Store on disposal").getSelection());
		assertTrue(ok(s).isEnabled());

		StringProperties out = pressOk(d);
		for (String key : in.stringPropertyNames()) {
			assertEquals(in.getProperty(key), out.getProperty(key), key);
		}
		assertEquals(in.stringPropertyNames(), out.stringPropertyNames(), "no key added or dropped");
	}

	@Test
	public void cancelLeavesThePropertiesAlone() {
		StringProperties in = props("type", "FHIR", "name", "x", "directory", "/d");
		FhirModelConfigurationDialog d = open(in);
		type(text(d.getShell(), "Name:"), "changed");
		pressCancel(d);
		assertSame(in, d.getProperties());
		assertEquals("x", d.getProperties().getProperty("name"));
	}

	@Test
	public void aNewFileModelWithoutDirectoryShowsTheErrorAndDisablesOk() {
		FhirModelConfigurationDialog d = open(null);
		try {
			Shell s = d.getShell();
			assertFalse(ok(s).isEnabled());
			assertTrue(showsMessage(s, "directory is required"), "title area shows: " + labels(s));
			type(text(s, "Directory:"), "/data/fhir");
			assertTrue(ok(s).isEnabled());
			assertFalse(showsMessage(s, "directory is required"));
			type(text(s, "Directory:"), "  ");
			assertFalse(ok(s).isEnabled());
		} finally {
			close(d);
		}
	}

	@Test
	public void theServerSourceNeedsAnHttpUrl() {
		FhirModelConfigurationDialog d = open(null);
		try {
			Shell s = d.getShell();
			select(button(s, "Server"));
			assertFalse(ok(s).isEnabled());
			assertTrue(showsMessage(s, "server URL is required"), "title area shows: " + labels(s));
			type(text(s, "Server URL:"), "ftp://example.org/fhir");
			assertFalse(ok(s).isEnabled());
			assertTrue(showsMessage(s, "http or https"));
			type(text(s, "Server URL:"), "http://localhost:8080/fhir");
			assertTrue(ok(s).isEnabled());
			// going back to files makes the (empty) directory the problem again
			select(button(s, "Files"));
			assertFalse(ok(s).isEnabled());
			assertTrue(showsMessage(s, "directory is required"));
		} finally {
			close(d);
		}
	}

	@Test
	public void aWarningDoesNotBlockOk() {
		FhirModelConfigurationDialog d = open(props("type", "FHIR", "name", "w", "sourceType", "server",
			"serverUrl", "http://localhost/fhir", "resourceTypes", "Patient, Observation"));
		try {
			Shell s = d.getShell();
			assertTrue(ok(s).isEnabled());
			assertTrue(showsMessage(s, "surrounding spaces"), "title area shows: " + labels(s));
		} finally {
			close(d);
		}
	}

	@Test
	public void theControlsOfTheOtherSourceTypeAreDisabled() {
		FhirModelConfigurationDialog d = open(null);
		try {
			Shell s = d.getShell();
			assertTrue(text(s, "Directory:").isEnabled());
			assertTrue(button(s, "Browse File System...").isEnabled());
			assertFalse(text(s, "Server URL:").isEnabled());
			assertFalse(text(s, "Resource types:").isEnabled());
			select(button(s, "Server"));
			assertFalse(text(s, "Directory:").isEnabled());
			assertTrue(text(s, "Server URL:").isEnabled());
			assertTrue(text(s, "Resource types:").isEnabled());
		} finally {
			close(d);
		}
	}

	@Test
	public void anUnsupportedVersionSurvivesARoundTrip() {
		FhirModelConfigurationDialog d = open(props("type", "FHIR", "name", "v", "directory", "/d", "fhirVersion", "R3"));
		StringProperties out = pressOk(d);
		assertEquals("R3", out.getProperty("fhirVersion"));
	}
}
