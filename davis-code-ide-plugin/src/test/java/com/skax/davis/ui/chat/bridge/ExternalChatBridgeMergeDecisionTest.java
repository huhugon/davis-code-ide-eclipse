package com.skax.davis.ui.chat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.protocol.external.ExternalChatRequest;
import com.skax.davis.ui.diff.model.TurnFileChange;

/**
 * DC-810 단위 테스트 — 분리형 머지 판정(applyProposedDiff / rejectProposedDiff).
 *
 * <p>외부 view 의 apply/reject 가 Runtime DC-809 chat RPC(chat/apply_proposed_diff·
 * chat/reject_proposed_diff)로 라우팅되고, 결과가 분리형 토픽
 * ({@value ExternalChatBridge#TOPIC_APPLY_RESPONSE} /
 * {@value ExternalChatBridge#TOPIC_REJECT_RESPONSE})에 발행되는 전 흐름을 검증한다.
 * 실제 WebSocket 대신 {@link RecordingRouter} 로 RPC 응답을 주입한다.</p>
 *
 * <p>RecordingPublisher / 헬퍼 패턴은 {@link ExternalChatBridgeDecideProposedDiffTest} 와 동일.</p>
 */
class ExternalChatBridgeMergeDecisionTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final String DIFF_ID = "diff-id-1";
	private static final String AFTER_HASH = "hash-abc123";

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

	// === apply → chat/apply_proposed_diff ===

	@Test
	@DisplayName("apply — chat/apply_proposed_diff 로 라우팅(externalRequestId+diffId+hash 전달)하고 apply_response 에 status=ok")
	void apply_routesToRpc_publishesApplyResponseOk() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-1");
		router.result = okResult();
		publisher.events.clear();

		bridge.applyProposedDiff(router.requestId, DIFF_ID, AFTER_HASH);

		// router(apply) 가 정확한 인자로 1회 호출됨 — externalRequestId 는 chat envelope reqId(internalReqId).
		assertEquals(1, router.calls);
		assertEquals("apply", router.lastAction);
		assertEquals("internal-1", router.lastExternalRequestId);
		assertEquals(DIFF_ID, router.lastDiffId);
		assertEquals(AFTER_HASH, router.lastExpectedAfterHash);

		Map<String, Object> result = lastResult(ExternalChatBridge.TOPIC_APPLY_RESPONSE);
		assertEquals(router.requestId, result.get("requestId"));
		assertEquals(DIFF_ID, result.get("diffId"));
		assertEquals("ok", result.get("status"));
		assertNull(result.get("error"));
		assertNotNull(result.get("appliedDiff"), "ok 시 appliedDiff 채워짐");
	}

	@Test
	@DisplayName("apply — Runtime 이 conflict(hash_mismatch) 응답하면 그대로 매핑")
	void apply_runtimeConflict_mapsToConflict() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-2");
		Map<String, Object> conflict = new HashMap<>();
		conflict.put("status", "conflict");
		conflict.put("error", "hash_mismatch");
		router.result = conflict;
		publisher.events.clear();

		bridge.applyProposedDiff(router.requestId, DIFF_ID, "STALE-HASH");

		assertEquals(1, router.calls, "hash 검증은 Runtime 권위 — RPC 는 전송됨");
		Map<String, Object> result = lastResult(ExternalChatBridge.TOPIC_APPLY_RESPONSE);
		assertEquals("conflict", result.get("status"));
		assertEquals("hash_mismatch", result.get("error"));
	}

	@Test
	@DisplayName("apply — turn 에 없는 diffId 면 unknown_diff(클라 가드), RPC 미전송")
	void apply_unknownDiffId_error_rpcNotSent() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-3");
		publisher.events.clear();

		bridge.applyProposedDiff(router.requestId, "no-such-diff", AFTER_HASH);

		assertEquals(0, router.calls);
		Map<String, Object> result = lastResult(ExternalChatBridge.TOPIC_APPLY_RESPONSE);
		assertEquals("error", result.get("status"));
		assertEquals("unknown_diff", result.get("error"));
	}

	@Test
	@DisplayName("apply — diffId 누락 시 invalid_request, RPC 미전송")
	void apply_missingDiffId_invalidRequest() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-3b");
		publisher.events.clear();

		bridge.applyProposedDiff(router.requestId, /*diffId*/ null, AFTER_HASH);

		assertEquals(0, router.calls);
		Map<String, Object> result = lastResult(ExternalChatBridge.TOPIC_APPLY_RESPONSE);
		assertEquals("error", result.get("status"));
		assertEquals("invalid_request", result.get("error"));
	}

	// === reject → chat/reject_proposed_diff ===

	@Test
	@DisplayName("reject — chat/reject_proposed_diff 로 라우팅(reason 전달)하고 reject_response 에 status=ok + filesRestored")
	void reject_routesToRpc_publishesRejectResponseOk() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-4");
		Map<String, Object> ok = new HashMap<>();
		ok.put("status", "ok");
		ok.put("filesRestored", Arrays.asList("/ws/app.py"));
		router.result = ok;
		publisher.events.clear();

		bridge.rejectProposedDiff(router.requestId, /*diffId*/ null, "방향이 틀림");

		assertEquals(1, router.calls);
		assertEquals("reject", router.lastAction);
		assertEquals("internal-4", router.lastExternalRequestId);
		assertEquals("방향이 틀림", router.lastReason);

		Map<String, Object> result = lastResult(ExternalChatBridge.TOPIC_REJECT_RESPONSE);
		assertEquals("ok", result.get("status"));
		assertEquals(Arrays.asList("/ws/app.py"), result.get("filesRestored"));
	}

	@Test
	@DisplayName("reject — Runtime 이 error(turn_in_progress) 응답하면 그대로 매핑")
	void reject_runtimeError_mapsToError() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-5");
		Map<String, Object> err = new HashMap<>();
		err.put("status", "error");
		err.put("error", "turn_in_progress");
		router.result = err;
		publisher.events.clear();

		bridge.rejectProposedDiff(router.requestId, DIFF_ID, null);

		Map<String, Object> result = lastResult(ExternalChatBridge.TOPIC_REJECT_RESPONSE);
		assertEquals("error", result.get("status"));
		assertEquals("turn_in_progress", result.get("error"));
	}

	// === 가드 / 라이프사이클 ===

	@Test
	@DisplayName("미등록 requestId — apply_response 에 snapshot_unavailable, RPC 미전송")
	void unboundRequestId_snapshotUnavailable() throws Exception {
		bridge.applyProposedDiff("no-such-req", DIFF_ID, AFTER_HASH);

		Map<String, Object> result = lastResult(ExternalChatBridge.TOPIC_APPLY_RESPONSE);
		assertEquals("error", result.get("status"));
		assertEquals("snapshot_unavailable", result.get("error"));
	}

	@Test
	@DisplayName("apply 성공 후 같은 requestId reject — pending 소멸로 snapshot_unavailable")
	void afterSuccessfulApply_thenReject_snapshotUnavailable() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-6");
		router.result = okResult();

		bridge.applyProposedDiff(router.requestId, DIFF_ID, AFTER_HASH);
		assertEquals("ok", lastResult(ExternalChatBridge.TOPIC_APPLY_RESPONSE).get("status"));
		publisher.events.clear();

		// 두 번째(reject) — 첫 결정으로 turn 확정·pending 제거됨.
		bridge.rejectProposedDiff(router.requestId, DIFF_ID, null);
		Map<String, Object> result = lastResult(ExternalChatBridge.TOPIC_REJECT_RESPONSE);
		assertEquals("error", result.get("status"));
		assertEquals("snapshot_unavailable", result.get("error"));
	}

	// === Helpers ===

	private RecordingRouter setupPendingDecision(String internalReqId) {
		ExternalChatRequest req = newExternalRequest();
		String requestId = bridge.registerRequest(req, "tab");
		bridge.bindInternalReqId(requestId, internalReqId);
		RecordingRouter router = new RecordingRouter();
		router.requestId = requestId;
		bridge.cacheTurnFiles(internalReqId, Arrays.asList(makeChangeWithAfter()));
		bridge.cacheTurnIdentity(internalReqId, "ws", "chat", "turn", router);
		bridge.notifyStreamEnd(internalReqId, "외부 검토 대상");
		return router;
	}

	private ExternalChatRequest newExternalRequest() {
		return new ExternalChatRequest("p", null, null, null, null, null, "external", "test-caller");
	}

	private TurnFileChange makeChangeWithAfter() {
		TurnFileChange f = new TurnFileChange();
		f.setPath("/ws/app.py");
		f.setOperation("modify");
		f.setAdditions(1);
		f.setDeletions(1);
		f.setDiffText("@@ -1 +1 @@\n-a = 1\n+a = 2\n");
		f.setOriginalContent("a = 1\n");
		f.setAfterContent("a = 2\n");
		f.setAfterHash(AFTER_HASH);
		f.setDiffId(DIFF_ID);
		return f;
	}

	private static Map<String, Object> okResult() {
		Map<String, Object> m = new HashMap<>();
		m.put("status", "ok");
		return m;
	}

	/** 지정 토픽에 마지막으로 발행된 result JSON 을 파싱한다. */
	private Map<String, Object> lastResult(String topic) throws Exception {
		RecordedEvent last = null;
		for (RecordedEvent e : publisher.events) {
			if (topic.equals(e.topic)) {
				last = e;
			}
		}
		assertNotNull(last, topic + " 이벤트가 발행돼야 함");
		Map<String, Object> props = asProps(last.data);
		Object raw = props.get(ExternalChatBridge.PROPERTY_RESULT);
		assertInstanceOf(String.class, raw);
		return MAPPER.readValue((String) raw, new TypeReference<Map<String, Object>>() {});
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asProps(Object data) {
		assertTrue(data instanceof Map);
		return (Map<String, Object>) data;
	}

	private static final class RecordingRouter implements ExternalChatBridge.DecisionRouter {
		volatile String requestId;            // 외부 requestId (UUID)
		volatile String lastAction;           // "apply" | "reject"
		volatile String lastExternalRequestId;
		volatile String lastDiffId;
		volatile String lastExpectedAfterHash;
		volatile String lastReason;
		volatile int calls = 0;
		volatile Map<String, Object> result = new HashMap<>();

		@Override
		public CompletableFuture<Map<String, Object>> apply(String externalRequestId, String diffId,
				String expectedAfterHash) {
			calls++;
			lastAction = "apply";
			lastExternalRequestId = externalRequestId;
			lastDiffId = diffId;
			lastExpectedAfterHash = expectedAfterHash;
			return CompletableFuture.completedFuture(result);
		}

		@Override
		public CompletableFuture<Map<String, Object>> reject(String externalRequestId, String diffId,
				String reason) {
			calls++;
			lastAction = "reject";
			lastExternalRequestId = externalRequestId;
			lastDiffId = diffId;
			lastReason = reason;
			return CompletableFuture.completedFuture(result);
		}
	}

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
