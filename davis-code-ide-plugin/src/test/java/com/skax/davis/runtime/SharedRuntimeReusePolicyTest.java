package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SharedRuntimeReusePolicyTest {

	@Test
	void sharedOff_sameController_reusable() {
		assertTrue(SharedRuntimeReusePolicy.isReusableRecord(
				"eclipse", "1.0.0", false, "eclipse", "1.0.0"));
	}

	@Test
	void sharedOff_differentController_notReusable() {
		assertFalse(SharedRuntimeReusePolicy.isReusableRecord(
				"vscode", "1.0.0", false, "eclipse", "1.0.0"));
	}

	@Test
	void sharedOn_sameVersion_reusableRegardlessOfController() {
		assertTrue(SharedRuntimeReusePolicy.isReusableRecord(
				"vscode", "1.0.0", true, "eclipse", "1.0.0"));
	}

	@Test
	void sharedOn_differentVersion_notReusable() {
		assertFalse(SharedRuntimeReusePolicy.isReusableRecord(
				"vscode", "1.0.0", true, "eclipse", "1.1.0"));
	}

	@Test
	void sharedOn_blankRecordVersion_notReusable() {
		assertFalse(SharedRuntimeReusePolicy.isReusableRecord(
				"vscode", "", true, "eclipse", "1.0.0"));
	}

	@Test
	void sharedOn_nullRecordVersion_notReusable() {
		assertFalse(SharedRuntimeReusePolicy.isReusableRecord(
				"vscode", null, true, "eclipse", "1.0.0"));
	}

	@Test
	void sharedOn_nullInstalledVersion_notReusable() {
		assertFalse(SharedRuntimeReusePolicy.isReusableRecord(
				"vscode", "1.0.0", true, "eclipse", null));
	}

	@Test
	void sharedOn_bothManual_notReusable() {
		assertFalse(SharedRuntimeReusePolicy.isReusableRecord(
				"vscode", "manual", true, "eclipse", "manual"));
	}
}
