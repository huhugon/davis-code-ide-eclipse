package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.protocol.ChatResponse;

/** DC-836: isSubStreamLane — ChatContentView 와 동일 규칙 단위 검증 */
class StreamLaneUtilTest {

	private static ChatResponse textChunk(String taskId, String streamRole) {
		ChatResponse r = new ChatResponse(ChatResponse.Type.CHAT_MESSAGE, "x");
		if (taskId != null) {
			r.setTaskId(taskId);
		}
		if (streamRole != null) {
			r.setStreamRole(streamRole);
		}
		return r;
	}

	@Test
	@DisplayName("taskId 있으면 서브 lane")
	void taskId_isSubLane() {
		assertTrue(StreamLaneUtil.isSubStreamLane(textChunk("call-1", null)));
	}

	@Test
	@DisplayName("streamRole=sub 이면 서브 lane")
	void streamRoleSub_isSubLane() {
		assertTrue(StreamLaneUtil.isSubStreamLane(textChunk(null, "sub")));
	}

	@Test
	@DisplayName("메인 chunk")
	void mainLane() {
		assertFalse(StreamLaneUtil.isSubStreamLane(textChunk(null, null)));
	}
}
