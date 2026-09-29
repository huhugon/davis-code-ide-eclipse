package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("RuntimeFeatures — /info 기능 협상")
class RuntimeFeaturesTest {

    @Test
    @DisplayName("features.midTurnInput=true 면 지원")
    void supportsWhenFlagTrue() {
        assertTrue(RuntimeFeatures.supportsMidTurnInput(
            "{\"version\":\"3.5.0\",\"features\":{\"midTurnInput\":true}}"));
    }

    @Test
    @DisplayName("features 키·midTurnInput 키가 없으면 미지원 (구버전 Runtime)")
    void notSupportedWhenKeyMissing() {
        assertFalse(RuntimeFeatures.supportsMidTurnInput("{\"version\":\"3.4.0\"}"));
        assertFalse(RuntimeFeatures.supportsMidTurnInput("{\"features\":{}}"));
    }

    @Test
    @DisplayName("false·문자열 true·형식 오류·null·빈 값은 미지원")
    void notSupportedOnFalseOrMalformed() {
        assertFalse(RuntimeFeatures.supportsMidTurnInput("{\"features\":{\"midTurnInput\":false}}"));
        assertFalse(RuntimeFeatures.supportsMidTurnInput("{\"features\":{\"midTurnInput\":\"true\"}}"));
        assertFalse(RuntimeFeatures.supportsMidTurnInput("not json"));
        assertFalse(RuntimeFeatures.supportsMidTurnInput(null));
        assertFalse(RuntimeFeatures.supportsMidTurnInput(""));
    }
}
