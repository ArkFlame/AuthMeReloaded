package fr.xephi.authme.datasource.converter;

import fr.xephi.authme.ConsoleLogger;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** Verifies that converter queries always release their JDBC resources, even when import fails. */
class ConverterUtilsRunQueryTest extends AbstractConverterTest {

    @Test
    void shouldCloseResourcesWhenImporterThrowsSqlException() throws SQLException {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet rs = mock(ResultSet.class);
        given(connection.prepareStatement("SELECT 1")).willReturn(statement);
        given(statement.executeQuery()).willReturn(rs);
        CommandSender sender = mock(CommandSender.class);

        ConverterUtils.runQuery(() -> connection, sender, "SELECT 1", "Test", new ConsoleLogger("test"),
            result -> {
                throw new SQLException("bad row");
            });

        InOrder resources = inOrder(rs, statement, connection);
        resources.verify(rs).close();
        resources.verify(statement).close();
        resources.verify(connection).close();
        verify(sender).sendMessage(contains("Test conversion failed: bad row"));
    }

    @Test
    void shouldCloseResourcesWhenImporterThrowsRuntimeException() throws SQLException {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet rs = mock(ResultSet.class);
        given(connection.prepareStatement("SELECT 1")).willReturn(statement);
        given(statement.executeQuery()).willReturn(rs);

        assertThrows(IllegalStateException.class,
            () -> ConverterUtils.runQuery(() -> connection, mock(CommandSender.class), "SELECT 1", "Test",
                new ConsoleLogger("test"), result -> {
                    throw new IllegalStateException("bad row");
                }));

        InOrder resources = inOrder(rs, statement, connection);
        resources.verify(rs).close();
        resources.verify(statement).close();
        resources.verify(connection).close();
    }
}
