package com.skax.davis.runtime;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Manager for LLM settings stored in ~/.davis-code/settings.json.
 *
 * This class handles reading and writing LLM configuration settings.
 * The settings.json file is also read by the Runtime at startup.
 */
public class LLMSettingsManager {

    private static final Logger logger = LoggerFactory.getLogger(LLMSettingsManager.class);
    private static final String SETTINGS_FILE_NAME = "settings.json";
    private static final String DAVIS_CODE_DIR = ".davis-code";

    private static LLMSettingsManager instance;
    private final ObjectMapper objectMapper;
    private final Path settingsFilePath;

    private LLMSettingsManager() {
        this.objectMapper = new ObjectMapper();
        this.objectMapper.enable(SerializationFeature.INDENT_OUTPUT);

        String userHome = System.getProperty("user.home");
        this.settingsFilePath = Paths.get(userHome, DAVIS_CODE_DIR, SETTINGS_FILE_NAME);
    }

    public static synchronized LLMSettingsManager getInstance() {
        if (instance == null) {
            instance = new LLMSettingsManager();
        }
        return instance;
    }

    /**
     * Get the path to the settings.json file.
     */
    public File getSettingsFile() {
        return settingsFilePath.toFile();
    }

    /**
     * Load LLM settings from settings.json.
     *
     * @return LLMSettings object, never null (returns defaults if file doesn't exist)
     */
    public LLMSettings loadSettings() {
        try {
            File settingsFile = getSettingsFile();
            if (!settingsFile.exists()) {
                logger.debug("Settings file does not exist, returning defaults: {}", settingsFilePath);
                return new LLMSettings();
            }

            Map<String, Object> allSettings = objectMapper.readValue(
                settingsFile,
                new TypeReference<Map<String, Object>>() {}
            );

            return extractLLMSettings(allSettings);
        } catch (IOException e) {
            logger.error("Failed to load settings from {}", settingsFilePath, e);
            return new LLMSettings();
        }
    }

    /**
     * Save LLM settings to settings.json.
     * Preserves other settings that are not LLM-related.
     *
     * @param settings LLMSettings to save
     */
    public void saveSettings(LLMSettings settings) {
        try {
            // Ensure parent directory exists
            File parentDir = getSettingsFile().getParentFile();
            if (!parentDir.exists()) {
                parentDir.mkdirs();
                logger.debug("Created settings directory: {}", parentDir);
            }

            // Load existing settings to preserve non-LLM settings
            Map<String, Object> allSettings = new HashMap<>();
            File settingsFile = getSettingsFile();
            if (settingsFile.exists()) {
                try {
                    allSettings = objectMapper.readValue(
                        settingsFile,
                        new TypeReference<Map<String, Object>>() {}
                    );
                } catch (IOException e) {
                    logger.warn("Failed to read existing settings, will create new file", e);
                }
            }

            // Update LLM-related settings
            mergeLLMSettings(allSettings, settings);

            // Write back
            objectMapper.writeValue(settingsFile, allSettings);
            logger.debug("Saved LLM settings to: {}", settingsFilePath);
        } catch (IOException e) {
            logger.error("Failed to save settings to {}", settingsFilePath, e);
            throw new RuntimeException("Failed to save LLM settings", e);
        }
    }

    /**
     * Extract LLM settings from the full settings map.
     */
    private LLMSettings extractLLMSettings(Map<String, Object> allSettings) {
        LLMSettings settings = new LLMSettings();

        settings.setProvider(getStringValue(allSettings, "llm_provider", "openrouter"));

        // OpenRouter settings
        settings.setOpenrouterApiKey(getStringValue(allSettings, "openrouter_api_key", ""));
        settings.setOpenrouterModel(getStringValue(allSettings, "openrouter_model", ""));

        // OpenAI settings
        settings.setOpenaiApiKey(getStringValue(allSettings, "openai_api_key", ""));
        settings.setOpenaiModel(getStringValue(allSettings, "openai_model", ""));
        settings.setOpenaiBaseUrl(getStringValue(allSettings, "openai_base_url", ""));

        // Ollama settings
        settings.setOllamaBaseUrl(getStringValue(allSettings, "ollama_base_url", "http://localhost:11434"));
        settings.setOllamaModel(getStringValue(allSettings, "ollama_model", ""));

        // vLLM settings
        settings.setVllmBaseUrl(getStringValue(allSettings, "vllm_base_url", "http://localhost:8000/v1"));
        settings.setVllmApiKey(getStringValue(allSettings, "vllm_api_key", ""));
        settings.setVllmModel(getStringValue(allSettings, "vllm_model", ""));

        return settings;
    }

