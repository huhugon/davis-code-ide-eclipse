package com.skax.davis.ui.chat.view;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.util.DevelopmentMode;

/**
 * ChatView HTML 템플릿 로더
 * - HTML/CSS/JS 파일을 읽어서 병합
 * - 개발/운영 모드에 따라 캐싱 전략 적용
 */
public class ChatViewHtmlLoader {

	private static final Logger logger = LoggerFactory.getLogger(ChatViewHtmlLoader.class);

	/**
	 * 강제 리로드 플래그 (개발/디버깅용)
	 * - true: 운영 모드에서도 매번 HTML 템플릿 재로드
	 * - false: 운영 모드에서 캐시 사용
	 */
	private static final boolean FORCE_RELOAD_HTML = false;

	/**
	 * 캐시된 HTML 템플릿 (운영 모드에서만 사용)
	 */
	private static String cachedHtmlTemplate = null;
	private static String cachedHtmlLightTemplate = null;

	/**
	 * 캐싱이 초기화되었는지 여부
	 */
	private static boolean cacheInitialized = false;

	/**
	 * HTML 템플릿 가져오기
	 * - 운영 모드: 캐시 사용
	 * - 개발 모드 또는 강제 리로드: 매번 새로 로드
	 */
	public static String getHtmlTemplate() {
		
		boolean isDarkMode = DavisPreferenceUtil.isDarkTheme();		
		
		if (shouldUseCachedTemplate()) {
			if (cachedHtmlTemplate == null) {
				// 첫 호출 시 캐시 생성
				logger.debug("First access in production mode: Creating cache");
				cachedHtmlTemplate = loadHtmlTemplate(true);
			} else {
				logger.debug("Using cached HTML template (production mode)");
			}
			
			if (cachedHtmlLightTemplate == null) {
				// 첫 호출 시 캐시 생성
				logger.debug("First access in production mode: Creating cache");
				cachedHtmlLightTemplate = loadHtmlTemplate(false);
			} else {
				logger.debug("Using cached HTML template (production mode)");
			}
			
			return (isDarkMode)?cachedHtmlTemplate:cachedHtmlLightTemplate;
		} else {
			
			logger.debug("Loading HTML template (development mode or force reload)");
			return loadHtmlTemplate(isDarkMode);
		}
	}

	/**
	 * 플러그인 시작 시 호출되어 캐시를 미리 초기화
	 * (운영 모드에서만 실행)
	 */
	public static void initializeCache() {
		if (cacheInitialized) {
			logger.debug("Cache already initialized, skipping");
			return;
		}

		if (shouldUseCachedTemplate()) {
			logger.debug("Production mode: Pre-loading HTML template for ChatView");
			try {
				cachedHtmlTemplate = loadHtmlTemplate(true);
				cachedHtmlLightTemplate = loadHtmlTemplate(false);
				logger.debug("HTML template cached successfully (dark size: {} chars)", cachedHtmlTemplate.length());
				logger.debug("HTML template cached successfully (light size: {} chars)", cachedHtmlLightTemplate.length());
				cacheInitialized = true;
			} catch (Exception e) {
				logger.error("Failed to cache HTML template, will load on demand", e);
				cachedHtmlTemplate = null;
				cachedHtmlLightTemplate = null;
			}
		} else {
			if (DevelopmentMode.getInstance().isInDevelopmentMode()) {
				logger.debug("Development mode: HTML template will be loaded on each ChatView creation");
			} else if (FORCE_RELOAD_HTML) {
				logger.debug("Force reload enabled: HTML template will be loaded on each ChatView creation");
			}
			cacheInitialized = true;
		}
	}

	/**
	 * 캐시 클리어 (테스트 또는 디버깅용)
	 */
	public static void clearCache() {
		logger.debug("Clearing HTML template cache");
		cachedHtmlTemplate = null;
		cachedHtmlLightTemplate = null;
		cacheInitialized = false;
	}

	/**
	 * 캐시된 템플릿을 사용할지 여부 확인
	 */
	private static boolean shouldUseCachedTemplate() {
		return !DevelopmentMode.getInstance().isInDevelopmentMode() && !FORCE_RELOAD_HTML;
	}

