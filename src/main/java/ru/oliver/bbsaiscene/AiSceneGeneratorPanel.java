package ru.oliver.bbsaiscene;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.dashboard.panels.UIDashboardPanel;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextarea;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIStringOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.utils.UIText;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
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

    private String selectedProjectFolder = "";
    private volatile String lastJson = "";
    private volatile String lastPrompt = "";
    private volatile boolean generating;

    public AiSceneGeneratorPanel(UIDashboard dashboard) {
        super(dashboard);
        AiSceneConfig config = AiSceneConfig.load();
        selectedProjectFolder = config.projectFolder;

        UIText heading = new UIText("AI Generator BBS");
        heading.color(0xFFFFFFFF, true);
        place(heading, 18, 12, 0.95F, 26);
        add(heading);

        UIText help = new UIText("Опиши сцену. Генератор сохранит её в выбранную папку BBS; модель и скин можно будет менять и после импорта.");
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
                status.text("Менеджер моделей BBS ещё не загружен.");
                return;
            }
            List<String> models = new ArrayList<>(BBSModClient.getModels().getAvailableKeys());
            models.sort(String.CASE_INSENSITIVE_ORDER);
            if (models.isEmpty()) {
                status.text("BBS пока не обнаружил доступных моделей.");
                return;
            }
            UIStringOverlayPanel picker = new UIStringOverlayPanel(
                IKey.raw("Выбери модель BBS"), models, actorModelBox::setText);
            picker.set(actorModelBox.getText());
            dashboard.overlay.add(picker);
        } catch (Exception exception) {
            status.text("Не удалось получить список моделей BBS: " + safeMessage(exception));
        }
    }

    private void chooseTexture() {
        try {
            if (BBSMod.getProvider() == null) {
                status.text("Провайдер ресурсов BBS ещё не загружен.");
                return;
            }
            Collection<Link> available = BBSMod.getProvider().getLinksFromPath(Link.assets("models"), true);
            List<Link> textures = new ArrayList<>();
            for (Link link : available) {
                String path = link.path.toLowerCase(java.util.Locale.ROOT);
                if (path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg")) textures.add(link);
            }
            Collection<Link> generalTextures = BBSMod.getProvider().getLinksFromPath(Link.assets("textures"), true);
            for (Link link : generalTextures) {
                String path = link.path.toLowerCase(java.util.Locale.ROOT);
                if ((path.endsWith(".png") || path.endsWith(".jpg") || path.endsWith(".jpeg")) && !textures.contains(link)) {
                    textures.add(link);
                }
            }
            textures.sort(Comparator.comparing(Link::toString, String.CASE_INSENSITIVE_ORDER));
            if (textures.isEmpty()) {
                status.text("BBS не обнаружил текстур. Можно вручную ввести путь в поле скина.");
                return;
            }
            UIStringOverlayPanel picker = UIStringOverlayPanel.links(
                IKey.raw("Выбери текстуру или скин BBS"), textures,
                selected -> actorTextureBox.setText(selected == null ? "" : selected.toString()));
            if (!actorTextureBox.getText().isBlank()) {
                picker.set(Link.create(actorTextureBox.getText().trim()));
            }
            dashboard.overlay.add(picker);
        } catch (Exception exception) {
            status.text("Не удалось получить список текстур BBS: " + safeMessage(exception));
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
        return config;
    }

    private NativeFilmBuilder.ExportOptions currentExportOptions() {
        return new NativeFilmBuilder.ExportOptions(
            selectedProjectFolder,
            sceneTitleBox.getText().trim(),
            actorModelBox.getText().trim(),
            actorTextureBox.getText().trim()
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
                status.text(successMessage(film));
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
        return "«" + film.title() + "» сохранён в проект «" + folder + "». Персонажей: "
            + film.actorCount() + ", клипов: " + film.cameraClipCount() + ", длительность: "
            + String.format(java.util.Locale.ROOT, "%.1f", film.durationSeconds()) + " сек. "
            + "Модель: " + film.actorModel() + ", текстура: " + film.actorTexture()
            + ". В редакторе BBS можно менять внешний вид каждого Replay-персонажа отдельно.";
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
