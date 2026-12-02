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
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring;
import org.eclipse.epsilon.emc.fhir.conformance.ElementPlacement;
import org.eclipse.epsilon.emc.fhir.conformance.SdAccess;
import org.eclipse.epsilon.eol.exceptions.models.EolModelElementTypeNotFoundException;
import org.eclipse.epsilon.eol.exceptions.models.EolNotInstantiableModelElementTypeException;
import org.eclipse.epsilon.eol.execute.context.IEolContext;
import org.eclipse.epsilon.eol.execute.operations.contributors.OperationContributor;
import org.eclipse.epsilon.eol.models.IModel;
import org.eclipse.epsilon.eol.models.ModelReference;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;

/**
 * EOL authoring operations for the logical models of a {@link FhirLogicalModelDriver}, on the live
 * HAPI objects of the model's FHIR version (R4 or R5): terse ETL authoring over the shared
 * conformance authoring surface.
 * <ul>
 *   <li>{@code createLogicalModel(url, name)}: a new {@code kind=logical} StructureDefinition added to
 *       the model (the same as {@code createInstance("LogicalModel")} with url and name set);</li>
 *   <li>{@code sd.addRoot(name, min, max)}: the root element, whose path is {@code name} (usually the model's
 *       name; {@code sd.addRoot()} takes the name of the model and 0..*);</li>
 *   <li>{@code element.addChild(name, typeCode, min, max)} and {@code element.addBackbone(name, min, max)}:
 *       a child element with path {@code parent.path + "." + name}, placed after the parent's descendants.
 *       Called on the StructureDefinition itself, they add an element with path
 *       {@code sd.name + "." + name} (for a model that constrains another definition, {@code derivation=constraint}, its base's
 *       root name instead, which its paths must start with): a root of a multi-root model (every root carries the model name as
 *       prefix, which is no element), or a child of the bare root if there is one;</li>
 *   <li>{@code sd.declareMappingIdentity(identity, uri, name)}: a {@code StructureDefinition.mapping} entry;</li>
 *   <li>{@code element.isBackbone()}: type {@code BackboneElement} and has children;</li>
 *   <li>{@code sd.storeFsh(directory)}: the model as FSH, see {@link FshSerializer}.</li>
 * </ul>
 * {@code bindTo(valueSetUri, strength)}, {@code addMapping(identity, map)}, {@code addElement(path)} and
 * {@code constrain(min, max)} are those of {@link ConformanceAuthoring}, which is registered next to this
 * contributor; they are not redefined, so a script written for the earlier logical driver keeps working
 * (but {@code bindTo} now returns the element and rejects an unknown strength, and a duplicate child is an
 * error). {@code addElement(path)} keeps an explicit path as given.
 *
 * <p>Paths and ids are computed when the operation is called, with {@link ElementPlacement}. The list an element
 * is added to is the one {@link FhirLogicalModelDriver#editsDifferential} names, for {@code addRoot}, {@code addChild} and
 * {@code addBackbone} as for {@code addElement(path)} of {@link ConformanceAuthoring}: a model that derives from another
 * definition is edited in its differential (and its snapshot, if it has one, is marked stale; an element added below one
 * that only the snapshot has gets empty ancestors in the differential), one that does not is edited in its snapshot if it
 * has one (a loaded one), else in its differential; this is also the list {@link FhirLogicalModelDriver#store} writes
 * the other from. Editing an element of a derived model that its base defines ({@code constrain}, {@code bindTo},
 * {@code addMapping} on an element of the snapshot) changes the snapshot only. The contributor claims a target only if one
 * of its drivers holds it. Everything is invalidated after each operation so that queries see it.
 *
 * <p>Registered through the {@code org.eclipse.epsilon.common.dt.operationContributor} extension point;
 * headless Ant tasks reach it through {@code FhirOperationContributors}. It can also be constructed for
 * one driver and used with {@link #setTarget(Object)}.
 *
 * <pre>
 * var model = 'http://example.org/StructureDefinition/Patient'.createLogicalModel('Patient');
 * model.declareMappingIdentity('ddl', 'urn:ddl:schema', 'Source DDL Schema');
 * var root = model.addRoot();
 * var elem = root.addChild('birthDate', 'date', 0, '1');
 * elem.addMapping('ddl', 'patient.birth_date : DATE');
 * </pre>
 * (adapted from {@code examples/logical-model-from-csv/ddl-to-logical-model.etl}.)
 */
public class LogicalModelAuthoring extends OperationContributor {

	private final FhirLogicalModelDriver driver;

	/** For extension-point registration: drivers are looked up in the running module's repository. */
	public LogicalModelAuthoring() {
		this(null);
	}

	/** Bound to one driver, independent of any module context. */
	public LogicalModelAuthoring(FhirLogicalModelDriver driver) {
		this.driver = driver;
	}

	@Override
	public boolean contributesTo(Object target) {
		if (target instanceof String) return !drivers().isEmpty();
		if (!isElement(target) && !isDefinition(target)) return false;
		for (FhirLogicalModelDriver d : drivers()) if (d.owns(target)) return true;
		return false;
	}

