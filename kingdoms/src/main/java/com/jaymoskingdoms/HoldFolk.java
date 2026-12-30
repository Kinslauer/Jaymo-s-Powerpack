package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The people who work in the Farwatch's hold (Andy's pick, 2026-12-30: "up to 80 near you"), for Jaymo's Powers ({@code farwatch.hold.HoldCrowd}), which
 * puts them at their desks and walks them about. With so many of them they don't think for themselves: each is a face, a name and their work
 * clothes (kingdoms/tools/gen_hold_folk.py), of no settlement and no family, and nothing hurts them.
 */
public final class HoldFolk {
	/** On each of them, and which character {@link ZFighterFolk} takes them for. */
	static final String TAG = "jaymospowers_hold_folk", KIND = "hold_folk";

	private HoldFolk() {
	}

	/** Called by Powers (by name): who {@code e} is, to be them again another day. */
	public static CompoundTag face(LivingEntity e) {
		CompoundTag face = new CompoundTag();
		if (McaCompat.LOADED && McaCompat.isMca(e)) {
			face.putString("name", e.getName().getString());
			face.put("look", McaBridge.look(e));
		}
		return face;
	}

	/**
	 * Called by Powers (by name): one of them at {@code at}, whoever {@code face} is ({@link #face}) or, with none, somebody new: a woman if {@code female}, in
	 * the clothes drawn at {@code skins/clothing/<clothes>.png}, or none yet if that's empty. Null without MCA.
	 */
	public static @Nullable LivingEntity make(ServerLevel level, Vec3 at, float yaw, boolean female, String clothes, CompoundTag face) {
		CompoundTag look = face.getCompoundOrEmpty("look");
		PathfinderMob mob = McaCompat.LOADED ? McaBridge.tagged(level, at, yaw, look.getBooleanOr("female", female), TAG) : null;
		if (mob == null) {
			return null;
		}
		if (!look.isEmpty()) {
			McaBridge.wear(mob, look);
			McaBridge.rename(mob, face.getStringOr("name", ""));
		} else if (!clothes.isEmpty() && mob instanceof Villager v) {
			McaCompat.look(v, java.util.Map.of(), "jaymoskingdoms:skins/clothing/" + clothes + ".png");
		}
		mob.setNoAi(true);
		mob.setPermanentlyInvulnerable(true);
		mob.setSilent(true);
		mob.setNoGravity(true);
		return mob;
	}

	/** Called by Powers (by name): {@code who} sits on the seat (a stair) at {@code pos}, facing {@code yaw}. */
	public static boolean sit(LivingEntity who, BlockPos pos, float yaw) {
		return who instanceof Mob mob && GroundSeats.sitOn(mob, pos, 0.5, yaw);
	}

	/** Called by Powers (by name): {@code who} gets up, and what they sat on goes. */
	public static void stand(LivingEntity who) {
		if (who instanceof Mob mob) {
			GroundSeats.standUp(mob);
		}
	}
}
