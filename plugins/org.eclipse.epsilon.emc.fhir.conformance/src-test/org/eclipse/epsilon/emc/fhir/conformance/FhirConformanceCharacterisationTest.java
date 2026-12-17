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

import java.util.Collection;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.hl7.fhir.r4.model.ElementDefinition;
import org.hl7.fhir.r4.model.StructureDefinition;
import org.hl7.fhir.r4.model.ValueSet;

/**
 * Characterisation of what the conformance driver loads from AU Core 2.0.0, expressed as
 * counts of driver-independent facts (profiles, elements, must-support elements, elements with
 * a value-set binding, loaded resources of each kind, resolved cross-references).
 *
 * <p>Note on terminology: in the Ecore-backed driver the {@code Profile} type covers <em>every</em>
 * loaded StructureDefinition (kinds resource/complex-type/primitive-type, derivations
 * specialization and constraint), which is why the with-dependencies count is large. The
 * rewritten driver must reproduce these counts for {@code StructureDefinition.allInstances()};
 * its {@code Profile} alias is narrower (derivation=constraint, see design D3), so the
 * accessor for this count must change from {@code Profile} to {@code StructureDefinition}.
 *
 * <p>These numbers are the contract for the HAPI-backed rewrite
 * ({@code openspec/changes/conformance-on-hapi}, task 1.1): the rewritten driver must produce
 * the same counts. Only the {@code Accessors} section below is specific to the Ecore-backed
 * implementation and is to be replaced when the driver is rewritten; the expected values and the
 * assertions are not.
 */
public class FhirConformanceCharacterisationTest {

	// Expected values for hl7.fhir.au.core 2.0.0, resolveDependencies=false.
	// Note: with no dependencies loaded, no base definition or value set is resolvable, so the
	// cross-reference counts are 0; the with-dependencies test below characterises resolution.
	static final long STRUCTURE_DEFINITIONS = 26L;
	static final long ELEMENTS = 1817L;
	static final long MUST_SUPPORT_ELEMENTS = 335L;
	static final long ELEMENTS_WITH_VALUE_SET_BINDING = 331L;
	static final long VALUE_SETS = 0L;
	static final long CODE_SYSTEMS = 0L;
	static final long SEARCH_PARAMETERS = 2L;
	static final long PROFILES_WITH_LOADED_BASE = 0L;
	static final long BINDINGS_RESOLVING_TO_LOADED_VALUE_SET = 0L;

	private FhirConformanceModel model;

	@BeforeEach
	public void setUp() throws Exception {
		model = new FhirConformanceModel();
		model.setName("IG");
		model.setFhirVersion("R4");
		model.setPackageId("hl7.fhir.au.core");
		model.setPackageVersion("2.0.0");
		model.load();
	}

	// Expected values for the same package with resolveDependencies=true.
	static final long DEP_STRUCTURE_DEFINITIONS = 1448L;
	static final long DEP_VALUE_SETS = 3907L;
	static final long DEP_CODE_SYSTEMS = 2020L;
	static final long DEP_PROFILES_WITH_LOADED_BASE = 1053L;
	static final long DEP_BINDINGS_RESOLVING_TO_LOADED_VALUE_SET = 1549L;

	@Test
	public void auCoreWithDependenciesCounts() throws Exception {
		model.dispose();
		var props = new org.eclipse.epsilon.common.util.StringProperties();
		props.setProperty("name", "IG");
		props.setProperty(FhirConformanceModel.PROPERTY_FHIR_VERSION, "R4");
		props.setProperty(FhirConformanceModel.PROPERTY_PACKAGE_ID, "hl7.fhir.au.core");
		props.setProperty(FhirConformanceModel.PROPERTY_PACKAGE_VERSION, "2.0.0");
		props.setProperty(FhirConformanceModel.PROPERTY_RESOLVE_DEPENDENCIES, "true");
		model = new FhirConformanceModel();
		model.load(props, "");
		assertAll(
			() -> assertEquals(DEP_STRUCTURE_DEFINITIONS, count("Profile"), "structure definitions"),
			() -> assertEquals(DEP_VALUE_SETS, count("ValueSet"), "value sets"),
			() -> assertEquals(DEP_CODE_SYSTEMS, count("CodeSystem"), "code systems"),
			() -> assertEquals(DEP_PROFILES_WITH_LOADED_BASE, profilesWithLoadedBase(), "profiles whose base is loaded"),
			() -> assertEquals(DEP_BINDINGS_RESOLVING_TO_LOADED_VALUE_SET, bindingsResolvingToLoadedValueSet(), "bindings resolving to a loaded value set"));
	}

