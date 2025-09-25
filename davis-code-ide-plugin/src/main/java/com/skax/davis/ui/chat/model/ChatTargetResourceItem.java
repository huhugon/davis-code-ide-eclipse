package com.skax.davis.ui.chat.model;

import org.eclipse.core.resources.IProject;

/**
 * Chat target resource item for managing resources that can be sent to chat
 */
public class ChatTargetResourceItem {

    public enum ResourceType {
        FILE, DIRECTORY
    }

    private String name;
    private String relativePath;
    private String absolutePath;
    private IProject project;
    private ResourceType type;
    private Integer selectionStart;
    private Integer selectionEnd;

    public ChatTargetResourceItem() {
    }

    public ChatTargetResourceItem(String name, String relativePath, String absolutePath,
                                 IProject project, ResourceType type) {
        this.name = name;
        this.relativePath = relativePath;
        this.absolutePath = absolutePath;
        this.project = project;
        this.type = type;
    }

    public ChatTargetResourceItem(String name, String relativePath, String absolutePath,
                                 IProject project, ResourceType type, Integer selectionStart, Integer selectionEnd) {
        this.name = name;
        this.relativePath = relativePath;
        this.absolutePath = absolutePath;
        this.project = project;
        this.type = type;
        this.selectionStart = selectionStart;
        this.selectionEnd = selectionEnd;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public String getAbsolutePath() {
        return absolutePath;
    }

    public void setAbsolutePath(String absolutePath) {
        this.absolutePath = absolutePath;
    }

    public IProject getProject() {
        return project;
    }

    public void setProject(IProject project) {
        this.project = project;
    }

    public ResourceType getType() {
        return type;
    }

    public void setType(ResourceType type) {
        this.type = type;
    }

    public Integer getSelectionStart() {
        return selectionStart;
    }

    public void setSelectionStart(Integer selectionStart) {
        this.selectionStart = selectionStart;
    }

    public Integer getSelectionEnd() {
        return selectionEnd;
    }

    public void setSelectionEnd(Integer selectionEnd) {
        this.selectionEnd = selectionEnd;
    }

    public boolean hasSelection() {
        return selectionStart != null && selectionEnd != null;
    }

    public String getDisplayName() {
        if (project != null) {
            return String.format("[%s] %s", project.getName(), relativePath);
        }
        return relativePath != null ? relativePath : name;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;

        ChatTargetResourceItem that = (ChatTargetResourceItem) obj;
        return absolutePath != null ? absolutePath.equals(that.absolutePath) : that.absolutePath == null;
    }

    @Override
    public int hashCode() {
        return absolutePath != null ? absolutePath.hashCode() : 0;
    }

    @Override
    public String toString() {
        return "ChatTargetResourceItem{" +
                "name='" + name + '\'' +
                ", relativePath='" + relativePath + '\'' +
                ", absolutePath='" + absolutePath + '\'' +
                ", project=" + (project != null ? project.getName() : "null") +
                ", type=" + type +
                ", selectionStart=" + selectionStart +
                ", selectionEnd=" + selectionEnd +
                '}';
    }
}