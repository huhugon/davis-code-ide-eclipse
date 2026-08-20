package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.bridge.ExternalChatBridge;
import com.skax.davis.ui.chat.facade.ChatViewFacade;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle cancel button click during streaming responses.
 *
 * <p>This function has been refactored (v2.0.0) to use ChatViewFacade,
 * which encapsulates the logic for canceling the current stream.</p>
 *
 * <p>Before refactoring: 10+ lines of orchestration logic.
 * After refactoring: Single method call to facade.</p>
 *
 * @since 1.0.0
 * @see ChatViewFacade#cancelCurrentStream()
 */
public class CancelStreamFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(CancelStreamFunction.class);
	private final ChatContentView chatView;

	public CancelStreamFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		// 중단 = 대기 중인 user_question 취소 포함 (VSCode 정본 포팅) — 위젯을 닫고
		// 취소(answer=null)를 보내면 Runtime 이 취소 설명 문장으로 그래프를 재개·정리한다.
		// HIL 대기 중(활성 스트림 없음)이면 이 취소 응답이 곧 턴 정리 경로이므로 아래의
		// 취소 플래그·UI 정리는 건너뛴다 — streamCancelled 를 켜면 취소 재개 스트림의
		// 렌더까지 드롭된다. 단 interrupted 라벨은 VSCode 정본과 동일하게 중단 시점에
		// 즉시 표기한다 — 재개 렌더는 라벨 위에 이어지고 라벨은 턴 말미에 남는다.
		// 이 함수가 stop 버튼·ESC의 실제 진입점.
		if (chatView.shouldIgnoreStreamCancelForHilWait()) {
			logger.debug("stream cancel → HIL user_question 취소로 처리 (턴은 취소 재개가 정리)");
			Browser hilBrowser = getBrowser();
			if (hilBrowser != null && !hilBrowser.isDisposed()) {
				hilBrowser.execute("if (typeof davisCancelPendingUserQuestionsForStop === 'function') { davisCancelPendingUserQuestionsForStop(); }");
				String hilReqId = chatView.getChatViewFacade().getStateManager().getCurrentReqId();
				if (hilReqId != null) {
					hilBrowser.execute("markStreamInterrupted('" + hilReqId + "_ai');");
				}
			}
			return null;
		}

		// 즉시 취소 — 활성 streamId 전부 quarantine (DC-836 VS Code parity)
		chatView.setStreamCancelled(true);

		// External plugin lifecycle (spec §3.2 status='cancelled', §3.3 phase=cancelled).
		// stateManager.getCurrentReqId() 를 stream cancel 직전에 capture — 이후 clearCurrentStreamId 가
		// streamId 만 비우고 reqId 는 남기지만, ChatStateManager 동시성 보장 차원에서 즉시 capture.
		String cancelReqId = chatView.getChatViewFacade().getStateManager().getCurrentReqId();
		String partial = chatView.getChatViewFacade().getStateManager().getCurrentAiMessage().toString();
		if (cancelReqId != null) {
			ExternalChatBridge.getInstance().notifyCancelled(cancelReqId, partial);
		}

		// WebSocket 취소 메시지를 별도 스레드에서 즉시 전송 (Display 스레드 큐에 밀리지 않도록)
		new Thread(() -> {
			try {
				chatView.getChatViewFacade().sendStreamCancelImmediate();
			} catch (Exception e) {
				logger.error("Error sending stream cancel", e);
			}
		}, "StreamCancel").start();

		// UI 처리(버튼 숨기기 등)는 Display 스레드에서.
		// 본 PR의 핵심 목적이 "예외 경로에서도 입력 복구 보장"(DC-773)이므로, UI 정리 단계와
		// 입력 복구 단계를 각각 독립된 try로 감싸 cancelCurrentStreamUI 실패에도 finalize가
		// 반드시 실행되도록 한다.
		Display.getDefault().asyncExec(() -> {
			try {
				chatView.getChatViewFacade().cancelCurrentStreamUI();
			} catch (Exception e) {
				logger.error("Error updating cancel UI", e);
			}
			try {
				// 입력 상태를 즉시 복구한다. cancelCurrentStreamUI는 cancel 버튼/streamId 정리만 하고
				// 입력 활성화를 다루지 않는다. 서버 STREAM_END ACK를 기다리면 chat-input이 disabled로
				// 남아 사용자가 채팅뷰를 재오픈해야 하는 회귀를 유발한다(DC-773).
				chatView.onStreamCancelledFinalize();
			} catch (Exception e) {
				logger.error("Error finalizing cancel state", e);
			}
			try {
				// DC-952: 취소 즉시 'interrupted' 라벨 표시 (VS Code parity).
				// 기존 경로는 runtime STREAM_END 도착 시에만 markStreamInterrupted를 호출하는데,
				// cancel 후 STREAM_END가 늦거나 오지 않으면 라벨이 뜨지 않았다. markStreamInterrupted는
				// idempotent(.cc-interrupted-label 중복 가드)라 STREAM_END에서 다시 불려도 안전.
				Browser b = getBrowser();
				if (cancelReqId != null && b != null && !b.isDisposed()) {
					b.execute("markStreamInterrupted('" + cancelReqId + "_ai');");
				}
			} catch (Exception e) {
				logger.error("Error marking interrupted label", e);
			}
		});
		return null;
	}
}
