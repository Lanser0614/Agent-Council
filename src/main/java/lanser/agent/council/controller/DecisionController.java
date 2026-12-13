package lanser.agent.council.controller;

import jakarta.validation.Valid;
import lanser.agent.council.decision.DecisionService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static lanser.agent.council.controller.CouncilController.owner;

@RestController
@RequestMapping("/api/v1/discussions/{id}")
class DecisionController {
    private final DecisionService decisions;

    DecisionController(DecisionService decisions) {
        this.decisions = decisions;
    }

    @PostMapping("/decisions")
    @ResponseStatus(HttpStatus.CREATED)
    DecisionService.View decide(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                @Valid @RequestBody DecisionService.Request request) {
        return decisions.decide(owner(jwt), id, request);
    }

    @GetMapping("/decisions")
    List<DecisionService.View> history(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return decisions.history(owner(jwt), id);
    }

    @GetMapping(value = "/adr.md", produces = "text/markdown;charset=UTF-8")
    String markdown(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return decisions.markdown(owner(jwt), id);
    }
}
