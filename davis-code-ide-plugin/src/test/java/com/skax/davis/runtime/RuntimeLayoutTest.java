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
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RuntimeLayoutTest {

	@TempDir
	Path home;

	private RuntimeLayout posix() {
		return new RuntimeLayout(home, false);
	}

	/** 완전한 버전 디렉터리를 만들고 .version 수정 시각을 지정한다. */
	private Path installed(RuntimeLayout layout, String version, long versionMtimeMs) throws IOException {
		Path dir = Files.createDirectories(layout.versionDir(version));
		Files.createFile(dir.resolve(layout.executableName()));
		Files.writeString(dir.resolve(RuntimeLayout.VERSION_FILE), version);
		Files.setLastModifiedTime(dir.resolve(RuntimeLayout.VERSION_FILE), FileTime.fromMillis(versionMtimeMs));
		return dir;
	}

	@Test
	void picksMostRecentlyInstalledOfTwoCandidates_notHigherVersionString() throws IOException {
		RuntimeLayout layout = posix();
		long now = System.currentTimeMillis();
		installed(layout, "3.9.0", now - 60_000);
		Path older = installed(layout, "3.4.0", now);

		RuntimeLayout.Installation inst = layout.resolve();

		assertNotNull(inst);
		assertEquals(older, inst.dir);
		assertEquals("3.4.0", inst.version);
		assertEquals(older.resolve("davis-runtime"), inst.executable);
	}

	@Test
	void ordersByVersionFileMtime_notByDirectoryMtime() throws IOException {
		RuntimeLayout layout = posix();
		long now = System.currentTimeMillis();
		Path touchedLater = installed(layout, "3.9.0", now - 60_000);
		Path installedLater = installed(layout, "3.4.0", now - 30_000);
		// 옛 레이아웃에서 데이터가 쓰인 버전 디렉터리는 디렉터리 수정 시각만 계속 갱신된다
		Files.createFile(touchedLater.resolve("data.db"));
		Files.setLastModifiedTime(touchedLater, FileTime.fromMillis(now));
		Files.setLastModifiedTime(installedLater, FileTime.fromMillis(now - 120_000));

		RuntimeLayout.Installation inst = layout.resolve();

		assertEquals(installedLater, inst.dir);
		assertEquals("3.4.0", inst.version);
	}

	@Test
	void versionDirRejectsNamesThatEscapeVersionsDir() throws IOException {
		RuntimeLayout layout = posix();
		Path sibling = Files.createDirectories(home.resolve(".davis-code").resolve("skills"));
		Files.createFile(sibling.resolve("SKILL.md"));
		Path other = installed(layout, "3.5.0", System.currentTimeMillis());

		String[] escaping = { "..", ".", "", "../skills", "3.5.0/..", sibling.toString() };
		for (String bad : escaping) {
			assertThrows(IllegalArgumentException.class, () -> layout.versionDir(bad), "'" + bad + "'");
		}

		assertTrue(Files.exists(sibling.resolve("SKILL.md")), "runtime-versions 밖은 건드리지 않는다");
		assertTrue(Files.exists(other.resolve(RuntimeLayout.VERSION_FILE)), "다른 버전 디렉터리는 건드리지 않는다");
		assertEquals(layout.getVersionsDir().resolve("3.6.0"), layout.versionDir("3.6.0"));
	}

	@Test
	void directoryWithVersionFileButNoExecutable_isNotCandidate() throws IOException {
		RuntimeLayout layout = posix();
		Path dir = Files.createDirectories(layout.versionDir("3.5.0"));
		Files.writeString(dir.resolve(RuntimeLayout.VERSION_FILE), "3.5.0");

		assertNull(layout.resolve());
	}

	@Test
	void directoryWithExecutableButNoVersionFile_isNotCandidate() throws IOException {
		RuntimeLayout layout = posix();
		Path dir = Files.createDirectories(layout.versionDir("3.5.0"));
		Files.createFile(dir.resolve("davis-runtime"));

		assertNull(layout.resolve());
	}

	@Test
	void blankVersionFile_isNotCandidate() throws IOException {
		RuntimeLayout layout = posix();
		Path dir = Files.createDirectories(layout.versionDir("3.5.0"));
		Files.createFile(dir.resolve("davis-runtime"));
		Files.writeString(dir.resolve(RuntimeLayout.VERSION_FILE), "  \n");

		assertNull(layout.resolve());
	}

	@Test
	void fallsBackToDataPathWhenNoVersionedCandidate() throws IOException {
		RuntimeLayout layout = posix();
		Path data = Files.createDirectories(layout.getDataPath());
		Files.createFile(data.resolve("davis-runtime"));

		RuntimeLayout.Installation inst = layout.resolve();

		assertNotNull(inst);
		assertEquals(data, inst.dir);
		assertEquals(data.resolve("davis-runtime"), inst.executable);
		assertEquals(RuntimeLayout.MANUAL_VERSION, inst.version);
	}

	@Test
	void dataPathFallbackReadsVersionFileWhenPresent() throws IOException {
		RuntimeLayout layout = posix();
		Path data = Files.createDirectories(layout.getDataPath());
		Files.createFile(data.resolve("davis-runtime"));
		Files.writeString(data.resolve(RuntimeLayout.VERSION_FILE), "3.3.1\n");

		assertEquals("3.3.1", layout.resolve().version);
	}

	@Test
	void versionedCandidateWinsOverDataPathInstall() throws IOException {
		RuntimeLayout layout = posix();
		Path data = Files.createDirectories(layout.getDataPath());
		Files.createFile(data.resolve("davis-runtime"));
		Path versioned = installed(layout, "3.5.0", System.currentTimeMillis());

		assertEquals(versioned, layout.resolve().dir);
	}

	@Test
	void legacyDistSubdirUnderDataPath_isResolved() throws IOException {
		RuntimeLayout layout = posix();
		Path dist = Files.createDirectories(layout.getDataPath().resolve("dist"));
		Files.createFile(dist.resolve("davis-runtime"));

		RuntimeLayout.Installation inst = layout.resolve();

		assertNotNull(inst);
		assertEquals(layout.getDataPath(), inst.dir);
		assertEquals(dist.resolve("davis-runtime"), inst.executable);
	}

	@Test
	void windowsLooksForExeOnly() throws IOException {
		RuntimeLayout win = new RuntimeLayout(home, true);
		Path dir = Files.createDirectories(win.versionDir("3.5.0"));
		Files.writeString(dir.resolve(RuntimeLayout.VERSION_FILE), "3.5.0");
		Files.createFile(dir.resolve("davis-runtime"));

		assertNull(win.resolve(), "posix 이름만 있으면 Windows 후보가 아니다");

		Files.createFile(dir.resolve("davis-runtime.exe"));
		assertEquals(dir.resolve("davis-runtime.exe"), win.resolve().executable);
		assertEquals("davis-runtime.exe", win.executableName());
	}

	@Test
	void completeInstallNeedsBothVersionFileAndExecutable() throws IOException {
		RuntimeLayout layout = posix();
		Path dir = Files.createDirectories(layout.versionDir("3.6.0"));
		assertFalse(layout.isCompleteInstall(dir));

		Files.createFile(dir.resolve(layout.executableName()));
		assertFalse(layout.isCompleteInstall(dir), ".version 은 설치 마지막에 쓰인다 — 없으면 끊긴 설치다");

		Files.writeString(dir.resolve(RuntimeLayout.VERSION_FILE), "3.6.0");
		assertTrue(layout.isCompleteInstall(dir));
		assertEquals(dir, layout.resolve().dir);
		assertNull(layout.installedExecutable(layout.getDataPath()), "runtime/ 에는 실행 파일이 없다");
	}

	@Test
	void missingVersionsDir_andEmptyDataPath_resolvesToNull() {
		assertNull(posix().resolve());
	}

	@Test
	void pruneKeepsCurrentAndTwoMostRecent_removesTheRest() throws IOException {
		RuntimeLayout layout = posix();
		long now = System.currentTimeMillis();
		Path current = installed(layout, "3.9.0", now);
		Path recent1 = installed(layout, "3.8.0", now - 10_000);
		Path recent2 = installed(layout, "3.7.0", now - 20_000);
		Path old1 = installed(layout, "3.6.0", now - 30_000);
		Path old2 = installed(layout, "3.5.0", now - 40_000);

		RuntimeLayout.PruneResult result = layout.pruneOldVersions(2, List.of());

		assertEquals(List.of("3.6.0", "3.5.0"), result.removed);
		assertEquals(List.of(), result.trimmed);
		assertTrue(Files.isDirectory(current));
		assertTrue(Files.isDirectory(recent1));
		assertTrue(Files.isDirectory(recent2));
		assertFalse(Files.exists(old1));
		assertFalse(Files.exists(old2));
		assertEquals(current, layout.resolve().dir, "현재 설치본은 그대로 해석된다");
	}

	@Test
	void pruneTrimsOldVersionHoldingUserData_removesArtifactsOnly() throws IOException {
		RuntimeLayout layout = posix();
		long now = System.currentTimeMillis();
		installed(layout, "3.9.0", now);
		Path old = installed(layout, "3.4.0", now - 60_000);
		Files.createDirectories(old.resolve("_internal")).resolve("lib.so").toFile().createNewFile();
		Files.createDirectories(old.resolve("dist")).resolve("davis-runtime").toFile().createNewFile();
		Files.createFile(old.resolve(".lock"));
		Path history = Files.createDirectories(old.resolve("chat_history"));
		Files.writeString(history.resolve("session.jsonl"), "{}");

		RuntimeLayout.PruneResult result = layout.pruneOldVersions(0, List.of());

		assertEquals(List.of(), result.removed);
		assertEquals(List.of("3.4.0"), result.trimmed);
		assertTrue(Files.isDirectory(old), "사용자 데이터가 있으면 디렉터리는 남긴다");
		assertTrue(Files.exists(history.resolve("session.jsonl")), "사용자 데이터는 지우지 않는다");
		assertFalse(Files.exists(old.resolve("davis-runtime")));
		assertFalse(Files.exists(old.resolve("_internal")));
		assertFalse(Files.exists(old.resolve("dist")));
		assertFalse(Files.exists(old.resolve(RuntimeLayout.VERSION_FILE)));
		assertNull(RuntimeLayout.readInstalledVersion(old), "산출물이 빠진 디렉터리는 더 이상 후보가 아니다");
	}

	@Test
	void pruneCountsLeftoverWithoutVersionFileAsOldest_evenIfDirectoryWasTouchedRecently() throws IOException {
		// 산출물이 걷히고 잔재만 남은 디렉터리는 .version 이 없고 디렉터리 시각이 걷힌 순간으로 갱신돼 있다.
		// 그것을 최근 설치로 세면 보관해야 할 완전한 설치본이 대신 지워진다.
		RuntimeLayout layout = posix();
		long now = System.currentTimeMillis();
		installed(layout, "3.9.0", now);
		Path recent = installed(layout, "3.8.0", now - 10_000);
		Path older = installed(layout, "3.7.0", now - 20_000);
		Path leftover = Files.createDirectories(layout.versionDir("3.6.0"));
		Files.createFile(leftover.resolve("._davis-runtime"));
		long later = now + 2 * RuntimeLayout.INCOMPLETE_INSTALL_GRACE_MS;
		// 완전한 설치본들보다 최근이지만 설치 중으로 볼 시간은 지났다
		Files.setLastModifiedTime(leftover, FileTime.fromMillis(later - RuntimeLayout.INCOMPLETE_INSTALL_GRACE_MS - 60_000));

		RuntimeLayout.PruneResult result = layout.pruneOldVersions(2, List.of(), later);

		assertEquals(List.of("3.6.0"), result.removed);
		assertTrue(Files.isDirectory(recent));
		assertTrue(Files.isDirectory(older), "보관 칸은 완전한 설치본이 차지한다");
	}

	@Test
	void pruneSkipsDirectoryWithoutVersionFileThatWasJustCreated_anotherClientMayBeInstalling() throws IOException {
		RuntimeLayout layout = posix();
		long now = System.currentTimeMillis();
		installed(layout, "3.9.0", now);
		Path old = installed(layout, "3.4.0", now - 60_000);
		Path installing = Files.createDirectories(layout.versionDir("4.0.0"));
		Files.createDirectories(installing.resolve("_internal")).resolve("lib.so").toFile().createNewFile();
		Files.writeString(installing.resolve("davis-runtime"), "exe");
		Files.setLastModifiedTime(installing, FileTime.fromMillis(now - 60_000));

		RuntimeLayout.PruneResult result = layout.pruneOldVersions(0, List.of(), now);

		assertEquals(List.of("3.4.0"), result.removed);
		assertEquals(List.of(), result.trimmed);
		assertFalse(Files.exists(old));
		assertTrue(Files.exists(installing.resolve("_internal").resolve("lib.so")), "설치 중인 파일은 걷지 않는다");
		assertTrue(Files.exists(installing.resolve("davis-runtime")));

		RuntimeLayout.PruneResult afterGrace =
				layout.pruneOldVersions(0, List.of(), now + RuntimeLayout.INCOMPLETE_INSTALL_GRACE_MS);
		assertEquals(List.of("4.0.0"), afterGrace.removed, "설치 중으로 볼 시간이 지나면 정리된다");
	}

	@Test
	void pruneRemovesOldVersionHoldingArtifactsOnly_ignorableLeftoversDoNotCount() throws IOException {
		RuntimeLayout layout = posix();
		long now = System.currentTimeMillis();
		installed(layout, "3.9.0", now);
		Path old = installed(layout, "3.4.0", now - 60_000);
		Files.createDirectories(old.resolve("_internal")).resolve("lib.so").toFile().createNewFile();
		Files.createFile(old.resolve(".lock"));
		Files.createFile(old.resolve(".DS_Store"));
		Files.createFile(old.resolve("._davis-runtime"));

		RuntimeLayout.PruneResult result = layout.pruneOldVersions(0, List.of());

		assertEquals(List.of("3.4.0"), result.removed);
		assertEquals(List.of(), result.trimmed);
		assertFalse(Files.exists(old));
	}

	@Test
	void pruneRemovesCliExecutableAsInstallArtifact_soTheDirectoryIsRemoved() throws IOException {
		// 런타임 아카이브 최상위에 axg 가 함께 들어간다 — 사용자 데이터로 보고 디렉터리를 남기면 안 된다
		RuntimeLayout layout = posix();
		long now = System.currentTimeMillis();
		installed(layout, "3.9.0", now);
		Path old = installed(layout, "3.4.0", now - 60_000);
		Files.createFile(old.resolve("axg"));
		Files.createFile(old.resolve("axg.exe"));

		RuntimeLayout.PruneResult result = layout.pruneOldVersions(0, List.of());

		assertEquals(List.of("3.4.0"), result.removed);
		assertEquals(List.of(), result.trimmed);
		assertFalse(Files.exists(old));
	}

	@Test
	void pruneKeepsVersionInUse_evenBeyondKeepCount_andSubdirPathMapsToItsVersion() throws IOException {
		RuntimeLayout layout = posix();
		long now = System.currentTimeMillis();
		installed(layout, "3.9.0", now);
		Path inUseDirect = installed(layout, "3.3.0", now - 60_000);
		Path inUseLegacy = installed(layout, "3.2.0", now - 70_000);
		Path notInUse = installed(layout, "3.1.0", now - 80_000);
		Path notInVersionsDir = Files.createDirectories(layout.getDataPath());

		RuntimeLayout.PruneResult result = layout.pruneOldVersions(0, List.of(
				inUseDirect, inUseLegacy.resolve("dist"), notInVersionsDir));

		assertEquals(List.of("3.1.0"), result.removed);
		assertTrue(Files.exists(inUseDirect.resolve("davis-runtime")), "실행 중인 버전은 보관 개수 밖이어도 남긴다");
		assertTrue(Files.exists(inUseLegacy.resolve("davis-runtime")), "dist/ 하위 경로도 그 버전으로 고정된다");
		assertFalse(Files.exists(notInUse));
		assertTrue(Files.isDirectory(notInVersionsDir), "runtime-versions 밖 경로는 무시하고 건드리지 않는다");
	}

	@Test
	void pruneWithoutVersionsDir_returnsEmptyResult() {
		RuntimeLayout.PruneResult result = posix().pruneOldVersions(2, List.of());

		assertEquals(List.of(), result.removed);
		assertEquals(List.of(), result.trimmed);
	}
}
