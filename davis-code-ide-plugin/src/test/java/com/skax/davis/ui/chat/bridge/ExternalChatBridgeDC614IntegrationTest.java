package com.skax.davis.ui.chat.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.protocol.external.ExternalChatRequest;
import com.skax.davis.ui.diff.model.TurnFileChange;

/**
 * DC-614 통합 흐름 단위 테스트. ExternalChatBridge 의 신규 cache/notify 흐름이
 * autoApplyCodeDiff=true → appliedDiffs, reviewMode='external' → proposedDiffs,
 * inline (default) → 모든 diff 필드 null 분기를 정확히 처리하는지 검증.
 *
 * <p>RecordingPublisher 패턴은 ExternalChatBridgeTest 와 동일. ExternalChatBridge 는
 * singleton 이므로 setUp 에서 resetForTest() 호출로 격리한다.</p>
 */
class ExternalChatBridgeDC614IntegrationTest {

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

	// === inline 모드 (default) — DC-614 변경 후에도 spec §5.1 그대로 ===

	@Test
	@DisplayName("inline (default) — cacheTurnFiles 호출되어도 appliedDiffs/proposedDiffs 모두 null (spec §5.1)")
	void inline_cacheTurnFilesIgnored() throws Exception {
		ExternalChatRequest req = newRequest(/*autoApply*/ null, /*reviewMode*/ null);
		String requestId = bridge.registerRequest(req, "tab-inline");
		bridge.bindInternalReqId(requestId, "internal-inline");

		// DC-614.b/c: DiffController 가 turn_changes 시점에 호출하는 경로 시뮬레이션
		bridge.cacheTurnFiles("internal-inline", Arrays.asList(makeModifyChange()));
		publisher.events.clear();

		bridge.notifyStreamEnd("internal-inline", "LLM 응답");

		Map<String, Object> result = parseResult(asProps(publisher.events.get(1).data));
		assertEquals("ok", result.get("status"));
		assertEquals("LLM 응답", result.get("content"));
		// spec §5.1 — inline 모드는 모든 diff 필드 미사용
		assertNull(result.get("appliedDiffs"));
		assertNull(result.get("proposedDiffs"));
		assertNull(result.get("failedDiffs"));
		assertNull(result.get("partial"));
	}

	// === autoApplyCodeDiff=true 모드 — appliedDiffs 채움 ===

	@Test
	@DisplayName("autoApplyCodeDiff=true + cacheTurnFiles — appliedDiffs (DiffSummary[]) 채움")
	void autoApply_fillsAppliedDiffs() throws Exception {
		ExternalChatRequest req = newRequest(/*autoApply*/ true, /*reviewMode*/ null);
		String requestId = bridge.registerRequest(req, "tab-auto");
		bridge.bindInternalReqId(requestId, "internal-auto");

		bridge.cacheTurnFiles("internal-auto", Arrays.asList(makeModifyChange(), makeCreateChange()));
		publisher.events.clear();

		bridge.notifyStreamEnd("internal-auto", "auto-applied");

		Map<String, Object> result = parseResult(asProps(publisher.events.get(1).data));
		Object appliedRaw = result.get("appliedDiffs");
		assertNotNull(appliedRaw, "autoApply 모드 — appliedDiffs 채워져야 함");
		List<Map<String, Object>> applied = asMapList(appliedRaw);
		assertEquals(2, applied.size());
		assertEquals("/ws/app.py", applied.get(0).get("path"));
		assertEquals("modify", applied.get(0).get("changeKind"));
		assertEquals("/ws/new.py", applied.get(1).get("path"));
		assertEquals("create", applied.get(1).get("changeKind"));
		// proposedDiffs / failedDiffs / partial 은 여전히 null (이 조합에서 미사용)
		assertNull(result.get("proposedDiffs"));
		assertNull(result.get("failedDiffs"));
	}

	// === reviewMode='external' 모드 — proposedDiffs 채움 (afterContent 포함) ===

	@Test
	@DisplayName("reviewMode='external' + cacheTurnFiles — proposedDiffs (ProposedDiff[]) 채움")
	void external_fillsProposedDiffs() throws Exception {
		ExternalChatRequest req = newRequest(/*autoApply*/ null, /*reviewMode*/ "external");
		String requestId = bridge.registerRequest(req, "tab-ext");
		bridge.bindInternalReqId(requestId, "internal-ext");

		bridge.cacheTurnFiles("internal-ext", Arrays.asList(makeModifyChangeWithAfterContent()));
		publisher.events.clear();

		bridge.notifyStreamEnd("internal-ext", "외부 IDE 가 검토할 변경");

		Map<String, Object> result = parseResult(asProps(publisher.events.get(1).data));
		Object proposedRaw = result.get("proposedDiffs");
		assertNotNull(proposedRaw, "external 모드 — proposedDiffs 채워져야 함");
		List<Map<String, Object>> proposed = asMapList(proposedRaw);
		assertEquals(1, proposed.size());
		Map<String, Object> p = proposed.get(0);
		assertEquals("/ws/app.py", p.get("path"));
		assertEquals("modify", p.get("changeKind"));
		assertEquals("a = 1\n", p.get("beforeContent"));
		assertEquals("a = 2\n", p.get("afterContent"));
		assertEquals("hash-abc123", p.get("afterHash"));
		assertEquals("diff-id-1", p.get("diffId"));
		// appliedDiffs 는 외부 IDE 가 결정 후 별도 흐름에서 채움 — 현 단계 null
		assertNull(result.get("appliedDiffs"));
	}

