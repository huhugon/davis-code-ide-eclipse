package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.util.EditorInfoExtractor;

/**
 * chat_request 에 실리는 에디터 컨텍스트 — 포커스된 에디터의 파일·선택 영역은 자동으로 실리지 않고,
 * 사용자가 직접 첨부한 파일만(선택 줄 범위 포함) 대화에 들어간다.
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

	private static ChatTargetResourceItem file(String path, Integer start, Integer end) {
		return new ChatTargetResourceItem("A.java", "src/A.java", path, null,
			ChatTargetResourceItem.ResourceType.FILE, start, end);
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
	@DisplayName("직접 첨부한 파일의 선택 줄 범위가 contextFiles 에 실린다")
	void attachedFileSelectionIsSent() throws Exception {
		EditorInfoExtractor.EditorInfo info = new EditorInfoExtractor.EditorInfo();
		info.contextFiles.add(EditorInfoExtractor.ContextFile.fromResource(file("/w/app/src/A.java", 10, 20)));

		JsonNode first = wireData(info).get("contextFiles").get(0);

		assertEquals("/w/app/src/A.java", first.get("filePath").asText());
		assertEquals("file", first.get("type").asText());
		assertEquals(10, first.get("selection").get("start_offset").asInt());
		assertEquals(20, first.get("selection").get("end_offset").asInt());
	}

	@Test
	@DisplayName("선택 줄 범위가 없는 첨부에는 selection 을 싣지 않는다")
	void attachedFileWithoutSelectionHasNoSelectionKey() throws Exception {
		EditorInfoExtractor.EditorInfo info = new EditorInfoExtractor.EditorInfo();
		info.contextFiles.add(EditorInfoExtractor.ContextFile.fromResource(file("/w/app/src/A.java", null, null)));
		info.contextFiles.add(EditorInfoExtractor.ContextFile.fromResource(new ChatTargetResourceItem(
			"src", "src", "/w/app/src", null, ChatTargetResourceItem.ResourceType.DIRECTORY)));

		JsonNode files = wireData(info).get("contextFiles");

		assertFalse(files.get(0).has("selection"));
		assertEquals("dir", files.get(1).get("type").asText());
		assertFalse(files.get(1).has("selection"));
	}

	@Test
	@DisplayName("최근 수정 파일·열린 탭 경로 목록(autoContext)은 싣지 않는다")
	void autoContextIsNeverSent() throws Exception {
		EditorInfoExtractor.EditorInfo info = new EditorInfoExtractor.EditorInfo();
		info.openEditors.add(new EditorInfoExtractor.OpenEditor("/w/app/src/A.java"));
		info.contextFiles.add(EditorInfoExtractor.ContextFile.fromResource(file("/w/app/src/B.java", 3, 4)));

		JsonNode data = wireData(info);

		assertFalse(data.has("autoContext"));
		// 열린 에디터 목록과 직접 첨부는 그대로 실린다
		assertEquals(1, data.get("openEditors").size());
		assertEquals(1, data.get("contextFiles").size());
	}

	@Test
	@DisplayName("첨부 리소스 변환은 선택 범위가 한쪽만 있으면 범위를 만들지 않는다")
	void partialSelectionIsIgnored() {
		EditorInfoExtractor.ContextFile cf =
			EditorInfoExtractor.ContextFile.fromResource(file("/w/app/src/A.java", 10, null));

		assertNull(cf.selection);
		assertTrue(cf.filePath.endsWith("A.java"));
	}
}
