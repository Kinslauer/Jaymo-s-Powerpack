package slimeknights.mantle.command.client;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.client.Minecraft;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.resources.Identifier;
import slimeknights.mantle.command.SourcesCommand;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.packs.resources.Resource;

import java.util.ArrayList;
import java.util.List;

/** Command to list all sources for a file in a resource pack */
public class ClientSourcesCommand {
  /** List of subcommands to add */
  private static final List<SourceFolder> FOLDERS = new ArrayList<>();

  /** A folder with its own sub command */
  private record SourceFolder(String argument, String folder, String extension, SuggestionProvider<FabricClientCommandSource> suggestionProvider) {}

  /** Registers this command with the builder */
  public static void register(LiteralArgumentBuilder<FabricClientCommandSource> subCommand) {
    subCommand.then(ClientCommands.literal("path")
      .then(ClientCommands.argument("path", IdentifierArgument.id())
        .executes(context -> run(context, context.getArgument("path", Identifier.class)))));
    for (SourceFolder source : FOLDERS) {
      subCommand.then(ClientCommands.literal(source.argument())
        .then(ClientCommands.argument("id", IdentifierArgument.id()).suggests(source.suggestionProvider())
          .executes(context -> {
            Identifier id = context.getArgument("id", Identifier.class);
            return run(context, id.withPath(source.folder() + '/' + id.getPath() + source.extension()));
          })));
    }
  }

  /** Lists the resource packs holding the given file, as {@link SourcesCommand} does for data packs */
  private static int run(CommandContext<FabricClientCommandSource> context, Identifier path) throws CommandSyntaxException {
    List<String> packs = Minecraft.getInstance().getResourceManager().getResourceStack(path).stream().map(Resource::sourcePackId).toList();
    if (packs.isEmpty()) {
      throw SourcesCommand.NOT_FOUND.create(path);
    }
    MutableComponent component = Component.translatableEscape("command.mantle.sources.success", path);
    for (String pack : packs) {
      component = component.append(Component.literal("\n* " + (pack.isEmpty() ? "<unnamed>" : pack)));
    }
    context.getSource().sendFeedback(component);
    return packs.size();
  }


  /* Registering interesting folders */

  /** Suggests values using the passed suggestion provider */
  public static void register(String argument, String folder, String extension, SuggestionProvider<FabricClientCommandSource> suggestionProvider) {
    FOLDERS.add(new SourceFolder(argument, folder, extension, suggestionProvider));
  }

  public static void registerMinecraft(String folder, SuggestionProvider<FabricClientCommandSource> suggestionProvider) {
    register(folder, folder, ".json", suggestionProvider);
  }
}
