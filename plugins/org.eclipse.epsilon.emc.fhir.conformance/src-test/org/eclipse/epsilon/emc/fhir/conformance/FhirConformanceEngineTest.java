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

import static org.eclipse.epsilon.emc.fhir.conformance.ConformanceFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.eclipse.epsilon.eol.EolModule;
import org.hl7.fhir.common.hapi.validation.support.InMemoryTerminologyServerValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.RemoteTerminologyServiceValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.ValidationSupportChain;
import org.hl7.fhir.common.hapi.validation.validator.FhirInstanceValidator;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.instance.model.api.IPrimitiveType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.util.FhirTerser;
import ca.uhn.fhir.validation.ResultSeverityEnum;
import ca.uhn.fhir.validation.SingleValidationMessage;
import ca.uhn.fhir.validation.ValidationResult;

/**
 * Snapshot generation and terminology on the validation-support chain (R4 and R5). The tests
 * that use the base specification read the FHIR core package from the FHIR package cache
 * (~/.fhir/packages), as the model does.
 */
public class FhirConformanceEngineTest {

	private static final String CORE_PATIENT = "http://hl7.org/fhir/StructureDefinition/Patient";
	private static final String SNOMED = "http://snomed.info/sct";
	private static final String SEX_VS = "http://example.org/ValueSet/sex";
	private static final String ANIMALS = "http://example.org/CodeSystem/animals";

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

