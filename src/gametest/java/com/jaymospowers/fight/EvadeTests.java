package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.ready;
import static com.jaymospowers.fight.GuardTests.someone;
import static com.jaymospowers.fight.GuardTests.stack;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.core.LimbBoxes;
import com.jaymospowers.power.darktide.DarktideState;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** A boxer's evades and counters ({@link Evade}, {@link Counters}): the body really is off the line, and nothing misses for any other reason. */
public final class EvadeTests {
	private static final Vec3 HERE = new Vec3(4.5, 1.0, 2.5), THERE = new Vec3(4.5, 1.0, 4.1);

	/** One tick, blades and dodges both. */
	private static void tick(GameTestHelper helper, LivingEntity... bodies) {
		for (LivingEntity body : bodies) {
			body.tickCount++;
		}
		Swing.tickAll(helper.getLevel().getServer());
		Dodge.tickAll(helper.getLevel().getServer());
	}

	private static void tick(GameTestHelper helper, int ticks, LivingEntity... bodies) {
		for (int t = 0; t < ticks; t++) {
			tick(helper, bodies);
		}
	}

	private static ServerPlayer boxer(GameTestHelper helper, Boxing.Style style, int level) {
		ServerPlayer player = ready(helper, someone(helper), HERE, 0.0F, ItemStack.EMPTY);
		if (style != null) {
			Boxing.learn(player, style);
			Boxing.setLevel(player, style, level);
		}
		Feathers.fill(player);
		return player;
	}

