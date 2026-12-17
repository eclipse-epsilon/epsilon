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
package org.eclipse.epsilon.emc.fhir.conformance;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.eclipse.epsilon.eol.EolModule;
import org.eclipse.epsilon.eol.exceptions.EolRuntimeException;
import org.eclipse.epsilon.evl.EvlModule;
import org.eclipse.epsilon.evl.execute.UnsatisfiedConstraint;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.junit.jupiter.api.Test;

/**
 * {@code validate()}, {@code validate(profileUrl)} and {@code evaluate(fhirpath)} (task 4.2, 4.3
 * and 5.2): a profile authored through {@link ConformanceAuthoring} (the
 * {@link AuthoringFixture#authorPatientProfile() fixture}) is snapshotted by the chain and
 * instances are validated against it, in R4 and R5. Needs the core packages in the FHIR package
 * cache (~/.fhir/packages), like the other engine tests.
 */
public class ConformanceValidationTest {

	private static final String[] VERSIONS = { "R4", "R5" };
	private static final String PROFILE = AuthoringFixture.PROFILE_URL;

	private static IBaseResource parse(AuthoringFixture f, String json) {
		return (IBaseResource) f.context.newJsonParser().parseResource(json);
	}

	private static final String VALID = "{\"resourceType\":\"Patient\","
		+ "\"name\":[{\"family\":\"Smith\",\"given\":[\"Jo\"]}],\"gender\":\"male\"}";

	private static List<Issue> errors(List<Issue> issues) {
		return issues.stream().filter(Issue::isError).collect(Collectors.toList());
	}

	// ---- end to end: author, snapshot, validate (5.2) ----

	@Test
	public void authoredProfileSnapshotsAndValidatesInstances() throws Exception {
		for (String version : VERSIONS) authoredProfileSnapshotsAndValidatesInstances(version);
	}

