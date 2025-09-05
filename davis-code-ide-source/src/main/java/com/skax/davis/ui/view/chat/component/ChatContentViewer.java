package com.skax.davis.ui.view.chat.component;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.ScrollBar;

import com.skax.davis.ui.protocol.ChatResponse;
import com.skax.davis.ui.service.ChatServiceManager;
import com.skax.davis.ui.util.SwtUtils;

public class ChatContentViewer extends ScrolledComposite {
	
	private ChatServiceManager serviceManager = null;
	private Map<String, BaseTurnWidget> turns = null;

	private Composite cmpContent = null;
	private Composite errorWidget = null;
	
	private BaseTurnWidget latestUserTurn = null;
	private BaseTurnWidget latestDavisTurn = null;
	private BaseTurnWidget latestTurnWidget = null;

	public ChatContentViewer(Composite parent, int style, ChatServiceManager serviceManager) {
		super(parent, style | SWT.V_SCROLL);
		
		this.setExpandHorizontal(true);
		this.setExpandVertical(true);
		this.setLayout(new GridLayout(1, true));
		this.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		this.setData("org.eclipse.e4.ui.css.id", "chat-content-viewer");
		
		this.cmpContent = new Composite(this, SWT.NONE);
		GridLayout gl = new GridLayout(1, true);
		gl.marginHeight = 0;
		gl.marginWidth = 0;
		this.cmpContent.setLayout(gl);
		this.cmpContent.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		
		this.setContent(this.cmpContent);
		
		this.addControlListener(new ControlAdapter() {
			public void controlResized(ControlEvent e) {
				ChatContentViewer.this.refreshScrollerLayout();
			}
		});
		
		this.turns = new HashMap<String, BaseTurnWidget>();
		this.serviceManager = serviceManager;
	}

	// call by ChatView.onMessageSend
	public void startNewTurn(String turnId, String message) {
		BaseTurnWidget turnWidget = this.getLatestOrCreateNewTurnWidget(turnId, false, true);
		turnWidget.appendMessage(message);
		turnWidget.notifyTurnEnd();
		
		this.refreshScrollerLayout();
		this.scrollToLatestUserTurn();
	}

	// call by ChatView.onMessageReceived : STREAM_START
	public BaseTurnWidget getLatestOrCreateNewTurnWidget(String turnId, boolean isDavis, boolean forceCreateNewTurn) {
		AtomicReference<BaseTurnWidget> ref = new AtomicReference<BaseTurnWidget>();
		
		SwtUtils.invokeOnDisplayThread(() -> {
			boolean reuseLatestTurn = !forceCreateNewTurn && this.latestTurnWidget != null && this.latestTurnWidget.isDavis == isDavis;
			BaseTurnWidget turnWidget = null;
			
			if (reuseLatestTurn) {
				turnWidget = this.latestTurnWidget;
			} else if (isDavis) {
				turnWidget = new DavisTurnWidget(this.cmpContent, 0, this.serviceManager, turnId);
				this.latestDavisTurn = (BaseTurnWidget) turnWidget;
				this.latestTurnWidget = (BaseTurnWidget) turnWidget;
			} else {
				turnWidget = new UserTurnWidget(this.cmpContent, 0, this.serviceManager, turnId);
				this.latestUserTurn = (BaseTurnWidget) turnWidget;
				this.latestDavisTurn = null;
				this.latestTurnWidget = (BaseTurnWidget) turnWidget;
			}

			this.turns.put(turnId, turnWidget);
			ref.set(turnWidget);
			
		}, this);
		
		return (BaseTurnWidget) ref.get();
	}

	// call by ChatView.onMessageReceived : CHAT_MESSAGE, STREAM_END
	public void processTurnEvent(ChatResponse value) {
		SwtUtils.invokeOnDisplayThread(() -> {
			this.appendMessageToTheLatestTurn(value);
			this.refreshScrollerLayout();
		}, this);
	}

	public void appendMessageToTheLatestTurn(ChatResponse value) {
		if (this.latestTurnWidget != null) {
			switch (value.getType()) {
				case ChatResponse.Type.CHAT_MESSAGE, ChatResponse.Type.ERROR ->  latestTurnWidget.appendMessage(value.getMessage());
				case ChatResponse.Type.STREAM_END -> latestTurnWidget.notifyTurnEnd();
			}
		}
	}

	public BaseTurnWidget getTurnWidget(String turnId) {
		return (BaseTurnWidget) this.turns.get(turnId);
	}

	// call by ChatView.onMessageReceived : ERROR
	public void renderErrorMessage(String errorMessage) {
		if (this.errorWidget != null) {
			this.errorWidget.dispose();
		}

		this.errorWidget = new ErrorWidget(this.cmpContent, SWT.NONE, errorMessage);
		this.refreshScrollerLayout();
		this.scrollToLatestUserTurn();
	}

	public void refreshScrollerLayout() {
		if (!this.isDisposed()) {
			Rectangle clientArea = this.getClientArea();
			Point containerSize = this.cmpContent.computeSize(clientArea.width, -1);
			
			if (this.latestUserTurn == null) {
				this.setMinSize(containerSize);
			} else {
				Point userTurnSize = this.latestUserTurn.computeSize(-1, -1);
				Point davisTurnSize = this.latestDavisTurn == null
						? new Point(0, 0)
						: this.latestDavisTurn.computeSize(-1, -1);
				int roundedHeight = userTurnSize.y + davisTurnSize.y;
				int contentHeight = 0;
				if (roundedHeight < clientArea.height) {
					contentHeight = clientArea.height + containerSize.y - roundedHeight;
				} else {
					contentHeight = containerSize.y;
				}

				this.setMinHeight(contentHeight);
				this.setMinWidth(containerSize.x);
				this.layout(true, true);
			}
		}
	}

	private void scrollToBottom() {
		ScrollBar verticalBar = this.getVerticalBar();
		if (verticalBar != null) {
			this.setOrigin(0, verticalBar.getMaximum());
		}
	}

	private void scrollToLatestUserTurn() {
		if (this.latestUserTurn == null) {
			this.scrollToBottom();
		} else {
			SwtUtils.invokeOnDisplayThread(() -> {
				Point turnLocation = this.latestUserTurn.getLocation();
				this.setOrigin(0, turnLocation.y);
			}, this);
		}
	}

	public void dispose() {
		Iterator<BaseTurnWidget> it = this.turns.values().iterator();
		while (it.hasNext()) {
			BaseTurnWidget turn = (BaseTurnWidget) it.next();
			turn.dispose();
		}

		this.turns.clear();

		if (this.errorWidget != null) {
			this.errorWidget.dispose();
		}

		super.dispose();
	}
	
}
