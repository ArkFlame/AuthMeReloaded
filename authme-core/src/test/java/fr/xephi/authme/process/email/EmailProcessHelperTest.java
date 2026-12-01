package fr.xephi.authme.process.email;

import fr.xephi.authme.ConsoleLogger;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.data.auth.PlayerAuth;
import fr.xephi.authme.data.auth.PlayerCache;
import fr.xephi.authme.datasource.DataSource;
import fr.xephi.authme.message.MessageKey;
import fr.xephi.authme.output.ConsoleLoggerFactory;
import fr.xephi.authme.service.CommonService;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Test for {@link EmailProcessHelper#persistEmail}.
 */
@ExtendWith(MockitoExtension.class)
class EmailProcessHelperTest {

    private final ConsoleLogger logger = ConsoleLoggerFactory.get(EmailProcessHelperTest.class);

    @Mock
    private CommonService service;
    @Mock
    private DataSource dataSource;
    @Mock
    private PlayerCache playerCache;
    @Mock
    private Player player;

    @BeforeAll
    static void setUpLogger() {
        TestHelper.setupLogger();
    }

    @ParameterizedTest(name = "save successful={0}")
    @CsvSource({"true, new@example.org, EMAIL_CHANGED_SUCCESS", "false, null, ERROR"})
    void shouldPersistEmail(boolean saveSuccessful, String expectedCacheEmail, MessageKey expectedMessage) {
        PlayerAuth auth = PlayerAuth.builder().name("bobby").email("old@example.org").build();
        given(dataSource.updateEmail(any(PlayerAuth.class))).willReturn(saveSuccessful);

        boolean result = EmailProcessHelper.persistEmail(service, dataSource, playerCache, logger, auth, player,
            "new@example.org", MessageKey.EMAIL_CHANGED_SUCCESS);

        assertThat(result, equalTo(saveSuccessful));
        // The instance handed in (potentially the shared cached auth) is never mutated.
        assertThat(auth.getEmail(), equalTo("old@example.org"));
        if (saveSuccessful) {
            ArgumentCaptor<PlayerAuth> captor = ArgumentCaptor.forClass(PlayerAuth.class);
            verify(playerCache).updatePlayerIfPresent(captor.capture());
            assertThat(captor.getValue().getEmail(), equalTo(expectedCacheEmail));
            assertThat(captor.getValue().getNickname(), equalTo("bobby"));
        } else {
            verifyNoInteractions(playerCache);
        }
        verify(service).send(player, expectedMessage);
    }

    @Test
    void shouldPersistThroughDetachedCopySoCachedAuthNeverHoldsAFailedAddress() {
        PlayerAuth auth = PlayerAuth.builder().name("bobby").email("old@example.org").build();
        AtomicReference<PlayerAuth> written = new AtomicReference<>();
        given(dataSource.updateEmail(any(PlayerAuth.class))).willAnswer(invocation -> {
            PlayerAuth persisted = invocation.getArgument(0);
            written.set(persisted);
            // The shared cached instance must still carry the old address during the DB write.
            assertThat(auth.getEmail(), equalTo("old@example.org"));
            return false;
        });

        boolean result = EmailProcessHelper.persistEmail(service, dataSource, playerCache, logger, auth, player,
            "new@example.org", MessageKey.EMAIL_CHANGED_SUCCESS);

        assertThat(result, equalTo(false));
        assertThat(written.get().getNickname(), equalTo("bobby"));
        assertThat(written.get().getEmail(), equalTo("new@example.org"));
        assertThat(auth.getEmail(), equalTo("old@example.org"));
        verifyNoInteractions(playerCache);
    }

    @Test
    void shouldRestoreEmailAndReportErrorWhenSaveThrows() {
        PlayerAuth auth = PlayerAuth.builder().name("bobby").email("old@example.org").build();
        given(dataSource.updateEmail(any(PlayerAuth.class))).willThrow(new IllegalStateException("db down"));

        boolean result = EmailProcessHelper.persistEmail(service, dataSource, playerCache, logger, auth, player,
            "new@example.org", MessageKey.EMAIL_CHANGED_SUCCESS);

        assertThat(result, equalTo(false));
        assertThat(auth.getEmail(), equalTo("old@example.org"));
        verifyNoInteractions(playerCache);
        verify(service).send(player, MessageKey.ERROR);
    }
}
