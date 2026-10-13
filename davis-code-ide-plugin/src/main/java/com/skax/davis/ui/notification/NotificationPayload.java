package com.skax.davis.ui.notification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 사용자 대면 알림(kind=notification) payload.
 *
 * <p>Runtime 계약: s2c push 전용이며 발신원 판별은 {@link #getSource()}, 표시 정책 분기는
 * {@link #getStatus()}가 담당한다. 구조화 상태는 payload에 싣지 않고 {@link #getRefId()}로
 * 발신원 조회 API를 pull한다.</p>
 *
 * <p>알림 센터(inbox) 영속 시 이 객체가 그대로 JSON 직렬화되므로 필드 추가·제거는
 * 기존 저장본과의 호환을 고려할 것 ({@link JsonIgnoreProperties}로 미지 필드는 무시).</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class NotificationPayload {

    /** 발신원: 에이전트 / 루프 / 백그라운드 잡 / LLM 전환 / 스킬 */
    public static final String SOURCE_AGENT = "agent";
    public static final String SOURCE_LOOP = "loop";
    public static final String SOURCE_JOB = "job";
    public static final String SOURCE_LLM = "llm";
    public static final String SOURCE_SKILL = "skill";
    /** 예약 작업(Cron 기반 자동 실행) 발화 결과. */
    public static final String SOURCE_SCHEDULE = "schedule";

    /** 사용자가 시작하지 않은 알림 — 나중 확인이 핵심 시나리오라 사라지지 않게 표시한다. */
    public static final String STATUS_PROACTIVE = "proactive";

    private String source;
    private String status;
    private String message;
    private String title;
    private List<String> attachments = Collections.emptyList();
    private String refId;
    /** 전문 (선택) — 본문은 한 줄 요지, 긴 내용은 여기. 알림 센터 상세 창이 본문 아래에 보여 준다. */
    private String detail;

    /** Jackson 역직렬화용 (알림 센터 저장본 복원). */
    public NotificationPayload() {
    }

    public NotificationPayload(String source, String status, String message,
            String title, List<String> attachments, String refId) {
        this.source = source;
        this.status = status;
        this.message = message;
        this.title = title;
        this.attachments = attachments != null ? attachments : Collections.emptyList();
        this.refId = refId;
    }

    /**
     * wire payload(data 맵) → 모델. 필수 필드인 message가 비면 null을 반환한다
     * (알림은 유실 허용 채널이라 결함 payload는 조용히 버린다).
     *
     * <p>미지 source/status 값은 그대로 보존한다 — 구버전 IDE가 신규 발신원을 만나도
     * 표시는 되어야 하고, 라벨만 원문으로 떨어진다.</p>
     */
    public static NotificationPayload fromWire(Map<String, Object> data) {
        if (data == null) {
            return null;
        }
        String message = asString(data.get("message"));
        if (message == null || message.trim().isEmpty()) {
            return null;
        }
        NotificationPayload payload = new NotificationPayload(
                asString(data.get("source")),
                asString(data.get("status")),
                message,
                asString(data.get("title")),
                asStringList(data.get("attachments")),
                asString(data.get("refId")));
        payload.setDetail(asString(data.get("detail")));
        return payload;
    }

    private static String asString(Object value) {
        return value instanceof String ? (String) value : null;
    }

    private static List<String> asStringList(Object value) {
        if (!(value instanceof List)) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        for (Object item : (List<?>) value) {
            if (item instanceof String && !((String) item).trim().isEmpty()) {
                result.add((String) item);
            }
        }
        return result;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    /** 전문 — 없거나 공백뿐이면 null. */
    public String getDetail() {
        return detail != null && !detail.trim().isEmpty() ? detail : null;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }

    /** 표시용 첨부 절대경로 목록 (상대경로 계약 없음 — IDE는 해석하지 않는다). */
    public List<String> getAttachments() {
        return attachments != null ? attachments : Collections.emptyList();
    }

    public void setAttachments(List<String> attachments) {
        this.attachments = attachments != null ? attachments : Collections.emptyList();
    }

    /** 발신원 참조 ID — source='loop'이면 loopId, 'job'이면 jobId. */
    public String getRefId() {
        return refId;
    }

    public void setRefId(String refId) {
        this.refId = refId;
    }

    @JsonIgnore
    public boolean isProactive() {
        return STATUS_PROACTIVE.equals(status);
    }

    /** 토스트/목록 제목 — title이 비면 발신원 라벨로 대체한다. */
    @JsonIgnore
    public String getDisplayTitle() {
        if (title != null && !title.trim().isEmpty()) {
            return title.trim();
        }
        return getSourceLabel();
    }

    /** 발신원 한글 라벨. 미지 source는 원문 그대로 (구버전 IDE 하위호환). */
    @JsonIgnore
    public String getSourceLabel() {
        if (SOURCE_AGENT.equals(source)) {
            return "에이전트";
        }
        if (SOURCE_LOOP.equals(source)) {
            return "루프";
        }
        if (SOURCE_JOB.equals(source)) {
            return "백그라운드 작업";
        }
        if (SOURCE_LLM.equals(source)) {
            return "LLM";
        }
        if (SOURCE_SKILL.equals(source)) {
            return "스킬";
        }
        if (SOURCE_SCHEDULE.equals(source)) {
            return "예약 작업";
        }
        return source != null ? source : "알림";
    }
}
