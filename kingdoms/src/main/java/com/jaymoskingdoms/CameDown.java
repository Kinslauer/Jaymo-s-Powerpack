package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * "The One Who Came Down" (docs/Solmeri-Quests-Plan.md), and "The Child Who Fell" after it, between the two mods. Dob, the farmhand, and the two in green coats who
 * come for him are people of a tale like any others ({@link TaleCast}); Jaymo's Powers has their bodies and their fight, and keeps
 * him and them afterwards ({@code power/zfighter/solmere/SolmereCameDown}). It asks here who and where they are, and this asks it
 * for the bodies of the two ({@code "body": "solmeri"}). Tavi, the child, is asked after the same way by {@code SolmereChild}.
 */
public final class CameDown {
	/** On one of the Solmeri who goes about in a farmhand's clothes, not the uniform. */
	public static final String PLAIN_TAG = "jaymospowers_solmeri_plain";
	/** How near the wall a player has to be for one of the three who went missing to be there again. */
	static final double BACK = 40.0;
	/** The town is attacked by whoever is this near its seat or the farm; anything hostile this near the farm will do. */
	static final double TOWN = 80.0, FARM = 24.0;

	private static java.lang.reflect.@Nullable Method body, child, leave;

	static {
		if (McaCompat.LOADED && FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				String solmere = "com.jaymospowers.power.zfighter.solmere.";
				body = Class.forName(solmere + "SolmereCameDown").getMethod("body", ServerLevel.class, Vec3.class, float.class, boolean.class);
				child = Class.forName(solmere + "SolmereChild").getMethod("body", ServerLevel.class, Vec3.class, float.class, boolean.class);
				leave = Class.forName(solmere + "SolmereCampaign").getMethod("leave", PathfinderMob.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.debug("None of the Solmeri for a tale: {}", e.toString());
			}
		}
	}

	private CameDown() {
	}

	// ---- asked of Powers ---------------------------------------------------------------------------------------------------

