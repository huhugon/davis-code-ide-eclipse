package com.skax.davis.ui.chat.protocol.external;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 외부 플러그인이 진행률 표시용으로 구독하는 lifecycle 이벤트. content
 * (응답 본문) 와 tool_call payload 는 의도적으로 포함하지 않는다 (spec §3.3).
 *
 * <p>{@code davis/chat/lifecycle} IEventBroker 토픽으로 phase 전환 시점마다
 * 발행한다. SP#18 단건 시나리오 에서는 외부 플러그인이 무시해도 무방하다.</p>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.3</p>
 *
 * @since 3.2.0
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class ExternalChatLifecycleEvent {

	/**
	 * spec §3.3 phase enum 의 문자열 상수. 컴파일타임 안전성을 위해 모아둔다.
	 */
	public static final class Phase {
		public static final String PENDING = "pending";
		public static final String STREAMING = "streaming";
		public static final String AGENT_TASK_START = "agent_task_start";
		public static final String AGENT_TASK_END = "agent_task_end";
		public static final String DONE = "done";
		public static final String ERROR = "error";
		public static final String CANCELLED = "cancelled";

		private Phase() { }
	}

	private final String requestId;
	private final String phase;
	private final AgentTask agentTask;

	public ExternalChatLifecycleEvent(String requestId, String phase, AgentTask agentTask) {
		this.requestId = requestId;
		this.phase = phase;
		this.agentTask = agentTask;
	}

	public ExternalChatLifecycleEvent(String requestId, String phase) {
		this(requestId, phase, null);
	}

	@JsonProperty("requestId")
	public String getRequestId() { return requestId; }

	@JsonProperty("phase")
	public String getPhase() { return phase; }

	@JsonProperty("agentTask")
	public AgentTask getAgentTask() { return agentTask; }

	/**
	 * spec §3.3 agentTask
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public static final class AgentTask {
		private final String taskId;
		private final String description;
		private final Integer current;
		private final Integer total;

		public AgentTask(String taskId, String description, Integer current, Integer total) {
			this.taskId = taskId;
			this.description = description;
			this.current = current;
			this.total = total;
		}

		@JsonProperty("taskId")
		public String getTaskId() { return taskId; }

		@JsonProperty("description")
		public String getDescription() { return description; }

		@JsonProperty("current")
		public Integer getCurrent() { return current; }

		@JsonProperty("total")
		public Integer getTotal() { return total; }
	}
}
