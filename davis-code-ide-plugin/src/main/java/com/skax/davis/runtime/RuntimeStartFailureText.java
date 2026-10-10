package com.skax.davis.runtime;

/**
 * Runtime 시작 실패 안내 문구 — Eclipse 시작과 채팅 연결의 시작 경로가 같은 문구를 쓴다.
 *
 * <p>포트 충돌은 예외 메시지가 그 포트에 맞는 해결 방법을 이미 담고 있어 일반 해결 방법을 덧붙이지 않는다 — 다시 시작은 포트가
 * 그대로면 다시 실패한다. Platform 의존이 없어 단위 시험으로 고정한다.
 */
public final class RuntimeStartFailureText {

    private RuntimeStartFailureText() {
    }

    public static String title(Throwable error) {
        return error instanceof RuntimeManager.PortConflictException ? "포트 충돌" : "Runtime 시작 실패";
    }

    public static String message(Throwable error) {
        if (error instanceof RuntimeManager.PortConflictException) {
            return error.getMessage();
        }
        return "AXGentic Runtime 을 시작하지 못했습니다.\n\n"
                + "오류: " + error.getMessage() + "\n\n"
                + "해결 방법:\n"
                + "1. 채팅 화면의 [시작] 버튼으로 다시 시작\n"
                + "2. 계속 실패하면 Preferences > AXGentic Code 에서 Runtime 설정 확인\n"
                + "3. IT 지원팀에 문의";
    }
}
