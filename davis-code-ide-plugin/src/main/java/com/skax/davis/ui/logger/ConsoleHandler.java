package com.skax.davis.ui.logger;

import java.util.logging.Handler;
import java.util.logging.LogRecord;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;

public class ConsoleHandler extends Handler {
	
	private ILog logger;

	public ConsoleHandler(ILog logger) {
		this.logger = logger;
	}

	public void publish(LogRecord logRecord) {
		if (this.logger == null) return;
		
		Object[] params = logRecord.getParameters();
		if (params == null || params.length < 2 || !(params[0] instanceof LogLevel)) return;
		
		LogLevel lvl = (LogLevel) params[0];
		Throwable ex = (params[1] instanceof Throwable) ? (Throwable) params[1] : null;
		
	    String prefix;
	    switch (lvl) {
	        case INFO:
	            prefix = "[Info]";
	            break;
	        case WARNING:
	            prefix = "[Warning]";
	            break;
	        case DEBUG:
	            prefix = "[Debug]";
	            break;
	        case ERROR:
	            prefix = "[Error]";
	            break;
	        default:
	            prefix = "[Log]";
	            break;
	    }

	    int severity;
	    switch (lvl) {
	        case ERROR:
	            severity = IStatus.ERROR;
	            break;
	        default:
	            severity = IStatus.INFO;
	            break;
	    }
	
	    this.logger.log(new Status(
	        severity,
	        "com.skax.davis.eclipse",
	        prefix + " " + logRecord.getMessage(),
	        ex
	    ));
	}

	public void flush() {
		
	}

	public void close() throws SecurityException {
		
	}
	
}
