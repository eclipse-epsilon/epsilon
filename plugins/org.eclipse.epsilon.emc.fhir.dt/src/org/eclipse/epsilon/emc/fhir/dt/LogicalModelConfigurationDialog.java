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
import org.eclipse.epsilon.emc.fhir.dt.DialogSupport.BrowseRow;
import org.eclipse.epsilon.emc.fhir.dt.DialogSupport.Feedback;
import org.eclipse.epsilon.emc.fhir.dt.settings.LogicalModelSettings;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;

/**
 * Configuration dialog of the {@code FHIRLogicalModel} model type. The widgets map to and from
 * {@link LogicalModelSettings}, which owns the property keys, the defaults and the validation.
 */
public class LogicalModelConfigurationDialog extends AbstractModelConfigurationDialog {

	/** Context id in the documentation bundle's contexts.xml. */
	static final String HELP_CONTEXT = "org.eclipse.epsilon.emc.fhir.doc.logical_dialog";

	private final Feedback feedback = new Feedback(this, "Configure the details of the FHIR logical model",
		() -> getButton(IDialogConstants.OK_ID), () -> readSettings().validate());

	private BrowseRow directory;
	private Combo versionCombo;
	private Text packageId;
	private Text packageVersion;

	@Override
	protected String getModelName() {
		return "FHIR logical model";
	}

	@Override
	protected String getModelType() {
		return "FHIRLogicalModel";
	}

	@Override
	protected void configureShell(Shell shell) {
		super.configureShell(shell);
		shell.setMinimumSize(560, 440);
	}

	@Override
	protected Point getInitialSize() {
		return atLeast(super.getInitialSize(), 640, 480);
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

		Composite source = createGroupContainer(control, "Source", COLUMNS);
		directory = directoryRow(source, "&Directory:",
			"logicalModelDirectory: a directory of logical-model StructureDefinition .json files; read on load, and the target of store on disposal",
			feedback::update);
		packageId = textRow(source, "Package &id:",
			"packageId: a package from the FHIR package cache (~/.fhir/packages) whose logical models are loaded, in addition to the directory. A package that is not cached is downloaded",
			feedback::update);
		packageVersion = textRow(source, "Package ver&sion:",
			"packageVersion: the version of packageId. Empty loads the latest version",
			feedback::update);
		versionCombo = versionRow(source, "FHIR &version:",
			"fhirVersion: the FHIR release of the StructureDefinitions. R4 (the default) or R5", feedback::update);

		Composite options = createGroupContainer(control, "Load/Store Options", COLUMNS);
		readOnLoadCheckbox = checkbox(options, "&Read on load",
			"readOnLoad: read the directory when the model is loaded. On by default; when off the model starts empty",
			feedback::update);
		storeOnDisposalCheckbox = checkbox(options, "&Store on disposal",
			"storeOnDisposal: write the logical models back to the directory when the launch finishes", () -> {});
	}

	@Override
	protected void loadProperties() {
		super.loadProperties();
		LogicalModelSettings s = properties == null ? LogicalModelSettings.defaults() : LogicalModelSettings.fromProperties(properties);
		if (properties == null) storeOnDisposalCheckbox.setSelection(false);
		directory.text.setText(s.logicalModelDirectory() == null ? "" : s.logicalModelDirectory());
		packageId.setText(s.packageId() == null ? "" : s.packageId());
		packageVersion.setText(s.packageVersion() == null ? "" : s.packageVersion());
		selectVersion(versionCombo, s.fhirVersion());
		readOnLoadCheckbox.setSelection(s.readOnLoad());
		feedback.update();
	}

	private LogicalModelSettings readSettings() {
		return new LogicalModelSettings(directory.text.getText(), versionCombo.getText(),
			packageId.getText(), packageVersion.getText(), readOnLoadCheckbox.getSelection());
	}

	@Override
	protected void storeProperties() {
		super.storeProperties();
		readSettings().toProperties(properties);
	}
}
