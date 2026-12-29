package com.jaymoskingdoms;

import java.util.Locale;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The people of the Farwatch, who fight falling worlds (Andy's fourteen, 2026-12-26, and a druid and a mage), as MCA villagers for Jaymo's Powers
 * ({@code farwatch.Farwatch}), which moves, fights and talks for them. Each of the first of them has a fixed look of their own
 * ({@code data/jaymoskingdoms/farwatch_looks.json}, as the {@link WayfarerLooks wayfarers} have); whoever takes a fallen one's place
 * has a face of MCA's. They're hurt and killed like anyone.
 */
public final class FarwatchFolk {
	/** On each of them; and with their name after it, which of them. Powers' {@code farwatch.Farwatch} has the same. */
	static final String TAG = "jaymospowers_farwatch", WHO = "jaymospowers_farwatch_";
	/** Which character {@link ZFighterFolk} takes them for. */
	static final String KIND = "farwatch";
	private static final String CLOTHES = "jaymoskingdoms:skins/clothing/farwatch/%s.png";

	private static @Nullable Map<String, WayfarerLooks.Look> looks;

	private FarwatchFolk() {
	}

	private static Map<String, WayfarerLooks.Look> looks() {
		if (looks == null) {
			looks = WayfarerLooks.load("farwatch_looks");
		}
		return looks;
	}

	/** The fixed look of {@code e} if it's one of the first of them, or null. */
	static WayfarerLooks.@Nullable Look of(Entity e) {
		for (String tag : e.entityTags()) {
			// (Powers puts tags of its own on them that begin the same)
			WayfarerLooks.Look look = tag.startsWith(WHO) ? looks().get(tag.substring(WHO.length())) : null;
			if (look != null) {
				return look;
			}
		}
		return null;
	}

	/**
	 * Called by Powers (by name): one of them at {@code at} facing {@code yaw}, called {@code name}, of the blood {@code
	 * heritage} ({@link Heritage.Kind#byKey}, or none), a woman if {@code female}; {@code who} is whose look they wear, empty for
	 * a face of MCA's own. Null without MCA.
	 */
	public static @Nullable LivingEntity spawn(ServerLevel level, Vec3 at, float yaw, String who, String name, boolean female, String heritage) {
		if (!McaCompat.LOADED) {
			return null;
		}
		PathfinderMob mob = McaBridge.tagged(level, at, yaw, female, TAG);
		if (mob == null) {
			return null;
		}
		McaBridge.rename(mob, name);
		Heritage.Kind kind = heritage.isEmpty() ? null : Heritage.Kind.byKey(heritage);
		if (kind != null) {
			// (after it's in the world: coming in, it was born to whatever blood the land gave it)
			VillagerHeritage.born(mob, kind, null);
			if (kind == Heritage.Kind.SOLMERI) {
				mob.addTag(ZFighterFolk.SOLMERI_STANDING + 1);
				Gravitas.give(mob, 1);
			}
		}
		WayfarerLooks.Look look = looks().get(who);
		if (look != null && mob instanceof Villager v) {
			mob.addTag(WHO + who);
			WayfarerLooks.wear(level, v, look, String.format(Locale.ROOT, CLOTHES, who));
		}
		return mob;
	}

	/**
	 * Called by Powers (by name): somebody with a name and a face of MCA's own, in the clothes drawn at {@code skins/clothing/<clothes>.png} (Powers' {@code
	 * past.TinkererYears}). Null without MCA.
	 */
	public static @Nullable LivingEntity dressed(ServerLevel level, Vec3 at, float yaw, boolean female, String clothes) {
		if (!McaCompat.LOADED) {
			return null;
		}
		PathfinderMob mob = McaBridge.tagged(level, at, yaw, female, TAG);
		if (mob instanceof Villager v) {
			McaCompat.look(v, java.util.Map.of(), "jaymoskingdoms:skins/clothing/" + clothes + ".png");
		}
		return mob;
	}
}
