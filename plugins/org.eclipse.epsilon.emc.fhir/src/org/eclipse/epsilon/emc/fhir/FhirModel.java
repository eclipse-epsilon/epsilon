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
package org.eclipse.epsilon.emc.fhir;

import java.io.File;
import java.util.*;
import java.util.stream.Collectors;

import ca.uhn.fhir.context.BaseRuntimeChildDefinition;
import ca.uhn.fhir.context.BaseRuntimeElementCompositeDefinition;
import ca.uhn.fhir.context.BaseRuntimeElementDefinition;
import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.RuntimeChildPrimitiveEnumerationDatatypeDefinition;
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
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseEnumFactory;
import org.hl7.fhir.instance.model.api.IBaseResource;

import org.eclipse.epsilon.emc.fhir.source.FhirFileSource;
import org.eclipse.epsilon.emc.fhir.source.FhirResourceSource;
import org.eclipse.epsilon.emc.fhir.source.FhirServerSource;

/**
 * Epsilon EMC model for HL7 FHIR resources.
 *
 * <p>Supports loading resources from files ({@code sourceType=file}) or a FHIR server
 * ({@code sourceType=server}), and provides type-safe access via Epsilon's model API.
 *
 * <p>Configuration properties:
 * <ul>
 *   <li>{@code fhirVersion} — {@code R4} (default) or {@code R5}</li>
 *   <li>{@code sourceType} — {@code file} (default) or {@code server}</li>
 *   <li>{@code directory} — path to FHIR resource files</li>
 *   <li>{@code serverUrl} — FHIR server base URL</li>
 *   <li>{@code resourceTypes} — comma-separated resource types to search on a server; when absent,
 *       only {@code Patient} and {@code Observation} are loaded, not every type</li>
 * </ul>
 *
 * <h2>Why it exists</h2>
 * Epsilon scripts get FHIR resources as the live HAPI objects themselves, not as a copy in some
 * intermediate metamodel: what a script reads or assigns is what HAPI would serialise. The model
 * is deliberately thin. It keeps a flat list of top-level resources and delegates type names to
 * {@link FhirTypeResolver} and property access to {@link FhirPropertyGetter} and
 * {@link FhirPropertySetter}.
 *
 * <h2>Lifecycle and invariants</h2>
 * <ul>
 *   <li>{@code load()} creates the HAPI {@code FhirContext} for the configured version, then
 *       reads <em>all</em> selected resources into the list at once. A server source is used only
 *       if {@code sourceType=server} and a {@code serverUrl} is set; otherwise a file source if
 *       {@code directory} is set; with neither, nothing is loaded and {@code store()} returns
 *       {@code false}. Calling {@code load()} again appends to the list; it does not clear it.</li>
 *   <li>{@link #allContents()} is an unmodifiable view of top-level resources only. {@link #owns}
 *       is true for those and not for their nested elements.</li>
 *   <li>{@code createInstance} adds a new <em>resource</em> to the model; datatypes and backbone
 *       elements are created but not added, they only become part of the model once assigned into
 *       a resource.</li>
 *   <li>{@code store()} writes back through the source the model was loaded from;
 *       {@code store(location)} writes pretty-printed JSON files to a directory. Both report
 *       failure by returning {@code false}, never by throwing.</li>
 *   <li>{@link #getElementById} matches the logical-id part only, so ids that are equal across
 *       resource types are ambiguous (the first resource wins).</li>
 *   <li>Not thread-safe: use a model from one thread at a time.</li>
 * </ul>
 *
 * <h2>What it does not do</h2>
 * It does not index resources by canonical URL, resolve references, generate snapshots or expand
 * value sets; that is the job of the conformance bundle's {@code FhirConformanceModel}, which
 * reuses this package's type resolver and property access but not this class (it has different
 * {@code createInstance} and {@code store} semantics).
 *
 * <p>Further reading in the repository: {@code docs/views/logical-view.md}.
 */
public class FhirModel extends Model {

	public static final String PROPERTY_FHIR_VERSION = "fhirVersion";
	public static final String PROPERTY_SOURCE_TYPE = "sourceType";
	public static final String PROPERTY_DIRECTORY = "directory";
	public static final String PROPERTY_SERVER_URL = "serverUrl";
	public static final String PROPERTY_RESOURCE_TYPES = "resourceTypes";

