package com.skax.davis.ui.view.chat.component;

import java.util.HashMap;
import java.util.Optional;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IInformationControlCreator;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.text.presentation.IPresentationReconciler;
import org.eclipse.jface.text.source.ISourceViewer;
import org.eclipse.jface.text.source.IVerticalRuler;
import org.eclipse.jface.text.source.SourceViewer;
import org.eclipse.jface.text.source.SourceViewerConfiguration;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.MouseTrackAdapter;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Layout;
import org.eclipse.tm4e.core.grammar.IGrammar;
import org.eclipse.tm4e.registry.IGrammarRegistryManager;
import org.eclipse.tm4e.registry.TMEclipseRegistryPlugin;
import org.eclipse.tm4e.ui.TMUIPlugin;
import org.eclipse.tm4e.ui.text.TMPresentationReconciler;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.ISharedImages;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.eclipse.ui.texteditor.IDocumentProvider;
import org.eclipse.ui.texteditor.ITextEditor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.service.ChatServiceManager;
import com.skax.davis.ui.util.SwtUtils;

class SourceViewerComposite extends Composite {
	
	private static HashMap<String, SourceViewerConfiguration> configurations = new HashMap<String, SourceViewerConfiguration>();
	private static final int ACTIONS_PADDING_RIGHT = 10;
	private static final int ACTIONS_PADDING_TOP = 5;
	
	private SourceViewer sourceViewer = null;
	private Composite actionsComposite = null;
	private ScrolledComposite codeScroll = null;
	private Image copyIcon = null;
	private Image insertIcon = null;

	private String language = null;
	private String turnId = null;
	private int codeBlockIndex = 0;
	
	private static final Logger logger = LoggerFactory.getLogger(SourceViewerComposite.class);

	public SourceViewerComposite(Composite parent, int style, String language, String turnId, int codeBlockIndex) {
		super(parent, style);
		
		this.language = language;
		this.turnId = turnId;
		this.codeBlockIndex = codeBlockIndex;
		
		this.init();
	}

	public void setText(String text) {
		if (this.sourceViewer.getDocument() == null) {
			this.sourceViewer.setDocument(new Document(text));
		} else {
			try {
				int len = this.sourceViewer.getDocument().getLength();
				this.sourceViewer.getDocument().replace(len, 0, text);
			} catch (BadLocationException e) {
				logger.error("setText error: ", e);
			}
		}

		if (this.sourceViewer.getTextWidget() != null && !this.sourceViewer.getTextWidget().isDisposed()) {
			this.refreshScrollerLayout();
		}

	}

	private void init() {
		this.setLayout((Layout) null);
		
		this.sourceViewer = this.createSourceViewer();
		this.actionsComposite = this.createActionsComposite();
		
		this.addControlListener(new ControlAdapter() {
			public void controlResized(ControlEvent e) {
				Rectangle bounds = SourceViewerComposite.this.getClientArea();
				SourceViewerComposite.this.codeScroll.setBounds(0, 0, bounds.width, bounds.height);
				
				if (SourceViewerComposite.this.actionsComposite.isVisible()) {
					Rectangle scrollBounds = SourceViewerComposite.this.codeScroll.getBounds();
					Rectangle actionsBounds = SourceViewerComposite.this.actionsComposite.getBounds();
					SourceViewerComposite.this.actionsComposite.setLocation(scrollBounds.width - ACTIONS_PADDING_RIGHT - actionsBounds.width, ACTIONS_PADDING_TOP);
				}
			}
		});
	}

