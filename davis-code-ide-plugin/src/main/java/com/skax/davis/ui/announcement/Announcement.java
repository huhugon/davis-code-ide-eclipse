package com.skax.davis.ui.announcement;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Data model for an announcement from Admin backend.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class Announcement {

	public enum Type {
		info, warning, critical, maintenance
	}

	private String id;
	private Type type;
	private String title;
	private String message;

	@JsonProperty("action_url")
	private String actionUrl;

	@JsonProperty("action_label")
	private String actionLabel;

	@JsonProperty("starts_at")
	private String startsAt;

	@JsonProperty("expires_at")
	private String expiresAt;

	private boolean dismissible = true;
	private int priority = 0;

	public Announcement() {}

	public String getId() { return id; }
	public void setId(String id) { this.id = id; }
	public Type getType() { return type; }
	public void setType(Type type) { this.type = type; }
	public String getTitle() { return title; }
	public void setTitle(String title) { this.title = title; }
	public String getMessage() { return message; }
	public void setMessage(String message) { this.message = message; }
	public String getActionUrl() { return actionUrl; }
	public void setActionUrl(String actionUrl) { this.actionUrl = actionUrl; }
	public String getActionLabel() { return actionLabel; }
	public void setActionLabel(String actionLabel) { this.actionLabel = actionLabel; }
	public String getStartsAt() { return startsAt; }
	public void setStartsAt(String startsAt) { this.startsAt = startsAt; }
	public String getExpiresAt() { return expiresAt; }
	public void setExpiresAt(String expiresAt) { this.expiresAt = expiresAt; }
	public boolean isDismissible() { return dismissible; }
	public void setDismissible(boolean dismissible) { this.dismissible = dismissible; }
	public int getPriority() { return priority; }
	public void setPriority(int priority) { this.priority = priority; }
}
