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

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import static org.eclipse.epsilon.emc.fhir.conformance.AuthoringFixture.*;

/**
 * The authoring operations ({@link ConformanceAuthoring}), every case run for R4 and for R5.
 * (Plain dynamic tests: the cases are written once and handed a fixture of each version.)
 */
public class ConformanceAuthoringTest {

	private interface Case {
		void run(AuthoringFixture f) throws Exception;
	}

	private static final String VS = "http://example.org/ValueSet/Gender";

	@TestFactory
	public Collection<DynamicNode> forBothVersions() {
		List<DynamicNode> versions = new ArrayList<>();
		for (String version : new String[] { "R4", "R5" }) {
			List<DynamicTest> tests = new ArrayList<>();
			add(tests, version, "createProfile defaults without a loaded base", ConformanceAuthoringTest::createProfileDefaults);
			add(tests, version, "createProfile takes type and kind from a loaded base", ConformanceAuthoringTest::createProfileFromLoadedBase);
			add(tests, version, "createProfile kind for core types and unknown bases", ConformanceAuthoringTest::createProfileKinds);
			add(tests, version, "createProfile errors", ConformanceAuthoringTest::createProfileErrors);
			add(tests, version, "addElement orders elements and computes ids and paths", ConformanceAuthoringTest::addElementOrderAndIds);
			add(tests, version, "addElement with a root element and with a type", ConformanceAuthoringTest::addElementRootAndType);
			add(tests, version, "addElement on an element adds a child", ConformanceAuthoringTest::addElementOnElement);
			add(tests, version, "addElement is slice-aware", ConformanceAuthoringTest::slicesAndNestedIds);
			add(tests, version, "addElement errors", ConformanceAuthoringTest::addElementErrors);
			add(tests, version, "constrain", ConformanceAuthoringTest::constrain);
			add(tests, version, "bindTo creates and replaces", ConformanceAuthoringTest::bindToCreatesAndReplaces);
			add(tests, version, "bindTo errors", ConformanceAuthoringTest::bindToErrors);
			add(tests, version, "addSlice errors", ConformanceAuthoringTest::addSliceErrors);
			add(tests, version, "createValueSet and include", ConformanceAuthoringTest::valueSets);
			add(tests, version, "include of the whole system widens a partial include", ConformanceAuthoringTest::includeWholeSystemWidens);
			add(tests, version, "a sliced authored profile can be snapshotted", ConformanceAuthoringTest::slicedProfileSnapshots);
			add(tests, version, "sliceBy sets the slicing", ConformanceAuthoringTest::sliceByAndErrors);
			add(tests, version, "editing after a snapshot makes it regenerate", ConformanceAuthoringTest::editAfterSnapshotRegenerates);
			add(tests, version, "created resources are visible to the model", ConformanceAuthoringTest::visibleToTheModel);
			add(tests, version, "element queries follow authoring", ConformanceAuthoringTest::elementIndexFollowsAuthoring);
			add(tests, version, "SdAccess mappings, extensions and reading", ConformanceAuthoringTest::sdAccessExtras);
			add(tests, version, "through EOL, with the Epsilon property setter", ConformanceAuthoringTest::throughEol);
			add(tests, version, "reusable authoring fixture", ConformanceAuthoringTest::authoredPatientProfile);
			versions.add(DynamicContainer.dynamicContainer(version, tests));
		}
		return versions;
	}

	private static void add(List<DynamicTest> tests, String version, String name, Case c) {
		tests.add(DynamicTest.dynamicTest(name, () -> {
			try (AuthoringFixture f = new AuthoringFixture(version)) {
				c.run(f);
			}
		}));
	}

	private static String message(Class<? extends Throwable> type, org.junit.jupiter.api.function.Executable e) {
		return assertThrows(type, e).getMessage();
	}

	// ---- profiles ----

	private static void createProfileDefaults(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		assertEquals(PROFILE_URL, f.access.url(sd));
		assertEquals("AuthoredPatient", f.primitive(sd, "name"));
		assertEquals(PATIENT_URL, f.primitive(sd, "baseDefinition"));
		assertEquals("constraint", f.primitive(sd, "derivation"));
		assertEquals("draft", f.primitive(sd, "status"));
		assertEquals("Patient", f.access.type(sd));
		assertEquals("resource", f.access.kind(sd));
		assertTrue(f.model.owns(sd));
	}

