# Protocol Fixtures — Eclipse IDE Runtime Contract Tests

Golden fixtures for **Runtime ↔ IDE WebSocket protocol** testing.

## Source of Truth

These JSON fixtures are **copied from the Runtime repository** (`davis-code-runtime`).
They represent the authoritative message formats as implemented by the Python runtime.

**Eclipse IDE code must serialize/deserialize identically to these fixtures.**

- **Authoritative source**: `davis-code-runtime/tests/fixtures/protocol/`
- **Copy location**: This directory (`davis-code-ide-plugin/src/test/resources/protocol_fixtures/`)
- **Update method**: Manual copy when Runtime protocol changes + contract test verification

## Fixture Structure

Naming convention: `{kind}.{action}.{direction}.json`

### Envelope (All Messages)

```json
{
  "action": "chat_request",       // Required: action name
  "kind": "chat",                 // Required: message domain
  "timestamp": "ISO8601",         // Required: ISO8601 timestamp
  "data": { /* payload */ },      // Required: payload object (may be empty)
  "reqId": "req-fixture-0001",    // c2s only: unique request ID
  "replyTo": "req-fixture-0001",  // s2c only: echoes request reqId
  "chatId": null,                 // Optional: conversation ID
  "streamId": null                // Optional: streaming session ID
}
```

### Direction

- **c2s** (client-to-server): IDE → Runtime
  - 9 fixtures with corresponding `MessageFactory` methods
  - IDE must generate messages with matching JSON structure
  - Verified via `ProtocolFixtureContractTest.validateC2SContract()`

- **s2c** (server-to-client): Runtime → IDE
  - 12 fixtures verified via `MessageFactory.parse()`
  - IDE must deserialize and map fields correctly
  - Verified via `ProtocolFixtureContractTest.validateS2CContract()`

## All 24 Fixtures

### C2S (IDE → Runtime) — 9 Fixtures

| Fixture | Action | Kind | Purpose | Implemented |
|---------|--------|------|---------|-------------|
| auth.auth_request.c2s.json | auth_request | auth | License key authentication | ✓ |
| chat.chat_request.c2s.json | chat_request | chat | User message + editor context | ✓ |
| chat.stream_cancel.c2s.json | stream_cancel | chat | Cancel in-flight streaming | ✓ |
| checkpoint.turn_ack.c2s.json | turn_ack | **diff** | Diff acceptance checkpoint | ✓ |
| checkpoint.turn_reject.c2s.json | turn_reject | **diff** | Diff rejection checkpoint | ✓ |
| chat.plan_approval_response.c2s.json | plan_approval_response | chat | HIL plan decision | ✓ |
| chat.tool_approval_response.c2s.json | tool_approval_response | chat | HIL tool approval | ✓ |
| chat.user_answer.c2s.json | user_answer | chat | HIL question answer | ✓ |
| system.ping.c2s.json | ping | system | Keep-alive probe | ✓ |
| workspace.workspace_sync.c2s.json | workspace_sync | workspace | Project state sync | ✓ |
| (2 skipped) | config_reload, llm_config_set | config/llm_config | Not yet implemented in Eclipse | ✗ |

### S2C (Runtime → IDE) — 12 Fixtures

| Fixture | Action | Kind | Purpose |
|---------|--------|------|---------|
| auth.auth_request.s2c.json | auth_request | auth | Auth response (confusing name; actually auth_state) |
| chat.stream_start.s2c.json | stream_start | chat | Stream begin signal |
| chat.stream_chunk.s2c.json | stream_chunk | chat | Content chunk (text/tool_call/etc) |
| chat.stream_end.s2c.json | stream_end | chat | Stream end signal |
| error.error.s2c.json | error | error | Error message |
| chat.user_question.s2c.json | user_question | chat | HIL question from LLM |
| chat.tool_approval_request.s2c.json | tool_approval_request | chat | HIL tool approval request |
| hil.plan_approval.s2c.json | plan_approval | hil | HIL plan approval request |
| checkpoint.turn_changes.s2c.json | turn_changes | **diff** | Diff engine turn notification (DC-1168) |
| system.connected.s2c.json | connected | system | Connection established |
| system.pong.s2c.json | pong | system | Ping response |
| workspace.workspace_state.s2c.json | workspace_state | workspace | Workspace status update |

## Null Field Rules

**Serialization (IDE → Runtime, c2s):**
- Optional fields explicitly serialized as `null` if not set
- Example: `"chatId": null` means "no chat context"
- `data` map **always** present (never null), may be empty `{}`

**Deserialization (Runtime → IDE, s2c):**
- Missing fields in JSON parsed as `null` by Jackson
- Omitted vs. explicit null treated identically
- ObjectMapper with `@JsonIgnoreProperties(ignoreUnknown = true)` handles transparently

## Contract Test Verification

Run contract tests:
```bash
cd davis-code-ide-plugin
mvn test -Dtest="com.skax.davis.ui.chat.protocol.ProtocolFixtureContractTest"
```

Expected output: **Tests run: 24, Failures: 0, Errors: 0**

### c2s Contract (Serialization)
1. Load fixture JSON
2. Call matching `MessageFactory.create*()` method
3. Serialize result via `MessageFactory.serialize()`
4. Compare top-level envelope keys
5. Skip fixtures with no factory method (unimplemented features)

### s2c Contract (Deserialization)
1. Load fixture JSON as string
2. Parse via `MessageFactory.parse(jsonString)`
3. Verify `kind`, `action`, `replyTo`, `data` fields intact
4. Assert `data` payload is non-null object
5. No assertion on nested data values (samples may vary)

## Updating Fixtures

**When Runtime protocol changes:**

1. Fetch latest fixtures from `davis-code-runtime/tests/fixtures/protocol/`
2. Copy entire directory:
   ```bash
   cp -r /path/to/davis-code-runtime/tests/fixtures/protocol/* \
         /path/to/davis-code-ide-plugin/src/test/resources/protocol_fixtures/
   ```
3. Update `manifest.json` if fixture count changed
4. Commit both fixtures and updated test to Eclipse IDE branch
5. Run contract test:
   ```bash
   mvn test -Dtest="com.skax.davis.ui.chat.protocol.ProtocolFixtureContractTest"
   ```
6. **If test fails**, update `MessageFactory` in IDE to match new schema

**Do NOT manually edit fixtures** — they are read-only golden source for protocol compliance.

## Known Drift

Fixtures representing unimplemented IDE features (skipped during contract test):

| Fixture | Status | Reason |
|---------|--------|--------|
| config.config_reload.c2s.json | SKIP | Not yet supported in Eclipse plugin |
| config.llm_config_set.c2s.json | SKIP | Not yet supported in Eclipse plugin |

**DC-1168 Update**: `checkpoint.turn_ack.c2s.json` and `checkpoint.turn_reject.c2s.json` are now implemented
via `MessageFactory.createTurnAck()` and `createTurnReject()` and no longer skipped.

Test class documents skipped fixtures in `SKIPPED_C2S_GENERATION` constant.

## Related Documents

- `ProtocolFixtureContractTest.java` — Full test implementation
- `MessageFactory.java` — Message creation/parsing logic
- `WebSocketMessage.java` — Message DTO with Builder
- Protocol constants: `MessageKind.java`, `ChatAction.java`, `DiffAction.java`, etc.

## References

- Runtime: `davis-code-runtime/tests/fixtures/protocol/`
- IDE tests: `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/`
