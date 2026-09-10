package com.skax.davis.ui.diff.model;

/**
 * turn_status(status-only push) 패널 렌더 정책 (VSCode 패리티).
 *
 * <p>turn_status 는 files 를 동봉하지 않는 상태 전이 알림이라 <b>일치하는 활성 리뷰의
 * 기존 패널 갱신 전용</b>이다. 활성 리뷰가 없거나 다른 턴의 알림이면 패널을 만들지도
 * 덮지도 않는다 — VSCode 는 이 경우 hide, IntelliJ 는 finalized 시 hide 한다. 이 가드가
 * 없으면 열린 턴 경계(세션 루프 취소 직후 종료 요약 턴 등)의 turn_status 가 파일 정보
 * 없는 빈 "변경 사항 진행 중" 박스를 채팅에 합성한다.</p>
 *
 * <p>Eclipse Platform 을 의존하지 않아(plain) 단위 테스트가 IDE 런타임 없이 가능하다.</p>
 */
public final class TurnStatusRenderPolicy {

    private TurnStatusRenderPolicy() {
        // Utility class - prevent instantiation
    }

    /**
     * status-only 알림이 현재 활성 리뷰의 턴을 향하는지 — 패널 갱신 허용 판정.
     * 활성 리뷰가 없거나(turn_changes 미도착) turnId 가 다르면 false.
     */
    public static boolean isForActiveTurn(TurnReview active, TurnReview incoming) {
        if (active == null || incoming == null) {
            return false;
        }
        String incomingTurnId = incoming.getTurnId();
        return incomingTurnId != null && incomingTurnId.equals(active.getTurnId());
    }
}
