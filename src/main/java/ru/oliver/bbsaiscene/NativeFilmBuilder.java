package ru.oliver.bbsaiscene;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.audio.SoundBuffer;
import mchorse.bbs_mod.audio.SoundManager;
import mchorse.bbs_mod.camera.clips.overwrite.KeyframeClip;
import mchorse.bbs_mod.camera.clips.misc.SubtitleClip;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.FilmManager;
import mchorse.bbs_mod.film.markers.FilmMarker;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.film.replays.tracks.TrackId;
import mchorse.bbs_mod.forms.forms.ModelForm;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import mchorse.bbs_mod.utils.pose.PoseTransform;
import net.minecraft.client.MinecraftClient;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/** Converts the AI scene schema into a native, editable BBS Film. */
final class NativeFilmBuilder {
    private static final int TICKS_PER_SECOND = 20;
    private static final int MAX_DURATION_TICKS = 10_000;
    private static final String DEFAULT_MODEL = "player/steve";
    private static final String DEFAULT_TEXTURE = "models/player/steve/steve.png";

    private NativeFilmBuilder() {}

    static FilmResult create(String json, String originalPrompt, ExportOptions options) throws Exception {
        if (options == null) options = ExportOptions.defaults();
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) {
            throw new IOException("Открой мир Minecraft перед генерацией фильма BBS.");
        }

        JsonObject scene;
        try {
            scene = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException exception) {
            throw new IOException("Не удалось прочитать JSON сценария: " + exception.getMessage(), exception);
        }

        FilmManager manager = BBSMod.getFilms();
        if (manager == null) throw new IOException("BBS FilmManager ещё не инициализирован.");

        File filmsFolder = manager.getFolder();
        if (filmsFolder == null) throw new IOException("BBS не определил папку для фильмов.");
        if (!filmsFolder.exists() && !filmsFolder.mkdirs() && !filmsFolder.isDirectory()) {
            throw new IOException("Не удалось создать папку фильмов BBS: " + filmsFolder.getAbsolutePath());
        }

        String generatedTitle = stringOr(scene, "title", "AI Scene");
        String title = cleanFileName(options.sceneTitle().isBlank() ? generatedTitle : options.sceneTitle());
        if (title.isBlank()) title = "AI Scene";

        Path projectPath = BbsProjectFolders.resolveProjectFolder(manager, options.projectFolder());
        String projectRelative = options.projectFolder() == null ? "" : options.projectFolder().trim().replace('\\', '/');
        projectRelative = projectRelative.replaceAll("^/+|/+$", "");
        String baseId = projectRelative.isBlank() ? title : projectRelative + "/" + title;
        String filmId = uniqueFilmId(manager, baseId);
        File destination = manager.getFile(filmId);
        Path destinationPath = destination.toPath().toAbsolutePath().normalize();
        if (!destinationPath.startsWith(projectPath)) {
            throw new IOException("Путь создаваемого фильма вышел за пределы выбранного проекта BBS.");
        }
        Files.createDirectories(destinationPath.getParent());

        String modelKey = safeOptionText(options.actorModel(), 160, DEFAULT_MODEL);
        String textureReference = safeOptionText(options.actorTexture(), 320, "assets:" + DEFAULT_TEXTURE);
        Link selectedTexture = Link.create(textureReference);
        if (selectedTexture.path == null || selectedTexture.path.isBlank()) {
            selectedTexture = Link.assets(DEFAULT_TEXTURE);
        }

        if (BBSModClient.getModels() == null || !BBSModClient.getModels().getAvailableKeys().contains(modelKey)) {
            throw new IOException("Модель BBS «" + modelKey + "» не найдена. Выбери существующую модель через обозреватель BBS.");
        }
        if (BBSMod.getProvider() == null || !BBSMod.getProvider().hasAsset(selectedTexture)) {
            throw new IOException("Текстура/скин «" + selectedTexture + "» не найдена в ресурсах BBS. Открой обозреватель текстур и выбери существующий файл.");
        }


