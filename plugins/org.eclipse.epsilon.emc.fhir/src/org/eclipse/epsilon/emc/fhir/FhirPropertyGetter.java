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

import ca.uhn.fhir.context.BaseRuntimeChildDefinition;
import ca.uhn.fhir.context.BaseRuntimeElementCompositeDefinition;
import ca.uhn.fhir.context.BaseRuntimeElementDefinition;
import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.model.api.annotation.Child;
import ca.uhn.fhir.util.FhirTerser;
import org.eclipse.epsilon.eol.exceptions.EolRuntimeException;
import org.eclipse.epsilon.eol.execute.context.IEolContext;
import org.eclipse.epsilon.eol.execute.introspection.AbstractPropertyGetter;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;

/**
 * Property getter for FHIR resources using HAPI's {@link FhirTerser}.
 *
 * <p>Multi-valued properties (those whose HAPI accessor is a {@code List}, i.e. maximum cardinality
 * greater than one) always read as the live {@link List} of values: empty when absent, one element
 * when a single value is present, so {@code self.name.size() > 0} and {@code self.name.first()} work
 * for every count and {@code self.name.add(n)} modifies the resource. Single-valued properties read
 * as the element itself, or {@code null} when absent.
 *
 * <p>Resolution order for the remaining (single-valued) properties:
 * <ol>
 *   <li>FhirTerser path lookup (for {@link IBaseResource} instances)</li>
 *   <li>Reflection via {@link Child @Child} annotation matching</li>
 *   <li>JavaBean getter method ({@code getX()} or {@code getXElement()})</li>
 * </ol>
 */
public class FhirPropertyGetter extends AbstractPropertyGetter {

	private final FhirContext fhirContext;

	public FhirPropertyGetter(FhirContext fhirContext) {
		this.fhirContext = fhirContext;
	}

	@Override
	public Object invoke(Object object, String property, IEolContext context) throws EolRuntimeException {
		if (!(object instanceof IBase base))
			throw new EolRuntimeException("Cannot get property of non-FHIR object: " + object);

		List<?> multi = multiValued(base, property);
		if (multi != null) return multi;

		if (object instanceof IBaseResource resource) {
			try {
				FhirTerser terser = fhirContext.newTerser();
				List<IBase> values = terser.getValues(resource, property);
				if (values != null && !values.isEmpty())
					return values.size() == 1 ? values.get(0) : values;
			} catch (Exception e) { /* fall through */ }
		}

		try {
			return invokeViaReflection(base, property);
		} catch (Exception e) {
			throw new EolRuntimeException("Cannot resolve property '" + property + "'", e);
		}
	}

	/**
	 * The live list of values when {@code property} names a child of {@code base} with maximum
	 * cardinality greater than one, otherwise {@code null}.
	 */
	private List<?> multiValued(IBase base, String property) {
		BaseRuntimeChildDefinition child;
		try {
			BaseRuntimeElementDefinition<?> def = fhirContext.getElementDefinition(base.getClass());
			if (!(def instanceof BaseRuntimeElementCompositeDefinition<?> composite)) return null;
			child = composite.getChildByName(property);
		} catch (Exception e) {
			return null;
		}
		if (child == null || child.getMax() == 1) return null;
		try {
			if (!property.isEmpty()) {
				String getter = "get" + Character.toUpperCase(property.charAt(0)) + property.substring(1);
				Object value = base.getClass().getMethod(getter).invoke(base);
				if (value instanceof List<?> list) return list;
			}
		} catch (Exception e) { /* fall back to the field */ }
		try {
			for (Field f : getAllFields(base.getClass())) {
				Child annotation = f.getAnnotation(Child.class);
				if (annotation != null && annotation.name().equals(property) && List.class.isAssignableFrom(f.getType())) {
					f.setAccessible(true);
					Object value = f.get(base);
					if (value == null) {
						value = new ArrayList<Object>();
						f.set(base, value);
					}
					return (List<?>) value;
				}
			}
		} catch (Exception e) { /* fall through */ }
		return new ArrayList<>(child.getAccessor().getValues(base));
	}

	private Object invokeViaReflection(IBase base, String property) throws Exception {
		Class<?> clazz = base.getClass();
		for (Field f : getAllFields(clazz)) {
			Child child = f.getAnnotation(Child.class);
			if (child != null && child.name().equals(property)) {
				f.setAccessible(true);
				return f.get(base);
			}
		}
		String getter = "get" + Character.toUpperCase(property.charAt(0)) + property.substring(1);
		try {
			return clazz.getMethod(getter).invoke(base);
		} catch (NoSuchMethodException e) {
			return clazz.getMethod(getter + "Element").invoke(base);
		}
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
