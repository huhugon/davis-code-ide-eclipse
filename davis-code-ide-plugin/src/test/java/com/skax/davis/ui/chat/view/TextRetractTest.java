package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.protocol.ChatAction;
import com.skax.davis.ui.chat.protocol.ChatResponse;
import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.protocol.MessageKind;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;

/**
 * DC-3038: 런타임이 같은 턴 안에서 모델을 다시 불러 앞 segment 를 대체하면 text_retract 로 철회한다.
 *
 * <p>철회된 segment 의 텍스트는 화면(말풍선)뿐 아니라 누적 버퍼(외부 플러그인 결과·확정 커서 계산)에서도
 * 빠져야 한다. 버퍼 쪽은 {@link SegmentTextSpans} 로 직접 확인하고, ChatContentView 는 UI·OSGi 의존이라
 * 단위 테스트로 실행할 수 없어 분기 순서는 소스로 확인한다 (SubLaneTypeRevisionTest 와 같은 방식).</p>
 */
class TextRetractTest {

	/**
	 * 런타임 정본 픽스처 {@code tests/protocol_fixtures/fixtures/chat.text_retract.s2c.json} 과 같은 내용.
	 * 픽스처 사본(src/test/resources/protocol_fixtures)은 손으로 고치지 않고 런타임 동기화 PR 로 들어오므로,
	 * 그 전까지는 정본 내용을 여기 그대로 두고 파싱을 확인한다.
	 */
	private static final String TEXT_RETRACT_FIXTURE = "{\n"
		+ "  \"action\": \"stream_chunk\",\n"
		+ "  \"chatId\": \"chat-fixture-0001\",\n"
		+ "  \"data\": {\n"
		+ "    \"message\": \"\",\n"
		+ "    \"messageType\": \"text_retract\",\n"
		+ "    \"segmentId\": 1,\n"
		+ "    \"streamRole\": null,\n"
		+ "    \"taskId\": null\n"
		+ "  },\n"
		+ "  \"kind\": \"chat\",\n"
		+ "  \"replyTo\": \"req-fixture-0001\",\n"
		+ "  \"streamId\": \"stream-fixture-0001\",\n"
		+ "  \"timestamp\": \"2026-01-01T00:00:00Z\"\n"
		+ "}";

	private static ChatResponse parseWire(String json) throws IOException {
		WebSocketMessage message = new ObjectMapper().readValue(json, WebSocketMessage.class);
		assertNotNull(message);
		return MessageFactory.toLegacyChatResponse(null, message);
	}

