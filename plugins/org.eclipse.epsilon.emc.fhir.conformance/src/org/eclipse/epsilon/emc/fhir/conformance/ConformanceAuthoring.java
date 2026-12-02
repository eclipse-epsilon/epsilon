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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.epsilon.eol.exceptions.models.EolModelElementTypeNotFoundException;
import org.eclipse.epsilon.eol.exceptions.models.EolNotInstantiableModelElementTypeException;
import org.eclipse.epsilon.eol.execute.context.IEolContext;
import org.eclipse.epsilon.eol.execute.operations.contributors.OperationContributor;
import org.eclipse.epsilon.eol.models.IModel;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;

/**
 * EOL operations for authoring conformance resources in a {@link FhirConformanceModel}, on the
 * live HAPI objects of the model's FHIR version (R4 or R5; see {@link SdAccess}):
 * <ul>
 *   <li>{@code createProfile(url, baseUrl)}: a new StructureDefinition (derivation constraint,
 *       status draft) added to the model;</li>
 *   <li>{@code sd.addElement(path)}: a new differential element; {@code element.constrain(min, max)};
 *       {@code element.bindTo(valueSetUrl, strength)}; {@code element.addSlice(name)};</li>
 *   <li>{@code createValueSet(url)} and {@code vs.include(system, codes)}.</li>
 * </ul>
 *
 * <p>Paths and ids are computed when the operation is called. {@code sd.addElement(path)} takes
 * the element's full path, in id syntax where a slice is involved: {@code Patient.identifier:ihi.system}
 * has the path {@code Patient.identifier.system} and exactly that id. The element is inserted after
 * the existing descendants of its parent, so the differential stays in document order; the parent
 * must exist, except that the root element ({@code Patient}) may be absent from a differential.
 * Called on an element, {@code element.addElement(name)} adds the child {@code name}. Explicit
 * paths are kept as given.
 *
 * <p>The operations know nothing about {@code kind}, so they serve logical models as well.
 * Everything created is visible to the model's queries and {@code resolve()}: the model's derived
 * indexes are invalidated after every operation.
 *
 * <p>Since an operation contributor needs a target, the creating operations come in two forms: as
 * {@code createProfile(url, baseUrl)} with any string as target (the target is ignored), or with
 * the url as the target: {@code url.createProfile(baseUrl)}, {@code url.createValueSet()}.
 *
 * <p>Registered through the {@code org.eclipse.epsilon.common.dt.operationContributor} extension point
 * (see {@code plugin.xml}); like {@link ConformanceOperationContributor} it is not discovered by
 * headless Ant tasks. It can also be constructed for one model and used directly, with
 * {@link #setTarget(Object)}. Without a bound model, the first {@link FhirConformanceModel} of the
 * running module is the one that gets new resources; existing resources are looked up in all of them.
 *
 * <p>Operations validate their arguments and throw {@link IllegalArgumentException} (for a
 * malformed path, an unknown binding strength, a duplicate url) before changing anything. They
 * edit the <em>differential</em>; if the definition already has a snapshot it is marked stale
 * and regenerated on the next {@code snapshot()}. They do not generate snapshots, check the
 * result against the base or validate it: call {@code validate()} for that.
 *
 * <pre>
 * var p = 'http://example.org/StructureDefinition/P'
 *           .createProfile('http://hl7.org/fhir/StructureDefinition/Patient');
 * var name = p.addElement('Patient.name');
 * name.constrain(1, '*');
 * name.addElement('family').constrain(1, 1);
 * p.validate().select(i | i.severity = 'error').size();
 * </pre>
 */
public class ConformanceAuthoring extends OperationContributor {

	/** The kind of a new profile whose base is not loaded and does not name a core FHIR type. */
	public static final String DEFAULT_KIND = "resource";

