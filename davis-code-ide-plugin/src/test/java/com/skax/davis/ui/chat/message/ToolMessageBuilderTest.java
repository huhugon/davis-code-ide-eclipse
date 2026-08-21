package com.skax.davis.ui.chat.message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ToolMessage.Builder — 도구 실행 결과 메시지 구성 테스트.
 * 도구명, 상태, 섹션 관리 검증.
 */
class ToolMessageBuilderTest {

	@Test
	@DisplayName("Builder로 기본 ToolMessage 생성")
	void builder_createsBasicToolMessage() {
		// Arrange
		String toolName = "read_file";

		// Act
		ToolMessage msg = ToolMessage.builder()
			.toolName(toolName)
			.build();

		// Assert
		assertNotNull(msg);
		assertNotNull(msg.getId());
		assertEquals(toolName, msg.getToolName());
		assertEquals(ToolMessage.Status.RUNNING, msg.getStatus());
		assertFalse(msg.isExpanded());
	}

	@Test
	@DisplayName("Builder setStatus — 상태 변경 (SUCCESS)")
	void builder_setStatus_success() {
		// Act
		ToolMessage msg = ToolMessage.builder()
			.toolName("run_code")
			.status(ToolMessage.Status.SUCCESS)
			.build();

		// Assert
		assertEquals(ToolMessage.Status.SUCCESS, msg.getStatus());
	}

	@Test
	@DisplayName("Builder setStatus — 상태 변경 (ERROR)")
	void builder_setStatus_error() {
		// Act
		ToolMessage msg = ToolMessage.builder()
			.toolName("execute")
			.status(ToolMessage.Status.ERROR)
			.build();

		// Assert
		assertEquals(ToolMessage.Status.ERROR, msg.getStatus());
	}

	@Test
	@DisplayName("Builder addTextSection — 텍스트 섹션 추가")
	void builder_addTextSection() {
		// Arrange & Act
		ToolMessage msg = ToolMessage.builder()
			.toolName("read_file")
			.addTextSection("File Content", "hello world")
			.build();

		// Assert
		List<ToolMessage.Section> sections = msg.getSections();
		assertEquals(1, sections.size());
		assertEquals("File Content", sections.get(0).getLabel());
		assertEquals("hello world", sections.get(0).getContent());
		assertEquals(ToolMessage.SectionType.TEXT, sections.get(0).getType());
	}

	@Test
	@DisplayName("Builder addCodeSection — 코드 섹션 추가 (언어 지정)")
	void builder_addCodeSection_withLanguage() {
		// Arrange & Act
		String code = "def hello():\n    print('hello')";
		ToolMessage msg = ToolMessage.builder()
			.toolName("run_code")
			.addCodeSection("Python Output", code, "python")
			.build();

		// Assert
		List<ToolMessage.Section> sections = msg.getSections();
		assertEquals(1, sections.size());
		assertEquals("Python Output", sections.get(0).getLabel());
		assertEquals(code, sections.get(0).getContent());
		assertEquals(ToolMessage.SectionType.CODE, sections.get(0).getType());
		assertEquals("python", sections.get(0).getLanguage());
	}

	@Test
	@DisplayName("Builder addJsonSection — JSON 섹션 추가")
	void builder_addJsonSection() {
		// Arrange & Act
		java.util.Map<String, Object> jsonData = new java.util.HashMap<>();
		jsonData.put("status", "ok");
		jsonData.put("count", 42);

		ToolMessage msg = ToolMessage.builder()
			.toolName("query_database")
			.addJsonSection("Query Result", jsonData)
			.build();

		// Assert
		List<ToolMessage.Section> sections = msg.getSections();
		assertEquals(1, sections.size());
		assertEquals(ToolMessage.SectionType.JSON, sections.get(0).getType());
	}