	// ---- creating ----

	/** Adds a logical model with that url and name to the model. */
	public IBaseResource createLogicalModel(String url, String name) {
		requireText(url, "createLogicalModel: the url");
		requireText(name, "createLogicalModel: the name");
		FhirLogicalModelDriver d = firstDriver();
		if (d.resolve(url) != null) throw new IllegalArgumentException("A resource with the url '" + url + "' already exists in the model; cannot create the logical model");
		try {
			IBaseResource sd = (IBaseResource) d.createInstance(FhirLogicalModelDriver.TYPE_LOGICAL_MODEL);
			SdAccess.forObject(sd).initDefinition(sd, url, name, url, FhirLogicalModelDriver.BASE_URL, "logical", "specialization");
			d.invalidate();
			return sd;
		} catch (EolModelElementTypeNotFoundException | EolNotInstantiableModelElementTypeException e) {
			throw new IllegalStateException("Cannot create a logical model: " + e.getMessage(), e);
		}
	}

	/** {@code url.createLogicalModel(name)}: as {@link #createLogicalModel(String, String)}, the target being the url. */
	public IBaseResource createLogicalModel(String name) {
		if (getTarget() instanceof String url) return createLogicalModel(url, name);
		throw new IllegalArgumentException("createLogicalModel with one argument needs the url as its target, but the target is " + describe(getTarget()));
	}

	// ---- elements ----

	/** {@code sd.addRoot()}: the root element, named like the model, 0..*. */
	public IBase addRoot() {
		IBaseResource sd = targetDefinition("addRoot");
		return addRoot(rootName(driverOf(sd, "addRoot"), sd), 0, "*");
	}

	/** {@code sd.addRoot(name, min, max)}: the root element with the path {@code name}. */
	public IBase addRoot(String name, int min, String max) {
		IBaseResource sd = targetDefinition("addRoot");
		requireText(name, "addRoot: the name");
		if (name.contains(".") || name.contains(":")) throw new IllegalArgumentException("addRoot takes a name, not a path: '" + name + "'");
		return place(sd, name, null, min, max);
	}

	public IBase addRoot(String name, int min, int max) {
		return addRoot(name, min, Integer.toString(max));
	}

	/**
	 * {@code element.addChild(name, typeCode, min, max)}: a child with path {@code parent.path.name}; on the
	 * StructureDefinition, with path {@code sd.name.name}.
	 */
	public IBase addChild(String name, String typeCode, int min, String max) {
		requireText(name, "addChild: the name");
		return addBelowTarget("addChild", name, typeCode, min, max);
	}

	public IBase addChild(String name, String typeCode, int min, int max) {
		return addChild(name, typeCode, min, Integer.toString(max));
	}

	/** {@code element.addBackbone(name, min, max)}: as {@code addChild} with type {@code BackboneElement}. */
	public IBase addBackbone(String name, int min, String max) {
		requireText(name, "addBackbone: the name");
		return addBelowTarget("addBackbone", name, "BackboneElement", min, max);
	}

	public IBase addBackbone(String name, int min, int max) {
		return addBackbone(name, min, Integer.toString(max));
	}

	private IBase addBelowTarget(String operation, String name, String typeCode, int min, String max) {
		Object target = getTarget();
		if (isElement(target)) {
			FhirLogicalModelDriver d = driverOf(target, operation);
			// the shared surface decides the list the parent is in and the child's id and placement
			ConformanceAuthoring conformance = new ConformanceAuthoring(d);
			conformance.setTarget(target);
			IBase element = conformance.addElement(name, typeCode);
			conformance.setTarget(element);
			conformance.constrain(min, max);
			return element;
		}
		IBaseResource sd = targetDefinition(operation);
		String prefix = rootName(driverOf(sd, operation), sd);
		requireText(prefix, operation + ": the model's name (set it before adding elements)");
		if (name.contains(".") || name.contains(":")) throw new IllegalArgumentException(operation + " takes the name of a child, not a path: '" + name + "'");
		return place(sd, prefix + "." + name, typeCode, min, max);
	}

	/** Adds the element with that id to the list of the model that its tree is read from, with type and cardinality. */
	private IBase place(IBaseResource sd, String id, String typeCode, int min, String max) {
		FhirLogicalModelDriver d = driverOf(sd, "adding an element");
		SdAccess access = SdAccess.forObject(sd);
		// the list the driver wants edited: the differential of a model derived from another definition (its snapshot is
		// generated), else the snapshot if the model has one, else the differential
		boolean differential = d.editsDifferential(sd, null);
		IBase element = ElementPlacement.insert(access, sd, differential, id);
		if (typeCode != null) access.setType(element, typeCode);
		if (differential) d.markSnapshotStale(sd);
		d.invalidate();
		ConformanceAuthoring conformance = new ConformanceAuthoring(d);
		conformance.setTarget(element);
		conformance.constrain(min, max);
		return element;
	}

