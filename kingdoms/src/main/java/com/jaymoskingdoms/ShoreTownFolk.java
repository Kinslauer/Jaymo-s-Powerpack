package com.jaymoskingdoms;

import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The people of Lastlight, the survivors' town on the Far Shore, as MCA villagers for Jaymo's Powers ({@code farshore.town.ShoreFolk}),
 * which moves, fights and talks for them. Each of the three peoples has clothes of its own (tools/gen_shore_clothes.py), and everyone keeps
 * the name and face they were first seen with.
 */
public final class ShoreTownFolk {
	/** On each of them; Powers' {@code farshore.town.ShoreFolk} has the same. */
	static final String TAG = "jaymospowers_shore_folk";
	/** Which character {@link ZFighterFolk} takes them for. */
	static final String KIND = "shore_folk";
	private static final int CLOTHES = 4;

	private ShoreTownFolk() {
	}

	/**
	 * Called by Powers (by name): one of {@code people} (orr, veth or sarn) at {@code at} facing {@code yaw}, a woman if {@code female}, called
	 * {@code name}, with the look they were given before ({@link ZFighterFolk#look}), or a new one for an empty one. Null without MCA.
	 */
	public static @Nullable LivingEntity spawn(ServerLevel level, Vec3 at, float yaw, boolean female, String people, String name, CompoundTag look) {
		PathfinderMob mob = McaCompat.LOADED ? McaBridge.tagged(level, at, yaw, female, TAG) : null;
		if (mob == null) {
			return null;
		}
		McaBridge.rename(mob, name);
		if (!look.isEmpty()) {
			McaBridge.wear(mob, look);
		}
		if (mob instanceof Villager v) {
			McaCompat.look(v, Map.of(), "jaymoskingdoms:skins/clothing/shore/" + people + "_" + Math.floorMod(name.hashCode(), CLOTHES) + ".png");
		}
		return mob;
	}
}
