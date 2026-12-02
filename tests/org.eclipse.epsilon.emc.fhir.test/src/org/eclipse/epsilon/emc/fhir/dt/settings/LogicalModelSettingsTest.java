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

public class LogicalModelSettingsTest {

	private static StringProperties props(String... keyValues) {
		StringProperties p = new StringProperties();
		for (int i = 0; i < keyValues.length; i += 2) p.put(keyValues[i], keyValues[i + 1]);
		return p;
	}

	private static LogicalModelSettings of(String... keyValues) {
		return LogicalModelSettings.fromProperties(props(keyValues));
	}

	private static Problem only(List<Problem> problems) {
		assertEquals(problems.toString(), 1, problems.size());
		return problems.get(0);
	}

	@Test
	public void defaultsAreTheDriversDefaults() {
		LogicalModelSettings s = of();
		assertEquals("R4", s.fhirVersion());
		assertTrue(s.readOnLoad());
		assertNull(s.logicalModelDirectory());
		assertNull(s.packageId());
		assertNull(s.packageVersion());
		assertEquals(s, LogicalModelSettings.defaults());
	}

	@Test
	public void roundTripKeepsEveryKey() {
		StringProperties in = props("logicalModelDirectory", "/l", "fhirVersion", "R5",
			"packageId", "hl7.fhir.uv.tools.r4", "packageVersion", "1.1.2", "readOnLoad", "false");
		StringProperties out = new StringProperties();
		LogicalModelSettings.fromProperties(in).toProperties(out);
		assertEquals(in, out);
	}

	@Test
	public void anOmittedDirectoryIsAbsentNotEmpty() {
		StringProperties out = new StringProperties();
		out.put("logicalModelDirectory", "stale");
		of("logicalModelDirectory", "").toProperties(out);
		assertFalse(out.containsKey("logicalModelDirectory"));
	}

	@Test
	public void theDirectoryIsRequiredWhileReadingOnLoad() {
		Problem p = only(of().validate());
		assertEquals("logicalModelDirectory", p.property());
		assertTrue(p.isError());
		assertFalse(p.enforcedByDriver());
		assertTrue(of("logicalModelDirectory", "/l").validate().isEmpty());
	}

	@Test
	public void aPackageIdIsAnAlternativeToTheDirectory() {
		assertTrue(of("packageId", "hl7.fhir.uv.tools.r4").validate().isEmpty());
		assertTrue(of("packageId", "hl7.fhir.uv.tools.r4", "packageVersion", "1.1.2").validate().isEmpty());
	}

	@Test
	public void aBlankPackageIdIsAbsent() {
		StringProperties out = new StringProperties();
		out.put("packageId", "stale");
		out.put("packageVersion", "stale");
		of("packageId", " ", "packageVersion", "").toProperties(out);
		assertFalse(out.containsKey("packageId"));
		assertFalse(out.containsKey("packageVersion"));
		assertEquals("logicalModelDirectory", only(of("packageId", " ").validate()).property());
	}

	@Test
	public void aPackageVersionWithoutAnIdIsOnlyAWarning() {
		Problem p = only(of("logicalModelDirectory", "/l", "packageVersion", "1.0").validate());
		assertEquals("packageVersion", p.property());
		assertFalse(p.isError());
	}

	@Test
	public void theDirectoryIsNotRequiredWithoutReadOnLoadBecauseTheDriverDoesNotReadIt() {
		assertTrue(of("readOnLoad", "false").validate().isEmpty());
	}

	@Test
	public void anUnknownVersionIsOnlyAWarningBecauseTheDriverUsesR4() {
		Problem p = only(of("logicalModelDirectory", "/l", "fhirVersion", "R3").validate());
		assertEquals("fhirVersion", p.property());
		assertFalse(p.isError());
	}
}
