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
import java.util.List;
import java.util.Map;

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.eol.exceptions.models.EolModelElementTypeNotFoundException;
import org.eclipse.epsilon.eol.exceptions.models.EolModelLoadingException;
import org.eclipse.epsilon.eol.exceptions.models.EolNotInstantiableModelElementTypeException;

import org.hl7.fhir.r4.model.ElementDefinition;
import org.hl7.fhir.r4.model.StructureDefinition;
import org.hl7.fhir.r4.model.ValueSet;

import static org.eclipse.epsilon.emc.fhir.conformance.ConformanceFixtures.*;

/**
 * Focused tests of the HAPI-backed model: type aliases, resolve(), mixed XML/JSON loading,
 * R5, multi-source loading and mutation. Built from small synthetic resources.
 */
public class FhirConformanceHapiModelTest {

	private static final String BASE = "http://hl7.org/fhir/StructureDefinition/Patient";

	private Path dir;
	private FhirConformanceModel model;

	@BeforeEach
	public void setUp() throws Exception {
		dir = tempDir();
	}

	@AfterEach
	public void tearDown() throws Exception {
		if (model != null) model.dispose();
		delete(dir);
	}

	private FhirConformanceModel loadDir(String fhirVersion) throws Exception {
		model = new FhirConformanceModel();
		model.setName("M");
		model.setFhirVersion(fhirVersion);
		model.setConformanceDirectory(dir.toString());
		model.load();
		return model;
	}

	/** Two constraint profiles (one snapshot, one differential-only), one specialization, a ValueSet, a Patient. */
	private void writeMixedFixtures() throws Exception {
		StructureDefinition a = r4Profile("ProfileA", BASE);
		addR4Elements(a, true, ELEMENT_IDS);
		writeJson(dir, "StructureDefinition-ProfileA.json", a, R4);

		StructureDefinition b = r4Profile("ProfileB", a.getUrl());
		addR4Elements(b, false, "Patient", "Patient.name");
		writeJson(dir, "StructureDefinition-ProfileB.json", b, R4);

		StructureDefinition spec = r4Profile("Special", null);
		spec.setDerivation(StructureDefinition.TypeDerivationRule.SPECIALIZATION);
		addR4Elements(spec, true, "Patient", "Patient.x", "Patient.y");
		writeJson(dir, "StructureDefinition-Special.json", spec, R4);

		writeJson(dir, "ValueSet-vs.json", r4ValueSet("vs", "1.0"), R4);
		var patient = new org.hl7.fhir.r4.model.Patient();
		patient.setId("p1");
		writeJson(dir, "Patient-p1.json", patient, R4);
	}

	// ---- type aliases ----

	@Test
	public void resourceTypesAndAliases() throws Exception {
		writeMixedFixtures();
		loadDir("R4");

		assertEquals(3, model.getAllOfType("StructureDefinition").size());
		assertEquals(2, model.getAllOfType("Profile").size());
		assertEquals(2, model.getAllOfKind("Profile").size());
		assertEquals(1, model.getAllOfType("ValueSet").size());
		assertEquals(0, model.getAllOfType("CodeSystem").size());
		assertEquals(0, model.getAllOfType("Patient").size(), "Patient files are ignored");
		for (Object o : model.getAllOfType("StructureDefinition")) assertInstanceOf(StructureDefinition.class, o);
		for (Object o : model.getAllOfType("Profile")) {
			StructureDefinition sd = (StructureDefinition) o;
			assertEquals(StructureDefinition.TypeDerivationRule.CONSTRAINT, sd.getDerivation());
			assertEquals("StructureDefinition", model.getTypeNameOf(sd));
			assertTrue(model.isOfType(sd, "Profile"));
			assertTrue(model.isOfKind(sd, "StructureDefinition"));
			assertTrue(model.isOfKind(sd, "DomainResource"));
		}
		StructureDefinition special = (StructureDefinition) model.getElementById("Special");
		assertFalse(model.isOfType(special, "Profile"));
		assertTrue(model.isOfType(special, "StructureDefinition"));
	}

