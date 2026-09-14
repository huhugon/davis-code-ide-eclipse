package com.skax.davis.runtime;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Runtime 아카이브 공통 처리 — 항목 경로 이탈 가드, zip 추출, 내용(magic bytes) 기반 형식 판정.
 * Platform 의존이 없어 순수 유닛 테스트 대상이다. 함정 11 때문에 static 로거를 두지 않는다.
 */
public final class ArchiveExtractor {

    public static final String TYPE_ZIP = "zip";
    public static final String TYPE_TAR_GZ = "tar.gz";
    public static final String TYPE_UNKNOWN = "unknown";

    private ArchiveExtractor() {
    }

    /**
     * 아카이브 항목 이름을 대상 디렉토리 기준으로 풀어 돌려준다. 정규화한 경로가 대상 밖이면 예외를 던진다
     * ({@code ../}, {@code a/../../x}, {@code /etc/x}·{@code C:\x} 같은 절대 경로).
     */
    public static Path resolveInside(Path targetDir, String entryName) throws IOException {
        Path base = targetDir.toAbsolutePath().normalize();
        try {
            Path resolved = base.resolve(entryName).normalize();
            if (resolved.startsWith(base)) {
                return resolved;
            }
        } catch (InvalidPathException e) {
            // OS 가 경로로 받지 않는 이름도 대상 밖 항목과 같이 거절한다
        }
        throw new IOException("압축 항목이 설치 디렉토리 밖을 가리킵니다: " + entryName);
    }

    /**
     * 심볼릭 링크 항목이 가리키는 곳이 대상 디렉토리 안인지 확인한다. 링크 대상은 링크가 놓일 디렉토리 기준으로
     * 풀어 정규화하며 절대 경로는 그대로 쓴다. 밖이면 예외를 던진다 — 뒤 항목이 그 링크를 거쳐 밖에 쓰이기 때문이다.
     * 판정은 경로 문자열만 본다. 링크 대상 중간에 다른 링크가 끼면 실제 해석 결과와 다를 수 있다.
     */
    public static void requireLinkInside(Path targetDir, Path entryPath, String linkName) throws IOException {
        Path base = targetDir.toAbsolutePath().normalize();
        Path entry = entryPath.toAbsolutePath().normalize();
        try {
            Path target = entry.getParent().resolve(linkName).normalize();
            if (target.startsWith(base)) {
                return;
            }
        } catch (InvalidPathException e) {
            // OS 가 경로로 받지 않는 링크 대상도 밖을 가리키는 링크와 같이 거절한다
        }
        throw new IOException("압축 파일에 설치 디렉토리 밖을 가리키는 심볼릭 링크가 있어 설치하지 않았습니다: "
                + base.relativize(entry) + " -> " + linkName);
    }

    /**
     * zip 을 푼다. 먼저 모든 항목 경로를 확인하고, 하나라도 대상 밖이면 아무것도 쓰지 않고 예외를 던진다.
     */
    public static void extractZip(Path zipFile, Path targetDir) throws IOException {
        try (ZipInputStream zis = openZip(zipFile)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                try {
                    resolveInside(targetDir, entry.getName());
                } catch (IOException e) {
                    throw new IOException("압축 파일에 설치 디렉토리 밖에 쓰이는 항목이 있어 아무것도 설치하지 않았습니다: "
                            + entry.getName(), e);
                }
            }
        }

        // 같은 파일을 같은 방식으로 다시 읽으므로 항목 이름은 위에서 확인한 것과 같다
        try (ZipInputStream zis = openZip(zipFile)) {
            ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = zis.getNextEntry()) != null) {
                Path entryPath = resolveInside(targetDir, entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(entryPath);
                } else {
                    Files.createDirectories(entryPath.getParent());
                    try (FileOutputStream fos = new FileOutputStream(entryPath.toFile())) {
                        int bytesRead;
                        while ((bytesRead = zis.read(buffer)) != -1) {
                            fos.write(buffer, 0, bytesRead);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
    }

    /**
     * 파일 앞 두 바이트로 형식을 본다 — {@code PK} 는 {@link #TYPE_ZIP}, {@code 1F 8B} 는 {@link #TYPE_TAR_GZ},
     * 그 밖이나 2바이트보다 짧은 파일은 {@link #TYPE_UNKNOWN}.
     */
    public static String detectType(Path file) throws IOException {
        byte[] header;
        try (InputStream in = Files.newInputStream(file)) {
            header = in.readNBytes(2);
        }
        if (header.length < 2) {
            return TYPE_UNKNOWN;
        }
        if (header[0] == 0x50 && header[1] == 0x4B) {
            return TYPE_ZIP;
        }
        if ((header[0] & 0xFF) == 0x1F && (header[1] & 0xFF) == 0x8B) {
            return TYPE_TAR_GZ;
        }
        return TYPE_UNKNOWN;
    }

    private static ZipInputStream openZip(Path zipFile) throws IOException {
        return new ZipInputStream(new FileInputStream(zipFile.toFile()));
    }
}
