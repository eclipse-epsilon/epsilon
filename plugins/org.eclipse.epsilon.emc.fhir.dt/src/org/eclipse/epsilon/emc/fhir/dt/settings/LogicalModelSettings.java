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
import org.eclipse.epsilon.emc.fhir.logical.FhirLogicalModelDriver;

/**
 * Configuration of the {@code FHIRLogicalModel} model type; keys and defaults are those of
 * {@link FhirLogicalModelDriver}.
 *
 * <p>What {@link FhirLogicalModelDriver#load} does with them, which {@link #validate()} mirrors: the
 * directory is read only when {@code readOnLoad} is true; a missing directory, an unreadable file and a
 * file that is not a logical StructureDefinition are skipped without an error (an unreadable or unparseable
 * file is logged as a warning, naming it); any {@code fhirVersion} other than {@code R5} gives R4. A
 * {@code packageId} is read by the conformance model the driver extends, together with the directory, and
 * only the {@code kind=logical} definitions of the package enter the model; a package that cannot be
 * loaded fails the load. The driver reads the other package properties of the conformance model as well
 * ({@code packageFile}, {@code packageIds}, {@code resolveDependencies}); the dialog offers only
 * {@code packageId} and {@code packageVersion}.
 *
 * @param logicalModelDirectory directory of logical-model StructureDefinition {@code .json} files, or null
 * @param fhirVersion {@code R4} or {@code R5}
 * @param packageId a package in the FHIR package cache whose logical models are loaded, or null
 * @param packageVersion its version, or null for the latest
 * @param readOnLoad read the directory and the package when the model is loaded
 */
public record LogicalModelSettings(String logicalModelDirectory, String fhirVersion, String packageId,
		String packageVersion, boolean readOnLoad) {

	public LogicalModelSettings {
		logicalModelDirectory = blankToNull(logicalModelDirectory);
		fhirVersion = blankToNull(fhirVersion) == null ? FhirLogicalModelDriver.DEFAULT_FHIR_VERSION : fhirVersion;
		packageId = blankToNull(packageId);
		packageVersion = blankToNull(packageVersion);
	}

	public static LogicalModelSettings defaults() {
		return new LogicalModelSettings(null, null, null, null, FhirLogicalModelDriver.DEFAULT_READ_ON_LOAD);
	}

	public static LogicalModelSettings fromProperties(StringProperties p) {
		return new LogicalModelSettings(
			optional(p, FhirLogicalModelDriver.PROPERTY_LOGICAL_MODEL_DIRECTORY),
			p.getProperty(FhirLogicalModelDriver.PROPERTY_FHIR_VERSION, FhirLogicalModelDriver.DEFAULT_FHIR_VERSION),
			optional(p, FhirLogicalModelDriver.PROPERTY_PACKAGE_ID),
			optional(p, FhirLogicalModelDriver.PROPERTY_PACKAGE_VERSION),
			Boolean.parseBoolean(p.getProperty(FhirLogicalModelDriver.PROPERTY_READ_ON_LOAD,
				String.valueOf(FhirLogicalModelDriver.DEFAULT_READ_ON_LOAD))));
	}

	/** Writes the logical-model keys into {@code properties}; an absent directory is removed, not stored empty. */
	public void toProperties(StringProperties p) {
		put(p, FhirLogicalModelDriver.PROPERTY_LOGICAL_MODEL_DIRECTORY, logicalModelDirectory);
		p.put(FhirLogicalModelDriver.PROPERTY_FHIR_VERSION, fhirVersion);
		put(p, FhirLogicalModelDriver.PROPERTY_PACKAGE_ID, packageId);
		put(p, FhirLogicalModelDriver.PROPERTY_PACKAGE_VERSION, packageVersion);
		p.put(FhirLogicalModelDriver.PROPERTY_READ_ON_LOAD, String.valueOf(readOnLoad));
	}

	/**
	 * The configuration problems. The driver rejects nothing (a model without a directory or package is empty), so the
	 * missing-source error is a dialog-level rule, and applies only while the model is read on load.
	 */
	public List<Problem> validate() {
		List<Problem> problems = newList();
		if (!isSupportedVersion(fhirVersion)) {
			warning(problems, FhirLogicalModelDriver.PROPERTY_FHIR_VERSION,
				"FHIR version '" + fhirVersion + "' is not R4 or R5; the driver uses R4");
		}
		if (readOnLoad && logicalModelDirectory == null && packageId == null) {
			error(problems, FhirLogicalModelDriver.PROPERTY_LOGICAL_MODEL_DIRECTORY,
				"A logical model directory or a package id is required when the model is read on load", false);
		}
		if (packageVersion != null && packageId == null) {
			warning(problems, FhirLogicalModelDriver.PROPERTY_PACKAGE_VERSION,
				"The package version is ignored without a package id");
		}
		return errorsFirst(problems);
	}
}
