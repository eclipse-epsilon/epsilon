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
package org.eclipse.epsilon.emc.fhir.osgi;

import static org.eclipse.epsilon.emc.fhir.osgi.AntSupport.run;
import static org.eclipse.epsilon.emc.fhir.osgi.ConformanceOsgiFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.runtime.CoreException;
import org.hl7.fhir.r4.model.Patient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Headless lookup of the three model types under Ant. {@code epsilon.loadModel type="..."} looks the
 * type up in the {@code org.eclipse.epsilon.common.dt.modelType} extension point
 * ({@code ModelTypeExtension.forType}). The registrations live in the {@code dt} bundle (next to the
 * dialogs), so these tests run the real tasks through the headless Ant runner inside Equinox with that
 * bundle installed, where the extension registry is the one the bundles' {@code plugin.xml} files were
 * read into: {@code FHIR}, {@code FHIRConformance} and {@code FHIRLogicalModel} each resolve and load,
 * and an unknown type still fails. (History: the drivers once registered against an extension point that
 * does not exist, so the types never resolved; fixed on the deleted branch
 * {@code fix/fhir-emc-ant-model-type-registration}, commit 38f7644.)
 */
public class AntModelTypeTest {

	private Path dir;

	@BeforeEach
	public void setUp() throws Exception {
		dir = tempDir();
	}

	@AfterEach
	public void tearDown() throws Exception {
		delete(dir);
	}

	private String out(String file) throws Exception {
		return Files.readString(dir.resolve(file)).trim();
	}

