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
import org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel;
import org.eclipse.epsilon.emc.fhir.dt.ConformanceModelConfigurationDialog;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.Test;

/** The {@code FHIRConformance} model dialog, opened in a workbench. */
public class ConformanceDialogTest {

	private static ConformanceModelConfigurationDialog open(StringProperties p) {
		return DialogHarness.open(ConformanceModelConfigurationDialog::new, p);
	}

	@Test
	public void fillingEveryFieldAndPressingOkStoresTheProperties() {
		ConformanceModelConfigurationDialog d = open(null);
		Shell s = d.getShell();
		type(text(s, "Name:"), "au");
		choose(combo(s, "FHIR version:"), "R5");
		type(text(s, "Directory:"), "/ig/resources");
		type(text(s, "Package file:"), "/ig/package.tgz");
		type(text(s, "Package id:"), "hl7.fhir.au.base");
		type(text(s, "Package version:"), "4.1.0");
		type(text(s, "Package ids:"), "hl7.terminology#6.0.0,hl7.fhir.uv.extensions");
		check(button(s, "Resolve dependencies of packages"), true);
		check(button(s, "Use the FHIR core specification"), false);
		check(button(s, "Generate missing snapshots on load"), true);
		type(text(s, "Terminology server:"), "https://tx.fhir.org/r4");

		StringProperties p = pressOk(d);
		assertEquals("FHIRConformance", p.getProperty("type"));
		assertEquals("au", p.getProperty("name"));
		assertEquals("R5", p.getProperty(FhirConformanceModel.PROPERTY_FHIR_VERSION));
		assertEquals("/ig/resources", p.getProperty(FhirConformanceModel.PROPERTY_CONFORMANCE_DIRECTORY));
		assertEquals("/ig/package.tgz", p.getProperty(FhirConformanceModel.PROPERTY_PACKAGE_FILE));
		assertEquals("hl7.fhir.au.base", p.getProperty(FhirConformanceModel.PROPERTY_PACKAGE_ID));
		assertEquals("4.1.0", p.getProperty(FhirConformanceModel.PROPERTY_PACKAGE_VERSION));
		assertEquals("hl7.terminology#6.0.0,hl7.fhir.uv.extensions", p.getProperty(FhirConformanceModel.PROPERTY_PACKAGE_IDS));
		assertEquals("true", p.getProperty(FhirConformanceModel.PROPERTY_RESOLVE_DEPENDENCIES));
		assertEquals("false", p.getProperty(FhirConformanceModel.PROPERTY_USE_BASE_SPEC));
		assertEquals("true", p.getProperty(FhirConformanceModel.PROPERTY_GENERATE_SNAPSHOTS));
		assertEquals("https://tx.fhir.org/r4", p.getProperty(FhirConformanceModel.PROPERTY_TERMINOLOGY_SERVER));
	}

	@Test
	public void theDefaultsAreStoredForASinglePackage() {
		ConformanceModelConfigurationDialog d = open(null);
		Shell s = d.getShell();
		type(text(s, "Name:"), "core");
		type(text(s, "Package id:"), "hl7.fhir.au.base");
		StringProperties p = pressOk(d);
		assertEquals("R4", p.getProperty(FhirConformanceModel.PROPERTY_FHIR_VERSION));
		assertEquals("false", p.getProperty(FhirConformanceModel.PROPERTY_RESOLVE_DEPENDENCIES));
		assertEquals("true", p.getProperty(FhirConformanceModel.PROPERTY_USE_BASE_SPEC));
		assertEquals("false", p.getProperty(FhirConformanceModel.PROPERTY_GENERATE_SNAPSHOTS));
		for (String absent : new String[] { FhirConformanceModel.PROPERTY_CONFORMANCE_DIRECTORY,
				FhirConformanceModel.PROPERTY_PACKAGE_FILE, FhirConformanceModel.PROPERTY_PACKAGE_VERSION,
				FhirConformanceModel.PROPERTY_PACKAGE_IDS, FhirConformanceModel.PROPERTY_TERMINOLOGY_SERVER }) {
			assertFalse(p.hasProperty(absent), absent + " is not stored when empty");
		}
	}

