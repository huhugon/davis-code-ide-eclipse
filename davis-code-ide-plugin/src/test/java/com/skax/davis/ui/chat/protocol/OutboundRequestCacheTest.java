package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OutboundRequestCacheTest {

	private OutboundRequestCache cache;

	@BeforeEach
	void setUp() {
		cache = new OutboundRequestCache();
	}

	@Test
	@DisplayName("should store and retrieve message by reqId")
	void remember_and_get_message() {
		String message = "{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"req-123\",\"data\":{}}";
		cache.remember(message);

		String retrieved = cache.get("req-123");
		assertEquals(message, retrieved);
	}

	@Test
	@DisplayName("should return null for missing reqId")
	void get_missing_reqId_returns_null() {
		cache.remember("{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"req-123\",\"data\":{}}");

		String retrieved = cache.get("req-nonexistent");
		assertNull(retrieved);
	}

	@Test
	@DisplayName("should silently ignore message without reqId")
	void remember_message_without_reqId() {
		String message = "{\"kind\":\"system\",\"action\":\"ping\",\"data\":{}}";
		cache.remember(message);

		assertEquals(0, cache.size());
	}

	@Test
	@DisplayName("should silently ignore malformed JSON")
	void remember_malformed_json() {
		cache.remember("{invalid json");

		assertEquals(0, cache.size());
	}

	@Test
	@DisplayName("should ignore null and empty message")
	void remember_null_and_empty() {
		cache.remember(null);
		cache.remember("");

		assertEquals(0, cache.size());
	}

	@Test
	@DisplayName("should evict oldest entry when exceeding max size")
	void remember_exceeds_max_size() {
		// Fill cache to max (50)
		for (int i = 0; i < 50; i++) {
			String message = String.format(
				"{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"req-%d\",\"data\":{}}", i);
			cache.remember(message);
		}

		assertEquals(50, cache.size());

		// Add one more — should evict the first (req-0)
		String newMessage = "{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"req-50\",\"data\":{}}";
		cache.remember(newMessage);

		assertEquals(50, cache.size());
		assertNull(cache.get("req-0")); // oldest evicted
		assertNotNull(cache.get("req-50")); // newest present
		assertNotNull(cache.get("req-1")); // second oldest still present
	}

	@Test
	@DisplayName("should clear all entries")
	void clear() {
		cache.remember("{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"req-1\",\"data\":{}}");
		cache.remember("{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"req-2\",\"data\":{}}");

		assertEquals(2, cache.size());

		cache.clear();

		assertEquals(0, cache.size());
		assertNull(cache.get("req-1"));
	}

	@Test
	@DisplayName("should handle duplicate reqId (update existing)")
	void remember_duplicate_reqId() {
		String msg1 = "{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"req-1\",\"data\":{\"v\":1}}";
		String msg2 = "{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"req-1\",\"data\":{\"v\":2}}";

		cache.remember(msg1);
		assertEquals(1, cache.size());

		cache.remember(msg2);
		assertEquals(1, cache.size()); // still 1

		// Should have the newer message (msg2)
		String retrieved = cache.get("req-1");
		assertTrue(retrieved.contains("\"v\":2"));
	}

	@Test
	@DisplayName("should handle reqId with special characters")
	void remember_special_characters_in_reqId() {
		String message = "{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"req-abc-123_xyz\",\"data\":{}}";
		cache.remember(message);

		String retrieved = cache.get("req-abc-123_xyz");
		assertEquals(message, retrieved);
	}

	@Test
	@DisplayName("should not cache auth-kind messages (credentials must not be replayable)")
	void remember_skips_auth_kind_messages() {
		String message = "{\"kind\":\"auth\",\"action\":\"auth_request\",\"reqId\":\"req-auth-1\",\"data\":{\"licenseKey\":\"secret\"}}";
		cache.remember(message);

		assertNull(cache.get("req-auth-1"));
		assertEquals(0, cache.size());
	}
}
