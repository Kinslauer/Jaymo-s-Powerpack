package com.jaymospowers.wreaths;

import com.jaymospowers.core.TeamTime;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Those who fight for a wreath's wearer for a while: the hoard's golden echoes, the risen dead, and a creature enthralled. They follow
 * their wearer, go for whoever the wearer fights and for monsters close by, and never for the wearer's side ({@link #spares}, from
 * {@code mixin/WreathTargetMixin}). When their time is up, or the wearer goes, one called up goes back to nothing, dropping nothing, and
 * one enthralled is itself again.
 */
public final class WreathAllies {
	// ---- tuning ----
	/** How far off one looks for a foe by itself (from its wearer), starts after its wearer, and is brought back to them (blocks). */
	static final double SEEK = 12.0, FOLLOW = 6.0, LEASH = 32.0;
	static final double SPEED = 1.25;
	/** How often one looks for somebody to fight (ticks), and how long a fight of the wearer's counts. */
	private static final int LOOK_EVERY = 10, FIGHT = 200;

	/** On one called up, so one left in the world by a crash is known for what it is. */
	private static final String TAG = "jaymospowers.wreath_ally";
	/** (Kitchen's) It leaves no body. */
	private static final String NO_CORPSE_TAG = "jaymoskitchen.no_corpse";

	private record Ally(Mob mob, UUID by, SigilWreath wreath, long until, boolean called) {
	}

	private static final Map<UUID, Ally> ALLIES = new HashMap<>();
	private static final List<Entity> STRAYS = new ArrayList<>();

