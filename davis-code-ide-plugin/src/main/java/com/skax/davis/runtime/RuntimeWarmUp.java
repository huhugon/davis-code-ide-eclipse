package com.skax.davis.runtime;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 설치한 런타임을 {@code --self-check} 로 한 번 실행해 둔다 — CLI·데스크톱·VS Code 의 설치 예열과 같은 방식.
 *
 * <p>런타임의 {@code --self-check} 는 앱 모듈을 전부 import 하고 서버를 띄우지 않는다(포트·인스턴스 기록에 닿지 않는다).
 * 새 버전의 첫 실행은 운영체제가 번들의 확장 모듈을 파일마다 검사해(Windows Defender·macOS 서명 검사) 기동 대기 한도에
 * 가깝게 걸린다. 그 검사는 파일을 처음 로드할 때 한 번만 일어나므로 설치 때 미리 치르면 첫 기동이 두 번째 기동만큼
 * 빨라진다. 판정이 아니다 — 실패하거나 한도를 넘어도 설치는 유효하고, 첫 기동이 느릴 뿐이다.</p>
 *
 * <p>Platform 에 의존하지 않는다(로그는 호출자가 남긴다) — 단위 시험에서 실제 프로세스로 확인한다.</p>
 */
public final class RuntimeWarmUp {

    /** 기동 대기 한도와 같은 값 — 설치 때 이만큼 기다리지 못하면 첫 기동도 같은 이유로 그만큼 걸린다. */
    public static final Duration TIMEOUT = Duration.ofSeconds(180);

    /** 시간 초과로 강제 종료한 뒤 프로세스 종료를 기다리는 한도. */
    private static final long KILL_GRACE_SECONDS = 10;

    private static final int OUTPUT_EXCERPT_CHARS = 300;

    private RuntimeWarmUp() {
    }

    /** 예열 결과. 성공이면 {@code detail} 은 걸린 시간, 실패면 사람에게 보여줄 사유. */
    public static final class Result {
        private final boolean ok;
        private final String detail;

        Result(boolean ok, String detail) {
            this.ok = ok;
            this.detail = detail;
        }

        public boolean isOk() {
            return ok;
        }

        public String getDetail() {
            return detail;
        }
    }

    /**
     * {@code <executable> --self-check} 를 실행하고 끝나기를 {@code timeout} 까지 기다린다. 예외를 던지지 않는다.
     *
     * <p>한도를 넘으면 프로세스 트리째 끝낸다. 번들 실행 파일은 실제 런타임을 손자로 띄우므로 직접 자식만 끝내면 손자가
     * 남아 설치 파일을 쥐고, 이어지는 버전 디렉터리 이동이 막힌다(Windows 공유 위반). 자손 목록은 부모를 끝내기 전에
     * 잡는다 — 부모가 끝나면 손자는 다른 부모 아래로 옮겨 목록에서 빠진다.</p>
     */
    public static Result warmUp(Path executable, Duration timeout) {
        long started = System.nanoTime();
        Process process;
        try {
            process = new ProcessBuilder(executable.toString(), "--self-check")
                    .redirectErrorStream(true)
                    .start();
        } catch (IOException | RuntimeException e) {
            return new Result(false, "could not run: " + e.getMessage());
        }
        try { // 입력은 쓰지 않는다
            process.getOutputStream().close();
        } catch (IOException ignored) {
            // 닫지 못해도 예열에는 상관없다
        }
        TailReader tail = new TailReader(process.getInputStream());
        tail.start();
        try {
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                killTree(process);
                return new Result(false, "did not exit within " + Math.round(timeout.toMillis() / 1000.0) + "s");
            }
            long seconds = Math.round((System.nanoTime() - started) / 1_000_000_000.0);
            int code = process.exitValue();
            if (code != 0) {
                tail.join(TimeUnit.SECONDS.toMillis(2));
                String excerpt = tail.text().trim(); // 요약 줄이 출력 끝에 있다
                return new Result(false, "--self-check exited with code " + code + " after " + seconds + "s"
                        + (excerpt.isEmpty() ? "" : ": " + excerpt));
            }
            return new Result(true, seconds + "s");
        } catch (InterruptedException e) {
            killTree(process);
            Thread.currentThread().interrupt();
            return new Result(false, "interrupted");
        }
    }

    private static void killTree(Process process) {
        List<ProcessHandle> descendants = process.descendants().collect(Collectors.toList());
        process.destroyForcibly();
        descendants.forEach(ProcessHandle::destroyForcibly);
        try {
            process.waitFor(KILL_GRACE_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 출력을 끝까지 읽어 파이프가 차서 멈추지 않게 하고, 마지막 {@value #OUTPUT_EXCERPT_CHARS} 자만 남긴다. */
    private static final class TailReader extends Thread {
        private final InputStream in;
        private final StringBuilder buffer = new StringBuilder();

        TailReader(InputStream in) {
            super("runtime-warmup-output");
            setDaemon(true);
            this.in = in;
        }

        @Override
        public void run() {
            byte[] chunk = new byte[4096];
            try {
                int n;
                while ((n = in.read(chunk)) != -1) {
                    String text = new String(chunk, 0, n, StandardCharsets.UTF_8);
                    synchronized (buffer) {
                        buffer.append(text);
                        if (buffer.length() > OUTPUT_EXCERPT_CHARS * 2) {
                            buffer.delete(0, buffer.length() - OUTPUT_EXCERPT_CHARS);
                        }
                    }
                }
            } catch (IOException ignored) {
                // 프로세스를 끝내면 파이프가 닫힌다
            }
        }

        String text() {
            synchronized (buffer) {
                int from = Math.max(0, buffer.length() - OUTPUT_EXCERPT_CHARS);
                return buffer.substring(from);
            }
        }
    }
}