	@Test
	public void elementDefinitionAliasFlattensSnapshotOrDifferential() throws Exception {
		writeMixedFixtures();
		loadDir("R4");

		// 9 snapshot elements of ProfileA + 2 differential elements of ProfileB + 3 of Special
		assertEquals(14, model.getAllOfType("ElementDefinition").size());
		assertEquals(14, model.getAllOfKind("ElementDef").size());
		for (Object o : model.getAllOfType("ElementDef")) {
			assertInstanceOf(ElementDefinition.class, o);
			assertTrue(model.owns(o));
			assertEquals("ElementDefinition", model.getTypeNameOf(o));
			assertTrue(model.isOfType(o, "ElementDef"));
		}
		long mustSupport = model.getAllOfType("ElementDefinition").stream()
			.filter(e -> ((ElementDefinition) e).getMustSupport()).count();
		assertEquals(2, mustSupport, "Patient.name in ProfileA and in ProfileB");
	}

	@Test
	public void unknownTypeIsRejected() throws Exception {
		writeMixedFixtures();
		loadDir("R4");
		assertFalse(model.hasType("NoSuchThing"));
		assertThrows(EolModelElementTypeNotFoundException.class, () -> model.getAllOfType("NoSuchThing"));
	}

	// ---- children / parent ----

	private ElementDefinition element(StructureDefinition sd, String id) {
		return sd.getSnapshot().getElement().stream().filter(e -> id.equals(e.getId())).findFirst().orElseThrow();
	}

	private static List<String> ids(List<IBase> elements) {
		return elements.stream().map(e -> ((ElementDefinition) e).getId()).toList();
	}

	@Test
	public void childrenAndParent() throws Exception {
		writeMixedFixtures();
		loadDir("R4");
		StructureDefinition a = (StructureDefinition) model.getElementById("ProfileA");
		ElementDefinition patient = element(a, "Patient");
		ElementDefinition identifier = element(a, "Patient.identifier");
		ElementDefinition slice = element(a, "Patient.identifier:ihi");
		ElementDefinition name = element(a, "Patient.name");

		// Direct children only; the slice is a child of Patient (a sibling of the element it slices).
		assertEquals(List.of("Patient.identifier", "Patient.identifier:ihi", "Patient.name"), ids(model.childrenOf(patient)));
		assertEquals(List.of("Patient.identifier.system"), ids(model.childrenOf(identifier)));
		assertEquals(List.of("Patient.identifier:ihi.system"), ids(model.childrenOf(slice)));
		assertEquals(List.of("Patient.name.family"), ids(model.childrenOf(name)));

		assertSame(patient, model.parentOf(identifier));
		assertSame(patient, model.parentOf(slice));
		assertSame(slice, model.parentOf(element(a, "Patient.identifier:ihi.system")));
		assertSame(identifier, model.parentOf(element(a, "Patient.identifier.system")));
		assertNull(model.parentOf(patient));
		assertSame(a, model.definitionOf(patient));
	}

	@Test
	public void multipleRootsAreIndependent() throws Exception {
		writeMixedFixtures();
		loadDir("R4");
		StructureDefinition a = (StructureDefinition) model.getElementById("ProfileA");
		ElementDefinition other = element(a, "Other");
		assertNull(model.parentOf(other));
		assertEquals(List.of("Other.thing"), ids(model.childrenOf(other)));
		assertSame(other, model.parentOf(element(a, "Other.thing")));
		assertFalse(ids(model.childrenOf(element(a, "Patient"))).contains("Other.thing"));
	}

