package com.skax.davis.ui.chat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.editor.v2.StructuredChangeMapper;
import com.skax.davis.ui.diff.model.TurnChangeBlock;
import com.skax.davis.ui.diff.model.TurnFileChange;
import com.skax.davis.ui.diff.model.TurnReview;

/**
 * baseline ref 마커 해석(turn_fetch_content) 성공/실패 폴백 검증.
 *
 * <p>성공 시 파일에 baseline 전문이 채워져 구조화 렌더링이 가능해지고,
 * 실패(ok=false, 통신 오류) 시 전문이 채워지지 않아 diffText 재파싱 폴백으로
 * 자연 강등되는 계약을 고정한다.</p>
 */
class TurnReviewRefResolverTest {

    /** 삭제 원문이 없어 baseline 전문이 필요한 파일 (baseline은 ref 마커). */
    private static TurnFileChange refFileNeedingBaseline(String ref) {
        TurnChangeBlock block = new TurnChangeBlock();
        block.setKind(TurnChangeBlock.KIND_DELETE);
        block.setOldStartLine(1);
        block.setOldEndLine(2);
        block.setNewStartLine(1);
        block.setNewEndLine(0);
        block.setDeletedText(null);
        TurnFileChange f = new TurnFileChange();
        f.setPath("/ws/large.py");
        f.setDiffText("@@ -1,2 +0,0 @@\n-old line 1\n-old line 2");
        f.setBaselineRef(ref);
        f.setChangeBlocks(Arrays.asList(block));
        return f;
    }

    private static TurnReview reviewWith(TurnFileChange... files) {
        TurnReview review = new TurnReview();
        review.setWorkspaceId("ws-1");
        review.setChatId("chat-1");
        review.setTurnId("turn-1");
        review.setFiles(Arrays.asList(files));
        return review;
    }

    private static Map<String, Object> okResponse(String ref, String content) {
        Map<String, Object> data = new HashMap<>();
        data.put("ok", true);
        data.put("ref", ref);
        data.put("content", content);
        data.put("error", null);
        return data;
    }

    private static Map<String, Object> errorResponse(String ref, String error) {
        Map<String, Object> data = new HashMap<>();
        data.put("ok", false);
        data.put("ref", ref);
        data.put("content", null);
        data.put("error", error);
        return data;
    }

    @Test
    @DisplayName("해석 성공 — baseline 전문이 채워지고 구조화 렌더링 가능")
    void resolve_success_fillsBaseline() throws ExecutionException, InterruptedException {
        TurnFileChange file = refFileNeedingBaseline("ref-abc");
        TurnReview review = reviewWith(file);
        assertTrue(TurnReviewRefResolver.needsResolution(review));

        TurnReviewRefResolver.Result result = TurnReviewRefResolver.resolve(review,
            (ws, chat, turn, ref) -> {
                // 식별자는 review 자신의 것을 써야 한다 (활성 turn 전역값이 아니라).
                assertEquals("ws-1", ws);
                assertEquals("chat-1", chat);
                assertEquals("turn-1", turn);
                assertEquals("ref-abc", ref);
                return CompletableFuture.completedFuture(okResponse(ref, "old line 1\nold line 2"));
            }).get();

        assertTrue(result.isFullyResolved());
        assertEquals(1, result.getRequested());
        assertEquals(1, result.getResolved());
        assertEquals("old line 1\nold line 2", file.getBaselineText());
        // 해석 후에는 구조화 매핑이 성립한다 (삭제 원문을 baseline에서 추출).
        assertFalse(StructuredChangeMapper.toHunks(file).isEmpty());
        assertFalse(TurnReviewRefResolver.needsResolution(review));
    }

    @Test
    @DisplayName("ok=false — 전문 미반영, 실패 집계, 구조화 매핑은 빈 목록(diffText 폴백 신호)")
    void resolve_okFalse_fallsBackToDiffText() throws ExecutionException, InterruptedException {
        TurnFileChange file = refFileNeedingBaseline("ref-expired");
        TurnReview review = reviewWith(file);

        TurnReviewRefResolver.Result result = TurnReviewRefResolver.resolve(review,
            (ws, chat, turn, ref) ->
                CompletableFuture.completedFuture(errorResponse(ref, "content expired"))).get();

        assertFalse(result.isFullyResolved());
        assertEquals(1, result.getRequested());
        assertEquals(0, result.getResolved());
        assertTrue(result.getFailedRefs().contains("ref-expired"));
        assertNull(file.getBaselineText());
        // 구조화 매핑 불가 → 호출부는 diffText 재파싱으로 렌더링 (legacy 데이터는 보존).
        assertTrue(StructuredChangeMapper.toHunks(file).isEmpty());
        assertEquals("@@ -1,2 +0,0 @@\n-old line 1\n-old line 2", file.getDiffText());
    }

