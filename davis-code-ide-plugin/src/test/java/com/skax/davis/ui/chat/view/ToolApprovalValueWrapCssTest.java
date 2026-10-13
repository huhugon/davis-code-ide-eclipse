package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * 도구 승인 카드의 값(사유·경로)이 줄바꿈을 지키고 카드 폭 안에서 줄바꿈되는지 가드한다.
 *
 * 값은 textContent 로 들어가므로 white-space 가 기본값(normal)이면 사유의 줄바꿈이 공백으로 합쳐지고,
 * 공백 없는 긴 경로는 카드 밖으로 넘친다. 이 규칙은 색과 무관한 구조 규칙이라 base 에 단일 정의하고,
 * 테마 파일(base 뒤에 로드)이 같은 속성을 다시 정의해 덮지 않아야 한다.
 */
class ToolApprovalValueWrapCssTest {

    private static final String CSS_DIR = "web/css";
    private static final String SELECTOR = ".tool-approval-value";

    @Test
    void baseCssKeepsLineBreaksAndWrapsLongTokens() throws IOException {
        String block = ruleBlock(load("chatview.base.css"), SELECTOR);
        assertNotNull(block, "chatview.base.css 에 " + SELECTOR + " 규칙이 없다");
        assertTrue(block.contains("white-space: pre-wrap"), "사유의 줄바꿈을 지키는 white-space: pre-wrap 이 없다");
        assertTrue(block.contains("overflow-wrap: anywhere"), "긴 경로를 줄바꿈하는 overflow-wrap: anywhere 가 없다");
    }

    @Test
    void themeFilesDoNotOverrideWrapping() throws IOException {
        for (String themeFile : new String[] { "chatview.css", "chatview.light.css" }) {
            String block = ruleBlock(load(themeFile), SELECTOR);
            if (block == null) {
                continue;
            }
            for (String property : new String[] { "white-space", "overflow-wrap", "word-break", "word-wrap" }) {
                assertTrue(!block.contains(property + ":"),
                        themeFile + " 의 " + SELECTOR + " 가 " + property + " 를 다시 정의 — base 단일 정의로 유지할 것");
            }
        }
    }

    /** 줄 첫머리에서 selector 로 시작하는 규칙 블록의 선언부. 없으면 null. */
    private static String ruleBlock(String css, String selector) {
        Matcher m = Pattern.compile("(?m)^" + Pattern.quote(selector) + "\\s*\\{([^}]*)\\}")
                .matcher(css.replace("\r\n", "\n"));
        return m.find() ? m.group(1) : null;
    }

    private static String load(String filename) throws IOException {
        Path path = Paths.get(CSS_DIR, filename).toAbsolutePath();
        assertTrue(Files.exists(path), "CSS 파일 없음: " + path);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
