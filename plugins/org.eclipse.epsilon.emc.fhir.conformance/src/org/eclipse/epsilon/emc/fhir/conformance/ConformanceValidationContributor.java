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

import java.util.ArrayList;
import java.util.List;

import org.eclipse.epsilon.eol.execute.context.IEolContext;
import org.eclipse.epsilon.eol.execute.operations.contributors.OperationContributor;
import org.eclipse.epsilon.eol.models.IModel;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.instance.model.api.IPrimitiveType;

/**
 * EOL operations that run the FHIR library's validator and FHIRPath engine over the model's
 * resources (design D7):
 * <ul>
 *   <li>{@code resource.validate()}: a sequence of {@link Issue}s from validating the resource
 *       against the profiles it declares in {@code meta.profile} (or the base resource definition);
 *       for a StructureDefinition, ValueSet etc. this validates the conformance resource itself;</li>
 *   <li>{@code resource.validate(profileUrl)}: the same, also against the named profile, which
 *       may be one loaded in the model (its snapshot is generated on demand);</li>
 *   <li>{@code x.evaluate(fhirpath)}: a FHIRPath expression evaluated on a resource or on an
 *       element; the results are a collection in which primitives are unwrapped to Java values
 *       (string, boolean, integer, decimal; other primitives as their string form) and complex
 *       values stay HAPI objects. A syntax or evaluation error is raised as an error carrying the
 *       engine's message.</li>
 * </ul>
 * A validation result also contains {@code information} and {@code warning} issues (for example
 * a binding that cannot be checked offline), so the EVL idiom for "has no errors" is
 * <pre>
 * context Patient {
 *   critique ConformsToProfile {
 *     check : self.validate(profileUrl).select(i | i.severity = 'error' or i.severity = 'fatal').isEmpty()
 *     message : self.validate(profileUrl).collect(i | i.toString()).concat('; ')
 *   }
 * }
 * </pre>
 * and {@code self.validate().isEmpty()} where no issue at all is wanted.
 *
 * <p>This is separate from {@link ConformanceEngineContributor} because it applies to any
 * resource or element, not only to StructureDefinitions and ValueSets, and so has a different
 * {@code contributesTo}. Registered through the {@code org.eclipse.epsilon.common.dt.operationContributor}
 * extension point (see {@code plugin.xml}); like the other contributors it is not discovered by
 * headless Ant tasks. It can also be constructed for one model. Validation needs no network
 * unless the model has a {@code terminologyServer}.
 *
 * <p>Which model answers: the one that owns the target; for a resource that no model owns (one
 * parsed or built in the script) any model of the same FHIR version; otherwise a
 * {@link ConformanceEngineException}. {@code validate} needs a resource, not a nested element,
 * while {@code evaluate} accepts either. A requested profile that is not loaded is reported as
 * an {@code error} issue and never as a pass. FHIRPath primitives are unwrapped for EOL; complex
 * values stay HAPI objects.
 *
 * <pre>
 * patient.evaluate('name.family');        // Sequence of strings
 * patient.validate().size();              // all issues, including warnings
 * </pre>
 */
public class ConformanceValidationContributor extends OperationContributor {

	private final FhirConformanceModel model;

	/** For extension-point registration: the model is looked up in the running module's repository. */
	public ConformanceValidationContributor() {
		this(null);
	}

	/** Bound to one model, independent of any module context. */
	public ConformanceValidationContributor(FhirConformanceModel model) {
		this.model = model;
	}

	@Override
	public boolean contributesTo(Object target) {
		return target instanceof IBaseResource || (target instanceof IBase && !(target instanceof IPrimitiveType<?>));
	}

	/** The issues from validating the target resource against its declared profiles. */
	public List<Issue> validate() {
		return validate(null);
	}

	/** The issues from validating the target resource against its declared profiles and the named profile. */
	public List<Issue> validate(String profileUrl) {
		if (!(getTarget() instanceof IBaseResource resource)) {
			throw new ConformanceEngineException("validate() needs a resource, not " + getTarget());
		}
		return modelOf(resource).validate(resource, profileUrl);
	}

	/** The results of a FHIRPath expression evaluated on the target resource or element. */
	public List<Object> evaluate(String expression) {
		IBase target = (IBase) getTarget();
		List<Object> result = new ArrayList<>();
		for (IBase value : modelOf(target).evaluate(target, expression)) result.add(unwrap(value));
		return result;
	}

	private static Object unwrap(IBase value) {
		if (value instanceof IPrimitiveType<?> p) {
			Object v = p.getValue();
			if (v instanceof Boolean || v instanceof Integer || v instanceof java.math.BigDecimal || v instanceof Long) return v;
			return p.getValueAsString();
		}
		return value;
	}

	private FhirConformanceModel modelOf(IBase target) {
		List<FhirConformanceModel> models = models();
		for (FhirConformanceModel m : models) {
			if (m.owns(target)) return m;
		}
		// an instance outside every model (parsed or created in the script): a model of its FHIR version answers
		boolean r5 = target.getClass().getName().startsWith("org.hl7.fhir.r5.");
		for (FhirConformanceModel m : models) {
			if (m.getFhirVersion().equalsIgnoreCase(r5 ? "R5" : "R4")) return m;
		}
		throw new ConformanceEngineException("No FHIRConformance model of the resource's FHIR version is available");
	}

	private List<FhirConformanceModel> models() {
		List<FhirConformanceModel> result = new ArrayList<>();
		if (model != null) {
			result.add(model);
			return result;
		}
		IEolContext context = getContext();
		if (context == null || context.getModelRepository() == null) return result;
		for (IModel m : context.getModelRepository().getModels()) {
			if (ConformanceModels.unwrap(m) instanceof FhirConformanceModel c) result.add(c);
		}
		return result;
	}
}
