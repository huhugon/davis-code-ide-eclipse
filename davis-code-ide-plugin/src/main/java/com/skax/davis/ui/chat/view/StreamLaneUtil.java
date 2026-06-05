package com.skax.davis.ui.chat.view;

import com.skax.davis.ui.chat.protocol.ChatResponse;

/** DC-836: Runtime / VS Code 와 동일한 서브 lane 판별 (taskId 우선, streamRole=sub). */
public final class StreamLaneUtil {

	private StreamLaneUtil() {
	}

	public static boolean isSubStreamLane(ChatResponse chatResponse) {
		if (chatResponse == null) {
			return false;
		}
		String taskId = chatResponse.getTaskId();
		if (taskId != null && !taskId.isEmpty()) {
			return true;
		}
		String role = chatResponse.getStreamRole();
		return role != null && "sub".equalsIgnoreCase(role.trim());
	}
}
