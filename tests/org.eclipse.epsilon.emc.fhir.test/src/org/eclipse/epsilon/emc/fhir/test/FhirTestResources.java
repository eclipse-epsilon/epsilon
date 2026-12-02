/*******************************************************************************
 * Copyright (c) 2026 Commonwealth Scientific and Industrial Research Organisation (CSIRO).
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Jörn Guy Süß (CSIRO) - initial API and implementation
 *******************************************************************************/
package org.eclipse.epsilon.emc.fhir.test;

import java.io.File;
import java.net.URL;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.Platform;
import org.osgi.framework.Bundle;

/**
 * Locates the test bundle's {@code resources/} directory without relying on the
 * process working directory.
 *
 * <p>When running inside Equinox (the Tycho surefire / plugged OSGi runtime),
 * it uses the Eclipse resource URI mechanism: it asks the bundle for its
 * {@code resources} entry and converts that bundle URL to a filesystem path
 * with {@link FileLocator#toFileURL(URL)}. This is the idiomatic, reliable way
 * to turn a bundle resource into a {@link File} the FHIR model can load from a
 * directory. {@code resources/} is on the bundle via {@code build.properties}
 * {@code bin.includes}.
 *
 * <p>Outside OSGi (e.g. the original fhir-emc plain-surefire layout) it falls
 * back to locating {@code resources/} relative to this class's code source, and
 * finally to the Epsilon reactor path convention.
 */
public final class FhirTestResources {

	private static final String BUNDLE_ID = "org.eclipse.epsilon.emc.fhir.test";

	private FhirTestResources() {
	}

	/**
	 * @return absolute path to the {@code resources/} directory of this test
	 *         bundle.
	 * @throws IllegalStateException if it cannot be located.
	 */
	public static String dir() {
		// 1) Eclipse resource URI: resolve the bundle's "resources" entry.
		try {
			Bundle bundle = Platform.getBundle(BUNDLE_ID);
			if (bundle != null) {
				URL entry = bundle.getEntry("resources");
				if (entry != null) {
					URL fileUrl = FileLocator.toFileURL(entry);
					File dir = new File(fileUrl.toURI());
					if (dir.isDirectory()) {
						return dir.getAbsolutePath();
					}
				}
			}
		} catch (Exception | LinkageError e) {
			// not running in OSGi, or FileLocator unavailable: fall through
		}

		// 2) Non-OSGi: resolve relative to this class's code source.
		try {
			URL marker = FhirTestResources.class.getResource(
					"/" + FhirTestResources.class.getName().replace('.', '/') + ".class");
			if (marker != null && "file".equals(marker.getProtocol())) {
				File classFile = new File(marker.toURI());
				// <output>/org/eclipse/epsilon/emc/fhir/test/FhirTestResources.class
				File output = classFile.getParentFile().getParentFile().getParentFile()
						.getParentFile().getParentFile().getParentFile().getParentFile();
				if (output != null) {
					File resources = new File(output.getParentFile(), "resources");
					if (resources.isDirectory()) {
						return resources.getAbsolutePath();
					}
				}
			}
		} catch (Exception e) {
			// fall through to the path-convention fallbacks
		}

		// 3) Epsilon reactor path convention and original layout.
		for (String candidate : new String[] {
				"../org.eclipse.epsilon.emc.fhir.test/resources",
				"resources",
				"bundles/org.eclipse.epsilon.emc.fhir.test/resources",
				"tests/org.eclipse.epsilon.emc.fhir.test/resources" }) {
			File f = new File(candidate);
			if (f.isDirectory()) {
				return f.getAbsolutePath();
			}
		}

		throw new IllegalStateException(
				"Could not locate the FHIR test resources directory (bundle '" + BUNDLE_ID
						+ "') via the Eclipse resource URI, the class code source, or known relative paths");
	}
}
