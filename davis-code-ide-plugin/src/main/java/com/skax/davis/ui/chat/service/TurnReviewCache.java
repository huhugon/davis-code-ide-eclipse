package com.skax.davis.ui.chat.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.skax.davis.ui.diff.model.TurnReview;

/**
 * turnId → {@link TurnReview} 보관 캐시 (access-order LRU).
 *
 * <p>확정된/과거 턴의 파일을 다시 열 때도 변경 위치 이동 + inline diff 복원이 가능하도록
 * 최근 수신한 turn_changes를 보관한다. 재시작 후 채팅 히스토리 재전달(isReplay=true)
 * 소비 시에도 이 캐시가 재구축되어 과거 턴의 변경을 read-only로 볼 수 있다.</p>
 *
 * <p>저장하는 review는 mutable — 상태 in-place 갱신(finalized/status)이 캐시에도 반영되며
 * (확정 상태 표시 의도), 표시 여부는 조회처가 files 유무로 검증한다.</p>
 *
 * <p>(주의) Tycho 순수 유닛 테스트 대상 — Eclipse Platform 의존(로거 포함)을 두지 말 것.</p>
 */
public final class TurnReviewCache {

    public static final int DEFAULT_MAX_ENTRIES = 50;

    private final Map<String, TurnReview> cache;

    public TurnReviewCache() {
        this(DEFAULT_MAX_ENTRIES);
    }

    TurnReviewCache(final int maxEntries) {
        this.cache = Collections.synchronizedMap(
            new LinkedHashMap<String, TurnReview>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, TurnReview> eldest) {
                    return size() > maxEntries;
                }
            });
    }

    /** turnId가 없는 review는 조회 키가 없으므로 저장하지 않는다. */
    public void put(TurnReview review) {
        if (review == null || review.getTurnId() == null) return;
        cache.put(review.getTurnId(), review);
    }

    public TurnReview get(String turnId) {
        if (turnId == null) return null;
        return cache.get(turnId);
    }

    public int size() {
        return cache.size();
    }
}
