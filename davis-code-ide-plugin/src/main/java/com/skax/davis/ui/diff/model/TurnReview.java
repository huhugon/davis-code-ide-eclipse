package com.skax.davis.ui.diff.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Diff Engine V2 (DC-603): Runtime → IDE로 전달되는 턴 단위 변경 요약.
 *
 * <p>V2에서 Runtime은 디스크에 직접 쓰고 IDE는 Turn Review Surface 역할만 한다.
 * IDE는 이 payload를 받아 파일 목록 + diff preview + footer turn-level 버튼
 * (Accept / Reject / Accept current / Mark resolved)을 렌더링한다.</p>
 *
 * <p>rpc-contract §3.1 참조.</p>
 */
public class TurnReview {

    private String workspaceId;
    private String chatId;
    private String turnId;
    /** 런타임이 turn_changes envelope에 실어 보낸 그 턴의 streamId. 박스를 정확한 턴에 앵커한다. */
    private String streamId;
    /**
     * DC-1072: 런타임 turn_changes.data.chatTurnId (= turn_start.turnId, DC-823 채팅 턴 uuid).
     * HIL interrupt/resume으로 한 턴이 여러 streamId로 쪼개져도 불변이므로 streamId보다 우선하는
     * 위치 앵커. RPC(decide/reject/open)에는 여전히 {@link #turnId}를 쓴다.
     */
    private String chatTurnId;
    /** rpc-contract §2.1의 TurnTransaction 상태 enum 값 (예: PENDING_DECISION) */
    private String status;
    private int totalFiles;
    private int totalAdditions;
    private int totalDeletions;
    private List<TurnFileChange> files = new ArrayList<>();
    /** 현재 상태에서 사용자에게 허용되는 action 목록 (rpc-contract §4) */
    private List<String> actions = new ArrayList<>();
    /** Accept 후 Shadow Git commit SHA (status=ACCEPTED일 때만) */
    private String commitSha;
    /** "normal" | "accept_current" | "manual" — rpc-contract §2.4 */
    private String resolution;
    /** True이면 결정이 즉시 확정되어 turn 종료 (ACCEPTED/REJECTED 시 즉시 set). */
    private boolean isFinalized;
    /**
     * 채팅 히스토리 재전달 여부 (envelope-level). 재시작 후 과거 turn의 turn_changes가
     * 히스토리에서 다시 내려올 때 true — actions는 빈 배열, isFinalized=true로 온다.
     * 소비 측은 status가 아니라 이 플래그로 분기해 read-only(캐시 재구축 + 표시 전용)로 처리한다.
     */
    private boolean isReplay;
    /** 사용자가 Accept/Reject toggle한 횟수 (UI 안내용). */
    private int decisionCount;
    /** 변경사항 검증 상태 (ADR-037): verified | unverified | not_required */
    private VerificationInfo verification;

    public TurnReview() {}

    /**
     * 변경사항 검증 정보. "검증됨" / "미검증" 배지 표시용.
     */
    public static class VerificationInfo {
        private String status;  // "verified" | "unverified" | "not_required"
        private String reason;  // unverified 사유 (null 가능)
        private java.util.List<String> commands;  // 관측된 검증 커맨드
        private String basis;   // 분류 근거 (null 가능)

