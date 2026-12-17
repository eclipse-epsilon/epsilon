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

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.hl7.fhir.common.hapi.validation.support.CommonCodeSystemsTerminologyService;
import org.hl7.fhir.common.hapi.validation.support.InMemoryTerminologyServerValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.PrePopulatedValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.RemoteTerminologyServiceValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.SnapshotGeneratingValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.ValidationSupportChain;
import org.hl7.fhir.common.hapi.validation.validator.FhirInstanceValidator;
import org.hl7.fhir.common.hapi.validation.validator.ProfileKnowledgeWorkerR5;
import org.hl7.fhir.common.hapi.validation.validator.VersionSpecificWorkerContextWrapper;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.instance.model.api.IPrimitiveType;
import org.hl7.fhir.r5.conformance.profile.ProfileUtilities;
import org.hl7.fhir.r5.context.IWorkerContext;
import org.hl7.fhir.utilities.npm.FilesystemPackageCacheManager;
import org.hl7.fhir.utilities.npm.NpmPackage;
import org.hl7.fhir.utilities.validation.ValidationMessage;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.FhirVersionEnum;
import ca.uhn.fhir.context.support.ConceptValidationOptions;
import ca.uhn.fhir.context.support.IValidationSupport;
import ca.uhn.fhir.context.support.ValidationSupportContext;
import ca.uhn.fhir.context.support.ValueSetExpansionOptions;
import ca.uhn.fhir.fhirpath.IFhirPath;
import ca.uhn.fhir.util.FhirTerser;
import ca.uhn.fhir.validation.FhirValidator;
import ca.uhn.fhir.validation.SingleValidationMessage;
import ca.uhn.fhir.validation.ValidationOptions;
import ca.uhn.fhir.validation.ValidationResult;

/**
 * The validation-support chain of one {@link FhirConformanceModel} and the snapshot and
 * terminology operations built on it (design D5, D6):
 * <pre>
 * pre-populated (the model's resources) -&gt; base specification -&gt; snapshot generation
 *   -&gt; [remote terminology server] -&gt; in-memory terminology -&gt; common code systems
 * </pre>
 * The chain is built lazily on first use and rebuilt when the model's resources changed; the
 * base specification layer (read from the FHIR package cache, seconds of work) is kept across
 * rebuilds. Nothing here touches the network unless a terminology server is configured.
 *
 * <h2>Why it exists</h2>
 * Snapshots, ValueSet expansion, validation and FHIRPath all need HAPI's
 * {@code ValidationSupportChain}, and building it reads the FHIR core package (seconds of work).
 * Keeping all of that on one object that is created at load but built only on demand means that
 * loading, queries and {@code resolve()} stay cheap. The owning {@link FhirConformanceModel}
 * creates one engine per {@code load()} and passes its resource list and generation counter into
 * every call; the engine never owns resources.
 *
 * <h2>Invariants</h2>
 * <ul>
 *   <li><b>Staleness</b> is decided by comparing the caller's generation with the one the chain
 *       was built for. Only the base specification layer survives a rebuild.</li>
 *   <li><b>Shield copies.</b> A loaded StructureDefinition without a snapshot is registered in the
 *       chain as a copy, because HAPI's validator would otherwise generate a snapshot in place
 *       from the differential as written, which is wrong for an authored (call-ordered)
 *       differential and would then look like an existing snapshot on the model's own object.
 *       Only {@code ensureSnapshot} snapshots the originals, and copies the result into the shield.</li>
 *   <li><b>Cached conversions</b> the validator keeps on the resource itself are dropped when a
 *       resource is (re)registered or snapshotted, so validation never sees a stale one.</li>
 *   <li><b>Threads.</b> {@code chain}, {@code ensureSnapshot}, {@code validate} and
 *       {@code evaluate} are {@code synchronized} on the engine; {@code expand} and
 *       {@code contains} obtain the chain that way and then run on it without the lock.</li>
 * </ul>
 *
 * <h2>What it deliberately does not do</h2>
 * It does not download the core package (it reads the package cache and fails naming the package
 * if it is absent), does not follow a missing base or CodeSystem silently (it raises
 * {@link ConformanceEngineException} / {@link NotExpandableException}), never expands an
 * unexpandable ValueSet to an empty set, and never regenerates a snapshot that is present and current (a snapshot marked stale after an
 * authoring edit is regenerated from scratch). It is
 * package-private: scripts reach it only through {@link FhirConformanceModel} and the contributors.
 *
 * <p>Further reading in the repository: {@code docs/views/process-view.md}, sections 2 to 6.
 */
