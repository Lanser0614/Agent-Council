package lanser.agent.council.controller;

import jakarta.validation.Valid;
import lanser.agent.council.discussion.CouncilService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import static lanser.agent.council.discussion.CouncilApi.*;

@RestController
@RequestMapping("/api/v1")
class CouncilController {
    private final CouncilService council;

    CouncilController(CouncilService council) {
        this.council = council;
    }

    static long owner(Jwt jwt) {
        return jwt.<Number>getClaim("userId").longValue();
    }

    @PostMapping("/projects")
    @ResponseStatus(HttpStatus.CREATED)
    ProjectView create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NewProject request) {
        return council.create(owner(jwt), request);
    }

    @GetMapping("/projects")
    Results<ProjectView> projects(@AuthenticationPrincipal Jwt jwt,
                                   @RequestParam(defaultValue = "0") int page,
                                   @RequestParam(defaultValue = "20") int size) {
        return council.projects(owner(jwt), page, size);
    }

    @PostMapping("/discussions")
    @ResponseStatus(HttpStatus.CREATED)
    DiscussionView create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NewDiscussion request) {
        return council.create(owner(jwt), request);
    }

    @GetMapping("/discussions")
    Results<DiscussionView> discussions(@AuthenticationPrincipal Jwt jwt,
                                        @RequestParam(required = false) Long projectId,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return council.discussions(owner(jwt), projectId, page, size);
    }

    @GetMapping("/discussions/{id}")
    DiscussionView get(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return council.get(owner(jwt), id);
    }

    @PutMapping("/discussions/{id}/participants")
    DiscussionView participants(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                @Valid @RequestBody Participants request) {
        return council.participants(owner(jwt), id, request);
    }

    @PostMapping("/discussions/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    MessageView send(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                     @Valid @RequestBody Question question) {
        return council.send(owner(jwt), id, question);
    }

    @GetMapping("/discussions/{id}/messages")
    Results<MessageView> messages(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "50") int size) {
        return council.messages(owner(jwt), id, page, size);
    }
}