	public static final String DEFAULT_FHIR_VERSION = "R4";
	public static final String SOURCE_TYPE_FILE = "file";
	public static final String SOURCE_TYPE_SERVER = "server";
	public static final String DEFAULT_SOURCE_TYPE = SOURCE_TYPE_FILE;

	private FhirContext fhirContext;
	private FhirResourceSource source;
	private FhirTypeResolver typeResolver;
	private FhirPropertyGetter propertyGetter;
	private FhirPropertySetter propertySetter;

	private final List<IBaseResource> resources = new ArrayList<>();

	private String fhirVersion = DEFAULT_FHIR_VERSION;
	private String sourceType = DEFAULT_SOURCE_TYPE;
	private String directory;
	private String serverUrl;
	private List<String> resourceTypeFilters;

	@Override
	public void load(StringProperties properties, IRelativePathResolver resolver) throws EolModelLoadingException {
		super.load(properties, resolver);
		this.fhirVersion = properties.getProperty(PROPERTY_FHIR_VERSION, DEFAULT_FHIR_VERSION);
		this.sourceType = properties.getProperty(PROPERTY_SOURCE_TYPE, DEFAULT_SOURCE_TYPE);
		this.directory = optional(properties, PROPERTY_DIRECTORY);
		this.serverUrl = optional(properties, PROPERTY_SERVER_URL);
		setResourceTypes(optional(properties, PROPERTY_RESOURCE_TYPES));
		load();
	}

	/** StringProperties yields "" for an unset property; an empty or blank value counts as absent. */
	private static String optional(StringProperties properties, String key) {
		String value = properties.getProperty(key);
		return value == null || value.isBlank() ? null : value;
	}

	@Override
	public void load() throws EolModelLoadingException {
		fhirContext = "R5".equalsIgnoreCase(fhirVersion) ? FhirContext.forR5() : FhirContext.forR4();
		enumFactories = null;
		typeResolver = new FhirTypeResolver(fhirContext);
		propertyGetter = new FhirPropertyGetter(fhirContext);
		propertySetter = new FhirPropertySetter(fhirContext);

		if (SOURCE_TYPE_SERVER.equals(sourceType) && serverUrl != null) {
			source = new FhirServerSource(serverUrl, fhirContext, resourceTypeFilters);
		} else if (directory != null) {
			source = new FhirFileSource(new File(directory), fhirContext);
		} else {
			return;
		}

		try {
			resources.addAll(source.loadResources());
		} catch (Exception e) {
			throw new EolModelLoadingException(e, this);
		}
	}

