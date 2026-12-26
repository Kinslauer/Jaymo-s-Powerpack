package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Duels;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

public final class PeopleFightTests {
	private static void check(GameTestHelper helper, boolean value, String what) {
		if (!value) {
			throw helper.assertionException(what);
		}
	}

	private static Villager guard(GameTestHelper helper, double x, double z, float yaw) {
		Vec3 at = helper.absoluteVec(new Vec3(x, 1, z));
		Villager v = McaCompat.spawnGuard(helper.getLevel(), at);
		v.snapTo(at.x, at.y, at.z, yaw, 0);
		v.setYHeadRot(yaw);
		v.yBodyRot = yaw;
		v.setOnGround(true);
		v.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		return v;
	}

	private static net.minecraft.server.level.ServerPlayer player(GameTestHelper helper) {
		var player = net.fabricmc.fabric.api.entity.FakePlayer.get(helper.getLevel(),
			new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "practice"));
		player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		helper.getLevel().addNewPlayer(player);
		player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
		return player;
	}

	private static boolean enabled() throws ReflectiveOperationException {
		return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")
			&& Class.forName("com.jaymospowers.fight.FightModules").getField("ARMED_PEOPLE").getBoolean(null);
	}

	@GameTest(maxTicks = 180)
	public void approachPlayer(GameTestHelper helper) throws ReflectiveOperationException {
		if (!enabled()) {
			helper.succeed();
			return;
		}
		for (int x = 0; x <= 7; x++) {
			for (int z = 0; z <= 7; z++) {
				helper.setBlock(x, 0, z, net.minecraft.world.level.block.Blocks.STONE);
			}
		}
		var player = player(helper);
		var at = helper.absoluteVec(new Vec3(5.5, 1, 6));
		player.snapTo(at.x, at.y, at.z, 180, 0);
		var guard = guard(helper, 1.5, 1.5, 0);
		float health = player.getHealth();
		boolean[] stroke = {false};
		var busy = Class.forName("com.jaymospowers.fight.Swing").getMethod("busy", LivingEntity.class);
		helper.onEachTick(() -> {
			Comrades.aim(guard, player);
			guard.getLookControl().setLookAt(player, 30, 30);
			if (guard.distanceTo(player) > 2.5 && guard.getNavigation().isDone()) {
				guard.getNavigation().moveTo(player, 1.0);
			}
			try {
				stroke[0] |= (boolean) busy.invoke(null, guard);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			if (guard.tickCount % 40 == 0) {
				System.out.println("MCA approach gap " + guard.distanceTo(player) + " stroke " + stroke[0]
					+ " allowed " + BetterCombatBridge.ordinary(guard, player) + " health " + player.getHealth());
			}
			if (stroke[0] && player.getHealth() < health) {
				guard.discard();
				helper.getLevel().removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
				helper.succeed();
			}
		});
	}

	@GameTest
	public void ordersAreRevocable(GameTestHelper helper) throws ReflectiveOperationException {
		var a = guard(helper, 2, 2, 0);
		var b = guard(helper, 2, 4, 180);
		var player = player(helper);
		try {
			check(helper, !BetterCombatBridge.ordinary(a, b), "town guards spare one another");
			b.setAttached(Followers.ORDER, new Followers.Order(Followers.FOLLOW, player.getUUID(), 0));
			check(helper, !BetterCombatBridge.ordinary(b, player), "hired guard spares employer");
			check(helper, BetterCombatBridge.ordinary(a, b), "different sides can fight");
			b.setAttached(Captives.BOUND, true);
			check(helper, !BetterCombatBridge.ordinary(a, b) && !BetterCombatBridge.ordinary(b, a), "chains protect both ways");
			b.removeAttached(Captives.BOUND);
			b.setAttached(Captives.CAPTIVE, new Captives.Captive(1, java.util.Optional.empty(), 0, 0));
			check(helper, !BetterCombatBridge.ordinary(a, b), "captive in custody");
			b.removeAttached(Captives.CAPTIVE);
			var world = Factions.level(helper.getLevel().getServer());
			var old = world.getAttachedOrElse(FieldRansoms.RANSOMS, java.util.Map.of());
			try {
				world.setAttached(FieldRansoms.RANSOMS, java.util.Map.of(b.getUUID().toString(), new FieldRansoms.Ransom(1, 2, 15, 0, false, 0)));
				check(helper, !BetterCombatBridge.ordinary(a, b) && !BetterCombatBridge.ordinary(b, a), "held for ransom");
			} finally {
				world.setAttached(FieldRansoms.RANSOMS, old);
			}
			b.addTag(Downed.DOWNED_TAG);
			check(helper, !BetterCombatBridge.ordinary(a, b) && !BetterCombatBridge.ordinary(b, a), "downed");
			b.removeTag(Downed.DOWNED_TAG);
			a.addTag(Turns.POWERS_WAITING);
			check(helper, !BetterCombatBridge.ordinary(a, b), "waiting turn");
			a.removeTag(Turns.POWERS_WAITING);
			var state = CreedTactics.class.getDeclaredMethod("state", Mob.class);
			state.setAccessible(true);
			Object tactics = state.invoke(null, a);
			var yielding = tactics.getClass().getDeclaredField("yielding");
			yielding.setAccessible(true);
			yielding.setBoolean(tactics, true);
			check(helper, !BetterCombatBridge.ordinary(a, b), "chivalry yields");
			yielding.setBoolean(tactics, false);
			check(helper, BetterCombatBridge.ordinary(a, b), "released to fight");
			check(helper, Duels.bout(helper.getLevel(), player, a, 3, 20, result -> {}), "duel starts");
			check(helper, BetterCombatBridge.bout(a, player) && !BetterCombatBridge.ordinary(b, a), "only the duel partner");
			player.hurtServer(helper.getLevel(), a.damageSources().mobAttack(a), 1000);
			check(helper, player.isAlive() && !BetterCombatBridge.bout(a, player), "duel floor and expired order");
		} finally {
			helper.getLevel().removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
			a.discard();
			b.discard();
		}
		helper.succeed();
	}

	private static final class Melee extends net.conczin.mca.entity.ai.brain.tasks.ExtendedMeleeAttackTask {
		Melee() {
			super(20, 2.5F);
		}

		void step(ServerLevel level, Mob body) {
			if (checkExtraStartConditions(level, body)) {
				start(level, body, body.tickCount);
			}
		}
	}

	@GameTest
	public void fieldMelee(GameTestHelper helper) throws ReflectiveOperationException {
		if (!enabled()) {
			helper.succeed();
			return;
		}
		var level = helper.getLevel();
		var player = player(helper);
		var origin = helper.absoluteVec(new Vec3(4, 1, 4));
		player.snapTo(origin.x, origin.y, origin.z, 180, 0);
		var swing = Class.forName("com.jaymospowers.fight.Swing");
		var tick = swing.getDeclaredMethod("tickAll", net.minecraft.server.MinecraftServer.class);
		tick.setAccessible(true);
		var busy = swing.getMethod("busy", LivingEntity.class);
		var bodies = new net.minecraft.world.entity.PathfinderMob[60];
		var goals = new net.minecraft.world.entity.ai.goal.MeleeAttackGoal[60];
		var tasks = new Melee[60];
		try {
			for (int i = 0; i < bodies.length; i++) {
				int pair = i / 2;
				boolean back = i % 2 == 1;
				if (back) {
					var folk = helper.spawn(JaymosKingdoms.FOLK, new Vec3(1 + pair % 6, 1, 2.3 + pair / 6),
						net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
					folk.setYRot(180);
					folk.setYHeadRot(180);
					folk.yBodyRot = 180;
					folk.setOnGround(true);
					folk.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
					bodies[i] = folk;
					goals[i] = new net.minecraft.world.entity.ai.goal.MeleeAttackGoal(folk, 1, false);
				} else {
					bodies[i] = guard(helper, 1 + pair % 6, 1 + pair / 6, 0);
					tasks[i] = new Melee();
				}
				var m = bodies[i];
				m.tickCount = 100;
				m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
				m.setHealth(1000);
				if (i % 3 == 1) {
					m.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
				}
			}
			for (int i = 0; i < bodies.length; i++) {
				var m = bodies[i];
				Comrades.aim(m, bodies[i ^ 1]);
				if (tasks[i] == null) {
					continue;
				}
				m.getBrain().setMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,
					new net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities(level, m, java.util.List.of(bodies[i ^ 1])));
			}
			long[] times = new long[200];
			check(helper, BetterCombatBridge.nearby(bodies[0]) && BetterCombatBridge.nearby(bodies[1]), "both kinds eligible");
			check(helper, BetterCombatBridge.ordinary(bodies[0], bodies[1]), "guard may attack soldier");
			check(helper, BetterCombatBridge.ordinary(bodies[1], bodies[0]), "soldier may attack guard");
			int starts = 0, brainStarts = 0, warm = 0;
			var cpu = java.lang.management.ManagementFactory.getThreadMXBean();
			long max = 0, spikeCpu = 0;
			int spike = 0;
			for (int t = -60; t < times.length; t++) {
				long before = cpu.getCurrentThreadCpuTime();
				long start = System.nanoTime();
				for (int i = 0; i < bodies.length; i++) {
					var m = bodies[i];
					m.tickCount++;
					if (t < -60 + i % 20) {
						continue;
					}
					m.getSensing().tick();
					boolean idle = !(boolean) busy.invoke(null, m);
					if (tasks[i] != null) {
						tasks[i].step(level, m);
					} else {
						goals[i].tick();
					}
					if (idle && (boolean) busy.invoke(null, m)) {
						if (t < 0) {
							warm++;
							continue;
						}
						starts++;
						if (tasks[i] != null) {
							brainStarts++;
						}
					}
				}
				tick.invoke(null, level.getServer());
				if (t >= 0) {
					times[t] = System.nanoTime() - start;
					if (times[t] > max) {
						max = times[t];
						spikeCpu = cpu.getCurrentThreadCpuTime() - before;
						spike = t;
					}
				}
			}
			java.util.Arrays.sort(times);
			System.out.println("MCA field strokes " + starts + " ns mean " + java.util.Arrays.stream(times).average().orElseThrow()
				+ " p95 " + times[189] + " max " + times[199] + " tick " + spike + " cpu " + spikeCpu + " brain " + brainStarts + " warm " + warm);
			check(helper, brainStarts >= 30 && starts - brainStarts >= 30, "MCA soldiers keep fighting");
			check(helper, java.util.Arrays.stream(bodies).anyMatch(m -> m.getHealth() < 1000), "person takes a blade hit");
		} finally {
			for (var body : bodies) {
				if (body != null) {
					body.discard();
				}
			}
			helper.getLevel().removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
		}
		helper.succeed();
	}
}
