package com.skax.davis.ui.diff.model;

/**
 * ADR-0002 — chat/list_checkpoints 응답의 단일 checkpoint 엔트리.
 *
 * <p>Runtime의 shadow git log에서 ``lifecycle:post`` commit 1건을 표현한다.
 * IDE는 이 정보를 이전 turn 옆에 작은 rollback 아이콘 형태로 노출하며 클릭 시
 * chat/rewind를 호출한다.</p>
 */
public class CheckpointInfo {

    private String turnId;
    private String shadowCommitPre;
    private String shadowCommitPost;
    private String ts;
    private String userMessagePreview;

    public CheckpointInfo() {}

    public String getTurnId() { return turnId; }
    public void setTurnId(String turnId) { this.turnId = turnId; }

    public String getShadowCommitPre() { return shadowCommitPre; }
    public void setShadowCommitPre(String shadowCommitPre) { this.shadowCommitPre = shadowCommitPre; }

    public String getShadowCommitPost() { return shadowCommitPost; }
    public void setShadowCommitPost(String shadowCommitPost) { this.shadowCommitPost = shadowCommitPost; }

    public String getTs() { return ts; }
    public void setTs(String ts) { this.ts = ts; }

    public String getUserMessagePreview() { return userMessagePreview; }
    public void setUserMessagePreview(String userMessagePreview) { this.userMessagePreview = userMessagePreview; }
}
