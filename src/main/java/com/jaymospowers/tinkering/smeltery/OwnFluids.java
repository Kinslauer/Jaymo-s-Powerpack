package com.jaymospowers.tinkering.smeltery;

import com.jaymostinkering.neo.NeoShim;
import com.jaymostinkering.neo.common.SoundActions;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.registries.DeferredRegister;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathType;
import slimeknights.mantle.block.fluid.BurningLiquidBlock;
import slimeknights.mantle.registration.object.FluidObject;
import slimeknights.tconstruct.common.registration.FluidDeferredRegisterExtension;

/** The fluids of the metals only our pack has, each with a bucket and a block that burns, as Tinkers' own metals have. */
final class OwnFluids {
	private final FluidDeferredRegisterExtension fluids;

	OwnFluids(String namespace) {
		fluids = new FluidDeferredRegisterExtension(namespace);
	}

	FluidObject<?> molten(Molten molten) {
		String name = "molten_" + molten.id;
		boolean ash = molten == Molten.ASH;
		return fluids.registerMetal(name).type(FluidType.Properties.create().density(2000).viscosity(10000).temperature(temperature(molten))
			.lightLevel(ash ? 3 : 12).descriptionId("fluid.jaymospowers." + name)
			.sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL_LAVA).sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY_LAVA)
			.motionScale(0.0023333333333333335).canSwim(false).canDrown(false).pathType(PathType.LAVA).adjacentPathType(null))
			.block(BurningLiquidBlock.createBurning(ash ? MapColor.COLOR_GRAY : MapColor.COLOR_ORANGE, ash ? 3 : 12, 10, 6.0F)).bucket().commonTag().flowing();
	}

	/** Everything here goes into the game's registries (they are made only once the port's own are in). */
	void start() {
		fluids.register(NeoShim.modBus());
		DeferredRegister.registerAll();
	}

	/** How hot it has to be to run, in Tinkers' degrees (iron 1100, steel 1250, netherite 1550). */
	private static int temperature(Molten molten) {
		return switch (molten) {
			case ASH -> 900;
			case BOG_IRON, RUST_IRON, ASH_BRONZE, AMBER_BRONZE -> 1100;
			case ICE_IRON, PALE_ALLOY, BRIGHT_STEEL -> 1150;
			case STAR_METAL, GLIMMER, CINDER_BRONZE, TIDESTEEL, TWINSILVER, GEARBRASS -> 1300;
			case DUSKIRON, MARROWSTEEL -> 1350;
			case VOID_SHARD, STORMGLASS, MENDSTEEL -> 1400;
			case NULL_IRON -> 1500;
			default -> 1250;
		};
	}
}