	@Override
	public boolean store(String location) {
		try {
			new FhirFileSource(new File(location), fhirContext).storeResources(resources);
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	@Override
	public boolean store() {
		if (source == null) return false;
		try {
			source.storeResources(resources);
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	@Override public Collection<?> allContents() { return Collections.unmodifiableList(resources); }

	@Override
	public Collection<?> getAllOfType(String type) throws EolModelElementTypeNotFoundException {
		if (!typeResolver.hasType(type)) throw new EolModelElementTypeNotFoundException(this.getName(), type);
		return resources.stream().filter(r -> typeResolver.isTypeOf(r, type)).collect(Collectors.toList());
	}

	@Override
	public Collection<?> getAllOfKind(String type) throws EolModelElementTypeNotFoundException {
		if (!typeResolver.hasType(type)) throw new EolModelElementTypeNotFoundException(this.getName(), type);
		return resources.stream().filter(r -> typeResolver.isKindOf(r, type)).collect(Collectors.toList());
	}

	@Override public String getTypeNameOf(Object instance) { return typeResolver.getTypeNameOf(instance); }
	@Override public boolean isOfType(Object instance, String type) throws EolModelElementTypeNotFoundException { return typeResolver.isTypeOf(instance, type); }
	@Override public boolean isOfKind(Object instance, String type) throws EolModelElementTypeNotFoundException { return typeResolver.isKindOf(instance, type); }

	@Override
	public Object createInstance(String type) throws EolModelElementTypeNotFoundException, EolNotInstantiableModelElementTypeException {
		Class<? extends IBase> clazz = typeResolver.resolveElementClass(type);
		if (clazz == null) throw new EolModelElementTypeNotFoundException(this.getName(), type);
		try {
			if (IBaseResource.class.isAssignableFrom(clazz)) {
				IBaseResource resource = (IBaseResource) clazz.getDeclaredConstructor().newInstance();
				resources.add(resource);
				return resource;
			}
			// Non-resource types (datatypes, BackboneElements) are constructed via
			// their sealed runtime definition rather than a no-arg constructor —
			// some (e.g. bound-enum-valued Enumeration<T> fields) require
			// constructor arguments a bare newInstance() can't supply.
			BaseRuntimeElementDefinition<?> def = fhirContext.getElementDefinition(clazz);
			return def.newInstance();
		} catch (Exception e) {
			throw new EolNotInstantiableModelElementTypeException(this.getName(), type);
		}
	}

	@Override public void deleteElement(Object instance) throws EolRuntimeException { resources.remove(instance); }

	@Override
	public Object getElementById(String id) {
		return resources.stream().filter(r -> r.getIdElement().hasIdPart() && r.getIdElement().getIdPart().equals(id)).findFirst().orElse(null);
	}

	@Override
	public String getElementId(Object instance) {
		return instance instanceof IBaseResource r && r.getIdElement().hasIdPart() ? r.getIdElement().getIdPart() : null;
	}

	@Override
	public void setElementId(Object instance, String newId) {
		if (instance instanceof IBaseResource r) r.setId(newId);
	}

	@Override public boolean owns(Object instance) { return resources.contains(instance); }
	@Override public boolean hasType(String type) { return typeResolver.hasType(type); }

	@Override
	public boolean isInstantiable(String type) {
		Class<? extends IBase> clazz = typeResolver.resolveElementClass(type);
		if (clazz == null) return false;
		if (!IBaseResource.class.isAssignableFrom(clazz)) return true; // sealed runtime definition always supports newInstance()
		try { clazz.getDeclaredConstructor(); return true; } catch (NoSuchMethodException e) { return false; }
	}

	/**
	 * Resolves a bound-enum literal such as {@code ServiceRequest.status}/{@code active}, which EOL
	 * writes {@code FHIR!ServiceRequestStatus#active}. {@code enumeration} is whatever precedes the
	 * {@code #}; three forms are accepted:
	 * <ul>
	 *   <li>{@code "OwnerType.fieldName"}, e.g. {@code ServiceRequest.status}: the owning resource or
	 *       datatype and the enum-bound field;</li>
	 *   <li>{@code "OwnerType.EnumName"}, e.g. {@code HumanName.NameUse}: the owner and the simple name
	 *       of the Java enum that one of its fields is bound to;</li>
	 *   <li>{@code "EnumName"}, e.g. {@code ServiceRequestStatus}: the simple name of the Java enum
	 *       alone, searched over every resource and datatype of the FHIR version (an ambiguous name,
	 *       two different enums with that simple name, is not resolved).</li>
	 * </ul>
	 * Resolution goes through the field's
	 * {@link RuntimeChildPrimitiveEnumerationDatatypeDefinition#getInstanceConstructorArguments()},
	 * which HAPI itself populates with the field's real {@link IBaseEnumFactory} —
	 * the same object its own parser uses to construct {@code Enumeration<T>} values,
	 * so this can't drift from what HAPI actually resolves internally.
	 * {@code label} is the FHIR code. A name containing a dot is written in backticks in EOL:
	 * {@code FHIR!`ServiceRequest.status`#active}.
	 */
	@Override
	public Object getEnumerationValue(String enumeration, String label) throws EolEnumerationValueNotFoundException {
		IBaseEnumFactory<?> factory = findEnumFactory(enumeration);
		if (factory == null) throw new EolEnumerationValueNotFoundException(enumeration, label, this.getName());
		try {
			return factory.fromCode(label);
		} catch (IllegalArgumentException e) {
			throw new EolEnumerationValueNotFoundException(enumeration, label, this.getName());
		}
	}

	private IBaseEnumFactory<?> findEnumFactory(String enumeration) {
		int dot = enumeration.lastIndexOf('.');
		if (dot < 0) return enumFactoriesByName().get(enumeration);
		if (dot == 0) return null;
		String ownerType = enumeration.substring(0, dot);
		String member = enumeration.substring(dot + 1);

		BaseRuntimeElementDefinition<?> ownerDef;
		try {
			ownerDef = fhirContext.getResourceDefinition(ownerType);
		} catch (Exception e) {
			try {
				ownerDef = fhirContext.getElementDefinition(ownerType);
			} catch (Exception e2) {
				ownerDef = null;
			}
		}
		if (ownerDef == null) return null;

		BaseRuntimeChildDefinition child = ownerDef.getChildByName(member);
		if (child instanceof RuntimeChildPrimitiveEnumerationDatatypeDefinition enumChild) {
			return factoryOf(enumChild);
		}
		if (ownerDef instanceof BaseRuntimeElementCompositeDefinition<?> composite) {
			for (BaseRuntimeChildDefinition c : composite.getChildren()) {
				if (c instanceof RuntimeChildPrimitiveEnumerationDatatypeDefinition e
						&& e.getBoundEnumType() != null && e.getBoundEnumType().getSimpleName().equals(member)) {
					return factoryOf(e);
				}
			}
		}
		return null;
	}

	private static IBaseEnumFactory<?> factoryOf(RuntimeChildPrimitiveEnumerationDatatypeDefinition child) {
		return child.getInstanceConstructorArguments() instanceof IBaseEnumFactory<?> f ? f : null;
	}

	private Map<String, IBaseEnumFactory<?>> enumFactories;

	/**
	 * Every enum-bound field's factory of the loaded FHIR version, keyed by the simple name of its Java
	 * enum; a name that two different enums share is left out. Built on first use.
	 */
	private Map<String, IBaseEnumFactory<?>> enumFactoriesByName() {
		if (enumFactories != null) return enumFactories;
		Map<String, IBaseEnumFactory<?>> byName = new HashMap<>();
		Map<String, Class<?>> enumClass = new HashMap<>();
		Set<String> ambiguous = new HashSet<>();
		Set<BaseRuntimeElementDefinition<?>> visited = new HashSet<>();
		Deque<BaseRuntimeElementDefinition<?>> todo = new ArrayDeque<>();
		for (String resourceType : fhirContext.getResourceTypes()) {
			try {
				todo.add(fhirContext.getResourceDefinition(resourceType));
			} catch (Exception | AssertionError e) { /* skip a type HAPI cannot define */ }
		}
		while (!todo.isEmpty()) {
			BaseRuntimeElementDefinition<?> def = todo.poll();
			if (!visited.add(def) || !(def instanceof BaseRuntimeElementCompositeDefinition<?> composite)) continue;
			for (BaseRuntimeChildDefinition child : composite.getChildren()) {
				if (child instanceof RuntimeChildPrimitiveEnumerationDatatypeDefinition e && e.getBoundEnumType() != null) {
					String name = e.getBoundEnumType().getSimpleName();
					IBaseEnumFactory<?> factory = factoryOf(e);
					if (factory == null) continue;
					Class<?> previous = enumClass.putIfAbsent(name, e.getBoundEnumType());
					if (previous != null && previous != e.getBoundEnumType()) ambiguous.add(name);
					byName.putIfAbsent(name, factory);
				}
				for (String childName : child.getValidChildNames()) {
					try {
						BaseRuntimeElementDefinition<?> next = child.getChildByName(childName);
						if (next != null) todo.add(next);
					} catch (Exception | AssertionError ex) {
						// not every child name resolves: HAPI's RuntimeChildChoiceDefinition.getChildByName
						// uses an assert, so with assertions enabled (-ea, the default under Maven surefire
						// and Eclipse's JUnit launcher) it throws an AssertionError, which is an Error and
						// not an Exception
					}
				}
			}
		}
		ambiguous.forEach(byName::remove);
		enumFactories = byName;
		return enumFactories;
	}

	@Override public IPropertyGetter getPropertyGetter() { return propertyGetter; }
	@Override public IPropertySetter getPropertySetter() { return propertySetter; }

	public FhirContext getFhirContext() { return fhirContext; }
	public FhirTypeResolver getTypeResolver() { return typeResolver; }
	public void setFhirVersion(String fhirVersion) { this.fhirVersion = fhirVersion; }
	public void setSourceType(String sourceType) { this.sourceType = sourceType; }
	public void setDirectory(String directory) { this.directory = directory == null || directory.isBlank() ? null : directory; }
	public void setServerUrl(String serverUrl) { this.serverUrl = serverUrl == null || serverUrl.isBlank() ? null : serverUrl; }
	/**
	 * Sets the resource types to load, as a comma-separated string.
	 *
	 * @param types comma-separated resource type names (e.g., {@code "Patient,Observation"});
	 *              {@code null}, empty or blank clears the filter
	 */
	public void setResourceTypes(String types) {
		this.resourceTypeFilters = types != null && !types.isBlank() ? Arrays.asList(types.split(",")) : null;
	}
}
