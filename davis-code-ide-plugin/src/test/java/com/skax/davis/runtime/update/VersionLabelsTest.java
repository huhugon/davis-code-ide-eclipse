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
    @DisplayName("업데이트 확인 창: 최신 버전")
    void upToDate() {
        String text = VersionLabels.upToDate("3.5.2");
        assertEquals("AXGentic Code가 최신 버전입니다.\n\n현재 버전: 3.5.2", text);
    }

    @Test
    @DisplayName("업데이트 확인 창: 새 버전 있음")
    void updateAvailable() {
        String text = VersionLabels.updateAvailable("3.5.1", "3.5.2");
        assertTrue(text.startsWith("새 AXGentic Code 버전이 있습니다.\n\n현재 버전: 3.5.1\n새 버전: 3.5.2"), text);
        assertNoRuntimeWord(text);
    }

    @Test
    @DisplayName("업데이트 진행·완료·실패")
    void updateProgressAndResult() {
        assertEquals("AXGentic Code 업데이트 중", VersionLabels.UPDATING_TASK);
        assertEquals("AXGentic Code 3.5.2 다운로드 중...", VersionLabels.downloading("3.5.2"));
        assertEquals("AXGentic Code가 버전 3.5.2 으로 업데이트되었습니다.", VersionLabels.updateCompleted("3.5.2"));
        assertEquals("AXGentic Code 업데이트에 실패했습니다:\nboom", VersionLabels.updateFailed("boom"));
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
}
