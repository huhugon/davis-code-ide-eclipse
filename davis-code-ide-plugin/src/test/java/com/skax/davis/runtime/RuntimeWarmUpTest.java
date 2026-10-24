package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link RuntimeWarmUp} — 설치한 런타임을 {@code --self-check} 로 한 번 실행한 결과. 가짜 런타임은 셸 스크립트라 POSIX 에서만 돈다.
 *
 * <p>시간 초과 때 손자 프로세스까지 끝내는지가 핵심이다 — 남으면 Windows 에서 이어지는 설치 폴더 이동이 막힌다.</p>
 */
@DisabledOnOs(OS.WINDOWS)
class RuntimeWarmUpTest {

    @TempDir
    Path dir;

    private Path script(String name, String body) throws IOException {
        Path file = dir.resolve(name);
        Files.write(file, ("#!/bin/sh\n" + body).getBytes(StandardCharsets.UTF_8));
        assertTrue(file.toFile().setExecutable(true));
        return file;
    }

    @Test
    void successReportsElapsedSecondsAndPassesOnlySelfCheck() throws IOException {
        Path args = dir.resolve("args.txt");
        Path exe = script("ok", "printf '%s\\n' \"$@\" > " + args + "\nexit 0\n");

        RuntimeWarmUp.Result result = RuntimeWarmUp.warmUp(exe, Duration.ofSeconds(30));

        assertTrue(result.isOk(), result.getDetail());
        assertTrue(result.getDetail().matches("\\d+s"), result.getDetail());
        assertEquals("--self-check", new String(Files.readAllBytes(args), StandardCharsets.UTF_8).trim());
    }

    @Test
    void nonZeroExitKeepsOnlyTheTailOfTheOutput() throws IOException {
        Path exe = script("fails", "i=0; while [ $i -lt 400 ]; do printf A; i=$((i+1)); done\n"
                + "echo\necho 'SUMMARY: 2 failed'\nexit 2\n");

        RuntimeWarmUp.Result result = RuntimeWarmUp.warmUp(exe, Duration.ofSeconds(30));

        assertFalse(result.isOk());
        assertTrue(result.getDetail().startsWith("--self-check exited with code 2"), result.getDetail());
        assertTrue(result.getDetail().contains("SUMMARY: 2 failed"), result.getDetail());
        assertTrue(result.getDetail().length() < 400, "출력 앞부분까지 담았다: " + result.getDetail().length());
    }

    @Test
    void timeoutKillsTheWholeProcessTree() throws Exception {
        Path pidFile = dir.resolve("grandchild.pid");
        Path exe = script("hangs", "sleep 60 &\necho $! > " + pidFile + "\nsleep 60\n");

        // 한도를 3초로 둔다 — 병렬 빌드 부하에서 짧은 한도면 손자를 띄우기 전에 끝나 트리 종료를 확인하지 못한다
        RuntimeWarmUp.Result result = RuntimeWarmUp.warmUp(exe, Duration.ofSeconds(3));

        assertFalse(result.isOk());
        assertEquals("did not exit within 3s", result.getDetail());
        assertTrue(Files.exists(pidFile), "한도 안에 손자 프로세스가 뜨지 않았다");
        long grandchild = Long.parseLong(new String(Files.readAllBytes(pidFile), StandardCharsets.UTF_8).trim());
        boolean gone = false;
        for (int i = 0; i < 20 && !gone; i++) {
            Optional<ProcessHandle> handle = ProcessHandle.of(grandchild);
            gone = handle.isEmpty() || !handle.get().isAlive();
            if (!gone) {
                Thread.sleep(100);
            }
        }
        assertTrue(gone, "손자 프로세스가 남았다: " + grandchild);
    }

    @Test
    void unrunnableExecutableReturnsFailureInsteadOfThrowing() throws IOException {
        Path plain = dir.resolve("plain");
        Files.write(plain, "not a script\n".getBytes(StandardCharsets.UTF_8));
        assertTrue(plain.toFile().setExecutable(true));
        Path missing = dir.resolve("missing");

        // 사유 문구는 단정하지 않는다 — shebang 없는 파일은 플랫폼에 따라 실행 오류이거나 셸이 대신 실행해 종료 코드로 끝난다
        for (Path exe : new Path[] {plain, missing}) {
            RuntimeWarmUp.Result result = RuntimeWarmUp.warmUp(exe, Duration.ofSeconds(30));
            assertFalse(result.isOk(), exe.toString());
            assertFalse(result.getDetail().isEmpty(), exe.toString());
        }
    }
}
