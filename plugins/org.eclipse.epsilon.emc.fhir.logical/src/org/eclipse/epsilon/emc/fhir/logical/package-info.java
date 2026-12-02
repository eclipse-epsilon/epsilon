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
 * Epsilon EMC driver for FHIR logical models.
 *
 * <p>Provides {@link FhirLogicalModelDriver}, a configuration of the conformance model
 * ({@code org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel}): a logical model's definition is
 * a HAPI {@code StructureDefinition} with {@code kind=logical}, held as a live object of the configured FHIR
 * version (R4 or R5) and navigated, indexed and validated like any other conformance resource.
 *
 * <p>Supports dual mode: loading existing logical models from FHIR JSON/XML files or a FHIR package
 * ({@code packageId}), and creating new logical models as ETL targets with serialization to FHIR JSON/FSH.
 *
 * <h2>Shape of the package</h2>
 * <p><img src="doc-files/logical-driver.svg" alt="FhirLogicalModelDriver and its collaborators">
 *
 * <p>The driver extends the conformance model; there is no metamodel of its own and no second tree
 * builder. It adds the {@code FHIRLogicalModel} model type name and properties, the filter on
 * {@code kind=logical}, the defaults of a new definition ({@code createInstance("LogicalModel")}), the type
 * aliases {@code LogicalModel} and {@code ElementNode}, writing of the definitions, and FSH.
 *
 * <p>Supporting classes: {@link LogicalModelAuthoring} (terse authoring operations for EOL/ETL, on top of the
 * conformance authoring surface), {@link NoteExtensions} (the Logimomo {@code note-*} extensions as virtual
 * properties), {@link FshSerializer} (FHIR Shorthand output), {@link FshExportCli} (the same output from
 * a plain JVM, for build pipelines) and {@link FhirLogicalModelLoadTask} (a Java helper that loads the driver
 * from properties; the Ant task for type {@code FHIRLogicalModel} does not use it).
 *
 * <p>This bundle depends on the conformance bundle. Layer 2 (instantiating logical models) is a separate
 * change ({@code openspec/changes/logical-model-instantiation/}).
 *
 * <p>Further reading in the repository: {@code docs/views/logical-view.md} (bundle structure),
 * {@code docs/philosophy/three-drivers.md} and {@code docs/views/process-view.md}.
 */
package org.eclipse.epsilon.emc.fhir.logical;
