package com.skax.davis.ui.announcement;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * Manages announcements from Admin backend.
 * Supports two channels:
 * 1. Polling: periodic fetch from /api/announcements (piggybacked on UpdateScheduler)
 * 2. Push: real-time via WebSocket (kind: "system", action: "announcement")
 */
public class AnnouncementManager {

	private static final Logger logger = LoggerFactory.getLogger(AnnouncementManager.class);
	private static final ObjectMapper mapper = new ObjectMapper();

	private static AnnouncementManager instance;

	private final List<Announcement> activeAnnouncements = new CopyOnWriteArrayList<>();
	private final Set<String> dismissedIds = ConcurrentHashMap.newKeySet();
	private final List<AnnouncementListener> listeners = new CopyOnWriteArrayList<>();

	private static final String DISMISSED_FILE = ".davis-code/dismissed-announcements.json";

	private AnnouncementManager() {
		loadDismissedIds();
	}

	public static synchronized AnnouncementManager getInstance() {
		if (instance == null) {
			instance = new AnnouncementManager();
		}
		return instance;
	}

	/**
	 * Listener for announcement events.
	 */
	public interface AnnouncementListener {
		void onAnnouncementsUpdated(List<Announcement> announcements);
	}

	public void addListener(AnnouncementListener listener) {
		listeners.add(listener);
	}

	public void removeListener(AnnouncementListener listener) {
		listeners.remove(listener);
	}

