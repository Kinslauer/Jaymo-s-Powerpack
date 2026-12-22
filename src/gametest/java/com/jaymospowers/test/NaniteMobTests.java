package com.jaymospowers.test;

import com.jaymospowers.power.nanite.gadget.Gadgets;
import com.jaymospowers.power.nanite.gadget.NaniteEating;
import com.jaymospowers.power.nanite.gadget.NaniteballRules;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.mob.NaniteEggs;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.mob.NaniteSwarm;
import com.jaymospowers.power.nanite.mob.Swarms;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.wild.WildNanites;
import com.jaymospowers.power.nanite.wild.WildRivals;
import com.jaymospowers.power.nanite.wild.WildStrain;
import com.jaymospowers.power.web.WebSymbioteBlob;
import com.jaymospowers.power.web.WebSymbioteStrains;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;

/**
 * Game tests for nanite mobs (Nanotech Body's, Andy's nanite mob picks 2026-12-22): nanites jumping mob to mob when one
 * dies, which mobs can never take them, nanite spawn eggs, a nanite trader's wares and a Naniteball's coat; and wild
 * nanites (out of falling stars): their strains, taking a player, starving out, keeping their strain mob to mob, rivals.
 */
public final class NaniteMobTests {
	@GameTest(maxTicks = 100)
	public void nanitesJumpToTheNearestMobWhenOneDies(final GameTestHelper helper) {
		floor(helper);
		final Mob dying = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 3));
		final Mob next = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(5, 1, 3));
		NaniteMobs.set(dying, true);
		NaniteMobs.set(next, false);
		check(helper, NaniteMobs.is(dying) && !NaniteMobs.is(next), "one nanite zombie, one plain pig");
		final double usual = NaniteMobs.JUMP_CHANCE;
		NaniteMobs.JUMP_CHANCE = 1.0; // (always, for the test: the death is worked out right here)
		try {
			// (straight to its death: the pack's downing would otherwise keep a struck mob down, not dead)
			dying.setHealth(0.0F);
			dying.die(helper.getLevel().damageSources().generic());
		} finally {
			NaniteMobs.JUMP_CHANCE = usual;
		}
		check(helper, dying.isDeadOrDying(), "the nanite zombie died");
		helper.succeedWhen(() -> check(helper, NaniteMobs.is(next), "the pig took the zombie's nanites"));
	}

	@GameTest
	public void bossesTheWardenAndSwarmsNeverTakeNanites(final GameTestHelper helper) {
		check(helper, !NaniteEggs.canHatchNanite(EntityTypes.ENDER_DRAGON), "no nanite ender dragon");
		check(helper, !NaniteEggs.canHatchNanite(EntityTypes.WITHER), "no nanite wither");
		check(helper, !NaniteEggs.canHatchNanite(EntityTypes.WARDEN), "no nanite warden");
		check(helper, !NaniteEggs.canHatchNanite(Swarms.NANITE_SWARM), "a swarm is nanites already");
		check(helper, NaniteEggs.canHatchNanite(EntityTypes.ZOMBIE) && NaniteEggs.canHatchNanite(EntityTypes.VILLAGER), "zombies and villagers can");
		final Mob swarm = helper.spawnWithNoFreeWill(Swarms.NANITE_SWARM, new BlockPos(2, 2, 2));
		final Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(5, 2, 5));
		check(helper, !NaniteMobs.canBe(swarm) && !NaniteSwarm.hostFor(swarm), "a swarm never becomes a nanite mob");
		check(helper, NaniteMobs.canBe(pig) && NaniteSwarm.hostFor(pig), "a plain pig can");
		NaniteMobs.set(pig, true);
		check(helper, !NaniteSwarm.hostFor(pig), "a nanite pig isn't taken twice");
		helper.succeed();
	}

	@GameTest
	public void naniteSpawnEggsAreMarked(final GameTestHelper helper) {
		final ItemStack plain = new ItemStack(Items.PIG_SPAWN_EGG);
		final ItemStack nanite = NaniteEggs.of(plain);
		check(helper, !NaniteEggs.isNanite(plain), "the game's own egg stays plain");
		check(helper, NaniteEggs.isNanite(nanite) && nanite.is(Items.PIG_SPAWN_EGG), "its nanite copy is marked");
		check(helper, NaniteEggs.all().stream().noneMatch(egg -> egg.is(Swarms.NANITE_SWARM_SPAWN_EGG)), "the swarm's egg has no nanite copy");
		helper.succeed();
	}

	@GameTest
	public void aNaniteTraderSellsNaniteThings(final GameTestHelper helper) {
		floor(helper);
		final Set<Item> wares = Set.of(NanoItems.SEED_NANITES, Gadgets.NANITEBALL, Gadgets.NANITE_ARROW, Gadgets.TRACKER_DART, NanoItems.NANITES);
		final WanderingTrader plain = (WanderingTrader) helper.spawnWithNoFreeWill(EntityTypes.WANDERING_TRADER, new BlockPos(2, 1, 2));
		final WanderingTrader nanite = (WanderingTrader) helper.spawnWithNoFreeWill(EntityTypes.WANDERING_TRADER, new BlockPos(5, 1, 5));
		NaniteMobs.set(plain, false);
		NaniteMobs.set(nanite, true);
		final long plainNanite = plain.getOffers().stream().map(MerchantOffer::getResult).filter(stack -> wares.contains(stack.getItem())).count();
		final long naniteNanite = nanite.getOffers().stream().map(MerchantOffer::getResult).filter(stack -> wares.contains(stack.getItem())).count();
		check(helper, plainNanite == 0, "a plain trader sells no nanite things (%s)", plainNanite);
		check(helper, naniteNanite == 2, "a nanite trader sells two nanite things (%s)", naniteNanite);
		helper.succeed();
	}

	@GameTest(maxTicks = 120)
	public void aNaniteballsCoatBitesThenFallsAway(final GameTestHelper helper) {
		floor(helper);
		final Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 1, 3));
		final float whole = pig.getHealth();
		NaniteEating.coatFrom(helper.getLevel(), pig, null, pig.position().add(0.0, 0.5, 0.0), false);
		check(helper, NaniteEating.coatAge(pig) >= 0, "the pig is coated");
		helper.succeedWhen(() -> {
			check(helper, NaniteEating.coatAge(pig) < 0, "the coat lasts %s ticks", NaniteballRules.COAT_TICKS);
			check(helper, pig.getHealth() < whole, "the coat took bites");
		});
	}

	// ---------------------------------------------------------------- wild nanites

	@GameTest
	public void wildStrainsFallSevenTwoOne(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(42L);
		final int[] counts = new int[WildStrain.values().length];
		for (int i = 0; i < 10000; i++) {
			counts[WildStrain.roll(random).ordinal()]++;
		}
		check(helper, Math.abs(counts[0] - 7000) < 300 && Math.abs(counts[1] - 2000) < 300 && Math.abs(counts[2] - 1000) < 300,
			"seven in ten amethyst, two crimson, one silver (%s, %s, %s)", counts[0], counts[1], counts[2]);
		helper.succeed();
	}

	@GameTest
	public void aWildSwarmTakesAPlayerAndCantBeShrugged(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = survivor(helper);
		final NaniteSwarm swarm = WildNanites.release(helper.getLevel(), helper.absoluteVec(new Vec3(3.5, 2.0, 3.5)), WildStrain.AMETHYST);
		check(helper, swarm != null && WildNanites.strain(swarm) == WildStrain.AMETHYST, "an amethyst swarm climbs out");
		player.setPos(swarm.position());
		check(helper, WildNanites.takeable(player), "a player without nanites can be taken");
		// (who it hunts is read from the level's players; the game's mock player isn't one of them, so that's left to play)
		WildNanites.take(helper.getLevel(), swarm, player);
		check(helper, NanoAttachments.get(player).absorbed() && WildNanites.strain(player) == WildStrain.AMETHYST, "the player has amethyst wild nanites in them");
		check(helper, swarm.isRemoved(), "the swarm went into them");
		check(helper, !WildNanites.takeable(player), "someone with nanites isn't taken again");
		helper.succeed();
	}

	@GameTest
	public void starvedADayTheWildNanitesLeaveForGood(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = survivor(helper);
		player.setPos(helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)));
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true));
		WildNanites.setStrain(player, WildStrain.CRIMSON);
		NanoAttachments.setEnergy(player, 0);
		WildNanites.look(player);
		check(helper, player.getAttached(WildNanites.STARVED) != null && NanoAttachments.get(player).absorbed(), "empty energy starts the count; they stay for now");
		player.setAttached(WildNanites.STARVED, helper.getLevel().getGameTime() - WildNanites.STARVE_TICKS);
		WildNanites.look(player);
		check(helper, !NanoAttachments.get(player).absorbed() && !WildNanites.wild(player), "after a whole day starved they leave");
		check(helper, Boolean.TRUE.equals(player.getAttached(WildNanites.SPARED)) && !WildNanites.takeable(player), "and never take them again");
		final java.util.List<NaniteSwarm> left = helper.getLevel().getEntitiesOfClass(NaniteSwarm.class, new AABB(player.blockPosition()).inflate(4.0),
			s -> WildNanites.strain(s) == WildStrain.CRIMSON);
		check(helper, left.size() == 1, "they leave as a crimson swarm (%s)", left.size());
		left.forEach(Entity::discard);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void wildNanitesKeepTheirStrainMobToMob(final GameTestHelper helper) {
		floor(helper);
		final Mob dying = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 3));
		final Mob next = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(5, 1, 3));
		NaniteMobs.set(dying, true);
		WildNanites.setStrain(dying, WildStrain.SILVER);
		NaniteMobs.set(next, false);
		final double usual = NaniteMobs.JUMP_CHANCE;
		NaniteMobs.JUMP_CHANCE = 1.0;
		try {
			dying.setHealth(0.0F);
			dying.die(helper.getLevel().damageSources().generic());
		} finally {
			NaniteMobs.JUMP_CHANCE = usual;
		}
		helper.succeedWhen(() -> check(helper, NaniteMobs.is(next) && WildNanites.strain(next) == WildStrain.SILVER, "the cow took the silver nanites"));
	}

	@GameTest
	public void wildNanitesAndSymbiotesAreRivals(final GameTestHelper helper) {
		floor(helper);
		final NaniteSwarm swarm = WildNanites.release(helper.getLevel(), helper.absoluteVec(new Vec3(2.5, 2.0, 2.5)), WildStrain.AMETHYST);
		final WebSymbioteBlob blob = (WebSymbioteBlob) helper.spawnWithNoFreeWill(WebSymbioteBlob.TYPE, new BlockPos(5, 1, 5));
		final Mob plain = helper.spawnWithNoFreeWill(Swarms.NANITE_SWARM, new BlockPos(6, 2, 2));
		check(helper, WildRivals.rivals(swarm, blob) && WebSymbioteStrains.rivals(blob, swarm), "a wild swarm and a symbiote are rivals, both ways");
		check(helper, !WildRivals.rivals(plain, blob), "a plain swarm isn't");
		check(helper, WildRivals.rival(helper.getLevel(), swarm) == blob, "the wild swarm goes for the symbiote");
		WildNanites.setStrain(swarm, WildStrain.SILVER);
		check(helper, WildRivals.rival(helper.getLevel(), swarm) == null, "a silver one never goes first");
		helper.succeed();
	}

	@GameTest
	public void aSwarmSinkingIntoAMobPassesItsStrain(final GameTestHelper helper) {
		floor(helper);
		final NaniteSwarm swarm = WildNanites.release(helper.getLevel(), helper.absoluteVec(new Vec3(2.5, 2.0, 2.5)), WildStrain.CRIMSON);
		final Mob pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(5, 1, 5));
		check(helper, WildNanites.prey(helper.getLevel(), swarm) == pig, "with no player about, a crimson swarm goes for anything living");
		swarm.sinkInto(helper.getLevel(), pig);
		check(helper, NaniteMobs.is(pig) && WildNanites.strain(pig) == WildStrain.CRIMSON, "the pig is a crimson nanite mob");
		helper.succeed();
	}

	private static ServerPlayer survivor(final GameTestHelper helper) {
		return (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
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