	private WreathAllies() {
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((body, source, amount) -> ALLIES.isEmpty() || !(source.getEntity() instanceof Mob mob) || !spares(mob, body));
		// one called up never dies into bones or a body: it goes back
		ServerLivingEntityEvents.ALLOW_DEATH.register((body, source, amount) -> {
			Ally ally = ALLIES.get(body.getUUID());
			if (ally == null || !ally.called) {
				return true;
			}
			gone(ally);
			return false;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob && entity.entityTags().contains(TAG) && !ALLIES.containsKey(entity.getUUID())) {
				STRAYS.add(entity);
			}
		});
	}

	/** The server is stopping: nobody called up is saved with the world. */
	static void clear() {
		for (Ally ally : List.copyOf(ALLIES.values())) {
			if (ally.called) {
				ally.mob.discard();
			}
		}
		ALLIES.clear();
		STRAYS.clear();
	}

	/** Whether {@code mob} fights for {@code wearer}'s side just now. */
	static boolean follows(Mob mob, ServerPlayer wearer) {
		Ally ally = ALLIES.isEmpty() ? null : ALLIES.get(mob.getUUID());
		if (ally == null) {
			return false;
		}
		if (ally.by.equals(wearer.getUUID())) {
			return true;
		}
		ServerPlayer by = wearer.level().getServer().getPlayerList().getPlayer(ally.by);
		return by != null && TeamTime.allied(wearer, by);
	}

	/** Whether {@code mob} must leave {@code target} alone: it fights for the target's side, or it can go for nobody ({@link WreathHolds}). */
	public static boolean spares(Mob mob, LivingEntity target) {
		if (WreathHolds.harmless(mob)) {
			return true;
		}
		Ally ally = ALLIES.isEmpty() ? null : ALLIES.get(mob.getUUID());
		if (ally == null) {
			return false;
		}
		if (ally.by.equals(target.getUUID())) {
			return true;
		}
		Ally other = ALLIES.get(target.getUUID());
		if (other != null && other.by.equals(ally.by)) {
			return true;
		}
		return target.level() instanceof ServerLevel level && level.getEntity(ally.by) instanceof ServerPlayer by && WreathWork.friend(by, target);
	}

	/** How many {@code player} has called up with {@code wreath}. */
	static int count(ServerPlayer player, SigilWreath wreath) {
		int n = 0;
		for (Ally ally : ALLIES.values()) {
			if (ally.called && ally.wreath == wreath && ally.by.equals(player.getUUID())) {
				n++;
			}
		}
		return n;
	}

	/** Calls up {@code many} of the dead round {@code player} for {@code ticks}, each dressed by {@code gear}; those still up from the last time go back first. */
	static void call(ServerPlayer player, SigilWreath wreath, int many, int ticks, Function<EquipmentSlot, ItemStack> gear) {
		ServerLevel level = player.level();
		for (Ally ally : List.copyOf(ALLIES.values())) {
			if (ally.called && ally.wreath == wreath && ally.by.equals(player.getUUID())) {
				gone(ally);
			}
		}
		for (int i = 0; i < many; i++) {
			double turn = Math.toRadians(player.getYRot()) + Math.PI * 2.0 * i / many + 0.6;
			Vec3 at = WreathWork.ground(level, player.position().add(Math.cos(turn) * 1.8, 0.0, Math.sin(turn) * 1.8));
			Skeleton mob = EntityTypes.SKELETON.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (mob == null) {
				continue;
			}
			mob.snapTo(at.x, at.y, at.z, player.getYRot(), 0.0F);
			if (!level.noCollision(mob)) {
				mob.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
			}
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				ItemStack stack = gear.apply(slot);
				if (!stack.isEmpty()) {
					mob.setItemSlot(slot, stack);
					mob.setDropChance(slot, 0.0F);
				}
			}
			mob.addTag(TAG);
			mob.addTag(NO_CORPSE_TAG);
			mob.setPersistenceRequired();
			mob.setCanPickUpLoot(false);
			ALLIES.put(mob.getUUID(), new Ally(mob, player.getUUID(), wreath, level.getGameTime() + ticks, true));
			level.addFreshEntity(mob);
			MagicFx.pool(level, mob.position().add(0.0, 0.05, 0.0), 1.1F, wreath.color, 20);
			WreathWork.motes(level, mob, wreath.color, 10);
		}
	}

	/** {@code mob} fights for {@code player} for {@code ticks}, then is itself again. */
	static void enthral(ServerPlayer player, Mob mob, SigilWreath wreath, int ticks) {
		ALLIES.put(mob.getUUID(), new Ally(mob, player.getUUID(), wreath, player.level().getGameTime() + ticks, false));
		calm(mob);
	}

	private static void calm(Mob mob) {
		mob.setTarget(null);
		mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		mob.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
	}

	private static void gone(Ally ally) {
		ALLIES.remove(ally.mob.getUUID());
		if (ally.mob.isRemoved()) {
			return;
		}
		if (ally.mob.level() instanceof ServerLevel level) {
			WreathWork.motes(level, ally.mob, ally.wreath.color, 12);
			if (ally.called) {
				WreathWork.sound(level, ally.mob.position(), SoundEvents.SOUL_ESCAPE.value(), 0.6F, 1.2F);
			}
		}
		if (ally.called) {
			ally.mob.discard();
		}
	}

	/** Every tick. */
	static void tick(MinecraftServer server) {
		if (!STRAYS.isEmpty()) {
			STRAYS.forEach(Entity::discard);
			STRAYS.clear();
		}
		if (!ALLIES.isEmpty()) {
			for (Ally ally : List.copyOf(ALLIES.values())) {
				step(ally, server.getPlayerList().getPlayer(ally.by));
			}
		}
	}

	/** One tick of {@code by}'s own (the game tests' players aren't on the server's list). */
	static void tick(ServerPlayer by) {
		for (Ally ally : List.copyOf(ALLIES.values())) {
			if (ally.by.equals(by.getUUID())) {
				step(ally, by);
			}
		}
	}

	private static void step(Ally ally, @Nullable ServerPlayer by) {
		Mob mob = ally.mob;
		if (by == null || mob.isRemoved() || !mob.isAlive() || by.level() != mob.level() || mob.level().getGameTime() >= ally.until
			|| SigilWreaths.worn(by, ally.wreath).isEmpty()) {
			gone(ally);
			return;
		}
		if (ally.called) {
			mob.clearFire();
		}
		if (mob.tickCount % LOOK_EVERY != 0) {
			return;
		}
		LivingEntity foe = foe(mob, by);
		if (mob.getTarget() != foe) {
			if (foe == null) {
				calm(mob);
			} else {
				mob.setTarget(foe);
			}
		}
		double off = mob.distanceTo(by);
		if (ally.called && off > LEASH) {
			mob.snapTo(by.getX(), by.getY(), by.getZ());
			mob.getNavigation().stop();
		} else if (foe == null && off > FOLLOW) {
			mob.getNavigation().moveTo(by, SPEED);
		}
	}

	/** Whom it should fight: whoever {@code by} struck last or was last struck by, else the nearest monster to it near {@code by}. */
	private static @Nullable LivingEntity foe(Mob mob, ServerPlayer by) {
		if (fights(mob, by, by.getLastHurtByMob()) && by.tickCount - by.getLastHurtByMobTimestamp() < FIGHT) {
			return by.getLastHurtByMob();
		}
		if (fights(mob, by, by.getLastHurtMob()) && by.tickCount - by.getLastHurtMobTimestamp() < FIGHT) {
			return by.getLastHurtMob();
		}
		LivingEntity best = null;
		for (Mob other : mob.level().getEntitiesOfClass(Mob.class, by.getBoundingBox().inflate(SEEK), e -> e instanceof Enemy && fights(mob, by, e) && mob.hasLineOfSight(e))) {
			if (best == null || other.distanceToSqr(mob) < best.distanceToSqr(mob)) {
				best = other;
			}
		}
		return best;
	}

	private static boolean fights(Mob mob, ServerPlayer by, @Nullable LivingEntity other) {
		return other != null && other != mob && other.level() == mob.level() && WreathWork.fair(by, other) && !com.jaymospowers.core.wounds.Downed.isDowned(other)
			&& other.distanceTo(by) <= LEASH;
	}
}
