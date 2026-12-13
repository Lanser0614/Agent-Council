package lanser.agent.council.orchestration;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RoundTest {
    private final JsonMapper json = JsonMapper.builder().build();
    private final Round round = new Round(5, 3, 1, ".", Set.of(), "topic", "proposal");
    private static final String VOTE = """
            {"position":"AGREE","proposalVersion":1,"summary":"OK","objections":[],"risks":["note"]}
            """;

    @Test
    void acceptsOneUnambiguousVoteWithOrWithoutFence() {
        assertTrue(round.agrees(VOTE, json));
        assertTrue(round.agrees("  ```JSON\r\n" + VOTE + "```  ", json));
        assertTrue(round.agrees("```\n" + VOTE + "```", json));
        assertFalse(round.agrees("comment\n```json\n" + VOTE + "```", json));
        assertFalse(round.agrees(VOTE + VOTE, json));
        assertFalse(round.agrees(VOTE.replace("1", "2"), json));
        assertFalse(round.agrees(VOTE.replace("AGREE", "DISAGREE"), json));
        assertFalse(round.agrees(VOTE.replace("[]", "[\"blocking\"]"), json));
        assertFalse(round.agrees(VOTE.replace("\"note\"", "false"), json));
        assertFalse(round.agrees(VOTE.replace("{", "{\"position\":\"DISAGREE\","), json));
    }
}
