package com.jaymoskingdoms;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Z Fighter beat sheet, the Other World O1 to O5) What Jaymo's Powers needs from a town's people for its afterlife: how one
 * of them looked when they died, so they can stand in the queue at the Judge's hall as they were; who they left behind, for
 * a road spirit's errand; where they were buried; and who of the living knew a player who comes back. Read by reflection.
 */
public final class OtherWorldFolk {
	private OtherWorldFolk() {
	}

	/** How {@code e} looks (an MCA villager's genes, clothes, hair, gender and blood), to be worn again by {@link #soul}. Empty without MCA. */
	public static CompoundTag look(Entity e) {
		return McaCompat.LOADED ? McaBridge.look(e) : new CompoundTag();
	}

	/** {@code e} is one of MCA's people (with a name and a face of their own). */
	public static boolean person(Entity e) {
		return McaCompat.isMca(e);
	}

	/** {@code e} is a woman (MCA's gender); false without MCA. */
	public static boolean female(LivingEntity e) {
		return McaCompat.female(e);
	}

	/** A name from MCA's own pools, for one of the dead nobody remembers by name; "" without MCA. */
	public static String name(Entity land, boolean female) {
		return McaCompat.citizenName(land, female);
	}

	/**
	 * One of the dead at {@code at} facing {@code yaw}, named {@code name}: a grown MCA villager of no settlement, tagged
	 * {@link ZFighterFolk#SOUL_TAG} (held at that spot, never hurt, with a halo), wearing {@code look} (from {@link #look};
	 * empty: MCA's own face). Null without MCA.
	 */
	public static @Nullable LivingEntity soul(ServerLevel level, Vec3 at, float yaw, String name, CompoundTag look) {
		if (!McaCompat.LOADED) {
			return null;
		}
		PathfinderMob soul = McaBridge.zfighter(level, at, yaw, ZFighterFolk.SOUL_TAG, name, look.getBooleanOr("female", level.getRandom().nextBoolean()), false);
		if (soul != null) {
			McaBridge.wear(soul, look);
		}
		return soul;
	}

	/**
	 * Someone {@code e} leaves behind (MCA's family tree, players left out): their UUID, name and how they were related to
	 * {@code e} ({@code spouse_f}, {@code child_m}...), the first one there is; null if none.
	 */
	public static String @Nullable [] kin(Entity e) {
		for (String[] one : McaCompat.family(e)) {
			if (one.length >= 3 && !one[0].isEmpty() && !one[1].isEmpty()) {
				return one;
			}
		}
		return null;
	}

	/** Where {@code owner} is buried in {@code level} (the mound), or null. */
	public static @Nullable BlockPos grave(ServerLevel level, UUID owner) {
		return Graves.graveOf(level, owner, Vec3.ZERO, 1.0e8);
	}

	/**
	 * How {@code who} knew {@code player}: {@code partner} (MCA's spouse), {@code family} (MCA's family tree),
	 * {@code companion} (one who follows {@code player}'s orders), {@code known} (has their name) or "" (a stranger).
	 */
	public static String knew(ServerPlayer player, Entity who) {
		if (who == player || !(who instanceof LivingEntity) || who instanceof ServerPlayer) {
			return "";
		}
		UUID spouse = McaCompat.spouse(player);
		if (spouse != null && spouse.equals(who.getUUID())) {
			return "partner";
		}
		if (who instanceof Villager v && McaCompat.family(v, player)) {
			return "family";
		}
		if (Followers.takesOrders(who, player)) {
			return "companion";
		}
		return Introductions.knows(player, who) ? "known" : "";
	}
}
