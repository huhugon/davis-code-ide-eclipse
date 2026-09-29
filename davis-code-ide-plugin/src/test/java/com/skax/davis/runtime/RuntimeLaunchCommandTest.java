package com.skax.davis.runtime;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link RuntimeLaunchCommand#build(String, int, String)} 단위 테스트 (DC-1402).
 *
 * <p>명령을 셸(/bin/sh -c) 문자열이 아니라 인자 배열로 구성하므로, 경로에 공백·작은따옴표·한글이
 * 있어도 셸 해석 없이 리터럴로 전달된다. 아래 케이스는 "인자가 리터럴로 보존되고 추가로 쪼개지지
 * 않음"을 단언해 따옴표 깨짐(실행 실패·명령 주입) 재발을 가드한다.
 *
 * <p>순수 로직이라 OSGi/Eclipse Platform 컨텍스트 없이 실행된다.
 */
class RuntimeLaunchCommandTest {

    @Test
    @DisplayName("평범한 경로 — 인자 배열이 순서대로 정확히 구성된다")
    void buildsPlainCommand() {
        List<String> cmd = RuntimeLaunchCommand.build("/opt/davis/davis-runtime", 8000, "/home/u/.davis-code/instances/8000");

        assertEquals(
            List.of("/opt/davis/davis-runtime", "--port", "8000", "--instance-dir", "/home/u/.davis-code/instances/8000"),
            cmd
        );
    }

    @Test
    @DisplayName("공백 포함 경로 — 쪼개짐/이스케이프 없이 리터럴로 유지된다")
    void keepsSpacesLiteral() {
        String exe = "/Users/a b/Davis Code/davis-runtime";
        String dir = "/Users/a b/.davis-code/instances/8000";
        List<String> cmd = RuntimeLaunchCommand.build(exe, 8000, dir);

        assertEquals(5, cmd.size());
        assertEquals(exe, cmd.get(0));
        assertEquals("--instance-dir", cmd.get(3));
        assertEquals(dir, cmd.get(4));
    }

    @Test
    @DisplayName("작은따옴표 포함 경로 — 따옴표가 그대로 보존되고 추가 인자로 분해되지 않는다 (핵심 회귀)")
    void keepsSingleQuoteLiteral() {
        String exe = "/Users/o'brien/davis-runtime";
        String dir = "/Users/o'brien/.davis-code/instances/8000";
        List<String> cmd = RuntimeLaunchCommand.build(exe, 8000, dir);

        assertEquals(5, cmd.size());
        assertEquals(exe, cmd.get(0));
        assertEquals(dir, cmd.get(4));
    }

    @Test
    @DisplayName("한글 포함 경로 — 리터럴로 유지된다")
    void keepsKoreanLiteral() {
        String exe = "/Users/사용자/데이비스 코드/davis-runtime";
        String dir = "/Users/사용자/.davis-code/instances/8000";
        List<String> cmd = RuntimeLaunchCommand.build(exe, 8000, dir);

        assertEquals(5, cmd.size());
        assertEquals(exe, cmd.get(0));
        assertEquals(dir, cmd.get(4));
    }

    @Test
    @DisplayName("포트는 문자열로 변환되어 --port 뒤에 온다")
    void portConvertedToStringAfterFlag() {
        List<String> cmd = RuntimeLaunchCommand.build("/opt/davis/davis-runtime", 8042, "/tmp/inst");

        assertEquals("--port", cmd.get(1));
        assertEquals("8042", cmd.get(2));
    }

    @Test
    @DisplayName("새 세션 요청 — Runtime 이 읽는 변수 이름과 값 그대로 넣는다")
    void requestsNewSessionWithRuntimeContract() {
        Map<String, String> env = new HashMap<>();
        env.put("PORT", "8000");

        RuntimeLaunchCommand.requestNewSession(env);

        // Runtime(run.py)이 정본이다 — 이름·값이 바뀌면 조용히 예전 동작(같은 그룹)으로 돌아간다
        assertEquals("1", env.get("DAVIS_RUNTIME_NEW_SESSION"));
        assertEquals("8000", env.get("PORT"));
    }
}
