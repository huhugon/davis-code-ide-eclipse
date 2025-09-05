package com.skax.davis.ui.view.chat;

import org.eclipse.jdt.annotation.Nullable;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.part.ViewPart;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.listener.AuthStatusListener;
import com.skax.davis.ui.listener.ChatEventListener;
import com.skax.davis.ui.listener.MessageSendListener;
import com.skax.davis.ui.protocol.ChatResponse;
import com.skax.davis.ui.service.AuthStatus;
import com.skax.davis.ui.service.ChatServiceManager;
import com.skax.davis.ui.service.ChatWebSocketManager;
import com.skax.davis.ui.util.SwtUtils;
import com.skax.davis.ui.view.chat.component.ActionBar;
import com.skax.davis.ui.view.chat.component.ChatContentViewer;
import com.skax.davis.ui.view.chat.component.TopBanner;


public class ChatView extends ViewPart implements AuthStatusListener, MessageSendListener, ChatEventListener {

	public static final String ID = "com.skax.davis.ui.view.chat.ChatView";

	private Composite parent = null;
	private Composite loadingViewer = null;
	private Composite welcomeViewer = null;
	private ChatContentViewer chatContentViewer = null;

	//agent mode viewer
	private TopBanner topBanner = null;
	private Composite contentWrapper = null;
	private ActionBar actionBar = null;
	private Composite agentModeViewer = null;	// in contentWrapper
	
	private ChatServiceManager chatServiceManager = null;
	private ChatWebSocketManager websocketManager = null;
	
	// TODO 임시 테스트 필드
	private String turnId = null;
	
	private static final Logger logger = LoggerFactory.getLogger(ChatView.class);
	
	@Override
	public void createPartControl(Composite parent) {
		logger.debug("ChatView createPartControl..");
		
		this.parent = parent;
		
		GridLayout layout = new GridLayout(1, true);
		layout.verticalSpacing = 0;
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		layout.marginBottom = 10;
		parent.setLayout(layout);
		parent.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		parent.setData("org.eclipse.e4.ui.css.id", "chat-container");
		
		this.chatServiceManager = DavisCodeUI.getPlugin().getChatServiceManager();
		this.websocketManager = DavisCodeUI.getPlugin().getWebsocketManager();
		
		if (this.chatServiceManager == null) {
			this.createLoadingPage();
			this.parent.requestLayout();
		} else {
			this.chatServiceManager.getAuthService().addListener(this);
			this.websocketManager.addListener(this);
			this.websocketManager.connect();

			this.buildView(this.chatServiceManager.getAuthService().getAuthStatus());
		}
	}

	private void buildView(AuthStatus status) {
		logger.debug("ChatView buildViewFor:" + status);
		
		if (this.chatServiceManager == null) return;
		
		switch (status) {
			case LOADING -> this.createLoadingPage();
			case NOT_SIGNED_IN -> this.createWelcomePage();
			case OK -> this.createChatPage();
		}

		this.refreshActionBarTextViewerAndButtons();
		this.parent.requestLayout();
		this.setFocus();
	}

	private void createLoadingPage() {
		this.clearChatView(this.parent);
		this.loadingViewer = new LoadingViewer(this.parent, SWT.NONE);
		this.loadingViewer.requestLayout();
	}

	private void createWelcomePage() {
		this.clearChatView(this.parent);
		this.welcomeViewer = new WelcomeViewer(this.parent, SWT.NONE);
		this.welcomeViewer.requestLayout();
	}

	private void createChatPage() {
		this.clearChatView(this.parent);
		this.createAgentModeView();
	}

	private void createConversationPage() {
		this.clearChatView(this.contentWrapper);
		this.chatContentViewer = new ChatContentViewer(this.contentWrapper, SWT.NONE, this.chatServiceManager);
		this.chatContentViewer.requestLayout();
	}

	private void createAgentModeView() {
		this.topBanner = new TopBanner(this.parent, SWT.NONE);
		this.createOrReuseContentWrapper();
		this.createAgentModePage();
		this.createActionBar();
	}

	private void createOrReuseContentWrapper() {
		if (this.contentWrapper != null && !this.contentWrapper.isDisposed()) {
			this.topBanner.moveAbove(this.contentWrapper);
		} else {
			this.createNewContentWrapper();
		}
	}

