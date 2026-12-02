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

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.eol.exceptions.models.EolModelElementTypeNotFoundException;
import org.eclipse.epsilon.eol.exceptions.models.EolModelLoadingException;
import org.eclipse.epsilon.eol.exceptions.models.EolNotInstantiableModelElementTypeException;
import org.eclipse.epsilon.eol.models.IRelativePathResolver;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.instance.model.api.IPrimitiveType;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.parser.IParser;

import org.eclipse.epsilon.emc.fhir.conformance.Issue;
import org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel;
import org.eclipse.epsilon.emc.fhir.conformance.SdAccess;

/**
 * EMC driver for FHIR logical models: a configuration of the conformance model
 * ({@link FhirConformanceModel}) whose definitions are HAPI {@code StructureDefinition}s with
 * {@code kind=logical}, of the configured FHIR version (R4 or R5), held as live HAPI objects.
 *
 * <h2>Why it exists</h2>
 * ETL transformations into FHIR logical models (for example from a clinical information model)
 * need to create, load and serialise logical-model definitions, and to author them tersely. A logical
 * model's definition is the same kind of artifact as a profile, so this driver adds only what is
 * specific: the {@code FHIRLogicalModel} model type name and properties, the filter on {@code kind=logical},
 * the defaults of a new definition, the type aliases, the {@code note-*} properties, writing the definitions
 * and FSH, and (in {@link LogicalModelAuthoring}) the authoring operations. Loading, indexing, {@code resolve()},
 * navigation ({@code children}, {@code parent}), snapshots and validation are those of the conformance model.
 *
 * <h2>Types</h2>
 * Besides the HAPI type names of the conformance model: {@code LogicalModel} is a StructureDefinition with
 * {@code kind=logical}; {@code ElementNode} is an ElementDefinition of such a definition.
 * {@code createInstance("LogicalModel")} adds a new StructureDefinition with {@code kind=logical},
 * {@code derivation=specialization}, {@code baseDefinition=}{@value #BASE_URL}, {@code status=draft} and
 * {@code abstract=false} to the model (assigning {@code url} sets {@code type} to the same url, unless
 * {@code type} was set to something else); {@code createInstance("ElementNode")} creates an ElementDefinition
 * that is not attached to a definition. A logical model has the computed property {@code rootElements} (the elements
 * without a parent: one for a bare-root model, several for a multi-root model whose roots all carry the model
 * name as prefix); an element has {@code name} (the last path segment), {@code isBackbone} and the {@code note-*}
 * properties of {@link NoteExtensions}.
 *
 * <h2>Lifecycle</h2>
 * <ul>
 *   <li>{@code load()} reads, if {@code readOnLoad} is true (the default) and {@code logicalModelDirectory}
 *       is set (a relative path is relative to the working directory, for loading and storing alike), every {@code *.json} and {@code *.xml} file of the directory into HAPI objects of
 *       {@code fhirVersion}; only StructureDefinitions with {@code kind=logical} enter the model (also from a FHIR
 *       package, if {@code packageId} and the other package properties of the conformance model are set).
 *       Loading is lenient on purpose: a missing directory yields an empty model, and a file that cannot be
 *       read or parsed is skipped without an error. Check the content if a model is unexpectedly empty.
 *       Any {@code fhirVersion} other than {@code R5} gives R4.</li>
 *   <li>{@code store()} / {@code store(location)} write one {@code StructureDefinition-<name>.json} per
 *       logical model, as held, in the configured version. A model that is its own snapshot (its
 *       {@code baseDefinition} is {@value #BASE_URL} or absent) is written with {@code snapshot} and
 *       {@code differential} holding the same elements: those of its snapshot if it has one, else of its
 *       differential (other Logimomo consumers read the differential). One that derives from another definition
 *       is written with the author's differential and a snapshot generated by the conformance model
 *       (the differential only, with a logged warning, if that is not possible). A file that fails to write is logged
 *       (SEVERE, with its name and the reason), the other files are still written, and the call returns {@code false}.
 *       {@code storeFsh(directory)} writes FSH and reports a failure the same way.</li>
 *   <li>Not thread-safe. Not reachable from headless Ant scripts for the operations in
 *       {@link LogicalModelAuthoring} unless {@code FhirOperationContributors} is installed.</li>
 * </ul>
 *
 * <p>Further reading in the repository: {@code docs/views/logical-view.md} and
 * {@code docs/philosophy/three-drivers.md}.
 */
