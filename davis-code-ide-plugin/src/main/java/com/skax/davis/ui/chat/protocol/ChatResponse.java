package com.skax.davis.ui.chat.protocol;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

public class ChatResponse {

    private String type;
    private String message;

    // Tool-related fields
    @JsonProperty("tool_name")
    private String tool_name;
    private String status;
    private String query;
    private Object tool_result;
    @JsonProperty("tool_call_id")
    private String tool_call_id;
    private Object tool_success;
    private Object tool_error;

    // Message routing fields
    @JsonProperty("reply_to")
    private String reply_to;
    @JsonProperty("stream_id")
    private String stream_id;

    // DC-822: semantic message metadata
    /** text 메시지의 의미적 역할 (plan|tool_summary|reflection|error|reply). null이면 구버전 → 기본 렌더. */
    @JsonProperty("semanticType")
    private String semanticType;
    /** text 버블(segment) 식별자. 턴마다 1부터. type_revision 정정 타겟용. */
    @JsonProperty("segmentId")
    private Integer segmentId;

    // DC-823: turn 경계 메타 (turn_start / turn_end)
    /** 턴 식별자. HIL resume 시 같은 값 재사용. */
    @JsonProperty("turnId")
    private String turnId;
    /** 턴 시작 epoch ms (turn_start). resume에서도 최초값 유지. */
    @JsonProperty("startedAt")
    private Long startedAt;
    /** 턴 시작부터 누적 경과 ms (turn_end, HIL 대기 포함). 인터럽트 턴은 영영 null. */
    @JsonProperty("durationMs")
    private Long durationMs;
    /** best-effort step 힌트 (turn_end). 헤더 N step은 IDE가 직접 셈 — 참고용. */
    @JsonProperty("stepCount")
    private Integer stepCount;
    /** 턴 종료 여부 (turn_end). true=턴 진짜 종료(fold), false=HIL 멈춤(컨테이너 유지). */
    @JsonProperty("terminal")
    private Boolean terminal;

    // error-related fields
    private String errorCode;  // Error code (e.g., UNAUTHORIZED, BAD_REQUEST)
    private String additionalErrorMessage;


    // agent_task-related fields (formerly loading)
    @JsonProperty("taskId")
    private String taskId;
    /** DC-836: 서브 lane — Runtime streamRole=sub (taskId 없을 때 demux 보조) */
    @JsonProperty("streamRole")
    private String streamRole;
    @JsonProperty("agentName")
    private String agentName;
    @JsonProperty("taskDescription")
    private String taskDescription;
    @JsonProperty("taskParams")
    private Object taskParams;
    @JsonProperty("result")
    private Object task_result;
    @JsonProperty("success")
    private Boolean task_success;
    @JsonProperty("error")
    private String task_error;
    @JsonProperty("duration")
    private Double duration;

    // workspace state / history state
    @JsonProperty("state")
    private String state;

    /**
     * workspace_state — 이 프로젝트에서 bypass 권한 모드를 쓸 수 있는가.
     * 값을 싣지 않는(옛) Runtime 과 "쓸 수 없음" 을 가르려고 Boolean 이다.
     */
    private Boolean bypassAllowed;

    /**
     * workspace_state — 프로젝트 기본 모델의 생각 강도 공식 값 목록(그대로의 문자열).
     * {@code null} 은 필드가 없는(옛) Runtime, 빈 목록은 구분 단계 없음(UI 숨김).
     * 클라이언트는 값 집합을 몰라야 한다 — 받은 값을 그대로 표시하고 그대로 전하나 하면 된다.
     */
    private List<String> reasoningEfforts;

    /**
     * workspace_state — 사용자가 강도를 골라놓지 않은 상태에 해당하는 공식 값.
     * 표시용 정보일 뿐 요청에는 싣지 않는다(고르지 않은 요청은 필드 자체를 빼야 하니까).
     */
    private String defaultReasoningEffort;

    /** 오류 응답의 분기 값. 같은 code 아래 상황을 가른다(예: bypass_not_allowed). */
    private String bypassRejectReason;

