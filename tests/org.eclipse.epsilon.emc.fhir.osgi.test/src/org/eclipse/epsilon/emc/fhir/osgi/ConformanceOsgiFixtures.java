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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import org.hl7.fhir.r4.model.CodeSystem;
import org.hl7.fhir.r4.model.ElementDefinition;
import org.hl7.fhir.r4.model.Enumerations.PublicationStatus;
import org.hl7.fhir.r4.model.StructureDefinition;
import org.hl7.fhir.r4.model.ValueSet;

import ca.uhn.fhir.context.FhirContext;

/**
 * A small R4 conformance model written to a directory: a profile on the core Patient (differential
 * only, so a snapshot has to be generated from the base specification), and a value set that
 * enumerates codes from a code system it defines.
 */
final class ConformanceOsgiFixtures {

	static final FhirContext R4 = FhirContext.forR4Cached();

	static final String PROFILE_URL = "http://example.org/StructureDefinition/OsgiPatient";
	static final String VALUE_SET_URL = "http://example.org/ValueSet/osgi-sex";
	static final String CODE_SYSTEM_URL = "http://example.org/CodeSystem/osgi-sex";

	private ConformanceOsgiFixtures() {}

	static Path tempDir() throws IOException {
		return Files.createTempDirectory("fhir-osgi-test");
	}

	static void delete(Path dir) throws IOException {
		if (dir == null) return;
		try (var files = Files.walk(dir)) {
			files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
		}
	}

	/** The profile requires Patient.name.family; the model never has Patient.name.given constrained. */
	static void writeModel(Path dir) throws IOException {
		StructureDefinition sd = new StructureDefinition();
		sd.setId("OsgiPatient");
		sd.setUrl(PROFILE_URL);
		sd.setName("OsgiPatient");
		sd.setStatus(PublicationStatus.DRAFT);
		sd.setKind(StructureDefinition.StructureDefinitionKind.RESOURCE);
		sd.setAbstract(false);
		sd.setType("Patient");
		sd.setBaseDefinition("http://hl7.org/fhir/StructureDefinition/Patient");
		sd.setDerivation(StructureDefinition.TypeDerivationRule.CONSTRAINT);
		ElementDefinition family = sd.getDifferential().addElement();
		family.setId("Patient.name.family");
		family.setPath("Patient.name.family");
		family.setMin(1);
		write(dir, "StructureDefinition-OsgiPatient.json", sd);

		CodeSystem cs = new CodeSystem();
		cs.setId("osgi-sex");
		cs.setUrl(CODE_SYSTEM_URL);
		cs.setName("osgi-sex-codes");
		cs.setStatus(PublicationStatus.DRAFT);
		cs.setContent(CodeSystem.CodeSystemContentMode.COMPLETE);
		cs.addConcept().setCode("male");
		cs.addConcept().setCode("female");
		write(dir, "CodeSystem-osgi-sex.json", cs);

		ValueSet vs = new ValueSet();
		vs.setId("osgi-sex");
		vs.setUrl(VALUE_SET_URL);
		vs.setName("osgi-sex");
		vs.setStatus(PublicationStatus.DRAFT);
		vs.getCompose().addInclude().setSystem(CODE_SYSTEM_URL);
		write(dir, "ValueSet-osgi-sex.json", vs);
	}

	private static void write(Path dir, String file, org.hl7.fhir.instance.model.api.IBaseResource resource) throws IOException {
		Files.writeString(dir.resolve(file), R4.newJsonParser().encodeResourceToString(resource));
	}
}
