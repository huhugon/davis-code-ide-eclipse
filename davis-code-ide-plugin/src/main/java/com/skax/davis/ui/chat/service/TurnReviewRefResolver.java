package com.skax.davis.ui.chat.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import com.skax.davis.ui.chat.editor.v2.StructuredChangeMapper;
import com.skax.davis.ui.diff.model.TurnFileChange;
import com.skax.davis.ui.diff.model.TurnReview;

/**
 * 구조화 리뷰 페이로드의 baseline ref 마커를 turn_fetch_content로 해석해
 * {@link TurnFileChange}에 전문을 채워 넣는 해석기.
 *
 * <p>대상은 삭제 라인 시각화에 baseline 원문이 필요한 파일뿐이다
 * ({@link StructuredChangeMapper#needsBaselineContent}). 개별 해석 실패(ok=false, 통신
 * 오류)로 전체 future가 실패하지 않는다 — 실패분은 {@link Result}에 집계되고, 해당 파일은
 * 이후 diffText 재파싱 렌더링으로 자연 폴백된다.</p>
 *
 * <p>(주의) Tycho 순수 유닛 테스트 대상 — Eclipse Platform 의존(로거 포함)을 두지 말 것.
 * 로깅은 호출부(DiffController)가 Result를 보고 남긴다.</p>
 */
public final class TurnReviewRefResolver {

    private TurnReviewRefResolver() {}

    /** turn_fetch_content RPC 송신 지점 추상화 (테스트에서 가짜 fetcher로 대체). */
    public interface ContentFetcher {
        CompletableFuture<Map<String, Object>> fetch(String workspaceId, String chatId, String turnId, String ref);
    }

    /** 해석 결과 집계. */
    public static final class Result {
        private final int requested;
        private final int resolved;
        private final List<String> failedRefs;

        Result(int requested, int resolved, List<String> failedRefs) {
            this.requested = requested;
            this.resolved = resolved;
            this.failedRefs = failedRefs;
        }

        public int getRequested() { return requested; }
        public int getResolved() { return resolved; }
        public List<String> getFailedRefs() { return Collections.unmodifiableList(failedRefs); }
        public boolean isFullyResolved() { return resolved == requested; }
    }

    /** 해석이 필요한 ref가 있는지. 없으면 RPC 없이 즉시 렌더링을 진행해도 된다. */
    public static boolean needsResolution(TurnReview review) {
        if (review == null) return false;
        for (TurnFileChange f : review.getFilesUnmodifiable()) {
            if (StructuredChangeMapper.needsBaselineContent(f)) return true;
        }
        return false;
    }

    /**
     * 필요한 baseline ref를 모두 해석하고, 성공분만 파일에 채운 뒤 완료되는 future를 반환한다.
     * 같은 ref를 참조하는 파일이 여럿이어도 ref당 한 번만 조회하고 전원에 반영한다.
     * 응답 계약: data {@code {ok, ref, content|error}} — ok=true && content가 문자열일 때만 반영.
     * Result의 requested/resolved는 고유 ref 기준이다.
     */
    public static CompletableFuture<Result> resolve(TurnReview review, ContentFetcher fetcher) {
        // ref → 해당 ref를 baseline으로 갖는 파일들 (ref당 1회 조회 dedupe)
        Map<String, List<TurnFileChange>> filesByRef = new LinkedHashMap<>();
        if (review != null) {
            for (TurnFileChange f : review.getFilesUnmodifiable()) {
                if (StructuredChangeMapper.needsBaselineContent(f)) {
                    filesByRef.computeIfAbsent(f.getBaselineRef(), k -> new ArrayList<>()).add(f);
                }
            }
        }
        if (filesByRef.isEmpty() || fetcher == null) {
            return CompletableFuture.completedFuture(new Result(0, 0, Collections.emptyList()));
        }

        final int requested = filesByRef.size();
        final AtomicInteger resolved = new AtomicInteger();
        final List<String> failedRefs = Collections.synchronizedList(new ArrayList<>());
        List<CompletableFuture<Void>> futures = new ArrayList<>(requested);

        for (Map.Entry<String, List<TurnFileChange>> entry : filesByRef.entrySet()) {
            final String ref = entry.getKey();
            final List<TurnFileChange> files = entry.getValue();
            CompletableFuture<Map<String, Object>> call;
            try {
                call = fetcher.fetch(review.getWorkspaceId(), review.getChatId(), review.getTurnId(), ref);
            } catch (Exception e) {
                failedRefs.add(ref);
                continue;
            }
            if (call == null) {
                failedRefs.add(ref);
                continue;
            }
            futures.add(call.handle((data, ex) -> {
                if (ex == null && isOk(data) && data.get("content") instanceof String) {
                    for (TurnFileChange file : files) {
                        file.setBaselineText((String) data.get("content"));
                    }
                    resolved.incrementAndGet();
                } else {
                    failedRefs.add(ref);
                }
                return null;
            }));
        }

        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
            .handle((v, ex) -> new Result(requested, resolved.get(), new ArrayList<>(failedRefs)));
    }

    private static boolean isOk(Map<String, Object> data) {
        return data != null && Boolean.TRUE.equals(data.get("ok"));
    }
}
