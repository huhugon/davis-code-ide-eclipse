package com.skax.davis.ui.logger;

public enum LogLevel {
	
	INFO("INFO"), WARNING("WARNING"), DEBUG("DEBUG"), ERROR("ERROR");

	private String value;

	private LogLevel(String string) {
		this.value = string;
	}

	public String getValue() {
		return this.value;
	}
}