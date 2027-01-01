package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.BetterCombatBridge;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaBridge;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.NightLights;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.SolmeriTests;
import com.jaymoskingdoms.VillagerHeritage;
import java.util.Locale;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for an ordinary fighter's closing lunge: seen coming, lands on one who stands still, misses one who steps aside. */
public final class ClosingLungeTests {
	private static void floor(GameTestHelper helper, int y) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
			}
		}
	}

	private static void stand(GameTestHelper helper, Mob mob, double x, double y, double z, float yaw) {
		// (to OffRoofs this floor is a roof: whoever comes in is put out on top of the room)
		Vec3 at = helper.absoluteVec(new Vec3(x, y, z));
		mob.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		mob.setYHeadRot(yaw);
		mob.yBodyRot = yaw;
		mob.setOnGround(true);
	}

	private static Folk soldier(GameTestHelper helper, double x, double y, double z) {
		Folk folk = helper.spawn(JaymosKingdoms.FOLK, new Vec3(x, y, z), EntitySpawnReason.MOB_SUMMONED);
		stand(helper, folk, x, y, z, 0.0F);
		folk.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		folk.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		return folk;
	}

	private static Husk foe(GameTestHelper helper, double x, double y, double z) {
		Husk foe = helper.spawn(EntityTypes.HUSK, new Vec3(x, y, z), EntitySpawnReason.MOB_SUMMONED);
		foe.setBaby(false);
		foe.setNoAi(true);
		stand(helper, foe, x, y, z, 180.0F);
		// (a husk burns by day here, and a burn on the tick a blow lands would be taken for what hurt it)
		foe.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 0, true, false, false));
		return foe;
	}

	/** One fighter and its foe, watched each tick: what the lunge did, and a line for each change for when it fails. */
	private static final class Watch {
		final GameTestHelper helper;
		final Mob mob;
		final LivingEntity foe;
		final StringBuilder seen = new StringBuilder();
		String last = "";
		int tick, began = -1, left = -1, over = -1, hurtAt = -1;
		float health;

		Watch(GameTestHelper helper, Mob mob, LivingEntity foe) {
			this.helper = helper;
			this.mob = mob;
			this.foe = foe;
			this.health = foe.getHealth();
			ClosingLunge.sure(mob);
		}

		void look() {
			this.tick++;
			boolean busy = ClosingLunge.busy(this.mob);
			if (this.began < 0 && !busy && (this.tick == 5 || this.tick == 60)) {
				this.seen.append(" | ").append(this.tick).append(": ").append(this.why());
			}
			if (busy && this.began < 0) {
				this.began = this.tick;
			}
			if (this.left < 0 && ClosingLunge.leaping(this.mob)) {
				this.left = this.tick;
			}
			if (this.began >= 0 && this.over < 0 && !busy) {
				this.over = this.tick;
			}
			if (this.foe.getHealth() < this.health) {
				// (only its own blow counts: whoever else struck its foe is named, in the log and in a failure)
				var source = this.foe.getLastDamageSource();
				if (source != null && source.getEntity() == this.mob) {
					this.seen.append(String.format(Locale.ROOT, " | %d: its foe lost %.1f to its %s (%s)", this.tick, this.health - this.foe.getHealth(), source.getMsgId(), source.getDirectEntity()));
					if (this.hurtAt < 0 && this.over < 0) {
						this.hurtAt = this.tick;
					}
				} else {
					String by = String.format(Locale.ROOT, " | %d: its foe lost %.1f to %s", this.tick, this.health - this.foe.getHealth(),
						source == null ? "nothing known" : source.getMsgId() + " by " + source.getEntity() + " at " + source.getSourcePosition());
					this.seen.append(by);
					JaymosKingdoms.LOGGER.warn("Closing lunge test at {}:{}", this.helper.absolutePos(BlockPos.ZERO).toShortString(), by);
				}
				this.health = this.foe.getHealth();
			}
			if (this.began < 0) {
				Comrades.aim(this.mob, this.foe);
			}
			BlockPos corner = this.helper.absolutePos(BlockPos.ZERO);
			String now = String.format(Locale.ROOT, "%s%s at %.1f %.1f %.1f, foe %.1f off with %.1f, after %s", busy ? "lunging" : "not", ClosingLunge.leaping(this.mob) ? " (off)" : "",
				this.mob.getX() - corner.getX(), this.mob.getY() - corner.getY(), this.mob.getZ() - corner.getZ(), this.mob.distanceTo(this.foe), this.foe.getHealth(),
				Comrades.target(this.mob) == null ? "no one" : Comrades.target(this.mob) == this.foe ? "its foe" : "another");
			if (!now.equals(this.last) && this.seen.length() < 2500) {
				this.last = now;
				this.seen.append(" | ").append(this.tick).append(": ").append(now);
			}
		}

		/** What might be keeping it from lunging. */
		private String why() {
			var brain = this.mob.getBrain();
			return String.format(Locale.ROOT, "no lunge yet: fighter %b, may %b, can attack %b, sees %b, light %d, farthest %.1f, waiting %b, busy %b, shoots %b, guarding %b, stunned %b, striking %b, on ground %b, using %b, pose %s, "
				+ "no ai %b, holds %s, blood %s, aimed %b, target kept %s, walks to %s, at %s",
				ClosingLunge.lunger(this.mob), BetterCombatBridge.ordinary(this.mob, this.foe), this.mob.canAttack(this.foe), this.mob.hasLineOfSight(this.foe),
				NightLights.ambient(this.helper.getLevel(), BlockPos.containing(this.foe.getEyePosition())), ClosingLunge.farthest(this.mob), ClosingLunge.waiting(this.mob),
				Comrades.busy(this.mob), Comrades.ranged(this.mob), MobShields.guarding(this.mob), PowersCompat.stunned(this.mob), PowersCompat.striking(this.mob), this.mob.onGround(),
				this.mob.isUsingItem(), this.mob.getPose(), this.mob.isNoAi(), this.mob.getMainHandItem(), VillagerHeritage.of(this.mob), this.mob.getTarget() == this.foe,
				memory(brain, MemoryModuleType.ATTACK_TARGET), memory(brain, MemoryModuleType.WALK_TARGET), brain.getActiveActivities());
		}

		private static String memory(Brain<?> brain, MemoryModuleType<?> type) {
			return !brain.checkMemory(type, MemoryStatus.REGISTERED) ? "unknown" : brain.hasMemoryValue(type) ? "yes" : "no";
		}

		void check(boolean value, String what) {
			this.helper.assertTrue(value, what + this.seen);
		}
	}

	private static void lands(GameTestHelper helper, Mob mob, LivingEntity foe) {
		Watch watch = new Watch(helper, mob, foe);
		helper.onEachTick(() -> {
			watch.look();
			watch.check(watch.hurtAt < 0 || watch.left >= 0, "the foe was hurt before it left the ground");
			watch.check(watch.left < 0 || watch.left - watch.began >= ClosingLunge.WINDUP - 2, "it left the ground before its wind-up was over");
		});
		helper.succeedWhen(() -> {
			watch.check(watch.over >= 0, "no lunge came and went");
			watch.check(watch.hurtAt >= 0, "the lunge never landed");
			watch.check(mob.getPose() == Pose.STANDING, "it was left crouching");
		});
	}

	@GameTest(environment = "jaymoskingdoms-test:lunges", maxTicks = 200)
	public void aSoldierLeapsInAtOneWhoStandsOff(GameTestHelper helper) {
		floor(helper, 0);
		lands(helper, soldier(helper, 3.5, 1, 1.0), foe(helper, 3.5, 1, 6.5));
	}

	/** A wall just past where it comes down is no matter; one in its way is. */
	@GameTest(environment = "jaymoskingdoms-test:lunges")
	public void onlyAWallInTheWayStopsIt(GameTestHelper helper) {
		floor(helper, 0);
		Folk soldier = soldier(helper, 3.5, 1, 1.5);
		Vec3 way = new Vec3(0.0, 0.0, 1.0);
		for (int y = 1; y < 4; y++) {
			helper.setBlock(new BlockPos(3, y, 4), Blocks.STONE);
		}
		helper.assertTrue(ClosingLunge.wayClear(helper.getLevel(), soldier, way, 2.0, 0.97), "a wall past its landing stopped it");
		helper.assertFalse(ClosingLunge.wayClear(helper.getLevel(), soldier, way, 2.5, 0.97), "it would have leapt into a wall");
		helper.succeed();
	}

	/** Come up against while it draws back, it still strikes when it was shown to, and not before. */
	@GameTest(environment = "jaymoskingdoms-test:lunges", maxTicks = 200)
	public void oneWhoStepsInIsStruckOnTime(GameTestHelper helper) {
		floor(helper, 0);
		Folk soldier = soldier(helper, 3.5, 1, 1.0);
		Husk foe = foe(helper, 3.5, 1, 6.5);
		Watch watch = new Watch(helper, soldier, foe);
		helper.onEachTick(() -> {
			watch.look();
			if (watch.began >= 0 && watch.tick == watch.began + 5) {
				foe.teleportTo(soldier.getX(), soldier.getY(), soldier.getZ() + 0.8);
			}
			watch.check(watch.hurtAt < 0 || watch.hurtAt - watch.left >= ClosingLunge.Leap.ORDINARY.blow - 1, "the blow fell before it was shown to");
		});
		helper.succeedWhen(() -> watch.check(watch.over >= 0 && watch.hurtAt >= 0, "the lunge never landed"));
	}

	@GameTest(environment = "jaymoskingdoms-test:lunges", maxTicks = 200)
	public void struckOutOfTheAirItNeverLands(GameTestHelper helper) {
		floor(helper, 0);
		Folk soldier = soldier(helper, 3.5, 1, 1.0);
		Husk foe = foe(helper, 3.5, 1, 6.5);
		Watch watch = new Watch(helper, soldier, foe);
		helper.onEachTick(() -> {
			watch.look();
			if (watch.left >= 0 && watch.tick == watch.left + 2) {
				soldier.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1.0F);
			}
			watch.check(watch.hurtAt < 0, "it struck after it was struck out of the air");
		});
		helper.succeedWhen(() -> {
			watch.check(watch.left >= 0, "it never left the ground");
			watch.check(watch.over >= 0, "it isn't over");
		});
	}

	/** The dead and the like leap no further than a person may. */
	@GameTest(environment = "jaymoskingdoms-test:lunges")
	public void aSkeletonLeapsNoFurtherThanAMaster(GameTestHelper helper) {
		floor(helper, 0);
		var skeleton = helper.spawn(EntityTypes.WITHER_SKELETON, new Vec3(3.5, 1, 3.5), EntitySpawnReason.MOB_SUMMONED);
		skeleton.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE_SWORD));
		helper.assertTrue(ClosingLunge.lunger(skeleton), "a wither skeleton with a sword is one who lunges");
		double far = ClosingLunge.farthest(skeleton);
		helper.assertTrue(far > ClosingLunge.NEAR && far < 5.5, "it would leap from " + far + " blocks");
		helper.succeed();
	}

	@GameTest(environment = "jaymoskingdoms-test:guard_lunge", maxTicks = 300)
	public void aGuardLeapsInAtOneWhoStandsOff(GameTestHelper helper) {
		if (!McaCompat.LOADED) {
			helper.succeed();
			return;
		}
		floor(helper, 0);
		Villager guard = McaCompat.spawnGuard(helper.getLevel(), helper.absoluteVec(new Vec3(3.5, 1, 1.0)));
		// (their job came after their brain was made: a guard's own fighting is in a guard's brain)
		guard.refreshBrain(helper.getLevel());
		stand(helper, guard, 3.5, 1, 1.0, 0.0F);
		McaBridge.arm(guard, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
		guard.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		// (near enough to lunge from where he stands: on his way in he is only there for a few ticks)
		lands(helper, guard, foe(helper, 3.5, 1, 5.2));
	}

	@GameTest(environment = "jaymoskingdoms-test:lunges", maxTicks = 200)
	public void oneWhoStepsAsideIsMissed(GameTestHelper helper) {
		floor(helper, 0);
		Folk soldier = soldier(helper, 3.5, 1, 1.0);
		Husk foe = foe(helper, 3.5, 1, 6.5);
		Watch watch = new Watch(helper, soldier, foe);
		helper.onEachTick(() -> {
			watch.look();
			if (watch.left == watch.tick) {
				foe.teleportTo(foe.getX() + 2.0, foe.getY(), foe.getZ());
			}
			watch.check(watch.hurtAt < 0, "the lunge found someone who had stepped aside");
		});
		helper.succeedWhen(() -> {
			watch.check(watch.left >= 0, "it never left the ground");
			watch.check(watch.over >= 0, "it isn't over");
		});
	}

	@GameTest(environment = "jaymoskingdoms-test:lunges", maxTicks = 120)
	public void neverOverADrop(GameTestHelper helper) {
		floor(helper, 3);
		for (int x = 0; x < 8; x++) {
			helper.setBlock(new BlockPos(x, 3, 3), Blocks.AIR);
		}
		Folk soldier = soldier(helper, 3.5, 4, 1.2);
		Husk foe = foe(helper, 3.5, 4, 5.4);
		soldier.setNoAi(false);
		Comrades.aim(soldier, foe);
		Vec3 way = new Vec3(0.0, 0.0, 1.0);
		helper.assertFalse(ClosingLunge.wayClear(helper.getLevel(), soldier, way, 2.0, 0.97), "a hole a block wide was taken for floor");
		helper.assertFalse(ClosingLunge.begin(helper.getLevel(), soldier, foe, ClosingLunge.Leap.ORDINARY, false), "it would have leapt over a hole");
		for (int x = 0; x < 8; x++) {
			helper.setBlock(new BlockPos(x, 3, 3), Blocks.LAVA);
		}
		helper.assertFalse(ClosingLunge.wayClear(helper.getLevel(), soldier, way, 2.0, 0.97), "lava was taken for floor");
		for (int x = 0; x < 8; x++) {
			helper.setBlock(new BlockPos(x, 3, 3), Blocks.STONE);
		}
		helper.assertTrue(ClosingLunge.wayClear(helper.getLevel(), soldier, way, 2.0, 0.97), "whole floor was taken for a hole");
		helper.assertTrue(ClosingLunge.begin(helper.getLevel(), soldier, foe, ClosingLunge.Leap.ORDINARY, false), "it wouldn't leap over whole floor");
		helper.succeed();
	}

	/** Its foe lost to it ({@code inTheAir}: after it has left the ground): no blow, and it is let go. */
	private static void letsGo(GameTestHelper helper, boolean inTheAir) {
		floor(helper, 0);
		Folk soldier = soldier(helper, 3.5, 1, 1.0);
		Husk foe = foe(helper, 3.5, 1, 6.5);
		Watch watch = new Watch(helper, soldier, foe);
		helper.onEachTick(() -> {
			watch.look();
			int from = inTheAir ? watch.left : watch.began;
			if (from >= 0 && watch.over < 0 && watch.tick >= from + 2) {
				Comrades.stand(soldier);
				soldier.setTarget(null);
			}
			watch.check(watch.hurtAt < 0, "it struck someone it had let go");
			watch.check(inTheAir || watch.left < 0, "it leapt at someone it had let go");
		});
		helper.succeedWhen(() -> {
			watch.check(watch.over >= 0, "it isn't over");
			watch.check(soldier.getPose() == Pose.STANDING, "it was left crouching");
		});
	}

	@GameTest(environment = "jaymoskingdoms-test:lunges", maxTicks = 200)
	public void aFoeLetGoInTheWindUpIsSpared(GameTestHelper helper) {
		letsGo(helper, false);
	}

	@GameTest(environment = "jaymoskingdoms-test:lunges", maxTicks = 200)
	public void aFoeLetGoInTheAirIsSpared(GameTestHelper helper) {
		letsGo(helper, true);
	}

	@GameTest(environment = "jaymoskingdoms-test:lunges")
	public void whoNeverLunges(GameTestHelper helper) {
		floor(helper, 0);
		Folk soldier = soldier(helper, 2.5, 1, 2.5);
		helper.assertTrue(ClosingLunge.lunger(soldier), "a soldier with a sword is one who lunges");
		soldier.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
		helper.assertFalse(ClosingLunge.lunger(soldier), "not with a bow in hand");
		soldier.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		helper.assertFalse(ClosingLunge.lunger(soldier), "not with bare hands");
		Husk husk = foe(helper, 5.5, 1, 5.5);
		husk.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		helper.assertFalse(ClosingLunge.lunger(husk), "the dead that walk have a leap of their own");
		helper.succeed();
	}

	/** With Powers' switch for armed people on, the same: and no stroke of Powers' meanwhile. */
	@GameTest(environment = "jaymoskingdoms-test:closing_lunge", maxTicks = 200)
	public void theSameOnPowersStrokes(GameTestHelper helper) throws ReflectiveOperationException {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			helper.succeed();
			return;
		}
		floor(helper, 0);
		var people = Class.forName("com.jaymospowers.fight.ArmedHumanoids").getDeclaredField("testPeople");
		people.setAccessible(true);
		people.set(null, Boolean.TRUE);
		Folk soldier = soldier(helper, 3.5, 1, 1.0);
		// (Powers' strokes are only for those with a player near)
		ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(0.5, 1, 0.5));
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		Runnable clear = () -> {
			reset(people);
			helper.getLevel().getServer().getPlayerList().remove(player);
		};
		Watch watch = new Watch(helper, soldier, foe(helper, 3.5, 1, 6.5));
		boolean[] armed = {false};
		helper.runAtTickTime(198, clear);
		helper.onEachTick(() -> {
			watch.look();
			armed[0] |= ClosingLunge.busy(soldier) && PowersCompat.armedFighter(soldier);
			if (ClosingLunge.busy(soldier) && PowersCompat.striking(soldier)) {
				clear.run();
				watch.check(false, "it swung one of Powers' strokes in its lunge");
			}
		});
		helper.succeedWhen(() -> {
			watch.check(watch.over >= 0 && watch.hurtAt >= 0, "the lunge never landed");
			watch.check(armed[0], "it wasn't one who fights with Powers' strokes");
			clear.run();
		});
	}

	private static void reset(java.lang.reflect.Field field) {
		try {
			field.set(null, null);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}
