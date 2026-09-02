package com.skax.davis.runtime.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * DC-1558: 채널을 Admin 서버별로 갈라 담는 저장 형식.
 *
 * <p>전역 문자열 하나로 두면 개발↔검증 서버를 오갈 때 옛 서버에서 정한 값이 새 서버에
 * 적용돼 업데이트가 조용히 멈춘다. 그 사고가 애초에 생기지 않는지를 고정한다.
 */
class UpdateChannelStoreTest {

    private static final String A = "http://127.0.0.1:8011";
    private static final String B = "http://127.0.0.1:8012";

    @Nested
    @DisplayName("URL 정규화")
    class Normalization {

        @Test
        @DisplayName("끝 슬래시와 /api 접미사만 다듬는다")
        void trimsTrailingSlashAndApiSuffix() {
            assertEquals(A, UpdateChannelStore.normalizeAdminUrl(A));
            assertEquals(A, UpdateChannelStore.normalizeAdminUrl(A + "/"));
            assertEquals(A, UpdateChannelStore.normalizeAdminUrl(A + "///"));
            assertEquals(A, UpdateChannelStore.normalizeAdminUrl(A + "/api"));
            assertEquals(A, UpdateChannelStore.normalizeAdminUrl(A + "/api/"));
            assertEquals(A, UpdateChannelStore.normalizeAdminUrl("  " + A + "  "));
        }

        @Test
        @DisplayName("서버가 없으면 빈 문자열")
        void blankForMissingServer() {
            assertEquals("", UpdateChannelStore.normalizeAdminUrl(null));
            assertEquals("", UpdateChannelStore.normalizeAdminUrl("   "));
        }
    }

    @Nested
    @DisplayName("읽기")
    class Reading {

        @Test
        @DisplayName("미설정이면 null — 호출자가 옛 어휘로 요청한다")
        void unsetIsNull() {
            assertNull(UpdateChannelStore.read(null, A));
            assertNull(UpdateChannelStore.read("", A));
            assertNull(UpdateChannelStore.read("{}", A));
        }

        @Test
        @DisplayName("처음 가보는 서버는 미설정이다 — 다른 서버 값이 새지 않는다")
        void unknownServerIsUnset() {
            String stored = "{\"" + A + "\":\"staging\"}";
            assertEquals("staging", UpdateChannelStore.read(stored, A));
            assertNull(UpdateChannelStore.read(stored, B));
        }

        @Test
        @DisplayName("끝 슬래시·/api 차이는 같은 서버로 본다")
        void normalizesLookupKey() {
            String stored = "{\"" + A + "\":\"dev\"}";
            assertEquals("dev", UpdateChannelStore.read(stored, A + "/"));
            assertEquals("dev", UpdateChannelStore.read(stored, A + "/api"));
        }

        @Test
        @DisplayName("형식이 깨졌으면 미설정으로 본다 — 동작이 오늘과 같아진다")
        void corruptedIsUnset() {
            assertNull(UpdateChannelStore.read("not json", A));
            assertNull(UpdateChannelStore.read("[\"release\"]", A));
            assertNull(UpdateChannelStore.read("{\"" + A + "\":\"  \"}", A));
            assertNull(UpdateChannelStore.read("{\"" + A + "\":null}", A));
        }

        @Test
        @DisplayName("서버 URL이 비어 있으면 읽지 않는다")
        void blankServerIsUnset() {
            assertNull(UpdateChannelStore.read("{\"" + A + "\":\"dev\"}", ""));
        }
    }

    @Nested
    @DisplayName("쓰기")
    class Writing {

        @Test
        @DisplayName("다른 서버 항목을 보존한다")
        void preservesOtherServers() {
            String stored = "{\"" + A + "\":\"staging\"}";
            String next = UpdateChannelStore.write(stored, B, "dev");
            assertEquals("staging", UpdateChannelStore.read(next, A));
            assertEquals("dev", UpdateChannelStore.read(next, B));
        }

        @Test
        @DisplayName("값을 매어 둘 서버가 없으면 쓰지 않는다")
        void doesNotWriteWithoutServer() {
            String stored = "{\"" + A + "\":\"staging\"}";
            assertSame(stored, UpdateChannelStore.write(stored, "", "dev"));
            assertSame(stored, UpdateChannelStore.write(stored, null, "dev"));
        }

        @Test
        @DisplayName("채널이 비어 있으면 쓰지 않는다")
        void doesNotWriteBlankChannel() {
            String stored = "{\"" + A + "\":\"staging\"}";
            assertSame(stored, UpdateChannelStore.write(stored, B, null));
            assertSame(stored, UpdateChannelStore.write(stored, B, "   "));
        }

        @Test
        @DisplayName("정규화된 키 하나로 모인다 — 같은 서버가 두 항목이 되지 않는다")
        void writesNormalizedKey() {
            String next = UpdateChannelStore.write("", A + "/api/", "dev");
            assertEquals("{\"" + A + "\":\"dev\"}", next);
        }
    }

    @Test
    @DisplayName("⭐ 서버 왕복 — 각 서버의 선택이 서로를 덮지 않는다")
    void roundTripBetweenServers() {
        // A(검증서버)에서 검증을 고른다
        String stored = UpdateChannelStore.write("", A, "staging");
        assertEquals("staging", UpdateChannelStore.read(stored, A));

        // B(개발서버)로 옮기면 처음 가보는 서버라 미설정 → 옛 어휘로 요청한다
        assertNull(UpdateChannelStore.read(stored, B));

        // B에서 개발을 고른다
        stored = UpdateChannelStore.write(stored, B, "dev");

        // A로 돌아오면 거기서 골랐던 값이 복원된다
        assertEquals("staging", UpdateChannelStore.read(stored, A));
        assertEquals("dev", UpdateChannelStore.read(stored, B));
    }
}
