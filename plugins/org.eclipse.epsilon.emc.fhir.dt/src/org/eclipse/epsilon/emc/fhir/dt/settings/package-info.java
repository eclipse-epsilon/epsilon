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
 * The configuration of the three FHIR model types as plain Java: reading from and writing to
 * Epsilon {@code StringProperties}, and validation. Deliberately free of SWT and JFace so it is
 * unit-tested on a plain classpath; the configuration dialogs in
 * {@code org.eclipse.epsilon.emc.fhir.dt} only map widgets to and from these classes.
 */
package org.eclipse.epsilon.emc.fhir.dt.settings;