public class FhirLogicalModelDriver extends FhirConformanceModel {

	public static final String PROPERTY_LOGICAL_MODEL_DIRECTORY = "logicalModelDirectory";
	public static final String PROPERTY_FHIR_VERSION = "fhirVersion";
	public static final String PROPERTY_READ_ON_LOAD = "readOnLoad";

	public static final String DEFAULT_FHIR_VERSION = "R4";
	public static final boolean DEFAULT_READ_ON_LOAD = true;

	/** Alias type name for StructureDefinitions with {@code kind=logical}. */
	public static final String TYPE_LOGICAL_MODEL = "LogicalModel";
	/** Alias type name for the ElementDefinitions of logical models. */
	public static final String TYPE_ELEMENT_NODE = "ElementNode";

	/** The base definition of a logical model that is not derived from another one. */
	public static final String BASE_URL = "http://hl7.org/fhir/StructureDefinition/Base";

	private static final Logger LOG = Logger.getLogger(FhirLogicalModelDriver.class.getName());

	private String logicalModelDirectory;

	@Override
	public void load(StringProperties properties, IRelativePathResolver resolver) throws EolModelLoadingException {
		// Model's load(StringProperties) and load(StringProperties, String) convenience
		// overloads both funnel into this (properties, resolver) form — overriding only
		// the (properties, String) overload (as the conformance model itself does not) means callers
		// using the 1-arg load(StringProperties), e.g. the epsilon.loadModel ANT task,
		// would silently skip this driver's own property handling below.
		String directory = properties.getProperty(PROPERTY_LOGICAL_MODEL_DIRECTORY);
		// StringProperties yields "" for an unset property; an empty or blank value counts as absent
		this.logicalModelDirectory = directory == null || directory.isBlank() ? null : directory;
		// readOnLoad (default true) is the property of Epsilon's Model; super.load reads it, and fhirVersion
		// and the package properties, then calls load().
		super.load(properties, resolver);
	}

	// ---- configuration of the conformance model ----

	/** The directory (and any package) is read only if {@code readOnLoad} (Epsilon's own model property) is true. */
	@Override protected boolean readSources() { return readOnLoad; }
	@Override protected String sourceDirectory() { return logicalModelDirectory; }
	/** As the Ecore-based driver did, and as {@link #store()} writes it: the directory as given, relative to the working directory. */
	@Override protected String resolveSourceDirectory(String directory) { return directory; }
	@Override protected boolean lenientDirectoryLoading() { return true; }
	@Override protected boolean accept(IBaseResource resource) { return isLogicalModel(resource); }
	@Override public boolean isDefaultAuthoringTarget() { return false; }
	/** A logical model is navigated by its dot-paths, even if its element ids are not those paths. */
	@Override protected boolean treeFollowsPaths() { return true; }

	/**
	 * A model that derives from another definition is authored in its differential (its snapshot is generated); any
	 * other model is its own snapshot, and is edited in its snapshot if it has one (a loaded one), else in its differential.
	 */
	@Override
	public boolean editsDifferential(IBaseResource definition, IBase target) {
		SdAccess access = SdAccess.forObject(definition);
		return !isOwnSnapshot(access, definition) || access.elements(definition, false).isEmpty();
	}

	/**
	 * A logical model that is its own snapshot has no base definition its snapshot elements could take a {@code base} from,
	 * which a validator requires of each ({@code sdf-8b}): so the definition is validated as a copy whose snapshot elements
	 * name themselves as base (what {@link #store} writes too). The model itself is not changed.
	 */
	@Override
	public List<Issue> validate(IBaseResource resource, String profileUrl) {
		if (resource != null && isLogicalModel(resource)) {
			SdAccess access = SdAccess.forObject(resource);
			if (isOwnSnapshot(access, resource)) {
				IBaseResource copy = access.copy(resource);
				access.fillMissingBase(copy);
				return super.validate(copy, profileUrl);
			}
		}
		return super.validate(resource, profileUrl);
	}

	/** Any version other than R5 is R4 (the documented behaviour of this driver). */
	@Override
	public void setFhirVersion(String version) {
		super.setFhirVersion("R5".equalsIgnoreCase(version) ? "R5" : DEFAULT_FHIR_VERSION);
	}

	private static boolean isDefinition(Object o) {
		return o instanceof org.hl7.fhir.r4.model.StructureDefinition || o instanceof org.hl7.fhir.r5.model.StructureDefinition;
	}

