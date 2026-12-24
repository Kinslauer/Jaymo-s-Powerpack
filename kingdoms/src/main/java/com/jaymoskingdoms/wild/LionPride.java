package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.Loaded;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Primal's lion ways (Andy's picks {@code ot_pride} and {@code ot_maul}), on Naturalist's lion:
 * <ul>
 * <li><b>The pride.</b> A maned lion leads the lionesses within {@link #PRIDE} of him. They don't start a hunt, or break
 * cover on someone they stalk, while he's hungry too: when he finds quarry he stands and roars ({@link #ROAR}), and they
 * all go in. One of them struck sends them all in at once, roar or no roar. With no maned lion near, they hunt as they please.</li>
 * <li><b>The maul.</b> A lion a few strides off its quarry leaps, and what it lands on, if it's small enough
 * ({@link #SMALL}), it holds down and bites ({@link #BITE_EVERY}) till one good blow ({@link #GOOD_HIT}) or several lesser
 * ones make it let go. A person it flings off after {@link #HOLD_PERSON}.</li>
 * </ul>
 */
public final class LionPride {
	static final double PRIDE = 32.0;
	/** The roar (ticks), and how long the pride hunts freely after it. */
	static final int ROAR = 40;
	static final long LOOSE = 20L * 30;
	/** The leap: from this far (blocks), how fast across and up (blocks a tick), how long it may last, how soon again. */
	static final double LEAP_MIN = 3.0, LEAP_MAX = 7.0, LEAP_PACE = 0.95, LEAP_UP = 0.32;
	static final int LEAP_TICKS = 18, LEAP_AGAIN = 160;
	/** The most prey may bulk, as a share of the lion's own. */
	static final double SMALL = 0.5;
	/** The hold: a bite this often (ticks) for this much, how long it holds a person and anything else, how far off is lost. */
	static final int BITE_EVERY = 14, HOLD_PERSON = 60, HOLD_PREY = 200, DAZED = 40;
	static final float BITE = 3.0F, GOOD_HIT = 4.0F, HITS = 8.0F;
	static final double LOST = 4.0;

	private static final Identifier ROAR_SOUND = Identifier.fromNamespaceAndPath("naturalist", "entity.lion.roar");

	private record Roar(LivingEntity at, long over) {
	}

	private record Leap(LivingEntity prey, long until) {
	}

	private static final class Hold {
		final LivingEntity prey;
		int ticks;
		float hurt;
		boolean broken;

		Hold(LivingEntity prey) {
			this.prey = prey;
		}
	}

	private static final Map<Mob, Long> LOOSED = new WeakHashMap<>(), LEAPT = new WeakHashMap<>();
	private static final Map<Mob, Roar> ROARS = new WeakHashMap<>();
	private static final Map<Mob, Leap> LEAPS = new WeakHashMap<>();
	private static final Map<Mob, Hold> HOLDS = new WeakHashMap<>();

	/** Naturalist's {@code hasMane()}, found by name so the mod needn't be there. */
	private static final ClassValue<@Nullable Method> MANE = new ClassValue<>() {
		@Override
		protected @Nullable Method computeValue(Class<?> type) {
			try {
				Method m = type.getMethod("hasMane");
				return m.getReturnType() == boolean.class ? m : null;
			} catch (NoSuchMethodException none) {
				return null;
			}
		}
	};

	private LionPride() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(LionPride::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken <= 0.0F || !(entity instanceof Mob lion)) {
				return;
			}
			Hold hold = HOLDS.get(lion);
			if (hold != null) {
				hold.hurt += taken;
				hold.broken |= taken >= GOOD_HIT || hold.hurt >= HITS;
			}
			if (Nature.is(lion, Nature.LIONS) && Nature.wild(lion) && source.getEntity() instanceof LivingEntity by && !Nature.is(by, Nature.LIONS)
				&& !(by instanceof Player p && (p.isCreative() || p.isSpectator())) && lion.level() instanceof ServerLevel level) {
				loose(level, lion, by);
			}
		});
	}

	private static boolean maned(Mob lion) {
		Method m = MANE.get(lion.getClass());
		try {
			return m != null && !lion.isBaby() && (boolean) m.invoke(lion);
		} catch (ReflectiveOperationException | RuntimeException failed) {
			return false;
		}
	}

	/** Grown, wild and awake. */
	private static boolean hunts(Mob lion) {
		return lion.isAlive() && !lion.isBaby() && !lion.isSleeping() && Nature.wild(lion) && !WolfStalkers.tamed(lion);
	}

	private static List<Mob> pride(ServerLevel level, Mob lion) {
		return level.getEntitiesOfClass(Mob.class, lion.getBoundingBox().inflate(PRIDE), o -> o != lion && o.getType() == lion.getType() && hunts(o));
	}

	private static boolean loosed(Mob lion) {
		return LOOSED.getOrDefault(lion, Long.MIN_VALUE) > lion.level().getGameTime();
	}

	/** Whether {@code lioness} waits on a hungry maned lion near. */
	private static boolean led(ServerLevel level, Mob lioness) {
		return !loosed(lioness) && !maned(lioness) && pride(level, lioness).stream().anyMatch(o -> maned(o) && !FedPredators.fed(o));
	}

	/**
	 * (From {@code PredatorTargetMixin}) {@code mob}'s own search found {@code quarry}: whether it holds off. A lioness does
	 * till she's sent in; the maned lion roars first, if he has a pride to send.
	 */
	public static boolean waits(Mob mob, LivingEntity quarry) {
		if (!Nature.is(mob, Nature.LIONS) || !hunts(mob) || !(mob.level() instanceof ServerLevel level) || loosed(mob)) {
			return false;
		}
		if (!maned(mob)) {
			return led(level, mob);
		}
		if (ROARS.containsKey(mob)) {
			return true;
		}
		if (Postures.held(mob) || pride(level, mob).isEmpty()) {
			return false;
		}
		ROARS.put(mob, new Roar(quarry, level.getGameTime() + ROAR));
		Postures.hold(mob, Postures.Kind.STILL, ROAR);
		roar(level, mob);
		return true;
	}

	/** (From the stalk, {@link WolfStalkers}) Whether {@code mob} may be the one to break cover. */
	static boolean mayRush(Mob mob) {
		return !Nature.is(mob, Nature.LIONS) || !(mob.level() instanceof ServerLevel level) || !led(level, mob);
	}

	/** (From the stalk) {@code mob} breaks cover: a maned lion roars. False if it isn't one. */
	static boolean cries(ServerLevel level, Mob mob) {
		if (!Nature.is(mob, Nature.LIONS) || !maned(mob)) {
			return false;
		}
		roar(level, mob);
		return true;
	}

	private static void roar(ServerLevel level, Mob lion) {
		SoundEvent sound = BuiltInRegistries.SOUND_EVENT.getOptional(ROAR_SOUND).orElse(SoundEvents.RAVAGER_ROAR);
		level.playSound(null, lion.getX(), lion.getEyeY(), lion.getZ(), sound, SoundSource.NEUTRAL, 3.0F, 1.0F);
	}

	/** {@code lion} and all its pride go for {@code at}. */
	private static void loose(ServerLevel level, Mob lion, LivingEntity at) {
		long until = level.getGameTime() + LOOSE;
		LOOSED.put(lion, until);
		for (Mob o : pride(level, lion)) {
			LOOSED.put(o, until);
			if (o.getTarget() == null && !Postures.held(o)) {
				o.setTarget(at);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		for (Mob lion : ROARS.keySet().toArray(Mob[]::new)) {
			Roar r = lion == null ? null : ROARS.get(lion);
			if (r == null) {
				continue;
			}
			boolean on = lion.isAlive() && r.at.isAlive() && lion.level() == r.at.level() && lion.level() instanceof ServerLevel;
			if (!on) {
				ROARS.remove(lion);
			} else if (lion.level().getGameTime() >= r.over) {
				ROARS.remove(lion);
				lion.setTarget(r.at);
				loose((ServerLevel) lion.level(), lion, r.at);
			} else {
				lion.getLookControl().setLookAt(r.at, 30.0F, 30.0F);
			}
		}
		if (server.getTickCount() % 5 == 0) {
			for (Mob lion : Nature.of(Nature.LIONS)) {
				LivingEntity prey = lion.getTarget();
				if (prey != null && lion.level() instanceof ServerLevel level) {
					leap(level, lion, prey);
				}
			}
		}
		for (Mob lion : LEAPS.keySet().toArray(Mob[]::new)) {
			Leap l = lion == null ? null : LEAPS.get(lion);
			if (l == null) {
				continue;
			}
			if (!lion.isAlive() || !l.prey.isAlive() || lion.level() != l.prey.level() || lion.level().getGameTime() > l.until) {
				LEAPS.remove(lion);
			} else if (lion.getBoundingBox().inflate(0.5, 0.4, 0.5).intersects(l.prey.getBoundingBox()) && lion.level() instanceof ServerLevel level) {
				LEAPS.remove(lion);
				pin(level, lion, l.prey);
			}
		}
		for (Mob lion : HOLDS.keySet().toArray(Mob[]::new)) {
			Hold h = lion == null ? null : HOLDS.get(lion);
			if (h != null && !holding(lion, h)) {
				HOLDS.remove(lion);
				letGo(lion, h);
			}
		}
	}

	/** Whether {@code lion} could hold {@code prey} down. */
	static boolean small(Mob lion, LivingEntity prey) {
		return DeathRoll.bulk(prey) <= DeathRoll.bulk(lion) * SMALL;
	}

	private static void leap(ServerLevel level, Mob lion, LivingEntity prey) {
		long now = level.getGameTime();
		double d = lion.distanceTo(prey);
		if (lion.isBaby() || d < LEAP_MIN || d > LEAP_MAX || !lion.onGround() || lion.isInWater() || Postures.held(lion) || HOLDS.containsKey(lion)
			|| now - LEAPT.getOrDefault(lion, Long.MIN_VALUE / 2) < LEAP_AGAIN || !small(lion, prey) || !lion.hasLineOfSight(prey)) {
			return;
		}
		LEAPT.put(lion, now);
		LEAPS.put(lion, new Leap(prey, now + LEAP_TICKS));
		Vec3 to = prey.position().add(prey.getDeltaMovement().scale(4.0)).subtract(lion.position()).multiply(1.0, 0.0, 1.0).normalize();
		lion.getLookControl().setLookAt(prey, 60.0F, 60.0F);
		lion.setDeltaMovement(to.x * LEAP_PACE, LEAP_UP, to.z * LEAP_PACE);
		lion.needsSync = true;
		lion.playAmbientSound();
	}

	/** {@code lion} lands on {@code prey}: a bite, and it holds it down. */
	static void pin(ServerLevel level, Mob lion, LivingEntity prey) {
		if (HOLDS.containsKey(lion) || DeathRoll.held(prey) || prey.isPassenger() || held(prey)) {
			return;
		}
		Nature.strike(level, lion, prey, BITE);
		if (!prey.isAlive() || prey instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return;
		}
		HOLDS.put(lion, new Hold(prey));
		Postures.hold(lion, Postures.Kind.PIN, HOLD_PREY + 20);
	}

	/** Whether {@code prey} is under a lion. */
	static boolean held(LivingEntity prey) {
		for (Hold h : HOLDS.values()) {
			if (h.prey == prey) {
				return true;
			}
		}
		return false;
	}

	/** One tick of the hold; false once it's over. */
	private static boolean holding(Mob lion, Hold h) {
		LivingEntity prey = h.prey;
		if (h.broken || !lion.isAlive() || !prey.isAlive() || prey.level() != lion.level() || !(lion.level() instanceof ServerLevel level)
			|| prey.distanceTo(lion) > LOST || ++h.ticks > (prey instanceof Player ? HOLD_PERSON : HOLD_PREY)) {
			return false;
		}
		Vec3 at = lion.position().add(Vec3.directionFromRotation(0.0F, lion.yBodyRot).scale(lion.getBbWidth() * 0.45));
		if (prey instanceof Mob m) {
			Postures.hold(m, Postures.Kind.DOWN, 3);
			if (Loaded.made(level, m.blockPosition()) && level.noCollision(m, m.getDimensions(m.getPose()).makeBoundingBox(at))) {
				m.setPos(at.x, at.y, at.z);
			}
			m.setDeltaMovement(0.0, Math.min(0.0, m.getDeltaMovement().y), 0.0);
		} else {
			// (someone at a keyboard is pulled under its paws, as under the grizzly's)
			prey.setDeltaMovement((at.x - prey.getX()) * 0.5, Math.min(0.0, prey.getDeltaMovement().y), (at.z - prey.getZ()) * 0.5);
			prey.needsSync = true;
			prey.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 10, 5, false, false, false));
		}
		lion.getLookControl().setLookAt(prey, 60.0F, 60.0F);
		if (h.ticks % BITE_EVERY == 0) {
			Nature.strike(level, lion, prey, BITE);
			lion.playAmbientSound();
		}
		return true;
	}

	private static void letGo(Mob lion, Hold h) {
		if (h.prey instanceof Mob m) {
			Postures.release(m);
		}
		Postures.release(lion);
		if (!lion.isAlive()) {
			return;
		}
		if (h.broken) {
			Postures.hold(lion, Postures.Kind.STILL, DAZED);
			lion.makeSound(SoundEvents.OCELOT_HURT);
		} else if (h.prey.isAlive()) {
			h.prey.knockback(0.8, lion.getX() - h.prey.getX(), lion.getZ() - h.prey.getZ(), lion.damageSources().mobAttack(lion), 0.0F);
			h.prey.needsSync = true;
		}
	}
}
