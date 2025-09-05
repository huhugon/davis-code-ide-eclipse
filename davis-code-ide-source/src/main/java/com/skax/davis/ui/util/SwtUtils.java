package com.skax.davis.ui.util;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.jdt.annotation.Nullable;
import org.eclipse.jface.resource.ColorRegistry;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.HandlerUtil;

public class SwtUtils {
	
	private static final String INLINE_ANNOTATION_COLOR_KEY = "org.eclipse.ui.editors.inlineAnnotationColor";
	private static final int DEFAULT_GHOST_TEXT_SCALE = 128;

	public static void invokeOnDisplayThread(Runnable runnable) {
		Display currentDisplay = Display.getCurrent();
		if (currentDisplay != null) {
			runnable.run();
		} else {
			IWorkbench workbench = PlatformUI.getWorkbench();
			IWorkbenchWindow[] windows = workbench.getWorkbenchWindows();
			if (windows != null && windows.length > 0) {
				Shell shell = windows[0].getShell();
				if (shell != null && !shell.isDisposed()) {
					Display display = shell.getDisplay();
					display.syncExec(runnable);
					return;
				}
			}

			Display.getDefault().syncExec(runnable);
		}
	}

	public static void invokeOnDisplayThread(Runnable runnable, Control control) {
		if (!Objects.isNull(control) && !control.isDisposed()) {
			Display display = control.getDisplay();
			if (display.getThread() == Thread.currentThread()) {
				runnable.run();
			} else {
				display.syncExec(runnable);
			}
		} else {
			invokeOnDisplayThread(runnable);
		}
	}

	public static void invokeOnDisplayThreadAsync(Runnable runnable) {
		Display currentDisplay = Display.getCurrent();
		if (currentDisplay != null) {
			runnable.run();
		} else {
			IWorkbench workbench = PlatformUI.getWorkbench();
			IWorkbenchWindow[] windows = workbench.getWorkbenchWindows();
			if (windows != null && windows.length > 0) {
				Shell shell = windows[0].getShell();
				if (shell != null && !shell.isDisposed()) {
					Display display = shell.getDisplay();
					display.asyncExec(runnable);
					return;
				}
			}

			Display.getDefault().asyncExec(runnable);
		}
	}

	public static void invokeOnDisplayThreadAsync(Runnable runnable, Control control) {
		if (!Objects.isNull(control) && !control.isDisposed()) {
			Display display = control.getDisplay();
			display.asyncExec(runnable);
		} else {
			invokeOnDisplayThreadAsync(runnable);
		}
	}

	public static @Nullable IEditorPart getActiveEditorPart() {
		AtomicReference<IEditorPart> ref = new AtomicReference();
		invokeOnDisplayThread(() -> {
			IWorkbenchPage page = UiUtils.getActivePage();
			if (page != null) {
				ref.set(page.getActiveEditor());
			}
		});
		return (IEditorPart) ref.get();
	}

	public static Shell getShellFromEvent(ExecutionEvent event) throws ExecutionException {
		return HandlerUtil.getActiveWorkbenchWindowChecked(event).getShell();
	}

	public static Display getDisplay() {
		Display display = Display.getCurrent();
		if (display == null) {
			display = Display.getDefault();
		}

		return display;
	}

	public static boolean isEditable(ITextViewer textViewer) {
		AtomicReference<Boolean> ref = new AtomicReference(false);
		invokeOnDisplayThread(() -> {
			if (textViewer != null) {
				ref.set(textViewer.isEditable());
			}
		});
		return (Boolean) ref.get();
	}

	public static void redrawBlockLineAtModelOffset(ITextViewer textViewer, int modelOffset, boolean forceRedraw) {
		if (textViewer != null && textViewer.getDocument() != null) {
			if (modelOffset >= 0 && modelOffset < textViewer.getDocument().getLength()) {
				StyledText styledText = textViewer.getTextWidget();
				int widgetOffset = UiUtils.modelOffset2WidgetOffset(textViewer, modelOffset);
				if (widgetOffset >= 0) {
					if (forceRedraw || isWidgetOffsetOutOfTextEditorVisibleRange(textViewer, widgetOffset)) {
						invokeOnDisplayThread(() -> {
							int line = styledText.getLineAtOffset(widgetOffset);
							int x = styledText.getLeftMargin();
							int y = styledText.getLinePixel(line);
							int height = styledText.getLineHeight(line);
							int width = styledText.getClientArea().width + styledText.getHorizontalPixel();
							int blockGhostTextFirstLine = Math.min(line + 1, styledText.getLineCount());
							
							if (blockGhostTextFirstLine != styledText.getLineCount()
									&& styledText.getLineVerticalIndent(blockGhostTextFirstLine) > 0) {
								height += styledText.getLineVerticalIndent(blockGhostTextFirstLine);
								styledText.setLineVerticalIndent(blockGhostTextFirstLine, 0);
							}

							styledText.redraw(x, y, width, height, true);
						}, styledText);
					}

				}
			}
		}
	}

	public static boolean isWidgetOffsetOutOfTextEditorVisibleRange(ITextViewer textViewer, int widgetOffset) {
		StyledText styledText = textViewer.getTextWidget();
		AtomicReference<Boolean> ref = new AtomicReference();
		
		invokeOnDisplayThread(() -> {
			try {
				int lineNumber = styledText.getLineAtOffset(widgetOffset);
				int topIndex = textViewer.getTopIndex();
				int bottomIndex = textViewer.getBottomIndex();
				if (lineNumber < topIndex || lineNumber > bottomIndex) {
					ref.set(true);
					return;
				}

				int horizontalPixel = styledText.getHorizontalPixel();
				int clientWidth = styledText.getClientArea().width;
				int offsetX = styledText.getLocationAtOffset(widgetOffset).x;
				ref.set(offsetX < horizontalPixel || offsetX > horizontalPixel + clientWidth);
			} catch (IllegalArgumentException e) {
				ref.set(true);
			}

		}, styledText);
		
		return (Boolean) ref.get();
	}

	public static @Nullable Color getRegisteredInlineAnnotationColor(Display display) {
		ColorRegistry colorRegistry = JFaceResources.getColorRegistry();
		return colorRegistry == null ? null : colorRegistry.get(INLINE_ANNOTATION_COLOR_KEY);
	}

	public static Color getDefaultGhostTextColor(Display display) {
		return new Color(display, new RGB(DEFAULT_GHOST_TEXT_SCALE, DEFAULT_GHOST_TEXT_SCALE, DEFAULT_GHOST_TEXT_SCALE));
	}

	public static void copyToClipboard(Control control, String text) {
		invokeOnDisplayThread(() -> {
			Clipboard clipboard = new Clipboard(Display.getDefault());
			clipboard.setContents(new Object[]{text}, new Transfer[]{TextTransfer.getInstance()});
			clipboard.dispose();
		}, control);
	}
	
}