	static final String CORE_PREFIX = "http://hl7.org/fhir/StructureDefinition/";
	static final java.util.List<String> DISCRIMINATOR_TYPES = java.util.List.of("value", "exists", "pattern", "type", "profile", "position");
	static final java.util.List<String> SLICING_RULES = java.util.List.of("closed", "open", "openAtEnd");
	static final Set<String> STRENGTHS = Set.of("required", "extensible", "preferred", "example");

	private final FhirConformanceModel model;

	/** For extension-point registration: models are looked up in the running module's repository. */
	public ConformanceAuthoring() {
		this(null);
	}

	/** Bound to one model, independent of any module context. */
	public ConformanceAuthoring(FhirConformanceModel model) {
		this.model = model;
	}

	@Override
	public boolean contributesTo(Object target) {
		if (ConformanceElements.isElementDefinition(target)) return true;
		if (target instanceof org.hl7.fhir.r4.model.StructureDefinition || target instanceof org.hl7.fhir.r5.model.StructureDefinition) return true;
		if (target instanceof org.hl7.fhir.r4.model.ValueSet || target instanceof org.hl7.fhir.r5.model.ValueSet) return true;
		return target instanceof String && !models().isEmpty();
	}

	// ---- creating resources ----

	/**
	 * Adds a profile to the model: derivation {@code constraint}, status {@code draft}, base
	 * definition {@code baseUrl}. Its {@code type} and {@code kind} come from the base when that is
	 * loaded; otherwise the type is the last segment of {@code baseUrl} (right for core types such as
	 * {@code .../StructureDefinition/Patient}, a guess for others, to be set by the caller) and the
	 * kind is {@code resource} for a core resource type, {@code complex-type} for another core
	 * type and {@link #DEFAULT_KIND} otherwise. The name is the last segment of {@code url}.
	 */
	public IBaseResource createProfile(String url, String baseUrl) {
		FhirConformanceModel m = targetModel();
		requireText(url, "createProfile: the profile url");
		requireText(baseUrl, "createProfile: the base definition url");
		requireNew(m, url, "profile");
		SdAccess access = SdAccess.forContext(m.getFhirContext());
		IBaseResource base = m.resolve(baseUrl);
		String type = lastSegment(baseUrl);
		String kind = null;
		if (base != null && "StructureDefinition".equals(m.getFhirContext().getResourceType(base))) {
			if (access.type(base) != null) type = access.type(base);
			kind = access.kind(base);
		}
		if (kind == null) kind = baseUrl.startsWith(CORE_PREFIX)
			? (m.getFhirContext().getResourceTypes().contains(type) ? "resource" : "complex-type")
			: DEFAULT_KIND;
		String profileType = type, profileKind = kind;
		return create(m, FhirConformanceModel.TYPE_PROFILE, sd -> access.initProfile(sd, url, lastSegment(url), profileType, baseUrl, profileKind));
	}

	/** {@code url.createProfile(baseUrl)}: as {@link #createProfile(String, String)}, the target being the url. */
	public IBaseResource createProfile(String baseUrl) {
		return createProfile(targetString("createProfile"), baseUrl);
	}

	/** Adds a ValueSet with that url (status {@code draft}, name the last segment of the url) to the model. */
	public IBaseResource createValueSet(String url) {
		FhirConformanceModel m = targetModel();
		requireText(url, "createValueSet: the value set url");
		requireNew(m, url, "value set");
		SdAccess access = SdAccess.forContext(m.getFhirContext());
		return create(m, "ValueSet", vs -> access.initValueSet(vs, url, lastSegment(url)));
	}

	/** {@code url.createValueSet()}: as {@link #createValueSet(String)}, the target being the url. */
	public IBaseResource createValueSet() {
		return createValueSet(targetString("createValueSet"));
	}

	/** A new resource of the type held by the model (a profile gets its derivation from the model), filled by the callback. */
	private IBaseResource create(FhirConformanceModel m, String type, java.util.function.Consumer<IBaseResource> init) {
		try {
			IBaseResource resource = (IBaseResource) m.createInstance(type);
			init.accept(resource);
			m.invalidate();
			return resource;
		} catch (EolModelElementTypeNotFoundException | EolNotInstantiableModelElementTypeException e) {
			throw new IllegalStateException("Cannot create a " + type + " in the model: " + e.getMessage(), e);
		}
	}