	@Test
	public void differentialElementsWithGapsAndNoIds() throws Exception {
		StructureDefinition sd = r4Profile("Gappy", BASE);
		// no ids: derived from path and sliceName; Patient.name is missing so family hangs off Patient
		sd.getDifferential().addElement().setPath("Patient");
		sd.getDifferential().addElement().setPath("Patient.name.family");
		var slice = sd.getDifferential().addElement();
		slice.setPath("Patient.identifier");
		slice.setSliceName("ihi");
		sd.getDifferential().addElement().setPath("Patient.identifier").setSliceName("ihi");
		writeJson(dir, "Gappy.json", sd, R4);
		loadDir("R4");

		StructureDefinition loaded = (StructureDefinition) model.getAllOfType("StructureDefinition").iterator().next();
		var elements = loaded.getDifferential().getElement();
		assertEquals(List.of(elements.get(1), elements.get(2), elements.get(3)), model.childrenOf(elements.get(0)));
		assertSame(elements.get(0), model.parentOf(elements.get(1)));
	}

	// ---- resolve ----

	@Test
	public void resolveByCanonicalAndVersion() throws Exception {
		writeMixedFixtures();
		writeJson(dir, "ValueSet-vs2.json", r4ValueSet("vs", "2.0"), R4);
		loadDir("R4");
		StructureDefinition b = (StructureDefinition) model.getElementById("ProfileB");
		StructureDefinition a = (StructureDefinition) model.getElementById("ProfileA");

		assertSame(a, model.resolve(b.getBaseDefinition()));
		assertSame(a, model.resolve((Object) b.getBaseDefinitionElement()), "HAPI canonical value");
		String vsUrl = "http://example.org/ValueSet/vs";
		assertInstanceOf(ValueSet.class, model.resolve(vsUrl));
		assertEquals("1.0", ((ValueSet) model.resolve(vsUrl + "|1.0")).getVersion());
		assertEquals("2.0", ((ValueSet) model.resolve(vsUrl + "|2.0")).getVersion());
		assertNull(model.resolve(vsUrl + "|3.0"), "a version that is not loaded");
	}

	@Test
	public void unresolvedReturnsNullAndNeverThrows() throws Exception {
		writeMixedFixtures();
		loadDir("R4");
		assertNull(model.resolve("http://example.org/nothing"));
		assertNull(model.resolve(BASE), "the base is not loaded");
		assertNull(model.resolve((String) null));
		assertNull(model.resolve(""));
		assertNull(model.resolve((Object) null));
		assertNull(model.resolve((Object) 42));
	}

	// ---- loading ----

	@Test
	public void mixedJsonAndXmlDirectory() throws Exception {
		StructureDefinition a = r4Profile("JsonProfile", BASE);
		addR4Elements(a, true, "Patient", "Patient.name");
		writeJson(dir, "StructureDefinition-JsonProfile.json", a, R4);
		StructureDefinition b = r4Profile("XmlProfile", BASE);
		addR4Elements(b, true, "Patient", "Patient.gender");
		writeXml(dir, "StructureDefinition-XmlProfile.xml", b, R4);
		writeXml(dir, "ValueSet-xmlvs.xml", r4ValueSet("xmlvs", "1"), R4);
		var patient = new org.hl7.fhir.r4.model.Patient();
		patient.setId("p");
		writeXml(dir, "Patient-p.xml", patient, R4);
		Files.writeString(dir.resolve("notes.xml"), "<project><name>not fhir</name></project>");
		loadDir("R4");

		assertEquals(2, model.getAllOfType("StructureDefinition").size());
		assertNotNull(model.getElementById("XmlProfile"));
		assertNotNull(model.resolve("http://example.org/StructureDefinition/XmlProfile"));
		assertEquals(1, model.getAllOfType("ValueSet").size());
		assertEquals(4, model.getAllOfType("ElementDefinition").size());
	}

	@Test
	public void unparseableXmlThrowsNamingTheFile() throws Exception {
		Files.writeString(dir.resolve("broken.xml"), "<StructureDefinition xmlns=\"http://hl7.org/fhir\"><url value=");
		model = new FhirConformanceModel();
		model.setConformanceDirectory(dir.toString());
		EolModelLoadingException e = assertThrows(EolModelLoadingException.class, model::load);
		assertTrue((e.getMessage() + e.getReason()).contains("broken.xml"));
	}

