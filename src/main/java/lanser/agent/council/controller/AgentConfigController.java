package lanser.agent.council.controller;

import jakarta.validation.Valid;
import lanser.agent.council.instructions.AgentConfig;
import lanser.agent.council.instructions.AgentSettings;
import lanser.agent.council.project.ProjectPaths;
import lanser.agent.council.repo.ProjectRepository;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import static lanser.agent.council.controller.CouncilController.owner;

@RestController
@RequestMapping("/api/v1/projects/{id}/agent-config")
class AgentConfigController {
    private final ProjectRepository projects;
    private final ProjectPaths paths;
    private final AgentConfig config;

    AgentConfigController(ProjectRepository projects, ProjectPaths paths, AgentConfig config) {
        this.projects = projects;
        this.paths = paths;
        this.config = config;
    }

    @GetMapping
    AgentConfig.View get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        var project = projects.findByIdAndOwnerId(id, owner(jwt)).orElseThrow();
        return config.inspect(paths.resolve(project.getProjectPath()), project.getAgentSettings());
    }

    @PutMapping
    @Transactional
    public AgentConfig.View update(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                   @Valid @RequestBody AgentSettings settings) {
        var project = projects.findByIdAndOwnerId(id, owner(jwt)).orElseThrow();
        var view = config.inspect(paths.resolve(project.getProjectPath()), settings);
        config.validate(settings, view.availableSkills());
        project.setAgentSettings(settings);
        return view;
    }
}
