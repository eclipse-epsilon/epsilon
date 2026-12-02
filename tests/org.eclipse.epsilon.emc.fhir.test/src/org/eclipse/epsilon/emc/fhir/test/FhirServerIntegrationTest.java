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
package org.eclipse.epsilon.emc.fhir.test;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.rest.client.api.IGenericClient;
import org.eclipse.epsilon.emc.fhir.FhirModel;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Observation;
import org.hl7.fhir.r4.model.Reference;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

/**
 * Integration tests against a real FHIR server.
 *
 * <p>Requires a running HAPI FHIR server. Start one with:
 * <pre>
 *   ./start-test-server.sh
 *   export FHIR_SERVER_URL=http://localhost:8080/fhir
 * </pre>
 *
 * <p>Tests are skipped when {@code FHIR_SERVER_URL} is not set.
 */
public class FhirServerIntegrationTest {

	private String serverUrl;

	@Before
	public void setUp() {
		serverUrl = System.getenv("FHIR_SERVER_URL");
		Assume.assumeNotNull("FHIR_SERVER_URL not set", serverUrl);
	}

	@Test
	public void testLoadFromServer() throws Exception {
		IGenericClient client = FhirContext.forR4().newRestfulGenericClient(serverUrl);
		Patient patient = new Patient();
		patient.addName().setFamily("LoadTest").addGiven("Patient");
		client.create().resource(patient).execute();

		FhirModel model = createServerModel("LoadTest");
		Collection<?> patients = awaitLoaded(model, "Patient", p -> true);
		assertNotNull(patients);
		assertTrue("Expected at least one Patient", patients.size() >= 1);
		model.dispose();
	}

	@Test
	public void testCreateAndReadBack() throws Exception {
		FhirModel model = createServerModel("CreateTest");
		model.load();

		Patient p = (Patient) model.createInstance("Patient");
		p.addName().setFamily("ServerCreate").addGiven("Test");
		assertTrue(model.store());

		// Reload and verify
		FhirModel model2 = createServerModel("CreateVerify");
		boolean found = !awaitLoaded(model2, "Patient",
				pt -> "ServerCreate".equals(((Patient) pt).getNameFirstRep().getFamily())).isEmpty();
		assertTrue("Created patient should be readable", found);
		model.dispose();
		model2.dispose();
	}

	@Test
	public void testMultipleResourceTypes() throws Exception {
		IGenericClient client = FhirContext.forR4().newRestfulGenericClient(serverUrl);

		Patient patient = new Patient();
		patient.addName().setFamily("MultiType").addGiven("Test");
		var outcome = client.create().resource(patient).execute();

		Observation obs = new Observation();
		obs.setStatus(Observation.ObservationStatus.FINAL);
		obs.setSubject(new Reference(outcome.getId().toUnqualifiedVersionless().getValue()));
		client.create().resource(obs).execute();

		FhirModel model = createServerModel("MultiType");
		assertFalse("Should have patients", awaitLoaded(model, "Patient", p -> true).isEmpty());
		assertFalse("Should have observations", awaitLoaded(model, "Observation", o -> true).isEmpty());
		model.dispose();
	}

	/**
	 * HAPI indexes searches asynchronously: a resource is readable by id straight after create but may
	 * not appear in search results for a few seconds, and the model loads through search. Reload until
	 * at least one resource of the type matches the predicate, or fail after 30 seconds.
	 */
	private static Collection<?> awaitLoaded(FhirModel model, String type, Predicate<Object> match) throws Exception {
		long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
		while (true) {
			model.load();
			List<Object> hits = new ArrayList<>();
			for (Object o : model.getAllOfType(type)) {
				if (match.test(o)) hits.add(o);
			}
			if (!hits.isEmpty() || System.nanoTime() > deadline) return hits;
			Thread.sleep(1000);
		}
	}

	private FhirModel createServerModel(String name) {
		FhirModel model = new FhirModel();
		model.setName(name);
		model.setFhirVersion("R4");
		model.setSourceType("server");
		model.setServerUrl(serverUrl);
		return model;
	}
}
