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
 * Epsilon EMC driver for FHIR conformance resources.
 *
 * <p>Provides {@link org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel}, which holds
 * StructureDefinitions, ValueSets, CodeSystems and other conformance resources as live HAPI
 * objects (R4 or R5), loaded from directories of FHIR JSON/XML, {@code .tgz} packages or the FHIR
 * package cache, and indexed by canonical URL.
 *
 * <h2>Shape of the package</h2>
 * <p><img src="doc-files/collaborators.svg" alt="Collaborators of FhirConformanceModel">
 *
 * <p>The model is the entry point and owns the resource list. It delegates three kinds of work:
 * <ul>
 *   <li><b>Loading</b> to the package-private {@code ConformanceLoader}, which only parses and
 *       hands each resource back to the model.</li>
 *   <li><b>Everything that needs the rest of the FHIR library</b> (snapshots, expansion,
 *       validation, FHIRPath) to the package-private {@code ConformanceEngine}, one per load.</li>
 *   <li><b>Element tree navigation</b> to the package-private {@code ConformanceElements}, which
 *       derives parent/child relations from the flat HAPI element lists.</li>
 * </ul>
 * Scripts reach this behaviour through four operation contributors:
 * {@link org.eclipse.epsilon.emc.fhir.conformance.ConformanceOperationContributor} (navigation,
 * {@code resolve}), {@link org.eclipse.epsilon.emc.fhir.conformance.ConformanceEngineContributor}
 * ({@code snapshot}, {@code expand}, {@code contains}),
 * {@link org.eclipse.epsilon.emc.fhir.conformance.ConformanceValidationContributor}
 * ({@code validate}, {@code evaluate}) and
 * {@link org.eclipse.epsilon.emc.fhir.conformance.ConformanceAuthoring} (creating and editing
 * profiles and value sets). The authoring operations go through a version-neutral
 * {@code SdAccess} with an R4 and an R5 implementation.
 *
 * <h2>Lifecycle in one paragraph</h2>
 * Loading parses and collects; it builds no index and, by default, no validation chain (with
 * {@code generateSnapshots=true} the load generates every snapshot and so builds the chain). Indexes and the chain
 * are built on first use and discarded when the model's resources change (a generation counter
 * links the two). The model is not thread-safe and is not persisted: {@code store()} returns
 * {@code false}.
 *
 * <p><img src="doc-files/validation-chain.svg" alt="Layers of the validation-support chain">
 *
 * <h2>Where to read more</h2>
 * Repository documentation: {@code docs/views/logical-view.md} (classes and responsibilities),
 * {@code docs/views/process-view.md} (loading, laziness, invalidation, threads),
 * {@code docs/views/scenario-view.md} (typical scripts) and {@code docs/philosophy/design-principles.md}.
 * Decisions: {@code openspec/changes/conformance-on-hapi/design.md}.
 */
package org.eclipse.epsilon.emc.fhir.conformance;
