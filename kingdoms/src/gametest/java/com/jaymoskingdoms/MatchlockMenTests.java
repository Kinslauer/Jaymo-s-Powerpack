package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.MatchlockLine;
import com.jaymoskingdoms.fight.tactics.MobAmmo;
import java.util.List;
import java.util.UUID;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;

/** Who among Mohknee's soldiers carries the matchlock ({@link EarlyGuns#issue}, {@link EarlyGuns#handOut}). */
public final class MatchlockMenTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void someSamuraiAreLeftOnThePatrols(final GameTestHelper helper) {
		int guns = 0, sworn = 0;
		for (int i = 0; i < 9000; i++) {
			final int hash = new UUID(helper.getLevel().getRandom().nextLong(), i).hashCode();
			final boolean gun = EarlyGuns.matchlockMan(hash);
			guns += gun ? 1 : 0;
			sworn += !gun && BlossomVillages.sworn(hash) ? 1 : 0;
		}
		check(helper, guns > 2600 && guns < 3400, "a third carry the matchlock, not %s of 9000", guns);
		check(helper, sworn > 1600 && sworn < 2400, "and two in nine are still sworn samurai, not %s of 9000", sworn);
		helper.succeed();
	}

	/** A poor village of a clan arms its gunners; the same village with no lord doesn't. */
	@GameTest
	public void aClanVillageHandsOutMatchlocks(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final ServerLevel over = Factions.level(server);
		final var had = over.getAttached(Factions.ALL);
		int lordId = -1;
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(2, 1, 2));
		try {
			while (!EarlyGuns.matchlockMan(v.getUUID().hashCode())) {
				v.setUUID(UUID.randomUUID());
			}
			final BlockPos bell = helper.absolutePos(new BlockPos(4, 1, 4));
			final Faction lord = put(server, "Matchlock Test Lord", bell.east(8000));
			lordId = lord.id();
			BlossomClans.REALMS.put(lordId, BlossomClans.Clan.SUMI);
			final Faction free = put(server, "Matchlock Test Village", bell);
			EarlyGuns.handOut(level, v, free);
			check(helper, !EarlyGuns.holds(v) && !MatchlockLine.is(v), "no gun in a village of no clan");
			final Faction sworn = Factions.update(server, free.id(), f -> f.withOverlord(lord.id()));
			EarlyGuns.handOut(level, v, sworn);
			check(helper, EarlyGuns.Rung.of(v.getMainHandItem()) == EarlyGuns.Rung.ARQUEBUS && MatchlockLine.is(v), "the matchlock in a clan's, not %s", v.getMainHandItem());
			BlossomClans.levy(v, BlossomClans.Clan.SUMI);
			check(helper, v.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).getItem().toString().contains("sandogasa"), "under a straw hat, not %s",
				v.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD));
			EarlyGuns.handOut(level, v, free);
			check(helper, !EarlyGuns.holds(v) && !MatchlockLine.is(v), "and given back when it leaves the clan");
		} finally {
			BlossomClans.REALMS.remove(lordId);
			v.discard();
			if (had == null) over.removeAttached(Factions.ALL); else over.setAttached(Factions.ALL, had);
		}
		helper.succeed();
	}

	/** Three of them, loaded at different moments, loose their first shots in the same tick (by themselves: it failed once among the others, cause unknown). */
	@GameTest(maxTicks = 200, environment = "jaymoskingdoms-test:matchlock_volley")
	public void aVolleyGoesOffAtOnce(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), net.minecraft.world.level.block.Blocks.STONE);
			}
		}
		final var foe = helper.spawn(net.minecraft.world.entity.EntityTypes.IRON_GOLEM, new BlockPos(3, 1, 7));
		foe.setNoAi(true);
		// OffRoofs can move a spawn onto the lid of the room. Put both sides on the firing floor.
		final var target = helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 7.5));
		foe.snapTo(target.x, target.y, target.z, 180.0F, 0.0F);
		// Lit up, whatever the hour or the light in a room just built: nobody makes out a foe this far off in the dark (NightLights).
		foe.setGlowingTag(true);
		final Villager[] men = new Villager[3];
		final int[] had = new int[3];
		final long began = level.getGameTime();
		final long[] fired = {-1L, -1L, -1L};
		for (int i = 0; i < 3; i++) {
			final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(1 + i * 2, 1, 1));
			v.setNoAi(true);
			v.setAge(0);
			final var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5 + i * 2, 1, 1.5));
			v.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			check(helper, v.hasLineOfSight(foe), "gunner %s cannot see the target at the start: %s", i, state(v, foe));
			EarlyGuns.hand(level, v, EarlyGuns.Issue.ARQUEBUS);
			v.addTag(MatchlockLine.TAG);
			v.setTarget(foe);
			men[i] = v;
			had[i] = MobAmmo.left(v, MobAmmo.Kind.SHOT);
		}
		helper.onEachTick(() -> {
			for (int i = 0; i < 3; i++) {
				if (fired[i] < 0L && MobAmmo.left(men[i], MobAmmo.Kind.SHOT) < had[i]) {
					fired[i] = level.getGameTime();
				}
			}
		});
		helper.succeedWhen(() -> {
			check(helper, fired[0] > 0L && fired[1] > 0L && fired[2] > 0L, "all three have fired: %s %s %s (began %s): %s | %s | %s", fired[0], fired[1], fired[2], began, state(men[0], foe), state(men[1], foe), state(men[2], foe));
			check(helper, fired[0] == fired[1] && fired[1] == fired[2], "in the same tick: %s %s %s", fired[0], fired[1], fired[2]);
			foe.discard();
			for (final Villager v : men) {
				v.discard();
			}
		});
	}

	private static String state(final Villager v, final net.minecraft.world.entity.LivingEntity foe) {
		return "alive " + v.isAlive() + " foe " + foe.isAlive() + " target " + (Rulers.target(v) == foe) + " gun " + EarlyGuns.holds(v) + " drawn "
			+ com.jaymoskingdoms.fight.tactics.Sidearms.drawn(v) + " sight " + v.hasLineOfSight(foe) + " jam " + GunJams.jammed(v) + " wet " + v.isInWaterOrRain()
			+ " friend " + ShotSense.friendInLine((ServerLevel)v.level(), v, foe) + " waits " + MatchlockLine.waits(v, foe) + " d " + v.distanceTo(foe)
			+ " shot " + MobAmmo.left(v, MobAmmo.Kind.SHOT);
	}

	/** Ids of this test's own: what other tests leave on the next free one (a haven's arms) isn't theirs. */
	private static int nextId = 920000;

	private static Faction put(final MinecraftServer server, final String name, final BlockPos bell) {
		final Faction village = Faction.create(nextId++, FactionType.VILLAGE, name, DyeColor.BLACK, bell, List.of());
		Factions.put(server, village);
		return village;
	}
}
