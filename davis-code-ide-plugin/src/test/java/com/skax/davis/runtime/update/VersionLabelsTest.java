package com.skax.davis.runtime.update;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 버전·업데이트 표시 문구 단위 테스트.
 *
 * <p>사용자에게 런타임은 곧 "AXGentic Code" 이고(CLI 와 같은 버전), 플러그인은 "Eclipse 플러그인" 으로
 * 따로 부른다. 버전을 보여 주는 문구에 "Runtime"/"런타임" 이 다시 들어오면 실패한다.
 */
class VersionLabelsTest {

    private static void assertNoRuntimeWord(String text) {
        assertFalse(text.contains("Runtime"), text);
        assertFalse(text.contains("런타임"), text);
    }

    /**
     * 서버가 정한 목표 버전은 현재보다 높을 수도 낮을 수도 있다(관리자 되돌리기 등).
     * 런타임 버전 안내에 올림을 전제한 표현이 들어오면 실패한다.
     */
    private static void assertNoDirection(String text) {
        for (String banned : new String[] {"업데이트", "최신", "새 버전", "↑"}) {
            assertFalse(text.contains(banned), banned + " in " + text);
        }
    }

    @Test
    @DisplayName("이름: 런타임은 AXGentic Code, 플러그인은 Eclipse 플러그인")
    void names() {
        assertEquals("AXGentic Code", VersionLabels.PRODUCT);
        assertEquals("Eclipse 플러그인", VersionLabels.PLUGIN);
    }

    @Test
    @DisplayName("정보 창 섹션 제목")
    void aboutSectionTitles() {
        assertEquals("AXGentic Code 정보", VersionLabels.PRODUCT_INFO_TITLE);
        assertEquals("Eclipse 플러그인 정보", VersionLabels.PLUGIN_INFO_TITLE);
    }

    @Test
    @DisplayName("업데이트 확인 창: 바꿀 버전 없음 — 방향 없는 문구")
    void upToDate() {
        String text = VersionLabels.upToDate("3.5.2");
        assertEquals("변경할 AXGentic Code 버전이 없습니다.\n\n현재 버전: 3.5.2", text);
        assertNoDirection(text);
    }

    @Test
    @DisplayName("업데이트 확인 창: 목표가 높든 낮든 같은 방향 없는 문구 \"현재 A → B 로 변경\"")
    void versionChangeHasNoDirection() {
        assertEquals("버전 변경", VersionLabels.CHANGE_TITLE);
        String up = VersionLabels.versionChange("3.5.1", "3.5.2");
        String down = VersionLabels.versionChange("3.6.0", "3.5.2");
        assertEquals("AXGentic Code 버전을 바꿀 수 있습니다.\n\n현재 3.5.1 → 3.5.2 로 변경\n\n"
            + "지금 변경할까요?\n(진행 중인 세션이 중단됩니다)", up);
        assertTrue(down.contains("현재 3.6.0 → 3.5.2 로 변경"), down);
        for (String text : new String[] {up, down}) {
            assertNoDirection(text);
            assertNoRuntimeWord(text);
        }
    }

    @Test
    @DisplayName("버전 변경 진행·완료·실패 — 방향 없는 문구")
    void updateProgressAndResult() {
        assertEquals("AXGentic Code 버전 변경 중", VersionLabels.UPDATING_TASK);
        assertEquals("AXGentic Code 3.5.2 다운로드 중...", VersionLabels.downloading("3.5.2"));
        assertEquals("변경 완료", VersionLabels.COMPLETED_TITLE);
        assertEquals("AXGentic Code가 버전 3.5.2 으로 변경되었습니다.", VersionLabels.updateCompleted("3.5.2"));
        assertEquals("버전 변경 실패", VersionLabels.FAILED_TITLE);
        assertEquals("AXGentic Code 버전 변경에 실패했습니다:\nboom", VersionLabels.updateFailed("boom"));
        assertEquals("변경할 버전 없음", VersionLabels.NO_CHANGE_TITLE);
        for (String text : new String[] {VersionLabels.UPDATING_TASK, VersionLabels.COMPLETED_TITLE,
                VersionLabels.updateCompleted("3.5.2"), VersionLabels.FAILED_TITLE, VersionLabels.updateFailed("boom"),
                VersionLabels.NO_CHANGE_TITLE}) {
            assertNoDirection(text);
        }
    }

    @Test
    @DisplayName("호환성 경고: 버전 확인 불가·너무 오래됨")
    void compatibility() {
        assertEquals("AXGentic Code 버전을 확인할 수 없습니다.", VersionLabels.VERSION_UNKNOWN);
        String text = VersionLabels.tooOld("3.0.0", "3.5.0");
        assertTrue(text.startsWith("AXGentic Code 3.0.0 버전이 너무 오래되었습니다.\n최소 3.5.0 이상이 필요합니다."), text);
        assertNoRuntimeWord(text);
    }

    @Test
    @DisplayName("환경 설정 설명")
    void preferenceDescriptions() {
        assertNoRuntimeWord(VersionLabels.ADMIN_URL_DESCRIPTION);
        assertNoRuntimeWord(VersionLabels.AUTO_UPDATE_DESCRIPTION);
        assertTrue(VersionLabels.AUTO_UPDATE_DESCRIPTION.contains("AXGentic Code 업데이트"));
    }

    @Test
    @DisplayName("버튼 이름: 변경·닫기, 종료 확인은 종료하고 계속·취소")
    void buttonLabels() {
        assertEquals("변경", VersionLabels.CHANGE_BUTTON);
        assertEquals("닫기", VersionLabels.CLOSE_BUTTON);
        assertEquals("종료하고 계속", VersionLabels.SHUTDOWN_CONTINUE_BUTTON);
        assertEquals("취소", VersionLabels.CANCEL_BUTTON);
        org.junit.jupiter.api.Assertions.assertArrayEquals(new String[] {"변경", "닫기"}, VersionLabels.changeButtons());
        org.junit.jupiter.api.Assertions.assertArrayEquals(new String[] {"종료하고 계속", "취소"}, VersionLabels.shutdownButtons());
    }

    @Test
    @DisplayName("버튼 선택값: 첫 버튼만 실행, 둘째 버튼과 창 닫기(ESC, -1)는 실행 안 함")
    void isConfirmedOnlyForFirstButton() {
        assertTrue(VersionLabels.isConfirmed(0));
        assertFalse(VersionLabels.isConfirmed(1));
        assertFalse(VersionLabels.isConfirmed(-1));
    }
}
