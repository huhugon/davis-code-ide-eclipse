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

import com.skax.davis.eclipse.ui.swt.WrapLabel;
import com.skax.davis.eclipse.ui.util.UiUtils;

public class WelcomeViewer extends BaseViewer {
	
	private Image mainIcon = null;
	private Font mainLabelFont = null;
	private Label davisIconLabel = null;
	private WrapLabel welcomeSubLabel = null;
	private Composite subComposite = null;

	public WelcomeViewer(Composite parent, int style) {
		super(parent, style);
		
		GridLayout layout = new GridLayout(1, true);
		this.setLayout(layout);
		GridData gridData = new GridData(UiUtils.VERTICAL_ALIGN_BASELINE, GridData.FILL, true, true);
		this.setLayoutData(gridData);
		
		this.buildEmptyComposite();
		
		Composite mainComposite = new Composite(this, SWT.None);
		GridLayout mainLayout = new GridLayout(1, true);
		mainLayout.verticalSpacing = 12;
		mainComposite.setLayout(mainLayout);
		mainComposite.setLayoutData(new GridData(GridData.FILL, UiUtils.VERTICAL_ALIGN_BASELINE, true, true));
		
		this.buildMainIconAndLabel(mainComposite);
		this.buildEmptyComposite();
		this.handleResize(parent);
		
		this.addControlListener(ControlListener.controlResizedAdapter((e) -> {
			this.handleResize(parent);
		}));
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

		if (this.welcomeSubLabel != null && !this.welcomeSubLabel.isDisposed()
				&& this.welcomeSubLabel.getVisible() != shouldShowNarrowView) {
			this.welcomeSubLabel.setVisible(shouldShowNarrowView);
			this.welcomeSubLabel.getLayoutData().exclude = !shouldShowNarrowView;
			this.welcomeSubLabel.requestLayout();
		}

		if (this.davisIconLabel != null && !this.davisIconLabel.isDisposed()
				&& this.davisIconLabel.getVisible() != shouldShowNarrowView) {
			this.davisIconLabel.setVisible(shouldShowNarrowView);
			((GridData) this.davisIconLabel.getLayoutData()).exclude = !shouldShowNarrowView;
			this.davisIconLabel.requestLayout();
		}

	}

	private void buildEmptyComposite() {
		Composite emptyComposite = new Composite(this, SWT.None);
		GridData gridData = new GridData(GridData.FILL, GridData.FILL, true, true);
		emptyComposite.setLayoutData(gridData);
		emptyComposite.setLayout(new GridLayout(1, true));
	}

	private void buildMainIconAndLabel(Composite parent) {
		Composite iconLabelComposite = new Composite(parent, SWT.None);
		GridLayout iconLabelGridlayout = new GridLayout(1, true);
		iconLabelGridlayout.verticalSpacing = 12;
		iconLabelComposite.setLayout(iconLabelGridlayout);
		iconLabelComposite.setLayoutData(new GridData(GridData.FILL, UiUtils.VERTICAL_ALIGN_BASELINE, true, true));
		
		this.mainIcon = UiUtils.buildImageFromPngPath("/icons/chat/icon_logo_daviscode.png");
		this.davisIconLabel = new Label(iconLabelComposite, UiUtils.VERTICAL_ALIGN_BASELINE);
		this.davisIconLabel.setImage(this.mainIcon);
		this.davisIconLabel.setLayoutData(new GridData(UiUtils.VERTICAL_ALIGN_BASELINE, UiUtils.VERTICAL_ALIGN_BASELINE, false, true));
		
		WrapLabel label = new WrapLabel(iconLabelComposite, UiUtils.VERTICAL_ALIGN_BASELINE);
		label.setText("Welcome to DAVIS Code");
		label.setForeground(this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
		
		FontData fontData = new FontData();
		fontData.setHeight(14);
		fontData.setStyle(SWT.BOLD);
		if (this.mainLabelFont != null && !this.mainLabelFont.isDisposed()) {
			this.mainLabelFont.dispose();
		}

		this.mainLabelFont = new Font(Display.getCurrent(), fontData);
		label.setFont(this.mainLabelFont);
		this.welcomeSubLabel = new WrapLabel(iconLabelComposite, UiUtils.VERTICAL_ALIGN_BASELINE);
		this.welcomeSubLabel.setText("DAVIS Code is your AI pair programmer.\n\n Request a license from your organization manager");
		this.welcomeSubLabel.setForeground(this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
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
