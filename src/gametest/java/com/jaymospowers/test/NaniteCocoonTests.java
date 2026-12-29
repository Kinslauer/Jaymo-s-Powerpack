package com.jaymospowers.test;

import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.PlayerCorpses;
import com.jaymospowers.power.nanite.block.NaniteCocoonBlockEntity;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.Friendly;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SwarmShotRules;
import com.jaymospowers.power.nanite.server.CocoonServer;
import com.jaymospowers.power.nanite.server.SwarmShotServer;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Game tests for the swarm shot (who it stings, what it brings back) and the cocoon a dead player's nanites close round their things. */
public final class NaniteCocoonTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void absorb(final ServerPlayer player) {
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
	}

	/** A player in survival with every nanite power, standing here (what's sent to them goes nowhere, and they don't tick by themselves). */
	private static ServerPlayer host(final GameTestHelper helper, final BlockPos at) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "cocoon" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		absorb(player);
		return player;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static void carry(final ServerPlayer player) {
		player.getInventory().setItem(0, new ItemStack(Items.NETHERITE_SWORD));
		player.getInventory().setItem(9, new ItemStack(Items.BREAD, 12));
		player.getInventory().setItem(38, new ItemStack(Items.IRON_CHESTPLATE));
	}

	/** They die as anyone does, and their body appears (what the game does on their first tick of lying dead). */
	private static void die(final ServerPlayer player) {
		player.setHealth(0.0F);
		player.die(player.damageSources().generic());
		PlayerCorpses.spawn(player);
	}

	private static List<GlobalPos> cocoons(final ServerPlayer player) {
		return CocoonServer.of(player.level().getServer(), player.getUUID());
	}

	private static NaniteCocoonBlockEntity cocoon(final GameTestHelper helper, final BlockPos pos) {
		return helper.getLevel().getBlockEntity(pos) instanceof NaniteCocoonBlockEntity cocoon ? cocoon : null;
	}

	@GameTest
	public void dyingLeavesACocoonAndABareBody(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		carry(player);
		die(player);
		check(helper, cocoons(player).size() == 1, "one cocoon: %s", cocoons(player).size());
		final BlockPos pos = cocoons(player).getFirst().pos();
		check(helper, pos.distSqr(player.blockPosition()) <= 27.0 && helper.getLevel().getBlockState(pos).is(NanoBlocks.NANITE_COCOON), "where they died");
		check(helper, cocoon(helper, pos).stacks() == 3, "all three things in it: %s", cocoon(helper, pos).stacks());
		final List<CorpseEntity> bodies = helper.getLevel().getEntitiesOfClass(CorpseEntity.class, player.getBoundingBox().inflate(3.0),
			body -> body.owner().filter(player.getUUID()::equals).isPresent());
		check(helper, bodies.size() == 1 && ((PlayerCorpses.Holder) player).jaymoskitchen$hotbar().isEmpty(), "and a bare body beside it");
		check(helper, EnergyRules.max(player) == EnergyRules.MAX - EnergyRules.COCOON, "it holds some of their energy: %s", EnergyRules.max(player));
		// (back alive) their own: one touch gives it all back
		player.setHealth(20.0F);
		CocoonServer.use(helper.getLevel(), pos, player);
		check(helper, player.getInventory().countItem(Items.BREAD) == 12 && player.getInventory().countItem(Items.NETHERITE_SWORD) == 1
			&& player.getInventory().countItem(Items.IRON_CHESTPLATE) == 1, "everything back");
		check(helper, helper.getLevel().getBlockState(pos).isAir() && cocoons(player).isEmpty() && EnergyRules.max(player) == EnergyRules.MAX, "the cocoon's gone");
		helper.succeed();
	}

	@GameTest
	public void aThirdDeathLeavesItOnTheBody(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		for (int i = 0; i < 2; i++) {
			carry(player);
			die(player);
			player.setHealth(20.0F);
		}
		check(helper, cocoons(player).size() == CocoonServer.MOST, "two out: %s", cocoons(player).size());
		carry(player);
		player.setHealth(0.0F);
		player.die(player.damageSources().generic());
		CocoonServer.body(player);
		check(helper, cocoons(player).size() == CocoonServer.MOST && ((PlayerCorpses.Holder) player).jaymoskitchen$hotbar().stream().anyMatch(s -> s.is(Items.BREAD)),
			"the third time the things stay for the body");
		helper.succeed();
	}

	@GameTest
	public void withoutThePowerNothingChanges(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		NanoAttachments.set(player, NanoAttachments.get(player).withFeatures(NanoFeatures.ALL & ~NanoFeatures.COCOON));
		carry(player);
		die(player);
		check(helper, cocoons(player).isEmpty(), "switched off: no cocoon");
		helper.succeed();
	}

	@GameTest
	public void inLavaItFormsOnTheBank(final GameTestHelper helper) {
		floor(helper);
		for (int x = 2; x <= 5; x++) {
			for (int z = 2; z <= 5; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.LAVA);
			}
		}
		for (int i = 1; i <= 6; i++) {
			for (int j : new int[] {1, 6}) {
				helper.setBlock(new BlockPos(i, 1, j), Blocks.STONE);
				helper.setBlock(new BlockPos(j, 1, i), Blocks.STONE);
			}
		}
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		carry(player);
		die(player);
		check(helper, cocoons(player).size() == 1, "it formed");
		final BlockPos pos = cocoons(player).getFirst().pos();
		check(helper, helper.getLevel().getBlockState(pos.below()).is(Blocks.STONE) && helper.getLevel().getFluidState(pos).isEmpty(), "on stone, out of the lava: %s",
			helper.relativePos(pos).toShortString());
		helper.succeed();
	}

	@GameTest(maxTicks = 420)
	public void aStrangerHasToCutItOpen(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		carry(player);
		die(player);
		final BlockPos pos = cocoons(player).getFirst().pos();
		final ServerPlayer stranger = host(helper, new BlockPos(5, 1, 3));
		stranger.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
		final int[] ticks = new int[1];
		helper.onEachTick(() -> {
			if (++ticks[0] % 4 == 0 && cocoon(helper, pos) != null) {
				CocoonServer.use(helper.getLevel(), pos, stranger); // (the use button held)
			}
		});
		helper.runAfterDelay(200, () -> check(helper, cocoon(helper, pos) != null && cocoon(helper, pos).cut() > 300 && cocoon(helper, pos).cut() < CocoonServer.CUT_TICKS,
			"with a blade, ten seconds in: well on the way, not through"));
		helper.runAfterDelay(330, () -> {
			check(helper, cocoon(helper, pos) == null && cocoons(player).isEmpty(), "through it after fifteen");
			final List<ItemEntity> out = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3.0));
			check(helper, out.stream().anyMatch(i -> i.getItem().is(Items.NETHERITE_SWORD)) && out.stream().anyMatch(i -> i.getItem().is(Items.BREAD)), "and it spills");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 160)
	public void aSwarmShotStingsAndBringsThingsBack(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Vec3 feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1)));
		player.snapTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
		absorb(player);
		final Mob cow = (Mob) helper.spawn(EntityTypes.COW, new BlockPos(6, 1, 6));
		cow.setNoAi(true);
		final ItemEntity lying = new ItemEntity(helper.getLevel(), cow.getX() + 0.9, cow.getY() + 0.1, cow.getZ(), new ItemStack(Items.DIAMOND, 3));
		lying.setNoPickUpDelay();
		lying.setDeltaMovement(Vec3.ZERO);
		helper.getLevel().addFreshEntity(lying);
		player.lookAt(EntityAnchorArgument.Anchor.EYES, cow.getBoundingBox().getCenter());
		final float before = cow.getHealth();
		SwarmShotServer.throwAt(player, cow.getId());
		check(helper, SwarmShotServer.out(player) == 1, "one swarm out");
		helper.succeedWhen(() -> {
			check(helper, SwarmShotServer.out(player) == 0, "back: %s", SwarmShotServer.describe());
			final float lost = before - cow.getHealth();
			check(helper, lost > 3.5F && lost < 4.5F, "four stings of half a heart: %s", lost);
			check(helper, lying.isRemoved() && (player.getInventory().countItem(Items.DIAMOND) > 0 || helper.getLevel().getEntitiesOfClass(ItemEntity.class,
				player.getBoundingBox().inflate(1.5), i -> i.getItem().is(Items.DIAMOND)).size() == 1), "and the diamonds came back with it");
			player.discard();
		});
	}

	@GameTest
	public void theSwarmLeavesTownsfolkAloneUnlessTheyFightYou(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(1, 1, 1));
		final LivingEntity villager = helper.spawn(EntityTypes.VILLAGER, new BlockPos(6, 1, 6));
		((Mob) villager).setNoAi(true);
		check(helper, Friendly.spared(villager, player) && !SwarmShotRules.stings(villager, player), "a villager minding their own business is left alone");
		player.setLastHurtByMob(villager);
		check(helper, !Friendly.spared(villager, player) && SwarmShotRules.picks(villager, player, false), "one who's hit you isn't");
		final LivingEntity zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(6, 1, 2));
		((Mob) zombie).setNoAi(true);
		final LivingEntity cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 6));
		((Mob) cow).setNoAi(true);
		check(helper, SwarmShotRules.picks(zombie, player, false) && !SwarmShotRules.picks(cow, player, false) && SwarmShotRules.stings(cow, player),
			"it goes for monsters by itself, for an animal only when you aim at it");
		helper.succeed();
	}
}
