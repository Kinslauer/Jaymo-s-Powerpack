package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.ready;
import static com.jaymospowers.fight.GuardTests.run;
import static com.jaymospowers.fight.GuardTests.someone;
import static com.jaymospowers.fight.GuardTests.stack;

import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** What the hands and feet do besides punch: Branching's kicks, a boxer worn out, the other grip and a weapon in each hand ({@link Wield}). */
public final class HandsTests {
	private static final Vec3 HERE = new Vec3(4.5, 1.0, 2.5);

	static ServerPlayer with(GameTestHelper helper, ItemStack main, ItemStack off) {
		ServerPlayer player = ready(helper, someone(helper), HERE, 0.0F, main);
		player.setItemInHand(InteractionHand.OFF_HAND, off);
		Feathers.fill(player);
		return player;
	}

	static ServerPlayer boxer(GameTestHelper helper, Boxing.Style style) {
		ServerPlayer player = with(helper, ItemStack.EMPTY, ItemStack.EMPTY);
		Boxing.learn(player, style);
		return player;
	}

	static Mob bag(GameTestHelper helper, double z) {
		Mob bag = helper.spawn(EntityTypes.PILLAGER, new Vec3(4.5, 1.0, z), EntitySpawnReason.MOB_SUMMONED);
		bag.setNoAi(true);
		bag.setLeftHanded(false);
		bag.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		GuardTests.stand(helper, bag, new Vec3(4.5, 1.0, z), 180.0F, ItemStack.EMPTY);
		return bag;
	}

	/** {@code count} strokes of {@code player}'s string, each begun by a click as the last is still going; the moves, by index and hands. */
	static String string(GameTestHelper helper, ServerPlayer player, int count, int direction) {
		return string(helper, player, count, direction, n -> Wield.ANY);
	}

	/** The same, with the button of {@code hand} for each stroke, by its number. */
	private static String string(GameTestHelper helper, ServerPlayer player, int count, int direction, java.util.function.IntFunction<Byte> hand) {
		StringBuilder out = new StringBuilder();
		Swing.press(player, direction, hand.apply(1));
		for (int n = 1; n <= count; n++) {
			Swing swing = Swing.of(player);
			check(helper, swing != null && swing.beat == n && swing.state == Swing.State.ATTACK, "stroke %s of the string is thrown", n);
			out.append(swing.move.index()).append(swing.hands == Wield.OFF ? "o" : swing.hands == Wield.BOTH ? "b" : "m").append(' ');
			if (n < count) {
				for (int t = 0; t < 60 && swing.beat == n; t++) {
					run(helper, 1, player);
					if (!swing.queued) {
						Swing.press(player, direction, hand.apply(n + 1));
					}
				}
			}
		}
		done(helper, player);
		return out.toString().trim();
	}

	/** One stroke of {@code move} at a body {@code far} off: the damage it did. */
	private static float blow(GameTestHelper helper, ServerPlayer player, Move move, double far) {
		Mob bag = bag(helper, 2.5 + far);
		player.setAttached(FightMode.MODE, true);
		Swing.press(player);
		Swing swing = Swing.of(player);
		check(helper, swing != null, "nothing holds the fighter");
		swing.begin(move);
		run(helper, (int) Math.ceil(swing.real(move.duration())), player, bag);
		float took = bag.getMaxHealth() - bag.getHealth();
		bag.discard();
		done(helper, player);
		return took;
	}

