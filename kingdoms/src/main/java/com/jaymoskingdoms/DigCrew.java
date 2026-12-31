package com.jaymoskingdoms;

import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The four who came from home to drill into Longbone, as MCA villagers for Jaymo's Powers ({@code farshore.wakes.LongboneCrew}), which
 * says who they are, where they stand and what they say. {@link ZFighterFolk#step} keeps each at their place, turned to whoever's near.
 */
public final class DigCrew {
	/** On each of them; Powers' {@code farshore.wakes.LongboneCrew} has the same. */
	static final String TAG = "jaymospowers_longbone_crew";
	/** Which character {@link ZFighterFolk} takes them for. */
	static final String KIND = "longbone_crew";

	private DigCrew() {
	}

	/**
	 * Called by Powers (by name): one of them at {@code at} facing {@code yaw}, a woman if {@code female}, called {@code name}, of the blood
	 * {@code blood} (a {@link Heritage.Kind}), in {@code clothes} (a picture under skins/clothing), with the look they were given before
	 * ({@link ZFighterFolk#look}), or a new one for an empty one. Null without MCA.
	 */
	public static @Nullable LivingEntity spawn(ServerLevel level, Vec3 at, float yaw, boolean female, String name, String blood, String clothes, CompoundTag look) {
		PathfinderMob mob = McaCompat.LOADED ? McaBridge.tagged(level, at, yaw, female, TAG) : null;
		if (mob == null) {
			return null;
		}
		McaBridge.rename(mob, name);
		if (!look.isEmpty()) {
			McaBridge.wear(mob, look);
		}
		// (once they're in the world: coming in, they were born to whatever blood the land gave them)
		Heritage.Kind kind = Heritage.Kind.valueOf(blood);
		VillagerHeritage.born(mob, kind, null);
		if (kind == Heritage.Kind.BIOBUILT) {
			mob.setAttached(BioBuilt.FORM, 0);
		}
		if (mob instanceof Villager v) {
			McaCompat.look(v, Map.of(), "jaymoskingdoms:skins/clothing/" + clothes + ".png");
		}
		return mob;
	}

	/** Called by Powers (by name): what {@code player} goes by to anyone looking, for the book one of them writes ({@code farshore.wakes.LongboneBook}). */
	public static String goesBy(ServerPlayer player) {
		return Identities.shownName(player).getString();
	}
}
