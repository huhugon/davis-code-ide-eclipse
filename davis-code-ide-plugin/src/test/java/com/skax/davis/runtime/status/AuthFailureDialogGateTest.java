package com.skax.davis.runtime.status;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * AuthFailureDialogGate — 인증 실패 에피소드당 모달·설정 자동 오픈 1회 제한 검증.
 *
 * <p>버그: 인증 실패 이벤트마다 팝업+설정 창 오픈 핸들러가 SWT 이벤트 큐에 쌓여,
 * 사용자가 설정 창을 닫는 순간 대기 중이던 다음 핸들러가 실행돼 팝업→설정 창을
 * 다시 연다. "이미 열려 있음" 검사는 닫는 순간의 재오픈을 못 막아, 올바른 키
 * 입력 전까지 탈출 불가.</p>
 *
 * <p>재현: 잘못된 라이선스 키로 인증 → 재시도·재연결 실패 반복 → 설정 창을
 * 닫아도 팝업·설정 창이 계속 다시 열림.</p>
 *
 * <p>기대: 인증 실패 에피소드(실패 시작 ~ 인증 성공/핀 해제)당 첫 판정만 true
 * (표시 마킹), 이후 연속 판정은 false. reset() 후(새 에피소드) 다시 true.</p>
 */
class AuthFailureDialogGateTest {

	@Test
	@DisplayName("에피소드 첫 판정 — true (표시 허용 + 마킹)")
	void firstCall_showsDialog() {
		AuthFailureDialogGate gate = new AuthFailureDialogGate();
		assertTrue(gate.shouldShowDialog());
	}

	@Test
	@DisplayName("같은 에피소드 연속 판정 — 전부 false (재오픈 차단)")
	void subsequentCalls_areSuppressed() {
		AuthFailureDialogGate gate = new AuthFailureDialogGate();
		assertTrue(gate.shouldShowDialog());
		assertFalse(gate.shouldShowDialog());
		assertFalse(gate.shouldShowDialog());
		assertFalse(gate.shouldShowDialog());
	}

	@Test
	@DisplayName("reset 후(새 에피소드) — 다시 true")
	void afterReset_showsDialogAgain() {
		AuthFailureDialogGate gate = new AuthFailureDialogGate();
		assertTrue(gate.shouldShowDialog());
		assertFalse(gate.shouldShowDialog());
		gate.reset();
		assertTrue(gate.shouldShowDialog());
		assertFalse(gate.shouldShowDialog());
	}

	@Test
	@DisplayName("표시 전 reset — 무해 (idempotent)")
	void resetBeforeShow_isHarmless() {
		AuthFailureDialogGate gate = new AuthFailureDialogGate();
		gate.reset();
		gate.reset();
		assertTrue(gate.shouldShowDialog());
		assertFalse(gate.shouldShowDialog());
	}
}
