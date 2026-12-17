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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import ca.uhn.fhir.context.FhirContext;

/** Builds small R4/R5 conformance resources and files for the driver tests. */
final class ConformanceFixtures {

	static final FhirContext R4 = FhirContext.forR4Cached();
	static final FhirContext R5 = FhirContext.forR5Cached();

	private ConformanceFixtures() {}

	static Path tempDir() throws IOException {
		return Files.createTempDirectory("fhir-conformance-test");
	}

	static void delete(Path dir) throws IOException {
		if (dir == null) return;
		try (var files = Files.walk(dir)) {
			files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
		}
	}

	/**
	 * Element ids of the test profile: two roots, a slicing element with a slice that has its own
	 * children, and a nested element.
	 */
	static final String[] ELEMENT_IDS = {
		"Patient", "Patient.identifier", "Patient.identifier.system", "Patient.identifier:ihi",
		"Patient.identifier:ihi.system", "Patient.name", "Patient.name.family",
		"Other", "Other.thing"
	};

	static org.hl7.fhir.r4.model.StructureDefinition r4Profile(String name, String baseUrl) {
		var sd = new org.hl7.fhir.r4.model.StructureDefinition();
		sd.setId(name);
		sd.setUrl("http://example.org/StructureDefinition/" + name);
		sd.setName(name);
		sd.setStatus(org.hl7.fhir.r4.model.Enumerations.PublicationStatus.DRAFT);
		sd.setKind(org.hl7.fhir.r4.model.StructureDefinition.StructureDefinitionKind.RESOURCE);
		sd.setAbstract(false);
		sd.setType("Patient");
		sd.setBaseDefinition(baseUrl);
		sd.setDerivation(org.hl7.fhir.r4.model.StructureDefinition.TypeDerivationRule.CONSTRAINT);
		return sd;
	}

	static void addR4Elements(org.hl7.fhir.r4.model.StructureDefinition sd, boolean snapshot, String... ids) {
		for (String id : ids) {
			var ed = snapshot ? sd.getSnapshot().addElement() : sd.getDifferential().addElement();
			ed.setId(id);
			ed.setPath(id.replaceAll(":[^.]*", ""));
			int colon = id.lastIndexOf(':');
			if (colon > id.lastIndexOf('.')) ed.setSliceName(id.substring(colon + 1));
			if (id.endsWith(".name")) ed.setMustSupport(true);
		}
	}

	static org.hl7.fhir.r5.model.StructureDefinition r5Profile(String name, String baseUrl) {
		var sd = new org.hl7.fhir.r5.model.StructureDefinition();
		sd.setId(name);
		sd.setUrl("http://example.org/StructureDefinition/" + name);
		sd.setName(name);
		sd.setStatus(org.hl7.fhir.r5.model.Enumerations.PublicationStatus.DRAFT);
		sd.setKind(org.hl7.fhir.r5.model.StructureDefinition.StructureDefinitionKind.RESOURCE);
		sd.setAbstract(false);
		sd.setType("Patient");
		sd.setBaseDefinition(baseUrl);
		sd.setDerivation(org.hl7.fhir.r5.model.StructureDefinition.TypeDerivationRule.CONSTRAINT);
		return sd;
	}

	static void addR5Elements(org.hl7.fhir.r5.model.StructureDefinition sd, String... ids) {
		for (String id : ids) {
			var ed = sd.getSnapshot().addElement();
			ed.setId(id);
			ed.setPath(id.replaceAll(":[^.]*", ""));
			int colon = id.lastIndexOf(':');
			if (colon > id.lastIndexOf('.')) ed.setSliceName(id.substring(colon + 1));
		}
	}

	static org.hl7.fhir.r4.model.ValueSet r4ValueSet(String name, String version) {
		var vs = new org.hl7.fhir.r4.model.ValueSet();
		vs.setId(name);
		vs.setUrl("http://example.org/ValueSet/" + name);
		vs.setVersion(version);
		vs.setName(name);
		vs.setStatus(org.hl7.fhir.r4.model.Enumerations.PublicationStatus.DRAFT);
		return vs;
	}

	static void writeJson(Path dir, String file, org.hl7.fhir.instance.model.api.IBaseResource resource, FhirContext ctx) throws IOException {
		Files.writeString(dir.resolve(file), ctx.newJsonParser().encodeResourceToString(resource));
	}

	static void writeXml(Path dir, String file, org.hl7.fhir.instance.model.api.IBaseResource resource, FhirContext ctx) throws IOException {
		Files.writeString(dir.resolve(file), ctx.newXmlParser().encodeResourceToString(resource));
	}

	/** Writes a FHIR NPM package ({@code package/package.json} plus the given files) as a .tgz. */
	static void writeTgz(Path target, String name, String version, Map<String, String> files) throws IOException {
		writeTgz(target, name, version, Map.of(), files);
	}

	/** As above, with the {@code dependencies} (package id to version) of the package.json. */
	static void writeTgz(Path target, String name, String version, Map<String, String> dependencies, Map<String, String> files) throws IOException {
		Map<String, String> entries = new LinkedHashMap<>();
		StringBuilder deps = new StringBuilder();
		dependencies.forEach((id, v) -> deps.append(deps.length() == 0 ? "" : ",").append('"').append(id).append("\":\"").append(v).append('"'));
		entries.put("package/package.json", "{\"name\":\"" + name + "\",\"version\":\"" + version
			+ "\",\"fhirVersions\":[\"4.0.1\"],\"type\":\"fhir.ig\",\"dependencies\":{" + deps + "}}");
		files.forEach((k, v) -> entries.put("package/" + k, v));
		ByteArrayOutputStream tar = new ByteArrayOutputStream();
		for (var e : entries.entrySet()) {
			byte[] data = e.getValue().getBytes(StandardCharsets.UTF_8);
			byte[] header = new byte[512];
			put(header, 0, e.getKey(), 100);
			put(header, 100, "0000644", 8);
			put(header, 108, "0000000", 8);
			put(header, 116, "0000000", 8);
			put(header, 124, String.format("%011o", data.length), 12);
			put(header, 136, String.format("%011o", 0), 12);
			put(header, 148, "        ", 8);
			header[156] = '0';
			put(header, 257, "ustar", 6);
			put(header, 263, "00", 2);
			long sum = 0;
			for (byte b : header) sum += b & 0xff;
			put(header, 148, String.format("%06o", sum) + "\0 ", 8);
			tar.write(header);
			tar.write(data);
			tar.write(new byte[(512 - data.length % 512) % 512]);
		}
		tar.write(new byte[1024]);
		try (var out = new GZIPOutputStream(Files.newOutputStream(target))) {
			out.write(tar.toByteArray());
		}
	}

	private static void put(byte[] buf, int offset, String value, int max) {
		byte[] bytes = value.getBytes(StandardCharsets.US_ASCII);
		System.arraycopy(bytes, 0, buf, offset, Math.min(bytes.length, max));
	}
}
