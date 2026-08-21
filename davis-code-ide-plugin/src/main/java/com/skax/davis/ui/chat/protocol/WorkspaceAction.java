package com.skax.davis.ui.chat.protocol;

/**
 * Constants for Workspace domain actions
 */
public class WorkspaceAction {

    /** Client requests workspace synchronization */
    public static final String WORKSPACE_SYNC = "workspace_sync";

    /** Server reports workspace state */
    public static final String WORKSPACE_STATE = "workspace_state";

    /** Runtime → IDE: 현재 세션 작업 경로 push (헤더 갱신, ADR-036) */
    public static final String WORKING_DIR_STATE = "working_dir_state";

    /** Client reports project addition */
    public static final String PROJECT_ADD = "project_added";

    /** Client reports project update */
    public static final String PROJECT_UPDATED = "project_updated";

    /** Client reports project removal */
    public static final String PROJECT_REMOVED = "project_removed";

    /** Server sends acknowledgment */
    public static final String ACK = "ack";

    /** Error occurred */
    public static final String ERROR = "error";

    /** Client requests permission mode change (DC-654) */
    public static final String SET_PERMISSION_MODE = "set_permission_mode";

    /** Server confirms permission mode change (DC-654) */
    public static final String PERMISSION_MODE_CHANGED = "permission_mode_changed";

    private WorkspaceAction() {
        // Utility class - prevent instantiation
    }
}