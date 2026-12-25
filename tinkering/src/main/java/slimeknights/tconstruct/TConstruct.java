package slimeknights.tconstruct;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import com.jaymostinkering.neo.bus.IEventBus;
import com.jaymostinkering.neo.bus.SubscribeEvent;
import com.jaymostinkering.neo.fml.ModContainer;
import com.jaymostinkering.neo.fml.common.EventBusSubscriber;
import com.jaymostinkering.neo.fml.event.lifecycle.FMLCommonSetupEvent;
import com.jaymostinkering.neo.network.event.RegisterPayloadHandlersEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import slimeknights.tconstruct.common.TinkerModule;
import slimeknights.tconstruct.common.TinkerCompostables;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.common.network.TinkerNetwork;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.gadgets.TinkerGadgets;
import slimeknights.tconstruct.library.TinkerAttributes;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.TinkerEffects;
import slimeknights.tconstruct.library.TinkerItemDisplays;
import slimeknights.tconstruct.library.advancement.TinkerAdvancements;
import slimeknights.tconstruct.library.loot.TinkerLoot;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.resource.ResourceId;
import slimeknights.tconstruct.library.tools.definition.ToolDefinitionLoader;
import slimeknights.tconstruct.library.tools.layout.StationSlotLayoutLoader;
import slimeknights.tconstruct.library.utils.Util;
import slimeknights.tconstruct.shared.TinkerCommons;
import slimeknights.tconstruct.shared.TinkerCreativeTabs;
import slimeknights.tconstruct.shared.TinkerMaterials;
import slimeknights.tconstruct.shared.command.TConstructCommand;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.tables.TinkerTables;
import slimeknights.tconstruct.tools.TinkerModifiers;
import slimeknights.tconstruct.tools.TinkerToolParts;
import slimeknights.tconstruct.tools.TinkerTools;
import slimeknights.tconstruct.world.TinkerStructures;
import slimeknights.tconstruct.world.worldgen.WorldgenTypes;
import slimeknights.tconstruct.world.TinkerWorld;

import java.util.Locale;
import java.util.Random;

/**
 * TConstruct, the tool mod. Craft your tools with style, then modify until the original is gone!
 *
 * @author mDiyo
 * <p>
 * In Jaymo's Tinkering this is built by {@link com.jaymostinkering.JaymosTinkering} after Mantle, with the stand-in mod
 * bus; the optional mod plugins (Immersive Engineering, JSON Things, Diet, Crafting Tweaks) are not ported.
 */
@EventBusSubscriber(modid = TConstruct.MOD_ID)
public class TConstruct {
  public static final String MOD_ID = "tconstruct";
  public static final Logger LOG = LogManager.getLogger(MOD_ID);
  public static final Random RANDOM = new Random();

  /* Instance of this mod, used for grabbing prototype fields */
  public static TConstruct instance;

  public TConstruct(IEventBus modEventBus, ModContainer modContainer) {
    instance = this;

    Config.init(modContainer);
    TinkerItemDisplays.init();
    MaterialRegistry.init();
    // init deferred registers
    TinkerModule.initRegisters(modEventBus);
    TinkerAttributes.init(modEventBus);
    TinkerData.register(modEventBus);
    TinkerLoot.init(modEventBus);
    TinkerAdvancements.register(modEventBus);
    TinkerEffects.register(modEventBus);
    TinkerRecipes.init(modEventBus);
    TinkerCreativeTabs.register(modEventBus);
    TConstructCommand.init(modEventBus);

    // base
    modEventBus.register(new TinkerCommons());
    modEventBus.register(new TinkerMaterials());
    modEventBus.register(new TinkerGadgets());
    // world
    modEventBus.register(new TinkerWorld());
    modEventBus.register(new TinkerStructures(modEventBus));
    new WorldgenTypes(modEventBus);
    // tools
    modEventBus.register(new TinkerTables());
    modEventBus.register(new TinkerModifiers(modEventBus));
    modEventBus.register(new TinkerToolParts());
    modEventBus.register(new TinkerTools());
    // smeltery
    modEventBus.register(new TinkerSmeltery());
    modEventBus.register(new TinkerFluids(modEventBus));

    // other events
    modEventBus.addListener(RegisterPayloadHandlersEvent.class, TinkerNetwork::registerPackets);
    TinkerTags.init();
    TinkerCompostables.init();
  }

