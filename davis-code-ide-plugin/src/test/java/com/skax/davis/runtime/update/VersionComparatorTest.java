package com.skax.davis.runtime.update;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link VersionComparator} 단위 테스트.
 *
 * <p>compareVersions(v1, v2): v1=서버(remote), v2=로컬(installed)의 순서 비교.
 * 설치 필요 여부는 부호가 아니라 differsFromDesignated(지정, 설치)로 판정한다.
 * 순수 로직이라 OSGi/Eclipse Platform 컨텍스트 없이 실행된다.
 */
class VersionComparatorTest {

    @Test
    @DisplayName("같은 base에서 채널 suffix가 아니라 빌드 타임스탬프로 비교한다 (DC-857)")
    void comparesCrossChannelByBuildTimestamp() {
        // 더 최신 dev 빌드가 오래된 staging 빌드보다 높아야 한다. 채널명(d<s)이 결정하면 안 됨.
        assertTrue(VersionComparator.compareVersions("3.2.0-dev.202606090903", "3.2.0-staging.202605281112") > 0);
        assertTrue(VersionComparator.compareVersions("3.2.0-staging.202605281112", "3.2.0-dev.202606090903") < 0);
        // 같은 타임스탬프면 채널이 달라도 동등
        assertEquals(0, VersionComparator.compareVersions("3.2.0-dev.202606090903", "3.2.0-staging.202606090903"));
    }

    @Test
    @DisplayName("같은 채널 빌드는 타임스탬프로 비교")
    void comparesSameChannelByTimestamp() {
        assertTrue(VersionComparator.compareVersions("3.0.1-dev.202604300824", "3.0.1-dev.202604300823") > 0);
    }

    @Test
    @DisplayName("정식(suffix 없음)이 pre-release보다 높다")
    void noSuffixHigherThanPreRelease() {
        assertTrue(VersionComparator.compareVersions("3.0.1", "3.0.1-dev.202604300824") > 0);
        assertTrue(VersionComparator.compareVersions("3.0.1-dev.202604300824", "3.0.1") < 0);
    }

    @Test
    @DisplayName("숫자 base 세그먼트 비교")
    void comparesNumericBase() {
        assertTrue(VersionComparator.compareVersions("2.4.0", "2.3.9") > 0);
        assertTrue(VersionComparator.compareVersions("2.3.0", "2.3.1") < 0);
        assertEquals(0, VersionComparator.compareVersions("2.4.0", "2.4.0"));
    }

    @Test
    @DisplayName("local 빌드는 server 빌드보다 낮고, 양쪽 local은 동등 (대칭)")
    void localBuildsRankBelowServer() {
        assertTrue(VersionComparator.compareVersions("3.0.1-dev.202604300824", "3.0.1-dev.local") > 0);
        assertTrue(VersionComparator.compareVersions("3.0.1-dev.local", "3.0.1-dev.202604300824") < 0);
        assertTrue(VersionComparator.compareVersions("3.2.0-staging.202605281112", "3.2.0-dev.local") > 0);
        assertEquals(0, VersionComparator.compareVersions("3.2.0-dev.local", "3.2.0-staging.local"));
    }

    @Test
    @DisplayName("special token: v1 특수면 0, v2 특수면 server 우위")
    void handlesSpecialTokens() {
        assertEquals(0, VersionComparator.compareVersions("unknown", "3.0.1"));
        assertEquals(0, VersionComparator.compareVersions("manual", "3.0.1"));
        assertEquals(0, VersionComparator.compareVersions("local", "3.0.1"));
        assertTrue(VersionComparator.compareVersions("3.0.1", "unknown") > 0);
        assertTrue(VersionComparator.compareVersions("3.0.1", "manual") > 0);
        assertTrue(VersionComparator.compareVersions("3.0.1", "local") > 0);
    }

    @Test
    @DisplayName("잘못된 타임스탬프는 parseLong 부분 파싱 없이 사전식으로 폴백")
    void guardsAgainstPartialParsing() {
        // matches 가드가 없으면 "202606xyz"가 0(parseLong 실패)으로 떨어져 오판한다.
        // 가드 덕분에 사전식 비교('202606…' > '202605…')로 폴백된다.
        assertTrue(VersionComparator.compareVersions("3.2.0-dev.202606xyz", "3.2.0-dev.202605000000") > 0);
    }

    @Test
    @DisplayName("되돌리기: 서버가 이전 버전을 지정해도 맞춰야 함으로 판정한다")
    void designatedRollbackStillNeedsApply() {
        // 이 테스트가 이 판정의 핵심이다. "더 높은가"로 판정하던 시절엔 false 였다.
        assertTrue(VersionComparator.differsFromDesignated("3.1.0", "3.2.0"));
        assertTrue(VersionComparator.differsFromDesignated("3.2.0-dev.202605281112", "3.2.0-dev.202606090903"));
        // 정식 → pre-release 되돌리기도 마찬가지
        assertTrue(VersionComparator.differsFromDesignated("3.0.1-dev.202604300824", "3.0.1"));
    }

    @Test
    @DisplayName("지정과 같으면 맞출 것이 없다")
    void sameAsDesignatedNeedsNothing() {
        assertFalse(VersionComparator.differsFromDesignated("3.2.0", "3.2.0"));
        assertFalse(VersionComparator.differsFromDesignated("3.2.0-dev.202606090903", "3.2.0-dev.202606090903"));
    }

    @Test
    @DisplayName("지정보다 높은 버전이 설치돼 있어도 맞춰야 함 (기존 동작 유지)")
    void upgradeStillNeedsApply() {
        assertTrue(VersionComparator.differsFromDesignated("3.2.0", "3.1.0"));
    }

    @Test
    @DisplayName("미설치·수동 설치는 지정과 다르므로 맞춰야 함")
    void unknownOrManualNeedsApply() {
        assertTrue(VersionComparator.differsFromDesignated("3.2.0", "unknown"));
        assertTrue(VersionComparator.differsFromDesignated("3.2.0", "manual"));
        assertTrue(VersionComparator.differsFromDesignated("3.2.0", null));
    }
}
