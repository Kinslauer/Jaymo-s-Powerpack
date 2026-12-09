package com.jaymospowers.client.power.nanite.look;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * An echo stepping out of the air (Andy's pick X1 from Nanotech Body: its pour and fuse, for Chrono echoes and the Mad
 * Tinkerer's death-cheat): pale cubes pour in from all round and gather into the shape of a body, which is not there until
 * they have all arrived; then it stands there whole, the last cubes fading off its skin as it fuses.
 */
public final class EchoPour {
	private EchoPour() {
	}

	/** How long the cubes take to gather (seconds), the body hidden till then; how many pour in, and how many cling after. */
	private static final float GATHER = 0.5F;
	private static final int POURED = 180, CLING = 70;
	/** The echo's pale blue, and a few near-white sparks. */
	private static final int PALE = 0xFFA8E8FF, SPARK = 0xFFF0FCFF;

	/** Echo entity id to when it began pouring in (nanos); a fused one is taken out. */
	private static final Int2LongOpenHashMap POURING = new Int2LongOpenHashMap();
	private static final RandomSource RANDOM = RandomSource.create();

	/** Echoes told of before they reached this client (id to when): they pour in as they first come to be drawn. */
	private static final Int2LongOpenHashMap AWAITED = new Int2LongOpenHashMap();
	/** How long one is waited for (nanos). */
	private static final long AWAIT = 2_000_000_000L;

	/** The echo with this entity id has just stepped in here (from the server's effect). */
	public static void start(final int entityId) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		if (!(minecraft.level.getEntity(entityId) instanceof Entity body)) {
			// (the news can come before the echo itself does)
			AWAITED.put(entityId, System.nanoTime());
			return;
		}
		begin(body);
	}

	private static void begin(final Entity body) {
		POURING.put(body.getId(), System.nanoTime());
		final AABB box = body.getBoundingBox();
		final Vec3 middle = box.getCenter();
		for (int i = 0; i < POURED; i++) {
			// from somewhere in the air round it (more from above), to a spot on its body, arriving all at about the same time
			final Vec3 dir = new Vec3(RANDOM.nextDouble() - 0.5, RANDOM.nextDouble() - 0.25, RANDOM.nextDouble() - 0.5).normalize();
			final double far = 1.4 + RANDOM.nextDouble() * 1.8;
			final Vec3 from = middle.add(dir.scale(far));
			final Vec3 to = on(box);
			final float time = GATHER * (0.7F + 0.3F * RANDOM.nextFloat());
			final Vec3 v = to.subtract(from).scale(1.0 / time);
			Dust.nanite(from.x, from.y, from.z, (float) v.x, (float) v.y, (float) v.z, time, RANDOM.nextInt(7) == 0 ? SPARK : PALE,
				0.022F + 0.016F * RANDOM.nextFloat(), 0.0F, 0.0F, Dust.NO_FLOOR, -1, 0.0F, true);
		}
	}

	/** A spot on (just inside) the body's box: the cubes gather into its shape. */
	private static Vec3 on(final AABB box) {
		final double sx = box.getXsize() * 0.8, sz = box.getZsize() * 0.8;
		return new Vec3(box.getCenter().x + (RANDOM.nextDouble() - 0.5) * sx, box.minY + RANDOM.nextDouble() * box.getYsize(),
			box.getCenter().z + (RANDOM.nextDouble() - 0.5) * sz);
	}

	/** Not drawn yet: its cubes are still gathering. The first time it shows again, the last cubes cling and fade off it. */
	public static boolean hidden(final Entity entity) {
		if (!AWAITED.isEmpty() && AWAITED.containsKey(entity.getId())) {
			final long asked = AWAITED.remove(entity.getId());
			if (System.nanoTime() - asked < AWAIT) {
				begin(entity);
				return true;
			}
		}
		if (POURING.isEmpty() || !POURING.containsKey(entity.getId())) {
			return false;
		}
		final float seconds = (System.nanoTime() - POURING.get(entity.getId())) / 1.0E9F;
		if (seconds < GATHER) {
			return true;
		}
		POURING.remove(entity.getId());
		final AABB box = entity.getBoundingBox();
		for (int i = 0; i < CLING; i++) {
			final Vec3 at = on(box);
			Dust.nanite(at.x, at.y, at.z, (RANDOM.nextFloat() - 0.5F) * 0.3F, 0.15F + RANDOM.nextFloat() * 0.2F, (RANDOM.nextFloat() - 0.5F) * 0.3F,
				0.25F + 0.25F * RANDOM.nextFloat(), PALE, 0.018F + 0.01F * RANDOM.nextFloat(), 0.0F, 1.5F, Dust.NO_FLOOR, -1, 0.0F, true);
		}
		return false;
	}

	public static void clear() {
		POURING.clear();
		AWAITED.clear();
	}
}
