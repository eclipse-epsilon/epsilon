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
package org.eclipse.epsilon.emc.fhir.logical;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.List;

import org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel;
import org.eclipse.epsilon.emc.fhir.conformance.SdAccess;
import org.eclipse.epsilon.emc.fhir.conformance.SdAccess.ElementView;
import org.eclipse.epsilon.emc.fhir.conformance.SdAccess.Mapping;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;

/**
 * Generates FHIR Shorthand (FSH) text from a logical-model StructureDefinition (HAPI R4 or R5)
 * held by a conformance-based model: the elements are those of the definition's element list
 * (snapshot, or differential without a snapshot), in the tree that the model computes from their ids.
 * Can be used directly from Java or invoked via EOL/EGL.
 *
 * <p>The output format is that of the earlier Ecore-based serializer and is pinned by golden
 * files, quirks included: it nests one level only, prints a binding line for a top-level element only,
 * and prints neither a root's own cardinality nor mapping comments.
 */
public class FshSerializer {

	private final FhirConformanceModel model;

	/** @param model the model that holds the definitions; it supplies the element tree */
	public FshSerializer(FhirConformanceModel model) {
		this.model = model;
	}

	/** Serializes a logical model to a file named "&lt;name&gt;.fsh" in outDir. */
	public void writeToFile(IBaseResource definition, File outDir) throws IOException {
		outDir.mkdirs();
		try (FileWriter writer = new FileWriter(new File(outDir, SdAccess.forObject(definition).name(definition) + ".fsh"))) {
			writer.write(toFsh(definition));
		}
	}

	/**
	 * Serializes a logical-model StructureDefinition to FSH text.
	 */
	public String toFsh(IBaseResource definition) {
		SdAccess access = SdAccess.forObject(definition);
		String modelName = access.name(definition);
		StringBuilder sb = new StringBuilder();
		sb.append("Logical: ").append(modelName).append("\n");
		sb.append("Id: ").append(modelName.substring(0, 1).toLowerCase())
			.append(modelName.substring(1)).append("\n");
		if (access.title(definition) != null) {
			sb.append("Title: \"").append(access.title(definition)).append("\"\n");
		}
		if (access.description(definition) != null) {
			sb.append("Description: \"").append(access.description(definition)).append("\"\n");
		}
		sb.append("\n");

		// Elements. A root whose own name equals the model's name is a synthetic
		// wrapper representing "the resource itself" (e.g. BloodPressure's own
		// root, path "BloodPressure") — printing it would just restate what
		// "Logical: <name>" already declares, so only its children are emitted.
		// Any other root is a genuine top-level element in its own right (e.g.
		// tadpole's uml2logical.etl emits each state/transition as its own root,
		// with no wrapper at all) and must be printed directly, or it silently
		// never appears in the FSH output.
		List<IBase> roots = model.rootsOf(definition);
		for (IBase root : roots) {
			if (modelName.equals(nameOf(access.view(root)))) {
				for (IBase child : model.childrenOf(root)) {
					appendElement(sb, access, child);
				}
			} else {
				appendElement(sb, access, root);
			}
		}

		// Mappings
		for (Mapping decl : access.mappings(definition)) {
			sb.append("\n");
			sb.append("Mapping: ").append(modelName).append("To")
				.append(capitalize(decl.identity())).append("\n");
			sb.append("Source: ").append(modelName).append("\n");
			if (decl.uri() != null) {
				sb.append("Target: \"").append(decl.uri()).append("\"\n");
			}
			sb.append("Id: ").append(decl.identity()).append("-mapping\n");
			if (decl.name() != null) {
				sb.append("Title: \"").append(decl.name()).append("\"\n");
			}
			sb.append("\n");

			for (IBase root : roots) {
				appendMappings(sb, access, root, decl.identity());
			}
		}

		return sb.toString();
	}

	private void appendElement(StringBuilder sb, SdAccess access, IBase elem) {
		ElementView view = access.view(elem);
		String name = nameOf(view);
		sb.append("* ").append(name);
		appendShape(sb, view);

		// Binding. A binding without a strength reads as 'required', as the earlier model's default did.
		if (view.bindingValueSet() != null) {
			sb.append("* ").append(name).append(" from ");
			sb.append(view.bindingValueSet());
			sb.append(" (").append(view.bindingStrength() == null ? "required" : view.bindingStrength()).append(")\n");
		}

		// Children (for backbone elements, use dot notation)
		for (IBase child : model.childrenOf(elem)) {
			ElementView childView = access.view(child);
			sb.append("* ").append(name).append(".").append(nameOf(childView));
			appendShape(sb, childView);
		}
	}

	/** The cardinality, first type and short text of an element, and the line end. An unset max prints as the earlier serializer printed it ("null"). */
	private static void appendShape(StringBuilder sb, ElementView view) {
		sb.append(" ").append(view.min()).append("..").append(view.max());
		if (!view.typeCodes().isEmpty()) {
			sb.append(" ").append(view.typeCodes().get(0));
		}
		if (view.shortText() != null) {
			sb.append(" \"").append(view.shortText()).append("\"");
		}
		sb.append("\n");
	}

	private void appendMappings(StringBuilder sb, SdAccess access, IBase node, String identity) {
		ElementView view = access.view(node);
		for (Mapping mapping : view.mappings()) {
			if (identity.equals(mapping.identity())) {
				sb.append("* ").append(nameOf(view)).append(" -> \"").append(mapping.map()).append("\"\n");
			}
		}
		for (IBase child : model.childrenOf(node)) {
			appendMappings(sb, access, child, identity);
		}
	}

	/** The last segment of the element's path. */
	private static String nameOf(ElementView view) {
		String path = view.path();
		return path.contains(".") ? path.substring(path.lastIndexOf('.') + 1) : path;
	}

	private String capitalize(String s) {
		if (s == null || s.isEmpty()) return s;
		return s.substring(0, 1).toUpperCase() + s.substring(1);
	}
}