final class ConformanceEngine {

	private final FhirContext context;
	private final boolean useBaseSpec;
	private final String terminologyServer;
	private final String cacheFolder;

	/**
	 * Loaded StructureDefinitions that had no snapshot when the chain was built, and the copies of
	 * them the chain serves instead (original to copy, and back). The validator's worker context
	 * generates the snapshot of a snapshotless definition it meets, in place, from the differential
	 * as written; an authored differential is in call order, not base order, so that snapshot is
	 * wrong, and on the model's own object it would count as an existing snapshot from then on.
	 * The originals are only ever snapshotted by {@link #ensureSnapshot}, which copies the result
	 * into the copy.
	 */
	private final Map<IBaseResource, IBaseResource> shields = new IdentityHashMap<>();
	private final Map<IBaseResource, IBaseResource> shielded = new IdentityHashMap<>();

	private PrePopulatedValidationSupport baseSpec;
	private int baseSpecLoads;
	private ValidationSupportChain chain;
	private int chainGeneration = -1;
	private int chainBuilds;
	private FhirValidator validator;
	private ValidationSupportChain validatorChain;
	private IFhirPath fhirPath;
	private ValidationSupportChain fhirPathChain;
	private FhirContext pathContext;

	/**
	 * @param terminologyServer base URL of a remote terminology server, or null for offline
	 * @param cacheFolder the FHIR package cache to read the core package from; null for the default
	 */
	ConformanceEngine(FhirContext context, boolean useBaseSpec, String terminologyServer, String cacheFolder) {
		this.context = context;
		this.useBaseSpec = useBaseSpec;
		this.terminologyServer = terminologyServer;
		this.cacheFolder = cacheFolder;
	}

	/**
	 * The user-data key under which the validator's worker context caches the R5 conversion of a
	 * resource <em>on the resource itself</em>; read once from its private constant, null if that
	 * cannot be done.
	 */
	private static final String CONVERSION_KEY = conversionKey();

