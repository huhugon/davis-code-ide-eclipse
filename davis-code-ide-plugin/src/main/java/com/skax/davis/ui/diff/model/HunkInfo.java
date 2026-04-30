package com.skax.davis.ui.diff.model;

import java.util.ArrayList;
import java.util.List;

public class HunkInfo {
    private String id;
    private HunkHeaderInfo header;
    private List<ChangeInfo> changes = new ArrayList<>();
    private String status = "pending"; // "pending" | "accepted" | "rejected"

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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
