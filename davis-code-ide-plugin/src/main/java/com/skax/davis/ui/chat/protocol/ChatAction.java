package com.skax.davis.ui.chat.protocol;

/**
 * Constants for Chat domain actions
 */
public class ChatAction {

    /** Client requests chat message */
    public static final String CHAT_REQUEST = "chat_request";

    /** Server indicates streaming start */
    public static final String STREAM_START = "stream_start";

    /** Server sends streaming chunk */
    public static final String STREAM_CHUNK = "stream_chunk";

    /** Server indicates streaming end */
    public static final String STREAM_END = "stream_end";

    /** Client requests streaming cancellation */
    public static final String STREAM_CANCEL = "stream_cancel";

    /** Server sends code diff information */
    public static final String CODE_DIFF = "code_diff";

    /** Server sends acknowledgment */
    public static final String ACK = "ack";

    /** Error occurred */
    public static final String ERROR = "error";

    public static final String CHAT_HISTORY_LIST = "chat_history_list";
	public static final String CHAT_HISTORY_ADD = "chat_history_add";
    public static final String CHAT_HISTORY_REMOVE = "chat_history_remove";
	public static final String CHAT_HISTORY_RENAME = "chat_history_rename"; // DC-1043 — 사용자 지정 세션 제목 변경
	public static final String CHAT_HISTORY_LOAD = "chat_history_load";
	public static final String CHAT_HISTORY_TITLE = "chat_history_title";
	public static final String CHAT_HISTORY_LOAD_COMPLETE = "chat_history_load_complete";
	/** 대화 Markdown 파일 생성 요청 — 응답은 파일 경로만 (IDE → runtime) */
	public static final String CHAT_HISTORY_EXPORT = "chat_history_export";

	public static final String AUTH_STATE = "auth_state";
	public static final String AUTH_REQUEST = "auth_request";

	/** Runtime → IDE HIL question */
	public static final String USER_QUESTION = "user_question";

	/** IDE → Runtime HIL answer */
	public static final String USER_ANSWER = "user_answer";

	/** IDE → Runtime tool approval response */
	public static final String TOOL_APPROVAL_RESPONSE = "tool_approval_response";

	/** IDE → Runtime external tool invocation. */
	public static final String TOOL_INVOKE = "tool_invoke";

	/** DC-776 HIL — IDE → Runtime plan approval response */
	public static final String PLAN_APPROVAL_RESPONSE = "plan_approval_response";

	/**
	 * DC-810 — 외부 IDE 머지 판정 RPC (reviewMode='external').
	 * IDE → Runtime: requestId(원 chat request reqId) + diffId 기반으로 제안된 diff 를 적용/거절한다.
	 * Runtime(DC-809)은 같은 action 으로 회신하며 data.messageType 은
	 * {@code apply_proposed_diff_result} / {@code reject_proposed_diff_result}.
	 */
	public static final String APPLY_PROPOSED_DIFF = "apply_proposed_diff";
	public static final String REJECT_PROPOSED_DIFF = "reject_proposed_diff";

    private ChatAction() {
        // Utility class - prevent instantiation
    }
}
