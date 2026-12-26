package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.stamina.Feathers;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The dodge, the dash and the perfect dodge (cr-4, Andy 2026-12-25): a blade misses because the body has moved and for no
 * other reason, what a dodge may cut short, what slipping a real blow gives, and each switch off.
 */
public final class DodgeTests {
	private static final Vec3 SIDE = new Vec3(1.0, 0.0, 0.0), BACK = new Vec3(0.0, 0.0, 1.0);
	private static final Vec3 HERE = new Vec3(4.5, 1.0, 2.5), THERE = new Vec3(4.5, 1.0, 4.1);

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
	}

	private static ServerPlayer someone(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "dodge" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	/** A body in the world for a blade to find (a fake player isn't in it). */
	private static LivingEntity dummy(final GameTestHelper helper) {
		final LivingEntity dummy = helper.spawn(EntityTypes.MANNEQUIN, THERE, EntitySpawnReason.MOB_SUMMONED);
		dummy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		return dummy;
	}

	private static void stand(final GameTestHelper helper, final LivingEntity body, final Vec3 at, final float yaw, final ItemStack weapon) {
		final Vec3 pos = helper.absoluteVec(at);
		body.snapTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		body.setYHeadRot(yaw);
		body.yBodyRot = yaw;
		body.yBodyRotO = yaw;
		body.setOnGround(true);
		body.setItemInHand(InteractionHand.MAIN_HAND, weapon);
		body.setHealth(body.getMaxHealth());
		body.setDeltaMovement(Vec3.ZERO);
		if (body instanceof ServerPlayer player) {
			player.setAttached(FightMode.MODE, true);
			player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6.0);
			player.tickCount = Math.max(100, player.tickCount);
		}
	}

	private static ItemStack sword() {
		return new ItemStack(Items.IRON_SWORD);
	}

	private static ItemStack dagger() {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(JaymosPowers.id("iron_dagger")));
	}

	private static void tick(final GameTestHelper helper, final LivingEntity... fighters) {
		for (final LivingEntity fighter : fighters) {
			fighter.tickCount++;
		}
		Swing.tickAll(helper.getLevel().getServer());
		Dodge.tickAll(helper.getLevel().getServer());
	}

	private static void rest(final GameTestHelper helper, final LivingEntity... fighters) {
		for (final LivingEntity fighter : fighters) {
			Guard.hold(fighter, false, GuardStance.MIDDLE);
			Swing.cut(fighter);
		}
		for (int t = 0; t < 80; t++) {
			tick(helper, fighters);
		}
	}

	/** What came of a stroke at someone who stepped away: struck or not, and what their next blow is worth (over 1: a perfect dodge). */
	private record Bout(boolean struck, float opening) {
	}

	/** {@code move} of the attacker's {@code weapon} at {@code b}, who steps {@code way} as tick {@code at} of it comes (never: -1). */
	private static Bout bout(final GameTestHelper helper, final ServerPlayer a, final ItemStack weapon, final int move, final int at, final Vec3 way, final float aim) {
		// (a body of its own each time: no game tick runs here to wear off the hurt of the last blow, which would swallow this one)
		final LivingEntity b = dummy(helper);
		stand(helper, a, HERE, aim, weapon);
		stand(helper, b, THERE, 180.0F, sword());
		Swing.press(a);
		final Swing swing = Swing.of(a);
		check(helper, swing != null, "the attacker swings");
		swing.begin(swing.style.moves[move]);
		for (int t = 1; t <= swing.move.duration(); t++) {
			if (at >= 0 && t == at) {
				check(helper, Dodge.begin(b, Dodge.STEP), "nothing holds the dodger");
			}
			if (at >= 0 && t >= at && t - at < Dodge.STEP_SPEED.length) {
				final Vec3 to = b.position().add(way.scale(Dodge.STEP_SPEED[t - at]));
				b.setPos(to.x, to.y, to.z);
			}
			tick(helper, a, b);
		}
		final boolean struck = b.getHealth() < b.getMaxHealth(), met = swing.struck.contains(b);
		final float opening = Dodge.opening(b);
		rest(helper, a, b);
		b.discard();
		check(helper, struck == met, "what the blade met is what was hurt (stepped at %s): met %s, hurt %s", at, met, struck);
		return new Bout(struck, opening);
	}

	/** Every tick a stroke could be stepped away from: '#' struck, '.' missed, '*' missed and a perfect dodge. */
	private static String table(final GameTestHelper helper, final ServerPlayer a, final ItemStack weapon, final int move, final Vec3 way, final int until) {
		final StringBuilder row = new StringBuilder();
		for (int at = 1; at <= until; at++) {
			final Bout bout = bout(helper, a, weapon, move, at, way, 0.0F);
			check(helper, !bout.struck || bout.opening == 1.0F, "a blow that lands is never a perfect dodge (stepped at %s)", at);
			row.append(bout.struck ? '#' : bout.opening > 1.0F ? '*' : '.');
		}
		return row.toString();
	}

	/** A side step makes a chop miss; begun too late, the chop lands all the same. */
	@GameTest
	public void aSideStepMakesAChopMissUnlessItsLate(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		final Move chop = Style.SWORD.moves[2];
		check(helper, bout(helper, a, sword(), 2, -1, SIDE, 0.0F).struck, "the chop lands on one who stands still");
		final String row = table(helper, a, sword(), 2, SIDE, chop.duration());
		JaymosPowers.LOGGER.info("[dodge-table] chop, side step at 1..{} (live {}-{}): {}", chop.duration(), chop.liveFrom(), chop.liveTo(), row);
		check(helper, row.charAt(chop.liveFrom() - 3) != '#', "stepping aside before the blade comes, it misses: %s", row);
		check(helper, row.charAt(row.length() - 1) == '#', "stepping aside once it has come, it lands: %s", row);
		check(helper, row.matches("[.*]+#+"), "early misses, late lands, nothing between: %s", row);
		helper.succeed();
	}

	/** No tick of a dodge is safe by itself: stepping along a wide cut, the blade catches the body on its way, moving or not. */
	@GameTest
	public void aMovingBodyIsStillStruck(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		final Move cut = Style.SWORD.moves[0];
		final String left = table(helper, a, sword(), 0, SIDE, cut.duration()), right = table(helper, a, sword(), 0, SIDE.scale(-1.0), cut.duration()),
			back = table(helper, a, sword(), 0, BACK, cut.duration());
		JaymosPowers.LOGGER.info("[dodge-table] wide cut (live {}-{}), step one way {}, the other {}, back {}", cut.liveFrom(), cut.liveTo(), left, right, back);
		// (the back step's first late tick is the one after the blade has come: a body struck by a step before that was struck moving)
		final int come = back.indexOf('#');
		boolean way = false;
		for (int at = 0; at < come; at++) {
			way |= right.charAt(at) == '#' && left.charAt(at) == '*';
		}
		check(helper, way, "begun on the same tick before the blade comes (%s), a step into the cut is struck and one away slips it: %s, %s", come, right, left);
		helper.succeed();
	}

	/** A back step makes a short weapon fall short; late, it's caught. */
	@GameTest
	public void aBackStepMakesAShortWeaponFallShort(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		final Move stab = Style.DAGGER.moves[0];
		check(helper, bout(helper, a, dagger(), 0, -1, BACK, 0.0F).struck, "the dagger reaches one who stands still");
		final String row = table(helper, a, dagger(), 0, BACK, stab.duration());
		JaymosPowers.LOGGER.info("[dodge-table] dagger, back step at 1..{} (live {}-{}): {}", stab.duration(), stab.liveFrom(), stab.liveTo(), row);
		check(helper, row.charAt(0) != '#', "stepping back in time, it falls short: %s", row);
		check(helper, row.charAt(row.length() - 1) == '#', "stepping back late, it lands: %s", row);
		helper.succeed();
	}

	/** The perfect dodge is for a blow that would have landed, just in time: not for a step from nothing, a blow aimed elsewhere, or one long before. */
	@GameTest
	public void aPerfectDodgeIsARealBlowSlipped(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		final Move chop = Style.SWORD.moves[2];
		final String row = table(helper, a, sword(), 2, SIDE, chop.duration());
		check(helper, row.indexOf('*') > 0, "a step just before the chop is a perfect dodge, one long before isn't: %s", row);
		check(helper, row.matches("\\.+\\*+#+"), "too early, just in time, too late: %s", row);
		final int just = row.indexOf('*') + 1;
		final Bout aside = bout(helper, a, sword(), 2, just, SIDE, 90.0F);
		check(helper, !aside.struck && aside.opening == 1.0F, "a chop thrown the other way close by gives nothing: %s", aside);
		final LivingEntity b = dummy(helper);
		stand(helper, b, THERE, 180.0F, sword());
		Dodge.begin(b, Dodge.STEP);
		for (int t = 0; t < 10; t++) {
			tick(helper, b);
		}
		check(helper, Dodge.opening(b) == 1.0F, "a step from nothing gives nothing");
		b.discard();
		Dodge.perfects = false;
		try {
			final Bout off = bout(helper, a, sword(), 2, just, SIDE, 0.0F);
			check(helper, !off.struck && off.opening == 1.0F, "perfect_dodge off: it still misses, and gives nothing: %s", off);
		} finally {
			Dodge.perfects = FightModules.PERFECT_DODGE;
		}
		helper.succeed();
	}

	/** A player pays the old cost for a step, and a perfect one gives it back; one that slips nothing doesn't. */
	@GameTest
	public void aPerfectDodgeGivesTheStaminaBack(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper), b = someone(helper);
		final Move chop = Style.SWORD.moves[2];
		for (final boolean swung : new boolean[] {false, true}) {
			stand(helper, a, HERE, 0.0F, sword());
			stand(helper, b, THERE, 180.0F, sword());
			Feathers.fill(b);
			final int full = Feathers.view(b).spendable();
			if (swung) {
				Swing.press(a);
				Swing.of(a).begin(chop);
			}
			for (int t = 1; t <= chop.duration(); t++) {
				if (t == chop.liveFrom() - 1) {
					check(helper, Dodge.start(b, 1.0F, 0.0F, false), "the step goes");
					check(helper, b.getAttached(Dodge.ROLLING) != null && b.getAttached(Dodge.ROLLING).kind() == Dodge.STEP, "and everyone sees it");
					check(helper, full - Feathers.view(b).spendable() == Dodge.STEP_COST, "for its cost: %s of %s left", Feathers.view(b).spendable(), full);
					check(helper, !Dodge.start(b, 1.0F, 0.0F, false), "no second one while it cools down");
				}
				if (t >= chop.liveFrom() - 1 && t - chop.liveFrom() + 1 < Dodge.STEP_SPEED.length) {
					b.setPos(b.getX() + Dodge.STEP_SPEED[t - chop.liveFrom() + 1], b.getY(), b.getZ());
				}
				tick(helper, a, b);
			}
			final int left = Feathers.view(b).spendable();
			check(helper, left == (swung ? full : full - Dodge.STEP_COST), "swung at: %s, %s of %s left", swung, left, full);
			rest(helper, a, b);
		}
		helper.succeed();
	}

	/** The wind-up and the end of the recovery give way to a dodge; the live blade, the follow-through and the early recovery don't. */
	@GameTest
	public void aLiveBladeCantBeDodgedOutOf(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		for (final Move move : new Move[] {Style.SWORD.moves[0], Style.SWORD.moves[2]}) {
			final StringBuilder row = new StringBuilder();
			for (int at = 0; at < move.duration() + move.recovery(); at++) {
				stand(helper, a, HERE, 0.0F, sword());
				Swing.press(a);
				final Swing swing = Swing.of(a);
				swing.begin(move);
				for (int t = 0; t < at; t++) {
					tick(helper, a);
				}
				final boolean went = Dodge.start(a, 0.0F, -1.0F, false);
				check(helper, went != Swing.busy(a), "a stroke dodged out of is over, one that isn't goes on (at %s of %s)", at, move.clip());
				final int into = at - move.duration();
				final boolean may = at < move.liveFrom() || into >= move.recovery() - Math.min(Swing.CANCEL_RECOVERY, move.recovery() * 3 / 5);
				check(helper, went == may, "at %s of %s (live %s-%s, recovery from %s): went %s", at, move.clip(), move.liveFrom(), move.liveTo(), move.duration(), went);
				row.append(went ? 'o' : 'x');
				rest(helper, a);
				Feathers.fill(a);
			}
			JaymosPowers.LOGGER.info("[dodge-table] out of {} (live {}-{}, ends {}): {}", move.clip(), move.liveFrom(), move.liveTo(), move.duration(), row);
		}
		helper.succeed();
	}

	/** A dodge drops the guard, which stays down while the body is carried, and comes back up unable to parry. */
	@GameTest
	public void aDodgeDropsTheGuard(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		stand(helper, a, HERE, 0.0F, sword());
		Guard.hold(a, true, GuardStance.MIDDLE);
		for (int t = 0; t < 20; t++) {
			tick(helper, a);
		}
		check(helper, Guard.guards(a), "the guard is up");
		check(helper, Dodge.start(a, 1.0F, 0.0F, false) && !Guard.guards(a), "the dodge drops it");
		for (int t = 1; t < Dodge.STEP_SPEED.length; t++) {
			tick(helper, a);
			check(helper, !Guard.guards(a), "still down %s ticks in, though it's held", t);
		}
		tick(helper, a);
		check(helper, Guard.guards(a) && !Guard.up(a).fresh, "up again once the body has stopped, and no fresh raise to parry with");
		rest(helper, a);
		helper.succeed();
	}

	/** Alt held: the step goes on into one roll, for the difference; no second till upright. */
	@GameTest
	public void aHeldStepRollsOnce(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		stand(helper, a, HERE, 0.0F, sword());
		Feathers.fill(a);
		final int full = Feathers.view(a).spendable();
		check(helper, Dodge.start(a, 0.0F, 0.0F, false), "the step goes");
		check(helper, a.getAttached(Dodge.ROLLING).z() < -0.99F, "with no way given it goes back: %s", a.getAttached(Dodge.ROLLING));
		for (int t = 0; t < Dodge.ROLL_HOLD_TICKS; t++) {
			tick(helper, a);
		}
		check(helper, Dodge.extend(a) && Dodge.rollingLow(a), "held, it rolls, low");
		check(helper, full - Feathers.view(a).spendable() == Dodge.ROLL_COST, "a roll's cost in all: %s of %s left", Feathers.view(a).spendable(), full);
		for (int t = 0; t < Dodge.COOLDOWN; t++) {
			tick(helper, a);
		}
		check(helper, Dodge.start(a, 0.0F, 0.0F, false) && !Dodge.extend(a), "a step out of a roll, but no roll out of that");
		rest(helper, a);
		helper.succeed();
	}

	/** One dash a jump, then the wait. */
	@GameTest
	public void theDashIsOnceAJump(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		stand(helper, a, HERE, 0.0F, sword());
		a.setOnGround(false);
		check(helper, Dodge.airDash(a, 0.0F, 1.0F), "a dash in the air");
		for (int t = 0; t < Dodge.AIR_COOLDOWN + 5; t++) {
			tick(helper, a);
		}
		check(helper, !Dodge.airDash(a, 0.0F, 1.0F), "and no second before the ground");
		a.setOnGround(true);
		tick(helper, a);
		a.setOnGround(false);
		check(helper, Dodge.airDash(a, 0.0F, 1.0F), "but one more from the next jump");
		a.setOnGround(true);
		rest(helper, a);
		helper.succeed();
	}

	/** Each switch off is as if it weren't there, and the others go on. */
	@GameTest
	public void offIsVanilla(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer a = someone(helper);
		stand(helper, a, HERE, 0.0F, sword());
		Feathers.fill(a);
		final int full = Feathers.view(a).spendable();
		final Vec3 at = a.position();
		Guard.hold(a, true, GuardStance.MIDDLE);
		tick(helper, a);
		try {
			Dodge.dodges = false;
			check(helper, !Dodge.start(a, 1.0F, 0.0F, false) && !Dodge.start(a, 1.0F, 0.0F, true) && !Dodge.extend(a) && !Dodge.dodgeBy(a, SIDE, Dodge.ROLL)
				&& !Dodge.chainOnBackStep(a, SIDE, 6), "dodge off: no step, roll or anything chained on one");
			check(helper, !a.hasAttached(Dodge.ROLLING) && !Dodge.moving(a) && !Dodge.rollingLow(a) && Guard.guards(a) && Feathers.view(a).spendable() == full
				&& a.position().equals(at) && a.getDeltaMovement().equals(Vec3.ZERO), "and nothing about the player is touched");
			Guard.hold(a, false, GuardStance.MIDDLE);
			tick(helper, a);
			a.setOnGround(false);
			check(helper, Dodge.airDash(a, 0.0F, 1.0F), "the dash goes on without the dodge");
			a.setOnGround(true);
			rest(helper, a);
			a.removeAttached(Dodge.ROLLING);
			Dodge.dodges = true;
			Dodge.dashes = false;
			a.setOnGround(false);
			check(helper, !Dodge.airDash(a, 0.0F, 1.0F) && !a.hasAttached(Dodge.ROLLING) && a.getDeltaMovement().equals(Vec3.ZERO), "dash off: nothing in the air");
			a.setOnGround(true);
			check(helper, Dodge.start(a, 1.0F, 0.0F, false), "the dodge goes on without the dash");
		} finally {
			Dodge.dodges = FightModules.DODGE;
			Dodge.dashes = FightModules.DASH;
		}
		rest(helper, a);
		helper.succeed();
	}
}
