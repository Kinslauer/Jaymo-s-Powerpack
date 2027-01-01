package com.jaymospowers.wreaths;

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
import net.minecraft.world.entity.ai.attributes.Attributes;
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
public final class HopeWreathTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Everybody these tests put in the world, taken out again as each test ends. */
	private static final List<ServerPlayer> PLAYERS = new ArrayList<>();

	/** The test passed: its players leave the world. */
	private static void done(final GameTestHelper helper) {
		PLAYERS.removeIf(player -> {
			if (!helper.getBounds().inflate(1.0).contains(player.position())) {
				return false;
			}
			player.discard();
			return true;
		});
		helper.succeed();
	}

	private static ServerPlayer someone(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "hope" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(4.0, 1.0, 4.0)));
		// (in the world, as a real player is: the powers look round for whom they help, the wearer among them)
		helper.getLevel().addNewPlayer(player);
		PLAYERS.add(player);
		return player;
	}

	/** Runs {@code test} with none of the nine out in the world, then puts the world's count back. */
	private static void withNoneOut(final GameTestHelper helper, final Runnable test) {
		final MinecraftServer server = helper.getLevel().getServer();
		final Map<String, UUID> was = server.overworld().getAttached(SigilWreaths.OUT);
		server.overworld().removeAttached(SigilWreaths.OUT);
		try {
			test.run();
		} finally {
			if (was == null) {
				server.overworld().removeAttached(SigilWreaths.OUT);
			} else {
				server.overworld().setAttached(SigilWreaths.OUT, was);
			}
		}
	}

	/** Puts {@code wreath} in the amulet slot. */
	private static void wear(final ServerPlayer player, final ItemStack wreath) {
		final List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		worn.set(0, wreath);
		Baubles.setWorn(player, worn);
	}

	private static ItemStack worn(final ServerPlayer player) {
		return Baubles.worn(player).get(0);
	}

	/** Somebody wearing Azure Hope, bonded. (Not the world's: that's tested apart.) */
	private static ServerPlayer wearer(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper);
		wear(player, new ItemStack(SigilWreaths.item(SigilWreath.HOPE)));
		check(helper, Bonds.rest(player) == 1, "a rest should bond the worn wreath");
		return player;
	}

	/** The powers on {@code player}'s bar from the wreath, what comes with any wreath left out. */
	private static List<String> moves(final ServerPlayer player) {
		final List<String> moves = new ArrayList<>(SigilWreaths.moves(player));
		moves.removeIf(SigilWreaths::shared);
		return moves;
	}

	private static Mob still(final GameTestHelper helper, final Mob mob) {
		mob.removeFreeWill();
		return mob;
	}

	/** The wreaths lying about {@code pos}. */
	private static List<ItemEntity> lying(final ServerLevel level, final BlockPos pos) {
		return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3.0), e -> e.getItem().getItem() instanceof SigilWreathItem);
	}

	@GameTest
	public void thereIsOnlyEverOne(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final BlockPos pos = helper.absolutePos(new BlockPos(4, 2, 4));
		withNoneOut(helper, () -> {
			check(helper, SigilWreaths.available(server, SigilWreath.HOPE), "with none out a star may hold it");
			check(helper, SigilWreaths.fall(level, pos, SigilWreath.HOPE), "the first should fall");
			check(helper, !SigilWreaths.fall(level, pos, SigilWreath.HOPE), "a second shouldn't fall while the first is out");
			for (final SigilWreath other : SigilWreath.values()) {
				SigilWreaths.remember(server, other, UUID.randomUUID());
			}
			SigilWreaths.remember(server, SigilWreath.HOPE, SigilWreaths.idOf(lying(level, pos).get(0).getItem()));
			for (int i = 0; i < 200; i++) {
				check(helper, !SigilWreaths.fromStar(level, pos, level.getRandom()), "no star should hold another");
			}
			final List<ItemEntity> lying = lying(level, pos);
			check(helper, lying.size() == 1, "%s wreaths lie there, not one", lying.size());
			// picked up (the stack taken, the entity gone) is not destroyed
			final ItemEntity wreath = lying.get(0);
			final ItemStack taken = wreath.getItem().copy();
			wreath.setItem(ItemStack.EMPTY);
			wreath.discard();
			check(helper, !SigilWreaths.available(server, SigilWreath.HOPE), "picked up, it's still in the world");
			SigilWreaths.destroyed(server, new ItemStack(SigilWreaths.item(SigilWreath.HOPE)));
			check(helper, !SigilWreaths.available(server, SigilWreath.HOPE), "a copy destroyed isn't the wreath destroyed");
			// thrown down and burnt, it goes back up
			final ItemEntity dropped = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, taken);
			level.addFreshEntity(dropped);
			dropped.discard();
			check(helper, SigilWreaths.available(server, SigilWreath.HOPE), "destroyed, it should be back among the stars");
			check(helper, !SigilWreaths.bring(server, SigilWreath.HOPE).isEmpty(), "and able to fall again");
		});
		done(helper);
	}

	@GameTest
	public void aCopySleeps(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		withNoneOut(helper, () -> {
			final ItemStack one = SigilWreaths.bring(server, SigilWreath.HOPE);
			final ServerPlayer holder = someone(helper), other = someone(helper);
			wear(holder, one);
			Bonds.rest(holder);
			wear(other, new ItemStack(SigilWreaths.item(SigilWreath.HOPE)));
			Bonds.rest(other);
			SigilWreaths.beat(holder, 1);
			SigilWreaths.beat(other, 1);
			check(helper, moves(holder).size() == 4, "the one wreath should work");
			check(helper, moves(other).isEmpty(), "another shouldn't, while the one is out");
			SigilWreaths.remember(server, SigilWreath.HOPE, null);
			SigilWreaths.beat(other, 1);
			check(helper, moves(other).size() == 4, "with the one gone, the other should become it");
			check(helper, !SigilWreaths.available(server, SigilWreath.HOPE), "and the world should remember it");
		});
		done(helper);
	}

	@GameTest
	public void nothingTillWornAndBonded(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper);
		player.setHealth(10.0F);
		final ItemStack wreath = new ItemStack(SigilWreaths.item(SigilWreath.HOPE));
		check(helper, Baubles.fits(0, wreath) && !Baubles.fits(1, wreath) && !Baubles.fits(2, wreath), "it should go in the amulet slot, not on a hand");
		player.getInventory().add(wreath.copy());
		check(helper, Takedowns.moves(player).isEmpty(), "carried, it should do nothing");
		wear(player, wreath);
		check(helper, moves(player).isEmpty() && !SigilWreaths.cast(player, HopeWreath.MEND), "worn but not bonded, it should do nothing");
		SigilWreaths.passive(player, HopeWreath.PASSIVE_EVERY);
		check(helper, player.getHealth() == 10.0F, "nor heal");
		Bonds.rest(player);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
		check(helper, Takedowns.moves(player).containsAll(HopeWreath.MOVES) && Takedowns.moves(player).contains(WreathSuit.MOVE), "bonded, its four powers and its suit should be on the bar, whatever's in hand: %s", Takedowns.moves(player));
		SigilWreaths.passive(player, HopeWreath.PASSIVE_EVERY);
		check(helper, player.getHealth() == 11.0F, "it should close a hurt slowly, not to %s", player.getHealth());
		check(helper, SigilWreaths.charge(worn(player)) == SigilWreaths.CAPACITY - HopeWreath.PASSIVE_COST, "and that takes charge");
		check(helper, Takedowns.cast(player, HopeWreath.MEND) && player.getHealth() == 17.0F, "Mend from the bar should heal 6, to 17, not %s", player.getHealth());
		done(helper);
	}

	@GameTest
	public void itsStrongerWithoutAPower(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		check(helper, SigilWreaths.strength(player) == 1.0F, "all of it for somebody without a power");
		Powers.set(player, GravityPower.INSTANCE);
		check(helper, SigilWreaths.strength(player) == SigilWreaths.WITH_POWER, "less beside a power");
		player.setHealth(5.0F);
		check(helper, SigilWreaths.cast(player, HopeWreath.MEND), "but it should still work");
		check(helper, Math.abs(player.getHealth() - (5.0F + HopeWreath.MEND_HEAL * SigilWreaths.WITH_POWER)) < 0.01F, "Mend healed to %s", player.getHealth());
		Powers.set(player, null);
		done(helper);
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
		check(helper, SigilWreaths.cast(player, HopeWreath.MEND) && SigilWreaths.cast(player, HopeWreath.CLEANSE), "both should go");
		check(helper, wolf.getHealth() == 9.0F && !wolf.hasEffect(MobEffects.SLOWNESS) && !wolf.isOnFire(), "your wolf should be mended and washed");
		check(helper, husk.getHealth() == 3.0F && husk.hasEffect(MobEffects.SLOWNESS), "a husk should be left as it was");
		check(helper, cow.getHealth() == 3.0F && cow.hasEffect(MobEffects.SLOWNESS), "so should somebody's cow");
		done(helper);
	}

	@GameTest
	public void whatDoesNothingCostsNothing(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		check(helper, !SigilWreaths.cast(player, HopeWreath.MEND) && !SigilWreaths.cast(player, HopeWreath.CLEANSE), "nobody needs either");
		check(helper, SigilWreaths.charge(worn(player)) == SigilWreaths.CAPACITY, "so neither should cost");
		player.setHealth(4.0F);
		check(helper, SigilWreaths.cast(player, HopeWreath.MEND) && SigilWreaths.charge(worn(player)) == SigilWreaths.CAPACITY - HopeWreath.MEND_COST, "Mend should cost %s", HopeWreath.MEND_COST);
		SigilWreaths.addCharge(worn(player), -SigilWreaths.CAPACITY);
		SigilWreaths.addCharge(worn(player), HopeWreath.MEND_COST - 1);
		check(helper, !SigilWreaths.cast(player, HopeWreath.MEND) && SigilWreaths.charge(worn(player)) == HopeWreath.MEND_COST - 1, "too low, it shouldn't go");
		done(helper);
	}

	@GameTest
	public void chargeComesBackAndDeathTakesSome(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		SigilWreaths.addCharge(worn(player), -600);
		SigilWreaths.died(player);
		check(helper, SigilWreaths.charge(worn(player)) == 300, "a death should take a quarter of 400, leaving 300, not %s", SigilWreaths.charge(worn(player)));
		withNoneOut(helper, () -> {
			SigilWreaths.beat(player, SigilWreaths.REST_EVERY);
			check(helper, SigilWreaths.charge(worn(player)) == 300, "on their feet it shouldn't come back");
			player.setSleepingPos(player.blockPosition());
			SigilWreaths.beat(player, SigilWreaths.REST_EVERY);
			check(helper, SigilWreaths.charge(worn(player)) == 300 + SigilWreaths.REST_GAIN, "lying down it should, slowly");
			player.clearSleepingPos();
		});
		SigilWreaths.slept(player);
		check(helper, SigilWreaths.charge(worn(player)) == SigilWreaths.CAPACITY, "a night should fill it");
		done(helper);
	}

	/** (Room round it: the circle reaches 8 blocks, over the rooms next door. Alone: other wreaths' tests beside it shoved the cow off.) */
	@GameTest(environment = "jaymospowers-test:sanctuary", maxTicks = 100, padding = 16)
	public void monstersCantStayInASanctuary(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		final Mob husk = still(helper, helper.spawn(EntityTypes.HUSK, new Vec3(6.0, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED));
		final Mob cow = still(helper, helper.spawn(EntityTypes.COW, new Vec3(2.0, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED));
		// (now and then the cow walked off by itself, five blocks by the end; a push from the circle still moves one that can't walk)
		cow.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
		check(helper, SigilWreaths.cast(player, HopeWreath.SANCTUARY), "it should be laid");
		final Vec3 middle = player.position();
		final int[] ticks = {0};
		helper.onEachTick(() -> {
			HopeWreath.tick(player);
			if (++ticks[0] == 45) {
				check(helper, player.hasEffect(MobEffects.RESISTANCE), "its maker should be hurt less in it");
				check(helper, !husk.hasEffect(MobEffects.RESISTANCE), "a husk shouldn't");
				check(helper, husk.position().subtract(middle).horizontalDistance() > 2.5, "the husk should be pushed out, not %s off", husk.position().subtract(middle).horizontalDistance());
				check(helper, cow.position().subtract(middle).horizontalDistance() < 2.5, "the cow should be let be, not %s off", cow.position().subtract(middle));
				done(helper);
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
		check(helper, SigilWreaths.cast(player, HopeWreath.WARD), "it should go up");
		HopeWreath.tick(player);
		check(helper, theirs.getDeltaMovement().x > 1.0 && theirs.getOwner() == player, "a foe's shot should fly back: %s", theirs.getDeltaMovement());
		check(helper, ours.getDeltaMovement().x < 0.0 && ours.getOwner() == wolf, "a friend's should fly on");
		check(helper, away.getDeltaMovement().x == 1.0, "one going away should be let go");
		for (final Arrow arrow : List.of(theirs, ours, away)) {
			arrow.discard();
		}
		done(helper);
	}

	/** Runs {@code ticks} ticks of {@code player}'s suit, one each game tick, then {@code then}. */
	private static void after(final GameTestHelper helper, final ServerPlayer player, final int ticks, final Runnable then) {
		final int[] gone = {0};
		helper.onEachTick(() -> {
			if (gone[0] > ticks) {
				return;
			}
			WreathSuit.tick(player);
			if (gone[0]++ == ticks) {
				then.run();
			}
		});
	}

	@GameTest(maxTicks = 140)
	public void theSuitProtectsOnceClosedAndDrains(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		final double bare = player.getAttributeValue(Attributes.ARMOR);
		check(helper, !WreathSuit.on(player), "it should stay in the wreath till it's called");
		check(helper, Takedowns.cast(player, WreathSuit.MOVE) && WreathSuit.on(player), "the bar should call it");
		check(helper, SigilWreaths.charge(worn(player)) == SigilWreaths.CAPACITY - WreathSuit.CALL_COST, "calling it should cost %s", WreathSuit.CALL_COST);
		after(helper, player, WreathSuit.UP_TICKS - 10, () -> check(helper, player.getAttributeValue(Attributes.ARMOR) == bare, "it shouldn't protect before it has closed"));
		after(helper, player, WreathSuit.UP_TICKS + 45, () -> {
			check(helper, player.getAttributeValue(Attributes.ARMOR) == bare + WreathSuit.ARMOR, "closed, it should protect: %s", player.getAttributeValue(Attributes.ARMOR));
			check(helper, SigilWreaths.charge(worn(player)) < SigilWreaths.CAPACITY - WreathSuit.CALL_COST, "and drain the wreath");
			check(helper, Takedowns.cast(player, WreathSuit.MOVE) && !WreathSuit.on(player), "the bar should send it back");
			check(helper, player.getAttributeValue(Attributes.ARMOR) == bare, "and its protection with it");
			done(helper);
		});
	}

	@GameTest(maxTicks = 100)
	public void theSuitGoesWithTheWreath(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper), spent = wearer(helper);
		check(helper, Takedowns.cast(player, WreathSuit.MOVE) && Takedowns.cast(spent, WreathSuit.MOVE), "both should go");
		wear(player, ItemStack.EMPTY);
		WreathSuit.tick(player);
		check(helper, !WreathSuit.on(player), "with the wreath off, its suit should go back");
		SigilWreaths.addCharge(worn(spent), -SigilWreaths.CAPACITY);
		SigilWreaths.addCharge(worn(spent), WreathSuit.DRAIN);
		after(helper, spent, WreathSuit.UP_TICKS + 25, () -> {
			check(helper, SigilWreaths.charge(worn(spent)) == 0 && !WreathSuit.on(spent), "spent, it should go back too");
			check(helper, !Takedowns.cast(spent, WreathSuit.MOVE) && !WreathSuit.on(spent), "and not come again with nothing left");
			done(helper);
		});
	}

	private static Arrow shot(final ServerLevel level, final LivingEntity by, final Vec3 at, final Vec3 way) {
		final Arrow arrow = new Arrow(level, by, new ItemStack(Items.ARROW), null);
		arrow.setPos(at);
		arrow.setDeltaMovement(way);
		level.addFreshEntity(arrow);
		return arrow;
	}

	@GameTest
	public void theSuitComesWithTheWreathAndTheMaskComesOff(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		SigilWreaths.passive(player, 1);
		check(helper, !WreathSuit.on(player), "one they came with stays as it was");
		SigilWreaths.putOn(player, worn(player));
		SigilWreaths.passive(player, 1);
		check(helper, WreathSuit.on(player) && WreathSuit.masked(player), "put on by hand, the suit should come, masked");
		player.setShiftKeyDown(true);
		WreathSuit.toggle(player, SigilWreath.HOPE, worn(player));
		check(helper, WreathSuit.on(player) && !WreathSuit.masked(player), "crouching, only the mask comes off");
		player.setShiftKeyDown(false);
		WreathSuit.toggle(player, SigilWreath.HOPE, worn(player));
		check(helper, !WreathSuit.on(player), "and standing, all of it");
		done(helper);
	}
}
