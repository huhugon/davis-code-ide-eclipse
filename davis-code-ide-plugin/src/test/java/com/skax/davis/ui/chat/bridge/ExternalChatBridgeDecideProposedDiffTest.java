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
import com.skax.davis.ui.chat.protocol.external.DecideProposedDiffRequest;
import com.skax.davis.ui.chat.protocol.external.ExternalChatRequest;
import com.skax.davis.ui.diff.model.TurnFileChange;

/**
 * DC-813 단위 테스트 — reviewMode='external' 머지 판정 단일 입구(decideProposedDiff).
 *
 * <p>외부 view 의 apply/reject 결정이 turn/ack·turn/reject 로 라우팅되고, 결과가
 * {@value ExternalChatBridge#TOPIC_DECISION} 토픽에 발행되는 전 흐름을 검증한다.
 * 실제 WebSocket 대신 {@link RecordingRouter} 로 ack/reject 응답을 주입한다.</p>
 *
 * <p>RecordingPublisher / 헬퍼 패턴은 {@link ExternalChatBridgeDC614IntegrationTest} 와 동일.
 * 외부 requestId 는 registerRequest 가 UUID 로 발급하므로 {@link RecordingRouter#requestId}
 * 에 보관해 결정 호출에 사용한다.</p>
 */
class ExternalChatBridgeDecideProposedDiffTest {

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

	// === apply → turn/ack ===

	@Test
	@DisplayName("apply — hash 일치 시 turn/ack 로 라우팅하고 decision 토픽에 status=ok 발행")
	void apply_routesToAck_publishesOk() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-1");
		router.result = okAckResult();
		publisher.events.clear();

		bridge.decideProposedDiff(applyReq(router.requestId, DIFF_ID, AFTER_HASH));

		// router 가 apply 로 정확한 식별자와 함께 호출됨 (externalRequestId = chat envelope reqId)
		assertEquals(1, router.calls);
		assertEquals("apply", router.lastAction);
		assertEquals("internal-1", router.lastExternalRequestId);
		assertEquals(DIFF_ID, router.lastDiffId);