	@Test
	public void conformanceModelTypeResolvesAndEolAcceptsTheModelRef() throws Exception {
		writeModel(dir);
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="C" type="FHIRConformance">
					<parameter name="conformanceDirectory" value="${dir}"/>
					<parameter name="fhirVersion" value="R4"/>
					<parameter name="useBaseSpec" value="false"/>
				</epsilon.loadModel>
				<epsilon.eol setBeans="true">
					<![CDATA[
					project.setProperty("counts", StructureDefinition.all.size() + "/" + ValueSet.all.size());
					]]>
					<model ref="C"/>
				</epsilon.eol>
				<echo file="${dir}/counts.txt">${counts}</echo>
				<epsilon.disposeModels/>
			</target></project>
			""");
		assertEquals("1/1", out("counts.txt"));
	}

	/** Load properties given to the task reach the model: generateSnapshots makes the load generate the snapshot from the base specification. */
	@Test
	public void loadTaskPassesThePropertiesToTheModel() throws Exception {
		writeModel(dir);
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="C" type="FHIRConformance">
					<parameter name="conformanceDirectory" value="${dir}"/>
					<parameter name="fhirVersion" value="R4"/>
					<parameter name="useBaseSpec" value="true"/>
					<parameter name="generateSnapshots" value="true"/>
				</epsilon.loadModel>
				<epsilon.eol setBeans="true">
					<![CDATA[
					project.setProperty("elements", StructureDefinition.all.first().snapshot.element.size().asString());
					]]>
					<model ref="C"/>
				</epsilon.eol>
				<echo file="${dir}/elements.txt">${elements}</echo>
				<epsilon.disposeModels/>
			</target></project>
			""");
		assertTrue(Integer.parseInt(out("elements.txt")) > 20, "a Patient snapshot, got " + out("elements.txt") + " elements");
	}

	@Test
	public void evlAndEglAcceptTheModelRef() throws Exception {
		writeModel(dir);
		Files.writeString(dir.resolve("check.evl"), """
			context StructureDefinition {
				constraint HasUrl { check : self.url.isDefined() message : 'no url' }
			}
			""");
		Files.writeString(dir.resolve("report.egl"), "[%=StructureDefinition.all.size()%] profile(s), [%=ValueSet.all.size()%] value set(s)");
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="C" type="FHIRConformance">
					<parameter name="conformanceDirectory" value="${dir}"/>
					<parameter name="useBaseSpec" value="false"/>
				</epsilon.loadModel>
				<epsilon.evl src="${dir}/check.evl" failOnErrors="true"><model ref="C"/></epsilon.evl>
				<epsilon.egl src="${dir}/report.egl" target="report.txt"><model ref="C"/></epsilon.egl>
				<epsilon.disposeModels/>
			</target></project>
			""");
		assertEquals("1 profile(s), 1 value set(s)", out("report.txt"));
	}

	@Test
	public void coreFhirModelTypeResolvesAndLoads() throws Exception {
		Files.writeString(dir.resolve("Patient-1.json"), R4.newJsonParser().encodeResourceToString(new Patient().setId("p1")));
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="F" type="FHIR">
					<parameter name="fhirVersion" value="R4"/>
					<parameter name="sourceType" value="file"/>
					<parameter name="directory" value="${dir}"/>
					<parameter name="storeOnDisposal" value="false"/>
				</epsilon.loadModel>
				<epsilon.eol setBeans="true">
					<![CDATA[
					project.setProperty("patients", Patient.all.size().asString());
					]]>
					<model ref="F"/>
				</epsilon.eol>
				<echo file="${dir}/patients.txt">${patients}</echo>
				<epsilon.disposeModels/>
			</target></project>
			""");
		assertEquals("1", out("patients.txt"));
	}

	@Test
	public void logicalModelTypeResolvesAndLoads() throws Exception {
		Files.writeString(dir.resolve("BloodPressure.json"), """
			{"resourceType":"StructureDefinition","url":"http://example.org/StructureDefinition/BloodPressure",
			 "name":"BloodPressure","status":"active","kind":"logical","abstract":false,
			 "type":"http://example.org/StructureDefinition/BloodPressure",
			 "baseDefinition":"http://hl7.org/fhir/StructureDefinition/Base","derivation":"specialization",
			 "snapshot":{"element":[{"id":"BloodPressure","path":"BloodPressure","min":0,"max":"*"}]}}
			""");
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="L" type="FHIRLogicalModel">
					<parameter name="logicalModelDirectory" value="${dir}"/>
					<parameter name="fhirVersion" value="R4"/>
					<parameter name="readOnLoad" value="true"/>
				</epsilon.loadModel>
				<epsilon.eol setBeans="true">
					<![CDATA[
					project.setProperty("names", LogicalModel.all.collect(m | m.name).concat(","));
					]]>
					<model ref="L"/>
				</epsilon.eol>
				<echo file="${dir}/names.txt">${names}</echo>
				<epsilon.disposeModels/>
			</target></project>
			""");
		assertEquals("BloodPressure", out("names.txt"));
	}

	@Test
	public void anUnregisteredTypeStillFails() throws Exception {
		assertThrows(CoreException.class, () -> run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="X" type="FHIRNoSuchType"/>
			</target></project>
			"""));
	}

	/**
	 * validate() and evaluate() through a ModelReference in the Ant tasks, over the packaged HAPI
	 * validator (task 4.1 under Ant: HAPI-2200 ServiceLoader scope, ICU4J, FHIRPath).
	 */
	@Test
	public void validateAndEvaluateRunInAnEolTask() throws Exception {
		writeModel(dir);
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="C" type="FHIRConformance">
					<parameter name="conformanceDirectory" value="${dir}"/>
					<parameter name="fhirVersion" value="R4"/>
					<parameter name="useBaseSpec" value="true"/>
				</epsilon.loadModel>
				<epsilon.eol setBeans="true">
					<![CDATA[
					var sd = StructureDefinition.all.first();
					var errors = sd.validate().select(i | i.severity = 'error' or i.severity = 'fatal');
					var bad = sd.validate('http://example.org/StructureDefinition/nope').select(i | i.severity = 'error');
					project.setProperty("result", errors.size() + "/" + bad.size() + "/" + sd.evaluate('url').first());
					]]>
					<model ref="C"/>
				</epsilon.eol>
				<echo file="${dir}/result.txt">${result}</echo>
				<epsilon.disposeModels/>
			</target></project>
			""");
		assertEquals("0/1/" + PROFILE_URL, out("result.txt"));
	}

	/** The scenarios as specified: EVL over every StructureDefinition's snapshot, EGL over Profile.allInstances(), and ETL. */
	@Test
	public void specifiedEvlEglAndEtlScenariosRunUnderAnt() throws Exception {
		writeModel(dir);
		Files.writeString(dir.resolve("check.evl"), """
			context StructureDefinition {
				constraint HasSnapshot { check : self.snapshot.element.size() > 0 message : 'no snapshot' }
			}
			""");
		Files.writeString(dir.resolve("report.egl"), "[%for (p in Profile.allInstances()) {%][%=p.name%];[%}%]");
		Files.writeString(dir.resolve("copy.etl"), """
			pre { project.setProperty("etl", "" + StructureDefinition.all.first().name); }
			""");
		run(dir, """
			<project default="main"><target name="main">
				<epsilon.loadModel name="C" type="FHIRConformance">
					<parameter name="conformanceDirectory" value="${dir}"/>
					<parameter name="fhirVersion" value="R4"/>
					<parameter name="useBaseSpec" value="true"/>
					<parameter name="generateSnapshots" value="true"/>
				</epsilon.loadModel>
				<epsilon.evl src="${dir}/check.evl" failOnErrors="true"><model ref="C"/></epsilon.evl>
				<epsilon.egl src="${dir}/report.egl" target="report.txt"><model ref="C"/></epsilon.egl>
				<epsilon.etl src="${dir}/copy.etl" setBeans="true"><model ref="C"/></epsilon.etl>
				<echo file="${dir}/etl.txt">${etl}</echo>
				<epsilon.disposeModels/>
			</target></project>
			""");
		assertEquals("OsgiPatient;", out("report.txt"));
		assertEquals("OsgiPatient", out("etl.txt"));
	}

	/**
	 * The terminologyServer load parameter reaches the model under Ant: a value set whose code system
	 * is not loaded is sent to the configured server (a local stub that counts requests) instead of
	 * failing as not expandable.
	 */
	@Test
	public void terminologyServerParameterIsUsedUnderAnt() throws Exception {
		writeModel(dir);
		Files.delete(dir.resolve("CodeSystem-osgi-sex.json")); // the value set now needs a server
		java.util.concurrent.atomic.AtomicInteger requests = new java.util.concurrent.atomic.AtomicInteger();
		var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", exchange -> {
			requests.incrementAndGet();
			byte[] body = "{\"resourceType\":\"OperationOutcome\",\"issue\":[{\"severity\":\"error\",\"code\":\"not-found\"}]}".getBytes();
			exchange.getResponseHeaders().add("Content-Type", "application/fhir+json");
			exchange.sendResponseHeaders(404, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
		try {
			// the stub has nothing to give, so the task fails; what matters is that the server was asked
			assertThrows(CoreException.class, () -> run(dir, """
				<project default="main"><target name="main">
					<epsilon.loadModel name="C" type="FHIRConformance">
						<parameter name="conformanceDirectory" value="${dir}"/>
						<parameter name="fhirVersion" value="R4"/>
						<parameter name="useBaseSpec" value="false"/>
						<parameter name="terminologyServer" value="http://127.0.0.1:%d/fhir"/>
					</epsilon.loadModel>
					<epsilon.eol>
						<![CDATA[
						ValueSet.all.first().expand();
						]]>
						<model ref="C"/>
					</epsilon.eol>
					<epsilon.disposeModels/>
				</target></project>
				""".formatted(server.getAddress().getPort())));
		} finally {
			server.stop(0);
		}
		assertTrue(requests.get() > 0, "the stub terminology server was asked: " + requests.get() + " request(s)");
	}
}
