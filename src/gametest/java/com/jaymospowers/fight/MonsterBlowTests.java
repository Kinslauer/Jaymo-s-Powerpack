package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.*;

import com.jaymospowers.JaymosPowers;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Claws, jaws and fists on the core ({@link MonsterBlows}): where they come in, what they meet, their wind-up, and the zombie's leap. */
public final class MonsterBlowTests {
	private static Mob monster(GameTestHelper helper, EntityType<? extends Mob> type, double z) {
		Mob foe = helper.spawn(type, new Vec3(4.5, 1, z), EntitySpawnReason.MOB_SUMMONED);
		foe.setNoAi(true);
		foe.setBaby(false);
		// (now and then one is spawned riding something, and nothing leaps from a saddle)
		if (foe.getVehicle() instanceof net.minecraft.world.entity.Entity mount) {
			foe.stopRiding();
			mount.discard();
		}
		foe.tickCount = 100;
		stand(helper, foe, new Vec3(4.5, 1, z), 0, ItemStack.EMPTY);
		return foe;
	}

	private static float hurt(GameTestHelper helper, Mob foe, LivingEntity body, float amount) {
		float whole = body.getHealth();
		body.hurtServer(helper.getLevel(), body.damageSources().mobAttack(foe), amount);
		return whole - body.getHealth();
	}

