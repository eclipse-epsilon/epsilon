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
 * A ValueSet that cannot be expanded (or checked for membership) with the loaded resources
 * and no terminology server: it depends on a CodeSystem or ValueSet that is not available.
 * Raised instead of returning an empty expansion or silently passing.
 */
public class NotExpandableException extends ConformanceEngineException {

	private static final long serialVersionUID = 1L;

	private final String missing;

	/**
	 * @param missing the canonical URL of the unavailable CodeSystem or ValueSet (null if unknown)
	 */
	public NotExpandableException(String message, String missing) {
		super(message);
		this.missing = missing;
	}

	/**
	 * The canonical URL of the CodeSystem or ValueSet that is not available, or {@code null} when
	 * the failure has no single missing resource (for example an error reported by a terminology
	 * server).
	 */
	public String getMissing() {
		return missing;
	}
}
