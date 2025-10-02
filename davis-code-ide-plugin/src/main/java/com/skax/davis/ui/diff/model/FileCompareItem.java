package com.skax.davis.ui.diff.model;

import org.eclipse.core.resources.IFile;

/**
 * Model for file comparison with status tracking
 */
public class FileCompareItem {

    private DiffItem diffItem;
    private boolean selected;
    private boolean modified;
    private FileState state;
    private String errorMessage;
    private String originalContent; // Track original content for revert

    /**
     * File state for save management
     */
    public enum FileState {
        UNCHANGED("원본"),      // No modifications
        MODIFIED("수정됨"),     // Modified but not saved
        SAVING("저장중..."),    // Currently saving
        SAVED("저장됨"),        // Successfully saved
        SAVE_FAILED("실패");    // Save failed

        private final String label;

        FileState(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    @Deprecated
    public enum SaveStatus {
        PENDING("대기"),
        SAVING("저장중"),
        SUCCESS("성공"),
        FAILED("실패");

        private final String label;

        SaveStatus(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public FileCompareItem(DiffItem diffItem) {
        this.diffItem = diffItem;
        this.selected = true; // Default: selected for save
        this.modified = false;
        this.state = FileState.UNCHANGED;
        this.errorMessage = null;
        this.originalContent = diffItem.getOriginalContent();
    }

    // Getters and setters
    public DiffItem getDiffItem() {
        return diffItem;
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    public boolean isModified() {
        return modified;
    }

    public void setModified(boolean modified) {
        this.modified = modified;
    }

    public FileState getState() {
        return state;
    }

    public void setState(FileState state) {
        this.state = state;
    }

    @Deprecated
    public SaveStatus getSaveStatus() {
        // Map FileState to SaveStatus for backward compatibility
        switch (state) {
            case SAVING: return SaveStatus.SAVING;
            case SAVED: return SaveStatus.SUCCESS;
            case SAVE_FAILED: return SaveStatus.FAILED;
            default: return SaveStatus.PENDING;
        }
    }

    @Deprecated
    public void setSaveStatus(SaveStatus saveStatus) {
        // Map SaveStatus to FileState for backward compatibility
        switch (saveStatus) {
            case SAVING: this.state = FileState.SAVING; break;
            case SUCCESS: this.state = FileState.SAVED; break;
            case FAILED: this.state = FileState.SAVE_FAILED; break;
            default: this.state = FileState.UNCHANGED; break;
        }
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getFileName() {
        return diffItem.getFileName();
    }

    public String getDisplayPath() {
        return diffItem.getDisplayPath();
    }

    public boolean isFileExists() {
        return diffItem.isFileExists();
    }

    public IFile getFile() {
        return diffItem.getFile();
    }

    public String getStatusLabel() {
        if (state == FileState.SAVE_FAILED && errorMessage != null) {
            return state.getLabel() + " (" + errorMessage + ")";
        }
        return state.getLabel();
    }

    // ==================== State Management Methods ====================

    /**
     * Mark file as modified
     */
    public void markAsModified() {
        if (state == FileState.UNCHANGED || state == FileState.SAVED) {
            state = FileState.MODIFIED;
            modified = true;
        }
    }

    /**
     * Start saving process
     */
    public void startSaving() {
        state = FileState.SAVING;
    }

    /**
     * Mark as successfully saved
     */
    public void markAsSaved(String newContent) {
        state = FileState.SAVED;
        modified = false;
        errorMessage = null;
        originalContent = newContent; // Update original content to current
    }

    /**
     * Mark as save failed
     */
    public void markAsFailed(String error) {
        state = FileState.SAVE_FAILED;
        errorMessage = error;
    }

    /**
     * Revert changes to original content
     */
    public void revertChanges() {
        state = FileState.UNCHANGED;
        modified = false;
        errorMessage = null;
        // Note: Actual content revert must be handled by caller
    }

    /**
     * Check if file can be saved
     */
    public boolean canSave() {
        return state == FileState.MODIFIED || state == FileState.SAVE_FAILED;
    }

    /**
     * Get save button label based on state
     */
    public String getSaveButtonLabel() {
        switch (state) {
            case MODIFIED: return "저장";
            case SAVING: return "저장중...";
            case SAVED: return "저장됨";
            case SAVE_FAILED: return "재시도";
            default: return "저장";
        }
    }

    /**
     * Check if file has unsaved changes
     */
    public boolean hasUnsavedChanges() {
        return state == FileState.MODIFIED;
    }

    /**
     * Get original content (for revert)
     */
    public String getOriginalContent() {
        return originalContent;
    }
}
