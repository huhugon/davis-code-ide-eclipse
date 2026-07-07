package com.skax.davis.ui.diff.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * DC-1072: TurnReview.chatTurnId(채팅 턴 위치 앵커)의 직렬화 계약 검증.
 *
 * <p>변경사항 박스는 {@code DiffController.renderTurnReviewPanel} 에서
 * {@code objectMapper.writeValueAsString(review)} 로 직렬화되어 JS webview 의
 * {@code renderTurnReview(reviewJson)} 로 전달된다. 따라서 JS 가
 * {@code review.chatTurnId} 로 턴 컨테이너({@code [data-turn-id]})를 앵커하려면
 * chatTurnId 가 이 JSON 에 실제로 실려야 한다. 이 테스트는 그 계약을 고정한다.</p>
 *
 * <p>chatTurnId(위치 앵커) / turnId(RPC용) / streamId(구버전 폴백) 세 값은 서로
 * 독립적으로 직렬화·역직렬화되어야 한다. chatTurnId 는 HIL interrupt/resume 으로 한
 * 채팅 턴이 여러 streamId 로 쪼개져도 불변인 앵커다.</p>
 *
 * <p>참고: 파싱 진입점 {@code DiffEngineClient.parseTurnReviewFromData} 는 한 줄
 * ({@code setChatTurnId(getStringValue(data, "chatTurnId"))}) 로 이웃한 setTurnId 와
 * 동형이며, static {@code DavisLogger}(Eclipse {@code Platform.getLog}) 의존 때문에
 * 순수 JUnit 에서 클래스 초기화가 불가능하다. 그래서 웹뷰로 나가는 실제 계약인 Jackson
 * 직렬화를 검증한다.</p>
 */
class TurnReviewChatTurnIdTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static TurnReview review(String turnId, String chatTurnId, String streamId) {
		TurnReview r = new TurnReview();
		r.setWorkspaceId("ws");
		r.setChatId("chat-1");
		r.setStatus("PENDING_DECISION");
		r.setTurnId(turnId);
		r.setChatTurnId(chatTurnId);
		r.setStreamId(streamId);
		return r;
	}

	@Test
	@DisplayName("직렬화 — chatTurnId 가 JSON 에 실리고 turnId/streamId 와 독립 보존")
	void chatTurnId_isSerializedIndependently() throws Exception {
		// turnId(=RPC diff transaction id)는 streamId 기반, chatTurnId 는 별개 채팅 턴 uuid.
		TurnReview r = review("stream-1", "chat-turn-abc", "stream-2");

		JsonNode json = MAPPER.readTree(MAPPER.writeValueAsString(r));

		// JS review.chatTurnId 가 채워지려면 이 키가 반드시 있어야 한다 (DC-1072 1순위 앵커).
		assertTrue(json.has("chatTurnId"), "직렬화 JSON 에 chatTurnId 키가 있어야 함");
		assertEquals("chat-turn-abc", json.get("chatTurnId").asText());
		// RPC 용 turnId 는 그대로 유지 — chatTurnId 로 덮이면 decide/reject 가 깨진다.
		assertEquals("stream-1", json.get("turnId").asText());
		// 구버전 폴백용 streamId(DC-1062) 도 그대로 유지.
		assertEquals("stream-2", json.get("streamId").asText());
	}

	@Test
	@DisplayName("chatTurnId 없는 구버전이면 JSON 에 non-null 값이 없음 — JS 가 streamId 폴백으로 내려감")
	void chatTurnId_absentIsNotAnchor() throws Exception {
		TurnReview r = review("stream-1", null, "stream-1");

		JsonNode json = MAPPER.readTree(MAPPER.writeValueAsString(r));

		// null 이거나 아예 없어야 한다 — 둘 다 JS 의 `if (review.chatTurnId)` 에서 falsy 로 폴백된다.
		assertTrue(!json.hasNonNull("chatTurnId"), "chatTurnId 는 non-null 앵커 값을 가지면 안 됨");
		// streamId 폴백(DC-1062)은 여전히 유효.
		assertEquals("stream-1", json.get("streamId").asText());
	}

	@Test
	@DisplayName("ADR-037 — verification 필드가 JSON 에 실리고 웹뷰에서 배지 렌더 가능")
	void verification_isSerializedForBadge() throws Exception {
		TurnReview r = review("turn-1", "chat-turn-1", "stream-1");
		TurnReview.VerificationInfo ver = new TurnReview.VerificationInfo();
		ver.setStatus("verified");
		ver.setReason(null);
		ver.setCommands(java.util.Arrays.asList("pytest tests/ -q"));
		ver.setBasis("pattern:pytest");
		r.setVerification(ver);

		JsonNode json = MAPPER.readTree(MAPPER.writeValueAsString(r));

		assertTrue(json.has("verification"), "직렬화 JSON 에 verification 키가 있어야 함");
		assertEquals("verified", json.get("verification").get("status").asText());
		assertEquals(1, json.get("verification").get("commands").size());
		assertEquals("pytest tests/ -q", json.get("verification").get("commands").get(0).asText());
		assertEquals("pattern:pytest", json.get("verification").get("basis").asText());
	}

	@Test
	@DisplayName("ADR-037 — unverified 상태도 reason 과 함께 직렬화")
	void verification_unverified_withReason() throws Exception {
		TurnReview r = review("turn-2", "chat-turn-2", "stream-2");
		TurnReview.VerificationInfo ver = new TurnReview.VerificationInfo();
		ver.setStatus("unverified");
		ver.setReason("No test files found");
		ver.setCommands(new java.util.ArrayList<>());
		r.setVerification(ver);

		JsonNode json = MAPPER.readTree(MAPPER.writeValueAsString(r));

		assertEquals("unverified", json.get("verification").get("status").asText());
		assertEquals("No test files found", json.get("verification").get("reason").asText());
	}

	@Test
	@DisplayName("ADR-037 — verification 필드 없음(하위호환)")
	void verification_absent() throws Exception {
		TurnReview r = review("turn-3", "chat-turn-3", "stream-3");
		// verification 을 설정하지 않음

		JsonNode json = MAPPER.readTree(MAPPER.writeValueAsString(r));

		// null 이거나 아예 없어야 한다 — JS 의 `if (review.verification)` 에서 falsy 로 처리
		assertTrue(!json.hasNonNull("verification"), "verification 은 null 이어야 함");
	}
}
