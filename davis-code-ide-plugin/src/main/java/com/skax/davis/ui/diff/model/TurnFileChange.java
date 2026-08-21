package com.skax.davis.ui.diff.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;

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

    // ── 구조화 리뷰 페이로드 (legacy 필드와 additive 병행 수신) ──
    // 웹뷰 패널 JSON(renderTurnReview)에는 필요 없는 대용량 필드들이라 @JsonIgnore로 제외한다
    // — browser.execute 페이로드 비대화와 JS 문자열 삽입 escape 노출을 함께 차단.

    /** 편집 기준 시점 원본 버전 정보 (hash/encoding/eol). */
    private BaseVersion baseVersion;
    /** baseline 전문 (inline 전송 시). ref 전송이면 null — {@link #baselineRef} 참조. */
    private String baselineText;
    /** baseline ref 마커 (대용량 시 turn_fetch_content로 해석). */
    private String baselineRef;
    /** modified 전문 (inline 전송 시). ref 전송이면 null — {@link #modifiedRef} 참조. */
    private String modifiedText;
    /** modified ref 마커 (대용량 시 turn_fetch_content로 해석). */
    private String modifiedRef;
    /** 변경 블록 목록. 있으면 diffText 재파싱 없이 직접 소비한다. 없으면 legacy 경로 폴백. */
    private List<TurnChangeBlock> changeBlocks;

    public TurnFileChange() {}

    /**
     * 구조화 리뷰 페이로드의 baseVersion — 편집 기준 시점 원본의 식별 정보.
     */
    public static class BaseVersion {
        private String hash;      // baseline 전문의 SHA256 hex digest
        private String encoding;  // 예: "utf-8"
        private String eol;       // 예: "\n" | "\r\n"

        public BaseVersion() {}

        public String getHash() { return hash; }
        public void setHash(String hash) { this.hash = hash; }

        public String getEncoding() { return encoding; }
        public void setEncoding(String encoding) { this.encoding = encoding; }

        public String getEol() { return eol; }
        public void setEol(String eol) { this.eol = eol; }
    }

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

    // 전문(full content) 필드는 웹뷰 패널 JSON에서 제외한다 — 패널 JS는 파일 목록/통계만
    // 사용하므로 browser.execute 페이로드 비대화와 U+2028/U+2029 JS 주입 노출을 차단.
    // (구조화 필드의 @JsonIgnore 정책과 동일. diffText는 변경분 크기라 기존대로 유지.)
    @JsonIgnore
    public String getOriginalContent() { return originalContent; }
    public void setOriginalContent(String originalContent) { this.originalContent = originalContent; }

    public boolean isOriginalTruncated() { return originalTruncated; }
    public void setOriginalTruncated(boolean originalTruncated) { this.originalTruncated = originalTruncated; }

    public boolean isOpenable() { return openable; }
    public void setOpenable(boolean openable) { this.openable = openable; }

    public String getConflictReason() { return conflictReason; }
    public void setConflictReason(String conflictReason) { this.conflictReason = conflictReason; }

    // DC-614.c: 외부 IDE reviewMode='external' 지원 필드들 (전문은 웹뷰 JSON 제외 — 위 주석 참조)
    @JsonIgnore
    public String getAfterContent() { return afterContent; }
    public void setAfterContent(String afterContent) { this.afterContent = afterContent; }

    public String getAfterHash() { return afterHash; }
    public void setAfterHash(String afterHash) { this.afterHash = afterHash; }

    public boolean isAfterTruncated() { return afterTruncated; }
    public void setAfterTruncated(boolean afterTruncated) { this.afterTruncated = afterTruncated; }

    public String getDiffId() { return diffId; }
    public void setDiffId(String diffId) { this.diffId = diffId; }

    // 구조화 리뷰 페이로드 필드들 — 웹뷰 패널 JSON 제외 (@JsonIgnore)

    @JsonIgnore
    public BaseVersion getBaseVersion() { return baseVersion; }
    public void setBaseVersion(BaseVersion baseVersion) { this.baseVersion = baseVersion; }

    @JsonIgnore
    public String getBaselineText() { return baselineText; }
    public void setBaselineText(String baselineText) { this.baselineText = baselineText; }

    @JsonIgnore
    public String getBaselineRef() { return baselineRef; }
    public void setBaselineRef(String baselineRef) { this.baselineRef = baselineRef; }

    @JsonIgnore
    public String getModifiedText() { return modifiedText; }
    public void setModifiedText(String modifiedText) { this.modifiedText = modifiedText; }

    @JsonIgnore
    public String getModifiedRef() { return modifiedRef; }
    public void setModifiedRef(String modifiedRef) { this.modifiedRef = modifiedRef; }

    @JsonIgnore
    public List<TurnChangeBlock> getChangeBlocks() { return changeBlocks; }
    public void setChangeBlocks(List<TurnChangeBlock> changeBlocks) { this.changeBlocks = changeBlocks; }
}
