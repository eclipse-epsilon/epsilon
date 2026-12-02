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

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.epsilon.eol.exceptions.models.EolModelLoadingException;
import org.eclipse.epsilon.eol.models.IModel;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.utilities.npm.FilesystemPackageCacheManager;
import org.hl7.fhir.utilities.npm.NpmPackage;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.FhirVersionEnum;
import ca.uhn.fhir.parser.IParser;

/**
 * Parses conformance resources from directories, {@code .tgz} packages and the FHIR package
 * cache into HAPI objects of one FHIR version, handing each to a sink.
 *
 * <p>Loading fails loudly: a source that cannot be read, a package that is not available, or
 * a conformance resource file that cannot be parsed raises an {@link EolModelLoadingException}
 * naming the culprit. Files that are not FHIR resources (no {@code resourceType}, such as
 * {@code package.json}) and resources of other types (Patient, ...) are ignored without being
 * parsed.
 *
 * <h2>Why it exists</h2>
 * It keeps everything about where conformance resources come from (files, {@code .tgz} packages,
 * the package cache, dependency resolution) out of {@link FhirConformanceModel}, which only
 * receives parsed resources through the sink. Only the types in {@link #CONFORMANCE_TYPES} are kept.
 * The resource type is read from the text before parsing, so skipped files are cheap.
 *
 * <h2>Lifecycle</h2>
 * One loader is created per {@code FhirConformanceModel.load()} and discarded afterwards; it
 * remembers the packages it has loaded ({@code name#version}) so a package reached twice, for
 * instance as another's dependency, is loaded once. Directories are read non-recursively in
 * sorted file-name order. A cached package that is not in the cache is fetched by HAPI's cache
 * manager, which makes that path the only part of loading that may use the network. With
 * {@code resolveDependencies} the direct dependencies of a package are loaded, not theirs in turn.
 *
 * <h2>What it does not do</h2>
 * It builds no indexes, resolves no references and generates no snapshots, and it does not
 * tolerate bad input: failure is an {@link EolModelLoadingException}, never a skipped resource.
 */
class ConformanceLoader {

	static final Set<String> CONFORMANCE_TYPES = Set.of(
		"StructureDefinition", "ValueSet", "CodeSystem", "ConceptMap", "CapabilityStatement",
		"SearchParameter", "OperationDefinition", "ImplementationGuide");

	private static final Pattern XML_ROOT = Pattern.compile("(?s)\\A\\uFEFF?\\s*(?:<\\?.*?\\?>\\s*|<!--.*?-->\\s*)*<([A-Za-z][\\w.-]*)");

	private final IModel model;
	private final FhirContext context;
	private static final Logger LOG = Logger.getLogger(ConformanceLoader.class.getName());

	private final Consumer<IBaseResource> sink;
	private final Set<String> loadedPackages = new HashSet<>();
	private FilesystemPackageCacheManager cacheManager;
	private boolean lenient;

	ConformanceLoader(IModel model, FhirContext context, Consumer<IBaseResource> sink) {
		this.model = model;
		this.context = context;
		this.sink = sink;
	}

	/**
	 * With {@code lenient}, {@link #loadDirectory} skips what it cannot use (a missing directory, a
	 * file it cannot read or parse) instead of failing; packages are always loaded strictly. A file
	 * that is skipped for being unreadable or unparseable is logged (WARNING, with its name and the reason).
	 */
	void setLenient(boolean lenient) {
		this.lenient = lenient;
	}

	// ---- sources ----

	/** Loads every {@code .json} and {@code .xml} file directly inside the directory. */
	void loadDirectory(String path) throws EolModelLoadingException {
		File dir = new File(path);
		if (!dir.isDirectory()) {
			if (lenient) return;
			throw failure("Conformance directory does not exist or is not a directory: " + path, null);
		}
		File[] files = dir.listFiles((d, name) -> name.endsWith(".json") || name.endsWith(".xml"));
		if (files == null) {
			if (lenient) return;
			throw failure("Cannot list conformance directory: " + path, null);
		}
		Arrays.sort(files);
		for (File file : files) {
			String content;
			try {
				content = Files.readString(file.toPath());
			} catch (IOException e) {
				if (lenient) {
					LOG.log(Level.WARNING, "Skipping " + file + ": cannot read it (" + e + ")");
					continue;
				}
				throw failure("Cannot read " + file + ": " + e.getMessage(), e);
			}
			addResource(content, file.getName().endsWith(".xml"), file.toString(), lenient);
		}
	}

