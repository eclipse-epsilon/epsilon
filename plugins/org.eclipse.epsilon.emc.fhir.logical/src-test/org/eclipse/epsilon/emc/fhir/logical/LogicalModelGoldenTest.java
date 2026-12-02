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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Golden tests (fold-in task 1.1) for the logical driver's serialised output: for every
 * case under {@code test-resources/logical-golden/corpus}, load the StructureDefinitions with the
 * given FHIR version, write them with {@code store()} and {@code storeFsh()}, and compare with the
 * checked-in files in {@code expected/<case>/<version>}.
 *
 * <p>These tests characterised the Ecore-backed driver, quirks included (see the corpus
 * README), and run unchanged against the HAPI-backed one: they are driven only through load,
 * {@code store()} and {@code storeFsh()}. A difference is a behaviour change that must be decided, not a
 * golden file to be edited; the README lists the ones the fold-in made on purpose. Cases that build the
 * model through the authoring API are in {@link LogicalModelAuthoredGoldenTest}.
 */
public class LogicalModelGoldenTest {

	private static final List<String> VERSIONS = List.of("R4", "R5");

	@TestFactory
	public Stream<DynamicTest> corpusProducesGoldenOutput() throws IOException {
		return GoldenSupport.corpusCases().stream().flatMap(caseName -> VERSIONS.stream()
				.map(version -> DynamicTest.dynamicTest(caseName + " " + version, () -> run(caseName, version))));
	}

	private void run(String caseName, String version) throws IOException {
		Path out = Files.createDirectories(Path.of("target/test-output-golden", caseName, version));
		clean(out);

		FhirLogicalModelDriver driver = new FhirLogicalModelDriver();
		driver.setName("Golden");
		driver.setFhirVersion(version);
		driver.setLogicalModelDirectory(GoldenSupport.CORPUS.resolve(caseName).toString());
		driver.setReadOnLoad(true);
		try {
			driver.load();
			assertFalse(driver.getAllOfType("LogicalModel").isEmpty(),
					caseName + " " + version + ": the corpus case loaded no logical model");
			assertTrue(driver.store(out.toString()));
			assertTrue(driver.storeFsh(out.toString()));
		} catch (Exception e) {
			throw new AssertionError(caseName + " " + version + ": " + e, e);
		} finally {
			driver.dispose();
		}

		GoldenSupport.assertMatchesGolden(GoldenSupport.EXPECTED.resolve(caseName).resolve(version), out,
				caseName + " " + version);
	}

	/** A failing golden comparison must tell the reader how to regenerate. */
	@Test
	public void failureMessageSaysHowToRegenerate() throws IOException {
		Path tmp = Files.createTempDirectory(Path.of("target"), "golden-probe");
		Path expected = Files.createDirectories(tmp.resolve("expected"));
		Path actual = Files.createDirectories(tmp.resolve("actual"));
		Files.writeString(expected.resolve("x.fsh"), "one\n");
		Files.writeString(actual.resolve("x.fsh"), "two\n");
		if (GoldenSupport.updating()) return; // the comparison would rewrite the temp dir only; nothing to prove
		AssertionError e = assertThrows(AssertionError.class,
				() -> GoldenSupport.assertMatchesGolden(expected, actual, "probe"));
		assertTrue(e.getMessage().contains("-Dgolden.update=true"), e.getMessage());
	}

	private static void clean(Path dir) throws IOException {
		try (Stream<Path> s = Files.list(dir)) {
			for (Path p : s.toList()) Files.delete(p);
		}
	}
}
