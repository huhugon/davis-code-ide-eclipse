package com.skax.davis.ui.view.chat.component;

import java.util.Optional;
import java.util.function.Consumer;

import org.apache.commons.lang3.StringUtils;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.TextEvent;
import org.eclipse.jface.text.TextViewer;
import org.eclipse.swt.SWT;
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

import com.skax.davis.ui.i18n.Messages;
import com.skax.davis.ui.util.SwtUtils;

public class ChatInputTextViewer extends TextViewer implements PaintListener {
	
	private static final int MAX_INPUT_ROWS = 5;
	
	private Composite parent = null;
	private Consumer<String> sendMessageHandler = null;
	private int lastCursorLineOffset = 0;
	private boolean needDisposeColorResource = false;
	private Color placeholderColor = null;

	public ChatInputTextViewer(Composite parent) {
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

	public void paintControl(PaintEvent event) {
		String content = this.getContent();
		if (!StringUtils.isNotEmpty(content)) {
			event.gc.setForeground(this.placeholderColor);
			StyledText styledText = this.getTextWidget();
			event.gc.drawString(this.getPlaceholderText(), styledText.getLeftMargin(), styledText.getTopMargin(), true);
		}
	}

	private void init() {
		this.setEditable(true);
		this.addTextListener(this::onTextChanged);
		
		final StyledText tvw = this.getTextWidget();
		tvw.setBackground(tvw.getParent().getBackground());
		tvw.setLayout(new GridLayout(1, false));
		tvw.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		tvw.setAlwaysShowScrollBars(false);
		
		tvw.addModifyListener(new ModifyListener() {
			public void modifyText(ModifyEvent e) {
				SwtUtils.invokeOnDisplayThread(tvw::redraw, tvw);
			}
		});
		
		tvw.addTraverseListener((e) -> {
			if (e.detail == SWT.TRAVERSE_RETURN) {
				e.doit = true;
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
		int widthHint = tvw.getSize().x == 0 ? -1 : tvw.getSize().x;
		Point size = tvw.computeSize(widthHint, -1);
		GridData gd = (GridData) tvw.getLayoutData();
		gd.heightHint = Math.min(tvw.getLineHeight() * MAX_INPUT_ROWS, size.y);
		this.parent.getParent().getParent().layout(true, false);
	}

	private void onKeyPressed(KeyEvent e) {
		String text = this.getContent();
		
		this.updateCaretLineOffsetStatus();
		
		if ((e.keyCode == SWT.CR || e.keyCode == SWT.KEYPAD_CR) && this.isLineBreakInCaret()) {
			if (!this.isShiftHolded(e) && !StringUtils.isBlank(text)) {
				this.removeLineBreak();
				this.handleSendMessage();
			} else {
				this.refreshHeightLayout();
				e.doit = true;
			}
		}
	}

	private boolean isLineBreakInCaret() {
		String currentChar = this.getCurrentChar();
		return StringUtils.equals(currentChar, "\n");
	}

	private String getCurrentChar() {
		StyledText tvw = this.getTextWidget();
		int caretOffset = tvw.getCaretOffset() - 1;
		return caretOffset < tvw.getCharCount() && caretOffset >= 0 ? tvw.getTextRange(caretOffset, 1) : null;
	}

	private boolean isShiftHolded(KeyEvent e) {
		return (e.stateMask & SWT.SHIFT) != 0;
	}

	private void removeLineBreak() {
		StyledText tvw = this.getTextWidget();
		int caretOffset = tvw.getCaretOffset() - 1;
		String text = this.getContent();
		
		if (caretOffset > 0 && caretOffset < text.length() && text.charAt(caretOffset) == '\n' && text.charAt(caretOffset - 1) == '\r') {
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
		}
	}

	private void resetCaretLineOffsetStatus() {
		this.lastCursorLineOffset = 0;
	}

	public void dispose() {
		if (this.needDisposeColorResource && this.placeholderColor != null && !this.placeholderColor.isDisposed()) {
			this.placeholderColor.dispose();
		}
	}

}
