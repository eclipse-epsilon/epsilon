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

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.eol.exceptions.EolRuntimeException;
import org.eclipse.epsilon.eol.exceptions.models.EolEnumerationValueNotFoundException;
import org.eclipse.epsilon.eol.exceptions.models.EolModelElementTypeNotFoundException;
import org.eclipse.epsilon.eol.exceptions.models.EolModelLoadingException;
import org.eclipse.epsilon.eol.exceptions.models.EolNotInstantiableModelElementTypeException;
import org.eclipse.epsilon.eol.execute.introspection.IPropertyGetter;
import org.eclipse.epsilon.eol.execute.introspection.IPropertySetter;
import org.eclipse.epsilon.eol.models.IRelativePathResolver;
import org.eclipse.epsilon.eol.models.Model;
import org.hl7.fhir.common.hapi.validation.support.ValidationSupportChain;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.instance.model.api.IPrimitiveType;

import ca.uhn.fhir.context.BaseRuntimeElementDefinition;
import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.util.FhirTerser;

import org.eclipse.epsilon.emc.fhir.FhirTypeResolver;

/**
 * EMC driver for FHIR conformance resources (StructureDefinition, ValueSet, CodeSystem, ...)
 * held as live HAPI objects of the configured FHIR version (R4 or R5).
 *
 * <p>Type resolution and property access delegate to the core driver's
 * {@link FhirTypeResolver} and {@link org.eclipse.epsilon.emc.fhir.FhirPropertyGetter}/
 * {@link org.eclipse.epsilon.emc.fhir.FhirPropertySetter}, so they behave as in the {@code FHIR}
 * driver. On top of the HAPI resource type names the model knows two aliases:
 * <ul>
 *   <li>{@code Profile}: a StructureDefinition with {@code derivation=constraint};</li>
 *   <li>{@code ElementDefinition} (alias {@code ElementDef}): the flattened snapshot elements
 *       (differential elements if there is no snapshot) of all loaded StructureDefinitions.</li>
 * </ul>
 * Elements additionally have computed {@code children} and {@code parent} properties, and
 * canonical references are resolved with {@link #resolve(String)}.
 *
 * <p>Snapshots ({@link #snapshot(IBaseResource)}) and terminology ({@link #expand(IBaseResource)},
 * {@link #contains(IBaseResource, String, String)}) run on a validation-support chain that is
 * built on first use, not at load; see {@link ConformanceEngine}.
 *
 * <p>Configuration properties:
 * <ul>
 *   <li>{@code fhirVersion} &mdash; {@code R4} (default) or {@code R5}</li>
 *   <li>{@code conformanceDirectory} &mdash; directory of {@code .json}/{@code .xml} resources</li>
 *   <li>{@code packageFile} &mdash; a FHIR NPM package {@code .tgz}</li>
 *   <li>{@code packageId} and {@code packageVersion} &mdash; a package in the FHIR package cache</li>
 *   <li>{@code packageIds} &mdash; comma-separated {@code id} or {@code id#version} entries</li>
 *   <li>{@code resolveDependencies} &mdash; also load the direct dependencies of each package (default false)</li>
 *   <li>{@code useBaseSpec} &mdash; make the FHIR core package ({@code hl7.fhir.r4.core#4.0.1} /
 *       {@code hl7.fhir.r5.core#5.0.0}, read from the FHIR package cache) available to snapshot
 *       generation and terminology (default true)</li>
 *   <li>{@code generateSnapshots} &mdash; generate the missing snapshots at the end of load instead
 *       of on first use (default false)</li>
 *   <li>{@code terminologyServer} &mdash; base URL of a terminology server for what the loaded
 *       resources cannot answer (default unset: no network access)</li>
 * </ul>
 * All configured sources are loaded into the same model.
 *
 * <h2>Why it exists, and why it is not a {@code FhirModel}</h2>
 * Conformance work (profiling, validation, terminology) needs the resources indexed by canonical
 * URL, their elements navigable as a tree, and a validation context behind them. The core
 * {@code FhirModel} is source-oriented (a directory or a server, a type filter) and its
 * {@code createInstance} and {@code store} semantics do not suit that, so this class extends
 * Epsilon's {@code Model} directly and reuses only the core type resolver and property
 * getter/setter, so that property access is identical in both drivers.
 *
 * <h2>Lifecycle</h2>
 * <ol>
 *   <li>{@code load()} resets the model (it does not append), creates a fresh
 *       {@link ConformanceEngine} that is not yet built, and parses the sources in the order
 *       directory, package file, {@code packageId}, {@code packageIds}. It builds no index, and no
 *       validation chain unless {@code generateSnapshots=true}, which snapshots every
 *       StructureDefinition at the end of the load and so builds the chain.</li>
 *   <li>The canonical-URL index and the {@code ElementDefinition} index are built on first use
 *       (the element index is rebuilt on every {@code ElementDefinition} query, and kept across
 *       property assignments, which drop only the canonical index and the cached trees).
 *       The validation-support chain is built on the first call of {@code snapshot}, {@code expand},
 *       {@code contains}, {@code validate}, {@code evaluate} or {@link #getValidationSupport()}.</li>
 *   <li>{@link #invalidate()} drops both indexes and bumps a generation counter, which is what
 *       makes the engine rebuild its chain. It runs when a resource is added or deleted and after every authoring operation; a
 *       property assigned through Epsilon calls the lighter {@code changed()}, which also bumps
 *       the counter but keeps the element index. It does
 *       <em>not</em> run when Java code changes HAPI objects directly: call it yourself then.</li>
 * </ol>
 *
 * <h2>Invariants and limits</h2>
 * <ul>
 *   <li>The model holds plain HAPI objects, so identity is HAPI object identity; {@code owns}
 *       is an identity lookup.</li>
 *   <li>Type names are the HAPI resource type names plus the aliases {@code Profile} (a
 *       StructureDefinition with {@code derivation=constraint}) and {@code ElementDefinition} /
 *       {@code ElementDef} (the flattened elements, read-only: not instantiable).</li>
 *   <li>Not persisted: {@code store()} and {@code store(String)} return {@code false}. Write the
 *       resources with HAPI if they must be kept.</li>
 *   <li>Not thread-safe. The engine serialises its own HAPI interactions, but the resource list,
 *       indexes and generation counter are plain state: one thread at a time.</li>
 *   <li>Nothing touches the network at load or use unless a package must be fetched into the
 *       package cache or a {@code terminologyServer} is configured.</li>
 * </ul>
 *
 * <h2>Example (EOL)</h2>
 * <pre>
 * var sd = StructureDefinition.all.selectOne(s | s.getName() = 'PatientDerived');
 * sd.snapshot();                              // built on demand, stored on the definition
 * Profile.all.size().println();               // the alias type
 * 'http://example.org/ValueSet/x'.resolve();  // canonical lookup, null if not loaded
 * </pre>
 *
 * <p>Further reading in the repository: {@code docs/views/logical-view.md} and
 * {@code docs/views/process-view.md}.
 */