        Link selectedAudio=null;
        String audioReference=safeOptionText(options.audioLink(),512,"");
        if(!audioReference.isBlank()){
            try{selectedAudio=Link.create(audioReference);}
            catch(RuntimeException exception){throw new IOException("Не удалось разобрать ссылку выбранного аудиофайла BBS: "+audioReference,exception);}
            if(selectedAudio==null||selectedAudio.path==null||selectedAudio.path.isBlank())
                throw new IOException("Выбран некорректный аудиофайл BBS. Открой штатный обозреватель звуков и выбери файл заново.");
            SoundManager sounds=BBSModClient.getSounds();
            if(sounds==null) throw new IOException("Аудиосистема BBS ещё не загружена. Перезайди в мир и выбери звук повторно.");
            SoundBuffer audioBuffer=sounds.get(selectedAudio,true);
            if(audioBuffer==null||!Float.isFinite(audioBuffer.getDuration())||audioBuffer.getDuration()<=0.0F)
                throw new IOException("BBS не смог открыть выбранный звук «"+selectedAudio+"». Проверь файл и формат аудио.");
        }
        if (array(scene, "actors").isEmpty()) {
            throw new IOException("AI-сценарий не содержит персонажей — фильм не будет сохранён как пустой.");
        }

        Film film = manager.create(filmId, new mchorse.bbs_mod.data.types.MapType());
        film.description.set("Создано с помощью AI Generator BBS.\nПромт: " + (originalPrompt == null ? "" : originalPrompt));
        film.stampCreationTimeNow();

        double originX = client.player.getX();
        double originY = client.player.getY();
        double originZ = client.player.getZ();

        JsonArray actors = array(scene, "actors");
        JsonArray beats = array(scene, "beats");
        JsonArray shots = array(scene, "camera_shots");

        Map<String, ActorTimeline> actorTimelines = new HashMap<>();
        int actorIndex = 0;
        for (JsonElement actorElement : actors) {
            if (!actorElement.isJsonObject()) continue;
            JsonObject actor = actorElement.getAsJsonObject();
            String actorId = stringOr(actor, "id", "actor_" + actorIndex);
            String actorName = stringOr(actor, "name", "Character " + (actorIndex + 1));
            double[] relativeStart = vector(actor, "start_position", new double[]{actorIndex * 2.0, 64.0, 0.0});
            Vec3 start = worldPosition(relativeStart, originX, originY, originZ);
            double facing = number(actor, "facing_degrees", 0.0);

            ModelForm form = new ModelForm();
            form.name.set(actorName);
            form.model.set(modelKey);
            form.texture.set(selectedTexture);

            Replay replay = film.replays.addReplay();
            form.boneTracks.set(true);
            replay.form.set(form);
            replay.label.set(actorName);
            replay.nameTag.set(actorName);
            replay.category.set("AI Generator BBS");
            replay.enabled.set(true);
            replay.actor.set(true);
            replay.actorPickup.set(false);
            replay.shadow.set(true);

            ActorTimeline timeline = new ActorTimeline(actorId, actorName, replay);
            timeline.positions.put(0, start);
            timeline.yaws.put(0, facing);
            actorTimelines.put(actorId, timeline);
            actorIndex++;
        }

        List<JsonObject> sortedBeats = new ArrayList<>();
        for (JsonElement beatElement : beats) {
            if (beatElement.isJsonObject()) sortedBeats.add(beatElement.getAsJsonObject());
        }
        sortedBeats.sort(Comparator.comparingDouble(beat -> number(beat, "at_seconds", 0.0)));

        int totalTicks = Math.min(MAX_DURATION_TICKS, Math.max(TICKS_PER_SECOND,
            (int) Math.ceil(number(scene, "duration_seconds", 30.0) * TICKS_PER_SECOND)));

        for (JsonElement shotElement : shots) {
            if (shotElement.isJsonObject()) {
                totalTicks = Math.max(totalTicks, clampTick(number(shotElement.getAsJsonObject(), "to_seconds", 0.0)));
            }
        }

