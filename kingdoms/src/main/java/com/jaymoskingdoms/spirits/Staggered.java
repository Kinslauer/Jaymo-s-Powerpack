package com.jaymoskingdoms.spirits;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * A foe a spirit has knocked off its feet for a moment (Grimsby's glaive and vault, Varro's hauling hand): it crawls, it
 * has no target, and while it lasts it is open to what only lands on the helpless (Grimsby's {@link GrimsbyArts} drain).
 * <p>
 * Down on one knee ({@link #kneel}; docs/Crowd-Fights-Plan.md, step 10): Grimsby's Pale Glaive sinks those it cuts to a knee
 * where they stand, so the next sweep finds them all together. Synced ({@link #KNEE}), so everyone sees them kneel
 * ({@code client/spirits/KneePose}).
 */
public final class Staggered {
	private static final Map<UUID, Entry> ALL = new HashMap<>();

	/** On one sunk to a knee: until when (game time). Synced to everyone, who draw the kneel. */
	public static final AttachmentType<Long> KNEE = AttachmentRegistry.create(JaymosKingdoms.id("spirit_knee"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** Those on a knee now, so it's taken off when it's over. */
	private static final Map<UUID, LivingEntity> KNEELING = new HashMap<>();

	private record Entry(LivingEntity who, long until) {
	}

	private Staggered() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (Iterator<Entry> it = ALL.values().iterator(); it.hasNext();) {
				Entry e = it.next();
				if (!e.who().isAlive() || e.who().level().getGameTime() > e.until()) {
					it.remove();
				} else if (e.who() instanceof Mob mob) {
					mob.setTarget(null);
				}
			}
			for (Iterator<LivingEntity> it = KNEELING.values().iterator(); it.hasNext();) {
				LivingEntity who = it.next();
				Long until = who.getAttached(KNEE);
				if (until == null || who.isRemoved() || !who.isAlive() || who.level().getGameTime() >= until) {
					it.remove();
					who.removeAttached(KNEE);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ALL.clear();
			KNEELING.clear();
		});
	}

	/** {@code foe} sinks to one knee where it stands for {@code ticks} (by {@code by}): held there, no fight in it. */
	static void kneel(LivingEntity by, LivingEntity foe, int ticks) {
		root(by, foe, ticks);
		foe.setAttached(KNEE, foe.level().getGameTime() + ticks);
		KNEELING.put(foe.getUUID(), foe);
	}

	/** Whether {@code foe} is down on one knee just now. */
	static boolean kneeling(LivingEntity foe) {
		Long until = foe.getAttached(KNEE);
		return until != null && foe.level().getGameTime() < until;
	}

	/** {@code foe} is off its feet for {@code ticks} (by {@code by}). */
	public static void stagger(LivingEntity by, LivingEntity foe, int ticks) {
		foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 4), by);
		hold(foe, ticks);
	}

	/** {@code foe} is held where it stands for {@code ticks}: it cannot take a step. */
	static void root(LivingEntity by, LivingEntity foe, int ticks) {
		foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 9), by);
		hold(foe, ticks);
	}

	/** {@code foe} has no fight in it for {@code ticks} (it can still walk off). */
	static void hold(LivingEntity foe, int ticks) {
		Entry old = ALL.get(foe.getUUID());
		long until = foe.level().getGameTime() + ticks;
		if (old == null || old.until() < until) {
			ALL.put(foe.getUUID(), new Entry(foe, until));
		}
	}

	static boolean is(LivingEntity foe) {
		Entry e = ALL.get(foe.getUUID());
		return e != null && foe.level().getGameTime() <= e.until();
	}
}
