package com.skax.davis.ui.chat.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 대화에서 모델을 따로 고르면 생각 강도를 싣지 않는다는 규칙이 전송 경로마다 같은 판정을 쓰는지
 * 소스로 확인한다. 매니저·뷰는 UI·OSGi 의존이라 단위 테스트로 실행할 수 없다 — 판정 자체는
 * {@link ReasoningEffortStateTest} 가 실행해서 검증한다.
 */
class ReasoningEffortModelOverrideWiringTest {

	private static final Path MANAGER_SOURCE = Paths.get(
		"src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManager.java");
	private static final Path VIEW_SOURCE = Paths.get(
		"src/main/java/com/skax/davis/ui/chat/view/ChatContentView.java");

	private static String read(Path path) throws IOException {
		assertTrue(Files.exists(path), "소스 없음: " + path.toAbsolutePath());
		return new String(Files.readAllBytes(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	private static int count(String text, String token) {
		int n = 0;
		for (int i = text.indexOf(token); i >= 0; i = text.indexOf(token, i + token.length())) {
			n++;
		}
		return n;
	}

	@Test
	@DisplayName("두 전송 경로는 생각 강도를 상태의 한 함수로만 싣는다 — 직접 put 하는 경로가 없다")
	void send_paths_use_single_apply_function() throws IOException {
		String manager = read(MANAGER_SOURCE);
		String view = read(VIEW_SOURCE);

		assertTrue(count(manager, "reasoningEffortState.applyToChatRequestData(") >= 2,
			"전송 경로(일반·턴 도중 입력 포함 경로) 둘 다 같은 함수를 거쳐야 한다");
		assertFalse(manager.contains("put(\"reasoningEffort\""),
			"매니저가 생각 강도를 직접 싣는 경로가 있으면 오버라이드 판정을 우회한다");
		assertFalse(view.contains("put(\"reasoningEffort\""),
			"뷰가 생각 강도를 직접 싣는 경로가 있으면 오버라이드 판정을 우회한다");
	}

	@Test
	@DisplayName("모델 선택 setter 는 data.model 을 싣는 값과 같은 값을 생각 강도 상태에 넘긴다")
	void manager_forwards_model_to_effort_state() throws IOException {
		String manager = read(MANAGER_SOURCE);
		int start = manager.indexOf("public void setSelectedModel(");
		int end = manager.indexOf("\n    }\n", start);

		assertTrue(start >= 0 && end > start, "setSelectedModel 을 찾지 못함");
		assertTrue(manager.substring(start, end).contains("reasoningEffortState.setModelOverride(this.selectedModel)"),
			"모델 선택이 바뀌면 생각 강도 상태에도 같은 값이 전해져야 한다");
	}

	@Test
	@DisplayName("뷰는 모델 선택이 바뀌면 생각 강도 상태를 웹뷰에 다시 push 한다")
	void view_pushes_effort_state_when_model_changes() throws IOException {
		String view = read(VIEW_SOURCE);
		int start = view.indexOf("public void setSelectedModel(");
		int end = view.indexOf("\n\t}\n", start);

		assertTrue(start >= 0 && end > start, "setSelectedModel 을 찾지 못함");
		String body = view.substring(start, end);
		assertTrue(body.contains("websocketManager.setSelectedModel("), "매니저에 모델을 전달해야 한다");
		assertTrue(body.contains("pushReasoningEffortStateToBrowser()"), "숨김·복원 상태를 push 해야 한다");
		assertTrue(view.contains("\"davisSelectModelOverride\""),
			"웹뷰가 모델 선택을 Java 에 알리는 브릿지가 등록돼야 한다");
	}
}
