package com.jaymospowers.rings;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.combat.Takedowns;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.gravity.GravityPower;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Azure Hope, start to finish: one in the world and never two, nothing till it's worn and bonded, its powers on the bar, friends helped and
 * foes not, its charge spent, kept and lost. Each test that touches the world's count puts back what was there, in one go with no waiting,
 * so tests running side by side never see each other's.
 */
public final class HopeRingTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer someone(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "hope" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(4.0, 1.0, 4.0)));
		return player;
	}

	/** Runs {@code test} with none of the nine out in the world, then puts the world's count back. */
	private static void withNoneOut(final GameTestHelper helper, final Runnable test) {
		final MinecraftServer server = helper.getLevel().getServer();
		final Map<String, UUID> was = server.overworld().getAttached(WatchRings.OUT);
		server.overworld().removeAttached(WatchRings.OUT);
		try {
			test.run();
		} finally {
			if (was == null) {
				server.overworld().removeAttached(WatchRings.OUT);
			} else {
				server.overworld().setAttached(WatchRings.OUT, was);
			}
		}
	}

	/** Puts {@code ring} in the first ring slot. */
	private static void wear(final ServerPlayer player, final ItemStack ring) {
		final List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		worn.set(1, ring);
		Baubles.setWorn(player, worn);
	}

	private static ItemStack worn(final ServerPlayer player) {
		return Baubles.worn(player).get(1);
	}

	/** Somebody wearing Azure Hope, bonded. (Not the world's: that's tested apart.) */
	private static ServerPlayer wearer(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper);
		wear(player, new ItemStack(WatchRings.item(WatchRing.HOPE)));
		check(helper, Bonds.rest(player) == 1, "a rest should bond the worn ring");
		return player;
	}

	private static Mob still(final GameTestHelper helper, final Mob mob) {
		mob.removeFreeWill();
		return mob;
	}

	@GameTest
	public void thereIsOnlyEverOne(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final BlockPos pos = helper.absolutePos(new BlockPos(4, 2, 4));
		withNoneOut(helper, () -> {
			check(helper, WatchRings.available(server, WatchRing.HOPE), "with none out a star may hold it");
			check(helper, WatchRings.fall(level, pos, WatchRing.HOPE), "the first should fall");
			check(helper, !WatchRings.fall(level, pos, WatchRing.HOPE), "a second shouldn't fall while the first is out");
			for (int i = 0; i < 200; i++) {
				check(helper, !WatchRings.fromStar(level, pos, level.getRandom()), "no star should hold another");
			}
			final List<ItemEntity> lying = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3.0), e -> e.getItem().getItem() instanceof WatchRingItem);
			check(helper, lying.size() == 1, "%s rings lie there, not one", lying.size());
			// picked up (the stack taken, the entity gone) is not destroyed
			final ItemEntity ring = lying.get(0);
			final ItemStack taken = ring.getItem().copy();
			ring.setItem(ItemStack.EMPTY);
			ring.discard();
			check(helper, !WatchRings.available(server, WatchRing.HOPE), "picked up, it's still in the world");
			WatchRings.destroyed(server, new ItemStack(WatchRings.item(WatchRing.HOPE)));
			check(helper, !WatchRings.available(server, WatchRing.HOPE), "a copy destroyed isn't the ring destroyed");
			// thrown down and burnt, it goes back up
			final ItemEntity dropped = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, taken);
			level.addFreshEntity(dropped);
			dropped.discard();
			check(helper, WatchRings.available(server, WatchRing.HOPE), "destroyed, it should be back among the stars");
			check(helper, !WatchRings.bring(server, WatchRing.HOPE).isEmpty(), "and able to fall again");
		});
		helper.succeed();
	}

	@GameTest
	public void aCopySleeps(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		withNoneOut(helper, () -> {
			final ItemStack one = WatchRings.bring(server, WatchRing.HOPE);
			final ServerPlayer holder = someone(helper), other = someone(helper);
			wear(holder, one);
			Bonds.rest(holder);
			wear(other, new ItemStack(WatchRings.item(WatchRing.HOPE)));
			Bonds.rest(other);
			WatchRings.beat(holder, 1);
			WatchRings.beat(other, 1);
			check(helper, HopeRing.moves(holder).size() == 4, "the one ring should work");
			check(helper, HopeRing.moves(other).isEmpty(), "another shouldn't, while the one is out");
			WatchRings.remember(server, WatchRing.HOPE, null);
			WatchRings.beat(other, 1);
			check(helper, HopeRing.moves(other).size() == 4, "with the one gone, the other should become it");
			check(helper, !WatchRings.available(server, WatchRing.HOPE), "and the world should remember it");
		});
		helper.succeed();
	}

	@GameTest
	public void nothingTillWornAndBonded(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper);
		player.setHealth(10.0F);
		final ItemStack ring = new ItemStack(WatchRings.item(WatchRing.HOPE));
		check(helper, Baubles.fits(1, ring) && Baubles.fits(2, ring) && !Baubles.fits(0, ring), "it should go in the ring slots and no other");
		player.getInventory().add(ring.copy());
		check(helper, Takedowns.moves(player).isEmpty(), "carried, it should do nothing");
		wear(player, ring);
		check(helper, HopeRing.moves(player).isEmpty() && !HopeRing.cast(player, HopeRing.MEND), "worn but not bonded, it should do nothing");
		HopeRing.passive(player, HopeRing.PASSIVE_EVERY);
		check(helper, player.getHealth() == 10.0F, "nor heal");
		Bonds.rest(player);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
		check(helper, Takedowns.moves(player).containsAll(HopeRing.MOVES), "bonded, its four powers should be on the bar, whatever's in hand: %s", Takedowns.moves(player));
		HopeRing.passive(player, HopeRing.PASSIVE_EVERY);
		check(helper, player.getHealth() == 11.0F, "it should close a hurt slowly, not to %s", player.getHealth());
		check(helper, WatchRings.charge(worn(player)) == WatchRings.CAPACITY - HopeRing.PASSIVE_COST, "and that takes charge");
		check(helper, Takedowns.cast(player, HopeRing.MEND) && player.getHealth() == 17.0F, "Mend from the bar should heal 6, to 17, not %s", player.getHealth());
		helper.succeed();
	}

	@GameTest
	public void itsStrongerWithoutAPower(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		check(helper, WatchRings.strength(player) == 1.0F, "all of it for somebody without a power");
		Powers.set(player, GravityPower.INSTANCE);
		check(helper, WatchRings.strength(player) == WatchRings.WITH_POWER, "less beside a power");
		player.setHealth(5.0F);
		check(helper, HopeRing.cast(player, HopeRing.MEND), "but it should still work");
		check(helper, Math.abs(player.getHealth() - (5.0F + HopeRing.MEND_HEAL * WatchRings.WITH_POWER)) < 0.01F, "Mend healed to %s", player.getHealth());
		Powers.set(player, null);
		helper.succeed();
	}

	@GameTest
	public void friendsAreHelpedAndFoesAreNot(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		final Mob husk = still(helper, helper.spawn(EntityTypes.HUSK, new Vec3(6.0, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED));
		final Mob cow = still(helper, helper.spawn(EntityTypes.COW, new Vec3(2.0, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED));
		final Wolf wolf = helper.spawn(EntityTypes.WOLF, new Vec3(4.0, 1.0, 6.0), EntitySpawnReason.MOB_SUMMONED);
		still(helper, wolf);
		wolf.tame(player);
		for (final LivingEntity body : List.of(husk, cow, wolf)) {
			body.setHealth(3.0F);
			body.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 400));
			body.igniteForSeconds(10.0F);
		}
		check(helper, HopeRing.cast(player, HopeRing.MEND) && HopeRing.cast(player, HopeRing.CLEANSE), "both should go");
		check(helper, wolf.getHealth() == 9.0F && !wolf.hasEffect(MobEffects.SLOWNESS) && !wolf.isOnFire(), "your wolf should be mended and washed");
		check(helper, husk.getHealth() == 3.0F && husk.hasEffect(MobEffects.SLOWNESS), "a husk should be left as it was");
		check(helper, cow.getHealth() == 3.0F && cow.hasEffect(MobEffects.SLOWNESS), "so should somebody's cow");
		helper.succeed();
	}

	@GameTest
	public void whatDoesNothingCostsNothing(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		check(helper, !HopeRing.cast(player, HopeRing.MEND) && !HopeRing.cast(player, HopeRing.CLEANSE), "nobody needs either");
		check(helper, WatchRings.charge(worn(player)) == WatchRings.CAPACITY, "so neither should cost");
		player.setHealth(4.0F);
		check(helper, HopeRing.cast(player, HopeRing.MEND) && WatchRings.charge(worn(player)) == WatchRings.CAPACITY - HopeRing.MEND_COST, "Mend should cost %s", HopeRing.MEND_COST);
		WatchRings.addCharge(worn(player), -WatchRings.CAPACITY);
		WatchRings.addCharge(worn(player), HopeRing.MEND_COST - 1);
		check(helper, !HopeRing.cast(player, HopeRing.MEND) && WatchRings.charge(worn(player)) == HopeRing.MEND_COST - 1, "too low, it shouldn't go");
		helper.succeed();
	}

	@GameTest
	public void chargeComesBackAndDeathTakesSome(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		WatchRings.addCharge(worn(player), -600);
		WatchRings.died(player);
		check(helper, WatchRings.charge(worn(player)) == 300, "a death should take a quarter of 400, leaving 300, not %s", WatchRings.charge(worn(player)));
		withNoneOut(helper, () -> {
			WatchRings.beat(player, WatchRings.REST_EVERY);
			check(helper, WatchRings.charge(worn(player)) == 300, "on their feet it shouldn't come back");
			player.startSleeping(player.blockPosition());
			WatchRings.beat(player, WatchRings.REST_EVERY);
			check(helper, WatchRings.charge(worn(player)) == 300 + WatchRings.REST_GAIN, "lying down it should, slowly");
			player.stopSleeping();
		});
		WatchRings.slept(player);
		check(helper, WatchRings.charge(worn(player)) == WatchRings.CAPACITY, "a night should fill it");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void monstersCantStayInASanctuary(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		final Mob husk = still(helper, helper.spawn(EntityTypes.HUSK, new Vec3(6.0, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED));
		final Mob cow = still(helper, helper.spawn(EntityTypes.COW, new Vec3(2.0, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED));
		check(helper, HopeRing.cast(player, HopeRing.SANCTUARY), "it should be laid");
		final Vec3 middle = player.position();
		final int[] ticks = {0};
		helper.onEachTick(() -> {
			HopeRing.tick(player);
			if (++ticks[0] == 45) {
				check(helper, player.hasEffect(MobEffects.RESISTANCE), "its maker should be hurt less in it");
				check(helper, !husk.hasEffect(MobEffects.RESISTANCE), "a husk shouldn't");
				check(helper, husk.position().subtract(middle).horizontalDistance() > 2.5, "the husk should be pushed out, not %s off", husk.position().subtract(middle).horizontalDistance());
				check(helper, cow.position().subtract(middle).horizontalDistance() < 2.5, "the cow should be let be");
				helper.succeed();
			}
		});
	}

	@GameTest
	public void onlyFoesShotsAreTurned(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = wearer(helper);
		final Mob husk = still(helper, helper.spawn(EntityTypes.HUSK, new Vec3(7.0, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED));
		final Wolf wolf = helper.spawn(EntityTypes.WOLF, new Vec3(7.0, 1.0, 6.0), EntitySpawnReason.MOB_SUMMONED);
		still(helper, wolf);
		wolf.tame(player);
		final Vec3 middle = player.getBoundingBox().getCenter();
		final Arrow theirs = shot(level, husk, middle.add(3.0, 0.0, 0.0), new Vec3(-1.0, 0.0, 0.0)),
			ours = shot(level, wolf, middle.add(3.0, 0.0, 1.0), new Vec3(-1.0, 0.0, 0.0)),
			away = shot(level, husk, middle.add(3.0, 0.0, -1.0), new Vec3(1.0, 0.0, 0.0));
		check(helper, HopeRing.cast(player, HopeRing.WARD), "it should go up");
		HopeRing.tick(player);
		check(helper, theirs.getDeltaMovement().x > 1.0 && theirs.getOwner() == player, "a foe's shot should fly back: %s", theirs.getDeltaMovement());
		check(helper, ours.getDeltaMovement().x < 0.0 && ours.getOwner() == wolf, "a friend's should fly on");
		check(helper, away.getDeltaMovement().x == 1.0, "one going away should be let go");
		for (final Arrow arrow : List.of(theirs, ours, away)) {
			arrow.discard();
		}
		helper.succeed();
	}

	private static Arrow shot(final ServerLevel level, final LivingEntity by, final Vec3 at, final Vec3 way) {
		final Arrow arrow = new Arrow(level, by, new ItemStack(Items.ARROW), null);
		arrow.setPos(at);
		arrow.setDeltaMovement(way);
		level.addFreshEntity(arrow);
		return arrow;
	}
}
