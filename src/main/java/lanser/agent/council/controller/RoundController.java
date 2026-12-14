package lanser.agent.council.controller;

import jakarta.validation.Valid;
import lanser.agent.council.discussion.CouncilApi.MeetTurn;
import lanser.agent.council.discussion.CouncilApi.DiscussionView;
import lanser.agent.council.orchestration.DiscussionRunner;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import static lanser.agent.council.controller.CouncilController.owner;

@RestController
@RequestMapping("/api/v1/discussions/{id}")
class RoundController {
    private final DiscussionRunner runner;

    RoundController(DiscussionRunner runner) {
        this.runner = runner;
    }

    @PostMapping("/start")
    @ResponseStatus(HttpStatus.ACCEPTED)
    DiscussionView start(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return runner.start(owner(jwt), id, false);
    }

    @PostMapping("/resume")
    @ResponseStatus(HttpStatus.ACCEPTED)
    DiscussionView resume(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return runner.start(owner(jwt), id, true);
    }

    @PostMapping("/meet/turn")
    @ResponseStatus(HttpStatus.ACCEPTED)
    DiscussionView turn(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @Valid @RequestBody MeetTurn turn) {
        return runner.turn(owner(jwt), id, turn);
    }

    @PostMapping("/pause")
    DiscussionView pause(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return runner.stop(owner(jwt), id, false);
    }

    @PostMapping("/cancel")
    DiscussionView cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return runner.stop(owner(jwt), id, true);
    }
}
