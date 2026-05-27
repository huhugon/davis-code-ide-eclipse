package com.skax.davis.ui.chat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.protocol.external.ExternalChatLifecycleEvent.Phase;
import com.skax.davis.ui.chat.protocol.external.ExternalChatRequest;

class ExternalChatBridgeTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private RecordingPublisher publisher;
	private ExternalChatBridge bridge;

	@BeforeEach
	void setUp() {
		publisher = new RecordingPublisher();
		bridge = ExternalChatBridge.getInstance();
		bridge.resetForTest();
		bridge.setEventPublisherForTest(publisher);
	}

	@AfterEach
	void tearDown() {
		bridge.resetForTest();
	}

	@Test
	@DisplayName("registerRequest 는 UUID requestId 발급 + pending lifecycle property Map 발행")
	void registerRequest_publishesPending() {
		ExternalChatRequest req = newMinimalRequest("test-prompt");

		String requestId = bridge.registerRequest(req, /* tabId */ "tab-1");

		assertNotNull(requestId);
		assertEquals(36, requestId.length(), "UUID hex 36자");
		assertEquals(1, publisher.events.size());
		assertEquals(ExternalChatBridge.TOPIC_LIFECYCLE, publisher.events.get(0).topic);

		// spec §4.1 — property keys: requestId, phase, agentTask
		Map<String, Object> props = asProps(publisher.events.get(0).data);
		assertEquals(requestId, props.get(ExternalChatBridge.PROPERTY_REQUEST_ID));
		assertEquals(Phase.PENDING, props.get(ExternalChatBridge.PROPERTY_PHASE));
		assertNull(props.get(ExternalChatBridge.PROPERTY_AGENT_TASK));
	}

	@Test
	@DisplayName("notifyStreamStart 는 internalReqId 매핑 후에만 lifecycle 발행")
	void streamStart_requiresMapping() {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		publisher.events.clear();

		// 매핑 전에는 silent skip
		bridge.notifyStreamStart("internal-1");
		assertTrue(publisher.events.isEmpty(), "매핑 없으면 발행 X");

		// 매핑 후 streaming phase 발행
		bridge.bindInternalReqId(requestId, "internal-1");
		bridge.notifyStreamStart("internal-1");

		assertEquals(1, publisher.events.size());
		Map<String, Object> props = asProps(publisher.events.get(0).data);
		assertEquals(Phase.STREAMING, props.get(ExternalChatBridge.PROPERTY_PHASE));
		assertEquals(requestId, props.get(ExternalChatBridge.PROPERTY_REQUEST_ID));
	}

	@Test
	@DisplayName("notifyStreamEnd 는 done lifecycle + ok response 발행 후 컨텍스트 정리")
	void streamEnd_publishesDoneAndResponse() throws Exception {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, "tab-99");
		bridge.bindInternalReqId(requestId, "internal-9");
		publisher.events.clear();

		bridge.notifyStreamEnd("internal-9", "최종 응답 본문");

		// done lifecycle + response 2건
		assertEquals(2, publisher.events.size());
		assertEquals(ExternalChatBridge.TOPIC_LIFECYCLE, publisher.events.get(0).topic);
		assertEquals(Phase.DONE,
			asProps(publisher.events.get(0).data).get(ExternalChatBridge.PROPERTY_PHASE));

		assertEquals(ExternalChatBridge.TOPIC_RESPONSE, publisher.events.get(1).topic);
		Map<String, Object> respProps = asProps(publisher.events.get(1).data);
		assertEquals(requestId, respProps.get(ExternalChatBridge.PROPERTY_REQUEST_ID));
		Map<String, Object> result = parseResult(respProps);
		assertEquals(requestId, result.get("requestId"));
		assertEquals("ok", result.get("status"));
		assertEquals("최종 응답 본문", result.get("content"));
		assertEquals("tab-99", result.get("tabId"));
		assertNotNull(result.get("durationMs"));
		// SP#18 단건 시나리오 — appliedDiffs/proposedDiffs/failedDiffs/partial 은
		// 미구현 (DC-614 Headless Auto-Apply 후속). NON_NULL 직렬화 정책으로 페이로드에서 제거됨.
		assertUnfilledDiffFields(result);

		// 컨텍스트 정리 검증 — 동일 internalReqId 재호출은 silent skip
		publisher.events.clear();
		bridge.notifyStreamEnd("internal-9", "재호출");
		assertTrue(publisher.events.isEmpty(), "completeRequest 후 매핑 제거");
	}

	@Test
	@DisplayName("notifyError 는 error lifecycle + error response 발행 + 부분 content 보존")
	void error_publishesErrorAndPartial() throws Exception {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		bridge.bindInternalReqId(requestId, "internal-err");
		publisher.events.clear();

		bridge.notifyError("internal-err", "LLM timeout", "partial...");

		assertEquals(2, publisher.events.size());
		assertEquals(Phase.ERROR,
			asProps(publisher.events.get(0).data).get(ExternalChatBridge.PROPERTY_PHASE));

		Map<String, Object> result = parseResult(asProps(publisher.events.get(1).data));
		assertEquals("error", result.get("status"));
		assertEquals("LLM timeout", result.get("error"));
		assertEquals("partial...", result.get("content"));
		assertUnfilledDiffFields(result);
	}

	@Test
	@DisplayName("notifyCancelled 는 cancelled lifecycle + cancelled response")
	void cancelled_publishesCancelled() throws Exception {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		bridge.bindInternalReqId(requestId, "internal-cancel");
		publisher.events.clear();

		bridge.notifyCancelled("internal-cancel", "midway");

		assertEquals(Phase.CANCELLED,
			asProps(publisher.events.get(0).data).get(ExternalChatBridge.PROPERTY_PHASE));
		Map<String, Object> result = parseResult(asProps(publisher.events.get(1).data));
		assertEquals("cancelled", result.get("status"));
		assertUnfilledDiffFields(result);
	}

	@Test
	@DisplayName("abortRequest — internalReqId 매핑 전 ChatView 부재 시 즉시 error 발행")
	void abortRequest_withoutMapping() throws Exception {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		publisher.events.clear();

		bridge.abortRequest(requestId, "chat_view_unavailable");

		assertEquals(2, publisher.events.size());
		assertEquals(Phase.ERROR,
			asProps(publisher.events.get(0).data).get(ExternalChatBridge.PROPERTY_PHASE));
		Map<String, Object> result = parseResult(asProps(publisher.events.get(1).data));
		assertEquals("error", result.get("status"));
		assertEquals("chat_view_unavailable", result.get("error"));
		assertUnfilledDiffFields(result);
	}

	@Test
	@DisplayName("agent_task lifecycle 은 phase + agentTask JSON 문자열 페이로드 포함")
	void agentTaskStart_publishesAgentTask() throws Exception {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		bridge.bindInternalReqId(requestId, "internal-agent");
		publisher.events.clear();

		bridge.notifyAgentTaskStart("internal-agent", "task-1", "분석", 3, 10);

		Map<String, Object> props = asProps(publisher.events.get(0).data);
		assertEquals(Phase.AGENT_TASK_START, props.get(ExternalChatBridge.PROPERTY_PHASE));
		// spec §4.1 — agentTask 는 String (JSON) 으로 발행. 외부 번들이 davis-code 타입
		// 의존 없이 Map<String,Object> 또는 자체 DTO 로 역직렬화한다.
		Object rawAgentTask = props.get(ExternalChatBridge.PROPERTY_AGENT_TASK);
		assertInstanceOf(String.class, rawAgentTask,
			"agentTask property 는 JSON 문자열이어야 한다 (OSGi 클래스로더 분리)");
		Map<String, Object> agentTask =
			MAPPER.readValue((String) rawAgentTask, new TypeReference<Map<String, Object>>() {});
		assertEquals("task-1", agentTask.get("taskId"));
		assertEquals(3, agentTask.get("current"));
		assertEquals(10, agentTask.get("total"));
	}

	@Test
	@DisplayName("singleton — getInstance 는 동일 객체 반환")
	void singleton() {
		assertSame(ExternalChatBridge.getInstance(), ExternalChatBridge.getInstance());
	}

	// === spec §6.2 동시 외부 요청 가드 ===

	@Test
	@DisplayName("hasActiveRequest — register 전에는 false, register 후 true, abort 후 false")
	void hasActiveRequest_lifecycle() {
		assertTrue(!bridge.hasActiveRequest(), "초기 상태는 비어있다");

		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		assertTrue(bridge.hasActiveRequest(),
			"register 직후(PENDING)에는 활성 요청 존재");

		bridge.abortRequest(requestId, "chat_view_unavailable");
		assertTrue(!bridge.hasActiveRequest(),
			"abort 후 completeRequest 가 byRequestId 정리 → 비어있어야 한다");
	}

	@Test
	@DisplayName("hasActiveRequest — bindInternalReqId 단계(STREAMING)에서도 true")
	void hasActiveRequest_duringStreaming() {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		bridge.bindInternalReqId(requestId, "internal-stream");

		assertTrue(bridge.hasActiveRequest(),
			"PENDING → STREAMING 전이 후에도 활성 요청으로 카운트되어야 동시 요청 거절 가능");

		bridge.abortRequest(requestId, "test_cleanup");
		assertTrue(!bridge.hasActiveRequest());
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asProps(Object data) {
		assertTrue(data instanceof Map, "spec §4.1 — IEventBroker payload는 property Map 이어야 한다");
		return (Map<String, Object>) data;
	}

	/**
	 * spec §4.1 — response property "result" 는 JSON 문자열로 발행된다.
	 * 외부 번들은 davis-code 의 {@code ExternalChatResult} 타입에 의존하지 않고
	 * 자체 DTO 또는 {@code Map<String, Object>} 로 역직렬화한다. 본 테스트는
	 * 외부 플러그인의 가장 간단한 수신 패턴(Map)을 그대로 모방해 OSGi 클래스로더
	 * 분리에 안전한지 검증한다.
	 */
	private static Map<String, Object> parseResult(Map<String, Object> respProps) throws Exception {
		Object raw = respProps.get(ExternalChatBridge.PROPERTY_RESULT);
		assertInstanceOf(String.class, raw,
			"result property 는 JSON 문자열이어야 한다 (OSGi 클래스로더 분리)");
		return MAPPER.readValue((String) raw, new TypeReference<Map<String, Object>>() {});
	}

	/**
	 * SP#18 단건 시나리오에서 미구현인 4개 필드의 회귀 가드.
	 * NON_NULL 직렬화 정책으로 페이로드에서 제거되어야 한다 (외부 플러그인이
	 * "곧 채워질 것" 으로 잘못 기대하지 않도록 가이드 정합성 유지).
	 *
	 * <p>DC-614 (Headless Auto-Apply) 머지 후 본 가드가 깨지면, 가이드
	 * (`docs/conventions/eclipse-external-plugin-example.md`) MyChatResult DTO 의
	 * 4개 필드 주석을 함께 갱신할 것.</p>
	 */
	private static void assertUnfilledDiffFields(Map<String, Object> result) {
		assertNull(result.get("appliedDiffs"),
			"SP#18 단건 시나리오 — appliedDiffs 미구현 (DC-614 후속). 채워지기 시작했다면 가이드 갱신 필요");
		assertNull(result.get("proposedDiffs"),
			"SP#18 단건 시나리오 — proposedDiffs 미구현 (reviewMode='external'은 DC-614 후속)");
		assertNull(result.get("failedDiffs"),
			"SP#18 단건 시나리오 — failedDiffs 미구현 (diff 처리 경로 없음)");
		assertNull(result.get("partial"),
			"SP#18 단건 시나리오 — partial 미구현 (.partial(...) 호출 없음)");
	}

	private ExternalChatRequest newMinimalRequest(String prompt) {
		return new ExternalChatRequest(prompt, null, null, null, null, null, null, "test-caller");
	}

	/**
	 * EventPublisher functional interface 의 test double — post 호출만 기록한다.
	 * IEventBroker 의 EventHandler 타입이 OSGi internal API 라 직접 구현 회피.
	 */
	private static final class RecordingPublisher implements ExternalChatBridge.EventPublisher {
		final List<RecordedEvent> events = new ArrayList<>();

		@Override
		public boolean post(String topic, Object data) {
			events.add(new RecordedEvent(topic, data));
			return true;
		}
	}

	private static final class RecordedEvent {
		final String topic;
		final Object data;

		RecordedEvent(String topic, Object data) {
			this.topic = topic;
			this.data = data;
		}
	}
}