    // auth error code (A-4: Backend 에러 코드 분리)
    @JsonProperty("authErrorCode")
    private String authErrorCode;

	// chat history
    @JsonProperty("chat_id")
    private String chat_id;

    // DC-949: user 메시지 첨부 이미지 (전송 버블 + 히스토리 복원).
    // 각 항목은 {data: base64, mediaType: ...} 형태 (Runtime이 저장·재생하는 shape). null 허용.
    @JsonProperty("images")
    private List<Map<String, Object>> images;

    // DC-1019: token usage 및 context breakdown (stream_end의 data.tokenUsage에서 추출)
    @JsonProperty("tokenUsage")
    private TokenUsage tokenUsage;

    // 대화 턴 한도 사용량 (stream_end의 data.turnUsage에서 추출, 무제한이면 없음)
    @JsonProperty("turnUsage")
    private TurnUsage turnUsage;

    // data object (wildcard)
    @JsonProperty("data")
    private  Map<String, Object> data;


	// 기본 생성자 (Jackson 역직렬화용)
	public ChatResponse() {
	}

	public ChatResponse(String type, String message) {
        this.type = type;
        this.message = message;
    }
    
    public String getType() {
        return type;
    }
    
    public String getMessage() {
        return message;
    }
    
    public void setType(String type) {
        this.type = type;
    }
    
    public void setMessage(String message) {
        this.message = message;
    }

    // Tool-related getters and setters
    public String getToolName() {
        return tool_name;
    }

