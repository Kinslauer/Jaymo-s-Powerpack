package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.ready;
import static com.jaymospowers.fight.GuardTests.run;
import static com.jaymospowers.fight.GuardTests.stack;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.zfighter.ZFighterCombo;
import com.jaymospowers.stamina.Feathers;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** The powers' own strokes, dash blows and guards on the core ({@link FistArt}, {@link DashBlow}, {@link GuardArt}). */
public final class PowerFightTests {
	private static final Vec3 HERE = new Vec3(4.5, 1.0, 2.5);

	/** A real player with {@code power}, all of it unlocked, facing +z with {@code weapon}. */
	public static ServerPlayer holder(GameTestHelper helper, String power, ItemStack weapon) {
		ServerPlayer player = MonsterBlowTests.real(helper);
		player.setAttached(Powers.POWER, JaymosPowers.id(power));
		Mastery.setLevel(player, Mastery.ALL);
		ready(helper, player, HERE, 0.0F, weapon);
		Feathers.fill(player);
		return player;
	}

	public static void gone(GameTestHelper helper, ServerPlayer player) {
		done(helper, player);
		player.removeAttached(Powers.POWER);
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	public static void dash(GameTestHelper helper, ServerPlayer player, float yaw) {
		Vec3 way = Vec3.directionFromRotation(0.0F, yaw);
		check(helper, Dodge.start(player, (float) way.x, (float) way.z, false), "the step goes");
		run(helper, 2, player);
	}

	/** Runs the stroke {@code player} has begun to its end. */
	private static void through(GameTestHelper helper, ServerPlayer player, Mob bag) {
		Swing swing = Swing.of(player);
		run(helper, (int) Math.ceil(swing.real(swing.move.duration())), player, bag);
	}

	// ---------------------------------------------------------------- the Z Fighter

	@GameTest
	public void aZFightersStringIsHisOwnMoves(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = holder(helper, "zfighter", ItemStack.EMPTY);
		int last = Strings.last(player);
		String first = HandsTests.string(helper, player, last, Strings.NONE);
		player.setAttached(FightMode.MODE, true);
		String second = HandsTests.string(helper, player, last, Strings.NONE);
		check(helper, !first.equals(second), "the string goes on through what he knows: %s then %s", first, second);
		Set<String> thrown = new HashSet<>(java.util.List.of((first + " " + second).split(" ")));
		check(helper, thrown.size() >= 5, "many moves: %s", thrown);
		check(helper, player.getAttached(ZFighterCombo.MOVE) == null, "and his old pose isn't drawn over the core's");
		player.setAttached(FightMode.MODE, true);
		// asked twice, thrown never: the string doesn't move on
		Move once = Fists.choose(player, 1, Strings.NONE), again = Fists.choose(player, 1, Strings.NONE);
		check(helper, once == again, "asking throws nothing: %s, %s", once.index(), again.index());
		gone(helper, player);
		helper.succeed();
	}

	/** Each of his strokes lands as the core has it, once, and no second "every fifth punch" blow comes with it. */
	@GameTest
	public void aZFightersBlowsAreTheCores(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = holder(helper, "zfighter", ItemStack.EMPTY);
		for (int n = 1; n <= 10; n++) {
			Mob bag = HandsTests.bag(helper, 3.9);
			player.setAttached(FightMode.MODE, true);
			Feathers.fill(player);
			Swing.press(player);
			Swing swing = Swing.of(player);
			int[] hurts = {0};
			float was = bag.getHealth();
			for (int t = 0; t < 14 && swing.state == Swing.State.ATTACK; t++) {
				run(helper, 1, player, bag);
				if (bag.getHealth() < was) {
					hurts[0]++;
					was = bag.getHealth();
				}
			}
			check(helper, hurts[0] == 1, "blow %s (%s) lands once: %s", n, swing.move, hurts[0]);
			bag.discard();
			done(helper, player);
		}
		gone(helper, player);
		helper.succeed();
	}

	@GameTest
	public void aZFighterKicksOutOfADash(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = holder(helper, "zfighter", ItemStack.EMPTY);
		Mob bag = HandsTests.bag(helper, 5.5);
		dash(helper, player, 0.0F);
		check(helper, Dodge.ahead(player), "a step ahead");
		Swing.press(player);
		Swing swing = Swing.of(player);
		check(helper, swing.move.index() == Fists.FLYING_DOUBLE_KICK, "the running jump kick: %s", swing.move.index());
		check(helper, DashBlow.carried(player) && player.getDeltaMovement().z > 0.3, "carried in: %s", player.getDeltaMovement());
		check(helper, !Dodge.ahead(player), "once a dash");
		bag.discard();
		gone(helper, player);
		helper.succeed();
	}

	/** {@code foe}'s stroke meets the guard {@code player} has had up for {@code ticks}. */
	static Swing meet(GameTestHelper helper, ServerPlayer player, ServerPlayer foe, int ticks) {
		ready(helper, foe, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(Style.SWORD));
		Guard.hold(player, true, GuardStance.MIDDLE);
		run(helper, ticks, player, foe);
		Guard guard = Guard.up(player);
		check(helper, guard != null, "the guard is up");
		Swing.press(foe);
		Swing swing = Swing.of(foe);
		check(helper, guard.take(swing, guard.lines()[0][0]), "and met the stroke");
		return swing;
	}

	/** A block takes ki, not stamina; a parry gives ki; and the blow that comes round the arms isn't halved. */
	@GameTest
	public void aZFightersGuardIsPaidInKi(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = holder(helper, "zfighter", ItemStack.EMPTY), foe = GuardTests.someone(helper);
		int stamina = Feathers.view(player).feathers();
		Powers.of(player).flourish(player, 5); // (ki)
		meet(helper, player, foe, 20);
		check(helper, Feathers.view(player).feathers() == stamina, "no stamina: %s to %s", stamina, Feathers.view(player).feathers());
		check(helper, Posture.wear(player) > 0.0F, "but the stance wears");
		gone(helper, player);
		done(helper, foe);
		helper.succeed();
	}

	// ---------------------------------------------------------------- Darktide

	private static ItemStack katana() {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(JaymosPowers.id("tide_blade")));
	}