	@Test
	@DisplayName("Builder addMetricSection — 메트릭 섹션 추가")
	void builder_addMetricSection() {
		// Arrange & Act
		ToolMessage msg = ToolMessage.builder()
			.toolName("profiler")
			.addMetricSection("Execution Time", "125ms")
			.build();

		// Assert
		List<ToolMessage.Section> sections = msg.getSections();
		assertEquals(1, sections.size());
		assertEquals(ToolMessage.SectionType.METRIC, sections.get(0).getType());
	}

	@Test
	@DisplayName("Builder 여러 섹션 추가")
	void builder_addMultipleSections() {
		// Arrange & Act
		ToolMessage msg = ToolMessage.builder()
			.toolName("analyze")
			.addTextSection("Summary", "Analysis complete")
			.addCodeSection("Code", "int x = 5;", "java")
			.addJsonSection("Details", java.util.Map.of("lines", 50))
			.build();

		// Assert
		List<ToolMessage.Section> sections = msg.getSections();
		assertEquals(3, sections.size());
		assertEquals(ToolMessage.SectionType.TEXT, sections.get(0).getType());
		assertEquals(ToolMessage.SectionType.CODE, sections.get(1).getType());
		assertEquals(ToolMessage.SectionType.JSON, sections.get(2).getType());
	}

	@Test
	@DisplayName("Builder expanded 설정")
	void builder_setExpanded() {
		// Act
		ToolMessage msg = ToolMessage.builder()
			.toolName("display")
			.expanded(true)
			.build();

		// Assert
		assertTrue(msg.isExpanded());
	}

	@Test
	@DisplayName("Builder 커스텀 ID 설정")
	void builder_customId() {
		// Arrange
		String customId = "tool-custom-123";

		// Act
		ToolMessage msg = ToolMessage.builder()
			.id(customId)
			.toolName("custom")
			.build();

		// Assert
		assertEquals(customId, msg.getId());
	}

	@Test
	@DisplayName("ToolMessage.Status enum 값 검증")
	void toolStatus_enumValues() {
		// Assert: 모든 상태 값 확인
		assertEquals("running", ToolMessage.Status.RUNNING.getValue());
		assertEquals("success", ToolMessage.Status.SUCCESS.getValue());
		assertEquals("error", ToolMessage.Status.ERROR.getValue());
	}

	@Test
	@DisplayName("ToolMessage.SectionType enum 값 검증")
	void sectionType_enumValues() {
		// Assert: 모든 섹션 타입 값 확인
		assertEquals("text", ToolMessage.SectionType.TEXT.getValue());
		assertEquals("json", ToolMessage.SectionType.JSON.getValue());
		assertEquals("code", ToolMessage.SectionType.CODE.getValue());
		assertEquals("metric", ToolMessage.SectionType.METRIC.getValue());
	}

	@Test
	@DisplayName("Builder 체이닝 유동성")
	void builder_chainability() {
		// Arrange & Act
		ToolMessage msg = ToolMessage.builder()
			.toolName("complex_tool")
			.status(ToolMessage.Status.RUNNING)
			.expanded(true)
			.addTextSection("Step 1", "Initialized")
			.addCodeSection("Implementation", "code here", "python")
			.status(ToolMessage.Status.SUCCESS)
			.build();

		// Assert
		assertEquals("complex_tool", msg.getToolName());
		assertEquals(ToolMessage.Status.SUCCESS, msg.getStatus());
		assertTrue(msg.isExpanded());
		assertEquals(2, msg.getSections().size());
	}

	@Test
	@DisplayName("ToolMessage.Section 필드 검증")
	void section_hasAllFields() {
		// Arrange
		ToolMessage.Section section = new ToolMessage.Section(
			"Label", "Content", ToolMessage.SectionType.CODE, "java");

		// Assert
		assertEquals("Label", section.getLabel());
		assertEquals("Content", section.getContent());
		assertEquals(ToolMessage.SectionType.CODE, section.getType());
		assertEquals("java", section.getLanguage());
	}
}
