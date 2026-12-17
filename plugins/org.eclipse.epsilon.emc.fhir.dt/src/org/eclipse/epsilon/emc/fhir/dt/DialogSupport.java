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
package org.eclipse.epsilon.emc.fhir.dt;

import java.io.File;
import java.util.List;
import java.util.function.Supplier;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.epsilon.common.dt.launching.dialogs.BrowseWorkspaceUtil;
import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.emc.fhir.dt.settings.Problem;
import org.eclipse.jface.dialogs.IMessageProvider;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

/**
 * Small widget helpers shared by the three FHIR configuration dialogs. Every row is laid out in a four-column
 * group (label, field, two browse buttons); rows without browse buttons let the field span the last three.
 */
final class DialogSupport {

	/** Number of columns of every group content composite that holds rows made by this class. */
	static final int COLUMNS = 4;

	static final String[] FHIR_VERSIONS = { "R4", "R5" };

	private DialogSupport() {
	}

	// --- rows ---

	static Label label(Composite group, String text, String tooltip) {
		Label label = new Label(group, SWT.NONE);
		label.setText(text);
		label.setToolTipText(tooltip);
		label.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false));
		return label;
	}

	/** A text row: label and a field that fills the rest of the line. */
	static Text textRow(Composite group, String label, String tooltip, Runnable onChange) {
		label(group, label, tooltip);
		Text text = new Text(group, SWT.BORDER);
		text.setToolTipText(tooltip);
		text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, COLUMNS - 1, 1));
		text.addModifyListener(e -> onChange.run());
		return text;
	}

	/** A read-only combo of the supported FHIR versions. */
	static Combo versionRow(Composite group, String label, String tooltip, Runnable onChange) {
		label(group, label, tooltip);
		Combo combo = new Combo(group, SWT.READ_ONLY | SWT.DROP_DOWN);
		combo.setItems(FHIR_VERSIONS);
		combo.setToolTipText(tooltip);
		combo.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false, COLUMNS - 1, 1));
		combo.addListener(SWT.Selection, e -> onChange.run());
		return combo;
	}

	/** Selects {@code version} (any case); a value that is not offered is added so that it survives a round trip. */
	static void selectVersion(Combo combo, String version) {
		for (int i = 0; i < combo.getItemCount(); i++) {
			if (combo.getItem(i).equalsIgnoreCase(version)) {
				combo.select(i);
				return;
			}
		}
		combo.add(version);
		combo.select(combo.getItemCount() - 1);
	}

	static Button checkbox(Composite group, String text, String tooltip, Runnable onChange) {
		Button button = new Button(group, SWT.CHECK);
		button.setText(text);
		button.setToolTipText(tooltip);
		button.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false, COLUMNS, 1));
		button.addListener(SWT.Selection, e -> onChange.run());
		return button;
	}

	static Button radio(Composite parent, String text, String tooltip, Runnable onChange) {
		Button button = new Button(parent, SWT.RADIO);
		button.setText(text);
		button.setToolTipText(tooltip);
		button.addListener(SWT.Selection, e -> onChange.run());
		return button;
	}

	/** A row with a path field and its two browse buttons. */
	static final class BrowseRow {
		final Label label;
		final Text text;
		final Button workspace;
		final Button fileSystem;

		private BrowseRow(Label label, Text text, Button workspace, Button fileSystem) {
			this.label = label;
			this.text = text;
			this.workspace = workspace;
			this.fileSystem = fileSystem;
		}

		void setEnabled(boolean enabled) {
			DialogSupport.setEnabled(enabled, label, text, workspace, fileSystem);
		}
	}

	/**
	 * A directory row. "Browse Workspace..." stores the file-system location of the chosen container, not a
	 * workspace path: see {@link #workspaceLocation(IResource)}.
	 */
	static BrowseRow directoryRow(Composite group, String label, String tooltip, Runnable onChange) {
		BrowseRow row = browseRow(group, label, tooltip, onChange);
		row.workspace.addListener(SWT.Selection, e -> {
			IPath chosen = BrowseWorkspaceUtil.browseContainer(group.getShell(), "Directories in the workspace",
				"Select the directory");
			String location = chosen == null ? null : workspaceLocation(ResourcesPlugin.getWorkspace().getRoot().findMember(chosen));
			if (location != null) row.text.setText(location);
		});
		row.fileSystem.addListener(SWT.Selection, e -> {
			DirectoryDialog dialog = new DirectoryDialog(group.getShell());
			dialog.setText("Select the directory");
			String start = existingDirectory(row.text.getText());
			if (start != null) dialog.setFilterPath(start);
			String chosen = dialog.open();
			if (chosen != null) row.text.setText(chosen);
		});
		return row;
	}

	/** A file row; {@code extension} (without the dot) filters the workspace picker, {@code filters} the file-system one. */
	static BrowseRow fileRow(Composite group, String label, String tooltip, String extension, String[] filters,
			Runnable onChange) {
		BrowseRow row = browseRow(group, label, tooltip, onChange);
		row.workspace.addListener(SWT.Selection, e -> {
			IFile chosen = BrowseWorkspaceUtil.browseFile(group.getShell(), "Files in the workspace",
				"Select the file", "*." + extension, null);
			String location = workspaceLocation(chosen);
			if (location != null) row.text.setText(location);
		});
		row.fileSystem.addListener(SWT.Selection, e -> {
			FileDialog dialog = new FileDialog(group.getShell(), SWT.OPEN);
			dialog.setText("Select the file");
			dialog.setFilterExtensions(filters);
			String current = row.text.getText().trim();
			if (!current.isEmpty()) {
				File parent = new File(current).getParentFile();
				if (parent != null && parent.isDirectory()) dialog.setFilterPath(parent.getPath());
			}
			String chosen = dialog.open();
			if (chosen != null) row.text.setText(chosen);
		});
		return row;
	}

	private static BrowseRow browseRow(Composite group, String label, String tooltip, Runnable onChange) {
		Label l = label(group, label, tooltip);
		Text text = new Text(group, SWT.BORDER);
		text.setToolTipText(tooltip);
		text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		text.addModifyListener(e -> onChange.run());
		Button workspace = new Button(group, SWT.PUSH);
		workspace.setText("Browse Workspace...");
		workspace.setToolTipText("Pick a resource in the Eclipse workspace; its location on disk is stored");
		workspace.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
		Button fileSystem = new Button(group, SWT.PUSH);
		fileSystem.setText("Browse File System...");
		fileSystem.setToolTipText("Pick a path anywhere on the file system");
		fileSystem.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
		return new BrowseRow(l, text, workspace, fileSystem);
	}

	/**
	 * The absolute location of a workspace resource, or null. Epsilon's other dialogs store the workspace path
	 * ({@code /project/folder}) and rely on the driver passing it through the launch's path resolver. The FHIR
	 * drivers do not all do that: {@code FhirModel} and {@code FhirLogicalModelDriver} open the configured path
	 * as a {@code java.io.File} without the resolver, and {@code FhirConformanceModel} skips the resolver for a path
	 * that {@code File.isAbsolute()} accepts, which on Linux and macOS includes {@code /project/folder}. A workspace
	 * path would therefore not load; the location on disk always does.
	 */
	private static String workspaceLocation(IResource resource) {
		if (resource == null) return null;
		IPath location = resource.getLocation();
		return location == null ? null : location.toOSString();
	}

	private static String existingDirectory(String value) {
		String v = value.trim();
		if (v.isEmpty()) return null;
		File f = new File(v);
		return f.isDirectory() ? f.getPath() : null;
	}

	// --- enabling, sizing ---

	/**
	 * Copies the keys the dialog has no widget for from the properties it was opened with, so that editing a
	 * configuration does not silently drop them.
	 */
	static void keepHidden(StringProperties from, StringProperties to, String... keys) {
		if (from == null) return;
		for (String key : keys) {
			if (from.hasProperty(key)) to.put(key, from.getProperty(key));
		}
	}

	static void setEnabled(boolean enabled, Control... controls) {
		for (Control c : controls) c.setEnabled(enabled);
	}

	static Composite horizontal(Composite group, int span) {
		Composite c = new Composite(group, SWT.NONE);
		c.setLayout(new org.eclipse.swt.layout.RowLayout(SWT.HORIZONTAL));
		c.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, span, 1));
		return c;
	}

	/** The larger of the dialog's computed size and the minimum, so that the fields never start out cramped. */
	static Point atLeast(Point computed, int width, int height) {
		return new Point(Math.max(computed.x, width), Math.max(computed.y, height));
	}

	// --- validation feedback ---

	/** Shows the first problem of a settings object in the title area and enables OK only while there is no error. */
	static final class Feedback {
		private final TitleAreaDialog dialog;
		private final String defaultMessage;
		private final Supplier<Button> okButton;
		private final Supplier<List<Problem>> problems;

		Feedback(TitleAreaDialog dialog, String defaultMessage, Supplier<Button> okButton,
				Supplier<List<Problem>> problems) {
			this.dialog = dialog;
			this.defaultMessage = defaultMessage;
			this.okButton = okButton;
			this.problems = problems;
		}

		/** Safe to call before the buttons exist (the OK button then follows on the next call). */
		void update() {
			List<Problem> found = problems.get();
			Problem first = found.isEmpty() ? null : found.get(0);
			boolean error = first != null && first.isError();
			if (error) {
				dialog.setErrorMessage(first.message());
			} else {
				dialog.setErrorMessage(null);
				if (first != null) dialog.setMessage(first.message(), IMessageProvider.WARNING);
				else dialog.setMessage(defaultMessage);
			}
			Button ok = okButton.get();
			if (ok != null && !ok.isDisposed()) ok.setEnabled(!error);
		}
	}
}
