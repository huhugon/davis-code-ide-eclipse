package com.skax.davis;

/**
 * DAVIS Code Eclipse Plugin 상수 정의
 *
 * 버전 호환성 및 플러그인 설정 관련 상수들을 정의합니다.
 */
public final class DavisPluginConstants {

    private DavisPluginConstants() {
        // Utility class - prevent instantiation
    }

    // ========== 버전 호환성 ==========

    /**
     * 이 플러그인이 요구하는 최소 Runtime 버전
     *
     * 플러그인 빌드 시점에 테스트된 최소 Runtime 버전입니다.
     * Runtime 버전이 이보다 낮으면 호환성 경고를 표시합니다.
     *
     * 형식: Major.Minor.Patch (예: "2.0.0")
     */
    public static final String MIN_RUNTIME_VERSION = "2.0.0";

    /**
     * 이 플러그인의 API 버전
     *
     * Runtime과 통신하는 프로토콜 버전입니다.
     * WebSocket 메시지 포맷, REST API 스키마 등이 변경되면 버전업됩니다.
     *
     * Breaking change가 있을 때만 버전을 올립니다.
     */
    public static final String API_VERSION = "v1";

    // ========== 기본 설정 ==========

    /**
     * 기본 Runtime 포트
     */
    public static final int DEFAULT_RUNTIME_PORT = 8000;

    /**
     * Runtime 시작 대기 시간 (초)
     */
    public static final int RUNTIME_STARTUP_TIMEOUT_SECONDS = 60;

    /**
     * Health check 간격 (밀리초)
     */
    public static final int HEALTH_CHECK_INTERVAL_MS = 5000;

    /**
     * WebSocket 재연결 대기 시간 (밀리초)
     */
    public static final int WEBSOCKET_RECONNECT_DELAY_MS = 3000;

    /**
     * WebSocket 최대 재연결 시도 횟수
     */
    public static final int WEBSOCKET_MAX_RECONNECT_ATTEMPTS = 5;
}
