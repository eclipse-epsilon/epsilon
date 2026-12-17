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
/**
 * Resource source abstraction for loading and storing FHIR resources.
 *
 * <p><img src="doc-files/sources.svg" alt="Source hierarchy diagram">
 *
 * <p>Implementations:
 * <ul>
 *   <li>{@link org.eclipse.epsilon.emc.fhir.source.FhirFileSource} — loads from JSON/XML files in a directory</li>
 *   <li>{@link org.eclipse.epsilon.emc.fhir.source.FhirServerSource} — loads from a FHIR REST server</li>
 * </ul>
 *
 * <p>{@link org.eclipse.epsilon.emc.fhir.FhirModel} picks one implementation in {@code load()}
 * from its {@code sourceType} property and keeps it, so that {@code store()} writes back to where
 * the resources came from. A source is a plain strategy: it holds no resources itself and knows
 * nothing about Epsilon. The conformance bundle does not use this package; it has its own loader.
 *
 * <p>Further reading in the repository: {@code docs/views/logical-view.md}.
 */
package org.eclipse.epsilon.emc.fhir.source;
