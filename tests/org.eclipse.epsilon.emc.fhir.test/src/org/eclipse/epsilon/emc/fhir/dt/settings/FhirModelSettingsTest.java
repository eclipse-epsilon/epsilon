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
package org.eclipse.epsilon.emc.fhir.dt.settings;

import static org.junit.Assert.*;

import java.util.List;

import org.eclipse.epsilon.common.util.StringProperties;
import org.junit.Test;

public class FhirModelSettingsTest {

	private static StringProperties props(String... keyValues) {
		StringProperties p = new StringProperties();
		for (int i = 0; i < keyValues.length; i += 2) p.put(keyValues[i], keyValues[i + 1]);
		return p;
	}

	private static Problem only(List<Problem> problems) {
		assertEquals(problems.toString(), 1, problems.size());
		return problems.get(0);
	}

	@Test
	public void defaultsAreTheDriversDefaults() {
		FhirModelSettings s = FhirModelSettings.fromProperties(new StringProperties());
		assertEquals("R4", s.fhirVersion());
		assertEquals("file", s.sourceType());
		assertNull(s.directory());
		assertNull(s.serverUrl());
		assertNull(s.resourceTypes());
		assertEquals(s, FhirModelSettings.defaults());
	}

	@Test
	public void roundTripKeepsEveryKey() {
		StringProperties in = props("fhirVersion", "R5", "sourceType", "server", "directory", "/d",
			"serverUrl", "http://localhost:8080/fhir", "resourceTypes", "Patient,Observation");
		StringProperties out = new StringProperties();
		FhirModelSettings.fromProperties(in).toProperties(out);
		assertEquals(in, out);
	}

	@Test
	public void omittedOptionalsAreAbsentNotEmpty() {
		StringProperties out = new StringProperties();
		out.put("serverUrl", "stale");
		FhirModelSettings.fromProperties(props("directory", "/d", "serverUrl", "  ", "resourceTypes", "")).toProperties(out);
		assertFalse(out.containsKey("serverUrl"));
		assertFalse(out.containsKey("resourceTypes"));
		assertEquals("/d", out.getProperty("directory"));
	}

	@Test
	public void fileSourceNeedsADirectory() {
		Problem p = only(FhirModelSettings.defaults().validate());
		assertEquals("directory", p.property());
		assertTrue(p.isError());
		assertTrue(FhirModelSettings.fromProperties(props("directory", "/d")).validate().isEmpty());
	}

	@Test
	public void serverSourceNeedsAnHttpUrl() {
		Problem missing = only(FhirModelSettings.fromProperties(props("sourceType", "server")).validate());
		assertEquals("serverUrl", missing.property());
		assertTrue(missing.isError());
		assertTrue(missing.message().toLowerCase().contains("server url"));
		for (String bad : new String[] { "localhost:8080/fhir", "ftp://host/fhir", "http://", "not a url", "/just/a/path" }) {
			Problem p = only(FhirModelSettings.fromProperties(props("sourceType", "server", "serverUrl", bad)).validate());
			assertEquals(bad, "serverUrl", p.property());
			assertTrue(bad, p.isError());
		}
		for (String good : new String[] { "http://localhost:8080/fhir", "https://r4.example.org/fhir", "HTTP://EXAMPLE.ORG/fhir" }) {
			assertTrue(good, FhirModelSettings.fromProperties(props("sourceType", "server", "serverUrl", good)).validate().isEmpty());
		}
	}

	@Test
	public void theDirectoryIsNotNeededForAServerNorTheUrlForAFile() {
		assertTrue(FhirModelSettings.fromProperties(props("sourceType", "server", "serverUrl", "http://h/fhir")).validate().isEmpty());
		assertTrue(FhirModelSettings.fromProperties(props("directory", "/d", "serverUrl", "garbage")).validate().isEmpty());
	}

	@Test
	public void anUnknownVersionIsOnlyAWarningBecauseTheDriverUsesR4() {
		Problem p = only(FhirModelSettings.fromProperties(props("fhirVersion", "R3", "directory", "/d")).validate());
		assertEquals("fhirVersion", p.property());
		assertFalse(p.isError());
		assertTrue(FhirModelSettings.fromProperties(props("fhirVersion", "r5", "directory", "/d")).validate().isEmpty());
	}

	@Test
	public void anUnknownSourceTypeIsAWarningAndReadsTheDirectoryAsTheDriverDoes() {
		Problem p = only(FhirModelSettings.fromProperties(props("sourceType", "Server", "directory", "/d")).validate());
		assertEquals("sourceType", p.property());
		assertFalse(p.isError());
		assertFalse(FhirModelSettings.fromProperties(props("sourceType", "Server", "directory", "/d")).isServer());
	}

	@Test
	public void resourceTypesWithSpacesAreWarnedAboutBecauseTheDriverDoesNotTrim() {
		Problem p = only(FhirModelSettings.fromProperties(props("sourceType", "server", "serverUrl", "http://h/fhir",
			"resourceTypes", "Patient, Observation")).validate());
		assertEquals("resourceTypes", p.property());
		assertFalse(p.isError());
		assertTrue(FhirModelSettings.fromProperties(props("sourceType", "server", "serverUrl", "http://h/fhir",
			"resourceTypes", "Patient,Observation")).validate().isEmpty());
	}

	@Test
	public void errorsComeBeforeWarnings() {
		List<Problem> problems = FhirModelSettings.fromProperties(props("fhirVersion", "R3")).validate();
		assertEquals(2, problems.size());
		assertTrue(problems.get(0).isError());
		assertFalse(problems.get(1).isError());
	}

	@Test
	public void noRuleIsEnforcedByTheDriver() {
		FhirModelSettings.fromProperties(props("sourceType", "server", "fhirVersion", "R3")).validate()
			.forEach(p -> assertFalse(p.toString(), p.enforcedByDriver()));
	}
}