public class FhirConformanceModel extends Model {

	public static final String PROPERTY_CONFORMANCE_DIRECTORY = "conformanceDirectory";
	public static final String PROPERTY_FHIR_VERSION = "fhirVersion";
	public static final String PROPERTY_PACKAGE_FILE = "packageFile";
	public static final String PROPERTY_PACKAGE_ID = "packageId";
	public static final String PROPERTY_PACKAGE_VERSION = "packageVersion";
	public static final String PROPERTY_PACKAGE_IDS = "packageIds";
	public static final String PROPERTY_RESOLVE_DEPENDENCIES = "resolveDependencies";
	public static final String PROPERTY_USE_BASE_SPEC = "useBaseSpec";
	public static final String PROPERTY_GENERATE_SNAPSHOTS = "generateSnapshots";
	public static final String PROPERTY_TERMINOLOGY_SERVER = "terminologyServer";

	public static final String DEFAULT_FHIR_VERSION = "R4";
	public static final boolean DEFAULT_RESOLVE_DEPENDENCIES = false;
	public static final boolean DEFAULT_USE_BASE_SPEC = true;
	public static final boolean DEFAULT_GENERATE_SNAPSHOTS = false;

	/** Alias type name for StructureDefinitions with {@code derivation=constraint}. */
	public static final String TYPE_PROFILE = "Profile";
	/** Type names for the flattened ElementDefinitions of all loaded StructureDefinitions. */
	public static final Set<String> ELEMENT_TYPES = Set.of("ElementDefinition", "ElementDef");

	private String conformanceDirectory;
	private String fhirVersion = DEFAULT_FHIR_VERSION;
	private String packageFile;
	private String packageId;
	private String packageVersion;
	private String packageIds;
	private boolean resolveDependencies = DEFAULT_RESOLVE_DEPENDENCIES;
	private boolean useBaseSpec = DEFAULT_USE_BASE_SPEC;
	private boolean generateSnapshots = DEFAULT_GENERATE_SNAPSHOTS;
	private String terminologyServer;
	/** The package cache the base specification is read from; null for the default (tests only). */
	private String baseSpecCacheFolder;
	private IRelativePathResolver resolver;