	/** ({@link TaleCast#spawn}) One of the Solmeri at {@code at}, called {@code name}: a warrior, in the uniform, or a child. Null without Powers. */
	static @Nullable Mob solmeri(ServerLevel level, Vec3 at, boolean female, boolean young, String name) {
		java.lang.reflect.Method body = young ? child : CameDown.body;
		if (body == null) {
			return null;
		}
		try {
			if (body.invoke(null, level, at, level.getRandom().nextFloat() * 360.0F, female) instanceof PathfinderMob mob) {
				if (!name.isEmpty()) {
					McaCompat.rename(mob, name);
				}
				return mob;
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("One of the Solmeri couldn't come to a tale", e);
		}
		return null;
	}

	/** ({@link TaleCast#ended}) The tale is over for {@code mob}: one of the Solmeri doesn't walk off, but up. */
	static void leaves(Mob mob) {
		if (leave == null || !(mob instanceof PathfinderMob one) || !SolmeriKin.solmeri(mob) || TaleCast.away(mob)) {
			return;
		}
		try {
			leave.invoke(null, one);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("One of the Solmeri couldn't leave a tale", e);
		}
	}

	// ---- called by Powers (reflection) ----------------------------------------------------------------------------------------

	/** The run of {@code tale} that {@code player} is in, the same for everyone who shares it; empty if none. */
	public static String instance(ServerPlayer player, String tale) {
		Tales.Run run = Tales.runOf(player, tale);
		return run == null ? "" : run.instance;
	}

	/** What the farmer who asked {@code player} is called. */
	public static String giver(ServerPlayer player, String tale) {
		Tales.Run run = Tales.runOf(player, tale);
		return run == null ? "" : run.giverName.split(" ")[0];
	}

	/** {@code role} of {@code player}'s {@code tale}, if they are loaded. */
	public static @Nullable PathfinderMob who(ServerPlayer player, String tale, String role) {
		Tales.Run run = Tales.runOf(player, tale);
		return run != null && TaleScenes.who(Factions.level(player.level().getServer()), player, run, role) instanceof PathfinderMob mob && mob.isAlive() ? mob : null;
	}

	/** {@link #who}; there again if they went missing and {@code player} is by the farm ({@code key}: which place of the tale). */
	public static @Nullable PathfinderMob needed(ServerPlayer player, String tale, String role, String key) {
		PathfinderMob mob = who(player, tale, role);
		Tales.Run run = Tales.runOf(player, tale);
		BlockPos farm = place(player, tale, key);
		if (mob != null || run == null || farm == null || player.level() != Factions.level(player.level().getServer())
			|| player.distanceToSqr(Vec3.atCenterOf(farm)) > BACK * BACK) {
			return mob;
		}
		return TaleCast.again(player.level(), player, run, role, farm) instanceof PathfinderMob made ? made : null;
	}

	/** Where {@code key}'s ground is in {@code player}'s {@code tale}, or null while it isn't known. */
	public static @Nullable BlockPos place(ServerPlayer player, String tale, String key) {
		Tales.Run run = Tales.runOf(player, tale);
		Tale of = Tale.get(tale);
		return run == null || of == null ? null : Tales.ground(Factions.level(player.level().getServer()), run, of, key);
	}

	/** {@code mob}, a person of the tale, is one of the Solmeri from here on, and Powers', in the clothes they have on. */
	public static void turn(PathfinderMob mob) {
		if (!SolmeriKin.solmeri(mob) && McaCompat.LOADED) {
			mob.addTag(PLAIN_TAG);
			mob.addTag(ZFighterFolk.SOLMERI_TAG);
			McaBridge.backToSolmere(mob);
		}
	}

	/** One of the Solmeri ({@code mob}) keeps whatever they are dressed in from here on. */
	public static void plain(PathfinderMob mob) {
		mob.addTag(PLAIN_TAG);
	}

	/** Called by Powers (reflection): the same, but in plain wool, the {@code which}th of it (any below 0): the island-born, and an old man. */
	public static void wool(PathfinderMob mob, int which) {
		mob.addTag(PLAIN_TAG);
		if (McaCompat.LOADED) {
			Uniforms.wool(mob, which);
		}
	}

	/** {@code mob} of the tale fights, or is out of the fight: they can be hurt while they do. */
	public static void fights(PathfinderMob mob, boolean on) {
		TaleCast.fighting(mob, on);
	}

	/** Tavi, {@code mob}, is taken up and away: her body goes, and the calf's string is let go of. */
	public static void taken(PathfinderMob mob) {
		HayYard.letGo(mob);
		TaleCast.release(mob, mob.blockPosition());
		McaCompat.vanish(mob);
	}

	/** {@code mob} is no longer the tale's: out in the open, at {@code at} if they had gone out of sight, and Powers' to keep. */
	public static void release(PathfinderMob mob, BlockPos at) {
		TaleCast.release(mob, at);
	}

	/** Whether {@code e} is a person of some tale just now. */
	public static boolean tales(Entity e) {
		return e.hasAttached(TaleCast.CAST);
	}

	/** Whoever is attacking the town by {@code farm} and is nearest {@code dob}, or null. */
	public static @Nullable LivingEntity attacker(ServerLevel level, BlockPos farm, PathfinderMob dob) {
		Faction town = Factions.around(level.getServer(), level, farm, Villages.VILLAGE_RADIUS);
		List<AABB> grounds = new ArrayList<>(List.of(new AABB(farm).inflate(TOWN, 32.0, TOWN)));
		if (town != null && !town.fallen() && !town.seat().closerThan(farm, TOWN / 2.0)) {
			grounds.add(new AABB(town.seat()).inflate(TOWN, 32.0, TOWN));
		}
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (AABB ground : grounds) {
			for (Mob m : level.getEntitiesOfClass(Mob.class, ground, m -> m != dob && attacks(level, m, farm, town))) {
				double d = m.distanceToSqr(dob);
				if (d < bestD) {
					best = m;
					bestD = d;
				}
			}
		}
		return best;
	}

	private static boolean attacks(ServerLevel level, Mob m, BlockPos farm, @Nullable Faction town) {
		if (!m.isAlive() || m.hasAttached(TaleCast.CAST) || SolmeriKin.solmeri(m) || Downed.isDowned(m)) {
			return false;
		}
		if (FrontierCast.raider(m) || ScoutReports.enemySoldier(level.getServer(), m, town)) {
			return true;
		}
		LivingEntity after = Rulers.target(m);
		return WorldTiers.hostile(m) && (after instanceof Villager || after instanceof Player || after instanceof IronGolem || m.distanceToSqr(Vec3.atCenterOf(farm)) < FARM * FARM);
	}

	/** Whether {@code e} goes about in plain clothes though they are one of the Solmeri. */
	static boolean isPlain(Entity e) {
		return e.entityTags().contains(PLAIN_TAG);
	}
}
