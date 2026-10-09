package com.skax.davis.runtime.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * DC-435: WebSocket {@code system/connected} 메시지의 data payload.
 *
 * Runtime이 WebSocket 연결 시 IDE에게 전달하는 메타데이터. 통신 규약 버전은 이 메시지가 아니라
 * Runtime {@code GET /info} 에서 읽는다({@code RuntimeFeatures}).
 *
 * Runtime 측 정의: davis-code-runtime/src/app/websocket/domains/system.py
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SystemData {

    /** WebSocket 세션 ID (Runtime 생성). */
    @JsonProperty("sessionId")
    @JsonAlias("session_id")
    private String sessionId;

    /** 메시지 생성 시각 (ISO 8601). */
    @JsonProperty("timestamp")
    private String timestamp;

    // ── DC-435 신규 필드 (Optional: 구버전 Runtime은 송출하지 않음) ──

    /** Runtime 인스턴스 고유 ID (davis-cli cleanup의 PID 재활용 판별용). */
    @JsonProperty("instance_id")
    private String instanceId;

    /**
     * Runtime이 제공하는 기능 플래그.
     * 알려진 키: chat, diff_engine, skill_system, mcp_integration, multi_turn.
     * 모르는 키는 무시 (false로 취급).
     */
    @JsonProperty("capabilities")
    private Map<String, Object> capabilities;

    public SystemData() {
        // Jackson default constructor
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public String getInstanceId() {
        return instanceId;
    }

    public void setInstanceId(String instanceId) {
        this.instanceId = instanceId;
    }

    public Map<String, Object> getCapabilities() {
        return capabilities;
    }

    public void setCapabilities(Map<String, Object> capabilities) {
        this.capabilities = capabilities;
    }

    /** 특정 capability가 활성화되어 있는지 확인 (기본 false). */
    public boolean hasCapability(String key) {
        if (capabilities == null) {
            return false;
        }
        Object value = capabilities.get(key);
        return value instanceof Boolean && (Boolean) value;
    }
}