	/** {@code vs.include(system, codes)}: includes the codes of the system (the whole system when none are given). */
	public IBaseResource include(String system, Collection<?> codes) {
		IBaseResource vs = targetValueSet("include");
		requireText(system, "include: the code system");
		List<String> list = new ArrayList<>();
		for (Object code : codes == null ? List.of() : codes) {
			if (code == null || code.toString().isBlank()) throw new IllegalArgumentException("include: codes must not be blank");
			list.add(code.toString());
		}
		SdAccess.forObject(vs).include(vs, system, list);
		invalidate();
		return vs;
	}

	public IBaseResource include(String system, String code) {
		return include(system, List.of(code == null ? "" : code));
	}

	public IBaseResource include(String system) {
		return include(system, List.of());
	}

	// ---- elements ----

	/**
	 * {@code sd.addElement(path)}: adds the element with that path (id syntax for slices, see the
	 * class comment) to the differential. On an element target, {@code element.addElement(name)}
	 * adds the child element {@code name} to the list the element is in.
	 */
	public IBase addElement(String path) {
		return addElement(path, null);
	}

	/** As {@link #addElement(String)}, with the single type code of the new element. */
	public IBase addElement(String path, String typeCode) {
		Object target = getTarget();
		requireText(path, "addElement: the path");
		IBaseResource sd;
		boolean differential = true;
		String id = path.trim();
		if (ConformanceElements.isElementDefinition(target)) {
			if (id.contains(".") || id.contains(":")) {
				throw new IllegalArgumentException("addElement on an element takes the name of a child, not a path: '" + path + "'");
			}
			sd = definitionOf(target);
			differential = editsDifferential(sd, (IBase) target);
			id = ConformanceElements.treeId((IBase) target, followPaths(sd)) + "." + id;
		} else {
			sd = targetDefinition("addElement");
			differential = editsDifferential(sd, null);
		}
		SdAccess access = SdAccess.forObject(sd);
		// an element that is only in the snapshot (of a definition authored in its differential) has no entry
		// there: its ancestors get empty ones, so that the new element has a parent in the differential
		if (differential && ConformanceElements.isElementDefinition(target) && !inDifferential(sd, (IBase) target)) {
			ElementPlacement.ensureAncestors(access, sd, id);
		}
		IBase element = ElementPlacement.insert(access, sd, differential, id);
		if (typeCode != null) access.setType(element, typeCode);
		if (differential) for (FhirConformanceModel m : models()) m.markSnapshotStale(sd);
		invalidate();
		return element;
	}

	/** {@code element.constrain(min, max)}: sets the cardinality; max is a number or {@code *}. */
	public IBase constrain(int min, String max) {
		IBase element = targetElement("constrain");
		if (min < 0) throw new IllegalArgumentException("constrain: min must not be negative, got " + min);
		String m = max == null ? "" : max.trim();
		if (!m.equals("*") && !m.matches("\\d+")) throw new IllegalArgumentException("constrain: max must be a number or '*', got '" + max + "'");
		if (!m.equals("*") && Integer.parseInt(m) < min) throw new IllegalArgumentException("constrain: max " + m + " is below min " + min);
		SdAccess.forObject(element).setCardinality(element, min, m);
		edited(element);
		invalidate();
		return element;
	}

	public IBase constrain(int min, int max) {
		return constrain(min, Integer.toString(max));
	}

