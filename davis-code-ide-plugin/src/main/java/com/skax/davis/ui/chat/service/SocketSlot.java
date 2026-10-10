package com.skax.davis.ui.chat.service;

import java.util.function.Consumer;

/**
 * 채팅 매니저 하나가 쓰는 소켓 하나. 새 소켓을 들이면 앞 소켓을 닫는다 — 연결 경로가 겹쳐도(업데이트 뒤 재연결과 자동 재연결 등)
 * 열린 소켓이 둘이 되지 않는다. 남은 소켓은 런타임이 연결로 세지만 자기 연결 수에서는 빠져, 정지가 "다른 연결" 때문에 거부된다.
 *
 * <p>Platform 의존이 없어 단위 시험으로 고정한다.
 */
final class SocketSlot<S> {

    private final Consumer<? super S> close;
    private S current;

    SocketSlot(Consumer<? super S> close) {
        this.close = close;
    }

    /** {@code next} 를 지금 소켓으로 들인다(null 이면 비운다). 앞 소켓이 있었으면 닫고 true. */
    boolean install(S next) {
        S previous;
        synchronized (this) {
            previous = current;
            current = next;
        }
        if (previous == null || previous == next) {
            return false;
        }
        close.accept(previous);
        return true;
    }

    synchronized S get() {
        return current;
    }

    /** 콜백을 보낸 소켓이 지금 소켓인가 — 아니면 그 콜백은 매니저 상태를 바꾸지 않는다. */
    synchronized boolean isCurrent(S socket) {
        return socket != null && socket == current;
    }
}
