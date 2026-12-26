package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.armory.OldAgeArms;
import com.jaymospowers.armory.ThrownWeapon;
import com.jaymospowers.ground.FirstTools;
import com.jaymospowers.ground.ThrownRocks;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * What the Solmeri carry and how they throw it (Andy's picks, 2026-12-26): a warrior's three javelins, how hard each throw hits,
 * the arm that draws back first, that all of it runs out and is taken up again, and what a rock smashes. A husk stands in for one
 * of them (they are MCA's, and this pack is tested without it).
 */
public final class SolmereThrowTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static PathfinderMob one(final GameTestHelper helper, final Vec3 at, final int standing) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
		final PathfinderMob mob = helper.spawn(EntityTypes.HUSK, at, EntitySpawnReason.MOB_SUMMONED);
		mob.setNoAi(true);
		mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		mob.addTag(Solmeri.TAG);
		mob.setAttached(Solmeri.STANDING, standing);
		SolmereGear.keep(helper.getLevel(), mob);
		return mob;
	}

	private static LivingEntity mark(final GameTestHelper helper, final Vec3 at) {
		final LivingEntity mark = helper.spawn(EntityTypes.MANNEQUIN, at, EntitySpawnReason.MOB_SUMMONED);
		mark.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		mark.setHealth(1000.0F);
		return mark;
	}

	/** What the first blow on {@code mark} takes, once one lands (the cut it opens may bleed them a little after it). */
	private static float[] first(final GameTestHelper helper, final LivingEntity mark) {
		final float[] took = {0.0F};
		helper.onEachTick(() -> took[0] = took[0] > 0.0F ? took[0] : 1000.0F - mark.getHealth());
		return took;
	}

	@GameTest
	public void eachIsArmedForTheirStanding(final GameTestHelper helper) {
		final PathfinderMob folk = one(helper, new Vec3(1.5, 1.0, 1.5), Solmeri.ORDINARY);
		check(helper, folk.getMainHandItem().isEmpty() && SolmereGear.stock(folk).rocks() == 6 && SolmereGear.stock(folk).javelins() == 0,
			"ordinary folk should have rocks and nothing in hand, not %s and %s", folk.getMainHandItem(), SolmereGear.stock(folk));
		check(helper, SolmereGear.reach(folk) == 0.0, "fists reach no further");
		final PathfinderMob warrior = one(helper, new Vec3(3.5, 1.0, 1.5), Solmeri.WARRIOR);
		check(helper, !warrior.getMainHandItem().isEmpty() && SolmereGear.reach(warrior) > 1.0, "a warrior should hold a polearm, not %s", warrior.getMainHandItem());
		final ItemStack back = BodyWeapons.shown(warrior).get(BodyWeapons.Home.BACK_RIGHT.ordinal());
		check(helper, back.is(OldAgeArms.BRONZE_LEAF_SPEAR) && back.getCount() == 3, "three javelins on a warrior's back, not %s", back);
		final PathfinderMob ruler = one(helper, new Vec3(5.5, 1.0, 1.5), Solmeri.RULER);
		check(helper, ruler.getMainHandItem().getItem().toString().contains("glaive"), "the ruler should hold a glaive, not %s", ruler.getMainHandItem());
		final PathfinderMob child = one(helper, new Vec3(5.5, 1.0, 3.5), Solmeri.CHILD);
		check(helper, child.getMainHandItem().isEmpty() && SolmereGear.stock(child).rocks() == 0, "children carry nothing");
		// (the ruler put down from the seat is a warrior again)
		ruler.setAttached(Solmeri.STANDING, Solmeri.WARRIOR);
		SolmereGear.keep(helper.getLevel(), ruler);
		check(helper, SolmereGear.stock(ruler).javelins() == 3 && !ruler.getMainHandItem().getItem().toString().contains("golden"), "dressed again for a new standing");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void theArmDrawsBackAndTheJavelinGoes(final GameTestHelper helper) {
		final PathfinderMob mob = one(helper, new Vec3(1.5, 1.0, 1.5), Solmeri.WARRIOR);
		final LivingEntity mark = mark(helper, new Vec3(1.5, 1.0, 7.0));
		final float[] took = first(helper, mark);
		SolmereThrows.wind(helper.getLevel(), mob, mark, true);
		check(helper, mob.hasAttached(ThrownRocks.THROW) && mob.getOffhandItem().is(OldAgeArms.BRONZE_LEAF_SPEAR), "the arm should draw back with it in hand");
		check(helper, SolmereGear.stock(mob).javelins() == 2, "it comes off the back");
		helper.runAfterDelay(SolmereThrows.WIND_UP - 3, () -> check(helper, mark.getHealth() == 1000.0F, "not before the arm has come back"));
		helper.runAfterDelay(SolmereThrows.WIND_UP + 25, () -> {
			check(helper, Math.abs(took[0] - SolmereThrows.JAVELIN) < 0.1F, "it should have hit for %s, not %s", SolmereThrows.JAVELIN, took[0]);
			check(helper, mob.getOffhandItem().isEmpty() && !mob.hasAttached(ThrownRocks.THROW) && !mob.isUsingItem(), "the hand should be empty and the arm down");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void aRockHitsAsHardAsItsThrower(final GameTestHelper helper) {
		final PathfinderMob mob = one(helper, new Vec3(1.5, 1.0, 1.5), Solmeri.ORDINARY), other = one(helper, new Vec3(5.5, 1.0, 1.5), Solmeri.RULER);
		final LivingEntity mark = mark(helper, new Vec3(1.5, 1.0, 6.0)), second = mark(helper, new Vec3(5.5, 1.0, 6.0));
		final float[] took = first(helper, mark), ruled = first(helper, second);
		SolmereThrows.wind(helper.getLevel(), mob, mark, false);
		SolmereThrows.wind(helper.getLevel(), other, second, false);
		helper.runAfterDelay(SolmereThrows.WIND_UP + 20, () -> {
			check(helper, Math.abs(took[0] - SolmereThrows.ROCK[Solmeri.ORDINARY]) < 0.1F, "an ordinary one's hit for %s", took[0]);
			check(helper, Math.abs(ruled[0] - SolmereThrows.ROCK[Solmeri.RULER]) < 0.1F, "the ruler's hit for %s", ruled[0]);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void itRunsOutAndIsTakenUpAgain(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final PathfinderMob mob = one(helper, new Vec3(1.5, 1.0, 1.5), Solmeri.WARRIOR);
		final LivingEntity mark = mark(helper, new Vec3(1.5, 1.0, 7.0));
		for (int i = 0; i < 3; i++) {
			SolmereGear.count(mob, true, -1);
		}
		for (int i = 0; i < 6; i++) {
			SolmereGear.count(mob, false, -1);
		}
		check(helper, !mob.hasAttached(BodyWeapons.SHOWN), "no javelin left to show on the back");
		check(helper, !SolmereThrows.fight(level, mob, mark, 20.0), "with nothing left they should close in");
		final long now = level.getGameTime();
		SolmereGear.calm(level, mob, now);
		SolmereGear.calm(level, mob, now + SolmereGear.GATHERS);
		check(helper, SolmereGear.stock(mob).rocks() == 6 && SolmereGear.stock(mob).javelins() == 0, "rocks are gathered soon, javelins aren't: %s", SolmereGear.stock(mob));
		check(helper, SolmereThrows.fight(level, mob, mark, 20.0), "with rocks they should keep off again");
		check(helper, !SolmereThrows.fight(level, mob, mark, 4.0), "near they should use the polearm");
		// one stuck in the ground at their feet
		final Vec3 at = helper.absoluteVec(new Vec3(2.5, 1.6, 2.5));
		final ThrownWeapon javelin = new ThrownWeapon(level, mob, SolmereGear.javelin());
		javelin.setPos(at.x, at.y, at.z);
		javelin.setDeltaMovement(0.0, -0.8, 0.0);
		level.addFreshEntity(javelin);
		helper.runAfterDelay(20, () -> {
			check(helper, javelin.lying(), "the javelin should stand in the ground");
			SolmereGear.take(level, mob);
			check(helper, javelin.isRemoved() && SolmereGear.stock(mob).javelins() == 1, "it should be taken up again: %s", SolmereGear.stock(mob));
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void aRockSmashesGlassAndNotStone(final GameTestHelper helper) {
		final PathfinderMob mob = one(helper, new Vec3(1.5, 1.0, 1.5), Solmeri.WARRIOR);
		final BlockPos glass = new BlockPos(1, 2, 5), wall = new BlockPos(5, 2, 5);
		helper.setBlock(glass, Blocks.GLASS);
		helper.setBlock(wall, Blocks.STONE);
		final Vec3 from = new Vec3(mob.getX(), mob.getEyeY() - 0.1, mob.getZ());
		check(helper, FirstTools.rock(SolmereGear.rock()), "they throw a real rock");
		ThrownRocks.hurl(helper.getLevel(), mob, SolmereGear.rock(), Vec3.atCenterOf(helper.absolutePos(glass)).subtract(from), 3.0F, 0.0F, 11.0F, true);
		ThrownRocks.hurl(helper.getLevel(), mob, SolmereGear.rock(), Vec3.atCenterOf(helper.absolutePos(wall)).subtract(from), 3.0F, 0.0F, 11.0F, true);
		helper.runAfterDelay(20, () -> {
			helper.assertBlockNotPresent(Blocks.GLASS, glass);
			helper.assertBlockPresent(Blocks.STONE, wall);
			helper.succeed();
		});
	}
}
