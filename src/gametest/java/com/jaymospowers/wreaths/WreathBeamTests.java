package com.jaymospowers.wreaths;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/**
 * Step 6: the sigil wreath's Shoulder Beam and merged beams (solo sneak + suit, and allied dual-wreath merge).
 */
public final class WreathBeamTests {
	private static final List<ServerPlayer> PLAYERS = new ArrayList<>();

	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void done(GameTestHelper helper) {
		PLAYERS.removeIf(player -> {
			if (!helper.getBounds().inflate(1.0).contains(player.position())) {
				return false;
			}
			WreathBeam.stop(player);
			WreathSuit.putAway(player);
			player.discard();
			return true;
		});
		helper.succeed();
	}

	private static ServerPlayer someone(GameTestHelper helper, Vec3 relPos) {
		UUID id = UUID.randomUUID();
		// FakePlayer overrides getTeam() to null; delegate to the real scoreboard so allied-team tests behave like real players
		ServerPlayer player = new FakePlayer(helper.getLevel(), new GameProfile(id, "beam" + id.toString().substring(0, 8))) {
			@Override
			public PlayerTeam getTeam() {
				return this.level().getScoreboard().getPlayersTeam(this.getScoreboardName());
			}
		};
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(relPos));
		// face +Z (yaw 0, pitch 0)
		player.setYRot(0.0F);
		player.setXRot(0.0F);
		helper.getLevel().addNewPlayer(player);
		PLAYERS.add(player);
		return player;
	}

	private static void withNoneOut(GameTestHelper helper, Runnable test) {
		MinecraftServer server = helper.getLevel().getServer();
		Map<String, UUID> was = server.overworld().getAttached(SigilWreaths.OUT);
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

	private static ItemStack equipBonded(GameTestHelper helper, ServerPlayer player, SigilWreath wreath) {
		ItemStack stack = SigilWreaths.bring(helper.getLevel().getServer(), wreath);
		check(helper, !stack.isEmpty(), "expected %s to be available", wreath);
		Bonds.bond(player, stack);
		List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		worn.set(0, stack);
		Baubles.setWorn(player, worn);
		return Baubles.worn(player).get(0);
	}

	@GameTest
	public void shoulderBeamTogglesHurtsFoesSparesFriendsAndDrains(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerLevel level = helper.getLevel();
			MinecraftServer server = level.getServer();
			ServerPlayer player = someone(helper, new Vec3(4.0, 2.0, 2.0));
			ItemStack stack = equipBonded(helper, player, SigilWreath.HOPE);

			check(helper, SigilWreaths.moves(player).contains(WreathBeam.MOVE), "wreath_beam should be on the bar");

			Husk foe = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
			check(helper, foe != null, "husk created");
			foe.setPos(player.getX(), player.getY(), player.getZ() + 4.5);
			foe.removeFreeWill();
			level.addFreshEntity(foe);

			Wolf friend = EntityTypes.WOLF.create(level, EntitySpawnReason.COMMAND);
			check(helper, friend != null, "wolf created");
			friend.tame(player);
			friend.setPos(player.getX(), player.getY() + 0.5, player.getZ() + 2.5);
			friend.igniteForSeconds(5.0F);
			level.addFreshEntity(friend);

			float foeHp = foe.getHealth();
			float friendHp = friend.getHealth();
			int chargeBefore = SigilWreaths.charge(stack);

			check(helper, SigilWreaths.cast(player, WreathBeam.MOVE), "casting wreath_beam should start the beam");
			check(helper, WreathBeam.active(player) && WreathBeam.mergeMode(player) == 0, "beam should be active in plain mode");

			for (int i = 0; i < WreathBeam.HIT_EVERY; i++) {
				WreathBeam.tick(server);
			}
			check(helper, foe.getHealth() < foeHp, "beam should hurt foe in its path");
			check(helper, friend.getHealth() == friendHp, "beam should spare friendly wolf");
			check(helper, !friend.isOnFire(), "Azure Hope beam should extinguish burning ally");
			check(helper, SigilWreaths.charge(stack) < chargeBefore - WreathBeam.START_COST, "beam should drain charge over ticks");

			// toggle off
			check(helper, SigilWreaths.cast(player, WreathBeam.MOVE), "second cast should toggle off");
			check(helper, !WreathBeam.active(player), "beam should be inactive after toggle off");

			foe.discard();
			friend.discard();
		});
		done(helper);
	}

	@GameTest
	public void suitSneakMergeBoostsDamageAndDrain(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerLevel level = helper.getLevel();
			MinecraftServer server = level.getServer();
			ServerPlayer player = someone(helper, new Vec3(4.0, 2.0, 2.0));
			ItemStack stack = equipBonded(helper, player, SigilWreath.WRATH);

			Husk plainFoe = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
			check(helper, plainFoe != null, "plain husk created");
			plainFoe.setPos(player.getX(), player.getY(), player.getZ() + 4.5);
			plainFoe.removeFreeWill();
			level.addFreshEntity(plainFoe);

			float plainBefore = plainFoe.getHealth();
			check(helper, SigilWreaths.cast(player, WreathBeam.MOVE), "start plain beam");
			for (int i = 0; i < WreathBeam.HIT_EVERY; i++) {
				WreathBeam.tick(server);
			}
			float plainDealt = plainBefore - plainFoe.getHealth();
			check(helper, plainFoe.isOnFire(), "Crimson Wrath beam should ignite foe");
			WreathBeam.stop(player);
			plainFoe.discard();

			// now put up suit and sneak -> suit-merged beam
			WreathSuit.call(player, SigilWreath.WRATH);
			player.setShiftKeyDown(true);

			Husk mergedFoe = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
			check(helper, mergedFoe != null, "merged husk created");
			mergedFoe.setPos(player.getX(), player.getY(), player.getZ() + 4.5);
			mergedFoe.removeFreeWill();
			level.addFreshEntity(mergedFoe);

			float mergedBefore = mergedFoe.getHealth();
			int chargeBefore = SigilWreaths.charge(stack);
			check(helper, SigilWreaths.cast(player, WreathBeam.MOVE), "start merged beam");
			for (int i = 0; i < WreathBeam.HIT_EVERY; i++) {
				WreathBeam.tick(server);
			}
			float mergedDealt = mergedBefore - mergedFoe.getHealth();
			check(helper, WreathBeam.mergeMode(player) == 1, "sneaking with suit up should enter merge mode 1, got %s", WreathBeam.mergeMode(player));
			check(helper, mergedDealt > plainDealt, "suit-merged beam (%s) should deal more damage than plain (%s)", mergedDealt, plainDealt);
			check(helper, chargeBefore - SigilWreaths.charge(stack) > WreathBeam.START_COST + WreathBeam.DRAIN * 2,
				"suit-merged beam should drain extra charge");

			mergedFoe.discard();
		});
		done(helper);
	}

	@GameTest
	public void alliedBearersMergeBeamsAndEmptyStopsBeam(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerLevel level = helper.getLevel();
			MinecraftServer server = level.getServer();
			ServerPlayer a = someone(helper, new Vec3(3.0, 2.0, 2.0));
			ServerPlayer b = someone(helper, new Vec3(5.0, 2.0, 2.0));
			ItemStack stackA = equipBonded(helper, a, SigilWreath.RESOLVE);
			equipBonded(helper, b, SigilWreath.HOPE);

			// put both players on the same team so they count as allies
			Scoreboard board = server.getScoreboard();
			String teamName = "wreath_beam_" + UUID.randomUUID().toString().substring(0, 6);
			PlayerTeam team = board.addPlayerTeam(teamName);
			board.addPlayerToTeam(a.getScoreboardName(), team);
			board.addPlayerToTeam(b.getScoreboardName(), team);
			try {
				check(helper, SigilWreaths.cast(a, WreathBeam.MOVE), "a starts beam");
				check(helper, SigilWreaths.cast(b, WreathBeam.MOVE), "b starts beam");
				WreathBeam.tick(server);
				check(helper, WreathBeam.mergeMode(a) == 2 && WreathBeam.mergeMode(b) == 2,
					"allied bearers firing together should enter merge mode 2 (got %s and %s)", WreathBeam.mergeMode(a), WreathBeam.mergeMode(b));

				// drain a's wreath to near-empty and verify beam stops automatically
				SigilWreaths.addCharge(stackA, -(SigilWreaths.charge(stackA) - 1));
				WreathBeam.tick(server);
				WreathBeam.tick(server);
				check(helper, !WreathBeam.active(a), "beam should stop once charge reaches 0");
				check(helper, !SigilWreaths.cast(a, WreathBeam.MOVE), "beam should not restart when charge is too low");
			} finally {
				board.removePlayerTeam(team);
			}
		});
		done(helper);
	}
}
