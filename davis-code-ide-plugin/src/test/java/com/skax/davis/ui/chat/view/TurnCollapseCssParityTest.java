package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertFalse;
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

    /**
     * 턴 헤더 레이아웃·구분자. 테마 파일 한쪽에만 있으면 반대 테마에서 에이전트명·step 수·경과시간이
     * 간격과 가운뎃점 없이 붙어 그려진다. 색은 테마 파일에 둔다.
     */
    private static final String[] HEADER_STRUCTURAL_RULES = {
            ".cc-turn-header",
            ".cc-turn--toggleable > .cc-turn-header",
            ".cc-turn-agent",
            ".cc-turn-step-count,\n.cc-turn-time",
            ".cc-turn-step-count::before,\n.cc-turn-time::before",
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

    @Test
    void headerStructuralRulesLiveInSharedBaseCss() throws IOException {
        String base = load("chatview.base.css");
        for (String selector : HEADER_STRUCTURAL_RULES) {
            assertTrue(ruleBlock(base, selector) != null,
                    "chatview.base.css 에 턴 헤더 구조 규칙 누락: " + selector);
        }
        assertTrue(ruleBlock(base, ".cc-turn-header").contains("display: flex"),
                "턴 헤더 flex 레이아웃이 base 에 없다");
        assertTrue(ruleBlock(base, ".cc-turn-step-count::before,\n.cc-turn-time::before").contains("content: '· '"),
                "step 수·경과시간 앞 가운뎃점 구분자가 base 에 없다");
    }

    @Test
    void themeFilesKeepOnlyColorForHeaderRules() throws IOException {
        for (String themeFile : new String[] { "chatview.css", "chatview.light.css" }) {
            String css = load(themeFile);
            for (String selector : HEADER_STRUCTURAL_RULES) {
                String block = ruleBlock(css, selector);
                if (block == null) {
                    continue;
                }
                for (String declaration : block.split(";")) {
                    String property = declaration.contains(":") ? declaration.split(":")[0].trim() : "";
                    assertTrue(property.isEmpty() || property.equals("color"),
                            themeFile + " 의 " + selector + " 가 색 외 속성(" + property + ")을 정의 — base 단일 정의로 유지할 것");
                }
            }
        }
    }

    /**
     * chatview.css 는 다크 테마 전용이라 라이트 테마에서는 로드되지 않고, body 에 theme-light 클래스를
     * 붙이는 코드도 없다. 이 파일 안의 body.theme-light 접두사 규칙은 어느 테마에서도 적용되지 않으므로
     * 라이트 테마 색은 chatview.light.css 에만 둔다.
     */
    @Test
    void darkThemeCssHasNoLightThemePrefixedRules() throws IOException {
        String css = load("chatview.css").replace("\r\n", "\n");
        Matcher m = Pattern.compile("(?m)^.*body\\.theme-light.*$").matcher(css);
        String offending = m.find() ? m.group().trim() : "";
        assertTrue(offending.isEmpty(),
                "chatview.css 는 다크 테마 전용 — body.theme-light 규칙은 적용되지 않는다. 라이트 색은 chatview.light.css 에 둘 것: "
                        + offending);
    }

    /** 줄 첫머리에서 selector 로 시작하는 규칙 블록의 선언부. 없으면 null. hover 등 파생 셀렉터는 매칭하지 않는다. */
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
