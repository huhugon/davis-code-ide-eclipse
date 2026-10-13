package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * 설치는 운영체제 보안 검사를 해제하지 않는다 — 격리 속성 제거, ad-hoc 재서명, Mark of the Web 제거 명령을 부르지 않는다.
 *
 * <p>런타임 CI 산출물은 이미 서명된 채 나오고, 설치는 아카이브를 Java 라이브러리({@link ArchiveExtractor})로 풀어 격리
 * 속성을 풀린 파일로 옮기지 않는다. 재서명은 정식 서명을 덮어써 공증을 깨뜨리고, 보안 도구가 의심 행위로 탐지한다.
 * {@code RuntimeManager} 는 Platform 의존이라 순수 JUnit 으로 설치를 태울 수 없어, 명령 문자열이 소스에 없는지 본다.</p>
 */
class RuntimeInstallNoSecurityBypassTest {

    private static final Path MAIN_SOURCES = Paths.get("src/main/java");

    /** 명령 인자로 쓰이는 따옴표 안 문자열. 주석의 설명 문장은 따옴표로 감싸지 않으므로 걸리지 않는다. */
    private static final Pattern BYPASS_COMMAND = Pattern.compile("\"(xattr|codesign|[^\"]*Unblock-File[^\"]*)\"");

    @Test
    void mainSourcesDoNotInvokeSecurityBypassCommands() throws IOException {
        assertTrue(Files.isRegularFile(MAIN_SOURCES.resolve("com/skax/davis/runtime/RuntimeManager.java")),
                "소스 경로를 못 찾으면 아무것도 검사하지 않고 통과한다");

        List<String> hits = new ArrayList<>();
        List<Path> sources;
        try (Stream<Path> walk = Files.walk(MAIN_SOURCES)) {
            sources = walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
        }
        for (Path file : sources) {
            List<String> lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                if (BYPASS_COMMAND.matcher(lines.get(i)).find()) {
                    hits.add(MAIN_SOURCES.relativize(file) + ":" + (i + 1) + ": " + lines.get(i).trim());
                }
            }
        }

        assertEquals(List.of(), hits);
    }
}
