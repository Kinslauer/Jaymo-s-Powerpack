package com.jaymospowers.power.darktide;

import com.jaymospowers.core.Roads;
import com.jaymospowers.fight.PowerFightTests;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The Maelstrom's dome is water to whoever's in it, and a bell in it cures a drowned or takes one. */
public final class DomeTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... with) {
		helper.assertTrue(ok, String.format(what, with));
	}

	private static ServerPlayer caster(GameTestHelper helper, boolean dark) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		ServerPlayer player = PowerFightTests.holder(helper, "darktide", ItemStack.EMPTY);
		Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 4.5));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		player.setAttached(Roads.ROADS, Map.of("darktide", dark));
		DarktidePower.live(player).flow = 100.0F;
		DarktideMaelstrom.key(player);
		check(helper, DarktidePower.live(player).maelstrom != null, "the dome stands");
		return player;
	}

	private static Drowned drowned(GameTestHelper helper, double z) {
		Drowned man = helper.spawn(EntityTypes.DROWNED, new Vec3(2.5, 1.0, z));
		man.setBaby(false);
		man.setNoAi(true);
		man.setPersistenceRequired();
		return man;
	}

	private static void ring(GameTestHelper helper, BlockPos bell) {
		BlockPos at = helper.absolutePos(bell);
		((BellBlock) Blocks.BELL).attemptToRing(null, helper.getLevel(), at, Direction.NORTH);
	}

	/** In it, it's water: a cow is under, loses its breath fast and is slowed; and dry again when it falls. */
	@GameTest(maxTicks = 120)
	public void itsWater(GameTestHelper helper) {
		ServerPlayer player = caster(helper, false);
		Cow cow = helper.spawn(EntityTypes.COW, new Vec3(2.5, 1.0, 2.5));
		cow.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200.0);
		cow.setHealth(200.0F);
		helper.runAfterDelay(30, () -> {
			check(helper, cow.isInWater() && cow.isUnderWater(), "the cow's under water");
			check(helper, cow.getAirSupply() < 200, "its breath goes fast: %s", cow.getAirSupply());
			check(helper, cow.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "and it's slow");
			check(helper, !helper.getLevel().getFluidState(cow.blockPosition()).is(net.minecraft.tags.FluidTags.WATER), "with no water placed");
			check(helper, !player.getAbilities().flying, "nobody flies");
			check(helper, DarktideWater.in(helper.getLevel(), player.getEyePosition()), "its caster's in it too");
			DarktideMaelstrom.end(player, false);
		});
		helper.runAfterDelay(34, () -> {
			check(helper, !cow.isInWater(), "dry again");
			cow.discard();
			helper.succeed();
		});
	}

	/** Light: one stroke, one man. He sleeps till the water falls and wakes a person. */
	@GameTest(maxTicks = 160)
	public void aStrokeCuresOne(GameTestHelper helper) {
		ServerPlayer player = caster(helper, false);
		Drowned near = drowned(helper, 2.5), far = drowned(helper, 6.5);
		BlockPos bell = new BlockPos(2, 2, 1);
		helper.setBlock(bell, Blocks.BELL);
		helper.runAfterDelay(20, () -> ring(helper, bell));
		helper.runAfterDelay(24, () -> {
			DarktideMaelstrom.Dome dome = DarktidePower.live(player).maelstrom;
			check(helper, dome.asleep.equals(List.of(near)), "the near one sleeps, and only he: %s", dome.asleep);
			check(helper, far.isAlive(), "the other's still a drowned");
			far.discard();
			DarktideMaelstrom.end(player, false);
		});
		helper.runAfterDelay(30, () -> {
			check(helper, near.isRemoved(), "the drowned's gone");
			List<LivingEntity> people = helper.getLevel().getEntitiesOfClass(LivingEntity.class, AABB.ofSize(helper.absoluteVec(new Vec3(2.5, 1.0, 2.5)), 4, 4, 4),
				e -> e instanceof Villager);
			check(helper, people.size() == 1, "and one person's there: %s", people);
			people.getFirst().discard();
			helper.setBlock(bell, Blocks.AIR);
			helper.succeed();
		});
	}

	/** Dark: each stroke takes one as a shadow; the caster's own blade, struck, is a stroke. */
	@GameTest(maxTicks = 160)
	public void theBladeTakesOne(GameTestHelper helper) {
		ServerPlayer player = caster(helper, true);
		Drowned man = drowned(helper, 2.5);
		int held = DarktideState.save(player).shadows().size();
		DarktideBlade.draw(player, DarktidePower.live(player));
		check(helper, !DarktideBells.press(player), "standing, an attack's an attack");
		player.setShiftKeyDown(true);
		helper.runAfterDelay(20, () -> check(helper, DarktideBells.press(player), "sneaking, the blade's struck"));
		helper.runAfterDelay(24, () -> {
			check(helper, man.isRemoved(), "the drowned's gone");
			check(helper, DarktideState.save(player).shadows().size() == held + 1, "and his shadow's held");
			DarktideMaelstrom.end(player, false);
			helper.succeed();
		});
	}
}