	private FhirContext fhirContext;
	private FhirTypeResolver typeResolver;
	private FhirConformancePropertyGetter propertyGetter;
	private FhirConformancePropertySetter propertySetter;

	private final List<IBaseResource> resources = new ArrayList<>();
	/** StructureDefinitions whose differential was edited after their snapshot was taken; see {@link #markSnapshotStale}. */
	private final Set<IBaseResource> staleSnapshots = Collections.newSetFromMap(new IdentityHashMap<>());
	private final Set<IBaseResource> resourceSet = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Canonical URL (and url|version) to resource; rebuilt lazily after changes. */
	private Map<String, IBaseResource> canonicalIndex;
	private ConformanceElements.Index elementIndex;
	private ConformanceEngine engine;
	/** Bumped whenever the resources change, so the validation-support chain is rebuilt. */
	private int generation;

	@Override
	public void load(StringProperties properties, IRelativePathResolver resolver) throws EolModelLoadingException {
		super.load(properties, resolver);
		this.resolver = resolver;
		this.conformanceDirectory = optional(properties, PROPERTY_CONFORMANCE_DIRECTORY);
		setFhirVersion(properties.getProperty(PROPERTY_FHIR_VERSION, DEFAULT_FHIR_VERSION));
		this.packageFile = optional(properties, PROPERTY_PACKAGE_FILE);
		this.packageId = optional(properties, PROPERTY_PACKAGE_ID);
		this.packageVersion = optional(properties, PROPERTY_PACKAGE_VERSION);
		this.packageIds = optional(properties, PROPERTY_PACKAGE_IDS);
		this.resolveDependencies = Boolean.parseBoolean(properties.getProperty(PROPERTY_RESOLVE_DEPENDENCIES, String.valueOf(DEFAULT_RESOLVE_DEPENDENCIES)));
		this.useBaseSpec = Boolean.parseBoolean(properties.getProperty(PROPERTY_USE_BASE_SPEC, String.valueOf(DEFAULT_USE_BASE_SPEC)));
		this.generateSnapshots = Boolean.parseBoolean(properties.getProperty(PROPERTY_GENERATE_SNAPSHOTS, String.valueOf(DEFAULT_GENERATE_SNAPSHOTS)));
		this.terminologyServer = optional(properties, PROPERTY_TERMINOLOGY_SERVER);
		load();
	}

	/** StringProperties yields "" for an unset property; treat that as absent. */
	private static String optional(StringProperties properties, String key) {
		String value = properties.getProperty(key);
		return value == null || value.isBlank() ? null : value;
	}

	@Override
	public void load() throws EolModelLoadingException {
		fhirContext = createContext();
		typeResolver = new FhirTypeResolver(fhirContext);
		propertyGetter = new FhirConformancePropertyGetter(fhirContext, this);
		propertySetter = new FhirConformancePropertySetter(fhirContext, this);
		resources.clear();
		resourceSet.clear();
		engine = new ConformanceEngine(fhirContext, useBaseSpec, terminologyServer, baseSpecCacheFolder);
		invalidate();

		if (readSources()) {
			ConformanceLoader loader = new ConformanceLoader(this, fhirContext, this::addLoaded);
			loader.setLenient(lenientDirectoryLoading());
			String directory = sourceDirectory();
			if (directory != null) loader.loadDirectory(resolveSourceDirectory(directory));
			if (packageFile != null) loader.loadPackageFile(resolvePath(packageFile), resolveDependencies);
			if (packageId != null) loader.loadPackage(packageId, packageVersion, resolveDependencies);
			if (packageIds != null) {
				for (String entry : packageIds.split(",")) {
					entry = entry.trim();
					if (entry.isEmpty()) continue;
					int hash = entry.indexOf('#');
					loader.loadPackage(hash < 0 ? entry : entry.substring(0, hash),
						hash < 0 ? null : entry.substring(hash + 1), resolveDependencies);
				}
			}
		}
		if (generateSnapshots) generateMissingSnapshots();
	}

	/** Generates the snapshot of every loaded StructureDefinition that has none; fails the load on the first that cannot. */
	private void generateMissingSnapshots() throws EolModelLoadingException {
		for (IBaseResource resource : new ArrayList<>(resources)) {
			if (!isStructureDefinition(resource)) continue;
			try {
				snapshot(resource);
			} catch (ConformanceEngineException e) {
				throw new EolModelLoadingException(e, this);
			}
		}
	}

