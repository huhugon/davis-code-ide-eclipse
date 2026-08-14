package com.skax.davis.ui.chat.editor.v2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.diff.model.TurnChangeBlock;
import com.skax.davis.ui.diff.model.TurnFileChange;

/**
 * DC-1543: 삭제 전용 hunk의 anchor가 파일 맨 위(위젯 라인 0)일 때 spacingLineFor가 앞 줄을
 * 확보 못해 삭제 블록이 화면 밖으로 그려지던 버그. TurnInlineDiffManager는 OSGi 로거 때문에
 * 순수 JUnit에서 클래스 로딩이 안 돼(함정 #11) 앵커 로직만 DeleteHunkAnchorCalculator로 분리해 테스트.
 */
class TurnInlineDiffManagerDeleteAnchorTest {

    private static TurnChangeBlock deleteBlock(int oldStart, int oldEnd,
                                                int newStart, int newEnd, String deletedText) {
        TurnChangeBlock b = new TurnChangeBlock();
        b.setKind(TurnChangeBlock.KIND_DELETE);
        b.setOldStartLine(oldStart);
        b.setOldEndLine(oldEnd);
        b.setNewStartLine(newStart);
        b.setNewEndLine(newEnd);
        b.setDeletedText(deletedText);
        return b;
    }

    private static TurnFileChange fileWith(TurnChangeBlock block) {
        TurnFileChange f = new TurnFileChange();
        f.setPath("/ws/BookController.java");
        f.setChangeBlocks(Arrays.asList(block));
        return f;
    }

    @Test
    @DisplayName("파일 맨 위 4줄 Javadoc 삭제(재현 스크린샷) → header.newStart=0, anchor=0")
    void topOfFileJavadocDeletion_anchorsAtWidgetLineZero() {
        // 재현: 원래 파일 1~4행이 "/** 생성일... 생성자... */" Javadoc, 5행이 package 선언.
        // AI가 1~4행을 통째로 삭제 → package 선언이 새 1행(0-based 0)이 됨.
        TurnFileChange file = fileWith(deleteBlock(
            1, 4, 1, 0,
            "/**\n * 생성일: 2025-01-01\n * 생성자: dev-xyz-online\n */"));

        List<HunkInfo> hunks = StructuredChangeMapper.toHunks(file);
        assertEquals(1, hunks.size());
        HunkInfo hunk = hunks.get(0);

        // delete-only 규약: header.newStart는 "직전 라인"(1-based) 표기. 파일 맨 위 삭제는
        // 직전 라인이 없으므로 0.
        assertEquals(0, hunk.getHeader().getNewStart());
        assertEquals(0, hunk.getHeader().getNewCount());

        int anchor = DeleteHunkAnchorCalculator.findPostDeleteModelLine(hunk);
        assertEquals(0, anchor, "DC-1543: 파일 맨 위 삭제 hunk의 anchor(0-based model line)는 0이어야 함");
    }

    @Test
    @DisplayName("anchor=0(파일 맨 위)이면 spacingLineFor로는 앞선 라인을 확보할 수 없다 — 버그의 근본 원인")
    void spacingLineFor_cannotReserveAboveWidgetLineZero() {
        int spacingLine = DeleteHunkAnchorCalculator.spacingLineFor(0);
        assertFalse(spacingLine < 0,
            "spacingLineFor(0)은 앞선 라인을 반환하지 못한다(0==anchor) — 이래서 anchor=0은 "
                + "spacingLineFor를 쓰면 안 되고 needsTopMarginPush 경로로 가야 한다");
    }

    @Test
    @DisplayName("[수정 확인] anchor=0은 needsTopMarginPush=true — top margin 경로로 라우팅된다")
    void deleteOnlyHunkAtFileTop_routesToTopMarginPush() {
        TurnFileChange file = fileWith(deleteBlock(
            1, 4, 1, 0,
            "/**\n * 생성일: 2025-01-01\n * 생성자: dev-xyz-online\n */"));
        HunkInfo hunk = StructuredChangeMapper.toHunks(file).get(0);
        int anchor = DeleteHunkAnchorCalculator.findPostDeleteModelLine(hunk); // 0

        assertTrue(DeleteHunkAnchorCalculator.needsTopMarginPush(anchor),
            "DC-1543 수정: anchor=" + anchor + "(파일 맨 위)는 top margin 경로로 라우팅되어야 한다");
    }

    @Test
    @DisplayName("[대조군] 파일 중간(anchor>0) 삭제 전용 hunk는 기존 spacingLineFor 경로를 그대로 쓴다")
    void deleteOnlyHunkInMiddleOfFile_keepsSpacingProviderPath() {
        // StructuredChangeMapperTest의 기존 케이스와 동일 모양(중간 지점, oldStart=5).
        TurnFileChange file = fileWith(deleteBlock(5, 7, 5, 4, "a\nb\nc"));
        HunkInfo hunk = StructuredChangeMapper.toHunks(file).get(0);
        int anchor = DeleteHunkAnchorCalculator.findPostDeleteModelLine(hunk); // 3 (0-based)
        assertEquals(3, anchor);

        assertFalse(DeleteHunkAnchorCalculator.needsTopMarginPush(anchor),
            "파일 중간(anchor>0)은 top margin이 아니라 기존 spacingLineFor 경로를 써야 한다");

        int spacingLine = DeleteHunkAnchorCalculator.spacingLineFor(anchor);
        assertTrue(spacingLine < anchor,
            "파일 중간 hunk는 spacingLine(" + spacingLine + ") < anchor(" + anchor + ")가 성립해야 함");
    }
}
