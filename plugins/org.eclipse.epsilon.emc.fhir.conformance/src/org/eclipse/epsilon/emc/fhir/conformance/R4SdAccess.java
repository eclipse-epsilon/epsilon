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
import java.util.Collection;
import java.util.List;

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.ElementDefinition;
import org.hl7.fhir.r4.model.Enumerations.BindingStrength;
import org.hl7.fhir.r4.model.Enumerations.PublicationStatus;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.StructureDefinition;
import org.hl7.fhir.r4.model.StructureDefinition.StructureDefinitionKind;
import org.hl7.fhir.r4.model.StructureDefinition.TypeDerivationRule;
import org.hl7.fhir.r4.model.ValueSet;

/**
 * {@link SdAccess} over the HAPI R4 structures ({@code org.hl7.fhir.r4.model}). Stateless; the
 * R5 twin {@link R5SdAccess} has the same shape, so a change to one usually belongs in both.
 */
final class R4SdAccess implements SdAccess {

	static final R4SdAccess INSTANCE = new R4SdAccess();

	private R4SdAccess() {}

	@Override
	public void initDefinition(IBaseResource definition, String url, String name, String type, String baseUrl, String kind, String derivation) {
		StructureDefinition sd = sd(definition);
		sd.setUrl(url);
		sd.setName(name);
		sd.setStatus(PublicationStatus.DRAFT);
		sd.setKind(StructureDefinitionKind.fromCode(kind));
		sd.setAbstract(false);
		sd.setType(type);
		sd.setBaseDefinition(baseUrl);
		sd.setDerivation(TypeDerivationRule.fromCode(derivation));
	}

	private static StructureDefinition sd(IBaseResource r) { return (StructureDefinition) r; }
	private static ElementDefinition ed(IBase e) { return (ElementDefinition) e; }

	@Override public String url(IBaseResource definition) { return sd(definition).getUrl(); }
	@Override public void setUrl(IBaseResource definition, String url) { sd(definition).setUrl(url); }
	@Override public String name(IBaseResource definition) { return sd(definition).getName(); }
	@Override public String title(IBaseResource definition) { return sd(definition).getTitle(); }
	@Override public String description(IBaseResource definition) { return sd(definition).getDescription(); }
	@Override public String type(IBaseResource definition) { return sd(definition).getType(); }
	@Override public void setDefinitionType(IBaseResource definition, String type) { sd(definition).setType(type); }
	@Override public String baseDefinition(IBaseResource definition) { return sd(definition).getBaseDefinition(); }
	@Override public String derivation(IBaseResource definition) {
		return sd(definition).hasDerivation() ? sd(definition).getDerivation().toCode() : null;
	}
	@Override public String kind(IBaseResource definition) {
		return sd(definition).hasKind() ? sd(definition).getKind().toCode() : null;
	}

	@Override
	public IBaseResource copy(IBaseResource definition) { return sd(definition).copy(); }

	@Override
	public void fillMissingBase(IBaseResource definition) {
		for (ElementDefinition e : sd(definition).getSnapshot().getElement()) {
			if (e.hasBase() || e.getPath() == null) continue;
			e.getBase().setPath(e.getPath().contains(".") ? e.getPath() : "Base").setMin(e.getMin())
				.setMax(e.hasMax() && !e.getMax().isBlank() ? e.getMax() : "*");
		}
	}

	@Override
	public void copyElements(IBaseResource definition, boolean fromDifferential) {
		StructureDefinition sd = sd(definition);
		List<ElementDefinition> from = fromDifferential ? sd.getDifferential().getElement() : sd.getSnapshot().getElement();
		List<ElementDefinition> copies = new ArrayList<>();
		for (ElementDefinition e : from) copies.add(e.copy());
		if (fromDifferential) sd.getSnapshot().setElement(copies);
		else sd.getDifferential().setElement(copies);
	}

	@Override
	public List<Mapping> mappings(IBaseResource definition) {
		List<Mapping> result = new ArrayList<>();
		for (StructureDefinition.StructureDefinitionMappingComponent m : sd(definition).getMapping()) {
			result.add(new Mapping(m.getIdentity(), m.getUri(), m.getName(), null));
		}
		return result;
	}

	@Override
	public void declareMapping(IBaseResource definition, String identity, String uri, String name) {
		StructureDefinition.StructureDefinitionMappingComponent m = sd(definition).addMapping();
		m.setIdentity(identity);
		m.setUri(uri);
		m.setName(name);
	}

	@Override public IBase newElement() { return new ElementDefinition(); }

	@Override
	public ElementView view(IBase element) {
		ElementDefinition e = ed(element);
		List<String> types = new ArrayList<>();
		for (ElementDefinition.TypeRefComponent t : e.getType()) types.add(t.getCode());
		List<Mapping> mappings = new ArrayList<>();
		for (ElementDefinition.ElementDefinitionMappingComponent m : e.getMapping()) {
			mappings.add(new Mapping(m.getIdentity(), null, null, m.getMap()));
		}
		return new ElementView(e.getPath(), e.getMin(), e.getMax(), types, e.getShort(),
			bindingValueSet(element), bindingStrength(element), mappings);
	}

	@Override
	@SuppressWarnings("unchecked")
	public List<IBase> elements(IBaseResource definition, boolean differential) {
		StructureDefinition sd = sd(definition);
		return (List<IBase>) (List<?>) (differential ? sd.getDifferential().getElement() : sd.getSnapshot().getElement());
	}

