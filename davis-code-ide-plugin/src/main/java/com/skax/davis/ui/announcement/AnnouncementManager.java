package com.skax.davis.ui.announcement;

import java.util.concurrent.CopyOnWriteArrayList;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Manages real-time announcement push from Runtime WebSocket (DC-487).
 */
public class AnnouncementManager {

	private static final Logger logger = LoggerFactory.getLogger(AnnouncementManager.class);

	private static AnnouncementManager instance;

	private final CopyOnWriteArrayList<AnnouncementListener> listeners = new CopyOnWriteArrayList<>();

	private AnnouncementManager() {}

	public static synchronized AnnouncementManager getInstance() {
		if (instance == null) {
			instance = new AnnouncementManager();
		}
		return instance;
	}

	public interface AnnouncementListener {
		void onPushAnnouncement(String json);
	}

	public void addListener(AnnouncementListener listener) {
		listeners.add(listener);
	}

	public void removeListener(AnnouncementListener listener) {
		listeners.remove(listener);
	}

	/**
	 * Called when a push announcement arrives via WebSocket (kind=system, action=announcement).
	 * Passes raw JSON directly to listeners without model conversion.
	 */
	public void handlePushAnnouncement(String json) {
		if (json == null || json.isEmpty()) return;
		for (AnnouncementListener l : listeners) {
			try { l.onPushAnnouncement(json); }
			catch (Exception e) { logger.error("onPushAnnouncement listener error", e); }
		}
	}

	/**
	 * No-op: push announcements are transient and not persisted in the IDE.
	 */
	public void dismiss(String announcementId) {}
}
