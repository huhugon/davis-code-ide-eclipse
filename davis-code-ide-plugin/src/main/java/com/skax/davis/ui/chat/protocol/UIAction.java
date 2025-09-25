package com.skax.davis.ui.chat.protocol;

/**
 * Constants for UI domain actions (browser function interactions)
 */
public class UIAction {

    /** Copy code to clipboard */
    public static final String COPY_CODE = "copy_code";

    /** Insert code into editor */
    public static final String INSERT_CODE = "insert_code";

    /** Show code diff */
    public static final String DIFF_CODE = "diff_code";

    /** Clear chat */
    public static final String CLEAR_CHAT = "clear_chat";

    /** Clear chat but keep session */
    public static final String CLEAR_CHAT_KEEP_SESSION = "clear_chat_keep_session";

    /** Send message */
    public static final String SEND_MESSAGE = "send_message";

    /** Open settings */
    public static final String OPEN_SETTINGS = "open_settings";

    /** Retry connection */
    public static final String RETRY_CONNECTION = "retry_connection";

    /** Open resource management */
    public static final String OPEN_RESOURCE_MANAGEMENT = "open_resource_management";

    /** Get resource list */
    public static final String GET_RESOURCE_LIST = "get_resource_list";

    /** Remove resource */
    public static final String REMOVE_RESOURCE = "remove_resource";

    /** Clear all resources */
    public static final String CLEAR_ALL_RESOURCES = "clear_all_resources";

    /** Open file in editor */
    public static final String OPEN_FILE_IN_EDITOR = "open_file_in_editor";

    /** Add resource by path */
    public static final String ADD_RESOURCE_BY_PATH = "add_resource_by_path";

    private UIAction() {
        // Utility class - prevent instantiation
    }
}