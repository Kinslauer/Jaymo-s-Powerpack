package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.armed;
import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.fighter;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.run;
import static com.jaymospowers.fight.GuardTests.stack;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.LimbBoxes;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyClips.Clip;
import com.jaymospowers.fight.anim.BodyClips.Motion;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.phys.Vec3;

/**
 * Who stays up when shoved: a broken posture staggers a person and a heavy blow floors them, most of many shoves end with
 * them standing, and the look of a body catching its balance (Kitchen's BalanceShoves) never moves the limbs the fight is
 * judged by. How the steps look is drawn on the client and isn't tested here.
 */
public final class BalanceTests {
	private static boolean down(LivingEntity body) {
		return Tripped.tripped(body) || KitchenCompat.limpMob(body);
	}

	@GameTest
	public void aWornOutGuardStaggersAPersonAndAHeavyFloorsThem(GameTestHelper helper) {
		floor(helper);
		ServerPlayer foe = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		Mob body = armed(helper, EntityTypes.PILLAGER, new Vec3(4.5, 1, 4.1), 180, Style.SWORD);
		for (int i = 0; i < 200; i++) {
			Posture.breakGuard(body, foe, false);
			check(helper, !down(body), "a worn out guard leaves them on their feet, break %s", i);
		}
		check(helper, Posture.broken(body) && Stagger.reeling(body) && Opening.broken(body), "reeling, and open all the same");
		Posture.breakGuard(body, foe, true);
		check(helper, down(body), "a heavy blow puts them down");
		body.discard();
		done(helper, foe);
		helper.succeed();
	}

	/** Seeded, so a failure repeats: each is shoved as a guard's bash does, half of them with their posture broken too. */
	@GameTest(maxTicks = 100)
	public void nineShovesInTenEndStanding(GameTestHelper helper) {
		floor(helper);
		ServerPlayer foe = fighter(helper, new Vec3(0.5, 1, 0.5), 0, stack(Style.SWORD));
		Random random = new Random(4619);
		List<Mob> shoved = new ArrayList<>();
		for (int i = 0; i < 16; i++) {
			Mob body = armed(helper, EntityTypes.PILLAGER, new Vec3(2.0 + i % 4 * 1.3, 1, 2.0 + i / 4 * 1.3), random.nextInt(360), Style.SWORD);
			body.setPersistenceRequired();
			double way = random.nextDouble() * Math.PI * 2.0, push = 0.25 + random.nextDouble() * 0.3;
			if (i % 2 == 0) {
				Posture.breakGuard(body, foe, false);
			}
			body.push(Math.cos(way) * push, 0.12, Math.sin(way) * push);
			KitchenCompat.offBalance(body, Math.cos(way) * push, 0.12, Math.sin(way) * push, 0.6, 0.0F, 0);
			shoved.add(body);
		}
		int[] fell = new int[1];
		boolean[] counted = new boolean[16];
		for (int t = 1; t <= 50; t++) {
			helper.runAfterDelay(t, () -> {
				for (int i = 0; i < counted.length; i++) {
					if (!counted[i] && (down(shoved.get(i)) || !shoved.get(i).isAlive())) {
						counted[i] = true;
						fell[0]++;
					}
				}
			});
		}
		helper.runAfterDelay(51, () -> {
			shoved.forEach(Mob::discard);
			done(helper, foe);
			check(helper, fell[0] <= 1, "at most one in ten goes down: %s of 16", fell[0]);
			helper.succeed();
		});
	}

	/** What falling has done to each body watched here (before armour and the rest have their say). */
	private static final java.util.Map<java.util.UUID, Float> FALLS = new java.util.concurrent.ConcurrentHashMap<>();
	private static boolean watching;

