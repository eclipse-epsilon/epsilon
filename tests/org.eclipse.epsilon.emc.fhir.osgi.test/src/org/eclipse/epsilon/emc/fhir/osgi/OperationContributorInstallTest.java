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
import java.util.Set;
import java.util.stream.Collectors;

import org.eclipse.epsilon.emc.fhir.FhirOperationContributors;
import org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel;
import org.eclipse.epsilon.emc.fhir.logical.FhirLogicalModelDriver;
import org.eclipse.epsilon.eol.EolModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@link FhirOperationContributors} on a context that has none of the extension-registered
 * contributors (what the Ant tasks of Epsilon builds before the 2.9.0.202610022019 interim give
 * a script), independent of the Ant tasks.
 */
public class OperationContributorInstallTest {

	private Path dir;
	private FhirConformanceModel model;

	@BeforeEach
	public void setUp() throws Exception {
		dir = tempDir();
		writeModel(dir);
		model = new FhirConformanceModel();
		model.setName("C");
		model.setConformanceDirectory(dir.toString());
		model.setUseBaseSpec(false);
		model.load();
	}

	@AfterEach
	public void tearDown() throws Exception {
		model.dispose();
		delete(dir);
	}

	private static Set<String> contributorClasses(EolModule module) {
		return module.getContext().getOperationContributorRegistry().stream()
			.map(c -> c.getClass().getName()).collect(Collectors.toSet());
	}

	@Test
	public void installRegistersTheExtensionContributorsOnceAndTheOperationsWork() throws Exception {
		EolModule module = new EolModule();
		module.parse("return ValueSet.all.first().expand().size();");
		module.getContext().getModelRepository().addModel(model);
		assertFalse(contributorClasses(module).contains("org.eclipse.epsilon.emc.fhir.conformance.ConformanceEngineContributor"));

		int installed = FhirOperationContributors.install(module.getContext());
		assertTrue(installed >= 3, "the three conformance contributors at least, got " + installed);
		assertTrue(contributorClasses(module).containsAll(Set.of(
			"org.eclipse.epsilon.emc.fhir.conformance.ConformanceEngineContributor",
			"org.eclipse.epsilon.emc.fhir.conformance.ConformanceOperationContributor",
			"org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring")));
		assertEquals(0, FhirOperationContributors.install(module.getContext()), "a second install adds nothing");

		assertEquals(2, ((Number) module.execute()).intValue());
	}

	/** The logical bundle's authoring contributor is found at the extension point and works once installed (fold-in task 6.2). */
	@Test
	public void installRegistersTheLogicalAuthoringContributor() throws Exception {
		FhirLogicalModelDriver logical = new FhirLogicalModelDriver();
		logical.setName("L");
		logical.setReadOnLoad(false);
		logical.load();
		try {
			EolModule module = new EolModule();
			module.parse("""
				var lm = 'http://example.org/StructureDefinition/Installed'.createLogicalModel('Installed');
				var root = lm.addRoot();
				root.addChild('code', 'string', 1, '1');
				return ElementNode.all.size();
				""");
			module.getContext().getModelRepository().addModel(logical);
			assertFalse(contributorClasses(module).contains("org.eclipse.epsilon.emc.fhir.logical.LogicalModelAuthoring"));

			FhirOperationContributors.install(module.getContext());
			assertTrue(contributorClasses(module).contains("org.eclipse.epsilon.emc.fhir.logical.LogicalModelAuthoring"));
			assertEquals(2, ((Number) module.execute()).intValue());
		} finally {
			logical.dispose();
		}
	}
}