	// === isExternalBound / isReviewModeExternal helper ===

	@Test
	@DisplayName("isExternalBound — bindInternalReqId 후 true, completeRequest 후 false")
	void isExternalBound_lifecycle() {
		ExternalChatRequest req = newRequest(/*autoApply*/ null, /*reviewMode*/ null);
		String requestId = bridge.registerRequest(req, null);
		// 매핑 전 — false
		assertFalse(bridge.isExternalBound("internal-A"));
		bridge.bindInternalReqId(requestId, "internal-A");
		// 매핑 후 — true
		assertTrue(bridge.isExternalBound("internal-A"));
		// stream end (= completeRequest) 후 — false
		bridge.notifyStreamEnd("internal-A", "done");
		assertFalse(bridge.isExternalBound("internal-A"));
	}

	@Test
	@DisplayName("isReviewModeExternal — reviewMode='external' 등록일 때만 true")
	void isReviewModeExternal_onlyForExternalRequests() {
		ExternalChatRequest extReq = newRequest(/*autoApply*/ null, /*reviewMode*/ "external");
		String extId = bridge.registerRequest(extReq, null);
		bridge.bindInternalReqId(extId, "internal-ext");
		assertTrue(bridge.isReviewModeExternal("internal-ext"));

		ExternalChatRequest inlineReq = newRequest(/*autoApply*/ null, /*reviewMode*/ null);
		String inlineId = bridge.registerRequest(inlineReq, null);
		bridge.bindInternalReqId(inlineId, "internal-inline");
		assertFalse(bridge.isReviewModeExternal("internal-inline"));
	}

	@Test
	@DisplayName("cacheTurnFiles — 매핑 없는 internalReqId 는 silent ignore (no crash)")
	void cacheTurnFiles_unknownInternalReqId_silent() {
		// 매핑이 없는 internalReqId — 외부 IDE bound 가 아닌 일반 chat 경로
		// no-op (no exception). 이후 notifyStreamEnd 도 silent skip.
		bridge.cacheTurnFiles("internal-none", Arrays.asList(makeModifyChange()));
		bridge.notifyStreamEnd("internal-none", "x");
		assertTrue(publisher.events.isEmpty());
	}

	// === Helpers ===

	private ExternalChatRequest newRequest(Boolean autoApplyCodeDiff, String reviewMode) {
		return new ExternalChatRequest(
				"p",
				/*resourcePaths*/ null,
				/*selection*/ null,
				/*autoSubmit*/ null,
				/*targetTab*/ null,
				autoApplyCodeDiff,
				reviewMode,
				"test-caller");
	}

	private TurnFileChange makeModifyChange() {
		TurnFileChange f = new TurnFileChange();
		f.setPath("/ws/app.py");
		f.setOperation("modify");
		f.setAdditions(1);
		f.setDeletions(1);
		f.setDiffText("@@ -1 +1 @@\n-a = 1\n+a = 2\n");
		return f;
	}

	private TurnFileChange makeCreateChange() {
		TurnFileChange f = new TurnFileChange();
		f.setPath("/ws/new.py");
		f.setOperation("create");
		f.setAdditions(3);
		f.setDeletions(0);
		f.setDiffText("@@ -0,0 +1,3 @@\n+a\n+b\n+c\n");
		return f;
	}

	private TurnFileChange makeModifyChangeWithAfterContent() {
		TurnFileChange f = makeModifyChange();
		f.setOriginalContent("a = 1\n");
		f.setAfterContent("a = 2\n");
		f.setAfterHash("hash-abc123");
		f.setDiffId("diff-id-1");
		return f;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asProps(Object data) {
		assertTrue(data instanceof Map);
		return (Map<String, Object>) data;
	}

	private static Map<String, Object> parseResult(Map<String, Object> respProps) throws Exception {
		Object raw = respProps.get(ExternalChatBridge.PROPERTY_RESULT);
		assertInstanceOf(String.class, raw);
		return MAPPER.readValue((String) raw, new TypeReference<Map<String, Object>>() {});
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> asMapList(Object raw) {
		assertTrue(raw instanceof List);
		return (List<Map<String, Object>>) raw;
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