	private void createNewContentWrapper() {
		this.contentWrapper = new Composite(this.parent, SWT.NONE);
		GridLayout layout = new GridLayout(1, true);
		layout.marginWidth = 0;
		layout.marginRight = 10;
		layout.marginHeight = 0;
		layout.marginBottom = 10;
		layout.verticalSpacing = 0;
		this.contentWrapper.setLayout(layout);
		this.contentWrapper.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		this.contentWrapper.setData("org.eclipse.e4.ui.css.id", "chat-content-wrapper");
	}

	private void createActionBar() {
		this.actionBar = new ActionBar(this.parent, SWT.NONE);
		this.actionBar.addListener(this);
//		this.topBanner.registerNewConversationListener(this.actionBar);
	}

	private void createAgentModePage() {
		this.agentModeViewer = new AgentModeViewer(this.contentWrapper, SWT.NONE);
		this.agentModeViewer.requestLayout();
	}

	private void refreshActionBarTextViewerAndButtons() {
		if (actionBar == null || actionBar.isDisposed()) {
			return;
		}
		
		this.actionBar.refreshChatInputTextViewer();
		this.actionBar.updateButtonsLayout();
	}

	private void clearChatView(Composite composite) {
		this.disposeChildren(composite);
		
		if (this.loadingViewer != null) {
			this.loadingViewer.dispose();
			this.loadingViewer = null;
		}

		if (this.welcomeViewer != null) {
			this.welcomeViewer.dispose();
			this.welcomeViewer = null;
		}

		if (this.agentModeViewer != null) {
			this.agentModeViewer.dispose();
			this.agentModeViewer = null;
		}
	}

	private void disposeChildren(Composite composite) {
		if (composite != null && !composite.isDisposed()) {
			Control[] children = composite.getChildren();

			for (int i = 0; i < children.length; i++) {
				Control child = children[i];
				child.dispose();
			}
		}
	}

	private void disposeComposite(@Nullable Composite composite) {
		if (composite != null && !composite.isDisposed()) {
			composite.dispose();
		}
	}

	@Override
	public void dispose() {
		logger.debug("ChatView dispose..");
		
		this.chatServiceManager.getAuthService().removeListener(this);
		this.websocketManager.removeListener(this);
		
		if (this.actionBar != null) {
			this.actionBar.removeListener(this);
		}
		
		this.disposeComposite(this.topBanner);
		this.disposeComposite(this.actionBar);

		this.disposeComposite(this.loadingViewer);
		this.disposeComposite(this.welcomeViewer);
		this.disposeComposite(this.agentModeViewer);
		
		super.dispose();
	}

	@Override
	public void setFocus() {
		if (this.actionBar != null) {
			this.actionBar.setFocusToInputTextViewer();
		}
	}

	@Override
	public void onAuthStatus(AuthStatus status) {
		this.buildView(status);
	}

	@Override
	public void onMessageSend(String turnId, String message) {
		if (chatContentViewer == null || chatContentViewer.isDisposed()) {
			this.createConversationPage();
		}
		
		this.websocketManager.sendMessage(message);
		this.chatContentViewer.startNewTurn(turnId, message);
		
		// TODO 임시 테스트 필드
		this.turnId = turnId;
	}
	
	@Override
	public void onMessageCancel() {
		// none
	}
	
	@Override
	public void onMessageReceived(ChatResponse chatResponse) {
		if (this.actionBar == null || this.actionBar.isSendButton()) {
			return;
		}
		
		if (this.chatContentViewer == null || chatContentViewer.isDisposed()) {
			return;
		}
		
		// TODO this.turnId -> value.getTurnId 로 변경
		switch (chatResponse.getType()) {
			case ChatResponse.Type.STREAM_START -> this.chatContentViewer.getLatestOrCreateNewTurnWidget(this.turnId, true, false);
			case ChatResponse.Type.CHAT_MESSAGE -> this.chatContentViewer.processTurnEvent(chatResponse); 
			case ChatResponse.Type.STREAM_END, ChatResponse.Type.ERROR -> {
				this.chatContentViewer.processTurnEvent(chatResponse);
				this.actionBar.resetSendButton();
			}
		}
	}

	@Override
	public void onConnectionStatusChanged(boolean isConnected) {
		// TODO 웹소켓 연결에 변경이 생겼을 경우 처리
	}

	@Override
	public void onConnectionError(Exception ex) {
		// TODO 웹소켓 오류시 처리
	}

}
