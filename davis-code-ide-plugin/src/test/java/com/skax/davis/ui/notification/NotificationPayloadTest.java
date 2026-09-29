package com.skax.davis.ui.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 사용자 대면 알림 payload 파싱 계약 테스트.
 *
 * <p>골든 픽스처(notification.notify.*.s2c.json)를 그대로 통과시켜 wire ↔ 모델 매핑을
 * 고정한다. 픽스처 사본은 Runtime 정본에서 동기화되므로 여기서 손으로 고치지 않는다.</p>
 */
@DisplayName("notification payload 파싱")
class NotificationPayloadTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Path FIXTURES = Paths.get("src/test/resources/protocol_fixtures");

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadData(String fixtureName) throws IOException {
        Path path = FIXTURES.resolve(fixtureName);
        Map<String, Object> envelope = MAPPER.readValue(Files.readAllBytes(path), Map.class);
        return (Map<String, Object>) envelope.get("data");
    }

    @Nested
    @DisplayName("골든 픽스처")
    class FixtureTests {

        @Test
        @DisplayName("agent normal: 제목·본문·첨부 절대경로가 모두 매핑된다")
        void agentNormalFixture() throws IOException {
            NotificationPayload p = NotificationPayload.fromWire(
                    loadData("notification.notify.agent.s2c.json"));

            assertNotNull(p);
            assertEquals("agent", p.getSource());
            assertEquals("normal", p.getStatus());
            assertFalse(p.isProactive(), "normal 토스트는 일정 시간 뒤 자동 소멸 대상");
            assertEquals("All 128 tests passed. Coverage 91%.", p.getMessage());
            assertEquals("Tests finished", p.getDisplayTitle());
            assertEquals(Collections.singletonList("/home/fixture/workspace/reports/coverage.html"),
                    p.getAttachments());
            assertNull(p.getRefId());
        }

        @Test
        @DisplayName("loop_end proactive: refId가 보존되고 제목 없으면 발신원 라벨로 대체된다")
        void loopEndFixture() throws IOException {
            NotificationPayload p = NotificationPayload.fromWire(
                    loadData("notification.notify.loop_end.s2c.json"));

            assertNotNull(p);
            assertEquals("loop", p.getSource());
            assertTrue(p.isProactive(), "proactive 토스트는 자동 소멸하지 않는다");
            assertEquals("loop-fixture-0001", p.getRefId(), "발신원 조회용 refId는 유실되면 안 된다");
            assertEquals("루프", p.getDisplayTitle(), "title이 null이면 발신원 라벨이 제목이 된다");
            assertTrue(p.getAttachments().isEmpty());
        }

        @Test
        @DisplayName("agent proactive: 턴 밖 알림도 동일 shape으로 파싱된다")
        void agentProactiveFixture() throws IOException {
            NotificationPayload p = NotificationPayload.fromWire(
                    loadData("notification.notify.proactive.s2c.json"));

            assertNotNull(p);
            assertEquals("agent", p.getSource());
            assertTrue(p.isProactive());
            assertEquals("에이전트", p.getDisplayTitle());
        }
    }

    @Nested
    @DisplayName("방어적 파싱")
    class DefensiveTests {

        @Test
        @DisplayName("본문 없는 payload는 null — 알림은 유실 허용 채널이라 조용히 버린다")
        void payloadWithoutMessageIsDropped() {
            assertNull(NotificationPayload.fromWire(null));
            assertNull(NotificationPayload.fromWire(new HashMap<>()));

            Map<String, Object> blank = new HashMap<>();
            blank.put("message", "   ");
            assertNull(NotificationPayload.fromWire(blank), "공백만 있는 본문도 표시 가치가 없다");
        }

        @Test
        @DisplayName("미지 source는 원문 보존 — 구버전 IDE가 신규 발신원을 만나도 표시는 된다")
        void unknownSourceIsPreserved() {
            Map<String, Object> data = new HashMap<>();
            data.put("message", "hello");
            data.put("source", "scheduler");

            NotificationPayload p = NotificationPayload.fromWire(data);

            assertNotNull(p);
            assertEquals("scheduler", p.getSourceLabel(), "라벨 매핑이 없으면 원문 그대로 노출");
            assertFalse(p.isProactive(), "status 미상은 normal 취급");
        }

        @Test
        @DisplayName("LLM 전환 source는 LLM 라벨로 표시된다")
        void llmSourceHasDisplayLabel() {
            Map<String, Object> data = new HashMap<>();
            data.put("message", "project fallback");
            data.put("source", NotificationPayload.SOURCE_LLM);

            NotificationPayload p = NotificationPayload.fromWire(data);

            assertNotNull(p);
            assertEquals("LLM", p.getSourceLabel());
        }

        @Test
        @DisplayName("DC-1531: 스킬 예산 초과 source는 스킬 라벨로 표시된다")
        void skillSourceHasDisplayLabel() {
            Map<String, Object> data = new HashMap<>();
            data.put("message", "fork skill budget exceeded");
            data.put("source", NotificationPayload.SOURCE_SKILL);

            NotificationPayload skill = NotificationPayload.fromWire(data);

            assertNotNull(skill);
            assertEquals("스킬", skill.getSourceLabel());
        }

        @Test
        @DisplayName("예약 작업 source는 '예약 작업' 라벨로 표시된다")
        void scheduleSourceHasDisplayLabel() {
            Map<String, Object> data = new HashMap<>();
            data.put("message", "예약 작업이 실행됐습니다: 내 작업 정리");
            data.put("source", NotificationPayload.SOURCE_SCHEDULE);
            data.put("status", "proactive");

            NotificationPayload p = NotificationPayload.fromWire(data);

            assertNotNull(p);
            assertEquals("예약 작업", p.getSourceLabel());
            // 사용자가 시작하지 않은 알림이라 proactive — 라벨만 붙고 status 는 그대로다
            assertTrue(p.isProactive(), "예약 발화는 사용자 미시작 알림");
        }

        @Test
        @DisplayName("첨부 목록의 비문자열·빈 항목은 걸러진다")
        void attachmentsAreSanitized() {
            Map<String, Object> data = new HashMap<>();
            data.put("message", "hello");
            data.put("attachments", Arrays.asList("/abs/a.txt", "", 42, null, "/abs/b.txt"));

            NotificationPayload p = NotificationPayload.fromWire(data);

            assertNotNull(p);
            assertEquals(Arrays.asList("/abs/a.txt", "/abs/b.txt"), p.getAttachments());
        }
    }
}
