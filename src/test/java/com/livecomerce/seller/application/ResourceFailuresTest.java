package com.livecomerce.seller.application;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLNonTransientConnectionException;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceFailuresTest {

    @Test
    void connectionLevelFailures_areResourceFailures() {
        assertThat(ResourceFailures.isResourceFailure(new CannotGetJdbcConnectionException("no connection"))).isTrue();
        assertThat(ResourceFailures.isResourceFailure(new TransientDataAccessResourceException("down"))).isTrue();
        assertThat(ResourceFailures.isResourceFailure(new CannotCreateTransactionException("no tx"))).isTrue();
        assertThat(ResourceFailures.isResourceFailure(
                new RuntimeException(new SQLNonTransientConnectionException("refused")))).isTrue();
    }

    @Test
    void ordinaryFailures_areNot() {
        assertThat(ResourceFailures.isResourceFailure(new IllegalStateException("bug"))).isFalse();
        assertThat(ResourceFailures.isResourceFailure(new DataIntegrityViolationException("constraint"))).isFalse();
        assertThat(ResourceFailures.isResourceFailure(new QueryTimeoutException("slow query"))).isFalse();
    }

    @Test
    void selfReferencingCauseChain_terminates() {
        var a = new RuntimeException("a");
        var b = new RuntimeException("b", a);
        a.initCause(b);

        assertThat(ResourceFailures.isResourceFailure(a)).isFalse();
    }
}
