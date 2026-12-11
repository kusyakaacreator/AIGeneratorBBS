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

    /* BBS film library target and appearance defaults for newly generated Replay actors. */
    String projectFolder = "";
    String projectName = "";
    String sceneTitle = "";
    String actorModel = "player/steve";
    String actorTexture = "assets:models/player/steve/steve.png";

    String audioLink = "";
    boolean audioLooping = false;
    double audioStartSeconds = 0.0D;
    String audioActorId = "";
    double audioMaxDistance = 32.0D;
    double audioVolume = 1.0D;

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
        if (projectFolder == null) projectFolder = "";
        if (projectName == null) projectName = "";
        if (sceneTitle == null) sceneTitle = "";
        if (actorModel == null || actorModel.isBlank()) actorModel = "player/steve";
        if (actorTexture == null || actorTexture.isBlank()) actorTexture = "assets:models/player/steve/steve.png";

        if (audioLink == null) audioLink = "";
        if (audioActorId == null) audioActorId = "";
        if (!Double.isFinite(audioStartSeconds)) audioStartSeconds = 0.0D;
        if (!Double.isFinite(audioMaxDistance)) audioMaxDistance = 32.0D;
        if (!Double.isFinite(audioVolume)) audioVolume = 1.0D;
        audioStartSeconds = Math.max(0.0D, Math.min(500.0D, audioStartSeconds));
        audioMaxDistance = Math.max(1.0D, Math.min(256.0D, audioMaxDistance));
        audioVolume = Math.max(0.0D, Math.min(1.0D, audioVolume));
        return this;
    }
}
