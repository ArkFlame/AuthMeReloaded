package fr.xephi.authme.command.executable.authme;

import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.service.BukkitService;
import fr.xephi.authme.service.CommonService;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static fr.xephi.authme.command.CommandTestFixtures.mockSender;
import static fr.xephi.authme.listener.TestPlayerUtils.mockPlayerWithName;
import static fr.xephi.authme.service.BukkitServiceTestHelper.setBukkitServiceToRunTaskAsynchronously;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Test for {@link AccountsCommand}.
 */
@ExtendWith(MockitoExtension.class)
class AccountsCommandTest {

    @InjectMocks
    private AccountsCommand command;
    @Mock
    private CommonService service;
    @Mock
    private DataSource dataSource;
    @Mock
    private BukkitService bukkitService;

    @Test
    void shouldNormalizeNameOnlyOnceBeforeLookup() {
        // given
        CommandSender sender = mockPlayerWithName("Tester");
        given(dataSource.getAuth("tester")).willReturn(authWithIp("1.2.3.4"));
        given(dataSource.getAllAuthsByIp("1.2.3.4")).willReturn(Collections.singletonList("Tester"));
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        // when
        command.executeCommand(sender, Collections.emptyList());

        // then
        verify(dataSource).getAuth("tester");
    }

    @Test
    void shouldGetAccountsOfCurrentUser() {
        // given
        CommandSender sender = mockPlayerWithName("Tester");
        List<String> arguments = Collections.emptyList();
        given(dataSource.getAuth("tester")).willReturn(authWithIp("123.45.67.89"));
        given(dataSource.getAllAuthsByIp("123.45.67.89")).willReturn(Arrays.asList("Toaster", "Pester"));
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        // when
        command.executeCommand(sender, arguments);

        // then
        verify(service).send(eq(sender), eq(MessageKey.ACCOUNTS_OWNED_SELF), eq("2"));
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(sender).sendMessage(captor.capture());
        assertThat(captor.getValue(), containsString("Toaster, Pester"));
    }

    @Test
    void shouldCapDisplayedAccountsAndReportRemainder() {
        // given
        CommandSender sender = mockPlayerWithName("Tester");
        List<String> accounts = new java.util.ArrayList<>();
        for (int i = 0; i < 50; ++i) {
            accounts.add("Player" + i);
        }
        given(dataSource.getAuth("tester")).willReturn(authWithIp("1.2.3.4"));
        given(dataSource.getAllAuthsByIp("1.2.3.4")).willReturn(accounts);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        // when
        command.executeCommand(sender, Collections.emptyList());

        // then
        verify(service).send(eq(sender), eq(MessageKey.ACCOUNTS_OWNED_SELF), eq("50"));
        verify(service).send(eq(sender), eq(MessageKey.ACCOUNTS_MORE), eq("40"));
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(sender).sendMessage(captor.capture());
        assertThat(captor.getValue(), containsString("Player0, Player1"));
        assertThat(captor.getValue(), org.hamcrest.Matchers.not(containsString("Player10")));
    }

    @Test
    void shouldShowUsageForConsoleWithoutArguments() {
        // given
        CommandSender sender = mockSender();

        // when
        command.executeCommand(sender, Collections.emptyList());

        // then
        verify(sender).sendMessage("Usage: /authme accounts <player|ip>");
        org.mockito.Mockito.verifyNoInteractions(dataSource, service);
    }

    @ParameterizedTest(name = "auth present: {0}")
    @ValueSource(booleans = {true, false})
    void shouldReturnUnknownUserForUnknownAccount(boolean authPresent) {
        // given
        CommandSender sender = mockSender();
        List<String> arguments = Collections.singletonList("SomeUser");
        given(dataSource.getAuth("someuser")).willReturn(
            authPresent ? authWithIp("144.56.77.88") : null);
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        // when
        command.executeCommand(sender, arguments);

        // then
        verify(service).send(sender, MessageKey.UNKNOWN_USER);
        verify(sender, never()).sendMessage(anyString());
    }

    @Test
    void shouldReturnSingleAccountMessage() {
        // given
        CommandSender sender = mockSender();
        List<String> arguments = Collections.singletonList("SomeUser");
        given(dataSource.getAuth("someuser")).willReturn(authWithIp("56.78.90.123"));
        given(dataSource.getAllAuthsByIp("56.78.90.123")).willReturn(Collections.singletonList("SomeUser"));
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        // when
        command.executeCommand(sender, arguments);

        // then
        verify(service).send(eq(sender), eq(MessageKey.ACCOUNTS_SINGLE), eq("SomeUser"));
        verify(sender, never()).sendMessage(anyString());
    }

    // -----
    // Query by IP
    // -----
    @Test
    void shouldReturnIpUnknown() {
        // given
        CommandSender sender = mockSender();
        List<String> arguments = Collections.singletonList("123.45.67.89");
        given(dataSource.getAllAuthsByIp("123.45.67.89")).willReturn(Collections.emptyList());
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        // when
        command.executeCommand(sender, arguments);

        // then
        verify(service).send(sender, MessageKey.ACCOUNTS_IP_NOT_FOUND);
        verify(sender, never()).sendMessage(anyString());
    }

    @Test
    void shouldReturnSingleAccountForIpQuery() {
        // given
        CommandSender sender = mockSender();
        List<String> arguments = Collections.singletonList("24.24.48.48");
        given(dataSource.getAllAuthsByIp("24.24.48.48")).willReturn(Collections.singletonList("SomeUser"));
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        // when
        command.executeCommand(sender, arguments);

        // then
        verify(service).send(eq(sender), eq(MessageKey.ACCOUNTS_SINGLE), eq("24.24.48.48"));
        verify(sender, never()).sendMessage(anyString());
    }

    @Test
    void shouldReturnAccountListForIpQuery() {
        // given
        CommandSender sender = mockSender();
        List<String> arguments = Collections.singletonList("98.76.41.122");
        given(dataSource.getAllAuthsByIp("98.76.41.122")).willReturn(Arrays.asList("Tester", "Lester", "Taster"));
        setBukkitServiceToRunTaskAsynchronously(bukkitService);

        // when
        command.executeCommand(sender, arguments);

        // then
        verify(service).send(eq(sender), eq(MessageKey.ACCOUNTS_OWNED_OTHER), eq("98.76.41.122"), eq("3"));
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(sender).sendMessage(captor.capture());
        assertThat(captor.getValue(), containsString("Tester, Lester, Taster"));
    }

    private static PlayerAuth authWithIp(String ip) {
        return PlayerAuth.builder()
            .name("Test")
            .lastIp(ip)
            .build();
    }
}
