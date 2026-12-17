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

/**
 * Standalone entry point for {@link FhirLogicalModelDriver#storeFsh(String)},
 * for build pipelines that need FSH (FHIR Shorthand) output but can't reach
 * it via EOL/ETL: the {@code org.eclipse.epsilon.common.dt.operationContributor}
 * extension point (which is how {@link LogicalModelAuthoring}'s
 * operations are normally exposed to scripts) is only consumed by Eclipse's
 * interactive Development Tools launch path — the headless
 * {@code org.eclipse.epsilon.workflow} Ant tasks (epsilon.eol/epsilon.etl)
 * construct their own {@code OperationContributorRegistry} with just its
 * hardcoded defaults and never discover extension-registered contributors.
 * Confirmed by reproducing the same failure against the pre-existing
 * declareMappingIdentity operation, not just this driver's own.
 *
 * Runs as a plain JVM process (no OSGi/Equinox required — this driver's own
 * JUnit tests run on a plain classpath), so a build can invoke it via a forked Ant &lt;java&gt; task with a
 * plain classpath, rather than needing a new custom Ant task type.
 */
public class FshExportCli {

	public static void main(String[] args) throws Exception {
		if (args.length < 2) {
			System.err.println("Usage: FshExportCli <logicalModelDirectory> <fshOutputDirectory> [fhirVersion]");
			System.exit(1);
		}
		String modelDir = args[0];
		String fshDir = args[1];
		String fhirVersion = args.length > 2 ? args[2] : "R4";

		FhirLogicalModelDriver driver = new FhirLogicalModelDriver();
		driver.setName("LM");
		driver.setLogicalModelDirectory(modelDir);
		driver.setFhirVersion(fhirVersion);
		driver.setReadOnLoad(true);
		driver.load();
		if (!driver.storeFsh(fshDir)) {
			System.err.println("storeFsh reported failure (see the log above; is a model loaded from " + modelDir + "?)");
			System.exit(1);
		}
		driver.dispose();
	}
}
