package com.skax.davis.runtime;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 런타임 설치 위치 해석. CLI 와 같은 규칙을 쓴다.
 *
 * <ul>
 *   <li>{@code <home>/.davis-code/runtime} — 데이터 디렉터리이자 프로세스 작업 디렉터리. 설치가 점유하지 않는다.</li>
 *   <li>{@code <home>/.davis-code/runtime-versions/<version>/} — 버전별 설치 디렉터리.</li>
 * </ul>
 *
 * 후보는 {@code runtime-versions} 직계 디렉터리 중 {@code .version} 이 비어 있지 않고 실행 파일이 있는 것이다.
 * {@code .version} 은 설치 마지막에 쓰므로 중간에 끊긴 설치는 후보에 들지 않는다. 후보가 여럿이면
 * {@code .version} 수정 시각이 가장 최근인 것을 쓴다 (버전 문자열 비교는 하지 않는다).
 * 후보가 없으면 {@code runtime/} 에 실행 파일이 있는 기존 배치를 쓰고, 그때 {@code .version} 이 없으면
 * 버전은 {@code "manual"} 이다.
 *
 * Eclipse Platform 의존이 없어 순수 JUnit 으로 테스트한다.
 */
public final class RuntimeLayout {

    public static final String EXECUTABLE_POSIX = "davis-runtime";
    public static final String EXECUTABLE_WIN32 = "davis-runtime.exe";
    public static final String LEGACY_SUBDIR = "dist";
    public static final String VERSION_FILE = ".version";
    public static final String MANUAL_VERSION = "manual";

    /**
     * 설치가 버전 디렉터리에 넣는 것들. 옛 버전 정리는 이 목록만 지운다 — 목록에 없는 것은 사용자 데이터일 수
     * 있다. 예전 레이아웃에서 데이터 경로가 링크를 따라 버전 디렉터리로 들어간 설치본이 실제로 있다.
     */
    static final List<String> INSTALL_ARTIFACTS =
            List.of(EXECUTABLE_POSIX, EXECUTABLE_WIN32, "_internal", LEGACY_SUBDIR, VERSION_FILE);

    /** 남아 있어도 빈 디렉터리로 보는 잔재. 잠금 파일은 설치가, {@code .DS_Store} 는 Finder 가 만든다. */
    static final Set<String> IGNORABLE_LEFTOVERS = Set.of(".lock", ".DS_Store");

    /** 해석된 설치본. */
    public static final class Installation {
        public final Path dir;
        public final Path executable;
        public final String version;

        Installation(Path dir, Path executable, String version) {
            this.dir = dir;
            this.executable = executable;
            this.version = version;
        }
    }

    /** 옛 버전 정리 결과. */
    public static final class PruneResult {
        /** 디렉터리째 지운 버전 — 지킬 데이터가 없었다. */
        public final List<String> removed;
        /** 설치 산출물만 지우고 디렉터리는 남긴 버전 — 사용자 데이터가 들어 있다. */
        public final List<String> trimmed;

        PruneResult(List<String> removed, List<String> trimmed) {
            this.removed = Collections.unmodifiableList(new ArrayList<>(removed));
            this.trimmed = Collections.unmodifiableList(new ArrayList<>(trimmed));
        }
    }

    private final Path dataPath;
    private final Path versionsDir;
    private final boolean windows;

    public RuntimeLayout(Path userHome, boolean windows) {
        Path root = userHome.resolve(".davis-code");
        this.dataPath = root.resolve("runtime");
        this.versionsDir = root.resolve("runtime-versions");
        this.windows = windows;
    }

    public Path getDataPath() {
        return dataPath;
    }

    public Path getVersionsDir() {
        return versionsDir;
    }

    /**
     * 버전별 설치 디렉터리. 이 경로는 재설치 시 재귀 삭제 대상이 되므로 {@code runtime-versions} 직계
     * 항목 하나만 허용한다 — {@code ".."}, {@code "."}, 빈 문자열, 경로 구분자가 든 값은 거부한다.
     * 버전 문자열은 서버 manifest 나 사용자가 고른 파일명에서 오므로 여기서 검증한다.
     */
    public Path versionDir(String version) {
        Path dir = versionsDir.resolve(version);
        if (!versionsDir.normalize().equals(dir.normalize().getParent())) {
            throw new IllegalArgumentException("런타임 버전 이름이 올바르지 않습니다: '" + version + "'");
        }
        return dir;
    }

    public String executableName() {
        return windows ? EXECUTABLE_WIN32 : EXECUTABLE_POSIX;
    }

    /** 설치 디렉터리 안의 실행 파일. {@code <dir>/davis-runtime[.exe]} 다음 {@code <dir>/dist/...} 순. 없으면 null. */
    public Path installedExecutable(Path dir) {
        Path direct = dir.resolve(executableName());
        if (Files.exists(direct)) {
            return direct;
        }
        Path legacy = dir.resolve(LEGACY_SUBDIR).resolve(executableName());
        return Files.exists(legacy) ? legacy : null;
    }

