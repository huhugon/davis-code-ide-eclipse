package com.skax.davis.runtime;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;

/**
 * 런타임 아카이브(zip·tar.gz) 추출과 형식 판정. Platform 의존이 없어 순수 유닛 테스트 대상이다. 함정 11 때문에
 * static 로거를 두지 않는다.
 *
 * <p>보장하는 것:
 * <ul>
 *   <li><b>설치 디렉터리 밖에 쓰지 않는다.</b> 항목 이름을 문자열로 검사하는 것만으로는 부족하다 — 앞선 항목이 만든
 *       심볼릭 링크를 이어 붙이면({@code bin/up -> ..}, {@code bin/up2 -> up/..}) 문자열로는 안쪽인 경로가 실제로는
 *       밖을 가리킨다. 그래서 파일·디렉터리·링크를 만들기 직전에 부모 경로를 한 조각씩 따라가며 실제 경로
 *       ({@code toRealPath()})가 설치 디렉터리 안인지 확인하고, 없는 조각만 새로 만든다. 같은 이름의 앞선 항목(링크
 *       포함)은 따라가지 않고 지운 뒤 새로 쓴다.</li>
 *   <li><b>전부 풀리거나 아무것도 남지 않는다.</b> 설치 경로 옆 작업 디렉터리에 푼 뒤 옮기므로, 뒤쪽 항목에서 실패해도
 *       설치 경로에는 앞서 푼 파일이 남지 않는다.</li>
 * </ul>
 *
 * <p>보장하지 않는 것: 설치 디렉터리 안을 가리키는 링크가 풀린 뒤 무엇을 읽게 되는지는 보지 않는다. 아카이브의 실행
 * 파일 자체가 실행되면 무엇이든 할 수 있으므로, 이 클래스의 경계는 "추출이 밖에 쓰지 않는다" 까지다.
 */
public final class ArchiveExtractor {

    public static final String TYPE_ZIP = "zip";
    public static final String TYPE_TAR_GZ = "tar.gz";
    public static final String TYPE_UNKNOWN = "unknown";

    /** 설치 경로 옆에 두는 작업 디렉터리 이름 접두사. 점으로 시작해 버전 디렉터리로 읽히지 않는다. */
    static final String STAGING_PREFIX = ".extracting-";

    private ArchiveExtractor() {
    }

    @FunctionalInterface
    private interface Extraction {
        void into(Path root) throws IOException;
    }

    /**
     * macOS 에서 만든 아카이브에 섞이는 AppleDouble 메타데이터 항목인가 — 마지막 조각이 {@code ._} 로 시작하거나
     * 첫 조각이 {@code __MACOSX} 다. 시스템 tar 는 이것을 확장 속성으로 되돌리지만 여기서는 파일로 풀려
     * 설치 폴더에 {@code ._davis-runtime} 같은 파일이 남는다. CLI·VSCode·IntelliJ 와 같은 규칙이다.
     */
    static boolean isAppleDoubleEntry(String entryName) {
        List<String> parts = new ArrayList<>();
        for (String part : entryName.split("[\\\\/]")) {
            if (!part.isEmpty() && !".".equals(part)) {
                parts.add(part);
            }
        }
        return !parts.isEmpty()
                && ("__MACOSX".equals(parts.get(0)) || parts.get(parts.size() - 1).startsWith("._"));
    }

