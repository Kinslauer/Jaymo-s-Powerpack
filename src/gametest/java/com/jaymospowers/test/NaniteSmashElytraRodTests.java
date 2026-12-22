package com.jaymospowers.test;

import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.Inside;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.KineticRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.server.ElytraServer;
import com.jaymospowers.power.nanite.server.InsideHand;
import com.jaymospowers.power.nanite.server.InsideServer;
import com.jaymospowers.power.nanite.server.LightningRodServer;
import com.jaymospowers.power.nanite.server.MaceSmash;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for what a mace, an elytra and a lightning rod do from inside your nanites. */
public final class NaniteSmashElytraRodTests {
	private static final net.minecraft.world.item.Item ROD = Items.LIGHTNING_ROD.asList().getFirst();

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void absorb(final ServerPlayer player) {
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
	}

	/** A player in survival with every nanite power, standing here (they don't tick by themselves). */
	private static ServerPlayer host(final GameTestHelper helper, final BlockPos at) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "smash" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		absorb(player);
		return player;
	}

	private static void takeIn(final ServerPlayer player, final ItemStack stack) {
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		InsideServer.takeIn(player);
	}

	/** Stone below, a layer of dirt on it, and a chest on the dirt at one side. */
	private static void ground(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
				helper.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
			}
		}
		helper.setBlock(new BlockPos(4, 2, 3), Blocks.CHEST);
	}

	private static int dirt(final GameTestHelper helper) {
		int count = 0;
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				count += helper.getBlockState(new BlockPos(x, 1, z)).is(Blocks.DIRT) ? 1 : 0;
			}
		}
		return count;
	}

	@GameTest
	public void maceInsideSmashesAndLeavesACrater(final GameTestHelper helper) {
		ground(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 2, 3));
		takeIn(player, new ItemStack(Items.MACE));
		player.setAttached(CombatStance.MODE, true); // (mid-fight: combat mode stops hands digging, not this)
		player.setShiftKeyDown(true);
		final LivingEntity husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 2, 5));
		final LivingEntity villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(2, 2, 3));
		final float whole = villager.getHealth();
		final float fell = husk.getHealth();
		check(helper, NanoServer.onLanding(player, 20.0) || EnergyRules.fair(player), "No superhero landing");
		check(helper, husk.getHealth() < fell || !husk.isAlive(), "The smash didn't hurt the husk");
		check(helper, villager.getHealth() == whole && villager.getDeltaMovement().horizontalDistance() < 0.05, "The smash hit a villager");
		check(helper, Inside.of(player).get(InsideKind.MACE).getDamageValue() == 1, "The mace inside didn't wear");
		check(helper, dirt(helper) < 60, "No crater: %s dirt left", dirt(helper));
		check(helper, helper.getBlockState(new BlockPos(4, 2, 3)).is(Blocks.CHEST) && helper.getBlockState(new BlockPos(4, 1, 3)).is(Blocks.DIRT),
			"The chest or the ground under it went");
		check(helper, helper.getBlockState(new BlockPos(3, 0, 3)).is(Blocks.STONE), "The stone gave");
		helper.succeed();
	}

	@GameTest
	public void landingIsPaidForInEnergyNotHealth(final GameTestHelper helper) {
		ground(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 2, 3));
		player.setShiftKeyDown(true);
		final float[] fell = {0.0F};
		final java.util.concurrent.atomic.AtomicBoolean asked = new java.util.concurrent.atomic.AtomicBoolean();
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity == player) {
				fell[0] += amount;
				asked.set(true);
			}
			return true;
		});
		player.causeFallDamage(24.0, 1.0F, player.damageSources().fall());
		check(helper, NanoAttachments.energy(player) < EnergyRules.MAX, "No energy spent, hurt %s, max health %s", fell[0], player.getMaxHealth());
		check(helper, !asked.get(), "It still hurt for %s with %s energy left", fell[0], NanoAttachments.energy(player));
		helper.succeed();
	}

	@GameTest
	public void maceDamageIsTheGamesOwn(final GameTestHelper helper) {
		final ItemStack mace = new ItemStack(Items.MACE);
		// 6 (a fist's 1 and the mace's 5), then 4 a block for 3 blocks, 2 for the next 5, 1 after
		check(helper, Math.abs(MaceSmash.damage(mace, 10.0, 0, 1.0) - 30.0F) < 0.01F, "10 blocks: %s", MaceSmash.damage(mace, 10.0, 0, 1.0));
		check(helper, Math.abs(MaceSmash.damage(mace, 2.0, 0, 1.0) - 14.0F) < 0.01F, "2 blocks: %s", MaceSmash.damage(mace, 2.0, 0, 1.0));
		check(helper, Math.abs(MaceSmash.damage(mace, 10.0, 5, 1.0) - 55.0F) < 0.01F, "Density V: %s", MaceSmash.damage(mace, 10.0, 5, 1.0));
		helper.succeed();
	}

	@GameTest
	public void landingWithoutAMaceLeavesTheGround(final GameTestHelper helper) {
		ground(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 2, 3));
		player.setShiftKeyDown(true);
		final LivingEntity villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(2, 2, 3));
		NanoServer.onLanding(player, 20.0);
		check(helper, dirt(helper) == 64, "The ground gave with no mace inside");
		check(helper, villager.getDeltaMovement().horizontalDistance() < 0.05, "The landing threw a villager");
		helper.succeed();
	}

	@GameTest
	public void elytraInsideFliesBoostsAndWears(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, new BlockPos(3, 3, 7));
		player.setOnGround(false);
		check(helper, !FormRules.canNanoGlide(player), "The plain glider opened with no fall");
		takeIn(player, new ItemStack(Items.ELYTRA));
		check(helper, !FormRules.elytraInside(player).isEmpty(), "No elytra inside");
		check(helper, FormRules.canNanoGlide(player), "The elytra inside doesn't open in the air");
		check(helper, player.tryToStartFallFlying(), "A jump press in the air doesn't open it");
		player.stopFallFlying();
		InsideHand.form(player, InsideKind.ELYTRA);
		check(helper, player.getMainHandItem().isEmpty(), "The elytra formed in the hand");
		check(helper, !FormRules.elytraBoostable(player), "Boostable before gliding");
		NanoAttachments.set(player, NanoAttachments.get(player).withForm(NanoForm.GLIDER));
		player.startFallFlying();
		player.setDeltaMovement(0.0, 0.0, 0.5);
		check(helper, FormRules.elytraBoostable(player), "Not boostable while gliding");
		final LivingEntity husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 3, 2));
		husk.setNoGravity(true);
		final LivingEntity villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(2, 3, 2));
		villager.setNoGravity(true);
		final float before = husk.getHealth();
		final float whole = villager.getHealth();
		ElytraServer.boost(player);
		check(helper, NanoAttachments.energy(player) < EnergyRules.MAX, "The boost was free");
		check(helper, !helper.getLevel().getEntitiesOfClass(FireworkRocketEntity.class, player.getBoundingBox().inflate(3.0)).isEmpty(), "No push");
		// worn a point a second
		for (int tick = 0; tick < 20; tick++) {
			setFlown(helper, player, tick);
			ElytraServer.wear(player);
		}
		check(helper, Inside.of(player).get(InsideKind.ELYTRA).getDamageValue() == 1, "Wear: %s", Inside.of(player).get(InsideKind.ELYTRA).getDamageValue());
		final ItemStack last = new ItemStack(Items.ELYTRA);
		last.setDamageValue(last.getMaxDamage() - 1);
		Inside.set(player, Inside.of(player).with(InsideKind.ELYTRA, last));
		check(helper, FormRules.elytraInside(player).isEmpty() && !FormRules.elytraBoostable(player), "A worn out elytra still flies");
		helper.runAfterDelay(ElytraServer.BURST_AFTER + 3, () -> {
			check(helper, husk.getHealth() < before, "The burst didn't hurt the husk behind");
			check(helper, villager.getHealth() == whole, "The burst hurt a villager");
			helper.succeed();
		});
	}

	/** Sets how long they've been gliding (a FakePlayer doesn't tick). */
	private static void setFlown(final GameTestHelper helper, final ServerPlayer player, final int ticks) {
		try {
			final java.lang.reflect.Field field = LivingEntity.class.getDeclaredField("fallFlyTicks");
			field.setAccessible(true);
			field.setInt(player, ticks);
		} catch (ReflectiveOperationException e) {
			throw helper.assertionException("No fallFlyTicks: %s", e);
		}
	}

	@GameTest(skyAccess = true)
	public void lightningRodInsideGroundsAndOvercharges(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		takeIn(player, new ItemStack(ROD, 3));
		check(helper, player.getMainHandItem().getCount() == 2 && LightningRodServer.hasRod(player), "One rod should go in, two stay");
		final LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(helper.getLevel(), EntitySpawnReason.TRIGGERED);
		check(helper, bolt != null, "No bolt");
		final float health = player.getHealth();
		player.thunderHit(helper.getLevel(), bolt);
		check(helper, player.getHealth() == health && !player.isOnFire(), "The strike hurt");
		check(helper, NanoAttachments.overcharged(player), "Not overcharged");
		final float most = EnergyRules.max(player);
		check(helper, Math.abs(NanoAttachments.energy(player) - most - 50.0F) < 0.01F, "Energy %s of %s", NanoAttachments.energy(player), most);
		check(helper, NanoAttachments.charge(player) == KineticRules.MAX, "The kinetic charge didn't fill");
		// Channeling calls every bolt down with no storm (taken away again at once: they'd set the other tests alight)
		player.setAttached(NanoAttachments.SUIT_ENCHANTS, channeling(player));
		NanoServer.act(player, NanoPayloads.Action.KINETIC_KEY);
		final List<LightningBolt> bolts = helper.getLevel().getEntitiesOfClass(LightningBolt.class, player.getBoundingBox().inflate(40.0, 300.0, 40.0),
			each -> each.getCause() == player);
		bolts.forEach(LightningBolt::discard);
		check(helper, !bolts.isEmpty(), "No bolts from an overcharged blast");
		for (int tick = 0; tick < 300; tick++) {
			LightningRodServer.drain(player);
		}
		check(helper, Math.abs(NanoAttachments.energy(player) - most - 25.0F) < 0.1F, "Half way: %s", NanoAttachments.energy(player));
		for (int tick = 0; tick < 302; tick++) {
			LightningRodServer.drain(player);
		}
		check(helper, !NanoAttachments.overcharged(player) && Math.abs(NanoAttachments.energy(player) - most) < 0.1F, "Still overcharged after 30 seconds");
		// no rod: a strike is a strike
		Inside.set(player, Inside.of(player).with(InsideKind.LIGHTNING_ROD, ItemStack.EMPTY));
		check(helper, !LightningRodServer.grounds(player), "Grounded with no rod");
		helper.succeed();
	}

	private static net.minecraft.world.item.enchantment.ItemEnchantments channeling(final ServerPlayer player) {
		final net.minecraft.world.item.enchantment.ItemEnchantments.Mutable all =
			new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
		all.set(player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.CHANNELING), 1);
		return all.toImmutable();
	}

	@GameTest(skyAccess = true)
	public void stormLightningIsDrawnToTheRod(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 1, 3)));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		absorb(player);
		final BlockPos near = player.blockPosition().offset(3, 0, 0);
		final BlockPos far = player.blockPosition().offset(4000, 0, 0);
		check(helper, LightningRodServer.host(helper.getLevel(), near) == null, "Drawn with no rod inside");
		Inside.set(player, Inside.of(player).with(InsideKind.LIGHTNING_ROD, new ItemStack(ROD)));
		check(helper, player.blockPosition().equals(LightningRodServer.host(helper.getLevel(), near)), "Not drawn to the rod");
		check(helper, LightningRodServer.host(helper.getLevel(), far) == null, "Drawn from too far");
		final NanoState state = NanoAttachments.get(player);
		NanoAttachments.set(player, state.withFeatures(NanoFeatures.ALL & ~NanoFeatures.LIGHTNING));
		check(helper, LightningRodServer.host(helper.getLevel(), near) == null && LightningRodServer.grounds(player), "Switched off, it should only ground");
		player.discard();
		helper.succeed();
	}
}
