package com.skax.davis.runtime;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RuntimeLaunchCommand} 실제 프로세스 spawn 통합 테스트 (DC-1402).
 *
 * <p>공백·작은따옴표·한글이 포함된 경로에 더미 실행 파일을 두고,
 * {@code RuntimeLaunchCommand.build(...)}로 만든 인자 배열을 {@link ProcessBuilder}로 <b>실제로
 * 실행</b>해 다음을 검증한다:
 * <ol>
 *   <li>특수문자 경로에서도 셸(/bin/sh -c) 없이 정상 기동된다 (exit 0) — 따옴표 깨짐·실행 실패 없음</li>
 *   <li>전달 인자가 셸 해석 없이 리터럴로 프로세스에 도달한다</li>
 * </ol>
 *
 * <p>{@code RuntimeManager}(OSGi/Platform 의존)를 거치지 않고 순수 {@code RuntimeLaunchCommand} +
 * {@code ProcessBuilder}만 쓰므로 단위 테스트 환경에서 실행 가능하다.
 */
class RuntimeLaunchCommandIntegrationTest {

    private static final boolean IS_WINDOWS =
        System.getProperty("os.name", "").toLowerCase().contains("win");

    @Test
    @DisplayName("공백·작은따옴표·한글 경로의 실행 파일을 셸 없이 spawn하고 인자를 리터럴로 전달한다")
    void spawnsFromSpecialCharPathWithLiteralArgs(@TempDir Path tmp) throws Exception {
        // 실행 파일 디렉토리: 공백 + 작은따옴표 + 한글 (버그가 나던 조건을 실제 경로로 재현)
        Path exeDir = tmp.resolve("공간 있는 'davis 폴더");
        Files.createDirectories(exeDir);
        Path exe = exeDir.resolve(IS_WINDOWS ? "davis-runtime.bat" : "davis-runtime");
        Path argsOut = tmp.resolve("args.out");
        writeDummyExecutable(exe, IS_WINDOWS);

        int port = 8042;
        // --instance-dir 값에도 공백·작은따옴표 포함. (Windows echo 라운드트립 안정화를 위해
        // 한글은 POSIX에서만 포함; 한글 경로 실행 자체는 위 exeDir로 이미 검증된다.)
        String instanceDir = (IS_WINDOWS
            ? tmp.resolve("inst 'dir 8042")
            : tmp.resolve("인스턴스 'dir 8042")).toString();

        List<String> command = RuntimeLaunchCommand.build(exe.toString(), port, instanceDir);

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.environment().put("ARGS_OUT", argsOut.toString());
        pb.redirectErrorStream(true);
        Process p = pb.start();

        assertTrue(p.waitFor(30, TimeUnit.SECONDS), "프로세스가 30초 내 종료되어야 한다");
        assertEquals(0, p.exitValue(),
            "특수문자(공백·따옴표·한글) 경로에서 셸 없이 정상 실행되어야 한다 (exit 0)");

        assertTrue(Files.exists(argsOut), "더미 실행 파일이 실제 실행되어 인자 파일을 남겨야 한다");
        List<String> received = Files.readAllLines(argsOut, StandardCharsets.UTF_8)
            .stream().map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toList());

        assertEquals(List.of("--port", "8042", "--instance-dir", instanceDir), received,
            "인자가 셸 해석 없이 리터럴로 전달되어야 한다");
    }

    /**
     * argv를 한 줄에 하나씩 $ARGS_OUT 파일에 기록하고 exit 0 하는 더미 실행 파일을 만든다.
     * (프로그램명 index 0은 argv에 포함되지 않으므로, 기록되는 것은 build()의 4개 전달 인자다.)
     */
    private void writeDummyExecutable(Path exe, boolean windows) throws IOException {
        if (windows) {
            // 주의(bat 함정): '>' 바로 앞의 숫자는 파일 핸들로 해석되므로, echo 뒤에 공백을 두어
            // 리다이렉트 앞이 숫자가 되지 않게 한다(읽을 때 trim). chcp도 공백 뒤 리다이렉트.
            String bat = "@echo off\r\n"
                + "chcp 65001 >nul\r\n"
                + "break>\"%ARGS_OUT%\"\r\n"
                + ":loop\r\n"
                + "if \"%~1\"==\"\" goto end\r\n"
                + "echo:%~1 >>\"%ARGS_OUT%\"\r\n"
                + "shift\r\n"
                + "goto loop\r\n"
                + ":end\r\n";
            Files.write(exe, bat.getBytes(StandardCharsets.UTF_8));
        } else {
            String sh = "#!/bin/sh\n"
                + ": > \"$ARGS_OUT\"\n"
                + "for a in \"$@\"; do printf '%s\\n' \"$a\" >> \"$ARGS_OUT\"; done\n"
                + "exit 0\n";
            Files.write(exe, sh.getBytes(StandardCharsets.UTF_8));
            exe.toFile().setExecutable(true, false);
        }
    }
}
