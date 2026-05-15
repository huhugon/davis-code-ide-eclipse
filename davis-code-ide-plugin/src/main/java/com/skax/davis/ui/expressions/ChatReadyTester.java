package com.skax.davis.ui.expressions;

import org.eclipse.core.expressions.PropertyTester;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.chat.view.ChatView;

/**
 * 외부 IDE 플러그인이 davis-code 채팅 진입점 사용 가능 여부를 검사하는 propertyTester.
 *
 * <p>외부 플러그인은 namespace {@code com.skax.davis.ui} 의 property
 * {@code isChatReady} 로 메뉴 활성·비활성 표현 등에 사용한다.</p>
 *
 * <p>준비 완료 조건:</p>
 * <ol>
 *   <li>워크벤치가 활성화되어 있다</li>
 *   <li>ChatView 가 표시 중이다</li>
 *   <li>활성 ChatContentView 가 WebSocket 으로 Runtime 에 연결되어 있다</li>
 * </ol>
 *
 * <p>davis-code 미설치 시에는 본 클래스가 로드되지 않으므로 (Require-Bundle 강결합 회피),
 * 외부 플러그인은 cmd.isDefined() 로 graceful skip 후 본 tester 결과를 사용한다.</p>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §4.1, §7</p>
 *
 * @since 3.2.0
 */
public class ChatReadyTester extends PropertyTester {

	private static final String IS_CHAT_READY_PROP = "isChatReady";

	public ChatReadyTester() {
	}

	@Override
	public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
		if (!IS_CHAT_READY_PROP.equals(property)) {
			return false;
		}
		boolean ready = isChatReady();
		if (expectedValue == null) {
			return ready;
		}
		return Boolean.valueOf(ready).equals(expectedValue);
	}

	private boolean isChatReady() {
		try {
			if (!PlatformUI.isWorkbenchRunning()) {
				return false;
			}
			IWorkbench workbench = PlatformUI.getWorkbench();
			IWorkbenchWindow window = workbench.getActiveWorkbenchWindow();
			if (window == null) {
				return false;
			}
			IWorkbenchPage page = window.getActivePage();
			if (page == null) {
				return false;
			}
			IViewPart viewPart = page.findView(ChatView.ID);
			if (!(viewPart instanceof ChatView)) {
				return false;
			}
			ChatContentView contentView = ((ChatView) viewPart).getActiveContentView();
			if (contentView == null) {
				return false;
			}
			return contentView.isWebSocketConnected();
		} catch (Exception ignored) {
			return false;
		}
	}
}
