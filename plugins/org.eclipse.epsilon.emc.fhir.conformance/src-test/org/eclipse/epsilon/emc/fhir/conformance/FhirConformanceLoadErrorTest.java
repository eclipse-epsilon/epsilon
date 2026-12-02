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

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.epsilon.eol.exceptions.models.EolModelLoadingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

/**
 * Loading must fail loudly: a configured source that cannot be loaded is an
 * {@link EolModelLoadingException}, never a silently empty model.
 */
public class FhirConformanceLoadErrorTest {

	Path dir;

	@BeforeEach
	public void createDir() throws Exception {
		dir = Files.createTempDirectory("fhir-conformance-load-error");
	}

	@AfterEach
	public void deleteDir() throws Exception {
		try (var files = Files.walk(dir)) {
			files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
		}
	}

	private FhirConformanceModel newModel() {
		FhirConformanceModel model = new FhirConformanceModel();
		model.setName("IG");
		model.setFhirVersion("R4");
		return model;
	}

	private static String messageOf(EolModelLoadingException e) {
		return String.valueOf(e.getMessage()) + " " + e.getReason();
	}

	@Test
	public void missingPackageThrowsNamingIdAndVersion() {
		FhirConformanceModel model = newModel();
		model.setPackageId("nonexistent.bogus.package");
		model.setPackageVersion("0.0.1");
		EolModelLoadingException e = assertThrows(EolModelLoadingException.class, model::load);
		String message = messageOf(e);
		assertTrue(message.contains("nonexistent.bogus.package"), message);
		assertTrue(message.contains("0.0.1"), message);
	}

	@Test
	public void missingDirectoryThrows() {
		FhirConformanceModel model = newModel();
		model.setConformanceDirectory(dir.resolve("does-not-exist").toString());
		EolModelLoadingException e = assertThrows(EolModelLoadingException.class, model::load);
		assertTrue(messageOf(e).contains("does-not-exist"), messageOf(e));
	}

	@Test
	public void unparseableResourceFileThrowsNamingTheFile() throws Exception {
		Files.writeString(dir.resolve("broken-profile.json"),
			"{ \"resourceType\": \"StructureDefinition\", \"url\": ");
		FhirConformanceModel model = newModel();
		model.setConformanceDirectory(dir.toString());
		EolModelLoadingException e = assertThrows(EolModelLoadingException.class, model::load);
		assertTrue(messageOf(e).contains("broken-profile.json"), messageOf(e));
	}

	@Test
	public void jsonThatIsNotAFhirResourceIsIgnored() throws Exception {
		Files.writeString(dir.resolve("package.json"), "{ \"name\": \"x\", \"version\": \"1.0.0\" }");
		Files.writeString(dir.resolve("notes.json"), "this is not even json");
		Files.writeString(dir.resolve("StructureDefinition-ok.json"),
			"{ \"resourceType\": \"StructureDefinition\", \"url\": \"http://example.org/sd/ok\","
			+ " \"name\": \"Ok\", \"status\": \"draft\", \"kind\": \"resource\", \"abstract\": false,"
			+ " \"type\": \"Patient\" }");
		FhirConformanceModel model = newModel();
		model.setConformanceDirectory(dir.toString());
		model.load();
		assertEquals(1, model.getAllOfKind("StructureDefinition").size());
	}

	@Test
	public void nonConformanceResourceTypesAreIgnored() throws Exception {
		Files.writeString(dir.resolve("Patient-p1.json"),
			"{ \"resourceType\": \"Patient\", \"id\": \"p1\" }");
		// Not parsed at all, so even a resource type unknown to the FHIR version is not an error.
		Files.writeString(dir.resolve("Other.json"),
			"{ \"resourceType\": \"SomethingUnknown\", \"id\": \"x\" }");
		FhirConformanceModel model = newModel();
		model.setConformanceDirectory(dir.toString());
		model.load();
		assertEquals(0, model.getAllOfKind("StructureDefinition").size());
	}

	@Test
	public void resourceTypeIsTheTopLevelMemberWhateverTheMemberOrder() throws Exception {
		// a contained non-conformance resource comes before the resource's own resourceType
		Files.writeString(dir.resolve("c.json"),
			"{\"contained\":[{\"resourceType\":\"Patient\",\"id\":\"p\"}],\"resourceType\":\"ValueSet\","
			+ "\"id\":\"c\",\"url\":\"http://x/c\",\"status\":\"active\"}");
		// a string value or a nested member mentioning resourceType is not the file's type
		Files.writeString(dir.resolve("d.json"),
			"{\"note\":\"\\\"resourceType\\\": \\\"ValueSet\\\"\",\"nested\":{\"resourceType\":\"ValueSet\"},\"resourceType\":\"Patient\"}");
		FhirConformanceModel model = newModel();
		model.setConformanceDirectory(dir.toString());
		model.load();
		assertEquals(1, model.getAllOfKind("ValueSet").size());
		assertEquals(1, model.allContents().size());
		assertNull(ConformanceLoader.jsonResourceTypeOf("{\"a\":{\"resourceType\":\"ValueSet\"}}"));
		assertEquals("", ConformanceLoader.jsonResourceTypeOf("{\"resourceType\":7}"));
	}

	@Test
	public void directoryOfMixedResourcesLoadsOnlyConformanceResources() throws Exception {
		String sd = "{ \"resourceType\": \"StructureDefinition\", \"url\": \"http://example.org/sd/%d\","
			+ " \"name\": \"N%d\", \"status\": \"draft\", \"kind\": \"resource\", \"abstract\": false, \"type\": \"Patient\" }";
		for (int i = 1; i <= 5; i++) Files.writeString(dir.resolve("sd" + i + ".json"), sd.formatted(i, i));
		for (int i = 1; i <= 3; i++) Files.writeString(dir.resolve("vs" + i + ".json"),
			"{ \"resourceType\": \"ValueSet\", \"url\": \"http://example.org/vs/" + i + "\", \"status\": \"draft\" }");
		for (int i = 1; i <= 2; i++) Files.writeString(dir.resolve("p" + i + ".json"), "{ \"resourceType\": \"Patient\", \"id\": \"p" + i + "\" }");
		Files.writeString(dir.resolve("cs.json"), "{ \"resourceType\": \"CodeSystem\", \"url\": \"http://example.org/cs\", \"status\": \"draft\", \"content\": \"complete\" }");
		FhirConformanceModel model = newModel();
		model.setConformanceDirectory(dir.toString());
		model.load();
		assertEquals(5, model.getAllOfKind("StructureDefinition").size());
		assertEquals(3, model.getAllOfKind("ValueSet").size());
		assertEquals(1, model.getAllOfKind("CodeSystem").size());
		assertEquals(9, model.allContents().size());
	}
}
