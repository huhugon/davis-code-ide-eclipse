package com.skax.davis.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@DisplayName("JobOutputPathGuard")
class JobOutputPathGuardTest {

    @TempDir
    Path tmp;

    private Path home() throws IOException {
        return Files.createDirectories(tmp.resolve(".davis-code"));
    }

    private Path jobOut(Path home) throws IOException {
        Path jobs = Files.createDirectories(home.resolve("runtime/workspaces/ws-1/jobs"));
        return Files.writeString(jobs.resolve("job-0123456789ab.out"), "line\n");
    }

    @Test
    @DisplayName("~/.davis-code 아래 .out 파일은 실제 경로로 연다")
    void opensJobOutputUnderDavisHome() throws IOException {
        Path home = home();
        Path out = jobOut(home);
        assertEquals(out.toRealPath(), JobOutputPathGuard.resolveOpenable(out.toString(), home));
    }

    @Test
    @DisplayName("범위 밖·확장자 다름·상대 경로·없는 파일·빈 값은 열지 않는다")
    void rejectsEverythingElse() throws IOException {
        Path home = home();
        Path outside = Files.writeString(tmp.resolve("secret.out"), "x");
        Path notOut = Files.writeString(home.resolve("config.json"), "{}");
        assertNull(JobOutputPathGuard.resolveOpenable(outside.toString(), home));
        assertNull(JobOutputPathGuard.resolveOpenable(notOut.toString(), home));
        assertNull(JobOutputPathGuard.resolveOpenable("runtime/jobs/job-1.out", home));
        assertNull(JobOutputPathGuard.resolveOpenable(home.resolve("missing.out").toString(), home));
        assertNull(JobOutputPathGuard.resolveOpenable(
                Files.createDirectories(home.resolve("dir.out")).toString(), home));
        assertNull(JobOutputPathGuard.resolveOpenable("  ", home));
        assertNull(JobOutputPathGuard.resolveOpenable(null, home));
    }

    @Test
    @DisplayName(".. 로 범위를 벗어나는 경로는 열지 않는다")
    void rejectsTraversal() throws IOException {
        Path home = home();
        Files.writeString(tmp.resolve("x.out"), "x");
        assertNull(JobOutputPathGuard.resolveOpenable(home.resolve("../x.out").toString(), home));
    }

    @Test
    @DisplayName("범위 안의 심볼릭 링크가 밖의 파일을 가리키면 열지 않는다")
    void rejectsSymlinkEscape() throws IOException {
        Path home = home();
        Path outside = Files.writeString(tmp.resolve("target.out"), "x");
        Path link = home.resolve("link.out");
        try {
            Files.createSymbolicLink(link, outside);
        } catch (UnsupportedOperationException | IOException e) {
            assumeTrue(false, "심볼릭 링크를 만들 수 없는 환경");
        }
        assertNull(JobOutputPathGuard.resolveOpenable(link.toString(), home));
    }
}