    /** zip 을 {@code targetDir} 에 푼다. {@code targetDir} 은 없거나 비어 있어야 한다. */
    public static void extractZip(Path zipFile, Path targetDir) throws IOException {
        extractAtomically(targetDir, root -> {
            try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zipFile))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    Path entryPath = resolveInside(root, entry.getName());
                    if (isAppleDoubleEntry(entry.getName())) {
                        // 경로 검사는 거친 뒤 건너뛴다
                    } else if (entry.isDirectory()) {
                        ensureDirectoryInside(root, entryPath, entry.getName());
                    } else {
                        writeFileInside(root, entryPath, entry.getName(), zis);
                    }
                    zis.closeEntry();
                }
            }
        });
    }

    /** tar.gz 를 {@code targetDir} 에 푼다. {@code targetDir} 은 없거나 비어 있어야 한다. 실행 권한 비트를 되살린다. */
    public static void extractTarGz(Path tarGzFile, Path targetDir) throws IOException {
        extractAtomically(targetDir, root -> {
            try (InputStream in = Files.newInputStream(tarGzFile);
                 GZIPInputStream gz = new GZIPInputStream(in);
                 TarArchiveInputStream tar = new TarArchiveInputStream(gz)) {
                TarArchiveEntry entry;
                while ((entry = tar.getNextEntry()) != null) {
                    String name = entry.getName();
                    Path entryPath = resolveInside(root, name);
                    if (isAppleDoubleEntry(name)) {
                        // 경로 검사는 거친 뒤 건너뛴다
                    } else if (entry.isDirectory()) {
                        ensureDirectoryInside(root, entryPath, name);
                    } else if (entry.isSymbolicLink()) {
                        createLinkInside(root, entryPath, name, entry.getLinkName());
                    } else {
                        Path file = writeFileInside(root, entryPath, name, tar);
                        if ((entry.getMode() & 0111) != 0) {
                            file.toFile().setExecutable(true, false);
                        }
                    }
                }
            }
        });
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

    /**
     * 항목 이름을 {@code root} 기준으로 풀어 정규화한다. 문자열로 {@code root} 밖이면({@code ../}, 절대 경로 등)
     * 예외를 던진다. 링크를 거친 이탈은 여기서 보지 않는다 — 쓰기 직전 검사({@link #ensureDirectoryInside})가 맡는다.
     */
    public static Path resolveInside(Path root, String entryName) throws IOException {
        Path base = root.toAbsolutePath().normalize();
        try {
            Path resolved = base.resolve(entryName).normalize();
            if (resolved.startsWith(base)) {
                return resolved;
            }
        } catch (InvalidPathException e) {
            // OS 가 경로로 받지 않는 이름도 밖을 가리키는 항목과 같이 거절한다
        }
        throw new IOException("압축 항목이 설치 디렉토리 밖을 가리켜 아무것도 설치하지 않았습니다: " + entryName);
    }

    /**
     * 링크 대상을 링크가 놓일 디렉터리 기준으로 풀어, 문자열로 {@code root} 안인지 확인한다(절대 경로 대상은 밖이다).
     * 정상적인 {@code ../lib} 류 링크는 통과한다. 이어 붙인 링크로 실제 해석이 밖으로 나가는 경우는 그 링크 아래에
     * 쓸 때 거절된다.
     */
    public static void requireLinkInside(Path root, Path linkPath, String linkName) throws IOException {
        Path base = root.toAbsolutePath().normalize();
        try {
            Path resolved = linkPath.getParent().resolve(linkName).normalize();
            if (resolved.startsWith(base)) {
                return;
            }
        } catch (InvalidPathException e) {
            // OS 가 경로로 받지 않는 링크 대상도 밖을 가리키는 링크와 같이 거절한다
        }
        throw new IOException("압축 파일에 설치 디렉토리 밖을 가리키는 심볼릭 링크가 있어 아무것도 설치하지 않았습니다: "
                + base.relativize(linkPath) + " -> " + linkName);
    }

    private static void extractAtomically(Path targetDir, Extraction extraction) throws IOException {
        Path target = targetDir.toAbsolutePath().normalize();
        Path parent = Files.createDirectories(target.getParent());
        requireEmptyOrAbsent(target);

        Path staging = parent.resolve(STAGING_PREFIX + target.getFileName());
        deleteTree(staging); // 앞선 설치가 중간에 죽어 남긴 작업 디렉터리
        Files.createDirectory(staging);
        try {
            extraction.into(staging.toRealPath());
            Files.deleteIfExists(target); // 설치 쪽이 미리 만들어 둔 빈 디렉터리
            try {
                Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(staging, target);
            }
        } catch (IOException | RuntimeException e) {
            try {
                deleteTree(staging);
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    private static void requireEmptyOrAbsent(Path target) throws IOException {
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("설치 경로에 디렉토리가 아닌 것이 있어 풀지 않았습니다: " + target);
        }
        try (Stream<Path> children = Files.list(target)) {
            if (children.findAny().isPresent()) {
                throw new IOException("설치 디렉토리가 비어 있지 않아 풀지 않았습니다: " + target);
            }
        }
    }

    /**
     * {@code dir}(문자열로 {@code root} 안)까지 한 조각씩 따라가며, 이미 있는 조각은 실제 경로가 {@code root} 안의
     * 디렉터리인지 확인하고 없는 조각만 만든다. 실제 경로를 돌려준다.
     *
     * <p>{@code Files.createDirectories} 를 쓰지 않는 이유: 중간 조각이 밖을 가리키는 링크면 그 너머에 디렉터리를
     * 만든다.
     */
    private static Path ensureDirectoryInside(Path root, Path dir, String entryName) throws IOException {
        if (dir.equals(root)) {
            return root;
        }
        Path current = root;
        for (Path part : root.relativize(dir)) {
            Path next = current.resolve(part.toString());
            if (Files.exists(next, LinkOption.NOFOLLOW_LINKS)) {
                Path real;
                try {
                    real = next.toRealPath();
                } catch (IOException e) {
                    throw escapes(entryName, e);
                }
                if (!real.startsWith(root) || !Files.isDirectory(real)) {
                    throw escapes(entryName, null);
                }
                current = real;
            } else {
                Files.createDirectory(next);
                current = next;
            }
        }
        return current;
    }

    private static Path writeFileInside(Path root, Path entryPath, String entryName, InputStream body)
            throws IOException {
        if (entryPath.equals(root)) {
            throw new IOException("압축 항목 이름이 파일 경로가 아니라 아무것도 설치하지 않았습니다: " + entryName);
        }
        Path parent = ensureDirectoryInside(root, entryPath.getParent(), entryName);
        Path file = parent.resolve(entryPath.getFileName().toString());
        // 같은 이름의 앞선 항목(링크 포함)은 따라가지 않고 지운다 — 링크를 따라 쓰면 밖의 파일을 덮는다
        Files.deleteIfExists(file);
        try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            body.transferTo(out);
        }
        return file;
    }

    private static void createLinkInside(Path root, Path entryPath, String entryName, String linkName)
            throws IOException {
        if (entryPath.equals(root)) {
            throw new IOException("압축 항목 이름이 링크 경로가 아니라 아무것도 설치하지 않았습니다: " + entryName);
        }
        Path parent = ensureDirectoryInside(root, entryPath.getParent(), entryName);
        Path link = parent.resolve(entryPath.getFileName().toString());
        requireLinkInside(root, link, linkName);
        Files.deleteIfExists(link);
        Files.createSymbolicLink(link, Paths.get(linkName));
    }

    private static IOException escapes(String entryName, IOException cause) {
        return new IOException("압축 항목이 설치 디렉토리 밖을 가리키는 링크를 지나 쓰려고 해 아무것도 설치하지 않았습니다: "
                + entryName, cause);
    }

    /** 링크를 따라가지 않고 지운다 — 링크가 가리키는 밖의 파일은 건드리지 않는다. */
    static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
