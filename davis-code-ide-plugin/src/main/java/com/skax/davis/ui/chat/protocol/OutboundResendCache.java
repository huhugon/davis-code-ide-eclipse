package com.skax.davis.ui.chat.protocol;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Cache for outbound WebSocket messages by reqId, used to resend rejected requests.
 *
 * When auth fails (expired/invalid/AUTH_REQUIRED), the runtime includes the original
 * request's reqId in the replyTo field. This cache allows us to retrieve the original
 * message and resend it after re-authentication.
 *
 * Max size: 50 entries (FIFO eviction when exceeded).
 */
public class OutboundResendCache {

	private static final int MAX_CACHE_SIZE = 50;
	private static final ObjectMapper objectMapper = new ObjectMapper();

	/**
	 * LinkedHashMap maintains insertion order for FIFO eviction.
	 */
	private final Map<String, String> cache = new LinkedHashMap<String, String>(MAX_CACHE_SIZE, 0.75f, false) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
			return size() > MAX_CACHE_SIZE;
		}
	};

	/**
	 * Store serialized outbound message (raw JSON string) by reqId.
	 * If reqId is missing or invalid, silently ignore (no-op).
	 *
	 * @param rawMessage serialized JSON message from MessageFactory.serialize()
	 */
	public synchronized void remember(String rawMessage) {
		if (rawMessage == null || rawMessage.trim().isEmpty()) {
			return;
		}

		try {
			JsonNode node = objectMapper.readTree(rawMessage);
			// auth 계열 메시지는 자격 증명(라이선스 키)을 담으므로 재전송용으로 보관하지 않는다
			JsonNode kindNode = node.get("kind");
			if (kindNode != null && kindNode.isTextual() && "auth".equals(kindNode.asText())) {
				return;
			}
			JsonNode reqIdNode = node.get("reqId");
			if (reqIdNode != null && reqIdNode.isTextual()) {
				String reqId = reqIdNode.asText();
				if (!reqId.isEmpty()) {
					cache.put(reqId, rawMessage);
				}
			}
		} catch (Exception e) {
			// Silent fail: malformed JSON or missing reqId means no cache entry
		}
	}

	/**
	 * Retrieve cached message by reqId.
	 *
	 * @param reqId the request ID from replyTo field of auth failure response
	 * @return cached JSON string, or null if not found
	 */
	public synchronized String get(String reqId) {
		return cache.get(reqId);
	}

	/**
	 * Clear all cached messages (on disconnect/reconnect).
	 */
	public synchronized void clear() {
		cache.clear();
	}

	/**
	 * Get current cache size (for testing).
	 */
	public synchronized int size() {
		return cache.size();
	}
}
