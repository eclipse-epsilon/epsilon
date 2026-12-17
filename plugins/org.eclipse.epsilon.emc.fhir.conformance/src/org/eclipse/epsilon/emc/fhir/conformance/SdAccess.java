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

import java.util.Collection;
import java.util.List;

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.FhirVersionEnum;

/**
 * Version-agnostic access to the HAPI {@code StructureDefinition}, {@code ElementDefinition} and
 * {@code ValueSet} objects of one FHIR version, for the authoring operations (design D8 of
 * {@code conformance-on-hapi}, D4 of {@code logical-definition-fold-in}). The implementations
 * {@link R4SdAccess} and {@link R5SdAccess} only construct and fill HAPI objects; where an
 * element goes and what its id is decided by {@link ConformanceAuthoring}, once for both versions.
 *
 * <p>The element lists handed out are the live HAPI lists, so changes made through them are
 * changes to the definition.
 *
 * <h2>Why it exists</h2>
 * HAPI has separate, unrelated class hierarchies for R4 and R5 ({@code org.hl7.fhir.r4.model} and
 * {@code org.hl7.fhir.r5.model}) with no shared interface for StructureDefinition elements.
 * Putting every version-specific field access behind this interface lets the authoring logic in
 * {@link ConformanceAuthoring} (paths, ids, ordering, validation of arguments) exist once. An
 * implementation is a stateless singleton ({@code INSTANCE}); it is chosen with
 * {@link #forContext(FhirContext)} or {@link #forObject(Object)}.
 *
 * <h2>What it does not do</h2>
 * It takes no decisions and does not invalidate the model: callers must call
 * {@code FhirConformanceModel.invalidate()} after changing a definition. It does not validate
 * arguments (strengths, rules and paths are checked by {@link ConformanceAuthoring}), and it
 * supports R4 and R5 only.
 *
 * <p>The interface is public so that the logical-model bundle can author and read definitions
 * without a second pair of version-specific implementations; the implementations stay package-private.
 *
 * <p>Further reading in the repository: {@code docs/views/logical-view.md} (section on the
 * conformance bundle).
 */
public interface SdAccess {

	static SdAccess forContext(FhirContext context) {
		FhirVersionEnum version = context.getVersion().getVersion();
		if (version == FhirVersionEnum.R4) return R4SdAccess.INSTANCE;
		if (version == FhirVersionEnum.R5) return R5SdAccess.INSTANCE;
		throw new IllegalArgumentException("Unsupported FHIR version " + version + ": expected R4 or R5");
	}

	/** The access for the FHIR version of a HAPI object, or null if it is neither R4 nor R5. */
	static SdAccess forObject(Object o) {
		if (o == null) return null;
		String name = o.getClass().getName();
		if (name.startsWith("org.hl7.fhir.r4.model.")) return R4SdAccess.INSTANCE;
		if (name.startsWith("org.hl7.fhir.r5.model.")) return R5SdAccess.INSTANCE;
		return null;
	}

	/**
	 * Fills a new StructureDefinition: {@code status=draft}, {@code abstract=false}, the given url,
	 * name, type, base definition, kind code ({@code resource}, {@code complex-type}, {@code logical}, ...)
	 * and derivation code ({@code constraint} or {@code specialization}).
	 */
	void initDefinition(IBaseResource definition, String url, String name, String type, String baseUrl, String kind, String derivation);

	/** {@link #initDefinition} with {@code derivation=constraint}. */
	default void initProfile(IBaseResource definition, String url, String name, String type, String baseUrl, String kind) {
		initDefinition(definition, url, name, type, baseUrl, kind, "constraint");
	}

	String url(IBaseResource definition);
	void setUrl(IBaseResource definition, String url);
	String name(IBaseResource definition);
	String title(IBaseResource definition);
	String description(IBaseResource definition);
	String type(IBaseResource definition);
	void setDefinitionType(IBaseResource definition, String type);
	/** The base definition canonical, or null when unset. */
	String baseDefinition(IBaseResource definition);
	/** The derivation code ({@code constraint}, {@code specialization}), or null when unset. */
	String derivation(IBaseResource definition);
	/** The kind code of a StructureDefinition, or null when unset. */
	String kind(IBaseResource definition);

