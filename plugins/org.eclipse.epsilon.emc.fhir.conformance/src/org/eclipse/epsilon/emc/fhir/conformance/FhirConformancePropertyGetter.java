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

import org.eclipse.epsilon.emc.fhir.FhirPropertyGetter;
import org.eclipse.epsilon.eol.exceptions.EolRuntimeException;
import org.eclipse.epsilon.eol.execute.context.IEolContext;

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IPrimitiveType;

import ca.uhn.fhir.context.BaseRuntimeChildDefinition;
import ca.uhn.fhir.context.BaseRuntimeElementCompositeDefinition;
import ca.uhn.fhir.context.BaseRuntimeElementDefinition;
import ca.uhn.fhir.context.FhirContext;

/**
 * The core {@link FhirPropertyGetter} plus the computed element properties {@code children}
 * and {@code parent} (design D4); boolean primitives read as Java Booleans, {@code false} when unset.
 */
class FhirConformancePropertyGetter extends FhirPropertyGetter {

	private final FhirContext fhirContext;
	private final FhirConformanceModel model;

	FhirConformancePropertyGetter(FhirContext fhirContext, FhirConformanceModel model) {
		super(fhirContext);
		this.fhirContext = fhirContext;
		this.model = model;
	}

	@Override
	public Object invoke(Object object, String property, IEolContext context) throws EolRuntimeException {
		if (ConformanceElements.isElementDefinition(object)) {
			if ("children".equals(property)) return model.childrenOf(object);
			if ("parent".equals(property)) return model.parentOf(object);
		}
		Object computed = model.computedProperty(object, property);
		if (computed != FhirConformanceModel.UNHANDLED) return computed;
		Object value = super.invoke(object, property, context);
		if ((value == null || value instanceof IPrimitiveType<?>) && isBooleanProperty(object, property)) {
			Object bool = value == null ? null : ((IPrimitiveType<?>) value).getValue();
			return bool instanceof Boolean ? bool : Boolean.FALSE;
		}
		return value;
	}

	/**
	 * Whether the property is a boolean primitive of the HAPI object. These read as a Java
	 * {@code Boolean}, {@code false} when unset (as with HAPI's own {@code getMustSupport()}), so
	 * that predicates such as {@code ElementDefinition.all.select(e | e.mustSupport)} work: EOL
	 * accepts neither a null nor a HAPI {@code BooleanType} as a predicate result.
	 */
	private boolean isBooleanProperty(Object object, String property) {
		if (!(object instanceof IBase base)) return false;
		try {
			BaseRuntimeElementDefinition<?> definition = fhirContext.getElementDefinition(base.getClass());
			if (!(definition instanceof BaseRuntimeElementCompositeDefinition<?> composite)) return false;
			BaseRuntimeChildDefinition child = composite.getChildByName(property);
			if (child == null || child.getMax() != 1) return false;
			BaseRuntimeElementDefinition<?> type = child.getChildByName(property);
			return type != null && type.getImplementingClass() != null
				&& (org.hl7.fhir.r4.model.BooleanType.class.isAssignableFrom(type.getImplementingClass())
					|| org.hl7.fhir.r5.model.BooleanType.class.isAssignableFrom(type.getImplementingClass()));
		} catch (Exception e) {
			return false;
		}
	}
}
