package slimeknights.tconstruct.shared;

import net.minecraft.client.color.item.ItemTintSources;
import slimeknights.tconstruct.tools.client.ModifierCrystalTint;
import com.jaymostinkering.neo.client.event.RegisterClientReloadListenersEvent;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.SpriteSourceRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.minecraft.client.renderer.item.ItemModels;
import slimeknights.tconstruct.common.recipe.RecipeCacheInvalidator;
import slimeknights.tconstruct.fluids.FluidClientEvents;
import slimeknights.tconstruct.gadgets.GadgetClientEvents;
import slimeknights.tconstruct.library.client.armor.texture.ArmorTextureSupplier;
import slimeknights.tconstruct.library.client.book.TinkerBook;
import slimeknights.tconstruct.library.client.armor.texture.DyedArmorTextureSupplier;
import slimeknights.tconstruct.library.client.armor.texture.FirstArmorTextureSupplier;
import slimeknights.tconstruct.library.client.armor.texture.FixedArmorTextureSupplier;
import slimeknights.tconstruct.library.client.armor.texture.MaterialArmorTextureSupplier;
import slimeknights.tconstruct.library.client.armor.texture.MaterialHasFallbackTextureSupplier;
import slimeknights.tconstruct.library.client.armor.texture.TrimArmorTextureSupplier;
import slimeknights.tconstruct.library.client.data.spritetransformer.FramesSpriteTransformer;
import slimeknights.tconstruct.library.client.data.spritetransformer.GreyToColorMapping;
import slimeknights.tconstruct.library.client.data.spritetransformer.GreyToSpriteTransformer;
import slimeknights.tconstruct.library.client.data.spritetransformer.IColorMapping;
import slimeknights.tconstruct.library.client.data.spritetransformer.ISpriteTransformer;
import slimeknights.tconstruct.library.client.data.spritetransformer.OffsettingSpriteTransformer;
import slimeknights.tconstruct.library.client.data.spritetransformer.RecolorSpriteTransformer;
import slimeknights.tconstruct.library.client.materials.MaterialRenderInfoLoader;
import slimeknights.tconstruct.library.client.model.block.FluidTextureModel;
import slimeknights.tconstruct.library.client.model.block.TankModel;
import slimeknights.tconstruct.library.client.model.tools.MaterialBlockModel;
import slimeknights.tconstruct.library.client.model.tools.MaterialModel;
import slimeknights.tconstruct.library.client.model.tools.ToolModel;
import slimeknights.tconstruct.library.client.model.tools.ToolOverridesModel;
import slimeknights.tconstruct.library.client.modifiers.ModifierIconManager;
import slimeknights.tconstruct.library.client.modifiers.model.ModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.NormalModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.DyedModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.fluid.FluidModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.fluid.TankModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.material.MaterialHasFallbackModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.material.MaterialModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.nested.CompoundModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.nested.ConditionalModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.nested.NestedModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.specialized.BannerModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.specialized.PotionModifierModel;
import slimeknights.tconstruct.library.client.modifiers.model.specialized.TrimModifierModel;
import slimeknights.tconstruct.smeltery.SmelteryClientEvents;
import slimeknights.tconstruct.tables.TableClientEvents;
import slimeknights.tconstruct.tools.ToolClientEvents;
import slimeknights.tconstruct.tools.client.ClientInteractionHandler;
import slimeknights.tconstruct.tools.client.ModifierClientEvents;
import slimeknights.tconstruct.tools.client.ShieldBannerModifierSpriteSource;
import slimeknights.tconstruct.tools.client.SlimeskullModifierModel;
import slimeknights.tconstruct.tools.client.ToolRenderEvents;
import slimeknights.tconstruct.world.WorldClientEvents;

import static slimeknights.tconstruct.TConstruct.getResource;

/**
 * Tinkers' client start-up, called from the client entrypoint after the common start-up has registered everything. On
 * NeoForge this was a mod class plus event subscribers; here each module has an {@code init()} that calls Fabric
 * directly. This class should only be referenced on the client side.
 */
public class TinkerClient {
  private TinkerClient() {}