    /** {@code <dir>/.version} 내용(trim). 없거나 비었거나 읽기 실패면 null. */
    public static String readInstalledVersion(Path dir) {
        try {
            String raw = Files.readString(dir.resolve(VERSION_FILE)).trim();
            return raw.isEmpty() ? null : raw;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** 현재 쓸 설치본. 없으면 null. */
    public Installation resolve() {
        Installation best = null;
        long bestAt = Long.MIN_VALUE;
        for (Path dir : listVersionDirs()) {
            String version = readInstalledVersion(dir);
            Path executable = installedExecutable(dir);
            if (version == null || executable == null) {
                continue;
            }
            long at = installedAt(dir);
            if (best == null || at > bestAt) {
                best = new Installation(dir, executable, version);
                bestAt = at;
            }
        }
        if (best != null) {
            return best;
        }
        Path executable = installedExecutable(dataPath);
        if (executable == null) {
            return null;
        }
        String version = readInstalledVersion(dataPath);
        return new Installation(dataPath, executable, version != null ? version : MANUAL_VERSION);
    }

    /**
     * 버전 디렉터리를 비운 상태로 준비한다. 같은 버전을 다시 설치할 때 이전 산출물이 섞이지 않게
     * 기존 디렉터리는 통째로 지운다. 버전 디렉터리에는 설치 산출물만 있으므로 사용자 데이터는 없다.
     */
    public Path freshVersionDir(String version) throws IOException {
        Path dir = versionDir(version);
        if (Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            deleteRecursively(dir);
        }
        Files.createDirectories(dir);
        return dir;
    }

    /**
     * 옛 버전의 설치 산출물을 정리한다. 설치 성공 직후마다 호출한다.
     *
     * <p>현재 해석된 설치본과 {@code inUseExecutableDirs} 가 가리키는 버전은 보관 개수와 무관하게 항상 남긴다 —
     * 실행 중인 프로세스가 그 밑의 파일을 쓰고 있다. 나머지는 설치 시각 내림차순으로 {@code keep} 개까지 남기고,
     * 넘는 것은 {@link #INSTALL_ARTIFACTS} 만 지운다. 그 뒤 {@link #IGNORABLE_LEFTOVERS} 외 항목이 남으면 디렉터리를
     * 두고 {@code trimmed}, 아무것도 없으면 디렉터리째 지우고 {@code removed} 로 보고한다. 사용자 데이터는 어떤
     * 경우에도 지우지 않는다. 항목별 실패는 삼키고 다음 설치 때 다시 시도한다.</p>
     *
     * @param keep 고정 대상 외에 남길 버전 개수
     * @param inUseExecutableDirs 실행 중인 런타임의 실행 파일 디렉터리. {@code dist/} 배치면 버전 디렉터리의 하위다.
     */
    public PruneResult pruneOldVersions(int keep, Collection<Path> inUseExecutableDirs) {
        return pruneOldVersions(keep, inUseExecutableDirs, System.currentTimeMillis());
    }

    /** {@link #pruneOldVersions(int, Collection)} 과 같고, 설치 중 판정의 기준 시각을 받는다. */
    PruneResult pruneOldVersions(int keep, Collection<Path> inUseExecutableDirs, long nowMs) {
        Set<String> pinned = new LinkedHashSet<>();
        Installation active = resolve();
        if (active != null) {
            pinned.add(active.dir.getFileName().toString());
        }
        for (Path used : inUseExecutableDirs) {
            String name = versionNameOf(used);
            if (name != null) {
                pinned.add(name);
            }
        }

        List<Path> candidates = new ArrayList<>();
        for (Path dir : listVersionDirs()) {
            if (!pinned.contains(dir.getFileName().toString())) {
                candidates.add(dir);
            }
        }
        candidates.sort((a, b) -> Long.compare(installedAt(b), installedAt(a)));

        List<String> removed = new ArrayList<>();
        List<String> trimmed = new ArrayList<>();
        int from = Math.min(Math.max(keep, 0), candidates.size());
        for (Path stale : candidates.subList(from, candidates.size())) {
            String name = stale.getFileName().toString();
            if (isInstallInProgress(stale, nowMs)) {
                // 다른 클라이언트가 아직 .version 을 쓰기 전일 수 있다 — 지금 걷으면 그 설치가 깨진 채 완료로 표시된다
                continue;
            }
            try {
                if (removeInstallArtifacts(versionDir(name))) {
                    removed.add(name);
                } else {
                    trimmed.add(name);
                }
            } catch (IOException | RuntimeException e) {
                // 정리 실패는 설치를 막지 않는다 — 다음 설치가 다시 시도한다.
            }
        }
        return new PruneResult(removed, trimmed);
    }

    /**
     * 이 경로가 속한 버전 이름. {@code runtime-versions} 하위가 아니면 null.
     * {@code dist/} 배치는 버전 디렉터리의 하위 경로가 넘어오므로 마지막 조각이 아니라 첫 조각을 쓴다.
     */
    private String versionNameOf(Path target) {
        Path root = canonical(versionsDir);
        Path full = canonical(target);
        if (full.equals(root) || !full.startsWith(root)) {
            return null;
        }
        return root.relativize(full).getName(0).toString();
    }

    /**
     * 비교 가능한 정규 경로. 심볼릭 링크를 풀어 양쪽을 같은 표기로 맞춘다 (macOS 의 {@code /var} 와
     * {@code /private/var}). 아직 없는 경로는 실재하는 가장 가까운 조상까지만 풀고 나머지를 도로 붙인다.
     */
    static Path canonical(Path target) {
        Path full = target.toAbsolutePath().normalize();
        Path head = full;
        Path tail = full.getFileSystem().getPath("");
        while (true) {
            try {
                return head.toRealPath().resolve(tail);
            } catch (IOException | RuntimeException e) {
                Path parent = head.getParent();
                if (parent == null) {
                    return full;
                }
                tail = head.getFileName().resolve(tail);
                head = parent;
            }
        }
    }

    /** 설치 산출물을 지운다. 디렉터리까지 지웠으면 true, 사용자 데이터가 남아 디렉터리를 두었으면 false. */
    private static boolean removeInstallArtifacts(Path dir) throws IOException {
        for (String name : INSTALL_ARTIFACTS) {
            Path artifact = dir.resolve(name);
            if (Files.exists(artifact, LinkOption.NOFOLLOW_LINKS)) {
                deleteRecursively(artifact);
            }
        }
        try (Stream<Path> entries = Files.list(dir)) {
            if (entries.map(p -> p.getFileName().toString())
                    .anyMatch(n -> !IGNORABLE_LEFTOVERS.contains(n) && !ArchiveExtractor.isAppleDoubleEntry(n))) {
                return false;
            }
        }
        deleteRecursively(dir);
        return true;
    }

    private List<Path> listVersionDirs() {
        List<Path> dirs = new ArrayList<>();
        try (Stream<Path> entries = Files.list(versionsDir)) {
            entries.filter(p -> Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)).forEach(dirs::add);
        } catch (IOException | RuntimeException e) {
            // 디렉터리가 없거나 읽지 못하면 후보 없음
        }
        return dirs;
    }

    /**
     * 설치 시각: {@code .version} 수정 시각. 없으면 0(가장 오래됨).
     *
     * <p>디렉터리 수정 시각으로 대신하지 않는다 — 산출물이 걷히고 잔재만 남은 디렉터리는 걷은 순간으로 갱신돼 있어,
     * 정리에서 보관 칸을 차지하고 완전한 설치본을 대신 밀어낸다. {@link #resolve()} 는 {@code .version} 이 있는
     * 설치본만 후보라 영향이 없다.</p>
     */
    private static long installedAt(Path dir) {
        try {
            return Files.getLastModifiedTime(dir.resolve(VERSION_FILE)).toMillis();
        } catch (IOException | RuntimeException e) {
            return 0L;
        }
    }

    /** {@code .version} 이 없는 버전 디렉터리를 설치 중으로 보고 정리에서 건너뛰는 시간. CLI 설치 잠금의 부실 기준과 같다. */
    static final long INCOMPLETE_INSTALL_GRACE_MS = 10L * 60_000L;

    /**
     * 다른 클라이언트가 지금 풀고 있는 디렉터리인가 — {@code .version} 이 없고 디렉터리가 최근에 바뀌었다. 클라이언트마다
     * 설치 잠금이 서로 배제되지 않고 버전 디렉터리에 바로 푸는 설치기도 있어, 순위만으로는 보호되지 않는다. 오래된 잔재는
     * 여기에 걸리지 않고 정리된다.
     */
    private static boolean isInstallInProgress(Path dir, long nowMs) {
        if (Files.exists(dir.resolve(VERSION_FILE), LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try {
            return nowMs - Files.getLastModifiedTime(dir).toMillis() < INCOMPLETE_INSTALL_GRACE_MS;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        List<Path> paths = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(paths::add);
        }
        for (Path p : paths) {
            try {
                Files.delete(p);
            } catch (AccessDeniedException e) {
                // Windows 는 읽기 전용 파일 삭제를 거부한다 — 속성을 풀고 한 번 더 시도
                if (!p.toFile().setWritable(true)) {
                    throw e;
                }
                Files.delete(p);
            }
        }
    }
}
