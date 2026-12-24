package slimeknights.mantle.command.client;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.client.Minecraft;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import com.mojang.brigadier.CommandDispatcher;
import java.util.ArrayList;
import java.util.List;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.client.book.BookLoader;

import java.util.function.Consumer;

/**
 * Root command for all commands in mantle
 */
public class MantleClientCommand {
  /** Suggestion provider that lists registered book ids */
  public static SuggestionProvider<FabricClientCommandSource> REGISTERED_BOOKS;
  /** Suggestion provider that lists registered book domains */
  public static SuggestionProvider<FabricClientCommandSource> REGISTERED_BOOK_DOMAINS;


  /** Registers all Mantle client command related content */
  public static void init() {
    // register arguments
    // client commands are never sent to the server, so their suggestions need no registering
    REGISTERED_BOOKS = (context, builder) ->
      SharedSuggestionProvider.suggestResource(BookLoader.getAllBooks(), builder);
    REGISTERED_BOOK_DOMAINS = (context, builder) ->
      SharedSuggestionProvider.suggest(BookLoader.getAllBooks().stream().map(Identifier::getNamespace).distinct(), builder);

    // source command suggestions
    ClientSourcesCommand.registerMinecraft("atlases", (context, builder) -> {
      List<Identifier> atlases = new ArrayList<>();
      Minecraft.getInstance().getAtlasManager().forEach((id, atlas) -> atlases.add(id));
      return SharedSuggestionProvider.suggestResource(atlases, builder);
    });
    ClientSourcesCommand.registerMinecraft("blockstates", (context, builder)
      -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.BLOCK.keySet(), builder));
    ClientSourcesCommand.register("item_models", "models/item", ".json", (context, builder)
      -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet(), builder));

    // add command listener
    ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> registerCommand(dispatcher));
  }

  /** Registers a sub command for the root Mantle client command */
  private static void register(LiteralArgumentBuilder<FabricClientCommandSource> root, String name, Consumer<LiteralArgumentBuilder<FabricClientCommandSource>> consumer) {
    LiteralArgumentBuilder<FabricClientCommandSource> subCommand = ClientCommands.literal(name);
    consumer.accept(subCommand);
    root.then(subCommand);
  }

  /** Event listener to register the Mantle client command */
  private static void registerCommand(CommandDispatcher<FabricClientCommandSource> dispatcher) {
    LiteralArgumentBuilder<FabricClientCommandSource> builder = ClientCommands.literal("mantle");

    // sub commands
    register(builder, "book", BookCommand::register);
    register(builder, "clear_book_cache", ClearBookCacheCommand::register);
    // sources assets is registered as a client command
    register(builder, "sources", b -> {
      register(b, "assets", ClientSourcesCommand::register);
    });

    // register final command
    dispatcher.register(builder);
  }
}
