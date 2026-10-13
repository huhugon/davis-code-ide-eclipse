package com.skax.davis.ui.chat.view;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * DC-2432: 개인 LLM 설정 자동 전송 싱크 게이트.
 *
 * <p>자동 llm_config_set 발신 한 건의 in-flight 상태를 추적하고, settle(성공·거부·
 * 타임아웃)과 그에 붙는 통지가 정확히 한 번만 일어나도록 한다. SWT/UI 의존
 * 클래스(ChatContentView)는 단위 테스트 대상이 될 수 없어(AGENTS.md 함정 3·11)
 * 순수 로직으로 분리한다.</p>
 *
 * <p>타임아웃은 발신마다 세대 번호(begin 이 반환하는 generation)로 자기 발신 여부만
 * 확인한다 — 오래된 발신의 타이머가 다음 발신의 게이트를 정리하지 않도록.</p>
 */
public final class PersonalLlmSyncGate {
    private volatile int generation = 0;
    private volatile boolean pending = false;
    private final AtomicBoolean settled = new AtomicBoolean(true);

    /**
     * 새 발신을 위해 게이트를 연다. 이전 발신이 아직 in-flight였으면 조용히 닫는다
     * (그 응답은 새 발신의 게이트로 흘러가면 안 돼 통지 없이 정리).
     *
     * @return 이번 발신의 세대 번호 — 20초 타임아웃이 자기 발신일 때만 정리하도록 사용.
     */
    public synchronized int begin() {
        generation++;
        settled.set(false);
        pending = true;
        return generation;
    }

    public boolean isPending() {
        return pending;
    }

    /**
     * 한 번만 시도해서 settle한다 (성공·거부 경로).
     *
     * @return true 이면 이 호출이 settle 을 차지한 것 — 호출자가 통지 등 후속 처리를 한다.
     */
    public boolean settleIfPending() {
        if (!pending) {
            return false;
        }
        boolean won = settled.compareAndSet(false, true);
        if (won) {
            pending = false;
        }
        return won;
    }

    /**
     * 타임아웃 경로 — 전달한 세대 번호가 지금의 발신일 때만 settle 한다.
     * 오래된 발신의 타이머가 새 발신의 in-flight 게이트를 닫지 못하게 한다.
     */
    public boolean settleIfCurrent(int generation) {
        if (generation != this.generation) {
            return false;
        }
        return settleIfPending();
    }
}
