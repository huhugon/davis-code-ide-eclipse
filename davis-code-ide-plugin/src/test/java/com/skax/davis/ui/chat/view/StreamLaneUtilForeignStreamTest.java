package com.skax.davis.ui.chat.view;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 인터리브 스트림(외부 lane) 판별 테스트 (ADR-039 세션 루프).
 *
 * <p>재현 시나리오(히스토리 실측): 사용자 턴의 마지막 세그먼트(stream-9172f9)가 열려
 * 있는 동안 루프 반복 1 턴(loop-...-it1, stream-5f4920)의 stream_start 가 먼저 도착한다.
 * current 로 받으면 사용자 턴 텍스트가 루프 버블로 새고, 사용자 턴의 stream_end 가
 * 루프 턴을 조기 finalize 해 이후 렌더(확정 커서)가 역전된다.</p>
 */
@DisplayName("StreamLaneUtil — 인터리브 스트림(외부 lane)")
class StreamLaneUtilForeignStreamTest {

	private static final String USER_REQ = "req-user-0001";
	private static final String USER_SID = "stream-user-9172f9";
	private static final String LOOP_REQ = "loop-x-it1";
	private static final String LOOP_SID = "stream-loop-5f4920";

	// ── stream_start ──

	@Test
	@DisplayName("current 활성 중 다른 reqId 스트림 시작 → 외부 lane (재현 케이스)")
	void interleavedStartIsForeign() {
		assertTrue(StreamLaneUtil.isForeignStreamStart(LOOP_REQ, LOOP_SID, USER_SID, true, USER_REQ));
	}

	@Test
	@DisplayName("current 없음/종료됨 → 일반 시작 (외부 lane 아님)")
	void startWithoutActiveCurrentIsNormal() {
		assertFalse(StreamLaneUtil.isForeignStreamStart(LOOP_REQ, LOOP_SID, null, false, null));
		assertFalse(StreamLaneUtil.isForeignStreamStart(LOOP_REQ, LOOP_SID, USER_SID, false, USER_REQ));
	}

	@Test
	@DisplayName("같은 reqId 재개(HIL resume) → 일반 시작 (기존 재개 경로 유지)")
	void sameReqResumeIsNormal() {
		assertFalse(StreamLaneUtil.isForeignStreamStart(USER_REQ, "stream-user-resume", USER_SID, true, USER_REQ));
	}

	// ── chunk ──

	@Test
	@DisplayName("replyTo ≠ current reqId 청크 → 외부 lane 버퍼로 (current 버퍼 오염 차단)")
	void mismatchedChunkIsForeign() {
		assertTrue(StreamLaneUtil.isForeignChunk(USER_REQ, LOOP_REQ));
		assertFalse(StreamLaneUtil.isForeignChunk(USER_REQ, USER_REQ));
		assertFalse(StreamLaneUtil.isForeignChunk(null, USER_REQ));
	}

	// ── stream_end ──

	@Test
	@DisplayName("외부 lane 으로 등록된 스트림의 종료 → 외부 lane 마감")
	void knownForeignEnd() {
		assertTrue(StreamLaneUtil.isForeignStreamEnd(true, LOOP_REQ, LOOP_SID, USER_SID, USER_REQ));
	}

	@Test
	@DisplayName("사용자 전송으로 current 전환 후 남은 이전 스트림 종료 → 외부 lane (lazy)")
	void lazyForeignEndAfterCurrentSwitch() {
		// current 가 사용자 턴으로 바뀐 뒤(currentStreamId 미설정/다른 id) 이전 루프 스트림의 종료
		assertTrue(StreamLaneUtil.isForeignStreamEnd(false, LOOP_REQ, LOOP_SID, null, USER_REQ));
		assertTrue(StreamLaneUtil.isForeignStreamEnd(false, LOOP_REQ, LOOP_SID, USER_SID, USER_REQ));
	}

	@Test
	@DisplayName("current 자신의 종료 → 일반 종료 (턴 정리 경로 유지)")
	void currentEndIsNormal() {
		assertFalse(StreamLaneUtil.isForeignStreamEnd(false, USER_REQ, USER_SID, USER_SID, USER_REQ));
	}

	// ── isMeta chat_request (합성 턴 경계) ──

	@Test
	@DisplayName("isMeta/is_meta chat_request 판정 — 구조화 필드만, 오탐 없음")
	void isMetaChatRequest() {
		Map<String, Object> camel = new HashMap<>();
		camel.put("isMeta", Boolean.TRUE);
		assertTrue(StreamLaneUtil.isMetaChatRequest(camel));

		Map<String, Object> snake = new HashMap<>();
		snake.put("is_meta", Boolean.TRUE);
		assertTrue(StreamLaneUtil.isMetaChatRequest(snake));

		Map<String, Object> falseFlag = new HashMap<>();
		falseFlag.put("isMeta", Boolean.FALSE);
		assertFalse(StreamLaneUtil.isMetaChatRequest(falseFlag));
		assertFalse(StreamLaneUtil.isMetaChatRequest(new HashMap<>()));
		assertFalse(StreamLaneUtil.isMetaChatRequest(null));
	}
}
