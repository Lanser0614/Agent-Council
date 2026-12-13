package lanser.agent.council.realtime;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class CouncilSocket extends TextWebSocketHandler implements SubProtocolCapable {
    private record Connection(long userId, Instant expires, WebSocketSession socket) {}
    private final Map<String, Connection> connections = new ConcurrentHashMap<>();
    private final ObjectMapper json;

    public CouncilSocket(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public List<String> getSubProtocols() {
        return List.of("council.v1");
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        if (!(session.getPrincipal() instanceof JwtAuthenticationToken authentication)) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        var jwt = authentication.getToken();
        Number owner = jwt.getClaim("userId");
        if (owner == null || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(Instant.now())) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        connections.put(session.getId(), new Connection(owner.longValue(), jwt.getExpiresAt(),
                new ConcurrentWebSocketSessionDecorator(session, 5000, 65536)));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        connections.remove(session.getId());
    }

    @TransactionalEventListener
    public void notifyOwner(DiscussionEvent event) {
        var message = new TextMessage(json.writeValueAsString(event));
        connections.forEach((id, connection) -> {
            var socket = connection.socket();
            try {
                if (!connection.expires().isAfter(Instant.now())) {
                    connections.remove(id);
                    socket.close(CloseStatus.POLICY_VIOLATION);
                } else if (connection.userId() == event.owner()) {
                    socket.sendMessage(message);
                }
            } catch (IOException | IllegalStateException failure) {
                connections.remove(id);
                try {
                    socket.close(CloseStatus.SERVER_ERROR);
                } catch (IOException ignored) {
                    // Already disconnected.
                }
            }
        });
    }
}
