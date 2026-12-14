package lanser.agent.council.controller;

import lanser.agent.council.agent.LocalWhisper;
import org.springframework.web.bind.annotation.*;

import java.io.InputStream;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/meet/voice")
class VoiceController {
    private final LocalWhisper whisper;

    VoiceController(LocalWhisper whisper) {
        this.whisper = whisper;
    }

    @GetMapping
    Map<String, Boolean> status() {
        return Map.of("whisper", whisper.configured());
    }

    @PostMapping(consumes = "application/octet-stream")
    Map<String, String> transcribe(InputStream input) {
        return Map.of("text", whisper.transcribe(input));
    }
}
