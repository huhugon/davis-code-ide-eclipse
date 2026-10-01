package com.skax.davis.runtime;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.util.Timer;
import java.util.TimerTask;
import java.util.function.BooleanSupplier;
import java.util.function.LongPredicate;
import java.util.function.LongSupplier;

/**
 * 런타임 설치 잠금 — {@code ~/.davis-code/runtime/.lock}.
 *
 * <p>CLI·데스크톱·VSCode·IntelliJ 가 {@code runtime-versions/<버전>} 에 설치할 때 함께 쓰는 파일이다. 구현이 클라이언트마다
 * 따로라 규칙을 맞춘다(davis-code-runtime AGENTS.md "설치 잠금은 쥔 프로세스가 죽었을 때만 걷어낸다").
 * <ul>
 * <li>만들 때는 이미 있으면 실패하게 만들고 곧바로 자기 PID 를 쓴다. OS 파일 잠금(fcntl)은 쓰지 않는다 — CLI 는 그 잠금을
 * 보지 않아 서로 배제되지 않는다</li>
 * <li>걷어내는 것은 쥔 PID 가 죽었거나, 10분이 지났거나(죽은 소유자의 PID 재할당 상한), PID 없이 1분이 지났을 때뿐이다.
 * 나이만 보고 걷어내면 오래 걸리는 남의 설치 도중에 잠금을 가져가 같은 버전 디렉터리를 함께 고친다</li>
 * <li>풀 때는 잠금 파일의 PID 가 자기 PID 일 때만 지운다</li>
 * <li>쥔 동안 1분마다 잠금 파일 수정 시각을 지금으로 옮긴다(내용은 그대로). 잠금 구간이 10분을 넘겨도 다른 클라이언트가
 * 살아 있는 소유자의 잠금을 나이 상한으로 걷어내지 않고, 죽은 소유자는 갱신이 멈춰 상한이 그대로 작동한다. 주기·상한은
 * CLI·데스크톱·VSCode 와 같다</li>
 * </ul>
 *
 * <p>보장하지 않는 것: 두 프로세스가 같은 부실 잠금을 동시에 걷어내면 뒤쪽의 지우기가 앞쪽이 새로 만든 잠금을 지울 수 있다.
 * 시각 갱신이 10분 동안 한 번도 되지 않으면(프로세스가 멈췄거나 갱신이 계속 거부됐다) 살아 있는 소유자의 잠금도 걷어낸다 —
 * 잠금 구간에는 짧은 파일 작업만 둔다.
 *
 * <p>Platform 의존이 없어 단위 시험으로 고정한다.
 */
public final class RuntimeInstallLock implements AutoCloseable {

    static final String FILE_NAME = ".lock";
    static final long MAX_AGE_MILLIS = 10 * 60_000L;
    static final long OWNERLESS_STALE_MILLIS = 60_000L;
    /** 쥔 동안 수정 시각을 옮기는 주기. 나이 상한(10분)보다 충분히 짧아 몇 번 실패해도 상한에 닿지 않는다. */
    static final long HEARTBEAT_MILLIS = 60_000L;
    private static final long POLL_MILLIS = 500L;

    private final Path lockFile;
    private final long pid;
    /** 데몬 스레드라 IDE 종료를 막지 않는다. 풀 때 멈춘다. */
    private final Timer heartbeat = new Timer("runtime-install-lock-heartbeat", true);

    private RuntimeInstallLock(Path lockFile, long pid, long heartbeatMillis) {
        this.lockFile = lockFile;
        this.pid = pid;
        heartbeat.schedule(new TimerTask() {
            @Override
            public void run() {
                touchIfMine();
            }
        }, heartbeatMillis, heartbeatMillis);
    }

    /**
     * 자기 잠금인 동안만 수정 시각을 옮긴다 — 부실로 판정돼 넘어간 잠금은 건드리지 않는다. 예외를 밖으로 내지 않는다(타이머
     * 스레드가 죽으면 갱신이 멈춘다).
     */
    private void touchIfMine() {
        Long owner = readOwner(lockFile);
        if (owner == null || owner != pid) {
            return;
        }
        try {
            Files.setLastModifiedTime(lockFile, FileTime.fromMillis(System.currentTimeMillis()));
        } catch (IOException | RuntimeException e) {
            // 다음 주기에 다시 한다 — 그 사이 풀렸거나, Windows 백신·다른 프로세스의 공유 위반으로 잠시 막혔다
        }
    }

