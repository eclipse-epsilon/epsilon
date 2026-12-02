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

import static org.eclipse.epsilon.emc.fhir.dt.DialogSupport.*;

import org.eclipse.epsilon.common.dt.launching.dialogs.AbstractModelConfigurationDialog;
import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.epsilon.emc.fhir.dt.DialogSupport.BrowseRow;
import org.eclipse.epsilon.emc.fhir.dt.DialogSupport.Feedback;
import org.eclipse.epsilon.emc.fhir.dt.settings.ConformanceModelSettings;
import org.eclipse.epsilon.eol.models.Model;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;

/**
 * Configuration dialog of the {@code FHIRConformance} model type. The widgets map to and from
 * {@link ConformanceModelSettings}, which owns the property keys, the defaults and the validation.
 */
public class ConformanceModelConfigurationDialog extends AbstractModelConfigurationDialog {

	/** Context id in the documentation bundle's contexts.xml. */
	static final String HELP_CONTEXT = "org.eclipse.epsilon.emc.fhir.doc.conformance_dialog";

	private final Feedback feedback = new Feedback(this, "Configure the details of the FHIR conformance model",
		() -> getButton(IDialogConstants.OK_ID), () -> readSettings().validate());

	private BrowseRow directory;
	private BrowseRow packageFile;
	private Text packageId;
	private Text packageVersion;
	private Text packageIds;
	private Button resolveDependencies;
	private Combo versionCombo;
	private Button useBaseSpec;
	private Button generateSnapshots;
	private Text terminologyServer;

	@Override
	protected String getModelName() {
		return "FHIR conformance model";
	}

	@Override
	protected String getModelType() {
		return "FHIRConformance";
	}

	@Override
	protected void configureShell(Shell shell) {
		super.configureShell(shell);
		shell.setMinimumSize(600, 600);
	}

	@Override
	protected Point getInitialSize() {
		return atLeast(super.getInitialSize(), 700, 680);
	}

	@Override
	protected Control createContents(Composite parent) {
		Control contents = super.createContents(parent);
		feedback.update();
		return contents;
	}

	@Override
	protected Control createDialogArea(Composite parent) {
		Control area = super.createDialogArea(parent);
		PlatformUI.getWorkbench().getHelpSystem().setHelp(area, HELP_CONTEXT);
		PlatformUI.getWorkbench().getHelpSystem().setHelp(getShell(), HELP_CONTEXT);
		return area;
	}

	@Override
	protected void createGroups(Composite control) {
		createNameAliasGroup(control);
		nameText.setToolTipText("The name by which scripts refer to the model");
		aliasesText.setToolTipText("Further names for the model, separated by commas");

		Composite sources = createGroupContainer(control, "Sources (at least one; all given are loaded)", COLUMNS);
		directory = directoryRow(sources, "&Directory:",
			"conformanceDirectory: a directory of .json and .xml conformance resources (StructureDefinition, ValueSet, ...). A relative path is resolved against the workspace",
			feedback::update);
		packageFile = fileRow(sources, "Package &file:",
			"packageFile: a FHIR NPM package (.tgz), for example the package.tgz of an implementation guide. A relative path is resolved against the workspace",
			"tgz", new String[] { "*.tgz;*.tar.gz", "*.*" }, this::packageChanged);
		packageId = textRow(sources, "Package &id:",
			"packageId: a package from the FHIR package cache (~/.fhir/packages), for example hl7.fhir.au.base. A package that is not cached is downloaded",
			this::packageChanged);
		packageVersion = textRow(sources, "Package &version:",
			"packageVersion: the version of packageId, for example 4.1.0. Empty loads the latest version",
			feedback::update);
		packageIds = textRow(sources, "Package id&s:",
			"packageIds: several packages from the package cache, comma-separated, each as id or id#version",
			this::packageChanged);
		resolveDependencies = checkbox(sources, "Resolve de&pendencies of packages",
			"resolveDependencies: also load the direct dependencies of every package (package file, package id and package ids)",
			feedback::update);

		Composite engine = createGroupContainer(control, "Engine", COLUMNS);
		versionCombo = versionRow(engine, "FHIR v&ersion:",
			"fhirVersion: the FHIR release of the resources. R4 (the default) or R5", feedback::update);
		useBaseSpec = checkbox(engine, "Use the FHIR &core specification",
			"useBaseSpec: make the FHIR core package (hl7.fhir.r4.core or hl7.fhir.r5.core, from the package cache) available to snapshot generation and terminology. On by default",
			feedback::update);
		generateSnapshots = checkbox(engine, "&Generate missing snapshots on load",
			"generateSnapshots: generate the missing snapshot of every StructureDefinition at the end of load instead of on first use. Off by default",
			feedback::update);
		terminologyServer = textRow(engine, "&Terminology server:",
			"terminologyServer: the base URL of a terminology server for what the loaded resources cannot answer, for example https://tx.fhir.org/r4. Empty means no network access",
			feedback::update);
	}

	/**
	 * Dependencies matter only once a package is named. The version stays editable: a version without an id
	 * is a settings warning, and the user must be able to clear the field it is about.
	 */
	private void packageChanged() {
		if (resolveDependencies == null) return;
		ConformanceModelSettings s = readSettings();
		resolveDependencies.setEnabled(s.packageFile() != null || s.packageId() != null || s.packageIds() != null);
		feedback.update();
	}

	@Override
	protected void loadProperties() {
		super.loadProperties();
		show(properties == null ? ConformanceModelSettings.defaults() : ConformanceModelSettings.fromProperties(properties));
		packageChanged();
	}

	private void show(ConformanceModelSettings s) {
		selectVersion(versionCombo, s.fhirVersion());
		directory.text.setText(nullToEmpty(s.conformanceDirectory()));
		packageFile.text.setText(nullToEmpty(s.packageFile()));
		packageId.setText(nullToEmpty(s.packageId()));
		packageVersion.setText(nullToEmpty(s.packageVersion()));
		packageIds.setText(nullToEmpty(s.packageIds()));
		resolveDependencies.setSelection(s.resolveDependencies());
		useBaseSpec.setSelection(s.useBaseSpec());
		generateSnapshots.setSelection(s.generateSnapshots());
		terminologyServer.setText(nullToEmpty(s.terminologyServer()));
	}

	private ConformanceModelSettings readSettings() {
		return new ConformanceModelSettings(versionCombo.getText(), directory.text.getText(), packageFile.text.getText(),
			packageId.getText(), packageVersion.getText(), packageIds.getText(), resolveDependencies.getSelection(),
			useBaseSpec.getSelection(), generateSnapshots.getSelection(), terminologyServer.getText());
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value;
	}

	/** The driver honours neither readOnLoad nor storeOnDisposal, so there are no checkboxes; stored values pass through. */
	@Override
	protected void storeProperties() {
		StringProperties previous = properties;
		super.storeProperties();
		readSettings().toProperties(properties);
		keepHidden(previous, properties, Model.PROPERTY_READONLOAD, Model.PROPERTY_STOREONDISPOSAL);
	}
}
