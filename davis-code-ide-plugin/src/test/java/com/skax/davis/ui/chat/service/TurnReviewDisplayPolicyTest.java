package com.skax.davis.ui.chat.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.diff.model.TurnReview;

/**
 * turn review 표시 판정 검증 — 히스토리 재전달(replay) 파일 열기가 진행 중인 활성 turn의
 * inline 표시를 밀어내지 않는 계약을 고정한다. (DiffController가 부착 직전에 이 판정을
 * 통과해야만 manager 교체·부착을 진행한다.)
 */
class TurnReviewDisplayPolicyTest {

    private static TurnReview review(String turnId, boolean replay, boolean finalized) {
        TurnReview r = new TurnReview();
        r.setTurnId(turnId);
        r.setReplay(replay);
        r.setFinalized(finalized);
        r.setStatus("PENDING_DECISION");
        return r;
    }

    @Test
    @DisplayName("replay 파일 열기 + 진행 중 활성 turn(다른 turn) — inline 부착 생략")
    void replayOpen_whileActiveTurnInProgress_skips() {
        TurnReview replay = review("turn-history", true, true);
        TurnReview active = review("turn-live", false, false);

        assertTrue(TurnReviewDisplayPolicy.shouldSkipReplayInlineAttach(replay, active));
    }

    @Test
    @DisplayName("replay 파일 열기 + 활성 turn 없음/확정됨 — 부착 진행 (read-only 시각화)")
    void replayOpen_withoutLiveActiveTurn_attaches() {
        TurnReview replay = review("turn-history", true, true);

        // 활성 turn 없음 — 밀어낼 대상이 없으므로 부착.
        assertFalse(TurnReviewDisplayPolicy.shouldSkipReplayInlineAttach(replay, null));

        // 활성 turn이 이미 확정 — inline은 finalize 시 detach되므로 교체해도 잃는 표시가 없다.
        TurnReview finalizedActive = review("turn-live", false, true);
        assertFalse(TurnReviewDisplayPolicy.shouldSkipReplayInlineAttach(replay, finalizedActive));
    }

    @Test
    @DisplayName("replay가 아닌 열기 — 판정 대상 아님 (기존 동작 유지)")
    void nonReplayOpen_neverSkips() {
        TurnReview past = review("turn-past", false, true);
        TurnReview active = review("turn-live", false, false);

        assertFalse(TurnReviewDisplayPolicy.shouldSkipReplayInlineAttach(past, active));
        assertFalse(TurnReviewDisplayPolicy.shouldSkipReplayInlineAttach(null, active));
    }

    @Test
    @DisplayName("같은 turn의 replay — manager 교체가 없으므로 생략하지 않음")
    void replayOfSameTurn_doesNotSkip() {
        TurnReview replay = review("turn-live", true, true);
        TurnReview active = review("turn-live", false, false);

        assertFalse(TurnReviewDisplayPolicy.shouldSkipReplayInlineAttach(replay, active));
    }
}
