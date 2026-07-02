package com.skax.davis.ui.chat.view.function;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import org.eclipse.core.runtime.Platform;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.ui.board.BoardEditor;
import com.skax.davis.ui.board.BoardEditorInput;
import com.skax.davis.ui.board.LoopbackBoardProxy;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * DC-993: JS → Java. 공지 배너 클릭 시 게시판을 에디터 영역 탭({@link BoardEditor})으로 연다.
 *
 * <p>호출: {@code davisOpenBoard(announcementId)}. {@link IWorkbenchPage#openEditor}로 게시판 탭을
 * 연다. {@link BoardEditorInput}의 equals 가 모든 입력을 동일 취급하므로 이미 열려 있으면 기존 탭을
 * 재사용하고, {@link BoardEditor#openAnnouncement}로 최신 공지 URL 로 갱신한다.
 *
 * <p>반환: 게시판을 실제로 열었으면 {@code true}, adminBackendUrl 미설정(standalone)·URL 무효·열기
 * 실패면 {@code false}. JS 는 이 반환값으로 board(true) vs 모달 fallback(false)을 분기한다. 가용
 * 여부를 <b>클릭 시점에</b> 판정하므로, 뷰 init 이후 adminBackendUrl 이 설정돼도 stale 없이 반영된다.
 */
public class OpenBoardFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(OpenBoardFunction.class);

	public OpenBoardFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		String adminUrl = DavisPreferenceUtil.getAdminBackendUrl();
		if (adminUrl == null || adminUrl.trim().isEmpty()) {
			logger.debug("davisOpenBoard: adminBackendUrl not configured → modal fallback");
			return Boolean.FALSE;
		}

		String announcementId = (arguments != null && arguments.length > 0 && arguments[0] instanceof String)
				? (String) arguments[0]
				: null;

		String adminOrigin = normalizeAdminOrigin(adminUrl);
		if (adminOrigin == null) {
			logger.warn("davisOpenBoard: invalid adminBackendUrl={} → modal fallback", adminUrl);
			return Boolean.FALSE;
		}

		// macOS: SWT Browser(WKWebView)의 ATS 가 http 직접 로드를 차단하므로 loopback 프록시로 우회한다.
		// https 는 ATS 대상이 아니고, Windows/Linux 는 ATS 자체가 없으므로 그 경우엔 Admin origin 을
		// 그대로 로드한다(프록시 미기동 — 불필요한 우회·loopback http 오리진 다운그레이드 방지).
		String boardOrigin = adminOrigin;
		if (Platform.OS_MACOSX.equals(Platform.getOS()) && adminOrigin.startsWith("http://")) {
			try {
				LoopbackBoardProxy proxy = LoopbackBoardProxy.getInstance();
				proxy.ensureStarted(adminOrigin);
				String proxyBase = proxy.baseUrl();
				if (proxyBase != null) {
					boardOrigin = proxyBase;
				}
			} catch (Exception e) {
				// 프록시 기동 실패 시 직접 로드로 폴백(ATS 에 막힐 수 있음). 열기 자체는 계속 시도.
				logger.warn("davisOpenBoard: loopback board proxy start failed, loading admin origin directly: {}",
						e.getMessage());
			}
		}

		String boardUrl = buildBoardUrl(boardOrigin, announcementId);
		String licenseKey = DavisPreferenceUtil.getLicenseKey();

		try {
			IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
			if (window == null) {
				logger.warn("davisOpenBoard: no active workbench window → modal fallback");
				return Boolean.FALSE;
			}
			IWorkbenchPage page = window.getActivePage();
			if (page == null) {
				logger.warn("davisOpenBoard: no active workbench page → modal fallback");
				return Boolean.FALSE;
			}
			// openEditor 는 동일 IEditorInput(equals) 이면 기존 에디터를 재사용·활성화한다(단일 탭).
			BoardEditorInput input = new BoardEditorInput(boardUrl, licenseKey);
			IEditorPart editor = page.openEditor(input, BoardEditor.ID);
			if (editor instanceof BoardEditor) {
				((BoardEditor) editor).openAnnouncement(boardUrl, licenseKey);
			}
			return Boolean.TRUE;
		} catch (Exception e) {
			logger.error("davisOpenBoard failed to open board editor → modal fallback", e);
			return Boolean.FALSE;
		}
	}

	/**
	 * adminBackendUrl → origin 으로 정규화한다.
	 * VS Code {@code .replace(/\/+$/,'').replace(/\/api$/,'')} 와 동치: 끝의 슬래시/{@code /api} 를
	 * 벗겨 origin({@code scheme://host[:port]})을 얻는다. 무효/빈 값이면 {@code null}.
	 */
	private static String normalizeAdminOrigin(String adminBackendUrl) {
		if (adminBackendUrl == null || adminBackendUrl.trim().isEmpty()) {
			return null;
		}
		String base = adminBackendUrl.trim().replaceAll("/+$", "");
		if (base.endsWith("/api")) {
			base = base.substring(0, base.length() - "/api".length());
		}
		return base.isEmpty() ? null : base;
	}

	/**
	 * 정규화된 origin 에 board 라우트({@code /board?id=})를 붙인다. origin 은 Admin origin 또는
	 * (macOS 우회 시) loopback 프록시 base({@code http://127.0.0.1:{port}}) 둘 다 가능하다.
	 */
	private static String buildBoardUrl(String origin, String announcementId) {
		String id = announcementId != null ? announcementId.trim() : "";
		if (!id.isEmpty()) {
			return origin + "/board?id=" + URLEncoder.encode(id, StandardCharsets.UTF_8);
		}
		return origin + "/board";
	}
}
