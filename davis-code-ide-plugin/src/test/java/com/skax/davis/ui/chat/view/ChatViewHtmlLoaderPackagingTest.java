package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * ChatViewHtmlLoader 가 인라인 주입하는 web/ 리소스의 플러그인 패키징 가드.
 *
 * 로더는 리소스가 없으면 error 로그만 남기고 빈 문자열을 이어붙이므로, build.properties 의
 * bin.includes 에 빠진 파일은 PDE 개발 모드(프로젝트 디렉터리가 클래스패스)에서는 정상이고
 * Tycho 로 패키징한 jar 를 설치한 환경에서만 조용히 사라진다. 공유 자산 동기화
 * (tools/sync-davis-progress.sh)로 새 IIFE 를 들여올 때 등록을 빠뜨리기 쉽다.
 */
class ChatViewHtmlLoaderPackagingTest {

    private static final Path BUILD_PROPERTIES = Paths.get("build.properties");
    private static final Path LOADER_SOURCE = Paths.get(
            "src/main/java/com/skax/davis/ui/chat/view/ChatViewHtmlLoader.java");

    private static final Pattern LOAD_RESOURCE_CALL =
            Pattern.compile("loadResourceFile[(][ ]*\"(web/[^\"]+)\"[ ]*[)]");

    @Test
    void axgenticJobsIifeIsPackaged() throws IOException {
        Set<String> includes = binIncludes();
        assertTrue(isCovered("web/js/axgentic-jobs.iife.js", includes),
                "web/js/axgentic-jobs.iife.js 가 build.properties bin.includes 에 없다 — "
                + "설치본에서 AxgenticJobs 전역이 없어 백그라운드 잡 패널이 표시되지 않는다");
    }

    @Test
    void everyResourceTheLoaderInjectsIsPackaged() throws IOException {
        Set<String> includes = binIncludes();
        List<String> loaded = loaderResources();
        assertFalse(loaded.isEmpty(), "ChatViewHtmlLoader 에서 loadResourceFile(\"web/...\") 호출을 찾지 못했다");

        List<String> missing = new ArrayList<>();
        for (String resource : loaded) {
            if (!isCovered(resource, includes)) {
                missing.add(resource);
            }
        }
        assertTrue(missing.isEmpty(),
                "ChatViewHtmlLoader 가 로드하지만 build.properties bin.includes 에 없는 리소스: " + missing);
    }

    /** bin.includes 항목이 파일 경로와 같거나, 디렉터리 항목(끝이 '/')이 경로의 접두사면 포함된다. */
    private static boolean isCovered(String resource, Set<String> includes) {
        for (String entry : includes) {
            if (entry.equals(resource)) {
                return true;
            }
            if (entry.endsWith("/") && resource.startsWith(entry)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> binIncludes() throws IOException {
        assertTrue(Files.exists(BUILD_PROPERTIES), "build.properties 없음: " + BUILD_PROPERTIES.toAbsolutePath());
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(BUILD_PROPERTIES, StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        String value = props.getProperty("bin.includes", "");
        Set<String> entries = new LinkedHashSet<>();
        for (String raw : value.split(",")) {
            String entry = raw.trim();
            if (!entry.isEmpty()) {
                entries.add(entry);
            }
        }
        assertFalse(entries.isEmpty(), "bin.includes 가 비어 있다");
        return entries;
    }

    private static List<String> loaderResources() throws IOException {
        assertTrue(Files.exists(LOADER_SOURCE), "로더 소스 없음: " + LOADER_SOURCE.toAbsolutePath());
        String source = new String(Files.readAllBytes(LOADER_SOURCE), StandardCharsets.UTF_8);
        Matcher m = LOAD_RESOURCE_CALL.matcher(source);
        Set<String> found = new LinkedHashSet<>();
        while (m.find()) {
            found.add(m.group(1));
        }
        return new ArrayList<>(found);
    }
}
