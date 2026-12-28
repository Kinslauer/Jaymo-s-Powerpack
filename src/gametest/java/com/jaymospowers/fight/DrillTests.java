package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.*;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/** Training on the core ({@link Drill}), what's called while you do it ({@link Coaching}), and blades that lock ({@link BladeBind}). */
public final class DrillTests {
	private static final Vec3 HERE = new Vec3(4.5, 1, 2.5), THERE = new Vec3(4.5, 1, 4.1);

	// ---------------------------------------------------------------- blade binds

	/** Two even swords that meet, a's and b's. */
	private static void lock(GameTestHelper helper, LivingEntity a, LivingEntity b) {
		for (LivingEntity body : new LivingEntity[] {a, b}) {
			if (body instanceof ServerPlayer player) {
				Swing.press(player);
			} else {
				Swing.mobStroke((Mob) body, null);
			}
		}
		for (int t = 0; t < 16 && !BladeBind.bound(a); t++) {
			run(helper, 1, a, b);
		}
	}

	private static void binds(GameTestHelper helper, Consumer<ServerPlayer[]> bout) {
		floor(helper);
		ServerPlayer a = fighter(helper, new Vec3(4.5, 1, 2), 0, stack(Style.SWORD)), b = fighter(helper, new Vec3(4.5, 1, 4.6), 180, stack(Style.SWORD));
		BladeBind.test = true;
		try {
			lock(helper, a, b);
			check(helper, BladeBind.bound(a) && BladeBind.bound(b), "even blades lock");
			check(helper, a.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0.0, "and hold them where they stand");
			bout.accept(new ServerPlayer[] {a, b});
			check(helper, !BladeBind.bound(a) && !BladeBind.bound(b), "over");
			check(helper, a.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0.0 && b.getAttributeValue(Attributes.JUMP_STRENGTH) > 0.0, "and they can walk again");
			done(helper, a, b);
		} finally {
			BladeBind.test = null;
		}
		helper.succeed();
	}

	@GameTest
	public void whoPushesHarderWinsTheBind(GameTestHelper helper) {
		binds(helper, two -> {
			ServerPlayer a = two[0], b = two[1];
			for (int i = 0; i < 8 && BladeBind.bound(a); i++) {
				Swing.press(a);
				run(helper, 2, a, b);
			}
			check(helper, Guard.opening(a) && !Guard.opening(b), "the winner has a free blow");
			Guard.hold(b, true, GuardStance.MIDDLE);
			run(helper, 2, a, b);
			check(helper, Stagger.reeling(b) && Guard.up(b) == null && !Stagger.reeling(a), "the loser is off balance, and can't guard");
			Guard.hold(b, false, GuardStance.MIDDLE);
			float health = b.getHealth();
			check(helper, health == b.getMaxHealth(), "and unhurt so far");
			Swing.press(a);
			check(helper, Swing.of(a).riposte && Swing.of(a).bonus > 1.0F, "the free blow hits harder");
			Swing.press(b);
			check(helper, !Swing.busy(b), "the loser can't strike yet");
		});
	}

	@GameTest
	public void aBindNobodyWinsThrowsBothBack(GameTestHelper helper) {
		binds(helper, two -> {
			run(helper, BladeBind.MOST - 5, two);
			check(helper, BladeBind.bound(two[0]), "holds while neither gives");
			run(helper, 10, two);
			check(helper, Swing.of(two[0]).recoil && Swing.of(two[1]).recoil, "both thrown back");
			check(helper, Guard.riposte(two[0]) <= 1.0F && Guard.riposte(two[1]) <= 1.0F, "no free blow for either");
		});
	}

	@GameTest
	public void someoneElsesBlowBreaksTheBind(GameTestHelper helper) {
		binds(helper, two -> {
			LivingEntity third = helper.spawn(EntityTypes.PIG, new Vec3(1.5, 1, 1.5));
			for (int i = 0; i < 3; i++) {
				Swing.press(two[0]);
			}
			// (a fake player takes no harm of its own accord: what's asked is asked of the event)
			net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(two[1], helper.getLevel().damageSources().mobAttack(third), 1.0F);
			check(helper, Swing.of(two[0]).recoil && Swing.of(two[1]).recoil && Guard.riposte(two[0]) <= 1.0F, "even, whoever was ahead");
			third.discard();
		});
	}