	private static boolean stops(GameTestHelper helper, EntityType<? extends Mob> type, GuardStance stance) {
		LivingEntity body = dummy(helper);
		stand(helper, body, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		Mob foe = monster(helper, type, 2.6);
		Guard.hold(body, true, stance);
		run(helper, 20, body);
		boolean met = hurt(helper, foe, body, 3) == 0;
		foe.discard();
		done(helper, body);
		body.discard();
		return met;
	}

	/** One marked for the core has its blows there with the monsters' switch off, and is red only when it says so. */
	@GameTest
	public void aMarkedOneIsAlwaysOnTheCore(GameTestHelper helper) {
		floor(helper);
		Mob one = monster(helper, EntityTypes.IRON_GOLEM, 2.6);
		Boolean before = MonsterBlows.test;
		MonsterBlows.test = false;
		try {
			check(helper, !MonsterBlows.on(one) && MonsterBlows.red(one, 50.0F) && !MonsterBlows.red(one, 1.0F), "an ordinary one: off, and red by its weight");
			one.addTag(ArmedHumanoids.ALWAYS);
			check(helper, MonsterBlows.on(one) && !MonsterBlows.red(one, 50.0F), "a marked one: on, and a heavy blow it doesn't call red isn't");
			one.addTag(Unparryable.TAG);
			check(helper, MonsterBlows.red(one, 1.0F), "and one it does call red is");
		} finally {
			MonsterBlows.test = before;
		}
		one.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void aBlowComesAlongItsOwnLimb(GameTestHelper helper) {
		floor(helper);
		MonsterBlows.test = true;
		try {
			StringBuilder table = new StringBuilder();
			for (var type : List.of(EntityTypes.ZOMBIE, EntityTypes.IRON_GOLEM, EntityTypes.ENDERMAN, EntityTypes.WOLF, EntityTypes.SPIDER, EntityTypes.RAVAGER,
				EntityTypes.POLAR_BEAR, EntityTypes.SILVERFISH, EntityTypes.HOGLIN, EntityTypes.WARDEN)) {
				Mob one = monster(helper, type, 2.6);
				LivingEntity body = dummy(helper);
				check(helper, BlowLines.known(one), "%s has its own line", type);
				Vec3[][] path = BlowLines.path(one, body);
				check(helper, path != null && path[1][1].distanceToSqr(path[0][1]) <= BlowLines.PATH * BlowLines.PATH + 0.01, "%s: a blow's way in is short", type);
				table.append(String.format("%n[limb-table] %-28s lands %.2f up from %.2f", type, path[1][1].y - body.getY(), path[0][1].y - body.getY()));
				one.discard();
				body.discard();
				int stopped = 0;
				for (GuardStance stance : GuardStance.values()) {
					boolean met = stops(helper, type, stance);
					stopped += met ? 1 : 0;
					table.append(met ? " #" : " .").append(stance.id());
				}
				check(helper, stopped > 0, "%s: some guard meets it%s", type, table);
			}
			JaymosPowers.LOGGER.info("where monsters' blows come in{}", table);
			check(helper, stops(helper, EntityTypes.ZOMBIE, GuardStance.MIDDLE), "the middle guard meets a zombie's arms%s", table);
			check(helper, stops(helper, EntityTypes.IRON_GOLEM, GuardStance.HIGH), "the high guard meets a golem's fist%s", table);
			check(helper, stops(helper, EntityTypes.WOLF, GuardStance.LOW) && !stops(helper, EntityTypes.WOLF, GuardStance.HIGH), "a wolf bites low%s", table);
			check(helper, !stops(helper, EntityTypes.SILVERFISH, GuardStance.HIGH), "a silverfish bites under the high guard%s", table);
		} finally {
			MonsterBlows.test = null;
		}
		helper.succeed();
	}

	@GameTest
	public void aLiveBladeClashesWithALimb(GameTestHelper helper) {
		floor(helper);
		MonsterBlows.test = true;
		try {
			for (boolean strong : new boolean[] {false, true}) {
				ServerPlayer body = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
				Mob foe = monster(helper, EntityTypes.ZOMBIE, 2.6);
				Swing.press(body);
				Swing swing = Swing.of(body);
				// (each tick of the live blade in turn, till the arms are across it)
				float lost = 1;
				boolean met = false;
				Move move = swing.move;
				Vec3[][] path = BlowLines.path(foe, body);
				foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
				foe.setHealth(1000);
				for (int t = 0; t < move.duration() && !met; t++) {
					run(helper, 1, body);
					if (swing.last != null && move.live(body.tickCount - swing.start) && Guard.meetsLimb(swing.last, path, MonsterBlows.CLASH_GAP) != null) {
						met = true;
						lost = MonsterBlows.met(body, body.damageSources().mobAttack(foe), strong ? 25 : 1) ? 0 : 1;
					}
				}
				check(helper, met, "the blade crosses the arms");
				check(helper, lost == (strong ? 1 : 0) && (swing.state != Swing.State.ATTACK) == strong, "%s limb: lost %s, blade thrown back %s", strong ? "a mighty" : "a weak", lost, swing.state);
				foe.discard();
				done(helper, body);
			}
		} finally {
			MonsterBlows.test = null;
		}
		helper.succeed();
	}

	@GameTest
	public void aWallTakesTheBlow(GameTestHelper helper) {
		floor(helper);
		LivingEntity body = dummy(helper);
		stand(helper, body, new Vec3(4.5, 1, 4.6), 180, ItemStack.EMPTY);
		for (int x = 2; x < 7; x++) {
			for (int y = 1; y < 5; y++) {
				helper.setBlock(x, y, 3, Blocks.STONE);
			}
		}
		Mob foe = monster(helper, EntityTypes.ZOMBIE, 2.4);
		try {
			MonsterBlows.test = true;
			check(helper, hurt(helper, foe, body, 3) == 0, "the wall between them takes it");
			MonsterBlows.test = false;
			check(helper, hurt(helper, foe, body, 3) > 0, "with the switch off it lands as it always did");
		} finally {
			MonsterBlows.test = null;
		}
		helper.succeed();
	}

	@GameTest
	public void aRedBlowTakesAPreciseParry(GameTestHelper helper) {
		floor(helper);
		LivingEntity body = dummy(helper);
		Mob foe = monster(helper, EntityTypes.IRON_GOLEM, 2.4);
		try {
			MonsterBlows.test = true;
			for (int held : new int[] {1, 5}) {
				stand(helper, body, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
				run(helper, 20, body);
				Guard.hold(body, true, GuardStance.HIGH);
				run(helper, held, body);
				check(helper, hurt(helper, foe, body, 12) == 0, "a guard still takes a red blow");
				check(helper, Guard.riposte(body) > 1 == (held == 1), "only the first moments parry a red blow (%s ticks)", held);
				done(helper, body);
			}
		} finally {
			MonsterBlows.test = null;
		}
		helper.succeed();
	}

	@GameTest
	public void theGamesOwnMonstersWindUp(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		LivingEntity body = dummy(helper);
		PathfinderMob wolf = (PathfinderMob) monster(helper, EntityTypes.SPIDER, 2.8);
		wolf.setNoAi(false);
		try {
			stand(helper, body, new Vec3(4.5, 1, 4.1), 180, ItemStack.EMPTY);
			MeleeAttackGoal goal = new MeleeAttackGoal(wolf, 1, true);
			wolf.setTarget(body);
			check(helper, !MonsterBlows.nearby(wolf), "off to begin with");
			MonsterBlows.test = true;
			check(helper, MonsterBlows.nearby(wolf), "one of the game's own, a player near");
			goal.tick();
			check(helper, MonsterBlows.busy(wolf) && body.getHealth() == body.getMaxHealth(), "it winds up first");
			run(helper, MonsterBlows.WIND_UP - 1, wolf, body);
			check(helper, body.getHealth() == body.getMaxHealth(), "nothing yet");
			run(helper, 1, wolf, body);
			check(helper, body.getHealth() < body.getMaxHealth() && !MonsterBlows.busy(wolf), "then it lands");
			body.setHealth(body.getMaxHealth());
			body.damageCooldownTime = 0;
			// moved out of the way: a miss
			MonsterBlows.begin(wolf, body);
			run(helper, 2, wolf, body);
			stand(helper, body, new Vec3(4.5, 1, 7.5), 180, ItemStack.EMPTY);
			run(helper, 5, wolf, body);
			check(helper, body.getHealth() == body.getMaxHealth(), "a blow finds nobody where they were");
			// a player who slips it just in time
			ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
			MonsterBlows.begin(wolf, player);
			run(helper, 3, wolf, player);
			check(helper, Dodge.begin(player, Dodge.STEP), "a step");
			Vec3 off = helper.absoluteVec(new Vec3(4.5, 1, 7.5));
			player.setPos(off);
			run(helper, 3, wolf, player);
			check(helper, Dodge.opening(player) > 1, "slipping it in time is a perfect dodge");
			// a hard hitter's is red and slower
			wolf.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(12);
			stand(helper, body, new Vec3(4.5, 1, 4.1), 180, ItemStack.EMPTY);
			MonsterBlows.begin(wolf, body);
			run(helper, MonsterBlows.RED_WIND_UP - 1, wolf, body);
			check(helper, body.getHealth() == body.getMaxHealth(), "a red blow takes longer");
			run(helper, 1, wolf, body);
			check(helper, body.getHealth() < body.getMaxHealth() && !wolf.entityTags().contains(Unparryable.TAG), "and lands, its mark gone after");
			done(helper, player);
			player.discard();
		} finally {
			MonsterBlows.test = null;
			wolf.discard();
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	/** A player who can be hurt (Fabric's stand-in can't be, the helper's own is always in creative). */
	public static ServerPlayer real(GameTestHelper helper) {
		return real(helper.getLevel().getServer(), helper.getLevel());
	}

	/** As {@link #real(GameTestHelper)}, with no test about it (a photo shoot's). */
	public static ServerPlayer real(net.minecraft.server.MinecraftServer server, net.minecraft.server.level.ServerLevel level) {
		var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "leapt_at"), false);
		ServerPlayer player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
		var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
		new io.netty.channel.embedded.EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		return player;
	}

	/** One leap at {@code body}, its flight walked by hand: how it ended. */
	private static String leap(GameTestHelper helper, ServerPlayer body, String answer) {
		Vec3 at = new Vec3(4.5, 1, 6.3);
		int now = body.tickCount;
		ready(helper, body, at, 180, stack(Style.SWORD));
		body.tickCount = Math.max(now, 100) + 100;
		body.damageCooldownTime = 0;
		Zombie zombie = (Zombie) monster(helper, EntityTypes.ZOMBIE, 1.5);
		zombie.setNoAi(false);
		zombie.setTarget(body);
		try {
			ZombieLunge goal = new ZombieLunge(zombie);
			check(helper, goal.canUse(), "a zombie a few blocks off lunges: %s at %s, target %s, ground %s, riding %s, sees %s, legs %s, arms %s, busy %s %s, reeling %s", zombie, zombie.distanceTo(body), zombie.getTarget(), zombie.onGround(),
				zombie.isPassenger(), zombie.hasLineOfSight(body), com.jaymospowers.core.Dismember.hasLegs(zombie), com.jaymospowers.core.Dismember.canAttack(zombie), Swing.busy(zombie), MonsterBlows.busy(zombie), Stagger.reeling(zombie));
			goal.start();
			check(helper, zombie.getPose() == net.minecraft.world.entity.Pose.CROUCHING, "it crouches first");
			for (int t = 0; t <= ZombieLunge.WINDUP; t++) {
				check(helper, !ZombieLunge.flying(zombie), "not before its wind-up's over");
				goal.tick();
				run(helper, 1, zombie, body);
			}
			check(helper, ZombieLunge.flying(zombie), "it leaps");
			if (answer.equals("held")) {
				Guard.hold(body, true, GuardStance.MIDDLE);
				run(helper, Guard.PARRY_TICKS + 4, body);
			}
			Vec3 from = zombie.position(), to = body.position();
			for (int t = 1; t <= 12 && ZombieLunge.flying(zombie); t++) {
				if (t == 8 && answer.equals("parry")) {
					Guard.hold(body, true, GuardStance.MIDDLE);
				} else if (t == 8 && answer.equals("dodge")) {
					Dodge.begin(body, Dodge.STEP);
					body.setPos(to.add(2.4, 0, 0));
				}
				zombie.setPos(from.lerp(to, t / 12.0));
				zombie.setOnGround(t == 12);
				run(helper, 1, zombie, body);
			}
			return (body.getHealth() < body.getMaxHealth() ? "hurt" : "whole") + (ZombieLunge.sprawled(zombie) ? " sprawled" : "")
				+ (Dodge.opening(body) > 1 ? " slipped" : "") + (Guard.riposte(body) > 1 ? " parried" : "")
				+ (zombie.entityTags().contains(Unparryable.VIOLET) ? " still violet" : "");
		} finally {
			zombie.discard();
			done(helper, body);
			Guard.hold(body, false, GuardStance.MIDDLE);
			run(helper, 40, body);
		}
	}

	@GameTest
	public void aZombiesLeapIsParriedOrDodged(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		ServerPlayer body = real(helper);
		try {
			Zombie plain = swordsman(helper, 1, false);
			plain.setTarget(body);
			check(helper, !new ZombieLunge(plain).canUse(), "off to begin with");
			plain.discard();
			ZombieLunge.test = true;
			String[][] want = {{"none", "hurt"}, {"held", "hurt"}, {"parry", "whole sprawled parried"}, {"dodge", "whole sprawled slipped"}};
			for (String[] one : want) {
				String end = leap(helper, body, one[0]);
				check(helper, end.equals(one[1]), "%s: %s, not %s", one[0], end, one[1]);
			}
		} finally {
			ZombieLunge.test = null;
			helper.getLevel().getServer().getPlayerList().remove(body);
			unwatch(helper, viewer);
		}
		helper.succeed();
	}
}