        public VerificationInfo() {}

        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }

        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }

        public java.util.List<String> getCommands() { return commands; }
        public void setCommands(java.util.List<String> commands) {
            this.commands = commands != null ? commands : new ArrayList<>();
        }

        public String getBasis() { return basis; }
        public void setBasis(String basis) { this.basis = basis; }
    }

    public String getWorkspaceId() { return workspaceId; }
    public void setWorkspaceId(String workspaceId) { this.workspaceId = workspaceId; }

    public String getChatId() { return chatId; }
    public void setChatId(String chatId) { this.chatId = chatId; }

    public String getTurnId() { return turnId; }
    public void setTurnId(String turnId) { this.turnId = turnId; }

    public String getStreamId() { return streamId; }
    public void setStreamId(String streamId) { this.streamId = streamId; }

    public String getChatTurnId() { return chatTurnId; }
    public void setChatTurnId(String chatTurnId) { this.chatTurnId = chatTurnId; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public int getTotalFiles() { return totalFiles; }
    public void setTotalFiles(int totalFiles) { this.totalFiles = totalFiles; }

    public int getTotalAdditions() { return totalAdditions; }
    public void setTotalAdditions(int totalAdditions) { this.totalAdditions = totalAdditions; }

    public int getTotalDeletions() { return totalDeletions; }
    public void setTotalDeletions(int totalDeletions) { this.totalDeletions = totalDeletions; }

    public List<TurnFileChange> getFiles() { return files; }
    public void setFiles(List<TurnFileChange> files) {
        this.files = files != null ? files : new ArrayList<>();
    }

    public List<String> getActions() { return actions; }
    public void setActions(List<String> actions) {
        this.actions = actions != null ? actions : new ArrayList<>();
    }

    public String getCommitSha() { return commitSha; }
    public void setCommitSha(String commitSha) { this.commitSha = commitSha; }

    public String getResolution() { return resolution; }
    public void setResolution(String resolution) { this.resolution = resolution; }

    // JS 렌더러가 review.isFinalized로 분기하므로 직렬화 키를 wire 이름 그대로 고정한다
    // (is-getter 기본 규칙으로는 "finalized"로 직렬화되어 JS에서 항상 undefined로 읽힘 — DC-1388).
    @com.fasterxml.jackson.annotation.JsonProperty("isFinalized")
    public boolean isFinalized() { return isFinalized; }
    public void setFinalized(boolean finalized) { this.isFinalized = finalized; }

    // JS 렌더러가 review.isReplay로 분기하므로 직렬화 키를 wire 이름 그대로 고정한다
    // (is-getter 기본 규칙으로는 "replay"로 직렬화되어 JS에서 안 보인다 — DC-1388과 동일 클래스 버그).
    @com.fasterxml.jackson.annotation.JsonProperty("isReplay")
    public boolean isReplay() { return isReplay; }
    public void setReplay(boolean replay) { this.isReplay = replay; }

    public int getDecisionCount() { return decisionCount; }
    public void setDecisionCount(int decisionCount) { this.decisionCount = decisionCount; }

    public VerificationInfo getVerification() { return verification; }
    public void setVerification(VerificationInfo verification) { this.verification = verification; }

    /**
     * @deprecated ADR-0002 — ACCEPTED/REJECTED는 즉시 확정되므로 이 상태는 발생하지 않음.
     * 레거시 호환성을 위해 보존.
     */
    public boolean isProvisional() {
        return !isFinalized && ("ACCEPTED".equals(status) || "REJECTED".equals(status));
    }

    /**
     * 주어진 action이 현재 상태에서 허용되는지 검사 (rpc-contract §4 매트릭스 클라이언트 측 가드).
     */
    public boolean allows(String action) {
        if (action == null || actions == null) return false;
        return actions.contains(action);
    }

    /**
     * 종료 상태인지 (ACCEPTED / REJECTED / RESOLVED_MANUALLY).
     */
    public boolean isTerminal() {
        return "ACCEPTED".equals(status)
            || "USER_ACKED".equals(status)
            || "REJECTED".equals(status)
            || "RESOLVED_MANUALLY".equals(status);
    }

    public boolean isPendingDecision() {
        // ADR-0002: PENDING_USER_ACK는 신규 모델, PENDING_DECISION은 legacy 호환.
        return "PENDING_DECISION".equals(status) || "PENDING_USER_ACK".equals(status);
    }

    /**
     * ADR-0002 — 마지막 turn (사용자 ACK 대기 중) 여부.
     * 마지막 turn에만 prominent accept/reject 버튼 노출.
     */
    public boolean isPendingUserAck() {
        return "PENDING_USER_ACK".equals(status);
    }

    /**
     * ADR-0002 — 사용자가 명시적으로 ACK한 상태.
     */
    public boolean isUserAcked() {
        return "USER_ACKED".equals(status);
    }

    public boolean isConflict() {
        return "ACCEPT_CONFLICT".equals(status)
            || "RESTORE_CONFLICT".equals(status);
    }

    public boolean isManualResolutionPending() {
        return "MANUAL_RESOLUTION_PENDING".equals(status);
    }

    /** Unmodifiable view of {@link #files} for safe iteration. */
    public List<TurnFileChange> getFilesUnmodifiable() {
        return Collections.unmodifiableList(files);
    }
}
