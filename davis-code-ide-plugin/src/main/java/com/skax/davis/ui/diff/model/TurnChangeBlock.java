package com.skax.davis.ui.diff.model;

/**
 * 구조화 리뷰 페이로드의 파일 단위 변경 블록.
 *
 * <p>Runtime이 turn_changes에 diffText(unified diff 텍스트)와 병행(additive)으로 실어 보내는
 * 구조화 필드로, IDE가 diff 텍스트를 재파싱하지 않고 변경 위치·삭제 원문을 직접 소비한다.</p>
 *
 * <p>라인 범위는 1-indexed inclusive. 빈 범위는 {@code endLine == startLine - 1}로 표현하며
 * 해당 위치 직전의 삽입/삭제 지점을 뜻한다 (unified diff의 라인 정의와 동일).</p>
 */
public class TurnChangeBlock {

    public static final String KIND_INSERT = "insert";
    public static final String KIND_DELETE = "delete";
    public static final String KIND_REPLACE = "replace";

    /** "insert" | "delete" | "replace" */
    private String kind;
    /** baseline(변경 전) 기준 시작 라인 (1-indexed). */
    private int oldStartLine;
    /** baseline(변경 전) 기준 끝 라인 (inclusive). 빈 범위면 startLine - 1. */
    private int oldEndLine;
    /** modified(변경 후) 기준 시작 라인 (1-indexed). */
    private int newStartLine;
    /** modified(변경 후) 기준 끝 라인 (inclusive). 빈 범위면 startLine - 1. */
    private int newEndLine;
    /** delete/replace 시 삭제된 원문 (없을 수 있음 — 없으면 baseline 전문에서 추출). */
    private String deletedText;

    public TurnChangeBlock() {}

    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }

    public int getOldStartLine() { return oldStartLine; }
    public void setOldStartLine(int oldStartLine) { this.oldStartLine = oldStartLine; }

    public int getOldEndLine() { return oldEndLine; }
    public void setOldEndLine(int oldEndLine) { this.oldEndLine = oldEndLine; }

    public int getNewStartLine() { return newStartLine; }
    public void setNewStartLine(int newStartLine) { this.newStartLine = newStartLine; }

    public int getNewEndLine() { return newEndLine; }
    public void setNewEndLine(int newEndLine) { this.newEndLine = newEndLine; }

    public String getDeletedText() { return deletedText; }
    public void setDeletedText(String deletedText) { this.deletedText = deletedText; }

    /** old 범위가 빈 범위(삽입 지점)인지. */
    public boolean isOldRangeEmpty() { return oldEndLine == oldStartLine - 1; }

    /** new 범위가 빈 범위(삭제 지점)인지. */
    public boolean isNewRangeEmpty() { return newEndLine == newStartLine - 1; }

    /** old 범위 라인 수 (빈 범위면 0). */
    public int getOldLineCount() { return Math.max(0, oldEndLine - oldStartLine + 1); }

    /** new 범위 라인 수 (빈 범위면 0). */
    public int getNewLineCount() { return Math.max(0, newEndLine - newStartLine + 1); }
}
