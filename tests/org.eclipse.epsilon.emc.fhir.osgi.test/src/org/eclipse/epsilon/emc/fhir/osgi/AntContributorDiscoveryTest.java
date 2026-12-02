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
package org.eclipse.epsilon.emc.fhir.osgi;

import static org.eclipse.epsilon.emc.fhir.osgi.AntSupport.run;
import static org.eclipse.epsilon.emc.fhir.osgi.ConformanceOsgiFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Operation contributors under the headless Ant tasks. The driver bundles register their
 * contributors ({@code expand()}, {@code snapshot()}, authoring, ...) in {@code plugin.xml}, but the
 * Epsilon workflow tasks of the target platform build their operation contributor registry from the
 * hard-coded defaults only and never consult an extension point, so the operations are not found in
 * an {@code epsilon.eol} / {@code epsilon.evl} / {@code epsilon.egl} task (design D7 of
 * {@code logical-definition-fold-in}).
 */
public class AntContributorDiscoveryTest {

	private Path dir;

	@BeforeEach
	public void setUp() throws Exception {
		dir = tempDir();
		writeModel(dir);
	}

	@AfterEach
	public void tearDown() throws Exception {
		delete(dir);
	}

	/** The documented headless preamble (see FhirOperationContributors). */
	private static final String INSTALL = "new Native(\"org.eclipse.epsilon.emc.fhir.FhirOperationContributors\").install();";

	private String expandInAntTask(String preamble) throws Exception {
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="C" type="FHIRConformance">
					<parameter name="conformanceDirectory" value="${dir}"/>
					<parameter name="useBaseSpec" value="false"/>
				</epsilon.loadModel>
				<epsilon.eol setBeans="true">
					<![CDATA[
					%s
					var valueSet = ValueSet.all.first();
					project.setProperty("size", valueSet.expand().size().asString());
					project.setProperty("contains", valueSet.contains("%s", "male").asString());
					]]>
					<model ref="C"/>
				</epsilon.eol>
				<echo file="${dir}/result.txt">${size}/${contains}</echo>
				<epsilon.disposeModels/>
			</target></project>
			""".formatted(preamble, CODE_SYSTEM_URL));
		return Files.readString(dir.resolve("result.txt")).trim();
	}

	@Test
	public void contributedOperationsAreAvailableAfterTheInstallPreamble() throws Exception {
		assertEquals("2/true", expandInAntTask(INSTALL));
	}

	@Test
	public void installingTwiceIsHarmless() throws Exception {
		assertEquals("2/true", expandInAntTask(INSTALL + "\n" + INSTALL));
	}

	/**
	 * Pins the gap the shim exists for. If the Epsilon in the target platform starts discovering
	 * contributors itself this test is skipped (not failed): the shim is then redundant for that
	 * version and can be deleted once every supported version does.
	 */
	@Test
	public void withoutThePreambleTheOperationsAreNotFound() throws Exception {
		try {
			expandInAntTask("");
		} catch (CoreException e) {
			assertTrue(String.valueOf(e.getMessage()).contains("Method 'expand' not found"), e.getMessage());
			return;
		}
		assumeTrue(false, "this Epsilon discovers operation contributors in the Ant tasks itself: the install shim is redundant here");
	}
}