  /** Runs the client start-up */
  public static void init() {
    TinkerBook.initBook();

    RegisterClientReloadListenersEvent listeners = new RegisterClientReloadListenersEvent();
    // needs to register listeners early enough for minecraft to load
    ModifierIconManager.init(listeners);
    MaterialRenderInfoLoader.init(listeners);

    // a world whose data failed to load never applied its recipes; don't hold back the next server's
    ClientPlayConnectionEvents.INIT.register((listener, client) -> RecipeCacheInvalidator.discardReload());

    // the client has no recipe reload of its own; its caches are told when the server's tags arrive
    CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
      if (client) {
        RecipeCacheInvalidator.reload(true);
      }
    });

    // item model types
    ItemTintSources.ID_MAPPER.put(ModifierCrystalTint.ID, ModifierCrystalTint.MAP_CODEC);
    ItemModels.ID_MAPPER.put(MaterialModel.ID, MaterialModel.Unbaked.MAP_CODEC);
    ItemModels.ID_MAPPER.put(ToolModel.ID, ToolModel.Unbaked.MAP_CODEC);
    ItemModels.ID_MAPPER.put(ToolOverridesModel.ID, ToolOverridesModel.Unbaked.MAP_CODEC);
    ItemModels.ID_MAPPER.put(TankModel.ID, TankModel.Item.Unbaked.MAP_CODEC);
    ItemModels.ID_MAPPER.put(MaterialBlockModel.ID, MaterialBlockModel.Item.Unbaked.MAP_CODEC);

    // textures made from others
    SpriteSourceRegistry.register(getResource("shield_banner_to_modifier"), ShieldBannerModifierSpriteSource.MAP_CODEC);

    // block state model types
    TankModel.register();
    FluidTextureModel.register();
    MaterialBlockModel.register();

    // modifier models
    ModifierModel.LOADER.register(getResource("empty"), ModifierModel.EMPTY.getLoader());
    ModifierModel.LOADER.register(getResource("compound"), CompoundModifierModel.LOADER);
    ModifierModel.LOADER.register(getResource("conditional"), ConditionalModifierModel.LOADER);
    ModifierModel.LOADER.register(getResource("trait"), NestedModifierModel.Trait.LOADER);
    ModifierModel.LOADER.register(getResource("crafted"), NestedModifierModel.Crafted.LOADER);
    ModifierModel.LOADER.register(getResource("basic"), NormalModifierModel.LOADER);
    ModifierModel.LOADER.register(getResource("dyed"), DyedModifierModel.LOADER);
    ModifierModel.LOADER.register(getResource("material_index"), MaterialModifierModel.Index.LOADER);
    ModifierModel.LOADER.register(getResource("persistent_material"), MaterialModifierModel.PersistentData.LOADER);
    ModifierModel.LOADER.register(getResource("dyed_material"), MaterialModifierModel.Dyed.LOADER);
    ModifierModel.LOADER.register(getResource("potion"), PotionModifierModel.LOADER);
    ModifierModel.LOADER.register(getResource("armor_trim"), TrimModifierModel.Armor.LOADER);
    ModifierModel.LOADER.register(getResource("custom_trim"), TrimModifierModel.Custom.LOADER);
    ModifierModel.LOADER.register(getResource("banner"), BannerModifierModel.LOADER);
    ModifierModel.LOADER.register(getResource("fluid"), FluidModifierModel.LOADER);
    ModifierModel.LOADER.register(getResource("tank"), TankModifierModel.LOADER);
    ModifierModel.LOADER.register(getResource("material_has_fallback"), MaterialHasFallbackModifierModel.LOADER);

    ModifierModel.LOADER.register(getResource("slimeskull"), SlimeskullModifierModel.LOADER);

    // layers of armor drawn on the body
    ArmorTextureSupplier.LOADER.register(getResource("fixed"), FixedArmorTextureSupplier.LOADER);
    ArmorTextureSupplier.LOADER.register(getResource("dyed"), DyedArmorTextureSupplier.LOADER);
    ArmorTextureSupplier.LOADER.register(getResource("first_present"), FirstArmorTextureSupplier.LOADER);
    ArmorTextureSupplier.LOADER.register(getResource("material"), MaterialArmorTextureSupplier.Material.LOADER);
    ArmorTextureSupplier.LOADER.register(getResource("persistent_data"), MaterialArmorTextureSupplier.PersistentData.LOADER);
    ArmorTextureSupplier.LOADER.register(getResource("material_has_fallback"), MaterialHasFallbackTextureSupplier.LOADER);
    ArmorTextureSupplier.LOADER.register(getResource("trim"), TrimArmorTextureSupplier.LOADER);

    // ways a material recolors a part, for the part texture command
    ISpriteTransformer.SERIALIZER.registerDeserializer(RecolorSpriteTransformer.NAME, RecolorSpriteTransformer.DESERIALIZER);
    GreyToSpriteTransformer.init();
    ISpriteTransformer.SERIALIZER.registerDeserializer(OffsettingSpriteTransformer.NAME, OffsettingSpriteTransformer.DESERIALIZER);
    ISpriteTransformer.SERIALIZER.registerDeserializer(FramesSpriteTransformer.NAME, FramesSpriteTransformer.DESERIALIZER);
    IColorMapping.SERIALIZER.registerDeserializer(GreyToColorMapping.NAME, GreyToColorMapping.DESERIALIZER);

    // modules
    CommonsClientEvents.init(listeners);
    WorldClientEvents.init(listeners);
    GadgetClientEvents.init();
    FluidClientEvents.init();
    TableClientEvents.init();
    SmelteryClientEvents.init(listeners);
    ToolClientEvents.init(listeners);
    ModifierClientEvents.init();
    ToolRenderEvents.init();
    ClientInteractionHandler.init();
  }
}
