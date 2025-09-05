package com.skax.davis.ui.swt;

import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.util.UiUtils;

public class CssConstant {
	
	public static final String CSS_CLASS_NAME_KEY = "org.eclipse.e4.ui.css.CssClassName";
	public static final String CSS_ID_KEY = "org.eclipse.e4.ui.css.id";


	public static Color getInputPlaceHolderColor(Display display) {
		return UiUtils.isDarkTheme() ? new Color(display, 164, 164, 164) : new Color(display, 128, 128, 128);
	}

	public static Color getTopBannerBorderColor(Display display) {
		return UiUtils.isDarkTheme() ? new Color(display, 100, 100, 100) : new Color(display, 216, 216, 216);
	}

	public static Color getButtonFocusBgColor(Display display) {
		return UiUtils.isDarkTheme() ? new Color(display, 100, 100, 100) : new Color(display, 216, 216, 216);
	}
}