	/**
	 * The name a model's elements start with: its own name, or, for a model that constrains another definition
	 * ({@code derivation=constraint}, whose paths must start with those of its base), the root name of the nearest
	 * loaded base that has elements, else that base's name. A specialization, which is what a new model is, has
	 * paths of its own, whatever it is based on.
	 */
	private static String rootName(FhirLogicalModelDriver d, IBaseResource sd) {
		SdAccess access = SdAccess.forObject(sd);
		if (!"constraint".equals(access.derivation(sd))) return access.name(sd);
		IBaseResource current = sd;
		for (int depth = 0; depth < 32; depth++) {
			String base = access.baseDefinition(current);
			if (base == null || base.isBlank() || FhirLogicalModelDriver.BASE_URL.equals(base)) break;
			if (!(d.resolve(base) instanceof IBaseResource next) || !isDefinition(next)) break;
			List<IBase> elements = access.elements(next, false);
			if (elements.isEmpty()) elements = access.elements(next, true);
			if (!elements.isEmpty()) {
				String path = access.path(elements.get(0));
				return path.contains(".") ? path.substring(0, path.indexOf('.')) : path;
			}
			current = next;
		}
		return access.name(current);
	}

	// ---- the definition ----

	/** {@code sd.declareMappingIdentity(identity, uri, name)}: adds a {@code StructureDefinition.mapping} entry; returns the definition. */
	public IBaseResource declareMappingIdentity(String identity, String uri, String name) {
		IBaseResource sd = targetDefinition("declareMappingIdentity");
		requireText(identity, "declareMappingIdentity: the identity");
		FhirLogicalModelDriver d = driverOf(sd, "declareMappingIdentity");
		SdAccess.forObject(sd).declareMapping(sd, identity, uri, name);
		d.invalidate();
		return sd;
	}

	/** Whether the element has type {@code BackboneElement} and has children. */
	public boolean isBackbone() {
		Object target = getTarget();
		FhirLogicalModelDriver d = driverOf(target, "isBackbone");
		return d.isBackbone(target);
	}

	/**
	 * Serializes this logical model to FSH (FHIR Shorthand) text in the given directory.
	 * Reachable from a script (a StructureDefinition variable's {@code storeFsh(...)} call) only when
	 * the operation contributors are registered: through Eclipse's interactive launch path, or in an Ant
	 * task after {@code new Native("org.eclipse.epsilon.emc.fhir.FhirOperationContributors").install()}.
	 * A plain JVM can use {@link FhirLogicalModelDriver#storeFsh(String)} or {@link FshExportCli}.
	 */
	public void storeFsh(String directory) {
		IBaseResource sd = targetDefinition("storeFsh");
		FhirLogicalModelDriver d = driverOf(sd, "storeFsh");
		try {
			new FshSerializer(d).writeToFile(sd, new File(directory));
		} catch (IOException e) {
			throw new RuntimeException("Failed to write FSH for " + SdAccess.forObject(sd).name(sd), e);
		}
	}

	// ---- targets and drivers ----

	private IBaseResource targetDefinition(String operation) {
		Object target = getTarget();
		if (isDefinition(target)) return (IBaseResource) target;
		throw new IllegalArgumentException(operation + " needs a logical model (a StructureDefinition) as its target, but the target is " + describe(target));
	}

	private FhirLogicalModelDriver driverOf(Object target, String operation) {
		for (FhirLogicalModelDriver d : drivers()) if (d.owns(target)) return d;
		throw new IllegalArgumentException(operation + ": the target does not belong to a FHIRLogicalModel model");
	}

	private FhirLogicalModelDriver firstDriver() {
		List<FhirLogicalModelDriver> drivers = drivers();
		if (drivers.isEmpty()) throw new IllegalStateException("No FHIRLogicalModel model is available to add the logical model to");
		return drivers.get(0);
	}

	private List<FhirLogicalModelDriver> drivers() {
		List<FhirLogicalModelDriver> result = new ArrayList<>();
		if (driver != null) {
			result.add(driver);
			return result;
		}
		IEolContext context = getContext();
		if (context == null || context.getModelRepository() == null) return result;
		for (IModel m : context.getModelRepository().getModels()) {
			IModel unwrapped = m;
			while (unwrapped instanceof ModelReference reference) unwrapped = reference.getTarget();
			if (unwrapped instanceof FhirLogicalModelDriver d) result.add(d);
		}
		return result;
	}

	private static boolean isElement(Object o) {
		return o instanceof org.hl7.fhir.r4.model.ElementDefinition || o instanceof org.hl7.fhir.r5.model.ElementDefinition;
	}

	private static boolean isDefinition(Object o) {
		return o instanceof org.hl7.fhir.r4.model.StructureDefinition || o instanceof org.hl7.fhir.r5.model.StructureDefinition;
	}

	private static void requireText(String value, String what) {
		if (value == null || value.isBlank()) throw new IllegalArgumentException(what + " must not be empty");
	}

	private static String describe(Object o) {
		return o == null ? "null" : o.getClass().getSimpleName();
	}
}
