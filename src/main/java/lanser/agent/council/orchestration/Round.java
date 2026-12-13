package lanser.agent.council.orchestration;

import lanser.agent.council.agent.AgentType;
import lanser.agent.council.entity.Discussion;
import lanser.agent.council.entity.Message;
import lanser.agent.council.enums.MessageAuthorType;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Set;

record Round(long version, int number, int cycle, String directory, Set<AgentType> agents,
             String context, String proposal) {

    static Round snapshot(Discussion d, List<Message> newestFirst) {
        var history = new StringBuilder();
        String proposal = null;
        for (var message : newestFirst.reversed()) {
            if (message.getAuthorType() == MessageAuthorType.SYSTEM) continue;
            var text = message.getText();
            if (d.getRoundNumber() == 3 && message.getCycle() == d.getCycle()
                    && message.getRoundNumber() == 2 && message.getAgent() == AgentType.CODEX) {
                proposal = text;
            }
            history.append(message.getAgent() == null ? "USER" : message.getAgent())
                    .append(": ").append(text, 0, Math.min(12000, text.length())).append("\n");
        }
        var context = "Тема: " + d.getTitle() + "\nИстория:\n" + history.substring(Math.max(0, history.length() - 48000));
        return new Round(d.getVersion(), d.getRoundNumber(), d.getCycle(),
                d.getProject().getProjectPath(), d.getAgents(), context, proposal);
    }

    String prompt(AgentType agent) {
        var task = switch (number) {
            case 1 -> "Дай независимое решение, укажи риски и альтернативы.";
            case 2 -> "Проверь ответ второго участника. Укажи разногласия и предложи итоговую версию решения.";
            case 3 -> """
                    Оцени общее предложение ниже. Верни только JSON с полями position (AGREE или DISAGREE),
                    proposalVersion (целое число %d), summary (строка), objections (массив строк), risks (массив строк).
                    AGREE допустимо только без блокирующих возражений.
                    Общее предложение:
                    %s
                    """.formatted(cycle, proposal);
            default -> throw new IllegalStateException("Недопустимый раунд");
        };
        return "Ты " + agent + ". Раунд " + number + ". Только анализ. Не изменяй файлы. "
                + "Не раскрывай секреты. Ответ до 6000 символов.\n" + context + "\nЗадание:\n" + task;
    }

    boolean agrees(String text, ObjectMapper json) {
        if (number != 3 || proposal == null) return false;
        try {
            var vote = json.readTree(text);
            var objections = vote.path("objections");
            return "AGREE".equals(vote.path("position").asString(""))
                    && vote.path("proposalVersion").isIntegralNumber()
                    && vote.path("proposalVersion").asLong() == cycle
                    && objections.isArray() && objections.isEmpty()
                    && !vote.path("summary").asString("").isBlank()
                    && vote.path("risks").isArray();
        } catch (JacksonException invalidVote) {
            return false;
        }
    }
}