	private static boolean isLogicalModel(Object o) {
		return isDefinition(o) && "logical".equals(SdAccess.forObject(o).kind((IBaseResource) o));
	}

	private boolean isLogicalElement(Object o) {
		if (!(o instanceof IBase element) || !(o instanceof org.hl7.fhir.r4.model.ElementDefinition || o instanceof org.hl7.fhir.r5.model.ElementDefinition)) {
			return false;
		}
		IBaseResource definition = definitionOf(element);
		return definition == null || isLogicalModel(definition); // an element not attached to a definition is a new ElementNode
	}

	// ---- types ----

	@Override
	public Collection<?> getAllOfType(String type) throws EolModelElementTypeNotFoundException {
		if (TYPE_LOGICAL_MODEL.equals(type)) return logicalModels();
		if (TYPE_ELEMENT_NODE.equals(type)) return logicalElements();
		return super.getAllOfType(type);
	}

	@Override
	public Collection<?> getAllOfKind(String type) throws EolModelElementTypeNotFoundException {
		if (TYPE_LOGICAL_MODEL.equals(type)) return logicalModels();
		if (TYPE_ELEMENT_NODE.equals(type)) return logicalElements();
		return super.getAllOfKind(type);
	}

	private List<IBaseResource> logicalModels() {
		return allContents().stream().filter(FhirLogicalModelDriver::isLogicalModel).map(r -> (IBaseResource) r).collect(Collectors.toList());
	}

	private List<Object> logicalElements() throws EolModelElementTypeNotFoundException {
		return super.getAllOfType("ElementDefinition").stream().filter(this::isLogicalElement).collect(Collectors.toList());
	}

	@Override
	public boolean hasType(String type) {
		return TYPE_LOGICAL_MODEL.equals(type) || TYPE_ELEMENT_NODE.equals(type) || super.hasType(type);
	}

	@Override
	public boolean isOfType(Object instance, String type) throws EolModelElementTypeNotFoundException {
		if (TYPE_LOGICAL_MODEL.equals(type)) return isLogicalModel(instance);
		if (TYPE_ELEMENT_NODE.equals(type)) return isLogicalElement(instance);
		return super.isOfType(instance, type);
	}

	@Override
	public boolean isOfKind(Object instance, String type) throws EolModelElementTypeNotFoundException {
		if (TYPE_LOGICAL_MODEL.equals(type)) return isLogicalModel(instance);
		if (TYPE_ELEMENT_NODE.equals(type)) return isLogicalElement(instance);
		return super.isOfKind(instance, type);
	}

	@Override
	public boolean isInstantiable(String type) {
		return TYPE_LOGICAL_MODEL.equals(type) || TYPE_ELEMENT_NODE.equals(type) || super.isInstantiable(type);
	}

	@Override
	public Object createInstance(String type) throws EolModelElementTypeNotFoundException, EolNotInstantiableModelElementTypeException {
		if (TYPE_ELEMENT_NODE.equals(type)) return SdAccess.forContext(getFhirContext()).newElement();
		if (!TYPE_LOGICAL_MODEL.equals(type)) return super.createInstance(type);
		IBaseResource definition = (IBaseResource) super.createInstance("StructureDefinition");
		SdAccess access = SdAccess.forObject(definition);
		// url and name are the ETL's to set; assigning the url also sets the type, see assignComputed
		access.initDefinition(definition, null, null, null, BASE_URL, "logical", "specialization");
		invalidate();
		return definition;
	}

	// ---- computed properties ----

	/** The properties this driver computes or aliases; everything else is read and set on the HAPI object. */
	private static final Set<String> COMPUTED = Set.of("rootElements", "name", "isBackbone", "considerations", "comment", "purpose", "misuse");

	@Override
	protected Object computedProperty(Object object, String property) {
		if (!COMPUTED.contains(property)) return UNHANDLED;
		if (isLogicalModel(object)) {
			if ("rootElements".equals(property)) return rootsOf((IBaseResource) object);
		} else if (!isLogicalElement(object)) {
			return UNHANDLED;
		} else if ("name".equals(property)) {
			return lastSegment(SdAccess.forObject(object).path((IBase) object));
		} else if ("isBackbone".equals(property)) {
			return isBackbone(object);
		}
		Object note = NoteExtensions.read(this, object, property);
		return note == NoteExtensions.NOT_A_NOTE ? UNHANDLED : note;
	}

