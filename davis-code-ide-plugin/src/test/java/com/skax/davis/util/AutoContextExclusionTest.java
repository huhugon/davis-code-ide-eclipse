package com.skax.davis.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 자동 컨텍스트(최근 수정 파일) — 포커스된 에디터의 파일은 최근 수정 목록에 있어도 들어가지 않고,
 * 나머지 최근 수정 파일은 그대로 들어간다.
 */
@DisplayName("자동 컨텍스트에서 포커스 파일 제외")
class AutoContextExclusionTest {

	private static EditorInfoExtractor.EditorInfo info(String focusedPath, String... attached) {
		EditorInfoExtractor.EditorInfo info = new EditorInfoExtractor.EditorInfo();
		info.focusedEditorFilePath = focusedPath;
		for (String path : attached) {
			info.contextFiles.add(new EditorInfoExtractor.ContextFile(path, "file"));
		}
		return info;
	}

	@Test
	@DisplayName("제외 목록에는 직접 첨부한 파일과 포커스된 에디터의 파일이 들어간다")
	void excludeListHasAttachedAndFocusedFiles() {
		List<String> exclude = info("/w/app/Focused.java", "/w/app/Attached.java").autoContextExcludePaths();

		assertEquals(List.of("/w/app/Attached.java", "/w/app/Focused.java"), exclude);
	}

	@Test
	@DisplayName("포커스된 에디터가 없으면 첨부한 파일만 제외한다")
	void noFocusedEditorExcludesOnlyAttached() {
		assertEquals(List.of("/w/app/Attached.java"), info(null, "/w/app/Attached.java").autoContextExcludePaths());
		assertEquals(List.of("/w/app/Attached.java"), info("", "/w/app/Attached.java").autoContextExcludePaths());
		assertEquals(List.of(), info(null).autoContextExcludePaths());
	}

	@Test
	@DisplayName("포커스 파일은 최근 수정 목록에서 빠지고, 나머지 최근 수정 파일은 최신 순 그대로 들어간다")
	void focusedFileIsDroppedAndOthersKeepOrder() {
		List<String> newestFirst = List.of("/w/app/Recent1.java", "/w/app/Focused.java", "/w/app/Recent2.java");

		List<String> result = RecentFileSelector.select(newestFirst, null,
			info("/w/app/Focused.java").autoContextExcludePaths(), 10);

		assertEquals(List.of("/w/app/Recent1.java", "/w/app/Recent2.java"), result);
	}

	@Test
	@DisplayName("직접 첨부한 파일은 계속 빠진다")
	void attachedFilesAreStillDropped() {
		List<String> newestFirst = List.of("/w/app/Attached.java", "/w/app/Recent.java");

		List<String> result = RecentFileSelector.select(newestFirst, null,
			info("/w/app/Focused.java", "/w/app/Attached.java").autoContextExcludePaths(), 10);

		assertEquals(List.of("/w/app/Recent.java"), result);
	}

	@Test
	@DisplayName("프로젝트 범위 제한은 그대로이고, 상한(10개)은 포커스 파일을 뺀 뒤 채운다")
	void projectScopeAndCapAreUnchanged() {
		List<String> newestFirst = new ArrayList<>();
		newestFirst.add("/w/app/Focused.java");
		newestFirst.add("/w/other/Outside.java");
		for (int i = 1; i <= 12; i++) {
			newestFirst.add("/w/app/R" + i + ".java");
		}

		List<String> result = RecentFileSelector.select(newestFirst, "/w/app",
			info("/w/app/Focused.java").autoContextExcludePaths(), 10);

		assertEquals(10, result.size());
		assertEquals("/w/app/R1.java", result.get(0));
		assertEquals("/w/app/R10.java", result.get(9));
	}

	@Test
	@DisplayName("제외 목록이 null 이어도 그대로 고른다")
	void nullExcludeListIsAllowed() {
		assertEquals(List.of("/w/app/A.java"),
			RecentFileSelector.select(List.of("/w/app/A.java"), null, null, 10));
	}
}