	private static boolean isStructureDefinition(Object o) {
		return o instanceof org.hl7.fhir.r4.model.StructureDefinition || o instanceof org.hl7.fhir.r5.model.StructureDefinition;
	}

	private FhirContext createContext() throws EolModelLoadingException {
		if ("R4".equalsIgnoreCase(fhirVersion)) return FhirContext.forR4Cached();
		if ("R5".equalsIgnoreCase(fhirVersion)) return FhirContext.forR5Cached();
		throw new EolModelLoadingException(new IllegalArgumentException(
			"Unsupported fhirVersion '" + fhirVersion + "': expected R4 or R5"), this);
	}

	/**
	 * Specialisation hook: the directory to read, from the configured one. The default resolves a relative
	 * path against the model's base path (that of the Ant task or launch configuration), as for any
	 * Epsilon model; a specialisation that has always used the path as given (relative to the working
	 * directory, like it writes it) overrides this.
	 */
	protected String resolveSourceDirectory(String directory) {
		return resolvePath(directory);
	}

	private String resolvePath(String path) {
		if (resolver == null || new File(path).isAbsolute()) return path;
		return resolver.resolve(path);
	}

	/**
	 * Specialisation hook: whether {@code load()} reads any source at all. A specialisation that is
	 * configured to start empty (an ETL target) returns false; the default is true.
	 */
	protected boolean readSources() { return true; }

	/** Specialisation hook: the directory {@code load()} reads; the default is {@code conformanceDirectory}. */
	protected String sourceDirectory() { return conformanceDirectory; }

	/**
	 * Specialisation hook: whether a missing, unreadable or unparseable file in the source directory is
	 * skipped silently instead of failing the load. Default false (loading fails loudly).
	 */
	protected boolean lenientDirectoryLoading() { return false; }

	/** Specialisation hook: whether a resource read from a source enters the model; the default accepts all. */
	protected boolean accept(IBaseResource resource) { return true; }

	/**
	 * Specialisation hook: whether this model is where {@link ConformanceAuthoring} creates new
	 * profiles and value sets when a script has several models (the first such model of the module
	 * is used). A specialisation for another kind of definition returns false.
	 */
	public boolean isDefaultAuthoringTarget() { return true; }

	/**
	 * Specialisation hook: whether an authoring operation that adds an element to {@code definition}
	 * ({@code sd.addElement(path)}, {@code element.addElement(name)}) edits its differential (true) or its
	 * snapshot (false). {@code target} is the element the operation was called on, or null when it was called on
	 * the definition. The default is the differential for a definition and, for an element, the list the element is in.
	 * A new element goes into the differential of a definition that has a snapshot only if the operation marks that
	 * snapshot stale, which {@link ConformanceAuthoring} does.
	 */
	public boolean editsDifferential(IBaseResource definition, IBase target) {
		if (target == null) return true;
		for (IBase e : ConformanceElements.elementList(definition, true)) if (e == target) return true;
		return false;
	}

	/**
	 * Specialisation hook: whether the tree of elements ({@code children}, {@code parent}, roots) is read from the
	 * paths when an element's id is not its path (true), or from the ids, as design D4 of the conformance model has
	 * it (false, the default). The logical-model driver follows paths: its elements are navigated by their dot-paths.
	 */
	protected boolean treeFollowsPaths() { return false; }

	/** Returned by {@link #computedProperty} for "not a computed property of that object". */
	protected static final Object UNHANDLED = new Object();

	/**
	 * Specialisation hook, asked by the property getter before the HAPI object is read: the value of a
	 * property that a specialisation computes (such as an alias), or {@link #UNHANDLED} to let the HAPI
	 * property be read as usual.
	 */
	protected Object computedProperty(Object object, String property) { return UNHANDLED; }

	/**
	 * Specialisation hook, asked by the property setter before the HAPI object is changed: assigns a
	 * property that a specialisation computes and returns true, or returns false to let the HAPI
	 * property be set as usual.
	 */
	protected boolean assignComputed(Object object, String property, Object value) { return false; }

	private void addLoaded(IBaseResource resource) {
		if (accept(resource)) add(resource);
	}

	private void add(IBaseResource resource) {
		resources.add(resource);
		resourceSet.add(resource);
		invalidate();
	}

	/**
	 * Drops everything derived from the resources (canonical index, element index). The model
	 * does this itself on creation/deletion and on every property assignment made through
	 * Epsilon; call it after changing the resources directly through the HAPI API.
	 */
	public void invalidate() {
		canonicalIndex = null;
		elementIndex = null;
		generation++;
	}

