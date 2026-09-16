package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.LinkOption;
import java.nio.file.Paths;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link ArchiveExtractor} 단위 테스트 — 경로 이탈 가드(링크를 이어 붙인 이탈 포함), 전부/아무것도 추출, 내용 기반 압축
 * 형식 판정. "파일에서 설치" 는 체크섬이 없으면 대조를 건너뛰므로 검증되지 않은 아카이브가 이 코드에 닿는다.
 */
class ArchiveExtractorTest {

    @TempDir
    Path tempDir;

    @Test
    void extractsNormalZip() throws IOException {
        Path zip = zip("ok.zip", "bin/", "bin/davis-runtime", "README.txt");
        Path target = Files.createDirectories(tempDir.resolve("install"));

        ArchiveExtractor.extractZip(zip, target);

        assertTrue(Files.isDirectory(target.resolve("bin")));
        assertEquals("bin/davis-runtime", Files.readString(target.resolve("bin/davis-runtime")));
        assertEquals("README.txt", Files.readString(target.resolve("README.txt")));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "../evil.txt", "bin/../../evil.txt" })
    void rejectsZipWithParentTraversalAndWritesNothing(String evilEntry) throws IOException {
        Path zip = zip("evil.zip", "ok.txt", evilEntry);
        Path target = Files.createDirectories(tempDir.resolve("install"));

        IOException e = assertThrows(IOException.class, () -> ArchiveExtractor.extractZip(zip, target));

        assertTrue(e.getMessage().contains("아무것도 설치하지 않았습니다"), e.getMessage());
        assertEmpty(target);
        assertFalse(Files.exists(tempDir.resolve("evil.txt")));
    }

    @Test
    void rejectsZipWithAbsoluteEntryAndWritesNothing() throws IOException {
        String absolute = tempDir.resolve("abs-evil.txt").toAbsolutePath().toString();
        Path zip = zip("abs.zip", "ok.txt", absolute);
        Path target = Files.createDirectories(tempDir.resolve("install"));

        IOException e = assertThrows(IOException.class, () -> ArchiveExtractor.extractZip(zip, target));

        assertTrue(e.getMessage().contains("아무것도 설치하지 않았습니다"), e.getMessage());
        assertEmpty(target);
        assertFalse(Files.exists(Paths.get(absolute)));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "../x", "a/../../x", "/etc/x" })
    void resolveInsideRejectsEscapingNames(String entryName) {
        assertThrows(IOException.class, () -> ArchiveExtractor.resolveInside(tempDir, entryName));
    }

    @Test
    void resolveInsideKeepsNamesThatStayInside() throws IOException {
        assertEquals(tempDir.resolve("a/x").toAbsolutePath().normalize(),
                ArchiveExtractor.resolveInside(tempDir, "a/b/../x"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "../../outside", "/etc" })
    void requireLinkInsideRejectsLinksPointingOutside(String linkName) throws IOException {
        Path entryPath = ArchiveExtractor.resolveInside(tempDir, "bin/evil");

        IOException e = assertThrows(IOException.class,
                () -> ArchiveExtractor.requireLinkInside(tempDir, entryPath, linkName));

        assertTrue(e.getMessage().contains("설치하지 않았습니다"), e.getMessage());
        assertTrue(e.getMessage().contains("bin"), e.getMessage());
    }

    @Test
    void requireLinkInsideAllowsLinksPointingInside() throws IOException {
        Path entryPath = ArchiveExtractor.resolveInside(tempDir, "bin/link");

        ArchiveExtractor.requireLinkInside(tempDir, entryPath, "sibling/file");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        "504B0304, zip",
        "1F8B0800, tar.gz",
        "25504446, unknown", // %PDF
        "50, unknown",
        "'', unknown",
    })
    void detectsTypeByContent(String hex, String expected) throws IOException {
        Path file = Files.write(tempDir.resolve("archive"), bytes(hex));

        assertEquals(expected, ArchiveExtractor.detectType(file));
    }

    @Test
    void linkChainCannotWriteOutsideInstallDir() throws IOException {
        assumeSymlinks();
        Path target = Files.createDirectories(tempDir.resolve("install"));
        // bin/up -> .. 은 설치 디렉토리 자신, bin/up2 -> up/.. 은 문자열로는 bin 이지만 실제로는 그 부모다
        Path tar = tarGz("chain.tar.gz", dirEntry("bin"), linkEntry("bin/up", ".."), linkEntry("bin/up2", "up/.."),
                fileEntry("bin/up2/x", "pwn"));

        IOException e = assertThrows(IOException.class, () -> ArchiveExtractor.extractTarGz(tar, target));

        assertTrue(e.getMessage().contains("아무것도 설치하지 않았습니다"), e.getMessage());
        assertFalse(Files.exists(tempDir.resolve("x")), "설치 디렉토리 밖에 파일이 쓰였다");
        assertEmpty(target);
    }

    @Test
    void linkChainCannotCreateDirectoriesOutside() throws IOException {
        assumeSymlinks();
        Path target = Files.createDirectories(tempDir.resolve("install"));
        Path tar = tarGz("chain-dir.tar.gz", dirEntry("bin"), linkEntry("bin/up", ".."), linkEntry("bin/up2", "up/.."),
                fileEntry("bin/up2/made/x", "pwn"));

        assertThrows(IOException.class, () -> ArchiveExtractor.extractTarGz(tar, target));

        assertFalse(Files.exists(tempDir.resolve("made")), "설치 디렉토리 밖에 디렉토리가 만들어졌다");
    }

    @Test
    void fileEntryReplacesLinkInsteadOfWritingThroughIt() throws IOException {
        assumeSymlinks();
        Path target = Files.createDirectories(tempDir.resolve("versions").resolve("1.0.0"));
        // bin/esc 는 문자열로는 설치 디렉토리 안이지만 실제로는 tempDir/versions/../victim.txt 를 가리킨다
        Path tar = tarGz("replace.tar.gz", dirEntry("bin"), linkEntry("bin/up", ".."),
                linkEntry("bin/esc", "up/../../victim.txt"), fileEntry("bin/esc", "pwn"));

        ArchiveExtractor.extractTarGz(tar, target);

        assertFalse(Files.exists(tempDir.resolve("victim.txt")), "링크를 따라 설치 디렉토리 밖 파일이 쓰였다");
        assertFalse(Files.exists(tempDir.resolve("versions").resolve("victim.txt")), "링크를 따라 설치 디렉토리 밖 파일이 쓰였다");
        Path esc = target.resolve("bin").resolve("esc");
        assertTrue(Files.isRegularFile(esc, LinkOption.NOFOLLOW_LINKS));
        assertEquals("pwn", Files.readString(esc));
    }

    @Test
    void relativeLinksInsideAreKept() throws IOException {
        assumeSymlinks();
        Path target = Files.createDirectories(tempDir.resolve("install"));
        Path tar = tarGz("links.tar.gz", dirEntry("lib/v1"), fileEntry("lib/v1/a.so", "so"), linkEntry("lib/current", "v1"),
                dirEntry("bin"), linkEntry("bin/lib", "../lib/current"), fileEntry("davis-runtime", "exe"));

        ArchiveExtractor.extractTarGz(tar, target);

        assertTrue(Files.isSymbolicLink(target.resolve("bin").resolve("lib")));
        assertEquals("so", Files.readString(target.resolve("bin").resolve("lib").resolve("a.so")));
        assertEquals("exe", Files.readString(target.resolve("davis-runtime")));
    }

    @Test
    void laterBadTarEntryLeavesInstallDirEmpty() throws IOException {
        Path target = Files.createDirectories(tempDir.resolve("install"));
        Path tar = tarGz("late.tar.gz", fileEntry("davis-runtime", "exe"), fileEntry("../evil.txt", "pwn"));

        IOException e = assertThrows(IOException.class, () -> ArchiveExtractor.extractTarGz(tar, target));

        assertTrue(e.getMessage().contains("아무것도 설치하지 않았습니다"), e.getMessage());
        assertEmpty(target);
        assertFalse(Files.exists(tempDir.resolve("evil.txt")));
        try (Stream<Path> siblings = Files.list(tempDir)) {
            assertFalse(siblings.anyMatch(p -> p.getFileName().toString().startsWith(ArchiveExtractor.STAGING_PREFIX)),
                    "작업 디렉토리가 남았다");
        }
    }

    @Test
    void refusesNonEmptyInstallDir() throws IOException {
        Path target = Files.createDirectories(tempDir.resolve("install"));
        Files.writeString(target.resolve("stale.so"), "old");

        assertThrows(IOException.class, () -> ArchiveExtractor.extractZip(zip("ok.zip", "davis-runtime"), target));
        assertTrue(Files.exists(target.resolve("stale.so")));
    }

    @Test
    void skipsAppleDoubleEntriesInZip() throws IOException {
        Path zip = zip("mac.zip", "__MACOSX/", "__MACOSX/._davis-runtime", "davis-runtime", "._davis-runtime",
                "_internal/", "_internal/._lib.so", "_internal/lib.so");
        Path target = Files.createDirectories(tempDir.resolve("install"));

        ArchiveExtractor.extractZip(zip, target);

        assertEquals(java.util.Arrays.asList("_internal", "_internal/lib.so", "davis-runtime"), entriesUnder(target));
    }

    @Test
    void skipsAppleDoubleEntriesInTarGz() throws IOException {
        Path tar = tarGz("mac.tar.gz", fileEntry("._davis-runtime", "meta"), fileEntry("davis-runtime", "exe"),
                dirEntry("_internal"), fileEntry("_internal/._lib.so", "meta"), fileEntry("_internal/lib.so", "so"));
        Path target = Files.createDirectories(tempDir.resolve("install"));

        ArchiveExtractor.extractTarGz(tar, target);

        assertEquals(java.util.Arrays.asList("_internal", "_internal/lib.so", "davis-runtime"), entriesUnder(target));
    }

    @Test
    void appleDoubleEntryRule() {
        assertTrue(ArchiveExtractor.isAppleDoubleEntry("._davis-runtime"));
        assertTrue(ArchiveExtractor.isAppleDoubleEntry("davis-runtime-1.0.0/_internal/._lib.so"));
        assertTrue(ArchiveExtractor.isAppleDoubleEntry("__MACOSX/"));
        assertTrue(ArchiveExtractor.isAppleDoubleEntry("./__MACOSX/davis-runtime"));
        assertTrue(ArchiveExtractor.isAppleDoubleEntry("dir\\._x"));
        assertFalse(ArchiveExtractor.isAppleDoubleEntry("davis-runtime"));
        assertFalse(ArchiveExtractor.isAppleDoubleEntry("_internal/.hidden"));
        assertFalse(ArchiveExtractor.isAppleDoubleEntry("a/__MACOSX/b"));
        assertFalse(ArchiveExtractor.isAppleDoubleEntry(""));
    }

    private static java.util.List<String> entriesUnder(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> !p.equals(dir))
                    .map(p -> dir.relativize(p).toString().replace('\\', '/'))
                    .sorted()
                    .collect(java.util.stream.Collectors.toList());
        }
    }

    private void assumeSymlinks() {
        try {
            Path probe = Files.createSymbolicLink(tempDir.resolve("probe"), tempDir.resolve("nowhere"));
            Files.delete(probe);
        } catch (IOException | UnsupportedOperationException e) {
            assumeTrue(false, "심볼릭 링크를 만들 수 없는 환경: " + e);
        }
    }

    private static String[] dirEntry(String name) {
        return new String[] { name.endsWith("/") ? name : name + "/", null, null };
    }

    private static String[] fileEntry(String name, String body) {
        return new String[] { name, null, body };
    }

    private static String[] linkEntry(String name, String linkTarget) {
        return new String[] { name, linkTarget, null };
    }

    /** 항목은 {이름, 링크 대상, 본문} — 링크 대상이 있으면 심볼릭 링크, 본문이 있으면 파일, 둘 다 없으면 디렉토리. */
    private Path tarGz(String name, String[]... items) throws IOException {
        Path archive = tempDir.resolve(name);
        try (OutputStream out = Files.newOutputStream(archive);
             GZIPOutputStream gz = new GZIPOutputStream(out);
             TarArchiveOutputStream tar = new TarArchiveOutputStream(gz)) {
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
            for (String[] item : items) {
                TarArchiveEntry entry;
                byte[] body = item[2] == null ? null : item[2].getBytes(StandardCharsets.UTF_8);
                if (item[1] != null) {
                    entry = new TarArchiveEntry(item[0], TarArchiveEntry.LF_SYMLINK);
                    entry.setLinkName(item[1]);
                } else {
                    entry = new TarArchiveEntry(item[0]);
                    if (body != null) {
                        entry.setSize(body.length);
                    }
                }
                tar.putArchiveEntry(entry);
                if (body != null) {
                    tar.write(body);
                }
                tar.closeArchiveEntry();
            }
        }
        return archive;
    }

    private Path zip(String name, String... entries) throws IOException {
        Path zip = tempDir.resolve(name);
        try (OutputStream out = Files.newOutputStream(zip); ZipOutputStream zos = new ZipOutputStream(out)) {
            for (String entry : entries) {
                zos.putNextEntry(new ZipEntry(entry));
                if (!entry.endsWith("/")) {
                    zos.write(entry.getBytes(StandardCharsets.UTF_8));
                }
                zos.closeEntry();
            }
        }
        return zip;
    }

    private static void assertEmpty(Path dir) throws IOException {
        try (Stream<Path> children = Files.list(dir)) {
            assertEquals(0, children.count(), "대상 디렉토리에 파일이 쓰였다");
        }
    }

    private static byte[] bytes(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
