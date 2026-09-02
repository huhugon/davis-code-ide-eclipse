package com.skax.davis.runtime.update;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;

/**
 * DC-1558: 채널 값의 표시 이름·정렬·요청 URL 규칙.
 */
class UpdateChannelsTest {

    @Nested
    @DisplayName("정렬")
    class Sorting {

        @Test
        @DisplayName("release → staging → dev → 그 밖(이름 오름차순)")
        void contractOrder() {
            assertEquals(
                    Arrays.asList("release", "staging", "dev", "customer/ACME", "customer/SKON", "zzz"),
                    UpdateChannels.sorted(Arrays.asList(
                            "zzz", "customer/SKON", "dev", "customer/ACME", "release", "staging")));
        }

        @Test
        @DisplayName("두 종류의 합집합에서 중복이 사라진다")
        void deduplicates() {
            assertEquals(
                    Arrays.asList("release", "staging"),
                    UpdateChannels.sorted(Arrays.asList("release", "staging", "release")));
        }

        @Test
        @DisplayName("null·빈 값은 항목이 되지 않는다")
        void dropsBlanks() {
            assertEquals(
                    Collections.singletonList("dev"),
                    UpdateChannels.sorted(Arrays.asList("dev", null, "", "   ")));
        }
    }

    @Nested
    @DisplayName("현재 값 병합")
    class Merging {

        @Test
        @DisplayName("서버 목록에 없는 현재 값도 반드시 항목이 된다")
        void keepsValueMissingFromServerList() {
            assertEquals(
                    Arrays.asList("release", "dev"),
                    UpdateChannels.merged(Collections.singletonList("dev"), "release"));
        }

        @Test
        @DisplayName("이미 있는 값은 중복되지 않는다")
        void doesNotDuplicate() {
            assertEquals(
                    Arrays.asList("release", "staging"),
                    UpdateChannels.merged(Arrays.asList("release", "staging"), "staging"));
        }
    }

    @Nested
    @DisplayName("표시 이름")
    class DisplayNames {

        @Test
        @DisplayName("기본 3종은 한글로 옮긴다")
        void translatesBaseChannels() {
            assertEquals("정식", UpdateChannels.displayName("release"));
            assertEquals("검증", UpdateChannels.displayName("staging"));
            assertEquals("개발", UpdateChannels.displayName("dev"));
        }

        @Test
        @DisplayName("고객사 채널은 접두사만 떼고 대소문자는 그대로 둔다")
        void stripsCustomerPrefixOnly() {
            assertEquals("SKON", UpdateChannels.displayName("customer/SKON"));
        }

        @Test
        @DisplayName("알 수 없는 값은 원시 값 그대로 보여준다 — 숨기면 선택값이 사라진다")
        void keepsUnknownRaw() {
            assertEquals("nightly", UpdateChannels.displayName("nightly"));
            assertEquals("customer/", UpdateChannels.displayName("customer/"));
        }
    }

    @Nested
    @DisplayName("⭐ 안 건드리면 요청이 안 바뀐다")
    class RequestInvariance {

        @Test
        @DisplayName("채널 미설정이면 매니페스트 URL에 channel이 없다 — stable_only만 붙는다")
        void manifestQueryUnchangedWhenUnset() {
            assertEquals("?stable_only=true", UpdateChannels.manifestQuery(null, true));
            assertEquals("?stable_only=false", UpdateChannels.manifestQuery(null, false));
            assertEquals("?stable_only=true", UpdateChannels.manifestQuery("", true));
            assertEquals("?stable_only=false", UpdateChannels.manifestQuery("   ", false));
        }

        @Test
        @DisplayName("채널 미설정이면 check-update에 옛 어휘(stable/dev)를 그대로 보낸다")
        void legacyTokenUnchangedWhenUnset() {
            assertEquals("stable", UpdateChannels.legacyRuntimeToken(true));
            assertEquals("dev", UpdateChannels.legacyRuntimeToken(false));
        }

        @Test
        @DisplayName("채널을 고르면 stable_only 대신 channel만 보낸다")
        void sendsChannelOnceChosen() {
            assertEquals("?channel=staging", UpdateChannels.manifestQuery("staging", true));
            assertEquals("?channel=staging", UpdateChannels.manifestQuery("staging", false));
        }

        @Test
        @DisplayName("고객사 채널의 슬래시가 경로로 새지 않게 인코딩된다")
        void encodesCustomerChannel() {
            assertEquals("?channel=customer%2FSKON", UpdateChannels.manifestQuery("customer/SKON", true));
        }
    }
}