	/**
	 * {@code element.bindTo(valueSetUrl, strength)}: creates the element's binding, replacing an
	 * existing one. Same signature as the logical model driver's {@code bindTo}. The strength is
	 * one of {@code required}, {@code extensible}, {@code preferred}, {@code example}.
	 */
	public IBase bindTo(String valueSetUrl, String strength) {
		IBase element = targetElement("bindTo");
		requireText(valueSetUrl, "bindTo: the value set url");
		String s = strength == null ? "" : strength.trim().toLowerCase(Locale.ROOT);
		if (!STRENGTHS.contains(s)) {
			throw new IllegalArgumentException("bindTo: unknown binding strength '" + strength + "'; expected one of required, extensible, preferred, example");
		}
		SdAccess.forObject(element).setBinding(element, valueSetUrl, s);
		edited(element);
		invalidate();
		return element;
	}

	/**
	 * {@code element.addSlice(name)}: adds a slice of the element (same path, id
	 * {@code <id>:<name>}, sliceName set) after the element's descendants and existing slices. A
	 * snapshot cannot be generated for slices of an element that defines no {@code slicing}, so
	 * the element gets the default one (open, discriminator {@code value} at {@code $this}) if it
	 * has none; {@link #sliceBy(String, String, String)} sets another.
	 */
	public IBase addSlice(String name) {
		IBase element = targetElement("addSlice");
		requireText(name, "addSlice: the slice name");
		if (!name.matches("[^.:\\s]+")) throw new IllegalArgumentException("addSlice: invalid slice name '" + name + "'");
		IBaseResource sd = definitionOf(element);
		String id = ConformanceElements.effectiveId(element);
		if (SdAccess.forObject(element).sliceName(element) != null && !SdAccess.forObject(element).sliceName(element).isEmpty()) {
			throw new IllegalArgumentException("addSlice: '" + id + "' is itself a slice; slice its parent element");
		}
		SdAccess access = SdAccess.forObject(sd);
		IBase slice = ElementPlacement.insert(access, sd, inDifferential(sd, element), id + ":" + name);
		if (!access.hasSlicing(element)) access.setSlicing(element, "value", "$this", "open");
		edited(element);
		invalidate();
		return slice;
	}

	/**
	 * {@code element.sliceBy(discriminatorType, discriminatorPath, rules)}: sets the element's
	 * slicing, replacing an existing one. The type is one of {@code value}, {@code exists},
	 * {@code pattern}, {@code type}, {@code profile}, {@code position}; the rules one of
	 * {@code open}, {@code closed}, {@code openAtEnd}.
	 */
	public IBase sliceBy(String discriminatorType, String discriminatorPath, String rules) {
		IBase element = targetElement("sliceBy");
		requireText(discriminatorPath, "sliceBy: the discriminator path");
		String type = discriminatorType == null ? "" : discriminatorType.trim();
		String r = rules == null ? "" : rules.trim();
		if (!DISCRIMINATOR_TYPES.contains(type)) {
			throw new IllegalArgumentException("sliceBy: unknown discriminator type '" + discriminatorType + "'; expected one of " + DISCRIMINATOR_TYPES);
		}
		if (!SLICING_RULES.contains(r)) {
			throw new IllegalArgumentException("sliceBy: unknown slicing rules '" + rules + "'; expected one of " + SLICING_RULES);
		}
		SdAccess.forObject(element).setSlicing(element, type, discriminatorPath.trim(), r);
		edited(element);
		invalidate();
		return element;
	}

	/** {@code element.addMapping(identity, map)}: adds a mapping to the element. */
	public IBase addMapping(String identity, String map) {
		IBase element = targetElement("addMapping");
		requireText(identity, "addMapping: the mapping identity");
		SdAccess.forObject(element).addMapping(element, identity, map);
		edited(element);
		invalidate();
		return element;
	}

	// ---- targets and models ----

	private FhirConformanceModel targetModel() {
		List<FhirConformanceModel> models = models();
		if (models.isEmpty()) throw new IllegalStateException("No FHIRConformance model is available to add the resource to");
		for (FhirConformanceModel m : models) if (m.isDefaultAuthoringTarget()) return m;
		return models.get(0);
	}

	private String targetString(String operation) {
		if (getTarget() instanceof String s) return s;
		throw new IllegalArgumentException(operation + " with one argument/none needs the url as its target, but the target is " + describe(getTarget()));
	}

