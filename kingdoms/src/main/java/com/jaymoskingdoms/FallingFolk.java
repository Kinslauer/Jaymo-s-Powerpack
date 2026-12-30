package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The champions of a living world that's falling on ours, as MCA villagers for Jaymo's Powers ({@code incursion.Parley}), which
 * stands, fights and talks for them. Each is another of somebody in our own towns: the same name and face, a different life
 * (Andy's pick, 2026-12-28).
 */
public final class FallingFolk {
	/** On each of them, and which character {@link ZFighterFolk} takes them for. */
	static final String TAG = "jaymospowers_falling_champion", KIND = "falling_champion";
	/** On whichever of them has come down to blow up a town's star gun ({@code incursion.Charge}). */
	static final String CHARGE_TAG = "jaymospowers_falling_charge";
	/** On the two masked women who offer to break a falling world ({@code incursion.Unmarked}). */
	static final String UNMARKED_TAG = "jaymospowers_unmarked";
	/** How near a player somebody is to have been seen (blocks), and how many are named at once. */
	private static final double NEAR = 24.0;
	private static final int MOST = 3;

	private FallingFolk() {
	}

	/**
	 * Called by Powers (by name): one of them at {@code at} facing {@code yaw}, called {@code name}, with the {@code look} of the one
	 * at home ({@link ZFighterFolk#look}; empty: a face of their own), a woman if {@code female}. Null without MCA.
	 */
	public static @Nullable LivingEntity champion(ServerLevel level, Vec3 at, float yaw, boolean female, String name, CompoundTag look) {
		PathfinderMob mob = McaCompat.LOADED ? McaBridge.tagged(level, at, yaw, female, TAG) : null;
		if (mob != null) {
			McaBridge.wear(mob, look);
			McaBridge.rename(mob, name);
		}
		return mob;
	}

	/**
	 * Called by Powers (by name): townsfolk near {@code player}, those they know by name first and then the nearest: {@code id},
	 * {@code name}, {@code look} and whether they're {@code known}. Empty without MCA.
	 */
	public static List<CompoundTag> townsfolk(ServerPlayer player) {
		if (!McaCompat.LOADED) {
			return List.of();
		}
		List<Villager> near = new ArrayList<>(player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NEAR),
			v -> v.isAlive() && !v.isBaby() && McaCompat.isMca(v) && !ZFighterFolk.is(v) && !Outlaws.is(v)));
		near.sort(Comparator.<Villager>comparingInt(v -> Introductions.knows(player, v) ? 0 : 1).thenComparingDouble(v -> v.distanceToSqr(player)));
		return near.stream().limit(MOST).map(v -> {
			CompoundTag one = new CompoundTag();
			one.putString("id", v.getStringUUID());
			one.putString("name", v.getName().getString());
			one.putBoolean("known", Introductions.knows(player, v));
			one.put("look", McaBridge.look(v));
			return one;
		}).toList();
	}
}
