package com.platform.supply.api.errors;

import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTransientConnectionException;
import java.util.HashSet;
import java.util.Set;

public final class DatabaseConnectionFailures {

    private static final String CONNECTION_EXCEPTION_SQL_STATE_CLASS = "08";
    private static final String EVICTED_POOL_CONNECTION_MESSAGE = "Connection is closed";

    private DatabaseConnectionFailures() {}

    public static boolean isCausedByLostConnection(Throwable failure) {
        Set<Throwable> visited = new HashSet<>();
        for (var cause = failure; cause != null && visited.add(cause); cause = cause.getCause()) {
            if (isConnectionFailure(cause)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isConnectionFailure(Throwable cause) {
        return cause instanceof SQLTransientConnectionException
                || cause instanceof SQLNonTransientConnectionException
                || cause instanceof SocketTimeoutException
                || cause instanceof SocketException
                || cause instanceof SQLException sqlException && isLostConnection(sqlException);
    }

    private static boolean isLostConnection(SQLException sqlException) {
        return hasConnectionSqlState(sqlException)
                || EVICTED_POOL_CONNECTION_MESSAGE.equals(sqlException.getMessage());
    }

    private static boolean hasConnectionSqlState(SQLException sqlException) {
        var sqlState = sqlException.getSQLState();
        return sqlState != null && sqlState.startsWith(CONNECTION_EXCEPTION_SQL_STATE_CLASS);
    }
}
