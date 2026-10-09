package com.skax.davis.ui.preference;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 플러그인을 설치한 업데이트 사이트 주소로 서버 주소(Admin Backend URL)를 정한다.
 *
 * <p>관리 서버는 업데이트 사이트를 같은 호스트의 {@code /eclipse-update-site/} 경로로 제공하고 API 는 같은 호스트의
 * {@code /api} 에 둔다(infra nginx 구성). 그래서 {@code http(s)://<host>[:port]/eclipse-update-site...} 를
 * {@code http(s)://<host>[:port]/api} 로 바꾼다. 경로가 {@code /eclipse-update-site} 로 시작할 때만 인정한다 — 앞에
 * 다른 경로가 붙은 배포는 API 위치를 알 수 없어 채우지 않는다.</p>
 *
 * <p>p2 의 등록 사이트 목록은 순서를 보장하지 않고, 어느 사이트에서 설치했는지도 기록하지 않는다. 그래서 서로 다른 서버
 * 후보가 둘 이상이면(dev·staging 사이트를 함께 등록한 경우 등) 고르지 않고 채우지 않는다. 다른 서버를 채우면 라이선스
 * 인증이 그 서버로 가므로, 비워 두고 사용자가 직접 넣게 하는 편이 안전하다. 같은 서버의 사이트 여러 개(버전별 하위 경로
 * 등)는 한 후보로 본다.</p>
 *
 * <p>Eclipse 플랫폼에 의존하지 않는 순수 판정이다. p2 조회와 저장은 {@link UpdateSiteServerUrlAutofill} 이 한다.</p>
 */
public final class UpdateSiteServerUrl {

	static final String UPDATE_SITE_PATH = "/eclipse-update-site";
	private static final String API_PATH = "/api";
	private static final int HTTP_DEFAULT_PORT = 80;
	private static final int HTTPS_DEFAULT_PORT = 443;

	private UpdateSiteServerUrl() {
	}

	/**
	 * 채울 서버 주소를 정한다.
	 *
	 * @param currentUrl 저장소의 현재 서버 주소
	 * @param knownSites p2 에 등록된 사이트 주소들
	 * @return 채울 주소. 서버 주소가 이미 있거나 서버 후보가 정확히 하나가 아니면 null
	 */
	public static String autofillValue(String currentUrl, Collection<URI> knownSites) {
		if (currentUrl != null && !currentUrl.isBlank()) {
			return null;
		}
		Set<String> candidates = new LinkedHashSet<>();
		for (URI site : knownSites) {
			String apiUrl = toApiUrl(site);
			if (apiUrl != null) {
				candidates.add(apiUrl);
			}
		}
		return candidates.size() == 1 ? candidates.iterator().next() : null;
	}

	/**
	 * 업데이트 사이트 주소를 서버 API 주소로 바꾼다. 사용자 정보·쿼리는 버리고 기본 포트는 생략한다.
	 *
	 * @return {@code <scheme>://<host>[:port]/api}. http(s) 업데이트 사이트가 아니면(file:·jar: 로 설치한 로컬 폴더·압축
	 *         파일 포함) null
	 */
	static String toApiUrl(URI site) {
		if (site == null || site.getScheme() == null) {
			return null;
		}
		String scheme = site.getScheme().toLowerCase(Locale.ROOT);
		boolean isHttp = "http".equals(scheme);
		if (!isHttp && !"https".equals(scheme)) {
			return null;
		}
		String host = site.getHost();
		String path = site.getPath();
		if (host == null || path == null) {
			return null;
		}
		if (!path.equals(UPDATE_SITE_PATH) && !path.startsWith(UPDATE_SITE_PATH + "/")) {
			return null;
		}
		int port = site.getPort();
		boolean isDefaultPort = port == -1 || port == (isHttp ? HTTP_DEFAULT_PORT : HTTPS_DEFAULT_PORT);
		try {
			// URI 생성자가 IPv6 주소에 대괄호를 다시 붙인다(getHost 는 대괄호를 뗀 값을 준다)
			return new URI(scheme, null, host.toLowerCase(Locale.ROOT), isDefaultPort ? -1 : port, API_PATH, null, null)
					.toString();
		} catch (URISyntaxException e) {
			return null;
		}
	}
}
