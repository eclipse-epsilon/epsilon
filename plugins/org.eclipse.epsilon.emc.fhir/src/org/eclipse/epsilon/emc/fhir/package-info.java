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
 * Epsilon Model Connectivity (EMC) driver for HL7 FHIR resources.
 *
 * <p>Provides {@link org.eclipse.epsilon.emc.fhir.FhirModel} as the main entry point
 * for loading, querying, and manipulating FHIR R4/R5 resources from Epsilon languages
 * (EOL, EVL, ETL, EGL).
 *
 * <p><img src="doc-files/architecture.svg" alt="Architecture diagram">
 *
 * <p>Key classes:
 * <ul>
 *   <li>{@link org.eclipse.epsilon.emc.fhir.FhirModel} — main model implementation</li>
 *   <li>{@link org.eclipse.epsilon.emc.fhir.FhirPropertyGetter} — property access via FhirTerser</li>
 *   <li>{@link org.eclipse.epsilon.emc.fhir.FhirPropertySetter} — property mutation via reflection</li>
 *   <li>{@link org.eclipse.epsilon.emc.fhir.FhirTypeResolver} — FHIR type system mapping</li>
 *   <li>{@link org.eclipse.epsilon.emc.fhir.FhirModelLoadTask} — Java helper that loads a model from properties (not used by Ant)</li>
 * </ul>
 *
 * <h2>Role in the bundle family</h2>
 * This is the <em>core</em> driver: it exposes the resources of a directory or a FHIR server as
 * live HAPI objects, with no interpretation of their meaning. The conformance bundle
 * ({@code org.eclipse.epsilon.emc.fhir.conformance}) reuses the type resolver and the property
 * getter and setter ({@link org.eclipse.epsilon.emc.fhir.FhirTypeResolver} is used directly, the
 * getter and setter are extended) but does not subclass {@code FhirModel}, because a
 * source-backed model has the wrong {@code createInstance} and {@code store} semantics for
 * conformance resources. The logical-model bundle does not depend
 * on this one.
 *
 * <p>Everything here is eager and unsynchronized: {@code load()} reads all selected resources
 * into a list, and a model is meant to be used from one thread at a time.
 *
 * <p>Further reading in the repository: {@code docs/views/logical-view.md} (bundle structure) and
 * {@code docs/philosophy/three-drivers.md} (why there are three drivers).
 */
package org.eclipse.epsilon.emc.fhir;
