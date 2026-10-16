package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Proxy;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.util.EditorInfoExtractor;

/**
 * chat_request 에 실리는 에디터 컨텍스트 — 포커스된 에디터의 파일·선택 영역은 자동으로 실리지 않고,
 * 사용자가 직접 첨부한 파일만 대화에 들어간다.
 */
@DisplayName("chat_request 의 에디터 컨텍스트")
class ChatRequestEditorContextTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static IProject project(String name) {
		return (IProject) Proxy.newProxyInstance(IProject.class.getClassLoader(),
			new Class<?>[] { IProject.class },
			(proxy, method, args) -> method.getName().equals("getName") ? name : null);
	}

	/** 실제 전송 직전과 같은 경로(직렬화)로 data 를 만든다. */
	private static JsonNode wireData(EditorInfoExtractor.EditorInfo info) throws Exception {
		WebSocketMessage.Builder builder = WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action(ChatAction.CHAT_REQUEST)
			.reqId("req-test")
			.addData("query", "hello");
		WebSocketMessage.addEditorInfoData(builder, info);
		return MAPPER.readTree(MessageFactory.serialize(builder.build())).get("data");
	}

	@Test
	@DisplayName("포커스된 에디터가 있어도 activeEditor 는 실리지 않는다")
	void focusedEditorIsNeverSentAsActiveEditor() throws Exception {
		EditorInfoExtractor.EditorInfo info = new EditorInfoExtractor.EditorInfo();
		info.focusedEditorProject = project("app");
		info.openEditors.add(new EditorInfoExtractor.OpenEditor("/w/app/src/A.java"));

		JsonNode data = wireData(info);

		assertFalse(data.has("activeEditor"));
	}

	@Test
	@DisplayName("열린 에디터 목록과 프로젝트 힌트는 그대로 실린다")
	void openEditorsAndProjectHintAreStillSent() throws Exception {
		EditorInfoExtractor.EditorInfo info = new EditorInfoExtractor.EditorInfo();
		info.activeProject = "app";
		info.openEditors.add(new EditorInfoExtractor.OpenEditor("/w/app/src/A.java"));
		info.openEditors.add(new EditorInfoExtractor.OpenEditor("/w/app/src/B.java"));

		JsonNode data = wireData(info);

		assertEquals("app", data.get("activeProject").asText());
		assertEquals(2, data.get("openEditors").size());
		assertEquals("/w/app/src/A.java", data.get("openEditors").get(0).get("filePath").asText());
	}

	@Test
	@DisplayName("프로젝트 이름이 비어 있으면 포커스된 에디터의 프로젝트를 힌트로 쓴다")
	void focusedEditorProjectFallsBackAsProjectHint() throws Exception {
		EditorInfoExtractor.EditorInfo info = new EditorInfoExtractor.EditorInfo();
		info.focusedEditorProject = project("app");

		JsonNode data = wireData(info);

		assertEquals("app", data.get("activeProject").asText());
		assertFalse(data.has("activeEditor"));
	}

	@Test
	@DisplayName("직접 첨부한 파일은 contextFiles 에 그대로 실린다")
	void attachedFileIsSentAsContextFile() throws Exception {
		EditorInfoExtractor.EditorInfo info = new EditorInfoExtractor.EditorInfo();
		info.contextFiles.add(new EditorInfoExtractor.ContextFile("/w/app/src/A.java", "file"));
		info.contextFiles.add(new EditorInfoExtractor.ContextFile("/w/app/src", "dir"));

		JsonNode files = wireData(info).get("contextFiles");

		assertEquals("/w/app/src/A.java", files.get(0).get("filePath").asText());
		assertEquals("file", files.get(0).get("type").asText());
		assertEquals("dir", files.get(1).get("type").asText());
		assertFalse(wireData(info).has("activeEditor"));
	}
}
