package com.skax.davis.ui.chat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.diff.model.TurnFileChange;
import com.skax.davis.ui.diff.model.TurnReview;

/**
 * turnId → TurnReview LRU 캐시 검증.
 *
 * <p>히스토리 재전달(isReplay=true) turn_changes 소비 시 이 캐시가 재구축되어
 * 재시작 후에도 과거 턴의 diff를 파일 열기로 볼 수 있다 — read-only 계약
 * (actions 빈 배열이므로 결정 버튼 없음)도 함께 고정한다.</p>
 */
class TurnReviewCacheTest {

    private static TurnReview review(String turnId) {
        TurnReview r = new TurnReview();
        r.setTurnId(turnId);
        r.setStatus("PENDING_DECISION");
        TurnFileChange f = new TurnFileChange();
        f.setPath("/ws/" + turnId + ".py");
        r.getFiles().add(f);
        return r;
    }

    @Test
    @DisplayName("put/get — turnId로 저장·조회, 같은 인스턴스 반환(mutable in-place 갱신 반영)")
    void putAndGet() {
        TurnReviewCache cache = new TurnReviewCache();
        TurnReview r = review("turn-1");
        cache.put(r);

        assertSame(r, cache.get("turn-1"));
        assertNull(cache.get("turn-2"));
        assertNull(cache.get(null));
    }

    @Test
    @DisplayName("turnId 없는 review — 조회 키가 없으므로 저장하지 않음")
    void putWithoutTurnId_ignored() {
        TurnReviewCache cache = new TurnReviewCache();
        cache.put(null);
        cache.put(new TurnReview());  // turnId null

        assertEquals(0, cache.size());
    }

    @Test
    @DisplayName("LRU — 상한 초과 시 가장 오래 접근되지 않은 항목부터 제거 (access-order)")
    void lruEviction_accessOrder() {
        TurnReviewCache cache = new TurnReviewCache(2);
        cache.put(review("turn-a"));
        cache.put(review("turn-b"));
        // a를 최근 접근으로 갱신 → 상한 초과 시 b가 먼저 밀려난다.
        assertEquals("turn-a", cache.get("turn-a").getTurnId());
        cache.put(review("turn-c"));

        assertEquals(2, cache.size());
        assertNull(cache.get("turn-b"));
        assertEquals("turn-a", cache.get("turn-a").getTurnId());
        assertEquals("turn-c", cache.get("turn-c").getTurnId());
    }

    @Test
    @DisplayName("기본 상한 50 — 초과분은 오래된 것부터 제거")
    void defaultCapacity() {
        TurnReviewCache cache = new TurnReviewCache();
        for (int i = 0; i < TurnReviewCache.DEFAULT_MAX_ENTRIES + 1; i++) {
            cache.put(review("turn-" + i));
        }
        assertEquals(TurnReviewCache.DEFAULT_MAX_ENTRIES, cache.size());
        assertNull(cache.get("turn-0"));  // 최초 항목 제거
        assertEquals("turn-50", cache.get("turn-50").getTurnId());
    }

    @Test
    @DisplayName("히스토리 재전달 review — 캐시로 재구축되고 read-only 계약 유지")
    void replayReview_populatedReadOnly() {
        TurnReviewCache cache = new TurnReviewCache();
        TurnReview replay = review("turn-history");
        replay.setReplay(true);
        replay.setFinalized(true);
        replay.setStatus("PENDING_DECISION");  // read-only 분기는 status가 아니라 isReplay 기준
        // 히스토리 재전달은 actions 빈 배열로 온다 — 결정 버튼 생성 불가.
        replay.setActions(new java.util.ArrayList<>());
        cache.put(replay);

        TurnReview cached = cache.get("turn-history");
        assertTrue(cached.isReplay());
        assertTrue(cached.getActions().isEmpty());
        assertFalse(cached.allows("accept"));
        assertFalse(cached.allows("reject"));
        // 파일 열기 경로(shouldShowInlineDiffForOpen)는 files 유무로 판단 — 파일은 보존된다.
        assertFalse(cached.getFilesUnmodifiable().isEmpty());
    }

    // ── DC-2861: 과거 턴 줄 위치 이동용 도착 순서 ─────────────────────

    @Test
    @DisplayName("DC-2861 reviewsAfter — 접근 순서와 무관하게 도착 순서로 그 턴 뒤의 review 를 준다")
    void reviewsAfter_arrivalOrderNotAccessOrder() {
        TurnReviewCache cache = new TurnReviewCache();
        TurnReview t1 = review("turn-1");
        TurnReview t2 = review("turn-2");
        TurnReview t3 = review("turn-3");
        cache.put(t1);
        cache.put(t2);
        cache.put(t3);
        // 접근 순서를 뒤섞는다 — LRU 순회 순서가 바뀌어도 결과는 도착 순서여야 한다.
        cache.get("turn-2");
        cache.get("turn-1");

        assertEquals(java.util.Arrays.asList(t2, t3), cache.reviewsAfter("turn-1"));
        assertEquals(java.util.Collections.singletonList(t3), cache.reviewsAfter("turn-2"));
        assertTrue(cache.reviewsAfter("turn-3").isEmpty());
        assertTrue(cache.reviewsAfter("unknown").isEmpty());
    }

    @Test
    @DisplayName("DC-2861 reviewsAfter — 같은 턴이 다시 와도(상태 갱신) 처음 도착 순번을 유지한다")
    void reviewsAfter_rePutKeepsArrival() {
        TurnReviewCache cache = new TurnReviewCache();
        TurnReview t1 = review("turn-1");
        TurnReview t2 = review("turn-2");
        cache.put(t1);
        cache.put(t2);
        cache.put(t1);

        assertEquals(java.util.Collections.singletonList(t2), cache.reviewsAfter("turn-1"));
    }

    @Test
    @DisplayName("DC-2861 removeFrom — 되감기 대상 턴과 그 뒤 턴을 지우고, 같은 알림이 다시 와도 남은 턴은 유지한다")
    void removeFrom_dropsTargetAndLaterIdempotent() {
        TurnReviewCache cache = new TurnReviewCache();
        cache.put(review("turn-1"));
        cache.put(review("turn-2"));
        cache.put(review("turn-3"));

        cache.removeFrom("turn-2");
        assertEquals(1, cache.size());
        assertTrue(cache.get("turn-1") != null);

        cache.removeFrom("turn-2"); // broadcast 로 한 번 더
        assertEquals(1, cache.size());
    }

    @Test
    @DisplayName("DC-2861 removeFrom — 모르는 대상(다른 대화·다른 창의 되감기, 비어 있음)이면 아무것도 지우지 않는다")
    void removeFrom_unknownOrNullTargetNoOp() {
        TurnReviewCache cache = new TurnReviewCache();
        cache.put(review("turn-5"));
        cache.put(review("turn-6"));

        cache.removeFrom("turn-of-other-chat");
        cache.removeFrom(null);
        assertEquals(2, cache.size());
    }

    @Test
    @DisplayName("DC-2861 removeFrom — 뒤에 도착했어도 다른 대화의 review 는 지우지 않는다")
    void removeFrom_keepsOtherChats() {
        TurnReviewCache cache = new TurnReviewCache();
        TurnReview a1 = review("a1");
        a1.setChatId("chat-A");
        TurnReview a2 = review("a2");
        a2.setChatId("chat-A");
        TurnReview b1 = review("b1");
        b1.setChatId("chat-B");
        cache.put(a1);
        cache.put(b1);
        cache.put(a2);

        cache.removeFrom("a1");
        assertEquals(1, cache.size());
        assertSame(b1, cache.get("b1"));
    }
}
