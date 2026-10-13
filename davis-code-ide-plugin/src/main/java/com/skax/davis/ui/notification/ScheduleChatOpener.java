package com.skax.davis.ui.notification;

import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.chat.view.ChatView;

/**
 * 알림의 [대화 열기] — 예약 작업 전용 대화를 채팅 뷰에 불러온다.
 *
 * <p>예약 작업 결과는 예약마다 하나인 전용 대화에 쌓인다. 그 대화는 첫 실행 때 새로 생기므로
 * 사용자가 미리 열어 둘 수 없고, 알림이 그 대화로 가는 유일한 길이다.</p>
 */
public final class ScheduleChatOpener {

    private static final Logger logger = LoggerFactory.getLogger(ScheduleChatOpener.class);

    private ScheduleChatOpener() {
        // Utility class
    }

    /** 예약 작업 알림만 전용 대화가 있다 — chatId 가 곧 그 대화다. */
    public static boolean canOpen(NotificationPayload payload, String chatId) {
        return payload != null
                && NotificationPayload.SOURCE_SCHEDULE.equals(payload.getSource())
                && chatId != null && !chatId.trim().isEmpty();
    }

    /** 채팅 뷰를 앞으로 가져오고 그 대화를 불러온다. <b>UI 스레드에서 호출한다.</b> */
    public static void open(String chatId) {
        if (chatId == null || chatId.trim().isEmpty()) {
            return;
        }
        try {
            IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            if (window == null && PlatformUI.getWorkbench().getWorkbenchWindowCount() > 0) {
                window = PlatformUI.getWorkbench().getWorkbenchWindows()[0];
            }
            IWorkbenchPage page = window != null ? window.getActivePage() : null;
            if (page == null) {
                return;
            }
            IViewPart part = page.showView(ChatView.ID);
            if (part instanceof ChatView) {
                ChatContentView content = ((ChatView) part).getActiveContentView();
                if (content != null) {
                    content.openChatSession(chatId);
                }
            }
        } catch (Exception e) {
            logger.warn("예약 작업 대화 열기 실패: chatId={} — {}", chatId, e.getMessage());
        }
    }
}
