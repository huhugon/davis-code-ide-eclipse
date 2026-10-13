package com.skax.davis.ui.chat.view.function;

/**
 * 승인 창의 후속 처리 선택값(JS)을 Runtime tool_approval_response.followUp 값으로 바꾼다.
 * SWT·로거 의존이 없는 순수 로직이라 단위 테스트 대상이다(AGENTS.md 함정 11).
 *
 *   none        → null (이번만 — 허용 룰 등록 없음)
 *   session     → "session_allow" (이 대화에서 이 도구 허용, run_command 는 승인한 명령 형태만)
 *   allCommands → "session_allow_all_commands" (DC-2013: 이 대화의 run_command 를 명령 형태 제한 없이 허용,
 *                 위험 명령 재확인은 Runtime 이 계속 한다)
 *   local       → "local_allow" (이 PC·프로젝트에서 항상 허용)
 *
 * 거부(approved=false)면 선택값과 관계없이 null 이다.
 */
final class ToolApprovalFollowUp {

    private ToolApprovalFollowUp() {
    }

    static String toRuntimeFollowUp(boolean approved, String followUpChoice) {
        if (!approved || followUpChoice == null) {
            return null;
        }
        switch (followUpChoice) {
            case "local":
                return "local_allow";
            case "session":
                return "session_allow";
            case "allCommands":
                return "session_allow_all_commands";
            default:
                return null;
        }
    }
}
