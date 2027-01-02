package com.jaymospowers.power.chrono;

import com.jaymospowers.core.Roads;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.core.wounds.Wounds;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Rewind somebody else (Andy's pick as-rewind, after Ascendant's Rewind): Sneak + R pointing at someone within
 * {@link #RANGE} blocks pulls them back along the way they came, through golden copies of themselves, to where they stood
 * {@link ChronoPower#REWIND_TICKS} ago. Sneak + R pointing at no one is still Put it back as it was ({@link ChronoMend}).
 * <ul>
 * <li>Anyone who isn't set on you ({@link Roads#setOn}) gets back the health they had then too, the fire on them is put
 * out, and one who went down in those three seconds is back on their feet.</li>
 * <li>A foe is only moved: what it has lost, it has lost. What it was falling from, it falls from again.</li>
 * <li>A boss is too heavy to pull back; so is a player you may not harm who isn't a friend.</li>
 * </ul>
 * It spends Rewind's own cooldown: you take back your three seconds or theirs. To know where they were, everything living
 * within {@link #WATCH} blocks of a Chrono who can do this is noted every {@link #EVERY} ticks; nothing else is.
 */
public final class ChronoTakeBack {
	static final double RANGE = 24.0, WATCH = 32.0;
	static final int EVERY = 4;
	/** It takes this many ticks to go back; less than this much of the past (ticks) is too little to go back to. */
	static final int PULL_TICKS = 8, LEAST = 10;
	/** The golden copies left along the way, and how long they stand (ticks). */
	static final int COPIES = 6, COPY_TICKS = 26;

	/** Where and how someone was at a game time; {@code up}: not downed. */
	record Was(long at, Vec3 pos, float yaw, float pitch, float health, boolean up) {
	}

	private static final class Past {
		final LivingEntity who;
		final ServerLevel level;
		final ArrayDeque<Was> seen = new ArrayDeque<>();

		Past(LivingEntity who, ServerLevel level) {
			this.who = who;
			this.level = level;
		}
	}

	/** Someone on their way back: the places, now first. */
	private static final class Pull {
		final LivingEntity who;
		final ServerLevel level;
		final List<Vec3> path;
		final Was to;
		final RewindTrail trail;
		int tick;

		Pull(LivingEntity who, ServerLevel level, List<Vec3> path, Was to, RewindTrail trail) {
			this.who = who;
			this.level = level;
			this.path = path;
			this.to = to;
			this.trail = trail;
		}
	}

	private static final Map<UUID, Past> PASTS = new HashMap<>();
	private static final Map<UUID, Pull> PULLS = new HashMap<>();

	private ChronoTakeBack() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ChronoTakeBack::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			PASTS.clear();
			PULLS.clear();
		});
	}

	/** Notes where everything living round {@code player} is (each once, however many Chronos are near). */
	static void watch(ServerPlayer player, ServerLevel level) {
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(WATCH), e -> e != player && e.isAlive() && !e.isSpectator())) {
			Past past = PASTS.get(e.getUUID());
			if (past == null || past.who != e || past.level != level) {
				past = new Past(e, level);
				PASTS.put(e.getUUID(), past);
			}
			if (past.seen.isEmpty() || past.seen.getLast().at < now) {
				past.seen.addLast(new Was(now, e.position(), e.getYRot(), e.getXRot(), e.getHealth(), !Downed.isDowned(e)));
			}
		}
	}

	private static void forgetOld(Past past, long now) {
		while (!past.seen.isEmpty() && now - past.seen.getFirst().at > ChronoPower.REWIND_TICKS) {
			past.seen.removeFirst();
		}
	}

	/** Who {@code player} points at, if there's someone to take back. */
	static @Nullable LivingEntity aimed(ServerPlayer player) {
		return ChronoPower.lookedAt(player, RANGE);
	}

	/** Takes {@code who} back. False (and {@code player} told why) if it can't be done. */
	static boolean take(ServerPlayer player, LivingEntity who) {
		ServerLevel level = player.level();
		boolean friend = Roads.friend(player, who) || !Roads.setOn(player, who);
		if (Mortality.boss(who) || who instanceof Player other && !player.canHarmPlayer(other) && !friend) {
			return ChronoPower.fail(player, "message.jaymospowers.chrono_take_back.heavy");
		}
		Past past = PASTS.get(who.getUUID());
		long now = level.getGameTime();
		if (past == null || past.who != who || past.level != level || PULLS.containsKey(who.getUUID())) {
			return ChronoPower.fail(player, "message.jaymospowers.chrono_take_back.short");
		}
		forgetOld(past, now);
		if (past.seen.isEmpty() || now - past.seen.getFirst().at < LEAST) {
			return ChronoPower.fail(player, "message.jaymospowers.chrono_take_back.short");
		}
		// (only a friend is lifted back to their feet: a downed foe stays down)
		boolean down = Downed.isDowned(who), lift = down && friend;
		Was to = null;
		for (Was w : past.seen) {
			AABB room = lift ? who.getDimensions(Pose.STANDING).makeBoundingBox(w.pos) : who.getBoundingBox().move(w.pos.subtract(who.position()));
			if ((w.up || !lift) && level.noCollision(who, room)) {
				to = w;
				break;
			}
		}
		if (to == null) {
			return ChronoPower.fail(player, "message.jaymospowers.chrono_take_back.blocked");
		}
		List<Vec3> path = new ArrayList<>();
		List<Float> yaws = new ArrayList<>();
		path.add(who.position());
		yaws.add(who.getYRot());
		for (var it = past.seen.descendingIterator(); it.hasNext();) {
			Was w = it.next();
			path.add(w.pos);
			yaws.add(w.yaw);
			if (w == to) {
				break;
			}
		}
		List<Vec3> copies = new ArrayList<>();
		List<Float> facing = new ArrayList<>();
		for (int i = 0; i < COPIES; i++) {
			int at = Math.round(i * (path.size() - 1) / (float)COPIES);
			if (copies.isEmpty() || copies.getLast().distanceToSqr(path.get(at)) > 0.36) {
				copies.add(path.get(at));
				facing.add(yaws.get(at));
			}
		}
		ChronoSkipBehind.ghosts(who, copies, facing, COPY_TICKS);

		Vec3 here = who.position();
		level.playSound(null, here.x, here.y, here.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0F, 1.5F);
		ChronoFx.particles(level, player, MagicFx.CRACKLE, here.x, here.y + who.getBbHeight() * 0.5, here.z, 16, 0.3, 0.6, 0.3, 0.05);
		who.stopRiding();
		if (friend) {
			if (lift) {
				Downed.undo(level, who);
			}
			float then = Math.max(to.health, lift ? who.getMaxHealth() * ChronoPower.REWIND_UP_HEALTH : 0.0F);
			if (lift || then > who.getHealth()) {
				who.setHealth(Math.min(who.getMaxHealth(), then));
				if (lift) {
					Wounds.reconcile(who);
				}
				ChronoFx.particles(level, player, ParticleTypes.HAPPY_VILLAGER, to.pos.x, to.pos.y + 1.0, to.pos.z, 6, 0.3, 0.5, 0.3, 0.0);
			}
			who.extinguishFire();
			who.resetFallDistance();
		}
		if (who instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		PULLS.put(who.getUUID(), new Pull(who, level, path, to, new RewindTrail(level, path, ChronoFx.style(player))));
		// (the way back isn't somewhere to go back to)
		PASTS.remove(who.getUUID());
		ChronoMemory.of(player).stoppedTime += (int)(now - to.at);
		com.jaymospowers.core.trials.PowerTrials.count(player, "chrono.rewind", Math.max(1, (int)(now - to.at) / 20));
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 == 0 && !PASTS.isEmpty()) {
			PASTS.values().removeIf(past -> {
				forgetOld(past, past.level.getGameTime());
				return past.seen.isEmpty() || past.who.isRemoved();
			});
		}
		if (PULLS.isEmpty()) {
			return;
		}
		PULLS.values().removeIf(ChronoTakeBack::pull);
	}

	/** One tick of the way back; true when it's over. */
	private static boolean pull(Pull p) {
		boolean trailing = p.trail.tick();
		if (p.tick >= PULL_TICKS) {
			return !trailing;
		}
		if (p.who.isRemoved() || !p.who.isAlive() || p.who.level() != p.level) {
			return true;
		}
		p.tick++;
		boolean there = p.tick == PULL_TICKS;
		float along = (p.path.size() - 1) * p.tick / (float)PULL_TICKS;
		int i = Math.min(p.path.size() - 2, Mth.floor(along));
		Vec3 at = there ? p.to.pos : p.path.get(i).lerp(p.path.get(i + 1), along - i);
		if (p.who instanceof ServerPlayer player) {
			player.teleportTo(p.level, at.x, at.y, at.z, Set.of(), there ? p.to.yaw : player.getYRot(), there ? p.to.pitch : player.getXRot(), false);
		} else {
			p.who.setPos(at);
			if (there) {
				p.who.setYRot(p.to.yaw);
				p.who.setYBodyRot(p.to.yaw);
				p.who.setYHeadRot(p.to.yaw);
			}
		}
		p.who.setDeltaMovement(Vec3.ZERO);
		p.who.needsSync = true;
		if (there) {
			p.level.playSound(null, at.x, at.y, at.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8F, 1.4F);
		}
		return there && !trailing;
	}
}
