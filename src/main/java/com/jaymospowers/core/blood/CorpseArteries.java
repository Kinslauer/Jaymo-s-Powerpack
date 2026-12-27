package com.jaymospowers.core.blood;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BladeBlood;
import com.mojang.serialization.Codec;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-02): "there should also be arterial spurts when you detach limbs on corpses as long as they still have
 * blood left, and it should reduce in velocity as the amount lesses, and they grow pale".
 * <p>
 * A body lying dead (Jaymo's Kitchen's corpse) keeps the blood it died with ({@link #LEFT}, 1 when whole). Each part that
 * comes off it (cut off from its loot screen, struck off, torn away; Kitchen's {@code setOnPart} hook, from
 * {@code KitchenCompat}) opens a stump that spurts in pulses: a jet of the body's own blood thrown out of the stump, away
 * from the body (up out of a neck). Every pulse drains the body, and the jets come out slower, fewer and smaller as the
 * blood runs low, until there is too little left to spurt. Two stumps drain it twice as fast. As it empties it goes pale
 * (Kitchen's grey wash on the body, its {@code pale(int)}), and stays so. A body with no blood (a skeleton, a machine, a
 * Stoneborn) never spurts; one already bled white spurts no more from a fresh cut.
 */
public final class CorpseArteries {
	/**
	 * The blood a body lying dead still has (1 whole, 0 bled white). Kept with the body, under its own name: BleedOut's
	 * {@code corpse_blood_left} is the amount of blood a corpse has still to pour out, not a share of it.
	 */
	public static final AttachmentType<Float> LEFT = AttachmentRegistry.create(JaymosPowers.id("corpse_artery_blood"),
		builder -> builder.persistent(Codec.FLOAT));

	// ===== the knobs =================================================================================================
	/** Ticks between one pulse and the next, at full and with the blood nearly gone (it slows as the pressure drops). */
	static final int PULSE_EVERY = 12, PULSE_EVERY_LOW = 26;
	/** Each pulse from each stump drains this share of a whole body's blood. */
	static final float DRAIN = 0.025F;
	/** Below this much blood left a stump only seeps (no more jets) and the spurting ends. */
	static final float EMPTY = 0.06F;
	/** A jet's speed (blocks/tick) with the body full; at the end it is {@link #SPEED_FLOOR} of that. */
	static final double SPEED = 0.42, SPEED_FLOOR = 0.25, SPREAD = 0.05;
	/** Drops per jet, full and near empty, and their size (1 = a man's blow) full and near empty. */
	static final int DROPS = 6, DROPS_LOW = 2;
	static final float SIZE = 0.9F, SIZE_LOW = 0.45F;
	/** A jet from a limb's stump leans this much up (a neck's goes straight up). */
	static final double LIFT = 0.45;
	/** How pale it goes with all its blood gone (Kitchen's grey levels, 0 to 4). */
	static final int PALEST = 3;
	// ================================================================================================================

	/** The open stumps of each body spurting now: where each is from the body's position. */
	private static final Map<Entity, List<Stump>> SPURTING = new WeakHashMap<>();

	private record Stump(int part, Vec3 offset, boolean neck, int blood) {
	}

	private static @Nullable MethodHandle pale;
	private static boolean lookedPale;

	private CorpseArteries() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
	}

	/** Whether {@code corpse} has had a part cut off it since it died (a stump spurting now, or one that has). */
	public static boolean cutOpen(Entity corpse) {
		return SPURTING.containsKey(corpse) || corpse.hasAttached(LEFT);
	}

	/** Whether {@code corpse} still has blood to leave (not bled white through its stumps). */
	public static boolean hasBlood(Entity corpse) {
		return left(corpse) > EMPTY;
	}

	/** How much blood {@code corpse} still has (0 to 1). */
	public static float left(Entity corpse) {
		Float left = corpse.getAttached(LEFT);
		return left == null || left.isNaN() ? 1.0F : Mth.clamp(left, 0.0F, 1.0F);
	}

	/**
	 * {@code part} (a Kitchen {@code PART_} bit) came off {@code corpse} at {@code at}; {@code head} whether it was the
	 * head. The stump spurts while the body has blood ({@code blood}: its colour, or {@link BladeBlood#NO_BLOOD}).
	 */
	public static void opened(ServerLevel level, Entity corpse, int part, Vec3 at, boolean head, int blood) {
		if (blood == BladeBlood.NO_BLOOD || left(corpse) <= EMPTY || BloodBurn.burning(corpse)) {
			return;
		}
		// (a body that died whole starts to bleed from the stump, and can be drunk from)
		com.jaymospowers.core.FeedOnDead.opened(corpse);
		SPURTING.computeIfAbsent(corpse, c -> new ArrayList<>()).add(new Stump(part, at.subtract(corpse.position()), head, blood));
		// the first jet as it comes away
		spurt(level, corpse, SPURTING.get(corpse).getLast());
	}

	private static void tick() {
		if (SPURTING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<Entity, List<Stump>>> it = SPURTING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Entity, List<Stump>> e = it.next();
			Entity corpse = e.getKey();
			// a body that catches fire stops spurting: what's left boils away in the flames
			if (corpse.isRemoved() || !(corpse.level() instanceof ServerLevel level) || left(corpse) <= EMPTY || BloodBurn.burning(corpse)) {
				it.remove();
				continue;
			}
			float left = left(corpse);
			int every = Math.max(1, Math.round(Mth.lerp(left, PULSE_EVERY_LOW, PULSE_EVERY)));
			if (corpse.tickCount % every != 0) {
				continue;
			}
			for (Stump stump : e.getValue()) {
				spurt(level, corpse, stump);
			}
		}
	}

	/** One jet out of {@code stump}, weaker the less blood is left; drains the body and pales it. */
	private static void spurt(ServerLevel level, Entity corpse, Stump stump) {
		float left = left(corpse);
		if (left <= EMPTY) {
			return;
		}
		// 0 near empty to 1 full: the jet's strength
		float force = Mth.clamp((left - EMPTY) / (1.0F - EMPTY), 0.0F, 1.0F);
		Vec3 at = corpse.position().add(stump.offset());
		Vec3 out = stump.offset().multiply(1.0, 0.0, 1.0);
		out = stump.neck() || out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : out.normalize().add(0.0, LIFT, 0.0).normalize();
		double speed = SPEED * (SPEED_FLOOR + (1.0 - SPEED_FLOOR) * force);
		int drops = Math.max(1, Math.round(Mth.lerp(force, DROPS_LOW, DROPS)));
		var spray = BloodParticles.Spray.jet(stump.blood(), Mth.lerp(force, SIZE_LOW, SIZE), true);
		RandomSource random = level.getRandom();
		for (int i = 0; i < drops; i++) {
			double push = speed * (0.8 + random.nextDouble() * 0.4);
			Vec3 v = out.scale(push).add((random.nextDouble() - 0.5) * 2.0 * SPREAD, (random.nextDouble() - 0.5) * SPREAD,
				(random.nextDouble() - 0.5) * 2.0 * SPREAD);
			level.sendParticles(spray, true, false, at.x, at.y, at.z, 0, v.x, v.y, v.z, 1.0);
		}
		float now = Math.max(0.0F, left - DRAIN);
		corpse.setAttached(LEFT, now);
		paleTo(corpse, Math.round((1.0F - now) * PALEST));
	}

	/** {@code share} of {@code corpse}'s blood has been drunk from its wounds: it pales, and its stumps spurt the weaker. */
	public static void drunk(Entity corpse, float share) {
		float now = Math.max(0.0F, left(corpse) - share);
		corpse.setAttached(LEFT, now);
		paleTo(corpse, Math.round((1.0F - now) * PALEST));
	}

	/** Kitchen's {@code CorpseEntity.pale(int)}, by reflection (Powers builds against an older Kitchen). */
	private static void paleTo(Entity corpse, int level) {
		if (level <= 0) {
			return;
		}
		if (!lookedPale) {
			lookedPale = true;
			try {
				pale = MethodHandles.publicLookup().findVirtual(Class.forName("com.jaymoskitchen.corpse.CorpseEntity"), "pale",
					MethodType.methodType(void.class, int.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				pale = null;
			}
		}
		if (pale == null) {
			return;
		}
		try {
			pale.invoke(corpse, level);
		} catch (Throwable e) {
			pale = null;
		}
	}
}
