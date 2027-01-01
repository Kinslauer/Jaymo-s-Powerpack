package com.jaymoskingdoms;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Townspeople as they were on a day gone by, for Jaymo's Powers ({@code past.PastFigures}), which writes down where they went and walks them
 * there again. Only figures: each has one's face, clothes and name, and nothing else of them. They're of no settlement and no family, they
 * don't think, and nothing hurts them (Andy's pick, 2026-12-29).
 */
public final class PastFolk {
	/** On each figure, and which character {@link ZFighterFolk} takes them for. */
	static final String TAG = "jaymospowers_past_folk", KIND = "past_folk";

	private PastFolk() {
	}

	/** Called by Powers (by name): what {@code e} looks like, to be a figure of them later: name, look and age. Null for anyone who isn't one of our people. */
	public static @Nullable CompoundTag face(Entity e) {
		if (!McaCompat.LOADED || !McaCompat.isMca(e) || ZFighterFolk.is(e)) {
			return null;
		}
		CompoundTag face = new CompoundTag();
		face.putString("name", e.getName().getString());
		face.put("look", McaBridge.look(e));
		// (grown or not is all that shows: a child's days aren't counted, or every look at them would be a new face)
		face.putBoolean("child", e instanceof AgeableMob one && one.isBaby());
		return face;
	}

	/** Called by Powers (by name): what one of these figures looks like, to be made again just the same. */
	public static @Nullable CompoundTag again(Entity figure) {
		if (!McaCompat.LOADED || !McaCompat.isMca(figure)) {
			return null;
		}
		CompoundTag face = new CompoundTag();
		face.putString("name", figure.getName().getString());
		face.put("look", McaBridge.look(figure));
		face.putBoolean("child", figure instanceof AgeableMob one && one.isBaby());
		return face;
	}

	/** Called by Powers (by name): what {@code player}'s character looks like, to be a figure of them later. Null if they've no look but their skin. */
	public static @Nullable CompoundTag of(ServerPlayer player) {
		CompoundTag own = McaCompat.LOADED ? McaBridge.faceOf(player) : null;
		if (own == null) {
			return null;
		}
		CompoundTag face = new CompoundTag();
		face.putString("name", own.getStringOr("FamilyTreeName", ""));
		face.put("player", own);
		return face;
	}

	/** Called by Powers (by name): the figure of somebody with that {@link #face}, at {@code at}. Null without MCA. */
	public static @Nullable LivingEntity figure(ServerLevel level, Vec3 at, float yaw, CompoundTag face) {
		CompoundTag look = face.getCompoundOrEmpty("look");
		PathfinderMob mob = McaCompat.LOADED ? McaBridge.tagged(level, at, yaw, look.getBooleanOr("female", false), TAG) : null;
		if (mob != null) {
			McaBridge.wear(mob, look);
			if (face.contains("player")) {
				McaBridge.wearPlayer(mob, face.getCompoundOrEmpty("player"));
			}
			McaBridge.rename(mob, face.getStringOr("name", ""));
			if (mob instanceof AgeableMob one && face.getBooleanOr("child", false)) {
				one.setAge(AgeableMob.BABY_START_AGE);
			}
			mob.setNoAi(true);
			mob.setPermanentlyInvulnerable(true);
			mob.setSilent(true);
			mob.setNoGravity(true);
		}
		return mob;
	}
}
