package com.skax.davis.ui.notification;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.core.runtime.Platform;
import org.eclipse.swt.widgets.Display;
import org.osgi.framework.FrameworkUtil;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 사용자 대면 알림(kind=notification) 수신 허브.
 *
 * <p>Runtime push를 {@code ChatWebSocketManager}가 {@link #handlePush}로 넘기면
 * ① 알림 센터(inbox)에 보관하고 ② 상태바 배지 listener에 broadcast한 뒤 ③ 설정이 켜져 있으면
 * 토스트를 띄운다. worktree/working-dir broker와 같은 순수 push 기반 singleton이다.</p>
 *
 * <p>표시 정책은 status로 갈린다 — {@code proactive}는 사용자가 시작하지 않은 알림이라
 * 자동 소멸하지 않고 사용자가 닫을 때까지 남는다. {@code normal}은 일정 시간 뒤 사라진다.</p>
 *
 * <p><b>표시 on/off 설정은 두지 않는다.</b> {@code normal}은 사용자가 요청한 작업의 결과이고
 * {@code proactive}는 놓치면 안 되는 알림이라, 이 채널을 신설한 이유 자체가 "턴이 끝난 뒤
 * 도착하는 결과를 사용자가 인지하게 하는 것"이다. 끄는 스위치를 먼저 권할 성질이 아니다.</p>
 */
public final class NotificationCenter {

    private static final Logger logger = LoggerFactory.getLogger(NotificationCenter.class);

    private static final String STORE_FILE = "notifications.json";

    private static final NotificationCenter INSTANCE = new NotificationCenter();

    public static NotificationCenter getInstance() {
        return INSTANCE;
    }

    /**
     * inbox 변동 구독자 (상태바 배지).
     *
     * <p>미읽음뿐 아니라 전체 보관 건수도 함께 넘긴다 — 배지를 미읽음만으로 감추면
     * 전부 읽은 뒤 알림 센터를 닫았을 때 다시 열 진입점이 사라진다.</p>
     */
    public interface Listener {
        void onInboxChanged(int unreadCount, int totalCount);
    }

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final NotificationInboxStore inbox = new NotificationInboxStore(resolveStorePath());

    private NotificationCenter() {
        // Singleton
    }

    /**
     * 번들 state location의 저장 파일 경로. OSGi 런타임이 없는 순수 유닛 테스트 환경에서는
     * null을 반환하고, 저장소는 메모리 전용으로 동작한다.
     */
    private static Path resolveStorePath() {
        // Throwable 로 방어: 비-OSGi 환경에서 Platform 초기화가 Error 를 던질 수 있다.
        try {
            var bundle = FrameworkUtil.getBundle(NotificationCenter.class);
            if (bundle == null) {
                return null;
            }
            return Platform.getStateLocation(bundle).toFile().toPath().resolve(STORE_FILE);
        } catch (Throwable e) {
            return null;
        }
    }

    public void addListener(Listener listener) {
        if (listener == null) {
            return;
        }
        listeners.add(listener);
        // 즉시 현재 상태 전달 (지연 없이 UI 동기화)
        notifyListener(listener);
    }

    public void removeListener(Listener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public NotificationInboxStore getInbox() {
        return inbox;
    }

    /**
     * notification push 1건 처리. WebSocket 스레드에서 호출된다.
     *
     * <p>결함 payload(본문 없음)는 조용히 버린다 — 알림 채널은 at-most-once best-effort라
     * 유실이 허용되고, 잘못된 알림을 억지로 띄우는 쪽이 사용자에게 더 나쁘다.</p>
     *
     * @param data wire payload (envelope의 data)
     * @param chatId envelope chatId (proactive 알림은 null일 수 있다)
     * @return 보관·표시했으면 true, payload 결함으로 버렸으면 false
     */
    public boolean handlePush(Map<String, Object> data, String chatId) {
        NotificationPayload payload = NotificationPayload.fromWire(data);
        if (payload == null) {
            logger.debug("notification push 무시 — payload 결함 (message 없음)");
            return false;
        }

        // 모든 알림을 보관한다 — proactive는 나중 확인이 핵심 시나리오지만,
        // normal도 토스트가 사라진 뒤 재확인할 수 있어야 한다.
        inbox.add(payload, chatId);
        broadcast();
        uiAsync(() -> NotificationToast.show(payload, chatId));
        return true;
    }

    /** 읽음 상태가 바뀐 뒤 배지를 갱신한다 (알림 센터 다이얼로그에서 호출). */
    public void broadcast() {
        for (Listener listener : listeners) {
            notifyListener(listener);
        }
    }

    private void notifyListener(Listener listener) {
        try {
            listener.onInboxChanged(inbox.unreadCount(), inbox.size());
        } catch (Exception e) {
            // listener(UI 갱신) 실패는 비치명적 — 방어적으로 무시
        }
    }

    private void uiAsync(Runnable runnable) {
        Display display = Display.getDefault();
        if (display == null || display.isDisposed()) {
            return;
        }
        display.asyncExec(runnable);
    }

    /** 알림 센터 목록 스냅샷 (최신순). */
    public List<NotificationInboxItem> list() {
        return inbox.list();
    }
}