	/** A weapon in each hand: each button swings its own, and the last stroke is both's (Andy, 2026-12-31). */
	@GameTest
	public void eachButtonIsItsOwnHands(GameTestHelper helper) {
		floor(helper);
		java.util.function.Function<java.util.function.IntFunction<Byte>, String> hands = asked ->
			string(helper, with(helper, new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD)), 4, Strings.NONE, asked).replaceAll("[0-9]", "");
		check(helper, hands.apply(n -> Wield.OFF).equals("o o o b"), "the off hand's button: %s", hands.apply(n -> Wield.OFF));
		check(helper, hands.apply(n -> Wield.MAIN).equals("m m m b"), "the main hand's: %s", hands.apply(n -> Wield.MAIN));
		check(helper, hands.apply(n -> n % 2 == 0 ? Wield.MAIN : Wield.OFF).equals("o m o b"), "one after the other: %s", hands.apply(n -> n % 2 == 0 ? Wield.MAIN : Wield.OFF));
		check(helper, hands.apply(n -> Wield.ANY).equals("m o b b"), "no button's, they take turns: %s", hands.apply(n -> Wield.ANY));
		String alone = string(helper, with(helper, new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY), 2, Strings.NONE, n -> Wield.OFF).replaceAll("[0-9]", "");
		check(helper, alone.equals("m m"), "one sword has no off hand to ask for: %s", alone);
		helper.succeed();
	}

	/** F + left click with a weapon in each hand is both blades' passing cut, not a grab (Andy, 2026-12-31). */
	@GameTest
	public void twoWeaponsCutPastInsteadOfGrabbing(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = with(helper, new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD));
		check(helper, PairBlow.press(player), "two swords throw it");
		Swing swing = Swing.of(player);
		check(helper, swing != null && swing.hands == Wield.BOTH && swing.move == swing.style.moves[0] && swing.beat == 0, "both blades, on no string");
		check(helper, swing.lunge != null, "and it carries them in");
		check(helper, !PairBlow.press(player), "not again while it's going");
		done(helper, player);
		ServerPlayer one = with(helper, new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY);
		check(helper, !PairBlow.press(one), "one sword has a hand free, and grabs");
		done(helper, one);
		helper.succeed();
	}

	@GameTest
	public void branchingKicks(GameTestHelper helper) {
		floor(helper);
		String plain = string(helper, boxer(helper, Boxing.Style.BRANCHING), 4, Strings.NONE);
		check(helper, plain.equals("6m 7m 8m 3m"), "lead roundhouse, rear roundhouse, back kick, uppercut: %s", plain);
		String ahead = string(helper, boxer(helper, Boxing.Style.BRANCHING), 4, Strings.W);
		check(helper, ahead.equals("10m 10m 10m 3m"), "forward, front kicks: %s", ahead);
		ServerPlayer leaper = boxer(helper, Boxing.Style.BRANCHING);
		leaper.setOnGround(false);
		check(helper, Fists.choose(leaper, 1, Strings.NONE).index() == Fists.FLYING_SIDE_KICK, "off the ground, the flying side kick");
		done(helper, leaper);
		helper.succeed();
	}

	@GameTest
	public void kicksHitHarderAndGoSlower(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = boxer(helper, Boxing.Style.BRANCHING);
		Move punch = Style.FIST.moves[1], kick = Style.FIST.moves[Fists.BACK_KICK];
		float punched = blow(helper, player, punch, 1.4), kicked = blow(helper, player, kick, 1.4);
		check(helper, punched > 0.0F && Math.abs(kicked / punched - Fists.KICK_DAMAGE) < 0.06F, "a kick is %s times a punch: %s to %s", Fists.KICK_DAMAGE, punched, kicked);
		check(helper, Fists.slowness(player, kick) == Fists.KICK_PACE && Fists.slowness(player, punch) == 1.0F, "and slower");
		player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
		float shod = blow(helper, player, kick, 1.4);
		check(helper, Math.abs(shod / kicked - Fists.BOOTS_DAMAGE) < 0.06F && Fists.slowness(player, kick) > Fists.KICK_PACE, "iron boots harder and slower: %s to %s", kicked, shod);
		player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
		check(helper, !Fists.heavyBoots(player), "leather ones aren't heavy");
		done(helper, player);
		helper.succeed();
	}

	/** On one leg a blow taken wears the kicker's stance double. */
	@GameTest
	public void aKickerIsEasierToPutDown(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = boxer(helper, Boxing.Style.BRANCHING);
		Mob foe = bag(helper, 4.0);
		Posture.strain(player, foe, 2.0F, false, false);
		float standing = Posture.wear(player);
		done(helper, player);
		ServerPlayer other = boxer(helper, Boxing.Style.BRANCHING);
		Swing.press(other);
		check(helper, Fists.kicking(other), "in a kick");
		Posture.strain(other, foe, 2.0F, false, false);
		check(helper, standing > 0.0F && Math.abs(Posture.wear(other) / standing - 2.0F) < 0.01F, "double: %s and %s", standing, Posture.wear(other));
		foe.discard();
		done(helper, other);
		helper.succeed();
	}

	@GameTest
	public void aGassedBoxerHitsSoftAndCantSlip(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = boxer(helper, Boxing.Style.ARROW_SLIT);
		Move punch = Style.FIST.moves[1];
		float fresh = blow(helper, player, punch, 1.4);
		player.setAttached(FightMode.MODE, true);
		check(helper, Evade.thrown(player, Vec3.directionFromRotation(0.0F, 90.0F)) != null, "fresh, they slip");
		while (Feathers.canSpend(player, 1) && Feathers.spend(player, 1)) {
			// down to nothing
		}
		check(helper, Fists.gassed(player), "nothing left");
		float worn = blow(helper, player, punch, 1.4);
		player.setAttached(FightMode.MODE, true);
		check(helper, worn > 0.0F && worn <= Fists.GASSED_CAP + 0.01F && worn < fresh, "worn out: %s against %s", worn, fresh);
		check(helper, !Dodge.start(player, -1.0F, 0.0F, false), "and they can't slip");
		done(helper, player);
		helper.succeed();
	}

	@GameTest
	public void theArrowSlitsGuardCostsMore(GameTestHelper helper) {
		ServerPlayer slit = boxer(helper, Boxing.Style.ARROW_SLIT), guard = boxer(helper, Boxing.Style.LONG_GUARD);
		for (ServerPlayer player : new ServerPlayer[] {slit, guard}) {
			Guard.hold(player, true, GuardStance.MIDDLE);
			run(helper, 3, player);
			check(helper, Guard.bare(player), "arms up");
		}
		check(helper, Fists.blockCost(slit) == Fists.ARROW_SLIT_BLOCK && Fists.blockCost(guard) == 1.0F, "%s and %s", Fists.blockCost(slit), Fists.blockCost(guard));
		done(helper, slit, guard);
		helper.succeed();
	}

	// ---------------------------------------------------------------- grips

	@GameTest
	public void theOtherGripIsSlowerAndHarderOrQuickerAndLighter(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = with(helper, stack(Style.SWORD), ItemStack.EMPTY);
		Move cut = Style.SWORD.moves[0];
		float own = blow(helper, player, cut, 1.6);
		Wield.toggle(player);
		check(helper, Wield.grip(player, Style.SWORD) == Wield.TWO && Wield.hold(player, Style.SWORD).both(), "a sword in both hands");
		player.setAttached(FightMode.MODE, true);
		Swing.press(player);
		check(helper, Swing.of(player).paced == Math.round(cut.duration() * Wield.TWO_PACE), "slower: %s", Swing.of(player).paced);
		done(helper, player);
		player.setAttached(FightMode.MODE, true);
		Swing.press(player);
		Swing swing = Swing.of(player);
		check(helper, Math.abs(Wield.force(swing) - Wield.TWO_DAMAGE) < 0.001F, "harder: %s", Wield.force(swing));
		done(helper, player);
		player.setAttached(FightMode.MODE, true);
		// a shield, or anything, in the off hand takes the second hand away
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
		check(helper, Wield.grip(player, Style.SWORD) == Wield.OWN, "both hands need the off hand empty");
		player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		check(helper, own > 0.0F, "the cut lands");
		done(helper, player);
		// a greatsword in one hand asks for Might (none here without creative)
		ServerPlayer strong = with(helper, stack(Style.GREATSWORD), ItemStack.EMPTY);
		strong.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
		Wield.toggle(strong);
		check(helper, Wield.grip(strong, Style.GREATSWORD) == Wield.ONE && !Wield.hold(strong, Style.GREATSWORD).both(), "a greatsword in one hand");
		done(helper, strong);
		helper.succeed();
	}

	/** Every weapon's strokes still land in the other grip. */
	@GameTest(maxTicks = 100)
	public void everyStrokeLandsInTheOtherGrip(GameTestHelper helper) {
		floor(helper);
		StringBuilder missed = new StringBuilder();
		for (Style style : Style.WEAPONS) {
			if (style == Style.STAFF || style == Style.DAGGER || !(style.grip.both() || style.grip == com.jaymospowers.fight.anim.BodyRig.Grip.ONE)) {
				continue;
			}
			// (the pack's quarterstaff is a polearm)
			ServerPlayer player = with(helper, stack(style), ItemStack.EMPTY);
			player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
			Wield.toggle(player);
			check(helper, Wield.grip(player, style) != Wield.OWN, "%s has another grip", style);
			for (Move move : style.moves) {
				if (blow(helper, player, move, 1.6) <= 0.0F) {
					missed.append(style).append(' ').append(move.index()).append("; ");
				}
				player.setAttached(FightMode.MODE, true);
			}
			done(helper, player);
		}
		check(helper, missed.isEmpty(), "missed: %s", missed);
		helper.succeed();
	}

	// ---------------------------------------------------------------- pairs

	@GameTest
	public void aPairTakesTurnsThenStrikesTogether(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = with(helper, stack(Style.SWORD), stack(Style.SWORD));
		check(helper, Wield.pair(player), "two swords are a pair");
		String plain = string(helper, player, 4, Strings.NONE);
		check(helper, plain.equals("0m 1o 0b 1b"), "main, off, crossing, both: %s", plain);
		ServerPlayer steered = with(helper, stack(Style.SWORD), stack(Style.SWORD));
		String side = string(helper, steered, 3, Strings.A);
		check(helper, side.endsWith("m") && !side.contains("b"), "a steered one is one hand's: %s", side);
		check(helper, !Wield.pair(with(helper, stack(Style.SWORD), new ItemStack(Items.SHIELD))) && !Wield.pair(with(helper, stack(Style.GREATSWORD), stack(Style.SWORD))),
			"a shield or a great weapon isn't");
		helper.succeed();
	}

	/** Each hand's blade really cuts: the off hand's on its own side, and one body is struck once by a stroke of both. */
	@GameTest
	public void bothBladesCut(GameTestHelper helper) {
		floor(helper);
		for (byte hands : new byte[] {Wield.MAIN, Wield.OFF, Wield.BOTH}) {
			ServerPlayer player = with(helper, stack(Style.SWORD), stack(Style.SWORD));
			Mob bag = bag(helper, 4.1);
			Swing.press(player);
			Swing swing = Swing.of(player);
			swing.hands = hands;
			Vec3[] main = new Vec3[2], other = new Vec3[2];
			swing.edge(swing.move.peak(), main, false);
			swing.edge(swing.move.peak(), other, true);
			check(helper, main[0].distanceTo(other[0]) > 0.2 || hands == Wield.OFF, "hands %s: two blades, apart: %s %s", hands, main[0], other[0]);
			run(helper, swing.move.duration(), player, bag);
			check(helper, swing.struck.size() == 1 && bag.getHealth() < bag.getMaxHealth(), "hands %s land once: %s", hands, swing.struck.size());
			bag.discard();
			done(helper, player);
		}
		helper.succeed();
	}

	@GameTest
	public void aPairGuardsOnBothSides(GameTestHelper helper) {
		ServerPlayer player = with(helper, stack(Style.SWORD), stack(Style.SWORD));
		Guard.hold(player, true, GuardStance.MIDDLE);
		run(helper, 12, player);
		Vec3[][] lines = Guard.up(player).lines();
		check(helper, lines.length == 2, "two blades guard: %s", lines.length);
		check(helper, lines[0][0].distanceTo(lines[1][0]) > 0.2, "from two hands: %s and %s", lines[0][0], lines[1][0]);
		done(helper, player);
		helper.succeed();
	}

	/** A dagger's switch draws its partner from the pack, and puts it back. */
	@GameTest
	public void aDaggerDrawsItsPartner(GameTestHelper helper) {
		ServerPlayer player = with(helper, stack(Style.DAGGER), ItemStack.EMPTY);
		player.getInventory().setItem(20, stack(Style.DAGGER));
		Wield.toggle(player);
		check(helper, Wield.pair(player) && player.getInventory().getItem(20).isEmpty(), "drawn: %s", player.getOffhandItem());
		Wield.toggle(player);
		check(helper, player.getOffhandItem().isEmpty(), "put away: %s", player.getOffhandItem());
		int daggers = 0;
		for (int i = 0; i < 36; i++) {
			daggers += Style.of(player.getInventory().getItem(i)) == Style.DAGGER ? 1 : 0;
		}
		check(helper, daggers == 2, "none lost: %s", daggers);
		done(helper, player);
		helper.succeed();
	}

	/** Bare arms stay out of their own fighter's head: at rest, in the air and behind each guard, looking level, down or up. */
	@GameTest
	public void bareArmsStayOutOfTheHead(GameTestHelper helper) {
		float[] pose = new float[BodyClips.CHANNELS];
		for (float pitch : new float[] {-20.0F, 0.0F, 25.0F, 45.0F}) {
			for (BodyClips.Motion motion : new BodyClips.Motion[] {BodyClips.Motion.IDLE, BodyClips.Motion.AIRBORNE}) {
				Style.FIST.clips.get(motion).sample(7.0F, pose);
				clearOfHead(helper, motion.name(), pose, pitch);
			}
			for (GuardStance stance : new GuardStance[] {GuardStance.LOW, GuardStance.HIGH}) {
				clearOfHead(helper, stance.name(), stance.pose(BodyRig.Grip.FISTS), pitch);
			}
		}
		helper.succeed();
	}

	private static void clearOfHead(GameTestHelper helper, String name, float[] pose, float pitch) {
		BodyRig rig = new BodyRig().standing();
		rig.head.xRot = (float)Math.toRadians(pitch);
		rig.apply(pose, 1, 0.0F, pitch, 0.0F, true, false, false, false, BodyRig.Grip.FISTS, false);
		// (the head's middle is four pixels up its own line from the neck)
		Vec3 neck = new Vec3(rig.head.x, 24.016 - rig.head.y, -rig.head.z);
		Vec3 head = neck.add(0.0, 4.0 * Math.cos(rig.head.xRot), 4.0 * Math.sin(rig.head.xRot)).scale(BodyRig.PLAYER_SCALE / 16.0);
		for (Vec3[] arm : rig.drawnArms(Vec3.ZERO, 0.0F, 1.0F)) {
			for (int i = 0; i <= 6; i++) {
				Vec3 at = arm[1].lerp(arm[2], i / 6.0);
				// (half the head and half the arm are six pixels straight across; the arms pass its corners, further out)
				check(helper, at.distanceTo(head) > 7.0 * BodyRig.PLAYER_SCALE / 16.0, "%s, looking %s down: an arm is %s from the head's middle", name, pitch,
					at.distanceTo(head));
			}
		}
	}
}
