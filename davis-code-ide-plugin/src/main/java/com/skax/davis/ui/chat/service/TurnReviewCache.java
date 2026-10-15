package com.skax.davis.ui.chat.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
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
    /**
     * DC-2861 — turnId → 처음 도착한 순번. 캐시는 접근 순서 LRU 라 순회 순서가 시간 순이 아니므로
     * "이 턴 이후의 턴" 을 고르려면 도착 순서를 따로 둔다. 같은 턴이 다시 와도 순번은 유지한다.
     */
    private final Map<String, Long> arrival = new HashMap<>();
    private long nextArrival = 0;

    public TurnReviewCache() {
        this(DEFAULT_MAX_ENTRIES);
    }

    TurnReviewCache(final int maxEntries) {
        this.cache = Collections.synchronizedMap(
            new LinkedHashMap<String, TurnReview>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, TurnReview> eldest) {
                    boolean evict = size() > maxEntries;
                    if (evict) arrival.remove(eldest.getKey());
                    return evict;
                }
            });
    }

    /** turnId가 없는 review는 조회 키가 없으므로 저장하지 않는다. */
    public void put(TurnReview review) {
        if (review == null || review.getTurnId() == null) return;
        synchronized (cache) {
            arrival.putIfAbsent(review.getTurnId(), nextArrival++);
            cache.put(review.getTurnId(), review);
        }
    }

    /**
     * DC-2861 — {@code turnId} 보다 뒤에 도착한 review 들(오래된 순). 그 턴을 모르면 빈 목록.
     * 접근 순서를 바꾸지 않도록 get 대신 값 순회로 모은다.
     */
    public List<TurnReview> reviewsAfter(String turnId) {
        if (turnId == null) return Collections.emptyList();
        synchronized (cache) {
            Long from = arrival.get(turnId);
            if (from == null) return Collections.emptyList();
            List<Map.Entry<Long, TurnReview>> later = new ArrayList<>();
            for (Map.Entry<String, TurnReview> e : cache.entrySet()) {
                Long seq = arrival.get(e.getKey());
                if (seq != null && seq > from) later.add(new java.util.AbstractMap.SimpleEntry<>(seq, e.getValue()));
            }
            later.sort(Map.Entry.comparingByKey());
            List<TurnReview> out = new ArrayList<>(later.size());
            for (Map.Entry<Long, TurnReview> e : later) out.add(e.getValue());
            return out;
        }
    }

    /**
     * DC-2861 — 대화 되감기: {@code turnId} 와 같은 대화에서 그 뒤에 도착한 review 를 지운다(되감기는
     * 대상 턴 직전 상태로 복원한다).
     *
     * <p>되감기 알림은 같은 워크스페이스의 모든 세션에 오므로 다른 대화·다른 창의 되감기일 수 있다.
     * 대상 턴을 모르면(다른 대화, 이미 지움, 밀려남) 아무것도 지우지 않는다 — RPC 응답과 broadcast 로
     * 두 번 와도 두 번째는 대상이 이미 없어 그대로다. 다른 대화의 review 는 지우지 않는다.</p>
     */
    public void removeFrom(String turnId) {
        if (turnId == null) return;
        synchronized (cache) {
            Long from = arrival.get(turnId);
            TurnReview target = cache.get(turnId);
            if (from == null || target == null) return;
            String chatId = target.getChatId();
            arrival.entrySet().removeIf(e -> {
                if (e.getValue() < from) return false;
                TurnReview r = cache.get(e.getKey());
                if (r != null && chatId != null && r.getChatId() != null && !chatId.equals(r.getChatId())) {
                    return false;
                }
                cache.remove(e.getKey());
                return true;
            });
        }
    }

    public TurnReview get(String turnId) {
        if (turnId == null) return null;
        return cache.get(turnId);
    }

    public int size() {
        return cache.size();
    }
}
