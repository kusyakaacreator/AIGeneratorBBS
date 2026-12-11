package ru.oliver.bbsaiscene;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Talks to an OpenAI-compatible Chat Completions API and normalizes scene JSON. */
final class AiSceneService {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(20))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private static final String SYSTEM_PROMPT = """
        You are the scene director for AI Generator BBS, a scene generator for BBS FS 2.7 on Minecraft 1.20.1.
        Convert the user's prompt into a practical timeline that can be translated into an editable native BBS film.
        Reply with one valid JSON object only. Do not use Markdown fences or commentary.

        Required structure:
        {
          "title": "short scene title",
          "duration_seconds": 30,
          "actors": [
            {"id":"actor_1","name":"Character name","role":"short role description","start_position":[0,64,0],"facing_degrees":0}
          ],
          "beats": [
            {"at_seconds":0,"duration_seconds":3,"actor_id":"actor_1","action":"walk","description":"what happens","target_position":[2,64,0],"facing_degrees":90,"dialogue":"optional line"}
          ],
          "camera_shots": [
            {"from_seconds":0,"to_seconds":5,"shot_type":"wide","description":"shot purpose","camera_position":[0,67,-6],"look_at":[0,65,0],"camera_position_end":[1,67,-5],"look_at_end":[0,65,0],"fov":70}
          ]
        }

        Scene coordinate rules:
        - Positions are offsets from the player's current position. Y=64 means the player's current ground height.
        - Give actors distinct starting positions, usually 1.5 to 3 blocks apart.
        - Keep actors and camera within roughly 32 blocks of the scene origin.
        - Use degrees for facing_degrees. Minecraft yaw 0 faces +Z.
        - Use seconds from the start of the film for every time field.
        - Include at least one actor and one beat per important action. Keep camera shots continuous and non-overlapping.
        - Keep scenes at or below 500 seconds and actor count at or below 12.

        Action rules:
        - Use only these action names: idle, walk, run, turn, wave, greet, talk, handshake, point, cheer, clap, salute, sit, stand, nod.
        - Add target_position for walking/running/moving actors. Add facing_degrees when a character needs to turn.
        - Use separate beats for different actors during a handshake or group interaction.
        - Put spoken lines in dialogue; these become editable BBS subtitle clips and timeline markers. Put non-spoken movement notes in description.
        - Give each actor a unique id, and every beats.actor_id must refer to an existing actor.

        Camera rules:
        - Use plausible camera positions about 2 to 10 blocks from the actors.
        - camera_position and look_at are required. Optional camera_position_end and look_at_end create a moving camera shot.
        - shot_type should be short: wide, medium, close-up, over-shoulder, tracking, establishing, etc.
        - Use FOV between 35 and 90.

        The addon creates Steve-based placeholder actors and editable BBS keyframes; the user can replace models and skins in BBS after generation.
        Do not invent unsupported BBS clip IDs, skin filenames, or binary structures.
        """;

    private AiSceneService() {}

    static GeneratedScene generateAndSave(String prompt, AiSceneConfig config) throws Exception {
        if (prompt == null || prompt.isBlank()) throw new IOException("Промт пустой.");
        if (prompt.length() > 8000) throw new IOException("Промт слишком длинный: максимум 8000 символов.");
        if (config == null) throw new IOException("Настройки AI не загружены.");

        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("model", config.model);
        JsonArray messages = new JsonArray();
        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        system.addProperty("content", SYSTEM_PROMPT);
        messages.add(system);
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", prompt);
        messages.add(user);
        requestBody.add("messages", messages);

        HttpResponse<String> response = sendCompatible(config, requestBody);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String body = response.body() == null ? "" : response.body();
            throw new IOException("AI API вернул HTTP " + response.statusCode() + ": " + shorten(body, 650));
        }

        JsonObject envelope;
        try {
            envelope = JsonParser.parseString(response.body()).getAsJsonObject();
        } catch (RuntimeException exception) {
            throw new IOException("API вернул ответ не в формате JSON: " + shorten(response.body(), 250), exception);
        }

        JsonArray choices = envelope.has("choices") && envelope.get("choices").isJsonArray()
            ? envelope.getAsJsonArray("choices") : null;
        if (choices == null || choices.isEmpty() || !choices.get(0).isJsonObject()) {
            throw new IOException("AI API не вернул choices. Проверь, что указан Chat Completions endpoint.");
        }
        JsonObject firstChoice = choices.get(0).getAsJsonObject();
        String finishReason = stringOr(firstChoice, "finish_reason", "");
        if ("length".equalsIgnoreCase(finishReason)) {
            throw new IOException("AI оборвал сценарий из-за лимита токенов. Попробуй сократить сцену или использовать модель с большим лимитом ответа.");
        }
        JsonObject message = firstChoice.has("message") && firstChoice.get("message").isJsonObject()
            ? firstChoice.getAsJsonObject("message") : null;
        if (message == null) throw new IOException("Ответ AI не содержит message.");
        if (message.has("refusal") && message.get("refusal").isJsonPrimitive()) {
            throw new IOException("AI отказался создавать сцену: " + shorten(message.get("refusal").getAsString(), 240));
        }
        String content = extractContent(message.get("content"));
        if (content.isBlank()) throw new IOException("AI вернул пустой сценарий.");

        JsonObject scene;
        try {
            scene = JsonParser.parseString(stripCodeFence(content)).getAsJsonObject();
        } catch (RuntimeException exception) {
            throw new IOException("AI вернул некорректный JSON сценария. Попробуй повторить запрос или выбрать другую модель.", exception);
        }
        normalizeAndValidateScene(scene);

        String title = stringOr(scene, "title", "AI Scene");
        Path outputDir = FabricLoader.getInstance().getGameDir().resolve("config").resolve("ai-generator-bbs").resolve("scenes");
        Files.createDirectories(outputDir);
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS"));
        String fileName = slug(title) + "_" + stamp + ".json";
        Path file = outputDir.resolve(fileName).toAbsolutePath();
        String json = GSON.toJson(scene);
        Files.writeString(file, json, StandardCharsets.UTF_8);

        return new GeneratedScene(
            title,
            json,
            file,
            scene.getAsJsonArray("actors").size(),
            scene.getAsJsonArray("beats").size(),
            scene.getAsJsonArray("camera_shots").size()
        );
    }

    /** Retries with progressively more widely supported Chat Completions parameters. */
    private static HttpResponse<String> sendCompatible(AiSceneConfig config, JsonObject baseBody) throws Exception {
        boolean jsonMode = true;
        boolean maxTokens = true;
        boolean temperature = true;
        HttpResponse<String> response = null;

        for (int attempt = 0; attempt < 4; attempt++) {
            JsonObject body = baseBody.deepCopy();
            if (temperature) body.addProperty("temperature", 0.65);
            if (maxTokens) body.addProperty("max_tokens", 12000);
            else body.addProperty("max_completion_tokens", 12000);
            if (jsonMode) {
                JsonObject format = new JsonObject();
                format.addProperty("type", "json_object");
                body.add("response_format", format);
            }

            response = send(config, body);
            if (response.statusCode() >= 200 && response.statusCode() < 300) return response;
            if (response.statusCode() != 400 && response.statusCode() != 422) return response;

            String error = response.body() == null ? "" : response.body().toLowerCase(Locale.ROOT);
            if (jsonMode && (error.contains("response_format") || error.contains("json_object")
                || error.contains("unrecognized request argument") || error.contains("unknown parameter"))) {
                jsonMode = false;
                continue;
            }
            if (maxTokens && (error.contains("max_tokens") || error.contains("max completion tokens")
                || error.contains("max_completion_tokens"))) {
                maxTokens = false;
                continue;
            }
            if (temperature && error.contains("temperature")) {
                temperature = false;
                continue;
            }
            return response;
        }
        return response;
    }

    private static HttpResponse<String> send(AiSceneConfig config, JsonObject requestBody) throws Exception {
        URI uri;
        try {
            String endpoint = config.endpoint == null ? "" : config.endpoint.trim();
            URI parsed = URI.create(endpoint);
            String path = parsed.getPath();
            String normalizedPath = trimTrailingSlashes(path == null ? "" : path);
            if (normalizedPath.isBlank()) {
                uri = new URI(parsed.getScheme(), parsed.getUserInfo(), parsed.getHost(), parsed.getPort(),
                    "/v1/chat/completions", parsed.getQuery(), parsed.getFragment());
            } else if (normalizedPath.endsWith("/v1")) {
                uri = new URI(parsed.getScheme(), parsed.getUserInfo(), parsed.getHost(), parsed.getPort(),
                    normalizedPath + "/chat/completions", parsed.getQuery(), parsed.getFragment());
            } else {
                uri = parsed;
            }
        } catch (Exception exception) {
            throw new IOException("Неверный URL API: " + config.endpoint, exception);
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http")) || uri.getHost() == null) {
            throw new IOException("API URL должен быть полным HTTP/HTTPS адресом, например https://api.openai.com/v1/chat/completions.");
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
            .timeout(Duration.ofSeconds(240))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", "AI-Generator-BBS/0.3.6");
        if (config.apiKey != null && !config.apiKey.isBlank()) {
            builder.header("Authorization", "Bearer " + config.apiKey.trim());
        }
        HttpRequest request = builder
            .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(requestBody), StandardCharsets.UTF_8))
            .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String trimTrailingSlashes(String path) {
        int end = path.length();
        while (end > 0 && path.charAt(end - 1) == '/') end--;
        return path.substring(0, end);
    }

    private static String extractContent(JsonElement content) throws IOException {
        if (content == null || content.isJsonNull()) return "";
        if (content.isJsonPrimitive()) return content.getAsString();
        if (content.isJsonArray()) {
            StringBuilder combined = new StringBuilder();
            for (JsonElement part : content.getAsJsonArray()) {
                if (part != null && part.isJsonObject()) {
                    JsonObject object = part.getAsJsonObject();
                    if (object.has("text") && object.get("text").isJsonPrimitive()) {
                        combined.append(object.get("text").getAsString());
                    }
                }
            }
            return combined.toString();
        }
        throw new IOException("AI вернул неподдерживаемый формат message.content.");
    }

    private static void normalizeAndValidateScene(JsonObject scene) throws IOException {
        JsonArray actors = requiredArray(scene, "actors");
        JsonArray beats = optionalArray(scene, "beats");
        JsonArray shots = optionalArray(scene, "camera_shots");
        if (actors.isEmpty()) throw new IOException("AI не добавил ни одного персонажа.");
        if (actors.size() > 12) throw new IOException("Слишком много персонажей (максимум 12).");
        if (beats.size() > 500) throw new IOException("Слишком много действий (максимум 500).");
        if (shots.size() > 150) throw new IOException("Слишком много планов камеры (максимум 150).");

        scene.addProperty("title", cleanText(stringOr(scene, "title", "AI Scene"), 64, "AI Scene"));
        double requestedDuration = number(scene, "duration_seconds", 30);
        if (!Double.isFinite(requestedDuration) || requestedDuration <= 0) requestedDuration = 30;
        double duration = clamp(requestedDuration, 1, 500);

        Set<String> actorIds = new HashSet<>();
        Map<String, String> actorNames = new HashMap<>();
        String firstActorId = null;
        int actorIndex = 0;
        double centerX = 0;
        double centerZ = 0;
        for (JsonElement actorElement : actors) {
            if (!actorElement.isJsonObject()) throw new IOException("Один из персонажей имеет неправильный формат.");
            JsonObject actor = actorElement.getAsJsonObject();
            String actorId = cleanText(stringOr(actor, "id", ""), 40, "");
            if (actorId.isBlank()) actorId = "actor_" + (actorIndex + 1);
            if (!actorIds.add(actorId)) throw new IOException("У персонажей должны быть уникальные id: " + actorId);
            String actorName = cleanText(stringOr(actor, "name", "Character " + (actorIndex + 1)), 40, "Character " + (actorIndex + 1));
            actor.addProperty("id", actorId);
            actor.addProperty("name", actorName);
            actor.addProperty("role", cleanText(stringOr(actor, "role", "Character"), 80, "Character"));
            actorNames.putIfAbsent(actorName.toLowerCase(Locale.ROOT), actorId);
            if (firstActorId == null) firstActorId = actorId;
            double[] position = normalizeVector(actor, "start_position", new double[]{actorIndex * 2.0, 64, 0}, 48, 0, 320);
            centerX += position[0];
            centerZ += position[2];
            actor.addProperty("facing_degrees", normalizeYaw(number(actor, "facing_degrees", 0)));
            actorIndex++;
        }
        centerX /= actors.size();
        centerZ /= actors.size();

        if (beats.isEmpty()) {
            JsonObject idle = new JsonObject();
            idle.addProperty("at_seconds", 0);
            idle.addProperty("duration_seconds", Math.min(3, duration));
            idle.addProperty("actor_id", actors.get(0).getAsJsonObject().get("id").getAsString());
            idle.addProperty("action", "idle");
            idle.addProperty("description", "Персонаж занимает исходную позицию.");
            beats.add(idle);
        }

        double maxEventTime = 1;
        for (JsonElement beatElement : beats) {
            if (!beatElement.isJsonObject()) throw new IOException("Одно из действий имеет неправильный формат.");
            JsonObject beat = beatElement.getAsJsonObject();
            String actorId = stringOr(beat, "actor_id", "").trim();
            if (!actorIds.contains(actorId)) {
                String actorName = stringOr(beat, "actor_name", "").trim().toLowerCase(Locale.ROOT);
                if (!actorName.isBlank()) actorId = actorNames.getOrDefault(actorName, actorId);
                if (!actorIds.contains(actorId) && actors.size() == 1) actorId = firstActorId;
            }
            if (!actorIds.contains(actorId)) throw new IOException("Действие ссылается на неизвестного персонажа: " + actorId);
            beat.addProperty("actor_id", actorId);
            double at = number(beat, "at_seconds", 0);
            double beatDuration = number(beat, "duration_seconds", 1);
            if (!Double.isFinite(at) || at < 0) at = 0;
            if (!Double.isFinite(beatDuration) || beatDuration <= 0) beatDuration = 1;
            at = clamp(at, 0, 499.9);
            beatDuration = clamp(beatDuration, 0.1, 500 - at);
            beat.addProperty("at_seconds", at);
            beat.addProperty("duration_seconds", beatDuration);
            beat.addProperty("action", normalizeAction(stringOr(beat, "action", "idle")));
            beat.addProperty("description", cleanText(stringOr(beat, "description", ""), 240, ""));
            if (beat.has("dialogue") && beat.get("dialogue").isJsonPrimitive()) {
                String dialogue = cleanText(beat.get("dialogue").getAsString(), 300, "");
                if (dialogue.isBlank()) beat.remove("dialogue"); else beat.addProperty("dialogue", dialogue);
            } else {
                beat.remove("dialogue");
            }
            if (beat.has("target_position")) normalizeVector(beat, "target_position", new double[]{0, 64, 0}, 48, 0, 320);
            if (beat.has("facing_degrees")) beat.addProperty("facing_degrees", normalizeYaw(number(beat, "facing_degrees", 0)));
            maxEventTime = Math.max(maxEventTime, at + beatDuration);
        }

        if (shots.isEmpty()) {
            JsonObject fallback = new JsonObject();
            fallback.addProperty("from_seconds", 0);
            fallback.addProperty("to_seconds", Math.min(6, Math.max(3, duration)));
            fallback.addProperty("shot_type", "wide");
            fallback.addProperty("description", "Общий план всей сцены.");
            addVector(fallback, "camera_position", new double[]{centerX, 67, centerZ - 7});
            addVector(fallback, "look_at", new double[]{centerX, 65, centerZ});
            fallback.addProperty("fov", 70);
            shots.add(fallback);
        }

        List<JsonObject> orderedShots = new ArrayList<>();
        for (JsonElement shotElement : shots) {
            if (!shotElement.isJsonObject()) throw new IOException("Один из планов камеры имеет неправильный формат.");
            orderedShots.add(shotElement.getAsJsonObject());
        }
        orderedShots.sort(Comparator.comparingDouble(shot -> number(shot, "from_seconds", 0)));
        JsonArray normalizedShots = new JsonArray();
        double previousEnd = 0;
        JsonObject lastShot = null;
        for (JsonObject shot : orderedShots) {
            if (previousEnd >= 500.0) break;

            double rawFrom = number(shot, "from_seconds", previousEnd);
            double rawTo = number(shot, "to_seconds", rawFrom + 5.0);
            if (!Double.isFinite(rawFrom) || rawFrom < 0) rawFrom = previousEnd;
            if (!Double.isFinite(rawTo) || rawTo <= rawFrom) rawTo = rawFrom + 5.0;

            /* Convert camera output into one continuous timeline. AI providers sometimes return
               tiny gaps or overlapping shots; BBS otherwise has no active camera clip in those gaps. */
            double shotLength = clamp(rawTo - rawFrom, 0.25, 500.0);
            double from = previousEnd;
            double to = Math.min(500.0, from + shotLength);
            if (to - from < 0.1) break;

            shot.addProperty("from_seconds", from);
            shot.addProperty("to_seconds", to);
            shot.addProperty("shot_type", cleanText(stringOr(shot, "shot_type", "wide"), 32, "wide"));
            shot.addProperty("description", cleanText(stringOr(shot, "description", ""), 180, ""));
            normalizeVector(shot, "camera_position", new double[]{centerX, 67, centerZ - 7}, 48, 0, 320);
            normalizeVector(shot, "look_at", new double[]{centerX, 65, centerZ}, 48, 0, 320);
            if (shot.has("camera_position_end")) normalizeVector(shot, "camera_position_end", vector(shot, "camera_position", new double[]{centerX, 67, centerZ - 7}), 48, 0, 320);
            if (shot.has("look_at_end")) normalizeVector(shot, "look_at_end", vector(shot, "look_at", new double[]{centerX, 65, centerZ}), 48, 0, 320);
            double fov = number(shot, "fov", 70);
            if (!Double.isFinite(fov)) fov = 70;
            shot.addProperty("fov", clamp(fov, 35, 90));
            normalizedShots.add(shot);
            previousEnd = to;
            maxEventTime = Math.max(maxEventTime, to);
            lastShot = shot;
        }
        if (normalizedShots.isEmpty()) {
            JsonObject fallback = new JsonObject();
            fallback.addProperty("from_seconds", 0);
            fallback.addProperty("to_seconds", Math.min(6, Math.max(3, duration)));
            fallback.addProperty("shot_type", "wide");
            fallback.addProperty("description", "Общий план всей сцены.");
            addVector(fallback, "camera_position", new double[]{centerX, 67, centerZ - 7});
            addVector(fallback, "look_at", new double[]{centerX, 65, centerZ});
            fallback.addProperty("fov", 70);
            normalizedShots.add(fallback);
            previousEnd = fallback.get("to_seconds").getAsDouble();
            maxEventTime = Math.max(maxEventTime, previousEnd);
            lastShot = fallback;
        }

        double sceneEnd = clamp(Math.max(duration, maxEventTime), 1, 500);
        if (lastShot != null && previousEnd < sceneEnd) {
            JsonObject continuation = new JsonObject();
            continuation.addProperty("from_seconds", previousEnd);
            continuation.addProperty("to_seconds", sceneEnd);
            continuation.addProperty("shot_type", "continuation");
            continuation.addProperty("description", "Продолжение последнего ракурса до конца сцены.");
            double[] cameraEnd = lastShot.has("camera_position_end")
                ? vector(lastShot, "camera_position_end", vector(lastShot, "camera_position", new double[]{centerX, 67, centerZ - 7}))
                : vector(lastShot, "camera_position", new double[]{centerX, 67, centerZ - 7});
            double[] lookEnd = lastShot.has("look_at_end")
                ? vector(lastShot, "look_at_end", vector(lastShot, "look_at", new double[]{centerX, 65, centerZ}))
                : vector(lastShot, "look_at", new double[]{centerX, 65, centerZ});
            addVector(continuation, "camera_position", cameraEnd);
            addVector(continuation, "look_at", lookEnd);
            continuation.addProperty("fov", number(lastShot, "fov", 70));
            normalizedShots.add(continuation);
            previousEnd = sceneEnd;
        }

        double finalDuration = clamp(Math.max(sceneEnd, previousEnd), 1, 500);
        scene.addProperty("duration_seconds", finalDuration);
        scene.addProperty("duration_ticks", Math.min(10_000, (int) Math.ceil(finalDuration * 20.0)));
        scene.add("actors", actors);
        scene.add("beats", beats);
        scene.add("camera_shots", normalizedShots);
    }

    private static JsonArray requiredArray(JsonObject object, String key) throws IOException {
        if (!object.has(key) || !object.get(key).isJsonArray()) throw new IOException("В ответе AI отсутствует массив '" + key + "'.");
        return object.getAsJsonArray(key);
    }

    private static JsonArray optionalArray(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : new JsonArray();
    }

    private static double[] normalizeVector(JsonObject object, String key, double[] fallback, double horizontalLimit,
                                           double minY, double maxY) {
        double[] value = vector(object, key, fallback);
        value[0] = clamp(value[0], -horizontalLimit, horizontalLimit);
        value[1] = clamp(value[1], minY, maxY);
        value[2] = clamp(value[2], -horizontalLimit, horizontalLimit);
        addVector(object, key, value);
        return value;
    }

    private static double[] vector(JsonObject object, String key, double[] fallback) {
        JsonElement element = object.get(key);
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() < 3) return fallback.clone();
        double[] value = new double[3];
        for (int i = 0; i < 3; i++) {
            JsonElement part = element.getAsJsonArray().get(i);
            if (part == null || !part.isJsonPrimitive() || !part.getAsJsonPrimitive().isNumber()) return fallback.clone();
            value[i] = part.getAsDouble();
            if (!Double.isFinite(value[i])) return fallback.clone();
        }
        return value;
    }

    private static void addVector(JsonObject object, String key, double[] vector) {
        JsonArray array = new JsonArray();
        array.add(vector[0]);
        array.add(vector[1]);
        array.add(vector[2]);
        object.add(key, array);
    }

    private static String normalizeAction(String action) {
        String value = action == null ? "idle" : action.toLowerCase(Locale.ROOT).trim()
            .replaceAll("[^\\p{L}\\p{N}]+", "_").replaceAll("^_+|_+$", "");
        return switch (value) {
            case "walk", "walking", "move", "moving", "approach", "идти", "идет", "идёт", "идут", "ходить", "подойти", "подходит", "подходить", "шагает", "двигается" -> "walk";
            case "run", "running", "бежать", "бег", "бежит", "бегут" -> "run";
            case "turn", "rotate", "повернуться", "поворачивается", "повернулся", "развернуться", "разворачивается" -> "turn";
            case "wave", "greet", "greeting", "махать", "помахать", "машет", "приветствовать", "поздороваться", "приветствует" -> "wave";
            case "talk", "speak", "discuss", "gesture", "говорить", "выступать", "разговаривать", "произносить", "объяснять", "обращается" -> "talk";
            case "handshake", "shake_hands", "shake_hand", "рукопожатие", "пожать_руку", "пожимает_руку", "здоровается_за_руку" -> "handshake";
            case "point", "pointing", "указать", "указывает", "показывать", "показывает" -> "point";
            case "cheer", "celebrate", "victory", "радоваться", "праздновать", "радуется", "ликует" -> "cheer";
            case "clap", "applause", "аплодировать", "хлопать", "хлопает" -> "clap";
            case "salute", "салютовать", "отдать_честь", "приветствие_честью" -> "salute";
            case "sit", "sitting", "сесть", "сидеть", "садится" -> "sit";
            case "stand", "standing", "встать", "стоять", "встает", "встаёт" -> "stand";
            case "nod", "кивнуть", "кивать", "кивает" -> "nod";
            default -> "idle";
        };
    }

    private static double normalizeYaw(double value) {
        if (!Double.isFinite(value)) return 0;
        double normalized = value % 360;
        if (normalized > 180) normalized -= 360;
        if (normalized < -180) normalized += 360;
        return normalized;
    }

    private static String cleanText(String value, int maxLength, String fallback) {
        String text = value == null ? "" : value.trim().replace('\u0000', ' ');
        if (text.isBlank()) text = fallback;
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

    private static double number(JsonObject object, String key, double fallback) {
        try {
            JsonElement element = object.get(key);
            return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()
                ? element.getAsDouble() : fallback;
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static String stripCodeFence(String value) {
        String text = value == null ? "" : value.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstNewline >= 0 && lastFence > firstNewline) text = text.substring(firstNewline + 1, lastFence).trim();
        }
        int firstBrace = text.indexOf('{');
        int lastBrace = text.lastIndexOf('}');
        if (firstBrace > 0 && lastBrace > firstBrace) text = text.substring(firstBrace, lastBrace + 1);
        return text;
    }

    private static String stringOr(JsonObject object, String key, String fallback) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : fallback;
    }

    private static String slug(String title) {
        String value = title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}_-]+", "_")
            .replaceAll("^_+|_+$", "");
        if (value.isBlank()) value = "scene";
        return value.length() > 48 ? value.substring(0, 48) : value;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String shorten(String value, int maxLength) {
        if (value == null) return "";
        return value.length() <= maxLength ? value : value.substring(0, maxLength) + "…";
    }

    record GeneratedScene(String title, String json, Path file, int actorCount, int beatCount, int shotCount) {}
}
