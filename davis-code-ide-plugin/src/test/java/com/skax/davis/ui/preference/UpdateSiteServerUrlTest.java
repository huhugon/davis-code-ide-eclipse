package com.skax.davis.ui.preference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

class UpdateSiteServerUrlTest {

    private static final String STAGING_SITE = "http://54.116.18.222/eclipse-update-site";
    private static final String STAGING_API = "http://54.116.18.222/api";
    private static final String DEV_SITE = "http://43.202.185.194/eclipse-update-site/";
    private static final String DEV_API = "http://43.202.185.194/api";
    private static final String ECLIPSE_RELEASE_SITE = "https://download.eclipse.org/releases/2023-12";

    private static String api(String site) {
        return UpdateSiteServerUrl.toApiUrl(URI.create(site));
    }

    private static List<URI> sites(String... sites) {
        return Arrays.stream(sites).map(URI::create).collect(Collectors.toList());
    }

    // --- 업데이트 사이트 주소 → 서버 주소 ---

    @Test
    void httpSiteWithoutTrailingSlash_becomesHostApi() {
        assertEquals(STAGING_API, api(STAGING_SITE));
    }

    @Test
    void trailingSlash_becomesHostApi() {
        assertEquals(DEV_API, api(DEV_SITE));
    }

    @Test
    void versionSubPath_becomesHostApi() {
        assertEquals(STAGING_API, api("http://54.116.18.222/eclipse-update-site/3.6.0.staging.20261001/"));
    }

    @Test
    void httpsWithPort_keepsSchemeAndPort() {
        assertEquals("https://axg.example.com:8443/api", api("https://axg.example.com:8443/eclipse-update-site"));
        assertEquals("http://10.0.0.5:8080/api", api("http://10.0.0.5:8080/eclipse-update-site/"));
    }

    @Test
    void ipv6Host_keepsBrackets() {
        assertEquals("http://[2001:db8::1]:8443/api", api("http://[2001:db8::1]:8443/eclipse-update-site"));
    }

    @Test
    void explicitDefaultPort_isDropped() {
        assertEquals(STAGING_API, api("http://54.116.18.222:80/eclipse-update-site"));
        assertEquals("https://axg.example.com/api", api("https://axg.example.com:443/eclipse-update-site"));
    }

    @Test
    void userInfoQueryAndCase_areNormalized() {
        assertEquals("https://axg.example.com/api", api("HTTPS://user:pw@AXG.Example.com/eclipse-update-site/?x=1#f"));
    }

    @Test
    void localFolderOrArchive_isNotUsed() {
        assertNull(api("file:/Users/me/axgentic/eclipse-update-site/"));
        assertNull(api("jar:file:/Users/me/axgentic-update-site.zip!/"));
        assertNull(api("jar:http://54.116.18.222/eclipse-update-site/site.zip!/"));
    }

    @Test
    void otherPaths_areNotUsed() {
        assertNull(api(ECLIPSE_RELEASE_SITE));
        assertNull(api("http://54.116.18.222/"));
        assertNull(api("http://54.116.18.222/eclipse-update-site-old/"));
        // 앞에 다른 경로가 붙은 배포는 /api 위치를 알 수 없다
        assertNull(api("http://54.116.18.222/axgentic/eclipse-update-site/"));
    }

    @Test
    void nullOrSchemeless_isNotUsed() {
        assertNull(UpdateSiteServerUrl.toApiUrl(null));
        assertNull(api("/eclipse-update-site"));
    }

    // --- 후보 고르기·채울지 판정 ---

    @Test
    void singleCandidate_isFilled() {
        assertEquals(STAGING_API, UpdateSiteServerUrl.autofillValue("", sites(ECLIPSE_RELEASE_SITE, STAGING_SITE)));
    }

    @Test
    void sameServerSites_countAsOneCandidate() {
        String url = UpdateSiteServerUrl.autofillValue(null,
                sites(STAGING_SITE, "http://54.116.18.222/eclipse-update-site/3.6.0.staging.20261001/"));
        assertEquals(STAGING_API, url);
    }

    @Test
    void differentServers_areNotFilled() {
        // p2 는 등록 순서도, 설치에 쓴 사이트도 알려 주지 않는다 — 어느 서버인지 고르지 않는다
        assertNull(UpdateSiteServerUrl.autofillValue("", sites(STAGING_SITE, DEV_SITE)));
    }

    @Test
    void noCandidate_isNotFilled() {
        assertNull(UpdateSiteServerUrl.autofillValue("", Collections.emptyList()));
        assertNull(UpdateSiteServerUrl.autofillValue("",
                sites(ECLIPSE_RELEASE_SITE, "file:/Users/me/axgentic/eclipse-update-site/")));
    }

    @Test
    void existingServerUrl_isNotOverwritten() {
        assertNull(UpdateSiteServerUrl.autofillValue(DEV_API, sites(STAGING_SITE)));
    }

    @Test
    void blankServerUrl_isFilled() {
        assertEquals(STAGING_API, UpdateSiteServerUrl.autofillValue("  ", sites(STAGING_SITE)));
    }
}
