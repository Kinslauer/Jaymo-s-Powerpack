package com.jaymospowers.test;

import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.NanoTools;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.server.NanoNpcs;
import com.jaymospowers.power.nanite.unbound.Unbound;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Game tests for The Unbound, the scout swarm's ultimate (Andy's nanite mob picks u1 to u10): what it takes to start, hits
 * wearing its core and not you, its spear, three of it, other people's nanites shaken loose, nanite mobs on its side, going
 * through blocks, and what ends it. It reaches 32 blocks, so these run in a batch of their own, well apart.
 */
public final class UnboundTests {
	private static final String ALONE = "jaymospowers-test:unbound";
	private static final int APART = 40;
	/** Nothing hurts a player who's just joined for three seconds, or till their game says it's loaded (a mock's never does). */
	private static final int LOADED = 70;

	@GameTest(environment = ALONE, padding = APART)
	public void itTakesEveryPowerHalfYourEnergyAndRest(final GameTestHelper helper) {
		floor(helper);
		// (someone in survival: a mock player in the level's always in creative, where every power's open and energy's free)
		final ServerPlayer player = open((ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL), helper, new BlockPos(3, 1, 3));
		player.removeAttached(NanoOpening.OPENED);
		check(helper, !Unbound.begin(player) && !Unbound.on(player), "a new host can't");
		player.setAttached(NanoOpening.OPENED, NanoFeatures.ALL);
		NanoAttachments.setEnergy(player, 30.0F);
		check(helper, !Unbound.begin(player), "not with 30 energy");
		NanoAttachments.setEnergy(player, 60.0F);
		check(helper, Unbound.begin(player) && Unbound.on(player), "with every power and 60 energy it starts");
		check(helper, NanoAttachments.get(player).form() == NanoForm.SWARM, "from your own body too (the wheel): through the scout swarm");
		check(helper, player.getBbWidth() > 1.7F && player.getBbHeight() > 1.7F, "it's far bigger than the scout swarm");
		check(helper, Unbound.core(player) == Unbound.CORE, "its core starts whole");
		Unbound.end(player);
		check(helper, !Unbound.on(player) && NanoAttachments.energy(player) == 0.0F, "over, there's no energy left");
		check(helper, player.getBbWidth() < 1.0F, "and it's small again");
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		check(helper, Unbound.rest(player) == Unbound.RESTS && !Unbound.begin(player), "it has to rest ten minutes");
		helper.succeed();
	}

	@GameTest(environment = ALONE, padding = APART, maxTicks = 700)
	public void itLastsThirtySeconds(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		check(helper, Unbound.begin(player), "it starts");
		helper.runAfterDelay(Unbound.LASTS - 20, () -> check(helper, Unbound.on(player), "still on after 29 seconds"));
		helper.runAfterDelay(Unbound.LASTS + 5, () -> {
			check(helper, !Unbound.on(player), "over after 30");
			done(helper, player);
		});
	}

