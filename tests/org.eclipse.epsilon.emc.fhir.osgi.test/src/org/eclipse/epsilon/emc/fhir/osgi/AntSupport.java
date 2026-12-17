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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.ant.core.AntRunner;
import org.eclipse.core.runtime.CoreException;

/**
 * Runs Ant build files the way the headless Eclipse Ant runner does ({@link AntRunner}, the
 * implementation of {@code eclipse -application org.eclipse.ant.core.antRunner}). The Epsilon
 * tasks are not registered here: they come from the {@code org.eclipse.ant.core.antTasks}
 * extensions of the workflow bundle, whose classes Ant loads from the bundle's
 * {@code lib/org.eclipse.epsilon.workflow.jar}. Everything else, including host detection and the
 * model type lookup, is Epsilon's own task code.
 */
final class AntSupport {

	private AntSupport() {}

	/**
	 * Writes {@code build.xml} (default target {@code main}) to the directory and runs it, with the
	 * Ant property {@code dir} set to the directory. Results are written by the build file to files
	 * under {@code dir} (an {@code AntRunner} gives no access to the project).
	 *
	 * @throws CoreException if the build fails
	 */
	static void run(Path dir, String buildXml) throws IOException, CoreException {
		Path file = dir.resolve("build.xml");
		Files.writeString(file, buildXml);
		AntRunner runner = new AntRunner();
		runner.setBuildFileLocation(file.toString());
		runner.setArguments("-Ddir=" + dir);
		runner.run();
	}
}
