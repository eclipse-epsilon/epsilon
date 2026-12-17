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
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.hl7.fhir.instance.model.api.IBase;
import org.hl7.fhir.instance.model.api.IBaseResource;

import ca.uhn.fhir.context.FhirContext;

/**
 * The flattened {@code ElementDefinition}s of the loaded StructureDefinitions (snapshot
 * elements, or differential elements when there is no snapshot) and the computed parent/child
 * relation between them (design D4).
 *
 * <p>HAPI keeps element lists flat; the tree is derived from element ids (falling back to the
 * path, plus {@code :sliceName} on the last segment, when an element has no id). A specialisation
 * that wants the tree of paths ({@link FhirConformanceModel#treeFollowsPaths}) has an id used only if it
 * is path-like, see {@link #treeId}. The parent of an
 * element is the element named by its id minus the last segment, or the nearest ancestor present
 * in the list. A slice ({@code Patient.identifier:ihi}) is therefore a sibling of the element it
 * slices, and its children are the elements whose ids extend its own id. Elements without an
 * ancestor in the list (such as {@code Patient}) are roots; a list may have several.
 */
final class ConformanceElements {

	/**
	 * The StructureDefinition an element belongs to, and the live HAPI list it sits in. The tree
	 * is derived from that list and checked against it on every use, so elements added, removed
	 * or renamed through the HAPI API show up without telling the model.
	 */
	static final class Owner {
		final IBaseResource definition;
		final boolean differential;
		final boolean followPaths;
		private Tree tree;

		Owner(IBaseResource definition, boolean differential, boolean followPaths) {
			this.definition = definition;
			this.differential = differential;
			this.followPaths = followPaths;
		}

		List<IBase> list() { return elementList(definition, differential); }

		boolean contains(IBase element) {
			for (IBase e : list()) if (e == element) return true;
			return false;
		}

		Tree tree() {
			List<IBase> list = list();
			if (tree == null || !tree.describes(list)) tree = Tree.of(list, followPaths);
			return tree;
		}

		void invalidate() { tree = null; }
	}

	/**
	 * The owners of all elements, in StructureDefinition load order. {@code all} holds the
	 * elements of the snapshots (or differentials without a snapshot); {@code owners} also
	 * contains the differential elements of a StructureDefinition that has a snapshot, so that
	 * they have relatives too.
	 */
	static final class Index {
		final List<IBase> all = new ArrayList<>();
		final Map<IBase, Owner> owners = new IdentityHashMap<>();

		void invalidateTrees() {
			for (Owner owner : new java.util.HashSet<>(owners.values())) owner.invalidate();
		}
	}

	static final class Tree {
		private final IBase[] elements;
		private final String[] ids;
		private final boolean followPaths;
		private final Map<IBase, IBase> parents = new IdentityHashMap<>();
		private final Map<IBase, List<IBase>> children = new IdentityHashMap<>();

		private Tree(List<IBase> list, boolean followPaths) {
			this.followPaths = followPaths;
			elements = list.toArray(new IBase[0]);
			ids = new String[elements.length];
			for (int i = 0; i < elements.length; i++) ids[i] = treeId(elements[i], followPaths);
		}

		static Tree of(List<IBase> list, boolean followPaths) {
			Tree tree = new Tree(list, followPaths);
			Map<String, IBase> byId = new HashMap<>();
			for (int i = 0; i < tree.elements.length; i++) byId.putIfAbsent(tree.ids[i], tree.elements[i]);
			for (int i = 0; i < tree.elements.length; i++) {
				IBase element = tree.elements[i];
				IBase parent = findParent(tree.ids[i], byId);
				if (parent == null || parent == element) continue;
				tree.parents.put(element, parent);
				tree.children.computeIfAbsent(parent, k -> new ArrayList<>()).add(element);
			}
			return tree;
		}

		/** Whether the list still has the elements, in the order and with the ids this tree was built from. */
		boolean describes(List<IBase> list) {
			if (list.size() != elements.length) return false;
			for (int i = 0; i < elements.length; i++) {
				IBase element = list.get(i);
				if (element != elements[i] || !treeId(element, followPaths).equals(ids[i])) return false;
			}
			return true;
		}

		IBase parentOf(IBase element) { return parents.get(element); }

		List<IBase> childrenOf(IBase element) {
			List<IBase> result = children.get(element);
			return result == null ? new ArrayList<>() : new ArrayList<>(result);
		}
	}

	private ConformanceElements() {}

