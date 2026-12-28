package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.town.ShoreFolk;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** Lastlight as it's drawn: that the game knows every block of it, and that what the talk and the people go by is where the plan says. */
public final class ShoreTownTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void everyBlockOfItIsKnown(final GameTestHelper helper) throws java.io.IOException {
		try (java.io.InputStream in = ShoreTown.class.getResourceAsStream("/data/jaymospowers/structure/far_shore/lastlight.nbt")) {
			final CompoundTag all = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
			final ListTag palette = all.getListOrEmpty("palette");
			check(helper, palette.size() > 60, "only %s kinds of block", palette.size());
			for (int i = 0; i < palette.size(); i++) {
				final String id = palette.getCompoundOrEmpty(i).getStringOr("id", "");
				check(helper, BuiltInRegistries.BLOCK.containsKey(Identifier.parse(id)), "no block is called %s", id);
			}
		}
		final StructureTemplate template = helper.getLevel().getServer().getStructureTemplateManager().get(JaymosPowers.id("far_shore/lastlight")).orElse(null);
		check(helper, template != null && template.getSize().getX() == 97, "the town isn't there to be laid");
		helper.succeed();
	}

	@GameTest
	public void itsDoorsAndBedsAreWhereTheyShouldBe(final GameTestHelper helper) {
		final StructureTemplate template = helper.getLevel().getServer().getStructureTemplateManager().get(JaymosPowers.id("far_shore/lastlight")).orElseThrow();
		int empty = 0;
		for (final ShoreTown.House house : ShoreTown.HOUSES) {
			final BlockPos bed = local(house.bed()), door = local(house.door());
			boolean slept = false, shut = false;
			for (final StructureTemplate.StructureBlockInfo one : template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.SPRUCE_PLANKS)) {
				shut |= one.pos().equals(door);
			}
			for (final net.minecraft.world.level.block.Block kind : BuiltInRegistries.BLOCK) {
				if (kind instanceof BedBlock || kind instanceof DoorBlock) {
					for (final StructureTemplate.StructureBlockInfo one : template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), kind)) {
						slept |= kind instanceof BedBlock && one.pos().equals(bed);
						shut |= kind instanceof DoorBlock && one.pos().equals(door);
					}
				}
			}
			check(helper, slept, "no bed at %s in the %s house", house.bed(), house.kind());
			check(helper, shut, "no door or boards at %s in the %s house", house.door(), house.kind());
			check(helper, !house.empty() || BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(house.wants())) instanceof DoorBlock, "%s isn't a door", house.wants());
			empty += house.empty() ? 1 : 0;
		}
		check(helper, empty == 3 && ShoreTown.THROWERS.size() == 3, "%s houses to give and %s lights", empty, ShoreTown.THROWERS.size());
		for (final ShoreFolk.Who who : ShoreFolk.Who.values()) {
			check(helper, who.camps() || ShoreTown.SPOTS.stream().anyMatch(s -> s.who().equals(who.does)), "%s has nowhere to stand", who);
		}
		helper.succeed();
	}

	private static BlockPos local(final BlockPos at) {
		return at.subtract(new BlockPos(ShoreTown.X, ShoreTown.Y + 1, ShoreTown.Z)).offset(48, 5, 48);
	}

	@GameTest
	public void itsGroundIsFlatAndItIsInTheEvening(final GameTestHelper helper) {
		for (final long seed : new long[] {3L, 88L, 12345L}) {
			final ShoreLand land = ShoreLand.of(ShoreWorld.HALFDAY, seed);
			for (int x = -40; x <= 40; x += 8) {
				for (int z = -40; z <= 40; z += 8) {
					if (x * x + z * z < 44 * 44) {
						check(helper, land.ground(ShoreTown.X + x, ShoreTown.Z + z) == ShoreTown.Y, "%s, %s stands at %s", x, z, land.ground(ShoreTown.X + x, ShoreTown.Z + z));
						check(helper, ShoreLand.band(ShoreTown.X + x, ShoreTown.Z + z) == 2, "%s, %s isn't in the evening", x, z);
					}
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	public void theCradleIsBuiltRoundItsBrake(final GameTestHelper helper) {
		final BlockPos brake = ShoreCradle.brake();
		check(helper, ShoreLand.of(ShoreWorld.WORKS, 5L).hall(Math.floorDiv(brake.getX(), ShoreLand.CELL), Math.floorDiv(brake.getZ(), ShoreLand.CELL)) == ShoreLand.Hall.CRADLE, "the brake isn't in the cradle's hall");
		final BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
		helper.getLevel().setBlock(at, ShoreCradle.BRAKE.defaultBlockState(), 3);
		check(helper, !ShoreCradle.stayed(helper.getLevel().getServer()), "it should be running");
		ShoreCradle.set(helper.getLevel(), at, true);
		final BlockState held = helper.getLevel().getBlockState(at);
		check(helper, ShoreCradle.stayed(helper.getLevel().getServer()) && held.getValue(ShoreCradle.Brake.HELD), "it should be held");
		ShoreCradle.set(helper.getLevel(), at, false);
		check(helper, !ShoreCradle.stayed(helper.getLevel().getServer()), "and going again");
		helper.succeed();
	}

	@GameTest
	public void theWayInIsClear(final GameTestHelper helper) {
		// (whichever way a house faces, the step before its door isn't inside another house)
		for (final ShoreTown.House house : ShoreTown.HOUSES) {
			check(helper, house.in() != Direction.UP && house.in() != Direction.DOWN, "%s has no way in", house.kind());
			for (final ShoreTown.House other : ShoreTown.HOUSES) {
				check(helper, other == house || !house.door().relative(house.in().getOpposite(), 2).equals(other.bed()), "a door opens on a bed");
			}
		}
		helper.succeed();
	}

	@GameTest
	public void theCampsStandOnLevelGround(final GameTestHelper helper) {
		for (final ShoreCamp camp : ShoreCamp.values()) {
			final StructureTemplate template = helper.getLevel().getServer().getStructureTemplateManager().get(camp.template()).orElse(null);
			check(helper, template != null && template.getSize().getX() > 30, "%s isn't there to be laid", camp);
			check(helper, camp.spots().size() == 3, "%s has %s people", camp, camp.spots().size());
			for (final long seed : new long[] {3L, 88L, 12345L}) {
				final ShoreLand land = ShoreLand.of(camp.world, seed);
				for (int x = -20; x <= 20; x += 5) {
					for (int z = -20; z <= 20; z += 5) {
						if (x * x + z * z <= 400) {
							final int at = camp == ShoreCamp.FATHOM ? land.mat(camp.x + x, camp.z + z) : land.ground(camp.x + x, camp.z + z);
							check(helper, at == camp.y, "%s: %s, %s is at %s", camp, x, z, at);
						}
					}
				}
				final BlockPos down = land.landing(camp.x, camp.z);
				check(helper, camp.off(down.getX(), down.getZ()) > ShoreCamp.REACH, "you'd come down at %s, on the camp at %s, %s", down, camp.x, camp.z);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void theWeedHoldsAir(final GameTestHelper helper) {
		final net.minecraft.world.entity.LivingEntity one = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.VILLAGER, 2, 2, 2);
		one.setAirSupply(20);
		ShoreBladder.BLADDER.finishUsingItem(new net.minecraft.world.item.ItemStack(ShoreBladder.BLADDER), helper.getLevel(), one);
		check(helper, one.getAirSupply() == one.getMaxAirSupply() && one.hasEffect(net.minecraft.world.effect.MobEffects.WATER_BREATHING), "it should fill you with air");
		one.discard();
		helper.succeed();
	}
}
