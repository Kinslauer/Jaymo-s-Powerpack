package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.reader.GoreOverrides;
import com.jaymospowers.gear.WeaponKind;
import com.jaymospowers.stamina.Feathers;
import com.mojang.authlib.GameProfile;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.List;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.ZombieAttackGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The guard (Andy's pick h3, 2026-12-25: "A block happens only if the blade really hits the raised weapon or shield"): what
 * each stance stops and what comes round it, the parry at its start, and the guard bash.
 */
public final class GuardTests {
	static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	static ServerPlayer fighter(final GameTestHelper helper, final Vec3 at, final float yaw, final ItemStack weapon) {
		return ready(helper, someone(helper), at, yaw, weapon);
	}

	/** A body in the world to guard and be struck (a fake player isn't in it, so nothing finds one to hit). */
	static LivingEntity dummy(final GameTestHelper helper) {
		final LivingEntity dummy = helper.spawn(EntityTypes.MANNEQUIN, new Vec3(4.5, 1.0, 4.1), EntitySpawnReason.MOB_SUMMONED);
		dummy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		return dummy;
	}

	/** {@code yaw} as the test itself is turned (repeated runs turn it all four ways). */
	static float turned(final GameTestHelper helper, final float yaw) {
		return yaw + 90.0F * helper.getTestRotation().ordinal();
	}

	static void stand(final GameTestHelper helper, final LivingEntity body, final Vec3 at, final float facing, final ItemStack weapon) {
		final Vec3 pos = helper.absoluteVec(at);
		final float yaw = turned(helper, facing);
		body.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		body.setYHeadRot(yaw);
		body.yBodyRot = yaw;
		body.yBodyRotO = yaw;
		body.setOnGround(true);
		body.setItemInHand(InteractionHand.MAIN_HAND, weapon);
		body.setHealth(body.getMaxHealth());
		body.setDeltaMovement(Vec3.ZERO);
	}

	static ServerPlayer someone(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "guard" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	/** Stands {@code player} at {@code at} facing {@code yaw} with {@code weapon}, whole and in combat mode. */
	static ServerPlayer ready(final GameTestHelper helper, final ServerPlayer player, final Vec3 at, final float facing, final ItemStack weapon) {
		final Vec3 pos = helper.absoluteVec(at);
		final float yaw = turned(helper, facing);
		player.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		player.setYHeadRot(yaw);
		player.yBodyRot = yaw;
		player.yBodyRotO = yaw;
		player.setOnGround(true);
		player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
		player.setAttached(FightMode.MODE, true);
		player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6.0);
		player.setHealth(player.getMaxHealth());
		player.setDeltaMovement(Vec3.ZERO);
		player.tickCount = 100;
		return player;
	}

	static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
	}

	static void run(final GameTestHelper helper, final int ticks, final LivingEntity... fighters) {
		for (int t = 0; t < ticks; t++) {
			for (final LivingEntity fighter : fighters) {
				fighter.tickCount++;
			}
			Swing.tickAll(helper.getLevel().getServer());
		}
	}

	/** Lets everything down, so the next bout starts clean. */
	static void done(final GameTestHelper helper, final LivingEntity... fighters) {
		for (final LivingEntity fighter : fighters) {
			Guard.hold(fighter, false, GuardStance.MIDDLE);
			fighter.removeAttached(FightMode.MODE);
		}
		run(helper, 60, fighters);
	}

	static ItemStack stack(final Style style) {
		return switch (style) {
			case FIST -> ItemStack.EMPTY;
			case SWORD -> new ItemStack(Items.IRON_SWORD);
			case AXE -> new ItemStack(Items.IRON_AXE);
			case MACE -> new ItemStack(Items.MACE);
			case SPEAR -> new ItemStack(Items.IRON_SPEAR);
			case GREATSWORD -> new ItemStack(com.jaymospowers.gear.Greatsword.ITEM);
			case DAGGER -> armory("iron_dagger");
			case RAPIER -> armory("iron_rapier");
			case HAMMER -> armory("copper_forge_hammer");
			case STAFF -> armory("iron_quarterstaff");
			case POLEARM -> armory("iron_glaive");
		};
	}

	private static ItemStack armory(final String id) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(JaymosPowers.id(id)));
	}

	/** Every weapon's guard in every stance against every style's strokes; what's stopped is written to the log as a table. */
	@GameTest
	public void theGuardStopsWhatMeetsIt(final GameTestHelper helper) {
		floor(helper);
		final Map<GuardStance, int[]> tally = new EnumMap<>(GuardStance.class);
		final StringBuilder table = new StringBuilder();
		final ServerPlayer a = someone(helper);
		final LivingEntity b = dummy(helper);
		for (final Style mine : Style.WEAPONS) {
			for (final GuardStance stance : GuardStance.values()) {
				if (!stance.fits(mine)) {
					continue;
				}
				final StringBuilder row = new StringBuilder();
				for (final Style theirs : Style.WEAPONS) {
					row.append(' ');
					for (final Move move : theirs.moves) {
						ready(helper, a, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(theirs));
						stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(mine));
						Guard.hold(b, true, stance);
						run(helper, 20, a, b);
						Swing.press(a);
						final Swing swing = Swing.of(a);
						swing.begin(move);
						run(helper, move.duration(), a, b);
						final boolean met = swing.recoil;
						final boolean cut = !swing.struck.isEmpty() && !met;
						row.append(met ? '#' : cut ? 'x' : '.');
						final int[] t = tally.computeIfAbsent(stance, s -> new int[3]);
						t[met ? 0 : cut ? 1 : 2]++;
						done(helper, a, b);
					}
				}
				table.append(String.format("%n[guard-table] %-10s %-7s%s", mine, stance, row));
			}
		}
		final int[] middle = tally.get(GuardStance.MIDDLE), low = tally.get(GuardStance.LOW), high = tally.get(GuardStance.HIGH);
		// (stopped, cut, missed) the middle guard is the one to trust; the high and low ones leave the other half of you open
		check(helper, middle[0] >= 9 * middle[1], "the middle guard stops nearly all that comes: %s stopped, %s cut%s", middle[0], middle[1], table);
		check(helper, low[1] > 0 && high[1] > 0 && low[0] > low[1] / 2 && high[0] > high[1], "the high and low guards stop some and let some by: %s/%s, %s/%s%s",
			high[0], high[1], low[0], low[1], table);
		helper.succeed();
	}

	/** Swings {@code move} of {@code weapon}'s at a sword held in {@code stance}: whether it was met. */
	private static boolean met(final GameTestHelper helper, final ServerPlayer a, final LivingEntity b, final Style weapon, final int move, final GuardStance stance) {
		ready(helper, a, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(weapon));
		stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(Style.SWORD));
		Guard.hold(b, true, stance);
		run(helper, 20, a, b);
		Swing.press(a);
		final Swing swing = Swing.of(a);
		swing.begin(weapon.moves[move]);
		run(helper, weapon.moves[move].duration(), a, b);
		final boolean met = swing.recoil;
		check(helper, met == (b.getHealth() == b.getMaxHealth()), "a blow met does no harm, one that isn't does: %s, %s", met, b.getHealth());
		done(helper, a, b);
		return met;
	}

	/** Off a ledge, in a hop, flying: only a stroke or a dodge lowers the guard, never the ground going from under you. */
	@GameTest
	public void aGuardHoldsWhileYouFall(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		final LivingEntity b = dummy(helper);
		for (final Style style : new Style[] {Style.SWORD, Style.GREATSWORD, Style.SPEAR}) {
			ready(helper, a, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(Style.SWORD));
			stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(style));
			Guard.hold(b, true, GuardStance.MIDDLE);
			run(helper, 20, a, b);
			b.setOnGround(false);
			run(helper, 3, a, b);
			check(helper, Guard.guards(b), "%s: the guard stays up off the ground", style);
			Swing.press(a);
			final Swing swing = Swing.of(a);
			run(helper, swing.move.duration(), a, b);
			check(helper, swing.recoil && b.getHealth() == b.getMaxHealth(), "%s: and still stops a blow: %s, %s", style, swing.recoil, b.getHealth());
			done(helper, a, b);
		}
		// a player's too, raised in the air as well as kept up into it
		ready(helper, a, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(Style.SWORD));
		a.setOnGround(false);
		Guard.hold(a, true, GuardStance.MIDDLE);
		run(helper, 2, a);
		check(helper, Guard.guards(a), "a player's guard comes up in the air");
		done(helper, a);
		helper.succeed();
	}

	@GameTest
	public void aChopFindsTheHeadUnlessItsGuarded(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		final LivingEntity b = dummy(helper);
		check(helper, met(helper, a, b, Style.SWORD, 2, GuardStance.HIGH), "the high guard stops a chop");
		check(helper, met(helper, a, b, Style.SWORD, 2, GuardStance.HANGING), "the hanging guard stops a chop");
		check(helper, !met(helper, a, b, Style.SWORD, 2, GuardStance.LOW), "a chop lands over the low guard");
		helper.succeed();
	}

	/** Whether {@code type}, striking as its own kind does, is met by a sword held in {@code stance}. */
	private static boolean stops(final GameTestHelper helper, final LivingEntity b, final EntityType<? extends Mob> type, final GuardStance stance, final double z) {
		stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(Style.SWORD));
		final Mob foe = helper.spawn(type, new Vec3(4.5, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		foe.setNoAi(true);
		if (foe instanceof net.minecraft.world.entity.monster.zombie.Zombie zombie) {
			zombie.setBaby(false);
		}
		Guard.hold(b, true, stance);
		run(helper, 20, b);
		final float whole = b.getHealth();
		b.hurtServer((ServerLevel) b.level(), b.damageSources().mobAttack(foe), 3.0F);
		final boolean met = b.getHealth() == whole;
		foe.discard();
		done(helper, b);
		run(helper, 5, b);
		return met;
	}

	@GameTest(maxTicks = 200)
	public void aPlainMobsBlowComesAtItsOwnHeight(final GameTestHelper helper) {
		floor(helper);
		final LivingEntity b = dummy(helper);
		check(helper, stops(helper, b, EntityTypes.ZOMBIE, GuardStance.MIDDLE, 2.8), "the middle guard stops a zombie's arms");
		check(helper, !stops(helper, b, EntityTypes.ZOMBIE, GuardStance.LOW, 2.8), "a zombie's arms come over the low guard");
		check(helper, stops(helper, b, EntityTypes.SPIDER, GuardStance.LOW, 2.6), "the low guard stops a spider's bite");
		final LivingEntity c = dummy(helper);
		check(helper, !stops(helper, c, EntityTypes.SPIDER, GuardStance.HIGH, 2.6), "a spider bites under the high guard");
		final LivingEntity d = dummy(helper);
		check(helper, stops(helper, d, EntityTypes.IRON_GOLEM, GuardStance.HIGH, 2.4), "the high guard stops a golem's fist");
		check(helper, !stops(helper, d, EntityTypes.ZOMBIE, GuardStance.MIDDLE, 5.4), "a blow from behind lands");
		helper.succeed();
	}

	@GameTest
	public void aBlowMetAsTheGuardComesUpIsParried(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		final LivingEntity b = dummy(helper);
		ready(helper, a, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(Style.SWORD));
		stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(Style.SWORD));
		Swing.press(a);
		final Swing swing = Swing.of(a);
		run(helper, 4, a, b);
		Guard.hold(b, true, GuardStance.MIDDLE);
		run(helper, 1, a, b);
		final Guard guard = Guard.up(b);
		check(helper, guard != null && guard.fresh, "the guard comes up fresh");
		run(helper, 8, a, b);
		check(helper, swing.recoil && guard.parried && Guard.riposte(b) > 1.0F, "a blow met in the first ticks is parried, and the answer hits harder: %s %s",
			swing.recoil, guard.parried);
		check(helper, Guard.riposte(b) == 1.0F, "one answer to a parry");
		done(helper, a, b);
		// mashing: let down and up again at once, nothing parried
		stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(Style.SWORD));
		run(helper, 20, b);
		Guard.hold(b, true, GuardStance.MIDDLE);
		run(helper, 3, b);
		Guard.hold(b, false, GuardStance.MIDDLE);
		run(helper, 2, b);
		Guard.hold(b, true, GuardStance.MIDDLE);
		run(helper, 1, b);
		check(helper, Guard.up(b) != null && !Guard.up(b).fresh, "a guard mashed up can't parry");
		done(helper, a, b);
		helper.succeed();
	}

	private static Mob attacker(GameTestHelper helper) {
		var foe = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1, 2.8), EntitySpawnReason.MOB_SUMMONED);
		foe.setNoAi(true);
		foe.setBaby(false);
		return foe;
	}

	/** Fake players are outside the world. Feed an actual stroke to the same contact handler the sweep calls. */
	private static void meet(GameTestHelper helper, ServerPlayer foe, ServerPlayer defender) {
		Swing.cut(foe);
		Swing.press(foe);
		Guard guard = Guard.up(defender);
		check(helper, guard != null && guard.take(Swing.of(foe), guard.line()[0]), "the raised blade met the stroke");
	}

	private static int blocksUntilBreak(GameTestHelper helper, boolean heavy) {
		ServerPlayer defender = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		ServerPlayer foe = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		if (heavy) {
			foe.addTag(Unparryable.TAG);
		}
		Guard.hold(defender, true, GuardStance.MIDDLE);
		run(helper, Guard.PARRY_TICKS + 2, defender);
		int before = Feathers.view(defender).spendable();
		int count = 0;
		while (Guard.guards(defender) && count < 12) {
			meet(helper, foe, defender);
			check(helper, defender.getHealth() == defender.getMaxHealth(), "a block stops the blow");
			count++;
			run(helper, 1, defender);
		}
		check(helper, Posture.broken(defender) && !Guard.guards(defender), "repeated blocks break the guard");
		check(helper, Feathers.view(defender).spendable() < before, "blocks spend feathers");
		run(helper, Posture.BREAK_TICKS - 2, defender);
		check(helper, !Guard.guards(defender), "holding guard cannot skip the break");
		run(helper, 1, defender);
		check(helper, Guard.guards(defender), "the guard returns once the break is over");
		done(helper, defender, foe);
		return count;
	}

	@GameTest
	public void aHeavyBreaksTheGuardSooner(final GameTestHelper helper) {
		floor(helper);
		int light = blocksUntilBreak(helper, false);
		int heavy = blocksUntilBreak(helper, true);
		check(helper, heavy > 0 && heavy < light, "heavy takes fewer blocks: %s vs %s", heavy, light);
		helper.succeed();
	}

	@GameTest
	public void aParryCostsNeitherFeathersNorPosture(final GameTestHelper helper) {
		floor(helper);
		ServerPlayer defender = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		ServerPlayer foe = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		Guard.hold(defender, true, GuardStance.MIDDLE);
		run(helper, 1, defender);
		int before = Feathers.view(defender).spendable();
		meet(helper, foe, defender);
		check(helper, Guard.riposte(defender) > 1, "the blow was parried");
		check(helper, Posture.wear(defender) == 0 && Feathers.view(defender).spendable() == before, "a parry is free");
		done(helper, defender, foe);
		helper.succeed();
	}

	@GameTest
	public void violetPassesAHeldGuardButNotAParry(final GameTestHelper helper) {
		floor(helper);
		Mob foe = attacker(helper);
		foe.addTag(Unparryable.VIOLET);
		LivingEntity defender = dummy(helper);
		stand(helper, defender, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		Guard.hold(defender, true, GuardStance.MIDDLE);
		run(helper, 1, defender);
		defender.hurtServer(helper.getLevel(), defender.damageSources().mobAttack(foe), 5);
		check(helper, Guard.riposte(defender) > 1, "a fresh guard parries violet");
		run(helper, Guard.PARRY_TICKS + 1, defender);
		defender.hurtServer(helper.getLevel(), defender.damageSources().mobAttack(foe), 5);
		check(helper, !Guard.guards(defender) && defender.getHealth() < defender.getMaxHealth(), "violet passes a held guard");
		foe.discard();
		done(helper, defender);
		helper.succeed();
	}

	/** A club ({@link Unparryable#THROUGH_GUARD}: in these tests, a blaze rod) throws violet blows without the tag. */
	@GameTest
	public void aClubPassesAHeldGuardButNotAParry(final GameTestHelper helper) {
		floor(helper);
		Mob foe = attacker(helper);
		foe.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.BLAZE_ROD));
		check(helper, Unparryable.violet(foe) && !foe.entityTags().contains(Unparryable.VIOLET), "the club alone makes its blows violet");
		LivingEntity defender = dummy(helper);
		stand(helper, defender, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		Guard.hold(defender, true, GuardStance.MIDDLE);
		run(helper, 1, defender);
		defender.hurtServer(helper.getLevel(), defender.damageSources().mobAttack(foe), 5);
		check(helper, Guard.riposte(defender) > 1 && defender.getHealth() == defender.getMaxHealth(), "a fresh guard parries the club");
		run(helper, Guard.PARRY_TICKS + 1, defender);
		defender.hurtServer(helper.getLevel(), defender.damageSources().mobAttack(foe), 5);
		check(helper, !Guard.guards(defender) && defender.getHealth() < defender.getMaxHealth(), "the club goes through a held guard");
		foe.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		check(helper, !Unparryable.violet(foe), "empty-handed, it's a plain blow again");
		foe.discard();
		done(helper, defender);
		helper.succeed();
	}

	@GameTest
	public void aLatePressStartsTheNextStroke(final GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		Swing.press(player);
		Swing swing = Swing.of(player);
		Move first = swing.move;
		Swing.press(player);
		check(helper, !swing.queued, "extra press during the opening is ignored");
		run(helper, first.duration() - 1, player);
		Swing.press(player);
		run(helper, 1, player);
		check(helper, swing.move == Style.SWORD.after(first) && !swing.queued, "a late press is used once");
		done(helper, player);
		helper.succeed();
	}

	@GameTest
	public void steeringKeepsTheFinisherFourth(final GameTestHelper helper) {
		for (int side : new int[] {Strings.A, Strings.D}) {
			check(helper, Strings.usual(Style.SPEAR, side) == 2 && Strings.usual(Style.RAPIER, side) == 1, "side key picks a cut");
		}
		floor(helper);
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		check(helper, Strings.direction(true, false, true, false) == Strings.A && Strings.direction(true, true, true, false) == Strings.S,
			"back wins over a side and a side over forward");
		Strings.save(player, Style.SWORD, List.of(0, 1, 0, 2, 1, -1, -1, -1, -1, -1));
		Swing.press(player, Strings.S);
		Swing swing = Swing.of(player);
		check(helper, swing.fullPace && swing.beat == 1 && swing.move.index() == 2, "back opens with the selected stroke");
		for (int number = 2; number <= 4; number++) {
			run(helper, swing.move.duration() - 1, player);
			Swing.press(player, number == 2 ? Strings.A : Strings.D);
			run(helper, 1, player);
			check(helper, swing.beat == number && swing.move.index() == (number == 3 ? 0 : 1),
				"the buffered key chooses the move until the fourth: %s", number);
			check(helper, (swing.bonus > 1) == (number == 4), "only the fourth gets the finishing blow");
		}
		done(helper, player);
		helper.succeed();
	}

	@GameTest
	public void blockingCancelsTheQueuedStroke(final GameTestHelper helper) {
		floor(helper);
		ServerPlayer attacker = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		LivingEntity defender = dummy(helper);
		stand(helper, defender, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		Guard.hold(defender, true, GuardStance.MIDDLE);
		run(helper, 15, attacker, defender);
		Swing.press(attacker);
		Swing swing = Swing.of(attacker);
		run(helper, 5, attacker, defender);
		Swing.press(attacker, Strings.A);
		check(helper, swing.queued, "a follow-up was ready before contact");
		run(helper, 6, attacker, defender);
		check(helper, swing.recoil && swing.beat == 0 && !swing.queued, "the block ends the string");
		done(helper, attacker, defender);
		helper.succeed();
	}

	@GameTest
	public void oldStringsConvertWithoutLosingTheOriginal(final GameTestHelper helper) {
		for (String name : java.util.List.of("zfighter/ki_blast", "zfighter/ki_wave", "xenoform:asterion/ability_4")) {
			int expected = name.endsWith("blast") ? 1 : name.endsWith("wave") ? 2 : 3;
			check(helper, LegacyLinks.key(0x20000000 + (name.hashCode() & 0x0FFFFFFF)) == expected, "mapped %s", name);
		}
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		int ability = 0x20000000 + ("gravity/lift".hashCode() & 0x0FFFFFFF);
		List<Integer> old = List.of(1, 15, -1, ability, 0);
		player.setAttached(Strings.PICKS, java.util.Map.of("sword", old, "katana", List.of(2, 1, 0, 0, 0)));
		List<Integer> row = Strings.row(player, Style.SWORD, player.getMainHandItem());
		check(helper, row.equals(List.of(1, 2, -1, -1, 0, -1, -1, -1, 0, -1)), "old indices clamp and ability keys survive");
		check(helper, player.getAttached(Strings.PICKS).get("sword").equals(old), "the original remains available");
		check(helper, player.getAttached(Strings.PICKS).get("katana").equals(List.of(2, 1, 0, 0, 0)), "merged style preserves its other row");
		check(helper, !Strings.valid(Style.SWORD, old), "an incomplete editor packet is rejected");
		done(helper, player);
		helper.succeed();
	}

	@GameTest
	public void aRunningOpenerStillStartsAtOne(final GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		player.setSprinting(true);
		int before = Feathers.view(player).spendable();
		Swing.press(player);
		Swing swing = Swing.of(player);
		check(helper, swing.running && swing.beat == 1 && swing.bonus > 1, "a running blow opens the string");
		check(helper, Feathers.view(player).spendable() < before, "sprinting into a blow spends wind");
		run(helper, 6, player);
		check(helper, !player.isSprinting(), "the running step ends");
		done(helper, player);
		helper.succeed();
	}

	@GameTest
	public void practiceBladesReachAtTheirStoppingDistance(final GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		var boxes = com.jaymospowers.core.LimbBoxes.of(player);
		for (Style style : List.of(Style.SWORD, Style.AXE, Style.MACE, Style.DAGGER, Style.RAPIER)) {
			var shadow = helper.spawn(com.jaymospowers.core.within.WithinPractice.SHADOW, new Vec3(4.5, 1, 4.1), EntitySpawnReason.MOB_SUMMONED);
			shadow.setItemInHand(InteractionHand.MAIN_HAND, stack(style));
			stand(helper, shadow, new Vec3(4.5, 1, 2.5 + shadow.stoppingDistance()), 180, stack(style));
			Swing.practice(shadow, player);
			Swing swing = Swing.of(shadow);
			Vec3[] before = new Vec3[2], after = new Vec3[2];
			swing.edge(swing.move.liveFrom() - 1, before);
			boolean hit = false;
			for (int tick = swing.move.liveFrom(); tick <= swing.move.liveTo() && !hit; tick++) {
				for (int step = 1; step <= BladeSweep.STEPS; step++) {
					swing.edge(tick - 1 + (float) step / BladeSweep.STEPS, after);
					if (BladeSweep.struckPart(boxes, player.getBoundingBox(), before, after) != null) {
						hit = true;
						break;
					}
					System.arraycopy(after, 0, before, 0, 2);
				}
			}
			check(helper, hit, "%s reaches a still player at %s", style, shadow.stoppingDistance());
			shadow.finish();
		}
		done(helper, player);
		helper.succeed();
	}

	@GameTest
	public void practiceHitsUseOnlyTheBoutPool(final GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		var shadow = helper.spawn(com.jaymospowers.core.within.WithinPractice.SHADOW, new Vec3(4.5, 1, 4.1), EntitySpawnReason.MOB_SUMMONED);
		shadow.partner(player);
		float health = player.getHealth();
		var source = shadow.damageSources().mobAttack(shadow);
		player.getAttribute(Attributes.ARMOR).setBaseValue(20);
		var event = net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.invoker();
		check(helper, !event.allowDamage(player, source, health), "armour absorbs part of a practice blow");
		check(helper, !shadow.isRemoved() && player.getHealth() == health, "practice hit leaves health intact");
		check(helper, !event.allowDamage(player, source, 1000), "even a decisive practice blow is cancelled");
		check(helper, shadow.isRemoved() && player.getHealth() == health && !player.getMainHandItem().isEmpty(), "draw leaves fighter intact");
		done(helper, player);
		helper.succeed();
	}

	@GameTest
	public void shadowsNeverLeaveWeapons(final GameTestHelper helper) {
		floor(helper);
		var level = helper.getLevel();
		for (int path = 0; path < 4; path++) {
			var shadow = helper.spawn(com.jaymospowers.core.within.WithinPractice.SHADOW, new Vec3(4.5, 1, 4.1), EntitySpawnReason.MOB_SUMMONED);
			shadow.setItemInHand(InteractionHand.MAIN_HAND, stack(Style.SWORD));
			switch (path) {
				case 0 -> shadow.hurtServer(level, shadow.damageSources().genericKill(), 1000);
				case 1 -> com.jaymospowers.core.wounds.Downed.knockOut(level, shadow, 20, true, "");
				case 2 -> com.jaymospowers.core.wounds.DroppedArms.knock(level, shadow, null);
				case 3 -> com.jaymospowers.core.Dismember.emptyHand(level, shadow, com.jaymospowers.core.Dismember.RIGHT_ARM);
			}
			check(helper, shadow.isRemoved() && shadow.getMainHandItem().isEmpty(), "ended shadow path %s", path);
			check(helper, level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, shadow.getBoundingBox().inflate(2)).isEmpty(),
				"no weapon on path %s", path);
		}
		helper.succeed();
	}

	@GameTest
	public void aTakenPracticeWeaponIsNeverReal(final GameTestHelper helper) {
		floor(helper);
		var level = helper.getLevel();
		var shadow = helper.spawn(com.jaymospowers.core.within.WithinPractice.SHADOW, new Vec3(4.5, 1, 4.1), EntitySpawnReason.MOB_SUMMONED);
		ItemStack own = stack(Style.SWORD);
		shadow.setItemInHand(InteractionHand.MAIN_HAND, own);
		check(helper, !own.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA), "the stack handed over is left alone");
		// as a spell that knows nothing of the figure does it: copied, the hand emptied, spawned from it or from the caster
		ItemStack taken = shadow.getMainHandItem().copy();
		check(helper, !taken.isEmpty(), "the figure holds it");
		shadow.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		shadow.spawnAtLocation(level, taken);
		dummy(helper).spawnAtLocation(level, taken.copy());
		var near = shadow.getBoundingBox().inflate(3);
		check(helper, level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, near, item -> !item.getItem().isEmpty()).isEmpty(),
			"no practice weapon to pick up");
		shadow.spawnAtLocation(level, own);
		check(helper, level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, near, item -> !item.getItem().isEmpty()).size() == 1,
			"a real one still drops");
		level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, near).forEach(net.minecraft.world.entity.Entity::discard);
		shadow.finish();
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void aPracticeFigureWalksIntoReach(final GameTestHelper helper) {
		floor(helper);
		// the far corner of a block, where a path ends too far off for a dagger
		ServerPlayer player = fighter(helper, new Vec3(4.85, 1, 1.15), 0, stack(Style.SWORD));
		var shadow = helper.spawn(com.jaymospowers.core.within.WithinPractice.SHADOW, new Vec3(4.5, 1, 6.5), EntitySpawnReason.MOB_SUMMONED);
		shadow.setItemInHand(InteractionHand.MAIN_HAND, stack(Style.DAGGER));
		double stop = shadow.stoppingDistance();
		helper.onEachTick(() -> {
			if (!shadow.isRemoved() && shadow.distanceToSqr(player) > stop * stop) {
				com.jaymospowers.core.within.WithinPractice.approach(shadow, player);
			}
		});
		helper.succeedWhen(() -> {
			check(helper, shadow.distanceToSqr(player) <= stop * stop, "still %s off, reach %s", Math.sqrt(shadow.distanceToSqr(player)), stop);
			shadow.finish();
		});
	}

	@GameTest
	public void aFinisherThatThrowsEndsTheirStroke(final GameTestHelper helper) {
		floor(helper);
		// a much stronger foe's, against one who doesn't keep their feet and one who does; then an even foe's
		for (int i = 0; i < 3; i++) {
			boolean strong = i < 2, thrown = i == 0;
			ServerPlayer a = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
			ServerPlayer b = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
			// Strength is Might here: 25 a level, and a throw takes a lead of 40
			a.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.STRENGTH, 200, strong ? 3 : 0));
			Swing.press(a);
			Swing.press(b);
			Swing.of(a).beat = 4;
			Footing.testFalls = i != 1;
			try {
				Stagger.hit(Swing.of(a), b, com.jaymospowers.core.LimbBoxes.TORSO);
			} finally {
				Footing.testFalls = null;
			}
			check(helper, Swing.busy(b) != thrown, "only a thrown foe loses the stroke at once (strong %s, thrown %s)", strong, thrown);
			check(helper, Stagger.reeling(b), "either way the blow staggers (strong %s)", strong);
			done(helper, a, b);
		}
		helper.succeed();
	}

	@GameTest
	public void replacementDoesNotInheritCombatTimers(final GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		ServerPlayer b = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		Swing.press(a);
		Swing.press(b);
		Ripostes.answer(a, Swing.of(b));
		Ripostes.answer(b, Swing.of(a));
		Stagger.hit(Swing.of(b), a, com.jaymospowers.core.LimbBoxes.TORSO);
		Posture.breakGuard(a, b, false);
		check(helper, Ripostes.ready(a) && Ripostes.locked(a) && Posture.broken(a), "old fighter carries timers");
		ServerPlayer replacement = someone(helper);
		replacement.setId(a.getId());
		replacement.tickCount = 0;
		check(helper, !Ripostes.ready(replacement) && !Ripostes.locked(replacement) && !Stagger.reeling(replacement)
			&& !Posture.broken(replacement), "same id, fresh fighter");
		done(helper, a, b);
		helper.succeed();
	}

	@GameTest
	public void delayedGuardCutsParryRecoil(final GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		ServerPlayer b = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		Guard.hold(b, true, GuardStance.MIDDLE);
		run(helper, 1, a, b);
		meet(helper, a, b);
		run(helper, Guard.PARRY_TICKS, a, b);
		check(helper, !Ripostes.locked(a) && Swing.of(a).recoil, "lock expired before recoil");
		Guard.hold(a, true, GuardStance.MIDDLE);
		run(helper, 1, a, b);
		check(helper, Guard.guards(a), "guard cuts the remaining parry recoil");
		done(helper, a, b);
		helper.succeed();
	}

	@GameTest
	public void parryingAnAnswerContinuesTheDuel(final GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		ServerPlayer b = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		Guard.hold(b, true, GuardStance.MIDDLE);
		run(helper, 1, a, b);
		meet(helper, a, b);
		check(helper, Ripostes.locked(a) && Ripostes.ready(b), "only the parrying fighter can answer");
		Guard.hold(a, true, GuardStance.MIDDLE);
		run(helper, 1, a, b);
		check(helper, Guard.guards(a), "the parried fighter can raise their guard immediately");
		int before = Feathers.view(a).spendable();
		Swing.press(b);
		Swing answer = Swing.of(b);
		check(helper, answer != null && answer.riposteDepth == 1, "clicking answers instead of bashing");
		Guard.up(a).take(answer, a.getEyePosition());
		check(helper, Feathers.view(a).spendable() < before && Ripostes.ready(a), "parrying the answer costs wind and passes the reply back");
		done(helper, a, b);
		helper.succeed();
	}

	@GameTest
	public void practiceUsesTheSavedClipsAtFullSpeed(final GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		var shadow = helper.spawn(com.jaymospowers.core.within.WithinPractice.SHADOW, new Vec3(4.5, 1, 4.1), EntitySpawnReason.MOB_SUMMONED);
		stand(helper, shadow, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		Strings.save(player, Style.SWORD, List.of(2, 2, 0, 0, 1, -1, -1, -1, -1, -1));
		Swing.practice(shadow, player);
		Swing swing = Swing.of(shadow);
		for (int index : new int[] {2, 2, 0, 1}) {
			Move move = Style.SWORD.moves[index];
			check(helper, swing.move == move && swing.start == shadow.tickCount, "the saved clip starts on the previous clip's last tick");
			run(helper, move.duration() - 1, shadow);
			check(helper, swing.state == Swing.State.ATTACK && swing.move == move, "the clip plays at real speed");
			run(helper, 1, shadow);
		}
		check(helper, swing.state == Swing.State.RECOVERY, "practice ends in recovery after four strokes");
		shadow.discard();
		done(helper, player, shadow);
		helper.succeed();
	}

	@GameTest
	public void attackWithTheGuardUpShoves(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = ready(helper, someone(helper), new Vec3(4.5, 1.0, 2.5), 0.0F, stack(Style.GREATSWORD));
		final LivingEntity b = dummy(helper);
		stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
		Guard.hold(a, true, GuardStance.MIDDLE);
		run(helper, 2, a, b);
		Swing.press(a);
		check(helper, !Swing.busy(a) && Guard.guards(a), "with the guard up a click isn't a stroke");
		run(helper, GuardStance.BASH_LANDS, a, b);
		check(helper, b.getDeltaMovement().z > 0.3 && b.getHealth() == b.getMaxHealth(), "the bash shoves and doesn't wound: %s", b.getDeltaMovement());
		run(helper, 10, a, b);
		Swing.press(a);
		check(helper, Swing.busy(a), "with the bash spent a click is a stroke out of the guard");
		done(helper, a, b);
		helper.succeed();
	}

	@GameTest
	public void anArrowIsTurnedOnlyByTheBlade(final GameTestHelper helper) {
		floor(helper);
		for (final boolean low : new boolean[] {false, true}) {
			final LivingEntity b = dummy(helper);
			stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(Style.SWORD));
			Guard.hold(b, true, GuardStance.MIDDLE);
			run(helper, 20, b);
			final Arrow arrow = helper.spawn(EntityTypes.ARROW, new Vec3(4.5, low ? 1.3 : 2.2, 3.7), EntitySpawnReason.MOB_SUMMONED);
			arrow.setDeltaMovement(0.0, 0.0, helper.absoluteVec(new Vec3(0, 0, 1)).z > helper.absoluteVec(Vec3.ZERO).z ? 2.0 : -2.0);
			b.hurtServer((ServerLevel) b.level(), b.damageSources().arrow(arrow, null), 3.0F);
			final boolean met = b.getHealth() == b.getMaxHealth();
			arrow.discard();
			done(helper, b);
			b.discard();
			check(helper, met != low, "an arrow at the chest meets the blade, one at the shins doesn't: low %s, met %s", low, met);
		}
		helper.succeed();
	}

	static Zombie swordsman(GameTestHelper helper, double y, boolean facingBack) {
		Vec3 at = new Vec3(4.5, y, facingBack ? 4.1 : 2.5);
		Zombie body = helper.spawn(EntityTypes.ZOMBIE, at, EntitySpawnReason.MOB_SUMMONED);
		body.setBaby(false);
		body.setLeftHanded(false);
		body.tickCount = 100;
		stand(helper, body, at, facingBack ? 180 : 0, stack(Style.SWORD));
		return body;
	}

	@GameTest
	public void zombieGoalUsesOneHitPath(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = someone(helper);
		Zombie mob = swordsman(helper, 1, false);
		try {
			ready(helper, player, new Vec3(4.5, 1, 3.8), 180, stack(Style.SWORD));
			helper.getLevel().addNewPlayer(player);
			ArmedHumanoids.testEnabled = false;
			check(helper, !ArmedHumanoids.nearby(mob), "switch off");
			ArmedHumanoids.testEnabled = true;
			check(helper, ArmedHumanoids.nearby(mob), "near player");
			var goal = new ZombieAttackGoal(mob, 1, false);
			mob.setTarget(player);
			check(helper, mob.getTarget() == player, "player accepted as target");
			check(helper, mob.isWithinMeleeAttackRange(player), "within reach");
			check(helper, mob.getSensing().hasLineOfSight(player), "visible");
			goal.tick();
			check(helper, Swing.busy(mob) && player.getHealth() == player.getMaxHealth(), "wind-up replaces vanilla damage");
			run(helper, 4, mob, player);
			Guard.hold(player, true, GuardStance.MIDDLE);
			run(helper, 8, mob, player);
			check(helper, Guard.up(player) != null && Guard.up(player).parried, "player parries zombie");
			goal.stop();
			done(helper, mob, player);
			player.snapTo(mob.getX() + 6, mob.getY(), mob.getZ(), 0, 0);
			Zombie other = swordsman(helper, 1, true);
			stand(helper, other, new Vec3(4.5, 1, 5.2), 180, stack(Style.SWORD));
			mob.setTarget(other);
			other.setTarget(mob);
			var left = new ZombieAttackGoal(mob, 1, false);
			var right = new ZombieAttackGoal(other, 1, false);
			left.tick();
			right.tick();
			Swing x = Swing.of(mob), y = Swing.of(other);
			check(helper, x != null && y != null, "both goals start a cut at blade range");
			run(helper, 12, mob, other);
			check(helper, x.recoil && y.recoil, "the goals put both blades into a clash");
			left.stop();
			right.stop();
			done(helper, mob, other);
			other.discard();
			// (far over every test: the ones beside this have players of their own)
			mob.snapTo(mob.getX(), mob.getY() + 1000, mob.getZ(), 0, 0);
			check(helper, !ArmedHumanoids.nearby(mob), "distant fight uses vanilla");
		} finally {
			ArmedHumanoids.testEnabled = null;
			mob.discard();
			helper.getLevel().removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
		}
		helper.succeed();
	}

	@GameTest
	public void zombieSwordContacts(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		BladeBind.test = false;
		try {
			contactBouts(helper);
		} finally {
			BladeBind.test = null;
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	static ServerPlayer watch(GameTestHelper helper) {
		ServerPlayer viewer = fighter(helper, new Vec3(7, 1, 7), 0, stack(Style.SWORD));
		helper.getLevel().addNewPlayer(viewer);
		ArmedHumanoids.testArmed = true;
		return viewer;
	}

	static void unwatch(GameTestHelper helper, ServerPlayer viewer) {
		ArmedHumanoids.testArmed = null;
		helper.getLevel().removePlayerImmediately(viewer, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
	}

	private static void contactBouts(GameTestHelper helper) {
		for (int i = 0; i < 5; i++) {
			boolean player = i == 3 || i == 4;
			LivingEntity a = player ? fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD)) : swordsman(helper, 1, false);
			Mob b = armed(helper, EntityTypes.SKELETON, new Vec3(4.5, 1, 4.1), 180, Style.SWORD);
			b.setTarget(a);
			if (a instanceof Mob mob) {
				mob.setTarget(b);
			}
			if (i == 2 || i == 4) {
				stand(helper, b, new Vec3(4.5, 1, 5.2), 180, stack(Style.SWORD));
			}
			if (i == 1) {
				ArmedHumanoids.fight(b, false);
				run(helper, 15, a, b);
			}
			if (a instanceof ServerPlayer p) {
				Swing.press(p);
			} else {
				ArmedHumanoids.fight((Mob) a, true);
			}
			Swing first = Swing.of(a);
			boolean clash = i == 2 || i == 4;
			if (clash) {
				b.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(a.getAttributeValue(Attributes.ATTACK_DAMAGE));
				ArmedHumanoids.fight(b, true);
			}
			Swing second = Swing.of(b);
			run(helper, 4, a, b);
			if (!clash && i != 1) {
				ArmedHumanoids.fight(b, false);
			}
			run(helper, 8, a, b);
			check(helper, b.getHealth() == b.getMaxHealth(), "defender unhurt in bout %s", i);
			if (clash) {
				check(helper, first.recoil && second.recoil, "equal blades clash in bout %s", i);
			} else {
				check(helper, Guard.up(b) != null && Guard.up(b).parried == (i != 1) && first.recoil, "block or fresh parry in bout %s", i);
			}
			done(helper, a, b);
			if (!player) {
				a.discard();
			}
			b.discard();
		}
	}

	static Mob armed(GameTestHelper helper, EntityType<? extends Mob> type, Vec3 at, float yaw, Style style) {
		Mob body = helper.spawn(type, at, EntitySpawnReason.MOB_SUMMONED);
		body.setBaby(false);
		body.setLeftHanded(false);
		body.tickCount = 100;
		stand(helper, body, at, yaw, stack(style));
		return body;
	}

	@GameTest
	public void armedRoster(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		try {
			ArmedHumanoids.testEnabled = true;
			var kinds = List.of(EntityTypes.ZOMBIE, EntityTypes.HUSK, EntityTypes.ZOMBIE_VILLAGER, EntityTypes.DROWNED,
				EntityTypes.ZOMBIFIED_PIGLIN, EntityTypes.SKELETON, EntityTypes.WITHER_SKELETON, EntityTypes.BOGGED,
				EntityTypes.PARCHED, EntityTypes.STRAY, EntityTypes.PIGLIN, EntityTypes.PIGLIN_BRUTE, EntityTypes.VINDICATOR);
			for (var kind : kinds) {
				Mob mob = armed(helper, kind, new Vec3(4.5, 1, 2.5), 0, Style.SWORD);
				ArmedHumanoids.testArmed = false;
				check(helper, ArmedHumanoids.nearby(mob) == (kind == EntityTypes.ZOMBIE), "legacy sword switch %s", kind);
				mob.setItemInHand(InteractionHand.MAIN_HAND, stack(Style.AXE));
				check(helper, !ArmedHumanoids.nearby(mob), "legacy excludes axe %s", kind);
				ArmedHumanoids.testArmed = true;
				check(helper, ArmedHumanoids.nearby(mob), "armed adult %s", kind);
				mob.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
				check(helper, !ArmedHumanoids.nearby(mob), "bow stays vanilla %s", kind);
				mob.discard();
			}
			Zombie child = swordsman(helper, 1, false);
			child.setBaby(true);
			check(helper, !ArmedHumanoids.nearby(child), "baby stays vanilla");
			child.discard();
		} finally {
			ArmedHumanoids.testEnabled = null;
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	@GameTest
	public void armedGoalCycles(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		Zombie mob = swordsman(helper, 1, false);
		var goal = new ZombieAttackGoal(mob, 1, false);
		try {
			mob.setTarget(viewer);
			goal.tick();
			run(helper, 1, mob);
			check(helper, !Guard.guards(mob), "no guard during chase");
			stand(helper, viewer, new Vec3(4.5, 1, 4), 180, stack(Style.SWORD));
			Mob bystander = swordsman(helper, 1, true);
			check(helper, !BladeSweep.mayStrike(mob, bystander) && BladeSweep.mayStrike(mob, viewer), "only the target");
			bystander.discard();
			int starts = 0, guarded = 0;
			viewer.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
			viewer.setHealth(1000);
			for (int i = 0; i < 130; i++) {
				boolean idle = !Swing.busy(mob);
				goal.tick();
				if (idle && Swing.busy(mob)) {
					check(helper, starts == 0 || guarded >= ArmedHumanoids.REST - 1, "guard between strokes: %s", guarded);
					starts++;
					guarded = 0;
				}
				run(helper, 1, mob, viewer);
				if (!Swing.busy(mob) && Guard.guards(mob)) {
					guarded++;
				}
			}
			check(helper, starts >= 3, "several goal cycles: %s", starts);
		} finally {
			goal.stop();
			mob.discard();
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	@GameTest
	public void weaponAndInterruption(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		// The pack's quarterstaff is tagged as a sword and guesses POLEARM. Exercise the reader's STAFF selection too.
		var staff = stack(Style.STAFF).getItem();
		var previous = GoreOverrides.weapon(staff);
		GoreOverrides.setWeapon(BuiltInRegistries.ITEM.getKey(staff), java.util.Optional.of(WeaponKind.STAFF));
		try {
			LivingEntity foe = dummy(helper);
			foe.setHealth(foe.getMaxHealth());
			for (Style style : Style.WEAPONS) {
				Mob mob = armed(helper, EntityTypes.WITHER_SKELETON, new Vec3(4.5, 1, 2.5), 0, style);
				mob.setTarget(foe);
				ArmedHumanoids.testArmed = false;
				check(helper, !ArmedHumanoids.nearby(mob), "off for %s", style);
				ArmedHumanoids.testArmed = true;
				check(helper, ArmedHumanoids.nearby(mob), "eligible %s", style);
				new net.minecraft.world.entity.ai.goal.MeleeAttackGoal((net.minecraft.world.entity.PathfinderMob) mob, 1, false).tick();
				check(helper, Swing.busy(mob) && Swing.of(mob).style == style, "stroke %s", style);
				run(helper, 2, mob);
				var snapshot = Swing.of(mob).phase();
				check(helper, snapshot.elapsed() == 2 && snapshot.style() == style.ordinal(), "late viewer sees current phase");
				long now = mob.level().getGameTime();
				switch (style) {
					case AXE -> com.jaymospowers.core.Wrestle.stun(mob, 20);
					case MACE -> mob.setAttached(com.jaymospowers.core.wounds.Downed.DOWNED, now);
					case SPEAR -> mob.setAttached(com.jaymospowers.power.chrono.ChronoFlow.STUN, now + 20);
					case DAGGER -> mob.setAttached(com.jaymospowers.core.wounds.Tripped.TRIP,
						new com.jaymospowers.core.wounds.Tripped.Trip(now, 20, true));
					case GREATSWORD -> mob.setNoAi(true);
					case RAPIER -> {
						check(helper, com.jaymospowers.power.web.KitchenCompat.knockBackLimp(mob, 0, 0.2, 0), "mob goes limp");
						check(helper, ArmedHumanoids.disabled(mob), "limp body cannot act");
					}
					default -> com.jaymospowers.power.darktide.DarktideStatus.stun(mob, 20);
				}
				run(helper, 12, mob);
				check(helper, !Swing.busy(mob) && foe.getHealth() == foe.getMaxHealth(), "stun interrupts %s", style);
				mob.discard();
			}
			Zombie guard = swordsman(helper, 1, false);
			guard.setTarget(foe);
			ArmedHumanoids.fight(guard, false);
			run(helper, 2, guard);
			check(helper, Guard.guards(guard), "raised");
			guard.setNoAi(true);
			run(helper, 1, guard);
			check(helper, !Guard.guards(guard), "guard down with AI stopped");
			guard.discard();
			foe.discard();
		} finally {
			GoreOverrides.setWeapon(BuiltInRegistries.ITEM.getKey(staff), previous);
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	@GameTest
	public void piglinBrainAndSpear(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		try {
			stand(helper, viewer, new Vec3(4.5, 1, 4), 180, stack(Style.SWORD));
			for (var kind : List.of(EntityTypes.PIGLIN, EntityTypes.PIGLIN_BRUTE)) {
				Mob mob = armed(helper, kind, new Vec3(4.5, 1, 2.5), 0, kind == EntityTypes.PIGLIN ? Style.SPEAR : Style.AXE);
				var brain = mob.getBrain();
				brain.setMemory(MemoryModuleType.ATTACK_TARGET, viewer);
				brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,
					new net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities(helper.getLevel(), mob, List.of(viewer)));
				var action = ArmedHumanoids.brain(net.minecraft.world.entity.ai.behavior.MeleeAttack.create(20), 20);
				check(helper, action.trigger(helper.getLevel(), mob, 0) && Swing.busy(mob), "piglin winds up");
				check(helper, brain.hasMemoryValue(MemoryModuleType.ATTACK_COOLING_DOWN), "brain cooldown");
				check(helper, !action.trigger(helper.getLevel(), mob, 1), "one attack at a time");
				mob.discard();
			}
			Zombie mob = swordsman(helper, 1, false);
			mob.setTarget(viewer);
			mob.setItemInHand(InteractionHand.MAIN_HAND, stack(Style.SPEAR));
			var charge = new net.minecraft.world.entity.ai.goal.SpearUseGoal<>(mob, 1, 1, 10, 2);
			check(helper, !charge.canUse(), "spear yields to melee");
			ArmedHumanoids.testArmed = false;
			check(helper, charge.canUse() && !ArmedHumanoids.nearby(mob), "vanilla spear charge restored");
			mob.discard();
		} finally {
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	@GameTest
	public void orderedPeople(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = fighter(helper, new Vec3(4.5, 1, 3.8), 180, stack(Style.SWORD));
		helper.getLevel().addNewPlayer(viewer);
		viewer.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
		check(helper, !ArmedHumanoids.peopleEnabled(), "armed_people starts off");
		check(helper, ArmedHumanoids.weaponStyled(stack(Style.SWORD)) && !ArmedHumanoids.weaponTwoHanded(stack(Style.SWORD))
			&& !ArmedHumanoids.weaponHeavy(stack(Style.SWORD)) && ArmedHumanoids.weaponReach(stack(Style.SWORD)) > 2.0, "sword facts");
		check(helper, ArmedHumanoids.weaponHeavy(stack(Style.AXE)) && ArmedHumanoids.weaponTwoHanded(stack(Style.SPEAR))
			&& ArmedHumanoids.weaponTwoHanded(stack(Style.GREATSWORD)) && ArmedHumanoids.weaponHeavy(stack(Style.GREATSWORD))
			&& ArmedHumanoids.weaponReach(stack(Style.SPEAR)) > ArmedHumanoids.weaponReach(stack(Style.SWORD))
			&& !ArmedHumanoids.weaponStyled(ItemStack.EMPTY), "heavy and two-handed facts");
		ArmedHumanoids.testPeople = false;
		try {
			Mob offMob = armed(helper, EntityTypes.VILLAGER, new Vec3(4.5, 1, 2.5), 0, Style.SWORD);
			check(helper, !ArmedHumanoids.peopleNearby(offMob) && !ArmedHumanoids.person(offMob, viewer, true, (a, b) -> true),
				"switch off leaves people alone");
			offMob.discard();
			ArmedHumanoids.testPeople = true;
			for (boolean player : new boolean[] {true, false}) {
				// Villager is not in supported(), so this proves ordered() works on its own.
				Mob person = armed(helper, EntityTypes.VILLAGER, new Vec3(4.5, 1, 2.5), 0, Style.SWORD);
				LivingEntity foe = player ? viewer : armed(helper, EntityTypes.VILLAGER, new Vec3(4.5, 1, 3.8), 180, Style.SWORD);
				if (!player) {
					viewer.snapTo(person.getX() + 6, person.getY(), person.getZ(), 0, 0);
				}
				boolean[] allowed = {true};
				check(helper, ArmedHumanoids.person(person, foe, true, (a, b) -> allowed[0]) && Swing.busy(person), "ordered stroke");
				check(helper, ArmedHumanoids.striking(person), "ordered person reports striking");
				check(helper, !BladeSweep.mayStrike(person, player ? person : viewer), "no bystander");
				allowed[0] = false;
				run(helper, 1, person, foe);
				check(helper, !Swing.busy(person), "revoked during windup");
				allowed[0] = true;
				run(helper, 12, person, foe);
				float health = foe.getHealth();
				ArmedHumanoids.person(person, foe, true, (a, b) -> true);
				check(helper, Swing.busy(person) && BladeSweep.mayStrike(person, foe), "second order can hit");
				var stroke = Swing.of(person);
				run(helper, 4, person, foe);
				if (player) {
					Guard.hold(foe, true, GuardStance.MIDDLE);
				}
				run(helper, 8, person, foe);
				if (player) {
					check(helper, Guard.up(foe) != null && Guard.up(foe).parried && stroke.recoil, "player parries ordered stroke");
				} else {
					check(helper, foe.getHealth() < health, "ordered hit, struck=%s recoil=%s", stroke.struck.contains(foe), stroke.recoil);
					check(helper, person.getMainHandItem().getDamageValue() == 0, "ordered hit does not wear weapon");
				}
				done(helper, person, foe);
				person.discard();
				if (!player) {
					foe.discard();
				}
			}
			// Ordered guard blocks without wearing the weapon, and allied duel partners may still strike when permitted.
			Mob a = armed(helper, EntityTypes.VILLAGER, new Vec3(4.5, 1, 2.5), 0, Style.SWORD);
			Mob b = armed(helper, EntityTypes.VILLAGER, new Vec3(4.5, 1, 3.8), 180, Style.SWORD);
			var board = helper.getLevel().getScoreboard();
			var team = board.addPlayerTeam("cr8_ordered_team");
			try {
				board.addPlayerToTeam(a.getScoreboardName(), team);
				board.addPlayerToTeam(b.getScoreboardName(), team);
				check(helper, a.isAlliedTo(b), "same team");
				ArmedHumanoids.person(b, a, false, (m, t) -> t == a);
				run(helper, 15, a, b);
				ArmedHumanoids.person(a, b, true, (m, t) -> t == b);
				for (int i = 0; i < 12; i++) {
					ArmedHumanoids.person(b, a, false, (m, t) -> t == a);
					run(helper, 1, a, b);
				}
				check(helper, b.getHealth() == b.getMaxHealth() && Swing.of(a).recoil, "ordered person blocks allied partner");
				check(helper, b.getMainHandItem().getDamageValue() == 0, "ordered block does not wear weapon");
				done(helper, a, b);
			} finally {
				board.removePlayerTeam(team);
				a.discard();
				b.discard();
			}
		} finally {
			ArmedHumanoids.testPeople = null;
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	/** The piglin's own brain and legs, from across the floor at a slant: it has to walk in to where its blade lands. */
	@GameTest(environment = "jaymospowers-test:armed_piglins", maxTicks = 1200)
	public void piglinsWalkInToHit(GameTestHelper helper) {
		pen(helper);
		ServerPlayer viewer = watch(helper);
		LivingEntity foe = dummy(helper);
		var styles = List.of(Style.SPEAR, Style.AXE, Style.SWORD);
		Mob[] piglin = new Mob[1];
		int[] at = {0, 0};
		helper.onEachTick(() -> {
			if (at[0] == styles.size()) {
				return;
			}
			Style style = styles.get(at[0]);
			if (piglin[0] == null) {
				stand(helper, foe, new Vec3(6, 1, 6), 135, ItemStack.EMPTY);
				var one = (net.minecraft.world.entity.monster.piglin.AbstractPiglin) armed(helper,
					style == Style.AXE ? EntityTypes.PIGLIN_BRUTE : EntityTypes.PIGLIN, new Vec3(1.5, 1, 1.5), -45, style);
				one.setImmuneToZombification(true);
				one.setPersistenceRequired();
				piglin[0] = one;
			}
			// (it is cross with the mannequin, not with whoever watches)
			piglin[0].getBrain().setMemory(MemoryModuleType.ANGRY_AT, foe.getUUID());
			at[1]++;
			boolean hit = foe.getHealth() < foe.getMaxHealth();
			if (!hit && at[1] < 300) {
				return;
			}
			double off = piglin[0].distanceTo(foe);
			piglin[0].discard();
			piglin[0] = null;
			if (!hit) {
				at[0] = styles.size();
				foe.discard();
				unwatch(helper, viewer);
				throw helper.assertionException("a piglin with %s lands a blow (ended %s blocks off)", style, off);
			}
			JaymosPowers.LOGGER.info("piglin with {} hit after {} ticks from {} blocks", style, at[1], off);
			at[0]++;
			at[1] = 0;
			if (at[0] == styles.size()) {
				foe.discard();
				unwatch(helper, viewer);
				helper.succeed();
			}
		});
	}

	/** The floor with a wall round it. */
	private static void pen(GameTestHelper helper) {
		for (int x = -1; x < 9; x++) {
			for (int z = -1; z < 9; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
				for (int y = 1; y < 4 && (x < 0 || z < 0 || x > 7 || z > 7); y++) {
					helper.setBlock(x, y, z, Blocks.GLASS);
				}
			}
		}
	}

	/** Another mod's say comes before the stroke, and a raised shield takes the place of the blade's guard. */
	@GameTest
	public void othersMayHoldAFighterBack(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		Zombie mob = swordsman(helper, 1, false);
		try {
			stand(helper, viewer, new Vec3(4.5, 1, 4), 180, stack(Style.SWORD));
			mob.setTarget(viewer);
			var goal = new ZombieAttackGoal(mob, 1, false);
			MeleeVeto.held = mob;
			MeleeVeto.asked = 0;
			goal.tick();
			check(helper, MeleeVeto.asked == 1 && !Swing.busy(mob), "the veto is asked first and holds");
			ArmedHumanoids.fight(mob, false);
			run(helper, 2, mob);
			check(helper, Guard.guards(mob), "blade up");
			mob.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
			mob.startUsingItem(InteractionHand.OFF_HAND);
			goal.tick();
			run(helper, 1, mob);
			check(helper, !Guard.guards(mob), "blade down behind a shield");
			mob.stopUsingItem();
			MeleeVeto.held = null;
			goal.tick();
			check(helper, Swing.busy(mob) && ArmedHumanoids.striking(mob), "the stroke comes once nobody objects");
		} finally {
			MeleeVeto.held = null;
			mob.discard();
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	/** Strokes keep what the mob's own attack does: Wither, a blow at its own kind when that's its target, and no wear. */
	@GameTest
	public void strokesKeepTheMobsOwnWays(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		try {
			LivingEntity foe = dummy(helper);
			foe.setHealth(foe.getMaxHealth());
			Mob skeleton = armed(helper, EntityTypes.WITHER_SKELETON, new Vec3(4.5, 1, 2.5), 0, Style.SWORD);
			skeleton.setTarget(foe);
			check(helper, ArmedHumanoids.fight(skeleton, true), "stroke begins");
			run(helper, 12, skeleton);
			check(helper, foe.getHealth() < foe.getMaxHealth(), "stroke lands");
			var wither = foe.getEffect(net.minecraft.world.effect.MobEffects.WITHER);
			check(helper, wither != null && wither.getDuration() > 150, "and withers");
			check(helper, skeleton.getMainHandItem().getDamageValue() == 0, "a hit doesn't wear the mob's sword");
			done(helper, skeleton);
			skeleton.discard();
			foe.discard();

			Mob turned = armed(helper, EntityTypes.VINDICATOR, new Vec3(4.5, 1, 2.5), 0, Style.AXE);
			Mob pillager = helper.spawn(EntityTypes.PILLAGER, new Vec3(4.5, 1, 4), EntitySpawnReason.MOB_SUMMONED);
			stand(helper, pillager, new Vec3(4.5, 1, 4), 180, new ItemStack(Items.CROSSBOW));
			check(helper, turned.isAlliedTo(pillager) && !BladeSweep.mayStrike(turned, pillager), "its friend is safe");
			turned.setTarget(pillager);
			check(helper, ArmedHumanoids.fight(turned, true), "turned on its own");
			run(helper, 16, turned);
			check(helper, pillager.getHealth() < pillager.getMaxHealth(), "the blow lands on its old friend");
			done(helper, turned);
			turned.discard();
			pillager.discard();

			Zombie a = swordsman(helper, 1, false), b = swordsman(helper, 1, true);
			a.setTarget(b);
			b.setTarget(a);
			ArmedHumanoids.fight(b, false);
			run(helper, 15, a, b);
			ArmedHumanoids.fight(a, true);
			for (int i = 0; i < 12; i++) {
				run(helper, 1, a, b);
				ArmedHumanoids.fight(b, false);
			}
			check(helper, b.getHealth() == b.getMaxHealth() && Swing.of(a).recoil, "blocked");
			check(helper, b.getMainHandItem().getDamageValue() == 0, "a block doesn't wear the mob's sword");
			done(helper, a, b);
			a.discard();
			b.discard();
		} finally {
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	/** Sixty bodies fight in the world's own ticks, first with vanilla's attacks and then with strokes, each whole server tick timed. */
	@GameTest(environment = "jaymospowers-test:armed_crowd", maxTicks = 1200)
	public void sixtyMixedFighters(GameTestHelper helper) {
		pen(helper);
		ServerPlayer viewer = watch(helper);
		int[] tick = {0};
		Crowd[] crowd = new Crowd[1];
		long[] means = new long[3];
		helper.onEachTick(() -> {
			int phase = tick[0] / Crowd.TICKS, in = tick[0]++ % Crowd.TICKS;
			if (phase >= 3) {
				return;
			}
			try {
				if (in == 0) {
					ArmedHumanoids.testArmed = phase >= 1;
					// (the third round: every one of them a master, reading each stroke)
					Fencer.test = MonsterBlows.test = phase == 2 ? true : null;
					Fencer.testStep = phase == 2 ? 3 : null;
					crowd[0] = new Crowd(helper);
				}
				crowd[0].tick(in);
				if (in == Crowd.TICKS - 1) {
					means[phase] = crowd[0].end(helper, phase >= 1);
					if (phase == 2) {
						Fencer.test = MonsterBlows.test = null;
						Fencer.testStep = null;
						unwatch(helper, viewer);
						// (the first round also warms the server up, so the two means only compare roughly)
						JaymosPowers.LOGGER.info("60 mixed fighters, mean ns/tick: vanilla {}, strokes {}, masters {}", means[0], means[1], means[2]);
						check(helper, Math.max(means[1], means[2]) < 50_000_000L, "a server tick keeps to its time with strokes: %s, %s ns", means[1], means[2]);
						helper.succeed();
					}
				}
			} catch (RuntimeException e) {
				tick[0] = 3 * Crowd.TICKS;
				Fencer.test = MonsterBlows.test = null;
				Fencer.testStep = null;
				crowd[0].clear();
				unwatch(helper, viewer);
				throw e;
			}
		});
	}

	private static final class Crowd {
		static final int WARM = 60, TICKS = 300;
		final Mob[] bodies = new Mob[60];
		final int[] starts = new int[60];
		final boolean[] busy = new boolean[60];
		final double[] walked = new double[60];
		final Vec3[] last = new Vec3[60];
		final long[] times = new long[TICKS - WARM];

		Crowd(GameTestHelper helper) {
			var kinds = List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.HUSK, EntityTypes.WITHER_SKELETON,
				EntityTypes.STRAY, EntityTypes.ZOMBIFIED_PIGLIN);
			for (int i = 0; i < 60; i++) {
				int pair = i / 2;
				boolean back = i % 2 != 0;
				Mob body = armed(helper, kinds.get(i % kinds.size()), new Vec3(1 + pair % 6, 1, 1 + pair / 6 + (back ? 1.7 : 0)), back ? 180 : 0,
					Style.WEAPONS.get(i % Style.WEAPONS.size()));
				body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100000);
				body.setHealth(body.getMaxHealth());
				body.setPersistenceRequired();
				this.bodies[i] = body;
				this.last[i] = body.position();
			}
		}

		void tick(int in) {
			if (in >= WARM) {
				this.times[in - WARM] = helperTickNanos(this.bodies[0]);
			}
			for (int i = 0; i < 60; i++) {
				Mob body = this.bodies[i];
				body.setTarget(this.bodies[i ^ 1]);
				boolean now = Swing.busy(body);
				if (now && !this.busy[i]) {
					this.starts[i]++;
				}
				this.busy[i] = now;
				this.walked[i] += body.position().distanceTo(this.last[i]);
				this.last[i] = body.position();
			}
		}

		private static long helperTickNanos(Mob body) {
			var server = body.level().getServer();
			return server.getTickTimesNanos()[Math.floorMod(server.getTickCount() - 1, server.getTickTimesNanos().length)];
		}

		void clear() {
			for (Mob body : this.bodies) {
				if (body != null) {
					body.discard();
				}
			}
		}

		/** Clears them away; the mean time of a tick. */
		long end(GameTestHelper helper, boolean strokes) {
			int slowest = 0, moved = 0, fought = 0, armed = 0;
			for (int t = 1; t < this.times.length; t++) {
				slowest = this.times[t] > this.times[slowest] ? t : slowest;
			}
			for (int i = 0; i < 60; i++) {
				moved += this.walked[i] > 0.5 ? 1 : 0;
				armed += Style.of(this.bodies[i].getMainHandItem()) != null ? 1 : 0;
				fought += this.starts[i] >= 2 ? 1 : 0;
			}
			long most = this.times[slowest], mean = (long) java.util.Arrays.stream(this.times).average().orElseThrow();
			java.util.Arrays.sort(this.times);
			JaymosPowers.LOGGER.info("60 mixed fighters, strokes {}: {} strokes by {} of them (starts {}), {} still armed, {} walked, whole server tick ns mean {} p95 {} max {} (tick {})",
				strokes, java.util.Arrays.stream(this.starts).sum(), fought, java.util.Arrays.toString(this.starts), armed, moved, mean, this.times[this.times.length * 95 / 100], most, slowest);
			clear();
			check(helper, moved >= 50, "%s of them walked", moved);
			check(helper, strokes ? fought >= 50 : java.util.Arrays.stream(this.starts).sum() == 0, "%s of them kept striking", fought);
			return mean;
		}
	}
}
