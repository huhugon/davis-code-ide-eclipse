package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * 턴 컨테이너 접힘/펼침 CSS의 테마 패리티 가드.
 *
 * 접힘은 JS 가 .cc-turn-collapsed 클래스만 토글하고 실제 숨김·화살표 표시는 CSS 가 담당한다.
 * ChatViewHtmlLoader 는 base(chatview.base.css) + 테마 파일(다크 chatview.css / 라이트
 * chatview.light.css) 조합으로 로드하므로, 색상 무관 구조 규칙이 테마 파일 한쪽에만 있으면
 * 반대 테마에서 접힘이 조용히 깨진다. 구조 규칙은 반드시 base 에 단일 정의여야 한다.
 */
class TurnCollapseCssParityTest {

    private static final String CSS_DIR = "web/css";

    private static final String[] STRUCTURAL_SELECTORS = {
            ".cc-turn-toggle",
            ".cc-turn--toggleable > .cc-turn-header > .cc-turn-toggle",
            ".cc-turn--toggleable.cc-turn-collapsed > .cc-turn-header > .cc-turn-toggle",
            ".chat-bubble.you.cc-turn.cc-turn-collapsed > .cc-turn-step-node",
    };

    @Test
    void collapseStructuralRulesLiveInSharedBaseCss() throws IOException {
        String base = load("chatview.base.css");
        for (String selector : STRUCTURAL_SELECTORS) {
            assertTrue(base.contains(selector),
                    "chatview.base.css 에 접힘 구조 규칙 누락: " + selector);
        }
        assertTrue(base.contains(".cc-turn-collapsed > .cc-turn-step-node"),
                "접힘 시 step 노드 숨김 규칙이 base 에 없다");
    }

    @Test
    void themeFilesDoNotRedeclareCollapseStructuralRules() throws IOException {
        for (String themeFile : new String[] { "chatview.css", "chatview.light.css" }) {
            String css = load(themeFile);
            assertFalse(css.contains(".cc-turn-collapsed > .cc-turn-step-node"),
                    themeFile + " 가 step 노드 숨김 규칙을 재정의 — base 단일 정의로 유지할 것");
            assertFalse(css.contains(".cc-turn-header > .cc-turn-toggle"),
                    themeFile + " 가 토글 화살표 표시 규칙을 재정의 — base 단일 정의로 유지할 것");
        }
    }

    private static String load(String filename) throws IOException {
        Path path = Paths.get(CSS_DIR, filename).toAbsolutePath();
        assertTrue(Files.exists(path), "CSS 파일 없음: " + path);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }
}
