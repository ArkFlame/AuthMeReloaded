package fr.xephi.authme.platform;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.Suggestion;
import fr.xephi.authme.command.CommandInitializer;
import fr.xephi.authme.command.CommandMapper;
import fr.xephi.authme.permission.PermissionsManager;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockMakers;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;

/** Tab completion for labels must come from the shared, permission-filtered command mapper. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.WARN)
public class PaperBrigadierSuggestionTest {

    private CommandDispatcher<CommandSourceStack> dispatcher;

    @Mock(mockMaker = MockMakers.INLINE)
    private CommandSourceStack sourceStack;
    @Mock(mockMaker = MockMakers.INLINE)
    private CommandSender sender;
    @Mock
    private PermissionsManager permissionsManager;

    @BeforeEach
    public void setUp() {
        CommandMapper mapper = new CommandMapper(new CommandInitializer(), permissionsManager);
        PaperBrigadierCommandRegistrar registrar =
            new PaperBrigadierCommandRegistrar((commandSender, parts) -> true, mapper::getTabCompletions);
        dispatcher = new CommandDispatcher<>();
        lenient().when(sourceStack.getSender()).thenReturn(sender);
        for (PaperBrigadierCommandRegistration registration
            : registrar.buildRegistrations(new CommandInitializer().getCommands())) {
            dispatcher.getRoot().addChild(registration.getNode());
        }
    }

    @Test
    public void shouldCompleteChildLabelsFromSharedSource() {
        given(permissionsManager.hasPermission(any(CommandSender.class), any())).willReturn(true);

        assertThat(suggestionsFor("authme re"), hasItem("register"));
    }

    @Test
    public void shouldNotLeakPrivilegedLabelsToUnpermittedSender() {
        given(permissionsManager.hasPermission(any(CommandSender.class), any())).willReturn(false);

        assertThat(suggestionsFor("authme re"), not(hasItem("register")));
    }

    @Test
    public void shouldCompleteChildLabelsWithoutArguments() {
        given(permissionsManager.hasPermission(any(CommandSender.class), any())).willReturn(true);

        assertThat(suggestionsFor("authme "), hasItem("unreg"));
        assertThat(suggestionsFor("authme "), hasItem("unregister"));
    }

    @Test
    public void shouldNotSuggestForUnknownBase() {
        assertThat(suggestionsFor("bogus "), empty());
    }

    private List<String> suggestionsFor(String input) {
        return dispatcher.getCompletionSuggestions(dispatcher.parse(input, sourceStack)).join().getList().stream()
            .map(Suggestion::getText)
            .toList();
    }
}
