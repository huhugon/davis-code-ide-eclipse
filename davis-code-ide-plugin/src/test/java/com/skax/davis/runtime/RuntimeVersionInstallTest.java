package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** 설치는 호출별 스테이징에 풀고, 설치 잠금 안에서 들인다. 같은 버전의 완전한 설치본은 지우지 않는다. */
class RuntimeVersionInstallTest {

	@TempDir
	Path home;

	private RuntimeLayout layout() {
		return new RuntimeLayout(home, false);
	}

	/** 실행 준비를 마친 스테이징 설치본을 흉내 낸다. */
	private Path unpacked(RuntimeLayout layout, String marker) throws IOException {
		Path staging = RuntimeVersionInstall.createStaging(layout.getVersionsDir());
		Path unpacked = Files.createDirectories(staging.resolve("unpacked"));
		Files.writeString(unpacked.resolve(layout.executableName()), marker);
		return unpacked;
	}

	@Test
	void installsIntoTheVersionDirAndWritesVersionLast() throws Exception {
		RuntimeLayout layout = layout();
		AtomicInteger pruned = new AtomicInteger();

		RuntimeVersionInstall.Outcome outcome = RuntimeVersionInstall.commit(
				layout, "3.6.0", unpacked(layout, "new"), () -> false, pruned::incrementAndGet);

		Path dir = layout.versionDir("3.6.0");
		assertEquals(RuntimeVersionInstall.Outcome.INSTALLED, outcome);
		assertEquals("new", Files.readString(dir.resolve(layout.executableName())));
		assertEquals("3.6.0", RuntimeLayout.readInstalledVersion(dir));
		assertEquals(1, pruned.get(), "옛 버전 정리는 새로 들였을 때 잠금 안에서 한다");
		assertFalse(Files.exists(layout.getDataPath().resolve(RuntimeInstallLock.FILE_NAME)), "잠금을 풀었다");
	}

	@Test
	void cliExecutableInTheArchiveIsInstalledAlongsideTheRuntime() throws Exception {
		RuntimeLayout layout = layout();
		Path source = unpacked(layout, "new");
		Files.writeString(source.resolve("axg"), "cli");

		RuntimeVersionInstall.commit(layout, "3.6.0", source, () -> false, () -> { });

		assertTrue(Files.exists(layout.versionDir("3.6.0").resolve("axg")), "아카이브에 든 CLI 실행 파일도 함께 설치된다");
	}

	@Test
	void completeInstallOfTheSameVersionIsKeptAndMarkedAsTheOneToUse() throws Exception {
		RuntimeLayout layout = layout();
		Path dir = Files.createDirectories(layout.versionDir("3.6.0"));
		Files.writeString(dir.resolve(layout.executableName()), "running");
		Files.writeString(dir.resolve("in-use.bin"), "다른 IDE 의 런타임이 쓰는 파일");
		Files.writeString(dir.resolve(RuntimeLayout.VERSION_FILE), "3.6.0");
		FileTime old = FileTime.fromMillis(System.currentTimeMillis() - 3_600_000L);
		Files.setLastModifiedTime(dir.resolve(RuntimeLayout.VERSION_FILE), old);
		AtomicInteger pruned = new AtomicInteger();

		RuntimeVersionInstall.Outcome outcome = RuntimeVersionInstall.commit(
				layout, "3.6.0", unpacked(layout, "new"), () -> false, pruned::incrementAndGet);

		assertEquals(RuntimeVersionInstall.Outcome.KEPT_EXISTING, outcome);
		assertEquals("running", Files.readString(dir.resolve(layout.executableName())), "실행 중일 수 있는 설치본을 지우지 않는다");
		assertTrue(Files.exists(dir.resolve("in-use.bin")));
		assertNotEquals(old, Files.getLastModifiedTime(dir.resolve(RuntimeLayout.VERSION_FILE)),
				"설치본 선택이 .version 수정 시각 기준이라 옮기지 않으면 되돌리는 설치가 효과가 없다");
		assertEquals(0, pruned.get());
	}

