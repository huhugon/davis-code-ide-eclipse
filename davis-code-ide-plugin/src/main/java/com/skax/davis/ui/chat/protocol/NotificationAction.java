package com.skax.davis.ui.chat.protocol;

/**
 * Constants for user-facing notification actions (kind="notification").
 *
 * <p>s2c push 전용 도메인이라 액션은 하나뿐이다. 발신원 구분(에이전트/루프/잡)과 표시 정책
 * 구분(normal/proactive)은 액션이 아니라 payload 필드가 담당한다.</p>
 */
public class NotificationAction {

    /** Runtime → IDE: 사용자 대면 알림 push (replyTo 없음) */
    public static final String NOTIFY = "notify";

    private NotificationAction() {
        // Utility class - prevent instantiation
    }
}
