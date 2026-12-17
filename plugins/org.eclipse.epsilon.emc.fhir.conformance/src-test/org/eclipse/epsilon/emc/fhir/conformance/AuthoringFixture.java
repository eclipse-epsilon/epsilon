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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.epsilon.eol.EolModule;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.instance.model.api.IPrimitiveType;

import ca.uhn.fhir.context.FhirContext;

import static org.eclipse.epsilon.emc.fhir.conformance.ConformanceFixtures.*;

/**
 * An authoring session for one FHIR version: a model holding a loaded base profile
 * ({@value #BASE_URL}, a complex type, so that it can be told from a default) and the
 * {@link ConformanceAuthoring} contributor bound to it. Written so that the later stage that
 * snapshots and validates ("author, snapshot, validate an instance", task 5.2) can reuse
 * {@link #authorPatientProfile()} as its authoring half.
 */
final class AuthoringFixture implements AutoCloseable {

	static final String BASE_URL = "http://example.org/StructureDefinition/LoadedBase";
	static final String PATIENT_URL = "http://hl7.org/fhir/StructureDefinition/Patient";
	static final String PROFILE_URL = "http://example.org/StructureDefinition/AuthoredPatient";

	final String version;
	final FhirConformanceModel model;
	final FhirContext context;
	final SdAccess access;
	final ConformanceAuthoring authoring;
	private final Path dir;

	AuthoringFixture(String version) throws Exception {
		this.version = version;
		dir = tempDir();
		if (version.equals("R4")) {
			var base = r4Profile("LoadedBase", PATIENT_URL);
			base.setType("HumanName");
			base.setKind(org.hl7.fhir.r4.model.StructureDefinition.StructureDefinitionKind.COMPLEXTYPE);
			writeJson(dir, "StructureDefinition-LoadedBase.json", base, R4);
		} else {
			var base = r5Profile("LoadedBase", PATIENT_URL);
			base.setType("HumanName");
			base.setKind(org.hl7.fhir.r5.model.StructureDefinition.StructureDefinitionKind.COMPLEXTYPE);
			writeJson(dir, "StructureDefinition-LoadedBase.json", base, R5);
		}
		model = new FhirConformanceModel();
		model.setName("M");
		model.setFhirVersion(version);
		model.setConformanceDirectory(dir.toString());
		model.load();
		context = model.getFhirContext();
		access = SdAccess.forContext(context);
		authoring = new ConformanceAuthoring(model);
	}

	@Override
	public void close() throws Exception {
		model.dispose();
		delete(dir);
	}

	// ---- operations through the contributor, target set explicitly ----

	IBaseResource createProfile(String url, String baseUrl) {
		authoring.setTarget("ignored");
		return authoring.createProfile(url, baseUrl);
	}

	IBase addElement(IBase target, String path) {
		authoring.setTarget(target);
		return authoring.addElement(path);
	}

	IBase addElement(IBaseResource sd, String path) {
		authoring.setTarget(sd);
		return authoring.addElement(path);
	}

	IBase addSlice(IBase element, String name) {
		authoring.setTarget(element);
		return authoring.addSlice(name);
	}

	IBase sliceBy(IBase element, String type, String path, String rules) {
		authoring.setTarget(element);
		return authoring.sliceBy(type, path, rules);
	}

	IBase constrain(IBase element, int min, String max) {
		authoring.setTarget(element);
		return authoring.constrain(min, max);
	}

	IBase bindTo(IBase element, String valueSet, String strength) {
		authoring.setTarget(element);
		return authoring.bindTo(valueSet, strength);
	}

	IBaseResource createValueSet(String url) {
		authoring.setTarget("ignored");
		return authoring.createValueSet(url);
	}

	IBaseResource include(IBaseResource vs, String system, List<String> codes) {
		authoring.setTarget(vs);
		return authoring.include(system, codes);
	}

	// ---- reading ----

	/** The ids of the differential, in order. */
	List<String> differentialIds(IBaseResource sd) {
		List<String> ids = new ArrayList<>();
		for (IBase e : access.elements(sd, true)) ids.add(access.id(e));
		return ids;
	}

	IBase element(IBaseResource sd, String id) {
		for (IBase e : access.elements(sd, true)) if (id.equals(access.id(e))) return e;
		throw new AssertionError("no element " + id + " in " + differentialIds(sd));
	}

	/** A primitive of a resource by FHIRPath-like terser path, as text. */
	String primitive(IBaseResource resource, String path) {
		IPrimitiveType<?> value = context.newTerser().getSingleValueOrNull(resource, path, IPrimitiveType.class);
		return value == null ? null : value.getValueAsString();
	}

	Object eol(String program) throws Exception {
		EolModule module = new EolModule();
		module.parse(program);
		if (!module.getParseProblems().isEmpty()) throw new AssertionError(module.getParseProblems().toString());
		module.getContext().getModelRepository().addModel(model);
		module.getContext().getOperationContributorRegistry().add(new ConformanceAuthoring());
		module.getContext().getOperationContributorRegistry().add(new ConformanceOperationContributor());
		return module.execute();
	}

	/** Runs an EOL program with {@code p} bound to the given resource or element; the validation operations are available. */
	Object eol(IBase p, String program) throws Exception {
		EolModule module = new EolModule();
		module.parse(program);
		if (!module.getParseProblems().isEmpty()) throw new AssertionError(module.getParseProblems().toString());
		module.getContext().getModelRepository().addModel(model);
		module.getContext().getOperationContributorRegistry().add(new ConformanceValidationContributor());
		module.getContext().getFrameStack().putGlobal(new org.eclipse.epsilon.eol.execute.context.Variable("p", p, org.eclipse.epsilon.eol.types.EolAnyType.Instance));
		return module.execute();
	}

	// ---- the reusable authoring half of the end-to-end scenario (task 5.2) ----

	/**
	 * Authors a profile of Patient: {@code name} (1..*, with {@code family} 1..1), an
	 * {@code identifier} sliced by {@code ihi}, and {@code gender} bound (required) to a value set
	 * created and filled alongside. Returns the profile; the value set is
	 * {@code http://example.org/ValueSet/AuthoredGender}.
	 */
	IBaseResource authorPatientProfile() {
		IBaseResource vs = createValueSet("http://example.org/ValueSet/AuthoredGender");
		include(vs, "http://hl7.org/fhir/administrative-gender", List.of("male", "female"));
		IBaseResource sd = createProfile(PROFILE_URL, PATIENT_URL);
		IBase name = addElement(sd, "Patient.name");
		constrain(name, 1, "*");
		constrain(addElement(name, "family"), 1, "1");
		IBase identifier = addElement(sd, "Patient.identifier");
		addSlice(identifier, "ihi");
		addElement(sd, "Patient.identifier:ihi.system");
		IBase gender = addElement(sd, "Patient.gender");
		bindTo(gender, "http://example.org/ValueSet/AuthoredGender", "required");
		return sd;
	}
}
