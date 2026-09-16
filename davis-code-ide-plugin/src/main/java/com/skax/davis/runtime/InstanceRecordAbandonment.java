package com.skax.davis.runtime;

import com.skax.davis.runtime.protocol.TimestampUtil;

/**
 * 인스턴스 기록(runtime.json)의 버림(abandonment) 판정.
 *
 * <p>재사용 자격과 생존은 다른 질문이다. 재사용 자격(launch·controller·version 일치)은
 * "이 기록을 내가 다시 쓸 수 있는가"이고, 버림 판정은 "이 기록이 더 이상 아무런
 * 런타임도 가리키지 않는가"이다. 다른 IDE·다른 버전이 남긴 죽은 기록도 재사용 자격은
 * 없지만 버림 판정 대상이므로, 이 판정은 재사용 자격 검사보다 먼저 해야 한다.</p>
 *
 * <p>PID 단독으로 판정하지 않는다 — PID 는 살아 있는데 포트가 비었으면 그 PID 는
 * 다른 프로세스의 것이다. 포트가 살아 있으면(PID 재할당 포함) 기록을 지우지 않는다.</p>
 *
 * <p>{@link PortProbe#UNKNOWN} 을 {@link PortProbe#FREE} 로 읽으면 부하 걸린
 * 런타임의 기록을 지운다. 판정 불가는 살아 있는 쪽으로 해석한다.</p>
 *
 * <p>파일 시스템·네트워크를 쓰지 않는 순수 판정 로직이다. 입력 다섯 가지는 모두
 * 호출자가 확인해 넘긴다.</p>
 */
final class InstanceRecordAbandonment {

    /** 기록 포트의 연결 확인 결과. */
    enum PortProbe {
        /** 연결 거부 — 포트가 비어 있다. */
        FREE,
        /** 연결 성공 — 포트가 사용 중이다. */
        IN_USE,
        /** 타임아웃 등 판정 불가. */
        UNKNOWN
    }

    /** 버림 판정에 쓰는 최소 기록 경과 시간(30분). */
    static final long MIN_AGE_MS = 30L * 60L * 1000L;

    private InstanceRecordAbandonment() {
        // Utility class
    }

    /**
     * 기록이 마지막으로 갱신된 뒤 흐른 시간을 계산한다.
     *
     * <p>{@code updatedAt} 을 먼저 쓰고, 없거나 못 읽으면 {@code startedAt} 을 쓴다.
     * 둘 다 못 읽으면 {@code null}. 음수(시계가 뒤로 감)는 0.</p>
     *
     * @param updatedAt 기록의 updated_at 문자열 (없으면 null)
     * @param startedAt 기록의 started_at 문자열 (없으면 null)
     * @param nowMs 현재 시각 epoch millis
     * @return 경과 ms, 읽을 시각이 없으면 null
     */
    static Long recordAgeMs(String updatedAt, String startedAt, long nowMs) {
        Long epoch = TimestampUtil.parseIsoToEpochMillis(updatedAt);
        if (epoch == null) {
            epoch = TimestampUtil.parseIsoToEpochMillis(startedAt);
        }
        if (epoch == null) {
            return null;
        }
        long age = nowMs - epoch;
        return age < 0 ? 0L : age;
    }

    /**
     * 인스턴스 기록이 버려졌는지 판정한다.
     *
     * @param pidAlive 기록의 PID 가 살아 있다
     * @param port 기록 포트의 확인 결과
     * @param heartbeatStale heartbeat 가 끊겼다 (없거나 못 읽으면 true)
     * @param recordAgeMs 기록 경과 ms (못 읽으면 null)
     * @param ownController 기록의 controller 가 "eclipse" 다
     * @return 버려졌으면 true
     */
    static boolean isAbandoned(boolean pidAlive, PortProbe port, boolean heartbeatStale,
                               Long recordAgeMs, boolean ownController) {
        if (port != PortProbe.FREE) {
            return false;
        }
        boolean olderThanFloor = recordAgeMs != null && recordAgeMs >= MIN_AGE_MS;
        if (pidAlive) {
            return heartbeatStale && olderThanFloor;
        }
        if (ownController) {
            return true;
        }
        return heartbeatStale && olderThanFloor;
    }
}
