package fr.xephi.authme.datasource;

import org.junit.jupiter.api.Test;
import org.mockito.Answers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.BDDMockito.doThrow;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Tests the batched record deletion performed by {@link AbstractSqlDataSource}.
 */
class AbstractSqlDataSourceDeleteRecordsTest {

    private static final String SQL = "DELETE FROM users WHERE name=?;";

    // Only deleteRecords() is exercised, so real methods run and inherited abstract ones are never called.
    private final AbstractSqlDataSource dataSource =
        mock(AbstractSqlDataSource.class, Answers.CALLS_REAL_METHODS);
    private final Connection connection = mock(Connection.class);

    @Test
    void shouldNotQueryDatabaseWhenNothingToDelete() throws SQLException {
        // when
        dataSource.deleteRecords(connection, SQL, Collections.emptyList());

        // then
        verifyNoInteractions(connection);
    }

    @Test
    void shouldBatchDeleteLowercasedNamesInOneStatement() throws SQLException {
        PreparedStatement statement = delete(Arrays.asList("Alice", "BOB"));
        verify(statement).setString(1, "alice");
        verify(statement).setString(1, "bob");
        verify(statement, times(2)).addBatch();
        verify(statement).executeBatch();
    }

    @Test
    void shouldRollBackAndRestoreAutoCommitWhenBatchFails() throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        given(connection.getAutoCommit()).willReturn(true);
        given(connection.prepareStatement(SQL)).willReturn(statement);
        given(statement.executeBatch()).willThrow(new SQLException("batch failed"));

        try {
            dataSource.deleteRecords(connection, SQL, Arrays.asList("Alice", "BOB"));
            throw new AssertionError("Expected the batch failure to propagate");
        } catch (SQLException expected) {
            // expected
        }

        verify(connection).setAutoCommit(false);
        verify(connection).rollback();
        verify(connection).setAutoCommit(true);
    }

    @Test
    void shouldDiscardConnectionWhenRollbackFails() throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        given(connection.getAutoCommit()).willReturn(true);
        given(connection.prepareStatement(SQL)).willReturn(statement);
        given(statement.executeBatch()).willThrow(new SQLException("batch failed"));
        doThrow(new SQLException("rollback failed")).when(connection).rollback();

        try {
            dataSource.deleteRecords(connection, SQL, Arrays.asList("Alice", "BOB"));
            throw new AssertionError("Expected the batch failure to propagate");
        } catch (SQLException expected) {
            assertThat(expected.getSuppressed().length, is(1));
        }

        verify(connection).setAutoCommit(false);
        verify(connection).rollback();
        verify(connection, never()).setAutoCommit(true);
        verify(connection).close();
    }

    private PreparedStatement delete(List<String> names) throws SQLException {
        PreparedStatement statement = mock(PreparedStatement.class);
        given(connection.prepareStatement(SQL)).willReturn(statement);
        dataSource.deleteRecords(connection, SQL, names);
        return statement;
    }
}
