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

import static org.eclipse.epsilon.emc.fhir.logical.LogicalTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.Test;

/**
 * The Logimomo {@code note-*} extensions on a load, store, reload round trip (fold-in tasks 4.1 and
 * 4.2; they replace the characterisation of the earlier driver, which lost them, recorded in task 1.3).
 *
 * <p>The extensions live on the HAPI objects, so they are stored and reloaded with the model; the
 * virtual properties {@code considerations} (alias {@code comment}), {@code purpose} and {@code misuse}
 * of {@link NoteExtensions} read and write them. The legacy {@code note:misuse} mapping is an ordinary
 * mapping now (task 4.3): it is neither migrated to the extension nor dropped.
 */
public class LogicalModelNoteRoundTripTest {

	private static final String NOTE = "https://aehrc.csiro.au/fhir/StructureDefinition/note-";

	private static FhirLogicalModelDriver loadNotes(Path directory, String version) throws Exception {
		return load(directory, version);
	}

	@Test
	public void noteValuesAreReadOnLoad() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = loadNotes(GoldenSupport.CORPUS.resolve("note-extensions"), version);
			try {
				IBaseResource lm = single(driver);
				IBase root = roots(driver, lm).get(0);
				IBase item = children(driver, root).get(0);

				assertEquals("Purpose text on the root", get(driver, lm, "purpose"), version);
				assertEquals("Misuse text on the root", get(driver, lm, "misuse"), version);
				assertEquals("Considerations text on the root", get(driver, root, "considerations"), version);
				assertEquals("Considerations text on the root", get(driver, root, "comment"), version + ": comment aliases considerations");
				assertEquals("Considerations text on a child", get(driver, item, "considerations"), version);
				assertEquals("Considerations text on a child", get(driver, item, "comment"), version);

				// the elements carry all three, whichever element they are on (earlier, only the root's were read)
				assertEquals("Purpose text on a child", get(driver, item, "purpose"), version);
				assertEquals("Misuse text on a child", get(driver, item, "misuse"), version);

				// nothing leaks out as a mapping any more
				assertTrue(view(root).mappings().isEmpty(), version);
				assertTrue(view(item).mappings().isEmpty(), version);
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void notesAreNullWhereThereAreNone() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = loadNotes(GoldenSupport.CORPUS.resolve("blood-pressure"), version);
			try {
				IBaseResource lm = single(driver);
				IBase root = roots(driver, lm).get(0);
				assertNull(get(driver, lm, "purpose"), version);
				assertNull(get(driver, lm, "misuse"), version);
				assertNull(get(driver, root, "considerations"), version);
				assertNull(get(driver, root, "misuse"), version);
				assertNull(get(driver, root, "purpose"), version);
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void everyNoteExtensionSurvivesStore() throws Exception {
		for (String version : VERSIONS) {
			Path out = Files.createDirectories(Path.of("target/test-output-notes", version));
			FhirLogicalModelDriver driver = loadNotes(GoldenSupport.CORPUS.resolve("note-extensions"), version);
			try {
				assertTrue(driver.store(out.toString()));
			} finally {
				driver.dispose();
			}

			String json = Files.readString(out.resolve("StructureDefinition-NoteBearer.json"));
			for (String note : List.of("considerations", "purpose", "misuse")) {
				assertTrue(json.contains(NOTE + note), version + ": " + note + " extension is written:\n" + json);
			}
			for (String text : List.of("Considerations text on the root", "Purpose text on the root", "Misuse text on the root",
					"Considerations text on a child", "Purpose text on a child", "Misuse text on a child")) {
				assertTrue(json.contains(text), version + ": " + text + ":\n" + json);
			}
			assertFalse(json.contains("note:misuse"), version + ": no legacy mapping is invented:\n" + json);
			assertFalse(json.contains("\"mapping\""), version + ":\n" + json);
		}
	}

	@Test
	public void loadStoreReloadKeepsEveryNote() throws Exception {
		for (String version : VERSIONS) {
			Path out = Files.createDirectories(Path.of("target/test-output-notes-reload", version));
			FhirLogicalModelDriver first = loadNotes(GoldenSupport.CORPUS.resolve("note-extensions"), version);
			try {
				assertTrue(first.store(out.toString()));
			} finally {
				first.dispose();
			}

			FhirLogicalModelDriver second = loadNotes(out, version);
			try {
				IBaseResource lm = single(second);
				IBase root = roots(second, lm).get(0);
				IBase item = children(second, root).get(0);
				assertEquals("Purpose text on the root", get(second, lm, "purpose"), version);
				assertEquals("Misuse text on the root", get(second, lm, "misuse"), version);
				assertEquals("Considerations text on the root", get(second, root, "comment"), version);
				assertEquals("Considerations text on a child", get(second, item, "considerations"), version);
				assertEquals("Purpose text on a child", get(second, item, "purpose"), version);
				assertEquals("Misuse text on a child", get(second, item, "misuse"), version);
			} finally {
				second.dispose();
			}
		}
	}

	@Test
	public void valuesSetByAScriptSurviveStore() throws Exception {
		for (String version : VERSIONS) {
			Path out = Files.createDirectories(Path.of("target/test-output-notes-set", version));
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				IBaseResource lm = (IBaseResource) driver.createInstance("LogicalModel");
				set(driver, lm, "url", "http://example.org/StructureDefinition/Noted");
				set(driver, lm, "name", "Noted");
				// purpose before the model has an element: kept on the definition until there is a root
				set(driver, lm, "purpose", "why it exists");
				assertEquals("why it exists", get(driver, lm, "purpose"), version);

				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				authoring.setTarget(lm);
				IBase root = authoring.addRoot();
				authoring.setTarget(root);
				IBase child = authoring.addChild("item", "string", 0, "1");

				set(driver, root, "comment", "use it for this");
				set(driver, child, "considerations", "mind the units");
				set(driver, child, "misuse", "not for that");
				set(driver, lm, "misuse", "not for the other");
				set(driver, lm, "purpose", "why it exists, revised");

				assertEquals("use it for this", get(driver, root, "considerations"), version);
				assertEquals("why it exists, revised", get(driver, lm, "purpose"), version);
				assertEquals("not for the other", get(driver, root, "misuse"), version + ": the model's misuse is the root element's");
				assertTrue(driver.store(out.toString()));
			} finally {
				driver.dispose();
			}

			FhirLogicalModelDriver second = loadNotes(out, version);
			try {
				IBaseResource lm = single(second);
				IBase root = roots(second, lm).get(0);
				IBase child = children(second, root).get(0);
				assertEquals("use it for this", get(second, root, "comment"), version);
				assertEquals("mind the units", get(second, child, "considerations"), version);
				assertEquals("not for that", get(second, child, "misuse"), version);
				assertEquals("not for the other", get(second, lm, "misuse"), version);
				assertEquals("why it exists, revised", get(second, lm, "purpose"), version);
			} finally {
				second.dispose();
			}
		}
	}

	@Test
	public void assigningNullRemovesTheExtension() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = loadNotes(GoldenSupport.CORPUS.resolve("note-extensions"), version);
			try {
				IBase item = children(driver, roots(driver, single(driver)).get(0)).get(0);
				set(driver, item, "misuse", null);
				assertNull(get(driver, item, "misuse"), version);
				assertEquals("Considerations text on a child", get(driver, item, "considerations"), version);
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void commentFallsBackToTheRealHapiCommentAndAssignsTheExtension() throws Exception {
		// ElementDefinition.comment is a real HAPI property: it stays readable where there is no note-considerations
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				IBaseResource lm = (IBaseResource) driver.createInstance("LogicalModel");
				set(driver, lm, "name", "Commented");
				set(driver, lm, "url", "http://example.org/StructureDefinition/Commented");
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				authoring.setTarget(lm);
				IBase root = authoring.addRoot();
				// the HAPI comment, set directly on the element
				if (root instanceof org.hl7.fhir.r4.model.ElementDefinition e) e.setComment("the real comment");
				else ((org.hl7.fhir.r5.model.ElementDefinition) root).setComment("the real comment");
				assertEquals("the real comment", String.valueOf(((org.hl7.fhir.instance.model.api.IPrimitiveType<?>) get(driver, root, "comment")).getValueAsString()), version);
				assertNull(get(driver, root, "considerations"), version);

				set(driver, root, "comment", "the note");
				assertEquals("the note", get(driver, root, "comment"), version);
				assertEquals("the note", get(driver, root, "considerations"), version);
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void legacyNoteMisuseMappingIsAnOrdinaryMapping() throws Exception {
		// adl2fhir.etl of logimomo-etl wrote root.addMapping("note:misuse", text); that call is the shared
		// addMapping now: an ordinary mapping, stored and reloaded as such. It does not become the extension
		// (use root.misuse = text), and the misuse property does not read it (task 4.3, design D5).
		for (String version : VERSIONS) {
			Path out = Files.createDirectories(Path.of("target/test-output-notes-legacy", version));
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				IBaseResource lm = (IBaseResource) driver.createInstance("LogicalModel");
				set(driver, lm, "name", "Legacy");
				set(driver, lm, "url", "http://example.org/StructureDefinition/Legacy");
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				authoring.setTarget(lm);
				IBase root = authoring.addRoot();
				ConformanceAuthoring conformance = new ConformanceAuthoring(driver);
				conformance.setTarget(root);
				conformance.addMapping("note:misuse", "Misuse text");
				assertNull(get(driver, root, "misuse"), version);
				assertTrue(driver.store(out.toString()));
			} finally {
				driver.dispose();
			}
			String json = Files.readString(out.resolve("StructureDefinition-Legacy.json"));
			assertTrue(json.contains("\"note:misuse\""), version + ":\n" + json);
			assertFalse(json.contains(NOTE + "misuse"), version + ":\n" + json);

			FhirLogicalModelDriver second = loadNotes(out, version);
			try {
				IBase root = roots(second, single(second)).get(0);
				assertEquals(List.of("note:misuse"), view(root).mappings().stream().map(m -> m.identity()).toList(), version);
				assertNull(get(second, root, "misuse"), version);
			} finally {
				second.dispose();
			}
		}
	}
}
