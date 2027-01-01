package com.jaymospowers.wreaths;

import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the wreaths do to a body that lasts: held in a cage (it can't leave, but it can still fight), shut in crystal (it can do nothing, and
 * nothing gets at it, till the crystal breaks), running from somebody, or gone calm. Looked at every tick while there are any. Nothing here
 * is written on the body, so a server that stops leaves nobody stuck.
 */
final class WreathHolds {
	enum Kind {
		CAGE, CRYSTAL, FLEE, CALM
	}

	/** How often one running looks for somewhere further off (ticks), how far it goes at a time (blocks), and how fast. */
	private static final int RUN_EVERY = 5, RUN_REACH = 14, RUN_HIGH = 6;
	private static final double RUN_SPEED = 1.35;
	/** How long the effects that slow a held body last past each tick's look (ticks). */
	private static final int LINGER = 6;

	private static final class Held {
		final Kind kind;
		final LivingEntity body;
		final ServerLevel level;
		/** Where it's held, or what it runs from. */
		Vec3 at;
		long until;
		/** What the crystal still stands. */
		float whole;

		Held(Kind kind, LivingEntity body, ServerLevel level, Vec3 at, long until, float whole) {
			this.kind = kind;
			this.body = body;
			this.level = level;
			this.at = at;
			this.until = until;
			this.whole = whole;
		}
	}

	private static final List<Held> HELD = new ArrayList<>();

	private WreathHolds() {
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((body, source, amount) -> {
			if (HELD.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				return true;
			}
			if (source.getEntity() instanceof LivingEntity by && is(by, Kind.CRYSTAL)) {
				return false;
			}
			Held held = find(body, Kind.CRYSTAL);
			if (held == null) {
				return true;
			}
			struck(held, amount);
			return false;
		});
	}

	static void clear() {
		HELD.clear();
	}

	private static @Nullable Held find(LivingEntity body, Kind kind) {
		for (Held held : HELD) {
			if (held.body == body && held.kind == kind) {
				return held;
			}
		}
		return null;
	}

	static boolean is(LivingEntity body, Kind kind) {
		return !HELD.isEmpty() && find(body, kind) != null;
	}

	/** Whether {@code mob} can go for nobody just now. */
	static boolean harmless(Mob mob) {
		for (Held held : HELD) {
			if (held.body == mob && held.kind != Kind.CAGE) {
				return true;
			}
		}
		return false;
	}

	/** Holds {@code body} so for {@code ticks}; again while it's held only makes it last. {@code from}: what one running runs from. */
	static void hold(ServerLevel level, LivingEntity body, Kind kind, Vec3 from, int ticks, float whole) {
		long until = level.getGameTime() + ticks;
		Held held = find(body, kind);
		if (held != null) {
			held.until = Math.max(held.until, until);
			return;
		}
		HELD.add(new Held(kind, body, level, kind == Kind.FLEE ? from : body.position(), until, whole));
		if (kind != Kind.CAGE && body instanceof Mob mob) {
			forget(mob);
		}
	}

	private static void forget(Mob mob) {
		mob.setTarget(null);
		mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		mob.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
	}

	/** Every tick, for all of them. */
	static void tick() {
		if (!HELD.isEmpty()) {
			for (Held held : List.copyOf(HELD)) {
				step(held);
			}
		}
	}

	/** One tick of whatever holds {@code body} (for the game tests). */
	static void tick(LivingEntity body) {
		for (Held held : List.copyOf(HELD)) {
			if (held.body == body) {
				step(held);
			}
		}
	}

	private static void step(Held held) {
		LivingEntity body = held.body;
		if (!body.isAlive() || body.isRemoved() || body.level() != held.level || held.level.getGameTime() >= held.until) {
			if (HELD.remove(held) && held.kind == Kind.CRYSTAL && !body.isRemoved()) {
				shatter(held);
			}
			return;
		}
		switch (held.kind) {
			case CAGE, CRYSTAL -> still(held);
			case FLEE -> run(held);
			case CALM -> {
				if (body instanceof Mob mob && mob.getTarget() != null) {
					forget(mob);
				}
			}
		}
	}

	/** It stays where it was taken. */
	private static void still(Held held) {
		LivingEntity body = held.body;
		boolean shut = held.kind == Kind.CRYSTAL;
		Vec3 off = body.position().subtract(held.at).multiply(1.0, 0.0, 1.0);
		if (body instanceof Player) {
			// (a player's feet are their own machine's: they're slowed to nothing instead of being put back)
			body.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.SLOWNESS, LINGER, 9, true, false, false));
		} else {
			body.setDeltaMovement(off.scale(-0.5).add(0.0, Math.min(0.0, body.getDeltaMovement().y), 0.0));
		}
		if (shut) {
			body.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.WEAKNESS, LINGER, 9, true, false, false));
			body.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.MINING_FATIGUE, LINGER, 4, true, false, false));
			if (body instanceof Mob mob) {
				mob.getNavigation().stop();
				forget(mob);
			}
		}
	}

	private static void run(Held held) {
		if (!(held.body instanceof Mob mob)) {
			return;
		}
		if (mob.getTarget() != null) {
			forget(mob);
		}
		if (mob instanceof PathfinderMob runner && held.level.getGameTime() % RUN_EVERY == 0 && runner.getNavigation().isDone()) {
			Vec3 to = DefaultRandomPos.getPosAway(runner, RUN_REACH, RUN_HIGH, held.at);
			if (to != null) {
				runner.getNavigation().moveTo(to.x, to.y, to.z, RUN_SPEED);
			}
		}
	}

	/** A blow on a crystal goes into the crystal; one too many and it breaks. */
	private static void struck(Held held, float amount) {
		if (held.body.damageCooldownTime > 10) {
			return;
		}
		held.body.damageCooldownTime = 20;
		held.whole -= amount;
		Vec3 at = held.body.getBoundingBox().getCenter();
		MagicFx.shardBurst(held.level, at, 3, 1.2F, 0.25F, SigilWreath.DEVOTION.color, 10);
		WreathWork.sound(held.level, at, SoundEvents.AMETHYST_BLOCK_HIT, 1.0F, 0.9F);
		if (held.whole <= 0.0F) {
			HELD.remove(held);
			shatter(held);
		}
	}

	private static void shatter(Held held) {
		Vec3 at = held.body.getBoundingBox().getCenter();
		WreathShapes.round(held.level, WreathShapes.CRYSTAL, held.body, SigilWreath.DEVOTION.color, 0);
		MagicFx.shardBurst(held.level, at, 12, 2.2F, 0.45F, SigilWreath.DEVOTION.color, 16);
		WreathWork.sound(held.level, at, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.2F, 0.7F);
	}

	/** Sends {@code body} running from {@code by}; a player, or one of Kingdoms' people, is frightened its own way too. */
	static void scare(ServerPlayer by, LivingEntity body, int ticks) {
		if (WreathWork.boss(body)) {
			return;
		}
		if (body instanceof Mob) {
			hold(by.level(), body, Kind.FLEE, by.position(), ticks, 0.0F);
		}
		com.jaymospowers.compat.KingdomsCompat.call("fight.combat.Fear", "frighten", new Class<?>[] {LivingEntity.class, net.minecraft.world.entity.Entity.class, int.class}, null, body, by, ticks);
	}
}
