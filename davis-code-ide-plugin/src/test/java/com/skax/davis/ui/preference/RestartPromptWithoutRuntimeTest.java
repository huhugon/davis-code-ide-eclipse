package com.skax.davis.ui.preference;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * 런타임이 설치되지 않았으면 설정 저장 뒤 "Runtime 재시작" 을 묻지 않는다 (DC-3089).
 *
 * <p>첫 License Key·Admin Backend URL 저장처럼 런타임이 없는 상태에서도 {@code performOk} 가 Admin URL 변경만 보고
 * 재시작 확인 창을 띄웠다. 끌 런타임이 없으니 물을 것도 없다 — 런타임은 채팅 창의 "설치" 로 새 설정을 읽어 뜬다.
 * 외부 런타임 모드는 설치본과 무관하게 재연결을 묻는다. 설정 화면은 SWT 의존이라 소스로 확인한다.</p>
 */
class RestartPromptWithoutRuntimeTest {

    private static final Path PAGE = Paths.get("src/main/java/com/skax/davis/ui/preference/DavisPreferencePage.java");

    private static String read(Path path) throws IOException {
        assertTrue(Files.exists(path), "소스 없음: " + path.toAbsolutePath());
        // Windows 체크아웃(CRLF)에서도 같은 기준으로 비교한다
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    void restartIsNotOfferedWhenNoRuntimeIsInstalled() throws IOException {
        String source = read(PAGE);
        int start = source.indexOf("public boolean performOk()");
        assertTrue(start >= 0, "performOk 를 찾지 못함");
        int guard = source.indexOf("if (!external && !RuntimeManager.getInstance().isInstalled()) {", start);
        int dialog = source.indexOf("MessageDialog.openQuestion(", start);
        assertTrue(guard > start && guard < dialog,
                "외부 런타임 모드가 아니고 설치본이 없으면 재시작 확인 창을 띄우기 전에 돌아가야 한다");
    }
}