	@Override
	public boolean store(String location) { return false; }

	@Override
	public boolean store() { return false; }

	@Override
	public void dispose() {
		super.dispose();
		resources.clear();
		resourceSet.clear();
		invalidate();
	}

	// ---- queries ----

	/** The loaded resources (not the elements; use {@code ElementDefinition} to reach those). */
	@Override
	public Collection<?> allContents() { return Collections.unmodifiableList(resources); }

	@Override
	public Collection<?> getAllOfType(String type) throws EolModelElementTypeNotFoundException {
		if (TYPE_PROFILE.equals(type)) return profiles();
		if (ELEMENT_TYPES.contains(type)) return new ArrayList<>(elements(true).all);
		checkType(type);
		return resources.stream().filter(r -> typeResolver.isTypeOf(r, type)).collect(Collectors.toList());
	}

	@Override
	public Collection<?> getAllOfKind(String type) throws EolModelElementTypeNotFoundException {
		if (TYPE_PROFILE.equals(type)) return profiles();
		if (ELEMENT_TYPES.contains(type)) return new ArrayList<>(elements(true).all);
		checkType(type);
		return resources.stream().filter(r -> typeResolver.isKindOf(r, type)).collect(Collectors.toList());
	}

	private void checkType(String type) throws EolModelElementTypeNotFoundException {
		if (!typeResolver.hasType(type)) throw new EolModelElementTypeNotFoundException(getName(), type);
	}

	private List<IBaseResource> profiles() {
		return resources.stream().filter(this::isProfile).collect(Collectors.toList());
	}

	private boolean isProfile(Object o) {
		if (o instanceof org.hl7.fhir.r4.model.StructureDefinition sd) {
			return sd.getDerivation() == org.hl7.fhir.r4.model.StructureDefinition.TypeDerivationRule.CONSTRAINT;
		}
		if (o instanceof org.hl7.fhir.r5.model.StructureDefinition sd) {
			return sd.getDerivation() == org.hl7.fhir.r5.model.StructureDefinition.TypeDerivationRule.CONSTRAINT;
		}
		return false;
	}

	@Override
	public String getTypeNameOf(Object instance) { return typeResolver.getTypeNameOf(instance); }

	@Override
	public boolean isOfType(Object instance, String type) throws EolModelElementTypeNotFoundException {
		if (TYPE_PROFILE.equals(type)) return isProfile(instance);
		if (ELEMENT_TYPES.contains(type)) return ConformanceElements.isElementDefinition(instance);
		return typeResolver.isTypeOf(instance, type);
	}

	@Override
	public boolean isOfKind(Object instance, String type) throws EolModelElementTypeNotFoundException {
		if (TYPE_PROFILE.equals(type)) return isProfile(instance);
		if (ELEMENT_TYPES.contains(type)) return ConformanceElements.isElementDefinition(instance);
		return typeResolver.isKindOf(instance, type);
	}

	@Override
	public boolean hasType(String type) {
		return TYPE_PROFILE.equals(type) || ELEMENT_TYPES.contains(type) || typeResolver.hasType(type);
	}

	@Override
	public boolean owns(Object instance) {
		if (instance instanceof IBaseResource r) return resourceSet.contains(r);
		if (instance instanceof IBase b && ConformanceElements.isElementDefinition(b)) return ownerOf(b) != null;
		return false;
	}

	// ---- instances ----

	@Override
	public Object createInstance(String type) throws EolModelElementTypeNotFoundException, EolNotInstantiableModelElementTypeException {
		if (ELEMENT_TYPES.contains(type)) throw new EolNotInstantiableModelElementTypeException(getName(), type);
		boolean profile = TYPE_PROFILE.equals(type);
		Class<?> clazz = typeResolver.resolveElementClass(profile ? "StructureDefinition" : type);
		if (clazz == null) throw new EolModelElementTypeNotFoundException(getName(), type);
		try {
			if (IBaseResource.class.isAssignableFrom(clazz)) {
				IBaseResource resource = (IBaseResource) clazz.getDeclaredConstructor().newInstance();
				if (resource instanceof org.hl7.fhir.r4.model.StructureDefinition sd && profile) {
					sd.setDerivation(org.hl7.fhir.r4.model.StructureDefinition.TypeDerivationRule.CONSTRAINT);
				} else if (resource instanceof org.hl7.fhir.r5.model.StructureDefinition sd && profile) {
					sd.setDerivation(org.hl7.fhir.r5.model.StructureDefinition.TypeDerivationRule.CONSTRAINT);
				}
				add(resource);
				return resource;
			}
			// Datatypes and BackboneElements: constructed via their runtime definition, not added to the model.
			BaseRuntimeElementDefinition<?> def = fhirContext.getElementDefinition(clazz.asSubclass(IBase.class));
			return def.newInstance();
		} catch (Exception e) {
			throw new EolNotInstantiableModelElementTypeException(getName(), type);
		}
	}

