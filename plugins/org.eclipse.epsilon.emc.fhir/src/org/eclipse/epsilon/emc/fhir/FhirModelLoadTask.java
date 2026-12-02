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

import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.eol.exceptions.models.EolModelLoadingException;
import org.eclipse.epsilon.eol.models.IModel;

/**
 * Java helper that creates and loads a {@link FhirModel} from a {@link StringProperties}.
 *
 * <p>The Ant {@code <epsilon.loadModel type="FHIR">} task does <em>not</em> use this class, and no
 * {@code plugin.xml} or manifest refers to it: the type name {@code FHIR} is registered by the
 * {@code dt} bundle's {@code org.eclipse.epsilon.common.dt.modelType} extension, and Epsilon's
 * {@code LoadModelTask} instantiates {@link FhirModel} itself and calls
 * {@code load(properties, resolver)} with its own resolver. Nothing in this repository calls
 * {@code createModel}; it is a convenience for Java code. Note that it loads with a {@code null}
 * base path, so Epsilon's resolver turns a relative path into {@code "null" + path}.
 */
public class FhirModelLoadTask {

	public static IModel createModel(String name, StringProperties properties) throws EolModelLoadingException {
		FhirModel model = new FhirModel();
		model.setName(name);
		model.load(properties, (String) null);
		return model;
	}
}