	@Override
	protected boolean assignComputed(Object object, String property, Object value) {
		if (COMPUTED.contains(property) && (isLogicalModel(object) || isLogicalElement(object))
				&& NoteExtensions.write(this, object, property, value)) {
			return true;
		}
		if (isLogicalModel(object) && "url".equals(property)) {
			// a new logical model's type is its url, unless the type was set to something else
			IBaseResource definition = (IBaseResource) object;
			SdAccess access = SdAccess.forObject(definition);
			String previous = access.url(definition);
			String type = access.type(definition);
			String url = value == null ? null : value instanceof IPrimitiveType<?> p ? p.getValueAsString() : value.toString();
			access.setUrl(definition, url);
			if (type == null || type.isEmpty() || type.equals(previous)) access.setDefinitionType(definition, url);
			return true;
		}
		return false;
	}

	/** Whether the element has type {@code BackboneElement} and has children. */
	public boolean isBackbone(Object element) {
		if (!(element instanceof IBase base) || !isLogicalElement(element)) return false;
		return SdAccess.forObject(base).view(base).typeCodes().contains("BackboneElement") && !childrenOf(base).isEmpty();
	}

	private static String lastSegment(String path) {
		return path == null ? null : path.substring(path.lastIndexOf('.') + 1);
	}

	// ---- storing ----

	@Override
	public boolean store() {
		if (getFhirContext() == null || logicalModelDirectory == null) return false;
		return store(logicalModelDirectory);
	}

	/**
	 * Writes one file per logical model. A file that cannot be written (or a model that cannot be
	 * prepared) is logged with its name and the reason, the others are still written, and the call
	 * returns {@code false}: it returns {@code true} only if every file was written.
	 */
	@Override
	public boolean store(String location) {
		FhirContext context = getFhirContext();
		if (context == null) return false;
		File outDir = new File(location);
		outDir.mkdirs();
		IParser jsonParser = context.newJsonParser().setPrettyPrint(true);
		boolean ok = true;

		for (IBaseResource definition : logicalModels()) {
			File outFile = new File(outDir, "StructureDefinition-" + SdAccess.forObject(definition).name(definition) + ".json");
			try {
				IBaseResource out = forStorage(definition);
				try (var writer = new java.io.FileWriter(outFile)) {
					writer.write(jsonParser.encodeResourceToString(out));
				}
			} catch (Exception e) {
				LOG.log(Level.SEVERE, "Cannot write " + outFile + ": " + e);
				ok = false;
			}
		}
		return ok;
	}

	/**
	 * What is written for a definition: a copy, so that storing changes nothing in the model (but see
	 * {@link #prepareBases}). A definition that is its own snapshot gets the same elements in snapshot and
	 * differential: this driver's own load reads the snapshot, but Logimomo's other FHIR JSON consumers
	 * (ReportBuilder, JSMindScreenshotGenerator, the AU-CDI publication's original ADLUtils.java) all read
	 * differential. A definition that derives from another one keeps the author's differential, and gets
	 * a snapshot generated by the conformance model if it has none (or a stale one); if that cannot be
	 * done (the base is not loaded, say) the reason is logged and the definition is written with the
	 * differential only, never with an out-of-date snapshot.
	 */
	private IBaseResource forStorage(IBaseResource definition) {
		SdAccess access = SdAccess.forObject(definition);
		IBaseResource copy = access.copy(definition);
		if (isOwnSnapshot(access, definition)) {
			if (!access.elements(copy, false).isEmpty()) access.copyElements(copy, false);
			else if (!access.elements(copy, true).isEmpty()) access.copyElements(copy, true);
			// after the differential is taken from it: a differential does not carry a base
			access.fillMissingBase(copy);
		} else if (access.elements(copy, false).isEmpty() || isSnapshotStale(definition)) {
			access.elements(copy, false).clear();
			try {
				prepareBases(definition);
				snapshot(copy);
				warnAboutElementsNotInSnapshot(access, copy);
			} catch (RuntimeException e) {
				access.elements(copy, false).clear();
				LOG.log(Level.WARNING, "Writing " + access.name(definition) + " without a snapshot: " + reason(e));
			}
		}
		warnAboutIncompleteElements(access, copy);
		return copy;
	}

