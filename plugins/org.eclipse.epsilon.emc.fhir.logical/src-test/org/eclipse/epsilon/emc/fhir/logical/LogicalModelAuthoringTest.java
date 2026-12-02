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
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring;
import org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel;
import org.eclipse.epsilon.emc.fhir.conformance.Issue;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.Test;

/**
 * The authoring surface of the logical driver (fold-in group 3) against the scenarios of
 * {@code specs/logical-model-authoring} and {@code logical-model-core}, for R4 and R5: the same
 * operations must give the same paths, cardinalities, types and bindings in both versions.
 */
public class LogicalModelAuthoringTest {

	@FunctionalInterface
	private interface Scenario {
		void run(String version, FhirLogicalModelDriver driver, LogicalModelAuthoring authoring) throws Exception;
	}

	private static void forEachVersion(Scenario scenario) throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				scenario.run(version, driver, new LogicalModelAuthoring(driver));
			} catch (AssertionError e) {
				throw new AssertionError(version + ": " + e.getMessage(), e);
			} finally {
				driver.dispose();
			}
		}
	}

	private static IBaseResource model(FhirLogicalModelDriver driver, String name) throws Exception {
		IBaseResource sd = (IBaseResource) driver.createInstance("LogicalModel");
		set(driver, sd, "url", "http://example.org/StructureDefinition/" + name);
		set(driver, sd, "name", name);
		return sd;
	}

	private static IBase root(LogicalModelAuthoring authoring, IBaseResource sd) {
		authoring.setTarget(sd);
		return authoring.addRoot();
	}

	// ---- creation ----

	@Test
	public void createInstanceGivesALogicalDefinitionWithTheDefaults() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource sd = (IBaseResource) driver.createInstance("LogicalModel");
			assertEquals(version.equals("R5") ? org.hl7.fhir.r5.model.StructureDefinition.class : org.hl7.fhir.r4.model.StructureDefinition.class, sd.getClass());
			assertEquals("logical", access(sd).kind(sd));
			assertEquals("specialization", access(sd).derivation(sd));
			assertEquals(FhirLogicalModelDriver.BASE_URL, access(sd).baseDefinition(sd));
			assertEquals(List.of(sd), new ArrayList<>(driver.getAllOfType("LogicalModel")), "it is in the model");
			assertTrue(driver.isOfType(sd, "LogicalModel"));
			assertTrue(driver.isOfKind(sd, "StructureDefinition"));
		});
	}

	@Test
	public void settingTheUrlSetsTheTypeUnlessItWasSetToSomethingElse() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource sd = (IBaseResource) driver.createInstance("LogicalModel");
			set(driver, sd, "url", "http://example.org/StructureDefinition/A");
			assertEquals("http://example.org/StructureDefinition/A", access(sd).type(sd));
			set(driver, sd, "url", "http://example.org/StructureDefinition/B");
			assertEquals("http://example.org/StructureDefinition/B", access(sd).type(sd), "follows the url while it was the default");
			assertEquals("http://example.org/StructureDefinition/B", access(sd).url(sd));

			IBaseResource explicit = (IBaseResource) driver.createInstance("LogicalModel");
			access(explicit).setDefinitionType(explicit, "http://example.org/StructureDefinition/Chosen");
			set(driver, explicit, "url", "http://example.org/StructureDefinition/C");
			assertEquals("http://example.org/StructureDefinition/Chosen", access(explicit).type(explicit), "an explicit type is kept");
		});
	}

	@Test
	public void createLogicalModelSetsUrlNameAndDefaults() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			authoring.setTarget("ignored");
			IBaseResource sd = authoring.createLogicalModel("http://example.org/StructureDefinition/Made", "Made");
			assertEquals("Made", access(sd).name(sd));
			assertEquals("http://example.org/StructureDefinition/Made", access(sd).type(sd));
			assertEquals("logical", access(sd).kind(sd));
			assertEquals("specialization", access(sd).derivation(sd));
			assertSame(sd, driver.resolve("http://example.org/StructureDefinition/Made"), "visible to resolve()");
			assertThrows(IllegalArgumentException.class, () -> authoring.createLogicalModel("http://example.org/StructureDefinition/Made", "Again"));
			// the one-argument form takes the url as target
			authoring.setTarget("http://example.org/StructureDefinition/Other");
			IBaseResource other = authoring.createLogicalModel("Other");
			assertEquals("Other", access(other).name(other));
		});
	}

	@Test
	public void elementNodeIsAnElementNotAttachedToAModel() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			Object node = driver.createInstance("ElementNode");
			assertTrue(driver.isOfType(node, "ElementNode"));
			assertNull(driver.definitionOf(node));
			assertFalse(driver.owns(node));
			assertTrue(driver.getAllOfType("ElementNode").isEmpty(), "not attached, so not an element of any model");
		});
	}

	@Test
	public void readOnLoadFalseStartsEmptyEvenWithADirectory() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = new FhirLogicalModelDriver();
			driver.setName("Target");
			driver.setFhirVersion(version);
			driver.setLogicalModelDirectory("resources/logical-models");
			driver.setReadOnLoad(false);
			driver.load();
			try {
				assertTrue(driver.getAllOfType("LogicalModel").isEmpty(), version);
			} finally {
				driver.dispose();
			}
		}
	}

	// ---- elements ----

	@Test
	public void addChildToRootNestedAndRepeating() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource sd = model(driver, "MyModel");
			IBase root = root(authoring, sd);
			assertEquals("MyModel", path(root));

			authoring.setTarget(root);
			IBase name = authoring.addChild("name", "HumanName", 1, "1");
			assertEquals("MyModel.name", path(name));
			assertEquals("MyModel.name", access(name).id(name), "the id is set as well as the path");
			assertEquals(List.of("HumanName"), view(name).typeCodes());
			assertEquals(1, view(name).min());
			assertEquals("1", view(name).max());
			assertEquals(List.of(name), children(driver, root), "and it is a child of the root");
			assertEquals(root, driver.parentOf(name));

			authoring.setTarget(root);
			IBase identifier = authoring.addChild("identifier", "Identifier", 0, "*");
			assertEquals(0, view(identifier).min());
			assertEquals("*", view(identifier).max());

			authoring.setTarget(name);
			IBase given = authoring.addChild("given", "string", 0, "*");
			assertEquals("MyModel.name.given", path(given), "a path is computed from the parent's");

			// placed after the parent's descendants: name, name.given, identifier
			assertEquals(List.of("MyModel", "MyModel.name", "MyModel.name.given", "MyModel.identifier"),
				paths(new ArrayList<>(driver.getAllOfType("ElementNode").stream().map(o -> (IBase) o).toList())));
			// integer cardinality is accepted too
			authoring.setTarget(root);
			assertEquals("2", view(authoring.addChild("pair", "string", 2, 2)).max());
		});
	}

	@Test
	public void addBackboneIsBackboneOnceItHasChildren() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource sd = model(driver, "MyModel");
			IBase root = root(authoring, sd);
			authoring.setTarget(root);
			IBase address = authoring.addBackbone("address", 0, "*");
			assertEquals("MyModel.address", path(address));
			assertEquals(List.of("BackboneElement"), view(address).typeCodes());
			assertEquals(0, view(address).min());
			assertEquals("*", view(address).max());
			assertFalse(driver.isBackbone(address), "no children yet");
			authoring.setTarget(address);
			authoring.addChild("city", "string", 1, "1");
			assertTrue(driver.isBackbone(address));
			authoring.setTarget(address);
			assertTrue(authoring.isBackbone());
			assertEquals(Boolean.TRUE, get(driver, address, "isBackbone"));
		});
	}

	@Test
	public void childrenOfTheModelAreRootsOfAMultiRootModelOrChildrenOfTheBareRoot() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource multi = model(driver, "Machine");
			authoring.setTarget(multi);
			IBase init = authoring.addChild("init", "string", 0, "1");
			IBase go = authoring.addBackbone("go", 1, "1");
			assertEquals("Machine.init", path(init));
			assertEquals(List.of("Machine.init", "Machine.go"), paths(roots(driver, multi)), "no element 'Machine': both are roots");
			authoring.setTarget(go);
			authoring.addChild("via", "string", 0, "1");
			assertEquals(List.of("Machine.init", "Machine.go"), paths(roots(driver, multi)));

			IBaseResource bare = model(driver, "Bare");
			IBase bareRoot = root(authoring, bare);
			authoring.setTarget(bare);
			IBase child = authoring.addChild("x", "string", 0, "1");
			assertEquals(List.of(bareRoot), roots(driver, bare));
			assertEquals(List.of(child), children(driver, bareRoot), "with a bare root the model's child is the root's");
		});
	}

	@Test
	public void explicitPathsArePreserved() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource sd = model(driver, "Machine");
			ConformanceAuthoring conformance = new ConformanceAuthoring(driver);
			conformance.setTarget(sd);
			IBase busy = conformance.addElement("Machine.busy");
			conformance.setTarget(sd);
			IBase working = conformance.addElement("Machine.busy.working");
			assertEquals("Machine.busy", path(busy));
			assertEquals("Machine.busy.working", path(working));
			assertEquals(List.of(working), children(driver, busy));
			// a child below an element with an explicit path is computed from it
			authoring.setTarget(working);
			assertEquals("Machine.busy.working.sub", path(authoring.addChild("sub", "string", 0, "1")));
		});
	}

	@Test
	public void aDuplicateChildAndBadArgumentsAreErrors() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource sd = model(driver, "M");
			IBase root = root(authoring, sd);
			authoring.setTarget(root);
			authoring.addChild("a", "string", 0, "1");
			authoring.setTarget(root);
			assertThrows(IllegalArgumentException.class, () -> authoring.addChild("a", "string", 0, "1"));
			assertThrows(IllegalArgumentException.class, () -> authoring.addChild("b.c", "string", 0, "1"), "a name, not a path");
			assertThrows(IllegalArgumentException.class, () -> authoring.addChild("", "string", 0, "1"));
			assertThrows(IllegalArgumentException.class, () -> authoring.addChild("d", "string", 2, "1"), "max below min");
			authoring.setTarget("a string");
			assertThrows(IllegalArgumentException.class, () -> authoring.addChild("e", "string", 0, "1"));
			// a model without a name cannot have children added to it
			IBaseResource unnamed = (IBaseResource) driver.createInstance("LogicalModel");
			authoring.setTarget(unnamed);
			assertThrows(IllegalArgumentException.class, () -> authoring.addChild("f", "string", 0, "1"));
		});
	}

	// ---- the shared conformance operations on logical models ----

	@Test
	public void bindToCreatesAndReplacesTheBinding() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource sd = model(driver, "M");
			IBase root = root(authoring, sd);
			authoring.setTarget(root);
			IBase element = authoring.addChild("lang", "CodeableConcept", 0, "1");
			ConformanceAuthoring conformance = new ConformanceAuthoring(driver);
			conformance.setTarget(element);
			conformance.bindTo("http://hl7.org/fhir/ValueSet/languages", "required");
			assertEquals("http://hl7.org/fhir/ValueSet/languages", view(element).bindingValueSet());
			assertEquals("required", view(element).bindingStrength());
			conformance.setTarget(element);
			conformance.bindTo("http://example.org/ValueSet/new", "extensible");
			assertEquals("http://example.org/ValueSet/new", view(element).bindingValueSet());
			assertEquals("extensible", view(element).bindingStrength());
		});
	}

	@Test
	public void addMappingAndDeclareMappingIdentity() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource sd = model(driver, "M");
			authoring.setTarget(sd);
			assertSame(sd, authoring.declareMappingIdentity("fhir", "http://hl7.org/fhir", "FHIR Resource Mapping"));
			var declared = access(sd).mappings(sd);
			assertEquals(1, declared.size());
			assertEquals("fhir", declared.get(0).identity());
			assertEquals("http://hl7.org/fhir", declared.get(0).uri());
			assertEquals("FHIR Resource Mapping", declared.get(0).name());

			IBase root = root(authoring, sd);
			authoring.setTarget(root);
			IBase name = authoring.addChild("name", "HumanName", 1, "1");
			ConformanceAuthoring conformance = new ConformanceAuthoring(driver);
			conformance.setTarget(name);
			conformance.addMapping("fhir", "Patient.name");
			assertEquals("fhir", view(name).mappings().get(0).identity());
			assertEquals("Patient.name", view(name).mappings().get(0).map());
		});
	}

	@Test
	public void theResultIsAHapiDefinitionTheConformanceModelCanValidate() throws Exception {
		// "validate against the conformance validator without structural errors": needs the FHIR core
		// package in the package cache (as the conformance validation tests do)
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				IBaseResource sd = model(driver, "Checked");
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				authoring.setTarget(sd);
				authoring.declareMappingIdentity("fhir", "http://hl7.org/fhir", "FHIR");
				set(driver, sd, "status", "active");
				IBase root = root(authoring, sd);
				authoring.setTarget(root);
				IBase name = authoring.addChild("name", "string", 1, "1");
				ConformanceAuthoring conformance = new ConformanceAuthoring(driver);
				conformance.setTarget(name);
				conformance.addMapping("fhir", "Patient.name");
				List<Issue> errors = driver.validate(sd, null).stream().filter(Issue::isError).collect(Collectors.toList());
				assertTrue(errors.isEmpty(), version + ": " + errors);
			} finally {
				driver.dispose();
			}
		}
	}

	// ---- models and contributors ----

	@Test
	public void theContributorClaimsOnlyWhatItsDriverHolds() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource sd = model(driver, "M");
			IBase root = root(authoring, sd);
			assertTrue(authoring.contributesTo(sd));
			assertTrue(authoring.contributesTo(root));
			assertTrue(authoring.contributesTo("a string"), "createLogicalModel has a string target");
			assertFalse(authoring.contributesTo(driver.createInstance("ElementNode")), "an unattached element is nobody's");
			assertFalse(authoring.contributesTo(Integer.valueOf(1)));
			IBaseResource foreign = version.equals("R5") ? new org.hl7.fhir.r5.model.StructureDefinition() : new org.hl7.fhir.r4.model.StructureDefinition();
			assertFalse(authoring.contributesTo(foreign), "a definition of another model");
		});
	}

	@Test
	public void aConformanceModelNextToTheLogicalOneStaysTheTargetOfCreateProfile() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver logical = emptyDriver(version);
			FhirConformanceModel conformance = new FhirConformanceModel();
			conformance.setName("C");
			conformance.setFhirVersion(version);
			conformance.setUseBaseSpec(false);
			try {
				conformance.load();
				// the logical model comes first in the module, as it may in a script
				var module = new org.eclipse.epsilon.eol.EolModule();
				module.parse("return 'http://example.org/StructureDefinition/P'.createProfile('http://hl7.org/fhir/StructureDefinition/Patient');");
				module.getContext().getModelRepository().addModel(logical);
				module.getContext().getModelRepository().addModel(conformance);
				module.getContext().getOperationContributorRegistry().add(new ConformanceAuthoring());
				module.getContext().getOperationContributorRegistry().add(new LogicalModelAuthoring());
				assertNotNull(module.execute(), version);
				assertEquals(1, conformance.getAllOfType("StructureDefinition").size(), version);
				assertEquals(0, logical.allContents().size(), version + ": nothing was added to the logical model");
				assertTrue(logical.isDefaultAuthoringTarget() == false);
			} finally {
				conformance.dispose();
				logical.dispose();
			}
		}
	}

	// ---- loaded models ----

	@Test
	public void authoringOnALoadedModelEditsTheSnapshotAndStoreWritesBothLists() throws Exception {
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = load(Path.of("resources/logical-models"), version);
			Path out = Files.createDirectories(Path.of("target/test-output-authoring-loaded", version));
			try {
				IBaseResource sd = single(driver);
				IBase root = roots(driver, sd).get(0);
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				authoring.setTarget(root);
				IBase added = authoring.addChild("pulse", "integer", 0, "1");
				assertEquals(5, children(driver, root).size(), version + ": visible to navigation");
				assertEquals("BloodPressure.pulse", path(added));
				authoring.setTarget(sd);
				IBase viaModel = authoring.addChild("rhythm", "string", 0, "1");
				assertEquals("BloodPressure.rhythm", path(viaModel));
				assertSame(root, driver.parentOf(viaModel), version + ": the model's child is below the bare root");
				assertTrue(driver.store(out.toString()));
				// the held definition is untouched by storing
				assertTrue(access(sd).elements(sd, true).isEmpty(), "the loaded definition had only a snapshot, and storing wrote the differential into a copy");
			} finally {
				driver.dispose();
			}
			FhirLogicalModelDriver reloaded = load(out, version);
			try {
				IBaseResource sd = single(reloaded);
				assertNotNull(findElement(reloaded, "BloodPressure.pulse"), version);
				assertEquals(access(sd).elements(sd, false).size(), access(sd).elements(sd, true).size(), version + ": same elements in both lists");
				assertTrue(access(sd).elements(sd, true).stream().anyMatch(e -> path(e).equals("BloodPressure.rhythm")), version);
			} finally {
				reloaded.dispose();
			}
		}
	}

	@Test
	public void storingDoesNotChangeTheModel() throws Exception {
		forEachVersion((version, driver, authoring) -> {
			IBaseResource sd = model(driver, "M");
			IBase root = root(authoring, sd);
			authoring.setTarget(root);
			authoring.addChild("a", "string", 0, "1");
			Path out = Files.createDirectories(Path.of("target/test-output-authoring-store", version));
			assertEquals(0, access(sd).elements(sd, false).size(), "an authored model has only a differential");
			assertTrue(driver.store(out.toString()));
			assertEquals(0, access(sd).elements(sd, false).size(), "storing wrote the snapshot into a copy");
			assertEquals(2, access(sd).elements(sd, true).size());
		});
	}

	@Test
	public void sameScriptBothVersionsSameShape() throws Exception {
		List<List<String>> shapes = new ArrayList<>();
		for (String version : VERSIONS) {
			FhirLogicalModelDriver driver = emptyDriver(version);
			try {
				LogicalModelAuthoring authoring = new LogicalModelAuthoring(driver);
				IBaseResource sd = model(driver, "Shape");
				IBase root = root(authoring, sd);
				authoring.setTarget(root);
				IBase a = authoring.addChild("a", "CodeableConcept", 1, "1");
				ConformanceAuthoring conformance = new ConformanceAuthoring(driver);
				conformance.setTarget(a);
				conformance.bindTo("http://example.org/ValueSet/a", "preferred");
				authoring.setTarget(root);
				IBase b = authoring.addBackbone("b", 0, "*");
				authoring.setTarget(b);
				authoring.addChild("c", "date", 0, "1");
				List<String> shape = new ArrayList<>();
				for (Object o : driver.getAllOfType("ElementNode")) {
					var v = view((IBase) o);
					shape.add(v.path() + " " + v.min() + ".." + v.max() + " " + v.typeCodes() + " " + v.bindingValueSet() + " " + v.bindingStrength());
				}
				shapes.add(shape);
			} finally {
				driver.dispose();
			}
		}
		assertEquals(shapes.get(0), shapes.get(1));
		assertEquals(4, shapes.get(0).size());
	}
}
