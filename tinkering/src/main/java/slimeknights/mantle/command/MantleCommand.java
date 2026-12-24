package slimeknights.mantle.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.Registries;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.world.level.gamerules.GameRules;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.RegisterCommandsEvent;
import slimeknights.mantle.command.argument.RegistryArgument;
import slimeknights.mantle.command.argument.TagSourceArgument;
import slimeknights.mantle.command.tags.DumpAllTagsCommand;
import slimeknights.mantle.command.tags.ModifyTagCommand;
import slimeknights.mantle.command.tags.TagEntriesCommand;
import slimeknights.mantle.command.tags.TagValuesCommand;
import slimeknights.mantle.command.tags.TagsForCommand;

import java.util.function.Consumer;

/**
 * Root command for all commands in mantle
 */
public class MantleCommand {
  /** Permission level that allows a user to build in spawn protected areas */
  public static final PermissionCheck PERMISSION_EDIT_SPAWN = Commands.LEVEL_MODERATORS;
  /** Permission level that can run standard game commands, used by command blocks and functions */
  public static final PermissionCheck PERMISSION_GAME_COMMANDS = Commands.LEVEL_GAMEMASTERS;
  /** Standard permission level for server operators */
  public static final PermissionCheck PERMISSION_PLAYER_COMMANDS = Commands.LEVEL_ADMINS;
  /** Permission level for the server owner, server console, or the player in single player */
  public static final PermissionCheck PERMISSION_OWNER = Commands.LEVEL_OWNERS;

  /** Registers all Mantle command related content */
  public static void init() {
    RegistryArgument.registerSuggestions();
    TagSourceArgument.registerSuggestions();

    // register interesting sources
    SourcesCommand.register(Registries.LOOT_TABLE);
    SourcesCommand.register(Registries.elementsDirPath(Registries.RECIPE), (context, builder)
      -> SharedSuggestionProvider.suggestResource(context.getSource().getServer().getRecipeManager().getRecipes().stream().map(recipe -> recipe.id().identifier()), builder));

    // add command listener
    NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, MantleCommand::registerCommand);
  }

  /** Registers a sub command for the root Mantle command */
  private static void register(LiteralArgumentBuilder<CommandSourceStack> root, String name, Consumer<LiteralArgumentBuilder<CommandSourceStack>> consumer) {
    LiteralArgumentBuilder<CommandSourceStack> subCommand = Commands.literal(name);
    consumer.accept(subCommand);
    root.then(subCommand);
  }

  /** Event listener to register the Mantle command */
  private static void registerCommand(RegisterCommandsEvent event) {
    LiteralArgumentBuilder<CommandSourceStack> builder = Commands.literal("mantle");
    CommandBuildContext context = event.getBuildContext();

    // sub commands
    register(builder, "tags", b -> {
      register(b, "view", TagValuesCommand::register);
      register(b, "entries", TagEntriesCommand::register);
      register(b, "dump", DumpAllTagsCommand::register);
      register(b, "for", TagsForCommand::register);
      register(b, "preference", TagPreferenceCommand::register);
      ModifyTagCommand.register(b);
    });
    register(builder, "dump_loot_modifiers", DumpLootModifiers::register);
    register(builder, "remove", b -> {
      b = b.requires(sender -> MantleCommand.PERMISSION_GAME_COMMANDS.check(sender.permissions()));
      register(b, "recipes", b2 -> RemoveRecipesCommand.register(b2, context));
      RemoveDataCommand.register(b);
    });
    // sources assets is registered as a client command
    register(builder, "sources", b -> {
      register(b, "data", SourcesCommand::register);
    });
    register(builder, "hunger", HungerCommand::register);

    // register final command
    event.getDispatcher().register(builder);
  }

  /* Helpers */

  /**
   * Returns true if the source either does not have reduced debug info or they have the proper level
   * Allows limiting a command that prints debug info to not work in reduced debug info
   * @param source             Command source
   * @param reducedDebugLevel  Level to use when reduced debug info is true
   * @return  True if the command can be run
   */
  public static boolean requiresDebugInfoOrOp(CommandSourceStack source, PermissionCheck reducedDebugLevel) {
    // the server asks with a source in no level when it marks which commands need permission: count those as needing it
    ServerLevel level = source.getLevel();
    return (level != null && !level.getGameRules().get(GameRules.REDUCED_DEBUG_INFO)) || reducedDebugLevel.check(source.permissions());
  }
}