	private FhirConformanceModel load(String version, boolean useBaseSpec) throws Exception {
		model = new FhirConformanceModel();
		model.setName("M");
		model.setFhirVersion(version);
		model.setConformanceDirectory(dir.toString());
		model.setUseBaseSpec(useBaseSpec);
		model.load();
		return model;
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

	// ---- R4 / R5 fixtures ----

	private static org.hl7.fhir.r4.model.ElementDefinition d4(org.hl7.fhir.r4.model.StructureDefinition sd, String id) {
		var ed = sd.getDifferential().addElement();
		ed.setId(id);
		ed.setPath(id);
		return ed;
	}

	private static org.hl7.fhir.r5.model.ElementDefinition d5(org.hl7.fhir.r5.model.StructureDefinition sd, String id) {
		var ed = sd.getDifferential().addElement();
		ed.setId(id);
		ed.setPath(id);
		return ed;
	}

	private void r4Chain(String baseName) throws IOException {
		var base = r4Profile(baseName, CORE_PATIENT);
		d4(base, "Patient.name").setMin(1);
		writeJson(dir, baseName + ".json", base, R4);
		var derived = r4Profile("PatientDerived", base.getUrl());
		d4(derived, "Patient.name.family").setMin(1);
		d4(derived, "Patient.gender").setMustSupport(true);
		writeJson(dir, "PatientDerived.json", derived, R4);
	}

	private void r5Chain(String baseName) throws IOException {
		var base = r5Profile(baseName, CORE_PATIENT);
		d5(base, "Patient.name").setMin(1);
		writeJson(dir, baseName + ".json", base, R5);
		var derived = r5Profile("PatientDerived", base.getUrl());
		d5(derived, "Patient.name.family").setMin(1);
		d5(derived, "Patient.gender").setMustSupport(true);
		writeJson(dir, "PatientDerived.json", derived, R5);
	}

	private void r4Terminology() throws IOException {
		var vs = r4ValueSet("sex", null);
		vs.getCompose().addInclude().setSystem("http://example.org/CodeSystem/sex")
			.addConcept().setCode("male");
		vs.getCompose().getIncludeFirstRep().addConcept().setCode("female");
		writeJson(dir, "ValueSet-sex.json", vs, R4);

		var cs = new org.hl7.fhir.r4.model.CodeSystem();
		cs.setId("animals");
		cs.setUrl(ANIMALS);
		cs.setName("animals");
		cs.setStatus(org.hl7.fhir.r4.model.Enumerations.PublicationStatus.DRAFT);
		cs.setContent(org.hl7.fhir.r4.model.CodeSystem.CodeSystemContentMode.COMPLETE);
		cs.setHierarchyMeaning(org.hl7.fhir.r4.model.CodeSystem.CodeSystemHierarchyMeaning.ISA);
		var animal = cs.addConcept().setCode("animal");
		var mammal = animal.addConcept().setCode("mammal");
		mammal.addConcept().setCode("dog");
		mammal.addConcept().setCode("cat");
		animal.addConcept().setCode("bird");
		writeJson(dir, "CodeSystem-animals.json", cs, R4);

		var mammals = r4ValueSet("mammals", null);
		mammals.getCompose().addInclude().setSystem(ANIMALS).addFilter().setProperty("concept")
			.setOp(org.hl7.fhir.r4.model.ValueSet.FilterOperator.ISA).setValue("mammal");
		writeJson(dir, "ValueSet-mammals.json", mammals, R4);

		var disease = r4ValueSet("disease", null);
		disease.getCompose().addInclude().setSystem(SNOMED).addFilter().setProperty("concept")
			.setOp(org.hl7.fhir.r4.model.ValueSet.FilterOperator.ISA).setValue("64572001");
		writeJson(dir, "ValueSet-disease.json", disease, R4);
	}

	private void r5Terminology() throws IOException {
		var vs = new org.hl7.fhir.r5.model.ValueSet();
		vs.setId("sex");
		vs.setUrl(SEX_VS);
		vs.setName("sex");
		vs.setStatus(org.hl7.fhir.r5.model.Enumerations.PublicationStatus.DRAFT);
		vs.getCompose().addInclude().setSystem("http://example.org/CodeSystem/sex").addConcept().setCode("male");
		vs.getCompose().getIncludeFirstRep().addConcept().setCode("female");
		writeJson(dir, "ValueSet-sex.json", vs, R5);

		var cs = new org.hl7.fhir.r5.model.CodeSystem();
		cs.setId("animals");
		cs.setUrl(ANIMALS);
		cs.setName("animals");
		cs.setStatus(org.hl7.fhir.r5.model.Enumerations.PublicationStatus.DRAFT);
		cs.setContent(org.hl7.fhir.r5.model.Enumerations.CodeSystemContentMode.COMPLETE);
		cs.setHierarchyMeaning(org.hl7.fhir.r5.model.CodeSystem.CodeSystemHierarchyMeaning.ISA);
		var animal = cs.addConcept().setCode("animal");
		var mammal = animal.addConcept().setCode("mammal");
		mammal.addConcept().setCode("dog");
		mammal.addConcept().setCode("cat");
		animal.addConcept().setCode("bird");
		writeJson(dir, "CodeSystem-animals.json", cs, R5);

		var mammals = new org.hl7.fhir.r5.model.ValueSet();
		mammals.setId("mammals");
		mammals.setUrl("http://example.org/ValueSet/mammals");
		mammals.setName("mammals");
		mammals.setStatus(org.hl7.fhir.r5.model.Enumerations.PublicationStatus.DRAFT);
		mammals.getCompose().addInclude().setSystem(ANIMALS).addFilter().setProperty("concept")
			.setOp(org.hl7.fhir.r5.model.Enumerations.FilterOperator.ISA).setValue("mammal");
		writeJson(dir, "ValueSet-mammals.json", mammals, R5);

		var disease = new org.hl7.fhir.r5.model.ValueSet();
		disease.setId("disease");
		disease.setUrl("http://example.org/ValueSet/disease");
		disease.setName("disease");
		disease.setStatus(org.hl7.fhir.r5.model.Enumerations.PublicationStatus.DRAFT);
		disease.getCompose().addInclude().setSystem(SNOMED).addFilter().setProperty("concept")
			.setOp(org.hl7.fhir.r5.model.Enumerations.FilterOperator.ISA).setValue("64572001");
		writeJson(dir, "ValueSet-disease.json", disease, R5);
	}

	private List<String> codes(List<IBase> concepts) {
		FhirTerser terser = model.getFhirContext().newTerser();
		return concepts.stream().map(c -> string(terser, c, "code")).sorted().collect(Collectors.toList());
	}

	private List<String> elementIds(IBase snapshot) {
		FhirTerser terser = model.getFhirContext().newTerser();
		return terser.getValues(snapshot, "element").stream().map(e -> string(terser, e, "id")).collect(Collectors.toList());
	}

	private IBase element(IBase snapshot, String id) {
		FhirTerser terser = model.getFhirContext().newTerser();
		return terser.getValues(snapshot, "element").stream().filter(e -> id.equals(string(terser, e, "id"))).findFirst()
			.orElseThrow(() -> new AssertionError("no element " + id));
	}

	// ---- snapshots ----

	@Test
	public void differentialOnlyProfileOnLoadedBaseGetsMergedSnapshotR4() throws Exception {
		r4Chain("PatientBase");
		load("R4", true);
		IBaseResource base = byName("PatientBase");
		IBaseResource derived = byName("PatientDerived");
		IBase snapshot = model.snapshot(derived);

		FhirTerser terser = model.getFhirContext().newTerser();
		assertEquals("1", string(terser, element(snapshot, "Patient.name"), "min"), "inherited from the loaded base");
		assertEquals("1", string(terser, element(snapshot, "Patient.name.family"), "min"), "own constraint");
		assertEquals("true", string(terser, element(snapshot, "Patient.gender"), "mustSupport"));
		assertTrue(elementIds(snapshot).contains("Patient.name.given"), "children of HumanName from the base specification");
		assertTrue(elementIds(snapshot).contains("Patient.birthDate"), "unconstrained elements of the core resource");
		// the derived definition now carries it; so does its loaded base, which had to be generated first
		assertTrue(ConformanceEngine.hasSnapshot(derived));
		assertTrue(ConformanceEngine.hasSnapshot(base));
		assertEquals("Patient.name.family", string(terser, element(snapshot, "Patient.name.family"), "path"));
		assertTrue(((Number) eol("return ElementDefinition.all.select(e | e.getId() = 'Patient.name.family').size();")).intValue() >= 1);
	}

	@Test
	public void differentialOnlyProfileOnLoadedBaseGetsMergedSnapshotR5() throws Exception {
		r5Chain("PatientBase");
		load("R5", true);
		IBase snapshot = model.snapshot(byName("PatientDerived"));
		FhirTerser terser = model.getFhirContext().newTerser();
		assertEquals("1", string(terser, element(snapshot, "Patient.name"), "min"));
		assertEquals("1", string(terser, element(snapshot, "Patient.name.family"), "min"));
		assertEquals("true", string(terser, element(snapshot, "Patient.gender"), "mustSupport"));
		assertTrue(elementIds(snapshot).contains("Patient.name.given"));
	}

	@Test
	public void snapshotIsCachedOntoTheDefinition() throws Exception {
		r4Chain("PatientBase");
		load("R4", true);
		IBaseResource derived = byName("PatientDerived");
		IBase first = model.snapshot(derived);
		int builds = model.chainBuilds();
		assertSame(first, model.snapshot(derived), "no regeneration");
		assertEquals(builds, model.chainBuilds());
	}

	@Test
	public void missingBaseNamesTheCanonicalAndLeavesNoPartialSnapshot() throws Exception {
		var orphan = r4Profile("Orphan", "http://example.org/StructureDefinition/NoSuchBase");
		d4(orphan, "Patient.name").setMin(1);
		writeJson(dir, "Orphan.json", orphan, R4);
		load("R4", true);
		IBaseResource sd = byName("Orphan");
		ConformanceEngineException e = assertThrows(ConformanceEngineException.class, () -> model.snapshot(sd));
		assertTrue(e.getMessage().contains("http://example.org/StructureDefinition/NoSuchBase"), e.getMessage());
		assertFalse(ConformanceEngine.hasSnapshot(sd));
		assertTrue(((org.hl7.fhir.r4.model.StructureDefinition) sd).getSnapshot().isEmpty());
	}

	@Test
	public void missingBaseFurtherUpTheChainNamesIt() throws Exception {
		var middle = r4Profile("Middle", "http://example.org/StructureDefinition/Gone");
		d4(middle, "Patient.name").setMin(1);
		writeJson(dir, "Middle.json", middle, R4);
		var leaf = r4Profile("Leaf", middle.getUrl());
		d4(leaf, "Patient.gender").setMin(1);
		writeJson(dir, "Leaf.json", leaf, R4);
		load("R4", true);
		IBaseResource sd = byName("Leaf");
		ConformanceEngineException e = assertThrows(ConformanceEngineException.class, () -> model.snapshot(sd));
		assertTrue(e.getMessage().contains("http://example.org/StructureDefinition/Gone"), e.getMessage());
		assertFalse(ConformanceEngine.hasSnapshot(sd));
	}

	@Test
	public void existingSnapshotIsNeverRegenerated() throws Exception {
		// its base does not exist: any attempt to regenerate would fail
		var sd = r4Profile("Done", "http://example.org/StructureDefinition/NoSuchBase");
		addR4Elements(sd, true, "Patient", "Patient.name");
		sd.getSnapshot().getElement().get(1).setMin(1);
		writeJson(dir, "Done.json", sd, R4);
		load("R4", true);
		IBaseResource loaded = byName("Done");
		var before = ((org.hl7.fhir.r4.model.StructureDefinition) loaded).getSnapshot();
		var elements = List.copyOf(before.getElement());
		IBase snapshot = model.snapshot(loaded);
		assertSame(before, snapshot);
		assertEquals(elements, snapshot == null ? null : ((org.hl7.fhir.r4.model.StructureDefinition.StructureDefinitionSnapshotComponent) snapshot).getElement());
		assertFalse(model.isEngineBuilt(), "nothing to generate, so no chain");
	}

	@Test
	public void useBaseSpecFalseDoesNotReadTheBaseSpecification() throws Exception {
		// a self-contained base with a snapshot; the derived profile constrains one of its elements
		var base = r4Profile("Small", "http://hl7.org/fhir/StructureDefinition/DomainResource");
		var root = base.getSnapshot().addElement();
		root.setId("Patient");
		root.setPath("Patient").setMin(0).setMax("*");
		root.getBase().setPath("Patient").setMin(0).setMax("*");
		var active = base.getSnapshot().addElement();
		active.setId("Patient.active");
		active.setPath("Patient.active").setMin(0).setMax("1");
		active.getBase().setPath("Patient.active").setMin(0).setMax("1");
		active.addType().setCode("boolean");
		writeJson(dir, "Small.json", base, R4);
		var derived = r4Profile("SmallDerived", base.getUrl());
		d4(derived, "Patient.active").setMin(1);
		writeJson(dir, "SmallDerived.json", derived, R4);
		var onCore = r4Profile("OnCore", CORE_PATIENT);
		d4(onCore, "Patient.name").setMin(1);
		writeJson(dir, "OnCore.json", onCore, R4);
		load("R4", false);

		IBase snapshot = model.snapshot(byName("SmallDerived"));
		FhirTerser terser = model.getFhirContext().newTerser();
		assertEquals("1", string(terser, element(snapshot, "Patient.active"), "min"));
		assertEquals(0, model.baseSpecLoads(), "the base specification was not read");

		IBaseResource sd = byName("OnCore");
		ConformanceEngineException e = assertThrows(ConformanceEngineException.class, () -> model.snapshot(sd));
		assertTrue(e.getMessage().contains(CORE_PATIENT), e.getMessage());
		assertTrue(e.getMessage().contains("useBaseSpec=false"), e.getMessage());
		assertEquals(0, model.baseSpecLoads());
	}

	@Test
	public void missingCorePackageFailsNamingPackageAndVersion() throws Exception {
		r4Chain("PatientBase");
		load("R4", true);
		model.setBaseSpecCacheFolder(dir.resolve("empty-cache").toString());
		model.load(); // a new engine with the (empty) cache
		ConformanceEngineException e = assertThrows(ConformanceEngineException.class, () -> model.snapshot(byName("PatientDerived")));
		assertTrue(e.getMessage().contains("hl7.fhir.r4.core#4.0.1"), e.getMessage());

		model.setFhirVersion("R5");
		model.load();
		e = assertThrows(ConformanceEngineException.class, () -> model.getValidationSupport());
		assertTrue(e.getMessage().contains("hl7.fhir.r5.core#5.0.0"), e.getMessage());
	}

	@Test
	public void chainIsBuiltLazilyAndTheBaseSpecificationReadOnce() throws Exception {
		r4Chain("PatientBase");
		load("R4", true);
		eol("return StructureDefinition.all.size();");
		eol("return ElementDefinition.all.size();");
		eol("return Profile.all.first().url;");
		assertFalse(model.isEngineBuilt(), "loading and allInstances alone do not build the chain");
		assertEquals(0, model.baseSpecLoads());
		assertEquals(0, model.chainBuilds());

		model.snapshot(byName("PatientDerived"));
		assertTrue(model.isEngineBuilt());
		assertEquals(1, model.baseSpecLoads());

		model.invalidate(); // resources changed: the model layer is rebuilt, the base specification is kept
		model.getValidationSupport();
		assertEquals(2, model.chainBuilds());
		assertEquals(1, model.baseSpecLoads());
	}

	@Test
	public void generateSnapshotsGeneratesAtTheEndOfLoad() throws Exception {
		r4Chain("PatientBase");
		load("R4", true);
		assertFalse(ConformanceEngine.hasSnapshot(byName("PatientDerived")), "default: not at load");

		model.dispose();
		model = new FhirConformanceModel();
		model.setName("M");
		model.setConformanceDirectory(dir.toString());
		model.setGenerateSnapshots(true);
		model.load();
		assertTrue(ConformanceEngine.hasSnapshot(byName("PatientDerived")));
		assertTrue(ConformanceEngine.hasSnapshot(byName("PatientBase")));
	}

	@Test
	public void generateSnapshotsFailsTheLoadOnAMissingBase() throws Exception {
		var orphan = r4Profile("Orphan", "http://example.org/StructureDefinition/NoSuchBase");
		d4(orphan, "Patient.name").setMin(1);
		writeJson(dir, "Orphan.json", orphan, R4);
		model = new FhirConformanceModel();
		model.setName("M");
		model.setConformanceDirectory(dir.toString());
		model.setGenerateSnapshots(true);
		Exception e = assertThrows(org.eclipse.epsilon.eol.exceptions.models.EolModelLoadingException.class, () -> model.load());
		assertTrue(String.valueOf(e.getCause()).contains("http://example.org/StructureDefinition/NoSuchBase"), String.valueOf(e.getCause()));
	}

	@Test
	public void configurationPropertiesAreReadFromTheLoadProperties() throws Exception {
		r4Chain("PatientBase");
		var properties = new org.eclipse.epsilon.common.util.StringProperties();
		properties.put("conformanceDirectory", dir.toString());
		properties.put("useBaseSpec", "false");
		properties.put("generateSnapshots", "true");
		properties.put("terminologyServer", "http://localhost:1/fhir");
		// useBaseSpec=false and snapshots wanted at load: the Patient base is then missing
		assertThrows(org.eclipse.epsilon.eol.exceptions.models.EolModelLoadingException.class,
			() -> FhirConformanceModelLoadTask.createModel("M", properties));
		var defaults = new org.eclipse.epsilon.common.util.StringProperties();
		defaults.put("conformanceDirectory", dir.toString());
		model = (FhirConformanceModel) FhirConformanceModelLoadTask.createModel("D", defaults);
		assertTrue(model.isUseBaseSpec());
		assertFalse(model.isGenerateSnapshots());
		assertNull(model.getTerminologyServer());
	}

	// ---- terminology ----

	@Test
	public void enumeratedValueSetR4() throws Exception {
		r4Terminology();
		load("R4", false);
		IBaseResource vs = byName("sex");
		assertEquals(List.of("female", "male"), codes(model.expand(vs)));
		assertTrue(model.contains(vs, "http://example.org/CodeSystem/sex", "male"));
		assertFalse(model.contains(vs, "http://example.org/CodeSystem/sex", "other"));
	}

	@Test
	public void enumeratedValueSetR5() throws Exception {
		r5Terminology();
		load("R5", false);
		IBaseResource vs = byName("sex");
		assertEquals(List.of("female", "male"), codes(model.expand(vs)));
		assertTrue(model.contains(vs, "http://example.org/CodeSystem/sex", "female"));
		assertFalse(model.contains(vs, "http://example.org/CodeSystem/sex", "other"));
	}

	@Test
	public void hierarchyFilterOverLoadedCodeSystemR4() throws Exception {
		r4Terminology();
		load("R4", false);
		IBaseResource vs = byName("mammals");
		assertEquals(List.of("cat", "dog", "mammal"), codes(model.expand(vs)));
		assertTrue(model.contains(vs, ANIMALS, "dog"));
		assertFalse(model.contains(vs, ANIMALS, "bird"));
		assertFalse(model.contains(vs, ANIMALS, "animal"));
	}

	@Test
	public void hierarchyFilterOverLoadedCodeSystemR5() throws Exception {
		r5Terminology();
		load("R5", false);
		IBaseResource vs = byName("mammals");
		assertEquals(List.of("cat", "dog", "mammal"), codes(model.expand(vs)));
		assertTrue(model.contains(vs, ANIMALS, "cat"));
		assertFalse(model.contains(vs, ANIMALS, "bird"));
	}

	@Test
	public void snomedIsAOfflineIsNotExpandableR4() throws Exception {
		r4Terminology();
		load("R4", false);
		IBaseResource vs = byName("disease");
		NotExpandableException e = assertThrows(NotExpandableException.class, () -> model.expand(vs));
		assertTrue(e.getMessage().contains(SNOMED), e.getMessage());
		assertEquals(SNOMED, e.getMissing());
		e = assertThrows(NotExpandableException.class, () -> model.contains(vs, SNOMED, "73211009"));
		assertTrue(e.getMessage().contains(SNOMED), e.getMessage());
	}

	@Test
	public void snomedIsAOfflineIsNotExpandableR5() throws Exception {
		r5Terminology();
		load("R5", false);
		IBaseResource vs = byName("disease");
		NotExpandableException e = assertThrows(NotExpandableException.class, () -> model.expand(vs));
		assertTrue(e.getMessage().contains(SNOMED), e.getMessage());
	}

	@Test
	public void importedValueSetThatIsNotLoadedIsNamed() throws Exception {
		var vs = r4ValueSet("importing", null);
		vs.getCompose().addInclude().addValueSet("http://example.org/ValueSet/not-loaded");
		writeJson(dir, "ValueSet-importing.json", vs, R4);
		load("R4", false);
		NotExpandableException e = assertThrows(NotExpandableException.class, () -> model.expand(byName("importing")));
		assertTrue(e.getMessage().contains("http://example.org/ValueSet/not-loaded"), e.getMessage());
	}

	@Test
	public void operationsFromEol() throws Exception {
		r4Chain("PatientBase");
		r4Terminology();
		load("R4", true);
		assertEquals(Boolean.TRUE, eol("return StructureDefinition.all.selectOne(s | s.getName() = 'PatientDerived').snapshot().element.exists(e | e.getId() = 'Patient.name.family');"));
		assertEquals(2, ((Number) eol("return ValueSet.all.selectOne(v | v.getName() = 'sex').expand().size();")).intValue());
		assertEquals(Boolean.TRUE, eol("return ValueSet.all.selectOne(v | v.getName() = 'mammals').contains('" + ANIMALS + "', 'dog');"));
		assertEquals(Boolean.FALSE, eol("return ValueSet.all.selectOne(v | v.getName() = 'mammals').contains('" + ANIMALS + "', 'bird');"));
	}

	private Object eol(String program) throws Exception {
		EolModule module = new EolModule();
		module.parse(program);
		assertTrue(module.getParseProblems().isEmpty(), module.getParseProblems().toString());
		module.getContext().getModelRepository().addModel(model);
		module.getContext().getOperationContributorRegistry().add(new ConformanceOperationContributor());
		module.getContext().getOperationContributorRegistry().add(new ConformanceEngineContributor());
		try {
			return module.execute();
		} finally {
			module.getContext().getModelRepository().removeModel(model);
		}
	}

	// ---- network ----

	/** A proxy selector that counts the connections Java's URL and HTTP clients ask it about. */
	private static final class CountingProxySelector extends ProxySelector {
		final AtomicInteger requests = new AtomicInteger();
		@Override public List<java.net.Proxy> select(URI uri) {
			requests.incrementAndGet();
			return List.of(java.net.Proxy.NO_PROXY);
		}
		@Override public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {}
	}

	@Test
	public void defaultChainHasNoNetworkLayerAndMakesNoRequests() throws Exception {
		r4Terminology();
		r4Chain("PatientBase");
		ProxySelector previous = ProxySelector.getDefault();
		CountingProxySelector guard = new CountingProxySelector();
		ProxySelector.setDefault(guard);
		try {
			load("R4", true);
			model.snapshot(byName("PatientDerived"));
			model.expand(byName("sex"));
			model.expand(byName("mammals"));
			assertThrows(NotExpandableException.class, () -> model.expand(byName("disease")));
			ValidationSupportChain chain = model.getValidationSupport();
			assertTrue(chain.getValidationSupports().stream().noneMatch(s -> s instanceof RemoteTerminologyServiceValidationSupport),
				"no remote layer in the default chain");
			assertEquals(0, guard.requests.get(), "no connection attempted (as far as java.net's proxy selection sees)");
		} finally {
			ProxySelector.setDefault(previous);
		}
	}

	@Test
	public void terminologyServerAddsARemoteLayerAheadOfTheInMemoryOne() throws Exception {
		r4Terminology();
		load("R4", false);
		model.dispose();
		model = new FhirConformanceModel();
		model.setName("M");
		model.setConformanceDirectory(dir.toString());
		model.setUseBaseSpec(false);
		model.setTerminologyServer("http://localhost:1/fhir");
		model.load();
		List<?> layers = model.getValidationSupport().getValidationSupports();
		int remote = -1, inMemory = -1;
		for (int i = 0; i < layers.size(); i++) {
			if (layers.get(i) instanceof RemoteTerminologyServiceValidationSupport) remote = i;
			if (layers.get(i) instanceof InMemoryTerminologyServerValidationSupport) inMemory = i;
		}
		assertTrue(remote >= 0, "remote layer present");
		assertTrue(remote < inMemory, "ahead of the in-memory layer");
	}

	@Test
	public void terminologyServerIsAskedForWhatTheLoadedResourcesCannotAnswer() throws Exception {
		r4Terminology();
		AtomicInteger hits = new AtomicInteger();
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			hits.incrementAndGet();
			byte[] body = ("{\"resourceType\":\"OperationOutcome\",\"issue\":[{\"severity\":\"error\",\"code\":\"not-found\","
				+ "\"diagnostics\":\"test server\"}]}").getBytes();
			exchange.getResponseHeaders().add("Content-Type", "application/fhir+json");
			exchange.sendResponseHeaders(404, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
		try {
			model = new FhirConformanceModel();
			model.setName("M");
			model.setConformanceDirectory(dir.toString());
			model.setUseBaseSpec(false);
			model.setTerminologyServer("http://127.0.0.1:" + server.getAddress().getPort() + "/fhir");
			model.load();
			IBaseResource vs = byName("disease");
			assertThrows(ConformanceEngineException.class, () -> model.expand(vs));
			assertTrue(hits.get() > 0, "the SNOMED value set was delegated to the configured server");
		} finally {
			server.stop(0);
		}
	}

	@Test
	public void snomedIsAWithTheBaseSpecLoadedIsStillNotExpandableR4() throws Exception {
		// the core package carries CodeSystem-snomedct with content=not-present: "available" in the chain, but empty
		r4Terminology();
		load("R4", true);
		IBaseResource vs = byName("disease");
		NotExpandableException e = assertThrows(NotExpandableException.class, () -> model.expand(vs));
		assertTrue(e.getMessage().contains(SNOMED), e.getMessage());
		e = assertThrows(NotExpandableException.class, () -> model.contains(vs, SNOMED, "73211009"));
		assertTrue(e.getMessage().contains(SNOMED), e.getMessage());
	}

	@Test
	public void snomedIsAWithTheBaseSpecLoadedIsStillNotExpandableR5() throws Exception {
		r5Terminology();
		load("R5", true);
		IBaseResource vs = byName("disease");
		NotExpandableException e = assertThrows(NotExpandableException.class, () -> model.expand(vs));
		assertTrue(e.getMessage().contains(SNOMED), e.getMessage());
		e = assertThrows(NotExpandableException.class, () -> model.contains(vs, SNOMED, "73211009"));
		assertTrue(e.getMessage().contains(SNOMED), e.getMessage());
	}

	// ---- filters must never widen an expansion ----

	private static org.hl7.fhir.r4.model.ValueSet.ConceptSetFilterComponent f4(org.hl7.fhir.r4.model.ValueSet.ConceptSetComponent c,
			org.hl7.fhir.r4.model.ValueSet.FilterOperator op, String value) {
		return c.addFilter().setProperty("concept").setOp(op).setValue(value);
	}

	/** R4 value sets over the animals code system (animal > mammal > dog, cat; animal > bird), by name. */
	private void r4FilterValueSets() throws IOException {
		r4Terminology();
		var isA = org.hl7.fhir.r4.model.ValueSet.FilterOperator.ISA;
		var desc = org.hl7.fhir.r4.model.ValueSet.FilterOperator.DESCENDENTOF;

		var leaf = r4ValueSet("leafDescendants", null);
		f4(leaf.getCompose().addInclude().setSystem(ANIMALS), desc, "dog");
		writeJson(dir, "ValueSet-leafDescendants.json", leaf, R4);

		var intersect = r4ValueSet("emptyIntersection", null);
		var inc = intersect.getCompose().addInclude().setSystem(ANIMALS);
		f4(inc, isA, "mammal");
		f4(inc, desc, "dog");
		writeJson(dir, "ValueSet-emptyIntersection.json", intersect, R4);

		var both = r4ValueSet("twoFilters", null);
		var inc2 = both.getCompose().addInclude().setSystem(ANIMALS);
		f4(inc2, isA, "mammal");
		f4(inc2, isA, "dog");
		writeJson(dir, "ValueSet-twoFilters.json", both, R4);

		var excludeFilter = r4ValueSet("excludeMammals", null);
		excludeFilter.getCompose().addInclude().setSystem(ANIMALS);
		f4(excludeFilter.getCompose().addExclude().setSystem(ANIMALS), isA, "mammal");
		writeJson(dir, "ValueSet-excludeMammals.json", excludeFilter, R4);

		var excludeNothing = r4ValueSet("excludeLeafDescendants", null);
		excludeNothing.getCompose().addInclude().setSystem(ANIMALS);
		f4(excludeNothing.getCompose().addExclude().setSystem(ANIMALS), desc, "dog");
		writeJson(dir, "ValueSet-excludeLeafDescendants.json", excludeNothing, R4);
	}

	@Test
	public void filtersThatSelectNothingStayEmptyR4() throws Exception {
		r4FilterValueSets();
		load("R4", false);
		assertEquals(List.of(), codes(model.expand(byName("leafDescendants"))), "descendent-of a leaf");
		assertFalse(model.contains(byName("leafDescendants"), ANIMALS, "dog"));
		assertEquals(List.of(), codes(model.expand(byName("emptyIntersection"))), "filters intersecting to nothing");
		assertFalse(model.contains(byName("emptyIntersection"), ANIMALS, "bird"));
	}

	@Test
	public void severalFiltersIntersectR4() throws Exception {
		r4FilterValueSets();
		load("R4", false);
		assertEquals(List.of("dog"), codes(model.expand(byName("twoFilters"))));
	}

	@Test
	public void excludeWithAFilterExcludesOnlyWhatItSelectsR4() throws Exception {
		r4FilterValueSets();
		load("R4", false);
		assertEquals(List.of("animal", "bird"), codes(model.expand(byName("excludeMammals"))));
		assertFalse(model.contains(byName("excludeMammals"), ANIMALS, "cat"));
		assertTrue(model.contains(byName("excludeMammals"), ANIMALS, "bird"));
	}

	@Test
	public void excludeWithAnEmptySelectionExcludesNothingR4() throws Exception {
		r4FilterValueSets();
		load("R4", false);
		assertEquals(List.of("animal", "bird", "cat", "dog", "mammal"), codes(model.expand(byName("excludeLeafDescendants"))));
	}

	@Test
	public void filtersThatSelectNothingStayEmptyR5() throws Exception {
		r5Terminology();
		var desc = org.hl7.fhir.r5.model.Enumerations.FilterOperator.DESCENDENTOF;
		var leaf = new org.hl7.fhir.r5.model.ValueSet();
		leaf.setId("leaf");
		leaf.setUrl("http://example.org/ValueSet/leaf");
		leaf.setName("leafDescendants");
		leaf.setStatus(org.hl7.fhir.r5.model.Enumerations.PublicationStatus.DRAFT);
		leaf.getCompose().addInclude().setSystem(ANIMALS).addFilter().setProperty("concept").setOp(desc).setValue("dog");
		writeJson(dir, "ValueSet-leaf.json", leaf, R5);
		var ex = new org.hl7.fhir.r5.model.ValueSet();
		ex.setId("ex");
		ex.setUrl("http://example.org/ValueSet/ex");
		ex.setName("excludeLeafDescendants");
		ex.setStatus(org.hl7.fhir.r5.model.Enumerations.PublicationStatus.DRAFT);
		ex.getCompose().addInclude().setSystem(ANIMALS);
		ex.getCompose().addExclude().setSystem(ANIMALS).addFilter().setProperty("concept").setOp(desc).setValue("dog");
		writeJson(dir, "ValueSet-ex.json", ex, R5);
		load("R5", false);
		assertEquals(List.of(), codes(model.expand(byName("leafDescendants"))));
		assertEquals(List.of("animal", "bird", "cat", "dog", "mammal"), codes(model.expand(byName("excludeLeafDescendants"))));
	}

	@Test
	public void terminologyServerSuppliesWhatTheLoadedResourcesLackR4() throws Exception {
		// SNOMED is not loaded; the configured server answers the CodeSystem lookup, and the result is built from its answer
		r4Terminology();
		List<String> requests = new java.util.concurrent.CopyOnWriteArrayList<>();
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			String path = exchange.getRequestURI().getPath();
			requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
			String body;
			int status = 200;
			if (path.endsWith("/metadata")) {
				body = "{\"resourceType\":\"CapabilityStatement\",\"status\":\"active\",\"date\":\"2026-01-01\",\"kind\":\"instance\","
					+ "\"fhirVersion\":\"4.0.1\",\"format\":[\"json\"]}";
			} else if (path.endsWith("/CodeSystem")) {
				body = "{\"resourceType\":\"Bundle\",\"type\":\"searchset\",\"entry\":[{\"resource\":{\"resourceType\":\"CodeSystem\","
					+ "\"url\":\"" + SNOMED + "\",\"status\":\"active\",\"content\":\"complete\",\"hierarchyMeaning\":\"is-a\","
					+ "\"concept\":[{\"code\":\"64572001\",\"display\":\"Disease\",\"concept\":[{\"code\":\"73211009\",\"display\":\"Diabetes\"}]},"
					+ "{\"code\":\"123037004\",\"display\":\"Body structure\"}]}}]}";
			} else if (path.endsWith("/ValueSet")) { // the server does not know the (local) value set
				body = "{\"resourceType\":\"Bundle\",\"type\":\"searchset\",\"total\":0}";
			} else {
				status = 404;
				body = "{\"resourceType\":\"OperationOutcome\",\"issue\":[{\"severity\":\"error\",\"code\":\"not-found\"}]}";
			}
			byte[] bytes = body.getBytes();
			exchange.getResponseHeaders().add("Content-Type", "application/fhir+json");
			exchange.sendResponseHeaders(status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
		try {
			// configured the way <epsilon.loadModel type="FHIRConformance"> does: through the task factory and its properties
			var properties = new org.eclipse.epsilon.common.util.StringProperties();
			properties.put("conformanceDirectory", dir.toString());
			properties.put("useBaseSpec", "false");
			properties.put("terminologyServer", "http://127.0.0.1:" + server.getAddress().getPort() + "/fhir");
			model = (FhirConformanceModel) FhirConformanceModelLoadTask.createModel("M", properties);
			IBaseResource vs = byName("disease");
			assertEquals(List.of("64572001", "73211009"), codes(model.expand(vs)), "built from the server's CodeSystem; requests " + requests);
			assertTrue(model.contains(vs, SNOMED, "73211009"), requests.toString());
			assertFalse(model.contains(vs, SNOMED, "123037004"), requests.toString());
			assertTrue(requests.stream().anyMatch(r -> r.contains("/CodeSystem")), requests.toString());
		} finally {
			server.stop(0);
		}
	}

	// ---- icu4j ----

	@Test
	public void validatorMessageFormattingNeedsIcu4j() throws Exception {
		// The first validator error used to crash with NoClassDefFoundError com.ibm.icu.text.PluralRules.
		// This runs on the plain test classpath: it shows icu4j is among the vendored jars, not that the
		// OSGi bundle exports/loads it correctly (the lib/icu4j.jar Bundle-ClassPath entry is reviewed by reading).
		r4Chain("PatientBase");
		load("R4", true);
		FhirContext context = model.getFhirContext();
		var validator = context.newValidator();
		validator.registerValidatorModule(new FhirInstanceValidator(model.getValidationSupport()));
		var patient = new org.hl7.fhir.r4.model.Patient();
		patient.setGender(null);
		patient.getMeta().addProfile("http://example.org/StructureDefinition/PatientDerived");
		patient.addName().addGiven("A"); // PatientDerived requires name.family
		ValidationResult result = validator.validateWithResult(patient);
		List<SingleValidationMessage> errors = result.getMessages().stream()
			.filter(m -> m.getSeverity() == ResultSeverityEnum.ERROR).collect(Collectors.toList());
		assertFalse(errors.isEmpty(), "a validation error was produced and formatted: " + result.getMessages());
		assertNotNull(Class.forName("com.ibm.icu.text.PluralRules"));
	}
}