    /**
     * Merge LLM settings into the full settings map.
     * Empty strings are saved as null so Runtime uses default values.
     */
    private void mergeLLMSettings(Map<String, Object> allSettings, LLMSettings settings) {
        allSettings.put("llm_provider", settings.getProvider());

        // OpenRouter settings
        putOrNull(allSettings, "openrouter_api_key", settings.getOpenrouterApiKey());
        putOrNull(allSettings, "openrouter_model", settings.getOpenrouterModel());

        // OpenAI settings
        putOrNull(allSettings, "openai_api_key", settings.getOpenaiApiKey());
        putOrNull(allSettings, "openai_model", settings.getOpenaiModel());
        putOrNull(allSettings, "openai_base_url", settings.getOpenaiBaseUrl());

        // Ollama settings
        putOrNull(allSettings, "ollama_base_url", settings.getOllamaBaseUrl());
        putOrNull(allSettings, "ollama_model", settings.getOllamaModel());

        // vLLM settings
        putOrNull(allSettings, "vllm_base_url", settings.getVllmBaseUrl());
        putOrNull(allSettings, "vllm_api_key", settings.getVllmApiKey());
        putOrNull(allSettings, "vllm_model", settings.getVllmModel());
    }

    /**
     * Put value to map, or null if value is empty.
     * Runtime ignores null values and uses defaults.
     */
    private void putOrNull(Map<String, Object> map, String key, String value) {
        if (value == null || value.trim().isEmpty()) {
            map.put(key, null);
        } else {
            map.put(key, value);
        }
    }

    private String getStringValue(Map<String, Object> map, String key, String defaultValue) {
        Object value = map.get(key);
        if (value == null) {
            return defaultValue;
        }
        return value.toString();
    }

    /**
     * LLM Settings data class.
     */
    public static class LLMSettings {
        private String provider = "openrouter";

        // OpenRouter
        private String openrouterApiKey = "";
        private String openrouterModel = "";

        // OpenAI
        private String openaiApiKey = "";
        private String openaiModel = "";
        private String openaiBaseUrl = "";

        // Ollama
        private String ollamaBaseUrl = "http://localhost:11434";
        private String ollamaModel = "";

        // vLLM
        private String vllmBaseUrl = "http://localhost:8000/v1";
        private String vllmApiKey = "";
        private String vllmModel = "";

        // Getters and Setters
        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider != null ? provider : "openrouter";
        }

        public String getOpenrouterApiKey() {
            return openrouterApiKey;
        }

        public void setOpenrouterApiKey(String openrouterApiKey) {
            this.openrouterApiKey = openrouterApiKey != null ? openrouterApiKey : "";
        }

        public String getOpenrouterModel() {
            return openrouterModel;
        }

        public void setOpenrouterModel(String openrouterModel) {
            this.openrouterModel = openrouterModel != null ? openrouterModel : "";
        }

        public String getOpenaiApiKey() {
            return openaiApiKey;
        }

        public void setOpenaiApiKey(String openaiApiKey) {
            this.openaiApiKey = openaiApiKey != null ? openaiApiKey : "";
        }

        public String getOpenaiModel() {
            return openaiModel;
        }

        public void setOpenaiModel(String openaiModel) {
            this.openaiModel = openaiModel != null ? openaiModel : "";
        }

        public String getOpenaiBaseUrl() {
            return openaiBaseUrl;
        }

        public void setOpenaiBaseUrl(String openaiBaseUrl) {
            this.openaiBaseUrl = openaiBaseUrl != null ? openaiBaseUrl : "";
        }

        public String getOllamaBaseUrl() {
            return ollamaBaseUrl;
        }

        public void setOllamaBaseUrl(String ollamaBaseUrl) {
            this.ollamaBaseUrl = ollamaBaseUrl != null ? ollamaBaseUrl : "http://localhost:11434";
        }

        public String getOllamaModel() {
            return ollamaModel;
        }

        public void setOllamaModel(String ollamaModel) {
            this.ollamaModel = ollamaModel != null ? ollamaModel : "";
        }

        public String getVllmBaseUrl() {
            return vllmBaseUrl;
        }

        public void setVllmBaseUrl(String vllmBaseUrl) {
            this.vllmBaseUrl = vllmBaseUrl != null ? vllmBaseUrl : "http://localhost:8000/v1";
        }

        public String getVllmApiKey() {
            return vllmApiKey;
        }

        public void setVllmApiKey(String vllmApiKey) {
            this.vllmApiKey = vllmApiKey != null ? vllmApiKey : "";
        }

        public String getVllmModel() {
            return vllmModel;
        }

        public void setVllmModel(String vllmModel) {
            this.vllmModel = vllmModel != null ? vllmModel : "";
        }
    }
}
