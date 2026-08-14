package com.skax.davis.ui.chat.editor.v2;

import com.skax.davis.ui.diff.model.HunkInfo;

/**
 * 삭제 라인 렌더링 앵커 계산 (TurnInlineDiffManager에서 분리 — OSGi 로거 없이 단위 테스트 가능).
 */
public final class DeleteHunkAnchorCalculator {

    private DeleteHunkAnchorCalculator() {
    }

    /** delete-only hunk의 anchor(0-based model line). 파일 맨 위 삭제는 0. */
    public static int findPostDeleteModelLine(HunkInfo hunk) {
        if (hunk.getHeader() != null) {
            int start = hunk.getHeader().getNewStart();
            return Math.max(0, start - 1);
        }
        return -1;
    }

    /** 여백을 확보할 앞선 라인. anchor=0(파일 맨 위)이면 앞 줄이 없어 0으로 폴백 — DC-1543 원인. */
    public static int spacingLineFor(int anchorWidgetLine) {
        return anchorWidgetLine > 0 ? anchorWidgetLine - 1 : 0;
    }

    /** anchor=0(파일 맨 위)이면 spacingLineFor로 앞 줄을 못 잡으므로 top margin 경로로 우회해야 함. */
    public static boolean needsTopMarginPush(int anchorWidgetLine) {
        return anchorWidgetLine == 0;
    }
}
