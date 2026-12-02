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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.rest.client.api.IGenericClient;
import org.hl7.fhir.instance.model.api.IBaseBundle;
import org.hl7.fhir.instance.model.api.IBaseResource;

/**
 * Loads FHIR resources from a remote FHIR REST server via {@link IGenericClient}.
 *
 * <p>On load, searches for each configured resource type; when none is configured (null), only
 * {@code Patient} and {@code Observation} are searched, not every type. On store, creates or
 * updates resources depending on whether they have an existing ID.
 */
public class FhirServerSource implements FhirResourceSource {

	private final String serverUrl;
	private final FhirContext fhirContext;
	private final List<String> resourceTypes;

	public FhirServerSource(String serverUrl, FhirContext fhirContext, List<String> resourceTypes) {
		this.serverUrl = serverUrl;
		this.fhirContext = fhirContext;
		this.resourceTypes = resourceTypes != null ? resourceTypes : List.of("Patient", "Observation");
	}

	@Override
	public Collection<IBaseResource> loadResources() throws Exception {
		IGenericClient client = fhirContext.newRestfulGenericClient(serverUrl);
		List<IBaseResource> resources = new ArrayList<>();

		for (String type : resourceTypes) {
			try {
				// no-cache: HAPI reuses cached search results for a minute by default, so a reload right
				// after store() would otherwise not see the resources just written.
				IBaseBundle bundle = client.search().forResource(type).returnBundle(getBundleClass())
						.cacheControl(new ca.uhn.fhir.rest.api.CacheControlDirective().setNoCache(true)).execute();
				List<? extends IBaseResource> entries = ca.uhn.fhir.util.BundleUtil.toListOfResources(fhirContext, bundle);
				resources.addAll(entries);
			} catch (Exception e) {
				System.err.println("Failed to load " + type + " from server: " + e.getMessage());
			}
		}
		return resources;
	}

	@Override
	public void storeResources(Collection<IBaseResource> resources) throws Exception {
		IGenericClient client = fhirContext.newRestfulGenericClient(serverUrl);
		for (IBaseResource resource : resources) {
			if (resource.getIdElement().hasIdPart()) {
				client.update().resource(resource).execute();
			} else {
				client.create().resource(resource).execute();
			}
		}
	}

	@SuppressWarnings("unchecked")
	private Class<? extends IBaseBundle> getBundleClass() {
		try {
			return (Class<? extends IBaseBundle>) fhirContext.getResourceDefinition("Bundle").getImplementingClass();
		} catch (Exception e) {
			throw new RuntimeException("Cannot resolve Bundle class for FHIR version", e);
		}
	}
}
