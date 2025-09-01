package com.skax.davis.eclipse.ui.chat;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.function.Consumer;

import org.apache.commons.lang3.StringUtils;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.TextEvent;
import org.eclipse.jface.text.TextViewer;
import org.eclipse.jface.text.contentassist.ContentAssistant;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.KeyAdapter;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.events.ModifyEvent;
import org.eclipse.swt.events.ModifyListener;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;

import com.skax.davis.eclipse.ui.chat.service.ChatServiceManager;
import com.skax.davis.eclipse.ui.i18n.Messages;
import com.skax.davis.eclipse.ui.util.SwtUtils;
import com.skax.davis.eclipse.ui.util.UiUtils;

public class ChatInputTextViewer extends TextViewer implements PaintListener {
	
	private static final int MAX_INPUT_ROWS = 5;
	
	private Composite parent = null;
	private Consumer<String> sendMessageHandler = null;
	private ContentAssistant contentAssistant = null;
	private boolean caretLineOffsetChanged = false;
	private int lastCursorLineOffset = 0;
	private boolean needDisposeColorResource = false;
	private Color placeholderColor = null;

	public ChatInputTextViewer(Composite parent, ChatServiceManager chatServiceManager) {
		super(parent, SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
		
		this.parent = parent;
		this.init();
	}

	public void setSendMessageHandler(Consumer<String> handler) {
		this.sendMessageHandler = handler;
	}

	public String getContent() {
		return this.getDocument().get();
	}

	public void setContent(String content) {
		this.getDocument().set(content);
	}

	public void paintControl(PaintEvent e) {
		String content = this.getContent();
		if (!StringUtils.isNotEmpty(content)) {
			e.gc.setForeground(this.placeholderColor);
			StyledText styledText = this.getTextWidget();
			e.gc.drawString(this.getPlaceholderText(), styledText.getLeftMargin(), styledText.getTopMargin(), true);
		}
	}

	private void init() {
		this.setEditable(true);
		this.addTextListener(this::onTextChanged);
		final StyledText tvw = this.getTextWidget();
		tvw.setBackground(tvw.getParent().getBackground());
		tvw.setLayout(new GridLayout(1, false));
		tvw.setLayoutData(new GridData(4, 4, true, true));
		tvw.setAlwaysShowScrollBars(false);
		tvw.addModifyListener(new ModifyListener() {
			public void modifyText(ModifyEvent e) {
				SwtUtils.invokeOnDisplayThread(tvw::redraw, tvw);
			}
		});
		tvw.addKeyListener(new KeyAdapter() {
			public void keyPressed(KeyEvent e) {
				ChatInputTextViewer.this.onKeyPressed(e);
			}
		});
		this.initializePlaceHolderColor();
		tvw.addPaintListener(this);
		SwtUtils.invokeOnDisplayThread(tvw::redraw, tvw);
		this.setDocument(new Document());
	}

	private void initializePlaceHolderColor() {
		Color color = SwtUtils.getRegisteredInlineAnnotationColor(this.getTextWidget().getDisplay());
		if (color == null) {
			this.needDisposeColorResource = true;
			this.placeholderColor = SwtUtils.getDefaultGhostTextColor(this.getTextWidget().getDisplay());
		} else {
			this.needDisposeColorResource = false;
			this.placeholderColor = color;
		}

	}

	private void clearFormat(int start, int end) {
		this.getTextWidget().setStyleRange(new StyleRange(start, end - start, (Color) null, (Color) null, 0));
	}

	private void onTextChanged(TextEvent event) {
		if (!this.isInsertLineBreakOnly(event)) {
			this.refreshHeightLayout();
		}
	}

	private boolean isInsertLineBreakOnly(TextEvent event) {
		String text = event.getText();
		return text != null && (text.equals("\n") || text.equals("\r\n"));
	}

	private void refreshHeightLayout() {
		StyledText tvw = this.getTextWidget();
		Point size = tvw.computeSize(tvw.getSize().x, -1);
		GridData gd = (GridData) tvw.getLayoutData();
		gd.heightHint = Math.min(tvw.getLineHeight() * 5, size.y);
		this.parent.getParent().layout(true, false);
	}

	private void onKeyPressed(KeyEvent e) {
		String text = this.getContent();
		this.updateCaretLineOffsetStatus();
		if (this.handleArrowKeyEvent(e, text)) {
			this.updateCaretLineOffsetStatus();
		} else if ((e.keyCode == 13 || e.keyCode == 16777296) && this.isLineBreakInCaret()) {
			if (!this.isShiftHolded(e) && !StringUtils.isBlank(text)) {
				this.removeLineBreak();
//				this.userPreferenceService.addInputToHistory(this.getContent());
				this.handleSendMessage();
			} else {
				this.refreshHeightLayout();
				e.doit = true;
			}

		} else {
			Point firstWordIndex = UiUtils.getFirstWordIndex(text);
			int begin = firstWordIndex.x;
			int end = firstWordIndex.y;
			if (this.isCaretInRange(begin, end)) {
				this.clearFormat(0, text.length());
				String firstWord = text.substring(begin, end);
//				if (e.keyCode == 8 && this.chatCompletionService.isBrokenCommand(firstWord,
//						this.getTextWidget().getCaretOffset() - begin)) {
//					try {
//						this.getDocument().replace(begin, end - begin, "");
//					} catch (BadLocationException var8) {
//						CopilotCore.LOGGER.error(var8);
//					}
//
//				} else if (this.chatCompletionService.isCommand(firstWord)) {
//					this.getTextWidget().setStyleRange(new StyleRange(begin, end - begin,
//							UiUtils.SLASH_COMMAND_FORGROUND_COLOR, UiUtils.SLASH_COMMAND_BACKGROUND_COLOR, 1));
//				}
			}
		}
	}

	private boolean handleArrowKeyEvent(KeyEvent e, String text) {
		if (!this.caretLineOffsetChanged && !this.isProposalPopupActive()) {
			String nextInput;
			if (e.keyCode == 16777217) {
//				nextInput = this.userPreferenceService.getPreviousInput(text);
//				if (StringUtils.isNotBlank(nextInput)) {
//					this.setContent(nextInput);
//					this.getTextWidget().setSelection(nextInput.length());
//				}

				return true;
			} else {
//				if (e.keyCode == 16777218) {
//					nextInput = this.userPreferenceService.getNextInput();
//					if (StringUtils.isNotBlank(nextInput)) {
//						this.setContent(nextInput);
//						this.getTextWidget().setSelection(nextInput.length());
//						return true;
//					}
//				} else {
//					this.userPreferenceService.resetInputHistoryCursor();
//				}

				return false;
			}
		} else {
			return false;
		}
	}

	private boolean isLineBreakInCaret() {
		String currentChar = this.getCurrentChar();
		return StringUtils.equals(currentChar, "\n");
	}

	private boolean isCaretInRange(int begin, int end) {
		int caretOffset = this.getTextWidget().getCaretOffset();
		return caretOffset >= begin && caretOffset <= end;
	}

	private String getCurrentChar() {
		StyledText tvw = this.getTextWidget();
		int caretOffset = tvw.getCaretOffset() - 1;
		return caretOffset < tvw.getCharCount() && caretOffset >= 0 ? tvw.getTextRange(caretOffset, 1) : null;
	}

	private boolean isShiftHolded(KeyEvent e) {
		return (e.stateMask & 131072) != 0;
	}

	private void removeLineBreak() {
		StyledText tvw = this.getTextWidget();
		int caretOffset = tvw.getCaretOffset() - 1;
		String text = this.getContent();
		if (caretOffset > 0 && caretOffset < text.length() && text.charAt(caretOffset) == '\n'
				&& text.charAt(caretOffset - 1) == '\r') {
			tvw.replaceTextRange(caretOffset - 1, 2, "");
		} else if (caretOffset >= 0 && caretOffset < text.length() && text.charAt(caretOffset) == '\n') {
			tvw.replaceTextRange(caretOffset, 1, "");
		}

	}

	private void handleSendMessage() {
		this.resetCaretLineOffsetStatus();
		Optional.ofNullable(this.sendMessageHandler).ifPresent((handler) -> {
			handler.accept(this.getContent());
		});
	}

	private String getPlaceholderText() {
		return Messages.chat_actionBar_initialContentForAgent;
	}

	private void updateCaretLineOffsetStatus() {
		StyledText textWidget = this.getTextWidget();
		int caretOffset = textWidget.getCaretOffset();
		int offset = textWidget.getLineAtOffset(caretOffset);
		if (this.lastCursorLineOffset != offset) {
			this.lastCursorLineOffset = offset;
			this.caretLineOffsetChanged = true;
		} else {
			this.caretLineOffsetChanged = false;
		}

	}

	private void resetCaretLineOffsetStatus() {
		this.lastCursorLineOffset = 0;
		this.caretLineOffsetChanged = false;
	}

	public void dispose() {
		if (this.needDisposeColorResource && this.placeholderColor != null && !this.placeholderColor.isDisposed()) {
			this.placeholderColor.dispose();
		}

	}

	public void setContentAssistProcessor(ContentAssistant ca) {
		this.contentAssistant = ca;
	}

	private boolean isProposalPopupActive() {
		try {
			Method method = ContentAssistant.class.getDeclaredMethod("isProposalPopupActive");
			method.setAccessible(true);
			return (Boolean) method.invoke(this.contentAssistant);
		} catch (IllegalAccessException | InvocationTargetException | NoSuchMethodException var2) {
//			CopilotCore.LOGGER.error("Failed to call isProposalPopupActive via reflection", var2);
			return false;
		}
	}
}
