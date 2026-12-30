package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * The uniforms of the Farwatch's Patrol, one for each rank (Andy, 2026-12-29: "the outfits change with rank"): the Rookie's old
 * suit and white plate with the Farwatch's pin, the Officer's and the Sergeant's pale plate over charcoal, the Inspector's long
 * coat, the Commander's dark plate. Each is a suit (MCA's clothes) and the raised pieces over it, drawn by the client's
 * {@code PatrolUniformLayer} on anyone who has the suit on (all of it made by kingdoms/tools/gen_patrol_uniforms.py).
 * <p>
 * Powers says who wears which ({@link #dress}, by reflection). A player's is their clothing: armour goes over it, and a tailor
 * can put them in something else.
 */
public final class PatrolUniforms {
	/** The ranks as Powers counts them (0 Rookie to 4 Commander), and how many colours of each there are. */
	public static final List<String> RANKS = List.of("rookie", "officer", "sergeant", "inspector", "commander");
	private static final int[] COLOURS = {4, 1, 1, 1, 1};
	private static final String CLOTHES = "jaymoskingdoms:skins/clothing/zfighter/patrol_";
	/** On a patrolman: their rank, for a patrolman dressed again when they load. */
	private static final String RANK_TAG = "jaymoskingdoms.patrol_rank_";

	private PatrolUniforms() {
	}

	/** The uniforms of {@code rank}. */
	static List<String> of(int rank) {
		int r = Math.clamp(rank, 0, RANKS.size() - 1);
		return Uniforms.ids("zfighter/patrol_" + RANKS.get(r), COLOURS[r]);
	}

	/** What {@code e}, a patrolman, should have on: their rank's (a Rookie's if nobody has said). */
	static List<String> of(Entity e) {
		for (int r = 0; r < RANKS.size(); r++) {
			if (e.entityTags().contains(RANK_TAG + r)) {
				return of(r);
			}
		}
		return of(0);
	}

	/** The rank whose uniform {@code clothes} is, or -1. */
	public static int rank(String clothes) {
		if (clothes.startsWith(CLOTHES)) {
			for (int r = 0; r < RANKS.size(); r++) {
				if (clothes.startsWith(RANKS.get(r), CLOTHES.length())) {
					return r;
				}
			}
		}
		return -1;
	}

	/** Which colour of its rank's uniform {@code clothes} is. */
	public static int colour(String clothes) {
		int at = clothes.lastIndexOf('_');
		int r = rank(clothes);
		return r < 0 || at + 1 >= clothes.length() ? 0 : Math.clamp(clothes.charAt(at + 1) - '0', 0, COLOURS[r] - 1);
	}

	/** Called by Powers (reflection): the rank of the uniform {@code who} has on, or -1 for none (or no MCA). */
	public static int worn(LivingEntity who) {
		return McaCompat.LOADED ? rank(McaBridge.clothesOf(who)) : -1;
	}

	/**
	 * Called by Powers (reflection): {@code who} is of {@code rank} now and dressed for it. A villager's uniform stays on. A
	 * player already in one keeps its colour if the new rank has it. Nothing without MCA, or for a player who has no MCA look.
	 */
	public static void dress(LivingEntity who, int rank) {
		if (!McaCompat.LOADED) {
			return;
		}
		int r = Math.clamp(rank, 0, RANKS.size() - 1);
		if (!(who instanceof ServerPlayer)) {
			for (String tag : new ArrayList<>(who.entityTags())) {
				if (tag.startsWith(RANK_TAG)) {
					who.removeTag(tag);
				}
			}
			who.addTag(RANK_TAG + r);
		}
		List<String> suits = of(r);
		String on = McaBridge.clothesOf(who);
		if (!suits.contains(on)) {
			McaBridge.clothe(who, suits.get(Math.floorMod(who.getUUID().hashCode(), suits.size())));
		}
	}
}