	private SourceViewer createSourceViewer() {
		this.codeScroll = new ScrolledComposite(this, 256);
		
		SourceViewer viewer = new SourceViewer(this.codeScroll, (IVerticalRuler) null, 0);
		viewer.setEditable(false);
		viewer.configure(getConfiguration(this.language));
		viewer.setHoverControlCreator((IInformationControlCreator) null);
		viewer.getTextWidget().setLayoutData(new GridData(4, 4, true, true));
		
		this.codeScroll.setExpandHorizontal(true);
		this.codeScroll.setExpandVertical(false);
		this.codeScroll.setContent(viewer.getTextWidget());
		
		this.codeScroll.addControlListener(new ControlAdapter() {
			public void controlResized(ControlEvent e) {
				SourceViewerComposite.this.refreshScrollerLayout();
			}
		});
		
		GridLayout ly = new GridLayout(1, true);
		ly.marginWidth = 0;
		ly.horizontalSpacing = 0;
		this.codeScroll.setLayout(ly);
		
		StyledText styledText = viewer.getTextWidget();
		styledText.addMouseTrackListener(new MouseTrackAdapter() {
			
			public void mouseEnter(MouseEvent e) {
				Rectangle scrollBounds = SourceViewerComposite.this.codeScroll.getBounds();
				Rectangle actionsBounds = SourceViewerComposite.this.actionsComposite.getBounds();
				SourceViewerComposite.this.actionsComposite.setLocation(scrollBounds.width - ACTIONS_PADDING_RIGHT - actionsBounds.width, ACTIONS_PADDING_TOP);
				SourceViewerComposite.this.actionsComposite.moveAbove(SourceViewerComposite.this.codeScroll);
				SourceViewerComposite.this.actionsComposite.setVisible(true);
			}

			public void mouseExit(MouseEvent e) {
				Rectangle buttonBounds = SourceViewerComposite.this.actionsComposite.getBounds();
				Point cursorLocation = new Point(e.x, e.y);
				if (!buttonBounds.contains(cursorLocation)) {
					SourceViewerComposite.this.actionsComposite.moveBelow(SourceViewerComposite.this.codeScroll);
					SourceViewerComposite.this.actionsComposite.setVisible(false);
				}

			}
		});
		
		return viewer;
	}

	private Composite createActionsComposite() {
		Composite result = new Composite(this, 0);
		RowLayout layout = new RowLayout();
		layout.fill = true;
		layout.wrap = false;
		layout.marginLeft = 0;
		layout.marginRight = 0;
		layout.marginTop = 0;
		layout.marginBottom = 0;
		layout.spacing = 3;
		layout.pack = true;
		result.setLayout(layout);
		
		this.copyIcon = PlatformUI.getWorkbench().getSharedImages().getImage(ISharedImages.IMG_TOOL_COPY);
		Button copyButton = this.createActionButton(result, SWT.NO_FOCUS | SWT.FLAT, this.copyIcon, "Copy", "Copy to clipboard");
		
		copyButton.addListener(13, (e) -> {
			String content = this.sourceViewer.getDocument().get();
			if (StringUtils.isNotEmpty(content)) {
				SwtUtils.copyToClipboard(result, content);
				this.notifyCodeCopy(content, "toolbar");
			}
		});
		
		ImageDescriptor insertDesc = AbstractUIPlugin.imageDescriptorFromPlugin("org.eclipse.ui.workbench.texteditor",
				"icons/full/elcl16/insert_template.png");
		
		this.insertIcon = (Image) Optional.ofNullable(insertDesc).map((desc) -> {
			return desc.createImage();
		}).orElse((Image) null);
		
		Image pasteIcon = PlatformUI.getWorkbench().getSharedImages().getImage(ISharedImages.IMG_TOOL_PASTE);
		Image insertButtonIcon = this.insertIcon != null ? this.insertIcon : pasteIcon;
		Button insertButton = this.createActionButton(result, SWT.NO_FOCUS | SWT.FLAT, insertButtonIcon, "Insert", "Insert into editor");
		insertButton.addListener(13, this::insert);
		
		result.setVisible(false);
		result.pack();
		
		return result;
	}

	private Button createActionButton(Composite parent, int style, Image image, String text, String tooltip) {
		Button result = new Button(parent, style);
		result.setToolTipText(tooltip);
		result.setVisible(true);
		
		if (image == null) {
			result.setText(text);
		} else {
			result.setImage(image);
		}

		Point size = (Point) Optional.ofNullable(image).map((icon) -> {
			return new Point(icon.getBounds().width, icon.getBounds().height);
		}).map((iconSize) -> {
			return new Point(iconSize.x + 4, iconSize.y + 4);
		}).orElseGet(() -> {
			return result.computeSize(-1, -1);
		});
		
		result.setSize(size);
		return result;
	}

