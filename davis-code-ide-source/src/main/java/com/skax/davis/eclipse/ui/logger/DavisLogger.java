package com.skax.davis.eclipse.ui.logger;

import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.eclipse.core.runtime.Platform;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

public class DavisLogger {
	
	private Logger logger;

	public DavisLogger(String name) {
		this.logger = Logger.getLogger(name);
		setupLoggers(this.logger);
	}

	public void info(String message) {
		LogRecord logRecord = new LogRecord(Level.INFO, message);
		logRecord.setParameters(new Object[]{LogLevel.INFO, message});
		this.logger.log(logRecord);
	}

	public void debug(String message) {
		LogRecord logRecord = new LogRecord(Level.INFO, message);
		logRecord.setParameters(new Object[]{LogLevel.DEBUG, message});
		this.logger.log(logRecord);
	}

	public void error(String message, Throwable ex) {
		LogRecord logRecord = new LogRecord(Level.SEVERE, message);
		logRecord.setParameters(new Object[]{LogLevel.ERROR, ex});
		this.logger.log(logRecord);
	}

	public void error(Throwable ex) {
		LogRecord logRecord = new LogRecord(Level.SEVERE, ex.getMessage());
		logRecord.setParameters(new Object[]{LogLevel.ERROR, ex});
		this.logger.log(logRecord);
	}

	private static void setupLoggers(Logger logger) {
		logger.setUseParentHandlers(false);
		Bundle bundle = FrameworkUtil.getBundle(DavisLogger.class);
		if (bundle != null) {
			ConsoleHandler consoleHandler = new ConsoleHandler(Platform.getLog(bundle));
			consoleHandler.setLevel(Level.ALL);
			logger.addHandler(consoleHandler);
		}
	}
	
}
