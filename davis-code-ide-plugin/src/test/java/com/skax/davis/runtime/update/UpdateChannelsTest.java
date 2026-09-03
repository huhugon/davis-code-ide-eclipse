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
    @DisplayName("표시 이름 — 번역하지 않고 원시 값 그대로")
    class DisplayNames {

        @Test
        @DisplayName("기본 3종을 한글로 옮기지 않는다")
        void doesNotTranslateBaseChannels() {
            assertEquals("release", UpdateChannels.displayName("release"));
            assertEquals("staging", UpdateChannels.displayName("staging"));
            assertEquals("dev", UpdateChannels.displayName("dev"));
        }

        @Test
        @DisplayName("고객사 채널은 접두사를 떼지 않고 전체 문자열을 보여준다")
        void keepsCustomerPrefix() {
            assertEquals("customer/SKON", UpdateChannels.displayName("customer/SKON"));
            assertEquals("customer/ACME", UpdateChannels.displayName("customer/ACME"));
            assertEquals("customer/", UpdateChannels.displayName("customer/"));
        }

        @Test
        @DisplayName("알 수 없는 값도 원시 값 그대로 — 숨기면 선택값이 사라진다")
        void keepsUnknownRaw() {
            assertEquals("nightly", UpdateChannels.displayName("nightly"));
        }

        @Test
        @DisplayName("표시 이름이 곧 채널 값이라 서버 로그·DB 값과 화면이 같다")
        void displayNameEqualsChannelValue() {
            for (String channel : UpdateChannels.sorted(
                    Arrays.asList("release", "staging", "dev", "customer/SKON", "nightly"))) {
                assertEquals(channel, UpdateChannels.displayName(channel));
            }
        }

        @Test
        @DisplayName("null·빈 값은 빈 문자열")
        void blankForMissing() {
            assertEquals("", UpdateChannels.displayName(null));
            assertEquals("", UpdateChannels.displayName("   "));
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

    /**
     * {@code dev}는 "고른 개발 채널"과 "안 고른 사람의 옛 어휘(최신 아무거나)" 두 뜻으로 나간다.
     * 서버는 표시가 없으면 후자로 번역해 검증 빌드를 먼저 주므로, 고른 경우에만 표시를 붙인다.
     */
    @Nested
    @DisplayName("⭐ check-update 요청 본문 — 명시 채널 표시")
    class CheckUpdateBody {

        @Test
        @DisplayName("고른 채널이면 channel_explicit:true가 붙는다")
        void picked() {
            assertEquals("{\"current_version\":\"3.4.0\",\"channel\":\"dev\",\"platform\":\"windows-x64\","
                    + "\"channel_explicit\":true}",
                    UpdateChannels.checkUpdateBody("3.4.0", "dev", "windows-x64", true));
        }

        @Test
        @DisplayName("안 고른 폴백이면 키 자체가 없다 — 오늘 나가던 본문 그대로")
        void unsetKeepsTodaysBody() {
            assertEquals("{\"current_version\":\"3.4.0\",\"channel\":\"dev\",\"platform\":\"windows-x64\"}",
                    UpdateChannels.checkUpdateBody("3.4.0", UpdateChannels.legacyRuntimeToken(false),
                            "windows-x64", false));
            assertEquals("{\"current_version\":\"3.4.0\",\"channel\":\"stable\",\"platform\":\"windows-x64\"}",
                    UpdateChannels.checkUpdateBody("3.4.0", UpdateChannels.legacyRuntimeToken(true),
                            "windows-x64", false));
        }

        @Test
        @DisplayName("platform이 없으면 오늘처럼 null을 싣고, 표시는 그 뒤에 붙는다")
        void nullPlatform() {
            assertEquals("{\"current_version\":\"3.4.0\",\"channel\":\"dev\",\"platform\":null}",
                    UpdateChannels.checkUpdateBody("3.4.0", "dev", null, false));
            assertEquals("{\"current_version\":\"3.4.0\",\"channel\":\"dev\",\"platform\":null,"
                    + "\"channel_explicit\":true}",
                    UpdateChannels.checkUpdateBody("3.4.0", "dev", null, true));
        }
    }
}
