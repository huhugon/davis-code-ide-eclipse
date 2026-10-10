package com.skax.davis.runtime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.function.BooleanSupplier;
import java.util.function.LongPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 스테이징에 풀어 둔 런타임을 {@code runtime-versions/<버전>} 으로 들인다 — 다운로드 설치·파일 설치·메뉴 업데이트가 모두 거친다.
 *
 * <p>순서는 CLI 와 같다(davis-code-runtime AGENTS.md "설치 잠금은 쥔 프로세스가 죽었을 때만 걷어낸다").
 * <ol>
 * <li>설치 호출마다 새 스테이징({@code runtime-versions.staging-<PID>-<난수>})을 만들어 그 안에 푼다 — 잠금 밖에서.
 * 고정 경로면 겹쳐 시작한 설치가 서로의 작업 디렉터리를 지운다</li>
 * <li>설치 잠금 안에서는 짧은 파일 작업만 한다. 대상 버전이 이미 <b>완전한 설치본</b>({@code .version} 과 실행 파일)이면
 * 지우지 않고 {@code .version} 수정 시각만 지금으로 옮긴다 — 그 파일로 돌고 있는 런타임(다른 IDE·CLI 포함)이 있을 수 있고,
 * 설치본 선택이 {@code .version} 수정 시각 기준이라 옮기지 않으면 이 버전으로 되돌리는 설치가 효과 없이 끝난다.
 * 아니면 끊긴 설치의 잔재를 지우고, 스테이징을 옮기고, {@code .version} 을 마지막에 쓴다</li>
 * </ol>
 *
 * <p>Platform 의존이 없어 단위 시험으로 고정한다.
 */
public final class RuntimeVersionInstall {

    /** 설치 결과. */
    public enum Outcome {
        /** 스테이징을 버전 디렉터리로 옮겼다. */
        INSTALLED,
        /** 같은 버전의 완전한 설치본이 있어 그대로 두고 그것을 쓰게 했다. */
        KEPT_EXISTING
    }

    static final String STAGING_MARKER = ".staging-";
    private static final Pattern OWNER = Pattern.compile("(\\d+)-");

    private RuntimeVersionInstall() {
    }

    /** 이 설치만 쓰는 스테이징. {@code runtime-versions} 옆(같은 볼륨)에 만들어 옮기기가 이름 바꾸기로 끝나게 한다. */
    public static Path createStaging(Path versionsDir) throws IOException {
        Path absolute = versionsDir.toAbsolutePath();
        Path parent = absolute.getParent();
        String prefix = absolute.getFileName() + STAGING_MARKER;
        Files.createDirectories(parent);
        removeAbandonedStagings(parent, prefix, RuntimeInstallLock::isProcessAlive);
        return Files.createTempDirectory(parent, prefix + ProcessHandle.current().pid() + "-");
    }

    /** 끝나지 못한 스테이징은 이름의 PID 가 죽은 것만 지운다 — 살아 있는 설치의 작업을 지우지 않는다. */
    static void removeAbandonedStagings(Path parent, String prefix, LongPredicate alive) {
        try (Stream<Path> entries = Files.list(parent)) {
            entries.forEach(entry -> {
                String name = entry.getFileName().toString();
                if (!name.startsWith(prefix)) {
                    return;
                }
                Matcher owner = OWNER.matcher(name.substring(prefix.length()));
                // ponytail: 죽은 설치의 PID 가 재할당되면 그 스테이징은 그 프로세스가 끝날 때까지 남는다 — 디스크만 찬다
                if (owner.lookingAt() && !alive.test(Long.parseLong(owner.group(1)))) {
                    deleteStaging(entry);
                }
            });
        } catch (IOException | RuntimeException e) {
            // 정리 실패는 설치를 막지 않는다
        }
    }

