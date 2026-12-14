package lanser.agent.council;

import lanser.agent.council.enums.DiscussionStatus;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.DriverManager;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

class DiscussionStatusMigrationTest {
    @Test
    void upgradesHibernateConstraintWithoutChangingStoredStatus() throws SQLException {
        try (var db = DriverManager.getConnection("jdbc:h2:mem:legacy_status;MODE=PostgreSQL");
             var sql = db.createStatement()) {
            sql.execute("""
                    CREATE TABLE discussions (status smallint NOT NULL,
                        CONSTRAINT discussions_status_check CHECK (status BETWEEN 0 AND 4))
                    """);
            sql.execute("INSERT INTO discussions VALUES (2)");
            assertThrows(SQLException.class, () -> sql.executeUpdate("UPDATE discussions SET status = 8"));

            ScriptUtils.executeSqlScript(db, new ClassPathResource("db/changelog/changes/006-discussion-status.sql"));
            try (var rows = sql.executeQuery("SELECT status FROM discussions")) {
                assertTrue(rows.next());
                assertEquals(DiscussionStatus.WAITING_FOR_DECISION.ordinal(), rows.getInt(1));
            }
            for (var status : DiscussionStatus.values()) {
                assertEquals(1, sql.executeUpdate("UPDATE discussions SET status = " + status.ordinal()));
            }
            assertThrows(SQLException.class, () -> sql.executeUpdate("UPDATE discussions SET status = -1"));
            assertThrows(SQLException.class, () -> sql.executeUpdate(
                    "UPDATE discussions SET status = " + DiscussionStatus.values().length));
        }
    }
}
