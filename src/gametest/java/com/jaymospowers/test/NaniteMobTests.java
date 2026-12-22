package com.jaymospowers.test;

import com.jaymospowers.power.nanite.gadget.Gadgets;
import com.jaymospowers.power.nanite.gadget.NaniteEating;
import com.jaymospowers.power.nanite.gadget.NaniteballRules;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.mob.NaniteEggs;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.mob.NaniteSwarm;
import com.jaymospowers.power.nanite.mob.Swarms;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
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
 * dies, which mobs can never take them, nanite spawn eggs, a nanite trader's wares and a Naniteball's coat.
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
