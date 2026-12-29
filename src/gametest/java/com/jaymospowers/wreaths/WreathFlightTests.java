package com.jaymospowers.wreaths;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.power.zfighter.SpaceFlight;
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
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Step 5: sigil wreath flight, gears (top gears only in deep space), sonic boom, hero landing, craters and space breath.
 */
public final class WreathFlightTests {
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
			WreathFlight.stop(player);
			player.discard();
			return true;
		});
		helper.succeed();
	}

	private static ServerPlayer someone(GameTestHelper helper) {
		UUID id = UUID.randomUUID();
		ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "fly" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(4.0, 2.0, 4.0)));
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
	public void flightNeedsWorkingWreathAndClampsGears(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerPlayer player = someone(helper);
			WreathFlight.handleFly(player, 1, true);
			check(helper, !WreathFlight.flying(player), "should not fly without a wreath");

			equipBonded(helper, player, SigilWreath.HOPE);
			WreathFlight.handleFly(player, 2, true);
			check(helper, WreathFlight.flying(player) && WreathFlight.cruising(player) && WreathFlight.gear(player) == 2,
				"expected gear 2 cruise, got %s", WreathFlight.gear(player));

			// top gears (4-5) are deep-space only; asking for 5 in the overworld clamps to GROUND_MAX_GEAR (3)
			WreathFlight.handleFly(player, WreathFlight.SPACE_MAX_GEAR, true);
			check(helper, WreathFlight.gear(player) == WreathFlight.GROUND_MAX_GEAR,
				"expected overworld gear clamped to %s, got %s", WreathFlight.GROUND_MAX_GEAR, WreathFlight.gear(player));

			WreathFlight.handleFly(player, -1, false);
			check(helper, !WreathFlight.flying(player), "expected flight to stop on gear -1");
		});
		done(helper);
	}

	@GameTest
	public void flightCancelsFallDamageAndStopsWhenEmpty(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerPlayer player = someone(helper);
			ItemStack stack = equipBonded(helper, player, SigilWreath.RESOLVE);
			WreathFlight.handleFly(player, 1, true);

			float before = player.getHealth();
			player.hurtServer(helper.getLevel(), player.damageSources().fall(), 12.0F);
			check(helper, player.getHealth() == before, "fall damage should be cancelled while wreath-flying");

			// drain to 0 and tick: flight must stop
			SigilWreaths.addCharge(stack, -SigilWreaths.CAPACITY);
			WreathFlight.tick(player);
			check(helper, !WreathFlight.flying(player), "flight should end when wreath charge is empty");
		});
		done(helper);
	}

	@GameTest
	public void sonicBoomRequiresMachGearAndRespectsCooldown(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerPlayer player = someone(helper);
			equipBonded(helper, player, SigilWreath.MERCY);

			WreathFlight.handleFly(player, 2, true);
			check(helper, !WreathFlight.handleBoom(player), "gear 2 should not trigger sonic boom");

			WreathFlight.handleFly(player, WreathFlight.GROUND_MAX_GEAR, true);
			check(helper, WreathFlight.handleBoom(player), "gear 3 cruising in atmosphere should trigger sonic boom");
			check(helper, !WreathFlight.handleBoom(player), "sonic boom should respect cooldown");
		});
		done(helper);
	}

	@GameTest
	public void heroLandingHitsFoesSparesFriendsAndGuardsFall(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerPlayer player = someone(helper);
			ItemStack stack = equipBonded(helper, player, SigilWreath.HOPE);
			ServerLevel level = helper.getLevel();
			Vec3 at = player.position();

			Husk foe = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
			check(helper, foe != null, "husk created");
			foe.setPos(at.x + 2.5, at.y, at.z);
			level.addFreshEntity(foe);

			Wolf friend = EntityTypes.WOLF.create(level, EntitySpawnReason.COMMAND);
			check(helper, friend != null, "wolf created");
			friend.tame(player);
			friend.setPos(at.x - 2.5, at.y, at.z);
			level.addFreshEntity(friend);

			float foeHealth = foe.getHealth();
			float friendHealth = friend.getHealth();
			int chargeBefore = SigilWreaths.charge(stack);

			WreathFlight.handleFly(player, 2, true);
			boolean hit = WreathFlight.handleImpact(player, 2.0F, at);
			check(helper, hit, "hero landing should fire at 2.0 b/t");
			check(helper, !WreathFlight.flying(player), "flight should end on hero landing");
			check(helper, SigilWreaths.charge(stack) < chargeBefore, "hero landing should spend wreath charge");
			check(helper, foe.getHealth() < foeHealth, "hero landing should hurt nearby foe");
			check(helper, foe.getDeltaMovement().lengthSqr() > 0.01, "hero landing should knock back nearby foe");
			check(helper, friend.getHealth() == friendHealth, "hero landing should spare friendly pet");

			float playerHealth = player.getHealth();
			player.hurtServer(level, player.damageSources().fall(), 12.0F);
			check(helper, player.getHealth() == playerHealth, "fall damage should stay guarded right after hero landing");

			foe.discard();
			friend.discard();
		});
		done(helper);
	}

	@GameTest
	public void fullSpeedCrashSpendsCraterCostAndBreathesInSpace(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerPlayer player = someone(helper);
			ItemStack stack = equipBonded(helper, player, SigilWreath.WRATH);
			check(helper, SigilWreaths.breathesInSpace(player), "charged wreath should provide space breath");

			// lay a small stone patch under the player and crash at full gear 3 speed
			BlockPos under = player.blockPosition().below();
			helper.getLevel().setBlock(under, Blocks.STONE.defaultBlockState(), 3);
			int chargeBefore = SigilWreaths.charge(stack);
			WreathFlight.handleFly(player, WreathFlight.GROUND_MAX_GEAR, true);
			boolean hit = WreathFlight.handleImpact(player, 3.8F, player.position());
			check(helper, hit, "full-speed crash should fire");
			int spent = chargeBefore - SigilWreaths.charge(stack);
			check(helper, spent >= WreathFlight.CRATER_COST - 2, "full-speed crash should spend crater cost, spent %s", spent);

			// empty wreath provides no space breath in survival
			SigilWreaths.addCharge(stack, -SigilWreaths.CAPACITY);
			check(helper, !SigilWreaths.breathesInSpace(player), "empty wreath should not provide space breath");

			// deep space maxGear check if dimension exists
			ServerLevel space = helper.getLevel().getServer().getLevel(SpaceFlight.DEEP_SPACE);
			if (space != null) {
				check(helper, WreathFlight.SPACE_MAX_GEAR > WreathFlight.GROUND_MAX_GEAR, "deep space allows higher gears");
			}
		});
		done(helper);
	}
}
