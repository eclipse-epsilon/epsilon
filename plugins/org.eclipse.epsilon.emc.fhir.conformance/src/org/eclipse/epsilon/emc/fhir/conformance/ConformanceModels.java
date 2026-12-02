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

import org.eclipse.epsilon.eol.models.IModel;
import org.eclipse.epsilon.eol.models.ModelReference;

/**
 * Helpers for finding {@link FhirConformanceModel}s in a module's model repository.
 */
final class ConformanceModels {

	private ConformanceModels() {}

	/**
	 * The model behind a {@link ModelReference}. The workflow (Ant) tasks put a reference to the
	 * project's model, not the model itself, in a task's repository ({@code <model ref="..."/>}),
	 * so an {@code instanceof} test on what the repository returns fails there.
	 */
	static IModel unwrap(IModel model) {
		IModel current = model;
		while (current instanceof ModelReference reference) {
			current = reference.getTarget();
		}
		return current;
	}
}
