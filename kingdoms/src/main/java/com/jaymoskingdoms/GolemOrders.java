package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.MobAccessor;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Orders for an iron golem you built (Andy's pick, 2026-12-23): look at it and press the Orders key, as for your followers
 * ({@link Followers}, whose screen and orders these are). It follows you, guards a spot, stands still, walks a patrol,
 * clears the monsters about it or fights what you fight, until told to go free. It obeys whoever built it; one built before
 * golems knew their maker takes the first who gives it an order. It minds its spot by its home ({@code Mob.setHomeTo}), which
 * its own targets and its chase already keep to. The order is saved on it. A town's golems take none.
 */
public final class GolemOrders {
	/** How far from its spot or its maker it goes after a foe, by order (blocks). */
	static final int FOLLOW_GUARD = 14, HOLD_GUARD = 10, PATROL_GUARD = 20, CLEAR_GUARD = 24;
	/** How close it follows, and how far from its spot it may stand (blocks); a patrol's round, its points, and its longest wait for one (ticks). */
	static final double HEEL = 4.0, HOLD_LEASH = 2.0, PATROL_RADIUS = 10.0;
	static final int PATROL_POINTS = 6, PATROL_EVERY = 160;
	static final double SPEED = 0.8;
	/** How near a golem's maker is looked for as it is built. */
	static final double BUILT_BY = 8.0;
	static final int EVERY = 10;

	/** On a golem a player built: who. */
	static final AttachmentType<UUID> MAKER = AttachmentRegistry.create(JaymosKingdoms.id("golem_maker"), b -> b.persistent(UUIDUtil.CODEC));

	private static final Set<IronGolem> GIVEN = Collections.newSetFromMap(new WeakHashMap<>());

	private GolemOrders() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof IronGolem golem && golem.hasAttached(Followers.ORDER)) {
				heed(golem);
			}
		});
	}

	/** A golem has just been put together out of blocks: the nearest player made it. */
	public static void built(Level level, Entity entity, BlockPos at) {
		if (entity instanceof IronGolem && !level.isClientSide()) {
			Player by = level.getNearestPlayer(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, BUILT_BY, false);
			if (by != null) {
				entity.setAttached(MAKER, by.getUUID());
			}
		}
	}

	/** An iron golem somebody built (known on both sides); whose, only the server knows. */
	public static boolean built(Entity e) {
		return e.getClass() == IronGolem.class && ((IronGolem)e).isPlayerCreated();
	}

	static boolean takesOrders(Entity e, ServerPlayer player) {
		return built(e) && e.isAlive() && player.getUUID().equals(e.getAttached(MAKER));
	}

	/** {@code player}'s order to the golem they look at; false (and told why) if it isn't theirs. */
	static boolean give(ServerPlayer player, IronGolem golem, int kind) {
		if (!built(golem) || !golem.isAlive()) {
			return false;
		}
		if (!golem.hasAttached(MAKER)) {
			golem.setAttached(MAKER, player.getUUID());
		}
		if (!takesOrders(golem, player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.golem_orders.not_yours").withStyle(ChatFormatting.GRAY));
			return false;
		}
		take(golem, player, kind);
		return true;
	}

	/** The same to every golem of {@code player}'s within {@code range}; those that took it. */
	static List<IronGolem> giveAll(ServerPlayer player, int kind, double range) {
		List<IronGolem> mine = player.level().getEntitiesOfClass(IronGolem.class, player.getBoundingBox().inflate(range), g -> takesOrders(g, player));
		mine.forEach(g -> take(g, player, kind));
		return mine;
	}

	static void take(IronGolem golem, ServerPlayer player, int kind) {
		golem.getNavigation().stop();
		if (kind == Followers.FREE) {
			golem.removeAttached(Followers.ORDER);
			golem.clearHome();
			return;
		}
		golem.setAttached(Followers.ORDER, new Followers.Order(kind, player.getUUID(), golem.blockPosition().asLong()));
		heed(golem);
		obey(golem);
	}

	private static void heed(IronGolem golem) {
		if (GIVEN.add(golem)) {
			((MobAccessor)golem).jaymoskingdoms$goals().addGoal(1, new Obey(golem));
		}
	}

	/** Every so often in a golem's life: its home kept to its order, and its foe chosen by it. */
	public static void tick(IronGolem golem) {
		if ((golem.tickCount + golem.getId()) % EVERY == 0) {
			obey(golem);
		}
	}

	private static void obey(IronGolem golem) {
		Followers.Order order = golem.getAttached(Followers.ORDER);
		if (order == null || !(golem.level() instanceof ServerLevel level)) {
			return;
		}
		BlockPos spot = BlockPos.of(order.at());
		Player by = level.getPlayerByUUID(order.by());
		switch (order.kind()) {
			case Followers.FOLLOW, Followers.FIGHT -> {
				if (by != null) {
					golem.setHomeTo(by.blockPosition(), FOLLOW_GUARD);
				}
			}
			case Followers.HOLD -> golem.setHomeTo(spot, HOLD_GUARD);
			case Followers.STAND -> golem.setHomeTo(spot, 0);
			case Followers.PATROL -> golem.setHomeTo(spot, PATROL_GUARD);
			case Followers.CLEAR -> golem.setHomeTo(spot, CLEAR_GUARD);
			default -> {
			}
		}
		LivingEntity foe = golem.getTarget();
		if (foe != null && (order.kind() == Followers.STAND || !golem.isWithinHome(foe.blockPosition()))) {
			golem.setTarget(null);
			golem.getNavigation().stop();
			foe = null;
		}
		if (foe == null && order.kind() == Followers.FIGHT && by != null) {
			LivingEntity struck = by.getLastHurtMob();
			LivingEntity theirs = struck != null && by.tickCount - by.getLastHurtMobTimestamp() <= Followers.FIGHT_MEMORY ? struck : by.getLastHurtByMob();
			if (theirs != null && theirs.isAlive() && theirs != golem && golem.canAttack(theirs) && golem.isWithinHome(theirs.blockPosition())
				&& !(built(theirs) && by.getUUID().equals(theirs.getAttached(MAKER)))) {
				golem.setTarget(theirs);
			}
		} else if (foe == null && order.kind() == Followers.CLEAR) {
			LivingEntity nearest = null;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(spot).inflate(CLEAR_GUARD, CLEAR_GUARD / 2.0, CLEAR_GUARD),
				e -> e instanceof Enemy && e.isAlive() && golem.canAttack(e) && golem.isWithinHome(e.blockPosition()))) {
				if ((nearest == null || e.distanceToSqr(golem) < nearest.distanceToSqr(golem)) && golem.hasLineOfSight(e)) {
					nearest = e;
				}
			}
			golem.setTarget(nearest);
		}
	}

	/** With nobody to fight, it is where its order wants it. */
	private static final class Obey extends Goal {
		private final IronGolem golem;
		private int point, waited;

		Obey(IronGolem golem) {
			this.golem = golem;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return this.golem.hasAttached(Followers.ORDER) && this.golem.getTarget() == null;
		}

		@Override
		public void stop() {
			this.golem.getNavigation().stop();
		}

		@Override
		public void tick() {
			Followers.Order order = this.golem.getAttached(Followers.ORDER);
			if (order == null) {
				return;
			}
			this.waited++;
			Vec3 spot = Vec3.atBottomCenterOf(BlockPos.of(order.at()));
			switch (order.kind()) {
				case Followers.FOLLOW, Followers.FIGHT -> {
					Player by = this.golem.level().getPlayerByUUID(order.by());
					if (by == null || this.golem.distanceToSqr(by) <= HEEL * HEEL) {
						this.golem.getNavigation().stop();
					} else if (this.waited % EVERY == 0) {
						this.golem.getNavigation().moveTo(by, this.golem.distanceToSqr(by) > 144.0 ? SPEED * 1.3 : SPEED);
						this.golem.getLookControl().setLookAt(by);
					}
				}
				case Followers.PATROL -> {
					double angle = this.point * (Math.PI * 2.0 / PATROL_POINTS);
					Vec3 to = spot.add(Math.cos(angle) * PATROL_RADIUS, 0.0, Math.sin(angle) * PATROL_RADIUS);
					BlockPos top = this.golem.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(to));
					to = Math.abs(top.getY() - spot.y) <= 5.0 ? Vec3.atBottomCenterOf(top) : to;
					if (this.golem.position().distanceToSqr(to) < 6.0 || this.waited >= PATROL_EVERY) {
						this.point = (this.point + 1) % PATROL_POINTS;
						this.waited = 0;
					} else if (this.golem.getNavigation().isDone()) {
						this.golem.getNavigation().moveTo(to.x, to.y, to.z, SPEED * 0.8);
					}
				}
				default -> {
					if (this.golem.position().distanceToSqr(spot) > HOLD_LEASH * HOLD_LEASH && this.golem.getNavigation().isDone()) {
						this.golem.getNavigation().moveTo(spot.x, spot.y, spot.z, SPEED);
					}
				}
			}
		}
	}
}