	private static Mob foe(GameTestHelper helper, EntityType<? extends Mob> type, double z, float yaw) {
		Mob foe = helper.spawn(type, new Vec3(4.5, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		foe.setNoAi(true);
		foe.setBaby(false);
		foe.setLeftHanded(false); // (one in twenty is)
		foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		GuardTests.stand(helper, foe, new Vec3(4.5, 1.0, z), yaw, ItemStack.EMPTY);
		return foe;
	}

	/** Someone with a head and limbs of their own to lean (a mannequin is struck as one box). */
	private static LivingEntity body(GameTestHelper helper) {
		return foe(helper, EntityTypes.PILLAGER, 4.1, 180.0F);
	}

	// ---------------------------------------------------------------- against a blade

	/** What came of {@code move} at a body that throws {@code evade} as tick {@code at} of it comes: '#' struck, '*' slipped just in time, '.' missed. */
	private static char bout(GameTestHelper helper, ServerPlayer a, ItemStack weapon, int move, Evade evade, int at) {
		LivingEntity b = body(helper);
		ready(helper, a, HERE, 0.0F, weapon);
		GuardTests.stand(helper, b, THERE, 180.0F, ItemStack.EMPTY);
		Swing.press(a);
		Swing swing = Swing.of(a);
		swing.begin(swing.style.moves[move]);
		for (int t = 1; t <= swing.move.duration(); t++) {
			if (evade != null && t == at) {
				check(helper, Dodge.begin(b, evade.kind()), "nothing holds the boxer");
			}
			if (evade != null && t >= at && t - at < evade.speed.length) {
				Vec3 to = b.position().add(evade.way(180.0F).scale(evade.speed[t - at]));
				b.setPos(to.x, to.y, to.z);
			}
			tick(helper, a, b);
		}
		char out = b.getHealth() < b.getMaxHealth() ? '#' : Dodge.opening(b) > 1.0F ? '*' : '.';
		done(helper, a);
		b.discard();
		return out;
	}

	private static String row(GameTestHelper helper, ServerPlayer a, ItemStack weapon, int move, Evade evade, int until) {
		StringBuilder row = new StringBuilder();
		for (int at = 1; at <= until; at++) {
			row.append(bout(helper, a, weapon, move, evade, at));
		}
		return row.toString();
	}

	@GameTest(maxTicks = 200)
	public void theBodyIsOffTheLineAndNowhereElse(GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = someone(helper);
		StringBuilder table = new StringBuilder();
		String[][] rows = new String[Evade.values().length][9];
		Style[] styles = {Style.SWORD, Style.SWORD, Style.SWORD, Style.DAGGER, Style.FIST, Style.FIST, Style.FIST, Style.FIST, Style.SPEAR};
		int[] moves = {0, 1, 2, 0, 0, 1, 2, 5, 0};
		for (int m = 0; m < moves.length; m++) {
			Move move = styles[m].moves[moves[m]];
			check(helper, bout(helper, a, stack(styles[m]), moves[m], null, 0) == '#', "%s %s lands on one who stands still", styles[m], moves[m]);
			for (Evade evade : Evade.values()) {
				String row = rows[evade.ordinal()][m] = row(helper, a, stack(styles[m]), moves[m], evade, move.duration());
				table.append(String.format("%n[evade-table] %-7s %s (live %s-%s) %-11s %s", styles[m], moves[m], move.liveFrom(), move.liveTo(), evade, row));
			}
		}
		JaymosPowers.LOGGER.info("evades against blades{}", table);
		// (the columns, as in moves: 0 and 1 wide cuts, 2 a chop, 3 a dagger, 4 and 5 straight punches, 6 and 7 hooks, 8 a thrust)
		for (Evade slip : new Evade[] {Evade.SLIP_LEFT, Evade.SLIP_RIGHT}) {
			String[] row = rows[slip.ordinal()];
			check(helper, slipped(row[4]) && slipped(row[5]) && slipped(row[8]), "%s beats a straight punch and a thrust%s", slip, table);
			check(helper, !slipped(row[0]) && !slipped(row[1]) && !slipped(row[6]) && !slipped(row[7]), "but a wide cut and a hook catch %s%s", slip, table);
			check(helper, row[4].endsWith("#") && row[8].endsWith("#"), "and once one has landed it's too late%s", table);
		}
		check(helper, slipped(rows[Evade.SLIP_RIGHT.ordinal()][2]) && !slipped(rows[Evade.SLIP_LEFT.ordinal()][2]), "a chop is slipped away from the sword's side, not into it%s", table);
		String[] bob = rows[Evade.BOB.ordinal()], roll = rows[Evade.SHOULDER.ordinal()];
		check(helper, slipped(bob[4]) && slipped(bob[6]) && slipped(bob[7]) && !slipped(bob[8]), "a bob goes under punches at the head, not under a thrust at the chest%s", table);
		check(helper, slipped(roll[4]) && slipped(roll[5]) && slipped(roll[8]), "the shoulder turns straight blows%s", table);
		String[] pull = rows[Evade.PULL.ordinal()];
		check(helper, slipped(pull[0]) && slipped(pull[3]) && slipped(pull[6]) && !slipped(pull[8]), "a pull takes you out of a sword's and a fist's reach, not a spear's%s", table);
		helper.succeed();
	}

	/** Whether some tick of that row was a blow slipped just in time. */
	private static boolean slipped(String row) {
		return row.indexOf('*') >= 0;
	}

	/** The head and chest are where the pose has them, and back again after. */
	@GameTest
	public void thePartsLeanWithTheBody(GameTestHelper helper) {
		floor(helper);
		LivingEntity b = body(helper);
		GuardTests.stand(helper, b, THERE, 0.0F, ItemStack.EMPTY);
		Vec3 stood = head(b), right = Vec3.directionFromRotation(0.0F, 90.0F), ahead = Vec3.directionFromRotation(0.0F, 0.0F);
		for (Evade evade : Evade.values()) {
			check(helper, Dodge.begin(b, evade.kind()), "it goes");
			tick(helper, 4, b);
			Vec3 off = head(b).subtract(stood);
			String at = evade + ": " + off;
			switch (evade) {
				case SLIP_RIGHT -> check(helper, off.dot(right) > 0.25, "right: %s", at);
				case SLIP_LEFT -> check(helper, off.dot(right) < -0.25, "left: %s", at);
				case BOB -> check(helper, off.y < -0.4 && off.dot(ahead) > 0.2, "down and in: %s", at);
				case PULL -> check(helper, off.dot(ahead) < -0.2, "back: %s", at);
				case SHOULDER -> check(helper, off.length() < 0.5 && off.dot(ahead) < 0.0, "behind the shoulder: %s", at);
			}
			check(helper, LimbBoxes.of(b).size() >= 6, "every part is there: %s", LimbBoxes.of(b).size());
			tick(helper, evade.ticks, b);
			check(helper, head(b).distanceTo(stood) < 0.01, "upright again after %s", evade);
		}
		b.discard();
		helper.succeed();
	}

	private static Vec3 head(LivingEntity body) {
		for (LimbBoxes.Box box : LimbBoxes.of(body)) {
			if (box.part() == com.jaymospowers.core.Dismember.HEAD) {
				return box.center();
			}
		}
		return Vec3.ZERO;
	}

	/** An arrow is judged by the parts too: it goes by where the head was. */
	@GameTest
	public void anArrowGoesByWhereTheHeadWas(GameTestHelper helper) {
		floor(helper);
		LivingEntity b = body(helper);
		GuardTests.stand(helper, b, THERE, 0.0F, ItemStack.EMPTY);
		Vec3 from = head(b).add(0.0, 0.1, 3.0), to = from.add(0.0, 0.0, -6.0);
		EntityHitResult box = new EntityHitResult(b, b.position());
		check(helper, LimbBoxes.lyingHit(helper.getLevel(), null, from, to, b.getBoundingBox().inflate(3.0), e -> e == b, box, -1.0) == box, "one who stands is hit as ever");
		Dodge.begin(b, Evade.SLIP_RIGHT.kind());
		tick(helper, 4, b);
		check(helper, LimbBoxes.lyingHit(helper.getLevel(), null, from, to, b.getBoundingBox().inflate(3.0), e -> e == b, box, -1.0) == null, "one who slips it isn't");
		Vec3 aside = Vec3.directionFromRotation(0.0F, 90.0F).scale(0.32).add(0.0, -0.25, 0.0);
		check(helper, LimbBoxes.lyingHit(helper.getLevel(), null, from.add(aside), to.add(aside), b.getBoundingBox().inflate(3.0), e -> e == b, null, -1.0) != null,
			"but one at where the head now is hits");
		b.discard();
		helper.succeed();
	}

	// ---------------------------------------------------------------- against a monster's plain blow

	private static float hit(GameTestHelper helper, Mob foe, LivingEntity body) {
		body.setHealth(body.getMaxHealth());
		body.damageCooldownTime = 0;
		body.hurtServer(helper.getLevel(), body.damageSources().mobAttack(foe), 3.0F);
		return body.getMaxHealth() - body.getHealth();
	}

	@GameTest
	public void aMonstersBlowIsSlippedTheSameWay(GameTestHelper helper) {
		floor(helper);
		MonsterBlows.test = false;
		try {
			LivingEntity b = body(helper);
			Mob foe = foe(helper, EntityTypes.ZOMBIE, 2.7, 0.0F);
			GuardTests.stand(helper, b, THERE, 180.0F, ItemStack.EMPTY);
			check(helper, hit(helper, foe, b) > 0.0F, "it lands on one who stands still");
			Dodge.begin(b, Evade.SLIP_RIGHT.kind());
			Vec3 way = Evade.SLIP_RIGHT.way(180.0F);
			for (int t = 0; t < 3; t++) {
				b.setPos(b.position().add(way.scale(Evade.SLIP_RIGHT.speed[t])));
				tick(helper, b);
			}
			check(helper, hit(helper, foe, b) == 0.0F && Dodge.opening(b) > 1.0F, "slipped, and it opens the counter");
			tick(helper, 20, b);
			check(helper, hit(helper, foe, b) > 0.0F, "upright again it lands");

			Evade.on = false;
			try {
				ServerPlayer plain = boxer(helper, Boxing.Style.ARROW_SLIT, 1);
				check(helper, Evade.thrown(plain, Vec3.directionFromRotation(0.0F, 0.0F)) == null, "switched off, the step is the plain one");
			} finally {
				Evade.on = FightModules.BOXING;
			}
			foe.discard();
			b.discard();
		} finally {
			MonsterBlows.test = null;
		}
		helper.succeed();
	}

	/** In time the shoulder turns it for nothing and opens the counter; late it's a block, and wears the stance. */
	@GameTest
	public void theShoulderTurnsABlow(GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = someone(helper);
		for (int at : new int[] {2, 7}) {
			LivingEntity b = body(helper);
			GuardTests.stand(helper, b, THERE, 180.0F, ItemStack.EMPTY);
			ready(helper, a, HERE, 0.0F, stack(Style.SWORD));
			Swing.press(a);
			Swing swing = Swing.of(a);
			check(helper, Dodge.begin(b, Evade.SHOULDER.kind()), "it goes");
			tick(helper, at, b);
			float wear = Posture.wear(b);
			int lead = com.jaymospowers.core.Dismember.LEFT_ARM; // (a right-hander's)
			check(helper, !Evade.turned(swing, b, LimbBoxes.TORSO, b.getEyePosition()), "a blow on the chest isn't turned");
			check(helper, Evade.turned(swing, b, lead, b.getEyePosition()), "one on the lead shoulder is, %s ticks in", at);
			boolean fresh = at <= Dodge.PERFECT_TICKS;
			check(helper, Dodge.opening(b) > 1.0F == fresh, "the counter opens only in time (%s)", at);
			check(helper, Posture.wear(b) > wear != fresh, "late it wears the stance (%s): %s to %s", at, wear, Posture.wear(b));
			tick(helper, 8, b);
			check(helper, !Evade.turned(swing, b, lead, b.getEyePosition()), "nor once it has come out of it");
			done(helper, a);
			b.discard();
		}
		helper.succeed();
	}

	// ---------------------------------------------------------------- the key

	@GameTest
	public void eachStyleHasItsOwnEvade(GameTestHelper helper) {
		Vec3 ahead = Vec3.directionFromRotation(0.0F, 0.0F), right = Vec3.directionFromRotation(0.0F, 90.0F);
		check(helper, Evade.thrown(boxer(helper, null, 0), right) == null, "no style, a plain step");
		Evade[][] want = {{Evade.SLIP_RIGHT, Evade.SLIP_LEFT, Evade.BOB}, {Evade.PULL, Evade.PULL, Evade.PULL}, {Evade.SLIP_RIGHT, Evade.SLIP_LEFT, Evade.SHOULDER}};
		Boxing.Style[] styles = {Boxing.Style.ARROW_SLIT, Boxing.Style.LONG_GUARD, Boxing.Style.BASTION};
		for (int i = 0; i < styles.length; i++) {
			ServerPlayer player = boxer(helper, styles[i], 1);
			check(helper, Evade.thrown(player, right) == want[i][0] && Evade.thrown(player, right.reverse()) == want[i][1] && Evade.thrown(player, ahead) == want[i][2]
				&& Evade.thrown(player, ahead.reverse()) == want[i][2], "%s's evades", styles[i]);
			player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack(Style.SWORD));
			check(helper, Evade.thrown(player, right) == null, "a sword in hand steps");
		}
		helper.succeed();
	}

	@GameTest
	public void itCostsLessWithPracticeAndHeldItRolls(GameTestHelper helper) {
		floor(helper);
		int first = 0;
		for (int level : new int[] {1, Boxing.MAX_LEVEL}) {
			ServerPlayer player = boxer(helper, Boxing.Style.ARROW_SLIT, level);
			int full = Feathers.view(player).spendable();
			check(helper, Dodge.start(player, 1.0F, 0.0F, false) && Dodge.evading(player), "the slip goes");
			int paid = full - Feathers.view(player).spendable();
			check(helper, paid == Evade.cost(player) && paid < Dodge.STEP_COST, "for its cost: %s", paid);
			check(helper, first == 0 || paid < first, "less at level %s: %s, then %s", level, first, paid);
			first = paid;
			tick(helper, Dodge.ROLL_HOLD_TICKS, player);
			check(helper, Dodge.extend(player) && Dodge.rollingLow(player) && !Dodge.evading(player), "held, it's the roll");
			check(helper, full - Feathers.view(player).spendable() == Dodge.ROLL_COST, "a roll's cost in all: %s", full - Feathers.view(player).spendable());
			done(helper, player);
		}
		helper.succeed();
	}

	@GameTest
	public void eachStyleHasItsOwnString(GameTestHelper helper) {
		String[] want = {"osmsohmu", "osmsohmu", "osmsosms", "msosmsos"};
		Boxing.Style[] styles = {null, Boxing.Style.ARROW_SLIT, Boxing.Style.LONG_GUARD, Boxing.Style.BASTION};
		for (int i = 0; i < styles.length; i++) {
			ServerPlayer player = boxer(helper, styles[i], 1);
			StringBuilder string = new StringBuilder();
			for (int n = 1; n <= Strings.FINISH; n++) {
				Move move = Fists.choose(player, n, Strings.NONE);
				string.append(move.off() ? 'o' : 'm').append(move == Fists.punch(Fists.STRAIGHT, !move.off()) ? 's' : move == Fists.punch(Fists.HOOK, !move.off()) ? 'h' : 'u');
			}
			check(helper, string.toString().equals(want[i]), "%s throws %s, not %s", styles[i], want[i], string);
		}
		helper.succeed();
	}

	// ---------------------------------------------------------------- the counters

	/** Slips {@code foe}'s blow with {@code evade} and throws the counter; returns the punch, which may have landed. */
	private static Swing counter(GameTestHelper helper, ServerPlayer player, LivingEntity foe, Evade evade) {
		check(helper, Dodge.begin(player, evade.kind()), "%s goes", evade);
		tick(helper, player, foe);
		Dodge.slip(player, foe);
		check(helper, Dodge.counter(player) == evade, "%s opens its counter", evade);
		tick(helper, evade.ticks, player, foe);
		Swing.press(player);
		Swing swing = Swing.of(player);
		check(helper, swing != null && swing.counter == evade && swing.move == evade.punch(player), "%s is answered by its own punch", evade);
		check(helper, Math.abs(swing.bonus - BladeSweep.WIN_BONUS) < 0.001F, "as hard as after a parry: %s", swing.bonus);
		for (int t = 0; t < 12 && swing.struck.isEmpty(); t++) {
			tick(helper, player, foe);
		}
		return swing;
	}

	@GameTest
	public void aCounterReachesAndDazesAsItsEvadeDoes(GameTestHelper helper) {
		floor(helper);
		for (Evade evade : Evade.values()) {
			ServerPlayer player = boxer(helper, Boxing.Style.ARROW_SLIT, 1);
			Mob foe = foe(helper, EntityTypes.PILLAGER, 3.9, 180.0F);
			long now = helper.getLevel().getGameTime();
			Swing swing = counter(helper, player, foe, evade);
			check(helper, !swing.struck.isEmpty(), "%s's counter lands", evade);
			Long until = foe.getAttached(DarktideState.STUN);
			long dazed = until == null ? 0 : until - now;
			check(helper, dazed == evade.daze, "%s dazes %s ticks, not %s", evade, evade.daze, dazed);
			foe.discard();
			done(helper, player);
		}
		// one a block further off, and the undead
		ServerPlayer player = boxer(helper, Boxing.Style.LONG_GUARD, 1);
		Mob undead = foe(helper, EntityTypes.ZOMBIE, 3.9, 180.0F);
		counter(helper, player, undead, Evade.PULL);
		check(helper, !undead.hasAttached(DarktideState.STUN), "the undead aren't dazed");
		undead.discard();
		done(helper, player);
		helper.succeed();
	}

	/** Six in a row on a boss throw it clear; the ordinary are never thrown so. */
	@GameTest
	public void theBreakerEndsARow(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = boxer(helper, Boxing.Style.ARROW_SLIT, 1);
		Mob boss = foe(helper, EntityTypes.WARDEN, 3.9, 180.0F), plain = foe(helper, EntityTypes.PILLAGER, 3.9, 180.0F);
		boss.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
		Swing.press(player);
		Swing swing = Swing.of(player);
		for (Mob body : new Mob[] {boss, plain}) {
			for (int n = 1; n <= Counters.BREAKER_HITS; n++) {
				body.setDeltaMovement(Vec3.ZERO);
				Counters.landed(swing, body);
				boolean thrown = body.getDeltaMovement().horizontalDistance() > 0.5;
				check(helper, thrown == (body == boss && n == Counters.BREAKER_HITS), "%s, punch %s: %s", body.getType(), n, body.getDeltaMovement());
				body.tickCount += 5;
			}
		}
		for (int n = 1; n <= Counters.BREAKER_HITS; n++) {
			boss.setDeltaMovement(Vec3.ZERO);
			boss.tickCount += Counters.BREAKER_RESET + 1;
			Counters.landed(swing, boss);
			check(helper, boss.getDeltaMovement().equals(Vec3.ZERO), "a pause ends the row");
		}
		boss.discard();
		plain.discard();
		done(helper, player);
		helper.succeed();
	}
}
