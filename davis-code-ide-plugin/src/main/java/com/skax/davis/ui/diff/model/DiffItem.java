package com.skax.davis.ui.diff.model;

import org.eclipse.core.resources.IFile;

/**
 * Model class representing a single file diff item
 */
public class DiffItem {
    private String displayPath;
    private String relativePath;
    private String absolutePath;
    private IFile file;
    private String originalContent;
    private String modifiedContent;
    private String charset;
    private boolean modified;
    private boolean fileExists;

    public DiffItem(String displayPath, IFile file, String originalContent, String modifiedContent, String charset) {
        this.displayPath = displayPath;
        this.file = file;
        this.originalContent = originalContent;
        this.modifiedContent = modifiedContent;
        this.charset = charset;
        this.modified = false;

        if (file != null) {
            this.fileExists = file.exists();
            this.absolutePath = file.getLocation() != null ? file.getLocation().toOSString() : "";
            this.relativePath = file.getProjectRelativePath().toOSString();
        } else {
            this.fileExists = false;
            this.absolutePath = displayPath;
            this.relativePath = displayPath;
        }
    }

    public String getDisplayPath() {
        return displayPath;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public String getAbsolutePath() {
        return absolutePath;
    }

    public String getFileName() {
        if (file != null) {
            return file.getName();
        }
        // Extract filename from display path
        int lastSlash = displayPath.lastIndexOf('/');
        if (lastSlash >= 0 && lastSlash < displayPath.length() - 1) {
            return displayPath.substring(lastSlash + 1);
        }
        return displayPath;
    }

    public IFile getFile() {
        return file;
    }

    public String getOriginalContent() {
        return originalContent;
    }

    public String getModifiedContent() {
        return modifiedContent;
    }

    public void setModifiedContent(String modifiedContent) {
        this.modifiedContent = modifiedContent;
        this.modified = !this.originalContent.equals(modifiedContent);
    }

    public String getCharset() {
        return charset;
    }

    public boolean isModified() {
        return modified;
    }

    public void setModified(boolean modified) {
        this.modified = modified;
    }

    public boolean isFileExists() {
        return fileExists;
    }

    public void setFileExists(boolean fileExists) {
        this.fileExists = fileExists;
    }
}