	@GameTest(environment = ALONE, padding = APART, maxTicks = 120)
	public void hitsWearItsCoreNotYouAndColdEndsIt(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		final Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 6));
		check(helper, Unbound.begin(player), "it starts");
		player.hurtServer(level, level.damageSources().mobAttack(husk), 10.0F);
		check(helper, Unbound.core(player) == Unbound.CORE, "nothing hurts it while it gathers");
		// (the pack sets a new player's hearts a tick after they join, so yours are counted from here)
		final float[] hearts = new float[1];
		helper.runAfterDelay(LOADED, () -> {
			hearts[0] = player.getHealth();
			player.getAbilities().invulnerable = false; // (creative's)
			player.hurtServer(level, level.damageSources().mobAttack(husk), 10.0F);
			check(helper, player.getHealth() == hearts[0], "a blow doesn't touch your health (%s, now %s)", hearts[0], player.getHealth());
			check(helper, Unbound.core(player) >= 90.0F && Unbound.core(player) < 95.0F, "10 damage takes about 10 of its core, it has %s", Unbound.core(player));
		});
		helper.runAfterDelay(LOADED + 15, () -> {
			final float core = Unbound.core(player);
			player.hurtServer(level, level.damageSources().inWall(), 5.0F);
			check(helper, Unbound.core(player) == core, "being in a wall doesn't hurt it");
			player.hurtServer(level, level.damageSources().inFire(), 4.0F);
			check(helper, core - Unbound.core(player) > 5.0F, "4 of fire hurts it twice over, it went from %s to %s", core, Unbound.core(player));
		});
		helper.runAfterDelay(LOADED + 30, () -> {
			player.hurtServer(level, level.damageSources().freeze(), 1.0F);
			check(helper, !Unbound.on(player), "the cold ends it");
			check(helper, player.getHealth() == hearts[0] && player.isAlive(), "and you're none the worse");
			done(helper, player);
		});
	}

	@GameTest(environment = ALONE, padding = APART, maxTicks = 160)
	public void aHeldRightClickDrawsASpearThroughArmour(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(1, 1, 3));
		final Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 3));
		husk.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
		husk.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
		husk.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
		husk.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
		final float health = husk.getHealth();
		check(helper, Unbound.begin(player), "it starts");
		helper.runAfterDelay(Unbound.RISE + 2, () -> {
			player.lookAt(EntityAnchorArgument.Anchor.EYES, husk.getBoundingBox().getCenter());
			Unbound.aim(player, true);
		});
		helper.runAfterDelay(Unbound.RISE + 20, () -> {
			check(helper, Unbound.live(player).mode() == Unbound.AIMING, "held, it draws its spear");
			check(helper, husk.getHealth() == health, "nothing's struck yet");
		});
		helper.runAfterDelay(Unbound.RISE + 60, () -> {
			final float took = health - husk.getHealth();
			// (where on the body it lands is chance, and a limb or a head it ruins costs a few points more; armour would leave it under 5)
			check(helper, took > Unbound.SPEAR_HIT - 0.6F && took <= Unbound.SPEAR_HIT * 1.5F, "it took 12 (and maybe a ruined limb's worth) through netherite, not %s", took);
			Unbound.aim(player, false);
			Unbound.end(player);
			done(helper, player);
		});
	}

	@GameTest(environment = ALONE, padding = APART, maxTicks = 160)
	public void aTapDivesAndCSplitsItInThree(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(1, 1, 3));
		check(helper, Unbound.begin(player), "it starts");
		helper.runAfterDelay(Unbound.RISE + 2, () -> {
			Unbound.aim(player, true);
			Unbound.aim(player, false);
			check(helper, Unbound.live(player).mode() == Unbound.DIVING, "a tap dives");
		});
		helper.runAfterDelay(Unbound.RISE + 25, () -> {
			check(helper, Unbound.live(player).mode() == Unbound.FLYING, "and it's over in under a second");
			Unbound.split(player);
			check(helper, Unbound.live(player).split() && Unbound.pieces(player) == 2, "you and two more");
		});
		helper.runAfterDelay(Unbound.RISE + 60, () -> {
			check(helper, Unbound.pieces(player) == 2, "they stay out");
			Unbound.split(player);
			check(helper, !Unbound.live(player).split() && Unbound.pieces(player) == 0, "pressed again, they join you");
			Unbound.end(player);
			done(helper, player);
		});
	}

	@GameTest(environment = ALONE, padding = APART, maxTicks = 160)
	public void othersNanitesAreShakenLoose(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(1, 1, 3));
		final ServerPlayer other = open((ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL), helper, new BlockPos(6, 1, 3));
		NanoAttachments.set(other, NanoAttachments.get(other).withSuited(true));
		NanoAttachments.setSuitPieces(other, NanoAttachments.SUIT_ALL);
		final Mob folk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 6));
		folk.addTag(NanoNpcs.SWARM_TAG);
		check(helper, Unbound.begin(player), "it starts");
		helper.runAfterDelay(Unbound.RISE + 25, () -> {
			check(helper, Unbound.shaken(folk), "one of the Swarm's people close by has theirs shaken loose");
			// (the mock in survival isn't among the level's players, so it's shaken here as the tick would)
			Unbound.shake(other);
			check(helper, Unbound.shaken(other), "so has another player");
			check(helper, (NanoAttachments.skin(other) & 31) != 0, "their suit's plates are off");
			check(helper, !NanoTools.on(other) && !Unbound.begin(other), "no nano tools, and no Unbound of their own");
			Unbound.shake(player);
			check(helper, !Unbound.shaken(player), "yours hold");
			Unbound.end(player);
		});
		helper.runAfterDelay(Unbound.RISE + 70, () -> {
			check(helper, !Unbound.shaken(other) && !Unbound.shaken(folk), "it passes once it's over");
			done(helper, player);
		});
	}

	@GameTest(environment = ALONE, padding = APART, maxTicks = 160)
	public void naniteMobsTakeItsSide(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = host(helper, new BlockPos(1, 1, 3));
		final Mob nanite = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 6));
		final Mob husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 3));
		NaniteMobs.set(nanite, true);
		NaniteMobs.set(husk, false); // (a few mobs turn up with nanites on their own)
		nanite.setTarget(player);
		check(helper, Unbound.begin(player), "it starts");
		helper.runAfterDelay(Unbound.RISE + 25, () -> {
			check(helper, nanite.getTarget() == husk, "the nanite zombie goes for the husk, not %s", nanite.getTarget());
			final float core = Unbound.core(player);
			player.hurtServer(level, level.damageSources().mobAttack(nanite), 5.0F);
			check(helper, Unbound.core(player) == core, "it can't hurt you while it's yours");
			Unbound.end(player);
			check(helper, nanite.getTarget() == null, "over, it's nobody's again");
			done(helper, player);
		});
	}

	@GameTest(environment = ALONE, padding = APART, maxTicks = 160)
	public void itSeepsThroughWhatCanBeBroken(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		check(helper, Unbound.begin(player), "it starts");
		helper.runAfterDelay(Unbound.RISE + 2, () -> {
			for (BlockPos pos : BlockPos.betweenClosed(2, 1, 2, 4, 3, 4)) {
				helper.setBlock(pos, Blocks.DIRT);
			}
			helper.setBlock(new BlockPos(3, 1, 6), Blocks.BEDROCK);
			check(helper, Unbound.blocked(player, Vec3.ZERO) && Unbound.seeps(player, Vec3.ZERO), "it can be in dirt");
			check(helper, !Unbound.seeps(player, new Vec3(0.0, 0.0, 3.0)), "never through bedrock");
		});
		helper.runAfterDelay(Unbound.RISE + 60, () -> {
			check(helper, !Unbound.blocked(player, Vec3.ZERO), "it picked apart the dirt it was in");
			helper.assertBlockPresent(Blocks.BEDROCK, new BlockPos(3, 1, 6));
			Unbound.end(player);
			done(helper, player);
		});
	}

	/** Someone in the level with every nanite power open and all their energy. */
	@SuppressWarnings("removal")
	private static ServerPlayer host(final GameTestHelper helper, final BlockPos at) {
		return open(helper.makeMockServerPlayerInLevel(), helper, at);
	}

	private static ServerPlayer open(final ServerPlayer player, final GameTestHelper helper, final BlockPos at) {
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
		player.setAttached(NanoOpening.OPENED, NanoFeatures.ALL);
		player.removeAttached(Unbound.RESTED);
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		return player;
	}

	private static void done(final GameTestHelper helper, final ServerPlayer... players) {
		for (ServerPlayer player : players) {
			Unbound.end(player);
			NanoAttachments.set(player, NanoState.DEFAULT);
			player.level().getServer().getPlayerList().remove(player);
		}
		helper.succeed();
	}

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}
}
