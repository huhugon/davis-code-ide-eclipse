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
 * - 기존 Runtime 백업
 * - 설치 실패 시 롤백
 * - 실행 권한 설정
 * - OS 보안 제한 해제 (macOS Gatekeeper, Windows SmartScreen)
 * - Cross-IDE 파일 락 (.lock)
 */
public class RuntimeInstaller {

    private static final Logger logger = LoggerFactory.getLogger(RuntimeInstaller.class);

    private static final int BUFFER_SIZE = 8192;
    private static final long LOCK_TIMEOUT_MS = 60_000;

    /**
     * 다운로드된 Runtime 설치
     *
     * @param downloadedFile 다운로드된 아카이브 파일
     * @param targetDir Runtime 설치 디렉토리
     * @param monitor Progress monitor
     * @throws IOException 설치 실패 시
     */
    public void install(Path downloadedFile, Path targetDir, IProgressMonitor monitor) throws IOException {
        logger.info("Installing Runtime from " + downloadedFile + " to " + targetDir);

        monitor.subTask("Acquiring install lock...");
        Path lockFile = targetDir.resolve(".lock");
        java.nio.channels.FileLock fileLock = null;
        java.io.RandomAccessFile raf = null;
        try {
            Files.createDirectories(targetDir);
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

        // 1. 기존 Runtime 백업
        Path backupDir = targetDir.resolveSibling("runtime-backup");
        boolean hasBackup = false;

        Path existingExecutable = getExecutablePath(targetDir);
        if (Files.exists(existingExecutable)) {
            logger.debug("Backing up existing Runtime to " + backupDir);
            monitor.subTask("Backing up existing Runtime...");

            // 기존 백업이 있으면 삭제
            if (Files.exists(backupDir)) {
                deleteDirectory(backupDir);
            }

            // 현재 Runtime 백업
            copyDirectory(targetDir, backupDir);
            hasBackup = true;
            logger.debug("Backup completed");
        }

        try {
            // 2. 기존 파일 삭제
            if (Files.exists(existingExecutable)) {
                logger.debug("Removing existing executable");
                Files.deleteIfExists(existingExecutable);
            }
            // onedir 구조의 _internal/ 폴더 삭제 (구버전 잔류 방지)
            Path internalDir = targetDir.resolve("_internal");
            if (Files.exists(internalDir)) {
                logger.debug("Removing existing _internal directory");
                deleteDirectory(internalDir);
            }

            // 3. 아카이브 압축 해제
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

            // 4. 실행 권한 설정 (Unix/Mac)
            Path executable = getExecutablePath(targetDir);
            if (!Platform.OS_WIN32.equals(Platform.getOS())) {
                logger.debug("Setting executable permission on " + executable);
                executable.toFile().setExecutable(true, false);
            }

            // 5. OS 보안 제한 해제
            monitor.subTask("Removing security restrictions...");
            removeSecurityRestrictions(executable);

            // 6. 백업 삭제 (설치 성공)
            if (hasBackup && Files.exists(backupDir)) {
                logger.debug("Installation successful, removing backup");
                deleteDirectory(backupDir);
            }

            logger.info("Runtime installation completed successfully");

        } catch (Exception e) {
            // 7. 실패 시 롤백
            logger.error("Installation failed, attempting rollback", e);

            if (hasBackup && Files.exists(backupDir)) {
                try {
                    monitor.subTask("Rolling back...");
                    // 실패한 설치 삭제
                    if (Files.exists(targetDir)) {
                        deleteDirectory(targetDir);
                    }
                    // 백업에서 복구
                    copyDirectory(backupDir, targetDir);
                    // 백업 삭제
                    deleteDirectory(backupDir);
                    logger.info("Rollback completed successfully");
                } catch (IOException rollbackError) {
                    logger.error("Rollback failed", rollbackError);
                }
            }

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
     * 디렉토리 복사
     */
    private void copyDirectory(Path source, Path target) throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Path targetDir = target.resolve(source.relativize(dir));
                Files.createDirectories(targetDir);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path targetFile = target.resolve(source.relativize(file));
                Files.copy(file, targetFile, StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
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
     * runtime-backup 정리/롤백 시 이 읽기 전용 git object 때문에 업데이트가 실패하던 문제를 방지한다.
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
