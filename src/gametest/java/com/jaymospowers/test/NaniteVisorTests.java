package com.jaymospowers.test;

import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.gadget.Gadgets;
import com.jaymospowers.power.nanite.gadget.Recall;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.server.HomeServer;
import com.jaymospowers.power.nanite.server.ThreatServer;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

/** Game tests for what the world tells a nanite suit's visor: who's after you, and where home is (what it draws needs a real window). */
public final class NaniteVisorTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer host(final GameTestHelper helper, final boolean suited) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "visor" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 1, 3)));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN).withSuited(suited));
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		return player;
	}

	@GameTest
	public void theVisorIsToldOnlyWhosAfterYou(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, true);
		final Mob near = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 5));
		final Mob far = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(7, 1, 7));
		final Mob idle = helper.spawnWithNoFreeWill(EntityTypes.SKELETON, new BlockPos(1, 1, 1));
		near.setTarget(player);
		far.setTarget(player);
		final List<Integer> after = ThreatServer.after(player);
		check(helper, after.equals(List.of(near.getId(), far.getId())), "the two after you, nearest first: %s", after);
		check(helper, !after.contains(idle.getId()), "not the one minding its own business");
		NanoAttachments.set(player, NanoAttachments.get(player).withSuited(false));
		check(helper, ThreatServer.after(player).isEmpty(), "and nothing without the suit");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void aScanPointsHome(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, false);
		NanoPayloads.Home home = HomeServer.home(player);
		check(helper, home != null && home.kind() == HomeServer.SPAWN, "no bed: the world's spawn: %s", home);
		final BlockPos bed = helper.absolutePos(new BlockPos(5, 1, 5));
		player.setRespawnPosition(new ServerPlayer.RespawnConfig(LevelData.RespawnData.of(helper.getLevel().dimension(), bed, 0.0F, 0.0F), true), false);
		home = HomeServer.home(player);
		check(helper, home != null && home.kind() == HomeServer.BED && home.pos().equals(bed), "a bed: that one: %s", home);
		final BlockPos hub = helper.absolutePos(new BlockPos(2, 1, 6));
		final ItemStack vial = new ItemStack(Gadgets.RECALL_VIAL);
		vial.set(Recall.HUB, GlobalPos.of(helper.getLevel().dimension(), hub));
		player.getInventory().add(vial);
		home = HomeServer.home(player);
		check(helper, home != null && home.kind() == HomeServer.HUB && home.pos().equals(hub), "a Recall Vial you carry, before the bed: %s", home);
		player.discard();
		helper.succeed();
	}
}
