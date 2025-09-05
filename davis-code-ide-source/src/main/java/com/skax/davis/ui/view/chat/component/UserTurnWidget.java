package com.skax.davis.ui.view.chat.component;

import org.eclipse.jface.text.source.IVerticalRuler;
import org.eclipse.jface.text.source.SourceViewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Path;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import com.skax.davis.ui.service.ChatServiceManager;

public class UserTurnWidget extends BaseTurnWidget {
	
	public UserTurnWidget(Composite parent, int style, ChatServiceManager serviceManager, String turnId) {
		super(parent, style, serviceManager, turnId, false);
	}

	protected String getRoleName() {
		return "User";
	}

	protected Label createAvatarLabel(Composite parent) {
		final Label lblAvatar = new Label(parent, SWT.NO_BACKGROUND);
		int size = this.icon.getBounds().width;
		
		GridData gridData = new GridData(SWT.FILL, GridData.VERTICAL_ALIGN_CENTER, false, false);
		gridData.widthHint = size;
		gridData.heightHint = size;
		lblAvatar.setLayoutData(gridData);
		
		lblAvatar.addPaintListener(new PaintListener() {
			public void paintControl(PaintEvent e) {
				Image avatar = lblAvatar.getImage();
				if (avatar != null && !avatar.isDisposed() && !lblAvatar.isDisposed()) {
					GC gc = e.gc;
					gc.setAdvanced(true);
					gc.setAntialias(1);
					gc.setInterpolation(2);
					Rectangle bounds = e.gc.getClipping();
					gc.fillRectangle(bounds);
					Rectangle imgBounds = avatar.getBounds();
					int diameter = Math.min(imgBounds.width, imgBounds.height);
					Path path = new Path(UserTurnWidget.this.getDisplay());
					path.addArc(0.0F, 0.0F, (float) diameter, (float) diameter, 0.0F, 360.0F);
					Color borderColor = UserTurnWidget.this.getDisplay().getSystemColor(15);
					int borderWidth = 1;
					gc.setClipping(path);
					gc.drawImage(avatar, 0, 0, imgBounds.width, imgBounds.height, borderWidth, borderWidth,
							diameter - 2 * borderWidth, diameter - 2 * borderWidth);
					gc.setClipping(bounds);
					gc.setForeground(borderColor);
					gc.setLineWidth(borderWidth);
					gc.drawOval(0, 0, diameter - 1, diameter - 1);
					path.dispose();
				}
			}
		});
		return lblAvatar;
	}

	protected void createTextBlock() {
		this.currentTextBlock = new SourceViewer(this, (IVerticalRuler) null, SWT.MULTI | SWT.WRAP);
		StyledText styledText = this.currentTextBlock.getTextWidget();
		styledText.setLayoutData(new GridData(SWT.FILL, GridData.FILL, true, false));
		styledText.setEditable(false);
	}
	
}
