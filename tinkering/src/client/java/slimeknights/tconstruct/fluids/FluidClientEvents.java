package slimeknights.tconstruct.fluids;

import com.jaymostinkering.neo.client.extensions.common.ClientFluidHooks;
import com.jaymostinkering.neo.client.extensions.common.RegisterClientExtensionsEvent;
import com.jaymostinkering.neo.fluids.FluidType;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import slimeknights.mantle.fluid.texture.ClientTextureFluidType;
import slimeknights.mantle.registration.object.FlowingFluidObject;
import slimeknights.mantle.registration.object.FluidObject;
import slimeknights.mantle.fluid.InvertedFluid;
import slimeknights.mantle.fluid.texture.ClientInvertedFluidType;
import slimeknights.tconstruct.fluids.client.FluidEffectProjectileRenderer;

/** Client start-up for the fluids: how each looks, which are see through, and the fluid shot renderer */
public class FluidClientEvents {
  private FluidClientEvents() {}

  /** Runs this module's client start-up */
  public static void init() {
    registerClientExtensions(new RegisterClientExtensionsEvent());

    // honey is made see through by Mantle
    // slime
    setTranslucent(TinkerFluids.earthSlime);
    setTranslucent(TinkerFluids.skySlime);
    setTranslucent(TinkerFluids.enderSlime);
    // molten
    setTranslucent(TinkerFluids.moltenDiamond);
    setTranslucent(TinkerFluids.moltenEmerald);
    setTranslucent(TinkerFluids.moltenGlass);
    setTranslucent(TinkerFluids.liquidSoul);
    setTranslucent(TinkerFluids.moltenAmethyst);

    EntityRendererRegistry.register(TinkerFluids.fluidProjectile.get(), FluidEffectProjectileRenderer::new);
  }

  private static void setTranslucent(FlowingFluidObject<?> fluid) {
    ClientFluidHooks.setTranslucent(fluid.getStill());
    ClientFluidHooks.setTranslucent(fluid.getFlowing());
  }

  /** Registers the texture extension for the given fluid */
  private static void textureExtension(RegisterClientExtensionsEvent event, FluidObject<?> fluid) {
    FluidType type = fluid.getType();
    event.registerFluidType(new ClientTextureFluidType(type), type);
  }

  /** Registers the texture extension for the given fluid */
  private static void invertedTexture(RegisterClientExtensionsEvent event, FluidObject<InvertedFluid> fluid) {
    FluidType type = fluid.getType();
    event.registerFluidType(new ClientInvertedFluidType(type), type);
  }

  /** Gives every fluid its textures, tint, camera overlay and fog */
  private static void registerClientExtensions(RegisterClientExtensionsEvent event) {
    textureExtension(event, TinkerFluids.milk);
    // slime
    textureExtension(event, TinkerFluids.earthSlime);
    textureExtension(event, TinkerFluids.skySlime);
    textureExtension(event, TinkerFluids.enderSlime);
    textureExtension(event, TinkerFluids.magma);
    invertedTexture(event, TinkerFluids.ichor);
    textureExtension(event, TinkerFluids.meatSoup);

    // base molten fluids
    textureExtension(event, TinkerFluids.searedStone);
    textureExtension(event, TinkerFluids.scorchedStone);
    textureExtension(event, TinkerFluids.moltenClay);
    textureExtension(event, TinkerFluids.moltenGlass);
    textureExtension(event, TinkerFluids.liquidSoul);
    // ceramics compat
    textureExtension(event, TinkerFluids.moltenPorcelain);
    // fancy molten fluids
    textureExtension(event, TinkerFluids.moltenObsidian);
    textureExtension(event, TinkerFluids.moltenEnder);
    textureExtension(event, TinkerFluids.blazingBlood);

    // ores
    textureExtension(event, TinkerFluids.moltenEmerald);
    textureExtension(event, TinkerFluids.moltenQuartz);
    textureExtension(event, TinkerFluids.moltenAmethyst);
    textureExtension(event, TinkerFluids.moltenDiamond);
    textureExtension(event, TinkerFluids.moltenDebris);
    // metal ores
    textureExtension(event, TinkerFluids.moltenIron);
    textureExtension(event, TinkerFluids.moltenGold);
    textureExtension(event, TinkerFluids.moltenCopper);
    textureExtension(event, TinkerFluids.moltenCobalt);
    textureExtension(event, TinkerFluids.moltenArdite);
    textureExtension(event, TinkerFluids.moltenSteel);
    textureExtension(event, TinkerFluids.moltenKnightmetal);
    // alloys
    textureExtension(event, TinkerFluids.moltenSlimesteel);
    textureExtension(event, TinkerFluids.moltenAmethystBronze);
    textureExtension(event, TinkerFluids.moltenRoseGold);
    textureExtension(event, TinkerFluids.moltenPigIron);
    textureExtension(event, TinkerFluids.moltenAlumite);
    textureExtension(event, TinkerFluids.moltenManyullyn);
    textureExtension(event, TinkerFluids.moltenHepatizon);
    invertedTexture(event, TinkerFluids.moltenCinderslime);
    textureExtension(event, TinkerFluids.moltenQueensSlime);
    textureExtension(event, TinkerFluids.moltenNetherite);
    textureExtension(event, TinkerFluids.moltenKnightslime);

    // compat ores
    textureExtension(event, TinkerFluids.moltenTin);
    textureExtension(event, TinkerFluids.moltenAluminum);
    textureExtension(event, TinkerFluids.moltenLead);
    textureExtension(event, TinkerFluids.moltenSilver);
    textureExtension(event, TinkerFluids.moltenNickel);
    textureExtension(event, TinkerFluids.moltenZinc);
    textureExtension(event, TinkerFluids.moltenPlatinum);
    textureExtension(event, TinkerFluids.moltenTungsten);
    textureExtension(event, TinkerFluids.moltenOsmium);
    textureExtension(event, TinkerFluids.moltenUranium);
    textureExtension(event, TinkerFluids.moltenChromium);
    textureExtension(event, TinkerFluids.moltenCadmium);
    // compat alloys
    textureExtension(event, TinkerFluids.moltenBronze);
    textureExtension(event, TinkerFluids.moltenBrass);
    textureExtension(event, TinkerFluids.moltenElectrum);
    textureExtension(event, TinkerFluids.moltenInvar);
    textureExtension(event, TinkerFluids.moltenConstantan);
    textureExtension(event, TinkerFluids.moltenPewter);
    // mod specific compat
    // thermal
    textureExtension(event, TinkerFluids.moltenEnderium);
    textureExtension(event, TinkerFluids.moltenLumium);
    textureExtension(event, TinkerFluids.moltenSignalum);
    // mekanism
    textureExtension(event, TinkerFluids.moltenRefinedGlowstone);
    textureExtension(event, TinkerFluids.moltenRefinedObsidian);
    // cosmere metals
    textureExtension(event, TinkerFluids.moltenNicrosil);
    textureExtension(event, TinkerFluids.moltenDuralumin);
    textureExtension(event, TinkerFluids.moltenBendalloy);
    // twilight
    textureExtension(event, TinkerFluids.moltenSteeleaf);
    textureExtension(event, TinkerFluids.fieryLiquid);
  }
}
