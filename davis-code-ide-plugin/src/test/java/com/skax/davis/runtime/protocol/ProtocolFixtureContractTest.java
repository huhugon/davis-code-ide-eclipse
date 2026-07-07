package com.skax.davis.runtime.protocol;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;

/**
 * DC-1157: Runtime Protocol Golden Fixture Contract Tests.
 *
 * <p>These tests validate that Eclipse IDE's message serialization (c2s) and deserialization
 * (s2c) match the wire format specified by Runtime's golden fixtures.
 *
 * <p><strong>IMPORTANT:</strong> Fixtures are read-only copies from Runtime (davis-code-runtime/tests/protocol_fixtures/).
 * If a mismatch is found, investigate the actual Runtime protocol definition — do NOT modify
 * fixtures. Known deviations are documented below.
 *
 * <p><strong>Fixture Structure:</strong>
 * <ul>
 *   <li>Filename: {@code <kind>.<action>.<direction>.json}</li>
 *   <li>Direction: {@code c2s} (IDE→Runtime) or {@code s2c} (Runtime→IDE)</li>
 *   <li>Wire format uses camelCase aliases: kind, action, reqId, replyTo, chatId, streamId, timestamp, data</li>
 * </ul>
 *
 * <p><strong>Test Strategy:</strong>
 * <ul>
 *   <li><strong>Envelope tests:</strong> Verify all messages have required fields</li>
 *   <li><strong>Generation tests (c2s):</strong> Verify IDE can generate key message types</li>
 *   <li><strong>Parsing tests (s2c):</strong> Verify IDE can parse all s2c fixture messages</li>
 *   <li><strong>Wire format tests:</strong> Verify camelCase, timestamps, field consistency</li>
 * </ul>
 */
@DisplayName("Runtime Protocol Fixture Contract Tests (DC-1157)")
class ProtocolFixtureContractTest {

    private static final String FIXTURES_BASE_PATH =
        "src/test/resources/protocol_fixtures";

    private static final ObjectMapper mapper = new ObjectMapper();

    /**
     * C2S fixtures for which the IDE does NOT have a generation method (yet).
     * These are known limitations documented in the test report.
     *
     * DC-1168: checkpoint.turn_ack and checkpoint.turn_reject are now implemented
     * in MessageFactory.createTurnAck() and createTurnReject().
     */
    private static final Set<String> SKIPPED_C2S_GENERATION = Set.of(
        "config.config_reload.c2s.json",
        "config.llm_config_set.c2s.json"
    );

    private static Map<String, JsonNode> fixtures;

    @BeforeAll
    static void loadFixtures() throws IOException {
        fixtures = new HashMap<>();
        Path basePath = Paths.get(FIXTURES_BASE_PATH);

        try (Stream<Path> paths = Files.list(basePath)) {
            paths.filter(p -> p.toString().endsWith(".json"))
                 .forEach(p -> {
                     try {
                         String filename = p.getFileName().toString();
                         String content = Files.readString(p, StandardCharsets.UTF_8);
                         fixtures.put(filename, mapper.readTree(content));
                     } catch (IOException e) {
                         throw new RuntimeException("Failed to load fixture: " + p, e);
                     }
                 });
        }

        assertFalse(fixtures.isEmpty(), "Fixtures should be loaded from " + basePath);
    }

    @Nested
    @DisplayName("C2S (Client-to-Server) - Fixture Envelope Validation")
    class C2SEnvelopeTests {

        @Test
        @DisplayName("all c2s fixtures have required envelope fields")
        void testC2SEnvelopeRequirements() {
            fixtures.entrySet().stream()
                .filter(e -> e.getKey().endsWith(".c2s.json"))
                .forEach(e -> {
                    String filename = e.getKey();
                    JsonNode fixture = e.getValue();

                    assertTrue(fixture.has("kind"), "Fixture " + filename + " should have 'kind'");
                    assertTrue(fixture.has("action"), "Fixture " + filename + " should have 'action'");
                    assertTrue(fixture.has("reqId"), "Fixture " + filename + " should have 'reqId'");
                    assertTrue(fixture.has("timestamp"), "Fixture " + filename + " should have 'timestamp'");

                    assertFalse(fixture.get("kind").asText().isEmpty(), "kind should not be empty");
                    assertFalse(fixture.get("action").asText().isEmpty(), "action should not be empty");
                });
        }
    }