	@Test
	public void r5Loading() throws Exception {
		var a = r5Profile("R5Profile", "http://hl7.org/fhir/StructureDefinition/Patient");
		addR5Elements(a, ELEMENT_IDS);
		writeJson(dir, "StructureDefinition-R5Profile.json", a, R5);
		var vs = new org.hl7.fhir.r5.model.ValueSet();
		vs.setId("vs5");
		vs.setUrl("http://example.org/ValueSet/vs5");
		writeXml(dir, "ValueSet-vs5.xml", vs, R5);
		loadDir("R5");

		assertEquals(1, model.getAllOfType("StructureDefinition").size());
		assertEquals(1, model.getAllOfType("Profile").size());
		assertEquals(1, model.getAllOfKind("ValueSet").size());
		Object sd = model.getAllOfType("StructureDefinition").iterator().next();
		assertInstanceOf(org.hl7.fhir.r5.model.StructureDefinition.class, sd);
		assertTrue(model.isOfKind(sd, "DomainResource"), "R5 resources are DomainResources too");
		assertEquals(9, model.getAllOfType("ElementDefinition").size());
		var elements = ((org.hl7.fhir.r5.model.StructureDefinition) sd).getSnapshot().getElement();
		assertEquals(3, model.childrenOf(elements.get(0)).size());
		assertSame(elements.get(0), model.parentOf(elements.get(3)));
		assertSame(sd, model.resolve("http://example.org/StructureDefinition/R5Profile"));
		assertNotNull(model.resolve("http://example.org/ValueSet/vs5"));
	}

	@Test
	public void unsupportedFhirVersionThrows() throws Exception {
		model = new FhirConformanceModel();
		model.setFhirVersion("R9");
		model.setConformanceDirectory(dir.toString());
		assertThrows(EolModelLoadingException.class, model::load);
	}

	@Test
	public void packageFileAndDirectoryAreCombined() throws Exception {
		StructureDefinition inPackage = r4Profile("Packaged", BASE);
		addR4Elements(inPackage, true, "Patient", "Patient.name");
		Path tgz = dir.resolve("pkg.tgz");
		writeTgz(tgz, "example.pkg", "1.0.0", Map.of(
			"StructureDefinition-Packaged.json", R4.newJsonParser().encodeResourceToString(inPackage),
			"Patient-example.json", "{\"resourceType\":\"Patient\",\"id\":\"example\"}",
			".index.json", "{\"index-version\":1,\"files\":[]}"));
		Path other = Files.createDirectory(dir.resolve("loose"));
		StructureDefinition loose = r4Profile("Loose", BASE);
		writeJson(other, "StructureDefinition-Loose.json", loose, R4);

		model = new FhirConformanceModel();
		model.setPackageFile(tgz.toString());
		model.setConformanceDirectory(other.toString());
		model.load();

		assertEquals(2, model.getAllOfType("StructureDefinition").size());
		assertEquals(0, model.getAllOfType("ValueSet").size());
		assertTrue(model.allContents().stream().noneMatch(o -> o instanceof org.hl7.fhir.r4.model.Patient), "Patient example skipped");
		assertNotNull(model.resolve("http://example.org/StructureDefinition/Packaged"));
		assertNotNull(model.resolve("http://example.org/StructureDefinition/Loose"));
	}

	@Test
	public void packageIdentityIsAnImplementationGuide() throws Exception {
		Path tgz = dir.resolve("pkg.tgz");
		writeTgz(tgz, "example.pkg", "1.2.3", Map.of(
			"StructureDefinition-Packaged.json", R4.newJsonParser().encodeResourceToString(r4Profile("Packaged", BASE))));
		model = new FhirConformanceModel();
		model.setPackageFile(tgz.toString());
		model.load();

		assertEquals(1, model.getAllOfType("ImplementationGuide").size());
		var ig = (org.hl7.fhir.r4.model.ImplementationGuide) model.getAllOfType("ImplementationGuide").iterator().next();
		assertEquals("example.pkg", ig.getPackageId());
		assertEquals("1.2.3", ig.getVersion());
		assertEquals("4.0.1", ig.getFhirVersion().get(0).getCode());
		assertSame(ig, model.getElementById("example.pkg"));
	}