	@GameTest
	public void darktidesGuardIsPaidInFlowAndBreaksWithoutIt(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = holder(helper, "darktide", katana()), foe = GuardTests.someone(helper);
		while (DarktidePower.spendFlowQuietly(player, 1.0F)) {
			// to nothing
		}
		int stamina = Feathers.view(player).feathers();
		meet(helper, player, foe, 20);
		check(helper, Feathers.view(player).feathers() == stamina, "no stamina: %s to %s", stamina, Feathers.view(player).feathers());
		check(helper, !Guard.guards(player), "out of Flow the guard is broken");
		run(helper, 20, player);
		check(helper, !Guard.guards(player), "and stays down a while");
		gone(helper, player);
		done(helper, foe);
		helper.succeed();
	}

	/** The katana's riposte is a stroke of the core's own: thrown at once, landing with its blade. */
	@GameTest
	public void theKatanasRiposteIsAStroke(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = holder(helper, "darktide", katana());
		check(helper, Fists.style(player) == Style.SWORD, "the tide blade is a sword: %s", Fists.style(player));
		Mob foe = HandsTests.bag(helper, 4.1);
		foe.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack(Style.SWORD));
		Guard.hold(player, true, GuardStance.MIDDLE);
		run(helper, 2, player, foe);
		Swing.mobStroke(foe, null);
		Swing theirs = Swing.of(foe);
		Guard guard = Guard.up(player);
		check(helper, theirs != null && guard != null && guard.take(theirs, guard.lines()[0][0]), "parried");
		float whole = foe.getHealth();
		Swing mine = Swing.of(player);
		check(helper, mine != null && mine.state == Swing.State.ATTACK && mine.extra > 0.0F, "a stroke answers at once");
		check(helper, foe.getHealth() == whole, "nothing is hurt till the blade is there");
		run(helper, 6, player, foe);
		check(helper, foe.getHealth() < whole - 10.0F, "it lands within 6 ticks: %s of %s", foe.getHealth(), whole);
		foe.discard();
		gone(helper, player);
		helper.succeed();
	}

	/** The Ebb thrust, at any distance it reaches: up to the foe, its blade through them, and out past them; then the next at another. */
	@GameTest
	public void theEbbThrustGoesThroughAndChains(GameTestHelper helper) {
		floor(helper);
		StringBuilder missed = new StringBuilder();
		for (double far = 1.5; far < 5.3; far += 0.4) {
			ServerPlayer player = holder(helper, "darktide", katana());
			// (from the edge of the floor: the way past must be clear of the walls)
			ready(helper, player, new Vec3(4.5, 1.0, 0.5), 0.0F, katana());
			Powers.of(player).flourish(player, 30); // (Flow)
			Mob bag = HandsTests.bag(helper, 0.5 + far);
			dash(helper, player, 0.0F);
			Swing.press(player);
			Swing swing = Swing.of(player);
			check(helper, swing.answered != null, "the thrust is on");
			Vec3 was = player.position();
			boolean carried = thrust(helper, player, bag);
			if (!carried || bag.getHealth() == bag.getMaxHealth()) {
				missed.append(String.format("%.1f blocks; ", far));
			}
			double out = player.position().distanceTo(was);
			check(helper, Math.abs(out - Math.min(7.0, far + 1.8)) < 0.6, "out past it from %s: %s", far, out);
			bag.discard();
			gone(helper, player);
		}
		check(helper, missed.isEmpty(), "not cut: %s", missed);
		// the next stroke is another thrust, at one not cut yet; with only the one already cut ahead, a plain stroke
		ServerPlayer player = holder(helper, "darktide", katana());
		ready(helper, player, new Vec3(4.5, 1.0, 0.5), 0.0F, katana());
		Powers.of(player).flourish(player, 30);
		Mob one = HandsTests.bag(helper, 2.2), two = HandsTests.bag(helper, 6.4);
		dash(helper, player, 0.0F);
		Swing.press(player);
		Swing swing = Swing.of(player);
		thrustOn(helper, player, one, two);
		check(helper, one.getHealth() < one.getMaxHealth() && two.getHealth() == two.getMaxHealth(), "the first is cut: %s, %s", one.getHealth(), two.getHealth());
		check(helper, swing.beat == 2 && swing.answered != null, "the second thrust is on: %s", swing.beat);
		thrustOn(helper, player, one, two);
		check(helper, two.getHealth() < two.getMaxHealth(), "and cuts the second");
		one.discard();
		two.discard();
		gone(helper, player);
		helper.succeed();
	}

	/** Runs {@code player}'s stroke to its end, moving them as their client would; whether they were carried. */
	private static boolean thrust(GameTestHelper helper, ServerPlayer player, Mob... foes) {
		Swing swing = Swing.of(player);
		boolean carried = false;
		for (int t = swing.move.duration(); t > 0; t--) {
			carried |= step(helper, player, foes);
		}
		return carried;
	}

	/** Runs {@code player}'s stroke into the string's next, clicked for on the way. */
	private static void thrustOn(GameTestHelper helper, ServerPlayer player, Mob... foes) {
		Swing swing = Swing.of(player);
		int beat = swing.beat;
		for (int t = 0; t < 40 && swing.beat == beat; t++) {
			step(helper, player, foes);
			if (!swing.queued && swing.beat == beat) {
				Swing.press(player);
			}
		}
	}

	private static boolean step(GameTestHelper helper, ServerPlayer player, Mob... foes) {
		boolean carried = DashBlow.carried(player);
		if (carried) {
			// (nobody moves a player on the server: their client does)
			Vec3 on = player.position().add(player.getDeltaMovement().multiply(1.0, 0.0, 1.0));
			player.setPos(on.x, on.y, on.z);
		}
		net.minecraft.world.entity.LivingEntity[] all = java.util.Arrays.copyOf(foes, foes.length + 1, net.minecraft.world.entity.LivingEntity[].class);
		all[foes.length] = player;
		run(helper, 1, all);
		return carried;
	}

	// ---------------------------------------------------------------- blows out of a dash

	/** Smoke, Gravity and Arsenal are carried in by a blow out of a dash ahead; not by one out of a step back, nor without the power. */
	@GameTest
	public void aBlowOutOfADashCarriesYou(GameTestHelper helper) {
		floor(helper);
		for (String power : new String[] {"smoke", "gravity", "arsenal", "none"}) {
			for (float yaw : new float[] {0.0F, 180.0F}) {
				ServerPlayer player = holder(helper, power, ItemStack.EMPTY);
				Mob bag = HandsTests.bag(helper, 7.5);
				dash(helper, player, yaw);
				Swing.press(player);
				boolean carried = DashBlow.carried(player);
				check(helper, carried == (yaw == 0.0F && !power.equals("none")), "%s, a step %s: carried %s", power, yaw == 0.0F ? "ahead" : "back", carried);
				if (carried && power.equals("smoke")) {
					float whole = player.getHealth();
					player.hurtServer((ServerLevel) player.level(), player.damageSources().mobAttack(bag), 3.0F);
					check(helper, player.getHealth() == whole, "a blow goes through the smoke");
				}
				bag.discard();
				gone(helper, player);
			}
		}
		helper.succeed();
	}

	/** Gravity's shoulder drives down whoever the punch lands on. */
	@GameTest
	public void gravitysShoulderLandsWithThePunch(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = holder(helper, "gravity", ItemStack.EMPTY);
		Mob bag = HandsTests.bag(helper, 3.9);
		dash(helper, player, 0.0F);
		Swing.press(player);
		check(helper, !bag.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "not before it lands");
		through(helper, player, bag);
		check(helper, bag.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "to its knees");
		bag.discard();
		gone(helper, player);
		helper.succeed();
	}

	// ---------------------------------------------------------------- for the powers' own packages' tests

	/** A body of {@code health} that stands still, {@code ahead} blocks before a {@link #holder}. */
	public static Mob target(GameTestHelper helper, double ahead) {
		return HandsTests.bag(helper, HERE.z + ahead);
	}

	/** The block floor they stand on. */
	public static void ground(GameTestHelper helper) {
		floor(helper);
	}

	/** {@code ticks} go by for {@code bodies}. */
	public static void pass(GameTestHelper helper, int ticks, net.minecraft.world.entity.LivingEntity... bodies) {
		run(helper, ticks, bodies);
	}

	/** {@code player} attacks; the index of the stroke it began, or -1. */
	public static int press(ServerPlayer player) {
		Feathers.fill(player);
		if (Swing.of(player) == null || !Swing.busy(player)) {
			Swing.press(player);
		}
		return Swing.of(player) == null ? -1 : Swing.of(player).move.index();
	}

	/** Up to {@code strokes} strokes of {@code player}'s string at {@code foe}, which is held where it stands: their indexes. */
	public static java.util.List<Integer> string(GameTestHelper helper, ServerPlayer player, Mob foe, int strokes) {
		java.util.List<Integer> thrown = new java.util.ArrayList<>();
		Vec3 at = foe.position();
		Swing.press(player);
		Swing swing = Swing.of(player);
		while (thrown.size() < strokes && swing.state == Swing.State.ATTACK) {
			thrown.add(swing.move.index());
			int beat = swing.beat;
			for (int t = 0; t < 40 && swing.beat == beat && swing.state != Swing.State.IDLE; t++) {
				run(helper, 1, player, foe);
				foe.setPos(at);
				foe.damageCooldownTime = 0;
				if (!swing.queued && swing.beat == beat && thrown.size() < strokes) {
					Swing.press(player);
				}
			}
		}
		return thrown;
	}

	/** A sword's cut by a foe met by {@code player}'s guard, up {@code ticks} by then; whether the guard took it. */
	public static boolean meets(GameTestHelper helper, ServerPlayer player, ServerPlayer foe, int ticks) {
		ready(helper, foe, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(Style.SWORD));
		Guard.hold(player, true, GuardStance.MIDDLE);
		run(helper, ticks, player, foe);
		Guard guard = Guard.up(player);
		Swing.press(foe);
		return guard != null && guard.take(Swing.of(foe), guard.lines()[0][0]);
	}

	/** Someone else to fight, not in the world's lists. */
	public static ServerPlayer rival(GameTestHelper helper) {
		return GuardTests.someone(helper);
	}
}
