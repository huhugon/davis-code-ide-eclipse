package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link ArchiveExtractor} 단위 테스트 — zip 경로 이탈 가드와 내용 기반 압축 형식 판정.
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
