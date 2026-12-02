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

import java.lang.reflect.Field;
import java.util.*;

import ca.uhn.fhir.context.BaseRuntimeElementDefinition;
import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.RuntimeResourceDefinition;
import ca.uhn.fhir.model.api.annotation.Child;
import ca.uhn.fhir.model.api.annotation.ResourceDef;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;

/**
 * Maps FHIR resource types to Epsilon's type system.
 *
 * <p>Uses {@link FhirContext#getResourceDefinition(String)} for standard types
 * and supports custom profile types via {@link #registerProfileType(String, Class)}.
 *
 * <p>Type hierarchy: {@code Resource} &gt; {@code DomainResource} &gt; concrete types
 * (Patient, Observation, etc.).
 */
public class FhirTypeResolver {

	private final FhirContext fhirContext;
	private final Map<String, Class<? extends IBaseResource>> profileTypes = new HashMap<>();
	private Set<String> typeNamesCache;

	public FhirTypeResolver(FhirContext fhirContext) {
		this.fhirContext = fhirContext;
	}

	public Set<String> getTypeNames() {
		if (typeNamesCache == null) {
			typeNamesCache = new LinkedHashSet<>();
			for (RuntimeResourceDefinition def : fhirContext.getResourceDefinitionsWithExplicitId()) {
				typeNamesCache.add(def.getName());
			}
			typeNamesCache.addAll(profileTypes.keySet());
			typeNamesCache.addAll(BASE_TYPES.keySet());
		}
		return typeNamesCache;
	}

	private static final Map<String, String> BASE_TYPES = Map.of(
		"Resource", "org.hl7.fhir.instance.model.api.IBaseResource",
		"DomainResource", "org.hl7.fhir.instance.model.api.IDomainResource"
	);

	/**
	 * Whether {@code type} names a resource (or a registered profile type, or {@code Resource}/
	 * {@code DomainResource}), a datatype ({@code HumanName}) or a resource-nested backbone element
	 * ({@code Patient.PatientCommunicationComponent}, or the short form {@code Patient.Communication}):
	 * exactly the names {@link #resolveElementClass(String)} resolves, so that
	 * {@code createInstance} and {@code hasType} agree.
	 */
	public boolean hasType(String type) {
		if (BASE_TYPES.containsKey(type)) return true;
		try {
			fhirContext.getResourceDefinition(type);
			return true;
		} catch (Exception e) {
			return profileTypes.containsKey(type) || resolveElementClass(type) != null;
		}
	}

	public String getTypeNameOf(Object instance) {
		if (instance instanceof IBaseResource resource) {
			// Check profile types first
			for (Map.Entry<String, Class<? extends IBaseResource>> entry : profileTypes.entrySet()) {
				if (entry.getValue().isInstance(resource)) {
					return entry.getKey();
				}
			}
			return fhirContext.getResourceType(resource);
		}
		Class<?> clazz = instance.getClass();
		Class<?> owner = clazz.getEnclosingClass();
		if (owner != null && IBaseResource.class.isAssignableFrom(owner)) {
			// a backbone element: the name hasType() and createInstance() accept
			return owner.getSimpleName() + "." + clazz.getSimpleName();
		}
		return clazz.getSimpleName();
	}

	public boolean isTypeOf(Object instance, String type) {
		if (!(instance instanceof IBaseResource resource)) {
			if (!(instance instanceof IBase)) return false;
			Class<?> clazz = resolveElementClass(type);
			return clazz != null && !IBaseResource.class.isAssignableFrom(clazz) && clazz == instance.getClass();
		}
		String actualType = getTypeNameOf(resource);
		return type.equals(actualType);
	}

	public boolean isKindOf(Object instance, String type) {
		if (!(instance instanceof IBaseResource resource)) {
			if (!(instance instanceof IBase)) return false;
			Class<?> clazz = resolveElementClass(type);
			return clazz != null && !IBaseResource.class.isAssignableFrom(clazz) && clazz.isInstance(instance);
		}
		Class<?> typeClass = resolveClass(type);
		if (typeClass != null) return typeClass.isInstance(resource);
		// Try base types by class name
		String baseClassName = BASE_TYPES.get(type);
		if (baseClassName != null) {
			try {
				return Class.forName(baseClassName).isInstance(resource);
			} catch (ClassNotFoundException e) { /* fall through */ }
		}
		return isTypeOf(instance, type);
	}

	public Class<? extends IBaseResource> resolveClass(String type) {
		if (profileTypes.containsKey(type)) {
			return profileTypes.get(type);
		}
		try {
			RuntimeResourceDefinition def = fhirContext.getResourceDefinition(type);
			return def.getImplementingClass();
		} catch (Exception e) {
			return null;
		}
	}