	/**
	 * A snapshot element needs a {@code definition} text and a cardinality ({@code sdf-3}); the validator says so without naming
	 * the element. This names them when the definition is written: the driver does not make a definition up, so the author has to.
	 */
	private static void warnAboutIncompleteElements(SdAccess access, IBaseResource copy) {
		List<String> noDefinition = new java.util.ArrayList<>();
		List<String> noCardinality = new java.util.ArrayList<>();
		for (org.hl7.fhir.instance.model.api.IBase e : access.elements(copy, false)) {
			String id = access.id(e);
			if (!access.hasDefinition(e)) noDefinition.add(id);
			if (!access.hasCardinality(e)) noCardinality.add(id);
		}
		if (!noDefinition.isEmpty()) {
			LOG.log(Level.WARNING, "The snapshot of " + access.name(copy) + " has elements without a definition (sdf-3): " + noDefinition
				+ "; set 'definition' on them");
		}
		if (!noCardinality.isEmpty()) {
			LOG.log(Level.WARNING, "The snapshot of " + access.name(copy) + " has elements without a cardinality (sdf-3): " + noCardinality
				+ "; set min and max on them");
		}
	}

	/**
	 * A definition with {@code derivation=constraint} cannot add an element that its base does not have: the snapshot
	 * generator leaves it out of the snapshot (only a specialization may extend its base). The differential keeps it, so this is
	 * logged rather than left silent.
	 */
	private static void warnAboutElementsNotInSnapshot(SdAccess access, IBaseResource copy) {
		if (!"constraint".equals(access.derivation(copy))) return;
		Set<String> inSnapshot = access.elements(copy, false).stream().map(e -> access.id(e)).collect(Collectors.toSet());
		List<String> missing = access.elements(copy, true).stream().map(e -> access.id(e)).filter(id -> id != null && !inSnapshot.contains(id)).toList();
		if (!missing.isEmpty()) {
			LOG.log(Level.WARNING, "The snapshot of " + access.name(copy) + " does not have " + missing + ": a definition with derivation=constraint "
				+ "cannot add elements to its base; set derivation=specialization to extend it");
		}
	}

	/** The messages of an exception and its causes, which is where HAPI puts the reason it wraps. */
	private static String reason(Throwable e) {
		StringBuilder sb = new StringBuilder();
		for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
			if (t.getMessage() != null && sb.indexOf(t.getMessage()) < 0) sb.append(sb.length() > 0 ? " / " : "").append(t.getMessage());
		}
		return sb.toString();
	}

	/** Whether the definition is its own snapshot: its {@code baseDefinition} is {@link #BASE_URL} or absent. */
	private static boolean isOwnSnapshot(SdAccess access, IBaseResource definition) {
		String base = access.baseDefinition(definition);
		return base == null || base.isBlank() || BASE_URL.equals(base);
	}

	/**
	 * Gives the loaded definitions that a derived definition is based on, and that are their own snapshot,
	 * that snapshot (the elements of their differential), which the snapshot generator needs and could not
	 * make from {@code Base}. The content added is what {@link #store} writes for them anyway.
	 */
	private void prepareBases(IBaseResource definition) {
		SdAccess access = SdAccess.forObject(definition);
		Set<IBaseResource> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		IBaseResource current = definition;
		while (seen.add(current)) {
			String base = access.baseDefinition(current);
			IBaseResource next = base == null ? null : resolveDefinition(base);
			if (next == null || !isLogicalModel(next)) return;
			if (isOwnSnapshot(access, next)) {
				if (access.elements(next, false).isEmpty() && !access.elements(next, true).isEmpty()) {
					access.copyElements(next, true);
					invalidate();
				}
				return;
			}
			current = next;
		}
	}

	private IBaseResource resolveDefinition(String url) {
		return logicalModels().stream().filter(d -> url.equals(SdAccess.forObject(d).url(d))).findFirst().orElse(null);
	}

	public String getLogicalModelDirectory() { return logicalModelDirectory; }
	public void setLogicalModelDirectory(String dir) { this.logicalModelDirectory = dir; }

	/**
	 * Serializes all logical models to FSH text files in the given directory. A model whose file cannot
	 * be written is logged with its name and the reason, the others are still written, and the call
	 * returns {@code false}.
	 */
	public boolean storeFsh(String directory) {
		if (getFhirContext() == null) return false;
		File outDir = new File(directory);
		FshSerializer serializer = new FshSerializer(this);
		boolean ok = true;
		for (IBaseResource definition : new ArrayList<>(logicalModels())) {
			try {
				serializer.writeToFile(definition, outDir);
			} catch (Exception e) {
				LOG.log(Level.SEVERE, "Cannot write FSH for " + SdAccess.forObject(definition).name(definition) + " to " + outDir + ": " + e);
				ok = false;
			}
		}
		return ok;
	}
}
