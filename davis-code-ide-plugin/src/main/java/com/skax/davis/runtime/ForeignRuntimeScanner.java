package com.skax.davis.runtime;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.LongPredicate;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 이 세션이 소유하지 않은 살아있는 Runtime 인스턴스를 <code>~/.davis-code/instances</code>
 * 에서 찾아낸다.
 *
 * <p>{@code RuntimeManager.cleanupStaleRuntimes()} 와 달리 <b>controller 로 거르지 않는다</b>.
 * 그쪽은 "재사용할 eclipse 런타임 찾기"가 목적이라 {@code controller != "eclipse"} 를 건너뛰지만,
 * 여기서는 설치 파일을 잠그는 프로세스를 찾는 것이 목적이므로 소유자와 무관하게 전부 본다.
 * 다른 Eclipse 인스턴스가 띄운 런타임도 같은 버전이면 똑같이 잠그기 때문에 controller 가
 * 아니라 <b>포트</b>로 자기 것을 가려낸다.</p>
 *
 * <p>이 클래스는 <b>버전으로 좁히지 않는다</b> — 살아 있는 인스턴스를 전부 돌려준다.
 * 설치는 {@code runtime-versions/<버전>/} 에 버전별로 들어가므로 다른 버전을 실행 중인
 * 런타임은 교체 대상 파일을 잠그지 않는데, 그 판정은
 * {@link ForeignRuntimeInstance#locksInstallDir(java.nio.file.Path)} 가 맡는다.</p>
 *
 * <p>판정 기준은 heartbeat 신선도가 아니라 <b>PID 생존</b>이다 — heartbeat 가 낡았어도
 * 프로세스가 살아 있으면 파일 잠금은 그대로다.</p>
 *
 * <p>Eclipse Platform 에 의존하지 않는 순수 클래스다 (단위 테스트 대상). 프로세스 생존
 * 확인은 OS 의존이므로 호출자가 주입한다.</p>
 */
public final class ForeignRuntimeScanner {

    private ForeignRuntimeScanner() {
        // 유틸리티 클래스 — 인스턴스화 금지
    }

    /**
     * instances 디렉토리를 스캔해 자기 포트가 아닌 살아있는 인스턴스를 반환한다.
     *
     * @param instancesDir <code>~/.davis-code/instances</code>. 없으면 빈 목록
     * @param ownPort 이 세션이 쓰는 포트 (결과에서 제외)
     * @param pidAlive PID 생존 확인자 (OS 의존이라 주입)
     * @return 포트 오름차순으로 정렬된 인스턴스 목록. 비어 있을 수 있다
     */
    public static List<ForeignRuntimeInstance> scan(Path instancesDir, int ownPort, LongPredicate pidAlive) {
        if (instancesDir == null || !Files.isDirectory(instancesDir)) {
            return Collections.emptyList();
        }

        List<ForeignRuntimeInstance> found = new ArrayList<>();
        ObjectMapper mapper = new ObjectMapper();

        try (DirectoryStream<Path> dirs = Files.newDirectoryStream(instancesDir)) {
            for (Path dir : dirs) {
                if (!Files.isDirectory(dir)) {
                    continue;
                }
                int port = parsePort(dir);
                if (port < 0 || port == ownPort) {
                    continue;
                }
                Path runtimeJson = dir.resolve("runtime.json");
                if (!Files.exists(runtimeJson)) {
                    continue;
                }
                try {
                    String raw = new String(Files.readAllBytes(runtimeJson), StandardCharsets.UTF_8);
                    @SuppressWarnings("unchecked")
                    Map<String, Object> json = mapper.readValue(raw, Map.class);

                    long pid = json.get("pid") instanceof Number ? ((Number) json.get("pid")).longValue() : -1L;
                    if (pid <= 0 || !pidAlive.test(pid)) {
                        continue;
                    }
                    String controller = json.get("controller") == null
                            ? "" : String.valueOf(json.get("controller"));
                    String executable = json.get("executable") == null
                            ? "" : String.valueOf(json.get("executable"));
                    found.add(new ForeignRuntimeInstance(port, pid, controller, executable));
                } catch (Exception e) {
                    // 파싱 실패한 인스턴스는 소유자를 알 수 없다. 존재를 단정할 수 없으므로 건너뛴다 —
                    // 설치가 실패하면 기존 경로대로 AccessDenied 가 그대로 드러난다.
                    continue;
                }
            }
        } catch (IOException e) {
            return Collections.emptyList();
        }

        found.sort(Comparator.comparingInt(ForeignRuntimeInstance::getPort));
        return found;
    }

    /**
     * 다른 클라이언트 런타임의 종료 확인 창 본문.
     *
     * <p>실행 중인 파일이 잠기는 것은 Windows 뿐이다. macOS·Linux 에서는 잠기지 않지만, 실행 중인 설치본을 교체하면 그
     * 런타임이 이미 열어 둔 파일과 새로 읽는 파일이 어긋나 깨질 수 있다.</p>
     */
    public static String shutdownPrompt(List<ForeignRuntimeInstance> instances, boolean windows) {
        StringBuilder list = new StringBuilder();
        for (ForeignRuntimeInstance instance : instances) {
            list.append("  - ").append(instance.getDisplayName())
                .append(" (포트 ").append(instance.getPort()).append(")\n");
        }
        String reason = windows
            ? "아래 AXGentic Code Runtime이 설치할 버전의 실행 파일을 쓰고 있어 파일이 잠겨 있습니다:"
            : "아래 AXGentic Code Runtime이 교체할 설치본으로 실행 중입니다. 실행 중에 설치본을 교체하면 그 Runtime이 깨질 수 있습니다:";
        return reason + "\n\n" + list
            + "\nRuntime을 교체하려면 이 Runtime을 종료해야 하며, 해당 클라이언트에서 진행 중인 작업이 중단됩니다.\n"
            + "자동으로 다시 시작되지 않을 수 있으므로 필요하면 해당 클라이언트에서 Runtime을 다시 시작하세요.";
    }

    /** 인스턴스 디렉토리 이름이 곧 포트다 (RuntimeManager 와 동일 규약). 숫자가 아니면 -1. */
    private static int parsePort(Path dir) {
        try {
            return Integer.parseInt(dir.getFileName().toString());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