	private void refreshScrollerLayout() {
		Point size = this.sourceViewer.getTextWidget().computeSize(-1, -1);
		this.codeScroll.setSize(this.getSize().x, size.y);
		this.codeScroll.setMinSize(size);
		this.sourceViewer.getTextWidget().setSize(size);
		this.codeScroll.layout(true, true);
	}

	private void insert(Event e) {
		String content = this.sourceViewer.getDocument().get();
		
		if (StringUtils.isNotEmpty(content)) {
			SwtUtils.getActiveEditorPart();

			try {
				IEditorPart editor = SwtUtils.getActiveEditorPart();
				if (editor == null) {
					MessageDialog.openError(this.getShell(), "Cannot Insert", "No active editor found.");
					return;
				}

				ITextEditor textEditor = null;
				if (editor instanceof ITextEditor) {
					textEditor = (ITextEditor) editor;
				} else {
					textEditor = (ITextEditor) editor.getAdapter(ITextEditor.class);
				}

				if (textEditor != null) {
					this.insertIntoTextEditor(textEditor, content);
				} else {
					logger.error("The active editor doesn't support text insertion.");
					MessageDialog.openError(this.getShell(), "Cannot Insert",
							"The active editor doesn't support text insertion.");
				}
			} catch (BadLocationException ex) {
				logger.error("Failed to insert code into editor", ex);
				MessageDialog.openError(this.getShell(), "Insert Failed",
						"An error occurred while inserting the code: " + ex.getMessage());
			}
		}

	}

	private void insertIntoTextEditor(ITextEditor textEditor, String content) throws BadLocationException {
		IDocumentProvider provider = textEditor.getDocumentProvider();
		
		IDocument document = (IDocument) Optional.ofNullable(provider).map((p) -> {
			return p.getDocument(textEditor.getEditorInput());
		}).orElse((IDocument) null);
		
		if (document == null) {
			logger.error("Failed to get the document from the active editor.");
			MessageDialog.openError(this.getShell(), "Cannot Insert",
					"Failed to get the document from the active editor.");
		} else {
			ITextSelection selection = (ITextSelection) textEditor.getSelectionProvider().getSelection();
			int offset = selection.getOffset();
			document.replace(offset, selection.getLength(), content);
			textEditor.selectAndReveal(offset + content.length(), 0);
		}
	}

	private static SourceViewerConfiguration getConfiguration(String lang) {
		if (configurations.containsKey(lang)) {
			
			SourceViewerConfiguration result = (SourceViewerConfiguration) configurations.get(lang);
			IPresentationReconciler reconciler = result.getPresentationReconciler((ISourceViewer) null);
			
			if (reconciler instanceof TMPresentationReconciler) {
				TMPresentationReconciler tmReconciler = (TMPresentationReconciler) reconciler;
				if (tmReconciler.getGrammar() != null) {
					tmReconciler.setTheme(TMUIPlugin.getThemeManager().getThemeForScope(tmReconciler.getGrammar().getScopeName()));
				}
			}
		}

		final TMPresentationReconciler reconciler = new TMPresentationReconciler();
		IGrammarRegistryManager mgr = TMEclipseRegistryPlugin.getGrammarRegistryManager();
		IGrammar grammar = mgr.getGrammarForFileExtension(lang);
		reconciler.setGrammar(grammar);
		
		if (grammar != null) {
			reconciler.setTheme(TMUIPlugin.getThemeManager().getThemeForScope(grammar.getScopeName()));
		}

		SourceViewerConfiguration ret = new SourceViewerConfiguration() {
			public IPresentationReconciler getPresentationReconciler(ISourceViewer sourceViewer) {
				return reconciler;
			}
		};
		
		configurations.put(lang, ret);
		return ret;
	}

	private void notifyCodeCopy(String copiedText, String source) {
		IDocument document = this.sourceViewer.getDocument();
	}

	public void dispose() {
		if (this.copyIcon != null) {
			this.copyIcon.dispose();
		}

		if (this.insertIcon != null) {
			this.insertIcon.dispose();
		}

		super.dispose();
	}
	
}