	@Test
	void incompleteLeftoverOfAnInterruptedInstallIsReplaced() throws Exception {
		RuntimeLayout layout = layout();
		Path dir = Files.createDirectories(layout.versionDir("3.6.0"));
		Files.writeString(dir.resolve("half-written.bin"), "끊긴 설치");

		RuntimeVersionInstall.Outcome outcome = RuntimeVersionInstall.commit(
				layout, "3.6.0", unpacked(layout, "new"), () -> false, () -> { });

		assertEquals(RuntimeVersionInstall.Outcome.INSTALLED, outcome);
		assertFalse(Files.exists(dir.resolve("half-written.bin")));
		assertTrue(layout.isCompleteInstall(dir));
	}

	@Test
	@Timeout(20)
	void concurrentInstallsOfTheSameVersionSerializeAndLeaveOneCompleteInstall() throws Exception {
		RuntimeLayout layout = layout();
		Path first = unpacked(layout, "first");
		Path second = unpacked(layout, "second");
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<RuntimeVersionInstall.Outcome>> results = new ArrayList<>();
			for (Path source : List.of(first, second)) {
				Callable<RuntimeVersionInstall.Outcome> install = () -> {
					start.await();
					return RuntimeVersionInstall.commit(layout, "3.6.0", source, () -> false, () -> { });
				};
				results.add(pool.submit(install));
			}
			start.countDown();

			List<RuntimeVersionInstall.Outcome> outcomes = new ArrayList<>();
			for (Future<RuntimeVersionInstall.Outcome> result : results) {
				outcomes.add(result.get(10, TimeUnit.SECONDS));
			}

			assertTrue(outcomes.contains(RuntimeVersionInstall.Outcome.INSTALLED));
			assertTrue(outcomes.contains(RuntimeVersionInstall.Outcome.KEPT_EXISTING), "뒤에 들어온 설치는 먼저 들어간 설치본을 지우지 않는다");
			assertTrue(layout.isCompleteInstall(layout.versionDir("3.6.0")));
		} finally {
			pool.shutdownNow();
		}
	}

	@Test
	void eachInstallGetsItsOwnStagingAndOnlyAbandonedOnesAreRemoved() throws IOException {
		RuntimeLayout layout = layout();
		Path a = RuntimeVersionInstall.createStaging(layout.getVersionsDir());
		Path b = RuntimeVersionInstall.createStaging(layout.getVersionsDir());
		assertNotEquals(a, b, "고정 경로면 겹쳐 시작한 설치가 서로의 작업을 지운다");
		assertEquals(layout.getVersionsDir().toAbsolutePath().getParent(), a.getParent(), "같은 볼륨이라 옮기기가 이름 바꾸기로 끝난다");

		Path parent = a.getParent();
		String prefix = "runtime-versions" + RuntimeVersionInstall.STAGING_MARKER;
		Path dead = Files.createDirectories(parent.resolve(prefix + "999999-abc"));
		Path live = Files.createDirectories(parent.resolve(prefix + "12345-def"));
		long me = ProcessHandle.current().pid();

		RuntimeVersionInstall.removeAbandonedStagings(parent, prefix, pid -> pid == 12345L || pid == me);

		assertFalse(Files.exists(dead));
		assertTrue(Files.exists(live), "살아 있는 설치의 스테이징은 남긴다");
		assertTrue(Files.exists(a) && Files.exists(b));
	}

    @Test
    void reuseExistingKeepsTheCompleteInstallAndMarksItAsTheOneToUse() throws Exception {
        RuntimeLayout layout = layout();
        Path dir = Files.createDirectories(layout.versionDir("3.6.0"));
        Files.writeString(dir.resolve(layout.executableName()), "running");
        Files.writeString(dir.resolve(RuntimeLayout.VERSION_FILE), "3.6.0");
        FileTime old = FileTime.fromMillis(System.currentTimeMillis() - 3_600_000L);
        Files.setLastModifiedTime(dir.resolve(RuntimeLayout.VERSION_FILE), old);

        RuntimeVersionInstall.reuseExisting(layout, "3.6.0", () -> false);

        assertEquals("running", Files.readString(dir.resolve(layout.executableName())));
        assertNotEquals(old, Files.getLastModifiedTime(dir.resolve(RuntimeLayout.VERSION_FILE)));
        assertFalse(Files.exists(layout.getDataPath().resolve(RuntimeInstallLock.FILE_NAME)), "잠금을 풀었다");
    }

    @Test
    void reuseExistingFailsWhenTheInstallIsNotComplete() throws Exception {
        RuntimeLayout layout = layout();
        Path dir = Files.createDirectories(layout.versionDir("3.6.0"));
        Files.writeString(dir.resolve(layout.executableName()), "half");

        assertThrows(IOException.class, () -> RuntimeVersionInstall.reuseExisting(layout, "3.6.0", () -> false));
        assertFalse(Files.exists(dir.resolve(RuntimeLayout.VERSION_FILE)));
    }

    /** 완전한 설치본을 만들고 {@code .version} 수정 시각을 정한다 — 선택은 그 시각이 가장 늦은 설치본이다. */
    private Path completeInstall(RuntimeLayout layout, String version, long selectedAt) throws IOException {
        Path dir = Files.createDirectories(layout.versionDir(version));
        Files.writeString(dir.resolve(layout.executableName()), version);
        Files.writeString(dir.resolve(RuntimeLayout.VERSION_FILE), version);
        Files.setLastModifiedTime(dir.resolve(RuntimeLayout.VERSION_FILE), FileTime.fromMillis(selectedAt));
        return dir;
    }

    @Test
    void restoreSelectionSelectsThePreviousVersionAgainAfterAFailedChange() throws Exception {
        RuntimeLayout layout = layout();
        long now = System.currentTimeMillis();
        completeInstall(layout, "3.6.0-0429", now - 3_600_000L);
        completeInstall(layout, "3.6.0-0508", now - 1_000L);
        assertEquals("3.6.0-0508", layout.resolve().version, "변경이 기동 전에 선택을 바꿔 둔 상태");

        assertTrue(RuntimeVersionInstall.restoreSelection(layout, "3.6.0-0429", () -> false));

        assertEquals("3.6.0-0429", layout.resolve().version);
        assertTrue(Files.exists(layout.versionDir("3.6.0-0508").resolve(RuntimeLayout.VERSION_FILE)),
                "실패한 버전의 설치본은 지우지 않는다 — 다시 시도하면 그대로 쓴다");
        assertFalse(Files.exists(layout.getDataPath().resolve(RuntimeInstallLock.FILE_NAME)), "잠금을 풀었다");
    }

    @Test
    void restoreSelectionLeavesTheSelectionWhenThereIsNothingToRestore() throws Exception {
        RuntimeLayout layout = layout();
        long now = System.currentTimeMillis();
        Path previous = completeInstall(layout, "3.6.0-0429", now - 3_600_000L);
        completeInstall(layout, "3.6.0-0508", now - 1_000L);
        FileTime before = Files.getLastModifiedTime(previous.resolve(RuntimeLayout.VERSION_FILE));

        assertFalse(RuntimeVersionInstall.restoreSelection(layout, null, () -> false), "변경 전 설치본이 없었다");
        assertFalse(RuntimeVersionInstall.restoreSelection(layout, RuntimeLayout.MANUAL_VERSION, () -> false),
                "수동 설치본은 버전 디렉터리가 아니다");
        assertFalse(RuntimeVersionInstall.restoreSelection(layout, "3.6.0-0508", () -> false), "이미 선택돼 있다");
        Files.delete(previous.resolve(layout.executableName()));
        assertFalse(RuntimeVersionInstall.restoreSelection(layout, "3.6.0-0429", () -> false),
                "완전하지 않은 설치본으로는 되돌리지 않는다");

        assertEquals("3.6.0-0508", layout.resolve().version);
        assertEquals(before, Files.getLastModifiedTime(previous.resolve(RuntimeLayout.VERSION_FILE)));
    }
}
