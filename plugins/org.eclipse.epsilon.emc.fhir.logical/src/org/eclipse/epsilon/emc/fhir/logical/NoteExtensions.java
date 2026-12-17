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

import java.util.List;
import java.util.Set;

import org.eclipse.epsilon.emc.fhir.conformance.FhirConformanceModel;
import org.eclipse.epsilon.emc.fhir.conformance.SdAccess;
import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.instance.model.api.IPrimitiveType;

/**
 * The Logimomo {@code note-*} extensions
 * ({@code https://aehrc.csiro.au/fhir/StructureDefinition/note-considerations},
 * {@code note-purpose}, {@code note-misuse}) as virtual properties of the HAPI objects of a logical
 * model, so that ETL scripts keep their terse form:
 * <ul>
 *   <li>on an element: {@code considerations}, its alias {@code comment}, {@code purpose} and
 *       {@code misuse}; reading returns the extension's value or null, assigning creates or replaces the
 *       extension (a null value removes it);</li>
 *   <li>on a logical-model StructureDefinition: {@code purpose} and {@code misuse}, kept on the first
 *       root element (the extension of the same name there), or on the StructureDefinition itself while
 *       the model has no element yet.</li>
 * </ul>
 *
 * <p>This is an adapter: the values live in HAPI extensions on the held objects, so they are stored
 * with the model and are read back by a later load, with no state of their own. Values are strings;
 * an existing extension of another primitive type is read as its text and written back as a string
 * when assigned.
 *
 * <p>{@code comment} and {@code purpose} are also real HAPI properties (ElementDefinition.comment,
 * StructureDefinition.purpose). So that nothing is hidden, a read of either returns the note
 * extension when there is one and otherwise leaves the HAPI property to be read as usual (the
 * methods here return {@link #NOT_A_NOTE}); an assignment always goes to the extension.
 *
 * <p>The legacy {@code note:misuse} mapping of the earlier Ecore-backed driver is not interpreted:
 * it is an ordinary mapping. Use {@code misuse} instead.
 */
public final class NoteExtensions {

	public static final String URL_PREFIX = "https://aehrc.csiro.au/fhir/StructureDefinition/note-";
	public static final String CONSIDERATIONS = "considerations";
	public static final String PURPOSE = "purpose";
	public static final String MISUSE = "misuse";

	/** Returned by {@link #read} for a property that is not a note property of that object, or is left to HAPI. */
	public static final Object NOT_A_NOTE = new Object();

	private static final Set<String> ELEMENT_NOTES = Set.of(CONSIDERATIONS, "comment", PURPOSE, MISUSE);
	private static final Set<String> DEFINITION_NOTES = Set.of(PURPOSE, MISUSE);

	private NoteExtensions() {}

	/** The extension url of a note ({@code considerations}, {@code purpose}, {@code misuse}). */
	public static String url(String note) {
		return URL_PREFIX + note;
	}

	/** The note's value on an element, or null. */
	public static String get(IBase element, String note) {
		return SdAccess.forObject(element).getExtension(element, url(note));
	}

	/** Sets (or, with null, removes) the note on an element. */
	public static void set(IBase element, String note, String value) {
		SdAccess.forObject(element).setExtension(element, url(note), value);
	}

	/**
	 * The note's value for a logical-model StructureDefinition: that of the first root element that has it, else the
	 * one on the definition itself, else null.
	 */
	public static String get(FhirConformanceModel model, IBaseResource definition, String note) {
		for (IBase root : model.rootsOf(definition)) {
			String value = get(root, note);
			if (value != null) return value;
		}
		return SdAccess.forObject(definition).getExtension(definition, url(note));
	}

	/**
	 * Sets the note for a logical-model StructureDefinition: on its first root element, or on the definition
	 * when it has no element yet. A note on the definition is removed when there is a root to hold it.
	 */
	public static void set(FhirConformanceModel model, IBaseResource definition, String note, String value) {
		List<IBase> roots = model.rootsOf(definition);
		if (roots.isEmpty()) {
			SdAccess.forObject(definition).setExtension(definition, url(note), value);
		} else {
			set(roots.get(0), note, value);
			SdAccess.forObject(definition).setExtension(definition, url(note), null);
		}
	}

	/** The value of a note property of {@code target}, or {@link #NOT_A_NOTE}. */
	public static Object read(FhirConformanceModel model, Object target, String property) {
		if (target instanceof IBase element && isElement(target) && ELEMENT_NOTES.contains(property)) {
			String value = get(element, "comment".equals(property) ? CONSIDERATIONS : property);
			return value != null || !"comment".equals(property) ? value : NOT_A_NOTE;
		}
		if (target instanceof IBaseResource definition && isDefinition(target) && DEFINITION_NOTES.contains(property)) {
			String value = get(model, definition, property);
			return value != null || !PURPOSE.equals(property) ? value : NOT_A_NOTE;
		}
		return NOT_A_NOTE;
	}

	/** Assigns a note property of {@code target}; false if it is not one. */
	public static boolean write(FhirConformanceModel model, Object target, String property, Object value) {
		String text = text(value);
		if (target instanceof IBase element && isElement(target) && ELEMENT_NOTES.contains(property)) {
			set(element, "comment".equals(property) ? CONSIDERATIONS : property, text);
			return true;
		}
		if (target instanceof IBaseResource definition && isDefinition(target) && DEFINITION_NOTES.contains(property)) {
			set(model, definition, property, text);
			return true;
		}
		return false;
	}

	private static String text(Object value) {
		if (value == null) return null;
		if (value instanceof IPrimitiveType<?> primitive) return primitive.getValueAsString();
		return value.toString();
	}

	private static boolean isElement(Object o) {
		return o instanceof org.hl7.fhir.r4.model.ElementDefinition || o instanceof org.hl7.fhir.r5.model.ElementDefinition;
	}

	private static boolean isDefinition(Object o) {
		return o instanceof org.hl7.fhir.r4.model.StructureDefinition || o instanceof org.hl7.fhir.r5.model.StructureDefinition;
	}
}
