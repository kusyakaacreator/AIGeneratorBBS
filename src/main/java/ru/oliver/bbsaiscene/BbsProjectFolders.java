package ru.oliver.bbsaiscene;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.film.FilmManager;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * BBS 2.7 has no separate public Project API: project-like containers are folders
 * inside the active world's bbs/films library.
 */
final class BbsProjectFolders {
    private BbsProjectFolders() {}

    static List<String> listExistingProjects() throws IOException {
        FilmManager manager = BBSMod.getFilms();
        if (manager == null) throw new IOException("BBS FilmManager ещё не инициализирован.");

        File folder = manager.getFolder();
        if (folder == null) throw new IOException("BBS не определил папку библиотеки фильмов.");

        Path root = folder.toPath().toAbsolutePath().normalize();
        Files.createDirectories(root);
        List<String> projects = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(root, 6)) {
            paths.filter(Files::isDirectory)
                .filter(path -> !path.equals(root))
                .map(root::relativize)
                .map(path -> path.toString().replace(File.separatorChar, '/'))
                .filter(BbsProjectFolders::isVisibleProjectPath)
                .forEach(projects::add);
        }

        projects.sort(String.CASE_INSENSITIVE_ORDER);
        return projects;
    }

    static String createProject(String requestedName) throws IOException {
        FilmManager manager = BBSMod.getFilms();
        if (manager == null) throw new IOException("BBS FilmManager ещё не инициализирован.");

        File folder = manager.getFolder();
        if (folder == null) throw new IOException("BBS не определил папку библиотеки фильмов.");

        String name = requestedName == null ? "" : requestedName.trim();
        name = name.replaceAll("[\\p{Cntrl}/\\\\<>:\"|?*]", "_")
            .replaceAll("\\s+", " ")
            .replaceAll("^[. ]+|[. ]+$", "");
        if (name.isBlank() || name.equals(".") || name.equals("..")) {
            throw new IOException("Введи допустимое название проекта.");
        }
        if (name.length() > 64) name = name.substring(0, 64).trim();

        Path root = folder.toPath().toAbsolutePath().normalize();
        Files.createDirectories(root);
        Path realRoot = root.toRealPath();
        Path destination = realRoot.resolve(name).normalize();
        if (!destination.startsWith(realRoot)) {
            throw new IOException("Название проекта содержит недопустимый путь.");
        }

        Files.createDirectories(destination);
        Path realDestination = destination.toRealPath();
        if (!realDestination.startsWith(realRoot)) {
            throw new IOException("Папка проекта выходит за пределы библиотеки фильмов BBS.");
        }
        if (!Files.isDirectory(realDestination)) {
            throw new IOException("Элемент с таким именем уже существует и не является папкой.");
        }
        return realRoot.relativize(realDestination).toString().replace(File.separatorChar, '/');
    }

    static Path resolveProjectFolder(FilmManager manager, String selectedFolder) throws IOException {
        File folder = manager.getFolder();
        if (folder == null) throw new IOException("BBS не определил папку библиотеки фильмов.");

        Path root = folder.toPath().toAbsolutePath().normalize();
        Files.createDirectories(root);
        Path realRoot = root.toRealPath();

        String normalized = selectedFolder == null ? "" : selectedFolder.trim().replace('\\', '/');
        if (normalized.isBlank()) return realRoot;
        if (normalized.startsWith("/") || normalized.matches("^[A-Za-z]:.*")) {
            throw new IOException("Путь проекта должен быть папкой внутри библиотеки фильмов BBS.");
        }

        Path relative = Path.of(normalized).normalize();
        if (relative.isAbsolute() || relative.startsWith("..")) {
            throw new IOException("Недопустимый путь проекта BBS.");
        }

        Path resolved = realRoot.resolve(relative).normalize();
        if (!resolved.startsWith(realRoot)) throw new IOException("Путь проекта выходит за пределы библиотеки BBS.");
        Files.createDirectories(resolved);

        Path realResolved = resolved.toRealPath();
        if (!realResolved.startsWith(realRoot)) {
            throw new IOException("Папка проекта указывает за пределы библиотеки BBS.");
        }
        return realResolved;
    }

    private static boolean isVisibleProjectPath(String path) {
        if (path.isBlank()) return false;
        for (String segment : path.split("/")) {
            if (segment.isBlank() || segment.startsWith("_") || segment.equals(".") || segment.equals("..")) return false;
        }
        return true;
    }
}
