package com.skax.davis.ui.diff.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * turn_status(status-only push) 패널 렌더 정책 테스트 (VSCode 패리티).
 *
 * <p>재현 시나리오: 세션 루프를 승인 카드 대기 중 [중지]하면 종료 요약 턴 경계의
 * turn_status 가 turn_changes 없이 도착한다 — 가드가 없으면 파일 정보 없는 빈
 * "변경 사항 진행 중" 박스가 채팅에 합성됐다.</p>
 */
@DisplayName("TurnStatusRenderPolicy")
class TurnStatusRenderPolicyTest {

	private static TurnReview review(String turnId) {
		TurnReview r = new TurnReview();
		r.setTurnId(turnId);
		return r;
	}

	@Test
	@DisplayName("활성 리뷰 없음(turn_changes 미도착) — 렌더 금지 (빈 박스 합성 차단)")
	void noActiveReview_skipsRender() {
		assertFalse(TurnStatusRenderPolicy.isForActiveTurn(null, review("turn-loop-open")));
	}

	@Test
	@DisplayName("다른 턴의 status — 렌더 금지 (활성 패널을 덮지 않음)")
	void differentTurn_skipsRender() {
		assertFalse(TurnStatusRenderPolicy.isForActiveTurn(review("turn-a"), review("turn-b")));
	}

	@Test
	@DisplayName("incoming turnId 없음 — 렌더 금지")
	void incomingWithoutTurnId_skipsRender() {
		assertFalse(TurnStatusRenderPolicy.isForActiveTurn(review("turn-a"), review(null)));
		assertFalse(TurnStatusRenderPolicy.isForActiveTurn(review("turn-a"), null));
	}

	@Test
	@DisplayName("같은 턴의 status — 기존 패널 갱신 허용 (상태 전이 표시 회귀 없음)")
	void matchingTurn_allowsUpdate() {
		assertTrue(TurnStatusRenderPolicy.isForActiveTurn(review("turn-a"), review("turn-a")));
	}
}
