package org.eclipse.epsilon.emc.fhir.logical;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;

import org.junit.jupiter.api.Test;

/**
 * Exercises FshExportCli's actual main(String[]) entry point end-to-end
 * (load from directory, then storeFsh) — the headless-safe path a forked
 * Ant &lt;java&gt; task uses in place of the interactive-only
 * LogicalModelAuthoring.storeFsh.
 */
public class FshExportCliTest {

	private static final String RESOURCES_DIR = "resources/logical-models";

	@Test
	public void testMainWritesFshFile() throws Exception {
		File tempDir = new File("target/test-output-fsh-cli");
		tempDir.mkdirs();

		FshExportCli.main(new String[] { RESOURCES_DIR, tempDir.getAbsolutePath(), "R4" });

		File fshFile = new File(tempDir, "BloodPressure.fsh");
		assertTrue(fshFile.exists());
		String fsh = new String(java.nio.file.Files.readAllBytes(fshFile.toPath()));
		assertTrue(fsh.contains("Logical: BloodPressure"));
	}
}