	private static void createProfileFromLoadedBase(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, BASE_URL);
		assertEquals("HumanName", f.access.type(sd));
		assertEquals("complex-type", f.access.kind(sd));
	}

	private static void createProfileKinds(AuthoringFixture f) {
		IBaseResource core = f.createProfile("http://example.org/StructureDefinition/A", "http://hl7.org/fhir/StructureDefinition/HumanName");
		assertEquals("HumanName", f.access.type(core));
		assertEquals("complex-type", f.access.kind(core));
		IBaseResource unknown = f.createProfile("http://example.org/StructureDefinition/B", "http://example.org/StructureDefinition/NotLoaded");
		assertEquals(ConformanceAuthoring.DEFAULT_KIND, f.access.kind(unknown));
		assertEquals("NotLoaded", f.access.type(unknown)); // documented guess
	}

	private static void createProfileErrors(AuthoringFixture f) {
		f.createProfile(PROFILE_URL, PATIENT_URL);
		assertTrue(message(IllegalArgumentException.class, () -> f.createProfile(PROFILE_URL, PATIENT_URL)).contains("already exists"));
		assertTrue(message(IllegalArgumentException.class, () -> f.createProfile(" ", PATIENT_URL)).contains("profile url"));
		assertTrue(message(IllegalArgumentException.class, () -> f.createProfile("http://example.org/x", null)).contains("base definition"));
		// a bare authoring contributor without a model has nowhere to put the profile
		ConformanceAuthoring orphan = new ConformanceAuthoring();
		orphan.setTarget("x");
		assertThrows(IllegalStateException.class, () -> orphan.createProfile("http://example.org/y", PATIENT_URL));
	}

	// ---- elements ----

	private static void addElementOrderAndIds(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		f.addElement(sd, "Patient.name");
		f.addElement(sd, "Patient.identifier");
		f.addElement(sd, "Patient.name.family"); // after its parent, before the next sibling
		f.addElement(sd, "Patient.birthDate");
		f.addElement(sd, "Patient.name.given");
		assertEquals(List.of("Patient.name", "Patient.name.family", "Patient.name.given", "Patient.identifier", "Patient.birthDate"), f.differentialIds(sd));
		IBase family = f.element(sd, "Patient.name.family");
		assertEquals("Patient.name.family", f.access.path(family));
		// nested: one level deeper
		f.addElement(sd, "Patient.name.period");
		f.addElement(sd, "Patient.name.period.start");
		assertEquals(List.of("Patient.name", "Patient.name.family", "Patient.name.given", "Patient.name.period", "Patient.name.period.start",
			"Patient.identifier", "Patient.birthDate"), f.differentialIds(sd));
		// the snapshot is not touched
		assertTrue(f.access.elements(sd, false).isEmpty());
	}

	private static void addElementRootAndType(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		f.addElement(sd, "Patient.name");
		IBase root = f.addElement(sd, "Patient"); // a root goes first
		assertEquals(List.of("Patient", "Patient.name"), f.differentialIds(sd));
		assertEquals("Patient", f.access.path(root));
		f.authoring.setTarget(sd);
		IBase typed = f.authoring.addElement("Patient.birthDate", "date");
		assertEquals(List.of("Patient", "Patient.name", "Patient.birthDate"), f.differentialIds(sd));
		assertSame(typed, f.element(sd, "Patient.birthDate"));
		assertEquals(sd, f.model.definitionOf(typed));
	}

	private static void addElementOnElement(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBase contact = f.addElement(sd, "Patient.contact");
		f.addElement(sd, "Patient.photo");
		IBase name = f.addElement(contact, "name");
		f.addElement(name, "text");
		assertEquals(List.of("Patient.contact", "Patient.contact.name", "Patient.contact.name.text", "Patient.photo"), f.differentialIds(sd));
		assertEquals("Patient.contact.name.text", f.access.path(f.element(sd, "Patient.contact.name.text")));
		assertTrue(message(IllegalArgumentException.class, () -> f.addElement(contact, "a.b")).contains("name of a child"));
	}

	private static void slicesAndNestedIds(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBase identifier = f.addElement(sd, "Patient.identifier");
		f.addElement(sd, "Patient.name");
		IBase ihi = f.addSlice(identifier, "ihi");
		assertEquals("Patient.identifier:ihi", f.access.id(ihi));
		assertEquals("Patient.identifier", f.access.path(ihi));
		assertEquals("ihi", f.access.sliceName(ihi));
		f.addElement(sd, "Patient.identifier:ihi.system");
		f.addElement(ihi, "value");
		IBase abn = f.addSlice(identifier, "abn");
		assertEquals("abn", f.access.sliceName(abn));
		f.addElement(sd, "Patient.identifier.use"); // a child of the sliced element goes before its slices
		f.addElement(sd, "Patient.identifier:abn.system");
		assertEquals(List.of("Patient.identifier", "Patient.identifier.use", "Patient.identifier:ihi", "Patient.identifier:ihi.system",
			"Patient.identifier:ihi.value", "Patient.identifier:abn", "Patient.identifier:abn.system", "Patient.name"), f.differentialIds(sd));
		assertEquals("Patient.identifier.system", f.access.path(f.element(sd, "Patient.identifier:ihi.system")));
		assertEquals("Patient.identifier.value", f.access.path(f.element(sd, "Patient.identifier:ihi.value")));
		assertEquals("Patient.identifier.system", f.access.path(f.element(sd, "Patient.identifier:abn.system")));
		// a slice added by path
		f.addElement(sd, "Patient.identifier:dva");
		assertEquals("dva", f.access.sliceName(f.element(sd, "Patient.identifier:dva")));
		assertEquals("Patient.identifier:dva", f.differentialIds(sd).get(f.differentialIds(sd).indexOf("Patient.name") - 1));
		// the tree the model derives from those ids agrees
		assertEquals(List.of("Patient.identifier:ihi.system", "Patient.identifier:ihi.value"), ids(f, f.model.childrenOf(ihi)));
		assertNull(f.model.parentOf(identifier));
	}

	private static List<String> ids(AuthoringFixture f, List<IBase> elements) {
		List<String> ids = new ArrayList<>();
		for (IBase e : elements) ids.add(f.access.id(e));
		return ids;
	}

	private static void addElementErrors(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		f.addElement(sd, "Patient.name");
		String unknown = message(IllegalArgumentException.class, () -> f.addElement(sd, "Patient.photo.title"));
		assertTrue(unknown.contains("unknown parent path 'Patient.photo'") && unknown.contains(PROFILE_URL), unknown);
		assertTrue(message(IllegalArgumentException.class, () -> f.addElement(sd, "Patient.identifier:ihi.system")).contains("unknown parent path 'Patient.identifier:ihi'"));
		String duplicate = message(IllegalArgumentException.class, () -> f.addElement(sd, "Patient.name"));
		assertTrue(duplicate.contains("'Patient.name' already exists"), duplicate);
		assertTrue(message(IllegalArgumentException.class, () -> f.addElement(sd, "Patient..name")).contains("malformed"));
		assertTrue(message(IllegalArgumentException.class, () -> f.addElement(sd, " ")).contains("path"));
		assertEquals(List.of("Patient.name"), f.differentialIds(sd)); // nothing was half-added
		// wrong targets
		f.authoring.setTarget("a string");
		assertTrue(message(IllegalArgumentException.class, () -> f.authoring.addElement("Patient.x")).contains("StructureDefinition"));
		f.authoring.setTarget(sd);
		assertTrue(message(IllegalArgumentException.class, () -> f.authoring.constrain(0, "1")).contains("ElementDefinition"));
		// an element of no StructureDefinition cannot be added to
		f.authoring.setTarget(f.version.equals("R4") ? new org.hl7.fhir.r4.model.ElementDefinition() : new org.hl7.fhir.r5.model.ElementDefinition());
		assertTrue(message(IllegalArgumentException.class, () -> f.authoring.addSlice("x")).contains("does not belong"));
	}

	private static void constrain(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBase name = f.addElement(sd, "Patient.name");
		assertSame(name, f.constrain(name, 1, "*"));
		assertEquals("1", f.primitive(sd, "differential.element.min"));
		assertEquals("*", f.primitive(sd, "differential.element.max"));
		f.authoring.setTarget(name);
		f.authoring.constrain(0, 2); // the numeric overload
		assertEquals("0", f.primitive(sd, "differential.element.min"));
		assertEquals("2", f.primitive(sd, "differential.element.max"));
		assertTrue(message(IllegalArgumentException.class, () -> f.constrain(name, 2, "1")).contains("below min"));
		assertTrue(message(IllegalArgumentException.class, () -> f.constrain(name, 0, "many")).contains("'*'"));
		assertTrue(message(IllegalArgumentException.class, () -> f.constrain(name, -1, "1")).contains("negative"));
		assertEquals("2", f.primitive(sd, "differential.element.max")); // failed calls changed nothing
	}

	private static void bindToCreatesAndReplaces(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBase gender = f.addElement(sd, "Patient.gender");
		assertNull(f.access.bindingValueSet(gender));
		f.bindTo(gender, VS, "required");
		assertEquals(VS, f.access.bindingValueSet(gender));
		assertEquals("required", f.access.bindingStrength(gender));
		f.bindTo(gender, VS + "2", "Extensible"); // replaced, not added; names are case-insensitive
		assertEquals(VS + "2", f.access.bindingValueSet(gender));
		assertEquals("extensible", f.access.bindingStrength(gender));
		for (String strength : new String[] { "preferred", "example" }) {
			f.bindTo(gender, VS, strength);
			assertEquals(strength, f.access.bindingStrength(gender));
		}
		assertEquals(1, f.access.elements(sd, true).size());
		// through the model's own property getter the binding is the HAPI one
		assertEquals(VS, f.primitive(sd, "differential.element.binding.valueSet"));
	}

	private static void bindToErrors(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBase gender = f.addElement(sd, "Patient.gender");
		f.bindTo(gender, VS, "required");
		String bad = message(IllegalArgumentException.class, () -> f.bindTo(gender, VS + "2", "mandatory"));
		assertTrue(bad.contains("unknown binding strength 'mandatory'") && bad.contains("required, extensible, preferred, example"), bad);
		assertTrue(message(IllegalArgumentException.class, () -> f.bindTo(gender, "", "required")).contains("value set url"));
		assertTrue(message(IllegalArgumentException.class, () -> f.bindTo(gender, VS, null)).contains("unknown binding strength"));
		assertEquals(VS, f.access.bindingValueSet(gender)); // the old binding survived the failures
		assertEquals("required", f.access.bindingStrength(gender));
	}

	private static void addSliceErrors(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBase identifier = f.addElement(sd, "Patient.identifier");
		IBase ihi = f.addSlice(identifier, "ihi");
		assertTrue(message(IllegalArgumentException.class, () -> f.addSlice(identifier, "ihi")).contains("already exists"));
		assertTrue(message(IllegalArgumentException.class, () -> f.addSlice(ihi, "x")).contains("itself a slice"));
		assertTrue(message(IllegalArgumentException.class, () -> f.addSlice(identifier, "a.b")).contains("invalid slice name"));
		assertTrue(message(IllegalArgumentException.class, () -> f.addSlice(identifier, "")).contains("slice name"));
	}

	// ---- value sets ----

	private static void valueSets(AuthoringFixture f) {
		IBaseResource vs = f.createValueSet(VS);
		assertEquals(VS, f.primitive(vs, "url"));
		assertEquals("Gender", f.primitive(vs, "name"));
		assertEquals("draft", f.primitive(vs, "status"));
		f.include(vs, "http://s", List.of("a", "b"));
		f.include(vs, "http://s", List.of("b", "c")); // merged, no duplicate b
		f.include(vs, "http://t", List.of());          // the whole system
		assertEquals(List.of("a", "b", "c"), f.access.includedCodes(vs, "http://s"));
		assertEquals(List.of(), f.access.includedCodes(vs, "http://t"));
		assertEquals("http://s", f.primitive(vs, "compose.include.system"));
		f.authoring.setTarget(vs);
		f.authoring.include("http://s", "d");
		f.authoring.include("http://u");
		assertEquals(List.of("a", "b", "c", "d"), f.access.includedCodes(vs, "http://s"));
		assertEquals(3, f.context.newTerser().getValues(vs, "compose.include").size()); // s, t, u
		assertTrue(message(IllegalArgumentException.class, () -> f.createValueSet(VS)).contains("already exists"));
		assertTrue(message(IllegalArgumentException.class, () -> f.include(vs, " ", List.of("a"))).contains("code system"));
		assertTrue(message(IllegalArgumentException.class, () -> f.include(vs, "http://s", List.of(" "))).contains("codes must not be blank"));
		f.authoring.setTarget(f.createProfile(PROFILE_URL, PATIENT_URL));
		assertTrue(message(IllegalArgumentException.class, () -> f.authoring.include("http://s")).contains("ValueSet"));
	}

	private static void includeWholeSystemWidens(AuthoringFixture f) {
		IBaseResource vs = f.createValueSet(VS);
		f.include(vs, "http://s", List.of("a"));
		f.include(vs, "http://s", List.of()); // the whole system, not just a
		assertEquals(List.of(), f.access.includedCodes(vs, "http://s"));
		assertEquals(1, f.context.newTerser().getValues(vs, "compose.include").size());
	}

	// ---- snapshots of authored profiles ----

	private static IBase snapshotElement(AuthoringFixture f, IBaseResource sd, String id) {
		for (IBase e : f.access.elements(sd, false)) if (id.equals(f.access.id(e))) return e;
		return null;
	}

	private static void slicedProfileSnapshots(AuthoringFixture f) {
		IBaseResource sd = f.authorPatientProfile();
		f.model.snapshot(sd);
		assertNotNull(snapshotElement(f, sd, "Patient.identifier:ihi"), "the slice is in the snapshot");
		assertNotNull(snapshotElement(f, sd, "Patient.identifier:ihi.system"));
	}

	private static void sliceByAndErrors(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBase identifier = f.addElement(sd, "Patient.identifier");
		f.sliceBy(identifier, "pattern", "system", "closed");
		f.addSlice(identifier, "ihi"); // keeps the slicing it was given
		assertTrue(f.access.hasSlicing(identifier));
		var terser = f.context.newTerser();
		assertEquals("pattern", terser.getSingleValueOrNull(identifier, "slicing.discriminator.type", org.hl7.fhir.instance.model.api.IPrimitiveType.class).getValueAsString());
		assertEquals("closed", terser.getSingleValueOrNull(identifier, "slicing.rules", org.hl7.fhir.instance.model.api.IPrimitiveType.class).getValueAsString());
		IBase plain = f.addElement(sd, "Patient.name");
		f.addSlice(plain, "official"); // no slicing given: the default one is created
		assertEquals("open", terser.getSingleValueOrNull(plain, "slicing.rules", org.hl7.fhir.instance.model.api.IPrimitiveType.class).getValueAsString());
		assertTrue(message(IllegalArgumentException.class, () -> f.sliceBy(identifier, "bogus", "system", "open")).contains("discriminator type"));
		assertTrue(message(IllegalArgumentException.class, () -> f.sliceBy(identifier, "value", "system", "bogus")).contains("slicing rules"));
		assertTrue(message(IllegalArgumentException.class, () -> f.sliceBy(identifier, "value", " ", "open")).contains("discriminator path"));
	}

	private static void editAfterSnapshotRegenerates(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBase birthDate = f.addElement(sd, "Patient.birthDate");
		f.model.snapshot(sd);
		var terser = f.context.newTerser();
		assertEquals("0", terser.getSingleValueOrNull(snapshotElement(f, sd, "Patient.birthDate"), "min", org.hl7.fhir.instance.model.api.IPrimitiveType.class).getValueAsString());
		f.constrain(birthDate, 1, "1");
		f.model.snapshot(sd);
		assertEquals("1", terser.getSingleValueOrNull(snapshotElement(f, sd, "Patient.birthDate"), "min", org.hl7.fhir.instance.model.api.IPrimitiveType.class).getValueAsString());
		// and stays put while nothing changes: the same snapshot component comes back
		Object snapshot = f.model.snapshot(sd);
		assertSame(snapshot, f.model.snapshot(sd));
	}

	// ---- the model sees what is authored ----

	private static void visibleToTheModel(AuthoringFixture f) throws Exception {
		int profilesBefore = f.model.getAllOfType("Profile").size();
		// the canonical index is built before the new resources exist, so it must be invalidated
		assertNull(f.model.resolve(PROFILE_URL));
		assertNull(f.model.resolve(VS));
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBaseResource vs = f.createValueSet(VS);
		assertSame(sd, f.model.resolve(PROFILE_URL));
		assertSame(vs, f.model.resolve(VS));
				assertEquals(profilesBefore + 1, f.model.getAllOfType("Profile").size());
		assertTrue(f.model.getAllOfType("Profile").contains(sd));
		assertTrue(f.model.getAllOfType("StructureDefinition").contains(sd));
		assertTrue(f.model.getAllOfType("ValueSet").contains(vs));
		assertTrue(f.model.isOfType(sd, "Profile"));
		assertSame(sd, f.eol("return '" + PROFILE_URL + "'.resolve();"));
		// the new profile is the base of the next one
		IBaseResource child = f.createProfile("http://example.org/StructureDefinition/Child", PROFILE_URL);
		assertEquals("Patient", f.access.type(child));
		assertEquals("resource", f.access.kind(child));
		assertSame(sd, f.model.resolve(f.primitive(child, "baseDefinition")));
	}

	private static void elementIndexFollowsAuthoring(AuthoringFixture f) throws Exception {
		assertEquals(0, f.model.getAllOfType("ElementDefinition").size());
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBase name = f.addElement(sd, "Patient.name");
		assertEquals(1, f.model.getAllOfType("ElementDefinition").size());
		IBase family = f.addElement(name, "family");
		assertEquals(2, f.model.getAllOfType("ElementDef").size());
		assertTrue(f.model.owns(family));
		assertEquals(List.of(family), f.model.childrenOf(name));
		assertSame(name, f.model.parentOf(family));
		f.addSlice(f.addElement(sd, "Patient.identifier"), "ihi");
		assertEquals(4, f.model.getAllOfType("ElementDefinition").size());
		f.model.deleteElement(family);
		assertTrue(f.model.childrenOf(name).isEmpty());
		assertEquals(List.of("Patient.name", "Patient.identifier", "Patient.identifier:ihi"), f.differentialIds(sd));
	}

	// ---- SdAccess beyond the operations ----

	private static void sdAccessExtras(AuthoringFixture f) {
		IBaseResource sd = f.createProfile(PROFILE_URL, PATIENT_URL);
		IBase name = f.addElement(sd, "Patient.name");
		f.access.addMapping(name, "rim", "Entity.name");
		f.access.addMapping(name, "v2", "PID-5");
		assertEquals("Entity.name", f.primitive(sd, "differential.element.mapping.map"));
		assertEquals("rim", f.primitive(sd, "differential.element.mapping.identity"));
		String url = "http://example.org/StructureDefinition/note";
		assertNull(f.access.getExtension(name, url));
		f.access.setExtension(name, url, "first");
		f.access.setExtension(name, url, "second"); // replaced
		assertEquals("second", f.access.getExtension(name, url));
		f.access.setExtension(sd, url, "on the definition");
		assertEquals("on the definition", f.access.getExtension(sd, url));
		f.access.setType(name, "HumanName");
		f.access.setType(name, "string"); // replaced, not appended
		assertEquals("string", f.primitive(sd, "differential.element.type.code"));
		assertEquals(1, f.context.newTerser().getValues(sd, "differential.element.type").size());
		assertSame(f.access.elements(sd, true).get(0), name); // the live list
		assertSame(SdAccess.forObject(sd), f.access);
		assertNull(SdAccess.forObject("x"));
	}

	// ---- from EOL ----

	private static void throughEol(AuthoringFixture f) throws Exception {
		String script = "var p = '" + PROFILE_URL + "'.createProfile('" + PATIENT_URL + "');"
			+ "var name = p.addElement('Patient.name');"
			+ "name.constrain(1, '*');"
			+ "name.addElement('family').constrain(1, 1);"
			+ "var gender = p.addElement('Patient.gender');"
			+ "gender.bindTo('" + VS + "', 'required');"
			+ "var vs = '" + VS + "'.createValueSet();"
			+ "vs.include('http://s', Sequence{'a', 'b'});"
			+ "p.name = 'Renamed';" // the model's property setter, on the object created above
			+ "return p;";
		IBaseResource p = (IBaseResource) f.eol(script);
		assertSame(p, f.model.resolve(PROFILE_URL));
		assertEquals("Renamed", f.primitive(p, "name"));
		assertEquals(List.of("Patient.name", "Patient.name.family", "Patient.gender"), f.differentialIds(p));
		assertEquals(VS, f.access.bindingValueSet(f.element(p, "Patient.gender")));
		assertEquals(List.of("a", "b"), f.access.includedCodes(f.model.resolve(VS), "http://s"));
		// queries in a later program see what the first one authored; the setter left the objects alone
		assertEquals(1, ((Number) f.eol("return Profile.all.select(s | s.getName() = 'Renamed').size();")).intValue());
		assertEquals(3, ((Number) f.eol("return ElementDefinition.all.size();")).intValue());
		assertEquals(1, ((Number) f.eol("return ValueSet.all.size();")).intValue());
		Object url = f.eol("return Profile.all.selectOne(s | s.getName() = 'Renamed').url;");
		assertEquals(PROFILE_URL, ((org.hl7.fhir.instance.model.api.IPrimitiveType<?>) url).getValueAsString());
		// and the setter path that moves a canonical keeps the index right
		f.eol("Profile.all.selectOne(s | s.getName() = 'Renamed').url = 'http://example.org/StructureDefinition/Moved';");
		assertNull(f.model.resolve(PROFILE_URL));
		assertSame(p, f.model.resolve("http://example.org/StructureDefinition/Moved"));
		// errors surface from EOL with their message
		Exception e = assertThrows(Exception.class, () -> f.eol("var p = Profile.all.selectOne(s | s.getName() = 'Renamed'); p.addElement('Patient.a.b');"));
		assertTrue(messages(e).contains("unknown parent path 'Patient.a'"), messages(e));
	}

	private static String messages(Throwable t) {
		StringBuilder sb = new StringBuilder();
		for (; t != null; t = t.getCause()) sb.append(t.getMessage()).append(" | ");
		return sb.toString();
	}

	// ---- the reusable fixture ----

	private static void authoredPatientProfile(AuthoringFixture f) throws Exception {
		IBaseResource sd = f.authorPatientProfile();
		assertEquals(List.of("Patient.name", "Patient.name.family", "Patient.identifier", "Patient.identifier:ihi",
			"Patient.identifier:ihi.system", "Patient.gender"), f.differentialIds(sd));
		assertEquals("required", f.access.bindingStrength(f.element(sd, "Patient.gender")));
		assertEquals(List.of("male", "female"), f.access.includedCodes(f.model.resolve("http://example.org/ValueSet/AuthoredGender"), "http://hl7.org/fhir/administrative-gender"));
		// serialises as a StructureDefinition of its version
		String json = f.context.newJsonParser().encodeResourceToString(sd);
		assertTrue(json.contains("\"derivation\":\"constraint\"") && json.contains("Patient.identifier:ihi.system"), json);
		IBaseResource parsed = f.context.newJsonParser().parseResource(json);
		assertEquals(6, f.access.elements(parsed, true).size());
	}

	// ---- registration ----

	@Test
	public void registeredInPluginXml() throws Exception {
		var doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File("plugin.xml"));
		NodeList extensions = doc.getElementsByTagName("extension");
		boolean registered = false;
		for (int i = 0; i < extensions.getLength(); i++) {
			Element ext = (Element) extensions.item(i);
			if (!ext.getAttribute("point").equals("org.eclipse.epsilon.common.dt.operationContributor")) continue;
			NodeList kids = ext.getElementsByTagName("operationContributor");
			for (int j = 0; j < kids.getLength(); j++) {
				String clazz = ((Element) kids.item(j)).getAttribute("class");
				if (clazz.endsWith(".ConformanceAuthoring")) {
					assertNotNull(Class.forName(clazz).getDeclaredConstructor().newInstance());
					registered = true;
				}
			}
		}
		assertTrue(registered, "ConformanceAuthoring registered as an operationContributor in plugin.xml (extension point org.eclipse.epsilon.common.dt.operationContributor)");
	}

	@Test
	public void contributesToTheRightTargets() {
		ConformanceAuthoring authoring = new ConformanceAuthoring(new FhirConformanceModel());
		assertTrue(authoring.contributesTo(new org.hl7.fhir.r4.model.StructureDefinition()));
		assertTrue(authoring.contributesTo(new org.hl7.fhir.r5.model.StructureDefinition()));
		assertTrue(authoring.contributesTo(new org.hl7.fhir.r4.model.ElementDefinition()));
		assertTrue(authoring.contributesTo(new org.hl7.fhir.r5.model.ValueSet()));
		assertTrue(authoring.contributesTo("a url"));
		assertFalse(authoring.contributesTo(new org.hl7.fhir.r4.model.Patient()));
		assertFalse(new ConformanceAuthoring().contributesTo("a url")); // no model in sight
	}
}
