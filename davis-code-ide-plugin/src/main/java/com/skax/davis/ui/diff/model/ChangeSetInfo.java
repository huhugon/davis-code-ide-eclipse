package com.skax.davis.ui.diff.model;

import java.util.ArrayList;
import java.util.List;

public class ChangeSetInfo {
    private String id;
    private String timestamp;
    private List<FileDiffInfo> files = new ArrayList<>();
    private int totalHunks;
    private int pendingHunks;

    public ChangeSetInfo() {}

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public List<FileDiffInfo> getFiles() {
        return files;
    }

    public void setFiles(List<FileDiffInfo> files) {
        this.files = files;
    }

    public int getTotalHunks() {
        return totalHunks;
    }

    public void setTotalHunks(int totalHunks) {
        this.totalHunks = totalHunks;
    }

    public int getPendingHunks() {
        return pendingHunks;
    }

    public void setPendingHunks(int pendingHunks) {
        this.pendingHunks = pendingHunks;
    }
}
