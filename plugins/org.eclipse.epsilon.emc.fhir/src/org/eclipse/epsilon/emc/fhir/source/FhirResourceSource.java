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
