package com.skax.davis.ui.diff.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * turn_changes data 페이로드 → TurnReview 파싱 검증 — Runtime 골든 픽스처 기반.
 *
 * <p>구조화 리뷰 페이로드(baseVersion / baseline / modified / changeBlocks / isReplay)가
 * legacy 필드와 함께(additive) 정확히 역직렬화되는지, 구버전 페이로드(구조화 필드 없음)가
 * 기존과 동일하게 파싱되는지를 고정한다. 픽스처는 읽기 전용 정본 사본이다.</p>
 */
class TurnReviewParserTest {

    private static final Path FIXTURE_DIR = Paths.get("src/test/resources/protocol_fixtures");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadFixtureData(String filename) throws IOException {
        String content = Files.readString(FIXTURE_DIR.resolve(filename), StandardCharsets.UTF_8);
        JsonNode root = MAPPER.readTree(content);
        return MAPPER.convertValue(root.get("data"), Map.class);
    }

    @Test
    @DisplayName("픽스처 turn_changes — 구조화 필드(baseline 전문/changeBlocks/baseVersion) 파싱")
    void parse_turnChangesFixture_structuredInline() throws IOException {
        Map<String, Object> data = loadFixtureData("checkpoint.turn_changes.s2c.json");

        TurnReview review = TurnReviewParser.parse(data);

        assertNotNull(review);
        assertEquals("turn-fixture-001", review.getTurnId());
        assertEquals("PENDING_DECISION", review.getStatus());
        assertFalse(review.isReplay());
        assertFalse(review.isFinalized());
        assertEquals(2, review.getFiles().size());
        assertTrue(review.allows("accept"));
        assertTrue(review.allows("reject"));
        assertNotNull(review.getVerification());
        assertEquals("verified", review.getVerification().getStatus());

        // files[0]: 전문 inline 전송 — baseline/modified 텍스트 + replace 블록
        TurnFileChange f0 = review.getFiles().get(0);
        assertEquals("/home/fixture/workspace/main.py", f0.getPath());
        assertNotNull(f0.getDiffText());               // legacy 필드 보존
        assertNotNull(f0.getOriginalContent());        // legacy 필드 보존
        assertEquals("def main():\n    pass", f0.getBaselineText());
        assertEquals("def main():\n    print('Hello')", f0.getModifiedText());
        assertNull(f0.getBaselineRef());
        assertNull(f0.getModifiedRef());
        assertNotNull(f0.getBaseVersion());
        assertEquals("\n", f0.getBaseVersion().getEol());
        assertEquals("utf-8", f0.getBaseVersion().getEncoding());
        assertNotNull(f0.getBaseVersion().getHash());
        assertNotNull(f0.getChangeBlocks());
        assertEquals(1, f0.getChangeBlocks().size());
        TurnChangeBlock b0 = f0.getChangeBlocks().get(0);
        assertEquals(TurnChangeBlock.KIND_REPLACE, b0.getKind());
        assertEquals(2, b0.getOldStartLine());
        assertEquals(2, b0.getOldEndLine());
        assertEquals(2, b0.getNewStartLine());
        assertEquals(2, b0.getNewEndLine());
        assertEquals("    pass", b0.getDeletedText());

        // files[1]: 대용량 ref 마커 전송 — 전문 null + ref + insert 블록 (diffText도 null)
        TurnFileChange f1 = review.getFiles().get(1);
        assertNull(f1.getDiffText());
        assertNull(f1.getBaselineText());
        assertNull(f1.getModifiedText());
        assertEquals("71247ef2dae1055196be301793881de3b4d7985d9ec0e5c4c2903a82b68c50ce", f1.getBaselineRef());
        assertEquals("fe600f9b72a74da048bfac2e3673954d7e009a41fe4574ccf40d513ecf2f968d", f1.getModifiedRef());
        assertNotNull(f1.getBaseVersion());
        assertEquals("\r\n", f1.getBaseVersion().getEol());
        assertEquals(1, f1.getChangeBlocks().size());
        TurnChangeBlock b1 = f1.getChangeBlocks().get(0);
        assertEquals(TurnChangeBlock.KIND_INSERT, b1.getKind());
        assertEquals(101, b1.getOldStartLine());
        assertEquals(100, b1.getOldEndLine());
        assertTrue(b1.isOldRangeEmpty());
        assertEquals(101, b1.getNewStartLine());
        assertEquals(103, b1.getNewEndLine());
        assertNull(b1.getDeletedText());
    }

    @Test
    @DisplayName("픽스처 turn_changes.replay — isReplay=true, actions 빈 배열, 확정 상태로 파싱")
    void parse_replayFixture_readOnly() throws IOException {
        Map<String, Object> data = loadFixtureData("checkpoint.turn_changes.replay.s2c.json");

        TurnReview review = TurnReviewParser.parse(data);

        assertNotNull(review);
        assertTrue(review.isReplay());
        assertTrue(review.isFinalized());
        // 히스토리 재전달은 결정 불가 — actions 빈 배열이라 footer에 버튼이 생기지 않는다.
        assertTrue(review.getActions().isEmpty());
        assertFalse(review.allows("accept"));
        assertFalse(review.allows("reject"));
        // 과거 turn 재구축에 필요한 파일/diff 데이터는 그대로 실려 온다.
        assertEquals(1, review.getFiles().size());
        assertNotNull(review.getFiles().get(0).getChangeBlocks());
    }

    @Test
    @DisplayName("구버전 페이로드(구조화 필드 없음) — legacy 파싱 결과 보존 + 구조화 필드 null")
    void parse_legacyPayload_unchanged() {
        Map<String, Object> file = new HashMap<>();
        file.put("path", "/ws/legacy.py");
        file.put("operation", "modify");
        file.put("additions", 1);
        file.put("deletions", 1);
        file.put("diffText", "@@ -1 +1 @@\n-a\n+b");
        file.put("originalContent", "a");
        file.put("originalTruncated", false);

        Map<String, Object> data = new HashMap<>();
        data.put("workspaceId", "ws-1");
        data.put("chatId", "chat-1");
        data.put("turnId", "turn-legacy");
        data.put("status", "PENDING_DECISION");
        data.put("isFinalized", false);
        data.put("files", java.util.Arrays.asList(file));
        data.put("actions", java.util.Arrays.asList("accept", "reject"));

        TurnReview review = TurnReviewParser.parse(data);

        assertNotNull(review);
        assertFalse(review.isReplay());  // isReplay 미존재 → false
        TurnFileChange f = review.getFiles().get(0);
        assertEquals("@@ -1 +1 @@\n-a\n+b", f.getDiffText());
        assertNull(f.getChangeBlocks());
        assertNull(f.getBaselineText());
        assertNull(f.getBaselineRef());
        assertNull(f.getBaseVersion());
        // openable 미명시 기본값 true 유지
        assertTrue(f.isOpenable());
    }

    @Test
    @DisplayName("turnId 없는 페이로드 — 의미 없는 review로 간주하고 null")
    void parse_withoutTurnId_returnsNull() {
        Map<String, Object> data = new HashMap<>();
        data.put("workspaceId", "ws-1");
        data.put("status", "PENDING_DECISION");
        assertNull(TurnReviewParser.parse(data));
        assertNull(TurnReviewParser.parse(null));
    }
}
