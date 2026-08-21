package com.skax.davis.ui.chat.view;

/**
 * Pure utility for detecting WebView2 fallback scenarios.
 *
 * This class is OSGi-independent and can be unit tested without framework dependencies.
 * It encapsulates the logic for determining whether WebView2 runtime is available.
 */
public class WebView2FallbackDetector {

	/**
	 * Checks if running on Windows platform.
	 *
	 * @return true if OS name contains "win" (case-insensitive), false otherwise
	 */
	public static boolean isWindows() {
		String osName = System.getProperty("os.name");
		return osName != null && osName.toLowerCase().contains("win");
	}

	/**
	 * Checks if SWT.EDGE constant is available via reflection.
	 *
	 * @return true if SWT.EDGE field exists and can be accessed, false otherwise
	 */
	public static boolean isSwtEdgeAvailable() {
		try {
			java.lang.reflect.Field edgeField = org.eclipse.swt.SWT.class.getField("EDGE");
			edgeField.getInt(null);
			return true;
		} catch (NoSuchFieldException e) {
			return false;
		} catch (Throwable e) {
			// Any other reflection exception
			return false;
		}
	}

	/**
	 * Attempts to get the SWT.EDGE constant value.
	 *
	 * @return the SWT.EDGE value if available
	 * @throws NoSuchFieldException if SWT.EDGE field does not exist
	 * @throws IllegalAccessException if field cannot be accessed
	 */
	public static int getSwtEdgeConstant() throws NoSuchFieldException, IllegalAccessException {
		java.lang.reflect.Field edgeField = org.eclipse.swt.SWT.class.getField("EDGE");
		return edgeField.getInt(null);
	}
}
