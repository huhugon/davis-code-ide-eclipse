package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** 설치 잠금은 CLI 와 같은 규칙이다 — PID 파일, 쥔 프로세스가 죽었을 때만 걷어내기, 자기 잠금만 풀기. */
class RuntimeInstallLockTest {

	private static final long ME = 111;
	private static final long OTHER = 222;

	@TempDir
	Path dataDir;

	private Path lockFile() {
		return dataDir.resolve(RuntimeInstallLock.FILE_NAME);
	}

	private void writeLock(String content, long ageMillis) throws IOException {
		Files.writeString(lockFile(), content);
		Files.setLastModifiedTime(lockFile(), FileTime.fromMillis(System.currentTimeMillis() - ageMillis));
	}

	@Test
	void lockFileHoldsTheOwnerPidAndASecondHolderIsRefused() throws IOException {
		RuntimeInstallLock lock = RuntimeInstallLock.tryAcquire(lockFile(), ME);

		assertNotNull(lock);
		assertEquals(String.valueOf(ME), Files.readString(lockFile()), "CLI 가 읽는 형식 — PID 만 쓴다");
		assertNull(RuntimeInstallLock.tryAcquire(lockFile(), OTHER), "이미 있으면 잡지 못한다");
	}

	@Test
	void liveOwnerIsNotStaleEvenIfTheInstallTakesMinutes() throws IOException {
		writeLock(String.valueOf(OTHER), 5 * 60_000L);

		assertFalse(RuntimeInstallLock.isStale(lockFile(), System.currentTimeMillis(), pid -> true),
				"나이만 보고 걷어내면 오래 걸리는 남의 설치 도중에 잠금을 가져간다");
	}

	@Test
	void deadOwnerIsStale() throws IOException {
		writeLock(String.valueOf(OTHER), 1_000L);

		assertTrue(RuntimeInstallLock.isStale(lockFile(), System.currentTimeMillis(), pid -> false));
	}

	@Test
	void lockOlderThanTenMinutesIsStaleEvenIfThePidLooksAlive() throws IOException {
		writeLock(String.valueOf(OTHER), RuntimeInstallLock.MAX_AGE_MILLIS + 60_000L);

		assertTrue(RuntimeInstallLock.isStale(lockFile(), System.currentTimeMillis(), pid -> true),
				"죽은 소유자의 PID 가 재할당돼 살아 보이는 경우의 상한");
	}

	@Test
	void ownerlessLockIsStaleOnlyAfterOneMinute() throws IOException {
		writeLock("", 10_000L);
		assertFalse(RuntimeInstallLock.isStale(lockFile(), System.currentTimeMillis(), pid -> false),
				"만든 직후 PID 를 쓰기 전일 수 있다");

		writeLock("", RuntimeInstallLock.OWNERLESS_STALE_MILLIS + 10_000L);
		assertTrue(RuntimeInstallLock.isStale(lockFile(), System.currentTimeMillis(), pid -> false));
	}

	@Test
	void releaseDeletesOnlyItsOwnLock() throws IOException {
		RuntimeInstallLock mine = RuntimeInstallLock.tryAcquire(lockFile(), ME);
		// 부실로 판정돼 남에게 넘어갔다
		Files.writeString(lockFile(), String.valueOf(OTHER));

		mine.close();

		assertEquals(String.valueOf(OTHER), Files.readString(lockFile()), "남의 잠금을 지우면 세 번째 설치가 또 들어온다");
	}

	@Test
	void releaseDeletesTheLockItHolds() throws IOException {
		RuntimeInstallLock.tryAcquire(lockFile(), ME).close();

		assertFalse(Files.exists(lockFile()));
	}

