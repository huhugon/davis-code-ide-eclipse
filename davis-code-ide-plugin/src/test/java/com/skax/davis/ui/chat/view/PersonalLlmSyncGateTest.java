package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * DC-2432: PersonalLlmSyncGate — 자동 개인 LLM set 발신의 in-flight 추적.
 *
 * <ul>
 *   <li>begin/settleIfPending 으로 응답·거부·타임아웃 경유를 무관하게 정확히 한 번만 settle</li>
 *   <li>이미 settle 된 상태에서 다시 시도하면 false (통지 1회 보장)</li>
 *   <li>이전 발신 pending 상태에서 새 begin 이 오면 조용히 닫음 (통지 없음)</li>
 *   <li>세대 번호(generation)로 타임아웃이 자기 발신만 정리 — 오래된 타이머가 새 발신
 *       게이트를 닫지 못함</li>
 * </ul>
 */
class PersonalLlmSyncGateTest {

    @Test
    void freshGateNotPending() {
        PersonalLlmSyncGate gate = new PersonalLlmSyncGate();
        assertFalse(gate.isPending());
    }

    @Test
    void beginReturnsIncreasingGenerationAndAllowsExactlyOneSettle() {
        PersonalLlmSyncGate gate = new PersonalLlmSyncGate();
        int g1 = gate.begin();
        assertEquals(1, g1);
        int g2 = gate.begin();
        assertEquals(2, g2);
        assertTrue(gate.isPending());
        assertTrue(gate.settleIfPending());
        assertFalse(gate.isPending());
    }

    @Test
    void secondSettleReturnsFalse() {
        PersonalLlmSyncGate gate = new PersonalLlmSyncGate();
        gate.begin();
        boolean first = gate.settleIfPending();
        boolean second = gate.settleIfPending();
        assertTrue(first);
        assertFalse(second);
    }

    @Test
    void settleWithoutBeginIsNoop() {
        PersonalLlmSyncGate gate = new PersonalLlmSyncGate();
        assertFalse(gate.settleIfPending());
        assertFalse(gate.isPending());
    }

    @Test
    void newBeginClosesPreviousPendingQuietly() {
        PersonalLlmSyncGate gate = new PersonalLlmSyncGate();
        gate.begin();
        // 이전 발신의 응답이 늦게 도착하는 동안 새 발신이 시작됨.
        gate.begin();
        assertTrue(gate.isPending());
        // 새 발신의 응답으로 settle — 통지 대상이 새 발신 하나뿐임을 보장.
        assertTrue(gate.settleIfPending());
        assertFalse(gate.settleIfPending());
    }

    @Test
    void staleGenerationTimeoutCannotSettleCurrentGate() {
        PersonalLlmSyncGate gate = new PersonalLlmSyncGate();
        int g1 = gate.begin();
        // 1발신의 20초 타이머가 2발신보다 늦게 도는 시나리오 — 게이트를 닫아선 안 됨.
        gate.begin();
        assertFalse(gate.settleIfCurrent(g1));
        assertTrue(gate.isPending());
        // 같은 세대의 타이머는 정상 정리.
        assertTrue(gate.settleIfCurrent(2));
        assertFalse(gate.isPending());
    }

    @Test
    void currentGenerationTimeoutSettlesOnce() {
        PersonalLlmSyncGate gate = new PersonalLlmSyncGate();
        int gen = gate.begin();
        assertTrue(gate.settleIfCurrent(gen));
        // 타임아웃이 먼저 닫으면 응답 경로의 settle 은 무관하다.
        assertFalse(gate.settleIfPending());
    }

    @Test
    void beginAgainAfterSettleOpensFreshGateWithNewGeneration() {
        PersonalLlmSyncGate gate = new PersonalLlmSyncGate();
        int g1 = gate.begin();
        assertTrue(gate.settleIfCurrent(g1));
        int g2 = gate.begin();
        assertFalse(g2 == g1);
        assertTrue(gate.isPending());
        assertTrue(gate.settleIfPending());
        assertFalse(gate.settleIfPending());
    }
}
