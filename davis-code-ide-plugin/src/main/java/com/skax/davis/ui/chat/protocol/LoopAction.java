package com.skax.davis.ui.chat.protocol;

/**
 * Constants for Loop domain actions — 세션 루프 (ADR-039).
 *
 * <p>생성 액션은 없다 — {@code /loop} 슬래시(일반 chat 텍스트)와 {@code create_loop}
 * 도구가 유일한 생성 경로다 (Runtime 이 파싱·tool_call 합성). 종료 알림은
 * kind=notification(source='loop') 채널로 도착한다. Runtime 계약은
 * {@code app/websocket/domains/loop.py}, {@code app/services/loop_service.py} 참조.</p>
 */
public class LoopAction {

    /** IDE → Runtime: 세션 루프 목록 조회 (활성+종료) */
    public static final String LOOP_LIST = "loop_list";

    /** IDE → Runtime: 단건 상태 조회. Runtime → IDE: 상태 push (생성 직후·반복 경계) */
    public static final String LOOP_STATUS = "loop_status";

    /** IDE → Runtime: 루프 취소 (실행 중 반복도 중단) */
    public static final String LOOP_CANCEL = "loop_cancel";

    private LoopAction() {
        // Utility class - prevent instantiation
    }
}
