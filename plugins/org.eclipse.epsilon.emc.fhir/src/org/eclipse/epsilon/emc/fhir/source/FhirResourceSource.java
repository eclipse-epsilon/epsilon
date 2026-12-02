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
package org.eclipse.epsilon.emc.fhir.source;

import java.util.Collection;
import org.hl7.fhir.instance.model.api.IBaseResource;

/**
 * Strategy for loading and storing FHIR resources from a particular source.
 *
 * @see FhirFileSource
 * @see FhirServerSource
 */
public interface FhirResourceSource {
	Collection<IBaseResource> loadResources() throws Exception;
	void storeResources(Collection<IBaseResource> resources) throws Exception;
}
