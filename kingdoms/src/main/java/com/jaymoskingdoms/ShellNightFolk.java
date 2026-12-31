package com.jaymoskingdoms;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the people of the Reef King's nights share ({@link ShellPrisoners}, {@link ShellDeep}, {@link ShellTruce}): somebody walks up to a
 * player with a question, and somebody goes for whatever of his is nearest and hits it.
 */
final class ShellNightFolk {
	private static final Identifier DRAKE = Identifier.fromNamespaceAndPath("jaymospowers", "reef_drake");

	private ShellNightFolk() {
	}

	/** Somebody with something to ask: they walk to whoever it's for, ask once, and that's all this does. */
	static final class Herald {
		private static final int PATIENCE = 2400, WALKS = 20;
		final PathfinderMob mob;
		final ServerPlayer who;
		private final java.util.function.Consumer<ServerPlayer> asks;
		private int ticks;
		boolean asked;

		Herald(PathfinderMob mob, ServerPlayer who, java.util.function.Consumer<ServerPlayer> asks) {
			this.mob = mob;
			this.who = who;
			this.asks = asks;
		}

		/** One tick; false if it's hopeless: they're dead, or whoever it's for has gone or won't stand still for it. */
		boolean tick(ServerLevel level) {
			if (this.asked) {
				return true;
			}
			if (!this.mob.isAlive() || this.mob.isRemoved() || !this.who.isAlive() || this.who.isRemoved() || this.who.level() != level || ++this.ticks > PATIENCE) {
				return false;
			}
			if (this.mob.distanceTo(this.who) < Menus.REACH - 3.0 && this.mob.hasLineOfSight(this.who)) {
				if (!Menus.asking(this.who) && !com.jaymoskingdoms.Downed.isDowned(this.who)) {
					this.asked = true;
					this.mob.getNavigation().stop();
					this.mob.getLookControl().setLookAt(this.who, 30.0F, 30.0F);
					this.asks.accept(this.who);
				}
			} else if (this.ticks % WALKS == 0) {
				this.mob.getNavigation().moveTo(this.who, 1.1);
			}
			return true;
		}
	}

	/** Dry, open ground {@code from} to {@code to} blocks from {@code at}, or null. */
	static @Nullable Vec3 ground(ServerLevel level, Vec3 at, double from, double to) {
		for (int i = 0; i < 20; i++) {
			double turn = level.getRandom().nextDouble() * Math.PI * 2.0, away = from + level.getRandom().nextDouble() * (to - from);
			BlockPos column = BlockPos.containing(at.x + Math.cos(turn) * away, at.y, at.z + Math.sin(turn) * away);
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (Math.abs(top.getY() - at.y) < 14.0 && level.getFluidState(top.below()).isEmpty() && level.getFluidState(top).isEmpty()
				&& level.getBlockState(top.below()).isFaceSturdy(level, top.below(), Direction.UP)) {
				return Vec3.atBottomCenterOf(top);
			}
		}
		return null;
	}

	/** Whether {@code e} is one of his drakes. */
	static boolean drake(LivingEntity e) {
		return DRAKE.equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()));
	}

	static @Nullable LivingEntity nearest(ServerLevel level, Vec3 at, double within, double high, Predicate<LivingEntity> which) {
		LivingEntity best = null;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(at, within * 2.0, high * 2.0, within * 2.0), e -> e.isAlive() && which.test(e))) {
			if (best == null || e.distanceToSqr(at) < best.distanceToSqr(at)) {
				best = e;
			}
		}
		return best;
	}

	/** {@code mob} goes for {@code foe}, on foot, and strikes for {@code blow} every {@code every} ticks from {@code reach}. */
	static void fights(ServerLevel level, PathfinderMob mob, LivingEntity foe, float blow, int every, double reach) {
		mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		if (mob.distanceTo(foe) > reach + foe.getBbWidth() * 0.5) {
			if (mob.tickCount % 12 == 0) {
				mob.getNavigation().moveTo(foe, 1.25);
			}
		} else if ((mob.tickCount + mob.getId()) % every == 0) {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			foe.hurtServer(level, level.damageSources().mobAttack(mob), blow);
		}
	}

	static void say(ServerLevel level, LivingEntity by, @Nullable ServerPlayer to, String key, int color) {
		if (to != null && to.level() == level && to.isAlive() && to.distanceTo(by) < 48.0F) {
			Speech.sayTo(level, by, to, Component.translatable("talk.jaymoskingdoms." + key), color);
		}
	}

	static void gone(List<? extends Mob> all) {
		for (Mob mob : all) {
			if (!mob.isRemoved()) {
				mob.discard();
			}
		}
	}
}
