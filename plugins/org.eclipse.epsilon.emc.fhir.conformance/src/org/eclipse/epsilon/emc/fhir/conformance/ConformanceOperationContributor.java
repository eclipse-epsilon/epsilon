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
 * EOL operations on conformance elements and canonical values of a
 * {@link FhirConformanceModel}:
 * <ul>
 *   <li>{@code element.getChildren()} and {@code element.getParent()}: computed tree navigation
 *       over the flat element lists of a StructureDefinition (also available as the properties
 *       {@code element.children} and {@code element.parent}, through the model's property getter);</li>
 *   <li>{@code canonical.resolve()}: the loaded resource with that canonical URL
 *       (honouring {@code |version}), or null.</li>
 * </ul>
 *
 * <p>Registered through the {@code org.eclipse.epsilon.common.dt.operationContributor} extension
 * point (see {@code plugin.xml}); like {@code LogicalModelAuthoring} this is not
 * discovered by headless Ant tasks, where it must be added to the module's operation
 * contributor registry by hand. It can also be constructed for one model and used directly.
 *
 * <p>The contributor holds no state of its own. Bound to a model it answers for that model only;
 * with the no-argument constructor it searches every {@link FhirConformanceModel} in the running
 * module's repository and uses the first that {@code owns} the target element. It does not
 * compute the tree: that is {@link ConformanceElements}, reached through the model.
 *
 * <pre>
 * var name = StructureDefinition.all.first().snapshot.element.selectOne(e | e.path = 'Patient.name');
 * name.getChildren().collect(c | c.path);
 * name.getParent().path;                        // 'Patient'
 * 'http://example.org/ValueSet/x'.resolve();    // the loaded resource, or null
 * </pre>
 */
public class ConformanceOperationContributor extends OperationContributor {

	private final FhirConformanceModel model;

	/** For extension-point registration: the model is looked up in the running module's repository. */
	public ConformanceOperationContributor() {
		this(null);
	}

	/** Bound to one model, independent of any module context. */
	public ConformanceOperationContributor(FhirConformanceModel model) {
		this.model = model;
	}

	@Override
	public boolean contributesTo(Object target) {
		if (ConformanceElements.isElementDefinition(target)) return true;
		if (target instanceof org.hl7.fhir.r4.model.UriType || target instanceof org.hl7.fhir.r5.model.UriType) return true;
		return target instanceof String && !models().isEmpty();
	}

	/**
	 * The elements directly below the target element. Named {@code getChildren} because HAPI's own
	 * {@code Base.children()} (the list of its properties) would shadow an EOL operation
	 * {@code children()}; the property syntax {@code element.children} is served by the model's
	 * property getter.
	 */
	public List<IBase> getChildren() {
		for (FhirConformanceModel m : models()) {
			if (m.owns(getTarget())) return m.childrenOf(getTarget());
		}
		return new ArrayList<>();
	}

	/** The parent of the target element, or null for a root. */
	public IBase getParent() {
		for (FhirConformanceModel m : models()) {
			if (m.owns(getTarget())) return m.parentOf(getTarget());
		}
		return null;
	}

	/** The loaded resource whose canonical URL is the target value, or null if none is loaded. */
	public IBaseResource resolve() {
		Object target = getTarget();
		String value = target instanceof IPrimitiveType<?> p ? p.getValueAsString() : (String) target;
		for (FhirConformanceModel m : models()) {
			IBaseResource resolved = m.resolve(value);
			if (resolved != null) return resolved;
		}
		return null;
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
