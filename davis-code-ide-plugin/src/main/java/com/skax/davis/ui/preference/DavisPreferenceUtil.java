package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.IPreferenceStore;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class DavisPreferenceUtil {

	private static final Logger logger = LoggerFactory.getLogger(DavisPreferenceUtil.class);
	private static IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();

	/*
	 * Check if MCP server is configured
	 * @param serverName Server name
	 * @return true if configured, false otherwise
	 */
	public static String getRuntimeUri(String serverName) {
		return store.getString(DavisPreferenceConstants.DAVIS_RUNTIME_URI);
	}

}