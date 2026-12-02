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

/**
 * A snapshot or terminology operation of a {@link FhirConformanceModel} that cannot be
 * answered: a base definition that is not loaded, a core package that is not in the package
 * cache, a value set that cannot be expanded offline. The message names the missing canonical
 * URL or system.
 */
public class ConformanceEngineException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public ConformanceEngineException(String message) {
		super(message);
	}

	public ConformanceEngineException(String message, Throwable cause) {
		super(message, cause);
	}
}
