package com.skax.davis.ui.diff.model;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class FileDiffInfo {
    private String id;
    private String oldPath;
    private String newPath;
    private String path;
    private String operation; // "create" | "modify" | "delete" | "rename"
    private List<HunkInfo> hunks = new ArrayList<>();
    @JsonIgnore
    private transient String modifiedCode;  // diff_parse_result에서 전달된 수정 후 코드 (직렬화 제외 — browser.execute 크래시 방지)
    @JsonIgnore
    private transient String originalCode;  // diff_parse_result에서 전달된 원본 코드 (직렬화 제외 — browser.execute 크래시 방지)

    public FileDiffInfo() {}

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getOldPath() {
        return oldPath;
    }

    public void setOldPath(String oldPath) {
        this.oldPath = oldPath;
    }

    public String getNewPath() {
        return newPath;
    }

    public void setNewPath(String newPath) {
        this.newPath = newPath;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getOperation() {
        return operation;
    }

    public void setOperation(String operation) {
        this.operation = operation;
    }

    public List<HunkInfo> getHunks() {
        return hunks;
    }

    public void setHunks(List<HunkInfo> hunks) {
        this.hunks = hunks;
    }

    public String getModifiedCode() {
        return modifiedCode;
    }

    public void setModifiedCode(String modifiedCode) {
        this.modifiedCode = modifiedCode;
    }

    public String getOriginalCode() {
        return originalCode;
    }

    public void setOriginalCode(String originalCode) {
        this.originalCode = originalCode;
    }
}
