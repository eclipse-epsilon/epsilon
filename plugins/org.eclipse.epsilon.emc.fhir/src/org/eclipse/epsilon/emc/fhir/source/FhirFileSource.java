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
package org.eclipse.epsilon.emc.fhir.source;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.parser.IParser;
import org.hl7.fhir.instance.model.api.IBaseResource;

/**
 * Loads FHIR resources from JSON and XML files in a directory.
 *
 * <p>On load, scans the directory for {@code .json} and {@code .xml} files and
 * parses each as a FHIR resource. On store, writes resources as pretty-printed JSON.
 */
public class FhirFileSource implements FhirResourceSource {

	private final File directory;
	private final FhirContext fhirContext;

	public FhirFileSource(File directory, FhirContext fhirContext) {
		this.directory = directory;
		this.fhirContext = fhirContext;
	}

	@Override
	public Collection<IBaseResource> loadResources() throws Exception {
		List<IBaseResource> resources = new ArrayList<>();
		if (!directory.isDirectory()) return resources;

		File[] files = directory.listFiles();
		if (files == null) return resources;

		for (File file : files) {
			if (!file.isFile()) continue;
			String name = file.getName().toLowerCase();
			try {
				IParser parser;
				if (name.endsWith(".json")) {
					parser = fhirContext.newJsonParser();
				} else if (name.endsWith(".xml")) {
					parser = fhirContext.newXmlParser();
				} else {
					continue;
				}
				try (FileReader reader = new FileReader(file)) {
					resources.add(parser.parseResource(reader));
				}
			} catch (Exception e) {
				System.err.println("Skipping invalid FHIR file: " + file.getName() + " (" + e.getMessage() + ")");
			}
		}
		return resources;
	}

	@Override
	public void storeResources(Collection<IBaseResource> resources) throws Exception {
		if (!directory.exists()) directory.mkdirs();
		IParser jsonParser = fhirContext.newJsonParser().setPrettyPrint(true);
		int i = 0;
		for (IBaseResource resource : resources) {
			String typeName = fhirContext.getResourceType(resource);
			String id = resource.getIdElement().hasIdPart() ? resource.getIdElement().getIdPart() : String.valueOf(i);
			File outFile = new File(directory, typeName + "-" + id + ".json");
			try (FileWriter writer = new FileWriter(outFile)) {
				jsonParser.encodeResourceToWriter(resource, writer);
			}
			i++;
		}
	}
}
