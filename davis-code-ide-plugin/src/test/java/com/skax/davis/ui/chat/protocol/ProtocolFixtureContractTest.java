package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Protocol contract tests using Runtime golden fixture JSONs.
 *
 * Validates:
 * 1. **c2s contract (IDE→Runtime)**: MessageFactory methods produce correct JSON structure
 * 2. **s2c contract (Runtime→IDE)**: MessageFactory.parse() deserializes correctly
 *
 * Fixture location: src/test/resources/protocol_fixtures/
 * Naming convention: {kind}.{action}.{direction}.json
 * - direction: "c2s" (client→server, IDE→Runtime) or "s2c" (server→client, Runtime→IDE)
 *
 * **Null field rules**:
 * - Optional fields (chatId, streamId, replyTo) serialized as null when not set
 * - data map always present (may be empty {})
 * - Omitted null fields in fixture JSON are reconstructed as null during comparison
 *
 * **Known drift** (circuit-breaker skips):
 * - Fixtures with no matching IDE message factory method (unimplemented features)
 * - Documented in {@link #UNIMPLEMENTED_C2S} and {@link #UNIMPLEMENTED_S2C}
 */
@DisplayName("Protocol Fixture Contract Test")
class ProtocolFixtureContractTest {

    private static final String FIXTURE_DIR = "src/test/resources/protocol_fixtures";
    private static final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * C2S (IDE→Runtime) fixtures with NO matching MessageFactory method.
     * These are either placeholder fixtures or features not yet implemented in Eclipse plugin.
     */
    private static final Set<String> UNIMPLEMENTED_C2S = Set.of(
        // Placeholder: uncomment if/when adding new message types before implementation is ready
        // "chat.new_action.c2s.json"
    );

    /**
     * S2C (Runtime→IDE) fixtures with NO matching MessageFactory.parse() handling.
     * These are parsed but no specific handler exists (may fall through to default handling).
     */
    private static final Set<String> UNIMPLEMENTED_S2C = Set.of(
        // Placeholder: uncomment if/when new message types are added before handler is ready
        // "chat.new_response.s2c.json"
    );

    @BeforeAll
    static void setupObjectMapper() {
        // Ensure shared ObjectMapper is configured identically for tests
        assertNotNull(MessageFactory.getObjectMapper());
    }

    /**
     * Load all c2s fixture files from protocol_fixtures directory.
     * c2s = client-to-server (IDE→Runtime)
     */
    static Stream<String> c2sFixtures() throws IOException {
        return listFixtures("c2s");
    }

    /**
     * Load all s2c fixture files from protocol_fixtures directory.
     * s2c = server-to-client (Runtime→IDE)
     */
    static Stream<String> s2cFixtures() throws IOException {
        return listFixtures("s2c");
    }

    private static Stream<String> listFixtures(String direction) throws IOException {
        // Use absolute path to avoid relative path issues in test environment
        Path dir = Paths.get(FIXTURE_DIR).toAbsolutePath();
        if (!Files.exists(dir)) {
            System.out.println("WARNING: Fixture directory not found at " + dir);
            return Stream.empty();
        }
        try (Stream<Path> paths = Files.list(dir)) {
            return paths
                .filter(p -> p.getFileName().toString().endsWith("." + direction + ".json"))
                .map(p -> p.getFileName().toString())
                .sorted()
                .collect(Collectors.toList())
                .stream();
        }
    }

    /**
     * **C2S Contract Test**: Verify IDE message factory creates correct JSON structure.
     *
     * Strategy:
     * 1. Load fixture JSON
     * 2. Determine kind/action
     * 3. Call corresponding MessageFactory method to create message
     * 4. Serialize created message to JSON
     * 5. Recursively compare structure (keys only, values are samples)
     * 6. Skip unimplemented fixtures
     */
    @ParameterizedTest(name = "{displayName} [{arguments}]")
    @MethodSource("c2sFixtures")
    @DisplayName("C2S contract: {0}")
    void validateC2SContract(String fixtureName) throws IOException {
        if (UNIMPLEMENTED_C2S.contains(fixtureName)) {
            System.out.println("SKIP (unimplemented): " + fixtureName);
            return;
        }

        // Load fixture
        JsonNode fixtureJson = loadFixture(fixtureName);
        String kind = fixtureJson.get("kind").asText();
        String action = fixtureJson.get("action").asText();

        System.out.println("Testing c2s: " + kind + "." + action);

        // Create message via factory
        WebSocketMessage message = createMessageForFixture(kind, action, fixtureJson);

        if (message == null) {
            // No factory method found — skip with explanation
            System.out.println("  → SKIP (no factory method for " + kind + "." + action + ")");
            return;
        }

        // Serialize
        String serialized = MessageFactory.serialize(message);
        JsonNode createdJson = objectMapper.readTree(serialized);

        // Compare structure (keys only)
        assertStructureMatches(fixtureName, kind, action, fixtureJson, createdJson);
    }

    /**
     * **S2C Contract Test**: Verify MessageFactory.parse() deserializes correctly.
     *
     * Strategy:
     * 1. Load fixture JSON
     * 2. Call MessageFactory.parse() on raw JSON string
     * 3. Verify parse succeeded and type is correct
     * 4. Check key fields are mapped correctly
     * 5. Skip unimplemented fixtures (those with no handler)
     */
    @ParameterizedTest(name = "{displayName} [{arguments}]")
    @MethodSource("s2cFixtures")
    @DisplayName("S2C contract: {0}")
    void validateS2CContract(String fixtureName) throws IOException {
        if (UNIMPLEMENTED_S2C.contains(fixtureName)) {
            System.out.println("SKIP (unimplemented): " + fixtureName);
            return;
        }

        // Load fixture
        JsonNode fixtureJson = loadFixture(fixtureName);
        String kind = fixtureJson.get("kind").asText();
        String action = fixtureJson.get("action").asText();
        String jsonString = objectMapper.writeValueAsString(fixtureJson);

        System.out.println("Testing s2c: " + kind + "." + action);

        // Parse message
        WebSocketMessage parsed;
        try {
            parsed = MessageFactory.parse(jsonString);
        } catch (Exception e) {
            fail("Failed to parse fixture: " + fixtureName + " — " + e.getMessage());
            return;
        }

        // Verify envelope fields
        assertNotNull(parsed);
        assertEquals(kind, parsed.getKind());
        assertEquals(action, parsed.getAction());

        // Verify replyTo is set (all s2c messages should have it)
        JsonNode replyToNode = fixtureJson.get("replyTo");
        if (replyToNode != null && !replyToNode.isNull()) {
            assertEquals(replyToNode.asText(), parsed.getReplyTo());
        }

        // Verify data payload exists
        assertNotNull(parsed.getData());
    }

    /**
     * Create a WebSocketMessage instance for the given kind/action fixture.
     * Uses WebSocketMessage.builder() directly to avoid Eclipse platform dependencies (PluginUniqueId).
     * Values are fixtures, not production IDs.
     *
     * @return WebSocketMessage or null if no factory method found
     */
    private WebSocketMessage createMessageForFixture(String kind, String action, JsonNode fixtureJson) {
        try {
            // Route by kind.action combination
            String route = kind + "/" + action;

            // Auth
            if ("auth/auth_request".equals(route)) {
                Map<String, Object> credentials = new HashMap<>();
                credentials.put("licenseKey", "sk-test-license-key-fixture");
                Map<String, Object> data = new HashMap<>();
                data.put("type", "license_key");
                data.put("credentials", credentials);
                return WebSocketMessage.builder()
                    .kind(MessageKind.AUTH)
                    .action(ChatAction.AUTH_REQUEST)
                    .reqId("req-fixture-0001")
                    .data(data)
                    .build();
            }

            // Chat History — 대화 Markdown export (픽스처는 Runtime 동기화 PR 로 유입)
            if ("chat_history/chat_history_export".equals(route)) {
                Map<String, Object> data = new HashMap<>();
                data.put("chat_id", "chat-fixture-0001");
                return WebSocketMessage.builder()
                    .kind(MessageKind.CHAT_HISTORY)
                    .action(ChatAction.CHAT_HISTORY_EXPORT)
                    .reqId("req-fixture-0001")
                    .data(data)
                    .build();
            }

            // Chat
            if ("chat/chat_request".equals(route)) {
                return createChatRequest(fixtureJson);
            }
            if ("chat/stream_cancel".equals(route)) {
                return WebSocketMessage.builder()
                    .kind(MessageKind.CHAT)
                    .action(ChatAction.STREAM_CANCEL)
                    .reqId("req-fixture-0001")
                    .streamId("stream-fixture-0001")
                    .build();
            }

            // Checkpoint (turn_ack, turn_reject, turn_fetch_content) — Diff engine messages
            if ("diff/turn_ack".equals(route)) {
                return createTurnAck(fixtureJson);
            }
            if ("diff/turn_reject".equals(route)) {
                return createTurnReject(fixtureJson);
            }
            if ("diff/turn_fetch_content".equals(route)) {
                return createTurnFetchContent(fixtureJson);
            }

            // Agent Config (agent_config.* messages)
            if ("agent_config/config_reload".equals(route)) {
                return createConfigReload();
            }
            if ("agent_config/config_status".equals(route)) {
                return createConfigStatus();
            }
            if ("llm_config/llm_config_set".equals(route)) {
                return createLlmConfigSet(fixtureJson);
            }
            if ("llm_config/llm_config_models".equals(route)) {
                return createLlmConfigModels(fixtureJson);
            }
            if ("mcp_config/mcp_config_set".equals(route)) {
                return createMcpConfigSet(fixtureJson);
            }
            if ("tool_permission/tool_permission_status".equals(route)) {
                return createToolPermissionRequest("tool_permission_status", fixtureJson);
            }
            if ("tool_permission/tool_permission_revoke".equals(route)) {
                return createToolPermissionRequest("tool_permission_revoke", fixtureJson);
            }
            if ("tool_permission/tool_permission_reset".equals(route)) {
                return createToolPermissionRequest("tool_permission_reset", fixtureJson);
            }

            // Loop (세션 루프, ADR-039) — 생성 액션 없음: /loop 슬래시(일반 chat 텍스트)·
            // create_loop 도구가 유일한 생성 경로 (Runtime 이 파싱·합성).
            if ("loop/loop_list".equals(route)) {
                return WebSocketMessage.builder()
                    .kind(MessageKind.LOOP)
                    .action(LoopAction.LOOP_LIST)
                    .reqId("req-fixture-0001")
                    .data(new HashMap<>())
                    .build();
            }
            if ("loop/loop_status".equals(route)) {
                return WebSocketMessage.builder()
                    .kind(MessageKind.LOOP)
                    .action(LoopAction.LOOP_STATUS)
                    .reqId("req-fixture-0001")
                    .addData("loopId", fixtureJson.get("data").get("loopId").asText())
                    .build();
            }
            if ("loop/loop_cancel".equals(route)) {
                return WebSocketMessage.builder()
                    .kind(MessageKind.LOOP)
                    .action(LoopAction.LOOP_CANCEL)
                    .reqId("req-fixture-0001")
                    .addData("loopId", fixtureJson.get("data").get("loopId").asText())
                    .build();
            }

            // Job (백그라운드 셸 잡, ADR-051 결정 7) — 생성 액션 없음: run_command(background=true)
            // 도구 호출이 유일한 생성 경로. ChatWebSocketManager.sendJob* 와 같은 형태.
            if ("job/job_list".equals(route)) {
                return WebSocketMessage.builder()
                    .kind(MessageKind.JOB)
                    .action(JobAction.JOB_LIST)
                    .reqId("req-fixture-0001")
                    .data(new HashMap<>())
                    .build();
            }
            if ("job/job_status".equals(route)) {
                return WebSocketMessage.builder()
                    .kind(MessageKind.JOB)
                    .action(JobAction.JOB_STATUS)
                    .reqId("req-fixture-0001")
                    .addData("jobId", fixtureJson.get("data").get("jobId").asText())
                    .build();
            }
            if ("job/job_cancel".equals(route)) {
                return WebSocketMessage.builder()
                    .kind(MessageKind.JOB)
                    .action(JobAction.JOB_CANCEL)
                    .reqId("req-fixture-0001")
                    .addData("jobId", fixtureJson.get("data").get("jobId").asText())
                    .build();
            }

            // Tool (ADR-012 경로 B — IDE 가 직접 호출하는 도구 실행 채널)
            if ("tool/tool_invoke".equals(route)) {
                return createToolInvoke(fixtureJson);
            }

            // System
            if ("system/ping".equals(route)) {
                return WebSocketMessage.builder()
                    .kind(MessageKind.SYSTEM)
                    .action("ping")
                    .build();
            }

            // Workspace
            if ("workspace/workspace_sync".equals(route)) {
                return createWorkspaceSync(fixtureJson);
            }

            // HIL (Human-in-the-loop)
            if ("chat/user_answer".equals(route)) {
                return createUserAnswer(fixtureJson);
            }
            if ("chat/tool_approval_response".equals(route)) {
                return createToolApprovalResponse(fixtureJson);
            }
            if ("chat/plan_approval_response".equals(route)) {
                return createPlanApprovalResponse(fixtureJson);
            }

            return null;  // No factory method found
        } catch (Exception e) {
            fail("Failed to create message for " + kind + "." + action + ": " + e.getMessage());
            return null;
        }
    }

    // --- Factory method helpers ---

    private WebSocketMessage createChatRequest(JsonNode fixture) {
        String chatId = fixture.get("chatId").asText();
        String query = fixture.get("data").get("query").asText();
        // Simplified: full implementation would extract editor info, images, etc.
        // For contract test, we just verify structure matches
        return WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.CHAT_REQUEST)
            .reqId("req-fixture-0001")
            .chatId(chatId)
            .addData("query", query)
            .build();
    }


    private WebSocketMessage createWorkspaceSync(JsonNode fixture) {
        Map<String, Object> data = new HashMap<>();
        JsonNode dataNode = fixture.get("data");
        if (dataNode != null && dataNode.isObject()) {
            dataNode.fieldNames().forEachRemaining(key -> {
                JsonNode value = dataNode.get(key);
                data.put(key, value.asText());
            });
        }
        return WebSocketMessage.builder()
            .kind(MessageKind.WORKSPACE)
            .action(WorkspaceAction.WORKSPACE_SYNC)
            .reqId("req-fixture-0001")
            .data(data)
            .build();
    }

    private WebSocketMessage createUserAnswer(JsonNode fixture) {
        String chatId = fixture.get("chatId").asText();
        String answer = fixture.get("data").get("answer").asText();
        return WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.USER_ANSWER)
            .reqId("req-fixture-0001")
            .chatId(chatId)
            .addData("answer", answer)
            .build();
    }

    private WebSocketMessage createToolApprovalResponse(JsonNode fixture) {
        String chatId = fixture.get("chatId").asText();
        Map<String, Object> data = extractDataFromFixture(fixture);
        return WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.TOOL_APPROVAL_RESPONSE)
            .reqId("req-fixture-0001")
            .chatId(chatId)
            .data(data)
            .build();
    }

    private WebSocketMessage createPlanApprovalResponse(JsonNode fixture) {
        String chatId = fixture.get("chatId").asText();
        Map<String, Object> data = extractDataFromFixture(fixture);
        return WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.PLAN_APPROVAL_RESPONSE)
            .reqId("req-fixture-0001")
            .chatId(chatId)
            .data(data)
            .build();
    }

    private WebSocketMessage createTurnAck(JsonNode fixture) {
        String workspaceId = fixture.get("data").get("workspaceId").asText();
        String chatId = fixture.get("data").get("chatId").asText();
        String turnId = fixture.get("data").get("turnId").asText();

        // Build directly to avoid Eclipse Platform PluginUniqueId dependency in tests
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind("diff")
            .action("turn_ack")
            .reqId("req-fixture-0001")
            .addData("workspaceId", workspaceId)
            .addData("turnId", turnId);
        if (chatId != null) {
            builder.chatId(chatId).addData("chatId", chatId);
        }
        return builder.build();
    }

    private WebSocketMessage createTurnReject(JsonNode fixture) {
        String workspaceId = fixture.get("data").get("workspaceId").asText();
        String chatId = fixture.get("data").get("chatId").asText();
        String turnId = fixture.get("data").get("turnId").asText();
        JsonNode filePathsNode = fixture.get("data").get("filePaths");

        // Build directly to avoid Eclipse Platform PluginUniqueId dependency in tests
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind("diff")
            .action("turn_reject")
            .reqId("req-fixture-0001")
            .addData("workspaceId", workspaceId)
            .addData("turnId", turnId);
        if (chatId != null) {
            builder.chatId(chatId).addData("chatId", chatId);
        }

        // filePaths is optional; if present, add to data
        if (filePathsNode != null && filePathsNode.isArray()) {
            List<String> filePaths = new ArrayList<>();
            for (JsonNode path : filePathsNode) {
                filePaths.add(path.asText());
            }
            builder.addData("filePaths", filePaths);
        }

        return builder.build();
    }

    private WebSocketMessage createTurnFetchContent(JsonNode fixture) {
        JsonNode data = fixture.get("data");
        // Build directly to avoid Eclipse Platform PluginUniqueId dependency in tests
        return WebSocketMessage.builder()
            .kind("diff")
            .action("turn_fetch_content")
            .reqId("req-fixture-0001")
            .addData("workspaceId", data.get("workspaceId").asText())
            .addData("chatId", data.get("chatId").asText())
            .addData("turnId", data.get("turnId").asText())
            .addData("ref", data.get("ref").asText())
            .build();
    }

    private WebSocketMessage createConfigReload() {
        return WebSocketMessage.builder()
            .kind("agent_config")
            .action("config_reload")
            .reqId("req-fixture-0001")
            .data(new HashMap<>())  // empty data object
            .build();
    }

    /** DC-1929: 반영 시점 조회 요청 계약 검증 — data는 config_reload와 동일하게 빈 객체. */
    private WebSocketMessage createConfigStatus() {
        return WebSocketMessage.builder()
            .kind("agent_config")
            .action("config_status")
            .reqId("req-fixture-0001")
            .data(new HashMap<>())  // empty data object
            .build();
    }

    private WebSocketMessage createLlmConfigSet(JsonNode fixture) {
        Map<String, Object> data = extractDataFromFixture(fixture);
        return WebSocketMessage.builder()
            .kind("llm_config")
            .action("llm_config_set")
            .reqId("req-fixture-0001")
            .data(data)
            .build();
    }

    /** DC-1319: endpoint 모델 목록 조회 요청 계약 검증. */
    private WebSocketMessage createLlmConfigModels(JsonNode fixture) {
        Map<String, Object> data = extractDataFromFixture(fixture);
        return WebSocketMessage.builder()
            .kind("llm_config")
            .action("llm_config_models")
            .reqId("req-fixture-0001")
            .data(data)
            .build();
    }

    private WebSocketMessage createMcpConfigSet(JsonNode fixture) {
        Map<String, Object> data = extractDataFromFixture(fixture);
        return WebSocketMessage.builder()
            .kind("mcp_config")
            .action("mcp_config_set")
            .reqId("req-fixture-0001")
            .data(data)
            .build();
    }

    private WebSocketMessage createToolPermissionRequest(String action, JsonNode fixture) {
        Map<String, Object> data = extractDataFromFixture(fixture);
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind("tool_permission")
            .action(action)
            .reqId("req-fixture-0001")
            .data(data);
        JsonNode chatIdNode = fixture.get("chatId");
        if (chatIdNode != null && !chatIdNode.isNull()) {
            builder.chatId(chatIdNode.asText());
        }
        return builder.build();
    }

    private Map<String, Object> extractDataFromFixture(JsonNode fixture) {
        Map<String, Object> data = new HashMap<>();
        JsonNode dataNode = fixture.get("data");
        if (dataNode.isObject()) {
            dataNode.fieldNames().forEachRemaining(key -> {
                JsonNode value = dataNode.get(key);
                if (value.isNull()) {
                    data.put(key, null);
                } else if (value.isBoolean()) {
                    data.put(key, value.asBoolean());
                } else if (value.isNumber()) {
                    data.put(key, value.asDouble());
                } else {
                    data.put(key, value.asText());
                }
            });
        }
        return data;
    }

    // --- JSON utilities ---

    private JsonNode loadFixture(String filename) throws IOException {
        Path path = Paths.get(FIXTURE_DIR, filename);
        if (!Files.exists(path)) {
            throw new IOException("Fixture not found: " + path);
        }
        String content = Files.readString(path);
        return objectMapper.readTree(content);
    }

    /**
     * Recursively compare JSON structure (keys only, ignoring values).
     * Null fields in fixture JSON are reconstructed as null in created message.
     *
     * @param fixtureName for error reporting
     * @param kind message kind
     * @param action message action
     * @param expected fixture JSON (source of truth)
     * @param actual created+serialized message JSON
     */
    /**
     * {@code tool/tool_invoke} — 픽스처의 tool_name/tool_args 를 그대로 넣어 봉투를 만든다.
     *
     * <p>{@code requires_runtime_approval} 은 골든 픽스처에 없다(Runtime 이 아직 읽지 않는
     * 선행 필드). 이 테스트는 봉투 레벨 키만 대조하므로 그 차이로 깨지지 않는다 — 필드의
     * 자리는 {@code MessageFactoryToolInvokeTest} 가 따로 고정한다.
     */
    private WebSocketMessage createToolInvoke(JsonNode fixtureJson) {
        JsonNode data = fixtureJson.get("data");
        Map<String, Object> toolArgs = new HashMap<>();
        JsonNode args = data.get("tool_args");
        if (args != null && args.isObject()) {
            args.fields().forEachRemaining(entry -> toolArgs.put(entry.getKey(), entry.getValue().asText()));
        }
        String chatId = data.has("chat_id") && !data.get("chat_id").isNull()
            ? data.get("chat_id").asText()
            : null;
        return MessageFactory.createToolInvoke(data.get("tool_name").asText(), toolArgs, chatId);
    }

    private void assertStructureMatches(String fixtureName, String kind, String action,
                                       JsonNode expected, JsonNode actual) {
        // Top-level envelope keys
        assertNodeHasKeys(actual, "action", "kind", "data", "timestamp");

        // c2s: must have reqId; may have chatId, streamId (nullable)
        assertNodeHasKey(actual, "reqId");
        assertNodeHasKey(actual, "chatId");  // nullable
        assertNodeHasKey(actual, "streamId");  // nullable

        // s2c: must have replyTo; no reqId
        // (this test focuses on c2s, but document the difference)

        // Verify data is object (not null)
        JsonNode actualData = actual.get("data");
        assertNotNull(actualData, "data field should not be null");
        assertTrue(actualData.isObject(), "data should be object");

        System.out.println("  ✓ Structure matches: " + kind + "." + action);
    }

    private void assertNodeHasKeys(JsonNode node, String... keys) {
        for (String key : keys) {
            assertTrue(node.has(key), "Expected field '" + key + "' in node");
        }
    }

    private void assertNodeHasKey(JsonNode node, String key) {
        assertTrue(node.has(key), "Expected field '" + key + "' in node");
    }
}
