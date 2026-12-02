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
import org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel;

/**
 * Configuration of the {@code FHIRConformance} model type; keys and defaults are those of
 * {@link FhirConformanceModel}.
 *
 * <p>What {@link FhirConformanceModel#load} does with them, which {@link #validate()} mirrors: every
 * configured source is loaded into the same model, in the order directory, package file, package id,
 * package ids (so several at once is legal); a {@code fhirVersion} other than R4/R5 (any case) fails the
 * load; a {@code packageId} without {@code packageVersion} loads the latest version; blank entries of
 * {@code packageIds} are skipped; booleans are {@code Boolean.parseBoolean}; a missing directory or
 * package file fails the load, which needs the launch's path resolver and is therefore not checked here.
 *
 * @param fhirVersion {@code R4} or {@code R5}
 * @param conformanceDirectory directory of {@code .json}/{@code .xml} resources, or null
 * @param packageFile a FHIR NPM package {@code .tgz}, or null
 * @param packageId a package in the FHIR package cache, or null
 * @param packageVersion its version, or null for the latest
 * @param packageIds comma-separated {@code id} or {@code id#version} entries, or null
 * @param resolveDependencies also load the direct dependencies of each package
 * @param useBaseSpec make the FHIR core package available to snapshot generation and terminology
 * @param generateSnapshots generate the missing snapshots at the end of load
 * @param terminologyServer base URL of a terminology server, or null for none
 */
public record ConformanceModelSettings(String fhirVersion, String conformanceDirectory, String packageFile,
		String packageId, String packageVersion, String packageIds, boolean resolveDependencies,
		boolean useBaseSpec, boolean generateSnapshots, String terminologyServer) {

	public ConformanceModelSettings {
		fhirVersion = blankToNull(fhirVersion) == null ? FhirConformanceModel.DEFAULT_FHIR_VERSION : fhirVersion;
		conformanceDirectory = blankToNull(conformanceDirectory);
		packageFile = blankToNull(packageFile);
		packageId = blankToNull(packageId);
		packageVersion = blankToNull(packageVersion);
		packageIds = blankToNull(packageIds);
		terminologyServer = blankToNull(terminologyServer);
	}

	public static ConformanceModelSettings defaults() {
		return new ConformanceModelSettings(null, null, null, null, null, null,
			FhirConformanceModel.DEFAULT_RESOLVE_DEPENDENCIES, FhirConformanceModel.DEFAULT_USE_BASE_SPEC,
			FhirConformanceModel.DEFAULT_GENERATE_SNAPSHOTS, null);
	}

	public static ConformanceModelSettings fromProperties(StringProperties p) {
		return new ConformanceModelSettings(
			p.getProperty(FhirConformanceModel.PROPERTY_FHIR_VERSION, FhirConformanceModel.DEFAULT_FHIR_VERSION),
			optional(p, FhirConformanceModel.PROPERTY_CONFORMANCE_DIRECTORY),
			optional(p, FhirConformanceModel.PROPERTY_PACKAGE_FILE),
			optional(p, FhirConformanceModel.PROPERTY_PACKAGE_ID),
			optional(p, FhirConformanceModel.PROPERTY_PACKAGE_VERSION),
			optional(p, FhirConformanceModel.PROPERTY_PACKAGE_IDS),
			Boolean.parseBoolean(p.getProperty(FhirConformanceModel.PROPERTY_RESOLVE_DEPENDENCIES,
				String.valueOf(FhirConformanceModel.DEFAULT_RESOLVE_DEPENDENCIES))),
			Boolean.parseBoolean(p.getProperty(FhirConformanceModel.PROPERTY_USE_BASE_SPEC,
				String.valueOf(FhirConformanceModel.DEFAULT_USE_BASE_SPEC))),
			Boolean.parseBoolean(p.getProperty(FhirConformanceModel.PROPERTY_GENERATE_SNAPSHOTS,
				String.valueOf(FhirConformanceModel.DEFAULT_GENERATE_SNAPSHOTS))),
			optional(p, FhirConformanceModel.PROPERTY_TERMINOLOGY_SERVER));
	}

	/** Writes the conformance keys into {@code properties}; absent optional values are removed, not stored empty. */
	public void toProperties(StringProperties p) {
		p.put(FhirConformanceModel.PROPERTY_FHIR_VERSION, fhirVersion);
		put(p, FhirConformanceModel.PROPERTY_CONFORMANCE_DIRECTORY, conformanceDirectory);
		put(p, FhirConformanceModel.PROPERTY_PACKAGE_FILE, packageFile);
		put(p, FhirConformanceModel.PROPERTY_PACKAGE_ID, packageId);
		put(p, FhirConformanceModel.PROPERTY_PACKAGE_VERSION, packageVersion);
		put(p, FhirConformanceModel.PROPERTY_PACKAGE_IDS, packageIds);
		p.put(FhirConformanceModel.PROPERTY_RESOLVE_DEPENDENCIES, String.valueOf(resolveDependencies));
		p.put(FhirConformanceModel.PROPERTY_USE_BASE_SPEC, String.valueOf(useBaseSpec));
		p.put(FhirConformanceModel.PROPERTY_GENERATE_SNAPSHOTS, String.valueOf(generateSnapshots));
		put(p, FhirConformanceModel.PROPERTY_TERMINOLOGY_SERVER, terminologyServer);
	}

	/** True if {@code packageIds} names at least one package (the driver skips blank entries). */
	private boolean hasPackageIds() {
		if (packageIds == null) return false;
		for (String entry : packageIds.split(",")) {
			if (!entry.isBlank()) return true;
		}
		return false;
	}

	/** True if any of the four source properties is set. */
	public boolean hasSource() {
		return conformanceDirectory != null || packageFile != null || packageId != null || hasPackageIds();
	}

	/**
	 * The configuration problems. The unsupported FHIR version is the one error the driver enforces; the
	 * missing source and the terminology server URL are dialog-level rules (the driver loads an empty
	 * model, or fails only when the server is first used).
	 */
	public List<Problem> validate() {
		List<Problem> problems = newList();
		if (!isSupportedVersion(fhirVersion)) {
			error(problems, FhirConformanceModel.PROPERTY_FHIR_VERSION,
				"Unsupported FHIR version '" + fhirVersion + "': expected R4 or R5", true);
		}
		if (!hasSource()) {
			error(problems, FhirConformanceModel.PROPERTY_CONFORMANCE_DIRECTORY,
				"At least one source is required: a directory, a package file, a package id or a list of package ids", false);
		}
		if (terminologyServer != null && !isHttpUrl(terminologyServer)) {
			error(problems, FhirConformanceModel.PROPERTY_TERMINOLOGY_SERVER,
				"The terminology server must be an http or https URL", false);
		}
		if (packageVersion != null && packageId == null) {
			warning(problems, FhirConformanceModel.PROPERTY_PACKAGE_VERSION,
				"The package version is ignored without a package id");
		}
		if (generateSnapshots && !useBaseSpec) {
			warning(problems, FhirConformanceModel.PROPERTY_GENERATE_SNAPSHOTS,
				"Snapshots are generated without the base specification: the load fails for a profile whose base is not among the loaded resources");
		}
		return errorsFirst(problems);
	}
}