	@Override
	public void deleteElement(Object instance) throws EolRuntimeException {
		if (instance instanceof IBaseResource r) {
			if (resourceSet.remove(r)) {
				resources.removeIf(x -> x == r);
				invalidate();
			}
		} else if (instance instanceof IBase b && ConformanceElements.isElementDefinition(b)) {
			ConformanceElements.Owner owner = ownerOf(b);
			if (owner != null && ConformanceElements.removeFromDefinition(owner, b)) invalidate();
		}
	}

	/** The element with the logical id of a resource, or else the resource with that canonical URL. */
	@Override
	public Object getElementById(String id) {
		for (IBaseResource r : resources) {
			if (r.getIdElement().hasIdPart() && r.getIdElement().getIdPart().equals(id)) return r;
		}
		return resolve(id);
	}

	@Override
	public String getElementId(Object instance) {
		return instance instanceof IBaseResource r && r.getIdElement().hasIdPart() ? r.getIdElement().getIdPart() : null;
	}

	@Override
	public void setElementId(Object instance, String newId) {
		if (instance instanceof IBaseResource r) r.setId(newId);
	}

	@Override
	public boolean isInstantiable(String type) {
		if (ELEMENT_TYPES.contains(type)) return false;
		return (TYPE_PROFILE.equals(type) ? typeResolver.resolveElementClass("StructureDefinition") : typeResolver.resolveElementClass(type)) != null;
	}

	@Override
	public Object getEnumerationValue(String enumeration, String label) throws EolEnumerationValueNotFoundException {
		throw new EolEnumerationValueNotFoundException(enumeration, label, getName());
	}

	@Override public IPropertyGetter getPropertyGetter() { return propertyGetter; }
	@Override public IPropertySetter getPropertySetter() { return propertySetter; }

	// ---- canonical resolution ----

	/**
	 * Resolves a canonical URL (optionally {@code url|version}) against the loaded resources.
	 *
	 * @return the loaded resource, or null if none has that URL (never throws for unresolved references)
	 */
	public IBaseResource resolve(String canonical) {
		if (canonical == null || canonical.isEmpty()) return null;
		return canonicalIndex().get(canonical);
	}

	/** As {@link #resolve(String)}, for a HAPI primitive ({@code canonical}, {@code uri}) or a String. */
	public IBaseResource resolve(Object value) {
		if (value instanceof IPrimitiveType<?> p) return resolve(p.getValueAsString());
		return value instanceof String s ? resolve(s) : null;
	}

	private Map<String, IBaseResource> canonicalIndex() {
		Map<String, IBaseResource> index = canonicalIndex;
		if (index == null) {
			index = new LinkedHashMap<>();
			FhirTerser terser = fhirContext.newTerser();
			for (IBaseResource resource : resources) {
				String url = primitive(terser, resource, "url");
				if (url == null || url.isEmpty()) continue;
				index.put(url, resource); // the later of several loaded versions wins for the bare URL
				String version = primitive(terser, resource, "version");
				if (version != null && !version.isEmpty()) index.put(url + "|" + version, resource);
			}
			canonicalIndex = index;
		}
		return index;
	}

	private static String primitive(FhirTerser terser, IBaseResource resource, String path) {
		try {
			IPrimitiveType<?> value = terser.getSingleValueOrNull(resource, path, IPrimitiveType.class);
			return value == null ? null : value.getValueAsString();
		} catch (Exception e) {
			return null; // resource type without that element
		}
	}

	// ---- elements ----

	private ConformanceElements.Index elements(boolean refresh) {
		if (refresh || elementIndex == null) elementIndex = ConformanceElements.build(resources, fhirContext, treeFollowsPaths());
		return elementIndex;
	}

	private ConformanceElements.Owner ownerOf(IBase element) {
		ConformanceElements.Owner owner = elements(false).owners.get(element);
		if (owner == null || !owner.contains(element)) owner = elements(true).owners.get(element); // structure may have changed
		return owner;
	}

