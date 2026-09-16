package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PortListenersTest {

    private static String netstat(String... rows) {
        StringBuilder out = new StringBuilder("\r\n활성 연결\r\n\r\n  프로토콜  로컬 주소              외부 주소              상태            PID\r\n");
        for (String row : rows) {
            out.append(row).append("\r\n");
        }
        return out.toString();
    }

    @Test
    @DisplayName("뒤에 숫자가 더 붙은 다른 포트(:30001)는 고르지 않는다")
    void longerPortIsNotMatched() {
        String out = netstat("  TCP    0.0.0.0:30001          0.0.0.0:0              LISTENING       2222");

        assertEquals(Collections.emptyList(), PortListeners.fromNetstat(out, 3000));
    }

    @Test
    @DisplayName(":3000 과 :30001 이 섞여 있으면 :3000 의 PID 만 고른다")
    void exactPortAmongLongerPorts() {
        String out = netstat(
                "  TCP    0.0.0.0:30001          0.0.0.0:0              LISTENING       2222",
                "  TCP    0.0.0.0:3000           0.0.0.0:0              LISTENING       1111");

        assertEquals(List.of("1111"), PortListeners.fromNetstat(out, 3000));
    }

    @Test
    @DisplayName("외부 주소가 그 포트인 연결(접속한 클라이언트)의 PID 는 고르지 않는다")
    void connectedClientsAreNotMatched() {
        String out = netstat(
                "  TCP    127.0.0.1:8000         0.0.0.0:0              LISTENING       4444",
                "  TCP    127.0.0.1:54321        127.0.0.1:8000         ESTABLISHED     3333",
                "  TCP    127.0.0.1:8000         127.0.0.1:54321        ESTABLISHED     4444",
                "  TCP    127.0.0.1:54400        127.0.0.1:8000         TIME_WAIT       5555");

        assertEquals(List.of("4444"), PortListeners.fromNetstat(out, 8000));
    }

    @Test
    @DisplayName("같은 PID 의 IPv4·IPv6 대기 줄은 하나로 합친다")
    void ipv4AndIpv6RowsOfSamePidAreMerged() {
        String out = netstat(
                "  TCP    0.0.0.0:8000           0.0.0.0:0              LISTENING       4444",
                "  TCP    [::]:8000              [::]:0                 LISTENING       4444");

        assertEquals(List.of("4444"), PortListeners.fromNetstat(out, 8000));
    }

    @Test
    @DisplayName("IPv6 대기 줄만 있어도 고른다")
    void ipv6OnlyRowIsMatched() {
        String out = netstat("  TCP    [::1]:8000             [::]:0                 LISTENING       4444");

        assertEquals(List.of("4444"), PortListeners.fromNetstat(out, 8000));
    }

    @Test
    @DisplayName("상태 열이 번역돼 있어도 대기 소켓을 고른다")
    void translatedStateColumnIsMatched() {
        String out = netstat("  TCP    0.0.0.0:8000           0.0.0.0:0              ABHÖREN         4444");

        assertEquals(List.of("4444"), PortListeners.fromNetstat(out, 8000));
    }

    @Test
    @DisplayName("UDP 줄과 PID 0 줄은 고르지 않는다")
    void udpAndPidZeroAreNotMatched() {
        String out = netstat(
                "  UDP    0.0.0.0:8000           *:*                                    5555",
                "  TCP    0.0.0.0:8000           0.0.0.0:0              LISTENING       0");

        assertEquals(Collections.emptyList(), PortListeners.fromNetstat(out, 8000));
    }

    @Test
    @DisplayName("연결 줄이 수백 개 섞인 긴 출력에서도 대기 줄의 PID 만 고른다")
    void longOutputWithManyConnections() {
        String[] rows = new String[601];
        for (int i = 0; i < 600; i += 2) {
            rows[i] = String.format("  TCP    127.0.0.1:%d        127.0.0.1:8000         TIME_WAIT       3333", 50000 + i);
            rows[i + 1] = String.format("  TCP    127.0.0.1:8000         127.0.0.1:%d        ESTABLISHED     4444", 50000 + i);
        }
        rows[600] = "  TCP    127.0.0.1:8000         0.0.0.0:0              LISTENING       4444";
        String out = netstat(rows);

        assertEquals(List.of("4444"), PortListeners.fromNetstat(out, 8000));
    }

    @Test
    @DisplayName("빈 출력이면 빈 목록이다")
    void emptyOutput() {
        assertEquals(Collections.emptyList(), PortListeners.fromNetstat("", 8000));
    }
}
