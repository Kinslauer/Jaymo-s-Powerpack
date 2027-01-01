package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Mana;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Thessaly's puppet hand (Andy, 2026-12-08, spirit-stands pick t5), a late art (level {@value #LEVEL}): for {@link #TICKS}
 * ticks she steers the mob or person you look at. It walks to where you look; look at another creature and it goes for that
 * one and swings at it, its own side or not. Never a player, and never anything as great as a boss ({@link #MOST}).
 */
public final class ThessalyPuppet {
	static final int LEVEL = 16, TICKS = 160, REST = 20 * 45, SWING_EVERY = 20;
	static final float COST = 24.0F, MOST = 150.0F;
	/** How far she reaches for it (blocks), how far you steer it by looking (blocks), how near it swings (blocks). */
	static final double REACH = 20.0, STEER = 24.0, SWING_REACH = 2.5;
	static final int ROSE = ThessalyArts.ROSE;

	static final Move MOVE = new Ambrose.Def("puppet_hand", COST, REST, LEVEL, Poses.PULL, Mana.WILL, (p, s, c) -> take(p));

	/** A creature she steers: which, until when, its next swing. */
	private static final class Held {
		final Mob mob;
		final long until;
		long swing;

		Held(Mob mob, long until) {
			this.mob = mob;
			this.until = until;
		}
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();

	private ThessalyPuppet() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ThessalyPuppet::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HELD.clear());
	}

	static void forget(UUID id) {
		HELD.remove(id);
	}

	private static boolean take(ServerPlayer player) {
		LivingEntity e = com.jaymoskingdoms.Arcana.sighted(player);
		if (!(e instanceof Mob mob) || e instanceof Player || mob.getMaxHealth() > MOST || mob.distanceTo(player) > REACH
			|| mob instanceof com.jaymoskingdoms.player.faith.PatronChampion || !mob.isAlive()) {
			return false;
		}
		ServerLevel level = (ServerLevel)player.level();
		HELD.put(player.getUUID(), new Held(mob, level.getGameTime() + TICKS));
		mob.setTarget(null);
		CastHints.setReach(player, player.distanceTo(mob));
		SpiritFoes.line(level, Fx.GLYPH, ThessalyStand.origin(player), mob.getBoundingBox().getCenter(), Math.min(24, Math.max(3, (int)(player.distanceTo(mob) * 1.5))));
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.8F, 1.5F);
		return true;
	}

	/** What {@code player} looks at, other than their puppet: a creature it should go for, or null. */
	private static @Nullable LivingEntity mark(ServerPlayer player, Mob puppet) {
		LivingEntity e = com.jaymoskingdoms.Arcana.sighted(player);
		return e != null && e != puppet && !(e instanceof Player) && e.isAlive() ? e : null;
	}

	private static void tick(MinecraftServer server) {
		if (HELD.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Held>> it = HELD.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Held> e = it.next();
			Held held = e.getValue();
			Mob mob = held.mob;
			ServerPlayer owner = server.getPlayerList().getPlayer(e.getKey());
			if (owner == null || !owner.isAlive() || !Spirits.out(owner) || !mob.isAlive() || mob.level() != owner.level()
				|| !(mob.level() instanceof ServerLevel level) || level.getGameTime() > held.until || mob.distanceTo(owner) > STEER + 8.0) {
				it.remove();
				if (mob.isAlive()) {
					mob.setTarget(null);
					mob.getNavigation().stop();
				}
				continue;
			}
			long now = level.getGameTime();
			// it has no will of its own while she holds it
			mob.setTarget(null);
			LivingEntity mark = mark(owner, mob);
			if (mark != null) {
				if (mob.distanceTo(mark) <= SWING_REACH) {
					mob.getNavigation().stop();
					mob.getLookControl().setLookAt(mark);
					if (now >= held.swing) {
						held.swing = now + SWING_EVERY;
						mob.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
						mob.doHurtTarget(level, mark);
					}
				} else if (now % 5 == 0) {
					mob.getNavigation().moveTo(mark, 1.2);
				}
			} else if (now % 5 == 0) {
				Vec3 to = ThessalyStand.aimPoint(owner, STEER);
				mob.getNavigation().moveTo(to.x, to.y, to.z, 1.1);
			}
			if (now % 4 == 0) {
				Mana.sendSeen(level, Mana.MOTE, mob.getX(), mob.getY() + mob.getBbHeight() + 0.3, mob.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
				level.sendParticles(Fx.rune(ROSE, 0.6F), mob.getX(), mob.getY() + mob.getBbHeight() + 0.4, mob.getZ(), 1, 0.15, 0.05, 0.15, 0.0);
			}
			Ambrose.holdPose(owner, Poses.PULL, now);
		}
	}
}
