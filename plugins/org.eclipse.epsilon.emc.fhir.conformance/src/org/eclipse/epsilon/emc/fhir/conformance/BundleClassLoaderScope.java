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

import ca.uhn.fhir.context.FhirContext;

/**
 * Runs HAPI/HL7 code with the class loader of the HAPI dependency bundle as the thread context
 * class loader.
 *
 * <p>HAPI finds some of its implementations with {@link java.util.ServiceLoader} on the context
 * class loader (the cache service of {@code ValidationSupportChain}, for one: "HAPI-2200: No Cache
 * Service Providers found"). Inside OSGi the context loader is whatever the caller set, and the
 * workflow (Ant) tasks run scripts with Ant's own loader, which cannot see the providers in the
 * HAPI dependency bundle. This bundle's own loader cannot either: it sees the dependency bundle
 * through Require-Bundle, which exposes exported packages only, and a
 * {@code META-INF/services} entry is not one. The dependency bundle's loader sees its own jars.
 * Outside OSGi it is the application loader and the scope changes nothing.
 *
 * <pre>
 * try (BundleClassLoaderScope scope = BundleClassLoaderScope.enter()) { ... }
 * </pre>
 */
final class BundleClassLoaderScope implements AutoCloseable {

	private final Thread thread = Thread.currentThread();
	private final ClassLoader previous = thread.getContextClassLoader();

	private BundleClassLoaderScope() {
		thread.setContextClassLoader(FhirContext.class.getClassLoader());
	}

	static BundleClassLoaderScope enter() {
		return new BundleClassLoaderScope();
	}

	@Override
	public void close() {
		thread.setContextClassLoader(previous);
	}
}
