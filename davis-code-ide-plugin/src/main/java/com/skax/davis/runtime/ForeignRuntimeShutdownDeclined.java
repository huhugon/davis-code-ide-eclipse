package com.skax.davis.runtime;

/**
 * 사용자가 다른 클라이언트의 Runtime 종료에 동의하지 않아 설치를 중단했을 때 던진다. 실패가 아니라 취소다.
 *
 * <p>Platform 의존이 없는 독립 클래스로 둔다 — 순수 단위 테스트가 이 예외를 다룰 수 있어야 한다.
 */
public class ForeignRuntimeShutdownDeclined extends Exception {

    private static final long serialVersionUID = 1L;

    public ForeignRuntimeShutdownDeclined() {
        super("다른 클라이언트의 Runtime 종료에 동의하지 않아 설치를 취소했습니다.");
    }

    /** 다른 이유로 사용자가 정지를 취소했을 때 — 처리는 같은 취소다. */
    public ForeignRuntimeShutdownDeclined(String message) {
        super(message);
    }
}