	@Test
	public void packageIdentityIsAddedToThePackagesOwnImplementationGuide() throws Exception {
		var own = new org.hl7.fhir.r4.model.ImplementationGuide();
		own.setId("own");
		own.setUrl("http://example.org/ImplementationGuide/own");
		own.setPackageId("example.pkg");
		Path tgz = dir.resolve("pkg.tgz");
		writeTgz(tgz, "example.pkg", "1.2.3", Map.of("ImplementationGuide-own.json", R4.newJsonParser().encodeResourceToString(own)));
		model = new FhirConformanceModel();
		model.setPackageFile(tgz.toString());
		model.load();

		assertEquals(1, model.getAllOfType("ImplementationGuide").size());
		var ig = (org.hl7.fhir.r4.model.ImplementationGuide) model.resolve("http://example.org/ImplementationGuide/own");
		assertEquals("1.2.3", ig.getVersion());
		assertEquals("4.0.1", ig.getFhirVersion().get(0).getCode());
	}

	@Test
	public void cachedPackageHasItsIdentity() throws Exception {
		model = new FhirConformanceModel();
		model.setPackageId("hl7.fhir.au.core");
		model.setPackageVersion("2.0.0");
		model.load();
		var guides = model.getAllOfType("ImplementationGuide");
		assertEquals(1, guides.size());
		var ig = (org.hl7.fhir.r4.model.ImplementationGuide) guides.iterator().next();
		assertEquals("hl7.fhir.au.core", ig.getPackageId());
		assertEquals("2.0.0", ig.getVersion());
	}

	@Test
	public void directDependenciesAreLoadedOnRequest() throws Exception {
		String auCorePatient = "http://hl7.org.au/fhir/core/StructureDefinition/au-core-patient";
		String auBasePatient = "http://hl7.org.au/fhir/StructureDefinition/au-patient"; // in au.base, a dependency of au.core only
		Path tgz = dir.resolve("pkg.tgz");
		writeTgz(tgz, "example.pkg", "1.0.0", Map.of("hl7.fhir.au.core", "2.0.0"), Map.of(
			"StructureDefinition-Packaged.json", R4.newJsonParser().encodeResourceToString(r4Profile("Packaged", auCorePatient))));

		model = new FhirConformanceModel();
		model.setPackageFile(tgz.toString());
		model.load();
		assertEquals(1, model.getAllOfType("StructureDefinition").size());
		assertNull(model.resolve(auCorePatient), "cross-references stay unresolved without resolveDependencies");
		model.dispose();

		model = new FhirConformanceModel();
		model.setPackageFile(tgz.toString());
		model.setResolveDependencies(true);
		model.load();
		assertNotNull(model.resolve(auCorePatient));
		assertSame(model.resolve(auCorePatient), model.resolve(((StructureDefinition) model.getElementById("Packaged")).getBaseDefinition()));
		// one level only: the characterisation of the driver fixes this, dependencies of dependencies are not followed
		assertNull(model.resolve(auBasePatient));
	}

	@Test
	public void missingPackageFileThrows() {
		model = new FhirConformanceModel();
		model.setPackageFile(dir.resolve("absent.tgz").toString());
		assertThrows(EolModelLoadingException.class, model::load);
	}

