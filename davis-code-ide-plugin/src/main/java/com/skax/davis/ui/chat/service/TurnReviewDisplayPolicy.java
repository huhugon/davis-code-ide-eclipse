package com.skax.davis.ui.chat.service;

import com.skax.davis.ui.diff.model.TurnReview;

/**
 * turn review 표시 경로의 순수 판정 모음.
 *
 * <p>(주의) Tycho 순수 유닛 테스트 대상 — Eclipse Platform 의존(로거 포함)을 두지 말 것.</p>
 */
public final class TurnReviewDisplayPolicy {

    private TurnReviewDisplayPolicy() {}

    /**
     * 히스토리 재전달(isReplay) turn의 파일 열기에서 inline diff 부착을 생략해야 하는지.
     *
     * <p>inline 시각화 manager는 turn당 하나라, 다른 turn을 부착하면 기존 manager를
     * detach 후 교체한다. 진행 중(미확정)인 활성 turn이 있을 때 과거 replay turn을
     * 부착하면 활성 turn의 inline 표시가 밀려나므로 replay 쪽 부착만 생략한다
     * (패널 read-only 박스와 파일 열기·위치 이동은 그대로 동작).</p>
     */
    public static boolean shouldSkipReplayInlineAttach(TurnReview opened, TurnReview active) {
        if (opened == null || !opened.isReplay()) return false;
        if (active == null || active.isFinalized()) return false;
        // 같은 turn이면 교체가 일어나지 않으므로 생략할 이유가 없다.
        return opened.getTurnId() == null || !opened.getTurnId().equals(active.getTurnId());
    }
}
