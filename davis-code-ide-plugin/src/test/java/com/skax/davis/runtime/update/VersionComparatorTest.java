package com.skax.davis.runtime.update;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link VersionComparator#compareVersions(String, String)} 단위 테스트.
 *
 * <p>compareVersions(v1, v2): v1=서버(remote), v2=로컬(installed). 양수면 업데이트 가능.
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
    @DisplayName("되돌리기: 서버가 설치본보다 낮은 버전을 가리켜도 판정은 0이 아니다")
    void downgradeIsNotTreatedAsUpToDate() {
        // 관리자가 최신 Stable 표시를 풀면 목표가 낮은 버전으로 내려간다.
        // 판정 지점(UpdateManager / UpdateScheduler / VersionChecker)은 "> 0"이 아니라
        // "!= 0" 을 쓰므로, 아래 음수 결과가 업데이트 제안으로 이어진다.
        int cmp = VersionComparator.compareVersions("3.4.3-staging.202608180929", "3.5.0");
        assertTrue(cmp < 0);
        assertTrue(cmp != 0, "낮은 목표 버전도 '설치본과 다름'으로 판정돼야 되돌리기가 성립한다");

        // 같은 버전일 때만 "최신입니다" 여야 한다.
        assertEquals(0, VersionComparator.compareVersions("3.5.0", "3.5.0"));
    }
}