	@GameTest
	public void aSkilledFighterOutpushesAnIdlePlayer(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 2), 0, stack(Style.SWORD));
		Mob mob = armed(helper, EntityTypes.SKELETON, new Vec3(4.5, 1, 4.6), 180, Style.SWORD);
		mob.setTarget(player);
		mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(player.getAttributeValue(Attributes.ATTACK_DAMAGE));
		ToDoubleFunction<LivingEntity> master = body -> body == mob ? 1.0 : 0.0;
		ServerPlayer viewer = watch(helper);
		BladeBind.test = true;
		BladeBind.SKILL.add(master);
		try {
			lock(helper, player, mob);
			check(helper, BladeBind.bound(mob), "their blades lock");
			int ticks = 0;
			for (; ticks < BladeBind.MOST && BladeBind.bound(mob); ticks++) {
				run(helper, 1, player, mob);
			}
			check(helper, ticks > 8 && ticks < 30 && Guard.riposte(mob) > 1.0F && Stagger.reeling(player), "a master wins in about a second: %s", ticks);
			done(helper, player, mob);
		} finally {
			BladeBind.test = null;
			BladeBind.SKILL.remove(master);
			unwatch(helper, viewer);
			mob.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void noBindInAMeleeOrBetweenMobs(GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = fighter(helper, new Vec3(4.5, 1, 2), 0, stack(Style.SWORD)), b = fighter(helper, new Vec3(4.5, 1, 4.6), 180, stack(Style.SWORD));
		Mob third = armed(helper, EntityTypes.ZOMBIE, new Vec3(1.5, 1, 3), 270, Style.SWORD);
		third.setTarget(a);
		BladeBind.test = true;
		try {
			lock(helper, a, b);
			check(helper, !BladeBind.bound(a) && Swing.of(a).recoil, "with a third at them it's a plain clash");
			third.setTarget(null);
			done(helper, a, b);
			Mob x = armed(helper, EntityTypes.SKELETON, new Vec3(4.5, 1, 2), 0, Style.SWORD), y = armed(helper, EntityTypes.SKELETON, new Vec3(4.5, 1, 4.6), 180, Style.SWORD);
			x.setTarget(y);
			y.setTarget(x);
			lock(helper, x, y);
			check(helper, !BladeBind.bound(x) && Swing.of(x).recoil, "nor without a player in it");
			done(helper, x, y);
			x.discard();
			y.discard();
		} finally {
			BladeBind.test = null;
			third.discard();
		}
		helper.succeed();
	}

	// ---------------------------------------------------------------- the partner

	private static final class Yard {
		final GameTestHelper helper;
		final ServerPlayer player;
		final Mob partner;
		final List<String> events = new ArrayList<>(), cues = new ArrayList<>();

		Yard(GameTestHelper helper, ServerPlayer player, Mob partner) {
			this.helper = helper;
			this.player = player;
			this.partner = partner;
		}

		void order(String way, int line, float slow, boolean ripostes) {
			Drill.order(this.partner, this.player, way, line, slow, ripostes);
		}

		/** Ticks as Kingdoms drives them: whom to strike, and whether it's time. */
		void tick(int ticks, boolean strike) {
			for (int t = 0; t < ticks; t++) {
				ArmedHumanoids.person(this.partner, this.player, strike, (mob, foe) -> true);
				run(this.helper, 1, this.player, this.partner);
			}
		}

		/** Till the partner has a stroke under way. */
		Swing blow() {
			for (int t = 0; t < 60 && !Swing.busy(this.partner); t++) {
				tick(1, true);
			}
			check(this.helper, Swing.busy(this.partner), "the partner strikes");
			return Swing.of(this.partner);
		}

		void rest() {
			Guard.hold(this.player, false, GuardStance.MIDDLE);
			for (int t = 0; t < 60; t++) {
				tick(1, false);
			}
			this.partner.setHealth(this.partner.getMaxHealth());
			stand(this.helper, this.partner, THERE, 180, this.partner.getMainHandItem());
			stand(this.helper, this.player, HERE, 0, stack(Style.SWORD));
		}
	}

	private static void yard(GameTestHelper helper, Consumer<Yard> lesson) {
		floor(helper);
		ServerPlayer player = fighter(helper, HERE, 0, stack(Style.SWORD));
		helper.getLevel().addNewPlayer(player);
		// (living: a knock takes limbs off the undead, whoever's training)
		Mob partner = armed(helper, EntityTypes.VINDICATOR, THERE, 180, Style.SWORD);
		partner.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
		partner.setHealth(1000);
		Yard yard = new Yard(helper, player, partner);
		BiConsumer<ServerPlayer, Map.Entry<LivingEntity, String>> heard = (who, e) -> {
			if (who == player) {
				yard.events.add(e.getValue());
			}
		};
		BiPredicate<ServerPlayer, Map.Entry<LivingEntity, String>> speaker = (who, e) -> who == player && yard.cues.add(e.getValue());
		Coaching.EVENTS.add(heard);
		Coaching.SPEAKERS.add(speaker);
		Coaching.coach(player, partner, 100_000);
		try {
			lesson.accept(yard);
			Drill.end(partner);
			check(helper, !Drill.on(partner) && !Swing.busy(partner), "done training");
		} finally {
			Drill.end(partner);
			Coaching.done(player);
			Coaching.EVENTS.remove(heard);
			Coaching.SPEAKERS.remove(speaker);
			done(helper, player, partner);
			partner.discard();
			helper.getLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
		}
		helper.succeed();
	}

	@GameTest
	public void aCalledLineIsStoppedByItsGuard(GameTestHelper helper) {
		yard(helper, y -> {
			StringBuilder how = new StringBuilder();
			int only = 0;
			for (Style style : Style.WEAPONS) {
				stand(helper, y.partner, THERE, 180, stack(style));
				for (int line = -1; line <= 1; line++) {
					Move move = Fencer.along(y.partner, y.player, Drill.stance(line));
					how.append(style).append(line).append(move == null ? ":- " : ":" + move.index() + " ");
					only += move != null ? 1 : 0;
				}
				check(helper, Fencer.along(y.partner, y.player, Drill.stance(Drill.line(y.partner, y.player, 9))) != null, "%s has a line to train: %s", style, how);
			}
			JaymosPowers.LOGGER.info("lines a partner can call: {} of {}: {}", only, 3 * Style.WEAPONS.size(), how);
			for (int line = -1; line <= 1; line++) {
				stand(helper, y.partner, THERE, 180, stack(Style.SWORD));
				if (Fencer.along(y.partner, y.player, Drill.stance(line)) == null) {
					continue;
				}
				y.events.clear();
				y.order("LINE", line, 1.0F, false);
				Swing swing = y.blow();
				check(helper, Guard.up(y.partner) == null, "no guard between the blows");
				Guard.hold(y.player, true, Drill.stance(line));
				y.tick(swing.move.duration(), false);
				check(helper, y.events.contains("stance." + Drill.stance(line).id()), "line %s met by its own guard: %s", line, y.events);
				y.rest();
			}
		});
	}

	@GameTest
	public void aSlowedBlowTakesLonger(GameTestHelper helper) {
		yard(helper, y -> {
			y.order("LINE", 0, 1.0F, false);
			Swing swing = y.blow();
			int real = 0;
			for (; Swing.busy(y.partner) && swing.state == Swing.State.ATTACK && real < 200; real++) {
				y.tick(1, false);
			}
			y.rest();
			y.order("LINE", 0, 2.0F, false);
			swing = y.blow();
			int slow = 0;
			for (; Swing.busy(y.partner) && swing.state == Swing.State.ATTACK && slow < 200; slow++) {
				y.tick(1, false);
			}
			check(helper, slow >= real * 1.8F && slow <= real * 2.2F, "half speed: %s ticks against %s", slow, real);
		});
	}

	@GameTest
	public void aPartnerAnswersYourParry(GameTestHelper helper) {
		yard(helper, y -> {
			y.order("LINE", 0, 1.0F, true);
			Swing swing = y.blow();
			for (int t = 0; t < 40 && swing.state == Swing.State.ATTACK && !swing.recoil; t++) {
				if (t == Math.round(swing.move.liveFrom()) - 1) {
					Guard.hold(y.player, true, GuardStance.MIDDLE);
				}
				y.tick(1, false);
			}
			check(helper, y.events.contains("met.parry"), "parried: %s", y.events);
			check(helper, Drill.replying(y.partner), "an answer's coming");
			Guard.hold(y.player, false, GuardStance.MIDDLE);
			y.tick(Drill.REPLY_BEAT + 1, false);
			Swing answer = Swing.of(y.partner);
			check(helper, Swing.busy(y.partner) && answer.riposteDepth == 1, "and comes: depth %s", answer.riposteDepth);
			float health = y.player.getHealth();
			// (your parry of it hands the reply back to you, one deeper)
			Guard.hold(y.player, true, GuardStance.MIDDLE);
			y.tick(1, false);
			Guard.up(y.player).take(answer, y.player.getEyePosition());
			check(helper, Ripostes.ready(y.player) && y.player.getHealth() == health, "parried again");
			Guard.hold(y.player, false, GuardStance.MIDDLE);
			Swing.press(y.player);
			check(helper, Swing.of(y.player).riposteDepth == 2 && Swing.of(y.player).riposte, "your answer goes deeper: %s", Swing.of(y.player).riposteDepth);
		});
	}

	@GameTest
	public void aGivingGuardLetsAStringRun(GameTestHelper helper) {
		yard(helper, y -> {
			y.order("GIVE", 0, 1.0F, false);
			y.tick(5, true);
			check(helper, Guard.up(y.partner) != null && !Swing.busy(y.partner), "stands with its guard up, and doesn't strike");
			Swing.press(y.player, Strings.A);
			Swing swing = Swing.of(y.player);
			for (int t = 0; t < 120 && Swing.busy(y.player); t++) {
				if (swing.state == Swing.State.ATTACK && !swing.queued && y.player.tickCount - swing.began == 6) {
					Swing.press(y.player);
				}
				y.tick(1, true);
				check(helper, !swing.recoil, "nothing throws you back");
			}
			check(helper, y.events.contains("steer." + Strings.A), "the steered blow counts: %s", y.events);
			check(helper, y.events.contains("finisher"), "and the string runs to its end: %s", y.events);
			check(helper, y.partner.getHealth() == y.partner.getMaxHealth(), "nobody's hurt");
			check(helper, !Posture.broken(y.partner) && !Stagger.reeling(y.partner), "nor put off their stance");
		});
	}

	@GameTest
	public void aFirmGuardIsStruckRound(GameTestHelper helper) {
		yard(helper, y -> {
			int round = 0, held = 0;
			for (int line = -1; line <= 1; line++) {
				y.order("FIRM", line, 1.0F, false);
				y.tick(12, true);
				check(helper, Guard.up(y.partner) != null && Guard.up(y.partner).stance == Drill.stance(line), "holds the line it's told: %s, reeling %s, disabled %s, %s off, holding %s, stance %s, using %s, line %s", Guard.up(y.partner) != null,
					Stagger.reeling(y.partner), ArmedHumanoids.disabled(y.partner), y.partner.distanceTo(y.player), y.partner.getMainHandItem(), Guard.of(y.partner).stance,
					y.partner.isUsingItem(), line);
				for (int direction : new int[] {Strings.W, Strings.A, Strings.D}) {
					y.events.clear();
					float health = y.partner.getHealth();
					Swing.press(y.player, direction);
					y.tick(24, true);
					check(helper, y.events.contains("open_line") == y.partner.getHealth() < health, "round it when it lands: %s", y.events);
					if (y.events.contains("open_line")) {
						round++;
					} else {
						held++;
					}
					y.rest();
				}
			}
			check(helper, round > 0 && held > 0, "some lines are open and some shut: %s, %s", round, held);
		});
	}

	/** The blow that would cut a broken arm off, struck over and over: never in a lesson, soon enough out of one. */
	@GameTest
	public void aLessonCutsNoLimbOff(GameTestHelper helper) {
		yard(helper, y -> {
			var source = helper.getLevel().damageSources().playerAttack(y.player);
			Runnable blow = () -> BladeSweep.land(y.player, y.partner, Dismember.RIGHT_ARM, y.player.getMainHandItem(),
				() -> Dismember.severOnOverkill(y.partner, Dismember.RIGHT_ARM, source));
			y.order("ANY", 0, 1.0F, false);
			for (int n = 0; n < 300; n++) {
				blow.run();
			}
			check(helper, Dismember.missing(y.partner) == 0, "a lesson cuts nothing off: %s", Dismember.missing(y.partner));
			Drill.end(y.partner);
			for (int n = 0; n < 300 && Dismember.missing(y.partner) == 0; n++) {
				blow.run();
			}
			check(helper, Dismember.missing(y.partner) == Dismember.RIGHT_ARM, "a fight does: %s", Dismember.missing(y.partner));
		});
	}

	@GameTest
	public void redIsRedAndDodgingItCounts(GameTestHelper helper) {
		yard(helper, y -> {
			y.order("RED", 0, 1.0F, false);
			Swing swing = y.blow();
			check(helper, Unparryable.heavy(swing), "the partner's blow is a red one");
			Vec3 off = helper.absoluteVec(new Vec3(4.5, 1, -3.5));
			y.player.snapTo(off.x, off.y, off.z, 0, 0);
			for (int t = 0; t < 40 && Swing.busy(y.partner); t++) {
				run(helper, 1, y.player, y.partner);
			}
			check(helper, y.events.contains("red_missed"), "and it found nobody: %s, move %s of %s ticks, state %s, recoil %s, struck %s, landed %s", y.events, swing.move, swing.paced, swing.state, swing.recoil,
				swing.struck, swing.landed);
		});
	}

	// ---------------------------------------------------------------- what's said

	@GameTest
	public void aTrainerCallsWhatWentWrong(GameTestHelper helper) {
		yard(helper, y -> {
			var hurt = net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.invoker();
			var by = helper.getLevel().damageSources().mobAttack(y.partner);
			hurt.afterDamage(y.player, by, 1, 1, false);
			run(helper, Coaching.LATE + 2, y.player, y.partner);
			check(helper, y.cues.equals(List.of("open")), "struck with no guard: %s", y.cues);
			run(helper, Coaching.LINE_EVERY, y.player, y.partner);
			hurt.afterDamage(y.player, by, 1, 1, false);
			run(helper, 2, y.player, y.partner);
			Guard.hold(y.player, true, GuardStance.MIDDLE);
			run(helper, Coaching.LATE + 2, y.player, y.partner);
			check(helper, y.cues.equals(List.of("open", "late")), "a guard that came too late: %s", y.cues);
			y.rest();
			run(helper, Coaching.LINE_EVERY, y.player, y.partner);
			y.player.setYRot(turned(helper, 180));
			y.player.setYHeadRot(turned(helper, 180));
			y.player.yBodyRot = turned(helper, 180);
			Swing.press(y.player);
			run(helper, 40, y.player, y.partner);
			check(helper, y.cues.equals(List.of("open", "late", "whiff")), "a swing at air: %s", y.cues);
		});
	}

	@GameTest
	public void aParryLeftUnansweredIsCalled(GameTestHelper helper) {
		yard(helper, y -> {
			y.order("LINE", 0, 1.0F, false);
			Swing swing = y.blow();
			Guard.hold(y.player, true, GuardStance.MIDDLE);
			run(helper, 1, y.player, y.partner);
			Guard.up(y.player).take(swing, y.player.getEyePosition());
			check(helper, y.events.contains("met.parry"), "parried: %s", y.events);
			run(helper, Guard.RIPOSTE_TICKS + Coaching.ANSWER_LATE + 2, y.player, y.partner);
			check(helper, y.cues.contains("no_answer"), "no answer came: %s", y.cues);
		});
	}

	@GameTest
	public void aCompanionShoutsOneAtYourBack(GameTestHelper helper) {
		yard(helper, y -> {
			y.partner.setTarget(y.player);
			Coaching.look(y.player);
			check(helper, y.cues.isEmpty(), "one before you needs no call: %s", y.cues);
			y.player.setYHeadRot(turned(helper, 180));
			Coaching.look(y.player);
			check(helper, y.cues.isEmpty(), "nor while you're training: %s", y.cues);
			Coaching.done(y.player);
			Coaching.look(y.player);
			check(helper, y.cues.equals(List.of("warn.behind")), "behind you: %s", y.cues);
			y.player.tickCount += Coaching.WARN_EVERY + 1;
			Coaching.sign(helper.getLevel(), y.partner.getEyePosition(), false);
			check(helper, y.cues.equals(List.of("warn.behind", "warn.red")), "a red one coming: %s", y.cues);
			Coaching.sign(helper.getLevel(), y.partner.getEyePosition(), true);
			check(helper, y.cues.size() == 2, "but not all at once: %s", y.cues);
		});
	}
}
