package lanser.agent.council.instructions;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;

import java.util.List;

@Embeddable
public record AgentSettings(
        @Column(name = "agent_config_enabled") boolean enabled,
        boolean globalRules,
        boolean projectRules,
        boolean detectStack,
        boolean autoSkills,
        @NotNull @Size(max = 32)
        @Convert(converter = Names.class) @Column(columnDefinition = "text")
        List<@NotNull @Pattern(regexp = "[a-z0-9][a-z0-9-]{0,63}") String> manualSkills) {

    public static AgentSettings defaults(boolean detectStack) {
        return new AgentSettings(true, true, true, detectStack, true, List.of());
    }

    @Converter
    public static class Names implements AttributeConverter<List<String>, String> {
        public String convertToDatabaseColumn(List<String> names) {
            return names == null ? null : String.join(",", names);
        }

        public List<String> convertToEntityAttribute(String value) {
            if (value == null) return null;
            return value.isBlank() ? List.of() : List.of(value.split(","));
        }
    }
}
