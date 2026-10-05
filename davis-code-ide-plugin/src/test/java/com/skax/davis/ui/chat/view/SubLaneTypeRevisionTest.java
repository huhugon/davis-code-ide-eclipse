package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.protocol.ChatAction;
import com.skax.davis.ui.chat.protocol.ChatResponse;
import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.protocol.MessageKind;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;

/**
 * 서브에이전트 lane 의 type_revision 은 메인 답변 버블에 적용하지 않는다.
 *
 * <p>서브에이전트는 segmentId 를 따로 매기므로, 적용하면 같은 번호의 메인 세그먼트 표시가 바뀐다.
 * ChatContentView 는 UI·OSGi 의존이라 단위 테스트로 실행할 수 없어 분기 순서는 소스로 확인한다.</p>
 */
class SubLaneTypeRevisionTest {

	@Test
	@DisplayName("서브 lane type_revision 은 서브 lane 으로 판별된다")
	void subLaneTypeRevision_isSubLane() {
		Map<String, Object> data = new HashMap<>();
		data.put("messageType", "type_revision");
		data.put("message", "");
		data.put("segmentId", 1);
		data.put("semanticType", "reflection");
		data.put("taskId", "call-1");
		data.put("streamRole", "sub");
		WebSocketMessage message = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.STREAM_CHUNK)
			.data(data)
			.build();

		ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

		assertEquals(ChatResponse.Type.TYPE_REVISION, response.getType());
		assertTrue(StreamLaneUtil.isSubStreamLane(response));
	}

	@Test
	@DisplayName("ChatContentView 의 type_revision 처리는 서브 lane 을 먼저 거른다")
	void viewSkipsSubLaneTypeRevision() throws IOException {
		String source = new String(Files.readAllBytes(Paths.get(
			"src/main/java/com/skax/davis/ui/chat/view/ChatContentView.java")), StandardCharsets.UTF_8)
			.replace("\r\n", "\n");
		int branch = source.indexOf("case ChatResponse.Type.TYPE_REVISION: {");
		assertTrue(branch >= 0, "type_revision 분기가 있어야 한다");
		int guard = source.indexOf("if (StreamLaneUtil.isSubStreamLane(chatResponse)) {", branch);
		int apply = source.indexOf("reviseSegmentType(", branch);
		assertTrue(guard > branch && guard < apply, "정정 적용 전에 서브 lane 을 걸러야 한다");
	}
}
