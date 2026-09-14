package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link RuntimeArchiveName} 단위 테스트. 세 IDE 가 같은 파일명 규칙을 쓰므로 표를 바꾸면 다른 IDE 의 표도 함께 맞춘다.
 */
class RuntimeArchiveNameTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        // CI 산출물 이름: davis-runtime-<플랫폼>-<버전>
        "davis-runtime-windows-3.5.2.zip, 3.5.2",
        "davis-runtime-macos-arm64-3.5.2.tar.gz, 3.5.2",
        "davis-runtime-macos-x64-3.5.2.tar.gz, 3.5.2",
        "davis-runtime-macos-x64-3.5.2.tgz, 3.5.2",
        "davis-runtime-macos-arm64-3.5.2-dev.202609120514.tar.gz, 3.5.2-dev.202609120514",
        "davis-runtime-macos-arm64-3.5.2-sample-corp.tar.gz, 3.5.2-sample-corp",
        "davis-runtime-windows-3.5.2-rc.sample-corp.202609141530.zip, 3.5.2-rc.sample-corp.202609141530",
        // 예전 이름: davis-runtime-<버전>-<플랫폼> (macos·linux·darwin 은 예전 이름에서만 읽는다)
        "davis-runtime-3.5.2-macos.zip, 3.5.2",
        "davis-runtime-2.0.0.202601090946-windows.zip, 2.0.0.202601090946",
        "davis-runtime-3.5.2-linux.tar.gz, 3.5.2",
        "davis-runtime-3.5.2-darwin.tar.gz, 3.5.2",
        "davis-runtime-3.5.2-sample-corp-macos-arm64.tar.gz, 3.5.2-sample-corp",
        "davis-runtime-3.5.2-rc.sample-corp.202609141530-windows.zip, 3.5.2-rc.sample-corp.202609141530",
        // 플랫폼 없는 이름
        "davis-runtime-3.5.2.zip, 3.5.2",
        // 브라우저 중복 다운로드 접미사
        "davis-runtime-windows-3.5.2 (1).zip, 3.5.2",
        "davis-runtime-macos-arm64-3.5.2-sample-corp (12).tar.gz, 3.5.2-sample-corp",
        "davis-runtime-3.5.2-macos (2).zip, 3.5.2",
        // .tar.gz 사이에 붙은 중복 다운로드 접미사 — .tar (<숫자>).gz 는 .tar.gz 로 본다
        "davis-runtime-macos-arm64-3.5.2.tar (1).gz, 3.5.2",
        "davis-runtime-3.5.2-macos.tar (2).gz, 3.5.2",
        // 버전을 읽을 수 없는 이름
        "3.5.2-macos.zip, 3.5.2",
        "macos-arm64-3.5.2.tar.gz, 3.5.2",
        "3.5.2-dev.202609120514-windows.zip, 3.5.2-dev.202609120514",
        "my runtime.zip, local",
        "davis-runtime.zip, local",
        "davis-runtime, local",
        "my-runtime.tar.gz, local",
        "davis-runtime-macos-arm64.tar.gz, local",
        "davis-runtime-macos-arm64-latest.tar.gz, local",
        "davis-runtime-macos-arm64-3.5.2-.tar.gz, local",
    })
    void readsVersionFromFileName(String fileName, String expected) {
        assertEquals(expected, RuntimeArchiveName.versionOf(fileName));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "davis-runtime-macos-arm64-3.5.2..1.tar.gz",
        "davis-runtime-windows-3.5 .2.zip",
        "davis-runtime-windows-3.5.2/1.zip",
        "davis-runtime-windows-3.5.2\\1.zip",
        "davis-runtime-windows-../../3.5.2.zip",
        "davis-runtime-3.5.2..1-macos.zip",
        "3.5.2..1-macos.zip",
    })
    void rejectsVersionUnusableAsDirectoryName(String fileName) {
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> RuntimeArchiveName.versionOf(fileName));

        // 원인과 사용자가 할 일을 함께 알린다
        assertTrue(error.getMessage().contains("디렉터리 이름으로 쓸 수 없습니다"), error.getMessage());
        assertTrue(error.getMessage().contains("배포된 이름"), error.getMessage());
    }
}