    /**
     * 잠금을 잡을 때까지 기다린다. 살아 있는 소유자는 기다리고, 부실 잠금은 걷어낸다.
     *
     * @param dataDir 잠금 파일이 놓이는 데이터 디렉터리({@code ~/.davis-code/runtime})
     * @param cancelled 기다리는 동안 취소를 확인한다. 참이면 {@link IOException}
     */
    public static RuntimeInstallLock acquire(Path dataDir, BooleanSupplier cancelled) throws IOException, InterruptedException {
        return acquire(dataDir.resolve(FILE_NAME), ProcessHandle.current().pid(), RuntimeInstallLock::isProcessAlive,
                System::currentTimeMillis, cancelled, POLL_MILLIS);
    }

    static RuntimeInstallLock acquire(Path lockFile, long pid, LongPredicate alive, LongSupplier clock,
            BooleanSupplier cancelled, long pollMillis) throws IOException, InterruptedException {
        Files.createDirectories(lockFile.getParent());
        while (true) {
            RuntimeInstallLock lock = tryAcquire(lockFile, pid);
            if (lock != null) {
                return lock;
            }
            if (isStale(lockFile, clock.getAsLong(), alive) && removeStale(lockFile)) {
                continue;
            }
            if (cancelled.getAsBoolean()) {
                throw new IOException("다른 Runtime 설치가 끝나기를 기다리다 취소했습니다.");
            }
            Thread.sleep(pollMillis);
        }
    }

    /**
     * 부실 잠금을 지운다. 지우지 못하면 false — 기다렸다 다시 판정한다.
     *
     * <p>Windows 는 다른 프로세스가 파일을 열어 둔 동안 지우기를 거부한다. CLI 는 잠금을 쥔 동안 파일을 열어 두므로, 살아 있는
     * CLI 의 10분 넘은 잠금은 여기서 지워지지 않고 그 CLI 가 풀 때까지 기다린다.
     */
    static boolean removeStale(Path lockFile) {
        try {
            // ponytail: 둘이 같은 부실 잠금을 동시에 걷어내면 뒤쪽이 앞쪽의 새 잠금을 지울 수 있다 — 소유자가 죽은 직후 겹칠 때만
            Files.deleteIfExists(lockFile);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** 잡아 본다. 다른 프로세스가 쥐고 있으면 null — 기다리지도 걷어내지도 않는다. */
    static RuntimeInstallLock tryAcquire(Path lockFile, long pid) throws IOException {
        return tryAcquire(lockFile, pid, HEARTBEAT_MILLIS);
    }

    static RuntimeInstallLock tryAcquire(Path lockFile, long pid, long heartbeatMillis) throws IOException {
        try {
            Files.write(lockFile, Long.toString(pid).getBytes(StandardCharsets.US_ASCII),
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return new RuntimeInstallLock(lockFile, pid, heartbeatMillis);
        } catch (FileAlreadyExistsException e) {
            return null;
        }
    }

    /** 걷어내도 되는 잠금인가. 그 사이 풀려 없으면 true — 다시 잡으면 된다. */
    static boolean isStale(Path lockFile, long nowMillis, LongPredicate alive) {
        long age;
        try {
            age = nowMillis - Files.getLastModifiedTime(lockFile).toMillis();
        } catch (NoSuchFileException e) {
            return true;
        } catch (IOException e) {
            return false;
        }
        if (age > MAX_AGE_MILLIS) {
            return true;
        }
        Long owner = readOwner(lockFile);
        return owner == null ? age > OWNERLESS_STALE_MILLIS : !alive.test(owner);
    }

    static boolean isProcessAlive(long pid) {
        return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
    }

    /** 내 잠금일 때만 지운다 — 부실로 판정돼 남에게 넘어간 뒤라면 그 잠금을 지우지 않는다. */
    @Override
    public void close() {
        heartbeat.cancel();
        Long owner = readOwner(lockFile);
        if (owner == null || owner != pid) {
            return;
        }
        try {
            Files.deleteIfExists(lockFile);
        } catch (IOException e) {
            // 남으면 다음 설치가 죽은 PID 로 판정해 걷어낸다
        }
    }

    private static Long readOwner(Path lockFile) {
        try {
            String content = new String(Files.readAllBytes(lockFile), StandardCharsets.US_ASCII).trim();
            return content.matches("\\d+") ? Long.valueOf(content) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