	@Test
	public void existingPropertiesAreShownAndRoundTrip() {
		StringProperties in = props("type", "FHIRConformance", "name", "ig", "aliases", "x", "fhirVersion", "R5",
			"conformanceDirectory", "/ig", "packageFile", "/ig/p.tgz", "packageId", "a.b", "packageVersion", "1.2.3",
			"packageIds", "c.d#1.0", "resolveDependencies", "true", "useBaseSpec", "false", "generateSnapshots", "true",
			"terminologyServer", "http://tx.example/r5", "readOnLoad", "true", "storeOnDisposal", "false");
		ConformanceModelConfigurationDialog d = open(in);
		Shell s = d.getShell();
		assertEquals("R5", combo(s, "FHIR version:").getText());
		assertEquals("/ig", text(s, "Directory:").getText());
		assertEquals("1.2.3", text(s, "Package version:").getText());
		assertTrue(button(s, "Resolve dependencies of packages").getSelection());
		assertFalse(button(s, "Use the FHIR core specification").getSelection());
		assertEquals("http://tx.example/r5", text(s, "Terminology server:").getText());
		StringProperties out = pressOk(d);
		assertEquals(in.stringPropertyNames(), out.stringPropertyNames());
		for (String key : in.stringPropertyNames()) assertEquals(in.getProperty(key), out.getProperty(key), key);
	}

	@Test
	public void withoutASourceTheErrorShowsAndOkIsDisabled() {
		ConformanceModelConfigurationDialog d = open(null);
		try {
			Shell s = d.getShell();
			assertFalse(ok(s).isEnabled());
			assertTrue(showsMessage(s, "At least one source is required"), "title area shows: " + labels(s));
			type(text(s, "Package ids:"), " , ");
			assertFalse(ok(s).isEnabled(), "blank package ids are no source");
			type(text(s, "Directory:"), "/ig");
			assertTrue(ok(s).isEnabled());
			type(text(s, "Directory:"), "");
			assertFalse(ok(s).isEnabled());
		} finally {
			close(d);
		}
	}

	@Test
	public void aTerminologyServerMustBeAnHttpUrl() {
		ConformanceModelConfigurationDialog d = open(null);
		try {
			Shell s = d.getShell();
			type(text(s, "Package id:"), "a.b");
			assertTrue(ok(s).isEnabled());
			type(text(s, "Terminology server:"), "tx.fhir.org/r4");
			assertFalse(ok(s).isEnabled());
			assertTrue(showsMessage(s, "terminology server must be an http or https URL"), "title area shows: " + labels(s));
			type(text(s, "Terminology server:"), "https://tx.fhir.org/r4");
			assertTrue(ok(s).isEnabled());
		} finally {
			close(d);
		}
	}

	@Test
	public void packageOptionsAreEnabledOnlyOncePackagesAreNamed() {
		ConformanceModelConfigurationDialog d = open(null);
		try {
			Shell s = d.getShell();
			assertFalse(button(s, "Resolve dependencies of packages").isEnabled());
			assertTrue(text(s, "Package id:").isEnabled());
			type(text(s, "Package ids:"), "a.b#1.0");
			assertTrue(button(s, "Resolve dependencies of packages").isEnabled());
			type(text(s, "Package ids:"), "");
			type(text(s, "Package id:"), "a.b");
			assertTrue(button(s, "Resolve dependencies of packages").isEnabled());
			type(text(s, "Package id:"), "");
			type(text(s, "Package file:"), "/p.tgz");
			assertTrue(button(s, "Resolve dependencies of packages").isEnabled());
		} finally {
			close(d);
		}
	}

	/** A version without a package id warns about a field the user can still edit, and clearing it removes the warning. */
	@Test
	public void aPackageVersionWithoutAnIdWarnsAndCanBeCleared() {
		ConformanceModelConfigurationDialog d = open(props("type", "FHIRConformance", "conformanceDirectory", "/ig",
			"packageVersion", "1.2.3"));
		try {
			Shell s = d.getShell();
			assertTrue(text(s, "Package version:").isEnabled(), "the field the warning is about must be editable");
			assertTrue(showsMessage(s, "package version is ignored"), "shows: " + labels(s));
			type(text(s, "Package version:"), "");
			assertFalse(showsMessage(s, "package version is ignored"), "shows: " + labels(s));
			StringProperties p = pressOk(d);
			assertTrue(p.getProperty(FhirConformanceModel.PROPERTY_PACKAGE_VERSION, "").isBlank(), "no stale version is stored");
		} finally {
			close(d);
		}
	}

	@Test
	public void snapshotsWithoutTheCoreSpecificationAreOnlyAWarning() {
		ConformanceModelConfigurationDialog d = open(null);
		try {
			Shell s = d.getShell();
			type(text(s, "Directory:"), "/ig");
			check(button(s, "Generate missing snapshots on load"), true);
			check(button(s, "Use the FHIR core specification"), false);
			assertTrue(ok(s).isEnabled());
			assertTrue(showsMessage(s, "without the base specification"), "title area shows: " + labels(s));
		} finally {
			close(d);
		}
	}

	@Test
	public void thereAreNoLoadOrStoreOptionsBecauseTheDriverHonoursNeither() {
		ConformanceModelConfigurationDialog d = open(null);
		try {
			assertFalse(hasButton(d.getShell(), "Store on disposal"));
			assertFalse(hasButton(d.getShell(), "Read on load"));
		} finally {
			close(d);
		}
	}
}