	/** Loads a FHIR NPM package from a {@code .tgz} file. */
	void loadPackageFile(String path, boolean resolveDependencies) throws EolModelLoadingException {
		File file = new File(path);
		if (!file.isFile()) throw failure("FHIR package file does not exist: " + path, null);
		NpmPackage pkg;
		try (InputStream in = Files.newInputStream(file.toPath())) {
			pkg = NpmPackage.fromPackage(in);
		} catch (Exception e) {
			throw failure("Cannot read FHIR package file " + path + ": " + e.getMessage(), e);
		}
		loadNpmPackage(pkg, resolveDependencies);
	}

	/**
	 * Loads a package from the FHIR package cache ({@code ~/.fhir/packages}); a package that is
	 * not cached is fetched from the package registry by the cache manager.
	 *
	 * @param version may be null for the latest available version
	 */
	void loadPackage(String id, String version, boolean resolveDependencies) throws EolModelLoadingException {
		NpmPackage pkg;
		try {
			pkg = cacheManager().loadPackage(id, version);
		} catch (Exception e) {
			throw failure("Cannot load FHIR package " + describe(id, version)
				+ " (not in the FHIR package cache and not retrievable): " + e.getMessage(), e);
		}
		if (pkg == null) {
			throw failure("FHIR package " + describe(id, version) + " not found in the FHIR package cache", null);
		}
		loadNpmPackage(pkg, resolveDependencies);
	}

	private void loadNpmPackage(NpmPackage pkg, boolean resolveDependencies) throws EolModelLoadingException {
		if (!loadedPackages.add(pkg.name() + "#" + pkg.version())) return;
		List<String> names;
		try {
			names = pkg.list("package");
		} catch (IOException e) {
			throw failure("Cannot list FHIR package " + pkg.name() + "#" + pkg.version() + ": " + e.getMessage(), e);
		}
		List<IBaseResource> loaded = new ArrayList<>();
		for (String name : names) {
			if (!name.endsWith(".json") || name.equals("package.json")) continue;
			String content;
			try (InputStream in = pkg.load("package", name)) {
				content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			} catch (IOException e) {
				throw failure("Cannot read " + name + " from FHIR package " + pkg.name() + "#" + pkg.version()
					+ ": " + e.getMessage(), e);
			}
			IBaseResource resource = addResource(content, false, pkg.name() + "#" + pkg.version() + ":" + name, false);
			if (resource != null) loaded.add(resource);
		}
		recordPackageIdentity(pkg, loaded);
		if (resolveDependencies) {
			for (String dep : pkg.dependencies()) {
				NpmPackage depPackage;
				try {
					depPackage = cacheManager().loadPackage(dep);
				} catch (Exception e) {
					throw failure("Cannot load dependency " + dep + " of FHIR package " + pkg.name() + "#"
						+ pkg.version() + ": " + e.getMessage(), e);
				}
				loadNpmPackage(depPackage, false); // direct dependencies only: the characterised contract
			}
		}
	}

	/**
	 * Makes the identity of a package ({@code name}, {@code version}, {@code fhirVersion} of its
	 * {@code package.json}) available as an ImplementationGuide: the package's own one, which
	 * gets the identity members it lacks, or else a new one (without a canonical URL).
	 */
	private void recordPackageIdentity(NpmPackage pkg, List<IBaseResource> loaded) {
		String name = pkg.name();
		if (name == null) return;
		for (IBaseResource resource : loaded) {
			if (resource instanceof org.hl7.fhir.r4.model.ImplementationGuide ig && name.equals(ig.getPackageId())) {
				identify(ig, pkg);
				return;
			}
			if (resource instanceof org.hl7.fhir.r5.model.ImplementationGuide ig && name.equals(ig.getPackageId())) {
				identify(ig, pkg);
				return;
			}
		}
		IBaseResource guide;
		if (context.getVersion().getVersion() == FhirVersionEnum.R5) {
			org.hl7.fhir.r5.model.ImplementationGuide ig = new org.hl7.fhir.r5.model.ImplementationGuide();
			if (name.matches("[A-Za-z0-9.-]{1,64}")) ig.setId(name);
			ig.setName(name.replaceAll("[^A-Za-z0-9_]", "_"));
			ig.setStatus(org.hl7.fhir.r5.model.Enumerations.PublicationStatus.UNKNOWN);
			identify(ig, pkg);
			guide = ig;
		} else {
			org.hl7.fhir.r4.model.ImplementationGuide ig = new org.hl7.fhir.r4.model.ImplementationGuide();
			if (name.matches("[A-Za-z0-9.-]{1,64}")) ig.setId(name);
			ig.setName(name.replaceAll("[^A-Za-z0-9_]", "_"));
			ig.setStatus(org.hl7.fhir.r4.model.Enumerations.PublicationStatus.UNKNOWN);
			identify(ig, pkg);
			guide = ig;
		}
		sink.accept(guide);
	}