	private static String conversionKey() {
		try {
			java.lang.reflect.Field field = VersionSpecificWorkerContextWrapper.class.getDeclaredField("CANONICAL_USERDATA_KEY");
			field.setAccessible(true);
			return (String) field.get(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/**
	 * Drops the validator's cached conversion of a resource. The cache is filled the first time the
	 * resource is fetched through the validator's worker context and is never refreshed, so a
	 * conversion taken when a StructureDefinition had no snapshot (or an older differential) would
	 * keep a validation against it from ever seeing the snapshot generated or the edit made since.
	 */
	private static void forgetConversion(IBaseResource resource) {
		if (CONVERSION_KEY != null) resource.setUserData(CONVERSION_KEY, null);
	}

	boolean isBuilt() { return chain != null; }
	int chainBuilds() { return chainBuilds; }
	int baseSpecLoads() { return baseSpecLoads; }

	// ---- the chain ----

	/**
	 * The chain for the given state of the model: built on first use, rebuilt when the
	 * generation (a counter of changes to the model's resources) moved on.
	 */
	synchronized ValidationSupportChain chain(List<IBaseResource> resources, int generation) {
		if (chain != null && chainGeneration == generation) return chain;
		FhirTerser terser = context.newTerser();
		shields.clear();
		shielded.clear();
		PrePopulatedValidationSupport loaded = new PrePopulatedValidationSupport(context);
		boolean hasCore = false;
		for (IBaseResource resource : resources) {
			forgetConversion(resource); // the resources may have changed since they were last converted
			String type = context.getResourceType(resource);
			if (type.equals("ImplementationGuide")) {
				hasCore |= coreId().equals(primitive(terser, resource, "packageId"));
				continue;
			}
			if (!SUPPORTED.contains(type)) continue;
			String url = primitive(terser, resource, "url");
			if (url == null || url.isEmpty()) continue; // not addressable yet
			if (type.equals("StructureDefinition") && !hasSnapshot(resource)) {
				IBaseResource shield = copy(resource);
				shields.put(resource, shield);
				shielded.put(shield, resource);
				loaded.addResource(shield);
			} else {
				loaded.addResource(resource);
			}
		}
		List<IValidationSupport> layers = new ArrayList<>();
		layers.add(loaded);
		if (useBaseSpec && !hasCore) layers.add(baseSpec()); // a loaded core package already is the base
		layers.add(new SnapshotGeneratingValidationSupport(context));
		if (terminologyServer != null) layers.add(new RemoteTerminologyServiceValidationSupport(context, terminologyServer));
		layers.add(new InMemoryTerminologyServerValidationSupport(context));
		layers.add(new CommonCodeSystemsTerminologyService(context));
		chain = new ValidationSupportChain(layers);
		chainGeneration = generation;
		chainBuilds++;
		return chain;
	}

	private static final Set<String> SUPPORTED = Set.of("StructureDefinition", "ValueSet", "CodeSystem", "SearchParameter");

	private String coreId() {
		return context.getVersion().getVersion() == FhirVersionEnum.R5 ? "hl7.fhir.r5.core" : "hl7.fhir.r4.core";
	}

	private String coreVersion() {
		return context.getVersion().getVersion() == FhirVersionEnum.R5 ? "5.0.0" : "4.0.1";
	}

	/**
	 * The base specification (StructureDefinitions, ValueSets and CodeSystems of the core
	 * package) read from the FHIR package cache. {@code DefaultProfileValidationSupport} is not
	 * an option: it needs the hapi-fhir-validation-resources jars, which are not vendored.
	 */
	private PrePopulatedValidationSupport baseSpec() {
		if (baseSpec != null) return baseSpec;
		String id = coreId();
		String version = coreVersion();
		NpmPackage pkg;
		try {
			FilesystemPackageCacheManager.Builder builder = new FilesystemPackageCacheManager.Builder();
			if (cacheFolder != null) builder.withCacheFolder(cacheFolder);
			pkg = builder.build().loadPackageFromCacheOnly(id, version);
		} catch (IOException | RuntimeException e) {
			throw new ConformanceEngineException("Cannot read FHIR core package " + id + "#" + version
				+ " from the FHIR package cache: " + e.getMessage(), e);
		}
		if (pkg == null) {
			throw new ConformanceEngineException("useBaseSpec=true needs the FHIR core package " + id + "#" + version
				+ " in the FHIR package cache (" + (cacheFolder != null ? cacheFolder : "~/.fhir/packages")
				+ "), which does not contain it: add it to the cache or set useBaseSpec=false");
		}
		PrePopulatedValidationSupport support = new PrePopulatedValidationSupport(context);
		try {
			for (String name : pkg.list("package")) {
				if (!name.endsWith(".json")) continue;
				if (!(name.startsWith("StructureDefinition-") || name.startsWith("ValueSet-") || name.startsWith("CodeSystem-"))) continue;
				IBaseResource resource;
				try (InputStream in = pkg.load("package", name)) {
					resource = context.newJsonParser().parseResource(in);
				}
				// the validator's check that a StructureDefinition's type is a FHIR type ("The type Patient is not
				// legal ...") looks at the definitions' source package; HAPI reads it from this user data
				resource.setUserData(ca.uhn.fhir.context.support.DefaultProfileValidationSupport.SOURCE_PACKAGE_ID, id);
				support.addResource(resource);
			}
		} catch (IOException | RuntimeException e) {
			throw new ConformanceEngineException("Cannot read FHIR core package " + id + "#" + version + ": " + e.getMessage(), e);
		}
		baseSpecLoads++;
		baseSpec = support;
		return support;
	}

	// ---- snapshots ----

	static boolean hasSnapshot(IBaseResource definition) {
		if (definition instanceof org.hl7.fhir.r4.model.StructureDefinition sd) return sd.hasSnapshot() && !sd.getSnapshot().getElement().isEmpty();
		if (definition instanceof org.hl7.fhir.r5.model.StructureDefinition sd) return sd.hasSnapshot() && !sd.getSnapshot().getElement().isEmpty();
		throw new ConformanceEngineException("Not a StructureDefinition: " + definition);
	}

	/**
	 * Generates the snapshot of a StructureDefinition that has none, or whose snapshot is stale
	 * (its differential was edited after the snapshot was taken, see
	 * {@link FhirConformanceModel#markSnapshotStale}), and stores it on the definition; any other
	 * definition is left alone. The definition is only touched when generation succeeds (no
	 * partial snapshot); the definition leaves {@code stale} once it has a fresh snapshot.
	 *
	 * @return true if a snapshot was generated
	 */
	synchronized boolean ensureSnapshot(IBaseResource definition, List<IBaseResource> resources, int generation, Set<IBaseResource> stale) {
		if (hasSnapshot(definition) && !stale.contains(definition)) return false; // nothing to generate: no chain needed
		return ensureSnapshot(definition, chain(resources, generation), Collections.newSetFromMap(new IdentityHashMap<>()), stale);
	}

	private boolean ensureSnapshot(IBaseResource definition, ValidationSupportChain support, Set<IBaseResource> inProgress, Set<IBaseResource> stale) {
		if (hasSnapshot(definition) && !stale.contains(definition)) return false;
		FhirTerser terser = context.newTerser();
		String url = primitive(terser, definition, "url");
		String base = primitive(terser, definition, "baseDefinition");
		String label = url != null ? url : "StructureDefinition " + definition.getIdElement().getIdPart();
		if (base == null || base.isEmpty()) {
			throw new ConformanceEngineException("Cannot generate a snapshot for " + label + ": it has no baseDefinition");
		}
		IBaseResource baseDefinition = support.fetchStructureDefinition(base);
		if (shielded.containsKey(baseDefinition)) baseDefinition = shielded.get(baseDefinition); // the loaded definition, not its copy
		if (baseDefinition == null) {
			throw new ConformanceEngineException("Cannot generate a snapshot for " + label + ": base definition " + base
				+ " is not loaded" + (useBaseSpec ? "" : " (useBaseSpec=false, so the base specification is not available)"));
		}
		if (!inProgress.add(definition)) {
			throw new ConformanceEngineException("Cannot generate a snapshot for " + label + ": its baseDefinition chain is circular");
		}
		try {
			// The generator fills in the snapshot of a definition it fetches from the chain in place, so a base
			// without one is generated first, on its own; it keeps that snapshot like any other definition.
			if (!hasSnapshot(baseDefinition) || stale.contains(baseDefinition)) ensureSnapshot(baseDefinition, support, inProgress, stale);
			IBaseResource input = copy(definition);
			clearSnapshot(input); // a stale snapshot is regenerated from scratch
			orderDifferential(input, baseDefinition);
			IBaseResource generated;
			try {
				generated = input instanceof org.hl7.fhir.r5.model.StructureDefinition sd5
					? generateR5(support, sd5, (org.hl7.fhir.r5.model.StructureDefinition) baseDefinition, webUrl(url))
					: support.generateSnapshot(new ValidationSupportContext(support), input, url, webUrl(url), primitive(terser, definition, "name"));
			} catch (RuntimeException e) {
				throw new ConformanceEngineException("Cannot generate a snapshot for " + label + ": " + e.getMessage(), e);
			}
			if (generated == null || !hasSnapshot(generated)) {
				throw new ConformanceEngineException("Cannot generate a snapshot for " + label + ": the snapshot generator returned none");
			}
			// only now, with a complete snapshot in hand, does the definition change
			if (definition instanceof org.hl7.fhir.r4.model.StructureDefinition sd) {
				sd.setSnapshot(((org.hl7.fhir.r4.model.StructureDefinition) generated).getSnapshot());
			} else {
				((org.hl7.fhir.r5.model.StructureDefinition) definition).setSnapshot(((org.hl7.fhir.r5.model.StructureDefinition) generated).getSnapshot());
			}
			orderDifferential(definition, baseDefinition); // the stored differential is in the order the generator needed
			forgetConversion(definition);
			IBaseResource shield = shields.get(definition);
			if (shield != null) {
				clearSnapshot(shield);
				if (shield instanceof org.hl7.fhir.r4.model.StructureDefinition s4) s4.setSnapshot(((org.hl7.fhir.r4.model.StructureDefinition) generated).getSnapshot().copy());
				else ((org.hl7.fhir.r5.model.StructureDefinition) shield).setSnapshot(((org.hl7.fhir.r5.model.StructureDefinition) generated).getSnapshot().copy());
				forgetConversion(shield);
			}
			// the validator keeps converted copies of every definition it has listed; one taken before this
			// snapshot existed must not outlive it
			validator = null;
			stale.remove(definition);
			return true;
		} finally {
			inProgress.remove(definition);
		}
	}

	/**
	 * R5 goes to {@code ProfileUtilities} directly: HAPI's {@code SnapshotGeneratingValidationSupport}
	 * (8.0.0) generates into the R5 object it is given and then clears and refills that object's
	 * snapshot from itself, which leaves the snapshot empty (R4 and the other versions convert, so
	 * they are not affected).
	 */
	private IBaseResource generateR5(ValidationSupportChain support, org.hl7.fhir.r5.model.StructureDefinition input,
			org.hl7.fhir.r5.model.StructureDefinition base, String webUrl) {
		IWorkerContext worker = VersionSpecificWorkerContextWrapper.newVersionSpecificWorkerContextWrapper(support);
		new ProfileUtilities(worker, new ArrayList<ValidationMessage>(), new ProfileKnowledgeWorkerR5(context))
			.generateSnapshot(base, input, input.getUrl(), webUrl, input.getName());
		return input;
	}

	/**
	 * Puts the differential of the copy handed to the snapshot generator into the order of the
	 * base snapshot. {@code ProfileUtilities} matches differential elements against the base in
	 * one forward pass, so an element that comes too early is not matched at all and its
	 * constraints are silently lost (the authoring operations append elements in call order).
	 * An element sorts at the position of the longest of its path prefixes the base has (children
	 * of an unexpanded element, slices and choice-type paths such as {@code valueString} come out
	 * with their parent); the sort is stable, so well-ordered differentials are unchanged.
	 */
	private static void orderDifferential(IBaseResource input, IBaseResource base) {
		if (input instanceof org.hl7.fhir.r4.model.StructureDefinition sd) {
			List<String> paths = new ArrayList<>();
			for (var e : ((org.hl7.fhir.r4.model.StructureDefinition) base).getSnapshot().getElement()) paths.add(e.getPath());
			sd.getDifferential().getElement().sort(java.util.Comparator.comparingInt(e -> basePosition(paths, e.getPath())));
		} else {
			List<String> paths = new ArrayList<>();
			for (var e : ((org.hl7.fhir.r5.model.StructureDefinition) base).getSnapshot().getElement()) paths.add(e.getPath());
			((org.hl7.fhir.r5.model.StructureDefinition) input).getDifferential().getElement()
				.sort(java.util.Comparator.comparingInt(e -> basePosition(paths, e.getPath())));
		}
	}

	private static int basePosition(List<String> basePaths, String path) {
		String candidate = path;
		while (candidate != null && !candidate.isEmpty()) {
			int exact = basePaths.indexOf(candidate);
			if (exact >= 0) return exact;
			// a typed choice path (Observation.valueString) sits where its base element (Observation.value[x]) does
			for (int i = 0; i < basePaths.size(); i++) {
				String p = basePaths.get(i);
				if (p.endsWith("[x]")) {
					String stem = p.substring(0, p.length() - 3);
					if (candidate.length() > stem.length() && candidate.startsWith(stem) && Character.isUpperCase(candidate.charAt(stem.length()))) return i;
				}
			}
			int dot = candidate.lastIndexOf('.');
			candidate = dot < 0 ? null : candidate.substring(0, dot);
		}
		return 0;
	}

	private static void clearSnapshot(IBaseResource definition) {
		if (definition instanceof org.hl7.fhir.r4.model.StructureDefinition sd) sd.setSnapshot(null);
		else ((org.hl7.fhir.r5.model.StructureDefinition) definition).setSnapshot(null);
	}

	private static IBaseResource copy(IBaseResource definition) {
		if (definition instanceof org.hl7.fhir.r4.model.StructureDefinition sd) return sd.copy();
		return ((org.hl7.fhir.r5.model.StructureDefinition) definition).copy();
	}

	private static String webUrl(String url) {
		if (url == null) return "";
		int slash = url.lastIndexOf('/');
		return slash > 0 ? url.substring(0, slash) : url;
	}

	// ---- terminology ----

	/** The concepts of the value set's expansion, flattened; fails if it cannot be expanded here. */
	List<IBase> expand(IBaseResource original, List<IBaseResource> resources, int generation) {
		ValidationSupportChain support = chain(resources, generation);
		IBaseResource valueSet = original;
		IValidationSupport.ValueSetExpansionOutcome outcome;
		try {
			requireExpandable(support, valueSet, new HashSet<>());
			valueSet = withFiltersResolved(support, valueSet);
			outcome = support.expandValueSet(new ValidationSupportContext(support), new ValueSetExpansionOptions(), valueSet);
		} catch (ConformanceEngineException e) {
			throw e;
		} catch (RuntimeException e) { // e.g. the terminology server said no
			throw notExpandable(original, e.getMessage(), null, e);
		}
		if (outcome == null) throw notExpandable(original, "no terminology layer can expand it", null, null);
		if (outcome.getError() != null) throw notExpandable(original, outcome.getError(), null, null);
		FhirTerser terser = context.newTerser();
		List<IBase> concepts = new ArrayList<>();
		collect(terser, terser.getValues(outcome.getValueSet(), "expansion.contains"), concepts);
		return concepts;
	}

	private void collect(FhirTerser terser, List<IBase> contains, List<IBase> into) {
		for (IBase node : contains) {
			if (primitive(terser, node, "code") != null) into.add(node);
			collect(terser, terser.getValues(node, "contains"), into);
		}
	}

	boolean contains(IBaseResource original, String system, String code, List<IBaseResource> resources, int generation) {
		ValidationSupportChain support = chain(resources, generation);
		IBaseResource valueSet = original;
		IValidationSupport.CodeValidationResult result;
		try {
			requireExpandable(support, valueSet, new HashSet<>());
			valueSet = withFiltersResolved(support, valueSet);
			result = support.validateCodeInValueSet(new ValidationSupportContext(support), new ConceptValidationOptions(), system, code, null, valueSet);
		} catch (ConformanceEngineException e) {
			throw e;
		} catch (RuntimeException e) {
			throw notExpandable(original, e.getMessage(), null, e);
		}
		if (result == null) throw notExpandable(original, "no terminology layer can check membership", null, null);
		return result.isOk();
	}

	/**
	 * Offline, a value set is only usable if every CodeSystem it includes without listing the
	 * codes, and every ValueSet it imports, is available. With a terminology server configured
	 * the server is asked instead.
	 */
	private void requireExpandable(ValidationSupportChain support, IBaseResource valueSet, Set<String> visited) {
		if (terminologyServer != null) return;
		FhirTerser terser = context.newTerser();
		String url = primitive(terser, valueSet, "url");
		if (url != null && !visited.add(url)) return;
		ValidationSupportContext vsc = new ValidationSupportContext(support);
		for (String part : new String[] {"compose.include", "compose.exclude"}) {
			boolean include = part.endsWith("include");
			for (IBase element : terser.getValues(valueSet, part)) {
				String system = primitive(terser, element, "system");
				if (system != null && terser.getValues(element, "concept").isEmpty() && !codeSystemAvailable(support, vsc, system)) {
					if (!include && terser.getValues(element, "filter").isEmpty()) continue;
					throw notExpandable(valueSet, "CodeSystem " + system + " is not loaded and no terminologyServer is configured", system, null);
				}
				if (!include) continue;
				for (IBase imported : terser.getValues(element, "valueSet")) {
					String importedUrl = imported instanceof IPrimitiveType<?> p ? p.getValueAsString() : null;
					if (importedUrl == null) continue;
					int bar = importedUrl.indexOf('|');
					String bare = bar < 0 ? importedUrl : importedUrl.substring(0, bar);
					IBaseResource target = support.fetchValueSet(importedUrl);
					if (target == null && bar >= 0) target = support.fetchValueSet(bare);
					if (target == null) {
						throw notExpandable(valueSet, "the imported ValueSet " + importedUrl + " is not loaded and no terminologyServer is configured", bare, null);
					}
					requireExpandable(support, target, visited);
				}
			}
		}
	}

	/**
	 * A CodeSystem that is only a stub ({@code content=not-present}, as SNOMED CT is in the FHIR core
	 * package) is loaded but has no concepts to expand from, so it counts as not available.
	 */
	private boolean codeSystemAvailable(ValidationSupportChain support, ValidationSupportContext vsc, String system) {
		IBaseResource codeSystem = support.fetchCodeSystem(system);
		if (codeSystem != null && "not-present".equals(primitive(context.newTerser(), codeSystem, "content"))) return false;
		return support.isCodeSystemSupported(vsc, system);
	}

	/**
	 * The in-memory terminology layer ignores {@code include.filter} (it expands the whole
	 * CodeSystem), so filters over a CodeSystem that is available here are resolved first: a
	 * copy of the value set with each such filter replaced by the concepts it selects. Supported
	 * are {@code concept is-a} and {@code concept descendent-of} (several filters intersect) over
	 * the nested concepts of the CodeSystem; any other filter over such a CodeSystem is an error,
	 * never a silently wider expansion. Filters over a CodeSystem that is not available stay as
	 * they are: a configured terminology server answers them (offline, {@link #requireExpandable}
	 * has already refused them).
	 */
	private IBaseResource withFiltersResolved(ValidationSupportChain support, IBaseResource valueSet) {
		FhirTerser terser = context.newTerser();
		if (terser.getValues(valueSet, "compose.include.filter").isEmpty() && terser.getValues(valueSet, "compose.exclude.filter").isEmpty()) {
			return valueSet;
		}
		if (valueSet instanceof org.hl7.fhir.r4.model.ValueSet vs) {
			org.hl7.fhir.r4.model.ValueSet copy = vs.copy();
			List<org.hl7.fhir.r4.model.ValueSet.ConceptSetComponent> components = new ArrayList<>(copy.getCompose().getInclude());
			components.addAll(copy.getCompose().getExclude());
			for (var component : components) {
				if (component.getFilter().isEmpty()) continue;
				List<String[]> filters = new ArrayList<>();
				for (var f : component.getFilter()) filters.add(new String[] {f.getProperty(), f.getOp() == null ? null : f.getOp().toCode(), f.getValue()});
				List<String[]> concepts = select(support, valueSet, component.getSystem(), filters);
				if (concepts == null) continue;
				if (concepts.isEmpty()) { // an empty selection must stay empty: a component with neither concepts nor filter means the whole CodeSystem
					copy.getCompose().getInclude().remove(component);
					copy.getCompose().getExclude().remove(component);
					continue;
				}
				component.getFilter().clear();
				for (String[] c : concepts) component.addConcept().setCode(c[0]).setDisplay(c[1]);
			}
			return copy;
		}
		org.hl7.fhir.r5.model.ValueSet copy = ((org.hl7.fhir.r5.model.ValueSet) valueSet).copy();
		List<org.hl7.fhir.r5.model.ValueSet.ConceptSetComponent> components = new ArrayList<>(copy.getCompose().getInclude());
		components.addAll(copy.getCompose().getExclude());
		for (var component : components) {
			if (component.getFilter().isEmpty()) continue;
			List<String[]> filters = new ArrayList<>();
			for (var f : component.getFilter()) filters.add(new String[] {f.getProperty(), f.getOp() == null ? null : f.getOp().toCode(), f.getValue()});
			List<String[]> concepts = select(support, valueSet, component.getSystem(), filters);
			if (concepts == null) continue;
			if (concepts.isEmpty()) { // see the R4 branch
				copy.getCompose().getInclude().remove(component);
				copy.getCompose().getExclude().remove(component);
				continue;
			}
			component.getFilter().clear();
			for (String[] c : concepts) component.addConcept().setCode(c[0]).setDisplay(c[1]);
		}
		return copy;
	}

	/**
	 * The (code, display) pairs of a CodeSystem selected by all the filters ({property, op, value}),
	 * in the CodeSystem's order; null if the CodeSystem is not available here.
	 */
	private List<String[]> select(ValidationSupportChain support, IBaseResource valueSet, String system, List<String[]> filters) {
		IBaseResource codeSystem = system == null ? null : support.fetchCodeSystem(system);
		FhirTerser terser = context.newTerser();
		if (codeSystem == null || "not-present".equals(primitive(terser, codeSystem, "content"))) return null;
		Map<String, String> display = new LinkedHashMap<>();
		Map<String, List<String>> children = new LinkedHashMap<>();
		index(terser, terser.getValues(codeSystem, "concept"), null, display, children);
		Set<String> selected = null;
		for (String[] filter : filters) {
			boolean isA = "is-a".equals(filter[1]);
			if (!"concept".equals(filter[0]) || !(isA || "descendent-of".equals(filter[1]))) {
				throw notExpandable(valueSet, "the filter " + filter[0] + " " + filter[1] + " " + filter[2] + " over CodeSystem " + system
					+ " is not supported offline (only concept is-a and descendent-of)", system, null);
			}
			if (!display.containsKey(filter[2])) {
				throw notExpandable(valueSet, "code " + filter[2] + " of the filter is not in CodeSystem " + system, system, null);
			}
			Set<String> hit = new LinkedHashSet<>();
			if (isA) hit.add(filter[2]);
			descendants(filter[2], children, hit);
			if (selected == null) selected = hit;
			else selected.retainAll(hit);
		}
		List<String[]> concepts = new ArrayList<>();
		for (Map.Entry<String, String> e : display.entrySet()) {
			if (selected.contains(e.getKey())) concepts.add(new String[] {e.getKey(), e.getValue()});
		}
		return concepts;
	}

	private void index(FhirTerser terser, List<IBase> nodes, String parent, Map<String, String> display, Map<String, List<String>> children) {
		for (IBase node : nodes) {
			String code = primitive(terser, node, "code");
			if (code == null) continue;
			display.put(code, primitive(terser, node, "display"));
			if (parent != null) children.computeIfAbsent(parent, k -> new ArrayList<>()).add(code);
			index(terser, terser.getValues(node, "concept"), code, display, children);
		}
	}

	private static void descendants(String code, Map<String, List<String>> children, Set<String> into) {
		for (String child : children.getOrDefault(code, List.of())) {
			into.add(child);
			descendants(child, children, into);
		}
	}

	private NotExpandableException notExpandable(IBaseResource valueSet, String reason, String missing, Throwable cause) {
		String url = primitive(context.newTerser(), valueSet, "url");
		NotExpandableException e = new NotExpandableException("ValueSet " + (url != null ? url : "(no url)")
			+ " is not expandable: " + reason, missing);
		if (cause != null) e.initCause(cause);
		return e;
	}

	// ---- validation and FHIRPath ----

	/**
	 * Validates a resource, against the profiles it declares in {@code meta.profile} and, if
	 * given, against {@code profileUrl} as well. Uses the FHIR library's instance validator over
	 * the chain, so nothing goes to the network unless a terminology server is configured.
	 */
	synchronized List<Issue> validate(IBaseResource resource, String profileUrl, List<IBaseResource> resources, int generation) {
		ValidationSupportChain support = chain(resources, generation);
		if (validator == null || validatorChain != support) {
			validator = context.newValidator();
			validator.registerValidatorModule(new FhirInstanceValidator(support));
			validatorChain = support;
		}
		ValidationOptions options = new ValidationOptions();
		List<Issue> issues = new ArrayList<>();
		if (profileUrl != null) {
			// the validator skips a requested profile it cannot find, which would report the resource conformant
			if (support.fetchStructureDefinition(profileUrl) == null) {
				issues.add(new Issue("error", "not-found", "Profile " + profileUrl + " could not be found in the loaded definitions"
					+ (useBaseSpec ? "" : " (useBaseSpec=false, so the base specification is not available)")
					+ ", so the resource was not validated against it", null, null, null));
			} else {
				options.addProfile(profileUrl);
			}
		}
		ValidationResult result;
		try {
			result = validator.validateWithResult(resource, options);
		} catch (RuntimeException e) {
			throw new ConformanceEngineException("Validation failed: " + e.getMessage(), e);
		}
		for (SingleValidationMessage m : result.getMessages()) {
			issues.add(new Issue(m.getSeverity().getCode(), m.getMessageId(), m.getMessage(), m.getLocationString(),
				expression(m.getLocationString()), constraintKey(m.getMessage())));
		}
		return issues;
	}

	/** HAPI reports the location as the path of the element, optionally followed by " (at line[..])". */
	private static String expression(String location) {
		if (location == null) return null;
		int paren = location.indexOf(" (at ");
		return paren < 0 ? location : location.substring(0, paren);
	}

	private static final Pattern CONSTRAINT = Pattern.compile("[Cc]onstraint failed: ([A-Za-z][\\w.-]*):");

	/** The invariant key out of a validator message such as {@code Constraint failed: pat-1: 'text'}, or null. */
	static String constraintKey(String message) {
		if (message == null) return null;
		Matcher m = CONSTRAINT.matcher(message);
		return m.find() ? m.group(1) : null;
	}

	/** Evaluates a FHIRPath expression on a resource or element; a syntax or evaluation error is a {@link ConformanceEngineException}. */
	synchronized List<IBase> evaluate(IBase target, String expression, List<IBaseResource> resources, int generation) {
		ValidationSupportChain support = chain(resources, generation);
		if (fhirPath == null || fhirPathChain != support) {
			// FhirContext.newFhirPath() reads the context's validation support, which by default looks for the
			// hapi-fhir-validation-resources jars (not vendored); so the engine gets a context of its own
			// whose support is this model's chain (the shared cached context must not be changed)
			if (pathContext == null) {
				pathContext = context.getVersion().getVersion() == FhirVersionEnum.R5 ? FhirContext.forR5() : FhirContext.forR4();
			}
			pathContext.setValidationSupport(support);
			fhirPath = pathContext.newFhirPath();
			fhirPathChain = support;
		}
		try {
			return new ArrayList<>(fhirPath.evaluate(target, expression, IBase.class));
		} catch (RuntimeException e) {
			throw new ConformanceEngineException("FHIRPath '" + expression + "': " + e.getMessage(), e);
		}
	}

	private static String primitive(FhirTerser terser, IBase element, String path) {
		try {
			IPrimitiveType<?> value = terser.getSingleValueOrNull(element, path, IPrimitiveType.class);
			return value == null ? null : value.getValueAsString();
		} catch (RuntimeException e) {
			return null;
		}
	}
}