    /**
     * 설치 잠금 안에서 스테이징의 설치본을 버전 디렉터리로 들인다.
     *
     * @param unpacked 실행 준비(권한 등)를 마친 설치본 디렉터리. 설치되면 옮겨져 사라진다
     * @param cancelled 잠금을 기다리는 동안 취소 확인
     * @param afterInstall 새로 들였을 때만 잠금 안에서 부른다 — 옛 버전 정리
     */
    public static Outcome commit(RuntimeLayout layout, String version, Path unpacked, BooleanSupplier cancelled,
            Runnable afterInstall) throws IOException, InterruptedException {
        Path dir = layout.versionDir(version);
        try (RuntimeInstallLock lock = RuntimeInstallLock.acquire(layout.getDataPath(), cancelled)) {
            if (keepIfComplete(layout, dir)) {
                return Outcome.KEPT_EXISTING;
            }
            // 완료 표시가 없는 끊긴 설치의 잔재다 — 버전 디렉터리에는 설치 산출물만 있다
            if (Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
                RuntimeLayout.deleteRecursively(dir);
            }
            Files.createDirectories(dir.getParent());
            Files.move(unpacked, dir);
            // 마지막에 쓴다 — 중간에 끊기면 이 디렉터리는 설치본으로 인정되지 않고 다음 설치가 잔재로 지운다
            Files.writeString(dir.resolve(RuntimeLayout.VERSION_FILE), version);
            afterInstall.run();
            return Outcome.INSTALLED;
        }
    }

    /**
     * 설치할 버전의 완전한 설치본을 내려받지도 풀지도 않고 그대로 쓰게 한다 — 설치 잠금 안에서 {@code .version} 수정 시각만
     * 지금으로 옮긴다. 그 디렉터리를 바꾸지 않으므로 그 설치본으로 돌고 있는 다른 클라이언트 런타임을 멈추지 않아도 된다.
     *
     * @throws IOException 잠금을 기다리는 사이 완전한 설치본이 아니게 됐을 때 — 다시 시도하면 내려받아 설치한다
     */
    public static void reuseExisting(RuntimeLayout layout, String version, BooleanSupplier cancelled)
            throws IOException, InterruptedException {
        Path dir = layout.versionDir(version);
        try (RuntimeInstallLock lock = RuntimeInstallLock.acquire(layout.getDataPath(), cancelled)) {
            if (!keepIfComplete(layout, dir)) {
                throw new IOException("Runtime " + version + " 설치본이 바뀌었습니다. 다시 시도해 주세요.");
            }
        }
    }

    /**
     * 버전 변경이 새 버전으로 기동하지 못하고 끝났을 때 선택을 변경 전 버전으로 되돌린다. 선택({@code .version} 수정 시각)은
     * 기동 전에 바뀌므로 그대로 두면 꺼진 런타임의 현재 버전이 목표 버전으로 보여 같은 변경을 다시 시도할 수 없다.
     *
     * @param previous 변경 전에 선택돼 있던 버전. 없거나 수동 설치본이면 되돌릴 것이 없다
     * @return 선택을 되돌렸으면 true. 이미 그 버전이 선택돼 있거나 그 설치본이 완전하지 않으면 false
     */
    public static boolean restoreSelection(RuntimeLayout layout, String previous, BooleanSupplier cancelled)
            throws IOException, InterruptedException {
        if (previous == null || RuntimeLayout.MANUAL_VERSION.equals(previous)) {
            return false;
        }
        try (RuntimeInstallLock lock = RuntimeInstallLock.acquire(layout.getDataPath(), cancelled)) {
            RuntimeLayout.Installation selected = layout.resolve();
            if (selected != null && previous.equals(selected.version)) {
                return false;
            }
            return keepIfComplete(layout, layout.versionDir(previous));
        }
    }

    /** 완전한 설치본이면 지우지 않고 {@code .version} 수정 시각만 지금으로 옮긴다. 잠금 안에서 부른다. */
    private static boolean keepIfComplete(RuntimeLayout layout, Path dir) throws IOException {
        if (!layout.isCompleteInstall(dir)) {
            return false;
        }
        Files.setLastModifiedTime(dir.resolve(RuntimeLayout.VERSION_FILE), FileTime.fromMillis(System.currentTimeMillis()));
        return true;
    }

    /** 스테이징을 링크를 따라가지 않고 지운다. 실패는 삼킨다 — 다음 설치가 죽은 PID 로 판정해 치운다. */
    public static void deleteStaging(Path staging) {
        try {
            if (Files.exists(staging, LinkOption.NOFOLLOW_LINKS)) {
                RuntimeLayout.deleteRecursively(staging);
            }
        } catch (IOException | RuntimeException e) {
            // 남은 스테이징은 다음 설치가 치운다
        }
    }
}