  @SubscribeEvent
  static void commonSetup(final FMLCommonSetupEvent event) {
    ToolDefinitionLoader.init();
    StationSlotLayoutLoader.init();
  }


  /* FIXME: move to aliases on the deferred register
  private static void missingMappings(MissingMappingsEvent event) {
    RegistrationHelper.handleMissingMappings(event, MOD_ID, Registries.ITEM, name -> switch (name) {
      // removed shurikens
      case "glow_ball", "efln_ball", "quartz_shuriken", "flint_shuriken" -> TinkerTools.shuriken.get();
      // restore standard ID for slimecage
      case "slimy_chestplate" -> TinkerTools.slimesuit.get(ArmorType.CHESTPLATE);
      default -> null;
    });
  }
   */

  /* Utils */

  /**
   * Gets a resource location for Tinkers
   * @param name  Resource path
   * @return  Location for tinkers
   */
  public static <T> ResourceId<T> resourceId(String name) {
    return ResourceId.build(MOD_ID, name);
  }

  /**
   * Gets a resource location for Tinkers
   * @param name  Resource path
   * @return  Location for tinkers
   */
  public static Identifier getResource(String name) {
    return Identifier.fromNamespaceAndPath(MOD_ID, name);
  }

  /**
   * Returns the given Resource prefixed with tinkers resource location. Use this function instead of hardcoding
   * resource locations.
   */
  public static String resourceString(String res) {
    return MOD_ID + ':' + res;
  }

  /**
   * Prefixes the given unlocalized name with tinkers prefix. Use this when passing unlocalized names for a uniform
   * namespace.
   */
  public static String prefix(String name) {
    return MOD_ID + "." + name.toLowerCase(Locale.US);
  }

  /** Makes a Tinker's description ID */
  public static String makeDescriptionId(String type, String name) {
    return type + "." + MOD_ID + "." + name;
  }

  /**
   * Makes a translation key for the given name
   * @param base  Base name, such as "block" or "gui"
   * @param name  Object name
   * @return  Translation key
   */
  public static String makeTranslationKey(String base, String name) {
    return Util.makeTranslationKey(base, getResource(name));
  }

  /**
   * Makes a translation text component for the given name
   * @param base  Base name, such as "block" or "gui"
   * @param name  Object name
   * @return  Translation key
   */
  public static MutableComponent makeTranslation(String base, String name) {
    return Component.translatable(makeTranslationKey(base, name));
  }

  /**
   * Makes a translation text component for the given name
   * @param base       Base name, such as "block" or "gui"
   * @param name       Object name
   * @param arguments  Additional arguments to the translation
   * @return  Translation key
   */
  public static MutableComponent makeTranslation(String base, String name, Object... arguments) {
    return Component.translatable(makeTranslationKey(base, name), arguments);
  }

  /**
   * Makes a translation tooltip component using {@link ChatFormatting#GRAY)}.
   * @param base  Base name, such as "block" or "gui"
   * @param name  Object name
   * @return  Translation key
   */
  public static MutableComponent makeTooltip(String base, String name) {
    return makeTranslation(base, name).withStyle(ChatFormatting.GRAY);
  }

  /**
   * This function is called in the constructor in some internal classes that are a common target for addons to wrongly extend.
   * These classes will cause issues if blindly used by the addon, and are typically trivial for the addon to implement
   * the parts they need if they just put in some effort understanding the code they are copying.
   * <p>
   * As a reminder for addon devs, anything that is not in the library package can and will change arbitrarily. If you need to use a feature outside library, request it on our github.
   * @param self  Class to validate
   */
  public static void sealTinkersClass(Object self, String base, String solution) {
    // note for future maintainers: this does not use Java 9's sealed classes as unless you use modules those are restricted to the same package.
    // Dumb restriction but not like we can change it.
    String name = self.getClass().getName();
    if (!name.startsWith("slimeknights.tconstruct.")) {
      throw new IllegalStateException(base + " being extended from invalid package " + name + ". " + solution);
    }
  }
}
