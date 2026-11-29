package com.livecomerce.seller.application;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTransientConnectionException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Tells a database outage (no connection could be obtained) from an ordinary query failure.
 * Through Spring Data JPA a Hikari connection timeout surfaces as
 * {@link DataAccessResourceFailureException} (pinned by {@code PoolExhaustionIsResourceFailureTest});
 * the other types cover the transaction-begin path and raw JDBC causes. The whole cause chain is
 * inspected, so wrappers do not hide them.
 */
public final class ResourceFailures {

    private ResourceFailures() {}

    public static boolean isResourceFailure(Throwable failure) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable t = failure; t != null && seen.add(t); t = t.getCause()) {
            if (t instanceof DataAccessResourceFailureException
                    || t instanceof TransientDataAccessResourceException
                    || t instanceof CannotCreateTransactionException
                    || t instanceof SQLTransientConnectionException
                    || t instanceof SQLNonTransientConnectionException) {
                return true;
            }
        }
        return false;
    }
}
