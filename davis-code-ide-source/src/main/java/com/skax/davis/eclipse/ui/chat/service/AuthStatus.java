package com.skax.davis.eclipse.ui.chat.service;

import java.util.Arrays;

public enum AuthStatus {

	OK("OK"),
	ERROR("Error"),
	LOADING("Loading"),
	WARNING("Warning"),
	NOT_SIGNED_IN("NotSignedIn"),
	NOT_AUTHORIZED("NotAuthorized");

	private String value;

	private AuthStatus(String string) {
		this.value = string;
	}

	public String getValue() {
		return this.value;
	}

    public static AuthStatus fromValue(String value) {
        return Arrays.stream(AuthStatus.values())
                     .filter(status -> status.value.equals(value))
                     .findFirst()
                     .orElse(null);
    }
}