	/**
	 * Resolves a type name to any {@link IBase} class fhir-emc can construct — a
	 * resource (via {@link #resolveClass(String)}), a standalone datatype (via
	 * {@link FhirContext#getElementDefinition(String)}), or a resource-nested
	 * BackboneElement addressed as {@code "OwnerType.NestedClassName"} (e.g.
	 * {@code "TestScript.SetupActionAssertComponent"}) or by the short form that drops the owner
	 * prefix and the {@code Component} suffix ({@code "Patient.Communication"} is
	 * {@code Patient.PatientCommunicationComponent}).
	 *
	 * <p>HAPI generates every BackboneElement, however deeply nested in the FHIR
	 * spec, as a single flat nested Java class of its owning resource — there is
	 * no multi-level Java nesting to resolve, so only the two-part form is
	 * supported.
	 *
	 * @return the resolved class, or {@code null} if {@code type} does not name a
	 *         resource, datatype, or resource-nested BackboneElement
	 */
	public Class<? extends IBase> resolveElementClass(String type) {
		Class<? extends IBaseResource> resourceClass = resolveClass(type);
		if (resourceClass != null) return resourceClass;

		try {
			BaseRuntimeElementDefinition<?> def = fhirContext.getElementDefinition(type);
			if (def != null) return def.getImplementingClass();
		} catch (Exception e) { /* not a standalone datatype name */ }

		// the simple class name of a HAPI datatype, for those whose FHIR name differs: DateType (date),
		// BooleanType (boolean), StringType (string)
		if (type.indexOf('.') < 0) {
			Class<? extends IBase> byClassName = datatypeByClassName(type);
			if (byClassName != null) return byClassName;
		}

		int dot = type.indexOf('.');
		if (dot > 0 && dot == type.lastIndexOf('.')) {
			String ownerType = type.substring(0, dot);
			String nestedSimpleName = type.substring(dot + 1);
			Class<? extends IBaseResource> ownerClass = resolveClass(ownerType);
			if (ownerClass != null && !nestedSimpleName.isEmpty()) {
				String capitalised = Character.toUpperCase(nestedSimpleName.charAt(0)) + nestedSimpleName.substring(1);
				// the HAPI class name as written, then the short forms: Communication,
				// CommunicationComponent, and OwnerCommunicationComponent
				for (String candidate : new String[] { nestedSimpleName, capitalised, capitalised + "Component",
						ownerClass.getSimpleName() + capitalised + "Component" }) {
					try {
						@SuppressWarnings("unchecked")
						Class<? extends IBase> nestedClass = (Class<? extends IBase>)
							Class.forName(ownerClass.getName() + "$" + candidate);
						if (fhirContext.getElementDefinition(nestedClass) != null) return nestedClass;
					} catch (ClassNotFoundException | ClassCastException | NoClassDefFoundError e) { /* try the next form */ }
				}
			}
		}

		return null;
	}

	private Class<? extends IBase> datatypeByClassName(String simpleName) {
		if (simpleName.isEmpty() || !Character.isUpperCase(simpleName.charAt(0))) return null;
		try {
			// the model package of the FHIR version in use, found through a resource class it contains
			String pkg = fhirContext.getResourceDefinition("Patient").getImplementingClass().getPackageName();
			Class<?> clazz = Class.forName(pkg + "." + simpleName, false, fhirContext.getResourceDefinition("Patient").getImplementingClass().getClassLoader());
			if (!IBase.class.isAssignableFrom(clazz) || IBaseResource.class.isAssignableFrom(clazz)) return null;
			@SuppressWarnings("unchecked")
			Class<? extends IBase> result = (Class<? extends IBase>) clazz;
			return fhirContext.getElementDefinition(result) != null ? result : null;
		} catch (Exception | LinkageError e) {
			return null;
		}
	}

	public void registerProfileType(String name, Class<? extends IBaseResource> clazz) {
		profileTypes.put(name, clazz);
		typeNamesCache = null; // invalidate cache
		// Also register with FhirContext if it has a @ResourceDef profile annotation
		ResourceDef resDef = clazz.getAnnotation(ResourceDef.class);
		if (resDef != null && !resDef.profile().isEmpty()) {
			fhirContext.setDefaultTypeForProfile(resDef.profile(), clazz);
		}
	}

	public List<String> getPropertyNames(String type) {
		List<String> names = new ArrayList<>();
		Class<? extends IBaseResource> clazz = resolveClass(type);
		if (clazz == null) return names;

		for (Field field : getAllFields(clazz)) {
			Child childAnnotation = field.getAnnotation(Child.class);
			if (childAnnotation != null) {
				names.add(childAnnotation.name());
			}
		}
		return names;
	}

	private List<Field> getAllFields(Class<?> clazz) {
		List<Field> fields = new ArrayList<>();
		while (clazz != null && clazz != Object.class) {
			fields.addAll(Arrays.asList(clazz.getDeclaredFields()));
			clazz = clazz.getSuperclass();
		}
		return fields;
	}
}