    @Test
    @DisplayName("통신 오류(future 예외) — resolve future는 실패하지 않고 실패로 집계")
    void resolve_transportFailure_countedAsFailed() throws ExecutionException, InterruptedException {
        TurnFileChange file = refFileNeedingBaseline("ref-io");
        TurnReview review = reviewWith(file);

        CompletableFuture<Map<String, Object>> failing = new CompletableFuture<>();
        failing.completeExceptionally(new RuntimeException("connection lost"));

        TurnReviewRefResolver.Result result = TurnReviewRefResolver.resolve(review,
            (ws, chat, turn, ref) -> failing).get();

        assertFalse(result.isFullyResolved());
        assertTrue(result.getFailedRefs().contains("ref-io"));
        assertNull(file.getBaselineText());
    }

    @Test
    @DisplayName("일부 성공 — 성공분만 채워지고 나머지는 폴백")
    void resolve_partialSuccess() throws ExecutionException, InterruptedException {
        TurnFileChange okFile = refFileNeedingBaseline("ref-ok");
        TurnFileChange failFile = refFileNeedingBaseline("ref-fail");
        TurnReview review = reviewWith(okFile, failFile);

        TurnReviewRefResolver.Result result = TurnReviewRefResolver.resolve(review,
            (ws, chat, turn, ref) -> "ref-ok".equals(ref)
                ? CompletableFuture.completedFuture(okResponse(ref, "x\ny"))
                : CompletableFuture.completedFuture(errorResponse(ref, "gone"))).get();

        assertEquals(2, result.getRequested());
        assertEquals(1, result.getResolved());
        assertEquals("x\ny", okFile.getBaselineText());
        assertNull(failFile.getBaselineText());
    }

    @Test
    @DisplayName("해석 대상 없음 — RPC 호출 없이 즉시 완료")
    void resolve_noTargets_noRpc() throws ExecutionException, InterruptedException {
        // 삭제 원문이 블록에 이미 있으므로 baseline 전문이 필요 없다.
        TurnChangeBlock block = new TurnChangeBlock();
        block.setKind(TurnChangeBlock.KIND_REPLACE);
        block.setOldStartLine(1);
        block.setOldEndLine(1);
        block.setNewStartLine(1);
        block.setNewEndLine(1);
        block.setDeletedText("old");
        TurnFileChange file = new TurnFileChange();
        file.setPath("/ws/a.py");
        file.setBaselineRef("ref-unused");
        file.setChangeBlocks(Arrays.asList(block));
        TurnReview review = reviewWith(file);

        assertFalse(TurnReviewRefResolver.needsResolution(review));

        AtomicInteger calls = new AtomicInteger();
        TurnReviewRefResolver.Result result = TurnReviewRefResolver.resolve(review,
            (ws, chat, turn, ref) -> {
                calls.incrementAndGet();
                return CompletableFuture.completedFuture(okResponse(ref, ""));
            }).get();

        assertEquals(0, calls.get());
        assertEquals(0, result.getRequested());
        assertTrue(result.isFullyResolved());
    }

    @Test
    @DisplayName("동일 ref 다중 파일 — ref당 1회만 조회하고 전원에 반영 (dedupe)")
    void resolve_duplicateRefs_fetchedOnce() throws ExecutionException, InterruptedException {
        TurnFileChange first = refFileNeedingBaseline("ref-shared");
        TurnFileChange second = refFileNeedingBaseline("ref-shared");
        TurnReview review = reviewWith(first, second);

        AtomicInteger calls = new AtomicInteger();
        TurnReviewRefResolver.Result result = TurnReviewRefResolver.resolve(review,
            (ws, chat, turn, ref) -> {
                calls.incrementAndGet();
                return CompletableFuture.completedFuture(okResponse(ref, "shared line 1\nshared line 2"));
            }).get();

        assertEquals(1, calls.get());
        // requested/resolved는 고유 ref 기준.
        assertEquals(1, result.getRequested());
        assertEquals(1, result.getResolved());
        assertTrue(result.isFullyResolved());
        assertEquals("shared line 1\nshared line 2", first.getBaselineText());
        assertEquals("shared line 1\nshared line 2", second.getBaselineText());
    }
}
