package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Powers' "Fresh off the bench" start (Andy's Z Fighter beat sheet, D6): the Mad Tinkerer's note sends a new android
 * to a farm, where someone knew the face before he took it apart. Powers runs the tale by reflection on these public calls;
 * the names are MCA's, and taking the old name back sets it as the player's character name ({@link CharacterNames}), as
 * though it had been picked in MCA's creator. Without MCA every call gives nothing and Powers makes do.
 */
public final class OldFace {
	private OldFace() {
	}

	/** A name MCA would give a villager of {@code player}'s gender (the one they went by before), or null. */
	public static @Nullable String oldName(ServerPlayer player) {
		return McaCompat.LOADED ? McaBridge.randomName(player) : null;
	}

	/** A name MCA would give a {@code female} or male villager, or null. */
	public static @Nullable String someName(ServerPlayer player, boolean female) {
		return McaCompat.LOADED ? McaBridge.citizenName(player, female) : null;
	}

	/**
	 * The one who knew them: a grown villager named {@code name} at {@code at} facing {@code yaw}, a woman if {@code female},
	 * tagged {@code tag}, living at {@code home} (the farm), kept for good; of no settlement's family tree. Null without MCA.
	 */
	public static @Nullable LivingEntity friend(ServerLevel level, Vec3 at, float yaw, String name, boolean female, BlockPos home, String tag) {
		return McaCompat.LOADED ? McaBridge.oldFriend(level, at, yaw, name, female, home, tag) : null;
	}

	/** {@code player} takes back the name {@code name}: their character name from now on. False without MCA. */
	public static boolean takeName(ServerPlayer player, String name) {
		if (!McaCompat.LOADED || name.isBlank()) {
			return false;
		}
		McaBridge.setName(player, name.strip());
		return true;
	}
}