	private static ChatResponse retract(int segmentId, String taskId, String streamRole) {
		Map<String, Object> data = new HashMap<>();
		data.put("messageType", "text_retract");
		data.put("message", "");
		data.put("segmentId", segmentId);
		if (taskId != null) {
			data.put("taskId", taskId);
		}
		if (streamRole != null) {
			data.put("streamRole", streamRole);
		}
		WebSocketMessage message = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.STREAM_CHUNK)
			.data(data)
			.build();
		return MessageFactory.toLegacyChatResponse(null, message);
	}

	/** 버퍼 끝에 segment 텍스트를 붙이고 구간을 기록한다 — ChatContentView 의 CHAT_MESSAGE 경로와 같은 순서. */
	private static void append(StringBuilder buffer, SegmentTextSpans spans, Integer segmentId, String text) {
		int start = buffer.length();
		buffer.append(text);
		spans.recordAppend(buffer, segmentId, start, buffer.length());
	}

	private static String viewSource() throws IOException {
		return new String(Files.readAllBytes(Paths.get(
			"src/main/java/com/skax/davis/ui/chat/view/ChatContentView.java")), StandardCharsets.UTF_8)
			.replace("\r\n", "\n");
	}

	// ── 프로토콜 ──────────────────────────────────────────────

	@Test
	@DisplayName("text_retract 정본 픽스처는 TEXT_RETRACT 로 파싱되고 segmentId 를 싣는다")
	void fixtureParsesToTextRetract() throws IOException {
		ChatResponse response = parseWire(TEXT_RETRACT_FIXTURE);

		assertEquals(ChatResponse.Type.TEXT_RETRACT, response.getType());
		assertEquals(Integer.valueOf(1), response.getSegmentId());
		assertEquals("", response.getMessage());
		assertEquals("req-fixture-0001", response.getReplyTo());
		assertEquals("stream-fixture-0001", response.getStreamId());
		assertFalse(StreamLaneUtil.isSubStreamLane(response), "메인 lane 철회");
	}

	@Test
	@DisplayName("서브 lane text_retract(taskId·streamRole=sub)는 서브 lane 으로 판별된다")
	void subLaneRetract_isSubLane() {
		ChatResponse byTask = retract(1, "call-1", "sub");
		assertEquals(ChatResponse.Type.TEXT_RETRACT, byTask.getType());
		assertTrue(StreamLaneUtil.isSubStreamLane(byTask));

		ChatResponse byRole = retract(1, null, "sub");
		assertTrue(StreamLaneUtil.isSubStreamLane(byRole));
	}

	// ── 버퍼 구간 ─────────────────────────────────────────────

	@Test
	@DisplayName("철회는 같은 segmentId 구간만 버퍼에서 잘라내고 다른 segment 는 남긴다")
	void retractRemovesMatchingSegmentOnly() {
		StringBuilder buffer = new StringBuilder();
		SegmentTextSpans spans = new SegmentTextSpans();
		append(buffer, spans, 1, "도구 앞 설명");
		append(buffer, spans, 2, "첫 답");
		append(buffer, spans, 2, "의 뒷부분");

		int[] removed = spans.retract(buffer, 2);

		assertArrayEquals(new int[] { 7, 15 }, removed);
		assertEquals("도구 앞 설명", buffer.toString());
	}

	@Test
	@DisplayName("맞는 segment 가 없으면 no-op")
	void unknownSegmentIsNoOp() {
		StringBuilder buffer = new StringBuilder();
		SegmentTextSpans spans = new SegmentTextSpans();
		append(buffer, spans, 1, "답변");

		assertNull(spans.retract(buffer, 7));
		assertEquals("답변", buffer.toString());
	}

	@Test
	@DisplayName("text(seg1) → retract(1) → text(seg2) 뒤 버퍼에는 seg2 텍스트만 남는다")
	void retractThenReplacementLeavesOnlyReplacement() {
		StringBuilder buffer = new StringBuilder();
		SegmentTextSpans spans = new SegmentTextSpans();
		append(buffer, spans, 1, "파일 내용은 다음과 같습니다 ...");
		int confirmed = buffer.length(); // 철회 전 미확정 꼬리 확정(confirmPendingAiText)으로 커서는 버퍼 끝

		int[] removed = spans.retract(buffer, 1);
		confirmed = SegmentTextSpans.shiftPosition(confirmed, removed);
		append(buffer, spans, 2, "해당 파일이 존재하지 않습니다.");

		assertEquals("해당 파일이 존재하지 않습니다.", buffer.toString());
		assertEquals(0, confirmed, "확정 커서가 대체 텍스트 시작에 있어야 새 말풍선에 대체 텍스트만 렌더된다");
		// 대체 segment 도 이후 철회 대상이 될 수 있다
		assertArrayEquals(new int[] { 0, buffer.length() }, spans.retract(buffer, 2));
	}

	@Test
	@DisplayName("같은 번호가 도구를 사이에 두고 두 번 오면 가장 최근 구간만 철회한다 (화면 래퍼 규칙과 동일)")
	void sameIdAcrossGapRetractsMostRecent() {
		StringBuilder buffer = new StringBuilder();
		SegmentTextSpans spans = new SegmentTextSpans();
		append(buffer, spans, 1, "AAA");
		buffer.append("|"); // 기록하지 않은 덧붙임(구간이 끊김)
		append(buffer, spans, 1, "BBB");
		append(buffer, spans, 3, "CCC");

		int[] removed = spans.retract(buffer, 1);

		assertArrayEquals(new int[] { 4, 7 }, removed);
		assertEquals("AAA|CCC", buffer.toString());
		// 뒤 구간은 당겨져서 이후 철회도 정확하다
		spans.retract(buffer, 3);
		assertEquals("AAA|", buffer.toString());
	}

	@Test
	@DisplayName("segmentId 없는 청크(구버전 런타임)는 기록하지 않고, 새 버퍼에서는 이전 구간을 버린다")
	void legacyAndBufferReset() {
		StringBuilder buffer = new StringBuilder();
		SegmentTextSpans spans = new SegmentTextSpans();
		append(buffer, spans, null, "구버전 답");
		assertNull(spans.retract(buffer, 1));

		append(buffer, spans, 1, "이전 턴");
		StringBuilder next = new StringBuilder(); // 스트림 시작의 clearCurrentAiMessage 는 버퍼를 새 객체로 바꾼다
		assertNull(spans.retract(next, 1), "다른 버퍼로는 철회하지 않는다");
		append(next, spans, 2, "새 턴");
		assertNull(spans.retract(next, 1), "새 버퍼에 기록하면 이전 버퍼 구간은 버린다");
		assertEquals("새 턴", next.toString());
	}

	@Test
	@DisplayName("확정 커서는 잘라낸 구간만큼 당겨지고, 구간 안이면 구간 시작으로 간다")
	void shiftPosition() {
		int[] removed = { 5, 10 };
		assertEquals(3, SegmentTextSpans.shiftPosition(3, removed));
		assertEquals(5, SegmentTextSpans.shiftPosition(5, removed));
		assertEquals(5, SegmentTextSpans.shiftPosition(8, removed));
		assertEquals(7, SegmentTextSpans.shiftPosition(12, removed));
		assertEquals(12, SegmentTextSpans.shiftPosition(12, null));
	}

	@Test
	@DisplayName("HIL 재개 스트림의 같은 번호 철회는 재개 전 텍스트를 지우지 않는다 (구간이 버퍼에서 이어져도)")
	void resumedStreamRetractKeepsPreResumeText() {
		StringBuilder buffer = new StringBuilder();
		SegmentTextSpans spans = new SegmentTextSpans();
		spans.beginStream();
		append(buffer, spans, 1, "빌드 돌려볼게요");
		// 도구 실행·승인 대기 — 증분 렌더 모드의 도구 경계는 버퍼에 아무것도 붙이지 않는다.
		spans.beginStream(); // 재개 스트림: segmentId 가 1부터 다시
		append(buffer, spans, 1, "부분");

		int[] removed = spans.retract(buffer, 1);

		assertArrayEquals(new int[] { 8, 10 }, removed);
		assertEquals("빌드 돌려볼게요", buffer.toString());
	}

	@Test
	@DisplayName("현재 스트림이 그 번호로 보낸 텍스트가 없으면 재개 전 구간도 건드리지 않는다")
	void retractIgnoresPreviousStreamSpans() {
		StringBuilder buffer = new StringBuilder();
		SegmentTextSpans spans = new SegmentTextSpans();
		spans.beginStream();
		append(buffer, spans, 1, "재개 전 답");
		spans.beginStream();

		assertNull(spans.retract(buffer, 1));
		assertEquals("재개 전 답", buffer.toString());
	}

	// ── ChatContentView 분기 순서 (소스 확인) ───────────────────

	@Test
	@DisplayName("스트림 시작(재개 포함)마다 구간 세대를 나누고, 이 스트림 구간이 없으면 화면 래퍼를 지우지 않는다")
	void viewSeparatesStreamsAndSkipsDomWithoutSpan() throws IOException {
		String source = viewSource();
		int start = source.indexOf("this.currentSegmentSpans.beginStream();");
		int append = source.indexOf("appendAiMessage(aiMessageId, \"\", chatResponse.getStreamId());");
		assertTrue(start >= 0 && start < append, "스트림 시작 시 새 세대를 열어야 한다");

		int method = source.indexOf("private void retractCurrentSegment(int segmentId) {");
		int guard = source.indexOf("if (removed == null) {", method);
		int dom = source.indexOf("retractSegment('", method);
		assertTrue(guard > method && guard < dom, "이 스트림 구간이 없으면 DOM 철회 전에 빠져야 한다");
	}

	@Test
	@DisplayName("ChatContentView 의 text_retract 처리는 서브 lane 을 먼저 거르고, 외부 lane 은 lane 버퍼에서만 걷어낸다")
	void viewFiltersSubLaneBeforeApplying() throws IOException {
		String source = viewSource();
		int branch = source.indexOf("case ChatResponse.Type.TEXT_RETRACT: {");
		assertTrue(branch >= 0, "text_retract 분기가 있어야 한다");
		int subGuard = source.indexOf("if (StreamLaneUtil.isSubStreamLane(chatResponse)) {", branch);
		int foreignGuard = source.indexOf("StreamLaneUtil.isForeignChunk(", branch);
		int apply = source.indexOf("retractCurrentSegment(", branch);
		assertTrue(subGuard > branch && subGuard < foreignGuard && foreignGuard < apply,
			"서브 lane → 외부 lane → current 순으로 걸러야 한다");
	}

	@Test
	@DisplayName("current 철회는 미확정 꼬리 확정 → 버퍼 구간 제거 → DOM 래퍼 제거 순서")
	void viewFlushesBeforeRemoving() throws IOException {
		String source = viewSource();
		int method = source.indexOf("private void retractCurrentSegment(int segmentId) {");
		assertTrue(method >= 0, "retractCurrentSegment 가 있어야 한다");
		int flush = source.indexOf("confirmVisiblePendingAiText();", method);
		int buffer = source.indexOf("currentSegmentSpans.retract(", method);
		int dom = source.indexOf("retractSegment('", method);
		assertTrue(flush > method && flush < buffer && buffer < dom, "꼬리 확정 → 버퍼 → DOM 순서여야 한다");
	}

	@Test
	@DisplayName("텍스트 청크는 segment 구간을 기록하고, 도구 없이 segment 가 바뀌면 앞 꼬리를 먼저 확정한다")
	void viewRecordsSpansAndConfirmsOnSegmentSwitch() throws IOException {
		String source = viewSource();
		int branch = source.indexOf("case ChatResponse.Type.CHAT_MESSAGE:");
		assertTrue(branch >= 0);
		int switchConfirm = source.indexOf("confirmVisiblePendingAiText();", branch);
		int segAssign = source.indexOf("this.currentSegmentId = chatResponse.getSegmentId();", branch);
		int record = source.indexOf("this.currentSegmentSpans.recordAppend(", branch);
		assertTrue(switchConfirm > branch && switchConfirm < segAssign, "segment 교체 전에 앞 꼬리를 확정해야 한다");
		assertTrue(record > segAssign, "버퍼에 붙인 청크는 segment 구간으로 기록해야 한다");
	}
}
