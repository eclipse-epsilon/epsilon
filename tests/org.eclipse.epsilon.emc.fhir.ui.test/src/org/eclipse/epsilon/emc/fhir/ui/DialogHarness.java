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

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.eclipse.epsilon.common.dt.launching.dialogs.AbstractModelConfigurationDialog;
import org.eclipse.epsilon.common.util.StringProperties;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CLabel;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

/**
 * Opens a model configuration dialog in the running workbench without blocking, and finds and drives its
 * widgets the way a user does: by the label text they see (without mnemonic ampersands), not by field name,
 * so that the tests also notice a label that went missing or a control that is not next to its label.
 */
final class DialogHarness {

	private DialogHarness() {
	}

	static Display display() {
		return PlatformUI.getWorkbench().getDisplay();
	}

	/** Dispatches pending UI events (layout, paint, listeners). */
	static void pump() {
		Display display = display();
		while (display.readAndDispatch()) {
			// drain
		}
	}

	/**
	 * Opens a dialog that is configured with {@code properties} (null for a new model). The dialogs take
	 * their parent shell from the active workbench window, so one is activated first.
	 */
	static <D extends AbstractModelConfigurationDialog> D open(Supplier<D> factory, StringProperties properties) {
		IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
		if (window == null) {
			IWorkbenchWindow[] windows = PlatformUI.getWorkbench().getWorkbenchWindows();
			assertTrue(windows.length > 0, "the workbench has no window");
			windows[0].getShell().forceActive();
			pump();
		}
		D dialog = factory.get();
		dialog.setBlockOnOpen(false);
		if (properties != null) dialog.setProperties(properties);
		dialog.open();
		pump();
		return dialog;
	}

	static void close(AbstractModelConfigurationDialog dialog) {
		if (dialog.getShell() != null && !dialog.getShell().isDisposed()) dialog.close();
		pump();
	}

	// --- finding ---

	/** The text of a label or button without mnemonic ampersands and surrounding space. */
	static String plain(String text) {
		return text == null ? "" : text.replace("&", "").trim();
	}

	private static void collect(Control control, List<Control> into) {
		into.add(control);
		if (control instanceof Composite c) {
			for (Control child : c.getChildren()) collect(child, into);
		}
	}

	static List<Control> all(Shell shell) {
		List<Control> all = new ArrayList<>();
		collect(shell, all);
		return all;
	}

	/** The control laid out right after the label with the given text (the field of that row). */
	static Control fieldOf(Shell shell, String label) {
		for (Control c : all(shell)) {
			if (c instanceof Label l && plain(l.getText()).equals(label)) {
				Control[] siblings = l.getParent().getChildren();
				for (int i = 0; i < siblings.length - 1; i++) {
					if (siblings[i] == l) return siblings[i + 1];
				}
			}
		}
		return fail("no label '" + label + "' with a field after it; labels: " + labels(shell));
	}

	static Text text(Shell shell, String label) {
		return (Text) fieldOf(shell, label);
	}

	static Combo combo(Shell shell, String label) {
		return (Combo) fieldOf(shell, label);
	}

	/** A check box, radio button or push button by its text. */
	static Button button(Shell shell, String text) {
		for (Control c : all(shell)) {
			if (c instanceof Button b && plain(b.getText()).equals(text)) return b;
		}
		return fail("no button '" + text + "'; buttons: " + all(shell).stream()
			.filter(c -> c instanceof Button).map(c -> "'" + plain(((Button) c).getText()) + "'").toList());
	}

	static boolean hasButton(Shell shell, String text) {
		return all(shell).stream().anyMatch(c -> c instanceof Button b && plain(b.getText()).equals(text));
	}

	/** Every label text in the shell (also the title area's message). */
	static List<String> labels(Shell shell) {
		List<String> texts = new ArrayList<>();
		for (Control c : all(shell)) {
			if (c instanceof Label l && !l.getText().isBlank()) texts.add(l.getText());
			else if (c instanceof CLabel l && !l.getText().isBlank()) texts.add(l.getText());
			else if (c instanceof StyledText t && !t.getText().isBlank()) texts.add(t.getText());
			// the title area's message is a read-only text; the model's own fields are editable
			else if (c instanceof Text t && (t.getStyle() & SWT.READ_ONLY) != 0 && !t.getText().isBlank()) texts.add(t.getText());
		}
		return texts;
	}

	static boolean showsMessage(Shell shell, String fragment) {
		return labels(shell).stream().anyMatch(t -> t.contains(fragment));
	}

	static Button ok(Shell shell) {
		return button(shell, "OK");
	}

	// --- driving ---

	static void type(Text text, String value) {
		text.setText(value);
		pump();
	}

	/** Selects a radio button the way a click does: the others of its group are cleared and listeners run. */
	static void select(Button radio) {
		for (Control sibling : radio.getParent().getChildren()) {
			if (sibling instanceof Button b && (b.getStyle() & SWT.RADIO) != 0) b.setSelection(false);
		}
		radio.setSelection(true);
		radio.notifyListeners(SWT.Selection, new Event());
		pump();
	}

	static void check(Button checkbox, boolean checked) {
		checkbox.setSelection(checked);
		checkbox.notifyListeners(SWT.Selection, new Event());
		pump();
	}

	static void choose(Combo combo, String item) {
		int index = List.of(combo.getItems()).indexOf(item);
		assertTrue(index >= 0, "the combo does not offer " + item + ": " + List.of(combo.getItems()));
		combo.select(index);
		combo.notifyListeners(SWT.Selection, new Event());
		pump();
	}

	/** Presses OK (it must be enabled, as it is for a user) and returns the stored properties. */
	static StringProperties pressOk(AbstractModelConfigurationDialog dialog) {
		Shell shell = dialog.getShell();
		Button ok = ok(shell);
		assertTrue(ok.isEnabled(), "OK is disabled; the dialog shows: " + labels(shell));
		ok.notifyListeners(SWT.Selection, new Event());
		pump();
		assertTrue(shell.isDisposed(), "the dialog is still open after OK");
		assertEquals(Window.OK, dialog.getReturnCode());
		return dialog.getProperties();
	}

	static void pressCancel(AbstractModelConfigurationDialog dialog) {
		Shell shell = dialog.getShell();
		button(shell, "Cancel").notifyListeners(SWT.Selection, new Event());
		pump();
		assertTrue(shell.isDisposed());
		assertEquals(Window.CANCEL, dialog.getReturnCode());
	}

	static StringProperties props(String... keyValues) {
		StringProperties p = new StringProperties();
		for (int i = 0; i < keyValues.length; i += 2) p.put(keyValues[i], keyValues[i + 1]);
		return p;
	}
}
