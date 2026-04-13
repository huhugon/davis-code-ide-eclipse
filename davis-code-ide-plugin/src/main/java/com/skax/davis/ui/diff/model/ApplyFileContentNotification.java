package com.skax.davis.ui.diff.model;

public class ApplyFileContentNotification {
    private String filePath;
    private String patchedContent;
    private String operation; // "create" | "modify" | "delete" | "rename"

    public ApplyFileContentNotification() {}

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public String getPatchedContent() {
        return patchedContent;
    }

    public void setPatchedContent(String patchedContent) {
        this.patchedContent = patchedContent;
    }

    public String getOperation() {
        return operation;
    }

    public void setOperation(String operation) {
        this.operation = operation;
    }
}
