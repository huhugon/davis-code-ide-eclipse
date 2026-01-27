package com.skax.davis.ui.chat.view.function;

import java.util.Optional;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.text.TextSelection;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.texteditor.ITextEditor;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction that inserts code into the active text editor.
 */
public class InsertCodeFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(InsertCodeFunction.class);
	private final ChatContentView view;

	public InsertCodeFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String codeBlock = (String) arguments[0];

			Display.getDefault().asyncExec(() -> {
				try {
					Optional.ofNullable(PlatformUI.getWorkbench())
						.map(workbench -> workbench.getActiveWorkbenchWindow())
						.map(window -> window.getActivePage())
						.map(page -> page.getActiveEditor())
						.flatMap(editor -> Optional.ofNullable(editor.getAdapter(ITextEditor.class)))
						.ifPresent(textEditor -> {
							org.eclipse.jface.viewers.ISelectionProvider selectionProvider = textEditor.getSelectionProvider();
							org.eclipse.jface.text.IDocument document = textEditor.getDocumentProvider()
									.getDocument(textEditor.getEditorInput());

							if (selectionProvider != null && document != null) {
								ITextSelection selection = (ITextSelection) selectionProvider.getSelection();
								try {
									int insertOffset;
									// Replace selection or insert at cursor position
									if (selection.getLength() > 0) {
										// Replace selected text
										document.replace(selection.getOffset(), selection.getLength(), codeBlock);
										insertOffset = selection.getOffset() + codeBlock.length();
									} else {
										// Insert at cursor position
										document.replace(selection.getOffset(), 0, codeBlock);
										insertOffset = selection.getOffset() + codeBlock.length();
									}

									// Move cursor to end of inserted text
									selectionProvider.setSelection(new TextSelection(insertOffset, 0));

									logger.debug("Code inserted into editor");
								} catch (BadLocationException e) {
									logger.error("Error inserting code at location", e);
								}
							} else {
								logger.error("Selection provider or document is null");
							}
						});
				} catch (Exception e) {
					logger.error("Error inserting code", e);
				}
			});
		}
		return null;
	}
}
