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
	 * Loop domain - 세션 루프 목록/상태/취소 및 상태 push (ADR-039).
	 *
	 * <p>생성은 이 kind가 아니다 — /loop 슬래시(일반 chat 텍스트)·create_loop 도구가
	 * 유일한 생성 경로다. {@code ChatWebSocketManager.receiveMessage}가 전용 경로로
	 * 가로채 {@code LoopStatusBroker}로 라우팅한다 (chat 경로 제외). 종료 알림은
	 * kind=notification(source='loop') 채널로 도착한다.</p>
	 */
	public static final String LOOP = "loop";

	/**
	 * Notification domain - 사용자 대면 알림 push (에이전트 notify_user / 루프 종료 / 잡 종결).
	 *
	 * <p>s2c 단방향 전용이다 — c2s 요청도 replyTo도 없다. Runtime은 클라이언트 capability
	 * 게이팅 없이 발신하므로, IDE는 이 kind를 반드시 전용 경로로 가로채야 한다
	 * ({@code ChatWebSocketManager.receiveMessage} → {@code NotificationCenter}).
	 * 방치하면 {@code MessageFactory.toLegacyChatResponse}의 default 분기가 이 알림을
	 * 조용히 버려 사용자가 통지를 받지 못한다 — 오류로 드러나지 않아 더 찾기 어렵다.</p>
	 */
	public static final String NOTIFICATION = "notification";

	/**
	 * Job domain - 백그라운드 셸 잡 패널 동기화·취소 (메타 ADR-051 2단계).
	 *
	 * <p>s2c {@code job_status} push(시작·진행·종결 스냅샷)와 재접속 {@code job_list} 스냅샷은
	 * Runtime 이 게이팅 없이 발신한다. {@code ChatWebSocketManager.receiveMessage} 가 상류에서
	 * 가로채 {@code JobEventBroker} 로 라우팅한다 — loop 와 같은 경로. 종결의 사용자
	 * 알림은 이 kind 가 아니라 {@link #NOTIFICATION}(source=job) 으로 온다.</p>
	 */
	public static final String JOB = "job";

	/** Agent config domain - 설정 새로고침(config_reload)·반영 시점 조회(config_status) (DC-1929) */
	public static final String AGENT_CONFIG = "agent_config";

    private MessageKind() {
        // Utility class - prevent instantiation
    }
}
