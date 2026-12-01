package fr.xephi.authme.platform;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.RedirectModifier;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import fr.xephi.authme.AuthMe;
import fr.xephi.authme.command.CommandArgumentDescription;
import fr.xephi.authme.command.CommandDescription;
import fr.xephi.authme.command.CommandUtils;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * Registers AuthMe commands in the Paper-derived Brigadier tree while delegating
 * all execution to the existing command handler.
 */
final class PaperBrigadierCommandRegistrar {

    private static final int COMMAND_SUCCESS = 1;
    private static final String FALLBACK_ARGUMENT_NAME = "unparsed";
    private static final String EXTRA_ARGUMENTS_NAME = "extraArgs";

    private final BiFunction<CommandSender, List<String>, Boolean> commandExecutor;
    private final BiFunction<CommandSender, List<String>, List<String>> completionProvider;

    PaperBrigadierCommandRegistrar(BiFunction<CommandSender, List<String>, Boolean> commandExecutor,
                                   BiFunction<CommandSender, List<String>, List<String>> completionProvider) {
        this.commandExecutor = commandExecutor;
        this.completionProvider = completionProvider;
    }

    void registerCommands(AuthMe plugin, Collection<CommandDescription> commands) {
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            Commands registrar = event.registrar();
            for (PaperBrigadierCommandRegistration command : buildRegistrations(commands)) {
                registrar.register(command.getNode(), command.getDescription(), command.getAliases());
            }
        });
    }

    List<PaperBrigadierCommandRegistration> buildRegistrations(Collection<CommandDescription> commands) {
        List<PaperBrigadierCommandRegistration> registrations = new ArrayList<>(commands.size());
        for (CommandDescription command : commands) {
            List<String> labels = command.getLabels();
            registrations.add(new PaperBrigadierCommandRegistration(
                buildLiteralNode(labels.get(0), command).build(),
                command.getDescription(),
                labels.subList(1, labels.size())));
        }
        return registrations;
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildLiteralNode(String label, CommandDescription command) {
        LiteralArgumentBuilder<CommandSourceStack> builder = new SuggestingLiteralBuilder(label)
            .executes(this::executeInput);

        List<CommandDescription> children = command.getChildren();
        if (!children.isEmpty()) {
            for (CommandDescription child : children) {
                for (String childLabel : child.getLabels()) {
                    builder.then(buildLiteralNode(childLabel, child));
                }
            }
            builder.then(createArgument(FALLBACK_ARGUMENT_NAME, StringArgumentType.greedyString()));
            return builder;
        }

        List<CommandArgumentDescription> arguments = command.getArguments();
        if (isEmailAddCommand(command)) {
            builder.then(createArgument(FALLBACK_ARGUMENT_NAME, StringArgumentType.greedyString()));
        } else if (arguments.isEmpty()) {
            builder.then(createArgument(EXTRA_ARGUMENTS_NAME, StringArgumentType.greedyString()));
        } else {
            addArgumentChain(builder, arguments);
        }
        return builder;
    }

    private static boolean isEmailAddCommand(CommandDescription command) {
        List<String> labels = command.getLabels();
        List<CommandArgumentDescription> arguments = command.getArguments();
        return labels.contains("add") && arguments.size() == 2
            && "email".equals(arguments.get(0).getName())
            && "verifyEmail".equals(arguments.get(1).getName());
    }

    private void addArgumentChain(ArgumentBuilder<CommandSourceStack, ?> parent,
                                  List<CommandArgumentDescription> arguments) {
        // Build from innermost argument outward: then(ArgumentBuilder) calls build() immediately
        // in standard Brigadier, so intermediate nodes must have their children set before building.
        int lastIndex = arguments.size() - 1;
        CommandNode<CommandSourceStack> innerChain = null;
        for (int index = lastIndex; index >= 0; --index) {
            CommandArgumentDescription argument = arguments.get(index);
            RequiredArgumentBuilder<CommandSourceStack, String> argBuilder = createArgument(argument.getName(),
                index == lastIndex ? StringArgumentType.greedyString() : AnyWordArgumentType.INSTANCE);
            argBuilder.suggests(this::suggest);
            if (innerChain != null) {
                argBuilder.then(innerChain);
            }
            innerChain = argBuilder.build();
        }
        parent.then(innerChain);
    }

    private CompletableFuture<Suggestions> suggest(CommandContext<CommandSourceStack> context,
                                                   SuggestionsBuilder builder) {
        CommandSender sender = context.getSource().getSender();
        List<String> parts = splitInputPreservingEmpty(context.getInput());
        for (String suggestion : completionProvider.apply(sender, parts)) {
            builder.suggest(suggestion);
        }
        return builder.buildFuture();
    }

    /** Splits Brigadier input without trimming, so a trailing space yields an empty completion prefix. */
    private static List<String> splitInputPreservingEmpty(String input) {
        String value = input == null ? "" : input;
        if (value.startsWith("/")) {
            value = value.substring(1);
        }
        List<String> parts = new ArrayList<>();
        for (String part : value.split(" ", -1)) {
            parts.add(part);
        }
        return parts;
    }

    /**
     * Literal builder whose node delegates listing suggestions to the shared command handler, so label
     * completion uses the same permission-filtered source as the platform-independent command logic.
     */
    private final class SuggestingLiteralBuilder extends LiteralArgumentBuilder<CommandSourceStack> {

        SuggestingLiteralBuilder(String literal) {
            super(literal);
        }

        @Override
        public LiteralCommandNode<CommandSourceStack> build() {
            LiteralCommandNode<CommandSourceStack> node = new SuggestingLiteralNode(
                getLiteral(), getCommand(), getRequirement(), getRedirect(), getRedirectModifier(), isFork());
            for (CommandNode<CommandSourceStack> argument : getArguments()) {
                node.addChild(argument);
            }
            return node;
        }
    }

    private final class SuggestingLiteralNode extends LiteralCommandNode<CommandSourceStack> {

        SuggestingLiteralNode(String literal, Command<CommandSourceStack> command,
                              Predicate<CommandSourceStack> requirement, CommandNode<CommandSourceStack> redirect,
                              RedirectModifier<CommandSourceStack> modifier, boolean fork) {
            super(literal, command, requirement, redirect, modifier, fork);
        }

        @Override
        public CompletableFuture<Suggestions> listSuggestions(CommandContext<CommandSourceStack> context,
                                                               SuggestionsBuilder builder) {
            return suggest(context, builder);
        }
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> createArgument(String name, ArgumentType<String> type) {
        return RequiredArgumentBuilder.<CommandSourceStack, String>argument(name, type).executes(this::executeInput);
    }

    /** Reads any non-whitespace characters; wrapped in {@link CustomArgumentType} so Paper's bridge accepts it. */
    private static final class AnyWordArgumentType implements CustomArgumentType<String, String> {
        static final AnyWordArgumentType INSTANCE = new AnyWordArgumentType();

        @Override
        public String parse(StringReader reader) throws CommandSyntaxException {
            int start = reader.getCursor();
            while (reader.canRead() && reader.peek() != ' ') {
                reader.skip();
            }
            return reader.getString().substring(start, reader.getCursor());
        }

        @Override
        public ArgumentType<String> getNativeType() {
            return StringArgumentType.word();
        }
    }

    private int executeInput(CommandContext<CommandSourceStack> context) {
        Boolean executed = commandExecutor.apply(context.getSource().getSender(),
            CommandUtils.splitInput(context.getInput()));
        return Boolean.TRUE.equals(executed) ? COMMAND_SUCCESS : 0;
    }
}
