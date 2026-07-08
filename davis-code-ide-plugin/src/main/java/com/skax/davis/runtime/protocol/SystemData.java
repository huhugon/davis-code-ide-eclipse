package com.skax.davis.runtime.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * DC-435: WebSocket {@code system/connected} 메시지의 data payload.
 *
 * Runtime이 WebSocket 연결 시 IDE에게 전달하는 메타데이터. 버전 호환성 협상 +
 * capabilities 광고에 사용.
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

    /** Runtime이 사용하는 프로토콜 버전 (예: "2.5"). */
    @JsonProperty("protocol_version")
    private String protocolVersion;

    /** Runtime이 수용 가능한 최소 프로토콜 버전. */
    @JsonProperty("min_protocol_version")
    private String minProtocolVersion;

    /** Runtime 릴리스 버전 (예: "2.5.1"). */
    @JsonProperty("runtime_version")
    private String runtimeVersion;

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

    public String getProtocolVersion() {
        return protocolVersion;
    }

    public void setProtocolVersion(String protocolVersion) {
        this.protocolVersion = protocolVersion;
    }

    public String getMinProtocolVersion() {
        return minProtocolVersion;
    }

    public void setMinProtocolVersion(String minProtocolVersion) {
        this.minProtocolVersion = minProtocolVersion;
    }

    public String getRuntimeVersion() {
        return runtimeVersion;
    }

    public void setRuntimeVersion(String runtimeVersion) {
        this.runtimeVersion = runtimeVersion;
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
