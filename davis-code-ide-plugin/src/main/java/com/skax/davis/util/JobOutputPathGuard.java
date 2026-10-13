package com.skax.davis.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 잡 카드 "출력 열기" 경로 검사.
 *
 * <p>경로는 런타임이 잡 상태에 실어 보낸 {@code outputPath} 다. 웹뷰를 거쳐 오므로 그대로 믿지
 * 않고, 실제 경로(심볼릭 링크 해제)가 {@code ~/.davis-code} 아래의 {@code .out} 일반 파일일 때만
 * 연다 — 임의 파일을 편집기로 여는 통로가 되지 않게 한다.</p>
 *
 * <p>Eclipse Platform 에 의존하지 않아(정적 로거 없음) 단위 테스트가 IDE 런타임 없이 가능하다.</p>
 */
public final class JobOutputPathGuard {

    private static final String OUTPUT_SUFFIX = ".out";

    private JobOutputPathGuard() {
    }

    /** 사용자 홈의 {@code ~/.davis-code} 기준으로 검사한다. */
    public static Path resolveOpenable(String rawPath) {
        return resolveOpenable(rawPath, Paths.get(System.getProperty("user.home"), ".davis-code"));
    }

    /**
     * @return 열어도 되는 실제 경로. 비었거나 상대 경로·범위 밖·{@code .out} 아님·파일 없음이면 {@code null}
     */
    public static Path resolveOpenable(String rawPath, Path davisHome) {
        if (rawPath == null || rawPath.trim().isEmpty() || davisHome == null) {
            return null;
        }
        try {
            Path requested = Paths.get(rawPath.trim());
            if (!requested.isAbsolute()) {
                return null;
            }
            Path real = requested.toRealPath();
            Path root = davisHome.toRealPath();
            if (!real.startsWith(root) || !Files.isRegularFile(real)) {
                return null;
            }
            Path name = real.getFileName();
            return name != null && name.toString().endsWith(OUTPUT_SUFFIX) ? real : null;
        } catch (IOException | InvalidPathException | SecurityException e) {
            return null;
        }
    }
}