	/**
	 * HTML 템플릿을 로드하고 CSS/JS를 병합하여 반환
	 * Phase 1+2: 병렬 파일 읽기로 최적화
	 */
	private static String loadHtmlTemplate(boolean isDarkMode) {
		
		long startTime = System.currentTimeMillis();
		logger.debug("Loading HTML template with CSS/JS merge (parallel mode)...");

		try {
			// Phase 2: 병렬로 파일 읽기
			CompletableFuture<String> htmlFuture = CompletableFuture.supplyAsync(() -> loadResourceFile("web/html/chatview.html"));
			CompletableFuture<String> cssFuture = CompletableFuture.supplyAsync(() -> (isDarkMode)?getCssContent():getLightCssContent());
			CompletableFuture<String> jsFuture = CompletableFuture.supplyAsync(() -> getJsContent());

			// 모든 파일 로딩 대기
			String htmlTemplate = htmlFuture.join();
			String cssContent = cssFuture.join();
			String jsContent = jsFuture.join();

			// 문자열 병합
			String result = htmlTemplate
				.replace("${css}", cssContent)
				.replace("${js}", jsContent);

			long elapsed = System.currentTimeMillis() - startTime;
			logger.debug("HTML template loaded successfully (size: {} chars, time: {}ms, parallel)",
					result.length(), elapsed);
			return result;

		} catch (Exception e) {
			logger.error("Failed to load HTML template", e);
			return "<html><body><h1>Error loading chat view</h1><p>" + e.getMessage() + "</p></body></html>";
		}
	}

	private static String getCssContent() {
		String highlightCss = loadResourceFile("web/css/highlight-github-9.18.5.css");
		String baseCss = loadResourceFile("web/css/chatview.base.css");
		String customCss = loadResourceFile("web/css/chatview.css");
		String davisProgressCss = loadResourceFile("web/css/styles.css");
		// 주입 순서: highlight → base(테마 무관 공유) → 테마 → davis-progress.
		// base를 테마보다 앞에 둬서 테마 파일이 base를 덮을 수 있게 한다.
		return highlightCss + "\n" + baseCss + "\n" + customCss + "\n" + davisProgressCss;
	}

	private static String getLightCssContent() {
		String highlightCss = loadResourceFile("web/css/highlight-github-light-9.18.5.css");
		String baseCss = loadResourceFile("web/css/chatview.base.css");
		String customCss = loadResourceFile("web/css/chatview.light.css");
		String davisProgressCss = loadResourceFile("web/css/styles.css");
		return highlightCss + "\n" + baseCss + "\n" + customCss + "\n" + davisProgressCss;
	}

	private static String getJsContent() {
		String highlightJs = loadResourceFile("web/js/highlight-9.18.5.min.js");
		String morphdomJs = loadResourceFile("web/js/morphdom.min.js");
		// davis-progress IIFE는 chatview.js의 mountDavisProgress 가 호출하므로 customJs 앞에 주입.
		// (chatview.html의 외부 <script src="js/davis-progress.iife.js">는 bundleresource:// 상대 경로
		// 미작동으로 무시되므로 inline 주입이 필요.)
		String davisProgressIife = loadResourceFile("web/js/davis-progress.iife.js");
		// axgentic-jobs 공통 로직 IIFE(전역 AxgenticJobs) — 백그라운드 잡 패널의 리듀서·뷰모델.
		// chatview.js 의 davisHandleJobMessage/renderLoopPanel 이 쓰므로 customJs 앞에 주입.
		String axgenticJobsIife = loadResourceFile("web/js/axgentic-jobs.iife.js");
		String customJs = loadResourceFile("web/js/chatview.js");
		// DC-822 턴 인터리빙 렌더링(텍스트 segment + 도구 그룹) 함수 묶음(chatview.js 에서 분리).
		// 한 <script> 로 이어붙여 같은 전역 스코프에서 동작하므로 chatview.js 와 함수/전역 var 를 공유한다.
		String renderJs = loadResourceFile("web/js/chatview.render.js");
		return highlightJs + "\n" + morphdomJs + "\n" + davisProgressIife + "\n" + axgenticJobsIife + "\n" + customJs + "\n" + renderJs;
	}

	/**
	 * 리소스 파일을 로드
	 * Phase 1: readAllBytes()로 최적화 (BufferedReader 제거)
	 */
	private static String loadResourceFile(String filename) {
		try (InputStream is = DavisCodeUI.getDefault().getClass()
				.getClassLoader().getResourceAsStream(filename)) {

			if (is == null) {
				logger.error("Resource not found: " + filename);
				return "";
			}

			// Phase 1: 한 번에 모든 바이트 읽기 (15-20% 성능 향상)
			byte[] bytes = is.readAllBytes();
			String content = new String(bytes, StandardCharsets.UTF_8);

			// 선두 UTF-8 BOM(U+FEFF) 제거. 여러 CSS/JS 리소스를 하나의 문자열로
			// 이어붙여 주입하므로, BOM 이 스트림 중간에 남으면 바로 뒤 CSS 규칙(:root 등)
			// 셀렉터가 무효화되어 디자인 토큰 블록 전체가 드롭된다.
			if (!content.isEmpty() && content.charAt(0) == '\uFEFF') {
				content = content.substring(1);
			}
			return content;

		} catch (Exception e) {
			logger.error("Failed to load resource: " + filename, e);
			return "";
		}
	}
}
