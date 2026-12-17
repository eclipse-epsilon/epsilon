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
import java.lang.reflect.Method;
import java.util.*;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.model.api.annotation.Child;
import org.eclipse.epsilon.eol.exceptions.EolRuntimeException;
import org.eclipse.epsilon.eol.execute.context.IEolContext;
import org.eclipse.epsilon.eol.execute.introspection.AbstractPropertySetter;
import org.hl7.fhir.instance.model.api.IBase;

/**
 * Property setter for FHIR resources using reflection.
 *
 * <p>Resolution order:
 * <ol>
 *   <li>A JavaBean setter method ({@code setX(value)}) whose declared parameter type is
 *       directly assignable from the supplied value. HAPI generates these as coercing
 *       convenience overloads on top of its typed fields &mdash; e.g. a field typed
 *       {@code IdType} also gets a {@code setId(String)} method, a {@code CodeType} field
 *       gets {@code setCode(String)}, a {@code BooleanType} field gets
 *       {@code setActive(boolean)}, and so on. Preferring these means an EOL assignment
 *       like {@code resource.id = "someString"} is coerced exactly the way HAPI's own
 *       fluent API would coerce it, instead of failing because the underlying field is not
 *       actually typed {@code String}.</li>
 *   <li>Direct field assignment via {@link Child @Child} annotation matching, for
 *       properties whose value is already an instance of the field's declared type (e.g.
 *       assigning an already-constructed {@code DateType}), or for element types that
 *       don't expose a matching convenience setter at all.</li>
 *   <li>Best-effort invocation of any single-argument {@code setX} method, preserved as a
 *       last resort for backwards compatibility.</li>
 * </ol>
 */
public class FhirPropertySetter extends AbstractPropertySetter {

	private final FhirContext fhirContext;

	public FhirPropertySetter(FhirContext fhirContext) {
		this.fhirContext = fhirContext;
	}

	@Override
	public void invoke(Object object, String property, Object value, IEolContext context) throws EolRuntimeException {
		if (!(object instanceof IBase base))
			throw new EolRuntimeException("Cannot set property of non-FHIR object: " + object);
		try {
			setViaReflection(base, property, value);
		} catch (Exception e) {
			throw new EolRuntimeException("Cannot set property '" + property + "'", e);
		}
	}

	private void setViaReflection(IBase base, String property, Object value) throws Exception {
		Class<?> clazz = base.getClass();
		String setterName = "set" + Character.toUpperCase(property.charAt(0)) + property.substring(1);

		List<Method> setters = new ArrayList<>();
		for (Method m : clazz.getMethods()) {
			if (m.getName().equals(setterName) && m.getParameterCount() == 1) {
				setters.add(m);
			}
		}

		// Prefer a setter overload that already accepts the value's runtime type without
		// any further reflection tricks. This is what picks up HAPI's coercing setters
		// (setId(String), setCode(String), setActive(boolean), setBirthDate(Date), ...)
		// ahead of the raw, non-coercing field/method fallbacks below.
		Method coercing = findAssignableSetter(setters, value);
		if (coercing != null) {
			coercing.invoke(base, value);
			return;
		}

		// a code given as text for an enum-typed setter (sd.status = 'draft'): HAPI's own enum lookup
		if (value instanceof String code) {
			for (Method m : setters) {
				Class<?> type = m.getParameterTypes()[0];
				if (!type.isEnum()) continue;
				try {
					Object constant = type.getMethod("fromCode", String.class).invoke(null, code);
					m.invoke(base, constant);
					return;
				} catch (NoSuchMethodException ignored) {
					// not a HAPI code enum
				} catch (java.lang.reflect.InvocationTargetException e) {
					throw new IllegalArgumentException("'" + code + "' is not a valid " + type.getSimpleName() + " code", e.getCause());
				}
			}
		}

		for (Field f : getAllFields(clazz)) {
			Child child = f.getAnnotation(Child.class);
			if (child != null && child.name().equals(property)) {
				f.setAccessible(true);
				f.set(base, value);
				return;
			}
		}

		if (!setters.isEmpty()) {
			setters.get(0).invoke(base, value);
			return;
		}

		throw new NoSuchFieldException("No settable property '" + property + "' on " + clazz.getSimpleName());
	}

	/**
	 * Finds the first candidate setter whose single parameter type can directly accept
	 * {@code value} (i.e. no reflective coercion is needed to hand it over), following
	 * normal Java assignability/autoboxing rules.
	 */
	private Method findAssignableSetter(List<Method> setters, Object value) {
		for (Method m : setters) {
			if (isAssignable(m.getParameterTypes()[0], value)) {
				return m;
			}
		}
		return null;
	}

	private boolean isAssignable(Class<?> paramType, Object value) {
		if (value == null) {
			return !paramType.isPrimitive();
		}
		return box(paramType).isInstance(value);
	}

	private static Class<?> box(Class<?> type) {
		if (!type.isPrimitive()) return type;
		if (type == boolean.class) return Boolean.class;
		if (type == int.class) return Integer.class;
		if (type == long.class) return Long.class;
		if (type == double.class) return Double.class;
		if (type == float.class) return Float.class;
		if (type == short.class) return Short.class;
		if (type == byte.class) return Byte.class;
		if (type == char.class) return Character.class;
		return type;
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