	@Test
	@Timeout(10)
	void acquireWaitsForALiveOwnerAndProceedsWhenItReleases() throws Exception {
		writeLock(String.valueOf(OTHER), 0L);
		CompletableFuture<RuntimeInstallLock> waiting = CompletableFuture.supplyAsync(() -> {
			try {
				return RuntimeInstallLock.acquire(lockFile(), ME, pid -> true, System::currentTimeMillis, () -> false, 20L);
			} catch (IOException | InterruptedException e) {
				throw new IllegalStateException(e);
			}
		});

		assertThrows(TimeoutException.class, () -> waiting.get(300, TimeUnit.MILLISECONDS), "살아 있는 소유자를 기다린다");
		Files.delete(lockFile()); // 소유자가 풀었다

		waiting.get(5, TimeUnit.SECONDS).close();
	}

	@Test
	@Timeout(10)
	void acquireRemovesALockLeftByADeadProcess() throws Exception {
		writeLock(String.valueOf(OTHER), 0L);

		try (RuntimeInstallLock lock = RuntimeInstallLock.acquire(lockFile(), ME, pid -> pid == ME,
				System::currentTimeMillis, () -> false, 20L)) {
			assertEquals(String.valueOf(ME), Files.readString(lockFile()));
		}
	}

	@Test
	@Timeout(10)
	void cancellingWhileWaitingGivesUpWithoutTouchingTheOwnersLock() throws IOException {
		writeLock(String.valueOf(OTHER), 0L);

		assertThrows(IOException.class, () -> RuntimeInstallLock.acquire(lockFile(), ME, pid -> true,
				System::currentTimeMillis, () -> true, 20L));
		assertEquals(String.valueOf(OTHER), Files.readString(lockFile()));
	}

	@Test
	void theCurrentProcessIsAliveAndAnUnusedPidIsNot() {
		assertTrue(RuntimeInstallLock.isProcessAlive(ProcessHandle.current().pid()));
		assertFalse(RuntimeInstallLock.isProcessAlive(Long.MAX_VALUE));
	}

	private static final long HEARTBEAT = 20L;

	private long lockAgeMillis() throws IOException {
		return System.currentTimeMillis() - Files.getLastModifiedTime(lockFile()).toMillis();
	}

	@Test
	@Timeout(10)
	void heldLockIsRefreshedSoItIsNotStalePastTenMinutes() throws Exception {
		try (RuntimeInstallLock lock = RuntimeInstallLock.tryAcquire(lockFile(), ME, HEARTBEAT)) {
			// 잠금 구간(지우기·옮기기·옛 버전 정리)이 10분을 넘겼다
			writeLock(String.valueOf(ME), RuntimeInstallLock.MAX_AGE_MILLIS + 60_000L);

			while (RuntimeInstallLock.isStale(lockFile(), System.currentTimeMillis(), pid -> true)) {
				Thread.sleep(HEARTBEAT);
			}

			assertEquals(String.valueOf(ME), Files.readString(lockFile()), "시각만 옮기고 내용은 바꾸지 않는다");
		}
	}

	@Test
	void closingStopsTheRefresh() throws Exception {
		RuntimeInstallLock.tryAcquire(lockFile(), ME, HEARTBEAT).close();
		writeLock(String.valueOf(ME), 9 * 60_000L);

		Thread.sleep(10 * HEARTBEAT);

		assertTrue(lockAgeMillis() > 8 * 60_000L, "풀고 나면 같은 PID 의 잠금이라도 시각을 옮기지 않는다");
	}

	@Test
	void lockTakenOverByAnotherProcessIsNotRefreshed() throws Exception {
		try (RuntimeInstallLock lock = RuntimeInstallLock.tryAcquire(lockFile(), ME, HEARTBEAT)) {
			writeLock(String.valueOf(OTHER), 9 * 60_000L);

			Thread.sleep(10 * HEARTBEAT);

			assertTrue(lockAgeMillis() > 8 * 60_000L, "남의 잠금을 살려 두면 죽은 소유자의 잠금이 나이 상한에 걸리지 않는다");
		}
	}
}
