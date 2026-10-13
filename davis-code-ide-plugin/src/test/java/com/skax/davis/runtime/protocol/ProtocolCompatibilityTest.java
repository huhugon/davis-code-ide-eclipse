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
        @DisplayName("UNKNOWN when Runtime protocol_version is missing or unparsable")
        void unknownWhenRuntimeProtocolMissing() {
            assertEquals(CompatResult.UNKNOWN,
                    ProtocolCompatibility.checkCompatibility("2.6", null, null));
            assertEquals(CompatResult.UNKNOWN,
                    ProtocolCompatibility.checkCompatibility("2.6", "", "2.0"));
            assertEquals(CompatResult.UNKNOWN,
                    ProtocolCompatibility.checkCompatibility("2.6", "abc", "2.0"));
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
        @DisplayName("includes runtime version when provided")
        void withRuntimeVersion() {
            String msg = ProtocolCompatibility.resultMessage(CompatResult.COMPATIBLE, "2.5", "2.5.1");
            assertTrue(msg.contains("v2.5.1"));
            assertTrue(msg.contains("2.5"));
            assertTrue(msg.toLowerCase().contains("compatible"));
        }

        @Test
        @DisplayName("handles missing runtime version")
        void withoutRuntimeVersion() {
            String msg = ProtocolCompatibility.resultMessage(CompatResult.DEGRADED, "2.4", null);
            assertFalse(msg.contains("null"));
            assertTrue(msg.contains("differs"));
        }

        @Test
        @DisplayName("provides actionable message for INCOMPATIBLE")
        void incompatibleMessage() {
            String msg = ProtocolCompatibility.resultMessage(CompatResult.INCOMPATIBLE, "3.0", "3.0.0");
            assertTrue(msg.toLowerCase().contains("incompatible"));
            assertTrue(msg.toLowerCase().contains("update"));
        }

        @Test
        @DisplayName("says not checked for UNKNOWN — no 'differs' or '?'")
        void unknownMessage() {
            String msg = ProtocolCompatibility.resultMessage(CompatResult.UNKNOWN, null, null);
            assertEquals("Runtime protocol version unavailable — compatibility not checked", msg);
            assertFalse(msg.contains("differs"));
            assertFalse(msg.contains("?"));
        }
    }
}
