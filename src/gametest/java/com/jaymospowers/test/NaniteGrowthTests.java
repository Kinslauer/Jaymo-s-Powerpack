package com.jaymospowers.test;

import com.jaymospowers.power.nanite.chamber.Chambers;
import com.jaymospowers.power.nanite.chamber.NaniteChamber;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import com.jaymospowers.power.nanite.form.Upgrades;
import com.jaymospowers.power.nanite.form.Upgrades.Track;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.net.NanoPayloads.Action;
import com.jaymospowers.power.nanite.server.NanoPunch;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.power.nanite.server.ShotEnchants;
import com.jaymospowers.power.nanite.server.SuitEnchanting;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for what nanites grow by being fed ({@link Upgrades}), and the bow's enchantments and Mending in the suit. */
public final class NaniteGrowthTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static NanoState nanites() {
		return NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN);
	}

	/** A player in survival who can be told things (what's sent to them goes nowhere). */
	private static ServerPlayer survivor(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "swarm" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	/** The same, with nanites in them. */
	private static ServerPlayer host(final GameTestHelper helper) {
		final ServerPlayer player = survivor(helper);
		NanoAttachments.set(player, nanites());
		return player;
	}

	private static int level(final ServerPlayer player, final Track track) {
		return Upgrades.level(Upgrades.of(player), track);
	}

	private static void enchant(final ServerPlayer player, final Object... pairs) {
		final var all = new ItemEnchantments.Mutable(SuitEnchants.of(player));
		for (int i = 0; i < pairs.length; i += 2) {
			@SuppressWarnings("unchecked")
			final ResourceKey<Enchantment> key = (ResourceKey<Enchantment>) pairs[i];
			all.set(player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key), (Integer) pairs[i + 1]);
		}
		SuitEnchants.set(player, all.toImmutable());
	}

	private static boolean near(final double a, final double b) {
		return Math.abs(a - b) < 1.0E-3;
	}

	@GameTest
	public void nanitesGrowByWhatTheyreFed(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		check(helper, EnergyRules.max(player) == 100.0F && near(EnergyRules.perDamage(player), 0.5) && near(EnergyRules.boostShare(player), 1.0),
			"nothing grown: as they were");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, 7));
		NanoServer.act(player, Action.FEED);
		check(helper, level(player, Track.CAPACITY) == 1 && player.getMainHandItem().getCount() == 5, "2 diamonds for Capacity I");
		NanoServer.act(player, Action.FEED);
		check(helper, level(player, Track.CAPACITY) == 2 && player.getMainHandItem().getCount() == 1, "4 more for II");
		NanoServer.act(player, Action.FEED);
		check(helper, level(player, Track.CAPACITY) == 2 && player.getMainHandItem().getCount() == 1, "too few for III: none taken");
		check(helper, EnergyRules.max(player) == 150.0F, "150 energy at II");
		NanoAttachments.setEnergy(player, 400.0F);
		check(helper, NanoAttachments.energy(player) == 150.0F, "filled to its own ceiling: %s", NanoAttachments.energy(player));

		// from the wheel, out of the inventory (two stacks of it), and only its own track
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		player.getInventory().setItem(10, new ItemStack(Items.NETHERITE_SCRAP, 1));
		player.getInventory().setItem(20, new ItemStack(Items.NETHERITE_SCRAP, 3));
		NanoServer.act(player, Action.GROW + Track.TOUGHNESS.ordinal());
		NanoServer.act(player, Action.GROW + Track.TOUGHNESS.ordinal());
		check(helper, level(player, Track.TOUGHNESS) == 2 && player.getInventory().countItem(Items.NETHERITE_SCRAP) == 1, "1 and 2 scrap for II");
		NanoServer.act(player, Action.GROW + Track.TOUGHNESS.ordinal());
		check(helper, level(player, Track.TOUGHNESS) == 2 && player.getInventory().countItem(Items.NETHERITE_SCRAP) == 1, "none taken without enough");
		check(helper, near(EnergyRules.perDamage(player), 0.3), "landings cost less");
		check(helper, level(player, Track.CAPACITY) == 2 && level(player, Track.REFILL) == 0, "the others as they were");
		helper.succeed();
	}

	@GameTest
	public void aSwarmHeartTakesOneFromThreeToFour(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(NanoItems.SWARM_HEART, 2));
		NanoServer.act(player, Action.FEED);
		check(helper, Upgrades.of(player) == 0 && player.getMainHandItem().getCount() == 2, "nothing at III: the heart's kept");
		player.setAttached(NanoAttachments.UPGRADES, Upgrades.with(Upgrades.with(0, Track.THRUST, 3), Track.SCAN, 3));
		NanoServer.act(player, Action.FEED);
		check(helper, player.getMainHandItem().getCount() == 2, "two at III: the wheel's page picks");
		NanoServer.act(player, Action.GROW + Track.THRUST.ordinal());
		check(helper, level(player, Track.THRUST) == 4 && level(player, Track.SCAN) == 3 && player.getMainHandItem().getCount() == 1, "Thrust IV");
		NanoServer.act(player, Action.FEED);
		check(helper, level(player, Track.SCAN) == 4 && player.getMainHandItem().isEmpty(), "one left at III: the heart goes to it");
		check(helper, near(EnergyRules.boostShare(player), 1.3 / 2.5), "boosters at about half");
		// packing: every track and level on its own
		for (Track track : Track.values()) {
			for (int level = 0; level <= Upgrades.TOP; level++) {
				final int packed = Upgrades.with(Upgrades.with(0, Track.values()[(track.ordinal() + 1) % 5], 4), track, level);
				check(helper, Upgrades.level(packed, track) == level && Upgrades.level(packed, Track.values()[(track.ordinal() + 1) % 5]) == 4,
					"%s %s packs", track, level);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void whatNanitesGrewStaysWithThem(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		final int packed = Upgrades.with(Upgrades.with(0, Track.CAPACITY, 3), Track.REFILL, 4);
		player.setAttached(NanoAttachments.UPGRADES, packed);
		final ItemStack out = SuitEnchanting.expelled(player);
		check(helper, Upgrades.of(player) == 0 && out.getOrDefault(NanoItems.UPGRADES, 0) == packed, "out of you, it's on the item");
		final ServerPlayer other = host(helper);
		SuitEnchanting.absorbed(other, out);
		check(helper, Upgrades.of(other) == packed, "and in whoever takes them in");
		check(helper, near(EnergyRules.max(other), 175.0), "175 energy");
		NanoOpening.fresh(other, nanites());
		check(helper, Upgrades.of(other) == 0, "a new swarm starts with nothing grown");
		helper.succeed();
	}

	@GameTest
	public void aChamberFeedsTheSwarmRestingInIt(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		NanoAttachments.set(player, nanites());
		player.setAttached(NanoAttachments.UPGRADES, Upgrades.with(0, Track.SCAN, 1));
		helper.setBlock(1, 1, 1, Chambers.CHAMBER_BLOCK);
		final BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		player.setPos(helper.absoluteVec(new Vec3(2.5, 1.0, 1.5)));
		final ServerPlayer friend = survivor(helper);
		final ItemStack shards = new ItemStack(Items.AMETHYST_SHARD, 20);
		NaniteChamber.grow(friend, helper.getLevel(), pos, shards);
		check(helper, shards.getCount() == 20, "nobody in it: nothing taken");
		check(helper, NaniteChamber.pourIn(player, helper.getLevel(), pos), "the swarm pours in");
		check(helper, Upgrades.of(player) == 0, "what it grew went with it");
		NaniteChamber.grow(friend, helper.getLevel(), pos, shards);
		check(helper, shards.getCount() == 4, "16 shards for Scan II: %s left", shards.getCount());
		check(helper, NaniteChamber.takeBack(player, NaniteChamber.home(helper.getLevel().getServer(), player.getUUID()), Vec3.atCenterOf(pos), false),
			"taken back");
		check(helper, level(player, Track.SCAN) == 2, "grown while it rested: %s", level(player, Track.SCAN));
		helper.succeed();
	}

	@GameTest
	public void mendingTurnsHalfTheExperienceIntoEnergy(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		NanoAttachments.setEnergy(player, 50.0F);
		check(helper, SuitEnchanting.mendEnergy(player, 10) == 10 && NanoAttachments.energy(player) == 50.0F, "not without Mending");
		enchant(player, Enchantments.MENDING, 1);
		check(helper, SuitEnchanting.mendEnergy(player, 10) == 5 && NanoAttachments.energy(player) == 60.0F, "5 points, 10 energy");
		NanoAttachments.setEnergy(player, 99.0F);
		check(helper, SuitEnchanting.mendEnergy(player, 100) == 99 && NanoAttachments.energy(player) == 100.0F, "no more than it needs");
		check(helper, SuitEnchanting.mendEnergy(player, 10) == 10, "full: all of it's yours");
		helper.succeed();
	}

	@GameTest
	public void infinityThrowsForNothing(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		NanoAttachments.setEnergy(player, 10.0F);
		check(helper, NanoServer.spendShot(player, 1.0F) && NanoAttachments.energy(player) == 9.0F, "a throw costs 1");
		enchant(player, Enchantments.INFINITY, 1);
		check(helper, NanoServer.spendShot(player, 1.0F) && NanoAttachments.energy(player) == 9.0F, "free with Infinity");
		NanoAttachments.setEnergy(player, 0.0F);
		check(helper, !NanoServer.spendShot(player, 1.0F), "not with none at all");
		helper.succeed();
	}

	/** Two zombies in a line in front of a host, who throws the long punch: what each lost. */
	private static float[] punched(final GameTestHelper helper, final Zombie[] line, final ServerPlayer player) {
		for (int i = 0; i < line.length; i++) {
			line[i] = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(3, 1, 3 + i * 2));
			line[i].setNoAi(true);
			line[i].getAttribute(Attributes.ARMOR).setBaseValue(0.0);
			line[i].getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0);
			line[i].setHealth(100.0F);
		}
		player.snapTo(helper.absoluteVec(new Vec3(3.5, 1.0, 0.5)));
		final Vec3 to = line[0].getEyePosition().subtract(player.getEyePosition());
		player.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
		player.setYHeadRot(player.getYRot());
		player.setXRot(0.0F);
		player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(10.0);
		((com.jaymospowers.power.chrono.mixin.ChronoAttackStrengthAccessor) player).jaymospowers$setAttackStrengthTicker(100);
		NanoPunch.punch(player);
		final float[] lost = new float[line.length];
		for (int i = 0; i < line.length; i++) {
			lost[i] = 100.0F - line[i].getHealth();
		}
		return lost;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	@GameTest
	public void theLongPunchTakesTheBowsEnchantments(final GameTestHelper helper) {
		floor(helper);
		final Zombie[] line = new Zombie[2];
		final ServerPlayer plain = host(helper);
		final float[] before = punched(helper, line, plain);
		check(helper, before[0] > 0.0F && before[1] == 0.0F, "the first one's struck, not the one behind: %s, %s", before[0], before[1]);
		check(helper, !line[0].isOnFire(), "no fire");
		for (LivingEntity one : line) {
			one.discard();
		}
		final ServerPlayer player = host(helper);
		enchant(player, Enchantments.POWER, 5, Enchantments.FLAME, 1, Enchantments.PIERCING, 1);
		final float[] after = punched(helper, line, player);
		check(helper, near(after[0] / before[0], 1.5), "half as hard again with Power V: %s, was %s", after[0], before[0]);
		check(helper, near(after[0], after[1]), "through to the one behind, as hard: %s, %s", after[0], after[1]);
		check(helper, line[0].isOnFire() && line[1].isOnFire(), "both burning");
		check(helper, player.getAttribute(Attributes.ATTACK_DAMAGE).getValue() == 10.0, "and the fist's own damage back as it was");
		helper.succeed();
	}

	@GameTest
	public void thrownBlocksTakeTheBowsEnchantments(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		check(helper, ShotEnchants.of(player).equals(ShotEnchants.NONE) && ShotEnchants.NONE.thrownPower() == 1.0F, "nothing without them");
		enchant(player, Enchantments.POWER, 5, Enchantments.PUNCH, 2, Enchantments.FLAME, 1);
		final ShotEnchants shot = ShotEnchants.of(player);
		check(helper, near(shot.thrownPower(), 2.5) && near(shot.thrownPush(), 1.0) && shot.flame(), "Power V, Punch II, Flame: %s", shot);
		helper.succeed();
	}
}