	/** The StructureDefinition an element belongs to, or null if the model does not own the element. */
	public IBaseResource definitionOf(Object element) {
		if (!(element instanceof IBase b) || !ConformanceElements.isElementDefinition(b)) return null;
		ConformanceElements.Owner owner = ownerOf(b);
		return owner == null ? null : owner.definition;
	}

	/**
	 * Records that the differential of a definition that has a snapshot was edited (by an
	 * authoring operation), so that the next {@link #snapshot} regenerates it instead of
	 * returning the out-of-date one. A definition without a snapshot needs no mark.
	 */
	public void markSnapshotStale(IBaseResource definition) {
		if (isStructureDefinition(definition) && ConformanceEngine.hasSnapshot(definition)) staleSnapshots.add(definition);
	}

	/** Whether the definition's snapshot is marked out of date by {@link #markSnapshotStale}. */
	public boolean isSnapshotStale(IBaseResource definition) {
		return staleSnapshots.contains(definition);
	}

	/** The elements directly below an element (computed from ids/paths; see {@link ConformanceElements}). */
	public List<IBase> childrenOf(Object element) {
		if (!(element instanceof IBase b) || !ConformanceElements.isElementDefinition(b)) return new ArrayList<>();
		ConformanceElements.Owner owner = ownerOf(b);
		return owner == null ? new ArrayList<>() : owner.tree().childrenOf(b);
	}

	/**
	 * The root elements of a StructureDefinition: the elements of its tree (snapshot, or differential
	 * without a snapshot) that have no parent, in document order. There may be several.
	 */
	public List<IBase> rootsOf(IBaseResource definition) {
		List<IBase> roots = new ArrayList<>();
		if (!isStructureDefinition(definition)) return roots;
		SdAccess access = SdAccess.forObject(definition);
		List<IBase> list = access.elements(definition, false);
		if (list.isEmpty()) list = access.elements(definition, true);
		for (IBase element : new ArrayList<>(list)) {
			if (parentOf(element) == null) roots.add(element);
		}
		return roots;
	}

	/** The parent element, or null for roots and elements not owned by the model. */
	public IBase parentOf(Object element) {
		if (!(element instanceof IBase b) || !ConformanceElements.isElementDefinition(b)) return null;
		ConformanceElements.Owner owner = ownerOf(b);
		return owner == null ? null : owner.tree().parentOf(b);
	}

	/** Called by the property setter: ids, paths and URLs may have changed. */
	void changed() {
		generation++;
		canonicalIndex = null;
		if (elementIndex != null) elementIndex.invalidateTrees();
	}

	// ---- snapshots and terminology ----

	/**
	 * The validation-support chain (loaded resources, base specification, snapshot generation,
	 * terminology), built on first use. Later stages (validation, FHIRPath) run on it.
	 */
	public ValidationSupportChain getValidationSupport() {
		try (BundleClassLoaderScope scope = BundleClassLoaderScope.enter()) {
			return engine.chain(resources, generation);
		}
	}

	/**
	 * The snapshot of a StructureDefinition, generated on first use and stored on the
	 * definition; an existing snapshot is not regenerated, unless the definition's differential
	 * was edited by an authoring operation since (then the snapshot is regenerated from the
	 * differential). Snapshots of other definitions derived from an edited one are not refreshed.
	 *
	 * @return the definition's snapshot component (HAPI {@code StructureDefinitionSnapshotComponent})
	 * @throws ConformanceEngineException if it cannot be generated, naming the missing base; the
	 *         definition is then left unchanged
	 */
	public IBase snapshot(IBaseResource definition) {
		if (!isStructureDefinition(definition)) {
			throw new ConformanceEngineException("snapshot() needs a StructureDefinition, not " + definition);
		}
		try (BundleClassLoaderScope scope = BundleClassLoaderScope.enter()) {
			if (engine.ensureSnapshot(definition, resources, generation, staleSnapshots)) {
				elementIndex = null; // the snapshot elements replace the differential ones in the element index
			}
		}
		return definition instanceof org.hl7.fhir.r4.model.StructureDefinition sd ? sd.getSnapshot()
			: ((org.hl7.fhir.r5.model.StructureDefinition) definition).getSnapshot();
	}

	/**
	 * The concepts of the value set's expansion (HAPI {@code ValueSetExpansionContainsComponent}s,
	 * flattened).
	 *
	 * @throws NotExpandableException if the value set needs a CodeSystem or ValueSet that is not
	 *         loaded and no terminology server is configured
	 */
	public List<IBase> expand(IBaseResource valueSet) {
		try (BundleClassLoaderScope scope = BundleClassLoaderScope.enter()) {
			return engine.expand(valueSet, resources, generation);
		}
	}

