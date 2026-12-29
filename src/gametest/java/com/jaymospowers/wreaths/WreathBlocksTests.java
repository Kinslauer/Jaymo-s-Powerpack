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
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Step 8: wreath beacons, Star-Iron Citadel Core, Solmeri Gilding and the Wayfarer's Conduit Staff.
 */
public final class WreathBlocksTests {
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
			player.discard();
			return true;
		});
		helper.succeed();
	}

	private static ServerPlayer someone(GameTestHelper helper, Vec3 relPos) {
		UUID id = UUID.randomUUID();
		ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "blk" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(relPos));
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
		check(helper, !stack.isEmpty(), "expected %s available", wreath);
		Bonds.bond(player, stack);
		List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		worn.set(0, stack);
		Baubles.setWorn(player, worn);
		return Baubles.worn(player).get(0);
	}

	@GameTest
	public void beaconRefillsMatchingWreathAndMercyRefillsAtAny(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerLevel level = helper.getLevel();
			BlockPos beaconPos = helper.absolutePos(new BlockPos(4, 2, 4));
			WreathBeaconBlock hopeBeacon = WreathBlocks.beacon(SigilWreath.HOPE);
			check(helper, hopeBeacon != null, "hope beacon registered");
			level.setBlock(beaconPos, hopeBeacon.defaultBlockState(), 3);
			try {
				ServerPlayer player = someone(helper, new Vec3(4.0, 2.0, 2.0));
				ItemStack hope = equipBonded(helper, player, SigilWreath.HOPE);
				SigilWreaths.addCharge(hope, -800);
				int before = SigilWreaths.charge(hope);
				WreathBlocks.recharge(player);
				check(helper, SigilWreaths.charge(hope) == before + WreathBlocks.BEACON_GAIN,
					"matching beacon should add %s charge, got %s -> %s", WreathBlocks.BEACON_GAIN, before, SigilWreaths.charge(hope));

				// non-matching wreath (Wrath) does not refill at a plain Hope beacon
				ItemStack wrath = equipBonded(helper, player, SigilWreath.WRATH);
				SigilWreaths.addCharge(wrath, -800);
				int wrathBefore = SigilWreaths.charge(wrath);
				WreathBlocks.recharge(player);
				check(helper, SigilWreaths.charge(wrath) == wrathBefore, "wrong colour beacon should not refill Wrath");

				// Indigo Mercy refills at any colour of wreath beacon
				ItemStack mercy = equipBonded(helper, player, SigilWreath.MERCY);
				SigilWreaths.addCharge(mercy, -800);
				int mercyBefore = SigilWreaths.charge(mercy);
				WreathBlocks.recharge(player);
				check(helper, SigilWreaths.charge(mercy) == mercyBefore + WreathBlocks.BEACON_GAIN,
					"Indigo Mercy should refill at any wreath beacon");
			} finally {
				level.setBlock(beaconPos, Blocks.AIR.defaultBlockState(), 3);
			}
		});
		done(helper);
	}

	@GameTest
	public void citadelCoreRefillsAnyWreathAndBoostsNearbyBeacons(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerLevel level = helper.getLevel();
			BlockPos corePos = helper.absolutePos(new BlockPos(4, 2, 4));
			BlockPos beaconPos = helper.absolutePos(new BlockPos(2, 2, 4));
			level.setBlock(corePos, WreathBlocks.CITADEL_CORE.defaultBlockState(), 3);
			level.setBlock(beaconPos, WreathBlocks.beacon(SigilWreath.WRATH).defaultBlockState(), 3);
			try {
				check(helper, WreathBlocks.coreNear(level, beaconPos), "beacon next to Citadel Core should be boosted");

				ServerPlayer player = someone(helper, new Vec3(4.0, 2.0, 2.0));
				ItemStack wrath = equipBonded(helper, player, SigilWreath.WRATH);
				SigilWreaths.addCharge(wrath, -900);
				int before = SigilWreaths.charge(wrath);
				WreathBlocks.recharge(player);
				// core + matching beacon = double gain
				check(helper, SigilWreaths.charge(wrath) == before + WreathBlocks.BEACON_GAIN * 2,
					"Citadel Core + matching beacon should double gain, got %s -> %s", before, SigilWreaths.charge(wrath));

				ItemStack eclipse = equipBonded(helper, player, SigilWreath.ECLIPSE);
				SigilWreaths.addCharge(eclipse, -900);
				int eBefore = SigilWreaths.charge(eclipse);
				WreathBlocks.recharge(player);
				check(helper, SigilWreaths.charge(eclipse) == eBefore + WreathBlocks.BEACON_GAIN,
					"Citadel Core should refill any wreath");
			} finally {
				level.setBlock(corePos, Blocks.AIR.defaultBlockState(), 3);
				level.setBlock(beaconPos, Blocks.AIR.defaultBlockState(), 3);
			}
		});
		done(helper);
	}

	@GameTest
	public void wayfarerStaffUsesPowersDrawsHalfFromMercyAndRefills(GameTestHelper helper) {
		withNoneOut(helper, () -> {
			ServerLevel level = helper.getLevel();
			ServerPlayer player = someone(helper, new Vec3(4.0, 2.0, 1.5));
			ItemStack staff = new ItemStack(WreathBlocks.WAYFARER_STAFF);
			player.setItemInHand(InteractionHand.MAIN_HAND, staff);

			// Solace (Sneak + Use)
			player.setHealth(8.0F);
			player.setShiftKeyDown(true);
			InteractionResult solaceRes = staff.getItem().use(level, player, InteractionHand.MAIN_HAND);
			check(helper, solaceRes == InteractionResult.SUCCESS && player.getHealth() > 8.0F, "staff Solace should heal");
			check(helper, WayfarerStaffItem.charge(staff) == WayfarerStaffItem.CAPACITY - WayfarerStaffItem.SOLACE_COST,
				"staff Solace should spend %s charge", WayfarerStaffItem.SOLACE_COST);

			// Blink (plain Use)
			player.setShiftKeyDown(false);
			player.getCooldowns().removeCooldown(staff.getItem().builtInRegistryHolder().key().identifier());
			double zBefore = player.getZ();
			InteractionResult blinkRes = staff.getItem().use(level, player, InteractionHand.MAIN_HAND);
			check(helper, blinkRes == InteractionResult.SUCCESS && player.getZ() > zBefore + 1.0, "staff Blink should move forward");

			// Exchange (use on living entity)
			player.setPos(helper.absoluteVec(new Vec3(4.0, 2.0, 1.5)));
			player.getCooldowns().removeCooldown(staff.getItem().builtInRegistryHolder().key().identifier());
			Husk foe = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
			check(helper, foe != null, "husk created");
			Vec3 foePos = helper.absoluteVec(new Vec3(4.0, 2.0, 5.5));
			foe.setPos(foePos);
			foe.removeFreeWill();
			level.addFreshEntity(foe);
			InteractionResult exRes = staff.getItem().interactLivingEntity(staff, player, foe, InteractionHand.MAIN_HAND);
			check(helper, exRes == InteractionResult.SUCCESS && player.position().distanceTo(foePos) < 0.5, "staff Exchange should swap positions");
			foe.discard();

			// Wearing Indigo Mercy: draws half cost from Mercy wreath instead of staff
			ItemStack mercy = equipBonded(helper, player, SigilWreath.MERCY);
			int staffChargeBefore = WayfarerStaffItem.charge(staff);
			int mercyChargeBefore = SigilWreaths.charge(mercy);
			player.setHealth(8.0F);
			player.setShiftKeyDown(true);
			player.getCooldowns().removeCooldown(staff.getItem().builtInRegistryHolder().key().identifier());
			check(helper, staff.getItem().use(level, player, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS, "staff Solace with Mercy");
			check(helper, WayfarerStaffItem.charge(staff) == staffChargeBefore, "staff should not spend its own charge while Mercy has charge");
			check(helper, SigilWreaths.charge(mercy) == mercyChargeBefore - WayfarerStaffItem.SOLACE_COST / 2,
				"Mercy should pay half cost (%s)", WayfarerStaffItem.SOLACE_COST / 2);

			// Refill at a wreath beacon
			BlockPos beaconPos = helper.absolutePos(new BlockPos(4, 2, 4));
			level.setBlock(beaconPos, WreathBlocks.beacon(SigilWreath.MERCY).defaultBlockState(), 3);
			try {
				WreathBlocks.recharge(player);
				check(helper, WayfarerStaffItem.charge(staff) > staffChargeBefore, "staff should refill near a wreath beacon");
			} finally {
				level.setBlock(beaconPos, Blocks.AIR.defaultBlockState(), 3);
			}
		});
		done(helper);
	}
}
