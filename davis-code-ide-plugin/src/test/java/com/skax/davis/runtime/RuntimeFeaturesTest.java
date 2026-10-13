package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.skax.davis.runtime.protocol.ProtocolCompatibility.CompatResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("RuntimeFeatures — /info 기능 협상·통신 규약 판정")
class RuntimeFeaturesTest {

    private static boolean midTurn(String json) {
        return RuntimeFeatures.parse(json).midTurnInput;
    }

    private static CompatResult verdict(String json) {
        return RuntimeFeatures.parse(json).protocolCompatibility();
    }

    @Test
    @DisplayName("features.midTurnInput=true 면 지원")
    void supportsWhenFlagTrue() {
        assertTrue(midTurn("{\"version\":\"3.5.0\",\"features\":{\"midTurnInput\":true}}"));
    }

    @Test
    @DisplayName("features 키·midTurnInput 키가 없으면 미지원 (구버전 Runtime)")
    void notSupportedWhenKeyMissing() {
        assertFalse(midTurn("{\"version\":\"3.4.0\"}"));
        assertFalse(midTurn("{\"features\":{}}"));
    }

    @Test
    @DisplayName("false·문자열 true·형식 오류·null·빈 값은 미지원")
    void notSupportedOnFalseOrMalformed() {
        assertFalse(midTurn("{\"features\":{\"midTurnInput\":false}}"));
        assertFalse(midTurn("{\"features\":{\"midTurnInput\":\"true\"}}"));
        assertFalse(midTurn("not json"));
        assertFalse(midTurn(null));
        assertFalse(midTurn(""));
    }

    @Test
    @DisplayName("본문 한 번 해석으로 기능 플래그·규약 값·Runtime 버전을 함께 읽는다")
    void parsesFlagsAndProtocolTogether() {
        RuntimeFeatures f = RuntimeFeatures.parse("{\"name\":\"AI Chatbot API\",\"version\":\"3.6.0\","
            + "\"protocol_version\":\"2.6\",\"min_protocol_version\":\"2.0\","
            + "\"features\":{\"midTurnInput\":true}}");
        assertTrue(f.midTurnInput);
        assertEquals("2.6", f.protocolVersion);
        assertEquals("2.0", f.minProtocolVersion);
        assertEquals("3.6.0", f.runtimeVersion);
        assertEquals(CompatResult.COMPATIBLE, f.protocolCompatibility());
    }

    @ParameterizedTest(name = "protocol_version={0}, min={1} → {2}")
    @CsvSource({
        "2.6, 2.0, COMPATIBLE",
        "2.5, 2.0, DEGRADED",
        "3.0, 2.0, INCOMPATIBLE",
    })
    @DisplayName("/info 규약 값으로 판정 — 같으면 COMPATIBLE, MINOR 차이 DEGRADED, MAJOR 차이 INCOMPATIBLE")
    void verdictFromInfo(String protocol, String min, CompatResult expected) {
        String json = "{\"version\":\"3.6.0\",\"protocol_version\":\"" + protocol
            + "\",\"min_protocol_version\":\"" + min + "\"}";
        assertEquals(expected, verdict(json));
    }

    @Test
    @DisplayName("규약 키가 없거나 문자열이 아니면 확인 불가(UNKNOWN)")
    void unknownWhenProtocolKeyMissing() {
        assertEquals(CompatResult.UNKNOWN, verdict("{\"version\":\"3.6.0\",\"features\":{\"midTurnInput\":true}}"));
        assertEquals(CompatResult.UNKNOWN, verdict("{\"protocol_version\":2.6,\"min_protocol_version\":\"2.0\"}"));
        assertEquals(CompatResult.UNKNOWN, verdict("{\"protocol_version\":null}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"not json", "{\"protocol_version\":\"2.6\"", "[\"2.6\"]", "\"2.6\""})
    @DisplayName("본문이 깨졌으면 확인 불가(UNKNOWN)")
    void unknownWhenBodyBroken(String body) {
        assertEquals(CompatResult.UNKNOWN, verdict(body));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("/info 조회 실패(본문 없음)는 NONE — 기능 없음, 확인 불가(UNKNOWN)")
    void noneWhenInfoUnavailable(String body) {
        RuntimeFeatures f = RuntimeFeatures.parse(body);
        assertSame(RuntimeFeatures.NONE, f);
        assertFalse(f.midTurnInput);
        assertNull(f.protocolVersion);
        assertEquals(CompatResult.UNKNOWN, f.protocolCompatibility());
    }
}
