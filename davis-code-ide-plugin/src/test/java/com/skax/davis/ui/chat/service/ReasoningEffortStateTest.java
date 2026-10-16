package com.skax.davis.ui.chat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 생각 강도 대화별 상태 — wire 형식이 아니라 동작(무엇이 싣히고 무엇이 빠지는가)을 검증한다.
 *
 * <p>핵심 규칙: 서버로 보내는 값은 사용자가 이 대화에서 명시적으로 고른 값뿐이다.
 * 고르지 않으면 필드가 아예 없고, 기본값(목록에 없는)은 표시용일 뿐 선택으로 저장되지
 * 않는다. chatId 확정 전 선택은 임시 키로 보관됐다가 확정 id 로 옮겨진다.</p>
 */
class ReasoningEffortStateTest {

    private static final List<String> QWEN = Arrays.asList("low", "medium", "xhigh");

    @Test
    @DisplayName("공식 값 목록은 그대로 수용한다 — xhigh 포함 목록 포함")
    void stores_official_values_as_is() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        assertEquals(QWEN, state.supported());
        assertTrue(state.hasSupportedLevels());
        assertEquals("xhigh", state.defaultEffort());
    }

    @Test
    @DisplayName("고른 값만 대화별로 기억한다 — 다른 대화엔 영향 없다")
    void remembers_per_chat() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        assertEquals("xhigh", state.select("chat-a", "xhigh"));
        assertEquals("low", state.select("chat-b", "low"));
        assertEquals("xhigh", state.getForChat("chat-a"));
        assertEquals("low", state.getForChat("chat-b"));
        assertNull(state.getForChat("chat-c"));
    }

    @Test
    @DisplayName("고르지 않은 대화는 요청 data 에 필드 자체가 없고, 고른 대화는 값을 그대로 싣는다")
    void applies_only_explicit_selection() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("chat-a", "xhigh");

        Map<String, Object> unselected = new HashMap<>();
        state.applyToChatRequestData(unselected, "chat-c");
        assertFalse(unselected.containsKey("reasoningEffort"));

        Map<String, Object> selected = new HashMap<>();
        state.applyToChatRequestData(selected, "chat-a");
        assertEquals("xhigh", selected.get("reasoningEffort"));
    }

    @Test
    @DisplayName("목록에 없는 값은 절대 받아들이지 않는다")
    void rejects_value_out_of_list() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        assertNull(state.select("chat-a", "ultra"));
        assertNull(state.getForChat("chat-a"));
        assertNull(state.select("chat-a", ""));
    }

    @Test
    @DisplayName("목록 없이는(legacy 런타임) 아무것도 고를 수 없다")
    void rejects_selection_without_support() {
        ReasoningEffortState state = new ReasoningEffortState();
        assertNull(state.select("chat-a", "xhigh"));
        state.updateSupport(null, "xhigh"); // 필드 부재 — 상태 불변
        assertNull(state.select("chat-a", "xhigh"));
        assertFalse(state.hasSupportedLevels());
    }

    @Test
    @DisplayName("기억한 값이 새 목록에 없으면 선택을 지운다 — 기본값으로 덮어쓰지 않는다")
    void clears_stale_selection_instead_of_defaulting() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("chat-a", "xhigh");
        // 모델이 바뀌어 xhigh 가 더 이상 목록에 없다
        state.updateSupport(Arrays.asList("low", "high", "max"), "low");
        assertNull(state.getForChat("chat-a"), "목록 밖 기억값은 선택 자체가 지워져야 한다");
        Map<String, Object> data = new HashMap<>();
        state.applyToChatRequestData(data, "chat-a");
        assertFalse(data.containsKey("reasoningEffort"));
    }

    @Test
    @DisplayName("빈 목록은 구분 단계 없음 — 모든 기억을 지우고 선택을 못 받는다")
    void empty_list_clears_everything() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("chat-a", "xhigh");
        state.updateSupport(Collections.<String>emptyList(), null);
        assertFalse(state.hasSupportedLevels());
        assertNull(state.defaultEffort());
        assertNull(state.getForChat("chat-a"));
        assertNull(state.select("chat-a", "low"));
    }

    @Test
    @DisplayName("목록에 섞인 비문자열·빈 값은 필터링된다")
    void filters_non_string_entries() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(Arrays.asList("low", 42, "xhigh", " ", null), "xhigh");
        assertEquals(Arrays.asList("low", "xhigh"), state.supported());
    }

    @Test
    @DisplayName("새 대화 첫 전송 전 고른 값은 chatId 확정 후에도 그대로 유지된다")
    void pending_selection_survives_chat_id_adoption() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");

        // 고름 — chatId 아직 정해지지 않았다
        assertEquals("xhigh", state.select("", "xhigh"));
        assertEquals("xhigh", state.getForChat(""));

        // 첫 전송 — 확정 전이라도 값이 싣힌다
        Map<String, Object> first = new HashMap<>();
        state.applyToChatRequestData(first, "");
        assertEquals("xhigh", first.get("reasoningEffort"));

        // chatId 확정 — 임시 키의 값을 그 대화로 옮긴다
        state.adoptPendingForChat("chat-1");
        assertNull(state.getForChat(""), "이관하면 임시 키는 비어야 한다");
        assertEquals("xhigh", state.getForChat("chat-1"));

        // 두 번째 전송 — 같은 값이 계속 싣힌다
        Map<String, Object> second = new HashMap<>();
        state.applyToChatRequestData(second, "chat-1");
        assertEquals("xhigh", second.get("reasoningEffort"));
        assertEquals(first.get("reasoningEffort"), second.get("reasoningEffort"));
    }

    @Test
    @DisplayName("통지(·sync 응답)로 목록이 갱신되고, 필드가 없으면(legacy) 상태를 건드리지 않는다")
    void notification_updates_state_and_absent_notification_keeps_it() {
        ReasoningEffortState state = new ReasoningEffortState();
        assertFalse(state.updateFromNotification(null, null), "통지를 받은 적이 없으면 무응답");
        assertTrue(state.updateFromNotification(QWEN, "xhigh"));
        assertEquals(QWEN, state.supported());
        state.select("chat-a", "xhigh");
        // legacy 런타임의 응답(필드 부재)이어도 기억은 그대로 유지된다
        assertFalse(state.updateFromNotification(null, null));
        assertEquals("xhigh", state.getForChat("chat-a"));
        // 목록이 갱신되면(모델 변경 등) 목록 밖 기억값은 선택을 지운다
        assertTrue(state.updateFromNotification(Arrays.asList("low", "high", "max"), "low"));
        assertNull(state.getForChat("chat-a"));
    }

    @Test
    @DisplayName("히스토리로 옛 대화를 열면 임시 선택은 그 대화로 넘어가지 않는다")
    void pending_is_discarded_when_opening_another_chat() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        assertEquals("xhigh", state.select("", "xhigh"));
        // 복원 프레임의 chat_id 로 옛 대화를 여는 시점 — 임시 선택은 폐기된다
        state.clearPendingSelection();
        state.adoptPendingForChat("chat-old");
        assertNull(state.getForChat("chat-old"), "임시 선택은 옛 대화로 이관되어서는 안 된다");
        assertNull(state.getForChat(""));
    }

    @Test
    @DisplayName("임시 선택은 새 대화가 처음 받는 chatId 로만 이관된다")
    void pending_moves_only_to_the_new_chats_first_id() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        assertEquals("xhigh", state.select("", "xhigh"));
        state.adoptPendingForChat("chat-new");
        assertEquals("xhigh", state.getForChat("chat-new"));
        assertNull(state.getForChat(""), "이관 후에는 임시 키에 남지 않아야 한다");
    }

    @Test
    @DisplayName("새 채팅에서 선택 → 전송 없이 옛 대화 열기 → 첫 복원 프레임 처리 뒤에도 옛 대화 선택 없음")
    void pending_cleared_when_history_load_starts() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        // 새 채팅에서 고름 — chatId 아직 확정 전
        assertEquals("xhigh", state.select("", "xhigh"));
        // 히스토리로 옛 대화를 여는 시작점(sendChatHistoryLoad) — 임시 선택을 먼저 버린다
        state.clearPendingSelection();
        // 첫 복원 프레임(CHAT_REQUEST)이 도착 — 회수가 이걸 이관시키면 안 된다
        state.adoptPendingForChat("chat-old");
        assertNull(state.getForChat("chat-old"), "옛 대화는 새 채팅의 임시 선택을 이관받아서는 안 된다");
        assertNull(state.getForChat(""));
    }

    @Test
    @DisplayName("웹뷰 재로드(뷰 상태 재초기화) 후에도 push 페이로드에 선택이 든다 — 상태는 Java 에 있다")
    void state_payload_survives_webview_reload() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("chat-a", "xhigh");
        // 뷰 재로드 = JS 상태가 사라지는 것일 뿐 Java 상태에는 손이 가지 않는다 —
        // 재로드 직후의 첫 push 는 선택을 담아야 버튼이 다시 렌더된다.
        Map<String, Object> payload = state.statePayload("chat-a");
        assertEquals("xhigh", payload.get("selected"));
        assertEquals(QWEN, payload.get("efforts"));
        assertEquals("xhigh", payload.get("default"));
        assertNull(state.statePayload("chat-b").get("selected"), "선택이 없는 대화는 null");
    }

    @Test
    @DisplayName("chatId 확정 전 고른 값도 새 목록 기준에서 검증된다")
    void pending_selection_is_pruned_by_new_list() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("", "xhigh");
        state.updateSupport(Arrays.asList("low", "high", "max"), "low");
        assertNull(state.getForChat(""));
    }

    @Test
    @DisplayName("대화의 기억을 지우면 다시 미선택 상태로 돌아간다")
    void clear_selection_drops_field_again() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("chat-a", "medium");
        state.clearSelection("chat-a");
        assertNull(state.getForChat("chat-a"));
        Map<String, Object> data = new HashMap<>();
        state.applyToChatRequestData(data, "chat-a");
        assertFalse(data.containsKey("reasoningEffort"));
    }

    @Test
    @DisplayName("모델 오버라이드가 없으면 기존과 같다 — 숨김 없음, 고른 값은 싣고 고르지 않으면 필드 없음")
    void without_model_override_behaves_as_before() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("chat-a", "xhigh");
        state.setModelOverride(null);
        state.setModelOverride("  ");

        assertFalse(state.hasModelOverride());
        assertEquals(Boolean.FALSE, state.statePayload("chat-a").get("hidden"));
        Map<String, Object> selected = new HashMap<>();
        state.applyToChatRequestData(selected, "chat-a");
        assertEquals("xhigh", selected.get("reasoningEffort"));
        Map<String, Object> unselected = new HashMap<>();
        state.applyToChatRequestData(unselected, "chat-c");
        assertFalse(unselected.containsKey("reasoningEffort"));
    }

    @Test
    @DisplayName("모델 오버라이드가 있으면 push 로 숨기고, 고른 값이 있어도 요청에 싣지 않는다")
    void model_override_hides_ui_and_omits_field_even_with_selection() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("chat-a", "xhigh");
        state.setModelOverride("other-model");

        assertTrue(state.hasModelOverride());
        Map<String, Object> payload = state.statePayload("chat-a");
        assertEquals(Boolean.TRUE, payload.get("hidden"));
        assertEquals(QWEN, payload.get("efforts"));
        Map<String, Object> data = new HashMap<>();
        state.applyToChatRequestData(data, "chat-a");
        assertFalse(data.containsKey("reasoningEffort"));

        // 고르지 않은 대화도 같다 — 필드가 없다
        Map<String, Object> other = new HashMap<>();
        state.applyToChatRequestData(other, "chat-c");
        assertFalse(other.containsKey("reasoningEffort"));
    }

    @Test
    @DisplayName("오버라이드를 해제하면 다시 보이고, 앞서 고른 값이 다시 실린다")
    void clearing_model_override_restores_ui_and_previous_selection() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("chat-a", "low");
        state.setModelOverride("other-model");
        state.setModelOverride(null);

        assertFalse(state.hasModelOverride());
        Map<String, Object> payload = state.statePayload("chat-a");
        assertEquals(Boolean.FALSE, payload.get("hidden"));
        assertEquals("low", payload.get("selected"));
        Map<String, Object> data = new HashMap<>();
        state.applyToChatRequestData(data, "chat-a");
        assertEquals("low", data.get("reasoningEffort"));
    }

    @Test
    @DisplayName("오버라이드 중에 목록이 갱신돼도 기억은 같은 규칙으로 유지·정리된다")
    void model_override_does_not_change_pruning_rules() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("chat-a", "xhigh");
        state.setModelOverride("other-model");
        state.updateSupport(QWEN, "xhigh"); // 같은 목록 — 기억 유지
        assertEquals("xhigh", state.getForChat("chat-a"));
        state.updateSupport(Arrays.asList("low", "high", "max"), "low"); // 목록 밖 — 정리
        assertNull(state.getForChat("chat-a"));
    }

    @Test
    @DisplayName("오버라이드 중 새 대화(chatId 확정 전)도 싣지 않고, 해제하면 임시 선택이 다시 실린다")
    void model_override_applies_to_new_chat_before_id_is_known() {
        ReasoningEffortState state = new ReasoningEffortState();
        state.updateSupport(QWEN, "xhigh");
        state.select("", "medium");
        state.setModelOverride("other-model");

        Map<String, Object> hidden = new HashMap<>();
        state.applyToChatRequestData(hidden, "");
        assertFalse(hidden.containsKey("reasoningEffort"));

        state.setModelOverride(null);
        Map<String, Object> restored = new HashMap<>();
        state.applyToChatRequestData(restored, "");
        assertEquals("medium", restored.get("reasoningEffort"));
    }
}
