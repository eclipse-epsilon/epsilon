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
package org.eclipse.epsilon.emc.fhir.conformance;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.eclipse.epsilon.eol.execute.context.EolContext;
import org.eclipse.epsilon.emc.fhir.FhirOperationContributors;
import org.junit.jupiter.api.Test;

/**
 * {@link FhirOperationContributors#install(org.eclipse.epsilon.eol.execute.context.IEolContext)} is a
 * no-op outside OSGi, including on a plain JVM (Maven, {@code java -cp}) that does not even have the
 * Eclipse runtime classes ({@code org.eclipse.core.runtime}, {@code org.eclipse.equinox.*},
 * {@code org.eclipse.osgi}) on its class path. The tests of this bundle do have them, so the check
 * runs a child JVM on this test's class path with those jars removed.
 */
public class PlainJvmOperationContributorsTest {

	/** The child JVM's entry point: prints the number of contributors installed on a fresh context. */
	public static class Main {
		public static void main(String[] args) {
			System.out.println("installed=" + FhirOperationContributors.install(new EolContext()));
		}
	}

	private static boolean isEclipseRuntime(String entry) {
		String name = Path.of(entry).getFileName().toString();
		return name.startsWith("org.eclipse.core.runtime") || name.startsWith("org.eclipse.equinox.")
			|| name.startsWith("org.eclipse.osgi");
	}

	private static List<String> classPath() {
		String cp = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
		return Arrays.asList(cp.split(File.pathSeparator));
	}

	private static String run(List<String> classPath) throws Exception {
		String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
		Process p = new ProcessBuilder(javaBin, "-cp", String.join(File.pathSeparator, classPath), Main.class.getName())
			.redirectErrorStream(true).start();
		String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		assertTrue(p.waitFor(60, TimeUnit.SECONDS), "the child JVM did not finish: " + out);
		assertEquals(0, p.exitValue(), "the child JVM failed:\n" + out);
		return out.trim();
	}

	@Test
	public void installRegistersNothingWithoutAnExtensionRegistry() throws Exception {
		assertEquals("installed=0", run(classPath()));
	}

	@Test
	public void installRegistersNothingWithoutTheEclipseRuntimeClasses() throws Exception {
		List<String> without = classPath().stream().filter(e -> !isEclipseRuntime(e)).collect(Collectors.toList());
		assertTrue(without.size() < classPath().size(),
			"no Eclipse runtime jar on the test class path to remove: the test would prove nothing\n" + classPath());
		assertEquals("installed=0", run(without));
	}
}
