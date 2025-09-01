package com.skax.davis.eclipse.ui.chat.viewer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ControlListener;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;

import com.skax.davis.eclipse.ui.i18n.Messages;
import com.skax.davis.eclipse.ui.swt.WrapLabel;
import com.skax.davis.eclipse.ui.util.UiUtils;

public class AgentModeViewer extends BaseViewer {
	
	private Image mainIcon = null;
	private Font mainLabelFont = null;
	private Label davisIconLabel = null;
	private Composite subComposite = null;

	public AgentModeViewer(Composite parent, int style) {
		super(parent, style);
		
		GridLayout layout = new GridLayout(1, true);
		layout.verticalSpacing = 24;
		this.setLayout(layout);
		
		this.buildMainIconAndLabel();
		this.buildSubComposite();

		if (parent != null && !parent.isDisposed()) {
			Composite mainComposite = parent.getParent();
			if (mainComposite != null && !mainComposite.isDisposed()) {
				Composite contentWrapper = mainComposite.getParent();
				if (contentWrapper != null && !contentWrapper.isDisposed()) {
					Composite chatView = contentWrapper.getParent();
					this.handleResize(chatView);
					chatView.addControlListener(ControlListener.controlResizedAdapter((e) -> {
						this.handleResize(chatView);
					}));
				}
			}
		}

	}

	private void handleResize(Composite listenedComposite) {
		int height = listenedComposite.getBounds().height;
		boolean shouldShowNarrowView = height >= 500;
		
		if (this.subComposite != null && !this.subComposite.isDisposed()
				&& this.subComposite.getVisible() != shouldShowNarrowView) {
			this.subComposite.setVisible(shouldShowNarrowView);
			((GridData) this.subComposite.getLayoutData()).exclude = !shouldShowNarrowView;
			this.subComposite.requestLayout();
		}

		if (this.davisIconLabel != null && !this.davisIconLabel.isDisposed()
				&& this.davisIconLabel.getVisible() != shouldShowNarrowView) {
			this.davisIconLabel.setVisible(shouldShowNarrowView);
			((GridData) this.davisIconLabel.getLayoutData()).exclude = !shouldShowNarrowView;
			this.davisIconLabel.requestLayout();
		}

	}

	private void buildMainIconAndLabel() {
		Composite iconLabelComposite = new Composite(this, SWT.None);
		GridLayout iconLabelGridlayout = new GridLayout(1, true);
		iconLabelGridlayout.verticalSpacing = 12;
		iconLabelComposite.setLayout(iconLabelGridlayout);
		iconLabelComposite.setLayoutData(new GridData(GridData.FILL, UiUtils.VERTICAL_ALIGN_BASELINE, true, true));
		
		this.mainIcon = UiUtils.buildImageFromPngPath("/icons/chat/icon_logo_daviscode.png");
		this.davisIconLabel = new Label(iconLabelComposite, UiUtils.VERTICAL_ALIGN_BASELINE);
		this.davisIconLabel.addDisposeListener((e) -> {
			if (this.mainIcon != null && !this.mainIcon.isDisposed()) {
				this.mainIcon.dispose();
			}
		});
		
		this.davisIconLabel.setImage(this.mainIcon);
		this.davisIconLabel.setLayoutData(new GridData(UiUtils.VERTICAL_ALIGN_BASELINE, UiUtils.VERTICAL_ALIGN_BASELINE, false, false));
		
		WrapLabel label = new WrapLabel(iconLabelComposite, UiUtils.VERTICAL_ALIGN_BASELINE);
		label.setText(Messages.chat_agentModeView_title);
		label.setForeground(this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
		
		FontData fontData = new FontData();
		fontData.setHeight(14);
		fontData.setStyle(SWT.BOLD);
		
		if (this.mainLabelFont != null && !this.mainLabelFont.isDisposed()) {
			this.mainLabelFont.dispose();
		}

		this.mainLabelFont = new Font(Display.getCurrent(), fontData);
		label.setFont(this.mainLabelFont);
		
		label.addDisposeListener((e) -> {
			if (this.mainLabelFont != null && !this.mainLabelFont.isDisposed()) {
				this.mainLabelFont.dispose();
			}
		});
	}

	private void buildSubComposite() {
		this.subComposite = new Composite(this, SWT.None);
		GridLayout subCompositelayout = new GridLayout(1, true);
		this.subComposite.setLayout(subCompositelayout);
		
		GridData gridData = new GridData(GridData.FILL, UiUtils.VERTICAL_ALIGN_BASELINE, true, true);
		gridData.widthHint = 250;
		this.subComposite.setLayoutData(gridData);
		
		WrapLabel introLabel = new WrapLabel(this.subComposite, UiUtils.VERTICAL_ALIGN_BASELINE);
		introLabel.setText(Messages.chat_agentModeView_agentModeIntro);
		introLabel.setForeground(this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
		
		GridData introGridData = new GridData(UiUtils.VERTICAL_ALIGN_BASELINE, UiUtils.VERTICAL_ALIGN_BASELINE, true, true);
		introGridData.widthHint = 370;
		introLabel.setLayoutData(introGridData);
		
		WrapLabel warnLabel = new WrapLabel(this.subComposite, UiUtils.VERTICAL_ALIGN_BASELINE);
		warnLabel.setText(Messages.chat_aiWarn_description);
		warnLabel.setForeground(this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
		
		GridData warnGridData = new GridData(UiUtils.VERTICAL_ALIGN_BASELINE, UiUtils.VERTICAL_ALIGN_BASELINE, true, true);
		warnGridData.widthHint = 370;
		warnLabel.setLayoutData(warnGridData);
	}

	@Override
	public void dispose() {
		if (this.mainIcon != null) {
			this.mainIcon.dispose();
		}

		if (this.mainLabelFont != null) {
			this.mainLabelFont.dispose();
		}

		super.dispose();
	}
	
}
