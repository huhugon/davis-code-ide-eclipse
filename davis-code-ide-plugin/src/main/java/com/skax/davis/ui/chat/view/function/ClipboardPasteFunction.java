package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.model.ImageAttachmentItem;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle clipboard image paste from the webview chat input.
 * Called from JavaScript (window.davisClipboardPaste) when the user pastes an
 * image via Ctrl/Cmd+V. Receives data in the format "base64|mimeType".
 */
public class ClipboardPasteFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ClipboardPasteFunction.class);
	private final ChatContentView chatView;

	public ClipboardPasteFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length < 1 || !(arguments[0] instanceof String)) {
			logger.warn("ClipboardPasteFunction called without data argument");
			return null;
		}

		String data = (String) arguments[0];
		int sep = data.indexOf('|');
		if (sep <= 0 || sep == data.length() - 1) {
			logger.warn("ClipboardPasteFunction: invalid data format (expected 'base64|mimeType')");
			return null;
		}

		final String base64 = data.substring(0, sep);
		final String mimeType = data.substring(sep + 1);

		if (!ImageAttachmentItem.isSupportedMediaType(mimeType)) {
			logger.warn("ClipboardPasteFunction: unsupported media type: {}", mimeType);
			return null;
		}

		Display.getDefault().asyncExec(() -> {
			try {
				ImageAttachmentItem item = new ImageAttachmentItem(base64, mimeType, "clipboard-image.png");
				chatView.addPendingImage(item);
				logger.debug("Image pasted from clipboard via webview: mimeType={}", mimeType);
			} catch (Exception e) {
				logger.error("Failed to handle clipboard paste image", e);
			}
		});
		return null;
	}
}
