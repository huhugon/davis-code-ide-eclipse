package com.skax.davis.ui.diff.model;

public class ChangeInfo {
    private String type;           // "context" | "insert" | "delete"
    private String content;
    private Integer oldLineNumber;
    private Integer newLineNumber;

    public ChangeInfo() {}

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Integer getOldLineNumber() {
        return oldLineNumber;
    }

    public void setOldLineNumber(Integer oldLineNumber) {
        this.oldLineNumber = oldLineNumber;
    }

    public Integer getNewLineNumber() {
        return newLineNumber;
    }

    public void setNewLineNumber(Integer newLineNumber) {
        this.newLineNumber = newLineNumber;
    }
}
