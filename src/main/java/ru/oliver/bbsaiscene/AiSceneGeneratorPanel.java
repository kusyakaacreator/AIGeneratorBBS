package ru.oliver.bbsaiscene;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.dashboard.panels.UIDashboardPanel;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextarea;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.utils.UIText;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/** Native BBS dashboard tab for AI Generator BBS. */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class AiSceneGeneratorPanel extends UIDashboardPanel {
    private final UITextarea promptBox;
    private final UITextarea resultBox;
    private final UIText status;
    private final UITextbox endpointBox;
    private final UITextbox modelBox;
    private final UITextbox apiKeyBox;
    private final UIButton generateButton;
    private final UIButton createFilmButton;

    private volatile String lastJson = "";
    private volatile String lastPrompt = "";
    private volatile boolean generating;

    public AiSceneGeneratorPanel(UIDashboard dashboard) {
        super(dashboard);
        AiSceneConfig config = AiSceneConfig.load();

        UIText heading = new UIText("AI Generator BBS");
        heading.color(0xFFFFFFFF, true);
        place(heading, 18, 14, 0.95F, 28);
        add(heading);

        UIText help = new UIText("Опиши сцену обычным языком. Мод создаст фильм BBS с персонажами, движением, жестами, камерой и маркерами реплик.");
        place(help, 18, 44, 0.95F, 34);
        add(help);

        UIText promptLabel = new UIText("ОПИСАНИЕ СЦЕНЫ");
        place(promptLabel, 18, 82, 0.95F, 18);
        add(promptLabel);

        promptBox = new UITextarea(text -> {});
        promptBox.background(true).wrap().padding(6);
        promptBox.setText("Два политика встречаются возле здания парламента. Они идут навстречу друг другу, пожимают руки, обмениваются парой фраз, затем один поворачивается к журналистам и делает короткое заявление. Используй общий план, средний план рукопожатия и крупный план выступающего.");
        place(promptBox, 18, 104, 0.95F, 0.24F);
        add(promptBox);

        UIText settingsLabel = new UIText("ПОДКЛЮЧЕНИЕ К AI");
        place(settingsLabel, 18, 0.47F, 0.95F, 18);
        add(settingsLabel);

        endpointBox = new UITextbox();
        endpointBox.background(true).border().placeholder(IKey.raw("Адрес OpenAI-совместимого Chat Completions API"));
        endpointBox.setText(config.endpoint);
        place(endpointBox, 18, 0.505F, 0.48F, 24);
        add(endpointBox);

        modelBox = new UITextbox();
        modelBox.background(true).border().placeholder(IKey.raw("Модель"));
        modelBox.setText(config.model);
        place(modelBox, 0.52F, 0.505F, 0.20F, 24);
        add(modelBox);

        apiKeyBox = new UITextbox();
        apiKeyBox.background(true).border().placeholder(IKey.raw("Новый API-ключ (оставь пустым, чтобы использовать сохранённый)"));
        apiKeyBox.setText("");
        place(apiKeyBox, 18, 0.555F, 0.70F, 24);
        add(apiKeyBox);

        generateButton = new UIButton(IKey.raw("Создать сцену"), button -> generateScene());
        place(generateButton, 18, 0.605F, 130, 26);
        add(generateButton);

        UIButton saveSettings = new UIButton(IKey.raw("Сохранить настройки"), button -> saveSettings());
        place(saveSettings, 156, 0.605F, 150, 26);
        add(saveSettings);

        UIButton copy = new UIButton(IKey.raw("Копировать JSON"), button -> copyJson());
        place(copy, 314, 0.605F, 120, 26);
        add(copy);

        createFilmButton = new UIButton(IKey.raw("Создать фильм BBS"), button -> createFilmFromJson());
        createFilmButton.setEnabled(false);
        place(createFilmButton, 442, 0.605F, 142, 26);
        add(createFilmButton);

        UIButton testFilmButton = new UIButton(IKey.raw("Тестовый фильм"), button -> createTestFilm());
        place(testFilmButton, 18, 0.655F, 142, 26);
        add(testFilmButton);

        status = new UIText("Готово. Войди в мир, настрой API и нажми «Создать сцену». Тестовый фильм работает без API-ключа.");
        place(status, 170, 0.655F, 0.72F, 30);
        add(status);

        UIText resultLabel = new UIText("РЕЗУЛЬТАТ СЦЕНАРИЯ (JSON)");
        place(resultLabel, 18, 0.72F, 0.95F, 18);
        add(resultLabel);

        resultBox = new UITextarea(text -> {});
        resultBox.background(true).wrap().padding(6);
        resultBox.setText("Здесь появится сценарий, сохранённый как резервный JSON. Нативный фильм BBS создаётся автоматически после генерации.");
        resultBox.setEnabled(false);
        place(resultBox, 18, 0.76F, 0.95F, 0.23F);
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

    private void saveSettings() {
        try {
            currentConfig().save();
            apiKeyBox.setText("");
            status.text("Настройки сохранены. API-ключ хранится локально в config/ai-generator-bbs.json без шифрования.");
        } catch (Exception exception) {
            status.text("Не удалось сохранить настройки: " + safeMessage(exception));
        }
    }

    private AiSceneConfig currentConfig() {
        AiSceneConfig config = new AiSceneConfig();
        config.endpoint = endpointBox.getText().trim();
        config.model = modelBox.getText().trim();
        String newKey = apiKeyBox.getText().trim();
        config.apiKey = newKey.isBlank() ? AiSceneConfig.load().apiKey : newKey;
        return config;
    }

    private void generateScene() {
        if (generating) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) {
            status.text("Сначала войди в одиночный или сетевой мир. Фильм создаётся рядом с твоим персонажем.");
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
        status.text("AI составляет сценарий. После ответа будет создан нативный фильм BBS...");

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
                NativeFilmBuilder.FilmResult film = NativeFilmBuilder.create(lastJson, lastPrompt);
                status.text("Готово: фильм «" + film.title() + "» создан в BBS. Персонажей: " + film.actorCount()
                    + ", клипов камеры/субтитров: " + film.cameraClipCount() + ", длительность: "
                    + String.format(java.util.Locale.ROOT, "%.1f", film.durationSeconds())
                    + " сек. Файл: " + film.file());
            } catch (Exception exception) {
                status.text("Сценарий готов и сохранён в JSON, но фильм BBS не создан: "
                    + safeMessage(exception) + ". Нажми «Создать фильм BBS», когда ошибка будет устранена.");
            }
        }));
    }


    private void createTestFilm() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) {
            status.text("Сначала войди в мир Minecraft, чтобы BBS мог сохранить фильм в папке этого мира.");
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

            NativeFilmBuilder.FilmResult film = NativeFilmBuilder.create(lastJson, lastPrompt);
            status.text("Тестовый фильм «" + film.title() + "» создан. Персонажей: " + film.actorCount()
                + ", клипов камеры/субтитров: " + film.cameraClipCount() + ", длительность: "
                + String.format(java.util.Locale.ROOT, "%.1f", film.durationSeconds())
                + " сек. Файл: " + film.file());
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
            NativeFilmBuilder.FilmResult film = NativeFilmBuilder.create(lastJson, lastPrompt);
            status.text("Фильм «" + film.title() + "» сохранён в BBS: " + film.file()
                + ". Открой список фильмов BBS, чтобы загрузить его в редактор.");
        } catch (Exception exception) {
            status.text("Не удалось создать фильм BBS: " + safeMessage(exception));
        }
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
