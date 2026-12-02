package fr.xephi.authme.datasource.converter;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.DataSource;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;

import java.sql.ResultSet;
import java.sql.SQLException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Tests the import summary and row isolation of {@link ConverterUtils#importRows}.
 */
class ConverterUtilsImportRowsTest extends AbstractConverterTest {

    @Test
    void shouldCountOnlyAccountsThatWereSaved() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        given(rs.next()).willReturn(true, true, false);
        DataSource dataSource = mock(DataSource.class);
        given(dataSource.saveAuthBatch(any())).willReturn(false);
        given(dataSource.saveAuth(any(PlayerAuth.class))).willReturn(true, false);
        CommandSender sender = mock(CommandSender.class);
        String[] names = {"first", "second"};
        int[] index = {0};

        ConverterUtils.importRows(rs, dataSource, sender, "Test", new ConsoleLogger("test"),
            row -> names[index[0]++],
            (row, name) -> PlayerAuth.builder().name(name).build());

        verify(sender).sendMessage(contains("could not save account 'second'"));
        verify(sender).sendMessage(contains("1 account(s) imported"));
    }

    @Test
    void shouldIsolateBadRowAndImportTheRest() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        given(rs.next()).willReturn(true, true, true, false);
        DataSource dataSource = mock(DataSource.class);
        given(dataSource.saveAuthBatch(any())).willReturn(true);
        CommandSender sender = mock(CommandSender.class);
        String[] names = {"first", "broken", "third"};
        int[] index = {0};

        ConverterUtils.importRows(rs, dataSource, sender, "Test", new ConsoleLogger("test"),
            row -> names[index[0]++],
            (row, name) -> {
                if ("broken".equals(name)) {
                    throw new IllegalArgumentException("malformed data");
                }
                return PlayerAuth.builder().name(name).build();
            });

        verify(dataSource, times(1)).saveAuthBatch(any());
        verify(dataSource, never()).saveAuth(any(PlayerAuth.class));
        verify(sender).sendMessage(contains("2 account(s) imported"));
        verify(sender).sendMessage(contains("1 row(s) could not be imported"));
    }

    @Test
    void shouldSkipRowsWithNullColumnsWithoutAborting() throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        given(rs.next()).willReturn(true, true, true, false);
        DataSource dataSource = mock(DataSource.class);
        given(dataSource.saveAuthBatch(any())).willReturn(true);
        CommandSender sender = mock(CommandSender.class);
        String[] names = {null, "", "valid"};
        int[] index = {0};

        ConverterUtils.importRows(rs, dataSource, sender, "Test", new ConsoleLogger("test"),
            row -> names[index[0]++],
            (row, name) -> PlayerAuth.builder().name(name).build());

        verify(dataSource, times(1)).saveAuthBatch(any());
        verify(dataSource, never()).saveAuth(any(PlayerAuth.class));
        verify(sender).sendMessage(contains("1 account(s) imported"));
    }
}
