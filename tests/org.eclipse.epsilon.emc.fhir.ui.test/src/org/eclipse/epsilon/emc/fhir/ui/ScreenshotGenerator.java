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
package org.eclipse.epsilon.emc.fhir.ui;

import static org.eclipse.epsilon.emc.fhir.ui.DialogHarness.*;
import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.eclipse.epsilon.common.dt.launching.dialogs.AbstractModelConfigurationDialog;
import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.emc.fhir.dt.ConformanceModelConfigurationDialog;
import org.eclipse.epsilon.emc.fhir.dt.FhirModelConfigurationDialog;
import org.eclipse.epsilon.emc.fhir.dt.LogicalModelConfigurationDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.Test;

/**
 * Writes the PNGs that the documentation pages show: each dialog as a user sees it, at a fixed size, in
 * the states default (a new model), filled (a valid configuration) and error (OK disabled). Not part of the
 * normal UI test run (the name does not end in Test); the output folder is the system property
 * {@code fhir.screenshot.dir}, see bundles/org.eclipse.epsilon.emc.fhir.doc/README.md for the command.
 * Every image is checked to be a real picture (several distinct colours), not a blank shell.
 */
public class ScreenshotGenerator {

	private static final File DIR = new File(System.getProperty("fhir.screenshot.dir", "target/screenshots"));

	/** The dialogs' own initial sizes, fixed here so that regenerated images only differ when a dialog does. */
	private static final Point FHIR_SIZE = new Point(640, 546);
	private static final Point CONFORMANCE_SIZE = new Point(700, 680);
	private static final Point LOGICAL_SIZE = new Point(640, 540);

	private static <D extends AbstractModelConfigurationDialog> void shoot(String name, Supplier<D> factory,
			StringProperties properties, Point size, Consumer<Shell> arrange) throws Exception {
		D dialog = DialogHarness.open(factory, properties);
		try {
			Shell shell = dialog.getShell();
			Point opened = shell.getSize();
			assertEquals(size, opened, name + ": the dialog now opens at " + opened + "; update the size here");
			shell.setSize(size);
			shell.layout(true, true);
			arrange.accept(shell);
			// leave the keyboard focus on the dialog's first field, as the dialog opens
			text(shell, "Name:").setFocus();
			// GTK fades a widget to its disabled look over a few hundred milliseconds; capturing earlier
			// sometimes shows disabled fields as enabled, so settle first
			for (int i = 0; i < 25; i++) {
				pump();
				Thread.sleep(40);
			}
			write(name, capture(shell));
		} finally {
			close(dialog);
		}
	}

	private static Image capture(Shell shell) {
		Point size = shell.getSize();
		Image image = new Image(shell.getDisplay(), size.x, size.y);
		GC gc = new GC(image);
		try {
			if (!shell.print(gc)) {
				// the toolkit cannot print a control: copy the shell's area off the screen instead
				GC screen = new GC(shell.getDisplay());
				try {
					screen.copyArea(image, shell.getLocation().x, shell.getLocation().y);
				} finally {
					screen.dispose();
				}
			}
		} finally {
			gc.dispose();
		}
		return image;
	}

	private static void write(String name, Image image) {
		try {
			ImageData data = image.getImageData();
			Set<Integer> colours = new HashSet<>();
			for (int y = 0; y < data.height && colours.size() < 16; y += 2) {
				for (int x = 0; x < data.width && colours.size() < 16; x += 2) colours.add(data.getPixel(x, y));
			}
			assertTrue(colours.size() >= 8, name + " looks blank: " + colours.size() + " distinct colours");
			assertTrue(DIR.isDirectory() || DIR.mkdirs(), "cannot create " + DIR);
			ImageLoader loader = new ImageLoader();
			loader.data = new ImageData[] { data };
			File file = new File(DIR, name + ".png");
			loader.save(file.getPath(), SWT.IMAGE_PNG);
			assertTrue(file.length() > 1000, name + " is too small to be a dialog: " + file.length() + " bytes");
		} finally {
			image.dispose();
		}
	}

	@Test
	public void fhirDialog() throws Exception {
		shoot("fhir-default", FhirModelConfigurationDialog::new, null, FHIR_SIZE, s -> {});
		shoot("fhir-filled", FhirModelConfigurationDialog::new,
			props("type", "FHIR", "name", "Patients", "aliases", "P", "fhirVersion", "R4", "sourceType", "server",
				"serverUrl", "http://localhost:8080/fhir", "resourceTypes", "Patient,Observation", "storeOnDisposal", "false"),
			FHIR_SIZE, s -> {});
		shoot("fhir-error", FhirModelConfigurationDialog::new,
			props("type", "FHIR", "name", "Patients", "sourceType", "server", "serverUrl", "localhost:8080/fhir"),
			FHIR_SIZE, s -> {});
	}

	@Test
	public void conformanceDialog() throws Exception {
		shoot("conformance-default", ConformanceModelConfigurationDialog::new, null, CONFORMANCE_SIZE, s -> {});
		shoot("conformance-filled", ConformanceModelConfigurationDialog::new,
			props("type", "FHIRConformance", "name", "AU", "aliases", "", "fhirVersion", "R4",
				"packageId", "hl7.fhir.au.base", "packageVersion", "6.0.0", "packageIds", "hl7.terminology#6.0.0",
				"resolveDependencies", "true", "useBaseSpec", "true", "generateSnapshots", "false",
				"terminologyServer", "https://tx.fhir.org/r4"),
			CONFORMANCE_SIZE, s -> {});
		shoot("conformance-error", ConformanceModelConfigurationDialog::new,
			props("type", "FHIRConformance", "name", "AU", "packageId", "hl7.fhir.au.base",
				"terminologyServer", "tx.fhir.org/r4"),
			CONFORMANCE_SIZE, s -> {});
	}

	@Test
	public void logicalDialog() throws Exception {
		shoot("logical-default", LogicalModelConfigurationDialog::new, null, LOGICAL_SIZE, s -> {});
		shoot("logical-filled", LogicalModelConfigurationDialog::new,
			props("type", "FHIRLogicalModel", "name", "Airport", "aliases", "", "fhirVersion", "R4",
				"logicalModelDirectory", "/home/user/models/airport", "packageId", "hl7.fhir.uv.tools.r4",
				"packageVersion", "1.1.2", "readOnLoad", "true", "storeOnDisposal", "true"),
			LOGICAL_SIZE, s -> {});
	}
}
