package com.skax.davis.ui.view.chat.component;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.UUID;

import org.apache.commons.lang3.StringUtils;
import org.eclipse.jface.text.ITextListener;
import org.eclipse.jface.text.TextEvent;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;

import com.skax.davis.ui.listener.MessageSendListener;
import com.skax.davis.ui.util.SwtUtils;
import com.skax.davis.ui.util.UiUtils;

public class ActionBar extends Composite {
	
	private static enum SendOrCancelButtonStates {
		SEND_ENABLED, SEND_DISABLED, CANCEL_ENABLED;
	}

	private LinkedHashSet<MessageSendListener> messageListeners = new LinkedHashSet<MessageSendListener>();
	
	private ChatInputTextViewer inputTextViewer = null;
	private Composite cmpFileRef = null;
	private Composite cmpActionArea = null;
	private Composite bottomRightButtonsComposite = null;
	private Button btnMsgToggle = null;

	private Image sendImage = null;
	private Image cancelImage = null;
	private boolean isSendButton = true;
	
	public ActionBar(Composite parent, int style) {
		super(parent, SWT.NONE);
		
		GridLayout glContainer = new GridLayout(1, false);
		glContainer.marginWidth = 10;
		glContainer.marginHeight = 0;
		glContainer.verticalSpacing = 0;
		this.setLayout(glContainer);
		this.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
		this.setData("org.eclipse.e4.ui.css.id", "chat-action-bar-wrapper");
		
		Composite actionBar = new Composite(this, style | 2048);
		GridLayout gl = new GridLayout(1, false);
		gl.marginHeight = 5;
		gl.verticalSpacing = 0;
		actionBar.setLayout(gl);
		actionBar.setLayoutData(new GridData(GridData.FILL, GridData.FILL, true, false));
		actionBar.setBackground(UiUtils.getThemeColor("org.eclipse.ui.editors.backgroundColor"));
		
		RowLayout rowLayout = new RowLayout();
		rowLayout.wrap = true;
		rowLayout.pack = true;
		rowLayout.justify = false;
		rowLayout.type = SWT.RIGHT_TO_LEFT;
		rowLayout.marginWidth = 0;
		rowLayout.marginHeight = 0;
		rowLayout.marginRight = 0;
		rowLayout.marginLeft = 0;
		rowLayout.marginTop = 0;
		rowLayout.marginBottom = 10;
		
		this.cmpFileRef = new Composite(actionBar, SWT.None);
		this.cmpFileRef.setLayoutData(new GridData(GridData.FILL, GridData.FILL, true, false));
		this.cmpFileRef.setLayout(rowLayout);
		
		UiUtils.useParentBackground(this.cmpFileRef);
		new AddContextButton(this.cmpFileRef);
		
		final ChatInputTextViewer chatInputText = new ChatInputTextViewer(actionBar);
		chatInputText.setEditable(true);
		
		chatInputText.addTextListener(new ITextListener() {
			public void textChanged(TextEvent event) {
				if (ActionBar.this.isSendButton) {
					if (chatInputText.getDocument().get().equals("")) {
						ActionBar.this.updateButtonState(ActionBar.SendOrCancelButtonStates.SEND_DISABLED);
					} else {
						ActionBar.this.updateButtonState(ActionBar.SendOrCancelButtonStates.SEND_ENABLED);
					}
				}
			}
		});
		
		chatInputText.setSendMessageHandler((message) -> {
			if (this.isSendButton) {
				this.handleSendMessage();
			}
		});
		
		this.inputTextViewer = chatInputText;
		
		GridLayout glActionArea = new GridLayout(GridData.CENTER, false);
		glActionArea.marginWidth = 0;
		glActionArea.marginHeight = 0;
		glActionArea.marginRight = 0;
		glActionArea.marginLeft = 0;
		glActionArea.marginTop = 5;
		glActionArea.marginBottom = -5;
		
		this.cmpActionArea = new Composite(actionBar, SWT.NONE);
		this.cmpActionArea.setLayout(glActionArea);
		this.cmpActionArea.setLayoutData(new GridData(GridData.FILL, GridData.FILL, true, false));
		UiUtils.useParentBackground(this.cmpActionArea);
		
		Composite cmpControlBar = new Composite(this.cmpActionArea, SWT.NONE);
		GridLayout glControlBar = new GridLayout(2, false);
		glControlBar.marginWidth = 0;
		glControlBar.marginLeft = 0;
		cmpControlBar.setLayout(glControlBar);
		cmpControlBar.setLayoutData(new GridData(SWT.SEPARATOR, SWT.CENTER, true, false));
		UiUtils.useParentBackground(cmpControlBar);
		
		GridLayout buttonsLayout = new GridLayout(SWT.CENTER, false);
		buttonsLayout.marginWidth = 0;
		buttonsLayout.marginHeight = 0;
		
		this.bottomRightButtonsComposite = new Composite(this.cmpActionArea, SWT.None);
		this.bottomRightButtonsComposite.setLayout(buttonsLayout);
		this.bottomRightButtonsComposite.setLayoutData(new GridData(SWT.RIGHT, 16777216, false, false));
		UiUtils.useParentBackground(this.bottomRightButtonsComposite);
		
		this.updateButtonsLayout();
	}

