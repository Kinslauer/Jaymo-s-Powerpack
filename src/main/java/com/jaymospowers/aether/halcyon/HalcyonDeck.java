package com.jaymospowers.aether.halcyon;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public final class HalcyonDeck {
	/** When a Halcyon last ticked on each side, so every other entity's move skips the whale search when none is loaded. */
	private static volatile long seenServer, seenClient;

	private HalcyonDeck() {
	}

	static void seen(boolean client) {
		long now = System.currentTimeMillis();
		if (client) {
			seenClient = now;
		} else {
			seenServer = now;
		}
	}

	private static boolean near(Level level) {
		return System.currentTimeMillis() - (level.isClientSide() ? seenClient : seenServer) < 3000L;
	}

	public static List<VoxelShape> addShapes(Entity source, Level level, AABB area, List<VoxelShape> existing) {
		if (!near(level) || source instanceof Halcyon || source instanceof Malgrin) {
			return existing;
		} else if (!level.isClientSide() && source instanceof Player) {
			return existing;
		} else if (source != null && source.getVehicle() instanceof Halcyon) {
			return existing;
		} else {
			List<Halcyon> whales = level.getEntitiesOfClass(Halcyon.class, area.inflate(HalcyonBody.HALF + 10.0));
			if (whales.isEmpty()) {
				return existing;
			} else {
				List<VoxelShape> out = new ArrayList<>(existing);

				for (Halcyon whale : whales) {
					collect(whale, area, out);
				}

				return out;
			}
		}
	}

	private static void collect(Halcyon whale, AABB area, List<VoxelShape> out) {
		double minX = Double.MAX_VALUE;
		double maxX = -Double.MAX_VALUE;
		double minZ = Double.MAX_VALUE;
		double maxZ = -Double.MAX_VALUE;

		for (int i = 0; i < 8; i++) {
			Vec3 corner = new Vec3((i & 1) == 0 ? area.minX : area.maxX, (i & 4) == 0 ? area.minY : area.maxY, (i & 2) == 0 ? area.minZ : area.maxZ);
			Vec3 l = HalcyonBody.toLocalNow(whale, corner);
			minX = Math.min(minX, l.x);
			maxX = Math.max(maxX, l.x);
			minZ = Math.min(minZ, l.z);
			maxZ = Math.max(maxZ, l.z);
		}

		int x0 = (int)Math.floor(Math.max(minX - 1.0, HalcyonBody.DECK_MIN_X));
		int x1 = (int)Math.ceil(Math.min(maxX + 1.0, HalcyonBody.DECK_MAX_X));
		int z0 = (int)Math.floor(Math.max(minZ - 1.0, -HalcyonBody.MAX_HALF_WIDTH - 1.0));
		int z1 = (int)Math.ceil(Math.min(maxZ + 1.0, HalcyonBody.MAX_HALF_WIDTH + 1.0));

		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				float cx = x + 0.5F;
				float cz = z + 0.5F;
				if (HalcyonBody.walkable(cx, cz)) {
					float top = HalcyonBody.deckHeight(cx, cz);
					if (!Float.isNaN(top)) {
						Vec3 c = HalcyonBody.toWorldNow(whale, cx, top, cz);
						AABB tile = new AABB(c.x - 0.52, c.y - 1.0, c.z - 0.52, c.x + 0.52, c.y, c.z + 0.52);
						if (tile.intersects(area)) {
							out.add(Shapes.create(tile));
						}
					}
				}
			}
		}
	}

	@Nullable
	public static Halcyon under(Entity e) {
		for (Halcyon whale : e.level().getEntitiesOfClass(Halcyon.class, e.getBoundingBox().inflate(HalcyonBody.HALF + 10.0))) {
			if (onDeck(HalcyonBody.toLocalNow(whale, e.position()))) {
				return whale;
			}
		}

		return null;
	}

	private static double deckTopUnder(Halcyon whale, Entity e) {
		AABB box = e.getBoundingBox();
		double best = Double.NaN;

		for (int i = 0; i < 4; i++) {
			Vec3 corner = new Vec3((i & 1) == 0 ? box.minX + 0.05 : box.maxX - 0.05, box.minY, (i & 2) == 0 ? box.minZ + 0.05 : box.maxZ - 0.05);
			Vec3 l = HalcyonBody.toLocalNow(whale, corner);
			float cx = (float)Math.floor(l.x) + 0.5F;
			float cz = (float)Math.floor(l.z) + 0.5F;
			if (HalcyonBody.walkable(cx, cz)) {
				float top = HalcyonBody.deckHeight(cx, cz);
				if (!Float.isNaN(top)) {
					double y = HalcyonBody.toWorldNow(whale, cx, top, cz).y;
					if (Double.isNaN(best) || y > best) {
						best = y;
					}
				}
			}
		}

		return best;
	}

	private static boolean onDeck(Vec3 l) {
		float lx = (float)l.x;
		float lz = (float)l.z;
		if (!HalcyonBody.walkable(lx, lz) && !HalcyonBody.walkable(lx + 0.5F, lz) && !HalcyonBody.walkable(lx - 0.5F, lz)) {
			return false;
		} else {
			float top = HalcyonBody.deckHeight((float)Math.floor(lx) + 0.5F, (float)Math.floor(lz) + 0.5F);
			return Float.isNaN(top) ? false : l.y > top - 0.8 && l.y < top + 0.9;
		}
	}

	public static boolean carry(Entity e) {
		if (!near(e.level())) {
			return false;
		}
		for (Halcyon whale : e.level().getEntitiesOfClass(Halcyon.class, e.getBoundingBox().inflate(HalcyonBody.HALF + 10.0))) {
			Vec3 local = HalcyonBody.toLocalBefore(whale, e.position());
			if (onDeck(local)) {
				float prevYaw = whale.yRotO;
				float nowYaw = whale.getYRot();
				Vec3 moved = HalcyonBody.toWorldNow(whale, local.x, local.y, local.z);
				Vec3 delta = moved.subtract(e.position());
				if (delta.lengthSqr() > 4.0) {
					return false;
				}

				e.setPos(e.getX() + delta.x, e.getY() + delta.y, e.getZ() + delta.z);
				double deck = deckTopUnder(whale, e);
				if (!Double.isNaN(deck) && e.getY() < deck && e.getY() > deck - 1.0) {
					e.setPos(e.getX(), deck, e.getZ());
					Vec3 v = e.getDeltaMovement();
					if (v.y < 0.0) {
						e.setDeltaMovement(v.x, 0.0, v.z);
					}

					e.setOnGround(true);
				}

				float dyaw = Mth.wrapDegrees(nowYaw - prevYaw);
				if (Math.abs(dyaw) > 1.0E-4F) {
					e.setYRot(e.getYRot() + dyaw);
					e.yRotO += dyaw;
				}

				whale.applyDeckForces(e, local);
				return true;
			}
		}

		return false;
	}
}