	private IBaseResource targetDefinition(String operation) {
		Object target = getTarget();
		if (target instanceof org.hl7.fhir.r4.model.StructureDefinition || target instanceof org.hl7.fhir.r5.model.StructureDefinition) return (IBaseResource) target;
		throw new IllegalArgumentException(operation + " needs a StructureDefinition (or an element) as its target, but the target is " + describe(target));
	}

	private IBaseResource targetValueSet(String operation) {
		Object target = getTarget();
		if (target instanceof org.hl7.fhir.r4.model.ValueSet || target instanceof org.hl7.fhir.r5.model.ValueSet) return (IBaseResource) target;
		throw new IllegalArgumentException(operation + " needs a ValueSet as its target, but the target is " + describe(target));
	}

	private IBase targetElement(String operation) {
		Object target = getTarget();
		if (ConformanceElements.isElementDefinition(target)) return (IBase) target;
		throw new IllegalArgumentException(operation + " needs an ElementDefinition as its target, but the target is " + describe(target));
	}

	/** The StructureDefinition of an element, by the models; an element that no model owns cannot be authored through. */
	private IBaseResource definitionOf(Object element) {
		for (FhirConformanceModel m : models()) {
			IBaseResource sd = m.definitionOf(element);
			if (sd != null) return sd;
		}
		throw new IllegalArgumentException("The element '" + ConformanceElements.effectiveId((IBase) element)
			+ "' does not belong to a StructureDefinition of a FHIRConformance model");
	}

	private boolean followPaths(IBaseResource sd) {
		for (FhirConformanceModel m : models()) if (m.owns(sd)) return m.treeFollowsPaths();
		return false;
	}

	/** Which list of the definition the model that holds it wants edited, see {@link FhirConformanceModel#editsDifferential}. */
	private boolean editsDifferential(IBaseResource sd, IBase target) {
		for (FhirConformanceModel m : models()) if (m.owns(sd)) return m.editsDifferential(sd, target);
		return target == null || inDifferential(sd, target);
	}

	private static boolean inDifferential(IBaseResource sd, IBase element) {
		for (IBase e : SdAccess.forObject(sd).elements(sd, true)) if (e == element) return true;
		return false;
	}

	private void requireNew(FhirConformanceModel m, String url, String what) {
		if (m.resolve(url) != null) throw new IllegalArgumentException("A resource with the url '" + url + "' already exists in the model; cannot create the " + what);
	}

	/** The element was changed: if it is in a differential, the definition's snapshot (if it has one) is out of date. */
	private void edited(IBase element) {
		for (FhirConformanceModel m : models()) {
			IBaseResource sd = m.definitionOf(element);
			if (sd != null && inDifferential(sd, element)) m.markSnapshotStale(sd);
		}
	}

	/** The model's canonical and element indexes may be stale after any authoring operation. */
	private void invalidate() {
		for (FhirConformanceModel m : models()) m.invalidate();
	}

	private List<FhirConformanceModel> models() {
		List<FhirConformanceModel> result = new ArrayList<>();
		if (model != null) {
			result.add(model);
			return result;
		}
		IEolContext context = getContext();
		if (context == null || context.getModelRepository() == null) return result;
		for (IModel m : context.getModelRepository().getModels()) {
			if (ConformanceModels.unwrap(m) instanceof FhirConformanceModel c) result.add(c);
		}
		return result;
	}

	private static void requireText(String value, String what) {
		if (value == null || value.isBlank()) throw new IllegalArgumentException(what + " must not be empty");
	}

	private static String lastSegment(String url) {
		String trimmed = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
		String segment = trimmed.substring(trimmed.lastIndexOf('/') + 1);
		int bar = segment.indexOf('|');
		return bar < 0 ? segment : segment.substring(0, bar);
	}

	private static String describe(Object o) {
		return o == null ? "null" : o.getClass().getSimpleName();
	}
}
