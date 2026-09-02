package com.skax.davis.runtime.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * DC-1558: 채널 드롭다운이 무엇을 보이고 무엇을 저장해도 되는지.
 *
 * <p>서버 응답은 개발서버(43.202.185.194) 실측 본문을 그대로 쓴다.
 */
class UpdateChannelViewTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 개발서버 실측 응답 — runtime·eclipse 모두 dev 하나만 목표 있음. */
    private static final String DEV_SERVER =
            "{\"categories\":{"
            + "\"runtime\":{\"channels\":[\"dev\"],"
            + "\"legacy_resolution\":{\"stable\":\"release\",\"newest\":\"dev\"}},"
            + "\"eclipse\":{\"channels\":[\"dev\"],"
            + "\"legacy_resolution\":{\"stable\":\"release\",\"newest\":\"dev\"}}}}";

    /** 검증서버 모양 — release·staging 목표 있음, dev 0건. */
    private static final String STAGING_SERVER =
            "{\"categories\":{"
            + "\"runtime\":{\"channels\":[\"release\",\"staging\"],"
            + "\"legacy_resolution\":{\"stable\":\"release\",\"newest\":\"staging\"}},"
            + "\"eclipse\":{\"channels\":[\"release\",\"staging\"],"
            + "\"legacy_resolution\":{\"stable\":\"release\",\"newest\":\"staging\"}}}}";

    /** 목표 0건 — 404가 아니라 200 + 빈 배열이고 legacy_resolution은 그대로 온다. */
    private static final String NO_TARGETS =
            "{\"categories\":{"
            + "\"runtime\":{\"channels\":[],"
            + "\"legacy_resolution\":{\"stable\":\"release\",\"newest\":\"dev\"}},"
            + "\"eclipse\":{\"channels\":[],"
            + "\"legacy_resolution\":{\"stable\":\"release\",\"newest\":\"dev\"}}}}";

    private static ChannelCatalog parse(String json) {
        try {
            return MAPPER.readValue(json, ChannelCatalog.class);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("응답에 모르는 필드가 늘어도 깨지지 않는다")
    void toleratesUnknownFields() {
        ChannelCatalog catalog = parse(
                "{\"generated_at\":\"2026-09-02\",\"categories\":{"
                + "\"runtime\":{\"channels\":[\"dev\"],\"note\":\"x\","
                + "\"legacy_resolution\":{\"stable\":\"release\",\"newest\":\"dev\",\"extra\":1}}}}");
        UpdateChannelView view = UpdateChannelView.of(catalog, false, null);
        assertEquals("dev", view.selected());
    }

    @Nested
    @DisplayName("⭐ 화면을 열면 지금 받고 있는 채널이 선택돼 있다")
    class ShowsCurrentChannel {

        @Test
        @DisplayName("Stable 켬 → release")
        void stableOnShowsRelease() {
            UpdateChannelView view = UpdateChannelView.of(parse(STAGING_SERVER), true, null);
            assertEquals("release", view.selected());
        }

        @Test
        @DisplayName("Stable 끔 + staging 목표 있음 → staging (dev 가 뜨면 설계 위반)")
        void stableOffPrefersStaging() {
            UpdateChannelView view = UpdateChannelView.of(parse(STAGING_SERVER), false, null);
            assertEquals("staging", view.selected());
        }

        @Test
        @DisplayName("Stable 끔 + dev 목표만 → dev")
        void stableOffFallsToDev() {
            UpdateChannelView view = UpdateChannelView.of(parse(DEV_SERVER), false, null);
            assertEquals("dev", view.selected());
        }

        @Test
        @DisplayName("목록에 없는 현재 값도 항목에 들어가 선택된다")
        void keepsCurrentValueMissingFromList() {
            // 개발서버(dev만 목표)에서 Stable을 켠 사용자 → 유효 채널은 release인데 목록엔 없다
            UpdateChannelView view = UpdateChannelView.of(parse(DEV_SERVER), true, null);
            assertEquals(Arrays.asList("release", "dev"), view.options());
            assertEquals("release", view.selected());
        }

        @Test
        @DisplayName("저장된 값이 서버 답보다 우선한다")
        void storedWinsOverLegacyResolution() {
            UpdateChannelView view = UpdateChannelView.of(parse(STAGING_SERVER), true, "staging");
            assertEquals("staging", view.selected());
        }

        @Test
        @DisplayName("저장된 값이 서버 목록에 없어도 항목에 합쳐진다")
        void mergesStoredValueMissingFromList() {
            UpdateChannelView view = UpdateChannelView.of(parse(DEV_SERVER), true, "customer/SKON");
            assertEquals(Arrays.asList("dev", "customer/SKON"), view.options());
            assertEquals("customer/SKON", view.selected());
        }
    }

    @Nested
    @DisplayName("목록 구성")
    class Options {

        @Test
        @DisplayName("두 종류의 합집합을 계약 순서로 그린다")
        void unionsCategories() {
            ChannelCatalog catalog = parse(
                    "{\"categories\":{"
                    + "\"runtime\":{\"channels\":[\"release\",\"customer/SKON\"],"
                    + "\"legacy_resolution\":{\"stable\":\"release\",\"newest\":\"staging\"}},"
                    + "\"eclipse\":{\"channels\":[\"release\",\"staging\"],"
                    + "\"legacy_resolution\":{\"stable\":\"release\",\"newest\":\"staging\"}}}}");
            UpdateChannelView view = UpdateChannelView.of(catalog, true, null);
            assertEquals(Arrays.asList("release", "staging", "customer/SKON"), view.options());
        }
    }

    @Nested
    @DisplayName("⭐ 채널을 확정할 수 없으면 release 하나")
    class CannotDetermine {

        @Test
        @DisplayName("조회 실패·404 → release 하나 + 안내 문구")
        void fetchFailureShowsReleaseOnly() {
            UpdateChannelView view = UpdateChannelView.of(null, false, null);
            assertEquals(Collections.singletonList("release"), view.options());
            assertEquals("release", view.selected());
            assertFalse(view.isResolved(), "조회에 실패했으므로 안내 문구를 띄운다");
        }

        @Test
        @DisplayName("목표 0건 → release 하나. 다만 정상 상태라 안내 문구는 없다")
        void noTargetsShowsReleaseOnlyWithoutNotice() {
            UpdateChannelView view = UpdateChannelView.of(parse(NO_TARGETS), false, null);
            assertEquals(Collections.singletonList("release"), view.options());
            assertEquals("release", view.selected());
            assertTrue(view.isResolved(), "빈 목록은 정상 상태이지 실패가 아니다");
        }

        @Test
        @DisplayName("목표 0건 + Stable 끔이어도 dev 로 보이지 않는다")
        void noTargetsIgnoresLegacyResolution() {
            // legacy_resolution.newest 는 dev 지만 그 서버에선 무엇을 골라도 받을 것이 없다
            UpdateChannelView view = UpdateChannelView.of(parse(NO_TARGETS), false, null);
            assertEquals("release", view.selected());
        }

        @Test
        @DisplayName("확정 못 해도 저장해 둔 값은 목록에 합쳐지고 선택된다")
        void keepsStoredValueWhenUnresolved() {
            UpdateChannelView view = UpdateChannelView.of(null, true, "staging");
            assertEquals(Arrays.asList("release", "staging"), view.options());
            assertEquals("staging", view.selected());
        }
    }

    @Nested
    @DisplayName("⭐ 서버 목록에 없는 항목에 꼬리표를 붙인다")
    class MissingFromServerMarker {

        @Test
        @DisplayName("병합돼 들어온 값에만 붙는다 — 서버가 준 값에는 안 붙는다")
        void marksOnlyMergedValues() {
            // 개발서버(dev만 목표) + Stable 켬 → 유효 채널 release 가 목록에 없는데도 선택된다
            UpdateChannelView view = UpdateChannelView.of(parse(DEV_SERVER), true, null);
            assertEquals(Arrays.asList("release", "dev"), view.options());
            assertEquals("release (이 서버에 없음)", view.label("release"));
            assertEquals("dev", view.label("dev"));
        }

        @Test
        @DisplayName("서버 목록에 다 있으면 아무 항목에도 안 붙는다")
        void noMarkerWhenAllPresent() {
            UpdateChannelView view = UpdateChannelView.of(parse(STAGING_SERVER), true, null);
            assertEquals("release", view.label("release"));
            assertEquals("staging", view.label("staging"));
            assertFalse(view.isMissingFromServer("release"));
        }

        @Test
        @DisplayName("조회 실패에서는 붙이지 않는다 — 목록을 모르면서 '없다'고 단정할 수 없다")
        void noMarkerWhenUnresolved() {
            UpdateChannelView view = UpdateChannelView.of(null, true, "staging");
            assertEquals(Arrays.asList("release", "staging"), view.options());
            assertEquals("release", view.label("release"));
            assertEquals("staging", view.label("staging"));
            assertFalse(view.isMissingFromServer("staging"));
        }

        @Test
        @DisplayName("목표 0건(정상 200 + 빈 배열)에서는 붙인다 — 서버가 없다고 알려준 것이다")
        void marksWhenServerHasNoTargets() {
            UpdateChannelView view = UpdateChannelView.of(parse(NO_TARGETS), false, null);
            assertEquals(Collections.singletonList("release"), view.options());
            assertEquals("release (이 서버에 없음)", view.label("release"));
            assertTrue(view.isMissingFromServer("release"));
        }

        @Test
        @DisplayName("저장해 둔 값이 서버에 없으면 그 항목에 붙는다")
        void marksStoredValueMissingFromServer() {
            UpdateChannelView view = UpdateChannelView.of(parse(DEV_SERVER), true, "customer/SKON");
            assertEquals("customer/SKON (이 서버에 없음)", view.label("customer/SKON"));
            assertEquals("dev", view.label("dev"));
        }

        @Test
        @DisplayName("⭐ 꼬리표는 표시 전용 — 저장할 값은 options() 인덱스에서 온다")
        void markerNeverLeaksIntoStoredValue() {
            UpdateChannelView view = UpdateChannelView.of(parse(DEV_SERVER), true, null);
            for (String option : view.options()) {
                // 화면이 selectedUpdateChannel() 로 꺼내는 값에는 꼬리표가 없어야 한다
                assertFalse(option.contains("("), "저장 후보 값에 꼬리표가 섞였다: " + option);
                assertFalse(option.contains("이 서버에 없음"));
            }
            assertEquals(Arrays.asList("release", "dev"), view.options());
        }
    }

    @Nested
    @DisplayName("⭐ 추정값으로 저장이 굳지 않는다")
    class DoesNotFreezeGuesses {

        @Test
        @DisplayName("조회 실패 + 저장값 없음 → 저장하지 않는다")
        void unresolvedWithoutStoredIsNotKnown() {
            assertFalse(UpdateChannelView.of(null, true, null).isKnown());
        }

        @Test
        @DisplayName("목표 0건 + 저장값 없음 → 저장하지 않는다")
        void noTargetsWithoutStoredIsNotKnown() {
            // 여기서 release가 굳으면 나중에 그 서버에 목표가 생겨도 계속 아무것도 못 받는다
            assertFalse(UpdateChannelView.of(parse(NO_TARGETS), false, null).isKnown());
        }

        @Test
        @DisplayName("서버가 현재 유효 채널을 알려줬으면 저장해도 된다")
        void serverAnswerIsKnown() {
            assertTrue(UpdateChannelView.of(parse(STAGING_SERVER), false, null).isKnown());
        }

        @Test
        @DisplayName("이미 저장된 값이 있으면 조회에 실패해도 저장해도 된다 — 추정값이 아니다")
        void storedValueIsKnownEvenWhenUnresolved() {
            assertTrue(UpdateChannelView.of(null, true, "staging").isKnown());
        }
    }
}
