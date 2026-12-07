package com.jeevantech.payroll.audit;

import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * Stamps each connection taken from the pool with the current actor, for the change log triggers.
 *
 * <p>All five settings are overwritten on every checkout, so a pooled connection can never carry the
 * previous user's name into someone else's work.</p>
 */
public class ActorTaggingDataSource extends DelegatingDataSource {

    private static final String TAG_SQL =
            "SELECT set_config('app.actor', ?, false), set_config('app.ip', ?, false), "
          + "set_config('app.request_id', ?, false), set_config('app.request_path', ?, false), "
          + "set_config('app.user_type', ?, false)";

    public ActorTaggingDataSource(DataSource target) {
        super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return tag(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return tag(super.getConnection(username, password));
    }

    private Connection tag(Connection connection) throws SQLException {
        try {
            ActorContext actor = ActorContext.current();
            try (PreparedStatement statement = connection.prepareStatement(TAG_SQL)) {
                statement.setString(1, actor.username());
                statement.setString(2, actor.ipAddress());
                statement.setString(3, actor.requestId());
                statement.setString(4, actor.requestPath());
                statement.setString(5, actor.userType());
                statement.execute();
            }
            // Otherwise a later rollback would also roll the settings back to the previous user's.
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
            return connection;
        } catch (SQLException | RuntimeException ex) {
            connection.close();
            throw ex;
        }
    }
}