	private static void watchFalls(LivingEntity body) {
		if (!watching) {
			watching = true;
			net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
				if (source.is(net.minecraft.tags.DamageTypeTags.IS_FALL)) {
					FALLS.computeIfPresent(entity.getUUID(), (id, was) -> was + base);
				}
			});
		}
		FALLS.put(body.getUUID(), 0.0F);
	}

	/**
	 * Shoved off a height they go limp on the way down, and the landing hurts them as it does one who falls it standing;
	 * shoved down a step they keep their feet.
	 */
	// (the sky is open: the room's own ceiling would hold the head of one this high up)
	@GameTest(maxTicks = 80, skyAccess = true)
	public void shovedOffAHeightTheyTumble(GameTestHelper helper) {
		floor(helper);
		// shoved off five blocks, down one, and off five by something that tells nobody of it: that one falls standing
		int[] tall = {5, 1, 5};
		Mob[] body = new Mob[3];
		boolean[] limp = new boolean[3];
		StringBuilder way = new StringBuilder();
		for (int i = 0; i < 3; i++) {
			for (int y = 1; y <= tall[i]; y++) {
				helper.setBlock(2, y, 1 + i * 2, net.minecraft.world.level.block.Blocks.STONE);
			}
			body[i] = armed(helper, EntityTypes.PILLAGER, new Vec3(2.5, tall[i] + 1, 1.5 + i * 2), 0, Style.SWORD);
			body[i].setPersistenceRequired();
			// (with Powers a fall hurts only past twice its kind's safe one, SafeFall: here past the three blocks that adds)
			body[i].getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SAFE_FALL_DISTANCE).setBaseValue(0.0);
			watchFalls(body[i]);
			// (the last by more: nothing else helps it over the edge)
			body[i].push(i < 2 ? 0.3 : 0.5, 0.12, 0.0);
			if (i < 2) {
				KitchenCompat.offBalance(body[i], 0.3, 0.12, 0.0, 0.6, 0.0F, 0);
			}
		}
		for (int t = 1; t <= 40; t++) {
			helper.runAfterDelay(t, () -> {
				for (int i = 0; i < 3; i++) {
					limp[i] |= KitchenCompat.limpMob(body[i]);
				}
				way.append(String.format(java.util.Locale.ROOT, "%.1f ", helper.relativeVec(body[0].position()).y));
			});
		}
		helper.runAfterDelay(41, () -> {
			float[] hurt = new float[3];
			for (int i = 0; i < 3; i++) {
				hurt[i] = FALLS.remove(body[i].getUUID());
				body[i].discard();
			}
			check(helper, limp[0], "shoved off five blocks they go limp: heights %s", way);
			check(helper, !limp[1], "shoved down one block they keep their feet");
			check(helper, hurt[2] > 0.0F, "falling five blocks standing hurts: %s", hurt[2]);
			check(helper, Math.abs(hurt[0] - hurt[2]) <= 1.0F && hurt[0] > 0.0F, "and limp as much: %s against %s, heights %s", hurt[0], hurt[2], way);
			helper.succeed();
		});
	}

	/** Every limb a blow or an arrow is judged by, to the last digit. */
	private static String limbs(LivingEntity body) {
		StringBuilder out = new StringBuilder();
		for (LimbBoxes.Box box : LimbBoxes.of(body)) {
			out.append(box.part()).append(box.center()).append(Arrays.toString(box.axes())).append(Arrays.toString(box.half()));
		}
		Guard guard = Guard.up(body);
		if (guard != null) {
			for (Vec3[] line : guard.lines()) {
				out.append(Arrays.toString(line));
			}
		}
		return out.append(rig(body, Style.FIST, Grip.FISTS)).append(rig(body, Style.SWORD, Grip.ONE)).toString();
	}

	/** The body a blow is laid on and struck from ({@link BodyRig}), stood as {@code body} stands now in {@code style}'s guard. */
	private static String rig(LivingEntity body, Style style, Grip grip) {
		Clip idle = style.clips.get(Motion.IDLE);
		if (idle == null) {
			return "";
		}
		float[] pose = new float[BodyClips.CHANNELS];
		idle.sample(0.0F, pose);
		BodyRig rig = new BodyRig();
		Vec3 feet = body.position();
		float yaw = body.yBodyRot, scale = body.getScale();
		rig.standing().apply(pose, body.getMainArm() == HumanoidArm.RIGHT ? 1 : -1, body.getYHeadRot() - yaw, body.getXRot(), 0.0F, body.onGround(),
			body.isCrouching(), body.isPassenger(), false, grip, !body.getOffhandItem().isEmpty());
		StringBuilder out = new StringBuilder().append(rig.head(feet, yaw, scale)).append(rig.torso(feet, yaw, scale))
			.append(Arrays.toString(rig.torsoAxes(yaw)));
		for (BodyRig.Part part : new BodyRig.Part[] {rig.head, rig.body, rig.rightArm, rig.leftArm, rig.rightLeg, rig.leftLeg}) {
			out.append(Arrays.toString(new float[] {part.x, part.y, part.z, part.xRot, part.yRot, part.zRot, part.bend}));
		}
		if (grip == Grip.FISTS) {
			out.append(Arrays.deepToString(rig.arms(feet, yaw, scale))).append(Arrays.deepToString(rig.forearms(feet, yaw, scale, 2.0F)));
		} else {
			Vec3[] edge = new Vec3[2];
			rig.blade(feet, yaw, scale, 0.2F, 1.0F, edge);
			out.append(Arrays.toString(edge));
		}
		return out.toString();
	}

	/** An ordinary blow is seen to rock whoever it lands on, wherever it lands, and that's all: they stand where they stood. */
	@GameTest
	public void ordinaryBlowsRockAPersonWithoutMovingThem(GameTestHelper helper) {
		floor(helper);
		for (int part : new int[] {LimbBoxes.TORSO, Dismember.HEAD, Dismember.RIGHT_ARM}) {
			ServerPlayer foe = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
			Mob body = armed(helper, EntityTypes.PILLAGER, new Vec3(4.5, 1, 4.1), 180, Style.SWORD);
			Guard.drop(body);
			Swing.press(foe);
			check(helper, Swing.of(foe) != null, "a stroke under way");
			String still = limbs(body);
			Vec3 at = body.position(), speed = body.getDeltaMovement();
			Stagger.hit(Swing.of(foe), body, part);
			check(helper, Stagger.reeling(body), "the blow reels them, part %s", part);
			check(helper, !down(body), "an ordinary blow leaves them on their feet, part %s", part);
			check(helper, limbs(body).equals(still), "the limbs a fight reads stay put, part %s", part);
			check(helper, body.position().equals(at) && body.getDeltaMovement().equals(speed), "showing it moves nobody, part %s", part);
			body.discard();
			done(helper, foe);
		}
		helper.succeed();
	}

	@GameTest
	@SuppressWarnings("unchecked")
	public void balanceNeverMovesTheLimbsTheFightReads(GameTestHelper helper) {
		floor(helper);
		var server = helper.getLevel().getServer();
		GameRule<Boolean> rule;
		try {
			rule = (GameRule<Boolean>) Class.forName("com.jaymoskitchen.corpse.GoreRules").getField("BALANCE").get(null);
		} catch (ReflectiveOperationException e) {
			throw helper.assertionException("the Kitchen in this game has no balance rule: build kitchen/ first");
		}
		Mob body = armed(helper, EntityTypes.PILLAGER, new Vec3(4.5, 1, 4.1), 180, Style.SWORD);
		ServerPlayer player = fighter(helper, new Vec3(2.5, 1, 4.1), 180, stack(Style.SWORD));
		Guard.hold(player, true, GuardStance.MIDDLE);
		run(helper, 20, player);
		boolean was = helper.getLevel().getGameRules().get(rule);
		try {
			for (LivingEntity one : new LivingEntity[] {body, player}) {
				String still = limbs(one);
				check(helper, !still.isEmpty(), "it has limbs to compare");
				helper.getLevel().getGameRules().set(rule, false, server);
				check(helper, !KitchenCompat.offBalance(one, 0.4, 0.1, 0.0, 0.6, 1.0F, 30), "switched off, nobody is told");
				check(helper, limbs(one).equals(still), "off: the limbs are where they were");
				helper.getLevel().getGameRules().set(rule, true, server);
				check(helper, KitchenCompat.offBalance(one, 0.4, 0.1, 0.0, 0.6, 1.0F, 30), "switched on, they are");
				check(helper, limbs(one).equals(still), "on: the very same limbs");
			}
			check(helper, KitchenCompat.knockBackLimp(body, 0, 0.2, 0), "knocked limp");
			check(helper, !KitchenCompat.offBalance(body, 0.4, 0.1, 0.0, 0.6, 1.0F, 30), "a body on the ground has no balance to catch");
		} finally {
			helper.getLevel().getGameRules().set(rule, was, server);
		}
		body.discard();
		done(helper, player);
		helper.succeed();
	}
}
