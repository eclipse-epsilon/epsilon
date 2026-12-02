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
import org.eclipse.epsilon.emc.fhir.FhirModel;
import org.eclipse.epsilon.eol.models.Model;
import org.eclipse.epsilon.emc.fhir.dt.DialogSupport.BrowseRow;
import org.eclipse.epsilon.emc.fhir.dt.DialogSupport.Feedback;
import org.eclipse.epsilon.emc.fhir.dt.settings.FhirModelSettings;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;

/**
 * Configuration dialog of the {@code FHIR} model type. The widgets map to and from {@link FhirModelSettings}, which
 * owns the property keys, the defaults and the validation; this class only moves values between the two.
 */
public class FhirModelConfigurationDialog extends AbstractModelConfigurationDialog {

	/** Context id in the documentation bundle's contexts.xml. */
	static final String HELP_CONTEXT = "org.eclipse.epsilon.emc.fhir.doc.fhir_dialog";

	private final Feedback feedback = new Feedback(this, "Configure the details of the FHIR model",
		() -> getButton(IDialogConstants.OK_ID), () -> readSettings().validate());

	private Combo versionCombo;
	private Button fileRadio;
	private Button serverRadio;
	private BrowseRow directory;
	private Text serverUrl;
	private Text resourceTypes;

	@Override
	protected String getModelName() {
		return "FHIR model";
	}

	@Override
	protected String getModelType() {
		return "FHIR";
	}

	@Override
	protected void configureShell(Shell shell) {
		super.configureShell(shell);
		shell.setMinimumSize(560, 460);
	}

	@Override
	protected Point getInitialSize() {
		return atLeast(super.getInitialSize(), 640, 520);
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
		versionCombo = versionRow(source, "FHIR &version:",
			"fhirVersion: the FHIR release of the resources. R4 (the default) or R5", feedback::update);

		label(source, "Source &type:", "sourceType: where the resources are read from. file (the default) or server");
		Composite radios = horizontal(source, COLUMNS - 1);
		fileRadio = radio(radios, "&Files", "sourceType=file: read the .json and .xml resources in a directory", this::sourceChanged);
		serverRadio = radio(radios, "S&erver", "sourceType=server: search a FHIR server over REST", this::sourceChanged);

		directory = directoryRow(source, "&Directory:",
			"directory: the directory of .json and .xml FHIR resources; used when the source type is file, and as the target of store on disposal",
			feedback::update);
		serverUrl = textRow(source, "Server &URL:",
			"serverUrl: the base URL of the FHIR server, for example http://localhost:8080/fhir; used when the source type is server",
			feedback::update);
		resourceTypes = textRow(source, "Resource t&ypes:",
			"resourceTypes: comma-separated resource types to load from the server, for example Patient,Observation. Empty loads Patient and Observation only, not every type. Use no spaces",
			feedback::update);

		Composite options = createGroupContainer(control, "Store Options", COLUMNS);
		storeOnDisposalCheckbox = checkbox(options, "Store on disposal",
			"storeOnDisposal: write the resources back to the source when the launch finishes", () -> {});
	}

	/** The driver ignores readOnLoad, so the dialog offers no checkbox for it; a stored value is passed through. */
	@Override
	protected void loadProperties() {
		super.loadProperties();
		FhirModelSettings settings = properties == null ? FhirModelSettings.defaults() : FhirModelSettings.fromProperties(properties);
		if (properties == null) storeOnDisposalCheckbox.setSelection(false);
		show(settings);
		sourceChanged();
	}

	private void show(FhirModelSettings s) {
		selectVersion(versionCombo, s.fhirVersion());
		serverRadio.setSelection(s.isServer());
		fileRadio.setSelection(!s.isServer());
		directory.text.setText(s.directory() == null ? "" : s.directory());
		serverUrl.setText(s.serverUrl() == null ? "" : s.serverUrl());
		resourceTypes.setText(s.resourceTypes() == null ? "" : s.resourceTypes());
	}

	private FhirModelSettings readSettings() {
		return new FhirModelSettings(versionCombo.getText(),
			serverRadio.getSelection() ? FhirModel.SOURCE_TYPE_SERVER : FhirModel.SOURCE_TYPE_FILE,
			directory.text.getText(), serverUrl.getText(), resourceTypes.getText());
	}

	/** The directory is irrelevant to a server source and the URL and type filter to a file source. */
	private void sourceChanged() {
		boolean server = serverRadio.getSelection();
		directory.setEnabled(!server);
		setEnabled(server, serverUrl, resourceTypes);
		feedback.update();
	}

	@Override
	protected void storeProperties() {
		StringProperties previous = properties;
		super.storeProperties();
		readSettings().toProperties(properties);
		keepHidden(previous, properties, Model.PROPERTY_READONLOAD);
	}
}
