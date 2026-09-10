package com.skax.davis.runtime.update;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Platform;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Runtime 설치 담당 클래스
 *
 * 기능:
 * - 아카이브 파일(zip, tar.gz) 압축 해제
 * - 실행 권한 설정
 * - OS 보안 제한 해제 (macOS Gatekeeper, Windows SmartScreen)
 * - Cross-IDE 파일 락 (.lock)
 *
 * 설치 대상은 버전별 디렉터리({@code runtime-versions/<version>/})다. 이전 버전은 자기 디렉터리에
 * 그대로 남으므로 백업·롤백이 필요 없다 — 설치가 실패하면 {@code .version} 이 쓰이지 않아 그 디렉터리는
 * 설치 후보로 인정되지 않고, 이전 버전이 계속 쓰인다.
 */
public class RuntimeInstaller {

    private static final Logger logger = LoggerFactory.getLogger(RuntimeInstaller.class);

    private static final int BUFFER_SIZE = 8192;
    private static final long LOCK_TIMEOUT_MS = 60_000;

    /**
     * 다운로드된 Runtime 설치. 잠금을 잡은 뒤 대상 디렉토리를 비우고 새로 푼다.
     *
     * @param downloadedFile 다운로드된 아카이브 파일
     * @param targetDir Runtime 설치 디렉토리 (버전별 디렉토리)
     * @param lockFile 설치 잠금 파일 (다른 IDE·CLI 와 공유하는 자리)
     * @param monitor Progress monitor
     * @throws IOException 설치 실패 시
     */
    public void install(Path downloadedFile, Path targetDir, Path lockFile, IProgressMonitor monitor) throws IOException {
        logger.info("Installing Runtime from " + downloadedFile + " to " + targetDir);

        monitor.subTask("Acquiring install lock...");
        java.nio.channels.FileLock fileLock = null;
        java.io.RandomAccessFile raf = null;
        try {
            Files.createDirectories(lockFile.getParent());
            raf = new java.io.RandomAccessFile(lockFile.toFile(), "rw");
            long start = System.currentTimeMillis();
            while (fileLock == null) {
                fileLock = raf.getChannel().tryLock();
                if (fileLock == null) {
                    if (System.currentTimeMillis() - start > LOCK_TIMEOUT_MS) {
                        throw new IOException("Failed to acquire install lock within " + LOCK_TIMEOUT_MS + "ms");
                    }
                    Thread.sleep(500);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while acquiring install lock", e);
        }

        try {
            installLocked(downloadedFile, targetDir, monitor);
        } finally {
            if (fileLock != null) { try { fileLock.release(); } catch (Exception ignored) {} }
            if (raf != null) { try { raf.close(); } catch (Exception ignored) {} }
            try { Files.deleteIfExists(lockFile); } catch (Exception ignored) {}
        }
    }

    private void installLocked(Path downloadedFile, Path targetDir, IProgressMonitor monitor) throws IOException {
        monitor.subTask("Installing Runtime...");

        try {
            // 1. 같은 버전 디렉토리가 있으면 통째로 비운다 (이전 산출물 잔류 방지)
            if (Files.exists(targetDir)) {
                logger.debug("Clearing existing version directory " + targetDir);
                deleteDirectory(targetDir);
            }
            Files.createDirectories(targetDir);

            // 2. 아카이브 압축 해제
            monitor.subTask("Extracting archive...");
            String archiveType = detectArchiveType(downloadedFile);
            logger.debug("Detected archive type: " + archiveType);

            if ("tar.gz".equals(archiveType) || "gzip".equals(archiveType)) {
                extractTarGz(downloadedFile, targetDir);
            } else if ("zip".equals(archiveType)) {
                extractZip(downloadedFile, targetDir);
            } else {
                // 단일 실행 파일인 경우
                logger.debug("Single executable file, copying directly");
                Path executable = targetDir.resolve(getExecutableName());
                Files.copy(downloadedFile, executable, StandardCopyOption.REPLACE_EXISTING);
            }

            // 3. 실행 권한 설정 (Unix/Mac)
            Path executable = getExecutablePath(targetDir);
            if (!Platform.OS_WIN32.equals(Platform.getOS())) {
                logger.debug("Setting executable permission on " + executable);
                executable.toFile().setExecutable(true, false);
            }

            // 4. OS 보안 제한 해제
            monitor.subTask("Removing security restrictions...");
            removeSecurityRestrictions(executable);

            logger.info("Runtime installation completed successfully");

        } catch (Exception e) {
            // 실패한 디렉토리는 .version 이 없어 설치 후보가 아니다 — 이전 버전이 그대로 쓰인다
            logger.error("Installation failed", e);
            throw new IOException("Runtime installation failed: " + e.getMessage(), e);
        }
    }

    /**
     * OS별 실행 파일 경로 반환
     */
    private Path getExecutablePath(Path targetDir) {
        return targetDir.resolve(getExecutableName());
    }

    /**
     * OS별 실행 파일명 반환
     */
    private String getExecutableName() {
        if (Platform.OS_WIN32.equals(Platform.getOS())) {
            return "davis-runtime.exe";
        } else {
            return "davis-runtime";
        }
    }

    /**
     * ZIP 파일 압축 해제
     */
    private void extractZip(Path zipFile, Path targetDir) throws IOException {
        logger.debug("Extracting ZIP: " + zipFile + " to " + targetDir);

        Files.createDirectories(targetDir);

        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile.toFile()))) {
            ZipEntry entry;
            byte[] buffer = new byte[BUFFER_SIZE];

            while ((entry = zis.getNextEntry()) != null) {
                Path entryPath = targetDir.resolve(entry.getName());

                // Zip Slip 방지
                if (!entryPath.normalize().startsWith(targetDir.normalize())) {
                    throw new IOException("Zip entry outside of target directory: " + entry.getName());
                }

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

        logger.debug("ZIP extraction completed");
    }

    /**
     * tar.gz 파일 압축 해제
     */
    private void extractTarGz(Path tarGzFile, Path targetDir) throws IOException {
        logger.debug("Extracting tar.gz: " + tarGzFile + " to " + targetDir);

        Files.createDirectories(targetDir);

        try (FileInputStream fis = new FileInputStream(tarGzFile.toFile());
             GZIPInputStream gzis = new GZIPInputStream(fis);
             TarArchiveInputStream tais = new TarArchiveInputStream(gzis)) {

            TarArchiveEntry entry;
            byte[] buffer = new byte[BUFFER_SIZE];

            while ((entry = tais.getNextEntry()) != null) {
                Path entryPath = targetDir.resolve(entry.getName());

                // Path traversal 방지
                if (!entryPath.normalize().startsWith(targetDir.normalize())) {
                    throw new IOException("Tar entry outside of target directory: " + entry.getName());
                }

                if (entry.isDirectory()) {
                    Files.createDirectories(entryPath);
                } else if (entry.isSymbolicLink()) {
                    Path linkTarget = Paths.get(entry.getLinkName());
                    Files.createSymbolicLink(entryPath, linkTarget);
                } else {
                    Files.createDirectories(entryPath.getParent());

                    try (FileOutputStream fos = new FileOutputStream(entryPath.toFile())) {
                        int bytesRead;
                        while ((bytesRead = tais.read(buffer)) != -1) {
                            fos.write(buffer, 0, bytesRead);
                        }
                    }

                    // 실행 권한 복원 (Unix/Mac)
                    if ((entry.getMode() & 0111) != 0) {
                        entryPath.toFile().setExecutable(true, false);
                    }
                }
            }
        }

        logger.debug("tar.gz extraction completed");
    }

    /**
     * 파일 형식 감지 (magic bytes 기반)
     */
    private String detectArchiveType(Path file) throws IOException {
        byte[] header = new byte[4];
        try (FileInputStream fis = new FileInputStream(file.toFile())) {
            int bytesRead = fis.read(header);
            if (bytesRead < 2) {
                return "unknown";
            }
        }

        // ZIP magic: 0x50 0x4B (PK)
        if (header[0] == 0x50 && header[1] == 0x4B) {
            return "zip";
        }

        // GZIP magic: 0x1F 0x8B
        if ((header[0] & 0xFF) == 0x1F && (header[1] & 0xFF) == 0x8B) {
            return "tar.gz";
        }

        return "unknown";
    }

    /**
     * OS 보안 제한 해제
     */
    private void removeSecurityRestrictions(Path executable) {
        String os = Platform.getOS();

        if (Platform.OS_MACOSX.equals(os)) {
            applyMacOSCodeSignature(executable);
        } else if (Platform.OS_WIN32.equals(os)) {
            removeWindowsZoneIdentifier(executable);
        }
    }

    /**
     * macOS: ad-hoc 코드 서명 적용
     */
    private void applyMacOSCodeSignature(Path executable) {
        try {
            logger.debug("Applying macOS code signature to: " + executable);

            // 1. 확장 속성 제거 (quarantine 등)
            ProcessBuilder xattrPb = new ProcessBuilder("xattr", "-cr", executable.toString());
            xattrPb.redirectErrorStream(true);
            Process xattrProcess = xattrPb.start();
            xattrProcess.waitFor();
            logger.debug("Extended attributes cleared");

            // 2. ad-hoc 서명 적용
            ProcessBuilder codesignPb = new ProcessBuilder(
                "codesign", "--force", "--deep", "--sign", "-", executable.toString()
            );
            codesignPb.redirectErrorStream(true);
            Process codesignProcess = codesignPb.start();
            int exitCode = codesignProcess.waitFor();

            if (exitCode == 0) {
                logger.debug("macOS code signature applied successfully");
            } else {
                logger.warn("macOS code signature failed with exit code " + exitCode);
            }
        } catch (Exception e) {
            logger.warn("Failed to apply macOS code signature: " + e.getMessage());
        }
    }

    /**
     * Windows: Zone.Identifier 제거
     */
    private void removeWindowsZoneIdentifier(Path executable) {
        try {
            logger.debug("Removing Windows Zone.Identifier from: " + executable);

            ProcessBuilder pb = new ProcessBuilder(
                "powershell", "-NoProfile", "-Command",
                "Unblock-File", "-Path", "'" + executable.toString() + "'"
            );
            pb.redirectErrorStream(true);
            Process process = pb.start();
            int exitCode = process.waitFor();

            if (exitCode == 0) {
                logger.debug("Windows Zone.Identifier removed successfully");
            } else {
                logger.warn("Windows Unblock-File failed with exit code " + exitCode);
            }
        } catch (Exception e) {
            logger.warn("Failed to remove Windows Zone.Identifier: " + e.getMessage());
        }
    }

    /**
     * 디렉토리 삭제
     */
    private void deleteDirectory(Path directory) throws IOException {
        if (!Files.exists(directory)) {
            return;
        }

        Files.walkFileTree(directory, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                deleteWithReadOnlyFallback(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                deleteWithReadOnlyFallback(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /**
     * 파일/디렉토리 삭제. 읽기 전용 속성으로 인한 삭제 실패 시 속성을 해제하고 재시도한다.
     *
     * <p>git은 loose object를 항상 읽기 전용으로 생성하며, Windows에서는 읽기 전용 파일의
     * 삭제가 거부({@link AccessDeniedException})된다. (Unix는 부모 디렉토리 권한에만 의존하므로 영향 없음)
     * 설치 디렉토리 정리 시 이 읽기 전용 파일 때문에 업데이트가 실패하지 않게 한다.
     */
    private void deleteWithReadOnlyFallback(Path path) throws IOException {
        try {
            Files.delete(path);
        } catch (AccessDeniedException e) {
            // 읽기 전용 속성 해제 후 재시도
            if (path.toFile().setWritable(true)) {
                Files.delete(path);
            } else {
                throw e;
            }
        }
    }
}
