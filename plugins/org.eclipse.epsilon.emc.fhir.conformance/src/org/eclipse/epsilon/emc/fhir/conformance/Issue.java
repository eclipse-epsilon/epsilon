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
 * One outcome of {@code resource.validate()}. {@code severity} is one of {@code fatal},
 * {@code error}, {@code warning}, {@code information}; {@code code} the validator's message id
 * (or issue type); {@code location} the FHIR path with line/column where known, and
 * {@code expression} the FHIRPath of the offending element. {@code key} is the key of the
 * invariant (constraint) that failed, or null if the issue is not an invariant failure.
 *
 * <p>A record, with the {@code getX()} accessors EOL's property access looks for, so scripts
 * can write {@code issue.severity} and {@code issue.message}.
 */
public record Issue(String severity, String code, String message, String location, String expression, String key) {

	public String getSeverity() { return severity; }
	public String getCode() { return code; }
	public String getMessage() { return message; }
	public String getLocation() { return location; }
	public String getExpression() { return expression; }
	public String getKey() { return key; }

	/** Whether this is an {@code error} or {@code fatal} issue. */
	public boolean isError() { return severity.equals("error") || severity.equals("fatal"); }

	@Override
	public String toString() {
		return severity + " " + (location != null ? location + ": " : "") + message;
	}
}
