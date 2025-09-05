package com.skax.davis.ui.view.chat;

import com.skax.davis.ui.i18n.Messages;
import com.skax.davis.ui.swt.WrapLabel;
import com.skax.davis.ui.util.UiUtils;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;

public class LoadingViewer extends BaseViewer {
	
	private Image mainIcon = null;
	private Font mainLabelFont = null;

	public LoadingViewer(Composite parent, int style) {
		super(parent, style);
		
		GridLayout layout = new GridLayout(1, true);
		layout.verticalSpacing = 24;
		this.setLayout(layout);
		
		this.buildMainIconAndLabel();
	}

	private void buildMainIconAndLabel() {
		Composite iconLabelComposite = new Composite(this, SWT.NONE);
		GridLayout iconLabelGridlayout = new GridLayout(1, true);
		iconLabelGridlayout.verticalSpacing = 12;
		iconLabelComposite.setLayout(iconLabelGridlayout);
		iconLabelComposite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, true));
		
		this.mainIcon = UiUtils.buildImageFromPngPath("/icons/chat/icon_logo_daviscode.png");
		Label icon = new Label(iconLabelComposite, SWT.NONE);
		icon.setImage(this.mainIcon);
		icon.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, false, false));
		
		WrapLabel label = new WrapLabel(iconLabelComposite, SWT.CENTER);
		label.setText(Messages.chat_loadingView_title);
		label.setForeground(this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
		
		FontData fontData = new FontData();
		fontData.setHeight(14);
		fontData.setStyle(SWT.BOLD);
		
		if (this.mainLabelFont != null && !this.mainLabelFont.isDisposed()) {
			this.mainLabelFont.dispose();
		}

		this.mainLabelFont = new Font(Display.getCurrent(), fontData);
		label.setFont(this.mainLabelFont);
		
		WrapLabel subLabel = new WrapLabel(iconLabelComposite, SWT.CENTER);
		subLabel.setText(Messages.chat_loadingView_description);
		subLabel.setForeground(this.getDisplay().getSystemColor(SWT.COLOR_WIDGET_FOREGROUND));
	}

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
