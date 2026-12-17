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
package org.eclipse.epsilon.emc.fhir.logical;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.epsilon.emc.fhir.conformance.SdAccess;
import org.eclipse.epsilon.emc.fhir.conformance.SdAccess.ElementView;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;

/**
 * Helpers shared by the tests of the logical driver: loading, an empty ETL-target driver, and
 * version-agnostic reads of HAPI definitions and elements through {@link SdAccess}.
 */
final class LogicalTestSupport {

	static final String[] VERSIONS = { "R4", "R5" };

	private LogicalTestSupport() {}

	static FhirLogicalModelDriver load(Path directory, String version) throws Exception {
		FhirLogicalModelDriver driver = new FhirLogicalModelDriver();
		driver.setName("Test");
		driver.setFhirVersion(version);
		driver.setLogicalModelDirectory(directory.toString());
		driver.setReadOnLoad(true);
		driver.load();
		return driver;
	}

	/** A driver configured as an ETL target: nothing is read on load. */
	static FhirLogicalModelDriver emptyDriver(String version) {
		FhirLogicalModelDriver driver = new FhirLogicalModelDriver();
		driver.setName("Target");
		driver.setFhirVersion(version);
		driver.setReadOnLoad(false);
		try {
			driver.load();
		} catch (Exception e) {
			throw new AssertionError(e);
		}
		return driver;
	}

	/** The only logical model of the driver. */
	static IBaseResource single(FhirLogicalModelDriver driver) throws Exception {
		assertEquals(1, driver.getAllOfType("LogicalModel").size());
		return (IBaseResource) driver.getAllOfType("LogicalModel").iterator().next();
	}

	/** {@code target.property = value}, as an EOL script does it. */
	static void set(FhirLogicalModelDriver driver, Object target, String property, Object value) throws Exception {
		driver.getPropertySetter().invoke(target, property, value, null);
	}

	/** {@code target.property}, as an EOL script reads it. */
	static Object get(FhirLogicalModelDriver driver, Object target, String property) throws Exception {
		return driver.getPropertyGetter().invoke(target, property, null);
	}

	static SdAccess access(IBase o) {
		return SdAccess.forObject(o);
	}

	static ElementView view(IBase element) {
		return access(element).view(element);
	}

	static String path(IBase element) {
		return view(element).path();
	}

	static List<String> paths(List<IBase> elements) {
		return elements.stream().map(LogicalTestSupport::path).collect(Collectors.toList());
	}

	static List<IBase> roots(FhirLogicalModelDriver driver, IBaseResource sd) {
		return driver.rootsOf(sd);
	}

	static List<IBase> children(FhirLogicalModelDriver driver, IBase element) {
		return driver.childrenOf(element);
	}

	/** The element with that path among all ElementNodes of the driver, or null. */
	static IBase findElement(FhirLogicalModelDriver driver, String path) throws Exception {
		for (Object o : driver.getAllOfKind("ElementNode")) {
			if (path.equals(path((IBase) o))) return (IBase) o;
		}
		return null;
	}
}
