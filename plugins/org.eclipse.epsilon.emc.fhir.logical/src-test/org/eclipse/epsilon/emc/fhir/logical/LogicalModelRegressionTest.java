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

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.Test;

/**
 * Regression tests (fold-in task 1.2, ported to the HAPI-backed driver in group 3) for the two root
 * conventions of the logical driver's known users:
 * <ul>
 *   <li><b>multi-root</b>: tadpole's {@code uml2logical.etl} emits every state and transition as its
 *       own root, each path prefixed with the model name ({@code TaskLifecycle.init},
 *       {@code TaskLifecycle.cancel}); the prefix is never an element itself (fhir-emc#3);</li>
 *   <li><b>bare root</b>: logimomo-etl emits one root whose path is the bare model name
 *       ({@code Encounter}) with everything below it.</li>
 * </ul>
 * Fixtures are in {@code test-resources/logical-golden/corpus/{multi-root,bare-root-encounter}}.
 */
public class LogicalModelRegressionTest {

	// --- multi-root (tadpole) ---

	@Test
	public void multiRootLoadsEveryPrefixedRoot() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = loadCase("multi-root", version);
			try {
				IBaseResource lm = single(driver);
				assertEquals("TaskLifecycle", access(lm).name(lm), version);
				List<IBase> roots = roots(driver, lm);
				assertEquals(List.of("TaskLifecycle.init", "TaskLifecycle.open", "TaskLifecycle.done",
						"TaskLifecycle.cancelled", "TaskLifecycle.start", "TaskLifecycle.cancel"),
						paths(roots), version + ": all six prefixed roots, in document order");

				IBase open = roots.get(1);
				assertEquals(List.of("TaskLifecycle.open.waiting", "TaskLifecycle.open.running"),
						paths(children(driver, open)), version + ": real nesting under a root is still a child");
				assertTrue(driver.isBackbone(open));

				IBase cancel = roots.get(5);
				assertEquals("cancel", driver.getPropertyGetter().invoke(cancel, "name", null), version);
				assertEquals(1, view(cancel).min());
				assertEquals(2, view(cancel).mappings().size());
				assertEquals("source:TaskLifecycle.open", view(cancel).mappings().get(0).map());
				assertEquals("target:TaskLifecycle.cancelled", view(cancel).mappings().get(1).map());
				assertEquals("tadpole-transition-ref", view(cancel).mappings().get(0).identity());

				// elements are reachable by type, not only through rootElements
				assertEquals(8, driver.getAllOfType("ElementNode").size());
				assertEquals(6, ((List<?>) driver.getPropertyGetter().invoke(lm, "rootElements", null)).size());
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void multiRootSurvivesStoreAndReload() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver source = loadCase("multi-root", version);
			Path out = Files.createDirectories(Path.of("target/test-output-regression/multi-root", version));
			try {
				assertTrue(source.store(out.toString()));
			} finally {
				source.dispose();
			}
			FhirLogicalModelDriver reloaded = load(out, version);
			try {
				IBaseResource lm = single(reloaded);
				List<IBase> roots = roots(reloaded, lm);
				assertEquals(List.of("TaskLifecycle.init", "TaskLifecycle.open", "TaskLifecycle.done",
						"TaskLifecycle.cancelled", "TaskLifecycle.start", "TaskLifecycle.cancel"),
						paths(roots), version);
				assertEquals(List.of("TaskLifecycle.open.waiting", "TaskLifecycle.open.running"),
						paths(children(reloaded, roots.get(1))), version);
				assertEquals(2, view(roots.get(4)).mappings().size(), version);
				assertEquals(1, access(lm).mappings(lm).size(), version);
			} finally {
				reloaded.dispose();
			}
		}
	}

	@Test
	public void multiRootFshPrintsEveryRootAndItsMappings() throws Exception {
		FhirLogicalModelDriver driver = loadCase("multi-root", "R4");
		Path out = Files.createDirectories(Path.of("target/test-output-regression/multi-root-fsh"));
		try {
			assertTrue(driver.storeFsh(out.toString()));
		} finally {
			driver.dispose();
		}
		String fsh = Files.readString(out.resolve("TaskLifecycle.fsh"));
		for (String root : List.of("init", "open", "done", "cancelled", "start", "cancel")) {
			assertTrue(fsh.contains("* " + root + " "), "root '" + root + "' missing from FSH:\n" + fsh);
		}
		assertTrue(fsh.contains("* open.waiting 0..1"), fsh);
		assertTrue(fsh.contains("* cancel -> \"source:TaskLifecycle.open\""), fsh);
	}

	@Test
	public void multiRootBuiltTheWayTheEtlBuildsIt() throws Exception {
		// uml2logical.etl: "new Target!LogicalModel" through the driver, the roots added to the model
		// (now with addChild on the model, which gives each the model name as prefix), then store(). Then reload.
		for (String version : VERSIONS) {
			FhirLogicalModelDriver target = emptyDriver(version);
			Path out = Files.createDirectories(Path.of("target/test-output-regression/multi-root-etl", version));
			try {
				IBaseResource lm = (IBaseResource) target.createInstance("LogicalModel");
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(target);
				target.getPropertySetter().invoke(lm, "url", "https://tadpole.example/TaskLifecycle", null);
				target.getPropertySetter().invoke(lm, "name", "TaskLifecycle", null);
				authoring.setTarget(lm);
				authoring.addChild("init", null, 0, "1");
				authoring.addChild("cancel", null, 0, "1");
				assertEquals(1, target.getAllOfType("LogicalModel").size(), "createInstance adds the model to the driver");
				assertEquals(2, ((List<?>) target.getPropertyGetter().invoke(lm, "rootElements", null)).size());
				assertTrue(target.store(out.toString()));
			} finally {
				target.dispose();
			}
			FhirLogicalModelDriver reloaded = load(out, version);
			try {
				assertEquals(List.of("TaskLifecycle.init", "TaskLifecycle.cancel"), paths(roots(reloaded, single(reloaded))), version);
			} finally {
				reloaded.dispose();
			}
		}
	}

	// --- bare root (logimomo-etl) ---

	@Test
	public void bareRootEncounterLoadsAsOneRootWithItsTree() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = loadCase("bare-root-encounter", version);
			try {
				IBaseResource lm = single(driver);
				assertEquals("Encounter", access(lm).name(lm), version);
				assertEquals(1, roots(driver, lm).size(), version);

				IBase root = roots(driver, lm).get(0);
				assertEquals("Encounter", path(root));
				assertEquals("Encounter", driver.getPropertyGetter().invoke(root, "name", null));
				assertEquals(Boolean.TRUE, driver.getPropertyGetter().invoke(root, "mustSupport", null));
				assertEquals(List.of("Encounter.Items", "Encounter.Start"), paths(children(driver, root)), version);

				IBase items = children(driver, root).get(0);
				assertTrue(driver.isBackbone(items));
				assertEquals(List.of("Encounter.Items.Reason"), paths(children(driver, items)), version);
				assertEquals(List.of("CodeableConcept"), view(children(driver, items).get(0)).typeCodes());
				assertEquals(4, driver.getAllOfType("ElementNode").size(), version);
			} finally {
				driver.dispose();
			}
		}
	}

	@Test
	public void bareRootEncounterSurvivesStoreAndReload() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver source = loadCase("bare-root-encounter", version);
			Path out = Files.createDirectories(Path.of("target/test-output-regression/bare-root", version));
			try {
				assertTrue(source.store(out.toString()));
			} finally {
				source.dispose();
			}
			FhirLogicalModelDriver reloaded = load(out, version);
			try {
				IBaseResource lm = single(reloaded);
				IBase root = roots(reloaded, lm).get(0);
				assertEquals(1, roots(reloaded, lm).size(), version);
				assertEquals("Encounter", path(root));
				assertEquals(List.of("Encounter.Items", "Encounter.Start"), paths(children(reloaded, root)), version);
				assertEquals(List.of("Encounter.Items.Reason"), paths(children(reloaded, children(reloaded, root).get(0))), version);
			} finally {
				reloaded.dispose();
			}
		}
	}

	@Test
	public void bareRootEncounterBuiltTheWayLogimomoBuildsIt() throws Exception {
		// adl2fhir.etl: url/name/title set as properties, the bare root created, children below it.
		for (String version : VERSIONS) {
			FhirLogicalModelDriver target = emptyDriver(version);
			Path out = Files.createDirectories(Path.of("target/test-output-regression/bare-root-etl", version));
			try {
				IBaseResource lm = (IBaseResource) target.createInstance("LogicalModel");
				target.getPropertySetter().invoke(lm, "url", "https://jgsuess.dev/fhir/logical-models/Encounter", null);
				target.getPropertySetter().invoke(lm, "name", "Encounter", null);
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(target);
				authoring.setTarget(lm);
				IBase root = authoring.addRoot();
				assertEquals("Encounter", path(root));
				authoring.setTarget(root);
				IBase items = authoring.addBackbone("Items", 0, "1");
				authoring.setTarget(items);
				authoring.addChild("Reason", "CodeableConcept", 0, "*");
				assertEquals(3, target.getAllOfType("ElementNode").size());
				assertEquals(1, roots(target, lm).size());
				assertTrue(target.store(out.toString()));
			} finally {
				target.dispose();
			}
			FhirLogicalModelDriver reloaded = load(out, version);
			try {
				IBaseResource lm = single(reloaded);
				assertEquals("https://jgsuess.dev/fhir/logical-models/Encounter", access(lm).type(lm));
				IBase root = roots(reloaded, lm).get(0);
				assertEquals(List.of("Encounter.Items"), paths(children(reloaded, root)), version);
			} finally {
				reloaded.dispose();
			}
		}
	}

	@Test
	public void bareRootFshOmitsTheWrapperRootAndNestsOneLevel() throws Exception {
		FhirLogicalModelDriver driver = loadCase("bare-root-encounter", "R4");
		Path out = Files.createDirectories(Path.of("target/test-output-regression/bare-root-fsh"));
		try {
			assertTrue(driver.storeFsh(out.toString()));
		} finally {
			driver.dispose();
		}
		String fsh = Files.readString(out.resolve("Encounter.fsh"));
		assertTrue(fsh.contains("Logical: Encounter\n"), fsh);
		assertFalse(fsh.contains("* Encounter "), "the root named like the model is not printed as an element:\n" + fsh);
		assertTrue(fsh.contains("* Items 0..1 BackboneElement \"Items\""), fsh);
		assertTrue(fsh.contains("* Items.Reason 0..* CodeableConcept \"Reason\""), fsh);
		assertTrue(fsh.contains("* Start 1..1 dateTime \"Start\""), fsh);
	}

	// --- helpers ---

	private static FhirLogicalModelDriver loadCase(String corpusCase, String version) throws Exception {
		return load(GoldenSupport.CORPUS.resolve(corpusCase), version);
	}
}
