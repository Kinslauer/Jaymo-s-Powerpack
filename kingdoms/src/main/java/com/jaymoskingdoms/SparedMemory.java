package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One a player had down and put out cold instead of killing (Shift + right click), or let up after questioning. Andy's
 * picks (2026-12-27): "It depends who they are", "also dependent on temperament, they acknowledge the spare in talk".
 * <ul>
 * <li>They remember it ({@link Recollections.Kind#SPARED}), and bring it up when you talk, each temperament in its own
 * words ({@link #talk}).</li>
 * <li>Come round, most say a word to whoever spared them if they're near, walk off, and won't start a fight with them for a
 * day ({@link #spares}). Strike them and that's over.</li>
 * <li>The hotheaded and the spiteful take it as an insult: no peace, and they get up and come looking for you
 * ({@link Foes#shamed}).</li>
 * </ul>
 * One who never saw who had them (choked out from behind) remembers nothing. Beasts and the mindless dead don't either.
 * <p>
 * Costs a look, once a second, at each one still to come round or walking off; and a map read when one who was spared is
 * asked whether it may attack a player.
 */
public final class SparedMemory {
	/** The peace: a day from when they come round (ticks). */
	static final long PEACE = 24000L;
	/** How often the sleeping and the walking are looked at (ticks). */
	private static final int EVERY = 20;
	/** They walk off for this long (ticks), or till this far from you (blocks). */
	static final int WALK_OFF = 20 * 25;
	static final double WALK_FAR = 32.0;
	/** The hotheaded and spiteful go looking for this long (ticks), from this far off (blocks). */
	static final int SEEK = 24000;
	static final double SEEK_RANGE = 96.0, SEEK_REACH = 16.0;
	/** Near enough to speak to you as they come round (blocks). */
	private static final double SPEAK = 16.0;
	/** How many lines each temperament has, waking and in talk. */
	private static final int WAKING = 2, TALK = 2;

	/** On someone spared: until when (game time) each player who spared them has their peace. */
	static final AttachmentType<Map<UUID, Long>> UNTIL = AttachmentRegistry.create(JaymosKingdoms.id("spared_until"),
		builder -> builder.persistent(Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG)));
	/** On someone spared and not yet come round: who spared them. */
	static final AttachmentType<UUID> ASLEEP = AttachmentRegistry.create(JaymosKingdoms.id("spared_asleep"),
		builder -> builder.persistent(UUIDUtil.CODEC));

	/** What someone who has come round is doing about it. */
	private record Going(Mob mob, UUID player, boolean seeking, long until) {
	}

	private static final Map<UUID, Mob> SLEEPERS = new HashMap<>();
	private static final Map<UUID, Going> GOING = new HashMap<>();

	private SparedMemory() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.hasAttached(ASLEEP)) {
				SLEEPERS.put(mob.getUUID(), mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			SLEEPERS.remove(entity.getUUID());
			GOING.remove(entity.getUUID());
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer player && entity.hasAttached(UNTIL)) {
				broken(entity, player);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(SparedMemory::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SLEEPERS.clear();
			GOING.clear();
		});
	}

	/** (From Jaymo's Powers, by reflection) {@code player} had {@code body} down and put them out cold rather than kill them. */
	public static void spared(ServerPlayer player, LivingEntity body) {
		if (!Recollections.rememberer(body) || !body.isAlive()) {
			return;
		}
		Recollections.remember(body, player, Recollections.Kind.SPARED, Component.empty());
		Captains.spared(player, body, false);
		letGo(player, body);
	}

	/** {@code body} is let live by {@code player} (they remember it already): what they do about it, once they're up. */
	static void letGo(ServerPlayer player, LivingEntity body) {
		if (!(body instanceof Mob mob) || !Temperaments.humanoid(body)) {
			return;
		}
		mob.setAttached(ASLEEP, player.getUUID());
		SLEEPERS.put(mob.getUUID(), mob);
		if (!insulted(mob)) {
			peace(mob, player);
		}
	}

	private static void peace(LivingEntity body, ServerPlayer player) {
		long now = body.level().getGameTime();
		Map<UUID, Long> kept = new HashMap<>(body.getAttachedOrElse(UNTIL, Map.of()));
		kept.values().removeIf(until -> until <= now);
		kept.put(player.getUUID(), now + PEACE);
		body.setAttached(UNTIL, Map.copyOf(kept));
	}

	/** Those who'd sooner have died: hotheaded and spiteful. */
	static boolean insulted(LivingEntity body) {
		Temperaments.Temperament t = Temperaments.of(body);
		return t == Temperaments.Temperament.HOTHEADED || t == Temperaments.Temperament.SPITEFUL;
	}

	/** (From {@code canAttack}) {@code attacker} was let live by {@code target} within the day, and won't start on them. */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		if (!(target instanceof ServerPlayer player)) {
			return false;
		}
		Map<UUID, Long> until = attacker.getAttached(UNTIL);
		return until != null && until.getOrDefault(player.getUUID(), 0L) > attacker.level().getGameTime();
	}

	/** {@code player} struck them again: that's over. */
	private static void broken(LivingEntity body, ServerPlayer player) {
		Map<UUID, Long> kept = new HashMap<>(body.getAttachedOrElse(UNTIL, Map.of()));
		if (kept.remove(player.getUUID()) == null) {
			return;
		}
		if (kept.isEmpty()) {
			body.removeAttached(UNTIL);
		} else {
			body.setAttached(UNTIL, Map.copyOf(kept));
		}
		GOING.remove(body.getUUID());
	}

	/** What {@code who} says of it when it comes up in talk, by temperament; null for one without a temperament. */
	static @Nullable Component talk(LivingEntity who, Component name) {
		Temperaments.Temperament t = Temperaments.of(who);
		return t == null ? null : Dialects.trShared(who, "spared.jaymoskingdoms.talk." + t.key() + "." + who.getRandom().nextInt(TALK), name);
	}

	private static void tick(MinecraftServer server) {
		if (SLEEPERS.isEmpty() && GOING.isEmpty() || server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Iterator<Mob> it = SLEEPERS.values().iterator(); it.hasNext();) {
			Mob mob = it.next();
			if (mob.isRemoved() || !mob.isAlive()) {
				it.remove();
			} else if (!Downed.isDowned(mob) && !Captives.bound(mob) && !com.jaymoskingdoms.forms.Lasso.pinned(mob)) {
				it.remove();
				UUID by = mob.removeAttached(ASLEEP);
				if (by != null && mob.level() instanceof ServerLevel level) {
					comeRound(level, mob, server.getPlayerList().getPlayer(by));
				}
			}
		}
		for (Iterator<Going> it = GOING.values().iterator(); it.hasNext();) {
			Going g = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(g.player());
			if (g.mob().isRemoved() || !g.mob().isAlive() || Downed.isDowned(g.mob()) || player == null || player.level() != g.mob().level()
				|| g.mob().level().getGameTime() >= g.until() || !(g.seeking() ? seek(g.mob(), player) : walkOff(g.mob(), player))) {
				it.remove();
			}
		}
	}

	/** Up again: a word to whoever spared them, if they're near, and off; or after them. */
	private static void comeRound(ServerLevel level, Mob mob, @Nullable ServerPlayer player) {
		if (player == null) {
			return;
		}
		Temperaments.Temperament t = Temperaments.of(mob);
		boolean insulted = insulted(mob), here = player.level() == level && player.isAlive() && !player.isSpectator();
		if (here && t != null && mob.distanceToSqr(player) < SPEAK * SPEAK && mob.hasLineOfSight(player)) {
			Speech.sayTo(level, mob, player, Dialects.trShared(mob, "spared.jaymoskingdoms.wake." + t.key() + "." + level.getRandom().nextInt(WAKING),
				Recollections.nameTo(player, mob)), insulted ? Speech.RED : Speech.WHITE);
		}
		if (insulted) {
			Foes.shamed(mob, player);
			if (here && mob.distanceToSqr(player) < SEEK_RANGE * SEEK_RANGE) {
				GOING.put(mob.getUUID(), new Going(mob, player.getUUID(), true, level.getGameTime() + SEEK));
			}
			return;
		}
		peace(mob, player);
		Comrades.stand(mob);
		if (here) {
			GOING.put(mob.getUUID(), new Going(mob, player.getUUID(), false, level.getGameTime() + WALK_OFF));
		}
	}

	/** A step further off. False once they're far enough. */
	private static boolean walkOff(Mob mob, ServerPlayer player) {
		if (mob.distanceToSqr(player) > WALK_FAR * WALK_FAR || Comrades.target(mob) != null) {
			return false;
		}
		Vec3 away = mob.position().subtract(player.position()).horizontal();
		away = away.lengthSqr() < 1.0E-3 ? Vec3.directionFromRotation(0.0F, mob.getYRot()) : away.normalize();
		Vec3 to = mob.position().add(away.scale(10.0));
		if (mob instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, net.minecraft.core.BlockPos.containing(to), 0.6F, 2);
		} else {
			mob.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
		}
		return true;
	}

	/** After them. False once they're on them (it's a foe's fight from there), or they've lost them. */
	private static boolean seek(Mob mob, ServerPlayer player) {
		double d = mob.distanceToSqr(player);
		if (d > SEEK_RANGE * SEEK_RANGE || player.isSpectator() || player.isCreative()) {
			return false;
		}
		if (d < SEEK_REACH * SEEK_REACH && mob.hasLineOfSight(player)) {
			Foes.come(mob, player);
			return false;
		}
		Approaches.walk(mob, player);
		return true;
	}
}
