package com.skax.davis.ui.diff.model;

import java.util.ArrayList;
import java.util.List;

/**
 * ADR-0002 — Runtime → IDE broadcast notification.
 *
 * <p>chat/rewind RPC 처리 후 Runtime이 같은 workspace 모든 세션에 broadcast한다.
 * 호출자 세션 본인도 수신하므로 IDE는 RPC 응답 + 본 notification 둘 다 처리한다.
 * notification은 idempotent하게 처리 (같은 target_turn_id 중복 수신 가능).</p>
 *
 * <p>files_restored는 절대 경로 목록 — 에디터/Project Explorer refresh 대상.</p>
 */
public class ChatRewoundNotification {

    private String workspaceId;
    private String chatId;
    private String targetTurnId;
    private String shadowCommit;
    private int rewoundMessageCount;
    private List<String> filesRestored = new ArrayList<>();
    private String ts;

    public ChatRewoundNotification() {}

    public String getWorkspaceId() { return workspaceId; }
    public void setWorkspaceId(String workspaceId) { this.workspaceId = workspaceId; }

    public String getChatId() { return chatId; }
    public void setChatId(String chatId) { this.chatId = chatId; }

    public String getTargetTurnId() { return targetTurnId; }
    public void setTargetTurnId(String targetTurnId) { this.targetTurnId = targetTurnId; }

    public String getShadowCommit() { return shadowCommit; }
    public void setShadowCommit(String shadowCommit) { this.shadowCommit = shadowCommit; }

    public int getRewoundMessageCount() { return rewoundMessageCount; }
    public void setRewoundMessageCount(int rewoundMessageCount) { this.rewoundMessageCount = rewoundMessageCount; }

    public List<String> getFilesRestored() { return filesRestored; }
    public void setFilesRestored(List<String> filesRestored) {
        this.filesRestored = filesRestored != null ? filesRestored : new ArrayList<>();
    }

    public String getTs() { return ts; }
    public void setTs(String ts) { this.ts = ts; }
}
