package com.skax.davis.commands;

import java.util.Map;

/**
 * 차단 사유({@code reason.safety_check})의 사람용 한국어 유형 라벨.
 *
 * <p>Runtime 이 주는 {@code message} 는 LLM 이 같은 실수를 반복하지 않도록 쓴 영어
 * 지시문이다(그래프 경로의 차단 ToolMessage 가 같은 문자열을 쓴다). 그 문구는 건드리지
 * 않고, 사람에게 보이는 자리에서만 유형을 앞에 붙여 "무엇 때문에 막혔는지"를 먼저 읽히게 한다.
 */
public final class CommandDenyText {

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("path_outside_workspace", "워크스페이스 밖 경로"),
            Map.entry("unsafe_system_root", "시스템 보호 경로"),
            Map.entry("sensitive_file", "민감 파일"),
            Map.entry("destructive_command", "위험한 명령"),
            Map.entry("dangerous_shell_syntax", "위험한 셸 구문"),
            Map.entry("env_bypass", "환경변수 우회"),
            Map.entry("guardrail_pattern", "관리자 차단 패턴"),
            Map.entry("unvalidated_script_exec", "검증 불가 스크립트"),
            Map.entry("remote_fetch_exec", "원격 코드 실행"),
            Map.entry("arbitrary_command_execution", "임의 명령 실행"),
            Map.entry("url_scheme", "URL 스킴"),
            Map.entry("inline_code", "인라인 코드 실행"),
            Map.entry("null_byte", "NULL 바이트"),
            Map.entry("command_parse_error", "명령 해석 실패"),
            Map.entry("path_structure_error", "경로 구조 오류"),
            Map.entry("ide_no_interrupt_capability", "승인 창을 띄울 수 없음")
    );

    private CommandDenyText() {
    }

    /**
     * 차단 알림 문구를 만든다 — {@code [유형] 사유} 형태.
     *
     * <p>매핑에 없는 safety_check 는 라벨 없이 사유만 돌려준다. Runtime 이 새 유형을
     * 추가했을 때 표시가 통째로 사라지는 것보다 낫다.
     */
    public static String format(String message, String safetyCheck, String fallback) {
        String body = (message == null || message.isBlank()) ? fallback : message.trim();
        String label = safetyCheck == null ? null : LABELS.get(safetyCheck);
        return label == null ? body : "[" + label + "] " + body;
    }
}