        for (JsonObject beat : sortedBeats) {
            String actorId = stringOr(beat, "actor_id", "");
            ActorTimeline timeline = actorTimelines.get(actorId);
            if (timeline == null) continue;

            int startTick = Math.min(MAX_DURATION_TICKS - 2, clampTick(number(beat, "at_seconds", 0.0)));
            int durationTicks = Math.max(2, clampTick(number(beat, "duration_seconds", 1.0)));
            int endTick = Math.min(MAX_DURATION_TICKS, startTick + durationTicks);
            totalTicks = Math.max(totalTicks, endTick);

            String action = normalizeAction(stringOr(beat, "action", "idle"));
            Vec3 current = timeline.positionAt(startTick);
            Vec3 target = current;
            if (hasVector(beat, "target_position")) {
                target = worldPosition(vector(beat, "target_position", new double[]{0, 64, 0}), originX, originY, originZ);
            } else if (isMovement(action)) {
                double yaw = timeline.yawAt(startTick);
                double distance = isRunning(action) ? 4.0 : 2.0;
                double radians = Math.toRadians(yaw);
                target = new Vec3(current.x - Math.sin(radians) * distance, current.y, current.z + Math.cos(radians) * distance);
            }

            timeline.positions.put(startTick, current);
            timeline.positions.put(endTick, target);
            if (isMovement(action) && (target.x != current.x || target.z != current.z)) {
                timeline.yaws.put(startTick, yawBetween(current, target));
            }
            double requestedFacing = number(beat, "facing_degrees", Double.NaN);
            if (!Double.isNaN(requestedFacing)) timeline.yaws.put(endTick, requestedFacing);
            else if (target.x != current.x || target.z != current.z) timeline.yaws.put(endTick, yawBetween(current, target));

            if (isRunning(action)) {
                timeline.replay.keyframes.sprinting.insert(startTick, 1.0);
                timeline.replay.keyframes.sprinting.insert(endTick, 0.0);
            }
            if (isMovement(action)) addWalkCycle(timeline, startTick, endTick, isRunning(action));
            addGesture(timeline, action, startTick, endTick);

            String dialogue = stringOr(beat, "dialogue", "");
            String description = stringOr(beat, "description", action);
            String markerText = timeline.name + ": " + (dialogue.isBlank() ? description : dialogue);
            FilmMarker marker = film.markers.addMarker(startTick);
            marker.title.set(shorten(markerText, 120));
            if (!dialogue.isBlank()) {
                SubtitleClip subtitle = new SubtitleClip();
                subtitle.title.set(shorten(timeline.name + ": " + dialogue, 180));
                subtitle.tick.set(startTick);
                subtitle.duration.set(Math.max(2, Math.min(MAX_DURATION_TICKS - startTick, endTick - startTick)));
                subtitle.layer.set(1);
                film.camera.addClip(subtitle);
            }
        }

        for (ActorTimeline timeline : actorTimelines.values()) {
            writeActorTimeline(timeline, totalTicks);
        }

        int generatedCameraShots = addCameraClips(film, shots, originX, originY, originZ, totalTicks);

        /* Subtitle clips also live in the camera timeline, so do not use camera.get().isEmpty() here. */
        if (generatedCameraShots == 0) {
            KeyframeClip fallback = new KeyframeClip();
            fallback.title.set("AI Generator BBS — общий план");
            fallback.layer.set(0);
            fallback.tick.set(0);
            fallback.duration.set(Math.max(20, totalTicks));
            Vec3 lookAt = new Vec3(originX, originY + 1.0, originZ);
            Vec3 camera = new Vec3(originX, originY + 3.0, originZ - 7.0);
            double[] angles = cameraAngles(camera, lookAt);
            insertCameraPoint(fallback, 0, camera, angles[0], angles[1], 70);
            insertCameraPoint(fallback, Math.max(20, totalTicks), camera, angles[0], angles[1], 70);
            film.camera.addClip(fallback);
        }


