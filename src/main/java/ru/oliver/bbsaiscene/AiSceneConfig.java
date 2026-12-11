package ru.oliver.bbsaiscene;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

final class AiSceneConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_FILE = FabricLoader.getInstance().getConfigDir().resolve("ai-generator-bbs.json");

    String endpoint = "https://api.openai.com/v1/chat/completions";
    String model = "gpt-4o-mini";
    String apiKey = "";

    static AiSceneConfig load() {
        if (!Files.exists(CONFIG_FILE)) return new AiSceneConfig();
        try {
            AiSceneConfig config = GSON.fromJson(Files.readString(CONFIG_FILE, StandardCharsets.UTF_8), AiSceneConfig.class);
            return config == null ? new AiSceneConfig() : config.withDefaults();
        } catch (Exception ignored) {
            return new AiSceneConfig();
        }
    }

    void save() throws IOException {
        withDefaults();
        Files.createDirectories(CONFIG_FILE.getParent());
        Files.writeString(CONFIG_FILE, GSON.toJson(this), StandardCharsets.UTF_8);
    }

    private AiSceneConfig withDefaults() {
        if (endpoint == null || endpoint.isBlank()) endpoint = "https://api.openai.com/v1/chat/completions";
        if (model == null || model.isBlank()) model = "gpt-4o-mini";
        if (apiKey == null) apiKey = "";
        return this;
    }
}
