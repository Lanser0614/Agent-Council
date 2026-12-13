package lanser.agent.council.project;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Component
public class ProjectPaths {
    private final Path root;

    public ProjectPaths(@Value("${council.projects-root}") String root) throws IOException {
        this.root = Path.of(root).toRealPath();
    }

    public Path resolve(String path) {
        if (path == null || path.isBlank()) throw new IllegalArgumentException("У проекта нет пути к репозиторию");
        try {
            Path directory = root.resolve(path).toRealPath();
            if (directory.startsWith(root) && directory.toString().length() <= 255
                    && Files.isDirectory(directory) && Files.isReadable(directory)
                    && Files.exists(directory.resolve(".git"))) {
                return directory;
            }
        } catch (IOException | IllegalArgumentException ignored) {
            // Do not disclose paths outside the configured root.
        }
        throw new IllegalArgumentException("Укажите доступный Git-проект внутри COUNCIL_PROJECTS_ROOT");
    }
}