	@AfterEach
	public void tearDown() {
		if (model != null) model.dispose();
	}

	@Test
	public void auCoreCounts() throws Exception {
		assertAll(
			() -> assertEquals(STRUCTURE_DEFINITIONS, count("Profile"), "structure definitions"),
			() -> assertEquals(ELEMENTS, count("ElementDef"), "elements"),
			() -> assertEquals(MUST_SUPPORT_ELEMENTS, mustSupportElements(), "must-support elements"),
			() -> assertEquals(ELEMENTS_WITH_VALUE_SET_BINDING, elementsWithValueSetBinding(), "elements with value-set binding"),
			() -> assertEquals(VALUE_SETS, count("ValueSet"), "value sets"),
			() -> assertEquals(CODE_SYSTEMS, count("CodeSystem"), "code systems"),
			() -> assertEquals(SEARCH_PARAMETERS, count("SearchParameter"), "search parameters"),
			() -> assertEquals(PROFILES_WITH_LOADED_BASE, profilesWithLoadedBase(), "profiles whose base is loaded"),
			() -> assertEquals(BINDINGS_RESOLVING_TO_LOADED_VALUE_SET, bindingsResolvingToLoadedValueSet(), "bindings resolving to a loaded value set"));
	}

	// ---- Accessors: specific to the HAPI-backed implementation (R4 objects) ----

	private long count(String type) throws Exception {
		// "Profile" in the assertions means every StructureDefinition (the old Profile EClass);
		// the new Profile alias is narrower (derivation=constraint), so ask for the HAPI type.
		return model.getAllOfKind("Profile".equals(type) ? "StructureDefinition" : type).size();
	}

	private long mustSupportElements() throws Exception {
		return model.getAllOfKind("ElementDef").stream().filter(o -> ((ElementDefinition) o).getMustSupport()).count();
	}

	private long elementsWithValueSetBinding() throws Exception {
		return model.getAllOfKind("ElementDef").stream().map(o -> (ElementDefinition) o).filter(ElementDefinition::hasBinding).map(ElementDefinition::getBinding)
			.filter(b -> b.getValueSet() != null && !b.getValueSet().isEmpty()).count();
	}

	/**
	 * The characterised driver linked a profile to its base by comparing the reference verbatim
	 * with the URLs of the loaded profiles, and did so once per distinct URL (when the same URL was
	 * loaded from several packages only the last one counted). {@code resolve()} also honours
	 * {@code url|version} references and finds every loaded version, so this accessor restricts
	 * itself to the same fact: distinct-URL profiles with an unversioned reference to a loaded base.
	 */
	private long profilesWithLoadedBase() throws Exception {
		return model.getAllOfType("StructureDefinition").stream()
			.filter(o -> model.resolve(((StructureDefinition) o).getUrl()) == o)
			.filter(o -> isUnversioned(((StructureDefinition) o).getBaseDefinition())
				&& model.resolve(((StructureDefinition) o).getBaseDefinition()) instanceof StructureDefinition)
			.count();
	}

	/** As above: only verbatim (unversioned) value-set references counted as resolved. */
	private long bindingsResolvingToLoadedValueSet() throws Exception {
		return model.getAllOfKind("ElementDef").stream()
			.map(o -> (ElementDefinition) o).filter(ElementDefinition::hasBinding).map(ElementDefinition::getBinding)
			.filter(b -> isUnversioned(b.getValueSet()) && model.resolve(b.getValueSet()) instanceof ValueSet).count();
	}

	private static boolean isUnversioned(String canonical) {
		return canonical != null && !canonical.contains("|");
	}
}
