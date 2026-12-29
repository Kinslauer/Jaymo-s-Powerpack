package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageVariants;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.VillagerHeritage;
import com.jaymoskingdoms.mixin.MobAccessor;
import com.jaymoskingdoms.mixin.TargetGoalAccessor;
import com.jaymoskingdoms.seas.BloodScent.Rank;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.dolphin.Dolphin;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.fish.Cod;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Tests for {@link BloodScent}. The test server has none of the mods whose sharks these are, so its {@code sharks} tag
 * counts dolphins as sharks: they swim, bite, and fight back as a shark does. Each that swims has a batch of its own (a
 * wisp goes to the nearest shark within 32 blocks, another test's too).
 */
public final class BloodScentTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	@GameTest
	public void preyRanksAndUpwardSwitching(final GameTestHelper helper) {
		Drowned drowned = helper.spawn(EntityTypes.DROWNED, new BlockPos(1, 2, 1));
		drowned.setNoAi(true);
		Guardian guardian = helper.spawn(EntityTypes.GUARDIAN, new BlockPos(2, 2, 1));
		guardian.setNoAi(true);
		Skeleton skeleton = helper.spawn(EntityTypes.SKELETON, new BlockPos(3, 2, 1));
		skeleton.setNoAi(true);
		Horse horse = helper.spawn(EntityTypes.HORSE, new BlockPos(1, 2, 3));
		horse.setNoAi(true);
		Cod cod = helper.spawn(EntityTypes.COD, new BlockPos(2, 2, 3));
		cod.setNoAi(true);

		check(helper, BloodScent.rankOf(drowned) == Rank.LOW, "drowned is LOW rank");
		check(helper, BloodScent.rankOf(guardian) == Rank.LOW, "guardian is LOW rank");
		check(helper, BloodScent.rankOf(skeleton) == Rank.NONE, "skeleton does not bleed (NONE)");
		check(helper, BloodScent.rankOf(horse) == Rank.MID, "horse is MID rank");
		check(helper, BloodScent.rankOf(cod) == Rank.HIGH, "cod is HIGH rank");

		check(helper, BloodScent.canSwitch(Rank.NONE, Rank.LOW), "NONE -> LOW");
		check(helper, BloodScent.canSwitch(Rank.LOW, Rank.MID), "LOW -> MID");
		check(helper, BloodScent.canSwitch(Rank.MID, Rank.HIGH), "MID -> HIGH");
		check(helper, !BloodScent.canSwitch(Rank.HIGH, Rank.MID), "never step down HIGH -> MID");
		check(helper, !BloodScent.canSwitch(Rank.MID, Rank.LOW), "never step down MID -> LOW");
		check(helper, !BloodScent.canSwitch(Rank.MID, Rank.MID), "equal rank does not switch");
		check(helper, !BloodScent.canSwitch(Rank.NONE, Rank.NONE), "NONE never switches to NONE");

		drowned.discard();
		guardian.discard();
		skeleton.discard();
		horse.discard();
		cod.discard();
		helper.succeed();
	}

	@GameTest
	public void woundsDrawScentNotDrowning(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Drowned attacker = helper.spawn(EntityTypes.DROWNED, new BlockPos(1, 2, 1));
		attacker.setNoAi(true);

		check(helper, !BloodScent.isWound(level.damageSources().drown()), "drowning is not a wound");
		check(helper, !BloodScent.isWound(level.damageSources().starve()), "starving is not a wound");
		check(helper, !BloodScent.isWound(level.damageSources().freeze()), "freezing is not a wound");
		check(helper, BloodScent.isWound(level.damageSources().mobAttack(attacker)), "mob attack is a wound");
		check(helper, BloodScent.isWound(level.damageSources().thorns(attacker)), "thorns is a wound");
		check(helper, !BloodScent.isWound(level.damageSources().magic()), "poison and magic are not wounds");
		check(helper, !BloodScent.isWound(level.damageSources().wither()), "withering is not a wound");
		check(helper, !BloodScent.isWound(level.damageSources().onFire()), "burning is not a wound");

		attacker.discard();
		helper.succeed();
	}

	@GameTest
	public void chainmailCountsArmorPieces(final GameTestHelper helper) {
		Drowned target = helper.spawn(EntityTypes.DROWNED, new BlockPos(1, 2, 1));
		target.setNoAi(true);
		target.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		target.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
		target.setItemSlot(EquipmentSlot.LEGS, ItemStack.EMPTY);
		target.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
		check(helper, BloodScent.chainmailPieces(target) == 0, "0 chainmail when bare");

		target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
		check(helper, BloodScent.chainmailPieces(target) == 0, "iron does not count as chainmail");

		target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CHAINMAIL_HELMET));
		target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.CHAINMAIL_CHESTPLATE));
		check(helper, BloodScent.chainmailPieces(target) == 2, "2 chainmail pieces");

		target.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.CHAINMAIL_LEGGINGS));
		target.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.CHAINMAIL_BOOTS));
		check(helper, BloodScent.chainmailPieces(target) == 4, "4 chainmail pieces");

		target.discard();
		helper.succeed();
	}

	/** A tank of water, walled and roofed so nothing leaps out. */
	private static void tank(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 0; y <= 5; y++) {
					boolean wall = x == 0 || z == 0 || x == 7 || z == 7 || y == 0 || y == 5;
					helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.GLASS : Blocks.WATER);
				}
			}
		}
	}

	private static Cow cow(GameTestHelper helper, BlockPos at) {
		Cow cow = helper.spawn(EntityTypes.COW, at);
		cow.setNoAi(true);
		cow.setNoGravity(true);
		return cow;
	}

	private static void hit(GameTestHelper helper, LivingEntity victim, Mob by, float amount) {
		victim.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(by), amount);
	}

	/** A cod killed in one blow draws the shark off what it was after, and it feeds and calms down. */
	@GameTest(maxTicks = 400, environment = "jaymoskingdoms-test:sharks_decoy")
	public void aCodKilledInOneHitIsADecoy(final GameTestHelper helper) {
		tank(helper);
		Dolphin shark = helper.spawn(EntityTypes.DOLPHIN, new BlockPos(2, 2, 2));
		Cow prey = cow(helper, new BlockPos(5, 2, 2));
		Cod cod = helper.spawn(EntityTypes.COD, new BlockPos(5, 2, 5));
		cod.setNoAi(true);
		helper.runAfterDelay(10, () -> {
			shark.setTarget(prey);
			hit(helper, cod, prey, 100.0F);
			check(helper, !cod.isAlive(), "the cod died of one blow");
		});
		helper.runAfterDelay(12, () -> helper.succeedWhen(() -> {
			check(helper, BloodScent.fed(shark), "the shark should have fed where the cod died");
			check(helper, shark.getTarget() == null, "and let its quarry go");
		}));
	}

	/** One that was struck still leaves whoever struck it for a dead fish, and doesn't turn back to them. */
	@GameTest(maxTicks = 500, environment = "jaymoskingdoms-test:sharks_grudge")
	public void aSharkThatWasStruckStillTakesTheDecoy(final GameTestHelper helper) {
		tank(helper);
		Dolphin shark = helper.spawn(EntityTypes.DOLPHIN, new BlockPos(2, 2, 2));
		Cow foe = cow(helper, new BlockPos(5, 2, 2));
		Cod cod = helper.spawn(EntityTypes.COD, new BlockPos(5, 2, 5));
		cod.setNoAi(true);
		helper.runAfterDelay(10, () -> hit(helper, shark, foe, 1.0F));
		helper.runAfterDelay(16, () -> {
			check(helper, shark.getTarget() == foe, "struck, it should go for whoever struck it");
			foe.setPermanentlyInvulnerable(true);
			hit(helper, cod, foe, 100.0F);
		});
		boolean[] took = {false};
		helper.onEachTick(() -> took[0] |= BloodScent.feeding(shark) || BloodScent.fed(shark));
		helper.runAfterDelay(200, () -> {
			check(helper, took[0], "it should have gone to feed on the cod");
			check(helper, shark.getTarget() == null, "and not have turned back to its foe");
			helper.succeed();
		});
	}

	/** A limb that couldn't be eaten for a while (held) draws the shark once it's let go in the water. */
	@GameTest(maxTicks = 500, environment = "jaymoskingdoms-test:sharks_limb")
	public void aLimbLetGoInTheWaterDrawsAShark(final GameTestHelper helper) {
		tank(helper);
		ServerLevel level = helper.getLevel();
		Dolphin shark = helper.spawn(EntityTypes.DOLPHIN, new BlockPos(2, 2, 2));
		Cow holder = cow(helper, new BlockPos(5, 2, 5));
		Entity limb = limb(level, Vec3.atCenterOf(helper.absolutePos(new BlockPos(5, 2, 4))));
		check(helper, BloodScent.isEdibleGore(limb), "a fresh arm can be eaten");
		check(helper, limb.startRiding(holder, true, true), "the arm is held");
		check(helper, !BloodScent.isEdibleGore(limb), "not while it's held");
		helper.runAfterDelay(50, () -> {
			check(helper, !BloodScent.feeding(shark) && !BloodScent.fed(shark), "a held arm draws nothing");
			limb.stopRiding();
			Vec3 in = Vec3.atCenterOf(helper.absolutePos(new BlockPos(4, 2, 4)));
			limb.setPos(in.x, in.y, in.z);
		});
		helper.runAfterDelay(52, () -> helper.succeedWhen(() -> check(helper, BloodScent.feeding(shark) || BloodScent.fed(shark),
			"the shark should come to the arm let go in the water")));
	}

	/** Powers' {@code SeveredPart.drop}: a cow's red-blooded right arm. */
	private static Entity limb(ServerLevel level, Vec3 at) {
		try {
			return (Entity) Class.forName("com.jaymospowers.core.SeveredPart").getMethod("drop", ServerLevel.class, String.class, int.class, float.class,
				float.class, Vec3.class, Vec3.class, int.class).invoke(null, level, "{id:\"minecraft:zombie\"}", 2, 1.95F, 0.0F, at, Vec3.ZERO, 0x8A1010);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("SeveredPart.drop", e);
		}
	}

	/** A pup can't bite, so the scent goes past it to a grown shark further off. */
	@GameTest(maxTicks = 400, environment = "jaymoskingdoms-test:sharks_pup")
	public void scentGoesPastAPup(final GameTestHelper helper) {
		tank(helper);
		ServerLevel level = helper.getLevel();
		Dolphin shark = helper.spawn(EntityTypes.DOLPHIN, new BlockPos(1, 2, 1));
		shark.setNoAi(true);
		Mob pup = pup(level, Vec3.atCenterOf(helper.absolutePos(new BlockPos(5, 2, 4))));
		pup.setNoAi(true);
		Cow prey = cow(helper, new BlockPos(5, 2, 5));
		Cow by = cow(helper, new BlockPos(5, 2, 1));
		helper.runAfterDelay(10, () -> {
			check(helper, BloodScent.isShark(pup) && pup.isInWater(), "the pup is a shark, in the water");
			hit(helper, prey, by, 1.0F);
		});
		helper.runAfterDelay(12, () -> helper.succeedWhen(() -> {
			check(helper, !BloodScent.hunting(pup, prey), "the pup shouldn't get the scent");
			check(helper, BloodScent.hunting(shark, prey), "the grown shark should");
		}));
	}

	/** Powers' porbeagle, made a pup. */
	private static Mob pup(ServerLevel level, Vec3 at) {
		var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "porbeagle"));
		Mob pup = (Mob) type.create(level, EntitySpawnReason.EVENT);
		pup.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		try {
			pup.getClass().getMethod("makePup", ServerLevel.class).invoke(pup, level);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("WildFish.makePup", e);
		}
		level.addFreshEntity(pup);
		return pup;
	}

	/** Poison in the water draws nothing; a blow does. */
	@GameTest(maxTicks = 400, environment = "jaymoskingdoms-test:sharks_poison")
	public void poisonDrawsNothingABlowDoes(final GameTestHelper helper) {
		tank(helper);
		ServerLevel level = helper.getLevel();
		Dolphin shark = helper.spawn(EntityTypes.DOLPHIN, new BlockPos(2, 2, 2));
		Cow prey = cow(helper, new BlockPos(5, 2, 5));
		Cow by = cow(helper, new BlockPos(5, 2, 2));
		helper.runAfterDelay(10, () -> prey.hurtServer(level, level.damageSources().magic(), 1.0F));
		helper.runAfterDelay(70, () -> {
			check(helper, shark.getTarget() == null, "poison should draw no shark");
			hit(helper, prey, by, 1.0F);
		});
		helper.runAfterDelay(72, () -> helper.succeedWhen(() -> check(helper, BloodScent.hunting(shark, prey), "a blow should")));
	}

	/** Made neutral, it hunts players no more, and fish as before. */
	@GameTest
	public void neutralSharksStillHuntFish(final GameTestHelper helper) {
		Drowned mob = helper.spawn(EntityTypes.DROWNED, new BlockPos(1, 2, 1));
		mob.setNoAi(true);
		var targets = ((MobAccessor) mob).jaymoskingdoms$targets();
		targets.removeAllGoals(goal -> true);
		targets.addGoal(1, new NearestAttackableTargetGoal<>(mob, Player.class, true));
		targets.addGoal(2, new NearestAttackableTargetGoal<>(mob, Cod.class, true));
		BloodScent.makeNeutral(mob);
		List<Class<?>> left = new ArrayList<>();
		targets.getAvailableGoals().forEach(g -> left.add(((TargetGoalAccessor) g.getGoal()).jaymoskingdoms$targetType()));
		check(helper, left.equals(List.of(Cod.class)), "only its fishing should be left, not " + left);
		mob.discard();
		helper.succeed();
	}

	private static Folk tideborn(GameTestHelper helper, BlockPos at) {
		Folk folk = helper.spawn(JaymosKingdoms.FOLK, Vec3.atBottomCenterOf(at), EntitySpawnReason.MOB_SUMMONED);
		folk.setNoAi(true);
		folk.setNoGravity(true);
		VillagerHeritage.born(folk, Heritage.Kind.TIDEBORN, null);
		return folk;
	}

	/** How {@code folk} is, for a failure's words. */
	private static String how(Folk folk) {
		return (folk.isAlive() ? folk.getHealth() + " health" : "dead") + (folk.isInWater() ? "" : " out of the water") + (BloodScent.isTideborn(folk) ? "" : " not Tideborn")
			+ (folk.isRemoved() ? " gone " + folk.getRemovalReason() : "") + " at " + folk.position();
	}

	/** Step 5: a lone Tideborn is hunted when wounded in water, but once three swim together the shark leaves them alone. */
	@GameTest(maxTicks = 400, environment = "jaymoskingdoms-test:sharks_tideborn")
	public void aLoneTidebornIsHuntedButThreeAreLeftAlone(final GameTestHelper helper) {
		tank(helper);
		Dolphin shark = helper.spawn(EntityTypes.DOLPHIN, new BlockPos(2, 2, 2));
		Folk lone = tideborn(helper, new BlockPos(5, 2, 5));
		Cow by = cow(helper, new BlockPos(5, 2, 2));

		helper.runAfterDelay(10, () -> {
			check(helper, lone.isAlive() && lone.isInWater(), "lone Tideborn is alive in water");
			check(helper, BloodScent.isTideborn(lone), "folk is Tideborn");
			check(helper, !BloodScent.inTidebornPack(lone), "one Tideborn is not a pack");
			check(helper, BloodScent.rankOf(lone) == Rank.MID, "lone Tideborn is MID prey");
			check(helper, lone.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(by), 1.0F), "blow lands on lone Tideborn");
		});
		// (each waited for, not looked for at one tick: how long the scent takes to reach the shark isn't the same every time)
		final Folk[] mates = new Folk[2];
		helper.runAfterDelay(12, () -> helper.succeedWhen(() -> {
			if (mates[0] == null) {
				check(helper, BloodScent.hunting(shark, lone), "a lone bleeding Tideborn should be hunted");
				mates[0] = tideborn(helper, new BlockPos(4, 2, 5));
				mates[1] = tideborn(helper, new BlockPos(5, 2, 4));
			}
			check(helper, BloodScent.inTidebornPack(lone), "three Tideborn in water form a pack: " + how(lone) + ", " + how(mates[0]) + ", " + how(mates[1]));
			check(helper, BloodScent.rankOf(lone) == Rank.NONE, "a Tideborn pack of three is left alone");
			check(helper, BloodScent.inTidebornPack(mates[0]) && BloodScent.inTidebornPack(mates[1]), "packmates are safe too");
			check(helper, !BloodScent.hunting(shark, lone) && shark.getTarget() == null, "shark should back off once three Tideborn are together");
		}));
	}

	/** Step 5: Greyfins see blood scent from 64 blocks instead of 32. */
	@GameTest
	public void greyfinSeesScentFromFurtherOff(final GameTestHelper helper) {
		Folk plain = tideborn(helper, new BlockPos(1, 2, 1));
		HeritageVariants.set(plain, null);
		Folk greyfin = tideborn(helper, new BlockPos(1, 2, 1));
		HeritageVariants.set(greyfin, HeritageVariants.Variant.GREYFIN);

		check(helper, !BloodScent.isGreyfin(plain), "plain Tideborn is not Greyfin");
		check(helper, BloodScent.isGreyfin(greyfin), "Greyfin variant detected");
		check(helper, BloodScent.scentSightRange(plain) == BloodScent.RANGE, "plain sight range is 32");
		check(helper, BloodScent.scentSightRange(greyfin) == BloodScent.GREYFIN_SENSE_RANGE, "Greyfin sight range is 64");

		Vec3 far = plain.position().add(48.0, 0.0, 0.0);
		Vec3 tooFar = plain.position().add(70.0, 0.0, 0.0);
		check(helper, !BloodScent.seesScentAt(plain, far), "non-Greyfin cannot see scent at 48 blocks");
		check(helper, BloodScent.seesScentAt(greyfin, far), "Greyfin sees scent at 48 blocks");
		check(helper, !BloodScent.seesScentAt(greyfin, tooFar), "Greyfin does not see scent past 64 blocks");

		plain.discard();
		greyfin.discard();
		helper.succeed();
	}
}
