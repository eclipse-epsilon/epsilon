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

/**
 * EOL operations that need the model's validation-support chain:
 * <ul>
 *   <li>{@code sd.snapshot()}: the snapshot of a StructureDefinition, generated on first use and
 *       stored on the definition (an existing snapshot is never regenerated);</li>
 *   <li>{@code vs.expand()}: the concepts of a ValueSet's expansion;</li>
 *   <li>{@code vs.contains(system, code)}: whether the code is in the ValueSet.</li>
 * </ul>
 * A snapshot that cannot be generated, or a ValueSet that cannot be expanded offline, is an
 * error naming the missing canonical URL or system ({@link ConformanceEngineException},
 * {@link NotExpandableException}).
 *
 * <p>Registered through the {@code org.eclipse.epsilon.common.dt.operationContributor} extension
 * point (see {@code plugin.xml}); like {@link ConformanceOperationContributor} it is not
 * discovered by headless Ant tasks. It can also be constructed for one model.
 *
 * <p>The first operation on a model builds its validation-support chain (seconds, once; see
 * {@link ConformanceEngine}), after which these calls are cheap until the model's resources
 * change. The contributor does not decide anything itself: it finds the owning model (or, for a
 * resource not yet added to a model, the single available one) and delegates. Without a
 * {@code terminologyServer} nothing leaves the machine.
 *
 * <pre>
 * var sd = StructureDefinition.all.selectOne(s | s.getName() = 'PatientDerived');
 * sd.snapshot().element.size().println();
 * var vs = ValueSet.all.selectOne(v | v.getName() = 'mammals');
 * vs.expand().size().println();
 * vs.contains('http://example.org/animals', 'dog');   // true or false
 * </pre>
 */
public class ConformanceEngineContributor extends OperationContributor {

	private final FhirConformanceModel model;

	/** For extension-point registration: the model is looked up in the running module's repository. */
	public ConformanceEngineContributor() {
		this(null);
	}

	/** Bound to one model, independent of any module context. */
	public ConformanceEngineContributor(FhirConformanceModel model) {
		this.model = model;
	}

	@Override
	public boolean contributesTo(Object target) {
		return target instanceof org.hl7.fhir.r4.model.StructureDefinition
			|| target instanceof org.hl7.fhir.r5.model.StructureDefinition
			|| target instanceof org.hl7.fhir.r4.model.ValueSet
			|| target instanceof org.hl7.fhir.r5.model.ValueSet;
	}

	/** The snapshot component of the target StructureDefinition, generating it if it has none. */
	public IBase snapshot() {
		return modelOf(getTarget()).snapshot((IBaseResource) getTarget());
	}

	/** The concepts of the target ValueSet's expansion. */
	public List<IBase> expand() {
		return modelOf(getTarget()).expand((IBaseResource) getTarget());
	}

	/** Whether the code of the system is in the target ValueSet. */
	public boolean contains(String system, String code) {
		return modelOf(getTarget()).contains((IBaseResource) getTarget(), system, code);
	}

	private FhirConformanceModel modelOf(Object target) {
		List<FhirConformanceModel> models = models();
		for (FhirConformanceModel m : models) {
			if (m.owns(target)) return m;
		}
		// not (yet) added to a model: any single available model can still answer
		if (models.size() == 1) return models.get(0);
		throw new ConformanceEngineException("The resource does not belong to a FHIRConformance model");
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
