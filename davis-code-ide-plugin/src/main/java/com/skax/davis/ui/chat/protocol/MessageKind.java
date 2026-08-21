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

	/**
	 * Loop domain - 세션 루프 생성/조회/취소 및 종료 push (ADR-039, runtime DC-1249).
	 *
	 * <p>Runtime 1단계는 프로토콜 정의만 있고 핸들러가 없어 kind=loop 요청에 UNKNOWN_KIND로
	 * 응답한다. IDE도 아직 루프 UI가 없어 loop 액션을 소비하지 않는다 —
	 * {@code MessageFactory.toLegacyChatResponse}에서 do-nothing으로 처리한다.
	 */
	public static final String LOOP = "loop";

	/**
	 * Notification domain - 사용자 대면 알림 push (에이전트 notify_user / 루프 종료 / 잡 종결).
	 *
	 * <p>s2c 단방향 전용이다 — c2s 요청도 replyTo도 없다. Runtime은 클라이언트 capability
	 * 게이팅 없이 발신하므로, IDE는 이 kind를 반드시 전용 경로로 가로채야 한다
	 * ({@code ChatWebSocketManager.receiveMessage} → {@code NotificationCenter}).
	 * 방치하면 {@code MessageFactory.toLegacyChatResponse}의 default 분기가
	 * "Unknown message type"을 ERROR 버블로 채팅에 노출한다.</p>
	 */
	public static final String NOTIFICATION = "notification";

    private MessageKind() {
        // Utility class - prevent instantiation
    }
}