	static Index build(Collection<IBaseResource> resources, FhirContext context, boolean followPaths) {
		Index index = new Index();
		for (IBaseResource resource : resources) {
			if (!"StructureDefinition".equals(context.getResourceType(resource))) continue;
			boolean hasSnapshot = !elementList(resource, false).isEmpty();
			boolean hasDifferential = !elementList(resource, true).isEmpty();
			if (!hasSnapshot && !hasDifferential) continue;
			Owner primary = new Owner(resource, !hasSnapshot, followPaths);
			for (IBase element : primary.list()) {
				index.all.add(element);
				index.owners.put(element, primary);
			}
			if (hasSnapshot && hasDifferential) {
				Owner differential = new Owner(resource, true, followPaths);
				for (IBase element : differential.list()) index.owners.putIfAbsent(element, differential);
			}
		}
		return index;
	}

	/** The live snapshot or differential element list of a StructureDefinition (empty for other resources). */
	@SuppressWarnings("unchecked")
	static List<IBase> elementList(IBaseResource sd, boolean differential) {
		if (sd instanceof org.hl7.fhir.r4.model.StructureDefinition r4) {
			if (differential ? !r4.hasDifferential() : !r4.hasSnapshot()) return new ArrayList<>();
			return (List<IBase>) (List<?>) (differential ? r4.getDifferential().getElement() : r4.getSnapshot().getElement());
		}
		if (sd instanceof org.hl7.fhir.r5.model.StructureDefinition r5) {
			if (differential ? !r5.hasDifferential() : !r5.hasSnapshot()) return new ArrayList<>();
			return (List<IBase>) (List<?>) (differential ? r5.getDifferential().getElement() : r5.getSnapshot().getElement());
		}
		return new ArrayList<>();
	}

	static boolean isElementDefinition(Object o) {
		return o instanceof org.hl7.fhir.r4.model.ElementDefinition || o instanceof org.hl7.fhir.r5.model.ElementDefinition;
	}

	static String path(IBase e) {
		if (e instanceof org.hl7.fhir.r4.model.ElementDefinition r4) return r4.getPath();
		if (e instanceof org.hl7.fhir.r5.model.ElementDefinition r5) return r5.getPath();
		return null;
	}

	static String id(IBase e) {
		if (e instanceof org.hl7.fhir.r4.model.ElementDefinition r4) return r4.getId();
		if (e instanceof org.hl7.fhir.r5.model.ElementDefinition r5) return r5.getId();
		return null;
	}

	static String sliceName(IBase e) {
		if (e instanceof org.hl7.fhir.r4.model.ElementDefinition r4) return r4.getSliceName();
		if (e instanceof org.hl7.fhir.r5.model.ElementDefinition r5) return r5.getSliceName();
		return null;
	}

	/**
	 * The id the tree of a model that follows paths is built from: the element's id if it is path-like (the path,
	 * with {@code :sliceName} on any segment), else the path plus {@code :sliceName} on the last segment. An id that is
	 * not the path's (valid FHIR, but no tree can be read from it) is ignored. For any other model it is {@link #effectiveId}.
	 */
	static String treeId(IBase e, boolean followPaths) {
		if (!followPaths) return effectiveId(e);
		String id = id(e);
		String path = path(e);
		if (id != null && !id.isEmpty() && (path == null || path.isEmpty() || id.replaceAll(":[^.]*", "").equals(path))) return id;
		return pathId(e);
	}

	static String effectiveId(IBase e) {
		String id = id(e);
		if (id != null && !id.isEmpty()) return id;
		return pathId(e);
	}

	private static String pathId(IBase e) {
		String path = path(e);
		if (path == null) return "";
		String slice = sliceName(e);
		return slice == null || slice.isEmpty() ? path : path + ":" + slice;
	}

	private static IBase findParent(String id, Map<String, IBase> byId) {
		String current = id;
		while (true) {
			int dot = current.lastIndexOf('.');
			if (dot < 0) return null;
			current = current.substring(0, dot);
			IBase parent = byId.get(current);
			if (parent != null) return parent;
			// A slice whose own entry is missing: fall back to the element it slices.
			int colon = current.lastIndexOf(':');
			if (colon > current.lastIndexOf('.')) {
				parent = byId.get(current.substring(0, colon));
				if (parent != null) return parent;
			}
		}
	}

	/** Removes the element from the list of its owning StructureDefinition; false if it is not found there. */
	static boolean removeFromDefinition(Owner owner, IBase element) {
		boolean removed = false;
		IBaseResource sd = owner.definition;
		if (sd instanceof org.hl7.fhir.r4.model.StructureDefinition r4) {
			removed = removeIdentity(r4.getSnapshot().getElement(), element) || removeIdentity(r4.getDifferential().getElement(), element);
		} else if (sd instanceof org.hl7.fhir.r5.model.StructureDefinition r5) {
			removed = removeIdentity(r5.getSnapshot().getElement(), element) || removeIdentity(r5.getDifferential().getElement(), element);
		}
		return removed;
	}

	private static boolean removeIdentity(List<? extends IBase> list, IBase element) {
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i) == element) {
				list.remove(i);
				return true;
			}
		}
		return false;
	}
}
