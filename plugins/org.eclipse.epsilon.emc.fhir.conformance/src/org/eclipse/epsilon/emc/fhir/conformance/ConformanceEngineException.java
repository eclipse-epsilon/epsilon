package org.eclipse.epsilon.emc.fhir.conformance;

/**
 * A snapshot or terminology operation of a {@link FhirConformanceModel} that cannot be
 * answered: a base definition that is not loaded, a core package that is not in the package
 * cache, a value set that cannot be expanded offline. The message names the missing canonical
 * URL or system.
 */
public class ConformanceEngineException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public ConformanceEngineException(String message) {
		super(message);
	}

	public ConformanceEngineException(String message, Throwable cause) {
		super(message, cause);
	}
}
