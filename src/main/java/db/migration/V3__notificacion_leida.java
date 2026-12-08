package db.migration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** Adds notification read state while tolerating databases where the manual SQL was already applied. */
public class V3__notificacion_leida extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws Exception {
        boolean exists;
        try (PreparedStatement query = context.getConnection().prepareStatement(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?")) {
            query.setString(1, "notificacion");
            query.setString(2, "leida");
            try (ResultSet result = query.executeQuery()) {
                result.next();
                exists = result.getInt(1) > 0;
            }
        }
        if (!exists) {
            try (Statement statement = context.getConnection().createStatement()) {
                statement.execute("ALTER TABLE notificacion "
                        + "ADD COLUMN leida TINYINT(1) NOT NULL DEFAULT 0 AFTER mensaje");
            }
        }
    }
}