	@Test
	public void multiplePackagesFromTheCache() throws Exception {
		FhirConformanceModel core = new FhirConformanceModel();
		core.setPackageId("hl7.fhir.au.core");
		core.setPackageVersion("2.0.0");
		core.load();
		FhirConformanceModel ereq = new FhirConformanceModel();
		ereq.setPackageId("hl7.fhir.au.ereq");
		ereq.setPackageVersion("1.0.0");
		ereq.load();
		int expected = core.getAllOfType("StructureDefinition").size() + ereq.getAllOfType("StructureDefinition").size();
		assertTrue(ereq.getAllOfType("StructureDefinition").size() > 0);

		model = new FhirConformanceModel();
		model.setPackageIds("hl7.fhir.au.core#2.0.0, hl7.fhir.au.ereq#1.0.0");
		model.load();
		assertEquals(expected, model.getAllOfType("StructureDefinition").size());
		// cross-references between the two packages resolve (ereq profiles are based on core ones)
		long crossing = model.getAllOfType("StructureDefinition").stream().map(o -> (StructureDefinition) o)
			.filter(sd -> sd.getUrl().contains("/ereq/") && model.resolve(sd.getBaseDefinition()) instanceof StructureDefinition base && base.getUrl().contains("/core/"))
			.count();
		assertTrue(crossing > 0, "an eRequesting profile based on an AU Core one");
		core.dispose();
		ereq.dispose();
	}

	@Test
	public void relativePathsAreResolvedAgainstTheBasePath() throws Exception {
		writeMixedFixtures();
		var props = new StringProperties();
		props.setProperty(FhirConformanceModel.PROPERTY_CONFORMANCE_DIRECTORY, ".");
		model = new FhirConformanceModel();
		model.load(props, dir + "/"); // Epsilon prefixes the base path verbatim
		assertEquals(3, model.getAllOfType("StructureDefinition").size());
	}

	// ---- instances and mutation ----

	@Test
	public void createDeleteAndOwns() throws Exception {
		writeMixedFixtures();
		loadDir("R4");
		int before = model.getAllOfType("StructureDefinition").size();

		StructureDefinition sd = (StructureDefinition) model.createInstance("StructureDefinition");
		assertTrue(model.owns(sd));
		assertEquals(before + 1, model.getAllOfType("StructureDefinition").size());
		assertEquals(2, model.getAllOfType("Profile").size(), "no derivation yet");

		StructureDefinition profile = (StructureDefinition) model.createInstance("Profile");
		assertEquals(StructureDefinition.TypeDerivationRule.CONSTRAINT, profile.getDerivation());
		assertEquals(3, model.getAllOfType("Profile").size());

		model.deleteElement(sd);
		model.deleteElement(profile);
		assertFalse(model.owns(sd));
		assertEquals(before, model.getAllOfType("StructureDefinition").size());

		assertThrows(EolNotInstantiableModelElementTypeException.class, () -> model.createInstance("ElementDefinition"));
		assertThrows(EolModelElementTypeNotFoundException.class, () -> model.createInstance("NoSuchThing"));
		assertFalse(model.isInstantiable("ElementDef"));
		assertTrue(model.isInstantiable("Profile"));
		assertTrue(model.createInstance("HumanName") instanceof org.hl7.fhir.r4.model.HumanName);
	}

	@Test
	public void deletingAnElementRemovesItFromItsDefinition() throws Exception {
		writeMixedFixtures();
		loadDir("R4");
		StructureDefinition a = (StructureDefinition) model.getElementById("ProfileA");
		ElementDefinition thing = element(a, "Other.thing");
		model.deleteElement(thing);
		assertEquals(8, a.getSnapshot().getElement().size());
		assertEquals(13, model.getAllOfType("ElementDefinition").size());
		assertTrue(model.childrenOf(element(a, "Other")).isEmpty());
	}

