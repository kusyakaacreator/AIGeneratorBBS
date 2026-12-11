package ru.oliver.bbsaiscene;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.BBSModClient;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.dashboard.panels.UIDashboardPanel;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UITexturePicker;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextarea;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIStringOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.utils.UIText;
import mchorse.bbs_mod.ui.forms.editors.panels.widgets.UIModelPicker;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Native BBS dashboard tab for AI Generator BBS. */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class AiSceneGeneratorPanel extends UIDashboardPanel {
    private final UITextarea promptBox;
    private final UITextarea resultBox;
    private final UIText status;
    private final UITextbox endpointBox;
    private final UITextbox aiModelBox;
    private final UITextbox apiKeyBox;
    private final UITextbox sceneTitleBox;
    private final UITextbox projectNameBox;
    private final UITextbox actorModelBox;
    private final UITextbox actorTextureBox;
    private final UIButton projectButton;
    private final UIButton generateButton;
    private final UIButton createFilmButton;
    private final UIButton audioButton;

    private String selectedProjectFolder = "";
    private String audioLink = "";
    private String audioActorId = "";
    private boolean audioLooping;
    private double audioStartSeconds;
    private double audioMaxDistance = 32.0D;
    private double audioVolume = 1.0D;
    private volatile String lastJson = "";
    private volatile String lastPrompt = "";
    private volatile boolean generating;

    public AiSceneGeneratorPanel(UIDashboard dashboard) {
        super(dashboard);
        AiSceneConfig config = AiSceneConfig.load();
        selectedProjectFolder = config.projectFolder;
        audioLink = config.audioLink;
        audioActorId = config.audioActorId;
        audioLooping = config.audioLooping;
        audioStartSeconds = config.audioStartSeconds;
        audioMaxDistance = config.audioMaxDistance;
        audioVolume = config.audioVolume;

        UIText heading = new UIText("AI Generator BBS");
        heading.color(0xFFFFFFFF, true);
        place(heading, 18, 12, 0.95F, 26);
        add(heading);

        UIText help = new UIText("Опиши сцену до 10 000 тиков (500 секунд). Фильм сохранится в проект BBS; каждого персонажа можно редактировать отдельно.");
        place(help, 18, 40, 0.95F, 34);
        add(help);

        UIText promptLabel = new UIText("ОПИСАНИЕ СЦЕНЫ");
        place(promptLabel, 18, 76, 0.95F, 18);
        add(promptLabel);

        promptBox = new UITextarea(text -> {});
        promptBox.background(true).wrap().padding(6);
        promptBox.setText("Два политика встречаются возле здания парламента. Они идут навстречу друг другу, пожимают руки, обмениваются парой фраз, затем один поворачивается к журналистам и делает короткое заявление. Используй общий план, средний план рукопожатия и крупный план выступающего.");
        place(promptBox, 18, 98, 0.95F, 0.16F);
        add(promptBox);

        UIText projectLabel = new UIText("ПРОЕКТ BBS И НАЗВАНИЕ СЦЕНЫ");
        place(projectLabel, 18, 0.36F, 0.95F, 18);
        add(projectLabel);

        projectButton = new UIButton(IKey.raw("Проект: основная библиотека"), button -> chooseProject());
        place(projectButton, 18, 0.395F, 205, 25);
        add(projectButton);
        updateProjectButton();

        UIButton refreshProjects = new UIButton(IKey.raw("Обновить"), button -> chooseProject());
        place(refreshProjects, 230, 0.395F, 86, 25);
        add(refreshProjects);

        sceneTitleBox = new UITextbox();
        sceneTitleBox.background(true).border().placeholder(IKey.raw("Своё название сценки / фильма"));
        sceneTitleBox.setText(config.sceneTitle);
        place(sceneTitleBox, 0.335F, 0.395F, 0.58F, 25);
        add(sceneTitleBox);

        UIText newProjectLabel = new UIText("ИЛИ СОЗДАЙ НОВЫЙ ПРОЕКТ В БИБЛИОТЕКЕ BBS");
        place(newProjectLabel, 18, 0.435F, 0.95F, 18);
        add(newProjectLabel);

        projectNameBox = new UITextbox();
        projectNameBox.background(true).border().placeholder(IKey.raw("Название нового проекта"));
        projectNameBox.setText(config.projectName);
        place(projectNameBox, 18, 0.465F, 0.63F, 25);
        add(projectNameBox);

        UIButton createProjectButton = new UIButton(IKey.raw("Создать проект"), button -> createProject());
        place(createProjectButton, 0.67F, 0.465F, 0.27F, 25);
        add(createProjectButton);

        UIText appearanceLabel = new UIText("ВНЕШНОСТЬ ПЕРСОНАЖЕЙ (МОЖНО ИЗМЕНИТЬ ПОЗЖЕ В BBS)");
        place(appearanceLabel, 18, 0.51F, 0.95F, 18);
        add(appearanceLabel);

        actorModelBox = new UITextbox();
        actorModelBox.background(true).border().placeholder(IKey.raw("Модель BBS, например player/steve"));
        actorModelBox.setText(config.actorModel);
        place(actorModelBox, 18, 0.545F, 0.27F, 25);
        add(actorModelBox);

        UIButton pickModel = new UIButton(IKey.raw("Выбрать модель"), button -> chooseModel());
        place(pickModel, 0.30F, 0.545F, 112, 25);
        add(pickModel);

        actorTextureBox = new UITextbox();
        actorTextureBox.background(true).border().placeholder(IKey.raw("Путь текстуры / скина BBS"));
        actorTextureBox.setText(config.actorTexture);
        place(actorTextureBox, 0.49F, 0.545F, 0.27F, 25);
        add(actorTextureBox);

        UIButton pickTexture = new UIButton(IKey.raw("Выбрать скин"), button -> chooseTexture());
        place(pickTexture, 0.78F, 0.545F, 106, 25);
        add(pickTexture);

        UIText settingsLabel = new UIText("ПОДКЛЮЧЕНИЕ К AI");
        place(settingsLabel, 18, 0.60F, 0.95F, 18);
        add(settingsLabel);

        endpointBox = new UITextbox();
        endpointBox.background(true).border().placeholder(IKey.raw("Адрес OpenAI-совместимого Chat Completions API"));
        endpointBox.setText(config.endpoint);
        place(endpointBox, 18, 0.635F, 0.48F, 24);
        add(endpointBox);

        aiModelBox = new UITextbox();
        aiModelBox.background(true).border().placeholder(IKey.raw("AI-модель, например gpt-4o-mini"));
        aiModelBox.setText(config.model);
        place(aiModelBox, 0.52F, 0.635F, 0.20F, 24);
        add(aiModelBox);

        apiKeyBox = new UITextbox();
        apiKeyBox.background(true).border().placeholder(IKey.raw("Новый API-ключ (пусто = использовать сохранённый)"));
        apiKeyBox.setText("");
        place(apiKeyBox, 18, 0.675F, 0.70F, 24);
        add(apiKeyBox);

        generateButton = new UIButton(IKey.raw("Создать сцену"), button -> generateScene());
        place(generateButton, 18, 0.725F, 130, 26);
        add(generateButton);

        UIButton saveSettings = new UIButton(IKey.raw("Сохранить настройки"), button -> saveSettings());
        place(saveSettings, 156, 0.725F, 150, 26);
        add(saveSettings);

        UIButton copy = new UIButton(IKey.raw("Копировать JSON"), button -> copyJson());
        place(copy, 314, 0.725F, 120, 26);
        add(copy);

        createFilmButton = new UIButton(IKey.raw("Сохранить в проект"), button -> createFilmFromJson());
        createFilmButton.setEnabled(false);
        place(createFilmButton, 442, 0.725F, 142, 26);
        add(createFilmButton);

        audioButton = new UIButton(IKey.raw("Настроить звук"), button -> openAudioSettings());
        place(audioButton, 592, 0.725F, 132, 26);
        add(audioButton);
        updateAudioButton();

        UIButton testFilmButton = new UIButton(IKey.raw("Тестовый фильм"), button -> createTestFilm());
        place(testFilmButton, 18, 0.775F, 142, 26);
        add(testFilmButton);

        status = new UIText("Выбери папку BBS, задай название и внешний вид персонажей. Тестовый фильм работает без API-ключа.");
        place(status, 170, 0.775F, 0.72F, 30);
        add(status);

        UIText resultLabel = new UIText("РЕЗУЛЬТАТ СЦЕНАРИЯ (JSON)");
        place(resultLabel, 18, 0.835F, 0.95F, 18);
        add(resultLabel);

        resultBox = new UITextarea(text -> {});
        resultBox.background(true).wrap().padding(6);
        resultBox.setText("Здесь появится сценарий. После создания фильм сохранится в выбранную папку BBS.");
        resultBox.setEnabled(false);
        place(resultBox, 18, 0.87F, 0.95F, 0.12F);
        add(resultBox);
    }

    private void place(UIElement element, float x, float y, float width, float height) {
        element.relative(this);
        if (isPixelValue(x)) element.x((int) x); else element.x(x);
        if (isPixelValue(y)) element.y((int) y); else element.y(y);
        if (isPixelValue(width)) element.w((int) width); else element.w(width);
        if (isPixelValue(height)) element.h((int) height); else element.h(height);
    }

    private static boolean isPixelValue(float value) {
        return value >= 1.0F && value == (int) value;
    }

    private void updateProjectButton() {
        String label = selectedProjectFolder == null || selectedProjectFolder.isBlank()
            ? "Проект: основная библиотека" : "Проект: " + selectedProjectFolder;
        projectButton.label = IKey.raw(label);
    }


    private void updateAudioButton() {
        String label = audioLink == null || audioLink.isBlank() ? "Звук: выкл." : "Звук: " + audioFileName(audioLink);
        audioButton.label = IKey.raw(label);
    }
    private void openAudioSettings() {
        List<AiSceneAudioOverlay.ActorChoice> choices = readActorChoices(lastJson);
        AiSceneAudioOverlay.Settings current = new AiSceneAudioOverlay.Settings(audioLink,audioLooping,audioStartSeconds,audioActorId,audioMaxDistance,audioVolume);
        AiSceneAudioOverlay overlay = new AiSceneAudioOverlay(getContext(),current,choices,selected -> {
            audioLink=selected.soundLink(); audioLooping=selected.looping(); audioStartSeconds=selected.startSeconds();
            audioActorId=selected.actorId(); audioMaxDistance=selected.maxDistance(); audioVolume=selected.volume();
            updateAudioButton();
            try { currentConfig().save(); status.text(audioLink.isBlank()?"Звуковая дорожка выключена. Настройки сохранены.":"Настройки звука сохранены. BBS добавит нативный аудиоклип в таймлайн фильма."); }
            catch(Exception exception){status.text("Настройки звука применены, но не удалось сохранить конфиг: "+safeMessage(exception));}
        });
        UIOverlay.addOverlay(getContext(),overlay);
    }
    private static List<AiSceneAudioOverlay.ActorChoice> readActorChoices(String json) {
        if(json==null||json.isBlank()) return List.of();
        try {
            JsonObject root=JsonParser.parseString(json).getAsJsonObject();
            JsonArray actors=root.has("actors")&&root.get("actors").isJsonArray()?root.getAsJsonArray("actors"):new JsonArray();
            List<AiSceneAudioOverlay.ActorChoice> choices=new ArrayList<>();
            for(int i=0;i<actors.size()&&i<80;i++){
                JsonElement el=actors.get(i); if(!el.isJsonObject()) continue; JsonObject actor=el.getAsJsonObject();
                String id=actor.has("id")?actor.get("id").getAsString():"actor_"+i;
                String name=actor.has("name")?actor.get("name").getAsString():"Персонаж "+(i+1);
                if(!id.isBlank()) choices.add(new AiSceneAudioOverlay.ActorChoice(id,name));
            }
            return choices;
        } catch(RuntimeException ignored){return List.of();}
    }
    private static String audioFileName(String link) {
        String value=link==null?"":link; int slash=Math.max(value.lastIndexOf('/'),value.lastIndexOf('\\'));
        String name=slash>=0?value.substring(slash+1):value; return name.length()>17?name.substring(0,14)+"…":name;
    }
    private void chooseProject() {
        try {
            List<String> projects = BbsProjectFolders.listExistingProjects();
            UIStringOverlayPanel picker = new UIStringOverlayPanel(
                IKey.raw("Выбери папку проекта из библиотеки фильмов BBS"), true, projects, selected -> {
                    selectedProjectFolder = selected == null ? "" : selected;
                    projectNameBox.setText(selectedProjectFolder.isBlank()
                        ? "" : selectedProjectFolder.substring(selectedProjectFolder.lastIndexOf('/') + 1));
                    updateProjectButton();
                    status.text(selectedProjectFolder.isBlank()
                        ? "Выбрана основная библиотека BBS."
                        : "Сценка будет сохранена в проект: " + selectedProjectFolder);
                });
            picker.set(selectedProjectFolder);
            dashboard.overlay.add(picker);
            if (projects.isEmpty()) {
                status.text("В библиотеке BBS пока нет папок проектов. Фильм можно сохранить в основную библиотеку.");
            }
        } catch (Exception exception) {
            status.text("Не удалось прочитать проекты BBS: " + safeMessage(exception));
        }
    }

    private void createProject() {
        try {
            String created = BbsProjectFolders.createProject(projectNameBox.getText());
            selectedProjectFolder = created;
            projectNameBox.setText(created.substring(created.lastIndexOf('/') + 1));
            updateProjectButton();
            currentConfig().save();
            status.text("Проект «" + created + "» создан в библиотеке фильмов BBS и выбран для сохранения сцен.");
        } catch (Exception exception) {
            status.text("Не удалось создать проект: " + safeMessage(exception));
        }
    }

    private void chooseModel() {
        try {
            if (BBSModClient.getModels() == null) {
                status.text("Менеджер моделей BBS ещё не загружен. Открой редактор BBS и попробуй снова.");
                return;
            }

            UIModelPicker.open(getContext(), actorModelBox.getText().trim(), selected -> {
                if (selected == null || selected.isBlank()) return;
                actorModelBox.setText(selected);
                status.text("Выбрана модель BBS: " + selected);
            });
        } catch (Exception exception) {
            status.text("Не удалось открыть штатный обозреватель моделей BBS: " + safeMessage(exception));
        }
    }

    private void chooseTexture() {
        try {
            if (BBSMod.getProvider() == null) {
                status.text("Провайдер ресурсов BBS ещё не загружен. Перезайди в мир и попробуй снова.");
                return;
            }

            Link current = actorTextureBox.getText().isBlank()
                ? Link.assets("models/player/steve/steve.png")
                : Link.create(actorTextureBox.getText().trim());

            UITexturePicker picker = UITexturePicker.open(getContext(), current, selected -> {
                if (selected == null) return;
                actorTextureBox.setText(selected.toString());
                status.text("Выбрана текстура/скин BBS: " + selected);
            });

            if (picker == null) {
                status.text("Обозреватель текстур BBS уже открыт. Закрой его, чтобы открыть снова.");
                return;
            }

            picker.withModelPreview(actorModelBox.getText().trim());
            status.text("Открыт штатный обозреватель ресурсов BBS. Выбери PNG-текстуру или скин.");
        } catch (Exception exception) {
            status.text("Не удалось открыть обозреватель текстур BBS: " + safeMessage(exception));
        }
    }

    private void saveSettings() {
        try {
            currentConfig().save();
            apiKeyBox.setText("");
            status.text("Настройки проекта, внешнего вида и AI сохранены в config/ai-generator-bbs.json.");
        } catch (Exception exception) {
            status.text("Не удалось сохранить настройки: " + safeMessage(exception));
        }
    }

    private AiSceneConfig currentConfig() {
        AiSceneConfig config = new AiSceneConfig();
        config.endpoint = endpointBox.getText().trim();
        config.model = aiModelBox.getText().trim();
        String newKey = apiKeyBox.getText().trim();
        config.apiKey = newKey.isBlank() ? AiSceneConfig.load().apiKey : newKey;
        config.projectFolder = selectedProjectFolder == null ? "" : selectedProjectFolder;
        config.projectName = projectNameBox.getText().trim();
        config.sceneTitle = sceneTitleBox.getText().trim();
        config.actorModel = actorModelBox.getText().trim();
        config.actorTexture = actorTextureBox.getText().trim();
        config.audioLink=audioLink==null?"":audioLink;
        config.audioActorId=audioActorId==null?"":audioActorId;
        config.audioLooping=audioLooping; config.audioStartSeconds=audioStartSeconds;
        config.audioMaxDistance=audioMaxDistance; config.audioVolume=audioVolume;
        return config;
    }

    private NativeFilmBuilder.ExportOptions currentExportOptions() {
        return new NativeFilmBuilder.ExportOptions(
            selectedProjectFolder,
            sceneTitleBox.getText().trim(),
            actorModelBox.getText().trim(),
            actorTextureBox.getText().trim(), audioLink, audioLooping, audioStartSeconds, audioActorId, audioMaxDistance, audioVolume
        );
    }

    private void generateScene() {
        if (generating) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) {
            status.text("Сначала войди в одиночный или сетевой мир. Проект выбирается из библиотеки фильмов текущего мира BBS.");
            return;
        }

        String prompt = promptBox.getText().trim();
        if (prompt.isEmpty()) {
            status.text("Сначала опиши сцену.");
            return;
        }

        AiSceneConfig config = currentConfig();
        if (config.apiKey.isBlank() && config.endpoint.toLowerCase(java.util.Locale.ROOT).contains("api.openai.com")) {
            status.text("Для OpenAI API нужен ключ. Для локальной OpenAI-совместимой модели можно оставить ключ пустым.");
            return;
        }
        if (config.endpoint.isBlank() || config.model.isBlank()) {
            status.text("Укажи адрес API и название модели.");
            return;
        }

        NativeFilmBuilder.ExportOptions exportOptions = currentExportOptions();
        try {
            config.save();
            apiKeyBox.setText("");
        } catch (Exception exception) {
            status.text("Не удалось сохранить настройки: " + safeMessage(exception));
            return;
        }

        generating = true;
        generateButton.setEnabled(false);
        createFilmButton.setEnabled(false);
        status.text("AI составляет сценарий. После ответа фильм будет помещён в выбранный проект BBS...");

        CompletableFuture.supplyAsync(() -> {
            try {
                return AiSceneService.generateAndSave(prompt, config);
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        }).whenComplete((result, error) -> client.execute(() -> {
            generating = false;
            generateButton.setEnabled(true);
            if (error != null) {
                status.text("Ошибка генерации: " + safeMessage(rootCause(error)));
                return;
            }

            lastJson = result.json();
            lastPrompt = prompt;
            resultBox.setEnabled(true);
            resultBox.setText(result.json());
            resultBox.setEnabled(false);
            createFilmButton.setEnabled(true);

            try {
                NativeFilmBuilder.FilmResult film = NativeFilmBuilder.create(lastJson, lastPrompt, exportOptions);
                status.text(successMessage(film) + " AI-сценарий: " + result.actorCount() + " актёров, "
                    + result.beatCount() + " действий, " + result.shotCount() + " планов камеры. JSON: " + result.file());
            } catch (Exception exception) {
                status.text("Сценарий готов и сохранён в JSON, но фильм BBS не создан: "
                    + safeMessage(exception) + ". Проверь папку проекта и нажми «Сохранить в проект» ещё раз.");
            }
        }));
    }

    private void createTestFilm() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) {
            status.text("Сначала войди в мир Minecraft, чтобы BBS мог сохранить фильм в выбранный проект.");
            return;
        }

        try (InputStream input = AiSceneGeneratorPanel.class.getResourceAsStream("/assets/ai_generator_bbs/sample_scene.json")) {
            if (input == null) throw new IOException("Встроенный тестовый сценарий не найден в JAR.");
            lastJson = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            lastPrompt = "Встроенная тестовая сцена AI Generator BBS";
            resultBox.setEnabled(true);
            resultBox.setText(lastJson);
            resultBox.setEnabled(false);
            createFilmButton.setEnabled(true);

            NativeFilmBuilder.FilmResult film = NativeFilmBuilder.create(lastJson, lastPrompt, currentExportOptions());
            status.text("Тестовый фильм сохранён. " + successMessage(film));
        } catch (Exception exception) {
            status.text("Не удалось создать тестовый фильм: " + safeMessage(exception));
        }
    }

    private void createFilmFromJson() {
        if (lastJson.isBlank()) {
            status.text("Сначала сгенерируй сценарий.");
            return;
        }
        try {
            NativeFilmBuilder.FilmResult film = NativeFilmBuilder.create(lastJson, lastPrompt, currentExportOptions());
            status.text(successMessage(film));
        } catch (Exception exception) {
            status.text("Не удалось сохранить фильм в проект BBS: " + safeMessage(exception));
        }
    }

    private String successMessage(NativeFilmBuilder.FilmResult film) {
        String folder = film.projectFolder() == null || film.projectFolder().isBlank()
            ? "основная библиотека" : film.projectFolder();
        return "Проверено: фильм «" + film.title() + "» сохранён и повторно загружен BBS из .dat. Проект: «"
            + folder + "». Replay-персонажей: " + film.actorCount() + ", клипов камеры/субтитров: "
            + film.cameraClipCount() + ", длительность: " + film.durationTicks() + " тиков ("
            + String.format(java.util.Locale.ROOT, "%.1f", film.durationSeconds()) + " сек.). Файл: "
            + film.file() + ". Стартовая модель: " + film.actorModel() + ", текстура: " + film.actorTexture()
            + ". Каждый Replay-персонаж дальше редактируется отдельно в BBS. "
            + (film.audioClipCount()==0?"Звук сцены не добавлялся.":"Аудиоклип: "+film.audioFile()
              +(film.audioLooping()?" — повтор до конца дорожки":" — однократное воспроизведение")
              +(film.audioActorId().isBlank()?" — фоновый звук.":" — источник: Replay "+film.audioActorId()+"."));
    }

    private void copyJson() {
        if (lastJson.isBlank()) {
            status.text("Пока нечего копировать: сначала создай сцену.");
            return;
        }
        MinecraftClient.getInstance().keyboard.setClipboard(lastJson);
        status.text("JSON сценария скопирован в буфер обмена.");
    }

    private static Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) current = current.getCause();
        return current;
    }

    private static String safeMessage(Throwable throwable) {
        String message = throwable.getMessage();
        if (message == null || message.isBlank()) message = throwable.getClass().getSimpleName();
        return message.length() > 350 ? message.substring(0, 350) + "…" : message;
    }
}
