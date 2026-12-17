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

import java.util.List;

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;

/**
 * Where a new element goes in the element list of a StructureDefinition, and what its path is,
 * shared by {@link ConformanceAuthoring} and the authoring operations of the logical-model driver
 * (which add to the snapshot, not the differential, of a model that has one).
 *
 * <p>A new element is inserted after the existing descendants of its parent, so the list stays in
 * document order; a slice ({@code Patient.identifier:ihi}) goes after the sliced element's
 * descendants and the slices before it, and the element gets its {@code sliceName}. The id is the
 * argument; the path is the id without its slice names. The parent must exist, except that a root
 * (a single-segment parent such as {@code Patient}, or the name of a logical model) may be absent.
 * Arguments are validated before anything changes: a malformed id, an id already in the list and an
 * unknown parent are an {@link IllegalArgumentException}.
 *
 * <p>The class has no state and does not invalidate any model: callers do that.
 */
public final class ElementPlacement {

	private ElementPlacement() {}

	/**
	 * Inserts a new element with the given id (path derived from it) into the differential or
	 * snapshot of the definition, after the existing descendants of its parent, and returns it.
	 */
	public static IBase insert(SdAccess access, IBaseResource sd, boolean differential, String id) {
		List<IBase> list = access.elements(sd, differential);
		String where = (differential ? "differential" : "snapshot") + " of " + access.url(sd);
		if (id.startsWith(".") || id.endsWith(".") || id.contains("..") || id.startsWith(":") || id.endsWith(":") || id.contains(":.")) {
			throw new IllegalArgumentException("addElement: malformed path '" + id + "'");
		}
		if (indexOfId(list, id) >= 0) {
			throw new IllegalArgumentException("addElement: '" + id + "' already exists in the " + where);
		}
		String path = id.replaceAll(":[^.]*", "");
		int lastDot = id.lastIndexOf('.');
		int lastColon = id.lastIndexOf(':');
		String slice = lastColon > lastDot ? id.substring(lastColon + 1) : null;
		int index;
		if (slice != null) {
			// A slice goes after the sliced element's descendants and the slices before it.
			if (lastDot < 0) throw new IllegalArgumentException("addElement: malformed path '" + id + "'");
			String parent = id.substring(0, lastDot);
			if (parent.contains(".") || parent.contains(":")) requireParent(list, parent, id, where);
			String sliced = id.substring(0, lastColon);
			int slicedIndex = indexOfId(list, sliced);
			index = slicedIndex >= 0 ? after(list, slicedIndex, sliced + ".", sliced + ":") : parentEnd(list, parent);
		} else if (lastDot < 0) {
			index = 0; // a root element
		} else {
			String parent = id.substring(0, lastDot);
			if (parent.contains(".") || parent.contains(":")) requireParent(list, parent, id, where);
			index = parentEnd(list, parent);
		}
		IBase element = access.addElement(sd, differential, index, id, path);
		if (slice != null) access.setSliceName(element, slice);
		return element;
	}

	/**
	 * Adds, to the differential of the definition, an element with no content for each ancestor of the element with
	 * this id that is not in it yet ({@code A.b} and {@code A.b.c} for {@code A.b.c.d}; a root is not added): the
	 * parents that {@link #insert} requires of an element added to a differential that does not list them (those of
	 * the base of the definition, say).
	 */
	public static void ensureAncestors(SdAccess access, IBaseResource sd, String id) {
		List<IBase> list = access.elements(sd, true);
		int next = id.indexOf('.');
		while ((next = id.indexOf('.', next + 1)) >= 0) {
			String ancestor = id.substring(0, next);
			if (indexOfId(list, ancestor) < 0) insert(access, sd, true, ancestor);
			list = access.elements(sd, true);
		}
	}

	private static void requireParent(List<IBase> list, String parent, String id, String where) {
		if (indexOfId(list, parent) < 0) {
			throw new IllegalArgumentException("addElement: unknown parent path '" + parent + "' for '" + id + "' in the " + where
				+ "; add the parent element first");
		}
	}

	/** The index after the parent's last descendant (or after the parent itself; the end if the parent is an absent root). */
	private static int parentEnd(List<IBase> list, String parentId) {
		int parentIndex = indexOfId(list, parentId);
		return parentIndex < 0 && !parentId.isEmpty() ? afterOrEnd(list, parentId + ".") : after(list, parentIndex, parentId + ".");
	}

	private static int afterOrEnd(List<IBase> list, String prefix) {
		int last = -1;
		for (int i = 0; i < list.size(); i++) if (ConformanceElements.effectiveId(list.get(i)).startsWith(prefix)) last = i;
		return last < 0 ? list.size() : last + 1;
	}

	private static int after(List<IBase> list, int anchor, String... prefixes) {
		int last = anchor;
		for (int i = anchor + 1; i < list.size(); i++) {
			String id = ConformanceElements.effectiveId(list.get(i));
			for (String prefix : prefixes) if (id.startsWith(prefix)) last = i;
		}
		return last + 1;
	}

	private static int indexOfId(List<IBase> list, String id) {
		for (int i = 0; i < list.size(); i++) if (ConformanceElements.effectiveId(list.get(i)).equals(id)) return i;
		return -1;
	}
}