	/**
	 * Fetch announcements from Admin backend (polling channel).
	 * Called periodically by UpdateScheduler or manually.
	 */
	public void fetchAnnouncements() {
		String adminUrl = DavisPreferenceUtil.getAdminBackendUrl();
		if (adminUrl == null || adminUrl.isEmpty()) {
			logger.debug("No admin backend URL configured, skipping announcement fetch");
			return;
		}

		try {
			URL url = new URL(adminUrl + "/api/announcements");
			HttpURLConnection conn = (HttpURLConnection) url.openConnection();
			conn.setRequestMethod("GET");
			conn.setConnectTimeout(5000);
			conn.setReadTimeout(5000);
			conn.setRequestProperty("Accept", "application/json");

			// Add license key for authentication
			String licenseKey = DavisPreferenceUtil.getLicenseKey();
			if (licenseKey != null && !licenseKey.isEmpty()) {
				conn.setRequestProperty("X-License-Key", licenseKey);
			}

			// Add project ID (required by require_project dependency)
			conn.setRequestProperty("X-Project-Id", "1");

			logger.info("Fetching announcements from: {}", url.toString());
			int responseCode = conn.getResponseCode();
			logger.info("Announcement API response code: {}", responseCode);
			if (responseCode == 200) {
				BufferedReader reader = new BufferedReader(
					new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
				StringBuilder sb = new StringBuilder();
				String line;
				while ((line = reader.readLine()) != null) {
					sb.append(line);
				}
				reader.close();
				String responseBody = sb.toString();
				logger.info("Announcement API response: {}", responseBody.length() > 200 ? responseBody.substring(0, 200) + "..." : responseBody);
				parseAndUpdate(responseBody);
				logger.info("Active announcements after parse: {}", activeAnnouncements.size());
			} else {
				logger.warn("Announcement API returned {}", responseCode);
			}
			conn.disconnect();
		} catch (Exception e) {
			logger.debug("Failed to fetch announcements: {}", e.getMessage());
		}
	}

	/**
	 * Handle a push announcement from WebSocket.
	 */
	public void handlePushAnnouncement(String json) {
		try {
			Announcement ann = mapper.readValue(json, Announcement.class);
			if (ann.getId() != null && !dismissedIds.contains(ann.getId())) {
				if (isActive(ann)) {
					// Add or update
					activeAnnouncements.removeIf(a -> a.getId().equals(ann.getId()));
					activeAnnouncements.add(ann);
					sortAndNotify();
				}
			}
		} catch (Exception e) {
			logger.error("Failed to parse push announcement", e);
		}
	}

	/**
	 * Dismiss an announcement by ID.
	 */
	public void dismiss(String announcementId) {
		dismissedIds.add(announcementId);
		activeAnnouncements.removeIf(a -> a.getId().equals(announcementId));
		saveDismissedIds();
		notifyListeners();
	}

	/**
	 * Get currently active (non-dismissed, non-expired) announcements.
	 */
	public List<Announcement> getActiveAnnouncements() {
		return Collections.unmodifiableList(activeAnnouncements);
	}

	/**
	 * Serialize active announcements to JSON for the browser.
	 */
	public String toJson() {
		try {
			return mapper.writeValueAsString(activeAnnouncements);
		} catch (Exception e) {
			return "[]";
		}
	}

	private void parseAndUpdate(String json) {
		try {
			JsonNode root = mapper.readTree(json);

			// Support multiple response formats:
			// 1. Array: [...]
			// 2. {data: {items: [...]}}
			// 3. {items: [...]}
			// 4. {announcements: [...]}
			JsonNode annArray = null;
			if (root.isArray()) {
				annArray = root;
			} else if (root.has("data") && root.get("data").has("items")) {
				annArray = root.get("data").get("items");
			} else if (root.has("items")) {
				annArray = root.get("items");
			} else if (root.has("announcements")) {
				annArray = root.get("announcements");
			}
			if (annArray == null || !annArray.isArray()) return;

			List<Announcement> newList = new ArrayList<>();
			for (JsonNode node : annArray) {
				Announcement ann = mapper.treeToValue(node, Announcement.class);
				if (ann.getId() != null && !dismissedIds.contains(ann.getId()) && isActive(ann)) {
					newList.add(ann);
				}
			}

			activeAnnouncements.clear();
			activeAnnouncements.addAll(newList);
			sortAndNotify();

			logger.debug("Fetched {} active announcements", newList.size());
		} catch (Exception e) {
			logger.error("Failed to parse announcements JSON", e);
		}
	}

	private boolean isActive(Announcement ann) {
		try {
			Instant now = Instant.now();
			if (ann.getStartsAt() != null && !ann.getStartsAt().isEmpty()) {
				Instant start = Instant.parse(ann.getStartsAt());
				if (now.isBefore(start)) return false;
			}
			if (ann.getExpiresAt() != null && !ann.getExpiresAt().isEmpty()) {
				Instant end = Instant.parse(ann.getExpiresAt());
				if (now.isAfter(end)) return false;
			}
		} catch (Exception e) {
			// If date parsing fails, treat as active
			logger.debug("Date parsing error for announcement {}: {}", ann.getId(), e.getMessage());
		}
		return true;
	}

	private void sortAndNotify() {
		// Sort by priority (higher first), then by type severity
		activeAnnouncements.sort((a, b) -> {
			if (a.getPriority() != b.getPriority()) return b.getPriority() - a.getPriority();
			return typeOrder(a.getType()) - typeOrder(b.getType());
		});
		notifyListeners();
	}

	private int typeOrder(Announcement.Type type) {
		if (type == null) return 99;
		switch (type) {
			case critical: return 0;
			case maintenance: return 1;
			case warning: return 2;
			case info: return 3;
			default: return 99;
		}
	}

	private void notifyListeners() {
		List<Announcement> snapshot = new ArrayList<>(activeAnnouncements);
		for (AnnouncementListener l : listeners) {
			try { l.onAnnouncementsUpdated(snapshot); }
			catch (Exception e) { logger.error("Listener error", e); }
		}
	}

	private Path getDismissedFilePath() {
		String home = System.getProperty("user.home");
		return Paths.get(home, DISMISSED_FILE);
	}

	private void loadDismissedIds() {
		try {
			Path path = getDismissedFilePath();
			if (Files.exists(path)) {
				String content = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
				JsonNode arr = mapper.readTree(content);
				if (arr.isArray()) {
					for (JsonNode node : arr) {
						dismissedIds.add(node.asText());
					}
				}
				logger.debug("Loaded {} dismissed announcement IDs", dismissedIds.size());
			}
		} catch (Exception e) {
			logger.debug("Could not load dismissed announcements: {}", e.getMessage());
		}
	}

	private void saveDismissedIds() {
		try {
			Path path = getDismissedFilePath();
			Files.createDirectories(path.getParent());
			String json = mapper.writeValueAsString(new ArrayList<>(dismissedIds));
			Files.write(path, json.getBytes(StandardCharsets.UTF_8));
		} catch (Exception e) {
			logger.error("Failed to save dismissed announcements", e);
		}
	}
}
