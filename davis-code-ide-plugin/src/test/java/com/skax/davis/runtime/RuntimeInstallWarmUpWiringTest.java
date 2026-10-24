package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * 설치·버전 변경은 풀린 런타임을 설치 잠금 전에 {@code --self-check} 로 한 번 예열한다 — CLI·데스크톱·VS Code 와 같은 방식.
 *
 * <p>새 버전의 첫 실행은 운영체제가 번들의 확장 모듈을 파일마다 검사해(Windows Defender·macOS 서명 검사) 오래 걸린다.
 * 예열은 그 검사를 기동이 아니라 설치 단계로 옮긴다. 잠금({@link RuntimeVersionInstall#commit}) 전에 해야 오래 걸려도 다른
 * 클라이언트의 설치를 막지 않는다. {@code RuntimeManager} 는 Platform 의존이라 순수 JUnit 으로 설치를 태울 수 없어 호출
 * 순서를 소스로 확인한다. 예열 자체의 동작은 {@code RuntimeWarmUpTest} 가 실제 프로세스로 확인한다.</p>
 */
class RuntimeInstallWarmUpWiringTest {

    private static final Path MANAGER = Paths.get("src/main/java/com/skax/davis/runtime/RuntimeManager.java");

    @Test
    void installArchiveWarmsUpTheUnpackedRuntimeBeforeTakingTheInstallLock() throws IOException {
        assertTrue(Files.isRegularFile(MANAGER), "소스 없음: " + MANAGER.toAbsolutePath());
        String source = new String(Files.readAllBytes(MANAGER), StandardCharsets.UTF_8).replace("\r\n", "\n");

        int start = source.indexOf("public RuntimeVersionInstall.Outcome installArchive(");
        assertTrue(start >= 0, "installArchive 를 찾지 못함");
        int unpacked = source.indexOf("layout.installedExecutable(unpacked)", start);
        int warmUp = source.indexOf("RuntimeWarmUp.warmUp(executable", start);
        int commit = source.indexOf("RuntimeVersionInstall.commit(", start);
        assertTrue(unpacked > start && commit > unpacked, "installArchive 의 구조가 바뀌었다 — 시험을 다시 맞춘다");
        assertTrue(warmUp > unpacked && warmUp < commit,
                "풀린 실행 파일을 확인한 뒤, 설치 잠금(commit) 전에 예열해야 한다");
    }
}
