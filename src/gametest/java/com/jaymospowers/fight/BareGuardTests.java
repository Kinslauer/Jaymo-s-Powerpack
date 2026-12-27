package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.ready;
import static com.jaymospowers.fight.GuardTests.run;
import static com.jaymospowers.fight.GuardTests.someone;
import static com.jaymospowers.fight.GuardTests.stack;

import com.jaymospowers.boxing.BoxingGear;
import com.jaymospowers.boxing.Wrists;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.Wounds;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** The guard of bare arms ({@link Guard}): the forearms stop what meets them, in the Arrow Slit, the Long Guard and the Bastion. */
public final class BareGuardTests {
	/** Aimed at the head, the chest, the belly and the legs (degrees down). */
	private static final float[] AIMS = {-20.0F, 0.0F, 25.0F, 45.0F};
	private static final GuardStance[] LINES = {GuardStance.HIGH, GuardStance.MIDDLE, GuardStance.LOW};

	/** A real player in the world, bare-handed and whole, facing -z ({@link MonsterBlowTests#real}). */
	private static ServerPlayer boxer(GameTestHelper helper) {
		ServerPlayer player = MonsterBlowTests.real(helper);
		player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		return again(helper, player);
	}

	private static ServerPlayer again(GameTestHelper helper, ServerPlayer player) {
		int now = player.tickCount;
		ready(helper, player, new Vec3(4.5, 1.0, 3.9), 180.0F, ItemStack.EMPTY);
		player.tickCount = Math.max(now, 100) + 200; // (never back: what wore or broke the guard before is long past)
		player.damageCooldownTime = 0;
		player.removeAttached(Dismember.MISSING);
		Wounds.healAll(player);
		Feathers.fill(player);
		return player;
	}

