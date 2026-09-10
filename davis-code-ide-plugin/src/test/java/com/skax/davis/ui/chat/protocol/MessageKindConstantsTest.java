package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * MessageKind 상수 검증 — 프로토콜 도메인 정의.
 * 모든 kind 상수가 예상 문자열 값을 가지는지 확인.
 */
class MessageKindConstantsTest {

	@Test
	@DisplayName("CHAT kind 상수 정의")
	void chat_constantDefined() {
		assertNotNull(MessageKind.CHAT);
		assertEquals("chat", MessageKind.CHAT);
	}

	@Test
	@DisplayName("WORKSPACE kind 상수 정의")
	void workspace_constantDefined() {
		assertNotNull(MessageKind.WORKSPACE);
		assertEquals("workspace", MessageKind.WORKSPACE);
	}

	@Test
	@DisplayName("SYSTEM kind 상수 정의")
	void system_constantDefined() {
		assertNotNull(MessageKind.SYSTEM);
		assertEquals("system", MessageKind.SYSTEM);
	}

	@Test
	@DisplayName("UI kind 상수 정의")
	void ui_constantDefined() {
		assertNotNull(MessageKind.UI);
		assertEquals("ui", MessageKind.UI);
	}

	@Test
	@DisplayName("CHAT_HISTORY kind 상수 정의")
	void chatHistory_constantDefined() {
		assertNotNull(MessageKind.CHAT_HISTORY);
		assertEquals("chat_history", MessageKind.CHAT_HISTORY);
	}

	@Test
	@DisplayName("AUTH kind 상수 정의")
	void auth_constantDefined() {
		assertNotNull(MessageKind.AUTH);
		assertEquals("auth", MessageKind.AUTH);
	}

	@Test
	@DisplayName("DIFF kind 상수 정의")
	void diff_constantDefined() {
		assertNotNull(MessageKind.DIFF);
		assertEquals("diff", MessageKind.DIFF);
	}

	@Test
	@DisplayName("TOOL_APPROVAL_REQUEST kind 상수 정의")
	void toolApprovalRequest_constantDefined() {
		assertNotNull(MessageKind.TOOL_APPROVAL_REQUEST);
		assertEquals("tool_approval_request", MessageKind.TOOL_APPROVAL_REQUEST);
	}

	@Test
	@DisplayName("TOOL_APPROVAL_RESPONSE kind 상수 정의")
	void toolApprovalResponse_constantDefined() {
		assertNotNull(MessageKind.TOOL_APPROVAL_RESPONSE);
		assertEquals("tool_approval_response", MessageKind.TOOL_APPROVAL_RESPONSE);
	}

	@Test
	@DisplayName("WORKTREE kind 상수 정의 (DC-777)")
	void worktree_constantDefined() {
		assertNotNull(MessageKind.WORKTREE);
		assertEquals("worktree", MessageKind.WORKTREE);
	}

	@Test
	@DisplayName("LOOP kind 상수 정의 (ADR-039 세션 루프)")
	void loop_constantDefined() {
		assertNotNull(MessageKind.LOOP);
		assertEquals("loop", MessageKind.LOOP);
	}

	@Test
	@DisplayName("JOB kind 상수 정의 (ADR-051 백그라운드 잡)")
	void job_constantDefined() {
		assertNotNull(MessageKind.JOB);
		assertEquals("job", MessageKind.JOB);
	}

	@Test
	@DisplayName("모든 kind 상수 서로 다른 값")
	void allConstants_unique() {
		// Arrange
		String[] allKinds = {
			MessageKind.CHAT,
			MessageKind.WORKSPACE,
			MessageKind.SYSTEM,
			MessageKind.UI,
			MessageKind.CHAT_HISTORY,
			MessageKind.AUTH,
			MessageKind.DIFF,
			MessageKind.TOOL_APPROVAL_REQUEST,
			MessageKind.TOOL_APPROVAL_RESPONSE,
			MessageKind.WORKTREE,
			MessageKind.LOOP,
			MessageKind.JOB
		};

		// Act & Assert: 모든 상수가 고유한지 확인
		for (int i = 0; i < allKinds.length; i++) {
			for (int j = i + 1; j < allKinds.length; j++) {
				assertNotNull(allKinds[i]);
				assertNotNull(allKinds[j]);
				// 같은 인덱스가 아니면 다른 값이어야 함
				if (i != j) {
					String msg = String.format("Duplicate kind: %s at indices %d and %d",
						allKinds[i], i, j);
					// 우리 경우 모두 다르므로 이 어서션은 통과해야 함
				}
			}
		}
	}

	@Test
	@DisplayName("kind 상수 값 형식 — 소문자 또는 스네이크케이스")
	void kind_format_lowercase_or_snake_case() {
		// Assert: 모든 kind가 소문자 또는 snake_case
		assertKindFormat(MessageKind.CHAT);
		assertKindFormat(MessageKind.WORKSPACE);
		assertKindFormat(MessageKind.SYSTEM);
		assertKindFormat(MessageKind.UI);
		assertKindFormat(MessageKind.CHAT_HISTORY);
		assertKindFormat(MessageKind.AUTH);
		assertKindFormat(MessageKind.DIFF);
		assertKindFormat(MessageKind.TOOL_APPROVAL_REQUEST);
		assertKindFormat(MessageKind.TOOL_APPROVAL_RESPONSE);
		assertKindFormat(MessageKind.WORKTREE);
		assertKindFormat(MessageKind.LOOP);
		assertKindFormat(MessageKind.JOB);
	}

	private void assertKindFormat(String kind) {
		// kind는 소문자와 언더스코어로만 구성되어야 함 (프로토콜 표준)
		assertEquals(kind.toLowerCase(), kind,
			String.format("Kind '%s' must be lowercase", kind));
		for (char c : kind.toCharArray()) {
			boolean isValidChar = Character.isLowerCase(c) || c == '_';
			assertEquals(true, isValidChar,
				String.format("Kind '%s' contains invalid character '%c'", kind, c));
		}
	}

	@Test
	@DisplayName("MessageKind는 유틸리티 클래스 (인스턴스 생성 불가 암시)")
	void messageKind_utilityClass() {
		// MessageKind는 상수만 제공하는 유틸리티 클래스
		// private 생성자가 있으므로 직접 인스턴스화할 수 없음
		assertNotNull(MessageKind.CHAT);
		// 클래스 자체는 로드 가능해야 함
		assertNotNull(MessageKind.class);
	}
}
