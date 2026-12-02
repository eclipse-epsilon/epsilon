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
package org.eclipse.epsilon.emc.fhir.dt.settings;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.emc.fhir.dt.settings.Problem.Severity;

/** Shared helpers of the settings classes. */
final class SettingsSupport {

	private SettingsSupport() {
	}

	/** StringProperties yields "" for an unset property; the settings classes treat that as absent. */
	static String optional(StringProperties properties, String key) {
		return blankToNull(properties.getProperty(key));
	}

	static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}

	/** Writes a value, or removes the key when the value is absent, so optional values never appear as empty strings. */
	static void put(StringProperties properties, String key, String value) {
		if (value == null) properties.remove(key);
		else properties.put(key, value);
	}

	/** The driver's own test for R5; every other value gets R4. */
	static boolean isR5(String fhirVersion) {
		return "R5".equalsIgnoreCase(fhirVersion);
	}

	static boolean isSupportedVersion(String fhirVersion) {
		return "R4".equalsIgnoreCase(fhirVersion) || isR5(fhirVersion);
	}

	/** An absolute http or https URL with a host. */
	static boolean isHttpUrl(String value) {
		try {
			URI uri = new URI(value.trim());
			String scheme = uri.getScheme();
			return scheme != null && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
				&& uri.getHost() != null && !uri.getHost().isEmpty();
		} catch (URISyntaxException e) {
			return false;
		}
	}

	static void error(List<Problem> into, String property, String message, boolean enforcedByDriver) {
		into.add(new Problem(property, message, Severity.ERROR, enforcedByDriver));
	}

	static void warning(List<Problem> into, String property, String message) {
		into.add(new Problem(property, message, Severity.WARNING, false));
	}

	/** Errors before warnings (stable), so that the first problem is the most important one. */
	static List<Problem> errorsFirst(List<Problem> problems) {
		List<Problem> sorted = new ArrayList<>(problems);
		sorted.sort(Comparator.comparing(p -> !p.isError()));
		return sorted;
	}

	static List<Problem> newList() {
		return new ArrayList<>();
	}
}
