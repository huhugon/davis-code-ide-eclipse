package com.skax.davis.ui.chat.protocol;

/**
 * Constants for WebSocket message kinds (domains)
 */
public class MessageKind {

    /** Chat domain - for conversation messages */
    public static final String CHAT = "chat";

    /** Workspace domain - for project and workspace management */
    public static final String WORKSPACE = "workspace";

    /** System domain - for connection and system notifications */
    public static final String SYSTEM = "system";

    /** UI domain - for browser function interactions */
    public static final String UI = "ui";

	public static final String CHAT_HISTORY = "chat_history";

    private MessageKind() {
        // Utility class - prevent instantiation
    }
}