	/** A copy of the definition (all content), independent of the original. */
	IBaseResource copy(IBaseResource definition);

	/**
	 * Replaces the elements of one list of the definition by copies of those of the other: the
	 * differential's by the snapshot's when {@code fromDifferential} is false, else the snapshot's by the differential's.
	 */
	void copyElements(IBaseResource definition, boolean fromDifferential);

	/**
	 * Gives each snapshot element that has no {@code base} one that names itself: path, min and max of the element
	 * (the root element's path is {@code Base}), which is what the base of an element of a definition that is its own
	 * snapshot (a specialization of {@code Base}, a logical model) is: nothing it could be taken from. An element that has a base is left alone.
	 * Without it a validator reports {@code sdf-8b} ("All snapshot elements must have a base definition").
	 */
	void fillMissingBase(IBaseResource definition);

	/** The mapping declarations of a StructureDefinition ({@code identity}, {@code uri}, {@code name}), in order. */
	List<Mapping> mappings(IBaseResource definition);
	/** Appends a mapping declaration ({@code StructureDefinition.mapping}). */
	void declareMapping(IBaseResource definition, String identity, String uri, String name);

	/** A new ElementDefinition, not attached to any definition. */
	IBase newElement();

	/** What a reader of an element needs, in one call; see {@link ElementView}. */
	ElementView view(IBase element);

	/** A mapping: for a declaration identity, uri and name are set and map is null; for an element's mapping identity and map. */
	record Mapping(String identity, String uri, String name, String map) {}

	/**
	 * A snapshot of the commonly read fields of an element: {@code min} is 0 and {@code max}, the
	 * short text, binding value set and strength are null when the element does not set them.
	 */
	record ElementView(String path, int min, String max, List<String> typeCodes, String shortText,
		String bindingValueSet, String bindingStrength, List<Mapping> mappings) {}

	/** The live snapshot or differential element list, in document order (empty if the definition has none). */
	List<IBase> elements(IBaseResource definition, boolean differential);

	/** Inserts a new element with the given id and path into the differential or snapshot at the index, and returns it. */
	IBase addElement(IBaseResource definition, boolean differential, int index, String id, String path);

	String id(IBase element);
	String path(IBase element);
	String sliceName(IBase element);
	void setSliceName(IBase element, String sliceName);

	/** Replaces the element's types by the single type with this code. */
	void setType(IBase element, String code);
	void setCardinality(IBase element, int min, String max);
	/** Whether the element has a {@code definition} text. */
	boolean hasDefinition(IBase element);
	/** Whether the element sets both {@code min} and {@code max}. */
	boolean hasCardinality(IBase element);
	/** Creates or replaces the binding; the strength is a binding strength code (case-insensitive). */
	void setBinding(IBase element, String valueSetUrl, String strength);
	/** The binding's value set canonical, or null if the element has no binding. */
	String bindingValueSet(IBase element);
	/** The binding's strength code, or null if the element has no binding. */
	String bindingStrength(IBase element);
	void addMapping(IBase element, String identity, String map);

	/** Whether the element defines {@code slicing} itself. */
	boolean hasSlicing(IBase element);
	/** Replaces the element's slicing by one discriminator (type code, path) and the rules code ({@code open}, {@code closed}, {@code openAtEnd}). */
	void setSlicing(IBase element, String discriminatorType, String discriminatorPath, String rules);

	/** The string value of the first extension with that url on an element or resource, or null. */
	String getExtension(IBase holder, String url);
	/** Creates or replaces the (single) string-valued extension with that url on an element or resource; a null value removes it. */
	void setExtension(IBase holder, String url, String value);

	/** Fills a new ValueSet with the given url and name and {@code status=draft}. */
	void initValueSet(IBaseResource valueSet, String url, String name);
	/** Ensures a {@code compose.include} for the system; with codes, lists each (once) as a concept. */
	void include(IBaseResource valueSet, String system, Collection<String> codes);
	/** The codes listed for the system by {@code compose.include} entries, in order. */
	List<String> includedCodes(IBaseResource valueSet, String system);
}