	@Test
	public void elementsAddedThroughHapiShowUpInRelatives() throws Exception {
		writeMixedFixtures();
		loadDir("R4");
		StructureDefinition a = (StructureDefinition) model.getElementById("ProfileA");
		ElementDefinition patient = element(a, "Patient");
		assertEquals(3, model.childrenOf(patient).size());

		// appended through the HAPI list, without telling the model
		ElementDefinition gender = a.getSnapshot().addElement();
		gender.setId("Patient.gender");
		gender.setPath("Patient.gender");
		assertEquals(4, model.childrenOf(patient).size());
		assertSame(patient, model.parentOf(gender));
		assertTrue(model.owns(gender));

		ElementDefinition birthDate = a.getSnapshot().addElement();
		birthDate.setId("Patient.birthDate");
		birthDate.setPath("Patient.birthDate");
		assertEquals(5, model.childrenOf(patient).size());

		// removed through the HAPI list
		a.getSnapshot().getElement().remove(gender);
		assertEquals(4, model.childrenOf(patient).size());
		assertFalse(model.owns(gender));

		// renamed through the HAPI element
		birthDate.setId("Other.birthDate");
		assertEquals(3, model.childrenOf(patient).size());
		assertSame(element(a, "Other"), model.parentOf(birthDate));
	}

	@Test
	public void differentialElementsOfADefinitionWithASnapshotHaveRelatives() throws Exception {
		StructureDefinition sd = r4Profile("Both", BASE);
		addR4Elements(sd, true, "Patient", "Patient.name");
		addR4Elements(sd, false, "Patient", "Patient.name", "Patient.name.family");
		writeJson(dir, "StructureDefinition-Both.json", sd, R4);
		loadDir("R4");
		StructureDefinition both = (StructureDefinition) model.getElementById("Both");
		var differential = both.getDifferential().getElement();

		assertTrue(model.owns(differential.get(1)));
		assertSame(both, model.definitionOf(differential.get(1)));
		assertSame(differential.get(0), model.parentOf(differential.get(1)));
		assertEquals(List.of(differential.get(2)), model.childrenOf(differential.get(1)));
		assertEquals(2, model.getAllOfType("ElementDefinition").size(), "only the snapshot elements are listed");
	}

	@Test
	public void elementByIdAndCanonical() throws Exception {
		writeMixedFixtures();
		loadDir("R4");
		IBaseResource byId = (IBaseResource) model.getElementById("ProfileA");
		assertNotNull(byId);
		assertSame(byId, model.getElementById("http://example.org/StructureDefinition/ProfileA"));
		assertEquals("ProfileA", model.getElementId(byId));
		assertNull(model.getElementById("nope"));
	}

	@Test
	public void mutationIsVisibleAfterSet() throws Exception {
		writeMixedFixtures();
		loadDir("R4");
		StructureDefinition a = (StructureDefinition) model.getElementById("ProfileA");
		String oldUrl = a.getUrl();
		assertSame(a, model.resolve(oldUrl));

		model.getPropertySetter().invoke(a, "url", "http://example.org/StructureDefinition/Renamed", null);
		model.getPropertySetter().invoke(a, "title", "A title", null);

		assertEquals("A title", a.getTitle());
		assertSame(a, model.resolve("http://example.org/StructureDefinition/Renamed"));
		assertNull(model.resolve(oldUrl));
		assertEquals("A title", String.valueOf(((org.hl7.fhir.r4.model.StringType) model.getPropertyGetter().invoke(a, "title", null)).getValue()));

		// and the elements tree follows an id change made through the model
		ElementDefinition name = element(a, "Patient.name");
		model.getPropertySetter().invoke(name, "id", "Patient.fullName", null);
		assertTrue(ids(model.childrenOf(element(a, "Patient"))).contains("Patient.fullName"));
	}

	@Test
	public void unsetPropertiesOfTheDriverAreAbsentNotEmpty() throws Exception {
		var props = new StringProperties();
		props.setProperty(FhirConformanceModel.PROPERTY_CONFORMANCE_DIRECTORY, dir.toString());
		model = new FhirConformanceModel();
		model.load(props, "");
		assertEquals(0, model.getAllOfType("StructureDefinition").size());
		assertNull(model.getPackageId());
	}
}