	private static void identify(org.hl7.fhir.r4.model.ImplementationGuide ig, NpmPackage pkg) {
		if (!ig.hasPackageId()) ig.setPackageId(pkg.name());
		if (!ig.hasVersion() && pkg.version() != null) ig.setVersion(pkg.version());
		if (!ig.hasFhirVersion() && pkg.fhirVersion() != null) {
			try {
				ig.addFhirVersion(org.hl7.fhir.r4.model.Enumerations.FHIRVersion.fromCode(pkg.fhirVersion()));
			} catch (Exception e) { /* a FHIR version this HAPI does not know: leave it out */ }
		}
	}

	private static void identify(org.hl7.fhir.r5.model.ImplementationGuide ig, NpmPackage pkg) {
		if (!ig.hasPackageId()) ig.setPackageId(pkg.name());
		if (!ig.hasVersion() && pkg.version() != null) ig.setVersion(pkg.version());
		if (!ig.hasFhirVersion() && pkg.fhirVersion() != null) {
			try {
				ig.addFhirVersion(org.hl7.fhir.r5.model.Enumerations.FHIRVersion.fromCode(pkg.fhirVersion()));
			} catch (Exception e) { /* a FHIR version this HAPI does not know: leave it out */ }
		}
	}

	private FilesystemPackageCacheManager cacheManager() throws IOException {
		if (cacheManager == null) cacheManager = new FilesystemPackageCacheManager.Builder().build();
		return cacheManager;
	}

	// ---- parsing ----

	/** Parses a document if it is a supported conformance resource and hands it to the sink; returns it, or null if skipped (or unparseable and {@code skipUnparseable}). */
	private IBaseResource addResource(String content, boolean xml, String sourceName, boolean skipUnparseable) throws EolModelLoadingException {
		String type = xml ? xmlRootOf(content) : jsonResourceTypeOf(content);
		if (type == null || (!type.isEmpty() && !CONFORMANCE_TYPES.contains(type))) return null;
		IBaseResource resource;
		try {
			if (type.isEmpty()) throw new IllegalArgumentException("the resourceType cannot be read");
			IParser parser = xml ? context.newXmlParser() : context.newJsonParser();
			resource = parser.parseResource(content);
		} catch (Exception e) {
			if (skipUnparseable) {
				LOG.log(Level.WARNING, "Skipping " + sourceName + ": cannot parse it as a FHIR resource (" + e.getMessage() + ")");
				return null;
			}
			throw failure("Cannot parse FHIR resource file " + sourceName + ": " + e.getMessage(), e);
		}
		sink.accept(resource);
		return resource;
	}

	/**
	 * The resource type of a JSON document, read from its top-level {@code resourceType} member
	 * (JSON member order is not significant, so a contained resource may come first): null if
	 * there is none, so the document is not a FHIR resource, "" if the value is unreadable.
	 */
	static String jsonResourceTypeOf(String json) {
		if (!json.contains("\"resourceType\"")) return null;
		int depth = 0;
		int n = json.length();
		for (int i = 0; i < n; i++) {
			char c = json.charAt(i);
			if (c == '{' || c == '[') {
				depth++;
			} else if (c == '}' || c == ']') {
				depth--;
			} else if (c == '"') {
				int end = endOfString(json, i);
				if (end < 0) return null;
				int after = skipWhitespace(json, end + 1);
				if (depth == 1 && after < n && json.charAt(after) == ':' && json.substring(i + 1, end).equals("resourceType")) {
					int value = skipWhitespace(json, after + 1);
					if (value >= n || json.charAt(value) != '"') return "";
					int valueEnd = endOfString(json, value);
					return valueEnd < 0 ? "" : json.substring(value + 1, valueEnd);
				}
				i = end;
			}
		}
		return null;
	}

	/** The index of the quote closing the string that opens at {@code start}, or -1. */
	private static int endOfString(String s, int start) {
		for (int i = start + 1; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '\\') i++;
			else if (c == '"') return i;
		}
		return -1;
	}

	private static int skipWhitespace(String s, int from) {
		int i = from;
		while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
		return i;
	}

	/** The root element name of an XML document, or null if there is none. */
	static String xmlRootOf(String xml) {
		Matcher m = XML_ROOT.matcher(xml);
		return m.find() ? m.group(1) : null;
	}

	private static String describe(String id, String version) {
		return version == null ? id : id + "#" + version;
	}

	private EolModelLoadingException failure(String message, Exception cause) {
		return new EolModelLoadingException(cause == null ? new Exception(message) : new Exception(message, cause), model);
	}
}
