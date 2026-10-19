package org.eclipse.epsilon.emc.fhir.conformance;

/**
 * A ValueSet that cannot be expanded (or checked for membership) with the loaded resources
 * and no terminology server: it depends on a CodeSystem or ValueSet that is not available.
 * Raised instead of returning an empty expansion or silently passing.
 */
public class NotExpandableException extends ConformanceEngineException {

	private static final long serialVersionUID = 1L;

	private final String missing;

	/**
	 * @param missing the canonical URL of the unavailable CodeSystem or ValueSet (null if unknown)
	 */
	public NotExpandableException(String message, String missing) {
		super(message);
		this.missing = missing;
	}

	/**
	 * The canonical URL of the CodeSystem or ValueSet that is not available, or {@code null} when
	 * the failure has no single missing resource (for example an error reported by a terminology
	 * server).
	 */
	public String getMissing() {
		return missing;
	}
}
