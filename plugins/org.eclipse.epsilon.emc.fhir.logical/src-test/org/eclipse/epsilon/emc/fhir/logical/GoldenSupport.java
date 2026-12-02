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

/**
 * Golden-file comparison for the logical driver's serialised output (StructureDefinition JSON and
 * FSH). The expected files are checked in under {@code test-resources/logical-golden/expected};
 * they describe the behaviour of the driver at the time they were generated, not an ideal. See
 * {@code test-resources/logical-golden/README.md} for what each case covers and for how to
 * regenerate them.
 *
 * <p>Regeneration: run the tests with {@code -Dgolden.update=true}. The expected directory of
 * every case that runs is then replaced by the actual output instead of being compared.
 */
final class GoldenSupport {

	static final Path GOLDEN_ROOT = Path.of("test-resources/logical-golden");
	static final Path CORPUS = GOLDEN_ROOT.resolve("corpus");
	static final Path EXPECTED = GOLDEN_ROOT.resolve("expected");

	static final String UPDATE_PROPERTY = "golden.update";

	static final String REGENERATE_HINT = "If this change of output is intended, regenerate the golden files with\n"
			+ "  mvn -B -pl plugins/org.eclipse.epsilon.emc.fhir.logical -am verify -Dgolden.update=true\n"
			+ "and review the resulting 'git diff' on test-resources/logical-golden/expected before committing.\n"
			+ "Do not edit golden files by hand to make a test pass: a diff there is a behaviour change.";

	private GoldenSupport() {}

	static boolean updating() {
		return Boolean.getBoolean(UPDATE_PROPERTY);
	}

	/** The corpus case directories, sorted by name. */
	static List<String> corpusCases() throws IOException {
		try (Stream<Path> s = Files.list(CORPUS)) {
			return s.filter(Files::isDirectory).map(p -> p.getFileName().toString()).sorted().toList();
		}
	}

	/**
	 * Compares every file in {@code actualDir} with the file of the same name in {@code expectedDir}
	 * (and the other way round for the file names), or replaces {@code expectedDir} when updating.
	 */
	static void assertMatchesGolden(Path expectedDir, Path actualDir, String label) throws IOException {
		if (updating()) {
			if (Files.isDirectory(expectedDir)) {
				try (Stream<Path> old = Files.list(expectedDir)) {
					for (Path p : old.toList()) Files.delete(p);
				}
			}
			Files.createDirectories(expectedDir);
			for (String name : fileNames(actualDir)) {
				Files.copy(actualDir.resolve(name), expectedDir.resolve(name));
			}
			return;
		}

		assertTrue(Files.isDirectory(expectedDir),
				label + ": no golden directory " + expectedDir + "\n" + REGENERATE_HINT);
		assertEquals(fileNames(expectedDir), fileNames(actualDir),
				label + ": the set of output files differs from the golden set\n" + REGENERATE_HINT);
		for (String name : fileNames(actualDir)) {
			String expected = Files.readString(expectedDir.resolve(name));
			String actual = Files.readString(actualDir.resolve(name));
			assertEquals(expected, actual,
					label + ": " + name + " differs from " + expectedDir.resolve(name) + "\n" + REGENERATE_HINT);
		}
	}

	private static List<String> fileNames(Path dir) throws IOException {
		try (Stream<Path> s = Files.list(dir)) {
			return s.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted().toList();
		}
	}
}
