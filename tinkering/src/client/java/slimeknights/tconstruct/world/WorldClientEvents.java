package slimeknights.tconstruct.world;

import com.jaymostinkering.mixin.client.SkullBlockRendererAccessor;
import com.jaymostinkering.neo.client.event.RegisterClientReloadListenersEvent;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.object.skull.PiglinHeadModel;
import net.minecraft.client.model.object.skull.SkullModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.client.particle.SlimeParticle;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.tools.client.SlimeskullArmorRenderer;
import slimeknights.tconstruct.tools.data.material.MaterialIds;
import slimeknights.tconstruct.world.block.FoliageType;
import slimeknights.tconstruct.world.client.SkullModelHelper;
import slimeknights.tconstruct.world.client.SlimeColorReloadListener;
import slimeknights.tconstruct.world.client.SlimeColorizer;
import slimeknights.tconstruct.world.client.TerracubeRenderer;
import slimeknights.tconstruct.world.client.TinkerSlimeRenderer;

import java.util.List;
import java.util.function.Supplier;

/** Client start-up of the slime world: slimes, heads and the colours of slimy plants */
public class WorldClientEvents {
  private WorldClientEvents() {}

  /** Runs this module's client start-up */
  public static void init(RegisterClientReloadListenersEvent listeners) {
    for (FoliageType type : FoliageType.values()) {
      listeners.registerReloadListener(new SlimeColorReloadListener(type));
    }

    ParticleProviderRegistry particles = ParticleProviderRegistry.getInstance();
    particles.register(TinkerWorld.skySlimeParticle.get(), new SlimeParticle.Factory(SlimeType.SKY));
    particles.register(TinkerWorld.enderSlimeParticle.get(), new SlimeParticle.Factory(SlimeType.ENDER));
    particles.register(TinkerWorld.terracubeParticle.get(), new SlimeParticle.Factory(Items.CLAY_BALL));

    EntityRendererRegistry.register(TinkerWorld.skySlimeEntity.get(), TinkerSlimeRenderer::sky);
    EntityRendererRegistry.register(TinkerWorld.enderSlimeEntity.get(), TinkerSlimeRenderer::ender);
    EntityRendererRegistry.register(TinkerWorld.terracubeEntity.get(), TerracubeRenderer::new);
    ModelLayerRegistry.registerModelLayer(TerracubeRenderer.LAYER, TerracubeRenderer::createBodyLayer);

    registerHeads();
    registerSlimeskulls();
    registerBlockColors();
  }

  /** Shapes and skins of the mob heads. The models themselves are made in {@link SkullModelHelper#createModel} */
  private static void registerHeads() {
    registerHead(TinkerHeadType.BLAZE, SkullModel::createMobHeadLayer, Identifier.withDefaultNamespace("textures/entity/blaze/blaze.png"));
    registerHead(TinkerHeadType.ENDERMAN, () -> SkullModelHelper.createHeadLayer(0, 0, 32, 16), TConstruct.getResource("textures/entity/skull/enderman.png"));
    registerHead(TinkerHeadType.STRAY, SkullModelHelper::createSmallHatLayer, TConstruct.getResource("textures/entity/skull/stray.png"));
    // zombies
    registerHead(TinkerHeadType.HUSK, () -> SkullModelHelper.createHeadLayer(0, 0, 64, 64), Identifier.withDefaultNamespace("textures/entity/zombie/husk.png"));
    registerHead(TinkerHeadType.DROWNED, SkullModelHelper::createSmallHatLayer, TConstruct.getResource("textures/entity/skull/drowned.png"));
    // spiders
    registerHead(TinkerHeadType.SPIDER, () -> SkullModelHelper.createHeadLayer(32, 4, 64, 32), Identifier.withDefaultNamespace("textures/entity/spider/spider.png"));
    registerHead(TinkerHeadType.CAVE_SPIDER, () -> SkullModelHelper.createHeadLayer(32, 4, 64, 32), Identifier.withDefaultNamespace("textures/entity/spider/cave_spider.png"));
    // piglins
    registerHead(TinkerHeadType.PIGLIN_BRUTE, () -> LayerDefinition.create(PiglinHeadModel.createHeadModel(), 64, 64), Identifier.withDefaultNamespace("textures/entity/piglin/piglin_brute.png"));
    registerHead(TinkerHeadType.ZOMBIFIED_PIGLIN, () -> LayerDefinition.create(PiglinHeadModel.createHeadModel(), 64, 64), Identifier.withDefaultNamespace("textures/entity/piglin/zombified_piglin.png"));
  }