        SceneAudioClip generatedAudioClip=null;
        String attachedReplayId="";
        if(selectedAudio!=null){
            double start=options.audioStartSeconds();
            if(!Double.isFinite(start)||start<0.0D||start>500.0D) throw new IOException("Время начала звука должно быть в пределах 0–500 секунд.");
            int startTick=clampTick(start);
            if(startTick>=totalTicks) throw new IOException("Звук начинается после окончания сцены. Увеличь длительность сцены или измени время начала звука.");
            String requestedActorId=options.audioActorId()==null?"":options.audioActorId().trim();
            if(!requestedActorId.isBlank()){
                ActorTimeline attachedTimeline=actorTimelines.get(requestedActorId);
                if(attachedTimeline==null) throw new IOException("Персонаж, выбранный источником звука, не найден в текущем сценарии. Открой «Настройка звука сцены» и выбери персонажа ещё раз.");
                attachedReplayId=attachedTimeline.replay.getId();
            }
            generatedAudioClip=new SceneAudioClip();
            generatedAudioClip.title.set("AI Generator BBS — "+selectedAudio.path);
            generatedAudioClip.audio.set(selectedAudio); generatedAudioClip.offset.set(0);
            generatedAudioClip.volume.set((float)clamp(options.audioVolume(),0.0D,1.0D));
            generatedAudioClip.looping.set(options.audioLooping()); generatedAudioClip.actorId.set(attachedReplayId);
            generatedAudioClip.maxDistance.set((float)clamp(options.audioMaxDistance(),1.0D,256.0D));
            generatedAudioClip.layer.set(2); generatedAudioClip.tick.set(startTick);
            generatedAudioClip.duration.set(Math.max(1,totalTicks-startTick)); film.camera.addClip(generatedAudioClip);
        }
        String finalFilmId = filmId;
        File savedFile = manager.getFile(finalFilmId);
        if (!manager.save(finalFilmId, film.toData().asMap())) {
            throw new IOException("BBS не смог сохранить фильм в " + savedFile.getAbsolutePath());
        }

        /* Do not report success until the native .dat exists and BBS can load it again. */
        if (savedFile == null || !savedFile.isFile() || savedFile.length() <= 0) {
            throw new IOException("BBS сообщил об успешном сохранении, но файл фильма не появился или пуст: "
                + (savedFile == null ? "<null>" : savedFile.getAbsolutePath()));
        }

        Film reopened = manager.load(finalFilmId);
        if (reopened == null) {
            throw new IOException("Файл " + savedFile.getAbsolutePath()
                + " создан, но BBS не смог повторно открыть его. Проверь лог latest.log.");
        }

        int savedActorCount = reopened.replays.getList().size();
        if (savedActorCount != actorTimelines.size()) {
            throw new IOException("Проверка .dat не прошла: записано персонажей " + savedActorCount
                + " из " + actorTimelines.size() + ".");
        }
        for (Replay replay : reopened.replays.getList()) {
            if (replay.keyframes.x.isEmpty() || replay.keyframes.y.isEmpty() || replay.keyframes.z.isEmpty()) {
                throw new IOException("У персонажа «" + replay.label.get()
                    + "» нет позиционных keyframes. Фильм не считается готовым к редактированию.");
            }
        }

        int savedDurationTicks = reopened.calculateDuration();
        if (savedDurationTicks < totalTicks - 1) {
            throw new IOException("Проверка таймлайна не прошла: в .dat записано " + savedDurationTicks
                + " тиков вместо " + totalTicks + ". Проверь keyframes BBS.");
        }

        int savedCameraClips = reopened.camera.get().size();

        long savedAudioClipCount=reopened.camera.get().stream().filter(SceneAudioClip.class::isInstance).count();
        if((generatedAudioClip==null&&savedAudioClipCount!=0L)||(generatedAudioClip!=null&&savedAudioClipCount!=1L))
            throw new IOException("Проверка аудиодорожки не прошла: в сохранённом .dat найдено "+savedAudioClipCount+" клипов звука.");
        if(generatedAudioClip!=null){
            SceneAudioClip savedAudioClip=reopened.camera.get().stream().filter(SceneAudioClip.class::isInstance)
                .map(SceneAudioClip.class::cast).findFirst().orElseThrow();
            if(!selectedAudio.equals(savedAudioClip.audio.get())||savedAudioClip.looping.get()!=options.audioLooping()
                ||!attachedReplayId.equals(savedAudioClip.actorId.get())
                ||savedAudioClip.tick.get().intValue()!=generatedAudioClip.tick.get().intValue())
                throw new IOException("BBS сохранил фильм, но параметры звукового клипа не прошли проверку повторной загрузки.");
        }
        Path sourceSidecar = savedFile.toPath().resolveSibling(
            savedFile.getName().substring(0, savedFile.getName().length() - 4) + ".ai.json");
        boolean sourceJsonSaved = false;
        try {
            Files.writeString(sourceSidecar, json, java.nio.charset.StandardCharsets.UTF_8);
            sourceJsonSaved = true;
        } catch (IOException ignored) {
            /* The native BBS film is already saved and verified; source JSON is a convenience sidecar. */
        }

