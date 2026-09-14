package com.skax.davis.runtime;

import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 사용자가 고른 Runtime 아카이브 파일명에서 버전을 읽는다. 읽은 버전은 설치 디렉터리 이름과 체크섬 조회에 쓴다.
 *
 * <ul>
 *   <li>CI 산출물 이름 {@code davis-runtime-<플랫폼>-<버전>.<확장자>} — 플랫폼은 windows·macos-arm64·macos-x64</li>
 *   <li>예전 이름 {@code davis-runtime-<버전>-<플랫폼>.<확장자>} — 위 플랫폼에 더해 macos·linux·darwin</li>
 *   <li>확장자 바로 앞의 브라우저 중복 다운로드 접미사 {@code " (<숫자>)"} 는 떼고 읽는다.
 *       {@code .tar (<숫자>).gz} 는 {@code .tar.gz} 확장자에 중복 접미사가 붙은 것으로 본다.</li>
 *   <li>버전은 {@code \d+(\.\d+)*} 로 시작하고, 뒤에 붙는 프리릴리스에는 영문·숫자·하이픈·점을 쓸 수 있다
 *       (고객사 이름에 하이픈이 들어간다).</li>
 * </ul>
 *
 * 형식이 맞지 않으면 {@link #LOCAL_VERSION} 이다. 버전 자리에 경로 구분자·{@code ".."}·공백이 있으면 예외를 던진다.
 * 세 IDE 가 같은 규칙을 쓴다. Platform 의존이 없어 순수 유닛 테스트 대상이다.
 */
public final class RuntimeArchiveName {

    /** 파일명에서 버전을 알 수 없을 때 쓰는 버전 이름. */
    public static final String LOCAL_VERSION = "local";

    private static final String PREFIX = "davis-runtime-";
    private static final List<String> EXTENSIONS = List.of(".tar.gz", ".tgz", ".zip");
    private static final Pattern DUPLICATE_SUFFIX = Pattern.compile(" \\(\\d+\\)$");
    /** 브라우저가 .tar.gz 사이에 넣은 중복 접미사 — name.tar (1).gz 를 name (1).tar.gz 로 옮겨 읽는다. */
    private static final Pattern TAR_GZ_DUPLICATE_SUFFIX = Pattern.compile("\\.tar( \\(\\d+\\))\\.gz$");

    /** CI 가 파일명 앞에 붙이는 플랫폼. */
    private static final List<String> PLATFORMS = byLengthDesc("windows", "macos-arm64", "macos-x64");
    /** 예전 이름의 끝에 붙던 플랫폼. 긴 이름부터 대조한다 — macos 가 macos-arm64 보다 먼저 잡히지 않게. */
    private static final List<String> LEGACY_SUFFIX_PLATFORMS =
            byLengthDesc("windows", "macos-arm64", "macos-x64", "macos", "linux", "darwin");

    private static final Pattern VERSION =
            Pattern.compile("\\d+(\\.\\d+)*(-[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?)?");

    private RuntimeArchiveName() {
    }

    /**
     * @return 파일명의 버전. 형식이 맞지 않으면 {@link #LOCAL_VERSION}
     * @throws IllegalArgumentException 버전 자리에 경로 구분자·{@code ".."}·공백이 있어 디렉터리 이름으로 쓸 수 없을 때
     */
    public static String versionOf(String fileName) {
        String normalized = TAR_GZ_DUPLICATE_SUFFIX.matcher(fileName).replaceFirst("$1.tar.gz");
        String name = DUPLICATE_SUFFIX.matcher(stripExtension(normalized)).replaceFirst("");
        // 접두사는 선택이다 — 접두사 없는 3.5.2-macos.zip 도 버전으로 읽는다
        boolean prefixed = name.startsWith(PREFIX);
        String candidate = stripPlatform(prefixed ? name.substring(PREFIX.length()) : name);
        // 접두사가 없으면 버전처럼 숫자로 시작하는 이름만 거부 대상으로 본다 — 임의의 파일 이름은 local 이다
        boolean versionLike = prefixed || (!candidate.isEmpty() && Character.isDigit(candidate.charAt(0)));
        if (versionLike && (candidate.contains("/") || candidate.contains("\\") || candidate.contains("..")
                || candidate.chars().anyMatch(Character::isWhitespace))) {
            throw new IllegalArgumentException("파일 이름에서 읽은 버전 '" + candidate
                    + "' 에 경로 구분자, '..' 또는 공백이 들어 있어 설치 디렉터리 이름으로 쓸 수 없습니다. "
                    + "파일 이름을 배포된 이름(예: davis-runtime-macos-arm64-3.5.2.tar.gz)으로 바꾼 뒤 다시 설치하세요.");
        }
        return VERSION.matcher(candidate).matches() ? candidate : LOCAL_VERSION;
    }

    private static String stripExtension(String fileName) {
        for (String extension : EXTENSIONS) {
            if (fileName.endsWith(extension)) {
                return fileName.substring(0, fileName.length() - extension.length());
            }
        }
        return fileName;
    }

    /** 앞의 플랫폼(CI 이름)을 먼저 떼고, 없으면 끝의 플랫폼(예전 이름)을 뗀다. 둘 다 없으면 그대로 둔다. */
    private static String stripPlatform(String rest) {
        for (String platform : PLATFORMS) {
            if (rest.startsWith(platform + "-")) {
                return rest.substring(platform.length() + 1);
            }
        }
        for (String platform : LEGACY_SUFFIX_PLATFORMS) {
            if (rest.endsWith("-" + platform)) {
                return rest.substring(0, rest.length() - platform.length() - 1);
            }
        }
        return rest;
    }

    private static List<String> byLengthDesc(String... names) {
        return Stream.of(names)
                .sorted(Comparator.comparingInt(String::length).reversed())
                .collect(Collectors.toUnmodifiableList());
    }
}
