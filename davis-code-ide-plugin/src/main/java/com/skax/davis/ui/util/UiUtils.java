package com.skax.davis.ui.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.eclipse.compare.CompareEditorInput;
import org.eclipse.compare.ITypedElement;
import org.eclipse.compare.internal.CompareEditor;
import org.eclipse.compare.structuremergeviewer.ICompareInput;
import org.eclipse.core.resources.IFile;
import org.eclipse.jdt.annotation.Nullable;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.ITextViewerExtension5;
import org.eclipse.swt.events.FocusAdapter;
import org.eclipse.swt.events.FocusEvent;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.MouseTrackAdapter;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.ResourceUtil;
import org.eclipse.ui.texteditor.ITextEditor;

public class UiUtils {

	public static final String HAIR_SPACE = " ";
	private static final int MAX_SPACE_TO_ADD = 500;
	private static final List<String> REVEAL_IN_EXPLORER_VIEW_IDS = List.of("org.eclipse.ui.navigator.ProjectExplorer",
			"org.eclipse.jdt.ui.PackageExplorer");
	public static final Color SLASH_COMMAND_FORGROUND_COLOR = new Color(48, 108, 170);
	public static final Color SLASH_COMMAND_BACKGROUND_COLOR = new Color(228, 244, 255);
//	public static final int VERTICAL_ALIGN_BASELINE = 1 << 24;	// 16777216
	

	public static @Nullable IWorkbenchPage getActivePage() {
		IWorkbench workbench = PlatformUI.getWorkbench();
		IWorkbenchWindow window = workbench.getActiveWorkbenchWindow();
		return window != null ? window.getActivePage() : null;
	}

	public static @Nullable IFile getCurrentFile() {
		IWorkbenchPage page = getActivePage();
		return page == null ? null : getFileFromEditorPart(page.getActiveEditor());
	}

	public static @Nullable IEditorPart getActiveEditor() {
		IWorkbenchPage page = getActivePage();
		return page == null ? null : page.getActiveEditor();
	}

	public static @Nullable IFile getFileFromEditorPart(IEditorPart editor) {
		if (editor == null) {
			return null;
		} else {
			IEditorInput input = editor.getEditorInput();
			IFile file = ResourceUtil.getFile(input);
			if (file != null) {
				return file;
			} else if (editor instanceof ITextEditor) {
				ITextEditor textEditor = (ITextEditor) editor;
				return getFileFromTextEditor(textEditor);
			} else if (editor instanceof CompareEditor) {
				CompareEditor compareEditor = (CompareEditor) editor;
				return getFileFromCompareEditor(compareEditor);
			} else {
				return null;
			}
		}
	}

	public static @Nullable IFile getFileFromTextEditor(ITextEditor editor) {
		IEditorInput input = editor.getEditorInput();
		if (input instanceof IFileEditorInput) {
			IFileEditorInput fileInput = (IFileEditorInput)input;
			return fileInput.getFile();
		} else {
			return ResourceUtil.getFile(input);
		}
	}

	public static @Nullable IFile getFileFromCompareEditor(CompareEditor editor) {
		IEditorInput input = editor.getEditorInput();
		Object compareResult = ((CompareEditorInput) input).getCompareResult();
		if (compareResult instanceof ICompareInput) {
			ICompareInput compareInput = (ICompareInput)compareResult;
			ITypedElement left = compareInput.getLeft();
//			if (left instanceof FileToolBase.EditableFileCompareInput leftNode) {
//				return leftNode.getFile();
//			}
		}
		return null;
	}

	public static ImageDescriptor buildImageDescriptorFromPngPath(String path) {
		return ImageDescriptor.createFromURL(UiUtils.class.getResource(path));
	}

	public static Image buildImageFromPngPath(String path) {
		return buildImageDescriptorFromPngPath(path).createImage();
	}
	
	/*
	public static Color getThemeColor(String colorId) {
		return PlatformUI.getWorkbench().getThemeManager().getCurrentTheme().getColorRegistry().get(colorId);
	}
	*/
	
