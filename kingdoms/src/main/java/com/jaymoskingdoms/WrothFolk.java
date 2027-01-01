package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Faiths;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The people of the Wroth, our Overworld's evil double (Andy, 2026-12-26), as MCA villagers for Jaymo's Powers ({@code
 * wroth.WrothHolds}), which moves, fights and talks for them. Each has a face and name of MCA's own, kept by Powers from the
 * first time they're seen; their clothes are ours. They're hurt and killed like anyone.
 */
public final class WrothFolk {
	/** On each of them; Powers' {@code wroth.Wroth.FOLK} is the same. */
	static final String TAG = "jaymospowers_wroth_folk";
	/** Which character {@link ZFighterFolk} takes them for. */
	static final String KIND = "wroth";
	/** On one of another world's own, stood up to them (Powers' {@code wroth.Wroth} has the same). */
	static final String DEFENDER_TAG = "jaymospowers_wroth_defender", DEFENDER_KIND = "wroth_defender";
	private static final String CLOTHES = "jaymoskingdoms:skins/clothing/wroth/%s_%d.png";
	private static final int CREW = 4, RULERS = 2;

	private WrothFolk() {
	}

	/** Called by Powers (by name): whether {@code e} is of one of the human bloods ({@link Faiths#human}), or of none of note. */
	public static boolean human(LivingEntity e) {
		return Faiths.human(VillagerHeritage.of(e));
	}

	/**
	 * Called by Powers (by name): one of them at {@code at} facing {@code yaw}, a woman if {@code female}, in a {@code ruler}'s
	 * clothes or a crew's, of the blood {@code blood} ({@link Heritage.Kind#byKey}; empty: whatever that land gives); with the name
	 * and look they were given before ({@link ZFighterFolk#look}), or new ones for an empty {@code name}. Null without MCA.
	 */
	public static @Nullable LivingEntity spawn(ServerLevel level, Vec3 at, float yaw, boolean female, boolean ruler, String blood, String name, CompoundTag look) {
		if (!McaCompat.LOADED) {
			return null;
		}
		PathfinderMob mob = McaBridge.tagged(level, at, yaw, female, TAG);
		if (mob == null) {
			return null;
		}
		Heritage.Kind kind = blood.isEmpty() ? null : Heritage.Kind.byKey(blood);
		if (kind != null) {
			VillagerHeritage.born(mob, kind, null);
			if (name.isEmpty() && kind.brood) {
				McaBridge.rename(mob, Greenskins.name(kind, level.getRandom().nextLong()));
			}
		}
		if (!name.isEmpty()) {
			McaBridge.rename(mob, name);
			McaBridge.wear(mob, look);
		}
		if (mob instanceof Villager v) {
			int which = Math.floorMod(mob.getName().getString().hashCode(), ruler ? RULERS : CREW);
			McaCompat.look(v, java.util.Map.of(), String.format(java.util.Locale.ROOT, CLOTHES, ruler ? "ruler" : "crew", which));
		}
		return mob;
	}

	/**
	 * Called by Powers (by name): one of another world's own at {@code at} facing {@code yaw}, come to stand up for it against
	 * the Wroth: of the blood {@code heritage} ({@link Heritage.Kind#byKey}, or whatever that land gives), with the name and look
	 * they were given before, or new ones for an empty {@code name}. Null without MCA.
	 */
	public static @Nullable LivingEntity defender(ServerLevel level, Vec3 at, float yaw, boolean female, String heritage, String name, CompoundTag look) {
		PathfinderMob mob = McaCompat.LOADED ? McaBridge.tagged(level, at, yaw, female, DEFENDER_TAG) : null;
		if (mob == null) {
			return null;
		}
		Heritage.Kind kind = heritage.isEmpty() ? null : Heritage.Kind.byKey(heritage);
		if (kind != null) {
			VillagerHeritage.born(mob, kind, null);
		}
		if (!name.isEmpty()) {
			McaBridge.rename(mob, name);
			McaBridge.wear(mob, look);
		}
		return mob;
	}
}
