package com.skax.davis.runtime.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.skax.davis.runtime.protocol.ProtocolCompatibility.CompatResult;
import com.skax.davis.runtime.protocol.ProtocolCompatibility.ParsedVersion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * DC-435/DC-436: Eclipse Protocol Compatibility 단위 테스트.
 */
class ProtocolCompatibilityTest {

    @Nested
    @DisplayName("parseVersion")
    class ParseVersionTest {

        @ParameterizedTest
        @CsvSource({
                "'2.5', 2, 5",
                "'2.0', 2, 0",
                "'10.0', 10, 0",
                "'2.5.1', 2, 5",
                "' 2.5 ', 2, 5"
        })
        @DisplayName("parses valid versions")
        void parsesValid(String input, int expectedMajor, int expectedMinor) {
            ParsedVersion result = ProtocolCompatibility.parseVersion(input);
            assertTrue(result.valid);
            assertEquals(expectedMajor, result.major);
            assertEquals(expectedMinor, result.minor);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "invalid", "2", "2.x"})
        @DisplayName("returns invalid for bad input")
        void returnsInvalid(String input) {
            ParsedVersion result = ProtocolCompatibility.parseVersion(input);
            assertFalse(result.valid);
            assertEquals(0, result.major);
            assertEquals(0, result.minor);
        }
    }

    @Nested
    @DisplayName("checkCompatibility")
    class CheckCompatibilityTest {

        @Test
        @DisplayName("COMPATIBLE when MAJOR.MINOR identical")
        void compatibleSameVersion() {
            assertEquals(CompatResult.COMPATIBLE,
                    ProtocolCompatibility.checkCompatibility("2.5", "2.5", "2.0"));
        }

        @Test
        @DisplayName("DEGRADED when MAJOR same but MINOR older")
        void degradedMinorOlder() {
            assertEquals(CompatResult.DEGRADED,
                    ProtocolCompatibility.checkCompatibility("2.4", "2.5", "2.0"));
        }

        @Test
        @DisplayName("DEGRADED when MAJOR same but MINOR newer")
        void degradedMinorNewer() {
            assertEquals(CompatResult.DEGRADED,
                    ProtocolCompatibility.checkCompatibility("2.6", "2.5", "2.0"));
        }

        @Test
        @DisplayName("DEGRADED when IDE exactly at min_protocol but Runtime newer")
        void degradedAtMinProtocol() {
            assertEquals(CompatResult.DEGRADED,
                    ProtocolCompatibility.checkCompatibility("2.0", "2.5", "2.0"));
        }

        @Test
        @DisplayName("DEGRADED when Runtime omits protocol_version (legacy)")
        void degradedLegacyRuntime() {
            assertEquals(CompatResult.DEGRADED,
                    ProtocolCompatibility.checkCompatibility("2.5", null, null));
        }

        @Test
        @DisplayName("INCOMPATIBLE when MAJOR differs (IDE older)")
        void incompatibleMajorOlder() {
            assertEquals(CompatResult.INCOMPATIBLE,
                    ProtocolCompatibility.checkCompatibility("1.5", "2.5", "1.0"));
        }

        @Test
        @DisplayName("INCOMPATIBLE when MAJOR differs (IDE newer)")
        void incompatibleMajorNewer() {
            assertEquals(CompatResult.INCOMPATIBLE,
                    ProtocolCompatibility.checkCompatibility("3.0", "2.5", "2.0"));
        }

        @Test
        @DisplayName("INCOMPATIBLE when IDE below Runtime min_protocol")
        void incompatibleBelowMin() {
            assertEquals(CompatResult.INCOMPATIBLE,
                    ProtocolCompatibility.checkCompatibility("2.0", "2.5", "2.3"));
        }

        @Test
        @DisplayName("INCOMPATIBLE when IDE version invalid")
        void incompatibleInvalidIde() {
            assertEquals(CompatResult.INCOMPATIBLE,
                    ProtocolCompatibility.checkCompatibility("", "2.5", "2.0"));
            assertEquals(CompatResult.INCOMPATIBLE,
                    ProtocolCompatibility.checkCompatibility("abc", "2.5", "2.0"));
        }
    }

    @Nested
    @DisplayName("IDE_PROTOCOL_VERSION constant")
    class ConstantTest {

        @Test
        @DisplayName("is set to 2.6")
        void ideProtocolVersion() {
            assertEquals("2.6", ProtocolCompatibility.IDE_PROTOCOL_VERSION);
        }
    }

    @Nested
    @DisplayName("resultMessage")
    class ResultMessageTest {

        @Test
        @DisplayName("DEGRADED — 규약 차이와 양쪽 버전을 한국어로 알린다")
        void degradedMessage() {
            String msg = ProtocolCompatibility.resultMessage(CompatResult.DEGRADED, "2.9");
            assertEquals("통신 규약이 다릅니다 (런타임 2.9 / 플러그인 "
                    + ProtocolCompatibility.IDE_PROTOCOL_VERSION
                    + ") — 일부 기능이 제한될 수 있습니다", msg);
        }

        @Test
        @DisplayName("INCOMPATIBLE — 플러그인이 더 낮으면 플러그인 업데이트를 가리킨다")
        void incompatibleIdeOlder() {
            // Runtime MAJOR가 더 높으므로 IDE 상수 값과 무관하게 '플러그인이 더 낮음'
            String msg = ProtocolCompatibility.resultMessage(CompatResult.INCOMPATIBLE, "9.0");
            assertEquals("통신 규약이 호환되지 않습니다 (런타임 9.0 / 플러그인 "
                    + ProtocolCompatibility.IDE_PROTOCOL_VERSION
                    + ") — 플러그인을 업데이트하세요", msg);
        }

        @Test
        @DisplayName("INCOMPATIBLE — 플러그인이 더 높으면 런타임 업데이트를 가리킨다")
        void incompatibleIdeNewer() {
            // Runtime MAJOR가 더 낮으므로 IDE 상수 값과 무관하게 '플러그인이 더 높음'
            String msg = ProtocolCompatibility.resultMessage(CompatResult.INCOMPATIBLE, "1.0");
            assertEquals("통신 규약이 호환되지 않습니다 (런타임 1.0 / 플러그인 "
                    + ProtocolCompatibility.IDE_PROTOCOL_VERSION
                    + ") — 런타임을 업데이트하세요", msg);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "unknown"})
        @DisplayName("런타임이 규약 버전을 안 알리면 구버전 런타임 안내")
        void runtimeOmitsProtocol(String runtimeProtocol) {
            String msg = ProtocolCompatibility.resultMessage(CompatResult.DEGRADED, runtimeProtocol);
            assertEquals("런타임이 통신 규약 버전을 알리지 않습니다 — 구버전 런타임일 수 있습니다", msg);
        }

        @Test
        @DisplayName("COMPATIBLE 문구는 로그용 — 경고 표식이 없다")
        void compatibleMessage() {
            String ide = ProtocolCompatibility.IDE_PROTOCOL_VERSION;
            String msg = ProtocolCompatibility.resultMessage(CompatResult.COMPATIBLE, ide);
            assertEquals("통신 규약 호환 (런타임 " + ide + " / 플러그인 " + ide + ")", msg);
            assertFalse(msg.contains("업데이트"));
        }

        @Test
        @DisplayName("어떤 문구에도 ⚠ 를 포함하지 않는다 (표시 측에서 붙인다)")
        void noWarningSignInBody() {
            for (CompatResult result : CompatResult.values()) {
                assertFalse(ProtocolCompatibility.resultMessage(result, "9.0").contains("⚠"));
                assertFalse(ProtocolCompatibility.resultMessage(result, null).contains("⚠"));
            }
        }

        @Test
        @DisplayName("null 런타임 버전이 문구에 그대로 새지 않는다")
        void noNullLeak() {
            for (CompatResult result : CompatResult.values()) {
                assertFalse(ProtocolCompatibility.resultMessage(result, null).contains("null"));
            }
        }
    }
}