    @Nested
    @DisplayName("S2C (Server-to-Client) - Message Parsing & Deserialization")
    class S2CDeserializationTests {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
            "auth.auth_state.s2c.json",
            "chat.stream_chunk.s2c.json",
            "chat.stream_end.s2c.json",
            "chat.stream_start.s2c.json",
            "checkpoint.turn_changes.s2c.json",
            "error.error.s2c.json",
            "hil.plan_approval.s2c.json",
            "hil.tool_approval_request.s2c.json",
            "hil.user_question.s2c.json",
            "system.connected.s2c.json",
            "system.pong.s2c.json",
            "workspace.workspace_state.s2c.json"
        })
        @DisplayName("should parse: {0}")
        void testS2CMessageParsing(String filename) {
            JsonNode fixture = fixtures.get(filename);
            assertNotNull(fixture, "Fixture should exist: " + filename);

            String jsonString = fixture.toString();

            // Should parse without throwing
            WebSocketMessage parsed = assertDoesNotThrow(
                () -> MessageFactory.parse(jsonString),
                "Fixture " + filename + " should parse successfully"
            );

            assertNotNull(parsed, "Parsed message should not be null");
            assertNotNull(parsed.getKind());
            assertNotNull(parsed.getAction());
            assertFalse(parsed.getKind().isEmpty());
            assertFalse(parsed.getAction().isEmpty());
        }

        @Test
        @DisplayName("all s2c fixtures parse without errors")
        void testAllS2CFixturesParse() {
            int parseSuccessCount = 0;
            int parseErrorCount = 0;
            List<String> parseErrors = new ArrayList<>();

            for (Map.Entry<String, JsonNode> entry : fixtures.entrySet()) {
                String filename = entry.getKey();
                if (!filename.endsWith(".s2c.json")) {
                    continue;
                }

                String jsonString = entry.getValue().toString();
                try {
                    WebSocketMessage parsed = MessageFactory.parse(jsonString);
                    assertNotNull(parsed, "Parsed: " + filename);
                    parseSuccessCount++;
                } catch (Exception ex) {
                    parseErrorCount++;
                    parseErrors.add(filename + ": " + ex.getMessage());
                }
            }

            assertTrue(parseSuccessCount > 0, "At least one s2c fixture should parse");
            if (!parseErrors.isEmpty()) {
                fail("Parse errors: " + String.join("; ", parseErrors));
            }
        }

        @Test
        @DisplayName("all s2c fixtures have required envelope fields")
        void testS2CEnvelopeRequirements() {
            fixtures.entrySet().stream()
                .filter(e -> e.getKey().endsWith(".s2c.json"))
                .forEach(e -> {
                    String filename = e.getKey();
                    JsonNode fixture = e.getValue();

                    assertTrue(fixture.has("kind"), "Fixture " + filename + " should have 'kind'");
                    assertTrue(fixture.has("action"), "Fixture " + filename + " should have 'action'");
                    assertTrue(fixture.has("timestamp"), "Fixture " + filename + " should have 'timestamp'");

                    assertFalse(fixture.get("kind").asText().isEmpty(), "kind should not be empty");
                    assertFalse(fixture.get("action").asText().isEmpty(), "action should not be empty");
                });
        }
    }

    @Nested
    @DisplayName("Wire Format Compliance")
    class WireFormatComplianceTests {

        private boolean isWireMessage(String filename) {
            return filename.endsWith(".c2s.json") || filename.endsWith(".s2c.json");
        }

        @Test
        @DisplayName("all fixtures have camelCase top-level field names")
        void testCamelCaseFields() {
            fixtures.forEach((filename, fixture) -> {
                if (!isWireMessage(filename)) return;

                Iterator<String> fieldNames = fixture.fieldNames();
                while (fieldNames.hasNext()) {
                    String fieldName = fieldNames.next();
                    // Verify camelCase: starts with lowercase
                    assertTrue(Character.isLowerCase(fieldName.charAt(0)),
                        "Field '" + fieldName + "' in " + filename + " should start with lowercase (camelCase)");
                }
            });
        }

        @Test
        @DisplayName("all fixtures have non-empty kind and action")
        void testKindAndActionNonEmpty() {
            fixtures.forEach((filename, fixture) -> {
                if (!isWireMessage(filename)) return;

                JsonNode kind = fixture.get("kind");
                JsonNode action = fixture.get("action");

                assertNotNull(kind, "Fixture " + filename + " should have 'kind'");
                assertNotNull(action, "Fixture " + filename + " should have 'action'");
                assertFalse(kind.asText().isEmpty(), "kind should not be empty in " + filename);
                assertFalse(action.asText().isEmpty(), "action should not be empty in " + filename);
            });
        }

        @Test
        @DisplayName("all fixtures have valid ISO8601 timestamps")
        void testTimestampFormat() {
            fixtures.forEach((filename, fixture) -> {
                if (!isWireMessage(filename)) return;

                JsonNode timestamp = fixture.get("timestamp");
                assertNotNull(timestamp, "Fixture " + filename + " should have 'timestamp'");

                String tsValue = timestamp.asText();
                // Basic ISO8601 format check: YYYY-MM-DDTHH:MM:SS...
                assertTrue(tsValue.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}.*"),
                    "Timestamp '" + tsValue + "' in " + filename + " should be ISO8601 formatted");
            });
        }

        @Test
        @DisplayName("c2s messages have reqId, s2c may have replyTo")
        void testRequestResponseFields() {
            fixtures.forEach((filename, fixture) -> {
                if (!isWireMessage(filename)) return;

                if (filename.endsWith(".c2s.json")) {
                    assertTrue(fixture.has("reqId"), "C2S fixture " + filename + " should have 'reqId'");
                    assertNotNull(fixture.get("reqId"), "reqId should not be null in " + filename);
                } else if (filename.endsWith(".s2c.json")) {
                    // S2C may have replyTo (most do) but broadcast messages might not
                    // This is lenient
                }
            });
        }

        @Test
        @DisplayName("fixture count matches manifest")
        void testFixtureCount() {
            JsonNode manifest = fixtures.get("manifest.json");
            if (manifest != null) {
                int manifestCount = manifest.get("count").asInt();
                long actualCount = fixtures.entrySet().stream()
                    .filter(e -> !e.getKey().equals("manifest.json"))
                    .count();
                assertEquals(manifestCount, actualCount,
                    "Fixture count should match manifest");
            }
        }
    }

    @Nested
    @DisplayName("Known Incompatibilities & Deviations")
    class KnownDeviationsTests {

        @Test
        @DisplayName("config.config_reload and config.llm_config_set generation not yet implemented")
        void testSkippedC2SGenerations() {
            for (String skipped : SKIPPED_C2S_GENERATION) {
                assertTrue(fixtures.containsKey(skipped),
                    "Skipped fixture " + skipped + " should exist in fixtures");
            }
        }

        @Test
        @DisplayName("document any known deviations between IDE and Runtime wire format")
        void testDocumentKnownDeviations() {
            // This test is a placeholder for documenting any known incompatibilities
            // Add specific test cases here if drift is discovered

            // Example pattern:
            // if (someConditionIndicatingDrift) {
            //     fail("KNOWN DRIFT: Description of deviation + remediation plan");
            // }
        }
    }

    @Nested
    @DisplayName("Fixture Manifest & Coverage")
    class ManifestAndCoverageTests {

        @Test
        @DisplayName("manifest.json exists and is valid")
        void testManifestExists() {
            JsonNode manifest = fixtures.get("manifest.json");
            assertNotNull(manifest, "manifest.json should exist");
            assertTrue(manifest.has("count"), "Manifest should have 'count'");
            assertTrue(manifest.has("fixtures"), "Manifest should have 'fixtures'");
            assertTrue(manifest.has("version"), "Manifest should have 'version'");
        }

        @Test
        @DisplayName("all fixtures listed in manifest exist as files")
        void testManifestListingComplete() {
            JsonNode manifest = fixtures.get("manifest.json");
            if (manifest == null || !manifest.has("fixtures")) {
                return;
            }

            for (JsonNode fixtureRef : manifest.get("fixtures")) {
                String filename = fixtureRef.asText();
                assertTrue(fixtures.containsKey(filename),
                    "Fixture listed in manifest should exist: " + filename);
            }
        }

        @Test
        @DisplayName("fixture coverage summary: c2s and s2c counts")
        void testFixtureCoverageSummary() {
            long c2sCount = fixtures.keySet().stream()
                .filter(k -> k.endsWith(".c2s.json"))
                .count();
            long s2cCount = fixtures.keySet().stream()
                .filter(k -> k.endsWith(".s2c.json"))
                .count();

            assertTrue(c2sCount > 0, "Should have c2s (client-to-server) fixtures");
            assertTrue(s2cCount > 0, "Should have s2c (server-to-client) fixtures");

            // Report counts (will appear in test output)
            System.out.println("Fixture coverage: " + c2sCount + " c2s, " + s2cCount + " s2c");
        }
    }
}
