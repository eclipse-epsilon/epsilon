/*********************************************************************
* Copyright (c) 2026 Commonwealth Scientific and Industrial Research Organisation (CSIRO).
*
* This program and the accompanying materials are made
* available under the terms of the Eclipse Public License 2.0
* which is available at https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
**********************************************************************/
package org.eclipse.epsilon.emc.fhir.test;

import junit.framework.JUnit4TestAdapter;
import junit.framework.Test;

import org.junit.runner.RunWith;
import org.junit.runners.Suite;
import org.junit.runners.Suite.SuiteClasses;

import org.eclipse.epsilon.emc.fhir.dt.settings.FhirModelSettingsTest;
import org.eclipse.epsilon.emc.fhir.dt.settings.LogicalModelSettingsTest;
import org.eclipse.epsilon.emc.fhir.dt.settings.ConformanceModelSettingsTest;

@RunWith(Suite.class)
@SuiteClasses({
	FhirModelTest.class,
	FhirModelPropertiesTest.class,
	FhirPropertyTest.class,
	FhirMultiValuedPropertyTest.class,
	FhirDatatypeTypesTest.class,
	FhirEnumLiteralTest.class,
	FhirTypeResolverTest.class,
	FhirValidationTest.class,
	FhirServerIntegrationTest.class,
	FhirModelSettingsTest.class,
	LogicalModelSettingsTest.class,
	ConformanceModelSettingsTest.class
})
public class FhirTestSuite {

	public static Test suite() {
		return new JUnit4TestAdapter(FhirTestSuite.class);
	}

}
