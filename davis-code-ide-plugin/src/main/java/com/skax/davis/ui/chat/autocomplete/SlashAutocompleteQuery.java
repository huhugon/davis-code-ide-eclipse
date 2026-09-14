package com.skax.davis.ui.chat.autocomplete;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * `/api/autocomplete/slash` 쿼리 문자열 조립.
 *
 * `workspace_path` 는 **워크스페이스 로컬 스킬(.axgentic-code/skills)의 범위**를 정한다.
 * 한 런타임에 여러 워크스페이스가 붙을 수 있어(DC-455) 이 값이 없으면 런타임은 어느
 * 워크스페이스가 물었는지 알 수 없고, 다른 워크스페이스의 스킬이 목록에 섞인다. 그
 * 스킬은 실행 경로(세션 기준)에서 찾지 못하므로 "목록에는 있는데 실행되지 않는" 상태가
 * 된다. project_id 로는 판별되지 않는다 — 프로젝트↔워크스페이스는 다대다다.
 *
 * 값은 workspace_sync 와 **같은 출처**(`WorkspaceMessageBuilder.getWorkspacePath()`)를
 * 써야 한다. 런타임이 들고 있는 문자열과 어긋나면 매칭에 실패해 로컬 스킬이 통째로 빠진다.
 *
 * `SkillsSearchProvider` 가 아니라 별도 클래스에 둔다 — 그쪽은 Eclipse 플랫폼에 의존하는
 * static 초기화(Logger)가 있어 순수 JVM 단위 테스트에서 클래스 로딩 자체가 실패한다.
 */
public final class SlashAutocompleteQuery {

	private SlashAutocompleteQuery() {
	}

	/**
	 * @return "" 또는 "?project_id=...&workspace_path=..."
	 */
	public static String build(Integer projectId, String workspacePath) {
		StringBuilder sb = new StringBuilder();
		if (projectId != null) {
			sb.append("project_id=").append(projectId);
		}
		if (workspacePath != null && !workspacePath.isEmpty()) {
			if (sb.length() > 0) {
				sb.append('&');
			}
			// 경로에 공백·한글·`&` 가 섞일 수 있다.
			sb.append("workspace_path=")
				.append(URLEncoder.encode(workspacePath, StandardCharsets.UTF_8));
		}
		return sb.length() == 0 ? "" : "?" + sb;
	}
}
