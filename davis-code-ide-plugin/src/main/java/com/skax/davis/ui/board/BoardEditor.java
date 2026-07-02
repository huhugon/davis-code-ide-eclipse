package com.skax.davis.ui.board;

import java.lang.reflect.Field;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.ProgressAdapter;
import org.eclipse.swt.browser.ProgressEvent;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.part.EditorPart;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.StringEscapeUtil;

/**
 * DC-993: 공지 게시판 에디터(에디터 영역 탭 + SWT Browser).
 *
 * <p>VS Code {@code BoardViewProvider}(에디터 탭)와 통일된 표면. Admin 배포 주소(adminBackendUrl)의
 * 공개 SPA 라우트 {@code /board} 를 내장 SWT Browser 로 로드하고, license key 원문을 board 로딩 완료
 * 후 {@code postMessage(DAVIS_LICENSE_KEY)} 로 주입한다. board 는 이 키를 저장해 이후
 * {@code X-License-Key} 헤더로 조회한다(토큰은 URL 에 넣지 않는다).
 *
 * <p>단일 탭은 {@link BoardEditorInput#equals}가 모든 입력을 동일하게 취급하므로
 * {@link org.eclipse.ui.IWorkbenchPage#openEditor}가 기존 에디터를 재사용한다(새 탭 없음).
 * {@link #openAnnouncement}가 최신 공지 URL 로 갱신한다.
 */
public class BoardEditor extends EditorPart {

	public static final String ID = "com.skax.davis.ui.board.BoardEditor";

	private static final Logger logger = LoggerFactory.getLogger(BoardEditor.class);

	private Browser browser;
	private String licenseKey;
	/** createPartControl 이전에 로드가 요청된 경우 보관했다가 위젯 준비 후 로드. */
	private String pendingUrl;
	/** 중복 로드 방지용 마지막 로드 URL. */
	private String lastLoadedUrl;

	@Override
	public void init(IEditorSite site, IEditorInput input) throws PartInitException {
		setSite(site);
		setInput(input);
		if (input instanceof BoardEditorInput) {
			BoardEditorInput bi = (BoardEditorInput) input;
			this.licenseKey = bi.getLicenseKey();
			this.pendingUrl = bi.getBoardUrl();
		}
	}

	@Override
	public void createPartControl(Composite parent) {
		parent.setLayout(new FillLayout());
		this.browser = createBoardBrowser(parent);

		// board 로딩 완료 시 license key 를 postMessage 로 주입한다.
		this.browser.addProgressListener(new ProgressAdapter() {
			@Override
			public void completed(ProgressEvent event) {
				injectLicenseKeyWithRetries();
			}
		});

		if (this.pendingUrl != null) {
			loadUrl(this.pendingUrl);
			this.pendingUrl = null;
		}
	}

	@Override
	public void setFocus() {
		if (this.browser != null && !this.browser.isDisposed()) {
			this.browser.setFocus();
		}
	}

	/**
	 * 최신 공지로 board 를 갱신한다(에디터 재사용 시 호출). UI 스레드에서 호출한다.
	 *
	 * @param boardUrl    정규화된 board URL(호출부에서 {@code /api} 정규화 완료)
	 * @param licenseKey  라이선스 키 원문(비어 있으면 주입 생략)
	 */
	public void openAnnouncement(String boardUrl, String licenseKey) {
		if (boardUrl == null || boardUrl.trim().isEmpty()) {
			return;
		}
		this.licenseKey = licenseKey;
		if (this.browser != null && !this.browser.isDisposed()) {
			if (!boardUrl.equals(this.lastLoadedUrl)) {
				loadUrl(boardUrl);
			}
		} else {
			// 위젯 준비 전 → 보관 후 createPartControl 에서 로드.
			this.pendingUrl = boardUrl;
		}
	}

	private void loadUrl(String url) {
		this.lastLoadedUrl = url;
		this.browser.setUrl(url);
	}

	/**
	 * board 페이지 컨텍스트에서 self-postMessage 로 license key 를 전달한다.
	 * board 의 message 리스너는 SPA 마운트 시 등록되므로 load 완료와 미세하게 어긋날 수 있어
	 * 즉시 + 300ms + 1000ms 로 재전송한다(VS Code load/+300/+1000 대응).
	 *
	 * <p>targetOrigin 은 board 페이지 자신의 {@code window.location.origin} 으로 지정한다. board 의
	 * origin 허용목록({@code origin === window.location.origin})을 그대로 통과한다.
	 */
	private void injectLicenseKeyWithRetries() {
		if (this.licenseKey == null || this.licenseKey.isEmpty()) {
			// 라이선스 키 미설정: 주입 생략(board 는 미인증 화면을 보여준다).
			return;
		}
		sendKey();
		scheduleResend(300);
		scheduleResend(1000);
	}

	private void scheduleResend(int delayMs) {
		if (this.browser == null || this.browser.isDisposed()) {
			return;
		}
		this.browser.getDisplay().timerExec(delayMs, this::sendKey);
	}

	private void sendKey() {
		if (this.browser == null || this.browser.isDisposed()) {
			return;
		}
		String key = this.licenseKey;
		if (key == null || key.isEmpty()) {
			return;
		}
		String js = "try{window.postMessage({type:'DAVIS_LICENSE_KEY',licenseKey:'"
				+ StringEscapeUtil.escapeJavaScript(key)
				+ "'}, window.location.origin);}catch(e){}";
		try {
			this.browser.execute(js);
		} catch (Exception e) {
			logger.debug("board license key inject failed: {}", e.getMessage());
		}
	}

	/**
	 * Windows 에서 Edge WebView2 를 우선 사용한다(board SPA 는 최신 브라우저 필요). Edge 미설치 시
	 * 기본 브라우저로 폴백. ChatContentView.createBrowser 와 동일 전략.
	 */
	private Browser createBoardBrowser(Composite parent) {
		String osName = System.getProperty("os.name");
		boolean isWindows = osName != null && osName.toLowerCase().contains("win");
		if (isWindows) {
			try {
				Field edgeField = SWT.class.getField("EDGE");
				int edgeStyle = edgeField.getInt(null);
				try {
					return new Browser(parent, edgeStyle);
				} catch (Exception e) {
					logger.debug("Edge WebView2 not available for board, falling back to default: {}", e.getMessage());
				}
			} catch (NoSuchFieldException e) {
				logger.debug("SWT.EDGE not available in this Eclipse version");
			} catch (Exception e) {
				logger.debug("Failed to check Edge support for board: {}", e.getMessage());
			}
		}
		return new Browser(parent, SWT.NONE);
	}

	// ===== EditorPart no-op (읽기 전용 브라우저 뷰, 저장 개념 없음) =====

	@Override
	public void doSave(IProgressMonitor monitor) {
		// no-op
	}

	@Override
	public void doSaveAs() {
		// no-op
	}

	@Override
	public boolean isDirty() {
		return false;
	}

	@Override
	public boolean isSaveAsAllowed() {
		return false;
	}
}
