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

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.eol.exceptions.models.EolModelLoadingException;
import org.eclipse.epsilon.eol.models.IModel;

/**
 * Java helper that creates and loads a {@link FhirConformanceModel} from a {@link StringProperties}.
 *
 * <p>The Ant {@code <epsilon.loadModel type="FHIRConformance">} task does <em>not</em> use this
 * class, and no {@code plugin.xml} or manifest refers to it: the type name is registered by the
 * {@code dt} bundle's {@code org.eclipse.epsilon.common.dt.modelType} extension, and Epsilon's
 * {@code LoadModelTask} instantiates the model itself and calls {@code load(properties, resolver)}.
 * It is used by tests ({@code FhirConformanceEngineTest}, {@code FhirConformanceEolTest}) and is a
 * convenience for Java code. It loads with a {@code null} base path, so a relative path in the
 * properties is resolved to {@code "null" + path}.
 *
 * @see FhirConformanceModel
 */
public class FhirConformanceModelLoadTask {

	/**
	 * Creates and loads a {@link FhirConformanceModel} with the given properties.
	 *
	 * @param name       the model name for use in Epsilon scripts
	 * @param properties configuration properties (conformanceDirectory, packageId, fhirVersion, useBaseSpec,
	 *                   generateSnapshots, terminologyServer, etc.; see {@link FhirConformanceModel})
	 * @return a loaded model instance
	 * @throws EolModelLoadingException if loading fails
	 */
	public static IModel createModel(String name, StringProperties properties) throws EolModelLoadingException {
		FhirConformanceModel model = new FhirConformanceModel();
		model.setName(name);
		model.load(properties, (String) null);
		return model;
	}
}
