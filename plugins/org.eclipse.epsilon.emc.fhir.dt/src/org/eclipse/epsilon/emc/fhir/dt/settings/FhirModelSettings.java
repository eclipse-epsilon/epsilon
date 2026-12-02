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

import static org.eclipse.epsilon.emc.fhir.dt.settings.SettingsSupport.*;

import java.util.List;

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.emc.fhir.FhirModel;

/**
 * Configuration of the {@code FHIR} model type; keys and defaults are those of {@link FhirModel}.
 *
 * <p>What {@link FhirModel#load} does with them, which {@link #validate()} mirrors: any
 * {@code fhirVersion} other than {@code R5} gives R4; {@code sourceType=server} (case-sensitive)
 * reads {@code serverUrl}, every other value reads {@code directory}; a missing or unreadable
 * directory and a failing server request load nothing without failing the load; the resource types
 * are split at commas without trimming and only used for a server; with none configured the server
 * source searches {@code Patient} and {@code Observation} only, not every type.
 *
 * @param fhirVersion {@code R4} or {@code R5}
 * @param sourceType {@code file} or {@code server}
 * @param directory the directory of resource files, or null
 * @param serverUrl the base URL of the FHIR server, or null
 * @param resourceTypes comma-separated resource type filter for a server, or null (the server then loads
 *        {@code Patient} and {@code Observation} only)
 */
public record FhirModelSettings(String fhirVersion, String sourceType, String directory, String serverUrl,
		String resourceTypes) {

	public FhirModelSettings {
		fhirVersion = blankToNull(fhirVersion) == null ? FhirModel.DEFAULT_FHIR_VERSION : fhirVersion;
		sourceType = blankToNull(sourceType) == null ? FhirModel.DEFAULT_SOURCE_TYPE : sourceType;
		directory = blankToNull(directory);
		serverUrl = blankToNull(serverUrl);
		resourceTypes = blankToNull(resourceTypes);
	}

	public static FhirModelSettings defaults() {
		return new FhirModelSettings(null, null, null, null, null);
	}

	public static FhirModelSettings fromProperties(StringProperties properties) {
		return new FhirModelSettings(
			properties.getProperty(FhirModel.PROPERTY_FHIR_VERSION, FhirModel.DEFAULT_FHIR_VERSION),
			properties.getProperty(FhirModel.PROPERTY_SOURCE_TYPE, FhirModel.DEFAULT_SOURCE_TYPE),
			optional(properties, FhirModel.PROPERTY_DIRECTORY),
			optional(properties, FhirModel.PROPERTY_SERVER_URL),
			optional(properties, FhirModel.PROPERTY_RESOURCE_TYPES));
	}

	/** Writes the FHIR keys into {@code properties}; absent optional values are removed, not stored empty. */
	public void toProperties(StringProperties properties) {
		properties.put(FhirModel.PROPERTY_FHIR_VERSION, fhirVersion);
		properties.put(FhirModel.PROPERTY_SOURCE_TYPE, sourceType);
		put(properties, FhirModel.PROPERTY_DIRECTORY, directory);
		put(properties, FhirModel.PROPERTY_SERVER_URL, serverUrl);
		put(properties, FhirModel.PROPERTY_RESOURCE_TYPES, resourceTypes);
	}

	public boolean isServer() {
		return FhirModel.SOURCE_TYPE_SERVER.equals(sourceType);
	}

	/**
	 * The configuration problems, most important first. The driver itself rejects nothing here (it loads
	 * an empty model), so none of the errors is enforced by it: they flag configurations that cannot load
	 * anything.
	 */
	public List<Problem> validate() {
		List<Problem> problems = newList();
		if (!isSupportedVersion(fhirVersion)) {
			warning(problems, FhirModel.PROPERTY_FHIR_VERSION,
				"FHIR version '" + fhirVersion + "' is not R4 or R5; the driver uses R4");
		}
		if (isServer()) {
			if (serverUrl == null) {
				error(problems, FhirModel.PROPERTY_SERVER_URL, "The server URL is required when the source type is server", false);
			} else if (!isHttpUrl(serverUrl)) {
				error(problems, FhirModel.PROPERTY_SERVER_URL, "The server URL must be an http or https URL", false);
			}
			if (resourceTypes != null) {
				for (String type : resourceTypes.split(",", -1)) {
					if (!type.equals(type.trim()) || type.isEmpty()) {
						warning(problems, FhirModel.PROPERTY_RESOURCE_TYPES,
							"Resource type '" + type + "' is empty or has surrounding spaces; the driver does not trim, so the server is asked for it literally");
					}
				}
			}
		} else {
			if (!FhirModel.SOURCE_TYPE_FILE.equals(sourceType)) {
				warning(problems, FhirModel.PROPERTY_SOURCE_TYPE,
					"Source type '" + sourceType + "' is neither file nor server; the driver reads the directory");
			}
			if (directory == null) {
				error(problems, FhirModel.PROPERTY_DIRECTORY, "The directory is required when the source type is file", false);
			}
		}
		return errorsFirst(problems);
	}
}
