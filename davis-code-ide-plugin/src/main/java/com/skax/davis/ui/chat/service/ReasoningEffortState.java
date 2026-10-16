package com.skax.davis.ui.chat.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 대화별 생각 강도(reasoningEffort) 상태 — 순수 로직, OSGi 의존성 없음(유닛 테스트 대상).
 *
 * <p>Runtim 은 {@code workspace_state.data.reasoningEfforts}(공식 값 목록, 자유 문자열)와
 * {@code data.defaultReasoningEffort}(사용자가 골라놓지 않은 상태에 해당하는 공식 값)를
 * 알려 준다. 클라이언트는 값 집합을 하나도 몰른다 — 값은 그대로 표시하고, 사용자가 고른
 * 값만 {@code chat_request.data.reasoningEffort} 에 그대로 싣는다. 사용자가 고르지 않은
 * 대화는 필드 자체를 빼 요청을 바쁘지 않게 한다. 선택은 대화(chatId)별로 기억하며, 기억한
 * 값이 새 목록에 없으면(모델 변경 등) 기억을 지우고 기본 상태(=필드 없음)로 돌아간다.</p>
 *
 * <p>대화에서 모델을 따로 고른 상태(모델 오버라이드)에서는 선택 UI 를 숨기고 요청에도 싣지
 * 않는다 — 런타임의 생각 강도 목록은 프로젝트 설정 모델 기준이라 다른 모델에는 맞지 않기
 * 때문이다. 이 판정은 {@link #hasModelOverride()} 하나이고 화면 push({@link #statePayload})와
 * 모든 전송 경로({@link #applyToChatRequestData})가 같은 값을 쓴다. 앞서 고른 값은 지우지
 * 않으므로 오버라이드를 해제하면 그 값이 다시 보이고 다시 실린다.</p>
 *
 * <p>static 로거를 두지 않는다(스태틱 필드에 로거를 두면 클래스로더가 이중 로드된다 —
 * agent-gotchas/protocol-models.md 함정 11).</p>
 */
public final class ReasoningEffortState {

    private final Map<String, String> selectedByChatId = new HashMap<>();
    private List<String> supported = new ArrayList<>();
    private String defaultEffort = null;
    private String modelOverride = null;

    /**
     * 새로 받은 공식 값 목록을 적용한다.
     *
     * @param rawEfforts {@code data.reasoningEfforts} — {@code null} 이면 필드가 없는
     *                   legacy 런타임이므로 기존 상태를 건드리지 않는다. 목록은 비어도
     *                   괜찮고(=구분 단계 없음), 그 외 원소는 전부 필터링된다.
     * @param rawDefault {@code data.defaultReasoningEffort} — 표시용 정보일 뿐 요청에는
     *                   싣지 않는다. 목록이 비면 의미가 없어 함께 버린다.
     */
    public synchronized void updateSupport(List<?> rawEfforts, Object rawDefault) {
        if (rawEfforts == null) {
            return;
        }
        List<String> next = new ArrayList<>();
        for (Object value : rawEfforts) {
            if (value instanceof String && !((String) value).isBlank()) {
                next.add((String) value);
            }
        }
        supported = next;
        if (next.isEmpty()) {
            // 구분할 단계가 없으면 고를 것이 없다 — 모든 기억을 지우고 UI 도 숨긴다.
            defaultEffort = null;
            selectedByChatId.clear();
            return;
        }
        defaultEffort = (rawDefault instanceof String && !((String) rawDefault).isBlank())
                ? (String) rawDefault : null;
        // 새 목록에 없는 기억(모델이 바뀌었을 수 있다)은 지운다 — 그러면 자동으로
        // 기본값 상태(요청에 필드 없음)으로 돌아간다. 목록 밖 값을 싣는 일은 일어나지 않는다.
        selectedByChatId.entrySet().removeIf(entry -> !next.contains(entry.getValue()));
    }

    /**
     * 생각 강도 통지(workspace_state · workspace_sync 응답)를 받아들인다.
     * 필드가 없는({@code null}) legacy 런타임 응답이면 {@code false} 를 돌려주고
     * 상태를 그대로 둔다; 목록이 있으면 적용하고 {@code true} 를 돌려준다.
     */
    public synchronized boolean updateFromNotification(List<?> rawEfforts, Object rawDefault) {
        if (rawEfforts == null) {
            return false;
        }
        updateSupport(rawEfforts, rawDefault);
        return true;
    }

    /**
     * 대화에서 따로 고른 모델을 반영한다 — {@code chat_request.data.model} 을 싣는 상태와 같은
     * 기준이다. {@code null}·공백이면 오버라이드 없음(해제). 고른 생각 강도 기억은 건드리지
     * 않는다.
     */
    public synchronized void setModelOverride(String model) {
        modelOverride = (model != null && !model.isBlank()) ? model : null;
    }

    /** 대화에서 모델을 따로 골랐는지 — 이 동안 생각 강도 선택 UI 는 숨기고 요청에 싣지 않는다. */
    public synchronized boolean hasModelOverride() {
        return modelOverride != null;
    }

    /** 임시 키 — chatId 가 정해지기 전(새 대화, 첫 전송 전)의 선택이 머무는 자리. */
    private static final String PENDING_KEY = "__pending__";

    private static String keyOf(String chatId) {
        return chatId == null || chatId.isBlank() ? PENDING_KEY : chatId;
    }

    /**
     * 대화 하나에 선택을 기억한다. 공식 값 목록 안의 값만 받는다 — 목록 밖 값은 절대 싣지 않는다.
     * chatId 가 아직 정해지지 않았다면(새 대화, 첫 전송 전) 선택은 임시 키로 보관됐다가
     * id 가 정해지는 순간 {@link #adoptPendingForChat} 이 해당 대화로 옮겨 놓는다.
     *
     * @return 기억한 값. 거부되면 {@code null} (값이 비거나 목록에 없거나)
     */
    public synchronized String select(String chatId, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!supported.contains(value)) {
            return null;
        }
        selectedByChatId.put(keyOf(chatId), value);
        return value;
    }

    /**
     * chatId 가 확정되면 임시 키의 선택을 그 대화로 옮긴다 —
     * 새 대화에서 첫 전송 전에 고른 값이 id 확정 후의 전송에도 계속 싣히도록.
     */
    public synchronized void adoptPendingForChat(String chatId) {
        if (chatId == null || chatId.isBlank()) {
            return;
        }
        String pending = selectedByChatId.remove(PENDING_KEY);
        if (pending != null) {
            selectedByChatId.put(keyOf(chatId), pending);
        }
    }

    /**
     * chatId 확정 전의 임시 선택을 버린다 —
     * 히스토리에서 옛 대화를 여는 등 이 새 대화가 아니게 됐을 때.
     */
    public synchronized void clearPendingSelection() {
        selectedByChatId.remove(PENDING_KEY);
    }

    /** 대화의 선택 기억을 지운다. */
    public synchronized void clearSelection(String chatId) {
        selectedByChatId.remove(keyOf(chatId));
    }

    /**
     * 대화의 선택. {@code null} 이면 사용자가 고르지 않은 것 — 요청에서는 필드 자체가 없다.
     * chatId 가 비면(아직 정해지기 전) 임시 키의 선택을 돌려준다.
     */
    public synchronized String getForChat(String chatId) {
        return selectedByChatId.get(keyOf(chatId));
    }

    /** 공식 값 목록(런타임이 준 그대로의 복사본). */
    public synchronized List<String> supported() {
        return new ArrayList<>(supported);
    }

    /**
     * 웹뷰 push 페이로드 — 공식 값 목록, 기본값(표시용), 현재 대화의 선택.
     * 모든 push — 웹뷰 (재)로드 직후의 첫 push 포함 — 가 이것을 쓰므로,
     * 재로드된 웹뷰가 선택 상태를 다시 렌더한다. (선택은 살아 있는데 push 가 없으면
     * 버튼은 숨겨진 채 요청만 계속 기억값을 싣는 증상이 된다.) {@code hidden} 은 모델
     * 오버라이드 판정이다 — true 면 웹뷰는 목록이 있어도 선택 UI 를 숨긴다.
     */
    public synchronized Map<String, Object> statePayload(String chatId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("efforts", supported());
        payload.put("default", defaultEffort());
        payload.put("selected", getForChat(chatId));
        payload.put("hidden", hasModelOverride());
        return payload;
    }

    /** 기본값(표시용). 목록이 비거나 값이 없으면 {@code null}. */
    public synchronized String defaultEffort() {
        return defaultEffort;
    }

    /** 고를 공식 값이 있는지 — 없으면 UI 를 숨긴다. */
    public synchronized boolean hasSupportedLevels() {
        return !supported.isEmpty();
    }

    /**
     * 대화의 선택이 있으면 {@code chat_request} data 맵에 그대로 싣는다.
     * 고르지 않은 대화는 맵을 그대로 둔다(요청이 지금과 완전히 같은 형태).
     * 모델 오버라이드가 있으면 고른 값이 있어도 싣지 않는다 — 전송 경로마다 이 메서드 하나만 쓴다.
     */
    public synchronized void applyToChatRequestData(Map<String, Object> data, String chatId) {
        if (data == null || hasModelOverride()) {
            return;
        }
        String value = getForChat(chatId);
        if (value != null && !value.isBlank()) {
            data.put("reasoningEffort", value);
        }
    }
}