	public void updateButtonsLayout() {
		if (this.btnMsgToggle != null && !this.btnMsgToggle.isDisposed()) {
			this.btnMsgToggle.dispose();
			this.btnMsgToggle = null;
		}

		GridLayout buttonsLayout = (GridLayout) this.bottomRightButtonsComposite.getLayout();
		buttonsLayout.numColumns = 2;

		this.sendImage = UiUtils.buildImageFromPngPath("/icons/chat/icon_send.png");
		this.cancelImage = UiUtils.buildImageFromPngPath("/icons/chat/icon_stop.png");
		
		this.btnMsgToggle = UiUtils.createIconButton(this.bottomRightButtonsComposite, SWT.RADIO | SWT.RIGHT_TO_LEFT);
		this.btnMsgToggle.setEnabled(!StringUtils.isBlank(this.inputTextViewer.getContent()));
		this.btnMsgToggle.setImage(this.sendImage);
		this.btnMsgToggle.setToolTipText("Send");
		
		GridData sendGd = new GridData(SWT.BEGINNING, 16777216, false, false);
		sendGd.widthHint = this.sendImage.getImageData().width + 6;
		sendGd.heightHint = this.sendImage.getImageData().height + 6;
		this.btnMsgToggle.setLayoutData(sendGd);
		
		this.btnMsgToggle.addSelectionListener(new SelectionAdapter() {
			
			public void widgetSelected(SelectionEvent e) {
				if (ActionBar.this.isSendButton) {
					if (!StringUtils.isBlank(ActionBar.this.inputTextViewer.getContent())) {
						ActionBar.this.handleSendMessage();
					}
				} else {
					ActionBar.this.handleCancelMessage();
				}
			}
		});
		
		this.btnMsgToggle.addDisposeListener((e) -> {
			if (this.sendImage != null && !this.sendImage.isDisposed()) {
				this.sendImage.dispose();
			}

			if (this.cancelImage != null && !this.cancelImage.isDisposed()) {
				this.cancelImage.dispose();
			}
		});
		
		this.bottomRightButtonsComposite.requestLayout();
	}

	public boolean isSendButton() {
		return this.isSendButton;
	}

	private void updateButtonState(SendOrCancelButtonStates state) {
		switch (state) {
			case SEND_ENABLED :
				this.isSendButton = true;
				this.updateSendOrCancelMsgBtn(true, this.sendImage, "Send");
				break;
			case SEND_DISABLED :
				this.isSendButton = true;
				this.updateSendOrCancelMsgBtn(false, this.sendImage, "Send");
				break;
			case CANCEL_ENABLED :
				this.isSendButton = false;
				this.updateSendOrCancelMsgBtn(true, this.cancelImage, "Cancel");
		}
	}

	private void updateSendOrCancelMsgBtn(boolean enable, Image image, String tooltip) {
		if (this.btnMsgToggle != null && !this.btnMsgToggle.isDisposed()) {
			SwtUtils.invokeOnDisplayThread(() -> {
				this.btnMsgToggle.setEnabled(enable);
				this.btnMsgToggle.setImage(image);
				this.btnMsgToggle.setToolTipText(tooltip);
			}, this.btnMsgToggle);
		}
	}

	public void refreshChatInputTextViewer() {
		if (this.inputTextViewer != null) {
			this.inputTextViewer.refresh();
		}
	}

	public boolean setFocusToInputTextViewer() {
		return this.inputTextViewer != null && this.inputTextViewer.getTextWidget() != null && !this.inputTextViewer.getTextWidget().isDisposed()
			? this.inputTextViewer.getTextWidget().setFocus() : false;
	}

	private void handleSendMessage() {
		this.updateButtonState(ActionBar.SendOrCancelButtonStates.CANCEL_ENABLED);
		String message = this.inputTextViewer.getContent();
		String workDoneToken = UUID.randomUUID().toString();
		this.inputTextViewer.setContent("");
		this.notifySend(workDoneToken, message);
	}

	private void handleCancelMessage() {
		this.resetSendButton();
		this.notifyCancel();
	}

	public void resetSendButton() {
		if (this.inputTextViewer.getContent().isEmpty()) {
			this.updateButtonState(ActionBar.SendOrCancelButtonStates.SEND_DISABLED);
		} else {
			this.updateButtonState(ActionBar.SendOrCancelButtonStates.SEND_ENABLED);
		}
	}

	public void notifySend(String workDoneToken, String message) {
		Iterator<MessageSendListener> ite = this.messageListeners.iterator();
		while (ite.hasNext()) {
			MessageSendListener listener = (MessageSendListener) ite.next();
			listener.onMessageSend(workDoneToken, message);
		}
	}

	private void notifyCancel() {
		Iterator<MessageSendListener> ite = this.messageListeners.iterator();
		while (ite.hasNext()) {
			MessageSendListener listener = (MessageSendListener) ite.next();
			listener.onMessageCancel();
		}
	}

	public void addListener(MessageSendListener listener) {
		this.messageListeners.add(listener);
	}

	public void removeListener(MessageSendListener listener) {
		this.messageListeners.remove(listener);
	}
	
}
