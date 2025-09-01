package com.skax.davis.eclipse.ui.logger;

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
		
	    String prefix = switch (lvl) {
	        case INFO -> "[Info]";
	        case WARNING -> "[Warning]";
	        case DEBUG -> "[Debug]";
	        case ERROR -> "[Error]";
	        default -> "[Log]";
	    };
	
	    int severity = switch (lvl) {
	        case ERROR -> IStatus.ERROR;
	        default -> IStatus.INFO;
	    };
	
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