    public void setToolName(String tool_name) {
        this.tool_name = tool_name;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getQuery() {
        return query;
    }

    public void setQuery(String query) {
        this.query = query;
    }

    public Object getResult() {
        return tool_result;
    }

    public void setResult(Object result) {
        this.tool_result = result;
    }

    public String getToolCallId() {
        return tool_call_id;
    }

    public void setToolCallId(String tool_call_id) {
        this.tool_call_id = tool_call_id;
    }

    public Object getSuccess() {
        return tool_success;
    }

    public void setSuccess(Object success) {
        this.tool_success = success;
    }

    public Object getError() {
        return tool_error;
    }

    public void setError(Object error) {
        this.tool_error = error;
    }

    public String getReplyTo() {
        return reply_to;
    }

    public void setReplyTo(String reply_to) {
        this.reply_to = reply_to;
    }

	public String getErrorCode() {
		return errorCode;
	}

	public void setErrorCode(String errorCode) {
		this.errorCode = errorCode;
	}

	public String getAdditionalErrorMessage() {
		return additionalErrorMessage;
	}

	public void setAdditionalErrorMessage(String additionalErrorMessage) {
		this.additionalErrorMessage = additionalErrorMessage;
	}
	
	// agent_task getters/setters
	public String getTaskId() {
		return taskId;
	}

	public void setTaskId(String taskId) {
		this.taskId = taskId;
	}

	public String getStreamRole() {
		return streamRole;
	}

	public void setStreamRole(String streamRole) {
		this.streamRole = streamRole;
	}

	public String getAgentName() {
		return agentName;
	}

	public void setAgentName(String agentName) {
		this.agentName = agentName;
	}

	public String getTaskDescription() {
		return taskDescription;
	}

	public void setTaskDescription(String taskDescription) {
		this.taskDescription = taskDescription;
	}

	public Object getTaskParams() {
		return taskParams;
	}

	public void setTaskParams(Object taskParams) {
		this.taskParams = taskParams;
	}

	public Boolean getTaskSuccess() {
		return task_success;
	}

	public void setTaskSuccess(Boolean success) {
		this.task_success = success;
	}

	public String getTaskError() {
		return task_error;
	}

	public void setTaskError(String error) {
		this.task_error = error;
	}

	public Double getDuration() {
		return duration;
	}

	public void setDuration(Double duration) {
		this.duration = duration;
	}

	public Object getTaskResult() {
		return task_result;
	}

	public void setTaskResult(Object result) {
		this.task_result = result;
	}

	public String getStreamId() {
		return stream_id;
	}

	public void setStreamId(String stream_id) {
		this.stream_id = stream_id;
	}

	public String getChatId() {
		return chat_id;
	}

	public void setChatId(String chat_id) {
		this.chat_id = chat_id;
	}

	// DC-949: user 메시지 첨부 이미지
	public List<Map<String, Object>> getImages() {
		return images;
	}

	public void setImages(List<Map<String, Object>> images) {
		this.images = images;
	}
	
    public Boolean getBypassAllowed() {
        return bypassAllowed;
    }

    public void setBypassAllowed(Boolean bypassAllowed) {
        this.bypassAllowed = bypassAllowed;
    }

    public List<String> getReasoningEfforts() {
        return reasoningEfforts;
    }

    public void setReasoningEfforts(List<String> reasoningEfforts) {
        this.reasoningEfforts = reasoningEfforts;
    }

    public String getDefaultReasoningEffort() {
        return defaultReasoningEffort;
    }

    public void setDefaultReasoningEffort(String defaultReasoningEffort) {
        this.defaultReasoningEffort = defaultReasoningEffort;
    }

    public String getBypassRejectReason() {
        return bypassRejectReason;
    }

    public void setBypassRejectReason(String bypassRejectReason) {
        this.bypassRejectReason = bypassRejectReason;
    }

    public String getState() {
		return state;
	}

	public void setState(String state) {
		this.state = state;
	}

	public String getAuthErrorCode() {
		return authErrorCode;
	}

	public void setAuthErrorCode(String authErrorCode) {
		this.authErrorCode = authErrorCode;
	}

	public Map<String, Object> getData() {
		return data;
	}

	public void setData(Map<String, Object> data) {
		this.data = data;
	}

	// DC-1019: tokenUsage getters/setters
	public TokenUsage getTokenUsage() {
		return tokenUsage;
	}

	public void setTokenUsage(TokenUsage tokenUsage) {
		this.tokenUsage = tokenUsage;
	}

	public TurnUsage getTurnUsage() {
		return turnUsage;
	}

	public void setTurnUsage(TurnUsage turnUsage) {
		this.turnUsage = turnUsage;
	}

	// DC-822: semantic message metadata getters/setters
	public String getSemanticType() {
		return semanticType;
	}

	public void setSemanticType(String semanticType) {
		this.semanticType = semanticType;
	}

	public Integer getSegmentId() {
		return segmentId;
	}

	public void setSegmentId(Integer segmentId) {
		this.segmentId = segmentId;
	}

	// DC-823: turn 경계 메타 getters/setters
	public String getTurnId() {
		return turnId;
	}

	public void setTurnId(String turnId) {
		this.turnId = turnId;
	}

	public Long getStartedAt() {
		return startedAt;
	}

	public void setStartedAt(Long startedAt) {
		this.startedAt = startedAt;
	}

	public Long getDurationMs() {
		return durationMs;
	}

	public void setDurationMs(Long durationMs) {
		this.durationMs = durationMs;
	}

	public Integer getStepCount() {
		return stepCount;
	}

	public void setStepCount(Integer stepCount) {
		this.stepCount = stepCount;
	}

	public Boolean getTerminal() {
		return terminal;
	}

	public void setTerminal(Boolean terminal) {
		this.terminal = terminal;
	}

	public static class Type {
        public static final String CHAT_REQUEST = "chat_request";
        public static final String RETRY_STATUS = "retry_status";
        public static final String CHAT_MESSAGE = "chat_message";
        public static final String STREAM_START = "stream_start";
        public static final String STREAM_END = "stream_end";
        public static final String TOOL_CALL = "tool_call";
        public static final String ERROR = "error";

        public static final String AGENT_TASK_START = "agent_task_start";
        public static final String AGENT_TASK_END = "agent_task_end";

        // DC-822: text 버블의 semanticType 사후 정정 통보
        public static final String TYPE_REVISION = "type_revision";

        // DC-3038: 앞서 보낸 text 버블(segment) 철회 통보 — 런타임이 같은 턴 안에서 모델을 다시 불러 대체했다
        public static final String TEXT_RETRACT = "text_retract";

        // DC-823: turn 경계 (stream_chunk + messageType=turn_start/turn_end 으로 도착)
        public static final String TURN_START = "turn_start";
        public static final String TURN_END = "turn_end";

        // 추론(reasoning) 델타 — stream_chunk + messageType=thinking 으로 도착.
        // start/end 프레임은 없다: 첫 청크가 블록을 열고, 다음 턴 노드가 붙으면 닫힌다.
        public static final String THINKING_CHUNK = "thinking_chunk";

        // 턴 도중 입력(ADR-071) — 큐잉 결과 ack(chat/ack 의 data.queued)와
        // 반영 통지(stream_chunk + messageType=user_message_injected)
        public static final String MIDTURN_QUEUE_ACK = "midturn_queue_ack";
        public static final String USER_MESSAGE_INJECTED = "user_message_injected";

        // workspace state
        public static final String WORKSPACE_STATE = "workspace_state";
        public static final String WORKSPACE_SYNC = "workspace_sync";
        
        // chat history
        public static final String CHAT_HISTORY_LIST = "chat_history_list";
        public static final String CHAT_HISTORY_ADD = "chat_history_add";
        public static final String CHAT_HISTORY_REMOVE = "chat_history_remove";
        /** Runtime → client: 대화 제목 갱신 (replyTo 없음) */
        public static final String CHAT_HISTORY_TITLE = "chat_history_title";
        /** Runtime → client: chat_history_load JSONL 재생 완료 */
        public static final String CHAT_HISTORY_LOAD_COMPLETE = "chat_history_load_complete";

        // authentication
        public static final String AUTH_STATE = "auth_state";
        public static final String AUTH_REQUEST = "auth_request";

        // HIL (Human-In-the-Loop) — ask_user interrupt
        public static final String USER_QUESTION = "user_question";
        public static final String USER_QUESTION_EXPIRED = "user_question_expired";

        // Tool approval — tool_permission ask interrupt
        public static final String TOOL_APPROVAL_REQUEST = "tool_approval_request";

        // DC-776 HIL — 계획 카드 사용자 승인 요청 (propose_plan)
        public static final String PLAN_APPROVAL = "plan_approval";

        /** Runtime 이 응답 없이 끝낸 확인 요청 알림 (data.interruptIds, data.reason) */
        public static final String INTERRUPT_EXPIRED = "interrupt_expired";

        // Permission mode changed (DC-654)
        public static final String PERMISSION_MODE_CHANGED = "permission_mode_changed";

        // Agent config — 설정 새로고침 결과 / 반영 시점 조회 (DC-1929)
        public static final String CONFIG_RELOAD = "config_reload";
        public static final String CONFIG_STATUS = "config_status";
    }

    /** Auth state values (auth_state response: valid | invalid | expired). Protocol / VS Code parity. */
    public static final class AuthState {
        public static final String VALID = "valid";
        /** Unauthenticated / auth failed; AUTH_REQUEST must be sent */
        public static final String INVALID = "invalid";
        /** JWT token expiration; resend AUTH_REQUEST to reauthenticate */
        public static final String EXPIRED = "expired";
    }

    /** Auth error codes from Runtime (A-4: Backend 에러 코드 분리) */
    public static final class AuthErrorCode {
        public static final String AUTH_REQUIRED = "AUTH_REQUIRED";
        public static final String AUTH_SERVER_UNAVAILABLE = "AUTH_SERVER_UNAVAILABLE";
        public static final String AUTH_INVALID_KEY = "AUTH_INVALID_KEY";
        public static final String AUTH_KEY_EXPIRED = "AUTH_KEY_EXPIRED";
        public static final String AUTH_DEVICE_LIMIT = "AUTH_DEVICE_LIMIT";
    }

}