	private void authoredProfileSnapshotsAndValidatesInstances(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			IBaseResource sd = f.authorPatientProfile();
			// the authored profile has only a differential until the chain needs it
			assertFalse(ConformanceEngine.hasSnapshot(sd));
			IBaseResource valid = parse(f, VALID);
			List<Issue> issues = f.model.validate(valid, PROFILE);
			assertTrue(errors(issues).isEmpty(), "valid instance: " + issues);
			assertTrue(ConformanceEngine.hasSnapshot(sd), "the snapshot was generated on the way");
		}
	}

	@Test
	public void cardinalityViolationNamesTheMissingElement() throws Exception {
		for (String version : VERSIONS) cardinalityViolationNamesTheMissingElement(version);
	}

	private void cardinalityViolationNamesTheMissingElement(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			f.authorPatientProfile();
			IBaseResource noName = parse(f, "{\"resourceType\":\"Patient\",\"gender\":\"male\"}");
			List<Issue> errors = errors(f.model.validate(noName, PROFILE));
			assertFalse(errors.isEmpty(), "name is 1..*");
			Issue issue = errors.stream().filter(i -> i.message().contains("Patient.name")).findFirst().orElseThrow(
				() -> new AssertionError("no issue about Patient.name: " + errors));
			assertEquals("error", issue.severity());
			assertEquals("Patient", issue.expression());
			assertNotNull(issue.code());

			// the nested requirement: name.family is 1..1
			IBaseResource noFamily = parse(f, "{\"resourceType\":\"Patient\",\"name\":[{\"given\":[\"Jo\"]}],\"gender\":\"male\"}");
			List<Issue> nested = errors(f.model.validate(noFamily, PROFILE));
			assertTrue(nested.stream().anyMatch(i -> i.message().contains("Patient.name.family")), nested.toString());
		}
	}

	@Test
	public void requiredBindingViolationIsAnError() throws Exception {
		for (String version : VERSIONS) requiredBindingViolationIsAnError(version);
	}

	private void requiredBindingViolationIsAnError(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			f.authorPatientProfile();
			// 'other' is in administrative-gender but not in the authored value set
			IBaseResource other = parse(f, "{\"resourceType\":\"Patient\",\"name\":[{\"family\":\"S\"}],\"gender\":\"other\"}");
			List<Issue> errors = errors(f.model.validate(other, PROFILE));
			assertTrue(errors.stream().anyMatch(i -> i.message().contains("AuthoredGender") && i.expression().startsWith("Patient.gender")),
				"binding violation on gender: " + errors);
		}
	}

	@Test
	public void invariantFailureReportsTheConstraintKey() throws Exception {
		for (String version : VERSIONS) invariantFailureReportsTheConstraintKey(version);
	}

	private void invariantFailureReportsTheConstraintKey(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			IBaseResource sd = f.authorPatientProfile();
			// an invariant defined on the profile itself, added to the authored name element
			if (sd instanceof org.hl7.fhir.r4.model.StructureDefinition s) {
				var c = ((org.hl7.fhir.r4.model.ElementDefinition) f.element(sd, "Patient.name")).addConstraint();
				c.setKey("ex-1").setSeverity(org.hl7.fhir.r4.model.ElementDefinition.ConstraintSeverity.ERROR)
					.setHuman("a name has a given name").setExpression("given.exists()");
			} else {
				var c = ((org.hl7.fhir.r5.model.ElementDefinition) f.element(sd, "Patient.name")).addConstraint();
				c.setKey("ex-1").setSeverity(org.hl7.fhir.r5.model.ElementDefinition.ConstraintSeverity.ERROR)
					.setHuman("a name has a given name").setExpression("given.exists()");
			}
			f.model.invalidate();
			IBaseResource noGiven = parse(f, "{\"resourceType\":\"Patient\",\"name\":[{\"family\":\"S\"}],\"gender\":\"male\"}");
			List<Issue> errors = errors(f.model.validate(noGiven, PROFILE));
			Issue issue = errors.stream().filter(i -> "ex-1".equals(i.key())).findFirst().orElseThrow(
				() -> new AssertionError("no ex-1 issue: " + errors));
			assertTrue(issue.message().contains("a name has a given name"), issue.message());
			assertTrue(issue.expression().startsWith("Patient.name"), issue.expression());

			// the instance with a given name passes the invariant
			IBaseResource ok = parse(f, VALID);
			assertTrue(errors(f.model.validate(ok, PROFILE)).isEmpty());
		}
	}

	@Test
	public void baseSpecInvariantIsReportedWithItsKey() throws Exception {
		for (String version : VERSIONS) baseSpecInvariantIsReportedWithItsKey(version);
	}

	private void baseSpecInvariantIsReportedWithItsKey(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			f.authorPatientProfile();
			// Patient.contact has invariant pat-1 in the base specification
			IBaseResource bad = parse(f, "{\"resourceType\":\"Patient\",\"name\":[{\"family\":\"S\"}],\"gender\":\"male\",\"contact\":[{\"gender\":\"male\"}]}");
			List<Issue> errors = errors(f.model.validate(bad, PROFILE));
			assertTrue(errors.stream().anyMatch(i -> "pat-1".equals(i.key())), errors.toString());
		}
	}

	@Test
	public void validateWithoutProfileUsesTheBaseDefinition() throws Exception {
		for (String version : VERSIONS) validateWithoutProfileUsesTheBaseDefinition(version);
	}

	private void validateWithoutProfileUsesTheBaseDefinition(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			f.authorPatientProfile();
			// no name: fine against core Patient, an error against the authored profile
			IBaseResource noName = parse(f, "{\"resourceType\":\"Patient\",\"gender\":\"male\"}");
			assertTrue(errors(f.model.validate(noName, null)).isEmpty());
			assertFalse(errors(f.model.validate(noName, PROFILE)).isEmpty());
		}
	}

	@Test
	public void conformanceResourcesAreValidatedByTheSameEngine() throws Exception {
		for (String version : VERSIONS) conformanceResourcesAreValidatedByTheSameEngine(version);
	}

	private void conformanceResourcesAreValidatedByTheSameEngine(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			IBaseResource sd = f.authorPatientProfile();
			List<Issue> issues = f.model.validate(sd, null);
			assertTrue(errors(issues).isEmpty(), "a valid authored profile validates clean: " + issues);
			// break it: a StructureDefinition needs a url
			IBaseResource broken = parse(f, "{\"resourceType\":\"StructureDefinition\",\"name\":\"X\",\"status\":\"draft\",\"kind\":\"resource\",\"abstract\":false,\"type\":\"Patient\"}");
			assertTrue(errors(f.model.validate(broken, null)).stream().anyMatch(i -> i.message().contains("url")), "missing url reported");
		}
	}

	@Test
	public void unresolvedProfileIsAnErrorNotAPass() throws Exception {
		for (String version : VERSIONS) unresolvedProfileIsAnErrorNotAPass(version);
	}

	private void unresolvedProfileIsAnErrorNotAPass(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			f.authorPatientProfile();
			IBaseResource ok = parse(f, VALID);
			assertTrue(errors(f.model.validate(ok, PROFILE)).isEmpty());
			for (String url : new String[] { "http://x/nope", PROFILE + "|1.0" }) {
				List<Issue> errors = errors(f.model.validate(ok, url));
				assertTrue(errors.stream().anyMatch(i -> i.message().contains(url) && i.message().contains("could not be found")), url + ": " + errors);
			}
			// the same URL in meta.profile already was an error
			IBaseResource viaMeta = parse(f, "{\"resourceType\":\"Patient\",\"meta\":{\"profile\":[\"http://x/nope\"]},\"gender\":\"male\"}");
			assertFalse(errors(f.model.validate(viaMeta, null)).isEmpty());
		}
	}

	/** The scenario's own context type: EVL over the StructureDefinitions, with the documented idiom. */
	@Test
	public void evlOverStructureDefinitions() throws Exception {
		for (String version : VERSIONS) evlOverStructureDefinitions(version);
	}

	private void evlOverStructureDefinitions(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			f.authorPatientProfile();
			EvlModule module = new EvlModule();
			module.parse("context StructureDefinition {\n"
				+ "  constraint FhirValid {\n"
				+ "    guard : self.url = '" + PROFILE + "'\n"
				+ "    check : self.validate().select(i | i.severity = 'error' or i.severity = 'fatal').isEmpty()\n"
				+ "    message : self.validate().collect(i | i.getMessage()).concat('; ')\n"
				+ "  }\n"
				+ "}\n");
			assertTrue(module.getParseProblems().isEmpty(), module.getParseProblems().toString());
			module.getContext().getModelRepository().addModel(f.model);
			module.getContext().getOperationContributorRegistry().add(new ConformanceValidationContributor());
			module.execute();
			assertTrue(module.getContext().getUnsatisfiedConstraints().isEmpty(), module.getContext().getUnsatisfiedConstraints().toString());
		}
	}

	/** Mutation through EOL (the property setter) is seen by the next validate(), with no manual invalidate(). */
	@Test
	public void eolMutationIsVisibleToValidate() throws Exception {
		for (String version : VERSIONS) eolMutationIsVisibleToValidate(version);
	}

	private void eolMutationIsVisibleToValidate(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			f.authorPatientProfile();
			IBaseResource vs = f.createValueSet("http://example.org/ValueSet/Mutable");
			Object before = f.eol(vs, "return p.validate().select(i | i.severity = 'error').size();");
			// an invalid status code through EOL
			f.eol(vs, "p.status = null; return 1;");
			Object after = f.eol(vs, "return p.validate().select(i | i.severity = 'error').size();");
			assertTrue(((Number) after).intValue() > ((Number) before).intValue(), "before " + before + ", after " + after);
			f.eol(vs, "p.status = 'draft'; return 1;");
			assertEquals(before, f.eol(vs, "return p.validate().select(i | i.severity = 'error').size();"));
		}
	}

	// ---- FHIRPath ----

	@Test
	public void fhirPathOnAResourceAndOnAnElement() throws Exception {
		for (String version : VERSIONS) fhirPathOnAResourceAndOnAnElement(version);
	}

	private void fhirPathOnAResourceAndOnAnElement(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			IBaseResource patient = parse(f, "{\"resourceType\":\"Patient\",\"name\":[{\"family\":\"Smith\",\"given\":[\"Jo\",\"Al\"]},{\"family\":\"Jones\"}]}");
			assertEquals(List.of("Smith", "Jones"), f.eol(patient, "return p.evaluate('name.family');"));
			assertEquals(List.of(true), f.eol(patient, "return p.evaluate('name.exists()');"));
			assertEquals(List.of(3), f.eol(patient, "return p.evaluate('name.given.count() + 1');"));
			// on an element
			assertEquals(List.of("Jo", "Al"), f.eol(patient, "return p.name.first().evaluate('given');"));
			assertEquals(List.of("Smith"), f.eol(patient, "return p.name.first().evaluate('family');"));
			// on a loaded conformance resource
			IBaseResource sd = f.authorPatientProfile();
			assertEquals(List.of(PROFILE), f.eol(sd, "return p.evaluate('url');"));
		}
	}

	@Test
	public void invalidFhirPathIsAnEolError() throws Exception {
		for (String version : VERSIONS) invalidFhirPathIsAnEolError(version);
	}

	private void invalidFhirPathIsAnEolError(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			IBaseResource patient = parse(f, "{\"resourceType\":\"Patient\"}");
			EolRuntimeException e = assertThrows(EolRuntimeException.class, () -> f.eol(patient, "return p.evaluate('name.(');"));
			assertTrue(e.getMessage().contains("FHIRPath 'name.('"), e.getMessage());
		}
	}

	// ---- EOL and EVL ----

	@Test
	public void issuesAreNavigableFromEol() throws Exception {
		for (String version : VERSIONS) issuesAreNavigableFromEol(version);
	}

	private void issuesAreNavigableFromEol(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			f.authorPatientProfile();
			IBaseResource noName = parse(f, "{\"resourceType\":\"Patient\",\"gender\":\"male\"}");
			assertEquals(Boolean.TRUE, f.eol(noName, "return p.validate('" + PROFILE + "').exists(i | i.severity = 'error' and i.getMessage().contains('Patient.name'));"));
			assertEquals(Boolean.TRUE, f.eol(noName, "return p.validate('" + PROFILE + "').select(i | i.severity = 'error').notEmpty();"));
			assertEquals(Boolean.TRUE, f.eol(parse(f, VALID), "return p.validate('" + PROFILE + "').select(i | i.severity = 'error').isEmpty();"));
		}
	}

	/**
	 * The documented idiom, in real EVL over the model's ValueSets: the authored one passes, one
	 * without a status fails with the validator's message in the constraint message.
	 */
	@Test
	public void evlCritiqueOverValidate() throws Exception {
		for (String version : VERSIONS) evlCritiqueOverValidate(version);
	}

	private void evlCritiqueOverValidate(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			f.authorPatientProfile(); // creates the value set AuthoredGender
			IBaseResource broken = f.createValueSet("http://example.org/ValueSet/Broken");
			clearStatus(broken);
			EvlModule module = new EvlModule();
			module.parse("context ValueSet {\n"
				+ "  critique FhirValid {\n"
				+ "    check : self.validate().select(i | i.severity = 'error' or i.severity = 'fatal').isEmpty()\n"
				+ "    message : 'Invalid: ' + self.validate().select(i | i.severity = 'error').collect(i | i.getMessage()).concat('; ')\n"
				+ "  }\n"
				+ "}\n");
			assertTrue(module.getParseProblems().isEmpty(), module.getParseProblems().toString());
			module.getContext().getModelRepository().addModel(f.model);
			module.getContext().getOperationContributorRegistry().add(new ConformanceValidationContributor());
			module.execute();
			List<UnsatisfiedConstraint> unsatisfied = List.copyOf(module.getContext().getUnsatisfiedConstraints());
			assertEquals(1, unsatisfied.size(), unsatisfied.toString());
			assertEquals("FhirValid", unsatisfied.get(0).getConstraint().getName());
			assertTrue(unsatisfied.get(0).getMessage().startsWith("Invalid: "), unsatisfied.get(0).getMessage());
			assertTrue(unsatisfied.get(0).getMessage().contains("status"), unsatisfied.get(0).getMessage());
			assertTrue(unsatisfied.get(0).getInstance() == broken, "reported for the broken value set");
		}
	}

	private static void clearStatus(IBaseResource vs) {
		if (vs instanceof org.hl7.fhir.r4.model.ValueSet v) v.setStatus(null);
		else ((org.hl7.fhir.r5.model.ValueSet) vs).setStatus(null);
	}

	@Test
	public void registeredInPluginXml() throws Exception {
		var doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new java.io.File("plugin.xml"));
		var kids = doc.getElementsByTagName("operationContributor");
		boolean registered = false;
		for (int i = 0; i < kids.getLength(); i++) {
			String clazz = ((org.w3c.dom.Element) kids.item(i)).getAttribute("class");
			if (clazz.endsWith(".ConformanceValidationContributor")) {
				assertNotNull(Class.forName(clazz).getDeclaredConstructor().newInstance());
				registered = true;
			}
		}
		assertTrue(registered, "ConformanceValidationContributor registered as an operationContributor in plugin.xml (extension point org.eclipse.epsilon.common.dt.operationContributor)");
	}

	@Test
	public void constraintKeyIsReadFromTheValidatorMessage() {
		assertEquals("pat-1", ConformanceEngine.constraintKey("Constraint failed: pat-1: 'SHALL at least contain a contact's details'"));
		assertEquals("ex-1", ConformanceEngine.constraintKey("Profile http://x (defined in y): Constraint failed: ex-1: 'a'"));
		assertNull(ConformanceEngine.constraintKey("Patient.name: minimum required = 1, but only found 0"));
		assertNull(ConformanceEngine.constraintKey(null));
	}

	// ---- no network ----

	@Test
	public void defaultConfigurationMakesNoNetworkRequests() throws Exception {
		for (String version : VERSIONS) defaultConfigurationMakesNoNetworkRequests(version);
	}

	private void defaultConfigurationMakesNoNetworkRequests(String version) throws Exception {
		ProxySelector previous = ProxySelector.getDefault();
		AtomicInteger requests = new AtomicInteger();
		ProxySelector.setDefault(new ProxySelector() {
			@Override public List<java.net.Proxy> select(URI uri) {
				requests.incrementAndGet();
				return List.of(java.net.Proxy.NO_PROXY);
			}
			@Override public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {}
		});
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			f.authorPatientProfile();
			f.model.validate(parse(f, VALID), PROFILE);
			f.model.validate(parse(f, "{\"resourceType\":\"Patient\",\"gender\":\"other\"}"), PROFILE);
			f.model.evaluate(parse(f, VALID), "name.family");
			assertEquals(0, requests.get(), "no connection attempted");
		} finally {
			ProxySelector.setDefault(previous);
		}
	}

	@Test
	public void validationIsLazy() throws Exception {
		for (String version : VERSIONS) validationIsLazy(version);
	}

	private void validationIsLazy(String version) throws Exception {
		try (AuthoringFixture f = new AuthoringFixture(version)) {
			assertFalse(f.model.isEngineBuilt(), "nothing built by load");
			f.model.validate(parse(f, VALID), null);
			assertTrue(f.model.isEngineBuilt());
		}
	}
}
