package lanser.agent.council.agent;

import java.nio.file.Path;

public interface AgentProvider {
    AgentType type();
    String execute(Path directory, String prompt);
}
