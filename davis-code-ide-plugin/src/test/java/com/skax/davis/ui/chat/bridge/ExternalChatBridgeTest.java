package com.skax.davis.ui.chat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

import com.skax.davis.ui.chat.protocol.external.ExternalChatLifecycleEvent;
import com.skax.davis.ui.chat.protocol.external.ExternalChatLifecycleEvent.Phase;
import com.skax.davis.ui.chat.protocol.external.ExternalChatRequest;
import com.skax.davis.ui.chat.protocol.external.ExternalChatResult;

class ExternalChatBridgeTest {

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
	void streamEnd_publishesDoneAndResponse() {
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
		ExternalChatResult result = (ExternalChatResult) respProps.get(ExternalChatBridge.PROPERTY_RESULT);
		assertNotNull(result);
		assertEquals(requestId, result.getRequestId());
		assertEquals("ok", result.getStatus());
		assertEquals("최종 응답 본문", result.getContent());
		assertEquals("tab-99", result.getTabId());
		assertNotNull(result.getDurationMs());

		// 컨텍스트 정리 검증 — 동일 internalReqId 재호출은 silent skip
		publisher.events.clear();
		bridge.notifyStreamEnd("internal-9", "재호출");
		assertTrue(publisher.events.isEmpty(), "completeRequest 후 매핑 제거");
	}

	@Test
	@DisplayName("notifyError 는 error lifecycle + error response 발행 + 부분 content 보존")
	void error_publishesErrorAndPartial() {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		bridge.bindInternalReqId(requestId, "internal-err");
		publisher.events.clear();

		bridge.notifyError("internal-err", "LLM timeout", "partial...");

		assertEquals(2, publisher.events.size());
		assertEquals(Phase.ERROR,
			asProps(publisher.events.get(0).data).get(ExternalChatBridge.PROPERTY_PHASE));

		ExternalChatResult result = (ExternalChatResult)
			asProps(publisher.events.get(1).data).get(ExternalChatBridge.PROPERTY_RESULT);
		assertEquals("error", result.getStatus());
		assertEquals("LLM timeout", result.getError());
		assertEquals("partial...", result.getContent());
	}

	@Test
	@DisplayName("notifyCancelled 는 cancelled lifecycle + cancelled response")
	void cancelled_publishesCancelled() {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		bridge.bindInternalReqId(requestId, "internal-cancel");
		publisher.events.clear();

		bridge.notifyCancelled("internal-cancel", "midway");

		assertEquals(Phase.CANCELLED,
			asProps(publisher.events.get(0).data).get(ExternalChatBridge.PROPERTY_PHASE));
		ExternalChatResult result = (ExternalChatResult)
			asProps(publisher.events.get(1).data).get(ExternalChatBridge.PROPERTY_RESULT);
		assertEquals("cancelled", result.getStatus());
	}

	@Test
	@DisplayName("abortRequest — internalReqId 매핑 전 ChatView 부재 시 즉시 error 발행")
	void abortRequest_withoutMapping() {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		publisher.events.clear();

		bridge.abortRequest(requestId, "chat_view_unavailable");

		assertEquals(2, publisher.events.size());
		assertEquals(Phase.ERROR,
			asProps(publisher.events.get(0).data).get(ExternalChatBridge.PROPERTY_PHASE));
		ExternalChatResult result = (ExternalChatResult)
			asProps(publisher.events.get(1).data).get(ExternalChatBridge.PROPERTY_RESULT);
		assertEquals("error", result.getStatus());
		assertEquals("chat_view_unavailable", result.getError());
	}

	@Test
	@DisplayName("agent_task lifecycle 은 phase + agentTask payload 포함")
	void agentTaskStart_publishesAgentTask() {
		ExternalChatRequest req = newMinimalRequest("p");
		String requestId = bridge.registerRequest(req, null);
		bridge.bindInternalReqId(requestId, "internal-agent");
		publisher.events.clear();

		bridge.notifyAgentTaskStart("internal-agent", "task-1", "분석", 3, 10);

		Map<String, Object> props = asProps(publisher.events.get(0).data);
		assertEquals(Phase.AGENT_TASK_START, props.get(ExternalChatBridge.PROPERTY_PHASE));
		ExternalChatLifecycleEvent.AgentTask agentTask =
			(ExternalChatLifecycleEvent.AgentTask) props.get(ExternalChatBridge.PROPERTY_AGENT_TASK);
		assertNotNull(agentTask);
		assertEquals("task-1", agentTask.getTaskId());
		assertEquals(Integer.valueOf(3), agentTask.getCurrent());
		assertEquals(Integer.valueOf(10), agentTask.getTotal());
	}

	@Test
	@DisplayName("singleton — getInstance 는 동일 객체 반환")
	void singleton() {
		assertSame(ExternalChatBridge.getInstance(), ExternalChatBridge.getInstance());
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asProps(Object data) {
		assertTrue(data instanceof Map, "spec §4.1 — IEventBroker payload는 property Map 이어야 한다");
		return (Map<String, Object>) data;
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
