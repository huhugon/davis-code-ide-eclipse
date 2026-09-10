package com.skax.davis.ui.chat.protocol;

/**
 * Constants for Job domain actions — 백그라운드 셸 잡 (ADR-051 결정 7).
 *
 * <p>생성 액션은 없다 — {@code run_command(background=true)} 도구 호출이 유일한 생성
 * 경로다. 종결 알림은 kind=notification(source='job') 채널로 도착한다. Runtime 계약은
 * {@code app/websocket/domains/job.py}, {@code app/services/job_service.py} 참조.</p>
 */
public class JobAction {

    /** IDE → Runtime: 세션 워크스페이스 잡 목록. Runtime → IDE: 재접속 catch-up 스냅샷 push (replyTo 없음) */
    public static final String JOB_LIST = "job_list";

    /** IDE → Runtime: 단건 상태 조회. Runtime → IDE: 시작·진행·종결 스냅샷 push (단일 액션) */
    public static final String JOB_STATUS = "job_status";

    /** IDE → Runtime: 잡 취소 (running 만 kill, 종결 잡은 ok=true 무동작) */
    public static final String JOB_CANCEL = "job_cancel";

    private JobAction() {
        // Utility class - prevent instantiation
    }
}
