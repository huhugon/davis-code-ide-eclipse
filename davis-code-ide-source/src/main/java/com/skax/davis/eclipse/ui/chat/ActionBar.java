package com.skax.davis.eclipse.ui.chat;

import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.eclipse.jface.text.ITextListener;
import org.eclipse.jface.text.TextEvent;
import org.eclipse.jface.text.contentassist.ContentAssistEvent;
import org.eclipse.jface.text.contentassist.ContentAssistant;
import org.eclipse.jface.text.contentassist.ICompletionListener;
import org.eclipse.jface.text.contentassist.ICompletionProposal;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Table;

import com.skax.davis.eclipse.ui.chat.service.ChatServiceManager;
import com.skax.davis.eclipse.ui.util.UiUtils;

public class ActionBar extends Composite {
	
	private static enum SendOrCancelButtonStates {
		SEND_ENABLED, SEND_DISABLED, CANCEL_ENABLED;
	}

	private Button btnMsgToggle = null;
	private ChatInputTextViewer inputTextViewer = null;
	private Composite cmpFileRef = null;
	private Composite cmpActionArea = null;
	private Composite bottomRightButtonsComposite = null;
	private ContentAssistant contentAssistant = null;
	private Image sendImage = null;
	private Image cancelImage = null;
	private boolean isSendButton = true;
	private ChatServiceManager chatServiceManager = null;

	public ActionBar(Composite parent, int style, ChatServiceManager chatServiceManager) {
		super(parent, style | 2048);
		
		this.chatServiceManager = chatServiceManager;
		this.setBackground(UiUtils.getThemeColor("org.eclipse.ui.editors.backgroundColor"));
		
		GridLayout gl = new GridLayout(1, false);
		gl.marginHeight = 5;
		gl.verticalSpacing = 0;
		this.setLayout(gl);
		this.setLayoutData(new GridData(GridData.FILL, GridData.FILL, true, false));
		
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
		
		this.cmpFileRef = new Composite(this, SWT.None);
		this.cmpFileRef.setLayoutData(new GridData(GridData.FILL, GridData.FILL, true, false));
		this.cmpFileRef.setLayout(rowLayout);
		
		UiUtils.useParentBackground(this.cmpFileRef);
		new AddContextButton(this.cmpFileRef);
		
		final ChatInputTextViewer chatInputText = new ChatInputTextViewer(this, chatServiceManager);
		chatInputText.setEditable(true);
		
		chatInputText.addTextListener(new ITextListener() {
			public void textChanged(TextEvent event) {
				if (ActionBar.this.isSendButton) {
					// TODO
				}
			}
		});
		
		chatInputText.setSendMessageHandler((message) -> {
			if (this.isSendButton) {
				this.handleSendMessage();
			}

		});
		this.inputTextViewer = chatInputText;
		this.contentAssistant = new ContentAssistant();
		this.contentAssistant.enableAutoActivateCompletionOnType(true);
		this.contentAssistant.enableCompletionProposalTriggerChars(true);
		this.contentAssistant.enableAutoActivation(true);
		this.contentAssistant.setProposalPopupOrientation(12);
		this.contentAssistant.enableColoredLabels(true);
		this.contentAssistant.setAutoActivationDelay(0);
		
		this.contentAssistant.addCompletionListener(new ICompletionListener() {
			private static final int MAX_VISIBLE_ITEMS = 10;
			private Map<Table, Listener> tableListeners = new HashMap();

			public void assistSessionStarted(ContentAssistEvent event) {
			}

			public void assistSessionEnded(ContentAssistEvent event) {
			}

			public void selectionChanged(ICompletionProposal proposal, boolean smartToggle) {
			}

			private void updateTableLayout(Table table) {
				Point size = table.computeSize(-1, -1);
				int heightHint = Math.min(size.y, table.getItemHeight() * 10);
				int widthHint = Math.min(size.x, chatInputText.getControl().getSize().x);
				if (size.x > widthHint) {
					heightHint += table.getHorizontalBar().getSize().y;
				}

				table.getShell().setSize(widthHint, heightHint);
			}
		});
		
		this.contentAssistant.install(chatInputText);
		chatInputText.setContentAssistProcessor(this.contentAssistant);
		
		GridLayout glActionArea = new GridLayout(GridData.CENTER, false);
		glActionArea.marginWidth = 0;
		glActionArea.marginHeight = 0;
		glActionArea.marginRight = 0;
		glActionArea.marginLeft = 0;
		glActionArea.marginTop = 5;
		glActionArea.marginBottom = -5;
		
		this.cmpActionArea = new Composite(this, SWT.None);
		this.cmpActionArea.setLayout(glActionArea);
		this.cmpActionArea.setLayoutData(new GridData(GridData.FILL, GridData.FILL, true, false));
		UiUtils.useParentBackground(this.cmpActionArea);
		
		Composite cmpControlBar = new Composite(this.cmpActionArea, SWT.None);
		GridLayout glControlBar = new GridLayout(2, false);
		glControlBar.marginWidth = 0;
		glControlBar.marginLeft = 0;
		cmpControlBar.setLayout(glControlBar);
		cmpControlBar.setLayoutData(new GridData(SWT.SEPARATOR, SWT.CENTER, true, false));
		UiUtils.useParentBackground(cmpControlBar);
		
		GridLayout buttonsLayout = new GridLayout(GridData.CENTER, false);
		buttonsLayout.marginWidth = 0;
		buttonsLayout.marginHeight = 0;
		
		this.bottomRightButtonsComposite = new Composite(this.cmpActionArea, SWT.None);
		this.bottomRightButtonsComposite.setLayout(buttonsLayout);
		this.bottomRightButtonsComposite.setLayoutData(new GridData(SWT.RIGHT, UiUtils.VERTICAL_ALIGN_BASELINE, false, false));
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
		
		GridData sendGd = new GridData(SWT.BEGINNING, UiUtils.VERTICAL_ALIGN_BASELINE, false, false);
		sendGd.widthHint = this.sendImage.getImageData().width + 6;
		sendGd.heightHint = this.sendImage.getImageData().height + 6;
		this.btnMsgToggle.setLayoutData(sendGd);
		
		this.btnMsgToggle.addSelectionListener(new SelectionAdapter() {
			public void widgetSelected(SelectionEvent e) {
				if (ActionBar.this.isSendButton) {
					ActionBar.this.handleSendMessage();
				} else {
//					ActionBar.this.handleCancelMessage();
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

	public void refreshChatInputTextViewer() {
		if (this.inputTextViewer != null) {
			this.inputTextViewer.refresh();
		}
	}

	public boolean setFocusToInputTextViewer() {
		return this.inputTextViewer != null && this.inputTextViewer.getTextWidget() != null
				&& !this.inputTextViewer.getTextWidget().isDisposed()
						? this.inputTextViewer.getTextWidget().setFocus()
						: false;
	}

	private void handleSendMessage() {
		this.inputTextViewer.setContent("");
	}

}