		Map<String, Object> decision = lastDecision();
		assertEquals(router.requestId, decision.get("requestId"));
		assertEquals(DIFF_ID, decision.get("diffId"));
		assertEquals("apply", decision.get("decision"));
		assertEquals("ok", decision.get("status"));
		assertNull(decision.get("error"));
		assertNotNull(decision.get("diff"), "ok 시 diff summary 채워짐");
	}

	@Test
	@DisplayName("apply — Runtime 이 conflict(hash_mismatch) 응답하면 그대로 매핑 (hash 검증은 Runtime 권위)")
	void apply_runtimeHashMismatch_conflict() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-2");
		Map<String, Object> conflict = new HashMap<>();
		conflict.put("status", "conflict");
		conflict.put("error", "hash_mismatch");
		router.result = conflict;
		publisher.events.clear();

		bridge.decideProposedDiff(applyReq(router.requestId, DIFF_ID, "WRONG-HASH"));

		assertEquals(1, router.calls, "hash 검증은 Runtime 권위 — RPC 전송됨");
		Map<String, Object> decision = lastDecision();
		assertEquals("conflict", decision.get("status"));
		assertEquals("hash_mismatch", decision.get("error"));
	}

	@Test
	@DisplayName("apply — Runtime conflict(file_modified_externally) 그대로 매핑")
	void apply_runtimeConflict_mapsToConflict() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-3");
		Map<String, Object> conflict = new HashMap<>();
		conflict.put("status", "conflict");
		conflict.put("error", "file_modified_externally");
		router.result = conflict;
		publisher.events.clear();

		bridge.decideProposedDiff(applyReq(router.requestId, DIFF_ID, AFTER_HASH));

		assertEquals(1, router.calls);
		Map<String, Object> decision = lastDecision();
		assertEquals("conflict", decision.get("status"));
		assertEquals("file_modified_externally", decision.get("error"));
	}

	@Test
	@DisplayName("apply — 알 수 없는 diffId 면 unknown_diff, router 미호출")
	void apply_unknownDiffId_errorRouterNotCalled() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-3b");
		publisher.events.clear();

		bridge.decideProposedDiff(applyReq(router.requestId, "no-such-diff", AFTER_HASH));

		assertEquals(0, router.calls);
		Map<String, Object> decision = lastDecision();
		assertEquals("error", decision.get("status"));
		assertEquals("unknown_diff", decision.get("error"));
	}

	// === reject → turn/reject ===

	@Test
	@DisplayName("reject — diffId 생략(turn 전체)으로 turn/reject 라우팅하고 status=ok 발행")
	void reject_bulk_routesToReject_publishesOk() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-4");
		Map<String, Object> ok = new HashMap<>();
		ok.put("status", "ok");
		ok.put("filesRestored", Arrays.asList("/ws/app.py"));
		router.result = ok;
		publisher.events.clear();

		bridge.decideProposedDiff(rejectReq(router.requestId, /*diffId*/ null, "방향이 틀림"));

		assertEquals(1, router.calls);
		assertEquals("reject", router.lastAction);
		Map<String, Object> decision = lastDecision();
		assertEquals("reject", decision.get("decision"));
		assertEquals("ok", decision.get("status"));
	}

	@Test
	@DisplayName("reject — turn/reject 가 ok=false(turn_in_progress) 면 error 매핑")
	void reject_runtimeError_mapsToError() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-5");
		Map<String, Object> err = new HashMap<>();
		err.put("status", "error");
		err.put("error", "turn_in_progress");
		router.result = err;
		publisher.events.clear();

		bridge.decideProposedDiff(rejectReq(router.requestId, DIFF_ID, null));

		Map<String, Object> decision = lastDecision();
		assertEquals("error", decision.get("status"));
		assertEquals("turn_in_progress", decision.get("error"));
	}

	// === 가드 / 라이프사이클 ===

	@Test
	@DisplayName("미등록 requestId — snapshot_unavailable 발행 (외부 view 가 stale)")
	void unknownRequest_snapshotUnavailable() throws Exception {
		bridge.decideProposedDiff(applyReq("no-such-req", DIFF_ID, AFTER_HASH));

		Map<String, Object> decision = lastDecision();
		assertEquals("error", decision.get("status"));
		assertEquals("snapshot_unavailable", decision.get("error"));
	}

	@Test
	@DisplayName("apply 성공 후 동일 requestId 재결정 — pending 소멸로 snapshot_unavailable")
	void afterSuccessfulApply_secondDecision_snapshotUnavailable() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-6");
		router.result = okAckResult();

		bridge.decideProposedDiff(applyReq(router.requestId, DIFF_ID, AFTER_HASH));
		publisher.events.clear();

		// 두 번째 결정 — 첫 결정으로 turn 확정·pending 제거됨
		bridge.decideProposedDiff(rejectReq(router.requestId, DIFF_ID, null));

		Map<String, Object> decision = lastDecision();
		assertEquals("error", decision.get("status"));
		assertEquals("snapshot_unavailable", decision.get("error"));
	}

	@Test
	@DisplayName("새 외부 turn 종료 시 직전 미결정 pending 은 묵시적 확정으로 정리")
	void newTurn_clearsStalePendingDecision() throws Exception {
		RecordingRouter stale = setupPendingDecision("internal-7");
		// 결정 없이 새 external turn 종료 → 직전 pending 묵시적 확정
		setupPendingDecision("internal-8");
		publisher.events.clear();

		bridge.decideProposedDiff(applyReq(stale.requestId, DIFF_ID, AFTER_HASH));
		assertEquals("snapshot_unavailable", lastDecision().get("error"));
	}

	@Test
	@DisplayName("이슈2 — 결정 전 일반(inline) 요청이 Runtime 에 발신되면 직전 외부 pending 정리")
	void inlineRequestDispatchedAfterExternal_clearsStalePending() throws Exception {
		RecordingRouter stale = setupPendingDecision("internal-9");
		// 결정 없이 inline(일반 모드) 요청이 실제 발신(register → bindInternalReqId)되면
		// 직전 외부 pending 은 묵시적 확정으로 정리된다.
		String inlineId = bridge.registerRequest(
				new ExternalChatRequest("p", null, null, null, null, null, /*reviewMode*/ null, "caller"),
				"tab");
		bridge.bindInternalReqId(inlineId, "internal-9b");
		publisher.events.clear();

		bridge.decideProposedDiff(applyReq(stale.requestId, DIFF_ID, AFTER_HASH));
		assertEquals("snapshot_unavailable", lastDecision().get("error"),
				"발신된 일반 모드 요청도 직전 외부 pending 을 정리해야 함");
	}

	@Test
	@DisplayName("이슈2 — abort 된 요청(Runtime 미발신)은 직전 외부 pending 을 지우지 않음")
	void abortedRequest_keepsPendingDecision() throws Exception {
		RecordingRouter live = setupPendingDecision("internal-9c");
		live.result = okAckResult();
		// 새 요청을 등록만 하고 bindInternalReqId 미호출(= prompt_required 등으로 abort).
		bridge.registerRequest(
				new ExternalChatRequest(null, null, null, null, null, null, "external", "caller"),
				"tab");
		publisher.events.clear();

		// 직전 pending 은 여전히 유효 — 결정 가능.
		bridge.decideProposedDiff(applyReq(live.requestId, DIFF_ID, AFTER_HASH));
		assertEquals("ok", lastDecision().get("status"),
				"abort 된 요청은 직전 pending 을 무효화하면 안 됨");
	}

	@Test
	@DisplayName("이슈1 — reject 에 turn 에 없는 diffId 면 unknown_diff, router 미호출")
	void reject_unknownDiffId_error_routerNotCalled() throws Exception {
		RecordingRouter router = setupPendingDecision("internal-10");
		publisher.events.clear();

		bridge.decideProposedDiff(rejectReq(router.requestId, "no-such-diff", null));

		assertEquals(0, router.calls, "없는 diffId 면 turn 전체를 거절하지 않음");
		Map<String, Object> decision = lastDecision();
		assertEquals("error", decision.get("status"));
		assertEquals("unknown_diff", decision.get("error"));
	}

	// === Helpers ===

	/**
	 * external 요청을 등록 → bind → turn 파일/식별자 캐시 → stream end 까지 진행하여
	 * pendingDecisions 에 보존 상태를 만든다. 반환한 router 의 {@link RecordingRouter#requestId}
	 * 가 발급된 외부 requestId 이며, router 로 ack/reject 응답을 주입한다.
	 */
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

	private DecideProposedDiffRequest applyReq(String requestId, String diffId, String expectedAfterHash) {
		DecideProposedDiffRequest r = new DecideProposedDiffRequest();
		r.setRequestId(requestId);
		r.setDiffId(diffId);
		r.setDecision(DecideProposedDiffRequest.DECISION_APPLY);
		r.setExpectedAfterHash(expectedAfterHash);
		return r;
	}

	private DecideProposedDiffRequest rejectReq(String requestId, String diffId, String reason) {
		DecideProposedDiffRequest r = new DecideProposedDiffRequest();
		r.setRequestId(requestId);
		r.setDiffId(diffId);
		r.setDecision(DecideProposedDiffRequest.DECISION_REJECT);
		r.setReason(reason);
		return r;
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

	/** DC-810: Runtime DC-809 응답형태({status:'ok'})로 통일 (구 turn_ack {ok,status:ACCEPTED} 대체). */
	private static Map<String, Object> okAckResult() {
		Map<String, Object> m = new HashMap<>();
		m.put("status", "ok");
		return m;
	}

	/** 마지막으로 decision 토픽에 발행된 result JSON 을 파싱한다. */
	private Map<String, Object> lastDecision() throws Exception {
		RecordedEvent last = null;
		for (RecordedEvent e : publisher.events) {
			if (ExternalChatBridge.TOPIC_DECISION.equals(e.topic)) {
				last = e;
			}
		}
		assertNotNull(last, "decision 토픽 이벤트가 발행돼야 함");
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
		volatile String requestId;
		volatile String lastAction;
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
