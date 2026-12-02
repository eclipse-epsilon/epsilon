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

public class ConformanceModelSettingsTest {

	private static StringProperties props(String... keyValues) {
		StringProperties p = new StringProperties();
		for (int i = 0; i < keyValues.length; i += 2) p.put(keyValues[i], keyValues[i + 1]);
		return p;
	}

	private static ConformanceModelSettings of(String... keyValues) {
		return ConformanceModelSettings.fromProperties(props(keyValues));
	}

	private static Problem only(List<Problem> problems) {
		assertEquals(problems.toString(), 1, problems.size());
		return problems.get(0);
	}

	@Test
	public void defaultsAreTheDriversDefaults() {
		ConformanceModelSettings s = of();
		assertEquals("R4", s.fhirVersion());
		assertFalse(s.resolveDependencies());
		assertTrue(s.useBaseSpec());
		assertFalse(s.generateSnapshots());
		assertNull(s.conformanceDirectory());
		assertNull(s.packageFile());
		assertNull(s.packageId());
		assertNull(s.packageVersion());
		assertNull(s.packageIds());
		assertNull(s.terminologyServer());
		assertEquals(s, ConformanceModelSettings.defaults());
	}

	@Test
	public void roundTripKeepsEveryKey() {
		StringProperties in = props("fhirVersion", "R5", "conformanceDirectory", "/c", "packageFile", "/p.tgz",
			"packageId", "hl7.fhir.au.base", "packageVersion", "5.0.0", "packageIds", "a#1,b",
			"resolveDependencies", "true", "useBaseSpec", "false", "generateSnapshots", "true",
			"terminologyServer", "https://tx.example.org/fhir");
		StringProperties out = new StringProperties();
		ConformanceModelSettings.fromProperties(in).toProperties(out);
		assertEquals(in, out);
	}

	@Test
	public void omittedOptionalsAreAbsentNotEmpty() {
		StringProperties out = new StringProperties();
		out.put("terminologyServer", "stale");
		of("conformanceDirectory", "/c", "terminologyServer", "", "packageId", " ").toProperties(out);
		for (String key : new String[] { "terminologyServer", "packageId", "packageVersion", "packageFile", "packageIds" }) {
			assertFalse(key, out.containsKey(key));
		}
		assertEquals("/c", out.getProperty("conformanceDirectory"));
		assertEquals("true", out.getProperty("useBaseSpec"));
	}

	@Test
	public void booleansAreParsedAsTheDriverParsesThem() {
		assertTrue(of("resolveDependencies", "TRUE").resolveDependencies());
		assertFalse(of("useBaseSpec", "yes").useBaseSpec());
	}

	@Test
	public void atLeastOneSourceIsRequired() {
		Problem p = only(of().validate());
		assertTrue(p.isError());
		assertFalse(p.enforcedByDriver());
		assertTrue(p.message().contains("At least one source"));
		for (String[] source : new String[][] { { "conformanceDirectory", "/c" }, { "packageFile", "/p.tgz" },
				{ "packageId", "x" }, { "packageIds", "x#1" } }) {
			assertTrue(source[0], of(source).validate().isEmpty());
		}
	}

	@Test
	public void aListOfOnlyBlankEntriesIsNoSourceBecauseTheDriverSkipsThem() {
		assertTrue(only(of("packageIds", " , ,").validate()).message().contains("At least one source"));
	}

	@Test
	public void severalSourcesAtOnceAreLegalBecauseTheDriverLoadsThemAll() {
		assertTrue(of("conformanceDirectory", "/c", "packageFile", "/p.tgz", "packageId", "x", "packageIds", "y").validate().isEmpty());
	}

	@Test
	public void aPackageIdWithoutAVersionIsLegalBecauseTheDriverLoadsTheLatest() {
		assertTrue(of("packageId", "hl7.fhir.au.base").validate().isEmpty());
	}

	@Test
	public void aPackageVersionWithoutAnIdIsAWarning() {
		Problem p = only(of("conformanceDirectory", "/c", "packageVersion", "1").validate());
		assertEquals("packageVersion", p.property());
		assertFalse(p.isError());
	}

	@Test
	public void unsupportedVersionIsTheErrorTheDriverEnforces() {
		Problem p = only(of("conformanceDirectory", "/c", "fhirVersion", "R3").validate());
		assertEquals("fhirVersion", p.property());
		assertTrue(p.isError());
		assertTrue(p.enforcedByDriver());
		assertTrue(of("conformanceDirectory", "/c", "fhirVersion", "r5").validate().isEmpty());
	}

	@Test
	public void terminologyServerMustBeAnHttpUrlWhenSet() {
		for (String bad : new String[] { "tx.example.org/fhir", "ftp://tx/fhir", "http://" }) {
			Problem p = only(of("conformanceDirectory", "/c", "terminologyServer", bad).validate());
			assertEquals(bad, "terminologyServer", p.property());
			assertTrue(bad, p.isError());
			assertFalse(bad, p.enforcedByDriver());
		}
		assertTrue(of("conformanceDirectory", "/c", "terminologyServer", "https://tx.example.org/fhir").validate().isEmpty());
		assertTrue(of("conformanceDirectory", "/c", "terminologyServer", "").validate().isEmpty());
	}

	@Test
	public void snapshotsWithoutTheBaseSpecAreOnlyAWarning() {
		Problem p = only(of("conformanceDirectory", "/c", "generateSnapshots", "true", "useBaseSpec", "false").validate());
		assertEquals("generateSnapshots", p.property());
		assertFalse(p.isError());
		assertTrue(of("conformanceDirectory", "/c", "generateSnapshots", "true", "useBaseSpec", "true").validate().isEmpty());
		assertTrue(of("conformanceDirectory", "/c", "generateSnapshots", "false", "useBaseSpec", "false").validate().isEmpty());
	}

	@Test
	public void errorsComeBeforeWarnings() {
		List<Problem> problems = of("packageVersion", "1", "generateSnapshots", "true", "useBaseSpec", "false").validate();
		assertEquals(3, problems.size());
		assertTrue(problems.get(0).isError());
		assertFalse(problems.get(1).isError());
	}
}
