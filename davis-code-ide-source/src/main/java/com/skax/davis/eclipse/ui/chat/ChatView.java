package com.skax.davis.eclipse.ui.chat;

import org.eclipse.jdt.annotation.Nullable;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.part.ViewPart;

import com.skax.davis.eclipse.ui.DavisCodeUI;
import com.skax.davis.eclipse.ui.chat.service.AuthStatus;
import com.skax.davis.eclipse.ui.chat.service.AuthStatusListener;
import com.skax.davis.eclipse.ui.chat.service.ChatServiceManager;
import com.skax.davis.eclipse.ui.chat.viewer.AgentModeViewer;
import com.skax.davis.eclipse.ui.chat.viewer.LoadingViewer;
import com.skax.davis.eclipse.ui.chat.viewer.WelcomeViewer;


public class ChatView extends ViewPart implements AuthStatusListener {

	public static final String ID = "com.skax.davis.eclipse.ui.chat.ChatView";

	private Composite parent = null;
	private Composite loadingViewer = null;
	private Composite welcomeViewer = null;

	//agent mode viewer
	private TopBanner topBanner = null;
	private Composite contentWrapper = null;
	private Composite mainSection = null;	// in contentWrapper
	private ActionBar actionBar = null;	// in contentWrapper
	private Composite agentModeViewer = null;	// in mainSection
	
	private ChatServiceManager chatServiceManager = null;	
	
	@Override
	public void onAuthStatus(AuthStatus status) {
		this.buildView(status);
	}

	@Override
	public void dispose() {
		DavisCodeUI.LOGGER.debug("ChatView dispose..");
		this.chatServiceManager.getAuthService().unregisterAuthStatusListener(this);

		this.disposeComposite(this.loadingViewer);
		this.disposeComposite(this.welcomeViewer);
		this.disposeComposite(this.agentModeViewer);
		this.disposeComposite(this.topBanner);
		this.disposeComposite(this.actionBar);
		this.disposeComposite(this.mainSection);
		this.disposeComposite(this.contentWrapper);
		
		super.dispose();
	}

	@Override
	public void createPartControl(Composite parent) {
		DavisCodeUI.LOGGER.debug("ChatView createPartControl..");
		
		this.parent = parent;
		
		GridLayout layout = new GridLayout(1, true);
		layout.verticalSpacing = 0;
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		parent.setLayout(layout);
		parent.setLayoutData(new GridData(GridData.FILL, GridData.FILL, true, true));
		
		this.chatServiceManager = DavisCodeUI.getPlugin().getChatServiceManager();
		
		if (this.chatServiceManager == null) {
			this.createLoadingPage();
			this.parent.requestLayout();
		} else {
			this.chatServiceManager.getAuthService().registerAuthStatusListener(this);
			this.buildView(this.chatServiceManager.getAuthService().getAuthStatus());
		}
	}

	private void buildView(AuthStatus status) {
		DavisCodeUI.LOGGER.debug("ChatView buildViewFor:" + status);
		
		if (this.chatServiceManager == null) return;
		
		switch (status) {
			case LOADING -> this.createLoadingPage();
			case NOT_SIGNED_IN -> this.createWelcomePage();
			case OK -> this.createChatPage();
		}

		this.parent.requestLayout();
	}

//	private void buildViewFor() {
//		this.createChatPage();
//
//		this.refreshActionBarTextViewerAndButtons();
//		this.parent.requestLayout();
//	}

	private void createLoadingPage() {
		this.clearChatView(this.parent);
		this.loadingViewer = new LoadingViewer(this.parent, SWT.None);
		this.loadingViewer.requestLayout();
	}

	private void createWelcomePage() {
		this.clearChatView(this.parent);
		this.welcomeViewer = new WelcomeViewer(this.parent, SWT.None);
		this.welcomeViewer.requestLayout();
	}

	private void createChatPage() {
		this.clearChatView(this.parent);
		this.createAgentModeView();
	}

	private void createAgentModeView() {
		this.topBanner = new TopBanner(this.parent, SWT.None);
		this.createOrReuseContentWrapper();
		this.createMainSection();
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
		this.contentWrapper = new Composite(this.parent, SWT.None);
		GridLayout layout = new GridLayout(1, true);
		layout.marginWidth = 10;
		layout.marginHeight = 0;
		layout.marginBottom = 10;
		layout.verticalSpacing = 0;
		this.contentWrapper.setLayout(layout);
		this.contentWrapper.setLayoutData(new GridData(GridData.FILL, GridData.FILL, true, true));
	}

	private void createMainSection() {
		this.mainSection = new Composite(this.contentWrapper, SWT.None);
		GridLayout gl = new GridLayout(1, true);
		gl.marginLeft = 0;
		gl.marginRight = 0;
		gl.marginWidth = 0;
		this.mainSection.setLayout(gl);
		this.mainSection.setLayoutData(new GridData(GridData.FILL, GridData.FILL, true, true));
	}

	private void createActionBar() {
		this.actionBar = new ActionBar(this.contentWrapper, SWT.None, this.chatServiceManager);
//		this.actionBar.registerMessageListener(this);
//		this.topBanner.registerNewConversationListener(this.actionBar);
	}

	private void createAgentModePage() {
		this.agentModeViewer = new AgentModeViewer(this.mainSection, SWT.None);
		this.agentModeViewer.requestLayout();
	}

	private void refreshActionBarTextViewerAndButtons() {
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

		if (this.topBanner != null) {
			this.topBanner.dispose();
			this.topBanner = null;
		}

		if (this.actionBar != null) {
			this.actionBar.dispose();
			this.actionBar = null;
		}

		if (this.contentWrapper != null) {
			this.contentWrapper.dispose();
			this.contentWrapper = null;
		}

		if (this.mainSection != null) {
			this.mainSection.dispose();
			this.mainSection = null;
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
	public void setFocus() {
		if (this.actionBar != null) {
			this.actionBar.setFocusToInputTextViewer();
		}
	}

}