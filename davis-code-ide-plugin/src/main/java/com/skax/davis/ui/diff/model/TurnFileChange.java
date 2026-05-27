package com.skax.davis.ui.diff.model;

/**
 * Diff Engine V2 (DC-603): 턴 단위 TurnReview에 포함되는 파일 단위 변경 정보.
 *
 * <p>V1의 {@link FileDiffInfo}와 달리 hunk 구조를 노출하지 않는다.
 * IDE는 diffText (unified diff text)를 preview로 표시하기만 하고,
 * file/hunk 단위 결정 UI는 제공하지 않는다.</p>
 *
 * <p>rpc-contract §3.1 참조.</p>
 */
public class TurnFileChange {

    private String path;
    /** "create" | "modify" | "delete" — rpc-contract §2.3 */
    private String operation;
    private int additions;
    private int deletions;
    /** @deprecated unified diff text. 패널에서는 더 이상 표시하지 않고 inline diff로 대체된다. */
    @Deprecated
    private String diffText;
    private boolean openable;
    /** ACCEPT_CONFLICT / RESTORE_CONFLICT 시 사유 (예: "current_hash != expected_current_hash") */
    private String conflictReason;
    /** turn 시작 시점 원본 텍스트 (V2 후속). IDE 에디터 inline diff 렌더링에 사용. */
    private String originalContent;
    /** 원본이 크기 한도(256KiB)를 넘어 잘렸으면 true. */
    private boolean originalTruncated;
    /** DC-614.c: V2 Direct Write 결과 (변경 후 컨텐츠, UTF-8). 외부 IDE 자체 diff view 렌더링에 사용. delete 시 null. */
    private String afterContent;
    /** DC-614.c: afterContent의 SHA256 hex digest (무결성 검증용). */
    private String afterHash;
    /** DC-614.c: afterContent가 크기 한도(256KiB)를 넘어 잘렸으면 true. */
    private boolean afterTruncated;
    /** DC-614.c: 외부 IDE가 후속 applyProposedDiff 호출 시 참조하는 안정적 diff 식별자 (turn_id+path 기반). */
    private String diffId;

    public TurnFileChange() {}

    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }

    public String getOperation() { return operation; }
    public void setOperation(String operation) { this.operation = operation; }

    public int getAdditions() { return additions; }
    public void setAdditions(int additions) { this.additions = additions; }

    public int getDeletions() { return deletions; }
    public void setDeletions(int deletions) { this.deletions = deletions; }

    public String getDiffText() { return diffText; }
    public void setDiffText(String diffText) { this.diffText = diffText; }

    public String getOriginalContent() { return originalContent; }
    public void setOriginalContent(String originalContent) { this.originalContent = originalContent; }

    public boolean isOriginalTruncated() { return originalTruncated; }
    public void setOriginalTruncated(boolean originalTruncated) { this.originalTruncated = originalTruncated; }

    public boolean isOpenable() { return openable; }
    public void setOpenable(boolean openable) { this.openable = openable; }

    public String getConflictReason() { return conflictReason; }
    public void setConflictReason(String conflictReason) { this.conflictReason = conflictReason; }

    // DC-614.c: 외부 IDE reviewMode='external' 지원 필드들
    public String getAfterContent() { return afterContent; }
    public void setAfterContent(String afterContent) { this.afterContent = afterContent; }

    public String getAfterHash() { return afterHash; }
    public void setAfterHash(String afterHash) { this.afterHash = afterHash; }

    public boolean isAfterTruncated() { return afterTruncated; }
    public void setAfterTruncated(boolean afterTruncated) { this.afterTruncated = afterTruncated; }

    public String getDiffId() { return diffId; }
    public void setDiffId(String diffId) { this.diffId = diffId; }
}
