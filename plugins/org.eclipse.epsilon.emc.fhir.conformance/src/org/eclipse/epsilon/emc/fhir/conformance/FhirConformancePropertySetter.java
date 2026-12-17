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

import org.eclipse.epsilon.emc.fhir.FhirPropertySetter;
import org.eclipse.epsilon.eol.exceptions.EolRuntimeException;
import org.eclipse.epsilon.eol.execute.context.IEolContext;

import ca.uhn.fhir.context.FhirContext;

/**
 * The core {@link FhirPropertySetter}, telling the model that what it derived from the
 * resources (canonical index, element tree) may be stale. This hook is the reason
 * {@code p.status = 'draft'} in a script is visible to {@code resolve()} and to the next
 * validation-chain build; it is not reached by Java code that changes HAPI objects directly.
 */
class FhirConformancePropertySetter extends FhirPropertySetter {

	private final FhirConformanceModel model;

	FhirConformancePropertySetter(FhirContext fhirContext, FhirConformanceModel model) {
		super(fhirContext);
		this.model = model;
	}

	@Override
	public void invoke(Object object, String property, Object value, IEolContext context) throws EolRuntimeException {
		try {
			if (!model.assignComputed(object, property, value)) super.invoke(object, property, value, context);
		} finally {
			model.changed();
		}
	}
}
