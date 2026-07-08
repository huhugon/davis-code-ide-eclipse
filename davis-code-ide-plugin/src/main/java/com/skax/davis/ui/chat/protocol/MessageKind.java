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

	/** Chat history domain - for session management */
	public static final String CHAT_HISTORY = "chat_history";

	/** Auth domain - for authentication */
	public static final String AUTH = "auth";

	/** Diff domain - for diff and changeset operations */
	public static final String DIFF = "diff";

	/** Tool domain - for direct external tool invocations. */
	public static final String TOOL = "tool";

	/** Runtime → IDE tool execution approval request */
	public static final String TOOL_APPROVAL_REQUEST = "tool_approval_request";

	/** IDE → Runtime tool execution approval response */
	public static final String TOOL_APPROVAL_RESPONSE = "tool_approval_response";

	/** Worktree domain - isolated git worktree status/exit (DC-777) */
	public static final String WORKTREE = "worktree";

    private MessageKind() {
        // Utility class - prevent instantiation
    }
}
