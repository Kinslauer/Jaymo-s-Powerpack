package com.jaymoskingdoms;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The people of the joined land's pieces, as MCA villagers for Jaymo's Powers ({@code pangaea.PangaeaHolds}), which moves, fights
 * and talks for them. Each is of the blood their world gives, and a lord wears a lord's clothes; a lord keeps the name and face
 * they were first seen with.
 */
public final class JoinedFolk {
	/** On each of them; Powers' {@code pangaea.PangaeaHolds} has the same. */
	static final String TAG = "jaymospowers_joined_folk";
	/** Which character {@link ZFighterFolk} takes them for. */
	static final String KIND = "joined_folk";
	private static final int FINE = 4, CREW = 4, RULERS = 2;

	private JoinedFolk() {
	}

	/** The blood of {@code world}'s people; null: any. */
	private static Heritage.@Nullable Kind blood(String world) {
		return switch (world) {
			case "NETHER" -> Heritage.Kind.HORNKIN;
			case "AETHER" -> Heritage.Kind.DAWNBORN;
			case "GLACIA" -> Heritage.Kind.FROSTBORN;
			case "CINDER" -> Heritage.Kind.EMBERBORN;
			case "VERDANT" -> Heritage.Kind.VERDANT;
			case "SOLMERE" -> Heritage.Kind.SOLMERI;
			default -> null;
		};
	}

	/** The colour {@code world}'s lord goes in. */
	private static String colour(String world) {
		return switch (world) {
			case "NETHER" -> "red";
			case "AETHER" -> "white";
			case "FELL" -> "purple";
			case "MOON" -> "light_gray";
			case "RUSTFALL" -> "orange";
			case "GLACIA" -> "light_blue";
			case "CINDER" -> "black";
			case "VERDANT" -> "green";
			case "SOLMERE" -> "yellow";
			case "SPARED_EAST" -> "blue";
			case "SPARED_WEST" -> "brown";
			default -> "gray";
		};
	}

	/** Called by Powers (by name): {@code player} told people a truth that cost them something, or found one out and kept it ({@code about}: what story it was in). */
	public static void truth(net.minecraft.server.level.ServerPlayer player, String about, boolean told) {
		PlayerStory.add(player, told ? PlayerStory.Kind.TRUTH_TOLD : PlayerStory.Kind.TRUTH_KEPT, about, null);
	}

	/**
	 * Called by Powers (by name): one of {@code world}'s people at {@code at} facing {@code yaw}, a woman if {@code female}, its lord if
	 * {@code lord}; with the name and look they were given before ({@link ZFighterFolk#look}), or new ones for an empty {@code name}.
	 * Null without MCA.
	 */
	public static @Nullable LivingEntity spawn(ServerLevel level, Vec3 at, float yaw, boolean female, boolean lord, String world, String name, CompoundTag look) {
		// (the two who led the halves of the Spared lead them still)
		boolean spared = world.startsWith("SPARED_"), east = world.equals("SPARED_EAST");
		CompoundTag led = spared && lord && McaCompat.LOADED ? com.jaymoskingdoms.spared.SparedKnown.led(level.getServer(), east, name) : new CompoundTag();
		if (!led.isEmpty()) {
			female = led.getBooleanOr("female", female);
			name = led.getStringOr("name", name);
			look = led.getCompoundOrEmpty("look");
		}
		PathfinderMob mob = McaCompat.LOADED ? McaBridge.tagged(level, at, yaw, female, TAG) : null;
		if (mob == null) {
			return null;
		}
		Heritage.Kind kind = blood(world);
		if (kind != null) {
			VillagerHeritage.born(mob, kind, null);
		}
		if (!name.isEmpty()) {
			McaBridge.rename(mob, name);
			McaBridge.wear(mob, look);
		}
		if (mob instanceof Villager v) {
			int n = Math.floorMod(mob.getName().getString().hashCode(), 1 << 16);
			if (world.equals("WROTH")) {
				McaCompat.look(v, java.util.Map.of(), "jaymoskingdoms:skins/clothing/wroth/" + (lord ? "ruler_" + n % RULERS : "crew_" + n % CREW) + ".png");
			} else if (spared) {
				McaCompat.look(v, java.util.Map.of(), "jaymoskingdoms:skins/clothing/spared/" + (lord ? east ? "lord" : "head" : (east ? "east_" : "west_") + n % CREW) + ".png");
			} else if (lord) {
				McaCompat.look(v, java.util.Map.of(), "jaymoskingdoms:skins/clothing/" + (female ? "lady/" : "lord/") + colour(world) + "_" + n % FINE + ".png");
			}
		}
		return mob;
	}
}
