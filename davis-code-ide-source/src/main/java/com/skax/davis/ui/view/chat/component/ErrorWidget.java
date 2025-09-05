package com.skax.davis.ui.view.chat.component;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import com.skax.davis.ui.swt.WrapLabel;
import com.skax.davis.ui.util.UiUtils;

public class ErrorWidget extends Composite {
	
	private static final int MESSAGE_LEFT_MARGIN = 5;

	private Image errorImage = null;

	public ErrorWidget(Composite parent, int style, String message) {
		super(parent, style | SWT.NONE);
		
		this.setLayout(new GridLayout(1, true));
		this.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		this.buildWarnLabelWithIcon(message);
		parent.layout();
	}

	private void buildWarnLabelWithIcon(String message) {
		Composite composite = new Composite(this, SWT.NONE);
		composite.setLayout(new GridLayout(2, false));
		composite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		
		Label icon = new Label(composite, SWT.NONE);
		this.errorImage = UiUtils.buildImageFromPngPath("/icons/chat/icon_message_error.png");
		icon.setImage(this.errorImage);
		
		WrapLabel label = new WrapLabel(composite, SWT.FILL);
		label.setText(message);
		label.setHorizontalIndent(MESSAGE_LEFT_MARGIN);
		
		composite.layout();
	}

	public void dispose() {
		if (this.errorImage != null) {
			this.errorImage.dispose();
		}

		super.dispose();
	}
	
}
