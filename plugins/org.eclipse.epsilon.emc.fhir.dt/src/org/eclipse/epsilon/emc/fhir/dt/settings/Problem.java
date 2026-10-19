package org.eclipse.epsilon.emc.fhir.dt.settings;

/**
 * One finding of {@code validate()}: the property it is about and a message that names it.
 *
 * @param property the property key, e.g. {@code serverUrl}
 * @param message user-facing text
 * @param severity {@link Severity#ERROR} blocks OK in a dialog, {@link Severity#WARNING} does not
 * @param enforcedByDriver true if the driver itself fails the load for this configuration; false if
 *        the driver accepts it (typically silently loading nothing) and the rule exists for the
 *        benefit of the dialog's user
 */
public record Problem(String property, String message, Severity severity, boolean enforcedByDriver) {

	public enum Severity { ERROR, WARNING }

	public boolean isError() {
		return severity == Severity.ERROR;
	}
}
