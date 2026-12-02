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
package org.eclipse.epsilon.emc.fhir.osgi;

import static org.eclipse.epsilon.emc.fhir.osgi.ConformanceOsgiFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel;
import org.hl7.fhir.common.hapi.validation.validator.FhirInstanceValidator;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.instance.model.api.IPrimitiveType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ca.uhn.fhir.util.FhirTerser;
import ca.uhn.fhir.validation.ResultSeverityEnum;
import ca.uhn.fhir.validation.SingleValidationMessage;
import ca.uhn.fhir.validation.ValidationResult;

/**
 * Runs inside Equinox (tycho-surefire), against the conformance bundle and its HAPI dependency
 * bundle as packaged. The plain classpath unit tests cannot see a missing {@code Bundle-ClassPath}
 * entry, an unexported package or a missing {@code Import-Package}: this is the test that does.
 * Uses only the public API of the exported package.
 *
 * <p>Needs {@code hl7.fhir.r4.core#4.0.1} in the FHIR package cache (the profile has no snapshot,
 * so the base specification is read to generate it).
 */
public class ConformanceOsgiSmokeTest {

	private Path dir;
	private FhirConformanceModel model;

	@BeforeEach
	public void setUp() throws Exception {
		dir = tempDir();
		writeModel(dir);
		model = new FhirConformanceModel();
		model.setName("M");
		model.setFhirVersion("R4");
		model.setConformanceDirectory(dir.toString());
		model.load();
	}

	@AfterEach
	public void tearDown() throws Exception {
		if (model != null) model.dispose();
		delete(dir);
	}

	private IBaseResource byName(String name) {
		FhirTerser terser = model.getFhirContext().newTerser();
		return model.allContents().stream().map(IBaseResource.class::cast)
			.filter(r -> name.equals(string(terser, r, "name"))).findFirst().orElseThrow();
	}

	private static String string(FhirTerser terser, IBase element, String path) {
		IPrimitiveType<?> p = terser.getSingleValueOrNull(element, path, IPrimitiveType.class);
		return p == null ? null : p.getValueAsString();
	}

	@Test
	public void loadsTheModelFromTheBundle() {
		assertEquals(3, model.allContents().size());
		assertNotNull(byName("OsgiPatient"));
	}

	@Test
	public void generatesASnapshotFromTheBaseSpecification() {
		IBase snapshot = model.snapshot(byName("OsgiPatient"));
		FhirTerser terser = model.getFhirContext().newTerser();
		List<IBase> elements = terser.getValues(snapshot, "element");
		List<String> ids = elements.stream().map(e -> string(terser, e, "id")).collect(Collectors.toList());
		assertTrue(ids.contains("Patient.birthDate"), "elements inherited from the core resource: " + ids);
		IBase family = elements.stream().filter(e -> "Patient.name.family".equals(string(terser, e, "id"))).findFirst().orElseThrow();
		assertEquals("1", string(terser, family, "min"), "the profile's own constraint");
	}

	@Test
	public void expandsAValueSet() {
		IBaseResource vs = byName("osgi-sex");
		FhirTerser terser = model.getFhirContext().newTerser();
		List<String> codes = model.expand(vs).stream().map(c -> string(terser, c, "code")).sorted().collect(Collectors.toList());
		assertEquals(List.of("female", "male"), codes);
		assertTrue(model.contains(vs, CODE_SYSTEM_URL, "male"));
		assertFalse(model.contains(vs, CODE_SYSTEM_URL, "other"));
	}

	/**
	 * The first validator error formats its message through ICU4J (com.ibm.icu.text.PluralRules); with
	 * icu4j missing from the dependency bundle's Bundle-ClassPath this is a NoClassDefFoundError that
	 * only shows inside OSGi.
	 */
	@Test
	public void validationErrorMessageNeedsIcu4jInsideTheBundle() {
		var validator = model.getFhirContext().newValidator();
		validator.registerValidatorModule(new FhirInstanceValidator(model.getValidationSupport()));
		var patient = new org.hl7.fhir.r4.model.Patient();
		patient.getMeta().addProfile(PROFILE_URL);
		patient.addName().addGiven("A"); // the profile requires name.family
		ValidationResult result = validator.validateWithResult(patient);
		List<SingleValidationMessage> errors = result.getMessages().stream()
			.filter(m -> m.getSeverity() == ResultSeverityEnum.ERROR).collect(Collectors.toList());
		assertFalse(errors.isEmpty(), "a validation error was produced and formatted: " + result.getMessages());
	}

	/**
	 * model.validate() and model.evaluate() as packaged: the validator over the chain (ICU4J for the
	 * message, the HAPI class loader scope for its ServiceLoader), and FHIRPath through the exported
	 * ca.uhn.fhir.fhirpath package.
	 */
	@Test
	public void validateAndEvaluateRunInsideTheBundle() {
		var patient = new org.hl7.fhir.r4.model.Patient();
		patient.addName().addGiven("A"); // the profile requires name.family
		var issues = model.validate(patient, PROFILE_URL);
		assertTrue(issues.stream().anyMatch(i -> i.isError() && i.message().contains("Patient.name.family")), "profile violation reported: " + issues);
		patient.getNameFirstRep().setFamily("S");
		assertTrue(model.validate(patient, PROFILE_URL).stream().noneMatch(i -> i.isError()), "valid once family is set");
		var unknown = model.validate(patient, "http://example.org/StructureDefinition/nope");
		assertTrue(unknown.stream().anyMatch(i -> i.isError() && i.message().contains("could not be found")), "unresolved profile: " + unknown);
		assertEquals("S", ((IPrimitiveType<?>) model.evaluate(patient, "name.family").get(0)).getValueAsString());
		// the loaded conformance resource itself validates clean
		assertTrue(model.validate(byName("OsgiPatient"), null).stream().noneMatch(i -> i.isError()), "a valid profile validates clean");
	}
}