        return new FilmResult(title, finalFilmId, savedFile.toPath().toAbsolutePath(),
            savedActorCount, savedCameraClips, savedDurationTicks / (double) TICKS_PER_SECOND,
            options.projectFolder() == null ? "" : options.projectFolder(), modelKey, selectedTexture.toString(),
            savedDurationTicks, sourceJsonSaved ? sourceSidecar.toAbsolutePath() : null,
            generatedAudioClip==null?0:1,selectedAudio==null?"":selectedAudio.toString(),
            generatedAudioClip!=null&&options.audioLooping(),attachedReplayId);
    }

    @SuppressWarnings("unchecked")
    private static void writeActorTimeline(ActorTimeline timeline, int totalTicks) {
        Replay replay = timeline.replay;
        replay.keyframes.grounded.insert(0, 1.0);
        replay.keyframes.grounded.insert(totalTicks, 1.0);

        timeline.positions.putIfAbsent(totalTicks, timeline.positionAt(totalTicks));
        timeline.yaws.putIfAbsent(totalTicks, timeline.yawAt(totalTicks));
        for (Map.Entry<Integer, Vec3> entry : timeline.positions.entrySet()) {
            int tick = entry.getKey();
            Vec3 position = entry.getValue();
            replay.keyframes.x.insert(tick, position.x);
            replay.keyframes.y.insert(tick, position.y);
            replay.keyframes.z.insert(tick, position.z);
        }
        for (Map.Entry<Integer, Double> entry : timeline.yaws.entrySet()) {
            replay.keyframes.yaw.insert(entry.getKey(), entry.getValue());
            replay.keyframes.headYaw.insert(entry.getKey(), entry.getValue());
            replay.keyframes.bodyYaw.insert(entry.getKey(), entry.getValue());
        }

        for (Map.Entry<String, NavigableMap<Integer, PoseTransform>> track : timeline.poseTracks.entrySet()) {
            KeyframeChannel<PoseTransform> channel = replay.properties.getOrCreate(
                (ModelForm) replay.form.get(), TrackId.bone("", track.getKey()));
            if (channel == null) continue;
            for (Map.Entry<Integer, PoseTransform> point : track.getValue().entrySet()) {
                channel.insert(point.getKey(), point.getValue());
            }
        }
    }

    private static void addWalkCycle(ActorTimeline timeline, int startTick, int endTick, boolean running) {
        if (endTick <= startTick) return;
        double amplitude = running ? 0.95 : 0.58;
        for (int tick = startTick; tick <= endTick; tick += 4) {
            double phase = (tick - startTick) * (running ? 0.48 : 0.34);
            double swing = Math.sin(phase) * amplitude;
            putPose(timeline, "left_leg", tick, swing, 0, 0);
            putPose(timeline, "right_leg", tick, -swing, 0, 0);
            /* Arms swing opposite to the legs, making movement read as a walk rather than a slide. */
            putPose(timeline, "left_arm", tick, -swing * 0.42, 0, 0);
            putPose(timeline, "right_arm", tick, swing * 0.42, 0, 0);
            putPose(timeline, "torso", tick, Math.abs(swing) * 0.035, 0, 0);
        }
        putPose(timeline, "left_leg", endTick, 0, 0, 0);
        putPose(timeline, "right_leg", endTick, 0, 0, 0);
        putPose(timeline, "left_arm", endTick, 0, 0, 0);
        putPose(timeline, "right_arm", endTick, 0, 0, 0);
        putPose(timeline, "torso", endTick, 0, 0, 0);
    }

    private static void addGesture(ActorTimeline timeline, String action, int startTick, int endTick) {
        int mid = Math.min(endTick, startTick + Math.max(2, (endTick - startTick) / 2));
        switch (action) {
            case "wave", "greet", "greeting" -> {
                /* Several alternating wrist/arm angles produce a visible wave instead of one static pose. */
                putPose(timeline, "right_arm", startTick, -2.35, 0, -0.42);
                int span = Math.max(2, endTick - startTick);
                for (int i = 1; i <= 4; i++) {
                    int tick = Math.min(endTick, startTick + Math.round(span * i / 5.0f));
                    putPose(timeline, "right_arm", tick, -2.45, 0, i % 2 == 0 ? 0.38 : -0.38);
                }
                putPose(timeline, "right_arm", endTick, 0, 0, 0);
            }
            case "point", "pointing" -> {
                putPose(timeline, "right_arm", startTick, -1.45, 0, -0.18);
                putPose(timeline, "right_arm", endTick, 0, 0, 0);
            }
            case "handshake", "shake_hands", "shake_hand" -> {
                putPose(timeline, "right_arm", startTick, -1.05, 0, -0.08);
                putPose(timeline, "right_arm", mid, -1.18, 0, -0.08);
                putPose(timeline, "right_arm", endTick, 0, 0, 0);
            }
            case "talk", "speak", "discuss", "gesture" -> {
                putPose(timeline, "right_arm", startTick, -0.72, 0, -0.22);
                putPose(timeline, "right_arm", mid, -0.48, 0, -0.34);
                putPose(timeline, "right_arm", endTick, 0, 0, 0);
            }
            case "cheer", "celebrate", "victory" -> {
                putPose(timeline, "right_arm", startTick, -2.9, 0, -0.25);
                putPose(timeline, "left_arm", startTick, -2.9, 0, 0.25);
                putPose(timeline, "right_arm", endTick, 0, 0, 0);
                putPose(timeline, "left_arm", endTick, 0, 0, 0);
            }
            case "clap", "applause" -> {
                putPose(timeline, "right_arm", startTick, -1.05, 0, -0.15);
                putPose(timeline, "left_arm", startTick, -1.05, 0, 0.15);
                putPose(timeline, "right_arm", mid, -1.25, 0, -0.15);
                putPose(timeline, "left_arm", mid, -1.25, 0, 0.15);
                putPose(timeline, "right_arm", endTick, 0, 0, 0);
                putPose(timeline, "left_arm", endTick, 0, 0, 0);
            }
            case "salute" -> {
                putPose(timeline, "right_arm", startTick, -2.45, 0, -0.55);
                putPose(timeline, "right_arm", endTick, 0, 0, 0);
            }
            case "sit" -> {
                /* BBS player rig names the torso bone "torso" (not "body"). */
                putPose(timeline, "torso", startTick, 0.22, 0, 0);
                putPose(timeline, "left_leg", startTick, 1.05, 0, 0);
                putPose(timeline, "right_leg", startTick, 1.05, 0, 0);
                putPose(timeline, "torso", endTick, 0, 0, 0);
                putPose(timeline, "left_leg", endTick, 0, 0, 0);
                putPose(timeline, "right_leg", endTick, 0, 0, 0);
            }
            case "stand" -> {
                putPose(timeline, "torso", startTick, 0, 0, 0);
                putPose(timeline, "left_leg", startTick, 0, 0, 0);
                putPose(timeline, "right_leg", startTick, 0, 0, 0);
                putPose(timeline, "right_arm", startTick, 0, 0, 0);
                putPose(timeline, "left_arm", startTick, 0, 0, 0);
            }
            case "nod" -> {
                putPose(timeline, "head", startTick, -0.12, 0, 0);
                putPose(timeline, "head", mid, 0.24, 0, 0);
                putPose(timeline, "head", endTick, 0, 0, 0);
            }
            default -> { /* Actions without a mapped limb pose still get timeline markers and movement. */ }
        }
    }

    private static void putPose(ActorTimeline timeline, String bone, int tick, double rx, double ry, double rz) {
        PoseTransform pose = new PoseTransform();
        pose.rotate.set((float) rx, (float) ry, (float) rz);
        NavigableMap<Integer, PoseTransform> track = timeline.poseTracks.computeIfAbsent(bone, key -> new TreeMap<>());
        track.putIfAbsent(0, new PoseTransform());
        track.put(tick, pose);
    }

    private static int addCameraClips(Film film, JsonArray shots, double originX, double originY,
                                      double originZ, int totalTicks) {
        List<JsonObject> ordered = new ArrayList<>();
        for (JsonElement element : shots) if (element.isJsonObject()) ordered.add(element.getAsJsonObject());
        ordered.sort(Comparator.comparingDouble(shot -> number(shot, "from_seconds", 0.0)));

        int added = 0;
        for (int i = 0; i < ordered.size(); i++) {
            JsonObject shot = ordered.get(i);
            int from = Math.min(MAX_DURATION_TICKS - 2, clampTick(number(shot, "from_seconds", 0.0)));
            int to = Math.max(from + 2, clampTick(number(shot, "to_seconds", (from / 20.0) + 5.0)));
            to = Math.min(MAX_DURATION_TICKS, to);
            int duration = Math.max(2, to - from);

            Vec3 cameraStart = worldPosition(vector(shot, "camera_position", new double[]{0, 67, -6}), originX, originY, originZ);
            Vec3 targetStart = worldPosition(vector(shot, "look_at", new double[]{0, 65, 0}), originX, originY, originZ);
            Vec3 cameraEnd = hasVector(shot, "camera_position_end")
                ? worldPosition(vector(shot, "camera_position_end", new double[]{0, 67, -6}), originX, originY, originZ)
                : cameraStart;
            Vec3 targetEnd = hasVector(shot, "look_at_end")
                ? worldPosition(vector(shot, "look_at_end", new double[]{0, 65, 0}), originX, originY, originZ)
                : targetStart;

            double[] startAngles = cameraAngles(cameraStart, targetStart);
            double[] endAngles = cameraAngles(cameraEnd, targetEnd);
            endAngles[0] = unwrapYaw(startAngles[0], endAngles[0]);
            double fov = clamp(number(shot, "fov", 70.0), 25, 110);

            KeyframeClip clip = new KeyframeClip();
            clip.title.set("AI: " + stringOr(shot, "shot_type", "camera shot"));
            clip.layer.set(0);
            clip.tick.set(from);
            clip.duration.set(duration);
            insertCameraPoint(clip, 0, cameraStart, startAngles[0], startAngles[1], fov);
            insertCameraPoint(clip, duration, cameraEnd, endAngles[0], endAngles[1], fov);
            film.camera.addClip(clip);
            added++;
        }
        return added;
    }

    private static void insertCameraPoint(KeyframeClip clip, int tick, Vec3 point,
                                          double yaw, double pitch, double fov) {
        clip.x.insert(tick, point.x);
        clip.y.insert(tick, point.y);
        clip.z.insert(tick, point.z);
        clip.yaw.insert(tick, yaw);
        clip.pitch.insert(tick, pitch);
        clip.roll.insert(tick, 0.0);
        clip.fov.insert(tick, fov);
    }

    private static double[] cameraAngles(Vec3 camera, Vec3 target) {
        double dx = target.x - camera.x;
        double dy = target.y - camera.y;
        double dz = target.z - camera.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        double yaw = Math.toDegrees(Math.atan2(-dx, dz));
        double pitch = -Math.toDegrees(Math.atan2(dy, horizontal));
        return new double[]{yaw, pitch};
    }

    private static double unwrapYaw(double start, double end) {
        while (end - start > 180) end -= 360;
        while (end - start < -180) end += 360;
        return end;
    }

    private static boolean isMovement(String action) {
        return action.equals("walk") || isRunning(action) || action.equals("approach")
            || action.equals("move") || action.equals("walking");
    }

    private static boolean isRunning(String action) {
        return action.equals("run") || action.equals("running");
    }

    private static String normalizeAction(String action) {
        return action.toLowerCase(Locale.ROOT).trim().replaceAll("[^\\p{L}\\p{N}]+", "_").replaceAll("^_+|_+$", "");
    }

    private static Vec3 worldPosition(double[] value, double originX, double originY, double originZ) {
        return new Vec3(originX + value[0], originY + (value[1] - 64.0), originZ + value[2]);
    }

    private static double yawBetween(Vec3 from, Vec3 to) {
        return Math.toDegrees(Math.atan2(-(to.x - from.x), to.z - from.z));
    }

    private static boolean hasVector(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonArray() && object.getAsJsonArray(key).size() >= 3;
    }

    private static double[] vector(JsonObject object, String key, double[] fallback) {
        if (!hasVector(object, key)) return fallback;
        JsonArray array = object.getAsJsonArray(key);
        double[] result = new double[3];
        for (int i = 0; i < 3; i++) {
            JsonElement element = array.get(i);
            if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) return fallback;
            result[i] = element.getAsDouble();
        }
        return result;
    }

    private static JsonArray array(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : new JsonArray();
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

    private static String stringOr(JsonObject object, String key, String fallback) {
        try {
            JsonElement element = object.get(key);
            return element != null && element.isJsonPrimitive() ? element.getAsString() : fallback;
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static int clampTick(double seconds) {
        if (Double.isNaN(seconds) || Double.isInfinite(seconds)) return 0;
        return (int) clamp(Math.round(seconds * TICKS_PER_SECOND), 0, MAX_DURATION_TICKS);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String safeOptionText(String value, int maxLength, String fallback) {
        String cleaned = value == null ? "" : value.trim().replace('\u0000', ' ');
        if (cleaned.isBlank()) cleaned = fallback;
        if (cleaned.length() > maxLength) cleaned = cleaned.substring(0, maxLength);
        return cleaned;
    }

    private static String cleanFileName(String value) {
        if (value == null) return "";
        String cleaned = value.trim().replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*]", "_")
            .replaceAll("\\s+", " ").replaceAll("^[. ]+|[. ]+$", "");
        if (cleaned.length() > 80) cleaned = cleaned.substring(0, 80).trim();
        return cleaned;
    }

    private static String uniqueFilmId(FilmManager manager, String baseId) {
        String candidate = baseId;
        int suffix = 2;
        while (manager.exists(candidate)) {
            int slash = baseId.lastIndexOf('/');
            String parent = slash >= 0 ? baseId.substring(0, slash + 1) : "";
            String name = slash >= 0 ? baseId.substring(slash + 1) : baseId;
            candidate = parent + name + " (" + suffix++ + ")";
        }
        return candidate;
    }

    private static String slug(String title) {
        String value = title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}_-]+", "_")
            .replaceAll("^_+|_+$", "");
        if (value.isBlank()) value = "scene";
        return value.length() > 48 ? value.substring(0, 48) : value;
    }

    private static String shorten(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    private static final class ActorTimeline {
        final String id;
        final String name;
        final Replay replay;
        final NavigableMap<Integer, Vec3> positions = new TreeMap<>();
        final NavigableMap<Integer, Double> yaws = new TreeMap<>();
        final Map<String, NavigableMap<Integer, PoseTransform>> poseTracks = new HashMap<>();

        ActorTimeline(String id, String name, Replay replay) {
            this.id = id;
            this.name = name;
            this.replay = replay;
        }

        Vec3 positionAt(int tick) {
            Map.Entry<Integer, Vec3> before = positions.floorEntry(tick);
            Map.Entry<Integer, Vec3> after = positions.ceilingEntry(tick);
            if (before == null) return after == null ? new Vec3(0, 64, 0) : after.getValue();
            if (after == null || before.getKey().equals(after.getKey())) return before.getValue();

            double progress = (tick - before.getKey()) / (double) (after.getKey() - before.getKey());
            Vec3 a = before.getValue();
            Vec3 b = after.getValue();
            return new Vec3(
                a.x + (b.x - a.x) * progress,
                a.y + (b.y - a.y) * progress,
                a.z + (b.z - a.z) * progress
            );
        }

        double yawAt(int tick) {
            Map.Entry<Integer, Double> before = yaws.floorEntry(tick);
            Map.Entry<Integer, Double> after = yaws.ceilingEntry(tick);
            if (before == null) return after == null ? 0 : after.getValue();
            if (after == null || before.getKey().equals(after.getKey())) return before.getValue();

            double from = before.getValue();
            double to = after.getValue();
            while (to - from > 180) to -= 360;
            while (to - from < -180) to += 360;
            double progress = (tick - before.getKey()) / (double) (after.getKey() - before.getKey());
            return from + (to - from) * progress;
        }
    }

    private record Vec3(double x, double y, double z) {}

    record ExportOptions(String projectFolder,String sceneTitle,String actorModel,String actorTexture,
        String audioLink,boolean audioLooping,double audioStartSeconds,String audioActorId,double audioMaxDistance,double audioVolume){
        static ExportOptions defaults(){return new ExportOptions("","",DEFAULT_MODEL,"assets:"+DEFAULT_TEXTURE,"",false,0.0D,"",32.0D,1.0D);}
    }
    record FilmResult(String title,String id,java.nio.file.Path file,int actorCount,int cameraClipCount,double durationSeconds,
        String projectFolder,String actorModel,String actorTexture,int durationTicks,java.nio.file.Path sourceJsonFile,
        int audioClipCount,String audioFile,boolean audioLooping,String audioActorId){}
}
