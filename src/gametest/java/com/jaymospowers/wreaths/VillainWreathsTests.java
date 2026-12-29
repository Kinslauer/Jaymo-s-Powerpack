package com.jaymospowers.wreaths;

import com.jaymospowers.power.zfighter.ZFighterRogue;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The villains' three wreaths: who has them, how one's won, and what they do with them. Each test is over in the tick it begins, and puts the world's count back. */
public final class VillainWreathsTests {
	private static final String DAY = "jaymospowers-test:wreath_calls";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Runs {@code test} in a world no wreath has been out in yet, and puts everything back. */
	private static void fresh(final GameTestHelper helper, final Runnable test) {
		final ServerLevel home = helper.getLevel().getServer().overworld();
		final Map<String, UUID> out = home.getAttached(SigilWreaths.OUT);
		final List<String> parted = home.getAttached(WreathKeepers.PARTED);
		home.removeAttached(SigilWreaths.OUT);
		home.removeAttached(WreathKeepers.PARTED);
		try {
			test.run();
		} finally {
			wreaths(helper).forEach(Entity::discard);
			home.setAttached(SigilWreaths.OUT, out);
			home.setAttached(WreathKeepers.PARTED, parted);
			WreathKeepers.clear();
		}
		helper.succeed();
	}

	private static List<ItemEntity> wreaths(final GameTestHelper helper) {
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(new BlockPos(4, 1, 4))).inflate(8.0), e -> e.getItem().getItem() instanceof SigilWreathItem);
	}

	private static ZFighterRogue tyrant(final GameTestHelper helper, final Vec3 at) {
		final ZFighterRogue tyrant = ZFighterRogue.foe(helper.getLevel(), helper.absoluteVec(at), Component.literal("Kural"));
		tyrant.setNoAi(true);
		helper.getLevel().addFreshEntity(tyrant);
		return tyrant;
	}

	/** {@code by} has the last blow (dealt out at once: a tyrant dodges and guards). */
	private static void slay(final LivingEntity body, final Entity by) {
		body.setHealth(0.0F);
		body.die(by instanceof ServerPlayer player ? body.damageSources().playerAttack(player) : body.damageSources().mobAttack((LivingEntity) by));
	}

	@GameTest(environment = DAY)
	public void beatenByAPlayerItsTheirs(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer player = WreathCallsTests.visitor(helper, new Vec3(4.0, 1.0, 6.0));
		fresh(helper, () -> {
			final ZFighterRogue tyrant = tyrant(helper, new Vec3(4.0, 1.0, 3.0));
			try {
				WreathKeepers.wear(tyrant, SigilWreath.WRATH);
				check(helper, WreathKeepers.wears(tyrant) && WreathKeepers.keeps(server, SigilWreath.WRATH), "the tyrant should have Wrath on");
				slay(tyrant, player);
				check(helper, !tyrant.isAlive(), "the tyrant should be dead");
				final List<ItemEntity> lie = wreaths(helper);
				check(helper, lie.size() == 1 && lie.getFirst().getItem().is(SigilWreaths.item(SigilWreath.WRATH)), "one Crimson Wrath should lie there, not %s", lie);
				check(helper, SigilWreaths.idOf(lie.getFirst().getItem()).equals(SigilWreaths.one(server, SigilWreath.WRATH)), "and it's the one, no copy");
				check(helper, !WreathKeepers.keeps(server, SigilWreath.WRATH) && !WreathKeepers.wears(tyrant), "and it's no tyrant's any more");
				final ZFighterRogue next = tyrant(helper, new Vec3(2.0, 1.0, 3.0));
				WreathKeepers.wear(next, SigilWreath.WRATH);
				check(helper, !WreathKeepers.wears(next), "the next to come has none");
				next.discard();
				SigilWreaths.remember(server, SigilWreath.WRATH, null);
				check(helper, !WreathKeepers.keeps(server, SigilWreath.WRATH), "nor once it's lost: it's among the stars");
			} finally {
				tyrant.discard();
				WreathCallsTests.leave(player);
			}
		});
	}

	@GameTest(environment = DAY)
	public void killedByAnybodyElseItsTheNextOnes(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer player = WreathCallsTests.visitor(helper, new Vec3(4.0, 1.0, 6.0));
		fresh(helper, () -> {
			final ZFighterRogue first = tyrant(helper, new Vec3(4.0, 1.0, 3.0)), next = tyrant(helper, new Vec3(2.0, 1.0, 3.0));
			final PathfinderMob golem = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(6, 1, 3));
			try {
				WreathKeepers.wear(first, SigilWreath.WRATH);
				WreathKeepers.wear(next, SigilWreath.WRATH);
				check(helper, !WreathKeepers.wears(next), "two shouldn't have it at once");
				slay(first, golem);
				check(helper, wreaths(helper).isEmpty() && WreathKeepers.keeps(server, SigilWreath.WRATH), "a golem doesn't win it");
				WreathKeepers.wear(next, SigilWreath.WRATH);
				check(helper, WreathKeepers.wears(next), "whoever comes after has it");
				// (a player had a hand in it, though a golem had the last blow)
				final DamageSource blow = next.damageSources().playerAttack(player);
				ServerLivingEntityEvents.AFTER_DAMAGE.invoker().afterDamage(next, blow, 20.0F, 20.0F, false);
				slay(next, golem);
				check(helper, wreaths(helper).size() == 1, "beaten by a player and a golem, it should fall: he's %s", next.getHealth());
			} finally {
				first.discard();
				next.discard();
				WreathCallsTests.leave(player);
			}
		});
	}

	@GameTest(environment = DAY)
	public void backWithTheWorldTheyHaveItOn(final GameTestHelper helper) {
		fresh(helper, () -> {
			final ZFighterRogue tyrant = tyrant(helper, new Vec3(4.0, 1.0, 3.0));
			WreathKeepers.wear(tyrant, SigilWreath.WRATH);
			tyrant.discard();
			final ZFighterRogue back = ZFighterRogue.foe(helper.getLevel(), helper.absoluteVec(new Vec3(4.0, 1.0, 3.0)), Component.literal("Kural"));
			tyrant.entityTags().forEach(back::addTag);
			helper.getLevel().addFreshEntity(back);
			check(helper, WreathKeepers.wears(back), "a tyrant who comes back in with the world should have it on again");
			back.discard();
		});
	}

	@GameTest(environment = DAY)
	public void theirPowersAreSeenComing(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = WreathCallsTests.visitor(helper, new Vec3(4.0, 1.0, 5.0));
		// (a visitor whose client never loads can't be hurt: the golem takes the blows)
		final PathfinderMob golem = helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(4, 1, 4)), cow = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(2, 1, 4));
		fresh(helper, () -> {
			final ZFighterRogue tyrant = tyrant(helper, new Vec3(4.0, 1.0, 2.0));
			final PathfinderMob lord = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(6, 1, 2)), witch = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(1, 1, 2));
			try {
				WreathKeepers.wear(tyrant, SigilWreath.WRATH);
				WreathKeepers.wear(lord, SigilWreath.DREAD);
				WreathKeepers.wear(witch, SigilWreath.AVARICE);
				check(helper, lord.getMaxHealth() >= 200.0F && lord.getHealth() == lord.getMaxHealth() && witch.getMaxHealth() >= 200.0F, "the lord and the witch should be hard to kill");
				WreathKeepers.against(tyrant, golem);
				check(helper, tyrant.getAttached(WreathSuit.STATE).on() && golem.getHealth() == golem.getMaxHealth(), "the suit comes first, and nothing with it");

				final VillainWreaths.Coming eruption = VillainWreaths.begins(level, tyrant, SigilWreath.WRATH, golem, 0);
				check(helper, eruption != null && eruption.power() == VillainWreaths.Power.ERUPTION && eruption.lands() >= 15, "one close by should have an eruption coming, seen for a while: %s", eruption);
				check(helper, golem.getHealth() == golem.getMaxHealth(), "not before it lands");
				check(helper, VillainWreaths.lands(level, tyrant, eruption) && golem.getHealth() < golem.getMaxHealth() && golem.isOnFire(), "it should burn whoever it was for");
				check(helper, VillainWreaths.struck(level, tyrant, player, tyrant.position(), 7.0).contains(player)
					&& VillainWreaths.struck(level, tyrant, golem, tyrant.position(), 7.0).contains(player), "a tyrant's is for any player in reach");
				check(helper, !VillainWreaths.struck(level, lord, golem, lord.position(), 7.0).contains(player), "a lord's only for whoever they're fighting");
				check(helper, cow.getHealth() == cow.getMaxHealth() && lord.getHealth() == lord.getMaxHealth(), "and nobody who's only standing by");

				heal(golem);
				final VillainWreaths.Coming spikes = VillainWreaths.begins(level, lord, SigilWreath.DREAD, golem, 0);
				check(helper, spikes != null && spikes.power() == VillainWreaths.Power.SPIKES, "a lord's foe close by should have spikes coming: %s", spikes);
				final Vec3 was = golem.position();
				golem.snapTo(was.x, was.y, was.z + 8.0);
				check(helper, !VillainWreaths.lands(level, lord, spikes) && golem.getHealth() == golem.getMaxHealth(), "one who gets out of the ring isn't hit");
				golem.snapTo(was.x, was.y, was.z);
				check(helper, VillainWreaths.lands(level, lord, spikes) && golem.getHealth() < golem.getMaxHealth(), "one who stays in it is");

				heal(golem);
				witch.setHealth(100.0F);
				final VillainWreaths.Coming plunder = VillainWreaths.begins(level, witch, SigilWreath.AVARICE, golem, 0);
				check(helper, plunder != null && plunder.power() == VillainWreaths.Power.PLUNDER && VillainWreaths.lands(level, witch, plunder), "the witch should plunder one close by: %s", plunder);
				check(helper, golem.getHealth() < golem.getMaxHealth() && witch.getHealth() > 100.0F, "she has what they lost: %s, %s", golem.getHealth(), witch.getHealth());

				heal(golem);
				// (corner to corner: past the test's walls nobody can see it)
				final Vec3 corner = witch.position(), across = helper.absoluteVec(new Vec3(6.5, 1.0, 7.0));
				golem.snapTo(across.x, across.y, across.z);
				golem.setDeltaMovement(Vec3.ZERO);
				final VillainWreaths.Coming grasp = VillainWreaths.begins(level, witch, SigilWreath.AVARICE, golem, 0);
				check(helper, grasp != null && grasp.power() == VillainWreaths.Power.GRASP && VillainWreaths.lands(level, witch, grasp), "and haul in one further off: %s", grasp);
				check(helper, golem.getDeltaMovement().z < -0.2, "towards her: %s", golem.getDeltaMovement());
				golem.setDeltaMovement(Vec3.ZERO);
				lord.snapTo(corner.x, corner.y, corner.z);
				tyrant.snapTo(corner.x, corner.y, corner.z);
				check(helper, VillainWreaths.begins(level, lord, SigilWreath.DREAD, golem, 0).power() == VillainWreaths.Power.SEAR, "the lord sears one further off");
				check(helper, VillainWreaths.begins(level, tyrant, SigilWreath.WRATH, golem, 0).power() == VillainWreaths.Power.BURST, "and the tyrant bursts on them");
			} finally {
				tyrant.discard();
				WreathCallsTests.leave(player);
			}
		});
	}

	private static void heal(final LivingEntity body) {
		body.clearFire();
		body.removeAllEffects();
		body.setHealth(body.getMaxHealth());
		body.setInvulnerableTime(0);
	}
}