  /** The head each material shows inside a slimeskull */
  private static void registerSlimeskulls() {
    registerSlimeskull(MaterialIds.blaze, TinkerHeadType.BLAZE);
    registerSlimeskull(MaterialIds.enderPearl, TinkerHeadType.ENDERMAN);
    SlimeskullArmorRenderer.registerDragonHeadModel(MaterialIds.dragonScale, ModelLayers.DRAGON_SKULL, Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon.png"));
    SlimeskullArmorRenderer.registerHeadModel(MaterialIds.gunpowder, ModelLayers.CREEPER_HEAD, Identifier.withDefaultNamespace("textures/entity/creeper/creeper.png"));
    // skeletons
    SlimeskullArmorRenderer.registerHeadModel(MaterialIds.bone, ModelLayers.SKELETON_SKULL, Identifier.withDefaultNamespace("textures/entity/skeleton/skeleton.png"));
    SlimeskullArmorRenderer.registerHeadModel(MaterialIds.necroticBone, ModelLayers.WITHER_SKELETON_SKULL, Identifier.withDefaultNamespace("textures/entity/skeleton/wither_skeleton.png"));
    registerSlimeskull(MaterialIds.ice, TinkerHeadType.STRAY);
    // zombies
    SlimeskullArmorRenderer.registerHeadModel(MaterialIds.leather, ModelLayers.ZOMBIE_HEAD, Identifier.withDefaultNamespace("textures/entity/zombie/zombie.png"));
    registerSlimeskull(MaterialIds.iron, TinkerHeadType.HUSK);
    registerSlimeskull(MaterialIds.copper, TinkerHeadType.DROWNED);
    // spiders
    registerSlimeskull(MaterialIds.string, TinkerHeadType.SPIDER);
    registerSlimeskull(MaterialIds.darkthread, TinkerHeadType.CAVE_SPIDER);
    // piglins
    SlimeskullArmorRenderer.registerPiglinHeadModel(MaterialIds.gold, ModelLayers.PIGLIN_HEAD, Identifier.withDefaultNamespace("textures/entity/piglin/piglin.png"));
    registerSlimeskull(MaterialIds.roseGold, TinkerHeadType.PIGLIN_BRUTE);
    registerSlimeskull(MaterialIds.pigIron, TinkerHeadType.ZOMBIFIED_PIGLIN);
    // crafted
    ModelLayerRegistry.registerModelLayer(SkullModelHelper.FLUID_CANNON, SkullModelHelper::createSmallHatLayer);
    SlimeskullArmorRenderer.registerHeadModel(MaterialIds.knightmetal, SkullModelHelper.FLUID_CANNON, TConstruct.getResource("textures/entity/skull/fluid_cannon.png"));
  }

  /** Shows one of our own heads inside slimeskulls of the material */
  private static void registerSlimeskull(MaterialId material, TinkerHeadType head) {
    ModelLayerLocation layer = SkullModelHelper.HEAD_LAYERS.get(head);
    Identifier texture = SkullBlockRendererAccessor.jaymostinkering$skins().get(head);
    if (head.isPiglin()) {
      SlimeskullArmorRenderer.registerPiglinHeadModel(material, layer, texture);
    } else {
      SlimeskullArmorRenderer.registerHeadModel(material, layer, texture);
    }
  }

  /** Registers the shape and skin of a head */
  private static void registerHead(TinkerHeadType head, Supplier<LayerDefinition> shape, Identifier texture) {
    ModelLayerRegistry.registerModelLayer(SkullModelHelper.HEAD_LAYERS.get(head), shape::get);
    SkullBlockRendererAccessor.jaymostinkering$skins().put(head, texture);
  }

  /** Colours of slimy plants, which change slowly from place to place. Their items are coloured by their item definitions */
  private static void registerBlockColors() {
    for (FoliageType type : FoliageType.values()) {
      BlockColorRegistry.register(List.of(new SlimeTint(type, BlockPos.ZERO)),
        TinkerWorld.vanillaSlimeGrass.get(type), TinkerWorld.earthSlimeGrass.get(type), TinkerWorld.skySlimeGrass.get(type),
        TinkerWorld.enderSlimeGrass.get(type), TinkerWorld.ichorSlimeGrass.get(type),
        TinkerWorld.slimeFern.get(type), TinkerWorld.slimeTallGrass.get(type), TinkerWorld.pottedSlimeFern.get(type));
      BlockColorRegistry.register(List.of(new SlimeTint(type, SlimeColorizer.LOOP_OFFSET)), TinkerWorld.slimeLeaves.get(type));
    }
    BlockColorRegistry.register(List.of(new SlimeTint(FoliageType.SKY, SlimeColorizer.LOOP_OFFSET)), TinkerWorld.skySlimeVine.get());
    BlockColorRegistry.register(List.of(new SlimeTint(FoliageType.ENDER, SlimeColorizer.LOOP_OFFSET)), TinkerWorld.enderSlimeVine.get());
  }

  /**
   * Colour of a slimy plant
   * @param type    Slime foliage color
   * @param offset  Offset of the position, so that leaves and grass in one place differ
   */
  private record SlimeTint(FoliageType type, BlockPos offset) implements BlockTintSource {
    @Override
    public int color(BlockState state) {
      return 0xFF000000 | type.getColor();
    }

    @Override
    public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
      return 0xFF000000 | SlimeColorizer.getColorForPos(pos.offset(offset), type);
    }
  }
}