	@Override
	public IBase addElement(IBaseResource definition, boolean differential, int index, String id, String path) {
		ElementDefinition element = new ElementDefinition();
		element.setId(id);
		element.setPath(path);
		elements(definition, differential).add(index, element);
		return element;
	}

	@Override public String id(IBase element) { return ed(element).getId(); }
	@Override public String path(IBase element) { return ed(element).getPath(); }
	@Override public String sliceName(IBase element) { return ed(element).getSliceName(); }
	@Override public void setSliceName(IBase element, String sliceName) { ed(element).setSliceName(sliceName); }

	@Override
	public void setType(IBase element, String code) {
		ed(element).getType().clear();
		ed(element).addType().setCode(code);
	}

	@Override
	public boolean hasDefinition(IBase element) {
		return ed(element).hasDefinition() && !ed(element).getDefinition().isBlank();
	}

	@Override
	public boolean hasCardinality(IBase element) {
		return ed(element).hasMinElement() && ed(element).hasMax() && !ed(element).getMax().isBlank();
	}

	@Override
	public void setCardinality(IBase element, int min, String max) {
		ed(element).setMin(min);
		ed(element).setMax(max);
	}

	@Override
	public void setBinding(IBase element, String valueSetUrl, String strength) {
		ElementDefinition.ElementDefinitionBindingComponent binding = new ElementDefinition.ElementDefinitionBindingComponent();
		binding.setStrength(BindingStrength.fromCode(strength.toLowerCase()));
		binding.setValueSet(valueSetUrl);
		ed(element).setBinding(binding);
	}

	@Override
	public String bindingValueSet(IBase element) {
		return ed(element).hasBinding() && ed(element).getBinding().hasValueSet() ? ed(element).getBinding().getValueSet() : null;
	}

	@Override
	public String bindingStrength(IBase element) {
		return ed(element).hasBinding() && ed(element).getBinding().hasStrength() ? ed(element).getBinding().getStrength().toCode() : null;
	}

	@Override
	public void addMapping(IBase element, String identity, String map) {
		ed(element).addMapping().setIdentity(identity).setMap(map);
	}

	@Override
	public boolean hasSlicing(IBase element) {
		return ed(element).hasSlicing();
	}

	@Override
	public void setSlicing(IBase element, String discriminatorType, String discriminatorPath, String rules) {
		ElementDefinition.ElementDefinitionSlicingComponent slicing = new ElementDefinition.ElementDefinitionSlicingComponent();
		slicing.addDiscriminator().setType(ElementDefinition.DiscriminatorType.fromCode(discriminatorType)).setPath(discriminatorPath);
		slicing.setRules(ElementDefinition.SlicingRules.fromCode(rules));
		ed(element).setSlicing(slicing);
	}

	@Override
	public String getExtension(IBase holder, String url) {
		Extension extension = holder instanceof ElementDefinition e ? e.getExtensionByUrl(url) : ((StructureDefinition) holder).getExtensionByUrl(url);
		return extension != null && extension.hasValue() && extension.getValue().isPrimitive() ? extension.getValue().primitiveValue() : null;
	}

	@Override
	public void setExtension(IBase holder, String url, String value) {
		if (holder instanceof ElementDefinition e) {
			e.setExtension(without(e.getExtension(), url));
			if (value != null) e.addExtension(url, new StringType(value));
		} else {
			StructureDefinition s = (StructureDefinition) holder;
			s.setExtension(without(s.getExtension(), url));
			if (value != null) s.addExtension(url, new StringType(value));
		}
	}

	private static List<Extension> without(List<Extension> extensions, String url) {
		List<Extension> kept = new ArrayList<>();
		for (Extension x : extensions) if (!url.equals(x.getUrl())) kept.add(x);
		return kept;
	}

	@Override
	public void initValueSet(IBaseResource valueSet, String url, String name) {
		ValueSet vs = (ValueSet) valueSet;
		vs.setUrl(url);
		vs.setName(name);
		vs.setStatus(PublicationStatus.DRAFT);
	}

	@Override
	public void include(IBaseResource valueSet, String system, Collection<String> codes) {
		ValueSet vs = (ValueSet) valueSet;
		ValueSet.ConceptSetComponent include = null;
		for (ValueSet.ConceptSetComponent candidate : vs.getCompose().getInclude()) {
			if (system.equals(candidate.getSystem()) && !candidate.hasFilter() && !candidate.hasValueSet()) {
				include = candidate;
				break;
			}
		}
		if (include == null) include = vs.getCompose().addInclude().setSystem(system);
		else if (codes.isEmpty()) include.getConcept().clear(); // the whole system was asked for: widen a partial include
		for (String code : codes) {
			boolean present = false;
			for (ValueSet.ConceptReferenceComponent c : include.getConcept()) present |= code.equals(c.getCode());
			if (!present) include.addConcept().setCode(code);
		}
	}

	@Override
	public List<String> includedCodes(IBaseResource valueSet, String system) {
		List<String> codes = new ArrayList<>();
		for (ValueSet.ConceptSetComponent include : ((ValueSet) valueSet).getCompose().getInclude()) {
			if (system.equals(include.getSystem())) include.getConcept().forEach(c -> codes.add(c.getCode()));
		}
		return codes;
	}
}
