package com.skax.davis.runtime;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Windows {@code netstat -ano} 출력에서, 로컬 주소의 포트가 정확히 {@code port} 인 TCP 대기 소켓의 PID 를 고른다.
 *
 * <p>{@code findstr :<포트>} 는 부분 일치라서 {@code :30001} 같은 다른 포트와, 외부 주소가 그 포트인 연결 — 런타임에
 * 접속해 있는 다른 클라이언트 — 까지 걸린다. 여기서 고른 PID 는 강제 종료에 쓰이므로 열을 직접 확인한다.
 * 상태 열(LISTENING)은 Windows 표시 언어에 따라 번역될 수 있어 보지 않고, 대기 소켓의 외부 주소가 포트 0 인 것으로 가린다.
 * CLI·IntelliJ 와 같은 규칙이다.</p>
 */
final class PortListeners {

    private PortListeners() {
    }

    static List<String> fromNetstat(String output, int port) {
        Set<String> pids = new LinkedHashSet<>();
        for (String line : output.split("\\r?\\n")) {
            String[] cols = line.trim().split("\\s+");
            String pid = cols[cols.length - 1];
            if (cols.length >= 4
                    && "TCP".equals(cols[0])
                    && cols[1].endsWith(":" + port)
                    && cols[2].endsWith(":0")
                    && pid.matches("\\d+")
                    && !"0".equals(pid)) {
                pids.add(pid);
            }
        }
        return new ArrayList<>(pids);
    }
}