	/** Whether the code is in the value set; fails like {@link #expand(IBaseResource)}. */
	public boolean contains(IBaseResource valueSet, String system, String code) {
		try (BundleClassLoaderScope scope = BundleClassLoaderScope.enter()) {
			return engine.contains(valueSet, system, code, resources, generation);
		}
	}

	/**
	 * Validates a resource with the FHIR library's validator over this model's chain: against the
	 * profiles in its {@code meta.profile} and, if {@code profileUrl} is not null, that profile too.
	 * The snapshots the profiles need are generated first (a profile named here that cannot be
	 * snapshotted is an error naming what is missing, and so is one that is not loaded at all,
	 * including a versioned canonical {@code url|version} no loaded definition has).
	 */
	public List<Issue> validate(IBaseResource resource, String profileUrl) {
		List<String> profiles = new ArrayList<>();
		if (profileUrl != null) profiles.add(profileUrl);
		for (IPrimitiveType<?> p : fhirContext.newTerser().getValues(resource, "meta.profile", IPrimitiveType.class)) {
			if (p.getValueAsString() != null) profiles.add(p.getValueAsString());
		}
		for (String url : profiles) {
			// a loaded profile that has only a differential (or a stale snapshot) is snapshotted first: validation is against the snapshot
			IBaseResource profile = resolve(url);
			if (profile != null && isStructureDefinition(profile)) snapshot(profile);
		}
		// The validator snapshots every loaded definition it lists that has none, in place, and does it from the
		// differential as written (out-of-order authored differentials lose their constraints that way, and the
		// result then counts as an existing snapshot). So every other loaded one gets ours first; one that cannot
		// be snapshotted is left to the validator, which reports it.
		for (IBaseResource candidate : new ArrayList<>(resources)) {
			if (!isStructureDefinition(candidate)) continue;
			try {
				snapshot(candidate);
			} catch (ConformanceEngineException e) {
				// reported by the validator when something validates against it
			}
		}
		try (BundleClassLoaderScope scope = BundleClassLoaderScope.enter()) {
			return engine.validate(resource, profileUrl, resources, generation);
		}
	}

	/** Evaluates a FHIRPath expression on a resource or element; the results are HAPI values. */
	public List<IBase> evaluate(IBase target, String expression) {
		try (BundleClassLoaderScope scope = BundleClassLoaderScope.enter()) {
			return engine.evaluate(target, expression, resources, generation);
		}
	}

	/** For tests: whether the chain has been built, and how often it and the base specification were. */
	boolean isEngineBuilt() { return engine != null && engine.isBuilt(); }
	int chainBuilds() { return engine.chainBuilds(); }
	int baseSpecLoads() { return engine.baseSpecLoads(); }
	void setBaseSpecCacheFolder(String folder) { this.baseSpecCacheFolder = folder; }

	// ---- accessors ----

	public FhirContext getFhirContext() { return fhirContext; }
	public FhirTypeResolver getTypeResolver() { return typeResolver; }
	public String getConformanceDirectory() { return conformanceDirectory; }
	public void setConformanceDirectory(String dir) { this.conformanceDirectory = dir; }
	public String getFhirVersion() { return fhirVersion; }
	public void setFhirVersion(String version) { this.fhirVersion = version; }
	public String getPackageFile() { return packageFile; }
	public void setPackageFile(String file) { this.packageFile = file; }
	public String getPackageId() { return packageId; }
	public void setPackageId(String id) { this.packageId = id; }
	public String getPackageVersion() { return packageVersion; }
	public void setPackageVersion(String version) { this.packageVersion = version; }
	public String getPackageIds() { return packageIds; }
	public void setPackageIds(String ids) { this.packageIds = ids; }
	public boolean isResolveDependencies() { return resolveDependencies; }
	public void setResolveDependencies(boolean resolve) { this.resolveDependencies = resolve; }
	public boolean isUseBaseSpec() { return useBaseSpec; }
	public void setUseBaseSpec(boolean use) { this.useBaseSpec = use; }
	public boolean isGenerateSnapshots() { return generateSnapshots; }
	public void setGenerateSnapshots(boolean generate) { this.generateSnapshots = generate; }
	public String getTerminologyServer() { return terminologyServer; }
	public void setTerminologyServer(String url) { this.terminologyServer = url == null || url.isBlank() ? null : url; }
}
