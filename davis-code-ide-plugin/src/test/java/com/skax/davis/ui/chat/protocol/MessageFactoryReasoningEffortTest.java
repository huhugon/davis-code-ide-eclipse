package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * workspace_state / workspace_sync 응답의 생각 강도 통지 필드 파싱.
 *
 * <p>정본(fixture)은 Runtime 이 소유하니까 — 여기서는 이 레포 테스트에 필요한 모양의
 * JSON 예를 직접 쓴다. 계약: 필드 부재(legacy 런타임) = null, 빈 배열 = 빈 목록,
 * 값은 런타임이 준 그대로(자유 문자열)를 보존한다.</p>
 */
class MessageFactoryReasoningEffortTest {

    private static ChatResponse convert(String json) {
        return MessageFactory.toLegacyChatResponse(null, MessageFactory.parse(json));
    }

    private static String envelope(String action, String dataBody) {
        return "{"
            + "\"kind\":\"workspace\","
            + "\"action\":\"" + action + "\","
            + "\"reqId\":\"req-re-1\","
            + "\"timestamp\":\"2026-01-01T00:00:00Z\","
            + "\"data\":{" + dataBody + "}"
            + "}";
    }

    @Test
    @DisplayName("Qwen3.8 스타일 공식 값(xhigh 포함)은 받은 그대로 읽힌다")
    void reads_official_values_as_including_xhigh() {
        ChatResponse response = convert(envelope("workspace_state",
            "\"state\":\"ready\","
            + "\"reasoningEfforts\":[\"low\",\"medium\",\"xhigh\"],"
            + "\"defaultReasoningEffort\":\"xhigh\""));
        assertNotNull(response);
        assertEquals(Arrays.asList("low", "medium", "xhigh"), response.getReasoningEfforts());
        assertEquals("xhigh", response.getDefaultReasoningEffort());
    }

    @Test
    @DisplayName("필드가 없는(legacy) 응답은 null 을 유지한다")
    void absent_fields_stay_null() {
        ChatResponse response = convert(envelope("workspace_state", "\"state\":\"ready\""));
        assertNotNull(response);
        assertNull(response.getReasoningEfforts());
        assertNull(response.getDefaultReasoningEffort());
    }

    @Test
    @DisplayName("빈 배열은 '없음(null)' 과 구분되는 빈 목록이다")
    void empty_list_is_distinct_from_absent() {
        ChatResponse response = convert(envelope("workspace_state",
            "\"state\":\"ready\",\"reasoningEfforts\":[]"));
        assertNotNull(response);
        assertNotNull(response.getReasoningEfforts());
        assertTrue(response.getReasoningEfforts().isEmpty());
    }

    @Test
    @DisplayName("목록 안의 비문자열 요소는 필터링된다")
    void filters_non_string_entries() {
        ChatResponse response = convert(envelope("workspace_state",
            "\"reasoningEfforts\":[\"low\",42,\"max\"]"));
        assertEquals(Arrays.asList("low", "max"), response.getReasoningEfforts());
    }

    @Test
    @DisplayName("defaultReasoningEffort 가 문자열이 아니면 읽지 않는다")
    void ignores_non_string_default() {
        ChatResponse response = convert(envelope("workspace_state",
            "\"reasoningEfforts\":[\"low\"],\"defaultReasoningEffort\":7"));
        assertEquals(Collections.singletonList("low"), response.getReasoningEfforts());
        assertNull(response.getDefaultReasoningEffort());
    }

    @Test
    @DisplayName("workspace_sync 응답도 같은 필드를 싣는다")
    void sync_action_also_fills_reasoning_effort() {
        ChatResponse response = convert(envelope("workspace_sync",
            "\"state\":\"ready\","
            + "\"reasoningEfforts\":[\"low\",\"high\",\"max\"],"
            + "\"defaultReasoningEffort\":\"low\""));
        assertNotNull(response);
        assertEquals(Arrays.asList("low", "high", "max"), response.getReasoningEfforts());
        assertEquals("low", response.getDefaultReasoningEffort());
    }
}
