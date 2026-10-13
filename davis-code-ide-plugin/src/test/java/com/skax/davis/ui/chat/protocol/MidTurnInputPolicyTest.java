package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("MidTurnInputPolicy — 턴 도중 입력 클라이언트 판단")
class MidTurnInputPolicyTest {

    @Test
    @DisplayName("기능이 있고 일반 입력이면 즉시 전송")
    void sendsImmediatelyWhenSupported() {
        assertTrue(MidTurnInputPolicy.shouldSendImmediately(true, "그 파일 말고 utils.py 도"));
    }

    @Test
    @DisplayName("기능이 없으면(구버전 Runtime) 즉시 전송하지 않는다 — 로컬 대기열")
    void keepsLocalQueueWhenUnsupported() {
        assertFalse(MidTurnInputPolicy.shouldSendImmediately(false, "안녕"));
    }

    @Test
    @DisplayName("슬래시 명령은 기능이 있어도 보내지 않고 로컬 대기열에 둔다")
    void slashCommandStaysLocal() {
        assertFalse(MidTurnInputPolicy.shouldSendImmediately(true, "/clear"));
        assertFalse(MidTurnInputPolicy.shouldSendImmediately(true, "  /model gpt"));
    }

    @Test
    @DisplayName("null 입력은 전송하지 않는다")
    void nullWire() {
        assertFalse(MidTurnInputPolicy.shouldSendImmediately(true, null));
    }

    @Test
    @DisplayName("거부 reason 별 안내: command_during_turn·queue_full 은 문구, not_owner·미지 값은 조용히")
    void rejectionNotices() {
        assertNotNull(MidTurnInputPolicy.rejectionNotice("command_during_turn"));
        assertNotNull(MidTurnInputPolicy.rejectionNotice("queue_full"));
        assertNull(MidTurnInputPolicy.rejectionNotice("not_owner"));
        assertNull(MidTurnInputPolicy.rejectionNotice("something_new"));
        assertNull(MidTurnInputPolicy.rejectionNotice(null));
    }
}
