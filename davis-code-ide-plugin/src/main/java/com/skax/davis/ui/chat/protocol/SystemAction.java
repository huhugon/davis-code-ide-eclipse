package com.skax.davis.ui.chat.protocol;

/**
 * Constants for System domain actions
 */
public class SystemAction {

    /** Server indicates connection established */
    public static final String CONNECTED = "connected";

    /** Server indicates connection terminated */
    public static final String DISCONNECTED = "disconnected";

    /** System error occurred */
    public static final String ERROR = "error";

    private SystemAction() {
        // Utility class - prevent instantiation
    }
}