	private static void gone(GameTestHelper helper, ServerPlayer player) {
		done(helper, player);
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	/** Throws {@code move} of {@code theirs} at {@code b}, held in {@code stance}: 0 met, 1 cut, 2 neither. */
	private static int bout(GameTestHelper helper, ServerPlayer a, ServerPlayer b, Style theirs, Move move, GuardStance stance, float aim) {
		ready(helper, a, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(theirs));
		a.setXRot(aim);
		again(helper, b);
		Guard.hold(b, true, stance);
		run(helper, 20, a, b);
		check(helper, Guard.bare(b), "bare arms come up in %s", stance);
		float whole = b.getHealth();
		Swing.press(a);
		Swing swing = Swing.of(a);
		swing.begin(move);
		run(helper, move.duration(), a, b);
		// (the ground throws a stroke back too, so ask the guard: only a block wears the stance)
		int got = Posture.wear(b) > 0.0F || Posture.broken(b) ? 0 : swing.struck.contains(b) ? 1 : 2;
		// (one that lands may take the head off, and a death has set the health anew by now: only the others are held to it)
		check(helper, got == 1 || b.getHealth() == whole, "a blow met or missed does no harm: %s in %s, %s of %s", theirs, stance, b.getHealth(), whole);
		done(helper, a, b);
		return got;
	}

	/** Every weapon's strokes and every punch against the three guards; what's stopped is written to the log as a table. */
	@GameTest(maxTicks = 200)
	public void theForearmsStopWhatMeetsThem(GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = someone(helper), b = boxer(helper);
		// stopped, cut and missed, by guard and by where the blow is aimed
		int[][][] tally = new int[LINES.length][AIMS.length][3];
		StringBuilder table = new StringBuilder();
		for (int g = 0; g < LINES.length; g++) {
			for (int h = 0; h < AIMS.length; h++) {
				table.append(String.format("%n[bare-guard] %-7s %3.0f", LINES[g], AIMS[h]));
				for (Style theirs : Style.values()) {
					if (Fists.style(ready(helper, a, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(theirs))) != theirs) {
						continue; // (nothing in hand fights in that style: the quarterstaff is a polearm)
					}
					table.append(' ').append(theirs).append(' ');
					for (Move move : theirs.moves) {
						if (theirs == Style.FIST && move.index() >= Fists.PUNCHES) {
							continue; // (a kick goes at its own height whatever way you look: FistTests has them)
						}
						int got = bout(helper, a, b, theirs, move, LINES[g], AIMS[h]);
						if (got == 1) {
							// (the next is thrown at someone whole. A cut can take a part off, kill or leave them for dead, by
							// chance, and someone left for dead isn't as tall: blows at the head then went over them, and the
							// count for that guard fell short now and then)
							gone(helper, b);
							b = boxer(helper);
						}
						tally[g][h][got]++;
						table.append("#x.".charAt(got));
					}
				}
				table.append(' ').append(java.util.Arrays.toString(tally[g][h]));
			}
		}
		org.slf4j.LoggerFactory.getLogger("jaymospowers/fight").info("{}", table);
		int[][] high = tally[0], middle = tally[1], low = tally[2]; // (aims: head, chest, belly, legs)
		check(helper, high[0][0] >= 5 * high[0][1] && high[3][1] > high[3][0], "the Arrow Slit keeps the head and leaves the legs%s", table);
		check(helper, middle[1][0] >= 5 * middle[1][1] && middle[3][1] > middle[3][0], "the Long Guard stops what comes level and leaves the legs%s", table);
		check(helper, low[2][0] >= 4 * low[2][1] && low[3][0] > high[3][0] && low[3][0] > middle[3][0], "the Bastion keeps the belly, and the legs best%s", table);
		check(helper, low[0][1] > low[0][0], "and leaves the head%s", table);
		gone(helper, b);
		helper.succeed();
	}

	private static boolean stops(GameTestHelper helper, ServerPlayer b, EntityType<? extends Mob> type, GuardStance stance, double z) {
		again(helper, b);
		Mob foe = helper.spawn(type, new Vec3(4.5, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		foe.setNoAi(true);
		if (foe instanceof net.minecraft.world.entity.monster.zombie.Zombie zombie) {
			zombie.setBaby(false);
		}
		Guard.hold(b, true, stance);
		run(helper, 20, b);
		float whole = b.getHealth();
		b.hurtServer((ServerLevel) b.level(), b.damageSources().mobAttack(foe), 3.0F);
		boolean met = b.getHealth() == whole;
		foe.discard();
		done(helper, b);
		return met;
	}

	@GameTest(maxTicks = 200)
	public void aMobsBlowComesAtItsOwnHeight(GameTestHelper helper) {
		floor(helper);
		ServerPlayer b = boxer(helper);
		check(helper, stops(helper, b, EntityTypes.ZOMBIE, GuardStance.MIDDLE, 2.6), "the Long Guard stops a zombie's arms");
		check(helper, stops(helper, b, EntityTypes.IRON_GOLEM, GuardStance.HIGH, 2.2), "the Arrow Slit stops a golem's fist");
		check(helper, stops(helper, b, EntityTypes.SPIDER, GuardStance.LOW, 2.4), "the Bastion stops a spider's bite");
		check(helper, !stops(helper, b, EntityTypes.SPIDER, GuardStance.HIGH, 2.4), "a spider bites under the Arrow Slit");
		check(helper, !stops(helper, b, EntityTypes.ZOMBIE, GuardStance.MIDDLE, 5.2), "a blow from behind lands");
		again(helper, b);
		b.setAttached(Dismember.MISSING, Dismember.RIGHT_ARM);
		Guard.hold(b, true, GuardStance.MIDDLE);
		run(helper, 20, b);
		Vec3[][] left = Guard.up(b).lines();
		check(helper, left.length == 1 && left[0][0].x < b.getX(), "a lost right arm guards nothing, the left still does");
		b.setAttached(Dismember.MISSING, Dismember.ARMS);
		check(helper, Guard.up(b).lines().length == 0, "with neither there's nothing to guard with");
		done(helper, b);
		gone(helper, b);
		helper.succeed();
	}

	/** A block costs stamina, less with bracers on, and wears them; a fresh raise parries for nothing. */
	@GameTest(maxTicks = 200)
	public void aBlockCostsWindAndBracersSaveIt(GameTestHelper helper) {
		floor(helper);
		ServerPlayer b = boxer(helper);
		int bare = cost(helper, b, 20);
		check(helper, bare > 0, "a block costs stamina: %s", bare);
		check(helper, cost(helper, b, 2) == 0 && Guard.riposte(b) > 1.0F, "one met as the arms come up is parried, free, and the answer lands harder");
		Wrists.set(b, Wrists.MAIN, new ItemStack(BoxingGear.STEEL_BRACERS));
		Wrists.set(b, Wrists.OFF, new ItemStack(BoxingGear.STEEL_BRACERS));
		int braced = cost(helper, b, 20);
		check(helper, braced < bare, "steel bracers save some of it: %s of %s", braced, bare);
		check(helper, Wrists.get(b, Wrists.MAIN).getDamageValue() > 0 && Wrists.get(b, Wrists.OFF).getDamageValue() > 0, "and both wear");
		gone(helper, b);
		helper.succeed();
	}

	/** The stamina a zombie's blow of 12 takes {@code held} ticks into the Long Guard. */
	private static int cost(GameTestHelper helper, ServerPlayer b, int held) {
		again(helper, b);
		Mob foe = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 2.6), EntitySpawnReason.MOB_SUMMONED);
		((net.minecraft.world.entity.monster.zombie.Zombie) foe).setBaby(false);
		foe.setNoAi(true);
		run(helper, 20, b);
		Guard.hold(b, true, GuardStance.MIDDLE);
		run(helper, held, b);
		int before = Feathers.view(b).spendable();
		float whole = b.getHealth();
		b.hurtServer((ServerLevel) b.level(), b.damageSources().mobAttack(foe), 12.0F);
		check(helper, b.getHealth() == whole, "the arms stop it");
		int took = before - Feathers.view(b).spendable();
		foe.discard();
		Guard.hold(b, false, GuardStance.MIDDLE);
		run(helper, 14, b);
		return took;
	}

	/** Only in combat mode, only the three lines, and a punch thrown from the guard shoves first and then lets the arms down. */
	@GameTest
	public void theGuardIsCombatModesOwn(GameTestHelper helper) {
		floor(helper);
		ServerPlayer b = boxer(helper);
		Guard.hold(b, true, GuardStance.HANGING);
		run(helper, 2, b);
		Guard guard = Guard.up(b);
		check(helper, guard != null && guard.stance == GuardStance.MIDDLE, "bare arms have no hanging guard: the middle one instead");
		Swing.press(b);
		check(helper, Guard.guards(b) && guard.bashed == b.tickCount && !Swing.busy(b), "a click with the arms up shoves");
		run(helper, GuardStance.BASH + 1, b);
		Swing.press(b);
		check(helper, Swing.busy(b) && !Guard.guards(b), "and the next one punches");
		run(helper, 40, b);
		check(helper, Guard.guards(b), "held, the arms come back up");
		b.removeAttached(FightMode.MODE);
		run(helper, 1, b);
		check(helper, !Guard.guards(b), "out of combat mode they come down");
		gone(helper, b);
		helper.succeed();
	}
}