	public static void useParentBackground(Control control) {
		if (control.getParent() != null) {
			control.setData("useParentBackground", true);
			control.setBackground(getParentColor(control));
			control.addPaintListener((e) -> {
				Color currentParentColor = getParentColor(control);
				if (!currentParentColor.equals(control.getBackground())) {
					if (control instanceof Composite) {
						e.gc.setBackground(currentParentColor);
						Rectangle bounds = control.getBounds();
						e.gc.fillRectangle(0, 0, bounds.width, bounds.height);
					} else {
						control.getDisplay().asyncExec(() -> {
							if (!control.isDisposed()) {
								control.setBackground(currentParentColor);
								control.redraw();
							}

						});
					}
				}

			});
		}
	}
	
	private static Color getParentColor(Control control) {
		for (Composite parent = control.getParent(); parent != null; parent = parent.getParent()) {
			Object data = parent.getData("useParentBackground");
			if (!Objects.equals(data, Boolean.TRUE)) {
				return parent.getBackground();
			}
		}

		return control.getBackground();
	}
	
	public static int modelOffset2WidgetOffset(ITextViewer textViewer, int offset) {
		int var10000;
		if (textViewer instanceof ITextViewerExtension5) {
			ITextViewerExtension5 extension = (ITextViewerExtension5)textViewer;
			var10000 = extension.modelOffset2WidgetOffset(offset);
		} else {
			var10000 = offset;
		}

		return var10000;
	}

	public static Point getFirstWordIndex(String text) {
		int start = 0;

		int len;
		for (len = text.length(); start < len && Character.isWhitespace(text.charAt(start)); ++start) {
		}

		int end;
		for (end = start; end < len && !Character.isWhitespace(text.charAt(end)); ++end) {
		}

		return new Point(start, end);
	}

	/*
	public static Button createIconButton(Composite parent, int style) {
		final Button result = new Button(parent, style);
		result.setBackground(parent.getBackground());
		result.addPaintListener((e) -> {
			e.gc.setBackground(result.getBackground());
			Rectangle bounds = result.getBounds();
			e.gc.fillRectangle(0, 0, bounds.width, bounds.height);
			Image image = result.getImage();
			if (image != null) {
				Rectangle imgBounds = image.getBounds();
				int x = (bounds.width - imgBounds.width) / 2;
				int y = (bounds.height - imgBounds.height) / 2;
				int oldAlpha = e.gc.getAlpha();
				if (!result.isEnabled()) {
					e.gc.setAlpha(oldAlpha / 2);
				}

				e.gc.drawImage(image, x, y);
				e.gc.setAlpha(oldAlpha);
			}

		});
		
		result.addFocusListener(new FocusAdapter() {
			private Color background = result.getBackground();

			public void focusGained(FocusEvent e) {
				this.background = result.getBackground();
				result.setBackground(UiUtils.getThemeColor("org.eclipse.ui.workbench.HOVER_BACKGROUND"));
			}

			public void focusLost(FocusEvent e) {
				result.setBackground(this.background);
			}
		});
		
		result.addMouseTrackListener(new MouseTrackAdapter() {
			private Color background = result.getBackground();

			public void mouseEnter(MouseEvent e) {
				this.background = result.getBackground();
				result.setBackground(UiUtils.getThemeColor("org.eclipse.ui.workbench.HOVER_BACKGROUND"));
			}

			public void mouseExit(MouseEvent e) {
				result.setBackground(this.background);
			}
		});
		return result;
	}
	*/
	
	public static List<IFile> getOpenedFiles() {
		IWorkbenchPage page = getActivePage();
		if (page == null) {
			return new ArrayList();
		} else {
			IEditorReference[] editorReferences = page.getEditorReferences();
			ArrayList<IFile> files = new ArrayList();
			if (editorReferences == null) {
				return files;
			} else {
				IEditorReference[] var6 = editorReferences;
				int var5 = editorReferences.length;

				for (int var4 = 0; var4 < var5; ++var4) {
					IEditorReference editorRef = var6[var4];

					IEditorInput input;
					try {
						input = editorRef.getEditorInput();
					} catch (PartInitException var10) {
						continue;
					}

					if (input instanceof IFileEditorInput) {
						IFileEditorInput fileEditorInput = (IFileEditorInput) input;
						IFile file = fileEditorInput.getFile();
						files.add(file);
					}
				}

				return files;
			}
		}
	}

	public static Font getBoldFont(Display display, Font originalFont) {
		FontData[] fontData = originalFont.getFontData();

		for (int i = 0; i < fontData.length; ++i) {
			fontData[i].setStyle(1);
		}

		return new Font(display, fontData);
	}

}
