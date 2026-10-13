package com.skax.davis.ui.diff.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 표시 전용 hunk (ADR-038 §1) — 결정 상태를 갖지 않는 렌더링/네비게이션 데이터.
 */
public class HunkInfo {
    private String id;
    private HunkHeaderInfo header;
    private List<ChangeInfo> changes = new ArrayList<>();

    public HunkInfo() {}

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public HunkHeaderInfo getHeader() {
        return header;
    }

    public void setHeader(HunkHeaderInfo header) {
        this.header = header;
    }

    public List<ChangeInfo> getChanges() {
        return changes;
    }

    public void setChanges(List<ChangeInfo> changes) {
        this.changes = changes;
    }
}
