package com.jaymospowers.test;

import com.jaymospowers.power.nanite.form.ArrowRules;
import com.jaymospowers.power.nanite.form.ChillRules;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.mob.NaniteMobTricks;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.server.ChillServer;
import com.jaymospowers.power.nanite.server.LavaShellServer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Game tests for cold on a player's own nanites, arrows slipping through them, and the shell that takes a fall into lava. */
public final class NaniteColdTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A player in survival with every nanite power open and full of energy, standing here (what's sent to them goes nowhere). */
	private static ServerPlayer host(final GameTestHelper helper, final BlockPos at) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "cold" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		return player;
	}

	private static NanoState state(final ServerPlayer player) {
		return NanoAttachments.get(player);
	}

	private static long left(final ServerPlayer player) {
		return state(player).chilled() ? state(player).chillEnds() - player.level().getGameTime() : 0L;
	}

	@GameTest
	public void coldStopsTheBigPowersAndEachChillIsShorter(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, new BlockPos(3, 2, 3));
		check(helper, state(player).feature(NanoFeatures.SWARM) && state(player).feature(NanoFeatures.THRUST), "warm, everything works");
		check(helper, ChillServer.chill(player, "test") && left(player) == ChillRules.CHAIN[0], "the first chill is the longest: %s", left(player));
		for (long bit : new long[] {NanoFeatures.SWARM, NanoFeatures.THRUST, NanoFeatures.BLOCK, NanoFeatures.WALL, NanoFeatures.GRAPPLE, NanoFeatures.ARROWS,
			NanoFeatures.SLIP, NanoFeatures.SIZE, NanoFeatures.DECOY, NanoFeatures.BRIDGE}) {
			check(helper, !state(player).feature(bit) && state(player).switchedOn(bit), "power %s stops, still switched on", Long.numberOfTrailingZeros(bit));
		}
		for (long bit : new long[] {NanoFeatures.GLIDER, NanoFeatures.SUIT, NanoFeatures.TOOLS, NanoFeatures.CUSHION, NanoFeatures.LEGS, NanoFeatures.LAVA_SHELL}) {
			check(helper, state(player).feature(bit), "power %s still works", Long.numberOfTrailingZeros(bit));
		}
		NanoAttachments.set(player, state(player).withChill(0L));
		ChillServer.chill(player, "test");
		check(helper, left(player) == ChillRules.CHAIN[1], "right after, a shorter one: %s", left(player));
		NanoAttachments.set(player, state(player).withChill(0L));
		ChillServer.chill(player, "test");
		check(helper, left(player) == ChillRules.CHAIN[2], "and shorter again: %s", left(player));
		player.setGameMode(GameType.CREATIVE);
		NanoAttachments.set(player, state(player).withChill(0L));
		check(helper, !ChillServer.chill(player, "test"), "never in creative");
		helper.succeed();
	}

	@GameTest(maxTicks = 80)
	public void aChillWearsOffByItself(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, new BlockPos(3, 2, 3));
		ChillServer.chill(player, "test");
		helper.runAfterDelay(ChillRules.CHAIN[0] - 5, () -> {
			ChillServer.tick(player);
			check(helper, state(player).chilled(), "still on just before its end");
		});
		helper.runAfterDelay(ChillRules.CHAIN[0] + 2, () -> {
			ChillServer.tick(player);
			check(helper, !state(player).chilled() && state(player).feature(NanoFeatures.SWARM), "worn off");
			helper.succeed();
		});
	}

	@GameTest
	public void warmthAndABigFallEndAChill(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, new BlockPos(3, 2, 3));
		ChillServer.chill(player, "test");
		player.igniteForSeconds(2.0F);
		ChillServer.tick(player);
		check(helper, !state(player).chilled(), "fire warms them");
		player.clearFire();
		ChillServer.chill(player, "test");
		new ItemStack(NanoItems.MEDICAL_NANITES).finishUsingItem(helper.getLevel(), player);
		check(helper, !state(player).chilled(), "Medical Nanites warm them");
		NanoAttachments.set(player, state(player).withChill(helper.getLevel().getGameTime() + 50));
		ChillServer.landed(player, 3.0);
		check(helper, left(player) == 50, "a short drop changes nothing");
		ChillServer.landed(player, 5.0);
		check(helper, left(player) == 50 - ChillRules.FALL_TAKES_OFF, "a fall shakes some of it off: %s", left(player));
		ChillServer.landed(player, 9.0);
		check(helper, !state(player).chilled(), "a big one all of it");
		helper.succeed();
	}

	@GameTest
	public void aChilledBodyDropsWhatItsReshapedInto(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, new BlockPos(3, 2, 3));
		NanoAttachments.set(player, state(player).withForm(NanoForm.SWARM));
		check(helper, ChillRules.reshaped(player), "a swarm is reshaped");
		ChillServer.chill(player, "test");
		check(helper, !state(player).feature(NanoFeatures.SWARM), "the swarm can't hold");
		helper.succeed();
	}

	@GameTest
	public void arrowsSlipThroughOutOfTheSuitForEnergy(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = host(helper, new BlockPos(3, 2, 6));
		final Vec3 at = player.position().add(0.0, 1.0, 0.0);
		check(helper, ArrowRules.passes(arrow(helper, null), player, at), "an arrow goes through");
		check(helper, Math.abs(NanoAttachments.energy(player) - (EnergyRules.MAX - ArrowRules.COST)) < 1.0E-3F, "for its cost: %s left", NanoAttachments.energy(player));
		check(helper, !ArrowRules.passes(arrow(helper, helper.spawnWithNoFreeWill(EntityTypes.STRAY, new BlockPos(6, 2, 1))), player, at), "a Stray's hits");
		NanoAttachments.set(player, state(player).withSuited(true));
		check(helper, !ArrowRules.passes(arrow(helper, null), player, at), "in the suit they hit");
		NanoAttachments.set(player, state(player).withSuited(false).withForm(NanoForm.BLOCK));
		check(helper, !ArrowRules.passes(arrow(helper, null), player, at), "disguised as a block they hit");
		NanoAttachments.set(player, state(player).withForm(NanoForm.HUMAN).withChill(level.getGameTime() + 50));
		check(helper, !ArrowRules.passes(arrow(helper, null), player, at), "chilled they hit");
		NanoAttachments.set(player, state(player).withChill(0L).withFeatures(NanoFeatures.ALL & ~NanoFeatures.ARROWS));
		check(helper, !ArrowRules.passes(arrow(helper, null), player, at), "switched off they hit");
		NanoAttachments.set(player, state(player).withFeatures(NanoFeatures.ALL));
		NanoAttachments.setEnergy(player, ArrowRules.COST - 1.0F);
		check(helper, !ArrowRules.passes(arrow(helper, null), player, at), "without the energy they hit");
		helper.succeed();
	}

	/** An arrow on its way south, from this shooter (or nobody). */
	private static Arrow arrow(final GameTestHelper helper, final LivingEntity shooter) {
		final Arrow arrow = new Arrow(EntityTypes.ARROW, helper.getLevel());
		final Vec3 from = Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 2, 2)));
		arrow.setPos(from.x, from.y, from.z);
		arrow.setDeltaMovement(0.0, 0.0, 2.0);
		if (shooter != null) {
			arrow.setOwner(shooter);
		}
		return arrow;
	}

	@GameTest(maxTicks = 60)
	public void naniteZombiesThrowSnowballsAtAReshapedBody(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 6));
		NanoAttachments.set(player, state(player).withForm(NanoForm.BLOCK));
		final Mob zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 1));
		NaniteMobs.set(zombie, true);
		final Mob plain = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(5, 1, 1));
		NaniteMobs.set(plain, false);
		helper.succeedWhen(() -> {
			zombie.setTarget(player);
			plain.setTarget(player);
			NaniteMobTricks.mobTick(helper.getLevel(), zombie);
			NaniteMobTricks.mobTick(helper.getLevel(), plain);
			final var balls = helper.getLevel().getEntitiesOfClass(Snowball.class, new AABB(helper.absolutePos(new BlockPos(3, 1, 3))).inflate(8.0));
			check(helper, !balls.isEmpty(), "a snowball's in the air");
			for (Snowball ball : balls) {
				check(helper, ball.getOwner() == zombie, "thrown by the nanite one");
				check(helper, ball.getDeltaMovement().z > 0.5, "at them");
			}
		});
	}

	@GameTest
	public void aShellTakesTheFirstTouchOfLava(final GameTestHelper helper) {
		for (int x = 1; x < 7; x++) {
			for (int z = 1; z < 7; z++) {
				final boolean edge = x == 1 || z == 1 || x == 6 || z == 6;
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
				helper.setBlock(new BlockPos(x, 1, z), edge ? Blocks.STONE : Blocks.LAVA);
			}
		}
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		player.setOnGround(false);
		player.baseTick();
		check(helper, player.isInLava(), "they're in the lava");
		final var lava = helper.getLevel().damageSources().lava();
		check(helper, !ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(player, lava, 4.0F) && LavaShellServer.up(player), "the first touch brings it up");
		check(helper, player.getDeltaMovement().y > 0.3, "it pushes them up");
		check(helper, player.getDeltaMovement().horizontalDistance() > 0.05, "and toward the bank");
		final float before = NanoAttachments.energy(player);
		LavaShellServer.tick(player);
		check(helper, Math.abs(before - NanoAttachments.energy(player) - LavaShellServer.COST / 20.0F) < 1.0E-3F, "it pays as it goes");
		check(helper, !ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(player, lava, 4.0F), "no burn while it's up");
		NanoAttachments.setEnergy(player, 0.0F);
		LavaShellServer.tick(player);
		check(helper, !LavaShellServer.up(player), "out of energy, it cracks");
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		check(helper, ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(player, lava, 4.0F) && !LavaShellServer.up(player), "and has to wait before it comes back");
		final ServerPlayer low = host(helper, new BlockPos(3, 1, 3));
		low.baseTick();
		NanoAttachments.setEnergy(low, LavaShellServer.LEAST - 1.0F);
		check(helper, ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(low, lava, 4.0F) && !LavaShellServer.up(low), "too little energy to come up");
		helper.succeed();
	}

	@GameTest
	public void snowballsComeByTheStack(final GameTestHelper helper) {
		check(helper, new ItemStack(Items.SNOWBALL).getMaxStackSize() == ChillServer.SNOWBALL_STACK, "64 snowballs to a stack");
		helper.succeed();
	}
}
