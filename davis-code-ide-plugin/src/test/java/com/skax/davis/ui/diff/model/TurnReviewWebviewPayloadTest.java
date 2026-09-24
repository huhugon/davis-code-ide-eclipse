package com.skax.davis.ui.diff.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 변경사항 박스(webview) JSON 직렬화 계약 — 구조화 리뷰 페이로드의 대용량 필드 제외 검증.
 *
 * <p>TurnReview는 {@code DiffController.renderTurnReviewPanel}에서 Jackson으로 직렬화되어
 * {@code browser.execute("renderTurnReview(...)")}로 주입된다. 패널은 파일 목록/통계만
 * 사용하므로, 구조화 필드(baseline/modified 전문, changeBlocks 등)는 @JsonIgnore로
 * 제외되어야 한다 — execute 페이로드 비대화와 JS 문자열 line terminator(U+2028/U+2029)
 * 노출을 함께 차단하는 계약이다.</p>
 */
class TurnReviewWebviewPayloadTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    @DisplayName("구조화 필드는 webview JSON에서 제외되고 패널용 legacy 키는 유지")
    void structuredFields_excludedFromWebviewJson() throws Exception {
        TurnFileChange file = new TurnFileChange();
        file.setPath("/ws/main.py");
        file.setOperation("modify");
        file.setAdditions(1);
        file.setDeletions(1);
        file.setDiffText("@@ -2 +2 @@\n-    pass\n+    print('Hello')");
        // 대용량 전문 — JS line terminator(U+2028)가 섞여도 execute 페이로드로 나가면 안 된다.
        // (Java 소스에 U+2028 리터럴/유니코드 escape를 쓰면 lexer가 줄바꿈 처리하므로 char 조립으로 우회)
        String lineSeparator2028 = String.valueOf((char) 0x2028);
        file.setBaselineText("def main():" + lineSeparator2028 + "    pass");
        file.setModifiedText("def main():\n    print('Hello')");
        file.setBaselineRef("ref-baseline");
        file.setModifiedRef("ref-modified");
        // legacy 전문 필드도 동일 정책 — 최대 256KiB 파일 전문이 execute 페이로드로 나가면 안 된다.
        file.setOriginalContent("def main():" + lineSeparator2028 + "    pass");
        file.setAfterContent("def main():" + lineSeparator2028 + "    print('Hello')");
        TurnFileChange.BaseVersion bv = new TurnFileChange.BaseVersion();
        bv.setHash("hash");
        bv.setEncoding("utf-8");
        bv.setEol("\n");
        file.setBaseVersion(bv);
        TurnChangeBlock block = new TurnChangeBlock();
        block.setKind(TurnChangeBlock.KIND_REPLACE);
        block.setDeletedText("    pass");
        file.setChangeBlocks(Arrays.asList(block));

        TurnReview review = new TurnReview();
        review.setTurnId("turn-1");
        review.setStatus("PENDING_DECISION");
        review.setFiles(Arrays.asList(file));

        JsonNode json = MAPPER.readTree(MAPPER.writeValueAsString(review));
        JsonNode fileJson = json.get("files").get(0);

        // 패널이 쓰는 키는 유지
        assertEquals("/ws/main.py", fileJson.get("path").asText());
        assertEquals("modify", fileJson.get("operation").asText());
        assertTrue(fileJson.has("diffText"));

        // 구조화 필드는 제외 (@JsonIgnore 계약)
        assertFalse(fileJson.has("baselineText"), "baseline 전문은 webview JSON에 실리면 안 됨");
        assertFalse(fileJson.has("modifiedText"), "modified 전문은 webview JSON에 실리면 안 됨");
        assertFalse(fileJson.has("baselineRef"));
        assertFalse(fileJson.has("modifiedRef"));
        assertFalse(fileJson.has("baseVersion"));
        assertFalse(fileJson.has("changeBlocks"));

        // legacy 전문 필드도 동일 정책으로 제외 (패널 JS는 사용하지 않음)
        assertFalse(fileJson.has("originalContent"), "original 전문은 webview JSON에 실리면 안 됨");
        assertFalse(fileJson.has("afterContent"), "after 전문은 webview JSON에 실리면 안 됨");

        // U+2028이 JSON 문자열 어디에도 나가지 않아야 한다.
        assertFalse(MAPPER.writeValueAsString(review).contains(lineSeparator2028));
    }

    @Test
    @DisplayName("isReplay 플래그 — 모델 왕복 보존 (소비 분기 기준값)")
    void isReplay_roundTrip() {
        TurnReview review = new TurnReview();
        review.setTurnId("turn-1");
        assertFalse(review.isReplay());
        review.setReplay(true);
        assertTrue(review.isReplay());
    }

    @Test
    @DisplayName("isFinalized가 JSON 키 그대로 실린다 (DC-1388, JS finalized 분기 계약)")
    void isFinalized_serializedWithExactKey() throws Exception {
        TurnReview review = new TurnReview();
        review.setTurnId("turn-1");
        review.setStatus("ACCEPTED");
        review.setFinalized(true);

        JsonNode json = MAPPER.readTree(MAPPER.writeValueAsString(review));

        assertTrue(json.has("isFinalized"), "직렬화 JSON에 isFinalized 키가 있어야 함");
        assertTrue(json.get("isFinalized").asBoolean());
        assertFalse(json.has("finalized"), "is-getter 기본 키(finalized)로 새면 JS 분기가 깨진다");
    }

    @Test
    @DisplayName("isReplay가 JSON 키 그대로 실린다 (DC-1388, JS isReplay 분기 계약)")
    void isReplay_serializedWithExactKey() throws Exception {
        TurnReview review = new TurnReview();
        review.setTurnId("turn-1");
        review.setStatus("PENDING_DECISION");
        review.setReplay(true);

        JsonNode json = MAPPER.readTree(MAPPER.writeValueAsString(review));

        assertTrue(json.has("isReplay"), "직렬화 JSON에 isReplay 키가 있어야 함");
        assertTrue(json.get("isReplay").asBoolean());
        assertFalse(json.has("replay"), "is-getter 기본 키(replay)로 새면 JS 분기가 깨진다");
    }
    @Test
    void backupFailureIsSeparateFromRetainedChanges() throws Exception {
        TurnReview review = new TurnReview();
        review.setStatus("ACCEPTED");
        review.setFinalized(true);
        review.setBackupError(true);
        JsonNode json = MAPPER.readTree(MAPPER.writeValueAsString(review));
        assertTrue(json.get("backupError").asBoolean());
        assertTrue(json.get("isFinalized").asBoolean());
        assertTrue("ACCEPTED".equals(json.get("status").asText()));
    }
}
