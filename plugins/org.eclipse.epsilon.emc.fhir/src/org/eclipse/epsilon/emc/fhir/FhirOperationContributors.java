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
package org.eclipse.epsilon.emc.fhir;

import java.util.Set;
import java.util.stream.Collectors;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExtensionPoint;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.Platform;
import org.eclipse.epsilon.eol.execute.context.IEolContext;
import org.eclipse.epsilon.eol.execute.operations.contributors.OperationContributor;
import org.eclipse.epsilon.eol.tools.AbstractTool;

/**
 * Headless discovery of the operation contributors the FHIR driver bundles register in
 * {@code plugin.xml} ({@code expand()}, {@code snapshot()}, the authoring operations, ...).
 *
 * <p>Epsilon's interactive launch path adds every contributor registered at the
 * {@code org.eclipse.epsilon.common.dt.operationContributor} extension point to the module's
 * registry. The Ant workflow tasks of Epsilon interim builds before 2.9.0.202610022019 do not (the
 * hook {@code Host.addOperationContributors} is missing there): in an {@code <epsilon.eol>},
 * {@code <epsilon.evl>} or {@code <epsilon.egl>} task the registry holds only Epsilon's defaults
 * and the operations are "not found". This class is the headless path for those versions: it
 * registers the same contributors, discovered the same way, on a context.
 *
 * <p>From a script, at the top of the program (the class is registered as an Epsilon tool, so
 * {@code Native} resolves it inside Eclipse, including under the headless Ant runner):
 * <pre>
 * new Native("org.eclipse.epsilon.emc.fhir.FhirOperationContributors").install();
 * </pre>
 * From Java, {@link #install(IEolContext)}. Both are idempotent, and register nothing where the
 * Epsilon version already discovered the contributors. Delete this class (and the {@code tool}
 * extension in {@code plugin.xml}) once every supported Epsilon version does.
 */
public class FhirOperationContributors extends AbstractTool {

	/** The Epsilon extension point whose contributors the interactive launch path registers. */
	public static final String EXTENSION_POINT = "org.eclipse.epsilon.common.dt.operationContributor";

	/**
	 * Registers the extension-registered contributors on the context of the script that called
	 * this (see the class comment).
	 *
	 * @return the number of contributors registered by this call
	 */
	public int install() {
		return install(getContext());
	}

	/**
	 * Registers on {@code context} every contributor registered at {@link #EXTENSION_POINT} whose
	 * class the context's operation contributor registry does not already hold. Outside an OSGi
	 * runtime (no extension registry, or the Eclipse runtime classes not even on the class path, as
	 * under a plain Maven or {@code java} launch) nothing is registered.
	 *
	 * @return the number of contributors registered by this call
	 * @throws IllegalStateException if a registered contributor cannot be instantiated
	 */
	public static int install(IEolContext context) {
		if (context == null) throw new IllegalArgumentException("no Epsilon context to install the operation contributors on");
		try {
			return Registry.install(context);
		} catch (NoClassDefFoundError | ExceptionInInitializerError e) {
			// org.eclipse.core.runtime is not on the class path: there is no extension registry
			return 0;
		}
	}

	/**
	 * Everything that needs the Eclipse runtime classes lives here, so that this class (and its
	 * verification) does not load them: {@link #install(IEolContext)} only fails to load
	 * {@code Registry} where they are absent.
	 */
	private static final class Registry {

		static int install(IEolContext context) {
			IExtensionRegistry registry = Platform.isRunning() ? Platform.getExtensionRegistry() : null;
			if (registry == null) return 0;
			IExtensionPoint point = registry.getExtensionPoint(EXTENSION_POINT);
			if (point == null) return 0;

			Set<String> present = context.getOperationContributorRegistry().stream()
				.map(c -> c.getClass().getName()).collect(Collectors.toSet());
			int installed = 0;
			for (IConfigurationElement element : point.getConfigurationElements()) {
				String className = element.getAttribute("class");
				if (className == null || present.contains(className)) continue;
				try {
					OperationContributor contributor = (OperationContributor) element.createExecutableExtension("class");
					context.getOperationContributorRegistry().add(contributor);
					present.add(className);
					installed++;
				} catch (CoreException | ClassCastException e) {
					throw new IllegalStateException("Could not instantiate the operation contributor " + className
						+ " registered by " + element.getContributor().getName(), e);
				}
			}
			return installed;
		}
	}
}
