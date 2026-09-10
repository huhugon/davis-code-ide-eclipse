package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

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

	@Test
	void launchMatches_nullRecord_false() {
		assertFalse(SharedRuntimeReusePolicy.launchMatches(null, Collections.emptyMap()));
	}

	@Test
	void launchMatches_emptyExpected_nonEmptyRecord_true() {
		Map<String, String> record = new HashMap<>();
		record.put("admin_api_url", "http://localhost:8001/api/");
		assertTrue(SharedRuntimeReusePolicy.launchMatches(record, Collections.emptyMap()));
	}

	@Test
	void launchMatches_allEqual_true() {
		Map<String, String> record = new HashMap<>();
		record.put("admin_api_url", "http://localhost:8001/api/");
		record.put("total_tool_call_limit", "8");
		Map<String, String> expected = new HashMap<>();
		expected.put("admin_api_url", "http://localhost:8001/api/");
		expected.put("total_tool_call_limit", "8");
		assertTrue(SharedRuntimeReusePolicy.launchMatches(record, expected));
	}

	@Test
	void launchMatches_oneDiffers_false() {
		Map<String, String> record = new HashMap<>();
		record.put("admin_api_url", "http://localhost:8001/api/");
		record.put("total_tool_call_limit", "8");
		Map<String, String> expected = new HashMap<>();
		expected.put("admin_api_url", "http://localhost:8001/api/");
		expected.put("total_tool_call_limit", "16");
		assertFalse(SharedRuntimeReusePolicy.launchMatches(record, expected));
	}

	@Test
	void launchMatches_nullExpectedValue_skipped() {
		Map<String, String> record = new HashMap<>();
		record.put("admin_api_url", "http://localhost:8001/api/");
		Map<String, String> expected = new HashMap<>();
		expected.put("admin_api_url", "http://localhost:8001/api/");
		expected.put("davis_runtime_profile", null);
		assertTrue(SharedRuntimeReusePolicy.launchMatches(record, expected));
	}
}
