package com.skax.davis.ui.chat.protocol;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 보낸 WebSocket 요청 원문을 reqId 별로 보관한다.
 *
 * 인증이 거부되면(expired/invalid/AUTH_REQUIRED) Runtime 은 원래 요청의 reqId 를 replyTo 에
 * 담아 보낸다. 이 캐시로 거부된 요청이 무엇이었는지 확인해 사용자에게 알리고 입력을 되돌린다.
 * 거부된 요청을 다시 보내는 용도로 쓰지 않는다 — 채팅·셸 명령·파일 쓰기가 중복 실행된다.
 *
 * Max size: 50 entries (FIFO eviction when exceeded).
 */
public class OutboundRequestCache {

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
			// auth 계열 메시지는 자격 증명(라이선스 키)을 담으므로 보관하지 않는다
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
