package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.HiddenBlade;
import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.night.undead.LivingNightmare;
import com.jaymoskingdoms.night.werewolves.MoonCurse;
import com.jaymoskingdoms.player.skills.ArcaneExtras;
import com.jaymoskingdoms.player.skills.RogueExtras;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.player.skills.WarExtras;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.137) Jaymo's Powers, when it's loaded: which power a player has. Read from Powers' own synced attachment
 * ({@code com.jaymospowers.core.Powers.POWER}, looked up once by reflection), so Kingdoms never needs Powers. The wind
 * dragons bond with some powers (Boreas with Cryokinesis), and Eurus and Aeolus will judge players by theirs.
 */
public final class PowersCompat {
	private static boolean looked;
	private static @Nullable AttachmentType<Identifier> power;
	/** Powers' {@code XenoBands.WEARING}: whether they wear a Xeno-Band, whose power is then the one in use. */
	private static @Nullable AttachmentType<Boolean> bandWorn;
	/** (0.7.184) Powers' {@code Affinity.passDown(ServerPlayer)}. */
	private static java.lang.invoke.@Nullable MethodHandle passDown;
	/** (0.7.140) Powers' {@code Fate.isCorrupted(Player)}. */
	private static java.lang.invoke.@Nullable MethodHandle corrupted;

	/** (0.7.169) Powers' still red blood fleck (or null before it's looked up, or without Powers). */
	private static @Nullable ParticleOptions bloodFleck;
	private static boolean lookedForBlood;
	private static java.lang.invoke.@Nullable MethodHandle bloodFleckOf;

	/** (0.7.184) Powers' {@code Dismember.beheadPinned(LivingEntity, LivingEntity, Vec3, float)}. */
	private static java.lang.invoke.@Nullable MethodHandle beheadPinned;
	private static boolean lookedForDismember;

	/** Powers' {@code BlackShell.dark()}: how much of the sky the black has shut, where the camera is (0 to 1). */
	private static java.lang.invoke.@Nullable MethodHandle shell;
	private static boolean lookedForShell;

	private PowersCompat() {
	}

	/** (Client) How much of the sky Powers' black shell has shut over the camera (0 to 1); none without Powers. */
	public static float shell() {
		if (!lookedForShell) {
			lookedForShell = true;
			try {
				shell = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.web.BlackShell"), "dark",
					java.lang.invoke.MethodType.methodType(float.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				shell = null;
			}
		}
		if (shell == null) {
			return 0.0F;
		}
		try {
			return (float) shell.invokeExact();
		} catch (Throwable e) {
			shell = null;
			return 0.0F;
		}
	}

	/** How much wider a ship's hull is looked for on the server, which has her a little ahead of where your game sees her. */
	static final double SHIP_WALL_SLACK = 1.0;

	/**
	 * (Andy, 2026-12-12: climb a ship's side while she's under sail) Tells Powers' freerunning about ships' hulls
	 * ({@code FreerunWalls.elsewhere}): a ship under sail isn't blocks in the world, so without this a cling or wall
	 * slide never sees her side. Nothing without Powers.
	 */
	public static void shipWalls() {
		try {
			java.lang.reflect.Field field = Class.forName("com.jaymospowers.freerun.FreerunWalls").getField("elsewhere");
			java.util.function.BiFunction<net.minecraft.world.entity.Entity, net.minecraft.world.phys.AABB,
				java.util.List<net.minecraft.world.phys.shapes.VoxelShape>> walls = (entity, area) -> com.jaymoskingdoms.sailing.Ships.collisions(entity,
					entity.level().isClientSide() ? area : area.inflate(SHIP_WALL_SLACK, 0.0, SHIP_WALL_SLACK), java.util.List.of());
			field.set(null, walls);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			// (no Powers, or an older one without it)
		}
		try {
			// (Andy, 2026-12-12: "can you make this possible?", the ledge hang on a ship's rail under sail) carries the
			// hang and the climb along with her: points on her when it's taken, to where they are as she sails on
			java.lang.reflect.Field field = Class.forName("com.jaymospowers.freerun.FreerunWalls").getField("carrier");
			java.util.function.BiFunction<net.minecraft.world.entity.Entity, net.minecraft.world.phys.Vec3,
				java.util.function.UnaryOperator<net.minecraft.world.phys.Vec3>> carrier = PowersCompat::carrierAt;
			field.set(null, carrier);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			// (no Powers, or an older one without it)
		}
		try {
			// (2026-12-23) Andy: "no mention of player names. only ever the custom": an unmasking in Powers names the character
			java.lang.reflect.Field field = Class.forName("com.jaymospowers.core.Names").getField("trueName");
			java.util.function.Function<net.minecraft.world.entity.player.Player, net.minecraft.network.chat.Component> real =
				p -> p instanceof net.minecraft.server.level.ServerPlayer sp ? Identities.trueName(sp) : p.getDisplayName();
			field.set(null, real);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			// (no Powers, or an older one without it)
		}
		try {
			// the last shot hidden on a prisoner breaks a camp's shackle or a cell's lock
			@SuppressWarnings("unchecked")
			java.util.List<java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, net.minecraft.core.BlockPos>> locks =
				(java.util.List<java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, net.minecraft.core.BlockPos>>) Class
					.forName("com.jaymospowers.gear.LastShot").getField("LOCKS").get(null);
			locks.add(StoryHard::shotLoose);
			locks.add(com.jaymoskingdoms.spared.SparedPrison::shot);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			// (no Powers, or an older one without it)
		}
		try {
			// ...and a dead player's body in Kitchen is "Zalo's corpse", never the account name's
			java.lang.reflect.Field field = Class.forName("com.jaymoskitchen.corpse.PlayerCorpses").getField("names");
			java.util.function.Function<net.minecraft.server.level.ServerPlayer, String> real = sp -> Identities.trueName(sp).getString();
			field.set(null, real);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			// (no Kitchen, or an older one without it)
		}
	}

	/** How often a soldier with a blade digs it into the ground against a push. */
	static final float SOLDIER_BRACE = 0.2F;
	/** How often a knight (or better) does. */
	static final float KNIGHT_BRACE = 0.35F;

	/**
	 * (Dege, 2026-12-17: the ground stab for players, and Reason's skilled fighters with a blade, now and then) a realm's
	 * soldiers dig their blade in against a push now and then, its knights more often. Powers' ground stab asks this as
	 * a push lands on one on its feet with a blade in hand (Kitchen's copy when Powers isn't there).
	 */
	public static void groundStabbers() {
		java.util.function.BiPredicate<net.minecraft.world.entity.LivingEntity, net.minecraft.world.entity.Entity> bracer =
			(body, by) -> Quips.guard(body) && body.getRandom().nextFloat() < (Quips.knight(body) ? KNIGHT_BRACE : SOLDIER_BRACE);
		for (String name : new String[] {"com.jaymospowers.combat.GroundStab", "com.jaymoskitchen.pw.combat.GroundStab"}) {
			try {
				Class.forName(name).getMethod("addBracer", java.util.function.BiPredicate.class).invoke(null, bracer);
			} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
				// (no such mod, or an older one without it)
			}
		}
	}

	/** The ship whose side is at {@code at} (as she lies now), as a mover of points on her to where she's since taken them; or null. */
	private static java.util.function.@Nullable UnaryOperator<net.minecraft.world.phys.Vec3> carrierAt(net.minecraft.world.entity.Entity entity,
		net.minecraft.world.phys.Vec3 at) {
		for (com.jaymoskingdoms.sailing.Ship ship : com.jaymoskingdoms.sailing.Ships.in(entity.level())) {
			if (ship.hull() == null || ship.isRemoved() || !ship.getBoundingBox().inflate(1.5).contains(at)) {
				continue;
			}
			net.minecraft.world.phys.Vec3 from = ship.position();
			float yaw = ship.getYRot();
			return point -> {
				if (ship.isRemoved()) {
					return point;
				}
				net.minecraft.world.phys.Vec3 local = com.jaymoskingdoms.sailing.Ship.toLocal(point.x, point.y, point.z, from, yaw);
				return com.jaymoskingdoms.sailing.Ship.toWorld(local.x, local.y, local.z, ship.position(), ship.getYRot());
			};
		}
		return null;
	}

	/** Powers' {@code SeedServer.curtain(ServerLevel, BlockPos, BlockState, boolean)}, looked up once (null without Powers). */
	private static java.lang.invoke.@Nullable MethodHandle curtain;
	private static boolean lookedForCurtain;

	/** A secret hatch parting like a curtain as it opens, or flowing shut (drawn by Powers; nothing without it). */
	public static void curtain(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos,
		net.minecraft.world.level.block.state.BlockState state, boolean opening) {
		if (!lookedForCurtain) {
			lookedForCurtain = true;
			try {
				Class<?> c = Class.forName("com.jaymospowers.power.nanite.seed.SeedServer");
				curtain = java.lang.invoke.MethodHandles.publicLookup().findStatic(c, "curtain", java.lang.invoke.MethodType.methodType(void.class,
					net.minecraft.server.level.ServerLevel.class, net.minecraft.core.BlockPos.class, net.minecraft.world.level.block.state.BlockState.class,
					boolean.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				curtain = null;
			}
		}
		if (curtain != null) {
			try {
				curtain.invoke(level, pos, state, opening);
			} catch (Throwable t) {
				// (a look only)
			}
		}
	}

	/** Powers' {@code Trackers.quarry(LivingEntity, Player, long)}, looked up once (null without Powers). */
	private static java.lang.invoke.@Nullable MethodHandle quarry;
	private static boolean lookedForQuarry;

	/**
	 * Marks {@code target} as {@code hunter}'s quarry for {@code ticks}: with Powers it shows through walls with an amber
	 * outline on the hunter's screen alone (its tracker outline); false without Powers, and the caller makes it glow as before.
	 */
	public static boolean quarry(LivingEntity target, net.minecraft.world.entity.player.Player hunter, long ticks) {
		if (!lookedForQuarry) {
			lookedForQuarry = true;
			try {
				Class<?> c = Class.forName("com.jaymospowers.power.nanite.gadget.Trackers");
				quarry = java.lang.invoke.MethodHandles.publicLookup().findStatic(c, "quarry", java.lang.invoke.MethodType.methodType(void.class,
					LivingEntity.class, net.minecraft.world.entity.player.Player.class, long.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				quarry = null;
			}
		}
		if (quarry == null) {
			return false;
		}
		try {
			quarry.invoke(target, hunter, ticks);
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	/** Powers' {@code NpcClimb.climbing(Mob)}, looked up once (null without Powers). */
	private static java.lang.invoke.@Nullable MethodHandle npcClimbing;
	private static boolean lookedForClimbing;
	private static java.lang.invoke.@Nullable MethodHandle npcSheathed, combatFighting;
	private static boolean lookedForStance;

	private static java.lang.invoke.@Nullable MethodHandle fireGas;
	private static java.lang.invoke.@Nullable MethodHandle anyGas;
	private static boolean lookedForFireGas;

	/**
	 * How thick Jaymo's Powers' fire smoke (the room-filling gas a fire under a roof feeds, nobody's) is in the block at
	 * {@code pos}; 0 without Powers.
	 */
	public static float fireGas(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
		if (!anyFireGas(level)) {
			return 0.0F;
		}
		try {
			return (float)fireGas.invokeExact(level, pos);
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	/** Whether Jaymo's Powers has any smoke at all in {@code level} (cheap); false without Powers. */
	public static boolean anyFireGas(net.minecraft.world.level.Level level) {
		if (!lookedForFireGas) {
			lookedForFireGas = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> type = Class.forName("com.jaymospowers.power.smoke.SmokeFromFire");
					fireGas = java.lang.invoke.MethodHandles.publicLookup().findStatic(type, "fireDensity",
						java.lang.invoke.MethodType.methodType(float.class, net.minecraft.world.level.Level.class, net.minecraft.core.BlockPos.class));
					anyGas = java.lang.invoke.MethodHandles.publicLookup().findStatic(type, "any",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.level.Level.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers' fire smoke isn't there (older Powers?)", e);
				}
			}
		}
		if (fireGas == null || anyGas == null) {
			return false;
		}
		try {
			return (boolean)anyGas.invokeExact(level);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle worldGone;
	private static boolean lookedForWorldGone;

	/** Whether another world has fallen on the far world {@code key} ("moon", "rustfall", ...) and destroyed it; false without Powers. */
	public static boolean worldGone(net.minecraft.server.MinecraftServer server, String key) {
		if (!lookedForWorldGone) {
			lookedForWorldGone = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					worldGone = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.incursion.LostWorlds"), "gone",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.MinecraftServer.class, String.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers' lost worlds aren't there (older Powers?)", e);
				}
			}
		}
		if (worldGone == null) {
			return false;
		}
		try {
			return (boolean)worldGone.invokeExact(server, key);
		} catch (Throwable e) {
			return false;
		}
	}

	/** A patron's hunt, stamp or defeat, or a temple offering; {@code ended} once Powers' last incursion is over and no world falls for any of them. */
	public static String patronOffering(net.minecraft.server.MinecraftServer server, String cause) {
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				return (String) Class.forName("com.jaymospowers.power.zfighter.incursion.Comings")
					.getMethod("offering", net.minecraft.server.MinecraftServer.class, String.class).invoke(null, server, cause);
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Could not call a falling world from a temple", e);
			}
		}
		return "unavailable";
	}

	private static java.lang.invoke.@Nullable MethodHandle worldFalling;
	private static boolean lookedForWorldFalling;

	/** Whether another world is falling on one of ours just now; false without Powers. */
	public static boolean worldFalling(net.minecraft.server.MinecraftServer server) {
		if (!lookedForWorldFalling) {
			lookedForWorldFalling = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					worldFalling = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.incursion.Incursion"), "falling",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.MinecraftServer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers' falling worlds aren't there (older Powers?)", e);
				}
			}
		}
		if (worldFalling == null) {
			return false;
		}
		try {
			return (boolean)worldFalling.invokeExact(server);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle skyWord, skyHand, skyActed, skyLook;
	private static boolean lookedForSky;

	private static void lookForSky() {
		if (lookedForSky) {
			return;
		}
		lookedForSky = true;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> aftermath = Class.forName("com.jaymospowers.power.zfighter.incursion.Aftermath");
				skyWord = java.lang.invoke.MethodHandles.publicLookup().findStatic(aftermath, "word",
					java.lang.invoke.MethodType.methodType(int[].class, net.minecraft.server.MinecraftServer.class));
				skyHand = java.lang.invoke.MethodHandles.publicLookup().findStatic(aftermath, "hand",
					java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.MinecraftServer.class, java.util.UUID.class));
				skyActed = java.lang.invoke.MethodHandles.publicLookup().findStatic(aftermath, "acted",
					java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.MinecraftServer.class));
				try {
					skyLook = java.lang.invoke.MethodHandles.publicLookup().findStatic(aftermath, "skyLook",
						java.lang.invoke.MethodType.methodType(double[].class, net.minecraft.server.MinecraftServer.class));
				} catch (ReflectiveOperationException | LinkageError ignored) {
					// (older Powers without skyLook)
				}
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Powers' word of the sky isn't there (older Powers?)", e);
			}
		}
	}

	/** How the sky stands, as Powers' {@code incursion.Aftermath#word} gives it (the falling world, the lost ones, the last ending); null without Powers. */
	public static int @Nullable [] skyWord(net.minecraft.server.MinecraftServer server) {
		lookForSky();
		if (skyWord == null) {
			return null;
		}
		try {
			return (int[])skyWord.invokeExact(server);
		} catch (Throwable e) {
			return null;
		}
	}

	/** Whether {@code player} had a hand in how the last falling world ended; false without Powers. */
	public static boolean skyHand(net.minecraft.server.MinecraftServer server, java.util.UUID player) {
		lookForSky();
		if (skyHand == null) {
			return false;
		}
		try {
			return (boolean)skyHand.invokeExact(server, player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether any player has acted on the world falling on the Overworld; false without Powers. */
	public static boolean skyActed(net.minecraft.server.MinecraftServer server) {
		lookForSky();
		if (skyActed == null) {
			return false;
		}
		try {
			return (boolean)skyActed.invokeExact(server);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Unit vector {x, y, z} toward the world falling on the Overworld in its sky; null if none falls on it or without Powers. */
	public static double @Nullable [] skyLook(net.minecraft.server.MinecraftServer server) {
		lookForSky();
		if (skyLook == null) {
			return null;
		}
		try {
			return (double[])skyLook.invokeExact(server);
		} catch (Throwable e) {
			return null;
		}
	}

	private static java.lang.reflect.@Nullable Method seaClimbs, seaDraws;
	private static boolean lookedForSea;

	private static void lookForSea() {
		if (lookedForSea) {
			return;
		}
		lookedForSea = true;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> sea = Class.forName("com.jaymospowers.water.SeaTides");
				seaClimbs = sea.getMethod("climb", net.minecraft.server.MinecraftServer.class, int.class);
				seaDraws = sea.getMethod("drawBack", net.minecraft.server.level.ServerLevel.class, int.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Powers' sea doesn't answer a falling world (older Powers?)", e);
			}
		}
	}

	/** How far up the shore high water comes {@code days} from now for the world falling on the Overworld (eighths of a block, Powers' {@code SeaTides#climb}); 0 with none, or without Powers. */
	public static int seaClimb(net.minecraft.server.MinecraftServer server, int days) {
		lookForSea();
		try {
			return seaClimbs == null ? 0 : (int)seaClimbs.invoke(null, server, days);
		} catch (ReflectiveOperationException e) {
			return 0;
		}
	}

	/** Under a falling world: the sea draws back from the shore for so long (ticks), then comes in again. */
	public static void seaDraws(net.minecraft.server.level.ServerLevel level, int ticks) {
		lookForSea();
		try {
			if (seaDraws != null) {
				seaDraws.invoke(null, level, ticks);
			}
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.debug("The sea didn't draw back: {}", e.toString());
		}
	}

	private static java.lang.reflect.@Nullable Method rulerHelpMethod, rulerBreaksMethod;
	private static boolean lookedForRulerSky;

	private static void lookForRulerSky() {
		if (lookedForRulerSky) {
			return;
		}
		lookedForRulerSky = true;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				rulerHelpMethod = Class.forName("com.jaymospowers.power.zfighter.incursion.Blows")
					.getMethod("rulerHelp", net.minecraft.server.MinecraftServer.class, boolean.class, float.class);
				rulerBreaksMethod = Class.forName("com.jaymospowers.power.zfighter.incursion.Endings")
					.getMethod("rulerBreaks", net.minecraft.server.MinecraftServer.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Powers' ruler incursion hooks aren't there (older Powers?)", e);
			}
		}
	}

	/** The realms' people lend weight to pushing or cracking the world falling on the Overworld; false without Powers. */
	public static boolean rulerHelp(net.minecraft.server.MinecraftServer server, boolean breakIt, float weight) {
		lookForRulerSky();
		try {
			return rulerHelpMethod != null && Boolean.TRUE.equals(rulerHelpMethod.invoke(null, server, breakIt, weight));
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	/** A hard ruler breaks the living world falling on the Overworld, with no player paying karma; false without Powers. */
	public static boolean rulerBreaks(net.minecraft.server.MinecraftServer server) {
		lookForRulerSky();
		try {
			return rulerBreaksMethod != null && Boolean.TRUE.equals(rulerBreaksMethod.invoke(null, server));
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method skyDouble, skyDoubleTold;
	private static boolean lookedForDoubles;

	private static void lookForDoubles() {
		if (lookedForDoubles) {
			return;
		}
		lookedForDoubles = true;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> parley = Class.forName("com.jaymospowers.power.zfighter.incursion.Parley");
				skyDouble = parley.getMethod("fate", net.minecraft.server.MinecraftServer.class, java.util.UUID.class, java.util.UUID.class);
				skyDoubleTold = parley.getMethod("told", net.minecraft.server.MinecraftServer.class, java.util.UUID.class, java.util.UUID.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Powers' falling worlds have nobody's other on them (older Powers?)", e);
			}
		}
	}

	/** What {@code player} could tell {@code villager} of the other one of them, met on a falling world (Powers' {@code incursion.Parley#fate}); empty for nothing. */
	public static String skyDouble(net.minecraft.server.MinecraftServer server, java.util.UUID villager, java.util.UUID player) {
		lookForDoubles();
		try {
			return skyDouble != null && skyDouble.invoke(null, server, villager, player) instanceof String fate ? fate : "";
		} catch (ReflectiveOperationException e) {
			return "";
		}
	}

	/** {@code player} has told {@code villager} of it. */
	public static void skyDoubleTold(net.minecraft.server.MinecraftServer server, java.util.UUID villager, java.util.UUID player) {
		lookForDoubles();
		try {
			if (skyDoubleTold != null) {
				skyDoubleTold.invoke(null, server, villager, player);
			}
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't have it that they were told", e);
		}
	}

	/** The world that struck the Overworld has had its three days: Powers' {@code pangaea.Pangaea#fall} joins the lands. False without Powers, or if they have joined before. */
	public static boolean landsJoin(net.minecraft.server.MinecraftServer server) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return false;
		}
		try {
			return (boolean)Class.forName("com.jaymospowers.power.zfighter.pangaea.Pangaea").getMethod("fall", net.minecraft.server.MinecraftServer.class).invoke(null, server);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("The lands couldn't be joined (older Powers?)", e);
			return false;
		}
	}

	/** Where the Overworld's great gun stands while a world is falling on it, and how near that is (0-1): x, y, z, near; null without one. */
	static double @Nullable [] gunHour(net.minecraft.server.MinecraftServer server) {
		return starGun("hour", new Class<?>[] {net.minecraft.server.MinecraftServer.class}, server) instanceof double[] hour ? hour : null;
	}

	/** The great gun's one great shot, laid to {@code by}. */
	static void gunGreat(net.minecraft.server.MinecraftServer server, net.minecraft.server.level.@Nullable ServerPlayer by) {
		starGun("great", new Class<?>[] {net.minecraft.server.MinecraftServer.class, net.minecraft.server.level.ServerPlayer.class}, server, by);
	}

	/** One of the two who work the great gun is dead. */
	static void gunSlowed(net.minecraft.server.MinecraftServer server) {
		starGun("slowed", new Class<?>[] {net.minecraft.server.MinecraftServer.class}, server);
	}

	private static boolean noStarGun;

	/** Asks Powers' {@code incursion.StarGun}; null without Powers. */
	private static @Nullable Object starGun(String method, Class<?>[] types, @Nullable Object... with) {
		if (noStarGun || !FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		try {
			return Class.forName("com.jaymospowers.power.zfighter.incursion.StarGun").getMethod(method, types).invoke(null, with);
		} catch (ReflectiveOperationException | LinkageError e) {
			noStarGun = true;
			JaymosKingdoms.LOGGER.warn("The great gun couldn't be asked ({}; older Powers?)", method, e);
			return null;
		}
	}

	/** Asks Powers' {@code incursion.Orchestrator}; {@code none} without Powers. */
	private static @Nullable Object orchestrator(String method, Class<?> type, Object with, @Nullable Object none) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return none;
		}
		try {
			return Class.forName("com.jaymospowers.power.zfighter.incursion.Orchestrator").getMethod(method, type).invoke(null, with);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("The Gatekeeper couldn't ask Powers ({}; older Powers?)", method, e);
			return none;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle ringFallen;
	private static boolean lookedForRings;

	/**
	 * One who may have had a ring of power has fallen at {@code at} by a player's hand: a patron's champion ({@link Patron#key}), a barrow's lord
	 * ({@code "barrow"}) or the great necromancer, for good ({@code "necromancer"}). Powers' {@code baubles.rings.PowerRings} says whether one is
	 * left there; false without Powers.
	 */
	public static boolean ringFalls(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, String who) {
		if (!lookedForRings) {
			lookedForRings = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					ringFallen = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.baubles.rings.PowerRings"), "fallen",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerLevel.class, net.minecraft.world.phys.Vec3.class, String.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers' rings of power aren't there (older Powers?)", e);
				}
			}
		}
		if (ringFallen == null) {
			return false;
		}
		try {
			return (boolean)ringFallen.invokeExact(level, at, who);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers couldn't leave a ring of power ({})", who, e);
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle wreathWorn;
	private static Object @Nullable [] wreaths;
	private static boolean lookedForWreaths;

	/** Whether {@code player} wears a sigil wreath that works for them (Powers' {@code wreaths.SigilWreaths}); false without Powers. */
	public static boolean wearsWreath(net.minecraft.world.entity.player.Player player) {
		if (!lookedForWreaths) {
			lookedForWreaths = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> wreath = Class.forName("com.jaymospowers.wreaths.SigilWreath");
					wreathWorn = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.wreaths.SigilWreaths"), "worn",
						java.lang.invoke.MethodType.methodType(net.minecraft.world.item.ItemStack.class, net.minecraft.world.entity.player.Player.class, wreath));
					wreaths = wreath.getEnumConstants();
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers' sigil wreaths aren't there (older Powers?)", e);
				}
			}
		}
		if (wreathWorn == null || wreaths == null) {
			return false;
		}
		try {
			for (Object wreath : wreaths) {
				if (!((net.minecraft.world.item.ItemStack)wreathWorn.invoke(player, wreath)).isEmpty()) {
					return true;
				}
			}
		} catch (Throwable e) {
			return false;
		}
		return false;
	}

	private static java.lang.invoke.@Nullable MethodHandle wreathDrained;
	private static boolean lookedForWreathDrain;

	/** Takes {@code amount} (of a wreath's 1000) out of every sigil wreath {@code player} wears, seen going to {@code to}; how much there was to take (0 without Powers). */
	public static int drainWreaths(net.minecraft.server.level.ServerPlayer player, int amount, net.minecraft.world.phys.Vec3 to) {
		if (!lookedForWreathDrain) {
			lookedForWreathDrain = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					wreathDrained = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.wreaths.SigilWreaths"), "drained",
						java.lang.invoke.MethodType.methodType(int.class, net.minecraft.server.level.ServerPlayer.class, int.class, net.minecraft.world.phys.Vec3.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers' sigil wreaths can't be drained (older Powers?)", e);
				}
			}
		}
		if (wreathDrained == null) {
			return 0;
		}
		try {
			return (int)wreathDrained.invokeExact(player, amount, to);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Powers' {@code wreaths.WreathKeepers}, by method, looked up once each (empty: it isn't there). */
	private static final java.util.Map<String, java.util.Optional<java.lang.reflect.Method>> WREATH_KEEPERS = new java.util.HashMap<>();

	private static @Nullable Object wreathKeepers(String name, @Nullable Object none, Object... with) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return none;
		}
		java.lang.reflect.Method method = WREATH_KEEPERS.computeIfAbsent(name, n -> {
			try {
				return java.util.Arrays.stream(Class.forName("com.jaymospowers.wreaths.WreathKeepers").getMethods()).filter(m -> m.getName().equals(n)).findFirst();
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Powers' wreath keepers aren't there (older Powers?)", e);
				return java.util.Optional.empty();
			}
		}).orElse(null);
		if (method == null) {
			return none;
		}
		try {
			return method.invoke(null, with);
		} catch (ReflectiveOperationException | IllegalArgumentException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers' wreath keepers wouldn't answer ({})", name, e);
			return none;
		}
	}

	/** One of Powers' sigil wreaths by its name there ("AVARICE"), or null. */
	private static @Nullable Object sigilWreath(String wreath) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		try {
			return Class.forName("com.jaymospowers.wreaths.SigilWreath").getField(wreath).get(null);
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	/** Whether whoever has {@code wreath} to begin with still has it (Powers' {@code WreathKeepers#has}); false without Powers. */
	public static boolean wreathKept(net.minecraft.server.MinecraftServer server, String wreath) {
		Object which = sigilWreath(wreath);
		return which != null && Boolean.TRUE.equals(wreathKeepers("has", false, server, which));
	}

	/** {@code mob} puts on {@code wreath}, theirs to begin with. */
	public static void wreathOn(net.minecraft.world.entity.PathfinderMob mob, String wreath) {
		Object which = sigilWreath(wreath);
		if (which != null) {
			wreathKeepers("wear", null, mob, which);
		}
	}

	/** {@code mob}, a villain with a wreath on, is fighting {@code foe}. */
	public static void wreathAgainst(net.minecraft.world.entity.PathfinderMob mob, LivingEntity foe) {
		wreathKeepers("against", null, mob, foe);
	}

	/** Asks Powers' {@code wreaths.SigilWreaths} something of the black wreath, Ashen Eclipse; {@code none} without Powers. */
	private static @Nullable Object eclipse(String method, net.minecraft.server.MinecraftServer server, @Nullable Object none) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return none;
		}
		try {
			Class<?> wreath = Class.forName("com.jaymospowers.wreaths.SigilWreath");
			return Class.forName("com.jaymospowers.wreaths.SigilWreaths").getMethod(method, net.minecraft.server.MinecraftServer.class, wreath)
				.invoke(null, server, wreath.getField("ECLIPSE").get(null));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("The Gatekeeper couldn't ask after his wreath ({}; older Powers?)", method, e);
			return none;
		}
	}

	/** Whether nobody has Ashen Eclipse, so the one the Gatekeeper wears is the one there is. */
	public static boolean eclipseFree(net.minecraft.server.MinecraftServer server) {
		return (boolean)eclipse("available", server, false);
	}

	/** The one Ashen Eclipse, out in the world from now on; empty if it already was, or without Powers. */
	public static net.minecraft.world.item.ItemStack eclipseWon(net.minecraft.server.MinecraftServer server) {
		return (net.minecraft.world.item.ItemStack)eclipse("bring", server, net.minecraft.world.item.ItemStack.EMPTY);
	}

	/** Ashen Eclipse to look at, and no more (empty without Powers). */
	public static net.minecraft.world.item.ItemStack eclipseLook() {
		return net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "ashen_eclipse"))
			.map(net.minecraft.world.item.ItemStack::new).orElse(net.minecraft.world.item.ItemStack.EMPTY);
	}

	/** Shows the Long Dark over {@code radius} blocks round {@code at} for {@code ticks} (Powers' {@code SigilWreaths#darkens}); false without Powers. */
	public static boolean eclipseDarkens(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, double radius, int ticks) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return false;
		}
		try {
			Class.forName("com.jaymospowers.wreaths.SigilWreaths").getMethod("darkens", net.minecraft.server.level.ServerLevel.class, net.minecraft.world.phys.Vec3.class,
				double.class, int.class).invoke(null, level, at, radius, ticks);
			return true;
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("The Gatekeeper couldn't call the Long Dark (older Powers?)", e);
			return false;
		}
	}

	/** What of the Gatekeeper's incursions stands: 0 there never was one, 1 a world lost, 2 the lands joined, 3 it's past. */
	public static int incursionsWrong(net.minecraft.server.MinecraftServer server) {
		return (int)orchestrator("known", net.minecraft.server.MinecraftServer.class, server, 0);
	}

	/** Whether the Gatekeeper's been killed for good. */
	public static boolean orchestratorGone(net.minecraft.server.MinecraftServer server) {
		return (boolean)orchestrator("gone", net.minecraft.server.MinecraftServer.class, server, false);
	}

	/** {@code by} killed him for good. */
	public static void orchestratorSlain(net.minecraft.server.level.ServerPlayer by) {
		orchestrator("slain", net.minecraft.server.level.ServerPlayer.class, by, null);
	}

	/** {@code by} has beaten the Gatekeeper in earnest: his finish is theirs at Powers' Rig Forge ({@code rig.RigFinish}). */
	public static void gatekeeperBeaten(net.minecraft.server.level.ServerPlayer by) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class.forName("com.jaymospowers.rig.RigFinish").getMethod("beatGatekeeper", net.minecraft.server.level.ServerPlayer.class).invoke(null, by);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't give the Gatekeeper's Rig finish (older Powers?)", e);
		}
	}

	/** Whether it's undone; if not, whose yes it still waits for. */
	public record Asked(boolean done, net.minecraft.network.chat.@Nullable Component waits) {
	}

	/** {@code player} has him undo it. */
	public static Asked incursionsFree(net.minecraft.server.level.ServerPlayer player) {
		Object waits = orchestrator("frees", net.minecraft.server.level.ServerPlayer.class, player, Boolean.FALSE);
		return new Asked(waits == null, waits instanceof net.minecraft.network.chat.Component who ? who : null);
	}

	private static java.lang.invoke.@Nullable MethodHandle naniteSealed;
	private static boolean lookedForNaniteSealed;

	/** Whether {@code entity} wears a sealed nanite suit with air left (keeps fire smoke out and drains the store). */
	public static boolean naniteSealed(net.minecraft.world.entity.LivingEntity entity) {
		if (!lookedForNaniteSealed) {
			lookedForNaniteSealed = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> type = Class.forName("com.jaymospowers.power.nanite.server.SuitSeal");
					naniteSealed = java.lang.invoke.MethodHandles.publicLookup().findStatic(type, "protectSmoke",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers' nanite suit seal isn't there (older Powers?)", e);
				}
			}
		}
		if (naniteSealed == null) {
			return false;
		}
		try {
			return (boolean)naniteSealed.invokeExact(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * Whether {@code mob} is partway up a wall just now (Jaymo's Powers' {@code NpcClimb}: the pull-up, the jump and catch, the
	 * climb up a wall's face), going straight up with its path waiting; false without Powers.
	 */
	public static boolean climbing(net.minecraft.world.entity.Mob mob) {
		if (!lookedForClimbing) {
			lookedForClimbing = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					npcClimbing = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.freerun.moves.NpcClimb"),
						"climbing", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Mob.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers' NPC climbing isn't there (older Powers?)", e);
				}
			}
		}
		if (npcClimbing == null) {
			return false;
		}
		try {
			return (boolean)npcClimbing.invokeExact(mob);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * Whether {@code body}'s weapon is holstered on its body right now (Powers' {@code NpcHolster.sheathed}). False without Powers.
	 */
	public static boolean sheathed(LivingEntity body) {
		stanceLookup();
		if (npcSheathed == null) {
			return false;
		}
		try {
			return (boolean)npcSheathed.invokeExact(body);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code ArmedHumanoids.nearby(Mob)} and {@code striking(Mob)}, looked up once (null without Powers). */
	private static java.lang.invoke.@Nullable MethodHandle armedNearby, armedStriking;
	private static boolean lookedForArmed;

	private static void armedLookup() {
		if (lookedForArmed) {
			return;
		}
		lookedForArmed = true;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> armed = Class.forName("com.jaymospowers.fight.ArmedHumanoids");
				var type = java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Mob.class);
				armedNearby = java.lang.invoke.MethodHandles.publicLookup().findStatic(armed, "nearby", type);
				armedStriking = java.lang.invoke.MethodHandles.publicLookup().findStatic(armed, "striking", type);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no armed mobs", e);
			}
		}
	}

	/** Whether {@code mob} fights with Powers' weapon strokes just now. False without Powers, or with its switch off. */
	public static boolean armedFighter(net.minecraft.world.entity.Mob mob) {
		if (BetterCombatBridge.nearby(mob)) {
			return true;
		}
		armedLookup();
		try {
			return armedNearby != null && (boolean)armedNearby.invokeExact(mob);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether {@code mob} has one of Powers' weapon strokes under way. */
	public static boolean striking(net.minecraft.world.entity.Mob mob) {
		armedLookup();
		try {
			return armedStriking != null && (boolean)armedStriking.invokeExact(mob);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code NpcHolster.standDown(Mob)}, looked up once (null without Powers). */
	private static java.lang.invoke.@Nullable MethodHandle npcStandDown;
	private static boolean lookedForStandDown;
	/** {@link #standDown}'s answers (Powers' {@code NpcHolster.NOTHING_DRAWN}, {@code PUT_AWAY}, {@code KEPT_DRAWN}). */
	public static final int NOTHING_DRAWN = 0, PUT_AWAY = 1, KEPT_DRAWN = 2;

	/**
	 * {@code mob} is about to take someone's hand: a weapon out after a fight now over is put away ({@link #PUT_AWAY}), one
	 * it still has someone to fight with is kept drawn ({@link #KEPT_DRAWN}), or it had none out ({@link #NOTHING_DRAWN},
	 * and always without Powers). Powers' {@code NpcHolster.standDown}.
	 */
	public static int standDown(net.minecraft.world.entity.Mob mob) {
		if (!lookedForStandDown) {
			lookedForStandDown = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					npcStandDown = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.armory.NpcHolster"), "standDown",
						java.lang.invoke.MethodType.methodType(int.class, net.minecraft.world.entity.Mob.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no NpcHolster.standDown", e);
				}
			}
		}
		if (npcStandDown == null) {
			return NOTHING_DRAWN;
		}
		try {
			return (int)npcStandDown.invokeExact(mob);
		} catch (Throwable e) {
			return NOTHING_DRAWN;
		}
	}

	/**
	 * Whether {@code body} is actively in a fighting stance (Powers' {@code CombatStance.fighting}). False without Powers.
	 */
	public static boolean fightingStance(LivingEntity body) {
		stanceLookup();
		if (combatFighting == null) {
			return false;
		}
		try {
			return (boolean)combatFighting.invokeExact(body);
		} catch (Throwable e) {
			return false;
		}
	}

	private static void stanceLookup() {
		if (lookedForStance) {
			return;
		}
		lookedForStance = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		var lookup = java.lang.invoke.MethodHandles.publicLookup();
		var sig = java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class);
		try {
			npcSheathed = lookup.findStatic(Class.forName("com.jaymospowers.armory.NpcHolster"), "sheathed", sig);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no NpcHolster.sheathed", e);
		}
		try {
			combatFighting = lookup.findStatic(Class.forName("com.jaymospowers.fight.FightMode"), "fighting", sig);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no FightMode.fighting", e);
		}
	}

	// ---- standing down (HolsterCalm) ----
	private static boolean lookedForStoodDown;
	private static java.lang.invoke.@Nullable MethodHandle standDownSince, standDownHolstered, standDownMayCalm, standDownCalmed;

	/** When (game time) {@code player} stood down (Powers' {@code StandDown}: holstered or combat mode put off by hand), or -1. */
	public static long standDownSince(net.minecraft.world.entity.player.Player player) {
		standDownLookup();
		if (standDownSince == null) {
			return -1L;
		}
		try {
			return (long)standDownSince.invokeExact(player);
		} catch (Throwable e) {
			return -1L;
		}
	}

	/** Whether {@code player} is stood down just now (Powers' {@code StandDown.holstered}). False without Powers. */
	public static boolean standingDown(net.minecraft.world.entity.player.Player player) {
		standDownLookup();
		if (standDownHolstered == null) {
			return false;
		}
		try {
			return (boolean)standDownHolstered.invokeExact(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether {@code who} takes {@code player}'s standing down (not betrayed lately; no shield they know for a weapon). True without Powers. */
	public static boolean mayCalm(LivingEntity who, net.minecraft.world.entity.player.Player player) {
		standDownLookup();
		if (standDownMayCalm == null) {
			return true;
		}
		try {
			return (boolean)standDownMayCalm.invokeExact(who, player);
		} catch (Throwable e) {
			return true;
		}
	}

	/** {@code who} was calmed by {@code player} standing down: a blow on them soon after is treachery (Powers' {@code StandDown}). */
	public static void calmedBy(LivingEntity who, net.minecraft.world.entity.player.Player player) {
		standDownLookup();
		if (standDownCalmed == null) {
			return;
		}
		try {
			standDownCalmed.invokeExact(who, player);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("StandDown.calmed failed", e);
		}
	}

	private static void standDownLookup() {
		if (lookedForStoodDown) {
			return;
		}
		lookedForStoodDown = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		var lookup = java.lang.invoke.MethodHandles.publicLookup();
		Class<?> player = net.minecraft.world.entity.player.Player.class;
		try {
			Class<?> c = Class.forName("com.jaymospowers.fight.StandDown");
			standDownSince = lookup.findStatic(c, "since", java.lang.invoke.MethodType.methodType(long.class, player));
			standDownHolstered = lookup.findStatic(c, "holstered", java.lang.invoke.MethodType.methodType(boolean.class, player));
			standDownMayCalm = lookup.findStatic(c, "mayCalm", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, player));
			standDownCalmed = lookup.findStatic(c, "calmed", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, player));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no StandDown", e);
		}
	}

	/** Tells Powers' {@code StandDown} that a Combat Arts bleed's tick is no blow anyone struck just now. Nothing without that Powers. */
	@SuppressWarnings("unchecked")
	static void bleedsAreNoBlows() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.jaymospowers.fight.StandDown");
			((java.util.List<java.util.function.BooleanSupplier>)c.getField("NO_BLOW").get(null))
				.add(com.jaymoskingdoms.fight.combat.CombatArts::bleedTick);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers can't be told a bleed from a blow (older Powers?)", e);
		}
	}

	// ---- a body's flinch (Powers' HitReactions: the part struck twitches; CourtWhips' lashes) ----
	private static boolean lookedForTwitch;
	private static java.lang.invoke.@Nullable MethodHandle hitTwitch;

	/** {@code body} flinches from {@code by}'s blow, at least a clear twitch, whatever harm it did. Nothing without Powers. */
	static void twitch(LivingEntity body, @Nullable LivingEntity by) {
		if (!lookedForTwitch) {
			lookedForTwitch = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					hitTwitch = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.HitReactions"), "twitch",
						java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no HitReactions.twitch", e);
				}
			}
		}
		if (hitTwitch != null) {
			try {
				hitTwitch.invoke(body, by);
			} catch (Throwable t) {
				JaymosKingdoms.LOGGER.debug("HitReactions.twitch failed", t);
			}
		}
	}

	// ---- guard lines (Powers' GuardStances: people hold a high, middle or low guard; NpcGuardLines) ----
	private static boolean lookedForGuardLines;
	private static java.lang.invoke.@Nullable MethodHandle npcLine, lineAgainst, lineOpenness;

	private static void guardLinesLookup() {
		if (lookedForGuardLines) {
			return;
		}
		lookedForGuardLines = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.jaymospowers.combat.GuardStances");
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			npcLine = lookup.findStatic(c, "npcLine", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, int.class));
			lineAgainst = lookup.findStatic(c, "against", java.lang.invoke.MethodType.methodType(int.class, LivingEntity.class, LivingEntity.class));
			lineOpenness = lookup.findStatic(c, "openness", java.lang.invoke.MethodType.methodType(int.class, LivingEntity.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			npcLine = null;
			lineAgainst = null;
			lineOpenness = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no guard lines for people", e);
		}
	}

	/** Whether Powers' guard lines are here ({@link #guardLine} does anything). */
	public static boolean guardLines() {
		guardLinesLookup();
		return npcLine != null;
	}

	/**
	 * (Powers' {@code GuardStances#npcLine}) Puts {@code body}'s guard on {@code line} (1 high, 0 middle, -1 low); any other
	 * value takes its line away.
	 */
	public static void guardLine(LivingEntity body, int line) {
		guardLinesLookup();
		if (npcLine == null) {
			return;
		}
		try {
			npcLine.invokeExact(body, line);
		} catch (Throwable e) {
			// (no line)
		}
	}

	/** (Powers' {@code GuardStances#against}) The line {@code attacker}'s blow at {@code victim} is on, or {@link Integer#MIN_VALUE}. */
	public static int lineAgainst(LivingEntity victim, LivingEntity attacker) {
		guardLinesLookup();
		if (lineAgainst == null) {
			return Integer.MIN_VALUE;
		}
		try {
			return (int) lineAgainst.invokeExact(victim, attacker);
		} catch (Throwable e) {
			return Integer.MIN_VALUE;
		}
	}

	/**
	 * (Powers' {@code GuardStances#openness}) {@code attacker}'s blow at {@code victim} is on its open line (1), its covered
	 * line (-1), or neither, or no Powers (0).
	 */
	public static int lineOpenness(LivingEntity victim, LivingEntity attacker) {
		guardLinesLookup();
		if (lineOpenness == null) {
			return 0;
		}
		try {
			return (int) lineOpenness.invokeExact(victim, attacker);
		} catch (Throwable e) {
			return 0;
		}
	}

	// ---- sides (Powers' Sides: a weapon held up, left, right or down; Andy's KingdomCome pick n1) ----
	private static boolean lookedForSides;
	private static java.lang.invoke.@Nullable MethodHandle sideMatch, sideAgainst, sideCover;

	private static void sidesLookup() {
		if (lookedForSides) {
			return;
		}
		lookedForSides = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.jaymospowers.combat.Sides");
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			java.lang.invoke.MethodType pair = java.lang.invoke.MethodType.methodType(int.class, LivingEntity.class, LivingEntity.class);
			sideMatch = lookup.findStatic(c, "match", pair);
			sideAgainst = lookup.findStatic(c, "sideAgainst", pair);
			sideCover = lookup.findStatic(c, "npcCover", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			sideMatch = null;
			sideAgainst = null;
			sideCover = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no weapon sides", e);
		}
	}

	/** Powers' {@code Sides} values: up, left, right, down; a middle blow with no side told. */
	public static final int SIDE_UP = 0, SIDE_LEFT = 1, SIDE_RIGHT = 2, SIDE_DOWN = 3, SIDE_MIDDLE = -2;

	/**
	 * (Powers' {@code Sides#match}) How {@code defender}'s guard meets {@code attacker}'s blow: 1 it faces its side, -1 the
	 * opposite side, 0 a side beside it; {@link Integer#MIN_VALUE} without Powers.
	 */
	public static int sideMatch(LivingEntity defender, LivingEntity attacker) {
		sidesLookup();
		if (sideMatch == null) {
			return Integer.MIN_VALUE;
		}
		try {
			return (int) sideMatch.invokeExact(defender, attacker);
		} catch (Throwable e) {
			return Integer.MIN_VALUE;
		}
	}

	/**
	 * (Powers' {@code Sides#sideAgainst}) The side {@code attacker}'s blow comes from as {@code defender} sees it ({@link #SIDE_UP}
	 * and on, {@link #SIDE_MIDDLE}); {@link Integer#MIN_VALUE} without Powers.
	 */
	public static int sideAgainst(LivingEntity defender, LivingEntity attacker) {
		sidesLookup();
		if (sideAgainst == null) {
			return Integer.MIN_VALUE;
		}
		try {
			return (int) sideAgainst.invokeExact(defender, attacker);
		} catch (Throwable e) {
			return Integer.MIN_VALUE;
		}
	}

	/** (Powers' {@code Sides#npcCover}) {@code body} holds its middle guard on {@code side} ({@link #SIDE_LEFT} or {@link #SIDE_RIGHT}). */
	public static void sideCover(LivingEntity body, int side) {
		sidesLookup();
		if (sideCover == null) {
			return;
		}
		try {
			sideCover.invokeExact(body, side);
		} catch (Throwable e) {
			// (no side)
		}
	}

	// ---- guard gaps (Powers' OpenLines: a miss, a winded breather, a feint open someone up) ----
	private static boolean lookedForGaps;
	private static java.lang.invoke.@Nullable MethodHandle openAll, whiffed, feintLine;

	private static void gapsLookup() {
		if (lookedForGaps) {
			return;
		}
		lookedForGaps = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.jaymospowers.combat.OpenLines");
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			openAll = lookup.findStatic(c, "openAll", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, int.class));
			whiffed = lookup.findStatic(c, "whiffed", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class));
			feintLine = lookup.findStatic(c, "feintLine", java.lang.invoke.MethodType.methodType(int.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			openAll = null;
			whiffed = null;
			feintLine = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no guard gaps", e);
		}
	}

	/** (Powers' {@code OpenLines#openAll}) {@code body}'s guard is down on every line for {@code ticks} (a winded person). */
	public static void openAll(LivingEntity body, int ticks) {
		gapsLookup();
		if (openAll == null) {
			return;
		}
		try {
			openAll.invokeExact(body, ticks);
		} catch (Throwable e) {
			// (no gap)
		}
	}

	/** (Powers' {@code OpenLines#whiffed}) {@code body} swung and missed: open on every line for a moment. */
	public static void whiffed(LivingEntity body) {
		gapsLookup();
		if (whiffed == null) {
			return;
		}
		try {
			whiffed.invokeExact(body);
		} catch (Throwable e) {
			// (no gap)
		}
	}

	/** (Powers' {@code OpenLines#feintLine}) The line a player's feint is showing {@code body} just now, or {@link Integer#MIN_VALUE}. */
	public static int feintLine(LivingEntity body) {
		gapsLookup();
		if (feintLine == null) {
			return Integer.MIN_VALUE;
		}
		try {
			return (int) feintLine.invokeExact(body);
		} catch (Throwable e) {
			return Integer.MIN_VALUE;
		}
	}

	// ---- sprint attacks (Powers' SprintAttacks: NPCs running at you throw their weapon's) ----
	private static boolean lookedForSprint;
	private static boolean lookedForStock;
	private static java.lang.invoke.@Nullable MethodHandle stockClip;

	/**
	 * (Powers' {@code StockSwings#npcClip}, 2026-12-17) The clip {@code mob} draws for {@code animation} thrown with
	 * {@code held}: Better Combat's stock swings drawn as Powers' hand-keyed ones of the same shape; itself without Powers.
	 */
	public static String stockSwing(LivingEntity mob, net.minecraft.world.item.ItemStack held, String animation, double upswing) {
		if (!lookedForStock) {
			lookedForStock = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> c = Class.forName("com.jaymospowers.combat.StockSwings");
					stockClip = java.lang.invoke.MethodHandles.publicLookup().findStatic(c, "npcClip", java.lang.invoke.MethodType.methodType(
						String.class, LivingEntity.class, net.minecraft.world.item.ItemStack.class, String.class, double.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no StockSwings", e);
				}
			}
		}
		if (stockClip == null || animation == null) {
			return animation;
		}
		try {
			return (String) stockClip.invokeExact(mob, held, animation, upswing);
		} catch (Throwable e) {
			return animation;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle sprintClip, sprintLanded, sprintRunning;
	private static float sprintHarder = 1.0F;

	private static void sprint() {
		if (lookedForSprint) {
			return;
		}
		lookedForSprint = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.jaymospowers.combat.SprintAttacks");
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			sprintClip = lookup.findStatic(c, "npcClip", java.lang.invoke.MethodType.methodType(String.class, LivingEntity.class));
			sprintLanded = lookup.findStatic(c, "npcLanded", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, LivingEntity.class));
			sprintRunning = lookup.findStatic(c, "npcRunning", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Mob.class));
			sprintHarder = c.getField("HARDER").getFloat(null);
		} catch (ReflectiveOperationException | LinkageError e) {
			sprintClip = null;
			sprintLanded = null;
			sprintRunning = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no SprintAttacks", e);
		}
	}

	/**
	 * (Powers' {@code SprintAttacks#npcClip}) The sprint attack {@code mob} throws running in at its foe (a clip's id), or
	 * null: none for what it holds, it isn't running, or no Powers.
	 */
	public static @Nullable String sprintClip(net.minecraft.world.entity.Mob mob) {
		sprint();
		if (sprintClip == null || sprintRunning == null) {
			return null;
		}
		try {
			return (boolean) sprintRunning.invokeExact(mob) ? (String) sprintClip.invokeExact((LivingEntity) mob) : null;
		} catch (Throwable e) {
			return null;
		}
	}

	/** (Powers' {@code SprintAttacks#npcLanded}) {@code mob}'s sprint attack landed on {@code victim}: it staggers. */
	public static void sprintLanded(LivingEntity mob, LivingEntity victim) {
		sprint();
		if (sprintLanded == null) {
			return;
		}
		try {
			sprintLanded.invokeExact(mob, victim);
		} catch (Throwable e) {
			// (no stagger)
		}
	}

	/** How much harder a sprint attack lands (Powers' {@code SprintAttacks#HARDER}; 1 without it). */
	public static float sprintHarder() {
		sprint();
		return sprintHarder;
	}

	// ---- the bind and the grip (FightSkill: NPCs who know their weapon) ----
	private static boolean lookedForBind;
	private static java.lang.invoke.@Nullable MethodHandle bindTake;
	private static float bindBonus = 1.0F;
	private static @Nullable AttachmentType<Boolean> gripSwapped;

	@SuppressWarnings("unchecked")
	private static void bind() {
		if (lookedForBind) {
			return;
		}
		lookedForBind = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> bind = Class.forName("com.jaymospowers.combat.Bind");
			bindTake = java.lang.invoke.MethodHandles.publicLookup().findStatic(bind, "take",
				java.lang.invoke.MethodType.methodType(String.class, LivingEntity.class));
			bindBonus = bind.getField("BONUS").getFloat(null);
		} catch (ReflectiveOperationException | LinkageError e) {
			bindTake = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no Bind.take", e);
		}
		try {
			gripSwapped = (AttachmentType<Boolean>) Class.forName("com.jaymospowers.combat.Grip").getField("SWAPPED").get(null);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			gripSwapped = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no Grip.SWAPPED", e);
		}
	}

	/**
	 * (Powers' {@code Bind#take}) The technique {@code attacker}'s blow thrown now comes out of a bind as (a clip's name, no
	 * namespace), ending the bind; null for none, or without Powers.
	 */
	public static @Nullable String bindTechnique(LivingEntity attacker) {
		bind();
		if (bindTake == null) {
			return null;
		}
		try {
			return (String) bindTake.invokeExact(attacker);
		} catch (Throwable e) {
			return null;
		}
	}

	/** How much harder a blow out of a bind lands (Powers' {@code Bind#BONUS}; 1 without it). */
	public static float bindBonus() {
		bind();
		return bindBonus;
	}

	/** Whether Powers' grip switch is here to read ({@code Grip#SWAPPED}). */
	public static boolean gripAvailable() {
		bind();
		return gripSwapped != null;
	}

	/** Whether {@code body} holds its weapon in the other grip (Powers' {@code Grip#SWAPPED}); false without Powers. */
	public static boolean gripSwapped(LivingEntity body) {
		bind();
		return gripSwapped != null && Boolean.TRUE.equals(body.getAttached(gripSwapped));
	}

	/** Sets or clears {@code body}'s other grip (synced to everyone by Powers). */
	public static void gripSwapped(LivingEntity body, boolean swapped) {
		bind();
		if (gripSwapped == null || gripSwapped(body) == swapped) {
			return;
		}
		if (swapped) {
			body.setAttached(gripSwapped, true);
		} else {
			body.removeAttached(gripSwapped);
		}
	}

	// ---- Fiery Combat's server API (Powers stays optional) ----
	private static boolean lookedForFiery, fieryAvailable;
	private static java.lang.invoke.@Nullable MethodHandle fieryParry, fieryEvent, fieryBegin, fieryEnd, fieryGuard, fieryStun;
	private static java.lang.invoke.@Nullable MethodHandle fieryActive, fieryDown;

	private static void fiery() {
		if (lookedForFiery) {
			return;
		}
		lookedForFiery = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			var lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> api = Class.forName("com.jaymospowers.combat.FieryCombat");
			Class<?> grounded = Class.forName("com.jaymospowers.combat.Grounded");
			Class<?> vulnerable = Class.forName("com.jaymospowers.combat.Vulnerable");
			Class.forName("com.jaymospowers.combat.Clash");
			fieryParry = lookup.findStatic(api, "parried", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, LivingEntity.class, boolean.class));
			fieryEvent = lookup.findStatic(api, "event", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, String.class, int.class));
			fieryGuard = lookup.findStatic(api, "guarding", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, boolean.class));
			fieryStun = lookup.findStatic(api, "stun", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, int.class));
			fieryBegin = lookup.findStatic(grounded, "begin", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, int.class));
			fieryEnd = lookup.findStatic(grounded, "end", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class));
			fieryActive = lookup.findStatic(vulnerable, "active", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
			fieryDown = lookup.findStatic(vulnerable, "down", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, int.class));
			fieryAvailable = true;
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no complete Fiery Combat server API", e);
		}
	}

	public static boolean fieryAvailable() {
		fiery();
		return fieryAvailable;
	}

	public static void fieryParry(LivingEntity defender, LivingEntity attacker, boolean perfect) {
		fiery();
		if (fieryParry != null) {
			try {
				fieryParry.invokeExact(defender, attacker, perfect);
			} catch (Throwable ignored) {
			}
		}
	}

	public static void fieryEvent(LivingEntity body, String action, int ticks) {
		fiery();
		if (fieryEvent != null) {
			try {
				fieryEvent.invokeExact(body, action, ticks);
			} catch (Throwable ignored) {
			}
		}
	}

	/** True when Powers owns this NPC's swing slowdown; false leaves Kingdoms' own modifier in place. */
	public static boolean fieryGrounded(LivingEntity body, int ticks) {
		fiery();
		if (fieryBegin == null) {
			return false;
		}
		try {
			fieryBegin.invokeExact(body, ticks);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	public static void fieryGroundedEnd(LivingEntity body) {
		fiery();
		if (fieryEnd != null) {
			try {
				fieryEnd.invokeExact(body);
			} catch (Throwable ignored) {
			}
		}
	}

	public static void fieryGuarding(LivingEntity body, boolean up) {
		fiery();
		if (fieryGuard != null) {
			try {
				fieryGuard.invokeExact(body, up);
			} catch (Throwable ignored) {
			}
		}
	}

	public static void fieryStun(LivingEntity body, int ticks) {
		fiery();
		if (fieryStun != null) {
			try {
				fieryStun.invokeExact(body, ticks);
			} catch (Throwable ignored) {
			}
		}
	}

	public static boolean fieryVulnerable(LivingEntity body) {
		fiery();
		if (fieryActive == null) {
			return false;
		}
		try {
			return (boolean) fieryActive.invokeExact(body);
		} catch (Throwable e) {
			return false;
		}
	}

	public static void fieryVulnerableDown(LivingEntity body, int ticks) {
		fiery();
		if (fieryDown != null) {
			try {
				fieryDown.invokeExact(body, ticks);
			} catch (Throwable ignored) {
			}
		}
	}

	/** Powers' {@code Expressions.learn(ServerPlayer, String)} and {@code Expressions.knows(Player, String)}, looked up once. */
	private static java.lang.invoke.@Nullable MethodHandle learnExpression, knowsExpression;
	private static boolean lookedForExpressions;

	private static void expressions() {
		if (lookedForExpressions) {
			return;
		}
		lookedForExpressions = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.jaymospowers.core.Expressions");
			var lookup = java.lang.invoke.MethodHandles.publicLookup();
			learnExpression = lookup.findStatic(c, "learn", java.lang.invoke.MethodType.methodType(boolean.class,
				net.minecraft.server.level.ServerPlayer.class, String.class));
			knowsExpression = lookup.findStatic(c, "knows", java.lang.invoke.MethodType.methodType(boolean.class,
				net.minecraft.world.entity.player.Player.class, String.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no expressions (older Powers?)", e);
		}
	}

	/** (Andy's pick E2) Powers has the ] wheel's expressions. */
	public static boolean hasExpressions() {
		expressions();
		return learnExpression != null;
	}

	/** (Andy's pick E2) {@code player} learns expression {@code name} on Powers' ] wheel: true if it was new. False without Powers. */
	public static boolean learnExpression(net.minecraft.server.level.ServerPlayer player, String name) {
		expressions();
		if (learnExpression == null) {
			return false;
		}
		try {
			return (boolean)learnExpression.invokeExact(player, name);
		} catch (Throwable e) {
			return false;
		}
	}

	/** {@code player} knows expression {@code name} (Powers' {@code Expressions}). False without Powers. */
	public static boolean knowsExpression(net.minecraft.world.entity.player.Player player, String name) {
		expressions();
		if (knowsExpression == null) {
			return false;
		}
		try {
			return (boolean)knowsExpression.invokeExact(player, name);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code KarmaFeed.karma(ServerPlayer, int, float)}, looked up once (null without Powers). */
	private static java.lang.invoke.@Nullable MethodHandle karmaFeed;
	private static boolean lookedForKarmaFeed;

	/**
	 * (Andy's pick D1) {@code player}'s Karma moved by {@code amount} of {@code weight} (0 light, 1 blood, 2 malice): Powers
	 * pushes (or eases) their power's corruption meter by it ({@code KarmaFeed}). Nothing without Powers.
	 */
	static void karma(net.minecraft.server.level.ServerPlayer player, int weight, float amount) {
		if (!lookedForKarmaFeed) {
			lookedForKarmaFeed = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					karmaFeed = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.KarmaFeed"), "karma",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, int.class, float.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no Karma feed (older Powers?)", e);
				}
			}
		}
		if (karmaFeed == null) {
			return;
		}
		try {
			karmaFeed.invokeExact(player, weight, amount);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Powers' Karma feed failed: {}", e.toString());
		}
	}

	/** Powers' tide model ({@code com.jaymospowers.core.Solar}): spring tide, king tide, the moon's nearness. */
	private static java.lang.invoke.@Nullable MethodHandle springTide, kingTide, moonNearness;
	private static boolean lookedForTide;

	private static void lookForTide() {
		if (lookedForTide) {
			return;
		}
		lookedForTide = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> solar = Class.forName("com.jaymospowers.core.Solar");
			var lookup = java.lang.invoke.MethodHandles.publicLookup();
			var onLevel = java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.level.Level.class);
			springTide = lookup.findStatic(solar, "springTide", onLevel);
			kingTide = lookup.findStatic(solar, "kingTide", onLevel);
			moonNearness = lookup.findStatic(solar, "moonNearness", java.lang.invoke.MethodType.methodType(double.class, long.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no tide model (older Powers?)", e);
			springTide = kingTide = moonNearness = null;
		}
	}

	/** Whether {@code level}'s sea is on its spring tides (Powers' Pale Moon, new or full); false without Powers. */
	public static boolean springTide(net.minecraft.world.level.Level level) {
		lookForTide();
		try {
			return springTide != null && (boolean)springTide.invokeExact(level);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether it's a king tide on {@code level} (a spring tide with the moon near its nearest); false without Powers. */
	public static boolean kingTide(net.minecraft.world.level.Level level) {
		lookForTide();
		try {
			return kingTide != null && (boolean)kingTide.invokeExact(level);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' tide table ({@code Solar}): which seas answer the moon, high waters, spring tides and king tides by the clock. */
	private static java.lang.invoke.@Nullable MethodHandle tidal, highWaters, springAt, nextKing, range;
	private static boolean lookedForTable;

	private static void lookForTable() {
		if (lookedForTable) {
			return;
		}
		lookedForTable = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> solar = Class.forName("com.jaymospowers.core.Solar");
			var lookup = java.lang.invoke.MethodHandles.publicLookup();
			tidal = lookup.findStatic(solar, "tidal", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.level.Level.class));
			highWaters = lookup.findStatic(solar, "highWaters", java.lang.invoke.MethodType.methodType(long[].class, long.class, long.class));
			springAt = lookup.findStatic(solar, "springTide", java.lang.invoke.MethodType.methodType(boolean.class, long.class));
			nextKing = lookup.findStatic(solar, "nextKingTide", java.lang.invoke.MethodType.methodType(long.class, long.class));
			range = lookup.findStatic(solar, "homeRange", java.lang.invoke.MethodType.methodType(double.class, long.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no tide table (older Powers?)", e);
			tidal = highWaters = springAt = nextKing = range = null;
		}
	}

	/** Whether {@code level}'s sea rises and falls with the Pale Moon (Powers' tides); false without Powers. */
	public static boolean tidal(net.minecraft.world.level.Level level) {
		lookForTable();
		try {
			return tidal != null && highWaters != null && (boolean)tidal.invokeExact(level);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Home clock times of the high waters from {@code from} to {@code until}; none without Powers. */
	public static long[] highWaters(long from, long until) {
		lookForTable();
		try {
			return highWaters == null ? new long[0] : (long[])highWaters.invokeExact(from, until);
		} catch (Throwable e) {
			return new long[0];
		}
	}

	/** Whether the tides run on their springs at home clock time {@code clock}; false without Powers. */
	public static boolean springTideAt(long clock) {
		lookForTable();
		try {
			return springAt != null && (boolean)springAt.invokeExact(clock);
		} catch (Throwable e) {
			return false;
		}
	}

	/** How big the tides run at home clock time {@code clock} (Powers' {@code Solar.homeRange}: about 0.54 at neaps, 1.46 at springs); 1 without Powers. */
	public static double tideRange(long clock) {
		lookForTable();
		try {
			return range == null ? 1.0 : (double)range.invokeExact(clock);
		} catch (Throwable e) {
			return 1.0;
		}
	}

	/** Home clock time the next king tide begins (the clock itself during one), or -1 (none within Powers' look-ahead, or no Powers). */
	public static long nextKingTide(long clock) {
		lookForTable();
		try {
			return nextKing == null ? -1L : (long)nextKing.invokeExact(clock);
		} catch (Throwable e) {
			return -1L;
		}
	}

	/** How near the moon is at home clock time {@code clock}, -1 (farthest) to 1 (nearest); 0 without Powers (it never moves). */
	public static double moonNearness(long clock) {
		lookForTide();
		try {
			return moonNearness == null ? 0.0 : (double)moonNearness.invokeExact(clock);
		} catch (Throwable e) {
			return 0.0;
		}
	}

	/** Whether Powers' tide model is there (the moon's distance moves, and the tides with it). */
	public static boolean tides() {
		lookForTide();
		return moonNearness != null;
	}

	/** Powers' Soaked effect (or null before it's looked up, or without Powers). */
	private static net.minecraft.core.@Nullable Holder<net.minecraft.world.effect.MobEffect> soakedEffect;
	private static boolean lookedForSoaked;

	/** Whether {@code body} is soaked through (Jaymo's Powers' {@code Wet}); false without Powers. */
	public static boolean soaked(net.minecraft.world.entity.LivingEntity body) {
		if (!lookedForSoaked) {
			lookedForSoaked = true;
			soakedEffect = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.get(Identifier.fromNamespaceAndPath("jaymospowers", "soaked"))
				.orElse(null);
		}
		return soakedEffect != null && body.hasEffect(soakedEffect);
	}

	/** Powers' effects by their path ({@code snuffed}, {@code unhealing}), looked up once; absent without Powers. */
	private static final java.util.Map<String, java.util.Optional<net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect>>> EFFECTS = new java.util.HashMap<>();

	/** Whether {@code body} carries Powers' effect {@code jaymospowers:<path>}; false without Powers. */
	private static boolean has(net.minecraft.world.entity.Entity body, String path) {
		if (!(body instanceof LivingEntity living)) {
			return false;
		}
		return EFFECTS.computeIfAbsent(path, p -> net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT
			.get(Identifier.fromNamespaceAndPath("jaymospowers", p)).map(h -> (net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect>) h))
			.map(living::hasEffect).orElse(false);
	}

	/**
	 * (Hunter's Road 7) Whether {@code body} is snuffed by Powers' magic snuffer bomb (the {@code jaymospowers:snuffed} effect): it
	 * can't cast a spell, take a shape, leap or use a forbidden art. False without Powers.
	 */
	public static boolean snuffed(net.minecraft.world.entity.Entity body) {
		return has(body, "snuffed") || silenced(body);
	}

	/** Whether {@code body}'s gift has been silenced (Powers' {@code core/Silence}), till somebody cures it. False without Powers. */
	public static boolean silenced(net.minecraft.world.entity.Entity body) {
		return has(body, "silenced");
	}

	private static java.lang.invoke.@Nullable MethodHandle silence;
	private static boolean lookedForSilence;

	/** Silences {@code who} till they're cured. Whether they'd anything to silence; false without Powers. */
	public static boolean silence(LivingEntity who) {
		if (!lookedForSilence) {
			lookedForSilence = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					silence = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Silence"), "put",
						java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' silence (older Powers?)", e);
				}
			}
		}
		try {
			return silence != null && (boolean)silence.invoke(who);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Powers' silence failed: {}", e.toString());
			return false;
		}
	}

	/** Ends a silence. Whether there was any to end; false without Powers. */
	public static boolean unsilence(LivingEntity who) {
		if (!silenced(who)) {
			return false;
		}
		try {
			return (boolean) Class.forName("com.jaymospowers.core.Silence").getMethod("cure", LivingEntity.class).invoke(null, who);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Powers' silence couldn't be ended: {}", e.toString());
			return false;
		}
	}

	/**
	 * (Hunter's Road 7) Whether {@code body} is under Powers' healing-stopper dust (the {@code jaymospowers:unhealing} effect): it
	 * can't change its body (a vampire's shapes, a werewolf's turning). Healing and invisibility are stopped in Powers itself.
	 * False without Powers.
	 */
	public static boolean unhealed(net.minecraft.world.entity.Entity body) {
		return has(body, "unhealing");
	}

	/** (medieval picks) Powers' Webbed effect (or null before it's looked up, or without Powers). */
	private static net.minecraft.core.@Nullable Holder<net.minecraft.world.effect.MobEffect> webbedEffect;
	private static boolean lookedForWebbed;

	/**
	 * (medieval picks, de-spiders) Spider web on {@code body}: Jaymo's Powers' Webbed ({@code jaymospowers:webbed}, by its
	 * id), one layer more, the top one holding {@code ticks}. Powers turns adding it into a layer (and burns it off an
	 * Emberborn), and draws it wrapped round them. False without Powers: the caller holds them its old way (a cobweb).
	 */
	public static boolean web(LivingEntity body, int ticks, net.minecraft.world.entity.@Nullable Entity by) {
		return web(body, ticks, by, 1);
	}

	/** (medieval picks, spider nests) As {@link #web(LivingEntity, int, net.minecraft.world.entity.Entity)}, {@code layers} layers at once (a net, a burst, a queen's spit). */
	public static boolean web(LivingEntity body, int ticks, net.minecraft.world.entity.@Nullable Entity by, int layers) {
		if (webbedEffect() == null) {
			return false;
		}
		body.addEffect(new net.minecraft.world.effect.MobEffectInstance(webbedEffect, ticks, Math.max(0, layers - 1)), by);
		return true;
	}

	/** Whether {@code body} is wrapped in web now (Jaymo's Powers' Webbed, any layer); false without Powers. */
	public static boolean webbed(LivingEntity body) {
		net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect = webbedEffect();
		return effect != null && body.hasEffect(effect);
	}

	private static net.minecraft.core.@Nullable Holder<net.minecraft.world.effect.MobEffect> webbedEffect() {
		if (!lookedForWebbed) {
			lookedForWebbed = true;
			webbedEffect = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.get(Identifier.fromNamespaceAndPath("jaymospowers", "webbed"))
				.orElse(null);
		}
		return webbedEffect;
	}

	/** (0.7.505) Powers' {@code AttackTells.glint(ServerLevel, Vec3, boolean)}. */
	private static java.lang.invoke.@Nullable MethodHandle tellGlint;
	private static java.lang.invoke.@Nullable MethodHandle lordBeaten;
	private static boolean lookedForLord;

	/**
	 * Whether {@code player} has beaten the Master of the Abyss on his throne (Jaymo's Powers' {@code ZFighterDemonThrone.beaten},
	 * kept through death): a Warlock's hellfire hunt ends, and one who refused him takes the blue flame ({@link DemonFire}).
	 * False without Powers.
	 */
	public static boolean demonLordBeaten(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForLord) {
			lookedForLord = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					lordBeaten = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterDemonThrone"),
						"beaten", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' demon throne", e);
				}
			}
		}
		if (lordBeaten == null) {
			return false;
		}
		try {
			return (boolean) lordBeaten.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle performEmote;
	private static boolean lookedForEmote;
	/**
	 * Jaymo's Powers' {@code core.Emotes} kinds: the wave, the bow and the laugh of the ] wheel, and the Hails wheel's three
	 * slights (a thumb to the nose, a spit, a wave off), which only Hails makes.
	 */
	public static final int WAVE_EMOTE = 0, BOW_EMOTE = 7, LAUGH_EMOTE = 8, RUDE_EMOTE = 11, SPIT_EMOTE = 12, WAVE_OFF_EMOTE = 13;

	/**
	 * (Hails' Laugh) {@code player} laughs as the ] wheel's Laugh does, with its sound and pose (Jaymo's Powers'
	 * {@code core.Emotes.perform}). False without Powers, so the words are said instead.
	 */
	public static boolean laugh(net.minecraft.server.level.ServerPlayer player) {
		return emote(player, LAUGH_EMOTE);
	}

	/**
	 * (Andy, 2026-12-12: "can you make talk/ hail options that make you emote actually do the emote?") {@code player}'s body
	 * acts out emote {@code kind} (one of the kinds above), seen by everyone, as Jaymo's Powers' {@code core.Emotes.perform}
	 * draws it. False without Powers.
	 */
	public static boolean emote(net.minecraft.server.level.ServerPlayer player, int kind) {
		if (!lookedForEmote) {
			lookedForEmote = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					performEmote = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Emotes"), "perform",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' emotes", e);
				}
			}
		}
		if (performEmote == null) {
			return false;
		}
		try {
			performEmote.invoke(player, kind);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	private static boolean lookedForCombat;
	private static java.lang.invoke.@Nullable MethodHandle inCombat;

	/**
	 * (The wayfarers' Mender) Whether {@code entity} is in a fight by Jaymo's Powers' armour rule ({@code core.ArmourWear.inCombat}:
	 * hurt or hitting lately, or a hostile after them near); without Powers, hurt by a mob in the last 10 seconds.
	 */
	public static boolean inCombat(net.minecraft.world.entity.LivingEntity entity) {
		if (!lookedForCombat) {
			lookedForCombat = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					inCombat = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.ArmourWear"), "inCombat",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' armour wear", e);
				}
			}
		}
		if (inCombat != null) {
			try {
				return (boolean) inCombat.invoke(entity);
			} catch (Throwable e) {
				// (fall through to our own reckoning)
			}
		}
		return entity.getLastHurtByMob() != null && entity.tickCount - entity.getLastHurtByMobTimestamp() < 200;
	}

	private static boolean lookedForGuardKey;
	private static java.lang.invoke.@Nullable MethodHandle guardKeyHeld;

	/**
	 * Whether {@code player} holds Jaymo's Powers' guard key (F; {@code fight.GuardKey.held}, on the server). The spirit guard
	 * rides on it (spirit-stands pick b6). False without Powers: it has no guard key.
	 */
	public static boolean guardKeyHeld(net.minecraft.world.entity.player.Player player) {
		if (!lookedForGuardKey) {
			lookedForGuardKey = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					guardKeyHeld = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.fight.GuardKey"), "held",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.player.Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' guard key", e);
				}
			}
		}
		if (guardKeyHeld != null) {
			try {
				return (boolean) guardKeyHeld.invoke(player);
			} catch (Throwable e) {
				return false;
			}
		}
		return false;
	}

	/** On a Z Fighter foe of Jaymo's Powers stopped to talk before the fight: the hails wheel reaches it ({@link Hails}). */
	public static final String WORDS_TAG = "jaymospowers_words";

	/**
	 * (Z Fighter beat sheet L7) A Z Fighter character Jaymo's Powers is moving just now (the Keeper walking round a fighter
	 * through a rite): {@link ZFighterFolk} leaves them off their post while they carry it.
	 */
	public static final String LED_TAG = "jaymospowers_led";
	private static java.lang.invoke.@Nullable MethodHandle wordsHailed;
	private static boolean lookedForWords;

	/**
	 * (Z Fighter beat sheet Z4) {@code player} hailed {@code foe} with the act {@code act} (its key) while he waits to fight:
	 * Jaymo's Powers' {@code ZFighterWords.hailed} answers (taunted he rages, asked he tells his story, calmed you get
	 * the first move). True when it answered.
	 */
	public static boolean wordsHailed(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.entity.LivingEntity foe, String act) {
		if (!lookedForWords) {
			lookedForWords = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					wordsHailed = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterWords"),
						"hailed", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class,
							net.minecraft.world.entity.LivingEntity.class, String.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' words before the fight", e);
				}
			}
		}
		if (wordsHailed == null) {
			return false;
		}
		try {
			return (boolean) wordsHailed.invoke(player, foe, act);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle ringHailed;
	private static boolean lookedForRing;

	/**
	 * (Z Fighter beat sheet T6) {@code player} said {@code act} (a hail's key) to {@code who}, a player or anyone else: Jaymo's
	 * Powers' {@code ZFighterTourneyBeats.hailed} hears it, for alliances in a last-one-standing fight, and for the Other
	 * World's dead and the living kin of a road spirit (its {@code ZFighterOtherWorldBeats}), and for the demon realm (its
	 * {@code ZFighterDemonBeats}: the one who asks to be taken out, the Master of the Abyss's pact). True when it answered
	 * (nothing else replies then).
	 */
	public static boolean ringHailed(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.entity.LivingEntity who, String act) {
		if (!lookedForRing) {
			lookedForRing = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					ringHailed = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterTourneyBeats"),
						"hailed", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class,
							net.minecraft.world.entity.LivingEntity.class, String.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' tournament alliances", e);
				}
			}
		}
		if (ringHailed == null) {
			return false;
		}
		try {
			return (boolean) ringHailed.invoke(player, who, act);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle letterOut;
	private static boolean lookedForLetterOut;

	/**
	 * (Z Fighter beat sheet wave 6, q18) {@code sender} sends a sealed letter addressed to {@code to} saying {@code words}:
	 * Jaymo's Powers' {@code ZFighterVerdantStart.written} takes it when it's for one of its people (a Verdant-born fighter's
	 * foster mother, who answers it in her next letter). True when it was taken (the letter goes, and nobody else gets it).
	 */
	public static boolean letterOut(net.minecraft.server.level.ServerPlayer sender, String to, String words) {
		if (!lookedForLetterOut) {
			lookedForLetterOut = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					letterOut = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterVerdantStart"),
						"written", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, String.class,
							String.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' foster mothers' letters", e);
				}
			}
		}
		if (letterOut == null) {
			return false;
		}
		try {
			return (boolean) letterOut.invoke(sender, to, words);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle lifted;
	private static boolean lookedForLifted;

	/**
	 * (Z Fighter beat sheet M3) {@code player} lifted something from {@code mark}'s pocket ({@code beggar}: one of the
	 * drifters): Jaymo's Powers' {@code ZFighterLessons.lifted} hears it, for a dark master's cruel ask.
	 */
	public static void lifted(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.entity.LivingEntity mark, boolean beggar) {
		if (!lookedForLifted) {
			lookedForLifted = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					lifted = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterLessons"),
						"lifted", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class,
							net.minecraft.world.entity.LivingEntity.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' lessons", e);
				}
			}
		}
		if (lifted == null) {
			return;
		}
		try {
			lifted.invoke(player, mark, beggar);
		} catch (Throwable e) {
			// (Powers' trouble, not the theft's)
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle deed;
	private static boolean lookedForDeed;

	/**
	 * (Z Fighter beat sheet L1) {@code player} did {@code kind} (a lie told, from a tale): Jaymo's Powers'
	 * {@code ZFighterBlessing.deed} keeps it, and the Keeper names the biggest deed of your day when he blesses you.
	 */
	public static void deed(net.minecraft.server.level.ServerPlayer player, String kind) {
		if (!lookedForDeed) {
			lookedForDeed = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					deed = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterBlessing"),
						"deed", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, String.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' blessing", e);
				}
			}
		}
		if (deed == null) {
			return;
		}
		try {
			deed.invoke(player, kind);
		} catch (Throwable e) {
			// (Powers' trouble, not the tale's)
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle burningGround;
	private static boolean lookedForBurningGround;

	/**
	 * A fallen star's crater keeps burning: Jaymo's Powers' {@code BurningGround.light} sets about {@code fires} fires on
	 * smouldering ground over it (within {@code radius} blocks of {@code centre}), which burn about ten minutes and never
	 * spread. Nothing without Powers.
	 */
	public static void burningGround(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos centre, double radius, int fires) {
		if (!lookedForBurningGround) {
			lookedForBurningGround = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					burningGround = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.BurningGround"),
						"light", java.lang.invoke.MethodType.methodType(int.class, net.minecraft.server.level.ServerLevel.class,
							net.minecraft.core.BlockPos.class, double.class, int.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' burning ground (older Powers?)", e);
				}
			}
		}
		if (burningGround == null) {
			return;
		}
		try {
			burningGround.invoke(level, centre, radius, fires, (net.minecraft.server.level.ServerPlayer) null);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers' burning ground failed", e);
		}
	}

	/** Whether the Master of the Abyss's throne is in this game at all (Jaymo's Powers is loaded). */
	public static boolean demonThrone() {
		return FabricLoader.getInstance().isModLoaded("jaymospowers");
	}

	private static boolean lookedForGlint;

	/**
	 * (0.7.505) Andy: "the particle effect for attack indicators should be more visible, and a sound should play like for
	 * time flow". An attack tell's glint at {@code at} as Jaymo's Powers draws its own (a full-bright star in the tell's
	 * colour with a white heart, and Time Flow's warning bell). False without Powers, and the caller draws its old dust.
	 */
	public static boolean tellGlint(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, boolean heavy) {
		if (!lookedForGlint) {
			lookedForGlint = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					tellGlint = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.combat.AttackTells"), "glint",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class,
							net.minecraft.world.phys.Vec3.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' attack tell glint", e);
				}
			}
		}
		if (tellGlint == null) {
			return false;
		}
		try {
			tellGlint.invoke(level, at, heavy);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code AttackTells.glint(ServerLevel, Vec3, boolean, int)}: a glint held through a wind-up of its own. */
	private static java.lang.invoke.@Nullable MethodHandle tellGlintHeld;
	private static boolean lookedForGlintHeld;

	/**
	 * {@link #tellGlint(net.minecraft.server.level.ServerLevel, net.minecraft.world.phys.Vec3, boolean)}, the star held
	 * for a {@code windup} of this many ticks (a red swing's longer one); 0, or an older Powers, the usual.
	 */
	public static boolean tellGlint(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, boolean heavy, int windup) {
		if (windup > 0 && !lookedForGlintHeld) {
			lookedForGlintHeld = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					tellGlintHeld = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.combat.AttackTells"), "glint",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class,
							net.minecraft.world.phys.Vec3.class, boolean.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' held attack tell glint", e);
				}
			}
		}
		if (windup <= 0 || tellGlintHeld == null) {
			return tellGlint(level, at, heavy);
		}
		try {
			tellGlintHeld.invoke(level, at, heavy, windup);
			return true;
		} catch (Throwable e) {
			return tellGlint(level, at, heavy);
		}
	}

	/** Powers' {@code AttackTells.glint(ServerLevel, Vec3, boolean, int, LivingEntity)}: a glint that rides its owner. */
	private static java.lang.invoke.@Nullable MethodHandle tellGlintOwned;
	private static boolean lookedForGlintOwned;

	/**
	 * {@link #tellGlint(net.minecraft.server.level.ServerLevel, net.minecraft.world.phys.Vec3, boolean, int)}, the star riding
	 * {@code owner} as it moves and going if its blow is called off; an older Powers, the star where it was made.
	 */
	public static boolean tellGlint(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, boolean heavy, int windup,
		LivingEntity owner) {
		if (!lookedForGlintOwned) {
			lookedForGlintOwned = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					tellGlintOwned = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.combat.AttackTells"), "glint",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class,
							net.minecraft.world.phys.Vec3.class, boolean.class, int.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("No riding attack tell glint in this Powers", e);
				}
			}
		}
		if (tellGlintOwned == null) {
			return tellGlint(level, at, heavy, windup);
		}
		try {
			tellGlintOwned.invoke(level, at, heavy, windup, owner);
			return true;
		} catch (Throwable e) {
			return tellGlint(level, at, heavy, windup);
		}
	}

	/** Powers' {@code SpawnCalm.calm(ServerPlayer)}. */
	private static java.lang.invoke.@Nullable MethodHandle spawnCalm;
	private static boolean lookedForSpawnCalm;

	/**
	 * Andy (2026-11-23): "all the starts have a problem right now where you can spawn under attack". {@code player} has just
	 * been put down at a story start: Jaymo's Powers makes them no enemy to mobs until they move. Nothing without Powers.
	 */
	public static void spawnCalm(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForSpawnCalm) {
			lookedForSpawnCalm = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					spawnCalm = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.SpawnCalm"), "calm",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' SpawnCalm (older Powers?)", e);
				}
			}
		}
		if (spawnCalm != null) {
			try {
				spawnCalm.invoke(player);
			} catch (Throwable e) {
				// (a start without it: as before)
			}
		}
	}

	/** Powers' {@code GunBlast.weaponModFired(LivingEntity, ItemStack)}. */
	private static java.lang.invoke.@Nullable MethodHandle gunFired;
	private static boolean lookedForGunFired;

	/**
	 * A gun of ours (the {@link Musketoon}) went off in {@code shooter}'s hands: Jaymo's Powers pours its fire and smoke
	 * out of the muzzle and plays the gun's fire animation. False without Powers, and the caller makes its own smoke.
	 */
	public static boolean gunFired(LivingEntity shooter, net.minecraft.world.item.ItemStack gun) {
		if (!lookedForGunFired) {
			lookedForGunFired = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					gunFired = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.armory.GunBlast"), "weaponModFired",
						java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, net.minecraft.world.item.ItemStack.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' gun blast", e);
				}
			}
		}
		if (gunFired == null) {
			return false;
		}
		try {
			gunFired.invoke(shooter, gun);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle gunSound;
	private static boolean lookedForGunSound;

	/**
	 * One of a TaCZ gun's own sounds ({@code fire}: a key of its gunpack display's "sounds"), for {@code gunId}
	 * ({@code jaymospowers:handgonne}), heard by everyone within {@code range} of {@code from}: Jaymo's Powers'
	 * {@code TaczGuns.gunSound}. False without Powers or TaCZ, and the caller plays its own.
	 */
	public static boolean gunSound(LivingEntity from, String gunId, String sound, int range, float volume, float pitch) {
		if (!lookedForGunSound) {
			lookedForGunSound = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					gunSound = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.armory.TaczGuns"), "gunSound",
						java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, String.class, String.class, int.class, float.class, float.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' TaCZ gun sounds", e);
				}
			}
		}
		if (gunSound == null) {
			return false;
		}
		try {
			return (boolean) gunSound.invoke(from, gunId, sound, range, volume, pitch);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code Blueprints.stack(String, int)} and {@code Blueprints.shapeOf(ItemStack)}. */
	private static java.lang.invoke.@Nullable MethodHandle blueprintStack, blueprintShape;
	private static boolean lookedForBlueprints;

	private static void lookForBlueprints() {
		if (lookedForBlueprints) {
			return;
		}
		lookedForBlueprints = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> blueprints = Class.forName("com.jaymospowers.tinkering.smithing.Blueprints");
			blueprintStack = java.lang.invoke.MethodHandles.publicLookup().findStatic(blueprints, "stack",
				java.lang.invoke.MethodType.methodType(net.minecraft.world.item.ItemStack.class, String.class, int.class));
			blueprintShape = java.lang.invoke.MethodHandles.publicLookup().findStatic(blueprints, "shapeOf",
				java.lang.invoke.MethodType.methodType(String.class, net.minecraft.world.item.ItemStack.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' blueprints", e);
		}
	}

	/** A fresh smith's blueprint (Jaymo's Powers) for {@code shape} ("frontier/templar"), or empty without Powers. */
	public static net.minecraft.world.item.ItemStack blueprint(String shape) {
		lookForBlueprints();
		if (blueprintStack == null) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
		try {
			return (net.minecraft.world.item.ItemStack) blueprintStack.invoke(shape, 0);
		} catch (Throwable e) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
	}

	/** The shape {@code stack} is a blueprint of, or "" (not one, or no Powers). */
	public static String blueprintShape(net.minecraft.world.item.ItemStack stack) {
		lookForBlueprints();
		if (blueprintShape == null) {
			return "";
		}
		try {
			return (String) blueprintShape.invoke(stack);
		} catch (Throwable e) {
			return "";
		}
	}

	/** (Bronze and Sellswords p3) Powers' {@code PikeBrace}: {@code isPike}, {@code impale} and {@code guardPike}. */
	private static java.lang.invoke.@Nullable MethodHandle pikeIs, pikeImpale, pikeMake;
	private static boolean lookedForPikes;

	private static void lookForPikes() {
		if (lookedForPikes) {
			return;
		}
		lookedForPikes = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> brace = Class.forName("com.jaymospowers.tinkering.PikeBrace");
			var lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> stack = net.minecraft.world.item.ItemStack.class, living = net.minecraft.world.entity.LivingEntity.class;
			pikeIs = lookup.findStatic(brace, "isPike", java.lang.invoke.MethodType.methodType(boolean.class, stack));
			pikeImpale = lookup.findStatic(brace, "impale", java.lang.invoke.MethodType.methodType(boolean.class, living, living));
			pikeMake = lookup.findStatic(brace, "guardPike", java.lang.invoke.MethodType.methodType(stack, String.class, String.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' pike", e);
		}
	}

	/** A Tinker Station pike (Powers); false without Powers. */
	public static boolean isForgedPike(net.minecraft.world.item.ItemStack stack) {
		lookForPikes();
		try {
			return pikeIs != null && !stack.isEmpty() && (boolean) pikeIs.invoke(stack);
		} catch (Throwable e) {
			return false;
		}
	}

	/** {@code holder}'s set pike impales {@code foe} as it comes on (Powers' {@code PikeBrace.impale}); false if it didn't. */
	public static boolean pikeImpale(net.minecraft.world.entity.LivingEntity holder, net.minecraft.world.entity.LivingEntity foe) {
		lookForPikes();
		try {
			return pikeImpale != null && (boolean) pikeImpale.invoke(holder, foe);
		} catch (Throwable e) {
			return false;
		}
	}

	/** A guard's Tinker Station pike: a blade of {@code blade} on tough handles of {@code handle}; empty without Powers. */
	static net.minecraft.world.item.ItemStack forgedPike(String blade, String handle) {
		lookForPikes();
		try {
			return pikeMake == null ? net.minecraft.world.item.ItemStack.EMPTY : (net.minecraft.world.item.ItemStack) pikeMake.invoke(blade, handle);
		} catch (Throwable e) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
	}

	/** (medieval picks) Powers' {@code RealmPatterns}: {@code mark}, {@code warArm}, {@code warArms} and {@code patternOf}. */
	private static java.lang.invoke.@Nullable MethodHandle realmMark, realmArm, realmArms, realmPattern;
	private static boolean lookedForRealms;
	private static java.util.@Nullable List<String> warArms;

	private static void lookForRealms() {
		if (lookedForRealms) {
			return;
		}
		lookedForRealms = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> realms = Class.forName("com.jaymospowers.tinkering.smithing.RealmPatterns");
			var lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> stack = net.minecraft.world.item.ItemStack.class;
			realmMark = lookup.findStatic(realms, "mark", java.lang.invoke.MethodType.methodType(stack, stack, String.class));
			realmArm = lookup.findStatic(realms, "warArm", java.lang.invoke.MethodType.methodType(stack, String.class, String.class));
			realmArms = lookup.findStatic(realms, "warArms", java.lang.invoke.MethodType.methodType(java.util.List.class));
			realmPattern = lookup.findStatic(realms, "patternOf", java.lang.invoke.MethodType.methodType(stack, stack));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' realm designs", e);
		}
	}

	/** {@code stack} made the realm's make (a realm tag, {@link HeraldryWear#realmTag}); unchanged without Powers. */
	static net.minecraft.world.item.ItemStack realmMarked(net.minecraft.world.item.ItemStack stack, String realm) {
		lookForRealms();
		try {
			return realmMark == null ? stack : (net.minecraft.world.item.ItemStack) realmMark.invoke(stack, realm);
		} catch (Throwable e) {
			return stack;
		}
	}

	/** A finished war arm with this head (a weapon part), the realm's make; empty without Powers or its weapon. */
	static net.minecraft.world.item.ItemStack realmArm(String part, String realm) {
		lookForRealms();
		try {
			return realmArm == null ? net.minecraft.world.item.ItemStack.EMPTY : (net.minecraft.world.item.ItemStack) realmArm.invoke(part, realm);
		} catch (Throwable e) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
	}

	/** The weapon heads a realm may keep as its war arm (those whose weapons are in the game), or none without Powers. */
	@SuppressWarnings("unchecked")
	static java.util.List<String> realmArms() {
		lookForRealms();
		if (warArms == null) {
			try {
				warArms = realmArms == null ? java.util.List.of() : java.util.List.copyOf((java.util.List<String>) realmArms.invoke());
			} catch (Throwable e) {
				warArms = java.util.List.of();
			}
		}
		return warArms;
	}

	/** The captured pattern a realm's marked piece gives, or empty (not one, or no Powers). */
	static net.minecraft.world.item.ItemStack realmPattern(net.minecraft.world.item.ItemStack piece) {
		lookForRealms();
		try {
			return realmPattern == null ? net.minecraft.world.item.ItemStack.EMPTY : (net.minecraft.world.item.ItemStack) realmPattern.invoke(piece);
		} catch (Throwable e) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
	}

	/** Powers' {@code ClashFx.sparks(ServerLevel, Vec3, Vec3, int, float)} and {@code ClashFx.met(...)}. */
	private static java.lang.invoke.@Nullable MethodHandle clashSparks, clashMet;
	private static boolean lookedForClash;

	private static void lookForClash() {
		if (lookedForClash) {
			return;
		}
		lookedForClash = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> fx = Class.forName("com.jaymospowers.combat.ClashFx");
			clashSparks = java.lang.invoke.MethodHandles.publicLookup().findStatic(fx, "sparks", java.lang.invoke.MethodType.methodType(void.class,
				net.minecraft.server.level.ServerLevel.class, net.minecraft.world.phys.Vec3.class, net.minecraft.world.phys.Vec3.class, int.class, float.class));
			clashMet = java.lang.invoke.MethodHandles.publicLookup().findStatic(fx, "met", java.lang.invoke.MethodType.methodType(void.class,
				net.minecraft.server.level.ServerLevel.class, LivingEntity.class, net.minecraft.world.item.ItemStack.class, LivingEntity.class,
				net.minecraft.world.phys.Vec3.class, int.class, float.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' clash sparks", e);
		}
	}

	/**
	 * Andy: "when swords clash or when parries occur there should be particle sparks". Jaymo's Powers' shower of hot
	 * sparks at {@code at}, thrown across {@code line} (the way the blow ran): {@code count} of them, {@code scale} big.
	 * False without Powers, and the caller draws its old vanilla sparks.
	 */
	public static boolean clashSparks(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, net.minecraft.world.phys.Vec3 line,
		int count, float scale) {
		lookForClash();
		if (clashSparks == null) {
			return false;
		}
		try {
			clashSparks.invoke(level, at, line, count, scale);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * {@code attacker}'s blow met {@code defender}'s {@code guard} (a blade or a shield): Jaymo's Powers' sparks if steel
	 * met steel, shards of wood ({@code chips}) off a wooden shield. False without Powers.
	 */
	public static boolean guardMet(net.minecraft.server.level.ServerLevel level, LivingEntity defender, net.minecraft.world.item.ItemStack guard,
		LivingEntity attacker, int sparks, float scale, int chips) {
		lookForClash();
		if (clashMet == null) {
			return false;
		}
		try {
			clashMet.invoke(level, defender, guard, attacker, (net.minecraft.world.phys.Vec3)null, sparks, scale, chips);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	/** (PvP indicator) Powers' {@code IncomingBlows.aimed(LivingEntity, LivingEntity, int, boolean)}. */
	private static java.lang.invoke.@Nullable MethodHandle incoming;
	private static boolean lookedForIncoming;

	/**
	 * (PvP indicator) Andy: "is it possible to add an indicator for pvp? as of right now it is hard to parry or defend at
	 * all". A fighter's swing or a gunner's aim at a player shows Powers' incoming-blow cue round that player's crosshair:
	 * from the side it comes, closing as it lands in {@code ticks}, red when {@code heavy}. Nothing without Powers.
	 */
	public static void tellIncoming(LivingEntity attacker, LivingEntity target, int ticks, boolean heavy) {
		if (!lookedForIncoming) {
			lookedForIncoming = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					incoming = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.combat.IncomingBlows"), "aimed",
						java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, LivingEntity.class, int.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' incoming-blow cue", e);
				}
			}
		}
		if (incoming == null) {
			return;
		}
		try {
			incoming.invoke(attacker, target, ticks, heavy);
		} catch (Throwable ignored) {
			// the cue is only a nicety
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle lineFor, tellLine, untell;
	private static boolean lookedForLines;

	private static void lookForLines() {
		if (lookedForLines) {
			return;
		}
		lookedForLines = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> tells = Class.forName("com.jaymospowers.combat.AttackTells");
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			lineFor = lookup.findStatic(tells, "lineFor", java.lang.invoke.MethodType.methodType(int.class, Mob.class, LivingEntity.class, long.class));
			tellLine = lookup.findStatic(tells, "tellLine", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class,
				LivingEntity.class, LivingEntity.class, int.class, boolean.class, int.class));
			untell = lookup.findStatic(tells, "cancel", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			lineFor = null;
			tellLine = null;
			untell = null;
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' blow lines", e);
		}
	}

	private static boolean lookedForThrown, lookedForAim, lookedForFlail;
	private static java.lang.invoke.@Nullable MethodHandle thrownNew, aimLine, npcFlail;

	/**
	 * (Andy 2026-12-16, w2) A weapon thrown by {@code thrower} as Powers throws one ({@code armory/ThrownWeapon}: it flies the
	 * item itself, spinning or point first, hits for its own thrown damage and lies where it lands), not yet shot nor added to
	 * the world; null without Powers.
	 */
	public static net.minecraft.world.entity.projectile.@Nullable Projectile thrownWeapon(net.minecraft.server.level.ServerLevel level,
		LivingEntity thrower, net.minecraft.world.item.ItemStack stack) {
		if (!lookedForThrown) {
			lookedForThrown = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> thrown = Class.forName("com.jaymospowers.armory.ThrownWeapon");
					thrownNew = java.lang.invoke.MethodHandles.publicLookup().findConstructor(thrown, java.lang.invoke.MethodType.methodType(void.class,
						net.minecraft.world.level.Level.class, LivingEntity.class, net.minecraft.world.item.ItemStack.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' thrown weapon", e);
				}
			}
		}
		if (thrownNew == null) {
			return null;
		}
		try {
			return (net.minecraft.world.entity.projectile.Projectile) thrownNew.invoke(level, thrower, stack.copyWithCount(1));
		} catch (Throwable e) {
			return null;
		}
	}

	/**
	 * (w11) {@code mob}'s blow comes on {@code line} (Powers' guard stances: -1 low, 0 middle, 1 high) until {@code landsAt}, as
	 * {@link #lineFor} sets it but on a line the weapon decides (a flail's always overhead). False without Powers.
	 */
	public static boolean aimLine(LivingEntity mob, int line, long landsAt) {
		if (!lookedForAim) {
			lookedForAim = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					aimLine = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.combat.GuardStances"), "aim",
						java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, int.class, long.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' guard stance aim", e);
				}
			}
		}
		if (aimLine == null) {
			return false;
		}
		try {
			aimLine.invoke(mob, line, landsAt);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * (w11) {@code mob} whirls its flail from {@code from} and brings it down on {@code target} at {@code hitAt} (game times):
	 * Powers draws the chain and ball ({@code armory/NpcFlail}). Nothing without Powers.
	 */
	public static void npcFlail(Mob mob, long from, long hitAt, int target) {
		if (!lookedForFlail) {
			lookedForFlail = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					npcFlail = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.armory.NpcFlail"), "swing",
						java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, long.class, long.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' NPC flail", e);
				}
			}
		}
		if (npcFlail != null) {
			try {
				npcFlail.invoke(mob, from, hitAt, target);
			} catch (Throwable ignored) {
				// only the look of it is lost
			}
		}
	}

	/** Whether Jaymo's Powers shows the lines of blows (its guard stances): {@link #lineFor} and {@link #tellLine} work. */
	public static boolean blowLines() {
		lookForLines();
		return lineFor != null && tellLine != null;
	}

	/**
	 * (Andy, 2026-12-15: a sparring guard's blows were unreadable) The line {@code mob}'s blow at {@code target} comes on,
	 * picked now and held till {@code landsAt} (game time), as Powers' guard stances read it (Powers' {@code AttackTells.lineFor});
	 * {@link Integer#MIN_VALUE} without Powers.
	 */
	public static int lineFor(Mob mob, LivingEntity target, long landsAt) {
		lookForLines();
		if (lineFor == null) {
			return Integer.MIN_VALUE;
		}
		try {
			return (int)lineFor.invoke(mob, target, landsAt);
		} catch (Throwable e) {
			return Integer.MIN_VALUE;
		}
	}

	// ---- (Andy's picks t1-t2, 2026-12-22) a blow's line and side from the swing it throws: Powers' SwingPaths ---------------

	private static boolean lookedForPaths;
	private static java.lang.invoke.@Nullable MethodHandle lineForSwing, wantedLine, swingLine, swingSide, nextSide;

	private static void lookForPaths() {
		if (lookedForPaths) {
			return;
		}
		lookedForPaths = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> tells = Class.forName("com.jaymospowers.combat.AttackTells");
			lineForSwing = lookup.findStatic(tells, "lineForSwing", java.lang.invoke.MethodType.methodType(int.class, Mob.class, LivingEntity.class,
				long.class, String.class, boolean.class));
			wantedLine = lookup.findStatic(tells, "wantedLine", java.lang.invoke.MethodType.methodType(int.class, Mob.class, LivingEntity.class));
			Class<?> paths = Class.forName("com.jaymospowers.combat.SwingPaths");
			java.lang.invoke.MethodType of = java.lang.invoke.MethodType.methodType(int.class, String.class, boolean.class);
			swingLine = lookup.findStatic(paths, "lineOf", of);
			swingSide = lookup.findStatic(paths, "sideOf", of);
			nextSide = lookup.findStatic(Class.forName("com.jaymospowers.combat.Sides"), "npcNext",
				java.lang.invoke.MethodType.methodType(int.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			lineForSwing = null;
			wantedLine = null;
			swingLine = null;
			swingSide = null;
			nextSide = null;
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' swing paths", e);
		}
	}

	/**
	 * (Powers' {@code AttackTells.lineForSwing}) {@code mob}'s blow at {@code target} comes on the line and from the side of
	 * the swing it throws ({@code animation}, {@code mirrored} for an off hand's blade) until {@code landsAt}; returns the
	 * line. Without the swing paths, as {@link #lineFor}; {@link Integer#MIN_VALUE} without Powers.
	 */
	public static int lineForSwing(Mob mob, LivingEntity target, long landsAt, String animation, boolean mirrored) {
		lookForPaths();
		if (lineForSwing == null) {
			return lineFor(mob, target, landsAt);
		}
		try {
			return (int) lineForSwing.invoke(mob, target, landsAt, animation, mirrored);
		} catch (Throwable e) {
			return lineFor(mob, target, landsAt);
		}
	}

	/** (Powers' {@code AttackTells.wantedLine}) The line {@code mob} wants its next swing at {@code target} on, or {@link Integer#MIN_VALUE} for any. */
	public static int wantedLine(Mob mob, LivingEntity target) {
		lookForPaths();
		if (wantedLine == null) {
			return Integer.MIN_VALUE;
		}
		try {
			return (int) wantedLine.invoke(mob, target);
		} catch (Throwable e) {
			return Integer.MIN_VALUE;
		}
	}

	/** (Powers' {@code SwingPaths.lineOf}) The line a swing playing {@code animation} comes on, or {@link Integer#MIN_VALUE} without Powers. */
	public static int swingLine(@Nullable String animation, boolean mirrored) {
		lookForPaths();
		if (swingLine == null || animation == null) {
			return Integer.MIN_VALUE;
		}
		try {
			return (int) swingLine.invoke(animation, mirrored);
		} catch (Throwable e) {
			return Integer.MIN_VALUE;
		}
	}

	/** (Powers' {@code SwingPaths.sideOf}) The side ({@link #SIDE_UP} and on) a swing playing {@code animation} starts on, or {@link Integer#MIN_VALUE}. */
	public static int swingSide(@Nullable String animation, boolean mirrored) {
		lookForPaths();
		if (swingSide == null || animation == null) {
			return Integer.MIN_VALUE;
		}
		try {
			return (int) swingSide.invoke(animation, mirrored);
		} catch (Throwable e) {
			return Integer.MIN_VALUE;
		}
	}

	/** (Powers' {@code Sides.npcNext}) The side ({@link #SIDE_LEFT} or {@link #SIDE_RIGHT}) {@code body}'s weapon is on now, or {@link Integer#MIN_VALUE}. */
	public static int nextSide(LivingEntity body) {
		lookForPaths();
		if (nextSide == null) {
			return Integer.MIN_VALUE;
		}
		try {
			return (int) nextSide.invoke(body);
		} catch (Throwable e) {
			return Integer.MIN_VALUE;
		}
	}

	/**
	 * A blow's tell on its {@code line} (Powers' {@code AttackTells.tellLine}): the star at the line's height, the line's
	 * shape (up arrow, down arrow, straight line), and the incoming cue on {@code target}'s crosshair, landing in {@code windup}
	 * ticks. False without Powers.
	 */
	public static boolean tellLine(net.minecraft.server.level.ServerLevel level, LivingEntity mob, LivingEntity target, int line, boolean heavy, int windup) {
		lookForLines();
		if (tellLine == null) {
			return false;
		}
		try {
			tellLine.invoke(level, mob, target, line, heavy, windup);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	/** A blow drawn back unlanded: its star and shape go at once (Powers' {@code AttackTells.cancel}). */
	public static void untell(LivingEntity mob) {
		lookForLines();
		if (untell != null) {
			try {
				untell.invoke(mob);
			} catch (Throwable ignored) {
				// only the star lingers
			}
		}
	}

	/** Powers' {@code MountClimb.begin(Player, Entity)}. */
	private static java.lang.invoke.@Nullable MethodHandle climbOn;
	private static boolean lookedForClimb;

	/**
	 * A second rider climbing up behind the first: Jaymo's Powers plays the climb and seats them at its end. True if it took
	 * the ride over (the caller mustn't start it); false without Powers, or for a mount it doesn't climb.
	 */
	public static boolean climbOn(Player player, net.minecraft.world.entity.Entity mount) {
		if (!lookedForClimb) {
			lookedForClimb = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					climbOn = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.MountClimb"),
						"begin", java.lang.invoke.MethodType.methodType(boolean.class, Player.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' mount climb", e);
				}
			}
		}
		if (climbOn == null) {
			return false;
		}
		try {
			return (boolean)climbOn.invoke(player, mount);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (Andy, 2026-11-01) Powers' {@code ZFighterFakeMoon.shines(ServerLevel, Entity)}. */
	private static java.lang.invoke.@Nullable MethodHandle falseMoon;
	private static boolean lookedForMoon;

	/**
	 * (Andy, 2026-11-01) Whether a Z Fighter's false moon (a great ball of ki thrown up into the night) shines on
	 * {@code entity}: it takes the wolf's curse like a full moon. False without Powers.
	 */
	public static boolean falseMoon(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.Entity entity) {
		if (!lookedForMoon) {
			lookedForMoon = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					falseMoon = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterFakeMoon"),
						"shines", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerLevel.class,
							net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' false moon", e);
				}
			}
		}
		if (falseMoon == null) {
			return false;
		}
		try {
			return (boolean)falseMoon.invoke(level, entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * (0.7.184) Takes {@code target}'s head off as Jaymo's Powers' dismemberment does (a headless mob may stagger on a while,
	 * a skeleton fights on, anything else drops), {@code by} its killer, and nails the head to the wall at {@code wall},
	 * facing {@code yaw}. False without Powers, or if it has no head to lose.
	 */
	public static boolean beheadPinned(net.minecraft.world.entity.LivingEntity target, net.minecraft.world.entity.@Nullable LivingEntity by,
		net.minecraft.world.phys.Vec3 wall, float yaw) {
		if (!lookedForDismember) {
			lookedForDismember = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					beheadPinned = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Dismember"), "beheadPinned",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.LivingEntity.class,
							net.minecraft.world.entity.LivingEntity.class, net.minecraft.world.phys.Vec3.class, float.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' dismemberment", e);
				}
			}
		}
		if (beheadPinned == null) {
			return false;
		}
		try {
			return (boolean)beheadPinned.invoke(target, by, wall, yaw);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * Powers' {@code HeritageMoves.npcSunflare(LivingEntity, LivingEntity, boolean)}, {@code npcThunderclap(LivingEntity,
	 * LivingEntity, boolean)}, {@code npcWoodPath(LivingEntity, Vec3, double)} and {@code npcWalking(LivingEntity)}.
	 */
	private static java.lang.invoke.@Nullable MethodHandle npcSunflare, npcThunderclap, npcWoodPath, npcWalking;
	private static boolean lookedForBloodHolds;

	private static void lookForBloodHolds() {
		if (lookedForBloodHolds) {
			return;
		}
		lookedForBloodHolds = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> moves = Class.forName("com.jaymospowers.power.heritage.HeritageMoves");
			java.lang.invoke.MethodType type = java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, LivingEntity.class, boolean.class);
			npcSunflare = java.lang.invoke.MethodHandles.publicLookup().findStatic(moves, "npcSunflare", type);
			npcThunderclap = java.lang.invoke.MethodHandles.publicLookup().findStatic(moves, "npcThunderclap", type);
			npcWoodPath = java.lang.invoke.MethodHandles.publicLookup().findStatic(moves, "npcWoodPath",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, net.minecraft.world.phys.Vec3.class, double.class));
			npcWalking = java.lang.invoke.MethodHandles.publicLookup().findStatic(moves, "npcWalking",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' heritage holds for villagers", e);
		}
	}

	/** A Dawnborn villager's Sunflare (Powers' left hold, {@link NpcKits}). False without Powers, or by night. */
	public static boolean npcSunflare(LivingEntity caster, @Nullable LivingEntity foe, boolean awakened) {
		lookForBloodHolds();
		if (npcSunflare == null) {
			return false;
		}
		try {
			return (boolean)npcSunflare.invoke(caster, foe, awakened);
		} catch (Throwable e) {
			return false;
		}
	}

	/** A Stormborn villager's Thunderclap on {@code foe} (Powers' left hold, {@link NpcKits}). False without Powers, or with no sky. */
	public static boolean npcThunderclap(LivingEntity caster, LivingEntity foe, boolean awakened) {
		lookForBloodHolds();
		if (npcThunderclap == null) {
			return false;
		}
		try {
			return (boolean)npcThunderclap.invoke(caster, foe, awakened);
		} catch (Throwable e) {
			return false;
		}
	}

	/** A Sylvan villager's wood path, straight for {@code to} through the trees (Powers' left hold, {@link NpcKits}). False without Powers. */
	public static boolean npcWoodPath(LivingEntity caster, net.minecraft.world.phys.Vec3 to, double speed) {
		lookForBloodHolds();
		if (npcWoodPath == null) {
			return false;
		}
		try {
			return (boolean)npcWoodPath.invoke(caster, to, speed);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether a Sylvan villager is on a wood path now. */
	public static boolean npcWalking(LivingEntity caster) {
		lookForBloodHolds();
		if (npcWalking == null) {
			return false;
		}
		try {
			return (boolean)npcWalking.invoke(caster);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code FrostBeam.npcBeam(LivingEntity, LivingEntity, boolean, int, boolean)} and {@code npcBeaming(LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle npcBeam, npcBeaming;
	private static boolean lookedForBeam;

	private static void lookForBeam() {
		if (lookedForBeam) {
			return;
		}
		lookedForBeam = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> beam = Class.forName("com.jaymospowers.power.zfighter.FrostBeam");
			npcBeam = java.lang.invoke.MethodHandles.publicLookup().findStatic(beam, "npcBeam",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, LivingEntity.class, boolean.class, int.class, boolean.class));
			npcBeaming = java.lang.invoke.MethodHandles.publicLookup().findStatic(beam, "npcBeaming",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' beam for villagers", e);
		}
	}

	/**
	 * A villager's beam at {@code foe} for {@code ticks}: an awakened Frostborn's white one from the hand, or a vampire's red
	 * {@code gaze} from both eyes (Powers' FrostBeam, {@link NpcKits}, {@link NpcVampires}). False without Powers.
	 */
	public static boolean npcBeam(LivingEntity caster, LivingEntity foe, boolean gaze, int ticks, boolean awakened) {
		lookForBeam();
		if (npcBeam == null) {
			return false;
		}
		try {
			return (boolean)npcBeam.invoke(caster, foe, gaze, ticks, awakened);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether a villager's beam is out now. */
	public static boolean npcBeaming(LivingEntity caster) {
		lookForBeam();
		if (npcBeaming == null) {
			return false;
		}
		try {
			return (boolean)npcBeaming.invoke(caster);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code Dismember.laser(LivingEntity, LivingEntity, Vec3, Vec3, double)}. */
	private static java.lang.invoke.@Nullable MethodHandle laser;
	private static boolean lookedForLaser;

	/**
	 * Andy (2026-12-01): "lasers should now take off limbs on contact, but not the head unless downed". A laser's line from
	 * {@code from} to {@code to} ({@code radius} either side) takes off every limb of {@code target} it touches, and the head
	 * only if {@code target} is downed, by Jaymo's Powers' dismemberment. False without Powers, or if nothing came off.
	 */
	public static boolean laser(net.minecraft.world.entity.LivingEntity target, net.minecraft.world.entity.@Nullable LivingEntity by,
		net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to, double radius) {
		if (!lookedForLaser) {
			lookedForLaser = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					laser = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Dismember"), "laser",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.LivingEntity.class,
							net.minecraft.world.entity.LivingEntity.class, net.minecraft.world.phys.Vec3.class, net.minecraft.world.phys.Vec3.class,
							double.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' laser cuts", e);
				}
			}
		}
		if (laser == null) {
			return false;
		}
		try {
			return (boolean)laser.invoke(target, by, from, to, radius);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code UndeadLeaps.leap(Mob, Vec3, Vec3)}. */
	private static java.lang.invoke.@Nullable MethodHandle undeadLeap;
	private static boolean lookedForUndeadLeap;

	/**
	 * How much of a clean jump {@code mob} puts into its gap jump from {@code from} to {@code to} ({@link GapJumps}): Powers'
	 * clumsy undead (a zombie mostly comes up short, a skeleton half the time; 0 for a zombie already stuck in a gap). 1
	 * without Powers.
	 */
	public static double undeadLeap(net.minecraft.world.entity.Mob mob, net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 to) {
		if (!lookedForUndeadLeap) {
			lookedForUndeadLeap = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					undeadLeap = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.UndeadLeaps"), "leap",
						java.lang.invoke.MethodType.methodType(double.class, net.minecraft.world.entity.Mob.class, net.minecraft.world.phys.Vec3.class,
							net.minecraft.world.phys.Vec3.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' clumsy undead (older Powers?)", e);
				}
			}
		}
		if (undeadLeap == null) {
			return 1.0;
		}
		try {
			return (double)undeadLeap.invoke(mob, from, to);
		} catch (Throwable e) {
			return 1.0;
		}
	}

	/** Powers' {@code SeveredPart.takeHead(LivingEntity, UUID, double)}. */
	private static java.lang.invoke.@Nullable MethodHandle takeHead;
	private static boolean lookedForTakeHead;

	/**
	 * {@code taker} picks up player {@code owner}'s own severed head lying loose within {@code reach} (it's gone from the
	 * ground). False if there's none, or without Powers.
	 */
	public static boolean takeHead(LivingEntity taker, java.util.UUID owner, double reach) {
		if (!lookedForTakeHead) {
			lookedForTakeHead = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					takeHead = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.SeveredPart"), "takeHead",
						java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, java.util.UUID.class, double.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' severed heads", e);
				}
			}
		}
		if (takeHead == null) {
			return false;
		}
		try {
			return (boolean)takeHead.invoke(taker, owner, reach);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code Treatment.tendAll(LivingEntity, boolean)}. */
	private static java.lang.invoke.@Nullable MethodHandle tendAll;
	private static boolean lookedForTend;

	/**
	 * (0.7.224) Another's hands on {@code body}: every hurt part dressed with a rag (or a linen bandage), every break
	 * splinted, by Powers' wounds. How many parts were seen to; -1 without Powers (or an older one).
	 */
	public static int tendAll(net.minecraft.world.entity.LivingEntity body, boolean rag) {
		if (!lookedForTend) {
			lookedForTend = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					tendAll = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Treatment"), "tendAll",
						java.lang.invoke.MethodType.methodType(int.class, net.minecraft.world.entity.LivingEntity.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' treatment (older Powers?)", e);
				}
			}
		}
		if (tendAll == null) {
			return -1;
		}
		try {
			return (int)tendAll.invoke(body, rag);
		} catch (Throwable e) {
			return -1;
		}
	}

	/**
	 * (0.7.169) Blood drops of this colour (RGB) and size for {@code sendParticles}: Jaymo's Powers' still blood fleck
	 * (Andy: blood mustn't shimmer like redstone dust), or vanilla dust of that colour without Powers. (0.7.646) In its own
	 * colour (Powers' {@code BloodParticles.fleck}); Andy: "no redstone textures".
	 */
	public static ParticleOptions blood(int color, float size) {
		if (!lookedForBlood) {
			lookedForBlood = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					bloodFleckOf = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.blood.BloodParticles"),
						"fleck", java.lang.invoke.MethodType.methodType(Class.forName("com.jaymospowers.core.blood.BloodParticles$Fleck"), int.class,
							float.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' coloured blood fleck (older Powers?): blood is plain red", e);
				}
				if (net.minecraft.core.registries.BuiltInRegistries.PARTICLE_TYPE.getValue(Identifier.fromNamespaceAndPath("jaymospowers",
					"blood_fleck_red")) instanceof net.minecraft.core.particles.SimpleParticleType fleck) {
					bloodFleck = fleck;
				}
			}
		}
		if (bloodFleckOf != null) {
			try {
				return (ParticleOptions) bloodFleckOf.invoke(color, size);
			} catch (Throwable e) {
				bloodFleckOf = null;
			}
		}
		return bloodFleck != null ? bloodFleck : new net.minecraft.core.particles.DustParticleOptions(color, size);
	}

	/** (0.7.498) Powers' {@code Baubles.belt(Player)} and {@code Baubles.setBelt(ServerPlayer, ItemStack)}: where the coin purse hangs. */
	private static java.lang.invoke.@Nullable MethodHandle getBelt, putBelt;
	private static boolean lookedForBelt;

	private static void lookForBelt() {
		if (lookedForBelt) {
			return;
		}
		lookedForBelt = true;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> baubles = Class.forName("com.jaymospowers.baubles.Baubles");
				getBelt = java.lang.invoke.MethodHandles.publicLookup().findStatic(baubles, "belt",
					java.lang.invoke.MethodType.methodType(net.minecraft.world.item.ItemStack.class, Player.class));
				putBelt = java.lang.invoke.MethodHandles.publicLookup().findStatic(baubles, "setBelt",
					java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, net.minecraft.world.item.ItemStack.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' belt slot (older Powers?)", e);
				getBelt = null;
				putBelt = null;
			}
		}
	}

	/**
	 * (0.7.498) What {@code player} wears in Powers' belt slot (the live stack, so a purse changed in place is changed), or an
	 * empty stack without Powers or an older one.
	 */
	public static net.minecraft.world.item.ItemStack belt(Player player) {
		lookForBelt();
		if (getBelt == null) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
		try {
			return (net.minecraft.world.item.ItemStack)getBelt.invoke(player);
		} catch (Throwable e) {
			return net.minecraft.world.item.ItemStack.EMPTY;
		}
	}

	/** (0.7.498) Puts {@code stack} in {@code player}'s belt slot (it must fit there; the hip is redrawn). Nothing without Powers. */
	public static void setBelt(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.item.ItemStack stack) {
		lookForBelt();
		if (putBelt == null) {
			return;
		}
		try {
			putBelt.invoke(player, stack);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't set the belt slot", e);
		}
	}

	/** (Havens patch 5) Powers' {@code Baubles.worn(Player)}. */
	private static java.lang.invoke.@Nullable MethodHandle wornBaubles;
	private static boolean lookedForBaubles;

	/**
	 * (Havens patch 5) What {@code player} wears in Jaymo's Powers' bauble slots (server), empty stacks and all; an empty
	 * list without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static java.util.List<net.minecraft.world.item.ItemStack> baubles(Player player) {
		if (!lookedForBaubles) {
			lookedForBaubles = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					wornBaubles = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.baubles.Baubles"), "worn",
						java.lang.invoke.MethodType.methodType(java.util.List.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' baubles (older Powers?)", e);
				}
			}
		}
		if (wornBaubles == null) {
			return java.util.List.of();
		}
		try {
			return (java.util.List<net.minecraft.world.item.ItemStack>)wornBaubles.invoke(player);
		} catch (Throwable e) {
			return java.util.List.of();
		}
	}

	/** Powers' {@code Baubles.worn}, {@code Baubles.setWorn}, {@code Baubles.fits} and the charm slot's index. */
	private static java.lang.invoke.@Nullable MethodHandle charmWorn, charmSet, charmFits;
	private static int charmSlot = -1;
	private static boolean lookedForCharm;

	/**
	 * Puts {@code stack} in {@code player}'s Jaymo's Powers charm slot if that slot is empty and takes it. False (and
	 * nothing done) when it's taken, the stack doesn't fit, or there's no Powers.
	 */
	public static boolean wearCharm(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.item.ItemStack stack) {
		if (!lookedForCharm) {
			lookedForCharm = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> baubles = Class.forName("com.jaymospowers.baubles.Baubles");
					var lookup = java.lang.invoke.MethodHandles.publicLookup();
					charmWorn = lookup.findStatic(baubles, "worn", java.lang.invoke.MethodType.methodType(java.util.List.class, Player.class));
					charmSet = lookup.findStatic(baubles, "setWorn", java.lang.invoke.MethodType.methodType(void.class,
						net.minecraft.server.level.ServerPlayer.class, java.util.List.class));
					charmFits = lookup.findStatic(baubles, "fits", java.lang.invoke.MethodType.methodType(boolean.class, int.class,
						net.minecraft.world.item.ItemStack.class));
					Object[] slots = (Object[])baubles.getField("SLOTS").get(null);
					for (int i = 0; i < slots.length; i++) {
						if (slots[i] instanceof Enum<?> kind && kind.name().equals("CHARM")) {
							charmSlot = i;
							break;
						}
					}
				} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' charm slot (older Powers?)", e);
					charmWorn = null;
				}
			}
		}
		if (charmWorn == null || charmSet == null || charmFits == null || charmSlot < 0) {
			return false;
		}
		try {
			@SuppressWarnings("unchecked")
			java.util.List<net.minecraft.world.item.ItemStack> worn = new java.util.ArrayList<>(
				(java.util.List<net.minecraft.world.item.ItemStack>)charmWorn.invoke(player));
			if (charmSlot >= worn.size() || !worn.get(charmSlot).isEmpty() || !(boolean)charmFits.invoke(charmSlot, stack)) {
				return false;
			}
			worn.set(charmSlot, stack);
			charmSet.invoke(player, worn);
			return true;
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't wear a charm", e);
			return false;
		}
	}

	/** Powers' {@code Smell.smell(Player)}. */
	/** Powers' {@code Stance.low(Player)}: the stance wheel's low crouch. */
	private static java.lang.invoke.@Nullable MethodHandle lowOf;
	private static boolean lookedForLow;

	private static boolean lookedForPuddles;
	private static java.lang.invoke.MethodHandle inPuddle;

	/** Whether {@code body} stands in a rain puddle (Powers' {@code Puddles.standsIn}); false without it. */
	public static boolean inPuddle(net.minecraft.world.entity.LivingEntity body) {
		if (!lookedForPuddles) {
			lookedForPuddles = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					inPuddle = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wet.Puddles"),
						"standsIn", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' puddles (older Powers?)", e);
				}
			}
		}
		if (inPuddle == null) {
			return false;
		}
		try {
			return (boolean) inPuddle.invokeExact(body);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't ask Jaymo's Powers about a puddle", e);
			inPuddle = null;
			return false;
		}
	}

	/** Whether {@code player} holds Jaymo's Powers' low crouch (the stance wheel); false without Powers. */
	public static boolean lowStance(Player player) {
		if (!lookedForLow) {
			lookedForLow = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					lowOf = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Stance"),
						"low", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' stance (older Powers?)", e);
				}
			}
		}
		if (lowOf == null) {
			return false;
		}
		try {
			return (boolean)lowOf.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle proneOf;
	private static boolean lookedForProne;

	/** Whether {@code player} lies prone by Jaymo's Powers' stance wheel or crawl key (on either side); false without Powers. */
	public static boolean prone(Player player) {
		if (!lookedForProne) {
			lookedForProne = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					proneOf = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Crawl"),
						"crawling", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' crawl (older Powers?)", e);
				}
			}
		}
		if (proneOf == null) {
			return false;
		}
		try {
			return (boolean)proneOf.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle smellOf;
	private static boolean lookedForSmell;

	/** How bad {@code player} smells by Jaymo's Powers (0 clean to 100), or 0 without Powers. */
	public static float smell(Player player) {
		if (!lookedForSmell) {
			lookedForSmell = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					smellOf = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wet.Smell"),
						"smell", java.lang.invoke.MethodType.methodType(float.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' smell (older Powers?)", e);
				}
			}
		}
		if (smellOf == null) {
			return 0.0F;
		}
		try {
			return (float)smellOf.invoke(player);
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	/** Powers' {@code ArmourGrime.noticed(LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle grimeSeenOf;
	private static boolean lookedForGrimeSeen;

	/**
	 * The dirt others would notice on {@code body} by Jaymo's Powers (its armour and its own clothes): -1 none, 0 dusty,
	 * 1 muddy, 2 filthy; -1 without Powers (or an older one).
	 */
	public static int grimeSeen(net.minecraft.world.entity.LivingEntity body) {
		if (!lookedForGrimeSeen) {
			lookedForGrimeSeen = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					grimeSeenOf = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wet.ArmourGrime"),
						"noticed", java.lang.invoke.MethodType.methodType(int.class, net.minecraft.world.entity.LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' grime on bodies (older Powers?)", e);
				}
			}
		}
		if (grimeSeenOf == null) {
			return -1;
		}
		try {
			return (int)grimeSeenOf.invoke(body);
		} catch (Throwable e) {
			return -1;
		}
	}

	/** Powers' {@code Bloodied.noticed(LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle bloodSeenOf;
	private static boolean lookedForBloodSeen;

	/**
	 * The blood others would notice on {@code body} by Jaymo's Powers: -1 none, 0 fresh, 1 dried, 2 rotten; -1 without
	 * Powers (or an older one).
	 */
	public static int bloodSeen(net.minecraft.world.entity.LivingEntity body) {
		if (!lookedForBloodSeen) {
			lookedForBloodSeen = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					bloodSeenOf = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.blood.Bloodied"),
						"noticed", java.lang.invoke.MethodType.methodType(int.class, net.minecraft.world.entity.LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' blood on bodies (older Powers?)", e);
				}
			}
		}
		if (bloodSeenOf == null) {
			return -1;
		}
		try {
			return (int)bloodSeenOf.invoke(body);
		} catch (Throwable e) {
			return -1;
		}
	}

	/** Powers' {@code Bloodied.zombieBlood(LivingEntity)} and {@code washZombieBlood(LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle zombieBloodOf, washZombieBloodOf;
	private static boolean lookedForZombieBlood;

	private static void lookForZombieBlood() {
		if (lookedForZombieBlood) {
			return;
		}
		lookedForZombieBlood = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> bloodied = Class.forName("com.jaymospowers.core.blood.Bloodied");
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			zombieBloodOf = lookup.findStatic(bloodied, "zombieBlood",
				java.lang.invoke.MethodType.methodType(float.class, net.minecraft.world.entity.LivingEntity.class));
			washZombieBloodOf = lookup.findStatic(bloodied, "washZombieBlood",
				java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' zombie blood (older Powers?)", e);
		}
	}

	/** How much of a zombie's rotten blood is on {@code body}'s skin or armour, 0 to 1 (Jaymo's Powers); 0 without it. */
	public static float zombieBlood(net.minecraft.world.entity.LivingEntity body) {
		lookForZombieBlood();
		if (zombieBloodOf == null) {
			return 0.0F;
		}
		try {
			return (float)zombieBloodOf.invoke(body);
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	/** Washes every bit of a zombie's blood off {@code body} and its armour (soaked through); true if there was any. */
	public static boolean washZombieBlood(net.minecraft.world.entity.LivingEntity body) {
		lookForZombieBlood();
		if (washZombieBloodOf == null) {
			return false;
		}
		try {
			return (boolean)washZombieBloodOf.invoke(body);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code DivineSense.stayed(Player)}. */
	private static java.lang.invoke.@Nullable MethodHandle stayedDivine;
	private static boolean lookedForStayed;

	/** Whether {@code player} is one of the just who stayed at the Judge (both sides: Powers syncs it); false without Powers. */
	public static boolean stayedDivine(Player player) {
		if (!lookedForStayed) {
			lookedForStayed = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					stayedDivine = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.divine.DivineSense"),
						"stayed", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' stay at the Judge (older Powers?)", e);
				}
			}
		}
		if (stayedDivine == null) {
			return false;
		}
		try {
			return (boolean) stayedDivine.invokeExact(player);
		} catch (Throwable e) {
			stayedDivine = null;
			return false;
		}
	}

	/** Powers' {@code DivineSense.alight(ServerPlayer)}. */
	private static java.lang.invoke.@Nullable MethodHandle alight;
	private static boolean lookedForAlight;

	/** A Divine-born's heritage key: Jaymo's Powers' Alight (the feathers come back). False without Powers, or if it won't have them. */
	public static boolean alight(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForAlight) {
			lookedForAlight = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					alight = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.divine.DivineSense"),
						"alight", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Alight (older Powers?)", e);
				}
			}
		}
		if (alight == null) {
			return false;
		}
		try {
			return (boolean) alight.invokeExact(player);
		} catch (Throwable e) {
			alight = null;
			return false;
		}
	}

	/** Powers' {@code ZFighterReel.reel(ServerPlayer)}. */
	private static java.lang.invoke.@Nullable MethodHandle reel;
	private static boolean lookedForReel;

	/**
	 * (Awakening pick) A Rubber-folk's or a Verdant's stretching grab: the arm shoots out to the foe they look toward and yanks it
	 * to their feet (Jaymo's Powers does the stretch). True if the key was spent on it; false without Powers.
	 */
	public static boolean reel(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForReel) {
			lookedForReel = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					reel = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterReel"),
						"reel", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' stretching grab (older Powers?)", e);
				}
			}
		}
		if (reel == null) {
			return false;
		}
		try {
			return (boolean) reel.invokeExact(player);
		} catch (Throwable e) {
			reel = null;
			return false;
		}
	}

	private static final java.util.Map<String, java.lang.invoke.MethodHandle> SPRINT_MOVES = new java.util.HashMap<>();
	private static final java.util.Set<String> SPRINT_LOOKED = new java.util.HashSet<>();

	/**
	 * (Powerborne picks) A heritage's sprint + heritage key move in Jaymo's Powers (or any other heritage-key move there, such
	 * as a Verdant's regrowth): {@code className.method(ServerPlayer)} returns true if it took the key. False without Powers or if the class isn't there.
	 */
	public static boolean sprintMove(String className, String method, net.minecraft.server.level.ServerPlayer player) {
		String name = className + "#" + method;
		if (SPRINT_LOOKED.add(name) && FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				SPRINT_MOVES.put(name, java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName(className), method,
					java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class)));
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' " + name + " (older Powers?)", e);
			}
		}
		java.lang.invoke.MethodHandle handle = SPRINT_MOVES.get(name);
		if (handle == null) {
			return false;
		}
		try {
			return (boolean) handle.invokeExact(player);
		} catch (Throwable e) {
			SPRINT_MOVES.remove(name);
			return false;
		}
	}

	private static final java.util.Map<String, java.lang.invoke.MethodHandle> INT_MOVES = new java.util.HashMap<>();
	private static final java.util.Set<String> INT_LOOKED = new java.util.HashSet<>();

	/**
	 * (Andy 2026-12-13, the heritage wheel) A number from Jaymo's Powers about {@code player}, such as how many ticks a move
	 * still waits: {@code className.method(ServerPlayer)} returning an int. 0 without Powers or if it isn't there.
	 */
	public static int intMove(String className, String method, net.minecraft.server.level.ServerPlayer player) {
		String name = className + "#" + method;
		if (INT_LOOKED.add(name) && FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				INT_MOVES.put(name, java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName(className), method,
					java.lang.invoke.MethodType.methodType(int.class, net.minecraft.server.level.ServerPlayer.class)));
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' " + name + " (older Powers?)", e);
			}
		}
		java.lang.invoke.MethodHandle handle = INT_MOVES.get(name);
		if (handle == null) {
			return 0;
		}
		try {
			return (int) handle.invokeExact(player);
		} catch (Throwable e) {
			INT_MOVES.remove(name);
			return 0;
		}
	}

	/** Powers' {@code BaublesQuickEquip.shiftClick(Player, Slot)}. */
	private static java.lang.invoke.@Nullable MethodHandle baubleShiftClick;
	private static boolean lookedForBaubleShiftClick;

	/**
	 * Shift-click on an inventory slot of the harness screen holding something wearable as a bauble: one goes on in a free
	 * bauble slot that takes it, as from the survival inventory (Powers' {@code BaublesQuickEquip.shiftClick}). True when
	 * one went on (or, on the client, will); false without Powers.
	 */
	public static boolean quickEquipBauble(Player player, net.minecraft.world.inventory.Slot slot) {
		if (!lookedForBaubleShiftClick) {
			lookedForBaubleShiftClick = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					baubleShiftClick = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.baubles.BaublesQuickEquip"),
						"shiftClick", java.lang.invoke.MethodType.methodType(boolean.class, Player.class, net.minecraft.world.inventory.Slot.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' BaublesQuickEquip.shiftClick (older Powers?)", e);
				}
			}
		}
		if (baubleShiftClick == null) {
			return false;
		}
		try {
			return (boolean) baubleShiftClick.invokeExact(player, slot);
		} catch (Throwable e) {
			baubleShiftClick = null;
			return false;
		}
	}

	/** Powers has the harness as a tab of its worn panel. */
	private static boolean harnessWing;

	/** At start-up, both sides: hands Jaymo's Powers the harness as the second tab of its worn panel ({@code WornWing}). */
	public static void shareHarnessWing() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> wing = Class.forName("com.jaymospowers.baubles.WornWing");
			wing.getMethod("open", net.minecraft.server.level.ServerPlayer.class);
			wing.getField("name").set(null, HarnessWing.NAME);
			wing.getField("hidden").set(null, HarnessWing.IS_HIDDEN);
			wing.getField("toggle").set(null, HarnessWing.TOGGLE);
			wing.getField("title").set(null, HarnessWing.TITLE);
			wing.getField("icon").set(null, HarnessWing.ICON);
			wing.getField("slots").set(null, HarnessWing.SLOTS);
			harnessWing = true;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Couldn't hand Jaymo's Powers the harness tab (older Powers?)", e);
		}
	}

	/** Powers' {@code HandPlace}, once Kingdoms' things are handed to it: get, set, fits, locked, covered, main. */
	private static java.lang.invoke.MethodHandle handGet, handSet, handFits, handLocked, handCovered, handMain;
	private static boolean handPlace;

	/** At start-up, both sides: hands Powers' hands place Kingdoms' gauntlets and hidden blades, so all of it shares one place. */
	public static void shareHandPlace() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> hands = Class.forName("com.jaymospowers.baubles.HandPlace");
			var lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> stack = net.minecraft.world.item.ItemStack.class, server = net.minecraft.server.level.ServerPlayer.class;
			handGet = lookup.findStatic(hands, "get", java.lang.invoke.MethodType.methodType(stack, Player.class));
			handMain = lookup.findStatic(hands, "main", java.lang.invoke.MethodType.methodType(stack, Player.class));
			handSet = lookup.findStatic(hands, "set", java.lang.invoke.MethodType.methodType(void.class, server, stack));
			handFits = lookup.findStatic(hands, "fits", java.lang.invoke.MethodType.methodType(boolean.class, Player.class, stack));
			handLocked = lookup.findStatic(hands, "locked", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
			handCovered = lookup.findStatic(hands, "covered", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
			hands.getField("theirs").set(null, (java.util.function.Function<Player, net.minecraft.world.item.ItemStack>) HandPlace::own);
			hands.getField("theirsFits").set(null, (java.util.function.Predicate<net.minecraft.world.item.ItemStack>) HandPlace::ownFits);
			hands.getField("theirsAllows").set(null, (java.util.function.BiPredicate<Player, net.minecraft.world.item.ItemStack>) HandPlace::allows);
			hands.getField("theirsSet").set(null,
				(java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, net.minecraft.world.item.ItemStack>) HandPlace::setOwn);
			hands.getField("theirsHidden").set(null, (java.util.function.Predicate<Player>) HandPlace::hidden);
			hands.getField("theirsSleeved").set(null, (java.util.function.Predicate<Player>) HandPlace::sleeved);
			handPlace = true;
			try {
				// boxing's pieces are worn one to a wrist, and a hidden blade may share the wrists with one
				Class<?> wrists = Class.forName("com.jaymospowers.boxing.Wrists");
				handWrists = lookup.findStatic(wrists, "bits", java.lang.invoke.MethodType.methodType(int.class, Player.class));
				handWear = lookup.findStatic(hands, "wear", java.lang.invoke.MethodType.methodType(void.class, server, stack));
				handWristRoom = lookup.findStatic(hands, "wristRoom", java.lang.invoke.MethodType.methodType(boolean.class, Player.class, stack));
				hands.getField("theirsWrists").set(null, (java.util.function.ToIntFunction<Player>) player -> HiddenBlade.bits(player) & 3);
				hands.getField("theirsWristItem").set(null, (java.util.function.Predicate<net.minecraft.world.item.ItemStack>) HiddenBlade::is);
				hands.getField("theirsSlot").set(null, (java.util.function.Predicate<net.minecraft.world.inventory.Slot>) HarnessMenu::handsSlot);
				hands.getField("theirsMenu").set(null,
					(java.util.function.Predicate<net.minecraft.world.inventory.AbstractContainerMenu>) menu -> menu instanceof HarnessMenu);
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				handWrists = null;
				handWear = null;
				handWristRoom = null;
				JaymosKingdoms.LOGGER.debug("Jaymo's Powers wears no boxing pieces on the wrists (older Powers?)", e);
			}
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't share the hands' place with Jaymo's Powers (older Powers?)", e);
		}
	}

	/** Powers' boxing pieces on the wrists (Wrists.bits), and its HandPlace.wear; null with an older Powers. */
	private static java.lang.invoke.@Nullable MethodHandle handWrists, handWear, handWristRoom;

	/** Whether {@code stack} would go on a free wrist beside what is on the wrists (Powers' HandPlace.wristRoom); false without it. */
	static boolean handWristRoom(Player player, net.minecraft.world.item.ItemStack stack) {
		if (handWristRoom == null) {
			return false;
		}
		try {
			return (boolean) handWristRoom.invokeExact(player, stack);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	/** The wrists Powers' boxing pieces are on (1 the main, 2 the off); 0 without Powers. */
	public static int handWrists(Player player) {
		if (handWrists == null) {
			return 0;
		}
		try {
			return (int) handWrists.invokeExact(player);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	/** Puts {@code stack} on beside what is on the hands where it can share (Powers' HandPlace.wear); false without it. */
	static boolean handWear(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.item.ItemStack stack) {
		if (handWear == null) {
			return false;
		}
		try {
			handWear.invokeExact(player, stack);
			return true;
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	/** Whether the hands' place is shared with Powers. */
	static boolean handPlace() {
		return handPlace;
	}

	static net.minecraft.world.item.ItemStack handGet(Player player) {
		try {
			return (net.minecraft.world.item.ItemStack) handGet.invokeExact(player);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	/** What {@code player} fights with: the main hand's item or, with it empty, the fist weapon worn on the hands. */
	public static net.minecraft.world.item.ItemStack handMain(Player player) {
		if (!handPlace) {
			return player.getMainHandItem();
		}
		try {
			return (net.minecraft.world.item.ItemStack) handMain.invokeExact(player);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	static void handSet(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.item.ItemStack stack) {
		try {
			handSet.invokeExact(player, stack);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	static boolean handFits(Player player, net.minecraft.world.item.ItemStack stack) {
		try {
			return (boolean) handFits.invokeExact(player, stack);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	static boolean handLocked(Player player) {
		try {
			return (boolean) handLocked.invokeExact(player);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	static boolean handCovered(Player player) {
		try {
			return (boolean) handCovered.invokeExact(player);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	/** Whether the harness is in Powers' worn panel (so it needs no tab of its own on the inventory). */
	public static boolean harnessWing() {
		return harnessWing;
	}

	/** Opens Powers' worn panel on the harness; false without it. */
	static boolean openHarnessWing(net.minecraft.server.level.ServerPlayer player) {
		if (!harnessWing) {
			return false;
		}
		try {
			Class.forName("com.jaymospowers.baubles.WornWing").getMethod("open", net.minecraft.server.level.ServerPlayer.class).invoke(null, player);
			return true;
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't open the worn panel", e);
			return false;
		}
	}

	/** Powers' {@code PowerTrials.questDone(ServerPlayer)}. */
	private static java.lang.invoke.@Nullable MethodHandle questDone;
	private static boolean lookedForQuestDone;

	/** (Awakening pick) A quest finished: Jaymo's Powers gives back one of its power trials' swaps. Nothing without Powers. */
	public static void questDone(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForQuestDone) {
			lookedForQuestDone = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					questDone = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.trials.PowerTrials"),
						"questDone", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' power trials (older Powers?)", e);
				}
			}
		}
		if (questDone == null) {
			return;
		}
		try {
			questDone.invokeExact(player);
		} catch (Throwable e) {
			questDone = null;
		}
	}

	/** (0.7.320) Powers' {@code ZFighterAfterlife.among(Player)}. */
	private static java.lang.invoke.@Nullable MethodHandle among;
	private static boolean lookedForAmong;

	/** (0.7.320) Whether {@code player} is one of the dead in Jaymo's Powers' Other World (the afterlife); false without Powers. */
	public static boolean amongTheDead(Player player) {
		if (!lookedForAmong) {
			lookedForAmong = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					among = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterAfterlife"),
						"among", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' afterlife (older Powers?)", e);
				}
			}
		}
		if (among == null) {
			return false;
		}
		try {
			return (boolean)among.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code Karma.just}, {@code Karma.wicked} and {@code Karma.below} (each {@code (Player) -> boolean}). */
	private static java.lang.invoke.MethodHandle @Nullable [] fates;
	private static boolean lookedForFates;

	/**
	 * Whether {@code player}'s life was weighed and the weighing has them (Jaymo's Powers' {@code Karma}): let into the Other
	 * World, sent below to the Nether, or on their last chance there; or one of the dead in the Other World. False without Powers.
	 */
	public static boolean weighedAway(Player player) {
		if (amongTheDead(player)) {
			return true;
		}
		if (!lookedForFates) {
			lookedForFates = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> karma = Class.forName("com.jaymospowers.core.wounds.Karma");
					java.lang.invoke.MethodType type = java.lang.invoke.MethodType.methodType(boolean.class, Player.class);
					java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
					fates = new java.lang.invoke.MethodHandle[] {lookup.findStatic(karma, "just", type), lookup.findStatic(karma, "wicked", type),
						lookup.findStatic(karma, "below", type)};
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Karma fates (older Powers?)", e);
				}
			}
		}
		if (fates == null) {
			return false;
		}
		try {
			for (java.lang.invoke.MethodHandle fate : fates) {
				if ((boolean)fate.invoke(player)) {
					return true;
				}
			}
		} catch (Throwable e) {
			return false;
		}
		return false;
	}

	/** (0.7.591) Powers' {@code OutOfPlay.is(Entity)}. */
	private static java.lang.invoke.@Nullable MethodHandle outOfPlay;
	private static boolean lookedForOutOfPlay;

	/**
	 * (0.7.591) Whether nobody should walk up and talk to {@code entity} just now by Jaymo's Powers' reckoning: down or out
	 * cold, carried, left for dead, black while a new life is made, or held in Chrono's death window. False without Powers.
	 */
	public static boolean outOfPlay(net.minecraft.world.entity.Entity entity) {
		if (!lookedForOutOfPlay) {
			lookedForOutOfPlay = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					outOfPlay = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.OutOfPlay"),
						"is", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' OutOfPlay (older Powers?)", e);
				}
			}
		}
		if (outOfPlay == null) {
			return Downed.isDowned(entity);
		}
		try {
			return (boolean)outOfPlay.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.635) Powers' {@code Downed}: isDowned(Entity), passedOut(Entity). */
	private static java.lang.invoke.@Nullable MethodHandle downedIs, downedOut;
	private static boolean lookedForDowned;

	/**
	 * (0.7.635) 0 up, 1 down, 2 down and out cold, by Jaymo's Powers' own synced marks (so it answers on the client too,
	 * where Kingdoms' tag check can't); without Powers, 1 for Kingdoms' downed tag (server only), else 0.
	 */
	public static int downedState(net.minecraft.world.entity.Entity entity) {
		if (!lookedForDowned) {
			lookedForDowned = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> c = Class.forName("com.jaymospowers.core.wounds.Downed");
					var lookup = java.lang.invoke.MethodHandles.publicLookup();
					var type = java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class);
					downedIs = lookup.findStatic(c, "isDowned", type);
					downedOut = lookup.findStatic(c, "passedOut", type);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Downed (older Powers?)", e);
					downedIs = downedOut = null;
				}
			}
		}
		if (downedIs == null || downedOut == null) {
			return Downed.isDowned(entity) ? 1 : 0;
		}
		try {
			if (!(boolean)downedIs.invoke(entity)) {
				return 0;
			}
			return (boolean)downedOut.invoke(entity) ? 2 : 1;
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Powers' {@code Downed.getUp(ServerLevel, LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle downedGetUp;
	private static boolean lookedForGetUp;

	/** A downed {@code entity} stands up (Powers' own getting up); nothing without Powers. */
	public static void getUp(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.LivingEntity entity) {
		if (!lookedForGetUp) {
			lookedForGetUp = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					downedGetUp = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Downed"), "getUp",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class,
							net.minecraft.world.entity.LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Downed.getUp (older Powers?)", e);
				}
			}
		}
		try {
			if (downedGetUp != null) {
				downedGetUp.invoke(level, entity);
			}
		} catch (Throwable ignored) {
		}
	}

	/** Powers' {@code Downed.undo(ServerLevel, LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle downedUndo;
	private static boolean lookedForUndo;

	/** A downed {@code entity} is up and never was down: whatever they'd bled, and with nothing that could keep them there; nothing without Powers. */
	public static void undown(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.LivingEntity entity) {
		if (!lookedForUndo) {
			lookedForUndo = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					downedUndo = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Downed"), "undo",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class,
							net.minecraft.world.entity.LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Downed.undo (older Powers?)", e);
				}
			}
		}
		try {
			if (downedUndo != null) {
				downedUndo.invoke(level, entity);
			}
		} catch (Throwable ignored) {
		}
	}

	/** Powers' {@code ZFighterDemonHome.trial(ServerPlayer, int, boolean)}. */
	private static java.lang.invoke.@Nullable MethodHandle demonTrial;
	private static boolean lookedForDemonTrial;

	/**
	 * One of the demon master's trials (Kingdoms' {@code demontrials}) was won or lost by {@code player}: rung {@code rung}
	 * of his ladder. Powers' Z Fighter story has him teach them for a win (in his hall) and speak to them after a fall.
	 * Nothing without Powers.
	 */
	public static void demonTrial(net.minecraft.server.level.ServerPlayer player, int rung, boolean won) {
		if (!lookedForDemonTrial) {
			lookedForDemonTrial = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					demonTrial = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterDemonHome"),
						"trial", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, int.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' ZFighterDemonHome.trial (older Powers?)", e);
				}
			}
		}
		try {
			if (demonTrial != null) {
				demonTrial.invoke(player, rung, won);
			}
		} catch (Throwable t) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers' ZFighterDemonHome.trial failed", t);
		}
	}

	/** (0.7.594) Powers' {@code Fainting}: out(Entity), thirst(Player), bringRound(ServerPlayer). */
	private static java.lang.invoke.@Nullable MethodHandle faintOut, faintThirst, faintWake;
	private static boolean lookedForFaint;

	private static void lookForFaint() {
		if (lookedForFaint) {
			return;
		}
		lookedForFaint = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.jaymospowers.core.wounds.Fainting");
			var lookup = java.lang.invoke.MethodHandles.publicLookup();
			faintOut = lookup.findStatic(c, "out", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
			faintThirst = lookup.findStatic(c, "thirst", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.player.Player.class));
			faintWake = lookup.findStatic(c, "bringRound", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Fainting (older Powers?)", e);
			faintOut = faintThirst = faintWake = null;
		}
	}

	/** (0.7.594) Whether {@code entity} lies passed out from hunger or thirst (Powers' Fainting); false without Powers. */
	public static boolean fainted(net.minecraft.world.entity.Entity entity) {
		lookForFaint();
		try {
			return faintOut != null && (boolean)faintOut.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.594) Whether it's thirst more than hunger that has {@code player} fainting. */
	public static boolean faintedOfThirst(net.minecraft.world.entity.player.Player player) {
		lookForFaint();
		try {
			return faintThirst != null && (boolean)faintThirst.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.594) Shakes a fainted {@code player} awake; whether they were out. */
	public static boolean bringRound(net.minecraft.server.level.ServerPlayer player) {
		lookForFaint();
		try {
			return faintWake != null && (boolean)faintWake.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code Fainting.overcome(ServerPlayer)} and {@code Fainting.ofOvercome(Entity)}. */
	private static java.lang.invoke.@Nullable MethodHandle faintOvercome, faintOfOvercome;
	private static boolean lookedForOvercome;

	private static void lookForOvercome() {
		if (lookedForOvercome) {
			return;
		}
		lookedForOvercome = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.jaymospowers.core.wounds.Fainting");
			var lookup = java.lang.invoke.MethodHandles.publicLookup();
			faintOvercome = lookup.findStatic(c, "overcome", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class));
			faintOfOvercome = lookup.findStatic(c, "ofOvercome", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Fainting.overcome (older Powers?)", e);
			faintOvercome = faintOfOvercome = null;
		}
	}

	/** {@code player} faints at the sight of something too much for them ({@link Overcome}); false without Powers or if they can't now. */
	public static boolean overcome(net.minecraft.server.level.ServerPlayer player) {
		lookForOvercome();
		try {
			return faintOvercome != null && (boolean)faintOvercome.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether {@code entity}'s faint is from such a sight, not hunger or thirst. */
	public static boolean faintedOfOvercome(net.minecraft.world.entity.Entity entity) {
		lookForOvercome();
		try {
			return faintOfOvercome != null && (boolean)faintOfOvercome.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code ZFighterLegendary.mutant(Player)}. */
	private static java.lang.invoke.@Nullable MethodHandle legendary;
	private static boolean lookedForLegendary;

	/** Whether {@code player} is a legendary Warrior-born (born with the mutation); false without Powers. */
	public static boolean legendary(Player player) {
		if (!lookedForLegendary) {
			lookedForLegendary = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					legendary = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterLegendary"),
						"mutant", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' legendary line (older Powers?)", e);
				}
			}
		}
		if (legendary == null) {
			return false;
		}
		try {
			return (boolean)legendary.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.330) Powers' {@code ZFighterLineage.ape(Player)}. */
	private static java.lang.invoke.@Nullable MethodHandle ape;
	private static boolean lookedForApe;

	/** (0.7.330) Whether {@code player} is a Great Ape now; false without Powers. */
	public static boolean greatApe(Player player) {
		if (!lookedForApe) {
			lookedForApe = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					ape = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterLineage"),
						"ape", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Great Ape (older Powers?)", e);
				}
			}
		}
		if (ape == null) {
			return false;
		}
		try {
			return (boolean)ape.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code Freerun.onWall(Player)}. */
	private static java.lang.invoke.@Nullable MethodHandle onWall;
	private static boolean lookedForOnWall;

	/** Whether {@code player} clings to, climbs or runs up a wall just now (Powers' freerun); false without Powers. */
	public static boolean onWall(Player player) {
		if (!lookedForOnWall) {
			lookedForOnWall = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					onWall = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.freerun.Freerun"),
						"onWall", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' wall climbing (older Powers?)", e);
				}
			}
		}
		if (onWall == null) {
			return false;
		}
		try {
			return (boolean) onWall.invoke(player);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Powers' {@code XenoformState.transformed(Player)}. */
	private static java.lang.invoke.@Nullable MethodHandle xeno;
	private static boolean lookedForXeno;

	/** Whether {@code player} is in one of the Xeno-Band's alien forms now; false without Powers. */
	public static boolean xenoForm(Player player) {
		if (!lookedForXeno) {
			lookedForXeno = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					xeno = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.xenoform.XenoformState"),
						"transformed", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Xeno-Band forms (older Powers?)", e);
				}
			}
		}
		if (xeno == null) {
			return false;
		}
		try {
			return (boolean)xeno.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.386) Powers' {@code EightSignCircle.sealed(Entity)}. */
	private static java.lang.invoke.@Nullable MethodHandle sealed;
	private static boolean lookedForSealed;

	/**
	 * (0.7.386) Whether {@code entity} stands in a Divine-born's Eight-Sign Circle (Jaymo's Powers) and so can't use powers or
	 * forms for now; false without Powers (or an older one).
	 */
	public static boolean sealed(net.minecraft.world.entity.Entity entity) {
		if (!lookedForSealed) {
			lookedForSealed = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					sealed = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.divine.EightSignCircle"),
						"sealed", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Eight-Sign Circle (older Powers?)", e);
				}
			}
		}
		if (sealed == null) {
			return false;
		}
		try {
			return (boolean)sealed.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (Awakening pick) Powers' {@code EightSignCircle.sealFor(Entity, int)} and {@code Blind.sightless(LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle sealFor, sightless;
	private static boolean lookedForSealFor, lookedForSightless;

	/** (Awakening pick) Seals {@code entity}'s power (and forms) for {@code ticks}, as an Eight-Sign Circle does; nothing without Powers. */
	public static void seal(net.minecraft.world.entity.Entity entity, int ticks) {
		if (!lookedForSealFor) {
			lookedForSealFor = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					sealFor = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.divine.EightSignCircle"),
						"sealFor", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.world.entity.Entity.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' seal (older Powers?)", e);
				}
			}
		}
		if (sealFor != null) {
			try {
				sealFor.invoke(entity, ticks);
			} catch (Throwable e) {
				// no seal, then
			}
		}
	}

	/** (Awakening pick) Whether {@code entity} can't see now (both eyes gone, or a blindfold on: Powers' Blind); false without Powers. */
	public static boolean sightless(LivingEntity entity) {
		if (!lookedForSightless) {
			lookedForSightless = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					sightless = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.blindness.Blind"),
						"sightless", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' blindness (older Powers?)", e);
				}
			}
		}
		if (sightless == null) {
			return false;
		}
		try {
			return (boolean)sightless.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.406) Powers' {@code Breaks.armless(Player)}. */
	private static java.lang.invoke.@Nullable MethodHandle armless;
	private static boolean lookedForArmless;

	/** (0.7.406) Whether {@code player} has both arms broken (Jaymo's Powers' wounds); false without Powers (or an older one). */
	public static boolean armless(Player player) {
		if (!lookedForArmless) {
			lookedForArmless = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					armless = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Breaks"),
						"armless", java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' broken arms (older Powers?)", e);
				}
			}
		}
		if (armless == null) {
			return false;
		}
		try {
			return (boolean)armless.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** The id path of {@code player}'s power ("cryo", "wind", ...; "xenoform" while they wear a Xeno-Band), or null without one (or without Powers). */
	public static @Nullable String power(Player player) {
		AttachmentType<Identifier> type = type();
		if (bandWorn != null && Boolean.TRUE.equals(player.getAttached(bandWorn))) {
			return "xenoform";
		}
		Identifier id = type == null ? null : player.getAttached(type);
		return id == null ? null : id.getPath();
	}

	/** (0.7.140) Whether {@code player}'s power has been corrupted (Wind's Stormbound, say); false without Powers. */
	public static boolean corrupted(Player player) {
		type();
		try {
			return corrupted != null && (boolean)corrupted.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * (0.7.184) {@link Lineage}: {@code player} lives on as their child, so their power leaves them and is handed down, to
	 * awaken in the child in time. Nothing without Powers.
	 */
	public static void passDown(net.minecraft.server.level.ServerPlayer player) {
		type();
		if (passDown == null) {
			return;
		}
		try {
			passDown.invoke(player);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't hand down {}'s power", player.getGameProfile().name(), e);
		}
	}

	// ---- an NPC's weapons on its body: Powers' BodyWeapons (its homes, and the layer that draws them) ----------------------

	/** Powers' {@code Baubles.hangAtHip(LivingEntity, ItemStack)}. */
	private static java.lang.invoke.@Nullable MethodHandle hangAtHip;
	private static boolean lookedForHangAtHip;

	/**
	 * Hangs {@code stack} (a coin purse; empty: nothing) at the NPC {@code mob}'s hip for everyone to see, where Powers draws a
	 * player's belt purse ({@link NpcPockets#showPurse}). Nothing without Powers.
	 */
	static void hangAtHip(LivingEntity mob, net.minecraft.world.item.ItemStack stack) {
		if (!lookedForHangAtHip) {
			lookedForHangAtHip = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					hangAtHip = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.baubles.Baubles"), "hangAtHip",
						java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, net.minecraft.world.item.ItemStack.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers can't hang villagers' purses at their hips (older Powers?)", e);
				}
			}
		}
		if (hangAtHip == null) {
			return;
		}
		try {
			hangAtHip.invoke(mob, stack);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't hang {}'s purse", mob, e);
			hangAtHip = null;
		}
	}

	/** Powers' {@code BodyWeapons.carry(LivingEntity, List)}. */
	private static java.lang.invoke.@Nullable MethodHandle bodyWeapons;
	private static boolean lookedForBodyWeapons;

	/**
	 * What the NPC {@code mob} carries off its hands, in the order it should show ({@link Sidearms#show}): Powers gives up to
	 * three of them their places on the body (a blade at the hip, a bow or gun slung on the back) and draws them as it does a
	 * player's. Nothing without Powers.
	 */
	public static void carry(LivingEntity mob, java.util.List<net.minecraft.world.item.ItemStack> carried) {
		if (!lookedForBodyWeapons) {
			lookedForBodyWeapons = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					bodyWeapons = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.armory.BodyWeapons"), "carry",
						java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, java.util.List.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers can't show NPCs' weapons on their bodies (older Powers?)", e);
				}
			}
		}
		if (bodyWeapons == null) {
			return;
		}
		try {
			bodyWeapons.invoke(mob, carried);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't show {}'s weapons", mob, e);
			bodyWeapons = null;
		}
	}

	// ---- (0.7.268) a film: Powers' UltimateFilm (letterbox bars, and one player's camera) ------------------------------

	/** Powers' {@code UltimateFilm.play(ServerPlayer, int, int, Vec3, Entity, double)} and {@code witnessed(Entity, int, int, Vec3, Entity, double)}. */
	private static java.lang.invoke.@Nullable MethodHandle filmPlay, filmWitnessed;
	private static boolean lookedForFilm;
	/** Powers' {@code UltimateFilm} shots. */
	public static final int FILM_ORBIT = 3, FILM_PUSH_IN = 6;
	/** (0.7.382) Powers' tilted (rolled) shot and its hard-cut shot between three angles (Powers 0.18.46; an older Powers shows nothing for them). */
	public static final int FILM_DUTCH = 8, FILM_CUTS = 9;
	/** (0.7.584) Powers' speaker shot: in on the speaker's face, then up to the words over their head (Powers 0.20.93). */
	public static final int FILM_SPEAKER = 11;

	private static void films() {
		if (lookedForFilm) {
			return;
		}
		lookedForFilm = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> film = Class.forName("com.jaymospowers.core.UltimateFilm");
			filmPlay = lookup.findStatic(film, "play", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class,
				int.class, int.class, net.minecraft.world.phys.Vec3.class, net.minecraft.world.entity.Entity.class, double.class));
			filmWitnessed = lookup.findStatic(film, "witnessed", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.world.entity.Entity.class,
				int.class, int.class, net.minecraft.world.phys.Vec3.class, net.minecraft.world.entity.Entity.class, double.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no films (older Powers?)", e);
		}
	}

	/**
	 * (0.7.268) A short film of {@code caster}'s move: {@code star} (a player, if any) gets the camera {@code shot} framed on
	 * {@code at} and {@code target} for {@code ticks}, and everyone within {@code witnesses} blocks of the caster sees black
	 * bars. Nothing without Powers.
	 */
	public static void film(net.minecraft.world.entity.Entity caster, net.minecraft.server.level.@Nullable ServerPlayer star, int shot, int ticks,
		net.minecraft.world.phys.Vec3 at, net.minecraft.world.entity.@Nullable Entity target, double witnesses) {
		films();
		try {
			if (star != null && filmPlay != null) {
				filmPlay.invoke(star, shot, ticks, at, target, witnesses);
			}
			if (filmWitnessed != null) {
				// (the star has their bars already: their own film stays, and no one else's camera is taken)
				filmWitnessed.invoke(caster, shot, ticks, at, target, witnesses);
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't play a film", e);
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle filming;
	private static boolean lookedForFilming;

	/** (0.7.619) Whether {@code player} is in one of Powers' films just now (Powers 0.21.18's {@code UltimateFilm.filming}); false without. */
	public static boolean filming(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForFilming) {
			lookedForFilming = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					filming = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.UltimateFilm"), "filming",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers can't say who's in a film (older Powers?)", e);
				}
			}
		}
		try {
			return filming != null && (boolean)filming.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * (0.7.459) Powers' executions of the downed (pack 0.19.20, {@code MobExecutions}): Andy: guards "prioritize arresting
	 * you because unless they are of a certain temperament they try to be righteous and just". A realm's guard or archer
	 * ({@link Downed#isGuard}) or a village's own iron golem never finishes off a downed player, unless the guard is
	 * hotheaded or spiteful ({@link Temperaments}); they arrest as before. (0.7.570) Any of a town's people now, and a
	 * hothead only alone and only over a real enemy ({@link HeldBack#spares}). Nor does a downed captive's captor
	 * ({@link Downed#heldCaptive}). Nothing without that Powers.
	 */
	@SuppressWarnings("unchecked")
	static void spareRighteousGuards() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.MobExecutions").getField("SPARE").get(null);
			// (0.7.570) a town's people hold each other to the law: HeldBack
			((java.util.List<java.util.function.BiPredicate<net.minecraft.world.entity.Mob, LivingEntity>>)list).add(HeldBack::spares);
			// (and a captive's captors keep them alive)
			((java.util.List<java.util.function.BiPredicate<net.minecraft.world.entity.Mob, LivingEntity>>)list).add(Downed::heldCaptive);
			// (and barbarians take the downed alive, TakenAlive)
			((java.util.List<java.util.function.BiPredicate<net.minecraft.world.entity.Mob, LivingEntity>>)list).add(TakenAlive::spares);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no executions to spare guards from (older Powers?)", e);
		}
	}

	/**
	 * (Kingdoms 0.7.645, Powers 0.21.49) Andy: "make sure stoneborn and certain hollow don't bleed, and any other relevant race.
	 * (emberborn should have the magma blood)". A heritage's own blood, for Powers' {@code BladeBlood.BLOOD}: no blood in a
	 * Stoneborn or the bone-and-spirit Hollow ({@link #BLOODLESS_HOLLOW}); an Emberborn's runs as magma, a Bio-built's green.
	 * (0.7.646) Andy: "the emberborn should have the same type of cooling magma blood that the cubes have, and so should the
	 * magmavein stoneborn. all zombies should get the rotten blood, and the rest of the blood changes are good to go too":
	 * a Magmavein Stoneborn bleeds magma too, a Zombie Hollow rotten blood, an Endborn ender-purple, a Divine gold, a
	 * Verdant green sap. Every other heritage bleeds as their kind does. Nothing without Powers.
	 */
	@SuppressWarnings("unchecked")
	static void heritageBlood() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> blade = Class.forName("com.jaymospowers.core.BladeBlood");
			int noSay = blade.getField("NO_SAY").getInt(null), noBlood = blade.getField("NO_BLOOD").getInt(null);
			int magma = Class.forName("com.jaymospowers.core.blood.BloodParticles").getField("MAGMA").getInt(null);
			// (0.7.646) Powers' own blood kinds: a zombie's rotten, the End's purple, a Divine's gold, a Verdant's sap
			int rotten = blade.getField("ROTTEN").getInt(null), ender = blade.getField("ENDER").getInt(null);
			int gold = blade.getField("GOLD").getInt(null), sap = blade.getField("SAP").getInt(null);
			((java.util.List<java.util.function.ToIntFunction<LivingEntity>>)blade.getField("BLOOD").get(null)).add(body -> {
				Heritage.Kind kind = VillagerHeritage.of(body);
				if (kind == null) {
					return noSay;
				}
				HeritageVariants.Variant variant = HeritageVariants.of(body);
				return switch (kind) {
					// (0.7.646) Andy: "the magmavein stoneborn" bleeds the magma cubes' cooling magma; the other Stoneborn none
					case STONEBORN -> variant == HeritageVariants.Variant.MAGMAVEIN ? magma : noBlood;
					// Andy (2026-11-19): "verdants and bio built should now have green blood"
					case BIOBUILT -> sap;
					case EMBERBORN -> magma;
					case ENDBORN -> ender;
					case DIVINE -> gold;
					case VERDANT -> sap;
					// (the Pallid, the first look, has no blood either: PallidHollows)
					case HOLLOW -> variant == null || BLOODLESS_HOLLOW.contains(variant) ? noBlood
						: variant == HeritageVariants.Variant.ZOMBIE ? rotten : noSay;
					default -> noSay;
				};
			});
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no per-body blood (older Powers?): heritages bleed as their kind", e);
		}
	}

	/** (0.7.645) The Hollow with no blood in them: bones and spirits (and the Pallid, the first look). A Zombie Hollow still bleeds. */
	static final java.util.Set<HeritageVariants.Variant> BLOODLESS_HOLLOW = java.util.EnumSet.of(HeritageVariants.Variant.SKELETON,
		HeritageVariants.Variant.WRAITH, HeritageVariants.Variant.REAPER);

	/**
	 * (0.7.548) Powers' executions of downed mobs ({@code MobExecutions.FINISHES}). Andy (2026-11-05): "it seemed as though
	 * this guard couldnt execute": a realm's guard or archer ({@link Downed#isGuard}) walks over to a downed monster and
	 * finishes it with its weapon, instead of standing over it swinging. A downed person is left for arrest as before
	 * (unless a hotheaded or spiteful guard is fighting them). Nothing without that Powers.
	 */
	@SuppressWarnings("unchecked")
	static void guardsFinishMonsters() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> executions = Class.forName("com.jaymospowers.core.wounds.MobExecutions");
			java.lang.invoke.MethodHandle fighting = java.lang.invoke.MethodHandles.publicLookup().findStatic(executions, "fighting",
				java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Mob.class, LivingEntity.class));
			Object list = executions.getField("FINISHES").get(null);
			((java.util.List<java.util.function.BiPredicate<net.minecraft.world.entity.Mob, LivingEntity>>)list).add((mob, body) -> {
				if (!Downed.isGuard(mob) || !mob.canAttack(body)) {
					return false;
				}
				if (body instanceof net.minecraft.world.entity.monster.Enemy) {
					return true;
				}
				Temperaments.Temperament t = Temperaments.of(mob);
				if (t != Temperaments.Temperament.HOTHEADED && t != Temperaments.Temperament.SPITEFUL) {
					return false;
				}
				try {
					return (boolean) fighting.invokeExact(mob, body);
				} catch (Throwable e) {
					return false;
				}
			});
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no executions of downed mobs (older Powers?)", e);
		}
	}

	/**
	 * One loose with the Murmur finishes the townsfolk it puts down ({@link Murmur#finishes}; Andy: they can die), through
	 * Powers' executions of downed mobs. Without Powers a downed body isn't finished by mobs at all, so nothing changes.
	 */
	@SuppressWarnings("unchecked")
	static void murmurFinishes() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> executions = Class.forName("com.jaymospowers.core.wounds.MobExecutions");
			Object list = executions.getField("FINISHES").get(null);
			((java.util.List<java.util.function.BiPredicate<net.minecraft.world.entity.Mob, LivingEntity>>)list).add(Murmur::finishes);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no executions of downed mobs (older Powers?)", e);
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle isCarried;
	private static boolean lookedForCarried;

	/** Powers' {@code Carry.isCarried}: {@code e} is being carried or dragged by someone. False without Powers. */
	public static boolean carried(net.minecraft.world.entity.Entity e) {
		if (!lookedForCarried) {
			lookedForCarried = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					isCarried = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Carry"), "isCarried",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError ex) {
					isCarried = null;
				}
			}
		}
		try {
			return isCarried != null && (boolean) isCarried.invoke(e);
		} catch (Throwable ex) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle reefTaken;
	private static boolean lookedForReefTaken;

	/** Powers' {@code Taken.is}: {@code e} wears the Reef King's black. False without Powers. */
	public static boolean reefTaken(net.minecraft.world.entity.Entity e) {
		if (!lookedForReefTaken) {
			lookedForReefTaken = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					reefTaken = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.web.Taken"), "is",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError ex) {
					reefTaken = null;
				}
			}
		}
		try {
			return reefTaken != null && (boolean) reefTaken.invoke(e);
		} catch (Throwable ex) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle slungOn;
	private static boolean lookedForSlungOn;

	/** Server: Powers' {@code Sling.slungOn}, the body slung across {@code horse}'s back, or null (and null without Powers). */
	public static @Nullable LivingEntity slungOn(net.minecraft.world.entity.Entity horse) {
		if (!lookedForSlungOn) {
			lookedForSlungOn = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					slungOn = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Sling"), "slungOn",
						java.lang.invoke.MethodType.methodType(LivingEntity.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError ex) {
					slungOn = null;
				}
			}
		}
		try {
			return slungOn != null ? (LivingEntity) slungOn.invoke(horse) : null;
		} catch (Throwable ex) {
			return null;
		}
	}

	/**
	 * (0.7.623, Rivals patch 8) Powers' shields ({@code fight/Shields}): a Yank or a stun knocks an armoured ogre's shield
	 * off ({@link com.jaymoskingdoms.monsters.Ogre#tearShield}). Nothing without that Powers.
	 */
	@SuppressWarnings("unchecked")
	static void ogreShields() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> shields = Class.forName("com.jaymospowers.fight.Shields");
			((java.util.List<java.util.function.BiPredicate<LivingEntity, LivingEntity>>)shields.getField("TEAR").get(null))
				.add(com.jaymoskingdoms.monsters.Ogre::tearShield);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no shields to knock off (older Powers?)", e);
		}
	}

	/** (0.7.543) Lines a humanoid says when the one it was executing is gone from under it (Chrono's rewind). */
	static final int PERPLEXED_LINES = 6;

	/**
	 * (0.7.543) Powers' Chrono can rewind out from under an execution (pack 0.20.50, {@code ChronoCheatDeath.PERPLEXED}).
	 * Andy: "humanoid mobs can say something about it too, 'I was just about to....kill you?!'". A humanoid executioner
	 * ({@link Temperaments#humanoid}) says one of {@link #PERPLEXED_LINES} lines over its head ({@link Speech#say}, in its
	 * own tongue). Nothing without that Powers.
	 */
	@SuppressWarnings("unchecked")
	static void tellPerplexed() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.power.chrono.ChronoCheatDeath").getField("PERPLEXED").get(null);
			((java.util.List<java.util.function.BiConsumer<net.minecraft.world.entity.Mob, net.minecraft.server.level.ServerPlayer>>) list)
				.add((mob, lost) -> {
					if (Temperaments.humanoid(mob) && mob.level() instanceof net.minecraft.server.level.ServerLevel level) {
						int line = mob.getRandom().nextInt(PERPLEXED_LINES);
						Speech.say(level, mob, net.minecraft.network.chat.Component.translatable("speech.jaymoskingdoms.perplexed." + line),
							Speech.WHITE, 16.0);
					}
				});
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no Chrono rewind to be perplexed by (older Powers?)", e);
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle unmaskPlayer, stripCorpse;
	private static boolean lookedForUnmask;

	private static void lookForUnmask() {
		if (lookedForUnmask) {
			return;
		}
		lookedForUnmask = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.jaymospowers.costume.CorpseCostume");
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			unmaskPlayer = lookup.findStatic(c, "unmask", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class));
			stripCorpse = lookup.findStatic(c, "strip", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class,
				LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no corpse costumes (older Powers?)", e);
		}
	}

	/**
	 * (0.7.473) A guard takes a downed {@code player}'s face covering off (Powers' {@code CorpseCostume.unmask}: a costume's
	 * mask or hood, a Rig Helm's faceplate, a bandit mask). False without it, or if nothing came off.
	 */
	static boolean unmaskPlayer(net.minecraft.server.level.ServerPlayer player) {
		lookForUnmask();
		try {
			return unmaskPlayer != null && (boolean)unmaskPlayer.invoke(player);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't unmask a downed player", e);
			return false;
		}
	}

	/**
	 * (0.7.473) {@code by} pulls the costume off a dead player's body (Powers' {@code CorpseCostume.strip}; Powers then calls
	 * {@link Identities#corpseUnmasked}). False without it.
	 */
	static boolean stripCorpse(net.minecraft.world.entity.Entity corpse, LivingEntity by) {
		lookForUnmask();
		try {
			return stripCorpse != null && (boolean)stripCorpse.invoke(corpse, by);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't strip a costumed body", e);
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle deathFilm;
	private static boolean lookedForDeathFilm;

	/**
	 * (0.7.431) A film for {@code dead}, who has just died, before their death screen: shot {@code shot} on {@code target}
	 * for {@code ticks} (Powers' {@code UltimateFilm.afterDeath}, 0.18.106). False without it (an older Powers, or none).
	 */
	public static boolean deathFilm(net.minecraft.server.level.ServerPlayer dead, int shot, int ticks, net.minecraft.world.entity.Entity target) {
		if (!lookedForDeathFilm) {
			lookedForDeathFilm = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					deathFilm = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.UltimateFilm"), "afterDeath",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, int.class, int.class,
							net.minecraft.world.phys.Vec3.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no film after death (older Powers?)", e);
				}
			}
		}
		if (deathFilm == null) {
			return false;
		}
		try {
			deathFilm.invoke(dead, shot, ticks, target.getBoundingBox().getCenter(), target);
			return true;
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't play a film after death", e);
			return false;
		}
	}

	/** Powers' {@code Opening.offer(LivingEntity, boolean)}, {@code Opening.broken(LivingEntity)} and {@code Finishers.targeted(Entity)}. */
	private static java.lang.invoke.@Nullable MethodHandle finishOffer, finishOpen, finishTargeted;
	private static boolean lookedForFinish;

	private static void lookForFinish() {
		if (lookedForFinish) {
			return;
		}
		lookedForFinish = true;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				var lookup = java.lang.invoke.MethodHandles.publicLookup();
				Class<?> opening = Class.forName("com.jaymospowers.fight.Opening");
				java.lang.invoke.MethodHandle offer = lookup.findStatic(opening, "offer", java.lang.invoke.MethodType.methodType(void.class,
					net.minecraft.world.entity.LivingEntity.class, boolean.class));
				java.lang.invoke.MethodHandle open = lookup.findStatic(opening, "broken", java.lang.invoke.MethodType.methodType(boolean.class,
					net.minecraft.world.entity.LivingEntity.class));
				finishTargeted = lookup.findStatic(Class.forName("com.jaymospowers.core.finisher.Finishers"), "targeted",
					java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
				finishOffer = offer;
				finishOpen = open;
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no prompted finishers (older Powers?)", e);
			}
		}
	}

	/**
	 * A boss on its knee with little health left may be finished there by a player's Shift + held attack in Powers ({@code on}), or is up
	 * again. False without a Powers that has them.
	 */
	public static boolean finishOffer(net.minecraft.world.entity.LivingEntity boss, boolean on) {
		lookForFinish();
		try {
			if (finishOffer != null) {
				finishOffer.invoke(boss, on);
				return true;
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	/** Whether {@code boss} is still offered so (a player thrown off its finisher takes the offer away). */
	public static boolean finishOpen(net.minecraft.world.entity.LivingEntity boss) {
		lookForFinish();
		try {
			return finishOpen != null && (boolean) finishOpen.invoke(boss);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether a player's finisher is playing on {@code boss} just now. */
	public static boolean beingFinished(net.minecraft.world.entity.LivingEntity boss) {
		lookForFinish();
		try {
			return finishTargeted != null && (boolean) finishTargeted.invoke((net.minecraft.world.entity.Entity) boss);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle impactFrame;
	private static boolean lookedForImpact;

	/**
	 * (0.7.382) Two frames of black and white for every player within about 24 blocks of {@code at} (Powers'
	 * {@code ZFighterSenses.impactFrame}; each player's own setting can turn them off). Nothing without Powers 0.18.46 or later.
	 */
	public static void impactFrame(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at) {
		if (!lookedForImpact) {
			lookedForImpact = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					impactFrame = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterSenses"),
						"impactFrame", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class,
							net.minecraft.world.phys.Vec3.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no public impact frames (older Powers?)", e);
				}
			}
		}
		try {
			if (impactFrame != null) {
				impactFrame.invoke(level, at);
			}
		} catch (Throwable ignored) {
		}
	}

	// ---- (0.7.216) a life story's power: Powers' affinity and callings ({@link LifeStory}) ---------------------------------

	/** Powers' {@code Affinity.set(ServerPlayer, Identifier)} and {@code Callings.call(ServerPlayer, String, int)}. */
	private static java.lang.invoke.@Nullable MethodHandle setAffinity, call;
	private static boolean lookedForAffinity;

	private static void affinities() {
		if (lookedForAffinity) {
			return;
		}
		lookedForAffinity = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> sp = net.minecraft.server.level.ServerPlayer.class;
			setAffinity = lookup.findStatic(Class.forName("com.jaymospowers.core.Affinity"), "set", java.lang.invoke.MethodType.methodType(void.class, sp, Identifier.class));
			call = lookup.findStatic(Class.forName("com.jaymospowers.core.Callings"), "call", java.lang.invoke.MethodType.methodType(void.class, sp, String.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' affinity (older Powers?)", e);
		}
	}

	/** Leans {@code player}'s awakening to Powers' power {@code power} (an id path, or "fate" for a random one). Nothing without Powers. */
	public static void affinity(net.minecraft.server.level.ServerPlayer player, String power) {
		affinities();
		if (setAffinity == null || power.isEmpty()) {
			return;
		}
		try {
			setAffinity.invoke(player, Identifier.fromNamespaceAndPath("jaymospowers", power));
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't set {}'s affinity", player.getGameProfile().name(), e);
		}
	}

	/** Answers Powers' calling of {@code power} for {@code player}, taking {@code ticks} off their wait. Nothing without Powers. */
	public static void call(net.minecraft.server.level.ServerPlayer player, String power, int ticks) {
		affinities();
		if (call == null) {
			return;
		}
		try {
			call.invoke(player, power, ticks);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't call {}'s power", player.getGameProfile().name(), e);
		}
	}

	/** Powers' {@code Powers.byName(String)} and {@code Powers.awakenAs(ServerPlayer, Power)}. */
	private static java.lang.invoke.@Nullable MethodHandle byName, awakenAs;
	private static boolean lookedForAwaken;

	/**
	 * (0.7.223) Andy: "Lost in time starts you with chrono level 1". {@code player} awakens to Powers' power {@code power}
	 * (an id path) now, with just its first ability, as a natural awakening starts. False without Powers.
	 */
	public static boolean awaken(net.minecraft.server.level.ServerPlayer player, String power) {
		if (!lookedForAwaken) {
			lookedForAwaken = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> powers = Class.forName("com.jaymospowers.core.Powers"), type = Class.forName("com.jaymospowers.api.Power");
					java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
					byName = lookup.findStatic(powers, "byName", java.lang.invoke.MethodType.methodType(type, String.class));
					awakenAs = lookup.findStatic(powers, "awakenAs", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, type));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' awakening (older Powers?)", e);
				}
			}
		}
		if (byName == null || awakenAs == null) {
			return false;
		}
		try {
			Object found = byName.invoke(power);
			if (found == null) {
				return false;
			}
			awakenAs.invoke(player, found);
			return true;
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't awaken {}'s power", player.getGameProfile().name(), e);
			return false;
		}
	}

	/**
	 * Powers' {@code className.name(params..., BiPredicate<ServerLevel, BlockPos> free)}: a life story's start that Powers places,
	 * told which places are free (Tiv: nobody else's start). An older Powers without it: its {@code name(params...)}, the check
	 * dropped. Null without Powers or either.
	 */
	private static java.lang.invoke.@Nullable MethodHandle withFree(String className, String name, Class<?>... params) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		Class<?>[] more = java.util.Arrays.copyOf(params, params.length + 1);
		more[params.length] = java.util.function.BiPredicate.class;
		try {
			Class<?> owner = Class.forName(className);
			try {
				return lookup.findStatic(owner, name, java.lang.invoke.MethodType.methodType(boolean.class, more));
			} catch (NoSuchMethodException e) {
				java.lang.invoke.MethodHandle old = lookup.findStatic(owner, name, java.lang.invoke.MethodType.methodType(boolean.class, params));
				return java.lang.invoke.MethodHandles.dropArguments(old, params.length, java.util.function.BiPredicate.class);
			}
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find {}.{} in Jaymo's Powers (older Powers?)", className, name, e);
			return null;
		}
	}

	/** Powers' {@code Future.strand(ServerPlayer, BiPredicate)}. */
	private static java.lang.invoke.@Nullable MethodHandle strand;
	private static boolean lookedForStrand;

	/**
	 * (0.7.223) A life story's "lost in time" start: {@code player} wakes alone in Powers' future, (Tiv) at an arrival spot that
	 * is {@code free}. False without Powers, or while the future isn't in place yet.
	 */
	public static boolean strand(net.minecraft.server.level.ServerPlayer player,
		java.util.function.BiPredicate<net.minecraft.server.level.ServerLevel, net.minecraft.core.BlockPos> free) {
		if (!lookedForStrand) {
			lookedForStrand = true;
			strand = withFree("com.jaymospowers.power.chrono.future.Future", "strand", net.minecraft.server.level.ServerPlayer.class);
		}
		if (strand == null) {
			return false;
		}
		try {
			return (boolean)strand.invoke(player, free);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't send {} to the future", player.getGameProfile().name(), e);
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method arrests;
	private static boolean lookedForArrests;

	/** The arrests {@code player} has made for the Farwatch's Patrol, closed cases counted with them (Powers' {@code ZFighterPatrol.arrests}); 0 without Powers. */
	static int arrests(net.minecraft.server.level.ServerPlayer player) {
		try {
			if (!lookedForArrests) {
				lookedForArrests = true;
				if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
					arrests = Class.forName("com.jaymospowers.power.zfighter.ZFighterPatrol").getMethod("arrests", net.minecraft.world.entity.player.Player.class);
				}
			}
			return arrests == null ? 0 : (int)arrests.invoke(null, player);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read {}'s arrests", player.getGameProfile().name(), e);
			return 0;
		}
	}

	/** (0.7.349) Powers' {@code ZFighterStarts.land(ServerPlayer, String, BlockPos, BiPredicate)}. */
	private static java.lang.invoke.@Nullable MethodHandle land;
	private static boolean lookedForLand;

	/**
	 * (0.7.349) A life story's start on one of Powers' other worlds ({@code moon}, {@code verdant}, {@code rustfall},
	 * {@code maw}, {@code demon}, {@code afterlife}): {@code player} is put there, and what it needs is made. {@code back}:
	 * a spot in the overworld for one who'll come back to it (the afterlife's way home). (Tiv) {@code free}: whether a place
	 * there is nobody else's start. False without Powers, or if the place couldn't be made.
	 */
	public static boolean otherWorld(net.minecraft.server.level.ServerPlayer player, String start, net.minecraft.core.BlockPos back,
		java.util.function.BiPredicate<net.minecraft.server.level.ServerLevel, net.minecraft.core.BlockPos> free) {
		if (!lookedForLand) {
			lookedForLand = true;
			land = withFree("com.jaymospowers.power.zfighter.ZFighterStarts", "land", net.minecraft.server.level.ServerPlayer.class, String.class,
				net.minecraft.core.BlockPos.class);
		}
		if (land == null) {
			return false;
		}
		try {
			return (boolean)land.invoke(player, start, back, free);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't send {} to the {} start", player.getGameProfile().name(), start, e);
			return false;
		}
	}

	private static java.lang.reflect.@Nullable Method wrothHold;
	private static boolean lookedForWroth;

	/** The hold of the Wroth that {@code player} is to wake in (Powers' {@code wroth.WrothStart.hold}); null without Powers or a hold. */
	static net.minecraft.core.@Nullable BlockPos wrothHold(net.minecraft.server.level.ServerPlayer player) {
		try {
			if (!lookedForWroth) {
				lookedForWroth = true;
				wrothHold = Class.forName("com.jaymospowers.power.zfighter.wroth.WrothStart").getMethod("hold", net.minecraft.server.level.ServerPlayer.class);
			}
			return wrothHold == null ? null : (net.minecraft.core.BlockPos)wrothHold.invoke(null, player);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			return null;
		}
	}

	/** Ask Powers to prepare the map before the story is committed, while the player can still choose another road. */
	static @Nullable String solmereProblem(net.minecraft.server.MinecraftServer server) {
		if (server.getLevel(GoldenHand.SOLMERE) == null) {
			return "solmere_missing";
		}
		try {
			var solmere = Class.forName("com.jaymospowers.power.zfighter.solmere.Solmere");
			var closed = (net.minecraft.network.chat.Component) solmere.getMethod("closed", net.minecraft.server.MinecraftServer.class).invoke(null, server);
			if (closed == null) {
				return null;
			}
			if (closed.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text) {
				return switch (text.getKey()) {
					case "message.jaymospowers.solmere.restart" -> "solmere_restart";
					case "message.jaymospowers.solmere.failed" -> "solmere_failed";
					default -> "solmere_waiting";
				};
			}
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't check the Solmere start", e);
		}
		return "solmere_missing";
	}

	private static java.lang.reflect.@Nullable Method solmereLanding;
	private static boolean lookedForSolmere;

	/** An open place in the Solmeri's city, on {@code solmere}; null without Powers, or while the homeland isn't there. */
	static net.minecraft.core.@Nullable BlockPos solmereLanding(net.minecraft.server.level.ServerLevel solmere) {
		try {
			if (!lookedForSolmere) {
				lookedForSolmere = true;
				solmereLanding = Class.forName("com.jaymospowers.power.zfighter.solmere.Solmeri").getMethod("landing", net.minecraft.server.level.ServerLevel.class);
			}
			return solmereLanding == null ? null : (net.minecraft.core.BlockPos)solmereLanding.invoke(null, solmere);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			return null;
		}
	}

	/** (0.7.415) Powers' one-player start entries ({@code start(ServerPlayer, BiPredicate)}), by class; null for one that isn't there. */
	private static final java.util.Map<String, java.lang.invoke.@Nullable MethodHandle> STARTS = new java.util.HashMap<>();

	private static boolean callStart(String className, net.minecraft.server.level.ServerPlayer player,
		java.util.function.BiPredicate<net.minecraft.server.level.ServerLevel, net.minecraft.core.BlockPos> free) {
		if (!STARTS.containsKey(className)) {
			STARTS.put(className, withFree(className, "start", net.minecraft.server.level.ServerPlayer.class));
		}
		java.lang.invoke.MethodHandle handle = STARTS.get(className);
		if (handle == null) {
			return false;
		}
		try {
			return (boolean)handle.invoke(player, free);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't run {}.start for {}", className, player.getGameProfile().name(), e);
			return false;
		}
	}

	/**
	 * (0.7.415) Life story road "Escaped the alchemist's lab" (Powers' {@code LabEscape.start}): {@code player} wakes in a hermit
	 * alchemist's small lab built in the wild, with one infusion (a gift and a price, until a Potion of Cleansing or healing
	 * magic washes it out), and the alchemist's clockwork golems stir and hunt them. For the Bio-built, Rubber-folk, Emberborn,
	 * Stoneborn and Sylvan only (the caller gates it). False without Powers, or if no ground could be found. (Tiv) Built where
	 * {@code free} says nobody else started.
	 */
	public static boolean labEscape(net.minecraft.server.level.ServerPlayer player,
		java.util.function.BiPredicate<net.minecraft.server.level.ServerLevel, net.minecraft.core.BlockPos> free) {
		return callStart("com.jaymospowers.alchemy.LabEscape", player, free);
	}

	/**
	 * (0.7.415) Life story road "Fresh off the bench" (Powers' {@code ZFighterAndroidStart.start}): {@code player} wakes on the Mad
	 * Tinkerer's bench in a small workshop built in the wild, already an android (endless ki, no hunger, metal repairs; given the
	 * Z Fighter's power if they have none), with a strange note in their pocket. False without Powers, or if no ground could be found.
	 * (Tiv) Built where {@code free} says nobody else started.
	 */
	public static boolean androidStart(net.minecraft.server.level.ServerPlayer player,
		java.util.function.BiPredicate<net.minecraft.server.level.ServerLevel, net.minecraft.core.BlockPos> free) {
		return callStart("com.jaymospowers.power.zfighter.ZFighterAndroidStart", player, free);
	}

	/** (0.7.501) The entity tag of Jaymo's Powers' Mad Tinkerer (its {@code ZFighterAndroid.TAG}): meeting him wakes the Bio-built. */
	public static final String TINKERER_TAG = "jaymospowers_scientist";
	private static java.lang.invoke.@Nullable MethodHandle android;
	private static boolean androidLooked;

	/** (0.7.501) Whether the Mad Tinkerer has made {@code player} an android (Powers' {@code ZFighterAndroid.android}). False without Powers. */
	public static boolean android(net.minecraft.world.entity.player.Player player) {
		if (!androidLooked) {
			androidLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					android = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterAndroid"),
						"android", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.player.Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' androids (older Powers?)", e);
				}
			}
		}
		if (android == null) {
			return false;
		}
		try {
			return (boolean)android.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.236) Powers' {@code Future.WAITING}: on a lost-in-time player still waiting for the future to be made. */
	private static net.fabricmc.fabric.api.attachment.v1.@Nullable AttachmentType<?> futureWaiting;
	private static boolean lookedForFutureWaiting;

	/** (0.7.236) {@code player} is held where they stand till Powers' future is made (lost in time; false without Powers). */
	public static boolean waitingForFuture(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForFutureWaiting) {
			lookedForFutureWaiting = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					futureWaiting = (net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>)Class.forName("com.jaymospowers.power.chrono.future.Future")
						.getField("WAITING").get(null);
				} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' future wait (older Powers?)", e);
				}
			}
		}
		return futureWaiting != null && player.getAttached(futureWaiting) != null;
	}

	/** Powers' {@code Dismember.missing(Entity)}. */
	private static java.lang.invoke.@Nullable MethodHandle lostParts;
	private static boolean lookedForLostParts;

	/** Which parts {@code entity} has lost (Powers' Dismember part bits: head 1, right arm 2, left arm 4, right leg 8, left leg 16). 0 without Powers. */
	public static int lostParts(net.minecraft.world.entity.Entity entity) {
		if (!lookedForLostParts) {
			lookedForLostParts = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					lostParts = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Dismember"), "missing",
						java.lang.invoke.MethodType.methodType(int.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' lost parts (older Powers?)", e);
				}
			}
		}
		if (lostParts == null) {
			return 0;
		}
		try {
			return (int)lostParts.invoke(entity);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Powers' {@code Dismember.bornWithout(LivingEntity, int)}. */
	private static java.lang.invoke.@Nullable MethodHandle bornWithout;
	private static boolean lookedForBornWithout;

	/**
	 * A life story's "unarmed" start: {@code player} has long been without {@code part} (Powers' Dismember part bit: an
	 * arm or a leg), the stump healed over. False without Powers.
	 */
	public static boolean bornWithout(net.minecraft.world.entity.LivingEntity player, int part) {
		if (!lookedForBornWithout) {
			lookedForBornWithout = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					bornWithout = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Dismember"), "bornWithout",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.LivingEntity.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' lost limbs (older Powers?)", e);
				}
			}
		}
		if (bornWithout == null) {
			return false;
		}
		try {
			return (boolean)bornWithout.invoke(player, part);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code Scars.fading(ServerPlayer, String, boolean)}. */
	private static java.lang.invoke.@Nullable MethodHandle fadingScar;
	private static boolean lookedForFadingScar;

	/** ({@link RopeMarks}) A mark on {@code player}'s skin that isn't for life ({@code kind}: a Powers {@code Scars.Kind} key) is painted, or gone. */
	static void fadingScar(net.minecraft.server.level.ServerPlayer player, String kind, boolean on) {
		if (!lookedForFadingScar) {
			lookedForFadingScar = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					fadingScar = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Scars"), "fading",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, String.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' fading scars (older Powers?)", e);
				}
			}
		}
		if (fadingScar != null) {
			try {
				fadingScar.invoke(player, kind, on);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("Couldn't mark {}'s skin", player.getScoreboardName(), e);
			}
		}
	}

	/** (0.7.262) Powers' {@code Dismember.regrow(LivingEntity, boolean)}. */
	private static java.lang.invoke.@Nullable MethodHandle regrow;
	private static boolean lookedForRegrow;

	/**
	 * (0.7.262) The Rubber-folk's body grows a lost limb back, as a Verdant's does in Powers: the first part still missing
	 * ({@code all}: every one). True if anything grew back; false without Powers.
	 */
	public static boolean regrow(LivingEntity body, boolean all) {
		if (!lookedForRegrow) {
			lookedForRegrow = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					regrow = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Dismember"), "regrow",
						java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' limb regrowth (older Powers?)", e);
				}
			}
		}
		if (regrow == null) {
			return false;
		}
		try {
			return (boolean)regrow.invoke(body, all);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code Mortality.dead(Player)}. */
	private static java.lang.invoke.@Nullable MethodHandle dead;
	private static boolean lookedForDead;

	/**
	 * Whether {@code player} is dead by Jaymo's Powers' reckoning though the game counts them alive: left for dead (in
	 * their body or out of it as a ghost) or waiting in Limbo. Nothing living mends or grows back on them then. False
	 * without Powers.
	 */
	public static boolean dead(Player player) {
		if (!lookedForDead) {
			lookedForDead = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					dead = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Mortality"), "dead",
						java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality.dead (older Powers?)", e);
				}
			}
		}
		if (dead == null) {
			return false;
		}
		try {
			return (boolean)dead.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- resistance and weakness: Powers' cold hits and its weapons' blows (DamageKinds) ----------------------------------

	private static java.lang.invoke.@Nullable MethodHandle coldHit, blowNames;
	private static boolean lookedForBodyKinds;

	private static void lookForBodyKinds() {
		if (lookedForBodyKinds) {
			return;
		}
		lookedForBodyKinds = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		var lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			coldHit = lookup.findStatic(Class.forName("com.jaymospowers.core.damage.ColdHits"), "cold",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, net.minecraft.world.damagesource.DamageSource.class));
			blowNames = lookup.findStatic(Class.forName("com.jaymospowers.gear.WeaponKind"), "blowNames",
				java.lang.invoke.MethodType.methodType(String[].class, net.minecraft.world.item.ItemStack.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' cold hits or weapon blows (older Powers?)", e);
		}
	}

	/** Whether Powers counts {@code source}'s hit on {@code victim} as cold (its frost powers, a frost beam); false without Powers. */
	public static boolean coldHit(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source) {
		lookForBodyKinds();
		if (coldHit == null) {
			return false;
		}
		try {
			return (boolean)coldHit.invoke(victim, source);
		} catch (Throwable e) {
			return false;
		}
	}

	/** The blows Powers says {@code stack} strikes ("cut", "thrust", "blunt"; an axe both cuts and crushes), empty without Powers or for no weapon it knows. */
	public static String[] blowNames(net.minecraft.world.item.ItemStack stack) {
		lookForBodyKinds();
		if (blowNames == null || stack.isEmpty()) {
			return new String[0];
		}
		try {
			return (String[])blowNames.invoke(stack);
		} catch (Throwable e) {
			return new String[0];
		}
	}

	/** (0.7.422) Powers' {@code Fractures.blunt(ItemStack)}. */
	private static java.lang.invoke.@Nullable MethodHandle blunt;
	private static boolean lookedForBlunt;

	/** (0.7.422) Whether {@code stack} is a blunt weapon by Powers' reckoning (a mace, hammer, club...); false without Powers. */
	public static boolean blunt(net.minecraft.world.item.ItemStack stack) {
		if (!lookedForBlunt) {
			lookedForBlunt = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					blunt = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Fractures"), "blunt",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.item.ItemStack.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' blunt weapons (older Powers?)", e);
				}
			}
		}
		if (blunt == null) {
			return stack.is(net.minecraft.world.item.Items.MACE);
		}
		try {
			return (boolean)blunt.invoke(stack);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- (0.7.212) healing magic: Powers' Mending, so Restoration heals the body's parts -------------------------------

	private static java.lang.invoke.@Nullable MethodHandle mend, closeCut, easeFever, restore, rekindle;
	private static boolean lookedForMending;

	private static void mending() {
		if (lookedForMending) {
			return;
		}
		lookedForMending = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> c = Class.forName("com.jaymospowers.core.wounds.Mending");
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> living = net.minecraft.world.entity.LivingEntity.class;
			mend = lookup.findStatic(c, "mend", java.lang.invoke.MethodType.methodType(float.class, living, float.class));
			closeCut = lookup.findStatic(c, "closeCut", java.lang.invoke.MethodType.methodType(boolean.class, living));
			easeFever = lookup.findStatic(c, "easeFever", java.lang.invoke.MethodType.methodType(boolean.class, living));
			restore = lookup.findStatic(c, "restore", java.lang.invoke.MethodType.methodType(void.class, living));
			rekindle = lookup.findStatic(c, "rekindle", java.lang.invoke.MethodType.methodType(boolean.class, living, float.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mending (older Powers?)", e);
		}
	}

	/** Heals {@code amount} into {@code entity}'s worst parts (Powers' wounds), or just the hearts without Powers. Nothing on the downed. Returns what it took. */
	public static float mend(net.minecraft.world.entity.LivingEntity entity, float amount) {
		// (0.7.231) healing magic lifts a death blight first
		Necromancy.cleanse(entity);
		// and puts out the black flame
		ElementSpells.quench(entity);
		mending();
		if (mend != null) {
			try {
				return (float)mend.invoke(entity, amount);
			} catch (Throwable e) {
				return 0.0F;
			}
		}
		if (Downed.isDowned(entity)) {
			return 0.0F;
		}
		float before = entity.getHealth();
		entity.heal(amount);
		return entity.getHealth() - before;
	}

	/** Closes {@code entity}'s worst open cut (never a stump); false without Powers. */
	public static boolean closeCut(net.minecraft.world.entity.LivingEntity entity) {
		mending();
		try {
			return closeCut != null && (boolean)closeCut.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Eases {@code entity}'s fever (festering cured, its weakness, the dirt in its cuts); false without Powers. */
	public static boolean easeFever(net.minecraft.world.entity.LivingEntity entity) {
		mending();
		try {
			return easeFever != null && (boolean)easeFever.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle washOut;
	private static boolean lookedForWashOut;

	/**
	 * (0.7.415) A deliberate cure (a cast spell, a healer's work; never a passive aura such as Renewal's pulse or a cleric's rounds):
	 * the moon's curse lets go, and so does the alchemist's mark (Powers 0.18.83). True if either was lifted.
	 */
	public static boolean cureCurses(net.minecraft.world.entity.LivingEntity entity) {
		boolean cured = entity instanceof net.minecraft.server.level.ServerPlayer player && (MoonCurse.cure(player) | com.jaymoskingdoms.remnants.Blight.cure(player) | com.jaymoskingdoms.hunger.HungerCurse.cure(player)
			| LivingNightmare.cure(player));
		if (!lookedForWashOut) {
			lookedForWashOut = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					washOut = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Mending"), "washOut",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mending.washOut (older Powers?)", e);
				}
			}
		}
		try {
			return washOut != null && (boolean)washOut.invoke(entity) || cured;
		} catch (Throwable e) {
			return cured;
		}
	}

	/** Restoration: bones set, festering cured, cuts closed, up if downed, and whole again (without Powers, full health). */
	public static void restore(net.minecraft.world.entity.LivingEntity entity) {
		Necromancy.cleanse(entity);
		ElementSpells.quench(entity);
		// (0.7.415) and the moon's curse
		if (entity instanceof net.minecraft.server.level.ServerPlayer player) {
			MoonCurse.cure(player);
			com.jaymoskingdoms.remnants.Blight.cure(player);
			com.jaymoskingdoms.hunger.HungerCurse.cure(player);
		}
		mending();
		if (restore != null) {
			try {
				restore.invoke(entity);
				return;
			} catch (Throwable e) {
				// (falls through to the hearts)
			}
		}
		entity.setHealth(entity.getMaxHealth());
	}

	/** Rekindle: a downed one up from afar with {@code share} of their health; false if they weren't down (or without Powers). */
	public static boolean rekindle(net.minecraft.world.entity.LivingEntity entity, float share) {
		mending();
		if (rekindle == null) {
			return false;
		}
		try {
			return (boolean)rekindle.invoke(entity, share);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- a flier's own flight: Powers' core/brawl Brawl.canFly / flyOver ----------------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle brawlCanFly, brawlFlyOver;
	private static boolean lookedForFlight;

	private static void lookForFlight() {
		if (lookedForFlight) {
			return;
		}
		lookedForFlight = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		var lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			Class<?> brawl = Class.forName("com.jaymospowers.core.brawl.Brawl");
			Class<?> mob = net.minecraft.world.entity.Mob.class;
			brawlCanFly = lookup.findStatic(brawl, "canFly", java.lang.invoke.MethodType.methodType(boolean.class, mob));
			brawlFlyOver = lookup.findStatic(brawl, "flyOver",
				java.lang.invoke.MethodType.methodType(boolean.class, mob, net.minecraft.world.phys.Vec3.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			brawlCanFly = null;
			brawlFlyOver = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no Brawl.flyOver (older Powers?)", e);
		}
	}

	/** Whether {@code mob} flies by its own power (a gifted villager whose power flies); false without Powers. */
	public static boolean canFly(net.minecraft.world.entity.Mob mob) {
		lookForFlight();
		try {
			return brawlCanFly != null && (boolean)brawlCanFly.invoke(mob);
		} catch (Throwable t) {
			return false;
		}
	}

	/** {@code mob} flies to {@code spot} and hovers there for {@code hold} ticks (Powers' Brawl.flyOver); false if it can't. */
	public static boolean flyOver(net.minecraft.world.entity.Mob mob, net.minecraft.world.phys.Vec3 spot, int hold) {
		lookForFlight();
		try {
			return brawlFlyOver != null && (boolean)brawlFlyOver.invoke(mob, spot, hold);
		} catch (Throwable t) {
			return false;
		}
	}

	// ---- (0.7.218) gifted villagers: Powers' core/gifted (a villager's power and its moves) ------------------------------

	/** How a gifted villager fights (Powers' {@code Gifted.BOLD}...). */
	public static final int BOLD = 0, STEADY = 1, WARY = 2;
	private static java.lang.invoke.@Nullable MethodHandle giftGive, giftPower, giftCorrupted, giftUnleash, giftable, giftTake;
	/** (0.7.227) A gift's ways (Powers 0.17.12): a master, open or hidden, and seen by a player. */
	private static java.lang.invoke.@Nullable MethodHandle giftGiveWays, giftWays, giftMaster, giftRevealed, giftCloseOnes, giftOpen, giftWitnesses;
	private static boolean lookedForGifts;

	private static void lookForGifts() {
		if (lookedForGifts) {
			return;
		}
		lookedForGifts = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		var lookup = java.lang.invoke.MethodHandles.publicLookup();
		Class<?> entity = net.minecraft.world.entity.Entity.class;
		try {
			Class<?> gifted = Class.forName("com.jaymospowers.core.gifted.Gifted");
			giftGive = lookup.findStatic(gifted, "give", java.lang.invoke.MethodType.methodType(boolean.class, entity, String.class, int.class));
			giftPower = lookup.findStatic(gifted, "power", java.lang.invoke.MethodType.methodType(String.class, entity));
			giftCorrupted = lookup.findStatic(gifted, "corrupted", java.lang.invoke.MethodType.methodType(boolean.class, entity));
			giftUnleash = lookup.findStatic(gifted, "unleash", java.lang.invoke.MethodType.methodType(boolean.class, entity, entity));
			giftable = lookup.findStatic(gifted, "giftable", java.lang.invoke.MethodType.methodType(java.util.List.class));
			giftTake = lookup.findStatic(gifted, "take", java.lang.invoke.MethodType.methodType(void.class, entity));
		} catch (ReflectiveOperationException | LinkageError e) {
			giftGive = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no gifted villagers (older Powers?)", e);
			return;
		}
		try {
			Class<?> gifted = Class.forName("com.jaymospowers.core.gifted.Gifted");
			giftGiveWays = lookup.findStatic(gifted, "give",
				java.lang.invoke.MethodType.methodType(boolean.class, entity, String.class, int.class, boolean.class, boolean.class));
			giftWays = lookup.findStatic(gifted, "ways", java.lang.invoke.MethodType.methodType(boolean.class, entity, boolean.class, boolean.class));
			giftMaster = lookup.findStatic(gifted, "master", java.lang.invoke.MethodType.methodType(boolean.class, entity));
			giftRevealed = lookup.findStatic(gifted, "revealed", java.lang.invoke.MethodType.methodType(boolean.class, entity));
			giftCloseOnes = lookup.findStatic(gifted, "closeOnes", java.lang.invoke.MethodType.methodType(void.class, java.util.function.BiPredicate.class));
			giftOpen = lookup.findStatic(gifted, "open", java.lang.invoke.MethodType.methodType(boolean.class, entity));
			giftWitnesses = lookup.findStatic(gifted, "witnesses", java.lang.invoke.MethodType.methodType(void.class, java.util.function.BiConsumer.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			giftGiveWays = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no masters or hidden gifts (older Powers?)", e);
		}
	}

	/**
	 * (0.7.227) As {@link #give}, as a {@code master} or not, and {@code open} (they don't hide it) or not; with an older
	 * Powers, as {@link #give}.
	 */
	public static boolean give(net.minecraft.world.entity.Entity entity, String power, int style, boolean master, boolean open) {
		lookForGifts();
		if (giftGiveWays == null) {
			return give(entity, power, style);
		}
		try {
			return (boolean)giftGiveWays.invoke(entity, power, style, master, open);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.227) Sets the ways of {@code entity}'s gift (a master, open); false without one, or with an older Powers. */
	public static boolean giftWays(net.minecraft.world.entity.Entity entity, boolean master, boolean open) {
		lookForGifts();
		try {
			return giftGiveWays != null && (boolean)giftWays.invoke(entity, master, open);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.227) Whether {@code entity} is a master of their gift. Either side. */
	public static boolean giftMaster(net.minecraft.world.entity.Entity entity) {
		lookForGifts();
		try {
			return giftGiveWays != null && (boolean)giftMaster.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.227) Whether players know of {@code entity}'s gift (open, or seen at work); always, with an older Powers. Either side. */
	public static boolean giftRevealed(net.minecraft.world.entity.Entity entity) {
		lookForGifts();
		try {
			return giftGiveWays == null || (boolean)giftRevealed.invoke(entity);
		} catch (Throwable e) {
			return true;
		}
	}

	/** (0.7.227) Whether {@code entity} doesn't hide their gift; false without one, or with an older Powers. */
	public static boolean giftOpen(net.minecraft.world.entity.Entity entity) {
		lookForGifts();
		try {
			return giftGiveWays != null && (boolean)giftOpen.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.227) Tells Powers to tell us {@code (player, gifted)} each time a player sees a gift at work ({@link GiftTales}). */
	public static void giftWitnesses(java.util.function.BiConsumer<net.minecraft.world.entity.Entity, net.minecraft.world.entity.Entity> told) {
		lookForGifts();
		try {
			if (giftGiveWays != null) {
				giftWitnesses.invoke(told);
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("couldn't ask Powers who sees gifts at work", e);
		}
	}

	/** (0.7.227) Tells Powers who a gifted villager hides their gift from ({@code test(gifted, other)}: other is close to them). */
	public static void giftCloseOnes(java.util.function.BiPredicate<net.minecraft.world.entity.Entity, net.minecraft.world.entity.Entity> test) {
		lookForGifts();
		try {
			if (giftGiveWays != null) {
				giftCloseOnes.invoke(test);
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("couldn't tell Powers who gifted villagers hide from", e);
		}
	}

	// ---- costumed gifted: Powers' core/gifted/GiftedCostume (a villager's own costume, CostumedFolk) -------------------

	private static java.lang.invoke.@Nullable MethodHandle costumeDress, costumeSuit, costumeSuited, costumeName;
	private static boolean lookedForCostumes;

	private static void lookForCostumes() {
		if (lookedForCostumes) {
			return;
		}
		lookedForCostumes = true;
		try {
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> entity = net.minecraft.world.entity.Entity.class;
			Class<?> costumes = Class.forName("com.jaymospowers.core.gifted.GiftedCostume");
			costumeDress = lookup.findStatic(costumes, "dress", java.lang.invoke.MethodType.methodType(boolean.class, entity, boolean.class));
			costumeSuit = lookup.findStatic(costumes, "suit", java.lang.invoke.MethodType.methodType(boolean.class, entity, boolean.class));
			costumeSuited = lookup.findStatic(costumes, "suited", java.lang.invoke.MethodType.methodType(boolean.class, entity));
			costumeName = lookup.findStatic(costumes, "name", java.lang.invoke.MethodType.methodType(String.class, entity));
		} catch (ReflectiveOperationException | LinkageError e) {
			costumeDress = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no costumes for gifted villagers (older Powers?)", e);
		}
	}

	/** Has Powers make gifted {@code entity} a costume of their own, a {@code villain}'s or a vigilante's; false without one. */
	public static boolean costumeDress(net.minecraft.world.entity.Entity entity, boolean villain) {
		lookForCostumes();
		try {
			return costumeDress != null && (boolean)costumeDress.invoke(entity, villain);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Puts gifted {@code entity}'s own costume on or takes it off; false without one, or if it already was. */
	public static boolean costumeSuit(net.minecraft.world.entity.Entity entity, boolean on) {
		lookForCostumes();
		try {
			return costumeDress != null && (boolean)costumeSuit.invoke(entity, on);
		} catch (Throwable e) {
			return false;
		}
	}

	/** The name of gifted {@code entity}'s own costume ("the Gale"...), or null without one. Either side. */
	public static @Nullable String costumeName(net.minecraft.world.entity.Entity entity) {
		lookForCostumes();
		try {
			return costumeDress == null ? null : (String)costumeName.invoke(entity);
		} catch (Throwable e) {
			return null;
		}
	}

	/** Whether gifted {@code entity} has their own costume on just now. Either side. */
	public static boolean costumeSuited(net.minecraft.world.entity.Entity entity) {
		lookForCostumes();
		try {
			return costumeDress != null && (boolean)costumeSuited.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Gives {@code entity} (a villager) the power {@code power} ("wind"...), fighting as {@code style}; false without Powers. */
	public static boolean give(net.minecraft.world.entity.Entity entity, String power, int style) {
		lookForGifts();
		try {
			return giftGive != null && (boolean)giftGive.invoke(entity, power, style);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code ZFighterPatrol.brawl(ServerLevel, PathfinderMob, LivingEntity, float, int)}, looked up once (null without Powers). */
	private static java.lang.invoke.@Nullable MethodHandle brawl;
	private static boolean lookedForBrawl;

	/** {@code mob} closes on {@code foe} and fights with what's in their hand, {@code damage} a blow, as well as {@code rank} (0-4) does. False without Powers. */
	public static boolean brawl(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.PathfinderMob mob, LivingEntity foe, float damage, int rank) {
		if (!lookedForBrawl) {
			lookedForBrawl = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					brawl = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterPatrol"), "brawl",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class, net.minecraft.world.entity.PathfinderMob.class,
							LivingEntity.class, float.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no brawl", e);
				}
			}
		}
		if (brawl == null) {
			return false;
		}
		try {
			brawl.invokeExact(level, mob, foe, damage, rank);
			return true;
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers couldn't fight for {}", mob, e);
			return false;
		}
	}

	/** The id path of {@code entity}'s gift ("wind"...), or null (none, or no Powers). Either side. */
	public static @Nullable String gift(net.minecraft.world.entity.Entity entity) {
		lookForGifts();
		try {
			return giftGive == null ? null : (String)giftPower.invoke(entity);
		} catch (Throwable e) {
			return null;
		}
	}

	/** Takes {@code entity}'s gift away (a villager drained of it, {@link GiftEaters}); nothing without Powers. */
	public static void giftTake(net.minecraft.world.entity.Entity entity) {
		lookForGifts();
		try {
			if (giftGive != null) {
				giftTake.invoke(entity);
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers couldn't take a gift away", e);
		}
	}

	/** Whether {@code entity}'s gift has been corrupted (by long use). */
	public static boolean giftCorrupted(net.minecraft.world.entity.Entity entity) {
		lookForGifts();
		try {
			return giftGive != null && (boolean)giftCorrupted.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** A gifted ruler's ultimate on {@code foe} (their throne room attacked); Powers keeps it rare. */
	public static boolean unleash(net.minecraft.world.entity.Entity ruler, net.minecraft.world.entity.Entity foe) {
		lookForGifts();
		try {
			return giftGive != null && (boolean)giftUnleash.invoke(ruler, foe);
		} catch (Throwable e) {
			return false;
		}
	}

	/** The powers a villager can be given ("wind", "cryo"...); empty without Powers. */
	@SuppressWarnings("unchecked")
	public static java.util.List<String> giftable() {
		lookForGifts();
		try {
			return giftGive == null ? java.util.List.of() : (java.util.List<String>)giftable.invoke();
		} catch (Throwable e) {
			return java.util.List.of();
		}
	}

	@SuppressWarnings("unchecked")
	private static @Nullable AttachmentType<Identifier> type() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					power = (AttachmentType<Identifier>)Class.forName("com.jaymospowers.core.Powers").getField("POWER").get(null);
					corrupted = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Fate"), "isCorrupted",
						java.lang.invoke.MethodType.methodType(boolean.class, Player.class));
				} catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't read Jaymo's Powers' power attachment", e);
				}
				try {
					bandWorn = (AttachmentType<Boolean>)Class.forName("com.jaymospowers.power.xenoform.XenoBands").getField("WEARING").get(null);
				} catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers doesn't say who wears a Xeno-Band (older Powers?)", e);
				}
				try {
					passDown = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Affinity"), "passDown",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers can't hand a power down (older Powers?)", e);
				}
			}
		}
		return power;
	}

	/**
	 * (0.7.215) What {@code player} has learned of Jaymo's Powers' alchemy: the research they've unlocked, how many essences
	 * they've discovered, and their alchemical corruption (all from Powers' synced attachments, by reflection). The floating
	 * islands' hermits ({@link HermitAlchemy}) read it to give hints. {@link Alchemy#NONE} without Powers (or an older one).
	 */
	public record Alchemy(java.util.Set<String> research, int essencesSeen, int corruption) {
		public static final Alchemy NONE = new Alchemy(java.util.Set.of(), 0, 0);

		public boolean started() {
			return !research.isEmpty();
		}

		public boolean knows(String id) {
			return research.contains(id);
		}
	}

	private static boolean lookedForAlchemy;
	private static java.lang.invoke.@Nullable MethodHandle knowledgeOf, stateResearch, stateSeen, corruptionTotal, fluxGet;

	@SuppressWarnings("unchecked")
	public static Alchemy alchemy(Player player) {
		lookForAlchemy();
		if (knowledgeOf == null) {
			return Alchemy.NONE;
		}
		try {
			Object state = knowledgeOf.invoke(player);
			java.util.Set<String> research = (java.util.Set<String>)stateResearch.invoke(state);
			int seen = ((java.util.Set<?>)stateSeen.invoke(state)).size();
			int corruption = corruptionTotal == null ? 0 : (int)corruptionTotal.invoke(player);
			return new Alchemy(java.util.Set.copyOf(research), seen, corruption);
		} catch (Throwable e) {
			return Alchemy.NONE;
		}
	}

	/** (0.7.215) The alchemical flux pooled in the chunk at {@code pos} (0 without Powers). */
	public static int flux(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		lookForAlchemy();
		try {
			return fluxGet == null ? 0 : (int)fluxGet.invoke(level, pos);
		} catch (Throwable e) {
			return 0;
		}
	}

	private static void lookForAlchemy() {
		if (lookedForAlchemy) {
			return;
		}
		lookedForAlchemy = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		var lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			Class<?> state = Class.forName("com.jaymospowers.alchemy.Knowledge$State");
			knowledgeOf = lookup.findStatic(Class.forName("com.jaymospowers.alchemy.Knowledge"), "of", java.lang.invoke.MethodType.methodType(state, Player.class));
			stateResearch = lookup.findVirtual(state, "research", java.lang.invoke.MethodType.methodType(java.util.Set.class));
			stateSeen = lookup.findVirtual(state, "seen", java.lang.invoke.MethodType.methodType(java.util.Set.class));
			corruptionTotal = lookup.findStatic(Class.forName("com.jaymospowers.alchemy.Corruption"), "total",
				java.lang.invoke.MethodType.methodType(int.class, Player.class));
			fluxGet = lookup.findStatic(Class.forName("com.jaymospowers.alchemy.Flux"), "get", java.lang.invoke.MethodType.methodType(int.class,
				net.minecraft.server.level.ServerLevel.class, net.minecraft.core.BlockPos.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			knowledgeOf = null;
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no alchemy (older Powers?)", e);
		}
	}

	// ---- (0.7.231) blood magic: Powers' Hemomancy (cuts counted, opened, burst); forbidden magic's corruption ---------

	private static java.lang.invoke.@Nullable MethodHandle cuts, cut, hemorrhage, corruptionAdd;
	private static @Nullable Object lingering;
	private static boolean lookedForHemomancy;

	private static void hemomancy() {
		if (lookedForHemomancy) {
			return;
		}
		lookedForHemomancy = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		var lookup = java.lang.invoke.MethodHandles.publicLookup();
		Class<?> living = net.minecraft.world.entity.LivingEntity.class;
		try {
			Class<?> c = Class.forName("com.jaymospowers.core.wounds.Hemomancy");
			cuts = lookup.findStatic(c, "cuts", java.lang.invoke.MethodType.methodType(int.class, living));
			cut = lookup.findStatic(c, "cut", java.lang.invoke.MethodType.methodType(boolean.class, living));
			hemorrhage = lookup.findStatic(c, "hemorrhage", java.lang.invoke.MethodType.methodType(int.class, living,
				net.minecraft.world.entity.Entity.class, float.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Hemomancy (older Powers?)", e);
		}
		try {
			Class<?> corruption = Class.forName("com.jaymospowers.alchemy.Corruption");
			Class<?> kind = Class.forName("com.jaymospowers.alchemy.Corruption$Kind");
			for (Object k : kind.getEnumConstants()) {
				if (((Enum<?>)k).name().equals("LINGERING")) {
					lingering = k;
				}
			}
			corruptionAdd = lookup.findStatic(corruption, "add", java.lang.invoke.MethodType.methodType(void.class,
				net.minecraft.server.level.ServerPlayer.class, kind, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no alchemical corruption (older Powers?)", e);
		}
	}

	/** How many of {@code entity}'s parts bleed now (0 without Powers). */
	public static int cuts(net.minecraft.world.entity.LivingEntity entity) {
		hemomancy();
		try {
			return cuts == null ? 0 : (int)cuts.invoke(entity);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Opens a fresh cut on {@code entity}; false if none opened (or without Powers). */
	public static boolean cut(net.minecraft.world.entity.LivingEntity entity) {
		hemomancy();
		try {
			return cut != null && (boolean)cut.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Bursts {@code entity}'s open cuts, {@code times} bleed ticks each at once; how many burst (0 without Powers). */
	public static int hemorrhage(net.minecraft.world.entity.LivingEntity entity, net.minecraft.world.entity.@Nullable Entity by, float times) {
		hemomancy();
		try {
			return hemorrhage == null ? 0 : (int)hemorrhage.invoke(entity, by, times);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Lingering alchemical corruption for {@code player} (nothing without Powers' alchemy). */
	public static void corrupt(net.minecraft.server.level.ServerPlayer player, int amount) {
		hemomancy();
		if (corruptionAdd == null || lingering == null) {
			return;
		}
		try {
			corruptionAdd.invoke(player, lingering, amount);
		} catch (Throwable e) {
			// (no corruption, then)
		}
	}

	// ---- (0.7.236) mana: meditation, corruption, vis ------------------------------------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle meditateTicks, sitTicks, corruptionOf, phialsCarried, essenceTotal;
	private static boolean lookedForMana;

	private static void lookForMana() {
		if (lookedForMana) {
			return;
		}
		lookedForMana = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		var lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			meditateTicks = lookup.findStatic(Class.forName("com.jaymospowers.core.Meditate"), "ticks", java.lang.invoke.MethodType.methodType(long.class, Player.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no Meditate (older Powers?)", e);
		}
		try {
			sitTicks = lookup.findStatic(Class.forName("com.jaymospowers.core.Meditate"), "sitTicks", java.lang.invoke.MethodType.methodType(long.class, Player.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no Meditate.sitTicks (older Powers?)", e);
		}
		try {
			corruptionOf = lookup.findStatic(Class.forName("com.jaymospowers.alchemy.Corruption"), "total", java.lang.invoke.MethodType.methodType(int.class, Player.class));
			Class<?> list = Class.forName("com.jaymospowers.alchemy.EssenceList");
			phialsCarried = lookup.findStatic(Class.forName("com.jaymospowers.alchemy.Phials"), "carried", java.lang.invoke.MethodType.methodType(list, Player.class));
			essenceTotal = lookup.findVirtual(list, "total", java.lang.invoke.MethodType.methodType(int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no alchemy (older Powers?)", e);
		}
	}

	/**
	 * Whether {@code player} has settled into meditating (or shadowboxing) with Powers' Meditate key. (2026-12-17) A plain
	 * sit (Powers' Sit key, a seat) no longer counts: see {@link #sat}.
	 */
	public static boolean meditating(Player player) {
		lookForMana();
		try {
			return meditateTicks != null && (long)meditateTicks.invoke(player) >= MEDITATE_SETTLE;
		} catch (Throwable e) {
			return false;
		}
	}

	/** (2026-12-17) Whether {@code player} has settled into a sit of either kind (a plain rest or meditation), with Powers. */
	public static boolean sat(Player player) {
		lookForMana();
		if (sitTicks == null) {
			return meditating(player);
		}
		try {
			return (long)sitTicks.invoke(player) >= MEDITATE_SETTLE;
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' Meditate.SETTLE: ticks of stillness before meditation counts. */
	static final long MEDITATE_SETTLE = 40L;

	/** {@code player}'s alchemical corruption, all kinds (0 without Powers; on a client, only its own player's is known). */
	public static int corruption(Player player) {
		lookForMana();
		try {
			return corruptionOf == null ? 0 : (int)corruptionOf.invoke(player);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** How much alchemical essence (vis) {@code player} carries in phials (0 without Powers). */
	public static int visCarried(Player player) {
		lookForMana();
		if (phialsCarried == null || essenceTotal == null) {
			return 0;
		}
		try {
			return (int)essenceTotal.invoke(phialsCarried.invoke(player));
		} catch (Throwable e) {
			return 0;
		}
	}

	// ---- (0.7.237) spirits: finishers and screen shakes ---------------------------------------------------------------

	private static boolean lookedForSpirits;
	private static java.lang.invoke.@Nullable MethodHandle helpless, shake;

	private static void lookForSpirits() {
		if (lookedForSpirits) {
			return;
		}
		lookedForSpirits = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			helpless = lookup.findStatic(Class.forName("com.jaymospowers.core.finisher.Finishers"), "helpless",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
			shake = lookup.findStatic(Class.forName("com.jaymospowers.core.Shakes"), "send",
				java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, float.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no finishers or shakes (older Powers?)", e);
		}
	}

	/** Whether {@code body} lies helpless for a finisher (downed, crippled): Powers' {@code Finishers.helpless}; false without Powers. */
	public static boolean helpless(LivingEntity body) {
		lookForSpirits();
		try {
			return helpless != null && (boolean)helpless.invoke(body);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Shakes {@code player}'s screen with Powers' shake ({@code strength} about 0.3 a nudge, 1 a blow); nothing without Powers. */
	public static void shake(net.minecraft.server.level.ServerPlayer player, float strength) {
		lookForSpirits();
		try {
			if (shake != null) {
				shake.invoke(player, strength);
			}
		} catch (Throwable ignored) {
		}
	}

	// ---- (0.7.549) felt from a place: stomps, smashes, landings; and a cannon's report ----------------------------------

	private static boolean lookedForAround;
	private static java.lang.invoke.@Nullable MethodHandle shakeAround;
	/** Powers' own cannon report (its sound file is Powers'); played only with Powers there. */
	private static final Identifier REPORT = Identifier.fromNamespaceAndPath("jaymospowers", "blast.report");

	/**
	 * Everyone within {@code range} of {@code at} feels a shake (about 1 a blow, 3 a big blast), weaker with distance and
	 * kicked away from {@code at}: Powers' {@code Shakes.around}; nothing without Powers.
	 */
	public static void shakeAround(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, double range, float strength) {
		if (!lookedForAround) {
			lookedForAround = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					shakeAround = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Shakes"), "around",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class,
							net.minecraft.world.phys.Vec3.class, double.class, float.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no shakes from a place (older Powers?)", e);
				}
			}
		}
		try {
			if (shakeAround != null) {
				shakeAround.invoke(level, at, range, strength);
			}
		} catch (Throwable ignored) {
		}
	}

	/**
	 * A cannon goes off at {@code at}: with Powers, its own report (a hard thump that carries, muffles and shakes with
	 * distance); without, vanilla's explosion sound as before.
	 */
	public static void cannonReport(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, float volume, float pitch) {
		net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound = FabricLoader.getInstance().isModLoaded("jaymospowers")
			? net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvent.createVariableRangeEvent(REPORT))
			: net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE;
		level.playSound(null, at.x, at.y, at.z, sound, net.minecraft.sounds.SoundSource.HOSTILE, volume, pitch);
	}

	/** (0.7.297) Powers' {@code SwallowedPower.take(ServerPlayer, LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle takePower;
	private static boolean lookedForTake;

	/**
	 * (0.7.297) A Rubber-folk swallowed {@code body} (a player, or a gifted villager): {@code taker} takes on its power, in
	 * place of the last one they took. Its name, or null if it had none (or without Powers).
	 */
	public static net.minecraft.network.chat.@Nullable Component takePower(net.minecraft.server.level.ServerPlayer taker, LivingEntity body) {
		if (!lookedForTake) {
			lookedForTake = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					takePower = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.SwallowedPower"), "take",
						java.lang.invoke.MethodType.methodType(net.minecraft.network.chat.Component.class, net.minecraft.server.level.ServerPlayer.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' swallowed powers (older Powers?)", e);
				}
			}
		}
		if (takePower == null) {
			return null;
		}
		try {
			return (net.minecraft.network.chat.Component)takePower.invoke(taker, body);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers couldn't hand a swallowed power on", e);
			return null;
		}
	}

	/** (0.7.312) Powers' {@code SwallowedPower.drop(ServerPlayer)}. */
	private static java.lang.invoke.@Nullable MethodHandle dropPower;
	private static boolean lookedForDrop;

	/** (0.7.312) A Rubber-folk brought up their last swallow: the power they took from it leaves them (nothing without Powers 0.17.134). */
	public static void dropPower(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForDrop) {
			lookedForDrop = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					dropPower = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.SwallowedPower"), "drop",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' SwallowedPower.drop (older Powers?)", e);
				}
			}
		}
		try {
			if (dropPower != null) {
				dropPower.invoke(player);
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers couldn't take a swallowed power back", e);
		}
	}

	/**
	 * Tells {@code listener} of every forging finished on one of Powers' Smithing Anvils (the smith and the result), by adding
	 * it to Powers' {@code Provenance.FORGED_LISTENERS}. Nothing happens without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void onForged(java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, net.minecraft.world.item.ItemStack> listener) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.tinkering.smithing.Provenance").getField("FORGED_LISTENERS").get(null);
			((java.util.List<java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, net.minecraft.world.item.ItemStack>>)list).add(listener);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' forging (older Powers?)", e);
		}
	}

	/**
	 * Tells {@code carrier} of everything one of Powers' Tinker Stations makes from a forged head (the head, and what is made
	 * of it), by adding it to Powers' {@code Grades.CARRIERS}. Nothing happens without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void onAssembled(java.util.function.BiConsumer<net.minecraft.world.item.ItemStack, net.minecraft.world.item.ItemStack> carrier) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.tinkering.smithing.Grades").getField("CARRIERS").get(null);
			((java.util.List<java.util.function.BiConsumer<net.minecraft.world.item.ItemStack, net.minecraft.world.item.ItemStack>>)list).add(carrier);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Tinker Station carriers (older Powers?)", e);
		}
	}

	/**
	 * (0.7.616) Tells {@code listener} of every parry on the server (the player and whom they parried, null for an arrow), by
	 * listening on Powers' {@code Guard.PARRIED} event. Nothing happens without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void onParry(java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, @Nullable LivingEntity> listener) {
		onParry((player, attacker, perfect) -> listener.accept(player, attacker));
	}

	/** A parry heard ({@link #onParry(ParryHeard)}): who parried, whose blow (or null), and whether it was a perfect one. */
	@FunctionalInterface
	public interface ParryHeard {
		void heard(net.minecraft.server.level.ServerPlayer player, @Nullable LivingEntity attacker, boolean perfect);
	}

	/** {@link #onParry(java.util.function.BiConsumer)}, told whether each parry was a perfect one. */
	public static void onParry(ParryHeard listener) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> parry = Class.forName("com.jaymospowers.fight.Guard$Parry");
			Object event = Class.forName("com.jaymospowers.fight.Guard").getField("PARRIED").get(null);
			Object proxy = java.lang.reflect.Proxy.newProxyInstance(parry.getClassLoader(), new Class<?>[] {parry}, (self, method, args) -> {
				if ("parried".equals(method.getName()) && args != null && args.length >= 2) {
					listener.heard((net.minecraft.server.level.ServerPlayer)args[0], (LivingEntity)args[1],
						args.length >= 3 && args[2] instanceof Boolean perfect && perfect);
					return null;
				}
				return switch (method.getName()) {
					case "hashCode" -> System.identityHashCode(self);
					case "equals" -> self == args[0];
					case "toString" -> "Kingdoms parry listener";
					default -> null;
				};
			});
			((net.fabricmc.fabric.api.event.Event<Object>)event).register(proxy);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Guard.PARRIED (older Powers?)", e);
		}
	}

	/**
	 * (0.7.383) Tells {@code listener} of every tool with iron (or better) in it taken from one of Powers' Tinker Stations (the
	 * builder and the tool): Powers' {@code Tinkering.TOOL_BUILT_LISTENERS}. Nothing happens without Powers (or an older one).
	 */
	public static void onToolBuilt(java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, net.minecraft.world.item.ItemStack> listener) {
		listen("com.jaymospowers.tinkering.Tinkering", "TOOL_BUILT_LISTENERS", listener);
	}

	/**
	 * (0.7.380) Adds {@code listener} to one of Powers' public listener lists ({@code owner}'s static {@code field}, a
	 * {@code List<BiConsumer<ServerPlayer, ?>>}): {@code Carry.PICKED_UP_LISTENERS} and the like ({@link Rescues}).
	 * Nothing happens without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static <T> void listen(String owner, String field, java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, T> listener) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName(owner).getField(field).get(null);
			((java.util.List<java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, T>>)list).add(listener);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' {}.{} (older Powers?)", owner, field, e);
		}
	}

	/**
	 * (Andy's pick f6, 2026-12-17) Powers' body menu and "Reviving ..." bar name a body as the player knows them
	 * ({@link Introductions#called}): a stranger you haven't met is "Male Villager" there too, not their real name.
	 */
	@SuppressWarnings("unchecked")
	static void knownNames() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.BodyMenu").getField("KNOWN_NAME").get(null);
			((java.util.List<java.util.function.BiFunction<net.minecraft.world.entity.player.Player, net.minecraft.world.entity.Entity, net.minecraft.network.chat.Component>>)list)
				.add(Introductions::called);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' BodyMenu.KNOWN_NAME (older Powers?)", e);
		}
	}

	/** (Andy's pick f1) Adds {@code refuses} to Powers' {@code Downed.REFUSES_FOOD}: what a downed one won't be fed to get them up. */
	@SuppressWarnings("unchecked")
	static void refusesFood(java.util.function.BiPredicate<net.minecraft.world.entity.LivingEntity, net.minecraft.world.item.ItemStack> refuses) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Downed").getField("REFUSES_FOOD").get(null);
			((java.util.List<java.util.function.BiPredicate<net.minecraft.world.entity.LivingEntity, net.minecraft.world.item.ItemStack>>)list).add(refuses);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Downed.REFUSES_FOOD (older Powers?)", e);
		}
	}

	/**
	 * (0.7.509) Adds {@code bonus} to Powers' {@code Forging.ZONE_BONUS}: how much wider the Smithing Anvil's perfect zone is for
	 * this smith (the Anvil-Father's True Strike). Nothing happens without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void zoneBonus(java.util.function.ToDoubleFunction<net.minecraft.server.level.ServerPlayer> bonus) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.tinkering.smithing.Forging").getField("ZONE_BONUS").get(null);
			((java.util.List<java.util.function.ToDoubleFunction<net.minecraft.server.level.ServerPlayer>>)list).add(bonus);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Forging.ZONE_BONUS (older Powers?)", e);
		}
	}

	/** (0.7.319) Powers' {@code ZFighterNpcs.talk(ServerPlayer, LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle zfighterTalk;
	private static boolean lookedForZFighterTalk;

	/**
	 * (0.7.319) "Talk about work" (or "Talk about training") with one of Powers' Z Fighter characters ({@link ZFighterFolk}):
	 * their talk screen. False without Powers, or when they had nothing to say.
	 */
	public static boolean zfighterTalk(net.minecraft.server.level.ServerPlayer player, LivingEntity speaker) {
		if (!lookedForZFighterTalk) {
			lookedForZFighterTalk = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					zfighterTalk = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterNpcs"), "talk",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Z Fighter talk (older Powers?)", e);
				}
			}
		}
		if (zfighterTalk == null) {
			return false;
		}
		try {
			return (boolean)zfighterTalk.invoke(player, speaker);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't talk with {}", speaker.getName().getString(), e);
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle zfighterVisits;
	private static boolean lookedForZFighterVisits;

	/** Whether {@code speaker} has come to see {@code player} about something (Powers' {@code ZFighterNpcs.visits}). False without Powers. */
	public static boolean zfighterVisits(net.minecraft.server.level.ServerPlayer player, LivingEntity speaker) {
		if (!lookedForZFighterVisits) {
			lookedForZFighterVisits = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					zfighterVisits = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterNpcs"), "visits",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Z Fighter visits (older Powers?)", e);
				}
			}
		}
		if (zfighterVisits == null) {
			return false;
		}
		try {
			return (boolean)zfighterVisits.invoke(player, speaker);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't ask what {} came for", speaker.getName().getString(), e);
			return false;
		}
	}

	/** Powers' {@code ZFighterNpcs.opening} and {@code with}. */
	private static java.lang.invoke.@Nullable MethodHandle zfighterOpening, zfighterWith;
	private static boolean lookedForZFighterWith;

	private static void lookForZFighterWith() {
		if (lookedForZFighterWith) {
			return;
		}
		lookedForZFighterWith = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> npcs = Class.forName("com.jaymospowers.power.zfighter.ZFighterNpcs");
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			zfighterOpening = lookup.findStatic(npcs, "opening",
				java.lang.invoke.MethodType.methodType(net.minecraft.network.chat.Component.class, net.minecraft.server.level.ServerPlayer.class, LivingEntity.class));
			zfighterWith = lookup.findStatic(npcs, "with",
				java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find who's out with whom in Jaymo's Powers (older Powers?)", e);
		}
	}

	/** What {@code speaker} says as {@code player} turns to them, if they came along together (a partner in the Patrol); else null. */
	public static net.minecraft.network.chat.@Nullable Component zfighterOpening(net.minecraft.server.level.ServerPlayer player, LivingEntity speaker) {
		lookForZFighterWith();
		if (zfighterOpening == null) {
			return null;
		}
		try {
			return (net.minecraft.network.chat.Component)zfighterOpening.invoke(player, speaker);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't ask how {} opens", speaker.getName().getString(), e);
			return null;
		}
	}

	/** Whether {@code speaker} is out with {@code player} (their partner in the Patrol, or one of their two). False without Powers. */
	public static boolean zfighterWith(net.minecraft.server.level.ServerPlayer player, LivingEntity speaker) {
		if (!ZFighterFolk.is(speaker)) {
			return false;
		}
		lookForZFighterWith();
		if (zfighterWith == null) {
			return false;
		}
		try {
			return (boolean)zfighterWith.invoke(player, speaker);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't ask who {} is with", speaker.getName().getString(), e);
			return false;
		}
	}

	// ---- (0.7.342) Will (Will) --------------------------------------------------------------------------------------

	/** Powers' {@code Downed.knockOut} and {@code ZFighterScouter.powerLevel}. */
	private static java.lang.invoke.@Nullable MethodHandle knockOut, powerLevel;
	private static boolean lookedForWill;

	private static void lookForWill() {
		if (lookedForWill) {
			return;
		}
		lookedForWill = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			knockOut = lookup.findStatic(Class.forName("com.jaymospowers.core.wounds.Downed"), "knockOut", java.lang.invoke.MethodType.methodType(boolean.class,
				net.minecraft.server.level.ServerLevel.class, LivingEntity.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' knock-out (older Powers?)", e);
		}
		try {
			powerLevel = lookup.findStatic(Class.forName("com.jaymospowers.power.zfighter.ZFighterScouter"), "powerLevel",
				java.lang.invoke.MethodType.methodType(int.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' power levels (older Powers?)", e);
		}
	}

	/** (0.7.342) Knocks {@code entity} out where it stands for {@code ticks}, by Powers' downing; false without Powers or if it can't be. */
	public static boolean knockOut(net.minecraft.server.level.ServerLevel level, LivingEntity entity, int ticks) {
		lookForWill();
		try {
			return knockOut != null && (boolean)knockOut.invoke(level, entity, ticks);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle sceneOut;
	private static boolean sceneOutLooked;

	/**
	 * Out cold for {@code ticks}, the black drawn with {@code line} (a lang key) and no mashing to come round sooner (Powers'
	 * {@code Mortality.sceneOut}); a plain knock-out with an older Powers. False without Powers.
	 */
	public static boolean sceneOut(net.minecraft.server.level.ServerPlayer player, String line, int ticks) {
		if (!sceneOutLooked) {
			sceneOutLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					sceneOut = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Mortality"),
						"sceneOut", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, String.class,
							int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality.sceneOut (older Powers?)", e);
				}
			}
		}
		if (sceneOut == null) {
			return knockOut(player.level(), player, ticks);
		}
		try {
			return (boolean)sceneOut.invoke(player, line, ticks);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle setDownCarried;
	private static boolean setDownLooked;

	/**
	 * One carried off out cold is set down, or dropped on the way (Powers' {@code CarriedOut.setDown}: no black, the lids
	 * open from where they were; still out cold, at most {@code tail} ticks of it left). An older Powers: out cold
	 * {@code tail} ticks, as before. False without Powers.
	 */
	public static boolean setDownCarried(net.minecraft.server.level.ServerPlayer player, int tail) {
		if (!setDownLooked) {
			setDownLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					setDownCarried = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.CarriedOut"),
						"setDown", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' CarriedOut.setDown (older Powers?)", e);
				}
			}
		}
		if (setDownCarried == null) {
			return knockOut(player.level(), player, tail);
		}
		try {
			setDownCarried.invoke(player, tail);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle turnOut;
	private static boolean turnOutLooked;

	/**
	 * (0.7.654) Out cold for {@code ticks} to finish a turning (Powers' {@code Mortality.turnOut}: the black with the
	 * turning's colour, {@code tint} RGB, at its edges); a plain knock-out with an older Powers. False without Powers.
	 */
	public static boolean turnOut(net.minecraft.server.level.ServerPlayer player, int tint, int ticks) {
		if (!turnOutLooked) {
			turnOutLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					turnOut = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Mortality"),
						"turnOut", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, int.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality.turnOut (older Powers?)", e);
				}
			}
		}
		if (turnOut == null) {
			return knockOut(player.level(), player, ticks);
		}
		try {
			return (boolean)turnOut.invoke(player, tint, ticks);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle slipperyOf;
	private static boolean slipperyLooked;

	private static java.lang.invoke.@Nullable MethodHandle brinkPast;
	private static boolean brinkLooked;

	/**
	 * Whether {@code player} is far enough into a real fight for a brush with death to wake something (Powers' hidden
	 * fight meter, {@code core/Brink}). Without Powers there is no meter, and any brush with death counts.
	 */
	public static boolean brinkPast(net.minecraft.world.entity.player.Player player) {
		if (!brinkLooked) {
			brinkLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					brinkPast = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Brink"), "past",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.player.Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Brink.past (older Powers?)", e);
				}
			}
		}
		if (brinkPast == null) {
			return true;
		}
		try {
			return (boolean) brinkPast.invoke(player);
		} catch (Throwable e) {
			return true;
		}
	}

	/** {@code entity} is a player in Slipfin's form, too slick to grab (Powers' {@code Slipfin.slippery}); false without Powers. */
	public static boolean slippery(net.minecraft.world.entity.@Nullable Entity entity) {
		if (!slipperyLooked) {
			slipperyLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					slipperyOf = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.xenoform.forms.Slipfin"),
						"slippery", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Slipfin.slippery (older Powers?)", e);
				}
			}
		}
		if (slipperyOf == null || entity == null) {
			return false;
		}
		try {
			return (boolean)slipperyOf.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle fitProsthetics;
	private static boolean fitProstheticsLooked;

	/**
	 * {@code helper} straps on the prosthetics downed {@code patient} carries or that lie near them (Powers'
	 * {@code Prosthetics.fitFrom}). How many went on; 0 without Powers.
	 */
	public static int fitProsthetics(net.minecraft.server.level.ServerPlayer patient, LivingEntity helper) {
		if (!fitProstheticsLooked) {
			fitProstheticsLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					fitProsthetics = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Prosthetics"),
						"fitFrom", java.lang.invoke.MethodType.methodType(int.class, net.minecraft.server.level.ServerPlayer.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Prosthetics.fitFrom (older Powers?)", e);
				}
			}
		}
		try {
			return fitProsthetics == null ? 0 : (int)fitProsthetics.invoke(patient, helper);
		} catch (Throwable e) {
			return 0;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle carried;
	private static boolean carriedLooked;

	private static java.lang.invoke.@Nullable MethodHandle executeOrder;
	private static boolean executeLooked;

	/**
	 * {@code mob} sets out to execute downed {@code player} (Powers' {@code MobExecutions.order}: the walk over, the film,
	 * the blow); false if it can't, or without Powers.
	 */
	public static boolean orderExecution(net.minecraft.world.entity.Mob mob, net.minecraft.server.level.ServerPlayer player) {
		if (!executeLooked) {
			executeLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					executeOrder = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.MobExecutions"),
						"order", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Mob.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' MobExecutions.order (older Powers?)", e);
				}
			}
		}
		try {
			return executeOrder != null && (boolean)executeOrder.invoke(mob, player);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle executeByMob;
	private static boolean executeByMobLooked;

	/**
	 * {@code by} (a mob) finishes downed {@code entity}: their death now, credited to {@code by} (Powers' {@code Downed.execute}
	 * for a mob). Without Powers, magic past any health they have.
	 */
	public static void executeBy(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.LivingEntity entity, net.minecraft.world.entity.Mob by) {
		if (!executeByMobLooked) {
			executeByMobLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					executeByMob = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Downed"), "execute",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class, net.minecraft.world.entity.LivingEntity.class,
							net.minecraft.world.entity.Mob.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Downed.execute for a mob (older Powers?)", e);
				}
			}
		}
		if (executeByMob != null) {
			try {
				executeByMob.invoke(level, entity, by);
				if (!entity.isAlive()) {
					return;
				}
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("Powers' Downed.execute failed: {}", e.toString());
			}
		}
		entity.hurtServer(level, level.damageSources().indirectMagic(by, by), Float.MAX_VALUE);
	}

	/** Someone is carrying {@code entity} in their arms or dragging it (Powers' {@code Carry.isCarried}); false without Powers. */
	public static boolean isCarried(net.minecraft.world.entity.Entity entity) {
		if (!carriedLooked) {
			carriedLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					carried = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Carry"),
						"isCarried", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Carry.isCarried (older Powers?)", e);
				}
			}
		}
		try {
			return carried != null && (boolean)carried.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.342) {@code entity}'s power level, as a Z Fighter's scouter reads it; 0 without Powers. */
	public static int powerLevel(LivingEntity entity) {
		lookForWill();
		try {
			return powerLevel == null ? 0 : (int)powerLevel.invoke(entity);
		} catch (Throwable e) {
			return 0;
		}
	}

	// ---- (0.7.381) Weapon Forms: poise and lock-on -------------------------------------------------------------------

	/** Powers' {@code ZFighterPoise.wear(LivingEntity, float)} and {@code knockedOut(LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle poiseWear, poiseKnockedOut;
	private static boolean lookedForPoise;

	private static void lookForPoise() {
		if (lookedForPoise) {
			return;
		}
		lookedForPoise = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			Class<?> poise = Class.forName("com.jaymospowers.power.zfighter.ZFighterPoise");
			poiseWear = lookup.findStatic(poise, "wear", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, float.class));
			poiseKnockedOut = lookup.findStatic(poise, "knockedOut", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no poise (older Powers?)", e);
		}
	}

	/** (0.7.381) Wears {@code amount} off {@code target}'s poise (a stagger when it breaks, a K.O. on a second break); false without Powers' poise. */
	public static boolean wearPoise(LivingEntity target, float amount) {
		lookForPoise();
		try {
			if (poiseWear != null) {
				poiseWear.invoke(target, amount);
				return true;
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	/** (0.7.381) Whether {@code target}'s poise is broken to a K.O. just now (it lies open to a masterstroke); false without Powers. */
	public static boolean poiseBroken(LivingEntity target) {
		lookForPoise();
		try {
			return poiseKnockedOut != null && (boolean)poiseKnockedOut.invoke(target);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * Andy (2026-11-13): "finesse stat should increase accuracy". Hands Powers' lock-on (its {@code LockOnRegions.finesse})
	 * how far a player's Finesse has come (0 to 1), so their aimed head shots miss and glance less. Server side.
	 */
	public static void shareFinesse() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.lang.reflect.Field field = Class.forName("com.jaymospowers.core.LockOnRegions").getField("finesse");
			java.util.function.ToDoubleFunction<Player> share = player -> Stats.value(player, Stats.Stat.FINESSE) / (double)Stats.MAX;
			field.set(null, share);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Couldn't hand Jaymo's Powers the Finesse stat (older Powers?)", e);
		}
	}

	/**
	 * Class trees patch 8: hands Jaymo's Powers what three tree perks need of it. A Ranger's Heartseeker says which aimed
	 * shots can't miss or glance ({@code LockOnRegions.sure}); a Brute's Thick Skull how likely a blow to the head is to knock
	 * them out ({@code Downed.headKnock}); a Brute's Scar Tissue how soon their wounds close ({@code Bleeding.closing}).
	 */
	public static void shareExtras() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.util.function.BiPredicate<net.minecraft.world.entity.LivingEntity, net.minecraft.world.damagesource.DamageSource> sure = RogueExtras::sure;
			Class.forName("com.jaymospowers.core.LockOnRegions").getField("sure").set(null, sure);
			java.util.function.ToDoubleFunction<net.minecraft.world.entity.LivingEntity> skull = WarExtras::headKnock;
			Class.forName("com.jaymospowers.core.wounds.Downed").getField("headKnock").set(null, skull);
			java.util.function.ToDoubleFunction<net.minecraft.world.entity.LivingEntity> closing = WarExtras::closing;
			Class.forName("com.jaymospowers.core.wounds.Bleeding").getField("closing").set(null, closing);
			java.util.function.ToDoubleFunction<net.minecraft.world.entity.player.Player> fletch = RogueExtras::fletchShare;
			Class.forName("com.jaymospowers.tinkering.fletching.Fletching").getField("more").set(null, fletch);
			// (last: a Powers without it keeps the ones above) a blood Sorcerer's Hide turns half their own bleeding
			java.util.function.ToDoubleFunction<net.minecraft.world.entity.LivingEntity> bleed = ArcaneExtras::bleedHarm;
			Class.forName("com.jaymospowers.core.wounds.Bleeding").getField("harm").set(null, bleed);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Couldn't hand Jaymo's Powers the class trees' extras (older Powers?)", e);
		}
		try {
			// a Brute wrestles mobs down (and throws them) from the start, whatever their brawn (Wrestle)
			java.util.function.Predicate<net.minecraft.world.entity.player.Player> wrestler = WarExtras::wrestles;
			Class.forName("com.jaymospowers.core.Wrestle").getField("granted").set(null, wrestler);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Couldn't hand Jaymo's Powers the Brute's wrestling (older Powers?)", e);
		}
	}

	/**
	 * Hands Jaymo's Powers the {@link Harness}: what a blow meets in its layers and what it weighs ({@code ArmourKind.harness}),
	 * how much likelier a head blow glances off a shut visor ({@code LockOnRegions.face}), and who may have plate gilded
	 * at the anvil ({@code HeraldryForging.noble}).
	 */
	public static void shareHarness() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.util.function.BiFunction<LivingEntity, String, java.util.List<net.minecraft.world.item.ItemStack>> layers = Harness::layers;
			Class.forName("com.jaymospowers.core.ArmourKind").getField("harness").set(null, layers);
			java.util.function.ToDoubleFunction<LivingEntity> face = Visors::glance;
			Class.forName("com.jaymospowers.core.LockOnRegions").getField("face").set(null, face);
			java.util.function.Predicate<net.minecraft.server.level.ServerPlayer> noble = p -> HeraldryWear.noble(p.level().getServer(), p.getUUID());
			Class.forName("com.jaymospowers.tinkering.smithing.HeraldryForging").getField("noble").set(null, noble);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Couldn't hand Jaymo's Powers the harness (older Powers?)", e);
		}
		// (medieval picks) which realm each smith is sworn to and which designs a realm keeps (RealmPatterns.sworn, .keeps),
		// and who knows each people's steel (RealmSteels.knows)
		try {
			java.util.function.Function<net.minecraft.server.level.ServerPlayer, String> sworn =
				p -> HeraldryWear.sworn(p.level().getServer(), p.getUUID());
			java.util.function.BiPredicate<String, String> keeps = HeraldryWear::keeps;
			Class<?> realms = Class.forName("com.jaymospowers.tinkering.smithing.RealmPatterns");
			realms.getField("sworn").set(null, sworn);
			realms.getField("keeps").set(null, keeps);
			java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, String> knows = PowersCompat::knowsSteel;
			Class.forName("com.jaymospowers.tinkering.smithing.RealmSteels").getField("knows").set(null, knows);
			// and who knows steelmaking (RealmSteels.steelKnown): the realm's steel blueprint, SteelRealms
			java.util.function.Predicate<net.minecraft.server.level.ServerPlayer> steel = SteelRealms::knows;
			Class.forName("com.jaymospowers.tinkering.smithing.RealmSteels").getField("steelKnown").set(null, steel);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Couldn't hand Jaymo's Powers the realm designs and steels (older Powers?)", e);
		}
	}

	/**
	 * Whether {@code smith} knows the working of a people's steel (a Powers {@code Molten} id): deep steel is the
	 * Stoneborn's, bright steel the Sylvan's (the forest folk), each known to one of that blood or one sworn to a haven of
	 * it (or of all four); the orcs' ash bronze is known to those sworn to a haven that lives alongside the tribes.
	 */
	static boolean knowsSteel(net.minecraft.server.level.ServerPlayer smith, String metal) {
		net.minecraft.server.MinecraftServer server = smith.level().getServer();
		Faction f = Factions.of(server, smith.getUUID());
		if ("ash_bronze".equals(metal)) {
			return Havens.greenskin(server, f);
		}
		Heritage.Kind people = "deep_steel".equals(metal) ? Heritage.Kind.STONEBORN : "bright_steel".equals(metal) ? Heritage.Kind.SYLVAN : null;
		if (people == null) {
			return true;
		}
		if (Heritage.is(smith, people)) {
			return true;
		}
		String haven = Havens.of(server, f);
		return haven.equals(people.key()) || haven.equals(Havens.MIXED);
	}

	/** Powers' {@code LockOnClient}: its private {@code pick(Minecraft, LocalPlayer)} and {@code locked}/{@code blind} fields, and the {@code LockOn.Packet(int)} record. */
	private static java.lang.reflect.@Nullable Method lockPick;
	private static java.lang.reflect.@Nullable Field lockLocked, lockBlind;
	private static java.lang.reflect.@Nullable Constructor<?> lockPacket;
	/** Powers' {@code LockOnClient.heldId()} and {@code softId()}: a fight's lock and the social lock (newer Powers). */
	private static java.lang.reflect.@Nullable Method lockHeldId, lockSoftId;
	private static boolean lookedForLock;

	private static void lookForLock() {
		if (lookedForLock) {
			return;
		}
		lookedForLock = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> client = Class.forName("com.jaymospowers.client.LockOnClient");
			java.lang.reflect.Method pick = client.getDeclaredMethod("pick", Class.forName("net.minecraft.client.Minecraft"),
				Class.forName("net.minecraft.client.player.LocalPlayer"));
			java.lang.reflect.Field locked = client.getDeclaredField("locked");
			java.lang.reflect.Field blind = client.getDeclaredField("blind");
			java.lang.reflect.Constructor<?> packet = Class.forName("com.jaymospowers.core.LockOn$Packet").getConstructor(int.class);
			pick.setAccessible(true);
			locked.setAccessible(true);
			blind.setAccessible(true);
			lockPick = pick;
			lockLocked = locked;
			lockBlind = blind;
			lockPacket = packet;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Couldn't reach Jaymo's Powers' lock-on (older Powers?)", e);
		}
		try {
			Class<?> client = Class.forName("com.jaymospowers.client.LockOnClient");
			lockHeldId = client.getMethod("heldId");
			lockSoftId = client.getMethod("softId");
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no social lock (older Powers?)", e);
		}
	}

	/** Client side: whether this client's Powers lock-on holds a target now (false without Powers). */
	public static boolean lockedClient() {
		return lockedId() >= 0;
	}

	/** (0.7.381) The id of the foe Powers' client has locked, or -1 (none, or without Powers). */
	public static int lockedId() {
		lookForLock();
		try {
			// a fight's lock only: the social lock (out of combat mode) is no one's here
			return lockHeldId != null ? (int)lockHeldId.invoke(null) : lockLocked == null ? -1 : lockLocked.getInt(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return -1;
		}
	}

	/** {@link #hailSight}: no blocks stopping sight or words between, a thin wall close by, or neither. */
	public static final int SIGHT_CLEAR = 2, SIGHT_WALL = 1, SIGHT_NONE = 0;
	private static java.util.function.@Nullable ToIntBiFunction<net.minecraft.world.entity.Entity, net.minecraft.world.entity.Entity> hailSight;
	private static boolean lookedForHailSight;

	/**
	 * (Andy 2026-12-18) How {@code to} stands from {@code from} for a hail, by Powers' {@code HailSight}, so the dot and who
	 * hears you agree: {@link #SIGHT_CLEAR} past see-through blocks (bars, grates, fences, glass, leaves, open doors),
	 * {@link #SIGHT_WALL} through one block of wall within 6 blocks (heard, not seen), else {@link #SIGHT_NONE}. Without
	 * Powers: Minecraft's line of sight, clear or none.
	 */
	@SuppressWarnings("unchecked")
	public static int hailSight(net.minecraft.world.entity.Entity from, net.minecraft.world.entity.Entity to) {
		if (!lookedForHailSight) {
			lookedForHailSight = true;
			Object shared = FabricLoader.getInstance().getObjectShare().get("jaymospowers:hail_sight");
			if (shared instanceof java.util.function.ToIntBiFunction<?, ?> f) {
				hailSight = (java.util.function.ToIntBiFunction<net.minecraft.world.entity.Entity, net.minecraft.world.entity.Entity>) f;
			}
		}
		if (hailSight != null) {
			try {
				return hailSight.applyAsInt(from, to);
			} catch (RuntimeException e) {
				JaymosKingdoms.LOGGER.debug("Jaymo's Powers' hail sight failed", e);
			}
		}
		return from instanceof net.minecraft.world.entity.LivingEntity living && living.hasLineOfSight(to) ? SIGHT_CLEAR : SIGHT_NONE;
	}

	/** Client side: the id of the one Powers' social lock holds (out of combat mode, {@link Hails}), or -1. */
	public static int softLockId() {
		lookForLock();
		try {
			return lockSoftId == null ? -1 : (int)lockSoftId.invoke(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return -1;
		}
	}

	/** Powers' {@code LockOnClient.attending()} and {@code letGoOf(int)} (Powers since 2026-12-31). */
	private static java.lang.reflect.@Nullable Method lockAttending, lockLetGoOf;
	private static boolean lookedForHail;

	private static void lookForHail() {
		if (lookedForHail) {
			return;
		}
		lookedForHail = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> client = Class.forName("com.jaymospowers.client.LockOnClient");
			lockAttending = client.getMethod("attending");
			lockLetGoOf = client.getMethod("letGoOf", int.class);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers' hail doesn't stay held (older Powers?)", e);
		}
	}

	/**
	 * Client side: the one the social lock holds is by the crosshair, so the hail takes the mouse; looked away from, they stay
	 * held and it doesn't. True with a Powers older than that (its lock let go when looked away from).
	 */
	public static boolean attendingHail() {
		lookForHail();
		try {
			return lockAttending == null || (boolean)lockAttending.invoke(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return true;
		}
	}

	/** Client side: the social lock lets go of entity {@code id}, if it's them it holds. */
	public static void letGoOfHail(int id) {
		lookForHail();
		try {
			if (lockLetGoOf != null) {
				lockLetGoOf.invoke(null, id);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers' hail wouldn't let go", e);
		}
	}

	/**
	 * (0.7.550) Whether {@code player} is locked on with Powers' lock-on, on either side: the server asks Powers, the client
	 * reads its own lock (only right for the local player). Always false without Powers.
	 */
	public static boolean lockedOn(net.minecraft.world.entity.player.Player player) {
		if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
			return lockTarget(sp) != null;
		}
		return player.level().isClientSide() && lockedId() >= 0;
	}

	// ---- (0.7.625) Takedowns on the skill bar --------------------------------------------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle barMoves, castMove;
	private static boolean lookedForMoves;

	private static void lookForMoves() {
		if (lookedForMoves) {
			return;
		}
		lookedForMoves = true;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> takedowns = Class.forName("com.jaymospowers.combat.Takedowns");
				barMoves = java.lang.invoke.MethodHandles.publicLookup().findStatic(takedowns, "moves",
					java.lang.invoke.MethodType.methodType(java.util.List.class, net.minecraft.world.entity.player.Player.class));
				castMove = java.lang.invoke.MethodHandles.publicLookup().findStatic(takedowns, "cast",
					java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, String.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no takedowns for the skill bar (older Powers?)", e);
			}
		}
	}

	/** (0.7.625) Powers' {@code Takedowns.moves}: the takedowns {@code player} has on the skill bar now, either side; none without Powers. */
	@SuppressWarnings("unchecked")
	public static java.util.List<String> barMoves(net.minecraft.world.entity.player.Player player) {
		lookForMoves();
		try {
			return barMoves == null ? java.util.List.of() : (java.util.List<String>)barMoves.invoke(player);
		} catch (Throwable e) {
			return java.util.List.of();
		}
	}

	/** (0.7.625) Powers' {@code Takedowns.cast}: {@code move} from the skill bar. False if it didn't go. */
	public static boolean castMove(net.minecraft.server.level.ServerPlayer player, String move) {
		lookForMoves();
		try {
			return castMove != null && (boolean)castMove.invoke(player, move);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code core.BarKeys.keys}: its keys that can go on the skill bar (picks page "Rebind and takedowns windows"). */
	private static java.lang.invoke.@Nullable MethodHandle barKeys;
	private static boolean lookedForBarKeys;

	/**
	 * Powers' keys {@code player} could put on the skill bar now (a power key as {@code power_r}, the Takedowns window as
	 * {@code takedowns}, a saved stance as {@code stance_1}); none without Powers, or with an older one.
	 */
	@SuppressWarnings("unchecked")
	public static java.util.List<String> barKeys(net.minecraft.world.entity.player.Player player) {
		if (!lookedForBarKeys) {
			lookedForBarKeys = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					barKeys = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.BarKeys"), "keys",
						java.lang.invoke.MethodType.methodType(java.util.List.class, net.minecraft.world.entity.player.Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no keys for the skill bar (older Powers?)", e);
				}
			}
		}
		try {
			return barKeys == null ? java.util.List.of() : (java.util.List<String>)barKeys.invoke(player);
		} catch (Throwable e) {
			return java.util.List.of();
		}
	}

	// ---- (0.7.390) Lock-on ----------------------------------------------------------------------------------------

	/** Powers' {@code LockOn.target(ServerPlayer)}. */
	private static java.lang.invoke.@Nullable MethodHandle lockTarget;
	private static boolean lookedForLockTarget;

	/** (0.7.390) Who {@code player} is locked onto with Powers' lock-on (middle mouse), or null (always without Powers). */
	public static @Nullable LivingEntity lockTarget(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForLockTarget) {
			lookedForLockTarget = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					lockTarget = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.LockOn"), "target",
						java.lang.invoke.MethodType.methodType(LivingEntity.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' lock-on (older Powers?)", e);
				}
			}
		}
		try {
			return lockTarget == null ? null : (LivingEntity)lockTarget.invoke(player);
		} catch (Throwable e) {
			return null;
		}
	}

	/** Powers' {@code LockOn.focus(ServerPlayer)}. */
	private static java.lang.invoke.@Nullable MethodHandle lockFocus;
	private static boolean lookedForLockFocus;

	/**
	 * Whom {@code player}'s lock holds, the social lock's (out of combat mode) or a fight's, or null (always without Powers,
	 * or with a Powers older than the social lock). {@link #lockTarget} is a fight's only.
	 */
	public static @Nullable LivingEntity lockFocus(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForLockFocus) {
			lookedForLockFocus = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					lockFocus = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.LockOn"), "focus",
						java.lang.invoke.MethodType.methodType(LivingEntity.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no social lock (older Powers?)", e);
				}
			}
		}
		try {
			return lockFocus == null ? null : (LivingEntity)lockFocus.invoke(player);
		} catch (Throwable e) {
			return null;
		}
	}

	/** Powers' {@code BloodTrail.lay(ServerLevel, UUID, int, double, double, double, float, int)}. */
	private static java.lang.invoke.@Nullable MethodHandle layStain;
	private static boolean lookedForStain;

	/** (0.7.390) A blood stain of {@code colour}, this big, on the ground under (x, from, z), as Powers' blood trail lays them; nothing without Powers. */
	public static void stain(net.minecraft.server.level.ServerLevel level, int colour, double x, double from, double z, float size) {
		lookForStain();
		if (layStain == null) {
			return;
		}
		try {
			layStain.invoke(level, (java.util.UUID) null, colour, x, from, z, size, 0);
		} catch (Throwable e) {
			// no stain
		}
	}

	private static void lookForStain() {
		if (!lookedForStain) {
			lookedForStain = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> trail = Class.forName("com.jaymospowers.core.blood.BloodTrail");
					layStain = java.lang.invoke.MethodHandles.publicLookup().findStatic(trail, "lay",
						java.lang.invoke.MethodType.methodType(Class.forName("com.jaymospowers.core.blood.BloodTrail$Mark"), net.minecraft.server.level.ServerLevel.class,
							java.util.UUID.class, int.class, double.class, double.class, double.class, float.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' blood trail (older Powers?)", e);
				}
			}
		}
	}
	/** Powers' {@code BladeBlood.bleeds(LivingEntity)} and {@code BladeBlood.color(LivingEntity)} (0.7.514). */
	private static java.lang.invoke.@Nullable MethodHandle bleedsHandle, bloodColorHandle;
	private static boolean lookedForBlood2;

	/**
	 * (0.7.514) A drop of {@code bleeder}'s own blood on the ground under it, as Powers' blood trail lays them: marked as
	 * its, so it (and those who hunt by blood) can be tracked. Nothing without Powers, or for what has no blood.
	 */
	public static void trailDrop(net.minecraft.server.level.ServerLevel level, LivingEntity bleeder, float size) {
		if (!lookedForBlood2) {
			lookedForBlood2 = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> blood = Class.forName("com.jaymospowers.core.BladeBlood");
					var lookup = java.lang.invoke.MethodHandles.publicLookup();
					bleedsHandle = lookup.findStatic(blood, "bleeds", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
					bloodColorHandle = lookup.findStatic(blood, "color", java.lang.invoke.MethodType.methodType(int.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' blade blood (older Powers?)", e);
				}
			}
		}
		lookForStain();
		if (bleedsHandle == null || bloodColorHandle == null || layStain == null) {
			return;
		}
		try {
			if (!(boolean)bleedsHandle.invoke(bleeder)) {
				return;
			}
			int colour = (int)bloodColorHandle.invoke(bleeder);
			double x = bleeder.getX() + (level.getRandom().nextDouble() - 0.5) * 0.6, z = bleeder.getZ() + (level.getRandom().nextDouble() - 0.5) * 0.6;
			layStain.invoke(level, bleeder.getUUID(), colour, x, bleeder.getY() + 0.5, z, size, 6);
		} catch (Throwable e) {
			// no drop
		}
	}

	/**
	 * The colour (RGB) of {@code creature}'s blood as Powers' bleeding picks it ({@code BladeBlood.color}, heritage and kind), or
	 * -1 if it has none to show (no Powers, or it doesn't bleed). Read on either side.
	 */
	public static int bloodColour(LivingEntity creature) {
		lookForBlood();
		if (bleedsHandle == null || bloodColorHandle == null) {
			return -1;
		}
		try {
			return (boolean)bleedsHandle.invoke(creature) ? (int)bloodColorHandle.invoke(creature) & 0xFFFFFF : -1;
		} catch (Throwable e) {
			return -1;
		}
	}

	private static void lookForBlood() {
		if (lookedForBlood2) {
			return;
		}
		lookedForBlood2 = true;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> blood = Class.forName("com.jaymospowers.core.BladeBlood");
				var lookup = java.lang.invoke.MethodHandles.publicLookup();
				bleedsHandle = lookup.findStatic(blood, "bleeds", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
				bloodColorHandle = lookup.findStatic(blood, "color", java.lang.invoke.MethodType.methodType(int.class, LivingEntity.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' blade blood (older Powers?)", e);
			}
		}
	}

	/** Powers' {@code BladeBlood.squashed(LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle squashedHandle;
	private static boolean lookedForSquashed;

	/**
	 * {@code body} (a small spider or bug just squashed underfoot, {@code wild/SpiderSquash}) bursts flat in its own blood,
	 * a few drops and a splat sized to it, as Powers draws blood; nothing without Powers.
	 */
	public static void squashed(LivingEntity body) {
		if (!lookedForSquashed) {
			lookedForSquashed = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					squashedHandle = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.BladeBlood"),
						"squashed", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' squashed blood (older Powers?)", e);
				}
			}
		}
		if (squashedHandle == null) {
			return;
		}
		try {
			squashedHandle.invoke(body);
		} catch (Throwable e) {
			// no blood
		}
	}

	/** (0.7.630) Powers' {@code Tending.drinkAtGround(ServerPlayer)} (0.21.28). */
	private static java.lang.invoke.@Nullable MethodHandle drinkAtGround;
	private static boolean lookedForDrinkAtGround;

	/** (0.7.630) {@code player} goes down on hands and knees, mouth to the ground, drinking (Powers' TendPose); nothing without Powers. */
	public static void drinkAtGround(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForDrinkAtGround) {
			lookedForDrinkAtGround = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					drinkAtGround = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Tending"),
						"drinkAtGround", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no drinking pose (older Powers?)", e);
				}
			}
		}
		if (drinkAtGround != null) {
			try {
				drinkAtGround.invoke(player);
			} catch (Throwable e) {
				// no pose
			}
		}
	}

	/** Powers' {@code BloodTrail.draw(ServerLevel, Vec3, double, float, float, Consumer)} (0.19.62). */
	private static java.lang.invoke.@Nullable MethodHandle drawStains;
	private static boolean lookedForDraw;

	/**
	 * (0.7.481) Blood magic draws from the blood stains on the ground (Andy: "Blood magic should draw from stains on
	 * ground"): up to {@code each} of every stain within {@code range} of {@code at}, the nearest first, {@code most} in
	 * all; each drawn stain shrinks and fades. {@code drawn} hears where each lay. How much was drawn, in stain size (0
	 * without Powers, or an older one).
	 */
	public static float drawStains(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, double range, float each,
		float most, java.util.function.@Nullable Consumer<net.minecraft.world.phys.Vec3> drawn) {
		if (!lookedForDraw) {
			lookedForDraw = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					drawStains = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.blood.BloodTrail"), "draw",
						java.lang.invoke.MethodType.methodType(float.class, net.minecraft.server.level.ServerLevel.class, net.minecraft.world.phys.Vec3.class,
							double.class, float.class, float.class, java.util.function.Consumer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers' blood stains can't be drawn from (older Powers?)", e);
				}
			}
		}
		if (drawStains == null) {
			return 0.0F;
		}
		try {
			return (float) drawStains.invoke(level, at, range, each, most, drawn);
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	/** Powers' {@code BloodTrail.stains(ServerLevel, Vec3, double, int)} and {@code BloodTrail.scrub(ServerLevel, Vec3, double, float, boolean)}. */
	private static java.lang.invoke.@Nullable MethodHandle stainsNear, scrubHandle;
	private static boolean lookedForScrub;

	private static void lookForScrub() {
		if (!lookedForScrub) {
			lookedForScrub = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> trail = Class.forName("com.jaymospowers.core.blood.BloodTrail");
					var lookup = java.lang.invoke.MethodHandles.publicLookup();
					stainsNear = lookup.findStatic(trail, "stains", java.lang.invoke.MethodType.methodType(java.util.List.class,
						net.minecraft.server.level.ServerLevel.class, net.minecraft.world.phys.Vec3.class, double.class, int.class));
					scrubHandle = lookup.findStatic(trail, "scrub", java.lang.invoke.MethodType.methodType(float.class,
						net.minecraft.server.level.ServerLevel.class, net.minecraft.world.phys.Vec3.class, double.class, float.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers' blood stains can't be scrubbed (older Powers?)", e);
				}
			}
		}
	}

	/** Where Powers' blood stains lie within {@code range} of {@code at}, the nearest first, at most {@code most}; none without Powers. */
	@SuppressWarnings("unchecked")
	public static java.util.List<net.minecraft.world.phys.Vec3> bloodStains(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at,
		double range, int most) {
		lookForScrub();
		if (stainsNear == null) {
			return java.util.List.of();
		}
		try {
			return (java.util.List<net.minecraft.world.phys.Vec3>) stainsNear.invoke(level, at, range, most);
		} catch (Throwable e) {
			return java.util.List.of();
		}
	}

	/** Powers' {@code BloodTrail.bleedingPatches(ServerLevel, Vec3, double, double, int, int)}. */
	private static java.lang.invoke.@Nullable MethodHandle patchesHandle;
	private static boolean lookedForPatches;

	/**
	 * The middle of each patch of ground within {@code range} of {@code at} where at least {@code creatures} different creatures
	 * each bled {@code stains} stains or more that are still there (stains within {@code radius} of one another make a patch),
	 * the biggest first. Washed-away stains don't count. None without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static java.util.List<net.minecraft.world.phys.Vec3> bleedingPatches(net.minecraft.server.level.ServerLevel level,
		net.minecraft.world.phys.Vec3 at, double range, double radius, int creatures, int stains) {
		if (!lookedForPatches) {
			lookedForPatches = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					patchesHandle = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.blood.BloodTrail"),
						"bleedingPatches", java.lang.invoke.MethodType.methodType(java.util.List.class, net.minecraft.server.level.ServerLevel.class,
							net.minecraft.world.phys.Vec3.class, double.class, double.class, int.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers' bloody patches can't be found (older Powers?)", e);
				}
			}
		}
		if (patchesHandle == null) {
			return java.util.List.of();
		}
		try {
			return (java.util.List<net.minecraft.world.phys.Vec3>) patchesHandle.invoke(level, at, range, radius, creatures, stains);
		} catch (Throwable e) {
			return java.util.List.of();
		}
	}

	/** Scrubs the blood stains within {@code range} of {@code at}, each by up to {@code amount}; how much came off (0 without Powers). */
	public static float scrubStains(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, double range, float amount) {
		lookForScrub();
		if (scrubHandle == null) {
			return 0.0F;
		}
		try {
			return (float) scrubHandle.invoke(level, at, range, amount, false);
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	// ---- (0.7.426) crippling blows: a broken leg ------------------------------------------------------------------------

	private static boolean lookedForBreak;
	/** Powers' {@code Wounds.breakPart(LivingEntity, BodyPart, Entity)} and its {@code BodyPart} legs. */
	private static java.lang.invoke.@Nullable MethodHandle breakPart;
	private static @Nullable Object leftLeg, rightLeg;

	/**
	 * (0.7.426) A crippling blow breaks one of {@code target}'s legs ({@code by} struck it). False without Powers (or an
	 * older one), if it has no legs to break, or that one's broken already.
	 */
	public static boolean breakLeg(LivingEntity target, net.minecraft.world.entity.@Nullable Entity by) {
		if (!lookedForBreak) {
			lookedForBreak = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> part = Class.forName("com.jaymospowers.core.wounds.BodyPart");
					breakPart = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Wounds"), "breakPart",
						java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, part, net.minecraft.world.entity.Entity.class));
					leftLeg = part.getField("LEFT_LEG").get(null);
					rightLeg = part.getField("RIGHT_LEG").get(null);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no breakable legs (older Powers?)", e);
				}
			}
		}
		if (breakPart == null) {
			return false;
		}
		boolean left = target.getRandom().nextBoolean();
		try {
			return (boolean) breakPart.invoke(target, left ? leftLeg : rightLeg, by) || (boolean) breakPart.invoke(target, left ? rightLeg : leftLeg, by);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- (0.7.404) bolas: the trip ------------------------------------------------------------------------------------

	private static boolean lookedForTrip;
	/** Powers' {@code Tripped.bind(LivingEntity, Entity, int)}, {@code Tripped.tripped(Entity)} and {@code Tripped.trippable(Entity)}. */
	private static java.lang.invoke.@Nullable MethodHandle bindTrip, tripped, trippable;

	private static void lookForTrip() {
		if (lookedForTrip) {
			return;
		}
		lookedForTrip = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			Class<?> type = Class.forName("com.jaymospowers.core.wounds.Tripped");
			bindTrip = lookup.findStatic(type, "bind", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class,
				net.minecraft.world.entity.Entity.class, int.class));
			tripped = lookup.findStatic(type, "tripped", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
			trippable = lookup.findStatic(type, "trippable", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no bolas trip (older Powers?)", e);
		}
	}

	/**
	 * (0.7.404) A bolas wraps {@code target}'s legs ({@code by} threw it): Powers breaks a leg and trips it onto its face for
	 * {@code ticks}. False without Powers (or an older one), or if it isn't built like a person.
	 */
	public static boolean trip(LivingEntity target, net.minecraft.world.entity.@Nullable Entity by, int ticks) {
		lookForTrip();
		try {
			return bindTrip != null && (boolean)bindTrip.invoke(target, by, ticks);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code Tripped.knockDown(LivingEntity, int)} and {@code Tripped.sweep(LivingEntity, int)}. */
	private static java.lang.invoke.@Nullable MethodHandle knockDown, sweepLegs;
	private static boolean lookedForSweep;

	/**
	 * A cut at the legs (the scythe's Leg Reap): {@code target} goes flat on its back for {@code ticks}, nothing broken.
	 * {@code sure}: always, but a player seldom (Powers' {@code Tripped.knockDown}); else only as often as Powers lets a sweep fell one
	 * ({@code Tripped.sweep}: a player 1 in 25 at most, a person 1 in 2). False without Powers, if it isn't built like a person, or it
	 * kept its feet.
	 */
	public static boolean legSweep(LivingEntity target, int ticks, boolean sure) {
		if (!lookedForSweep) {
			lookedForSweep = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> type = Class.forName("com.jaymospowers.core.wounds.Tripped");
					java.lang.invoke.MethodType sig = java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, int.class);
					knockDown = java.lang.invoke.MethodHandles.publicLookup().findStatic(type, "knockDown", sig);
					sweepLegs = java.lang.invoke.MethodHandles.publicLookup().findStatic(type, "sweep", sig);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no leg sweep (older Powers?)", e);
				}
			}
		}
		java.lang.invoke.MethodHandle handle = sure ? knockDown : sweepLegs;
		try {
			return handle != null && (boolean)handle.invoke(target, ticks);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.404) Whether {@code body} is still down from a bolas (Powers' trip); false without Powers. */
	public static boolean tripped(net.minecraft.world.entity.Entity body) {
		lookForTrip();
		try {
			return tripped != null && (boolean)tripped.invoke(body);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- the lasso's hogtie: Powers' Carry lifts a bound body, and lets go of one that breaks free ------------------------

	/**
	 * Adds {@code check} to Powers' {@code Carry.BOUND_CHECKS}: a body it says is tied hand and foot may be lifted as someone
	 * downed is, and a bound player can't jump out of the arms. Nothing happens without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void boundCheck(java.util.function.Predicate<net.minecraft.world.entity.Entity> check) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.Carry").getField("BOUND_CHECKS").get(null);
			((java.util.List<java.util.function.Predicate<net.minecraft.world.entity.Entity>>)list).add(check);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Carry.BOUND_CHECKS (older Powers?)", e);
		}
	}

	/**
	 * (Andy, 2026-12-13: "dragging netted or hogtied standing enemy mobs and players") Adds {@code check} to Powers'
	 * {@code Carry.NETTED_CHECKS}: a body it says is caught in a net just now is dragged with a tap of use, standing or not.
	 * Nothing happens without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void nettedCheck(java.util.function.Predicate<net.minecraft.world.entity.Entity> check) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.Carry").getField("NETTED_CHECKS").get(null);
			((java.util.List<java.util.function.Predicate<net.minecraft.world.entity.Entity>>)list).add(check);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Carry.NETTED_CHECKS (older Powers?)", e);
		}
	}

	/**
	 * Adds {@code use} to Powers' {@code Carry.HELD_USES}: each beat of right-click held while carrying someone in the arms is
	 * offered to it first, and when it says true the hold is its own (not a setting down). Nothing happens without Powers (or
	 * an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void carryHeldUse(java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity> use) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.Carry").getField("HELD_USES").get(null);
			((java.util.List<java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity>>)list).add(use);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Carry.HELD_USES (older Powers?)", e);
		}
	}

	/**
	 * Adds {@code check} to Powers' {@code Carry.WILLING_CHECKS} (Andy, 2026-11-27: "you should be able to carry prisoners and
	 * anyone willing"): someone it says is willing to be carried by that player can be lifted standing, as a player can.
	 * Nothing happens without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void willingCheck(java.util.function.BiPredicate<net.minecraft.world.entity.player.Player, net.minecraft.world.entity.Entity> check) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.Carry").getField("WILLING_CHECKS").get(null);
			((java.util.List<java.util.function.BiPredicate<net.minecraft.world.entity.player.Player, net.minecraft.world.entity.Entity>>)list).add(check);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Carry.WILLING_CHECKS (older Powers?)", e);
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle liftChosen;
	private static boolean lookedForLift;

	/**
	 * {@code player} takes {@code body} up into their arms at once (Powers' {@code Carry.liftChosen}: close enough, light enough
	 * in their armour). False if they couldn't, or without Powers.
	 */
	public static boolean liftChosen(net.minecraft.server.level.ServerPlayer player, LivingEntity body) {
		if (!lookedForLift) {
			lookedForLift = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					liftChosen = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Carry"), "liftChosen",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					liftChosen = null;
				}
			}
		}
		if (liftChosen == null) {
			return false;
		}
		try {
			return (boolean) liftChosen.invokeExact(player, body);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't lift {} through Jaymo's Powers", body, e);
			return false;
		}
	}

	/**
	 * Andy (2026-11-20): "there needs to be a context menu on right click for lifting, pickpocketing, reviving, untying".
	 * Whether Powers' body menu is there ({@code core.BodyMenu}): a tap of use on a body opens it, and what Kingdoms does to
	 * a body (untying, cutting free, pockets, weapons) is chosen from it instead of being a click or a hold of its own.
	 */
	public static boolean bodyMenu() {
		return FabricLoader.getInstance().isModLoaded("jaymospowers");
	}

	/**
	 * Adds a row to Powers' body menu: {@code offered} says if it's there for this player and body now, {@code step} does one
	 * tick of it (true while it goes on). Its label is the lang key {@code body_menu.jaymoskingdoms.<id>}. Nothing without Powers.
	 */
	@SuppressWarnings("unchecked")
	public static void bodyOption(String id, int order, java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, LivingEntity> offered,
		java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, LivingEntity> step) {
		if (!bodyMenu()) {
			return;
		}
		Object[] option = {JaymosKingdoms.id(id).toString(), order, offered, step};
		FabricLoader.getInstance().getObjectShare().whenAvailable("jaymos:body_menu",
			(key, adder) -> ((java.util.function.Consumer<Object[]>) adder).accept(option));
	}

	/** A use on a body that Kingdoms takes for its own (the lasso's): Powers starts no drag, revive or body menu from it. */
	@SuppressWarnings("unchecked")
	public static void claimUse(java.util.function.BiPredicate<Player, net.minecraft.world.entity.Entity> check) {
		if (!bodyMenu()) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Downed").getField("CLAIMED_USES").get(null);
			((java.util.List<java.util.function.BiPredicate<Player, net.minecraft.world.entity.Entity>>)list).add(check);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Downed.CLAIMED_USES (older Powers?)", e);
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle carrierOf, slip;
	private static boolean lookedForSlip;

	/** Whoever has {@code body} in their arms (Powers' {@code Carry.carrierOf} and {@code Carry.slip}) drops it. Nothing without Powers. */
	public static void dropFromArms(net.minecraft.world.entity.Entity body) {
		if (!lookedForSlip) {
			lookedForSlip = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
					Class<?> carry = Class.forName("com.jaymospowers.core.Carry");
					carrierOf = lookup.findStatic(carry, "carrierOf", java.lang.invoke.MethodType.methodType(net.minecraft.world.entity.player.Player.class,
						net.minecraft.world.entity.Entity.class));
					slip = lookup.findStatic(carry, "slip", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					carrierOf = slip = null;
				}
			}
		}
		try {
			if (carrierOf != null && slip != null && carrierOf.invoke(body) instanceof net.minecraft.server.level.ServerPlayer carrier) {
				slip.invoke(carrier);
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Couldn't drop a body from its carrier's arms", e);
		}
	}

	/** (0.7.404) Whether a bolas can trip {@code body} (a mob built like a person, on its feet); false without Powers. */
	public static boolean trippable(net.minecraft.world.entity.Entity body) {
		lookForTrip();
		try {
			return trippable != null && (boolean)trippable.invoke(body);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- (0.7.414) a forged blade (the Heirloom road) ----------------------------------------------------------------

	/** Powers' {@code ToolStats.build(ToolType, List<TinkerMaterial>)}, its {@code ToolType.SWORD}, and {@code TinkerMaterial.byId(String)}. */
	private static java.lang.invoke.@Nullable MethodHandle buildTool, materialById;
	private static @Nullable Object swordType;
	private static boolean lookedForBlades;

	/**
	 * (0.7.414) A Tinkers sword of Jaymo's Powers put together as its Tinker Station does, from {@code head} (a metal's id, such as
	 * {@code "iron"} or {@code "steel"}) and {@code handle} (a wood's id) for the blade and both grips. Null without Powers (or an
	 * older one), or with materials it doesn't know: the caller falls back to a plain sword.
	 */
	public static net.minecraft.world.item.@Nullable ItemStack tinkerSword(String head, String handle) {
		if (!lookedForBlades) {
			lookedForBlades = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> type = Class.forName("com.jaymospowers.tinkering.ToolType"), material = Class.forName("com.jaymospowers.tinkering.TinkerMaterial");
					java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
					swordType = type.getField("SWORD").get(null);
					materialById = lookup.findStatic(material, "byId", java.lang.invoke.MethodType.methodType(material, String.class));
					buildTool = lookup.findStatic(Class.forName("com.jaymospowers.tinkering.ToolStats"), "build",
						java.lang.invoke.MethodType.methodType(net.minecraft.world.item.ItemStack.class, type, java.util.List.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' tool building (older Powers?)", e);
				}
			}
		}
		if (buildTool == null || materialById == null || swordType == null) {
			return null;
		}
		try {
			Object blade = materialById.invoke(head), grip = materialById.invoke(handle);
			if (blade == null || grip == null) {
				return null;
			}
			return (net.minecraft.world.item.ItemStack)buildTool.invoke(swordType, java.util.List.of(blade, grip, grip));
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't build a Tinkers sword from {} and {}", head, handle, e);
			return null;
		}
	}

	private static @Nullable Object shurikenType;

	/**
	 * (Black Panther k6) A Tinkers shuriken of Jaymo's Powers put together as its Tinker Station does, both blades of
	 * {@code metal} ({@code "iron"}, {@code "steel"}), {@code count} of them. Null without Powers (or an older one): the
	 * caller falls back to its throwing star.
	 */
	public static net.minecraft.world.item.@Nullable ItemStack tinkerShuriken(String metal, int count) {
		tinkerSword(metal, "oak");
		if (buildTool == null || materialById == null) {
			return null;
		}
		try {
			if (shurikenType == null) {
				shurikenType = Class.forName("com.jaymospowers.tinkering.ToolType").getField("SHURIKEN").get(null);
			}
			Object blade = materialById.invoke(metal);
			if (blade == null) {
				return null;
			}
			net.minecraft.world.item.ItemStack built = (net.minecraft.world.item.ItemStack)buildTool.invoke(shurikenType, java.util.List.of(blade, blade));
			return built == null || built.isEmpty() ? null : built.copyWithCount(Math.min(count, built.getMaxStackSize()));
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't build a Tinkers shuriken of {}", metal, e);
			return null;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle mobThrow;
	private static boolean lookedForMobThrow;

	/**
	 * (Black Panther k6) Powers' {@code Throwables.mobThrow}: {@code mob} throws {@code one} (already taken from what it
	 * carries) at {@code at}, a star or shuriken straight, a smoke bomb lobbed. False without Powers (nothing is thrown).
	 */
	public static boolean mobThrow(net.minecraft.server.level.ServerLevel level, LivingEntity mob, net.minecraft.world.item.ItemStack one, net.minecraft.world.phys.Vec3 at) {
		if (!lookedForMobThrow) {
			lookedForMobThrow = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					mobThrow = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.gear.belt.Throwables"), "mobThrow",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class, LivingEntity.class, net.minecraft.world.item.ItemStack.class,
							net.minecraft.world.phys.Vec3.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' mob throw (older Powers?)", e);
				}
			}
		}
		if (mobThrow == null) {
			return false;
		}
		try {
			mobThrow.invoke(level, mob, one, at);
			return true;
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't throw for {}", mob, e);
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle questionDone;
	private static boolean lookedForQuestionDone;

	/**
	 * (0.7.424) Powers' {@code Finishers.questionDone(ServerPlayer, boolean)}: ends {@code player}'s questioning hold, the one
	 * held down let go or ({@code kill}) finished with the weapon's execution. Nothing without Powers.
	 */
	public static void questionDone(net.minecraft.server.level.ServerPlayer player, boolean kill) {
		if (!lookedForQuestionDone) {
			lookedForQuestionDone = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					questionDone = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.finisher.Finishers"),
						"questionDone", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' questioning hold", e);
				}
			}
		}
		if (questionDone != null) {
			try {
				questionDone.invoke(player, kill);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("Couldn't end a questioning hold", e);
			}
		}
	}

	// ---- (0.7.462) the healing trade: Powers' wounds, for paid treatment, the infirmary cot and the shrine ------------------

	/** What ails a body: bit masks, a bit per body part, as Powers' wounds keep them. */
	public record Injuries(int broken, int bleeding, int festering) {
		public static final Injuries NONE = new Injuries(0, 0, 0);

		public boolean any() {
			return broken != 0 || bleeding != 0 || festering != 0;
		}

		/** Parts broken, cut open, and festering, added up. */
		public int count() {
			return Integer.bitCount(broken) + Integer.bitCount(bleeding) + Integer.bitCount(festering);
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle brokenMask, bleedingMask, festeringMask, setAllBones, healPart, missingLimbs, limbBit, partValues;
	private static boolean lookedForHealing;

	private static void lookForHealing() {
		if (lookedForHealing) {
			return;
		}
		lookedForHealing = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> entity = net.minecraft.world.entity.Entity.class;
			Class<?> living = net.minecraft.world.entity.LivingEntity.class;
			Class<?> wounds = Class.forName("com.jaymospowers.core.wounds.Wounds");
			Class<?> bleeding = Class.forName("com.jaymospowers.core.wounds.Bleeding");
			Class<?> breaks = Class.forName("com.jaymospowers.core.wounds.Breaks");
			Class<?> part = Class.forName("com.jaymospowers.core.wounds.BodyPart");
			Class<?> dismember = Class.forName("com.jaymospowers.core.Dismember");
			java.lang.invoke.MethodType mask = java.lang.invoke.MethodType.methodType(int.class, entity);
			brokenMask = lookup.findStatic(wounds, "broken", mask);
			bleedingMask = lookup.findStatic(bleeding, "bleeding", mask);
			festeringMask = lookup.findStatic(bleeding, "festering", mask);
			setAllBones = lookup.findStatic(wounds, "mendAll", java.lang.invoke.MethodType.methodType(boolean.class, living));
			healPart = lookup.findStatic(wounds, "healPart", java.lang.invoke.MethodType.methodType(float.class, living, part, float.class));
			missingLimbs = lookup.findStatic(dismember, "missing", mask);
			limbBit = lookup.findStatic(breaks, "limb", java.lang.invoke.MethodType.methodType(int.class, part));
			partValues = java.lang.invoke.MethodHandles.constant(Object[].class, part.getEnumConstants());
		} catch (ReflectiveOperationException | LinkageError e) {
			brokenMask = null;
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' wounds for healing (older Powers?)", e);
		}
	}

	/** (0.7.462) Which parts of {@code entity} are broken, cut open and festering (none without Powers). */
	public static Injuries injuries(net.minecraft.world.entity.LivingEntity entity) {
		lookForHealing();
		if (brokenMask == null || bleedingMask == null || festeringMask == null) {
			return Injuries.NONE;
		}
		try {
			return new Injuries((int)brokenMask.invoke((net.minecraft.world.entity.Entity)entity),
				(int)bleedingMask.invoke((net.minecraft.world.entity.Entity)entity), (int)festeringMask.invoke((net.minecraft.world.entity.Entity)entity));
		} catch (Throwable e) {
			return Injuries.NONE;
		}
	}

	/**
	 * (0.7.524) Whether {@code entity} (a player) carries something that will kill them unless a healer clears it: poisoned blood,
	 * water in the lungs, withering (Powers' {@code Afflictions.any}). False without Powers.
	 */
	public static boolean afflicted(net.minecraft.world.entity.LivingEntity entity) {
		if (!(entity instanceof net.minecraft.world.entity.player.Player player) || !FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return false;
		}
		try {
			return (boolean)Class.forName("com.jaymospowers.core.wounds.Afflictions")
				.getMethod("any", net.minecraft.world.entity.player.Player.class).invoke(null, player);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			return false;
		}
	}

	/** Looked up once: Powers' {@code Karma.add}, or null without Powers (or an older one). */
	private static java.lang.reflect.@Nullable Method karmaAdd;
	private static boolean karmaLooked;

	/**
	 * {@code by} more (or less) on the weight of {@code player}'s life (Powers' {@code Karma}: what they are weighed by when
	 * the life ends). Nothing happens without Powers (or an older one).
	 */
	static void karma(net.minecraft.server.level.ServerPlayer player, float by) {
		if (!karmaLooked) {
			karmaLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					karmaAdd = Class.forName("com.jaymospowers.core.wounds.Karma").getMethod("add", net.minecraft.server.level.ServerPlayer.class, float.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Karma (older Powers?)", e);
				}
			}
		}
		if (karmaAdd != null) {
			try {
				karmaAdd.invoke(null, player, by);
			} catch (ReflectiveOperationException | RuntimeException e) {
				// (a deed that goes unweighed)
			}
		}
	}

	/** Looked up once: Powers' {@code BurningSteed.spawn}, or null without Powers (or an older one). */
	private static java.lang.reflect.@Nullable Method steedSpawn;
	private static boolean steedLooked;

	/** The scoreboard tag on every burning steed (Powers' {@code BurningSteed.TAG}). */
	public static final String STEED_TAG = "jaymospowers_burning_steed";

	/**
	 * A burning steed at {@code at} (Powers' horse with a mane and hooves of fire, ridden only by a Flame Avatar or a Smoke
	 * user): null without Powers (or an older one), or if it could not be made.
	 */
	public static net.minecraft.world.entity.@Nullable Mob burningSteed(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at) {
		if (!steedLooked) {
			steedLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					steedSpawn = Class.forName("com.jaymospowers.power.ember.BurningSteed").getMethod("spawn", net.minecraft.server.level.ServerLevel.class,
						net.minecraft.world.phys.Vec3.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' BurningSteed (older Powers?)", e);
				}
			}
		}
		if (steedSpawn == null) {
			return null;
		}
		try {
			return steedSpawn.invoke(null, level, at) instanceof net.minecraft.world.entity.Mob mob ? mob : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/**
	 * Tells Powers' {@code Karma.GUILTY} who is no innocent whatever they look like ({@link Outlaws#is}): killing one doesn't
	 * weigh against a player as killing a villager does. Nothing happens without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void tellGuilty(java.util.function.Predicate<net.minecraft.world.entity.Entity> guilty) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Karma").getField("GUILTY").get(null);
			((java.util.List<java.util.function.Predicate<net.minecraft.world.entity.Entity>>)list).add(guilty);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Karma (older Powers?)", e);
		}
	}

	/**
	 * (0.7.524) Tells Powers' death by cause ({@code Mortality.BOSS_TESTS}) what Kingdoms counts as a boss: whatever shows a
	 * boss bar ({@link BossBars#boss}), so a death to one is a boss's. Nothing happens without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void tellBosses(java.util.function.Predicate<net.minecraft.world.entity.Entity> boss) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Mortality").getField("BOSS_TESTS").get(null);
			((java.util.List<java.util.function.Predicate<net.minecraft.world.entity.Entity>>)list).add(boss);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality (older Powers?)", e);
		}
	}

	/**
	 * (0.7.524) Tells Powers' death by cause ({@code Mortality.CAPTORS}) who takes one left for dead captive ({@link Captors#take}):
	 * the player and whoever downed them in, where they're held out (or null: they wake in the wild). Nothing happens without
	 * Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	static void tellCaptors(java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity,
		net.minecraft.core.@Nullable GlobalPos> captor) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Mortality").getField("CAPTORS").get(null);
			((java.util.List<java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity,
				net.minecraft.core.GlobalPos>>)list).add(captor);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality captors (older Powers?)", e);
		}
	}

	/**
	 * Tells Powers ({@code Mortality.GAOLS}) who locks one out cold in their cells ({@link HeldBack#gaol}): the player and one
	 * who might, where they wake (or null). Nothing without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	static void tellGaols(java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity,
		net.minecraft.core.@Nullable GlobalPos> gaol) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Mortality").getField("GAOLS").get(null);
			((java.util.List<java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity,
				net.minecraft.core.GlobalPos>>)list).add(gaol);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality gaols (older Powers?)", e);
		}
	}

	/**
	 * (0.7.573) Tells Powers' death by cause ({@code Mortality.SHELTERS}) who takes one left for dead in ({@link Shelter#take}):
	 * the player and whoever downed them (or null), where they're carried to (or null). Nothing without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	static void tellShelters(java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.@Nullable Entity,
		net.minecraft.core.@Nullable GlobalPos> shelter) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Mortality").getField("SHELTERS").get(null);
			((java.util.List<java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity,
				net.minecraft.core.GlobalPos>>)list).add(shelter);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality shelters (older Powers?)", e);
		}
	}

	/**
	 * (medieval picks) Tells Powers' death by cause ({@code Mortality.LAIRS}) where spiders carry one left for dead
	 * ({@link com.jaymoskingdoms.wild.SpiderLairs#take}). Nothing without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void tellLairs(java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.@Nullable Entity,
		net.minecraft.core.@Nullable GlobalPos> lair) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Mortality").getField("LAIRS").get(null);
			((java.util.List<java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity,
				net.minecraft.core.GlobalPos>>)list).add(lair);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality lairs (older Powers?)", e);
		}
	}

	/**
	 * Tells Powers' death by cause ({@code Mortality.FOUND}) who else finds one left for dead or out cold, and where they wake
	 * ({@link Wakeups#find}): the place and the wake's line. Nothing without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	static void tellFound(java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.@Nullable Entity,
		java.util.Map.@Nullable Entry<net.minecraft.core.GlobalPos, String>> found) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Mortality").getField("FOUND").get(null);
			((java.util.List<java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity,
				java.util.Map.Entry<net.minecraft.core.GlobalPos, String>>>)list).add(found);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality.FOUND (older Powers?)", e);
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle wakeCause, strap;
	private static boolean wakeCauseLooked, strapLooked;

	/** What left {@code player} for dead (Powers' {@code Mortality.wakeCause}: {@code drowning}, {@code sea}...), or null. Null without Powers. */
	static @Nullable String wakeCause(net.minecraft.world.entity.player.Player player) {
		if (!wakeCauseLooked) {
			wakeCauseLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					wakeCause = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Mortality"),
						"wakeCause", java.lang.invoke.MethodType.methodType(String.class, net.minecraft.world.entity.player.Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality.wakeCause (older Powers?)", e);
				}
			}
		}
		if (wakeCause == null) {
			return null;
		}
		try {
			return (String)wakeCause.invoke(player);
		} catch (Throwable e) {
			return null;
		}
	}

	/**
	 * Straps {@code player} down at {@code at} (Powers' {@code core.wounds.Straps}): {@code heaves} heaves of the struggle keys
	 * and they're out, then {@code free} runs. False without Powers (nothing is done).
	 */
	static boolean strap(net.minecraft.server.level.ServerPlayer player, net.minecraft.core.BlockPos at, int heaves,
		java.util.function.@Nullable Consumer<net.minecraft.server.level.ServerPlayer> free) {
		if (!strapLooked) {
			strapLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					strap = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Straps"), "strap",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, net.minecraft.core.BlockPos.class, int.class,
							java.util.function.Consumer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Straps (older Powers?)", e);
				}
			}
		}
		if (strap == null) {
			return false;
		}
		try {
			strap.invoke(player, at, heaves, free);
			return true;
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't strap {} down", player.getScoreboardName(), e);
			return false;
		}
	}

	/** (0.7.525) Hands Powers' death by cause what a kill may turn one into ({@link Hollows}); nothing without Powers (or an older one). */
	@SuppressWarnings("unchecked")
	public static void tellTurnings(java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity,
		@Nullable Runnable> turning) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Mortality").getField("TURNINGS").get(null);
			((java.util.List<java.util.function.BiFunction<net.minecraft.server.level.ServerPlayer, net.minecraft.world.entity.Entity,
				Runnable>>)list).add(turning);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality turnings (older Powers?)", e);
		}
	}

	/**
	 * (0.7.643) Hands Powers' death by cause who is already turning when they die ({@link HollowBlight}, {@link VampirePlayers}):
	 * the vignette's colour and what finishes the turning. Nothing without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void tellMidTurns(java.util.function.Function<net.minecraft.server.level.ServerPlayer, java.util.Map.@Nullable Entry<Integer, Runnable>> mid) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Object list = Class.forName("com.jaymospowers.core.wounds.Mortality").getField("MID_TURNS").get(null);
			((java.util.List<java.util.function.Function<net.minecraft.server.level.ServerPlayer, java.util.Map.Entry<Integer, Runnable>>>)list).add(mid);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality mid-turns (older Powers?)", e);
		}
	}

	/**
	 * Hands Powers' {@code FeedOnDead} (drinking from the dead, eating what's cut off them) who lives on blood ({@code own}: the player
	 * and how much they've just had) and who hears of each mouthful ({@code seen}). Nothing without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	static void feedOnDead(java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, Float> own, java.util.function.Consumer<Object[]> seen) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> feeding = Class.forName("com.jaymospowers.core.FeedOnDead");
			((java.util.List<java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, Float>>)feeding.getField("OWN").get(null)).add(own);
			((java.util.List<java.util.function.Consumer<Object[]>>)feeding.getField("SEEN").get(null)).add(seen);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' FeedOnDead (older Powers?)", e);
		}
	}

	/**
	 * Hands Powers' death by cause those the grave won't keep ({@link PallidHollows}): given a dying player, {@code back}
	 * answers what's done as they get up again (null: they die as anyone does); {@code tint} is the black's vignette (RGB) and
	 * {@code fading} and {@code woke} its two lines (translation keys). Nothing without Powers (or an older one).
	 */
	@SuppressWarnings("unchecked")
	public static void tellDeathless(java.util.function.Function<net.minecraft.server.level.ServerPlayer, @Nullable Runnable> back, int tint,
		String fading, String woke) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> mortality = Class.forName("com.jaymospowers.core.wounds.Mortality");
			java.lang.reflect.Constructor<?> deathless = Class.forName("com.jaymospowers.core.wounds.Mortality$Deathless")
				.getConstructor(int.class, String.class, String.class, Runnable.class);
			Object list = mortality.getField("DEATHLESS").get(null);
			((java.util.List<java.util.function.Function<net.minecraft.server.level.ServerPlayer, Object>>)list).add(player -> {
				Runnable then = back.apply(player);
				if (then == null) {
					return null;
				}
				try {
					return deathless.newInstance(tint, fading, woke, then);
				} catch (ReflectiveOperationException e) {
					throw new IllegalStateException(e);
				}
			});
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' deathless returns (older Powers?)", e);
		}
	}

	private static volatile java.lang.invoke.@Nullable MethodHandle ghostOf;
	private static volatile boolean ghostAtLooked;

	/**
	 * Where {@code player}'s ghost is while they're out of their body, left for dead (Powers' {@code OutOfBody.ghostAt}); null
	 * for anyone in their body, or without Powers. Any thread.
	 */
	static net.minecraft.world.phys.@Nullable Vec3 ghostOf(java.util.UUID player) {
		if (!ghostAtLooked) {
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					ghostOf = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.OutOfBody"),
						"ghostAt", java.lang.invoke.MethodType.methodType(net.minecraft.world.phys.Vec3.class, java.util.UUID.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' OutOfBody.ghostAt (older Powers?)", e);
				}
			}
			ghostAtLooked = true;
		}
		java.lang.invoke.MethodHandle handle = ghostOf;
		if (handle == null) {
			return null;
		}
		try {
			return (net.minecraft.world.phys.Vec3)handle.invoke(player);
		} catch (Throwable e) {
			return null;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle waking;
	private static boolean wakingLooked;

	/** (0.7.643) Whether {@code player} lies left for dead, waiting to wake (Powers' {@code Mortality.waking}). False without Powers. */
	public static boolean waking(net.minecraft.world.entity.player.Player player) {
		if (!wakingLooked) {
			wakingLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					waking = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Mortality"),
						"waking", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.player.Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality.waking (older Powers?)", e);
				}
			}
		}
		if (waking == null) {
			return false;
		}
		try {
			return (boolean)waking.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** The limbs {@code entity} has lost (Powers' {@code Dismember.missing}: its head, arm and leg bits); 0 without Powers. */
	public static int missingLimbs(net.minecraft.world.entity.Entity entity) {
		lookForHealing();
		try {
			return missingLimbs == null ? 0 : (int)missingLimbs.invoke(entity);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Looked up once: Powers' {@code Mortality.tendCaptive}, or null without Powers (or an older one). */
	private static java.lang.invoke.@Nullable MethodHandle tendCaptive;
	private static boolean tendCaptiveLooked;

	/**
	 * Captors keep {@code player} from bleeding out as they haul them up (Powers' {@code Mortality.tendCaptive}: dirty rags if
	 * they're lucky, else a stump seared shut). Nothing without Powers.
	 */
	public static void tendCaptive(net.minecraft.server.level.ServerPlayer player) {
		if (!tendCaptiveLooked) {
			tendCaptiveLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					tendCaptive = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Mortality"),
						"tendCaptive", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Mortality.tendCaptive (older Powers?)", e);
				}
			}
		}
		if (tendCaptive != null) {
			try {
				tendCaptive.invoke(player);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("Captors couldn't tend {}", player.getScoreboardName(), e);
			}
		}
	}

	/** Looked up once: Powers' {@code Prosthetics.fitted}, or null without Powers (or an older one). */
	private static java.lang.invoke.@Nullable MethodHandle fittedLimbs;
	private static boolean fittedLimbsLooked;

	/** The lost limbs {@code entity} has a wooden or iron one fitted on (Powers' {@code Prosthetics.fitted}, Dismember bits); 0 without Powers. */
	public static int fittedLimbs(net.minecraft.world.entity.Entity entity) {
		if (!fittedLimbsLooked) {
			fittedLimbsLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					fittedLimbs = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Prosthetics"),
						"fitted", java.lang.invoke.MethodType.methodType(int.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Prosthetics.fitted (older Powers?)", e);
				}
			}
		}
		try {
			return fittedLimbs == null ? 0 : (int)fittedLimbs.invoke(entity);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Looked up once: Powers' {@code Prosthetics.ironMask} and {@code rigMask}, and {@code Rig.wearsAny} and {@code fullSet}. */
	private static java.lang.invoke.@Nullable MethodHandle ironLimbs, rigLimbs, rigAny, rigFull, rigSeen, octoOut;
	private static boolean gearLooked;

	private static void lookForGear() {
		if (gearLooked) {
			return;
		}
		gearLooked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			Class<?> limbs = Class.forName("com.jaymospowers.core.Prosthetics");
			java.lang.invoke.MethodType of = java.lang.invoke.MethodType.methodType(int.class, net.minecraft.world.entity.Entity.class);
			ironLimbs = lookup.findStatic(limbs, "ironMask", of);
			rigLimbs = lookup.findStatic(limbs, "rigMask", of);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Prosthetics masks (older Powers?)", e);
		}
		try {
			Class<?> rig = Class.forName("com.jaymospowers.rig.Rig");
			java.lang.invoke.MethodType of = java.lang.invoke.MethodType.methodType(boolean.class, Player.class);
			rigAny = lookup.findStatic(rig, "wearsAny", of);
			rigFull = lookup.findStatic(rig, "fullSet", of);
			try {
				rigSeen = lookup.findStatic(rig, "seenWorn", java.lang.invoke.MethodType.methodType(int.class, Player.class));
				octoOut = lookup.findStatic(Class.forName("com.jaymospowers.rig.RigOcto"), "out", of);
			} catch (ReflectiveOperationException | LinkageError e) {
				// an older Powers: no Reactor Implant
				rigSeen = null;
				octoOut = null;
			}
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Rig (older Powers?)", e);
		}
	}

	/** Which of {@code entity}'s fitted limbs are iron (Powers' {@code Prosthetics.ironMask}, Dismember bits); 0 without Powers. */
	public static int ironLimbs(net.minecraft.world.entity.Entity entity) {
		lookForGear();
		try {
			return ironLimbs == null ? 0 : (int)ironLimbs.invoke(entity);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Which of {@code entity}'s fitted limbs are Rig limbs, Frostborn work (Powers' {@code Prosthetics.rigMask}); 0 without Powers. */
	public static int rigLimbs(net.minecraft.world.entity.Entity entity) {
		lookForGear();
		try {
			return rigLimbs == null ? 0 : (int)rigLimbs.invoke(entity);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Looked up once: Powers' {@code WebSymbiote.suitShown} and {@code bulked}, and {@code Costume.shown}. */
	private static java.lang.invoke.@Nullable MethodHandle suitShown, suitBulked, costumeShown;
	private static boolean coverLooked;

	private static void lookForCover() {
		if (coverLooked) {
			return;
		}
		coverLooked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			Class<?> web = Class.forName("com.jaymospowers.power.web.WebSymbiote");
			java.lang.invoke.MethodType of = java.lang.invoke.MethodType.methodType(boolean.class, Player.class);
			suitShown = lookup.findStatic(web, "suitShown", of);
			suitBulked = lookup.findStatic(web, "bulked", of);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' symbiote suit (older Powers?)", e);
		}
		try {
			Class<?> costume = Class.forName("com.jaymospowers.costume.Costume");
			costumeShown = lookup.findStatic(costume, "shown",
				java.lang.invoke.MethodType.methodType(Class.forName("com.jaymospowers.costume.CostumeDesign"), Player.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Costume.shown (older Powers?)", e);
		}
	}

	/** Whether {@code player} shows a costume just now (Powers' {@code Costume.shown}); false without Powers. */
	public static boolean costumeShown(Player player) {
		lookForCover();
		try {
			return costumeShown != null && costumeShown.invoke(player) != null;
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * Whether {@code player} shows the symbiote's own black suit or its big body (Powers' {@code WebSymbiote.suitShown},
	 * {@code bulked}), and not a costume's shape over it; false without Powers.
	 */
	public static boolean symbioteSuit(Player player) {
		lookForCover();
		try {
			if (suitBulked != null && (boolean)suitBulked.invoke(player)) {
				return true;
			}
			return suitShown != null && (boolean)suitShown.invoke(player) && !costumeShown(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** How much of the Rig {@code player} wears: 0 none, 1 some of it, 2 the whole set (Powers' {@code Rig}); 0 without Powers. */
	public static int rigWorn(Player player) {
		lookForGear();
		try {
			if (rigSeen != null) {
				// (a Reactor Implant under a chestplate isn't seen)
				return (int)rigSeen.invoke(player);
			}
			if (rigAny == null || !(boolean)rigAny.invoke(player)) {
				return 0;
			}
			return rigFull != null && (boolean)rigFull.invoke(player) ? 2 : 1;
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Whether {@code player}'s Octo Core arms are out (Powers' {@code RigOcto.out}): what a Tinkerer studies the Reactor Implant from. */
	public static boolean octoArmsOut(Player player) {
		lookForGear();
		try {
			return octoOut != null && (boolean)octoOut.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle nanitesAtWork, nanitesHosted, nanitesMastered, nanitesWild, tockRemark;
	private static boolean nanitesLooked;

	private static void lookForNanites() {
		if (nanitesLooked) {
			return;
		}
		nanitesLooked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> body = Class.forName("com.jaymospowers.power.nanite.NaniteBody");
			java.lang.invoke.MethodType of = java.lang.invoke.MethodType.methodType(boolean.class, Player.class);
			nanitesAtWork = java.lang.invoke.MethodHandles.publicLookup().findStatic(body, "atWork", of);
			nanitesHosted = java.lang.invoke.MethodHandles.publicLookup().findStatic(body, "hosts", of);
			try {
				nanitesMastered = java.lang.invoke.MethodHandles.publicLookup().findStatic(body, "mastered", of);
			} catch (ReflectiveOperationException e) {
				nanitesMastered = null;
			}
			try {
				nanitesWild = java.lang.invoke.MethodHandles.publicLookup().findStatic(body, "wild", of);
			} catch (ReflectiveOperationException e) {
				nanitesWild = null;
			}
			try {
				tockRemark = java.lang.invoke.MethodHandles.publicLookup().findStatic(body, "tockRemark",
					java.lang.invoke.MethodType.methodType(void.class, Player.class, String.class));
			} catch (ReflectiveOperationException e) {
				tockRemark = null;
			}
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' nanite body (older Powers?)", e);
		}
	}

	/**
	 * Whether wild nanites (out of a falling star) are in {@code player} (Powers' {@code NaniteBody.wild}): dying with them in
	 * wakes the Swarm in anyone, not only a Tinkerer (Andy's nanite mob pick s4).
	 */
	public static boolean wildNanites(Player player) {
		lookForNanites();
		try {
			return nanitesWild != null && (boolean)nanitesWild.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Tells Powers' Moss Traps who a thief is, for the ones kept in a home's floor ({@code MossTrapBlock.thieves}; {@link HomeTraps}). */
	static void mossTrapThieves(java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, net.minecraft.core.BlockPos> test) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.nanite.nest.MossTrapBlock"), "thieves",
				java.lang.invoke.MethodType.methodType(void.class, java.util.function.BiPredicate.class)).invoke(test);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Moss Trap (older Powers?)", e);
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle nestsKnown;
	private static boolean lookedForNests;

	/** Whether a nanite nest has ever taken root in {@code level} (Powers' {@code NaniteNest.known}), so its creatures' leavings are about. */
	static boolean nestsKnown(net.minecraft.server.level.ServerLevel level) {
		if (!lookedForNests) {
			lookedForNests = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					nestsKnown = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.nanite.nest.NaniteNest"), "known",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerLevel.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' nanite nests (older Powers?)", e);
				}
			}
		}
		try {
			return nestsKnown != null && (boolean)nestsKnown.invoke(level);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle rodHost;
	private static boolean lookedForRodHost;

	/**
	 * Where a storm's bolt headed for {@code target} is drawn to a player with a lightning rod inside their nanites (Powers'
	 * {@code LightningRodServer.host}, Andy's nanite pick u3), or null for no such player near enough.
	 */
	public static net.minecraft.core.@Nullable BlockPos rodHost(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos target) {
		if (!lookedForRodHost) {
			lookedForRodHost = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					rodHost = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.nanite.server.LightningRodServer"), "host",
						java.lang.invoke.MethodType.methodType(net.minecraft.core.BlockPos.class, net.minecraft.server.level.ServerLevel.class, net.minecraft.core.BlockPos.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' lightning rod inside a host (older Powers?)", e);
				}
			}
		}
		try {
			return rodHost == null ? null : (net.minecraft.core.BlockPos)rodHost.invokeExact(level, target);
		} catch (Throwable e) {
			return null;
		}
	}

	private static final java.util.Map<String, java.util.Optional<java.lang.invoke.MethodHandle>> COCOONS = new java.util.HashMap<>();

	/** Powers' {@code CocoonServer.<name>(level, ...)}, looked up once each; {@code none} without Powers, or with one too old. */
	private static Object cocoon(String name, Class<?> gives, Object none, net.minecraft.server.level.ServerLevel level, net.minecraft.core.@Nullable BlockPos pos) {
		java.lang.invoke.MethodHandle handle = COCOONS.computeIfAbsent(name, n -> {
			if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				return java.util.Optional.empty();
			}
			try {
				java.lang.invoke.MethodType type = pos == null ? java.lang.invoke.MethodType.methodType(gives, net.minecraft.server.level.ServerLevel.class)
					: java.lang.invoke.MethodType.methodType(gives, net.minecraft.server.level.ServerLevel.class, net.minecraft.core.BlockPos.class);
				return java.util.Optional.of(java.lang.invoke.MethodHandles.publicLookup()
					.findStatic(Class.forName("com.jaymospowers.power.nanite.server.CocoonServer"), n, type));
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' nanite cocoons (older Powers?)", e);
				return java.util.Optional.empty();
			}
		}).orElse(null);
		if (handle == null) {
			return none;
		}
		try {
			return pos == null ? handle.invoke(level) : handle.invoke(level, pos);
		} catch (Throwable e) {
			return none;
		}
	}

	/** The nanite cocoons (a dead player's things, closed up by their nanites) lying in loaded land. */
	@SuppressWarnings("unchecked")
	public static java.util.List<net.minecraft.core.BlockPos> cocoons(net.minecraft.server.level.ServerLevel level) {
		return (java.util.List<net.minecraft.core.BlockPos>)cocoon("loaded", java.util.List.class, java.util.List.of(), level, null);
	}

	/** Whose things are in the cocoon at {@code pos}, or null (none there any more). */
	public static java.util.@Nullable UUID cocoonOwner(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		return (java.util.UUID)cocoon("owner", java.util.UUID.class, null, level, pos);
	}

	public static String cocoonOwnerName(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		return (String)cocoon("ownerName", String.class, "", level, pos);
	}

	/** How long the cocoon at {@code pos} has lain there (ticks). */
	public static long cocoonAge(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		return (Long)cocoon("age", long.class, 0L, level, pos);
	}

	/** Looters came by it with nobody there: true the one time they get to try it. */
	public static boolean passCocoon(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		return (Boolean)cocoon("passed", boolean.class, false, level, pos);
	}

	/** One of the folk cuts at the cocoon at {@code pos} (call it every few ticks): true once it's cut through. */
	public static boolean cutCocoon(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		return (Boolean)cocoon("chip", boolean.class, false, level, pos);
	}

	/** The cocoon at {@code pos} comes apart: everything that was in it. */
	@SuppressWarnings("unchecked")
	public static java.util.List<net.minecraft.world.item.ItemStack> lootCocoon(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		return (java.util.List<net.minecraft.world.item.ItemStack>)cocoon("loot", java.util.List.class, java.util.List.of(), level, pos);
	}

	/** Whether every nanite power is open to {@code player} (Powers' {@code NaniteBody.mastered}): it wakes the Swarm in a Tinkerer. */
	public static boolean nanitesMastered(Player player) {
		lookForNanites();
		try {
			return nanitesMastered != null && (boolean)nanitesMastered.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether nanites are at work on {@code player} (Powers' {@code NaniteBody.atWork}): what a Tinkerer studies the nanite gadgets from. */
	public static boolean nanitesAtWork(Player player) {
		lookForNanites();
		try {
			return nanitesAtWork != null && (boolean)nanitesAtWork.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether Tock, the Mad Tinkerer's nanite AI, lives in {@code player} (Powers' {@code NaniteBody.hosts}): it helps at the bench. */
	/**
	 * Tock, the Mad Tinkerer's AI, living in {@code player}, remarks on what they're doing now and then (Powers'
	 * {@code NaniteBody.tockRemark}; {@code key} "bench.build" or "bench.study"). Nothing without Powers.
	 */
	public static void tockRemark(Player player, String key) {
		lookForNanites();
		try {
			if (tockRemark != null) {
				tockRemark.invoke(player, key);
			}
		} catch (Throwable e) {
			tockRemark = null;
		}
	}

	public static boolean hostsTock(Player player) {
		lookForNanites();
		try {
			return nanitesHosted != null && (boolean)nanitesHosted.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** (0.7.462) Sets every break {@code entity} has (Powers' {@code Wounds.mendAll}); false if there was none, or without Powers. */
	public static boolean setBones(net.minecraft.world.entity.LivingEntity entity) {
		lookForHealing();
		try {
			return setAllBones != null && (boolean)setAllBones.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * (0.7.462) Heals every part {@code entity} still has by up to {@code amount} each (Powers' {@code Wounds.healPart}, no
	 * further than each may heal; a severed limb stays gone). Returns the total taken, or -1 without Powers.
	 */
	public static float healEveryPart(net.minecraft.world.entity.LivingEntity entity, float amount) {
		lookForHealing();
		if (healPart == null || missingLimbs == null || limbBit == null || partValues == null) {
			return -1.0F;
		}
		try {
			Object[] parts = (Object[])partValues.invoke();
			int gone = (int)missingLimbs.invoke((net.minecraft.world.entity.Entity)entity);
			float total = 0.0F;
			for (Object part : parts) {
				int limb = (int)limbBit.invoke(part);
				if (limb != 0 && (gone & limb) != 0) {
					continue;
				}
				total += (float)healPart.invoke(entity, part, amount);
			}
			return total;
		} catch (Throwable e) {
			return -1.0F;
		}
	}

	// ---- boxing (Powers' boxing/BoxingTraining) ----------------------------------------------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle boxingLesson, boxingCount, boxingKill, boxingTrained;
	private static boolean lookedForBoxing;

	private static void lookForBoxing() {
		if (lookedForBoxing) {
			return;
		}
		lookedForBoxing = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> training = Class.forName("com.jaymospowers.boxing.BoxingTraining");
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			boxingLesson = lookup.findStatic(training, "lesson", java.lang.invoke.MethodType.methodType(String.class,
				net.minecraft.server.level.ServerPlayer.class, String.class));
			boxingCount = lookup.findStatic(training, "lessonCount", java.lang.invoke.MethodType.methodType(int.class,
				net.minecraft.server.level.ServerPlayer.class));
			boxingKill = lookup.findStatic(training, "fistKill", java.lang.invoke.MethodType.methodType(void.class,
				net.minecraft.server.level.ServerPlayer.class, LivingEntity.class, String.class));
			boxingTrained = lookup.findStatic(training, "trained", java.lang.invoke.MethodType.methodType(void.class,
				net.minecraft.server.level.ServerPlayer.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' boxing", e);
			boxingLesson = null;
		}
	}

	private static boolean lookedForHands;
	private static java.lang.invoke.@Nullable MethodHandle handsBusy;

	/** Powers' {@code mortal.gravitas.Hands.busy}: whether {@code body} has a punch drawn back, a boulder up or someone by the neck. Either side; false without it. */
	public static boolean handsBusy(LivingEntity body) {
		if (!lookedForHands) {
			lookedForHands = true;
			try {
				handsBusy = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.mortal.gravitas.Hands"), "busy",
					java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				handsBusy = null;
			}
		}
		if (handsBusy == null) {
			return false;
		}
		try {
			return (boolean)handsBusy.invokeExact(body);
		} catch (Throwable e) {
			return false;
		}
	}

	private static boolean lookedForRested;
	private static java.lang.invoke.@Nullable MethodHandle restedKind, restedBank, restedWaiting;

	private static boolean rested() {
		if (!lookedForRested) {
			lookedForRested = true;
			try {
				Class<?> rested = Class.forName("com.jaymospowers.core.Rested");
				java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
				restedKind = lookup.unreflect(rested.getMethod("kind", String.class, float.class, boolean.class, java.util.function.BiConsumer.class));
				restedBank = lookup.unreflect(rested.getMethod("bank", net.minecraft.server.level.ServerPlayer.class, String.class, float.class));
				restedWaiting = lookup.unreflect(rested.getMethod("waiting", net.minecraft.world.entity.player.Player.class, String.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				restedKind = null;
				restedBank = null;
				restedWaiting = null;
			}
		}
		return restedKind != null && restedBank != null && restedWaiting != null;
	}

	/** Powers' {@code core.Rested.kind}: a sort of training that waits for the night's sleep ({@link Slept}). */
	public static void restedKind(String id, float most, boolean whole, java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, java.util.Map.Entry<String, Float>> pays) {
		if (rested()) {
			try {
				restedKind.invoke(id, most, whole, pays);
			} catch (Throwable e) {
				restedKind = null;
			}
		}
	}

	/** Powers' {@code core.Rested.bank}: false without it. */
	public static boolean restedBank(net.minecraft.server.level.ServerPlayer player, String id, float amount) {
		if (!rested()) {
			return false;
		}
		try {
			restedBank.invoke(player, id, amount);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code core.Rested.waiting}: 0 without it. */
	public static float restedWaiting(net.minecraft.world.entity.player.Player player, String id) {
		if (!rested()) {
			return 0.0F;
		}
		try {
			return (float)restedWaiting.invoke(player, id);
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	/** Whether Jaymo's Powers and its boxing are there to teach. */
	public static boolean boxing() {
		lookForBoxing();
		return boxingLesson != null && boxingCount != null && boxingKill != null && boxingTrained != null;
	}

	/**
	 * Powers' {@code BoxingTraining.lesson(ServerPlayer, String)}: {@code player} asks a teacher of {@code style} (a style's
	 * id, or "any") about boxing; what came of it ({@code begin}, {@code learning}, {@code learned}, ...), or null without Powers.
	 */
	public static @Nullable String boxingLesson(net.minecraft.server.level.ServerPlayer player, String style) {
		if (!boxing()) {
			return null;
		}
		try {
			return (String)boxingLesson.invoke(player, style);
		} catch (Throwable e) {
			return null;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle boxingLevel;
	private static boolean lookedForBoxingLevel;

	/**
	 * (Andy's pick C2, learning by watching) {@code player} picked up the boxing style {@code style} (a style's id) by
	 * watching it in the pit: Powers' {@code Boxing.learn}, free ({@link #boxingTeach}). 1 learned, 0 known already, -1 can't
	 * be learned yet (the style they box in isn't mastered) or without Powers.
	 */
	public static int boxingWatched(net.minecraft.server.level.ServerPlayer player, String style) {
		if (boxingKnown(player, style)) {
			return 0;
		}
		if (boxingLevel == null || boxingStyleById == null) {
			return -1;
		}
		return boxingTeach(player, style) ? 1 : -1;
	}

	/** Whether {@code player} has learnt the boxing style {@code style} (a style's id): Powers' {@code Boxing.level} above 0. False without Powers. */
	public static boolean boxingKnown(net.minecraft.world.entity.player.Player player, String style) {
		lookForFists();
		if (!lookedForBoxingLevel) {
			lookedForBoxingLevel = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> styles = Class.forName("com.jaymospowers.boxing.Boxing$Style");
					boxingLevel = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.boxing.Boxing"), "level",
						java.lang.invoke.MethodType.methodType(int.class, net.minecraft.world.entity.player.Player.class, styles));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Boxing.level", e);
				}
			}
		}
		if (boxingLevel == null || boxingStyleById == null) {
			return false;
		}
		try {
			Object which = boxingStyleById.invoke(style);
			return which != null && (int)boxingLevel.invoke(player, which) > 0;
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle executeByPlayer;
	private static boolean executeByPlayerLooked;

	/**
	 * {@code by} (a player) finishes {@code entity}: their death now, final, credited to {@code by} (Powers' {@code Downed.execute}
	 * for a player). Without Powers, a blow past any health they have, from {@code by}.
	 */
	public static void executeByPlayer(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.LivingEntity entity,
		net.minecraft.world.entity.player.Player by) {
		if (!executeByPlayerLooked) {
			executeByPlayerLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					executeByPlayer = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Downed"), "execute",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class, net.minecraft.world.entity.LivingEntity.class,
							net.minecraft.world.entity.player.Player.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Downed.execute for a player", e);
				}
			}
		}
		if (executeByPlayer != null) {
			try {
				executeByPlayer.invoke(level, entity, by);
				if (!entity.isAlive()) {
					return;
				}
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("Powers' Downed.execute failed: {}", e.toString());
			}
		}
		entity.hurtServer(level, level.damageSources().playerAttack(by), Float.MAX_VALUE);
	}

	/** Powers' {@code BoxingTraining.lessonCount(ServerPlayer)}: kills left of the task {@code player} is on (0 if none). */
	public static int boxingCount(net.minecraft.server.level.ServerPlayer player) {
		if (!boxing()) {
			return 0;
		}
		try {
			return (int)boxingCount.invoke(player);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Powers' {@code BoxingTraining.fistKill(ServerPlayer, LivingEntity, String)}: {@code player} killed one of our folk, a {@code kind}. */
	public static void boxingKill(net.minecraft.server.level.ServerPlayer player, LivingEntity victim, String kind) {
		if (!boxing()) {
			return;
		}
		try {
			boxingKill.invoke(player, victim, kind);
		} catch (Throwable e) {
			// (nothing to count)
		}
	}

	/** Powers' {@code BoxingTraining.trained(ServerPlayer, int)}: a drill done; points toward the style, if {@code player} is boxing. */
	public static void boxingTrained(net.minecraft.server.level.ServerPlayer player, int points) {
		if (!boxing()) {
			return;
		}
		try {
			boxingTrained.invoke(player, points);
		} catch (Throwable e) {
			// (nothing to give)
		}
	}

	// ---- the blade school's special cuts (forms/SpecialCuts): feathers, the body's pose, a hurled blade ---------------------

	/** Powers' tag on an attacker whose blow a guard can only block, never parry ({@code Guard.UNPARRYABLE_TAG}). */
	public static final String UNPARRYABLE_TAG = "jaymospowers.unparryable";
	/** Powers' tag on an attacker whose blow a guard can't block, only parry or dodge ({@code Guard.UNBLOCKABLE_TAG}): the yellow tier. */
	public static final String UNBLOCKABLE_TAG = "jaymospowers.unblockable";
	/** Powers' special cuts, as {@code SpecialCut.cut} has them drawn: the Wheel Cut, the Figure Eight, a hurled blade, the Mill Charge. */
	public static final int CUT_WHEEL = 0, CUT_EIGHT = 1, CUT_HURL = 2, CUT_MILL = 4;

	private static boolean lookedForCuts;
	private static java.lang.invoke.@Nullable MethodHandle feathers, cutPose, endCutPose, hurlBlade, styleSet, styleClear;

	private static void lookForCuts() {
		if (lookedForCuts) {
			return;
		}
		lookedForCuts = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			feathers = lookup.findStatic(Class.forName("com.jaymospowers.stamina.Feathers"), "spend",
				java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no feathers (older Powers?)", e);
		}
		try {
			concentrate = lookup.findStatic(Class.forName("com.jaymospowers.stamina.Feathers"), "concentrate",
				java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no stamina to hold a ward with (older Powers?)", e);
		}
		try {
			reflexBlock = lookup.findStatic(Class.forName("com.jaymospowers.fight.ReflexBlock"), "show",
				java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, boolean.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no caught blow to show (older Powers?)", e);
		}
		try {
			clashLanding = lookup.findStatic(Class.forName("com.jaymospowers.combat.Fighting"), "landingOn",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no poise to share (older Powers?)", e);
		}
		try {
			Class<?> cuts = Class.forName("com.jaymospowers.fight.SpecialCut");
			cutPose = lookup.findStatic(cuts, "cut", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, int.class, int.class, int.class));
			endCutPose = lookup.findStatic(cuts, "endCut", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find how Jaymo's Powers draws the special cuts (older Powers?)", e);
		}
		try {
			hurlBlade = lookup.findStatic(Class.forName("com.jaymospowers.armory.BladeThrow"), "hurl",
				java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, net.minecraft.world.item.ItemStack.class,
					float.class, float.class, boolean.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' hurled blade (older Powers?)", e);
		}
		try {
			Class<?> style = Class.forName("com.jaymospowers.combat.BladeStyle");
			styleSet = lookup.findStatic(style, "set", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class,
				float.class, float.class, float.class, float.class));
			styleClear = lookup.findStatic(style, "clear", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no fighting styles (older Powers?)", e);
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle concentrate, reflexBlock, clashLanding;

	/** A ki ward held by one with no ki: Powers' stamina drains slowly for it. False if they're spent. True without Powers. */
	public static boolean concentrate(net.minecraft.server.level.ServerPlayer player) {
		lookForCuts();
		if (concentrate == null || player.isCreative()) {
			return true;
		}
		try {
			return (boolean)concentrate.invoke(player);
		} catch (Throwable e) {
			return true;
		}
	}

	/** {@code body} visibly raises its shield ({@code offHand}) or its weapon to a blow; nothing without Powers. */
	public static void reflexBlock(LivingEntity body, boolean offHand) {
		lookForCuts();
		if (reflexBlock == null) {
			return;
		}
		try {
			reflexBlock.invoke(body, offHand);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("A reflex block wasn't shown", e);
		}
	}

	/** Whether a blow of the string is landing on {@code entity} right now (Powers' hidden poise decides its flinch). */
	public static boolean clashLanding(LivingEntity entity) {
		lookForCuts();
		if (clashLanding == null) {
			return false;
		}
		try {
			return (boolean)clashLanding.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether Powers' feathers (stamina) are there to be spent at all. */
	public static boolean hasFeathers() {
		lookForCuts();
		return feathers != null;
	}

	/** Spends {@code cost} of {@code player}'s feathers (Powers' stamina): false if they haven't that many. True, at no cost, without Powers. */
	public static boolean spendFeathers(net.minecraft.server.level.ServerPlayer player, int cost) {
		lookForCuts();
		if (feathers == null || player.isCreative()) {
			return true;
		}
		try {
			return (boolean)feathers.invoke(player, cost);
		} catch (Throwable e) {
			return true;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle feathersDrain;
	private static boolean lookedForDrain;

	/**
	 * Winds {@code player}: {@code amount} half-feathers worn off their stamina row (Powers' {@code Feathers.drain}, as its Exertion wears
	 * a body that fights in armour). Nothing without Powers, or in creative.
	 */
	public static void wind(net.minecraft.server.level.ServerPlayer player, float amount) {
		if (!lookedForDrain) {
			lookedForDrain = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					feathersDrain = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.stamina.Feathers"), "drain",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, float.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no stamina to wear (older Powers?)", e);
				}
			}
		}
		if (feathersDrain == null || player.isCreative()) {
			return;
		}
		try {
			feathersDrain.invoke(player, amount);
		} catch (Throwable e) {
			// (no stamina to wear, then)
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle feathersAct;
	private static boolean lookedForAct;

	/**
	 * {@code player} casts for {@code ticks}: in a fight their stamina doesn't come back until a moment after (Powers'
	 * {@code Feathers.act}). Nothing without Powers.
	 */
	public static void casting(net.minecraft.server.level.ServerPlayer player, int ticks) {
		if (!lookedForAct) {
			lookedForAct = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					feathersAct = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.stamina.Feathers"), "act",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers' stamina can't be told of casting (older Powers?)", e);
				}
			}
		}
		if (feathersAct == null) {
			return;
		}
		try {
			feathersAct.invoke(player, ticks);
		} catch (Throwable e) {
			// (no stamina to hold back, then)
		}
	}

	/** {@code body} is drawn making the special cut {@code kind} for {@code ticks}, as if begun {@code skip} ticks ago; nothing without Powers. */
	public static void cutPose(LivingEntity body, int kind, int ticks, int skip) {
		lookForCuts();
		try {
			if (cutPose != null) {
				cutPose.invoke(body, kind, ticks, skip);
			}
		} catch (Throwable ignored) {
			// only the look of it
		}
	}

	/** {@code body}'s special cut is no longer drawn. */
	public static void endCutPose(LivingEntity body) {
		lookForCuts();
		try {
			if (endCutPose != null) {
				endCutPose.invoke(body);
			}
		} catch (Throwable ignored) {
			// only the look of it
		}
	}

	/**
	 * {@code player} hurls {@code blade} (one item, already out of the hand) as Powers' thrown weapon, for {@code damage},
	 * at {@code speed} blocks a tick; it flies back to the hand if {@code comesBack}. False without Powers (nothing was thrown).
	 */
	public static boolean hurlBlade(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.item.ItemStack blade, float damage, float speed,
		boolean comesBack) {
		lookForCuts();
		try {
			return hurlBlade != null && (boolean)hurlBlade.invoke(player, blade, damage, speed, comesBack);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * {@code player} fights in a style with these trades (Powers' {@code BladeStyle.set}): feathers a landed swing costs,
	 * a blocked blow's cost and attack speed and feather regrowth, each times the usual. Nothing without Powers.
	 */
	public static void bladeStyle(net.minecraft.server.level.ServerPlayer player, float swing, float block, float speed, float regen) {
		lookForCuts();
		try {
			if (styleSet != null) {
				styleSet.invoke(player, swing, block, speed, regen);
			}
		} catch (Throwable ignored) {
			// the style is only its trades
		}
	}

	/** {@code player} fights plain again. */
	public static void clearBladeStyle(net.minecraft.server.level.ServerPlayer player) {
		lookForCuts();
		try {
			if (styleClear != null) {
				styleClear.invoke(player);
			}
		} catch (Throwable ignored) {
			// the style is only its trades
		}
	}

	/** Powers' sounds of a blade's swing, by weight (light, medium, heavy), and how far a play's pitch wanders. */
	private static final net.minecraft.sounds.SoundEvent[] BLADE_SWINGS = java.util.stream.Stream.of("light", "medium", "heavy")
		.map(weight -> net.minecraft.sounds.SoundEvent.createVariableRangeEvent(
			net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "armed.swing." + weight)))
		.toArray(net.minecraft.sounds.SoundEvent[]::new);
	private static final float BLADE_SWING_SPREAD = 0.08F;

	/**
	 * A blade's swing at {@code at} in Powers' own sounds ({@code weight}: 0 light, 1 medium, 2 heavy). False without
	 * Powers, and the caller plays vanilla's sweep.
	 */
	public static boolean bladeSwing(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, int weight, float volume, float pitch) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return false;
		}
		level.playSound(null, at.x, at.y, at.z, BLADE_SWINGS[Math.clamp(weight, 0, BLADE_SWINGS.length - 1)], net.minecraft.sounds.SoundSource.PLAYERS, volume,
			pitch + (level.getRandom().nextFloat() - 0.5F) * 2.0F * BLADE_SWING_SPREAD);
		return true;
	}

	/** Powers' {@code LimbEaters.toreAt(Mob, LivingEntity, int)}. */
	private static java.lang.invoke.@Nullable MethodHandle toreAt;
	private static boolean lookedForTore;

	/** Whether Jaymo's Powers is here to say who is eating the downed alive ({@link #toreAt}). */
	public static boolean eatersOfTheDowned() {
		if (!lookedForTore) {
			lookedForTore = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					toreAt = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.LimbEaters"), "toreAt",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Mob.class, LivingEntity.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' eaters of the downed (older Powers?)", e);
				}
			}
		}
		return toreAt != null;
	}

	/**
	 * Whether {@code eater} has gone for {@code body}, one of the downed, to eat them alive, or torn at them, within
	 * {@code ticks} (Powers' LimbEaters: a wolf, a bear, a grave gnawer at someone lying hurt). Such an eater has no target
	 * while it does it. Without Powers nobody is eaten alive, so false.
	 */
	public static boolean toreAt(net.minecraft.world.entity.Mob eater, LivingEntity body, int ticks) {
		java.lang.invoke.MethodHandle handle = eatersOfTheDowned() ? toreAt : null;
		if (handle == null) {
			return false;
		}
		try {
			return (boolean)handle.invoke(eater, body, ticks);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code FightMode.threatening(LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle threatening;
	private static boolean lookedForThreat;

	/**
	 * Whether {@code body} stands in Jaymo's Powers' drawn, crouched stance (a weapon in the hand, sneaking), which
	 * villagers and guards read as a threat ({@link Menace}). Without Powers the pose doesn't exist, so false.
	 */
	public static boolean threatening(LivingEntity body) {
		if (!lookedForThreat) {
			lookedForThreat = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					threatening = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.fight.FightMode"),
						"threatening", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' armed stance (older Powers?)", e);
				}
			}
		}
		if (threatening == null) {
			return false;
		}
		try {
			return (boolean)threatening.invokeExact(body);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code Carry.npcDrag(Mob, LivingEntity)}, {@code Carry.npcLetGo(Mob)} and {@code Carry.npcDragging(Mob)}. */
	private static java.lang.invoke.@Nullable MethodHandle npcDrag, npcLetGo, npcDragging, npcLift, npcSnatch, struggledFreeAt;
	private static boolean lookedForDrag;

	private static void lookForDrag() {
		if (lookedForDrag) {
			return;
		}
		lookedForDrag = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			Class<?> carry = Class.forName("com.jaymospowers.core.Carry");
			npcDrag = lookup.findStatic(carry, "npcDrag", java.lang.invoke.MethodType.methodType(boolean.class,
				net.minecraft.world.entity.Mob.class, LivingEntity.class));
			npcLetGo = lookup.findStatic(carry, "npcLetGo", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Mob.class));
			npcDragging = lookup.findStatic(carry, "npcDragging", java.lang.invoke.MethodType.methodType(net.minecraft.world.entity.Entity.class,
				net.minecraft.world.entity.Mob.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' mob drag (older Powers?)", e);
			npcDrag = npcLetGo = npcDragging = null;
		}
		try {
			npcLift = lookup.findStatic(Class.forName("com.jaymospowers.core.Carry"), "npcLift", java.lang.invoke.MethodType.methodType(boolean.class,
				net.minecraft.world.entity.Mob.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			// (an older Powers: they drag instead)
			npcLift = null;
		}
		try {
			Class<?> carry = Class.forName("com.jaymospowers.core.Carry");
			npcSnatch = lookup.findStatic(carry, "npcSnatch", java.lang.invoke.MethodType.methodType(boolean.class,
				net.minecraft.world.entity.Mob.class, LivingEntity.class));
			struggledFreeAt = lookup.findStatic(carry, "struggledFreeAt", java.lang.invoke.MethodType.methodType(long.class,
				net.minecraft.world.entity.Entity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			npcSnatch = struggledFreeAt = null;
		}
	}

	/**
	 * (Andy's carry pick c4) {@code carrier} (a raider) snatches {@code body} awake over its shoulder, kicking and beating at
	 * its back, drawn as Powers' shoulder carry; {@link #npcLetGo} sets them down. False without Powers, or if it can't be.
	 */
	public static boolean npcSnatch(net.minecraft.world.entity.Mob carrier, LivingEntity body) {
		lookForDrag();
		try {
			return npcSnatch != null && (boolean) npcSnatch.invoke(carrier, body);
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle holderOf;
	private static boolean lookedForHolder;

	/** Whoever has {@code body} up or in tow, a player or a mob (Powers' {@code Carry.holderOf}); null if nobody, or without Powers. */
	public static @Nullable LivingEntity holderOf(net.minecraft.world.entity.Entity body) {
		if (!lookedForHolder) {
			lookedForHolder = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					holderOf = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.Carry"), "holderOf",
						java.lang.invoke.MethodType.methodType(LivingEntity.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					holderOf = null;
				}
			}
		}
		try {
			return holderOf == null ? null : (LivingEntity) holderOf.invoke(body);
		} catch (Throwable e) {
			return null;
		}
	}

	/** (Andy's carry pick c6) When {@code body} last struggled free of a mob's shoulder (game time), or -1. */
	public static long struggledFreeAt(net.minecraft.world.entity.Entity body) {
		lookForDrag();
		try {
			return struggledFreeAt == null ? -1L : (long) struggledFreeAt.invoke(body);
		} catch (Throwable e) {
			return -1L;
		}
	}

	/**
	 * {@code carrier} heaves {@code body} (someone downed, no bigger than a person) over its shoulder and carries it, drawn as
	 * Powers' own shoulder carry; {@link #npcLetGo} sets them down. False without Powers, or if either is taken already.
	 */
	public static boolean npcLift(net.minecraft.world.entity.Mob carrier, LivingEntity body) {
		lookForDrag();
		try {
			return npcLift != null && (boolean) npcLift.invoke(carrier, body);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * {@code carrier} takes {@code body} (someone downed) by the shoulder and drags it behind as it walks, drawn as Powers'
	 * own drag. False without Powers, or if either is taken already.
	 */
	public static boolean npcDrag(net.minecraft.world.entity.Mob carrier, LivingEntity body) {
		lookForDrag();
		try {
			return npcDrag != null && (boolean) npcDrag.invoke(carrier, body);
		} catch (Throwable e) {
			return false;
		}
	}

	/** {@code carrier} lets go of whoever it drags, where they lie. */
	public static void npcLetGo(net.minecraft.world.entity.Mob carrier) {
		lookForDrag();
		try {
			if (npcLetGo != null) {
				npcLetGo.invoke(carrier);
			}
		} catch (Throwable ignored) {
			// nothing was held
		}
	}

	/** Whom {@code carrier} is dragging, or null. */
	public static net.minecraft.world.entity.@Nullable Entity npcDragging(net.minecraft.world.entity.Mob carrier) {
		lookForDrag();
		try {
			return npcDragging == null ? null : (net.minecraft.world.entity.Entity) npcDragging.invoke(carrier);
		} catch (Throwable e) {
			return null;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle dodgingOf;
	private static boolean lookedForDodging;

	/** Whether {@code player} is being carried along by a dodge (Powers' {@code Dodge.moving}); false without Powers. */
	public static boolean dodging(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForDodging) {
			lookedForDodging = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					dodgingOf = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.fight.Dodge"),
						"moving", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no dodge", e);
				}
			}
		}
		try {
			return dodgingOf != null && (boolean) dodgingOf.invoke((LivingEntity) player);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- the Monk's fists (Powers' boxing/Boxing and BoxingGear) --------------------------------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle fistGear, boxingLearn, boxingStyleById, boxingGrantAll;
	private static boolean lookedForFists;

	private static void lookForFists() {
		if (lookedForFists) {
			return;
		}
		lookedForFists = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> gear = Class.forName("com.jaymospowers.boxing.BoxingGear");
			Class<?> boxing = Class.forName("com.jaymospowers.boxing.Boxing");
			Class<?> style = Class.forName("com.jaymospowers.boxing.Boxing$Style");
			fistGear = lookup.findStatic(gear, "isGear", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.item.ItemStack.class));
			boxingStyleById = lookup.findStatic(style, "byId", java.lang.invoke.MethodType.methodType(style, String.class));
			boxingLearn = lookup.findStatic(boxing, "learn", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, style));
			try {
				boxingGrantAll = lookup.findStatic(boxing, "grantAll", java.lang.invoke.MethodType.methodType(int.class, net.minecraft.server.level.ServerPlayer.class));
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Boxing.grantAll (older Powers?)", e);
			}
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' boxing gear", e);
			fistGear = null;
		}
	}

	/** Whether {@code stack} is boxing fist gear (a cestus, knuckles); false without Powers. */
	public static boolean fistGear(net.minecraft.world.item.ItemStack stack) {
		lookForFists();
		try {
			return fistGear != null && (boolean)fistGear.invoke(stack);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Teaches {@code player} the boxing style with id {@code style} at level 1 (Powers' {@code Boxing.learn}); false if they can't learn it or without Powers. */
	/** (Monks) Every boxing style {@code player} doesn't know, at level 1 (Powers' {@code Boxing.grantAll}); how many were new, 0 without Powers. */
	public static int boxingGrantAll(net.minecraft.server.level.ServerPlayer player) {
		lookForFists();
		try {
			return boxingGrantAll == null ? 0 : (int)boxingGrantAll.invoke(player);
		} catch (Throwable e) {
			return 0;
		}
	}

	public static boolean boxingTeach(net.minecraft.server.level.ServerPlayer player, String style) {
		lookForFists();
		try {
			return boxingLearn != null && boxingStyleById != null && (boolean)boxingLearn.invoke(player, boxingStyleById.invoke(style));
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- (fifth edition) lifting together: whether Powers' Carry has {@code entity} holding someone up -----------------------------

	private static java.lang.invoke.@Nullable MethodHandle carrying, dragged;
	private static boolean lookedForCarry;

	private static void lookForCarry() {
		if (lookedForCarry) {
			return;
		}
		lookedForCarry = true;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
				Class<?> carry = Class.forName("com.jaymospowers.core.Carry");
				java.lang.invoke.MethodType type = java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class);
				carrying = lookup.findStatic(carry, "isCarrying", type);
				dragged = lookup.findStatic(carry, "isDragged", type);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' carrying (older Powers?)", e);
			}
		}
	}

	/** Whether {@code who} has someone or something in their arms (Powers' Carry, a body or a block), or is dragging a downed body. */
	public static boolean carrying(net.minecraft.world.entity.Entity who) {
		lookForCarry();
		try {
			return carrying != null && ((boolean)carrying.invoke(who) || (boolean)dragged.invoke(who));
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle darktideStun;
	private static boolean lookedForStun;

	/**
	 * Stuns {@code who} for {@code ticks} with Powers' stun (Darktide's: its mind stops, as a parry's stagger does). False (nothing
	 * done) without Powers.
	 */
	public static boolean stun(net.minecraft.world.entity.LivingEntity who, int ticks) {
		if (!lookedForStun) {
			lookedForStun = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					darktideStun = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.darktide.DarktideStatus"), "stun",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.world.entity.LivingEntity.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' stun (older Powers?)", e);
				}
			}
		}
		if (darktideStun == null) {
			return false;
		}
		try {
			darktideStun.invoke(who, ticks);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle chronoStunned, darktideStunned;
	private static boolean lookedForStuns;

	/** Whether {@code who} is stunned by one of Powers' Time Flow or Darktide blows just now. False without Powers. */
	public static boolean stunned(net.minecraft.world.entity.LivingEntity who) {
		if (!lookedForStuns) {
			lookedForStuns = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					var type = java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.LivingEntity.class);
					var lookup = java.lang.invoke.MethodHandles.publicLookup();
					chronoStunned = lookup.findStatic(Class.forName("com.jaymospowers.power.chrono.ChronoFlow"), "stunned", type);
					darktideStunned = lookup.findStatic(Class.forName("com.jaymospowers.power.darktide.DarktideStatus"), "stunned", type);
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' stuns (older Powers?)", e);
				}
			}
		}
		try {
			return chronoStunned != null && (boolean)chronoStunned.invoke(who) || darktideStunned != null && (boolean)darktideStunned.invoke(who);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * Hands Powers' guard the sparks' rescue: {@code rescue} is asked when a player's block missed its parry window, and a
	 * {@code true} turns the block into a parry (Powers' {@code Guard.SPARK}, set by reflection).
	 */
	public static void sparkParry(java.util.function.Predicate<net.minecraft.server.level.ServerPlayer> rescue) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class.forName("com.jaymospowers.combat.Guard").getField("SPARK").set(null, rescue);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't hand Jaymo's Powers' guard the sparks", e);
		}
	}

	// ---- fifth edition picks, patch 6: walking spells and the wash cantrip ----

	/** Powers' {@code MagicMoves.grant}, {@code MagicMoves.clear} and {@code MagicWash.wash}. */
	private static java.lang.invoke.@Nullable MethodHandle grantMove, clearMove, washBlood;
	private static boolean lookedForMagic;

	private static void lookForMagic() {
		if (lookedForMagic) {
			return;
		}
		lookedForMagic = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			Class<?> moves = Class.forName("com.jaymospowers.core.MagicMoves");
			grantMove = lookup.findStatic(moves, "grant", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, String.class, int.class));
			clearMove = lookup.findStatic(moves, "clear", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, String.class));
			washBlood = lookup.findStatic(Class.forName("com.jaymospowers.core.blood.MagicWash"), "wash",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no walking spells or blood wash (older Powers?)", e);
		}
	}

	/**
	 * A walking spell on {@code who} for {@code ticks}: {@code "water"}, {@code "climb"} or {@code "jump"} (Powers'
	 * {@code MagicMoves}); false without Powers.
	 */
	public static boolean moves(LivingEntity who, String kind, int ticks) {
		lookForMagic();
		try {
			return grantMove != null && (boolean)grantMove.invoke(who, kind, ticks);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Ends a walking spell on {@code who} ({@code null}: all three). */
	public static void endMoves(LivingEntity who, @Nullable String kind) {
		lookForMagic();
		try {
			if (clearMove != null) {
				clearMove.invoke(who, kind);
			}
		} catch (Throwable e) {
			// nothing to end without Powers
		}
	}

	/** Scrubs the blood off {@code body}'s coat and what it wears and holds (Powers' {@code MagicWash}); false if none, or without Powers. */
	public static boolean washBlood(LivingEntity body) {
		lookForMagic();
		try {
			return washBlood != null && (boolean)washBlood.invoke(body);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code ArmourGrime.washAll(LivingEntity, int)} and {@code SeveredPart} with its {@code litter()}, {@code edible()}, and {@code bite()}. */
	private static java.lang.invoke.@Nullable MethodHandle washAllOf, litterOf, ediblePartOf, bitePartOf;
	private static @Nullable Class<?> severedPart, wildFish;
	private static java.lang.invoke.@Nullable MethodHandle isPupOf;
	private static boolean lookedForSexton;

	private static void lookForSexton() {
		if (lookedForSexton) {
			return;
		}
		lookedForSexton = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			washAllOf = lookup.findStatic(Class.forName("com.jaymospowers.core.wet.ArmourGrime"), "washAll",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' washing (older Powers?)", e);
		}
		try {
			severedPart = Class.forName("com.jaymospowers.core.SeveredPart");
			litterOf = lookup.findVirtual(severedPart, "litter", java.lang.invoke.MethodType.methodType(boolean.class));
			ediblePartOf = lookup.findVirtual(severedPart, "edible", java.lang.invoke.MethodType.methodType(boolean.class));
			bitePartOf = lookup.findVirtual(severedPart, "bite",
				java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerLevel.class, net.minecraft.world.entity.Entity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' severed parts (older Powers?)", e);
			severedPart = null;
		}
		try {
			wildFish = Class.forName("com.jaymospowers.fishing.WildFish");
			isPupOf = lookup.findVirtual(wildFish, "isPup", java.lang.invoke.MethodType.methodType(boolean.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' shark pups (older Powers?)", e);
			wildFish = null;
		}
	}

	/**
	 * Washes {@code amount} of blood and grime off {@code body}: its coat, its own clothes and every piece it wears (Powers'
	 * {@code ArmourGrime.washAll}), what it holds too ({@link #washBlood}), and any zombie's rotten blood. True if any was on it;
	 * false without Powers.
	 */
	public static boolean washAll(LivingEntity body, int amount) {
		lookForSexton();
		boolean any = false;
		try {
			any = washAllOf != null && (boolean)washAllOf.invoke(body, amount);
		} catch (Throwable e) {
			// nothing to wash without Powers
		}
		any |= washBlood(body);
		any |= washZombieBlood(body);
		return any;
	}

	/** Whether {@code entity} is a severed head or limb lying loose for a sexton to bury (Powers' {@code SeveredPart.litter}). */
	public static boolean litterPart(net.minecraft.world.entity.Entity entity) {
		lookForSexton();
		if (severedPart == null || litterOf == null || !severedPart.isInstance(entity)) {
			return false;
		}
		try {
			return (boolean)litterOf.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether {@code entity} is a shark pup (Powers' {@code WildFish.isPup}): too small to bite. */
	public static boolean isSharkPup(net.minecraft.world.entity.Entity entity) {
		lookForSexton();
		if (wildFish == null || isPupOf == null || !wildFish.isInstance(entity)) {
			return false;
		}
		try {
			return (boolean)isPupOf.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether {@code entity} is a severed head or limb at all, whatever is being done with it. */
	public static boolean isSeveredPart(net.minecraft.world.entity.Entity entity) {
		lookForSexton();
		return severedPart != null && severedPart.isInstance(entity);
	}

	/** Whether {@code entity} is an edible severed head or limb (Powers' {@code SeveredPart.edible}). */
	public static boolean ediblePart(net.minecraft.world.entity.Entity entity) {
		lookForSexton();
		if (severedPart == null || ediblePartOf == null || !severedPart.isInstance(entity)) {
			return false;
		}
		try {
			return (boolean)ediblePartOf.invoke(entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** {@code eater} takes a bite out of a severed limb ({@code SeveredPart.bite}); true when the last of it is gone. */
	public static boolean bitePart(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.Entity part, net.minecraft.world.entity.Entity eater) {
		lookForSexton();
		if (severedPart == null || bitePartOf == null || !severedPart.isInstance(part)) {
			return false;
		}
		try {
			return (boolean)bitePartOf.invoke(part, level, eater);
		} catch (Throwable e) {
			return false;
		}
	}

	private static @Nullable Class<?> throwingWeapon;
	private static boolean lookedForThrowing;

	/** Whether {@code stack} is one of Powers' weapons thrown from the hand (a dagger, a hatchet, a spear). False without Powers. */
	public static boolean throwingWeapon(net.minecraft.world.item.ItemStack stack) {
		if (!lookedForThrowing) {
			lookedForThrowing = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					throwingWeapon = Class.forName("com.jaymospowers.armory.ThrowingWeaponItem");
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no throwing weapons (older Powers?)", e);
				}
			}
		}
		return throwingWeapon != null && throwingWeapon.isInstance(stack.getItem());
	}

	// ---- Powers' god-tier ultimates, held as spells ----------------------------------------------------------------------------

	private static boolean lookedForGodTier;
	/** Powers' {@code GodTier.spellReady}, {@code spell} and {@code spellTick}, each taking the caster and the ultimate's id. */
	private static java.lang.invoke.@Nullable MethodHandle godTierReady, godTierCast, godTierTick;

	private static void lookForGodTier() {
		if (lookedForGodTier) {
			return;
		}
		lookedForGodTier = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		Class<?> sp = net.minecraft.server.level.ServerPlayer.class;
		try {
			Class<?> type = Class.forName("com.jaymospowers.core.GodTier");
			godTierReady = lookup.findStatic(type, "spellReady", java.lang.invoke.MethodType.methodType(boolean.class, sp, String.class));
			godTierTick = lookup.findStatic(type, "spellTick", java.lang.invoke.MethodType.methodType(void.class, sp, String.class));
			godTierCast = lookup.findStatic(type, "spell", java.lang.invoke.MethodType.methodType(boolean.class, sp, String.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no god-tier spells (older Powers?)", e);
		}
	}

	/** Whether Powers is there to cast them at all. */
	public static boolean hasGodTier() {
		lookForGodTier();
		return godTierCast != null;
	}

	/** Whether {@code caster} may cast {@code id} now: it has come to them, and a day has gone by. Powers tells them if not. */
	public static boolean godTierReady(net.minecraft.server.level.ServerPlayer caster, String id) {
		lookForGodTier();
		try {
			return godTierReady != null && (boolean)godTierReady.invoke(caster, id);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Casts {@code id} where {@code caster} looks: true if it went. */
	public static boolean godTierCast(net.minecraft.server.level.ServerPlayer caster, String id) {
		lookForGodTier();
		try {
			return godTierCast != null && (boolean)godTierCast.invoke(caster, id);
		} catch (Throwable e) {
			return false;
		}
	}

	/** For one who knows {@code id}: it offers itself when the moment comes. */
	public static void godTierTick(net.minecraft.server.level.ServerPlayer caster, String id) {
		lookForGodTier();
		try {
			if (godTierTick != null) {
				godTierTick.invoke(caster, id);
			}
		} catch (Throwable e) {
			// (nothing to offer, then)
		}
	}

	// ---- the Fire Lance among Powers' beam clashes -------------------------------------------------------------------------

	private static boolean lookedForLance;
	/** Powers' {@code SpellBeam.start}, {@code stop}, {@code active}, {@code clashing} and {@code tap}, each taking the caster. */
	private static java.lang.invoke.@Nullable MethodHandle lanceStart, lanceStop, lanceActive, lanceClashing, lanceTap;

	private static void lookForLance() {
		if (lookedForLance) {
			return;
		}
		lookedForLance = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		Class<?> sp = net.minecraft.server.level.ServerPlayer.class;
		try {
			Class<?> type = Class.forName("com.jaymospowers.core.SpellBeam");
			lanceStart = lookup.findStatic(type, "start", java.lang.invoke.MethodType.methodType(boolean.class, sp));
			lanceStop = lookup.findStatic(type, "stop", java.lang.invoke.MethodType.methodType(void.class, sp));
			lanceActive = lookup.findStatic(type, "active", java.lang.invoke.MethodType.methodType(boolean.class, sp));
			lanceClashing = lookup.findStatic(type, "clashing", java.lang.invoke.MethodType.methodType(boolean.class, sp));
			lanceTap = lookup.findStatic(type, "tap", java.lang.invoke.MethodType.methodType(boolean.class, sp));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no spell beam (older Powers?)", e);
		}
	}

	/** A Fire Lance begins: Powers counts it among the streams that can clash. False only while a lost clash rests the caster's streams. */
	public static boolean lanceStart(net.minecraft.server.level.ServerPlayer caster) {
		lookForLance();
		try {
			return lanceStart == null || (boolean)lanceStart.invoke(caster);
		} catch (Throwable e) {
			return true;
		}
	}

	/** The Fire Lance ends. */
	public static void lanceStop(net.minecraft.server.level.ServerPlayer caster) {
		lookForLance();
		try {
			if (lanceStop != null) {
				lanceStop.invoke(caster);
			}
		} catch (Throwable e) {
			// (no clash to leave, then)
		}
	}

	/** Whether the lance still burns as Powers has it (a lost clash puts it out); true without Powers. */
	public static boolean lanceActive(net.minecraft.server.level.ServerPlayer caster) {
		lookForLance();
		try {
			return lanceActive == null || (boolean)lanceActive.invoke(caster);
		} catch (Throwable e) {
			return true;
		}
	}

	/** Whether the lance is locked with another stream just now; false without Powers. */
	public static boolean lanceClashing(net.minecraft.server.level.ServerPlayer caster) {
		lookForLance();
		try {
			return lanceClashing != null && (boolean)lanceClashing.invoke(caster);
		} catch (Throwable e) {
			return false;
		}
	}

	/** A press of the caster's key while locked: a shove of the knot. False if they are in no clash. */
	public static boolean lanceTap(net.minecraft.server.level.ServerPlayer caster) {
		lookForLance();
		try {
			return lanceTap != null && (boolean)lanceTap.invoke(caster);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code PatrolLaw.handedOver(ServerPlayer, LivingEntity)}. */
	private static java.lang.invoke.@Nullable MethodHandle patrolHandedOver;
	private static boolean lookedForPatrol;

	/** {@code player} handed {@code crook} over to a ruler: with Jaymo's Powers, a Farwatch's Patrol officer's arrest. */
	public static void patrolHandedOver(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.entity.LivingEntity crook) {
		if (!lookedForPatrol) {
			lookedForPatrol = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					patrolHandedOver = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.zfighter.PatrolLaw"), "handedOver",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, net.minecraft.world.entity.LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Patrol arrests", e);
				}
			}
		}
		if (patrolHandedOver != null) {
			try {
				patrolHandedOver.invoke(player, crook);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Powers' Patrol arrest failed", e);
			}
		}
	}

	/** Powers' {@code CritCue.cue(ServerLevel, Vec3, ServerPlayer)} (it also punches the attacker's camera) and {@code cue(ServerLevel, Vec3)}. */
	private static java.lang.invoke.@Nullable MethodHandle critCue, critCuePunch;
	private static boolean lookedForCritCue;

	/** A crit cue at {@code at}. Nothing at all without Jaymo's Powers, or if its CritCue isn't there or doesn't take these. */
	public static void critCue(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at) {
		critCue(level, at, null);
	}

	/** A crit cue at {@code at} that also punches {@code attacker}'s camera, when there is one and Powers has it; else the plain cue. */
	public static void critCue(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at,
		net.minecraft.server.level.@Nullable ServerPlayer attacker) {
		if (!lookedForCritCue) {
			lookedForCritCue = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> cue = Class.forName("com.jaymospowers.combat.CritCue");
					critCue = java.lang.invoke.MethodHandles.publicLookup().findStatic(cue, "cue",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class, net.minecraft.world.phys.Vec3.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					critCue = null;
				}
				try {
					Class<?> cue = Class.forName("com.jaymospowers.combat.CritCue");
					critCuePunch = java.lang.invoke.MethodHandles.publicLookup().findStatic(cue, "cue",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class, net.minecraft.world.phys.Vec3.class,
							net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					critCuePunch = null;
				}
			}
		}
		try {
			if (attacker != null && critCuePunch != null) {
				critCuePunch.invoke(level, at, attacker);
			} else if (critCue != null) {
				critCue.invoke(level, at);
			}
		} catch (Throwable e) {
			// a cue is only a flourish: any mismatch is silent
		}
	}

	// ---- Powers' toxicity and harms (Hunter's Road, patch 6) ----
	private static java.lang.invoke.@Nullable MethodHandle toxicTotal, toxicDose, harmApply, harmClear;
	private static boolean lookedForToxic;

	private static void toxic() {
		if (lookedForToxic) {
			return;
		}
		lookedForToxic = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			var lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> toxicity = Class.forName("com.jaymospowers.alchemy.toxic.Toxicity");
			Class<?> harms = Class.forName("com.jaymospowers.alchemy.toxic.Harms");
			toxicTotal = lookup.findStatic(toxicity, "total", java.lang.invoke.MethodType.methodType(int.class, Player.class));
			toxicDose = lookup.findStatic(toxicity, "dose", java.lang.invoke.MethodType.methodType(int.class, net.minecraft.server.level.ServerPlayer.class, int.class, int.class));
			harmApply = lookup.findStatic(harms, "apply", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, String.class, int.class, int.class));
			harmClear = lookup.findStatic(harms, "clear", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' toxicity (older Powers?)", e);
		}
	}

	/** How much toxin {@code player}'s body holds, 0 to 1000 (Powers' {@code Toxicity.total}); 0 without Powers. */
	public static int toxicLoad(Player player) {
		toxic();
		if (toxicTotal != null) {
			try {
				return (int) toxicTotal.invoke(player);
			} catch (Throwable e) {
				// (as if none)
			}
		}
		return 0;
	}

	/** {@code player} takes {@code strength} load units of toxin (Powers' {@code Toxicity.dose}, not held); nothing without Powers. */
	public static void toxicDose(net.minecraft.server.level.ServerPlayer player, int strength) {
		toxic();
		if (toxicDose != null) {
			try {
				int ignored = (int) toxicDose.invoke(player, strength, 0);
			} catch (Throwable e) {
				// (as if none)
			}
		}
	}

	/**
	 * {@code victim} takes one of Powers' harms by its id ({@code toxin}, {@code acid}, {@code flammable}, {@code cripple},
	 * {@code hunt}) for {@code ticks}; false without Powers.
	 */
	public static boolean harm(LivingEntity victim, String id, int ticks, int level) {
		toxic();
		if (harmApply != null) {
			try {
				return (boolean) harmApply.invoke(victim, id, ticks, level);
			} catch (Throwable e) {
				// (as if none)
			}
		}
		return false;
	}

	/** Takes every one of Powers' harms off {@code who} (the antidote). */
	public static void clearHarms(LivingEntity who) {
		toxic();
		if (harmClear != null) {
			try {
				harmClear.invoke(who);
			} catch (Throwable e) {
				// (as if none)
			}
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle clusterCrater, clusterOf, clusterLaunch, clusterScript;
	private static boolean lookedForCluster;

	/** Jaymo's Powers' torn-out chunk of ground ({@code core.BlockCluster}), looked up once; false without Powers. */
	private static boolean cluster() {
		if (!lookedForCluster) {
			lookedForCluster = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					var lookup = java.lang.invoke.MethodHandles.publicLookup();
					Class<?> type = Class.forName("com.jaymospowers.core.BlockCluster");
					clusterCrater = lookup.findStatic(type, "crater", java.lang.invoke.MethodType.methodType(java.util.List.class,
						net.minecraft.server.level.ServerLevel.class, net.minecraft.core.BlockPos.class, int.class, float.class, net.minecraft.world.entity.player.Player.class));
					clusterOf = lookup.findStatic(type, "of", java.lang.invoke.MethodType.methodType(type, net.minecraft.server.level.ServerLevel.class,
						java.util.List.class, net.minecraft.world.phys.Vec3.class, net.minecraft.world.entity.player.Player.class));
					clusterLaunch = lookup.findVirtual(type, "launch", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.world.entity.Entity.class));
					clusterScript = lookup.findVirtual(type, "script", java.lang.invoke.MethodType.methodType(void.class, boolean.class, boolean.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' torn-out ground", e);
					clusterCrater = null;
				}
			}
		}
		return clusterCrater != null && clusterOf != null && clusterLaunch != null && clusterScript != null;
	}

	/**
	 * The ground at {@code center} torn up as one chunk (Jaymo's Powers' {@code BlockCluster}): up to {@code max} blocks no harder
	 * than {@code hardest}, nothing with contents. The chunk is held still where it rose (see {@link #hurl}); null if nothing
	 * there comes loose, or without Powers.
	 */
	public static net.minecraft.world.entity.@Nullable Entity tearUp(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos center,
		int max, float hardest) {
		if (!cluster()) {
			return null;
		}
		try {
			java.util.List<?> taken = (java.util.List<?>) clusterCrater.invoke(level, center, max, hardest, (net.minecraft.world.entity.player.Player) null);
			if (taken.isEmpty()) {
				return null;
			}
			Object chunk = clusterOf.invoke(level, taken, new net.minecraft.world.phys.Vec3(0.0, 1.2, 0.0), (net.minecraft.world.entity.player.Player) null);
			if (chunk == null) {
				return null;
			}
			clusterScript.invoke(chunk, true, true);
			return (net.minecraft.world.entity.Entity) chunk;
		} catch (Throwable e) {
			return null;
		}
	}

	/** A chunk from {@link #tearUp} let go and thrown at {@code velocity} by {@code by}: it batters what it hits and breaks where it lands. */
	public static void hurl(net.minecraft.world.entity.Entity chunk, net.minecraft.world.entity.Entity by, net.minecraft.world.phys.Vec3 velocity) {
		if (!cluster()) {
			return;
		}
		try {
			clusterScript.invoke(chunk, false, false);
			chunk.setDeltaMovement(velocity);
			clusterLaunch.invoke(chunk, by);
		} catch (Throwable e) {
			chunk.discard();
		}
	}

	/** Whether {@code e} is a torn-out chunk of ground that's still about. */
	public static boolean chunkAbout(net.minecraft.world.entity.@Nullable Entity e) {
		return e != null && e.isAlive() && !e.isRemoved();
	}

	/** Whether this game has Jaymo's Powers' torn-out ground. */
	public static boolean canTearUp() {
		return cluster();
	}

	// ---- the blunt and axe forms: a daze, locked dodges and guards, a crushing blow, a head off ----------------------------

	/**
	 * Powers' {@code Hampered.daze}, {@code Hampered.lockDodge}, {@code Hampered.lockGuard}, {@code BlastGore.crushes},
	 * {@code Dismember.sever}, {@code Finishers.mayKill} and {@code Finishers.mayBehead}.
	 */
	private static java.lang.invoke.@Nullable MethodHandle dazeOf, lockDodgeOf, lockGuardOf, crushesOf, severOf, mayKillOf, mayBeheadOf;
	private static boolean lookedForHeavyForms;
	/** Powers' {@code Dismember.HEAD}: the head, as a part to take off. */
	public static final int HEAD_PART = 1;

	private static void lookForHeavyForms() {
		if (lookedForHeavyForms) {
			return;
		}
		lookedForHeavyForms = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		// (each on its own: one that Powers has moved mustn't take the others with it)
		try {
			Class<?> hampered = Class.forName("com.jaymospowers.fight.Hampered");
			dazeOf = lookup.findStatic(hampered, "daze", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, int.class));
			lockDodgeOf = lookup.findStatic(hampered, "lockDodge", java.lang.invoke.MethodType.methodType(void.class,
				net.minecraft.server.level.ServerPlayer.class, int.class));
			lockGuardOf = lookup.findStatic(hampered, "lockGuard", java.lang.invoke.MethodType.methodType(void.class,
				net.minecraft.server.level.ServerPlayer.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' dazes and locked dodges and guards (older Powers?)", e);
		}
		try {
			crushesOf = lookup.findStatic(Class.forName("com.jaymospowers.core.BlastGore"), "crushes",
				java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' crushing blows (older Powers?)", e);
		}
		try {
			severOf = lookup.findStatic(Class.forName("com.jaymospowers.core.Dismember"), "sever",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class, int.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find how Jaymo's Powers takes a limb off (older Powers?)", e);
		}
		try {
			Class<?> finishers = Class.forName("com.jaymospowers.core.finisher.Finishers");
			var may = java.lang.invoke.MethodType.methodType(boolean.class, Player.class, LivingEntity.class);
			mayKillOf = lookup.findStatic(finishers, "mayKill", may);
			mayBeheadOf = lookup.findStatic(finishers, "mayBehead", may);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find whom Jaymo's Powers lets a player execute (older Powers?)", e);
		}
	}

	/**
	 * {@code target} is dazed for {@code ticks} (Powers' {@code Hampered.daze}): it can't start a swing, and a player's view
	 * sways. Without Powers (or an older one): slowed and weakened for as long, a player's view swaying.
	 */
	public static void daze(LivingEntity target, int ticks) {
		lookForHeavyForms();
		try {
			if (dazeOf != null) {
				dazeOf.invoke(target, ticks);
				return;
			}
		} catch (Throwable e) {
			// fall through to the plain daze
		}
		target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, ticks, 2, false, false));
		target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, ticks, 2, false, false));
		if (target instanceof Player) {
			target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NAUSEA, ticks + 20, 0, false, false));
		}
	}

	/** No dodge (Powers' dash or roll) for {@code player} for {@code ticks} (at least). Nothing without Powers. */
	public static void lockDodge(net.minecraft.server.level.ServerPlayer player, int ticks) {
		lookForHeavyForms();
		try {
			if (lockDodgeOf != null) {
				lockDodgeOf.invoke(player, ticks);
			}
		} catch (Throwable e) {
			// no dodge to lock
		}
	}

	/** {@code player}'s guard key raises nothing for {@code ticks} (at least). Nothing without Powers. */
	public static void lockGuard(net.minecraft.server.level.ServerPlayer player, int ticks) {
		lookForHeavyForms();
		try {
			if (lockGuardOf != null) {
				lockGuardOf.invoke(player, ticks);
			}
		} catch (Throwable e) {
			// no guard to lock
		}
	}

	/**
	 * The blow about to land on {@code target} this tick is a crushing one (Powers' {@code BlastGore.crushes}): a downed
	 * body bursts (not a Stoneborn), a standing one loses a limb and is thrown. False without Powers.
	 */
	public static boolean crushes(LivingEntity target) {
		lookForHeavyForms();
		try {
			if (crushesOf != null) {
				crushesOf.invoke(target);
				return true;
			}
		} catch (Throwable e) {
			// no crushing blows
		}
		return false;
	}

	/**
	 * Whether {@code player} may execute {@code target}: another player only where players may hurt each other and the server
	 * lets them execute each other (Powers' {@code Finishers.mayKill}). Without Powers: only the first.
	 */
	public static boolean mayExecute(Player player, LivingEntity target) {
		lookForHeavyForms();
		try {
			if (mayKillOf != null) {
				return (boolean)mayKillOf.invoke(player, target);
			}
		} catch (Throwable e) {
			// the plain rule below
		}
		return !(target instanceof Player other) || player.canHarmPlayer(other);
	}

	/**
	 * Whether {@code player} may take {@code target}'s head off in one blow: one built to lose it, no boss, and
	 * {@link #mayExecute} (Powers' {@code Finishers.mayBehead}). Ask before {@link #sever}, which takes the head whether or not
	 * the death after it is allowed. False without Powers.
	 */
	public static boolean mayBehead(Player player, LivingEntity target) {
		lookForHeavyForms();
		try {
			return mayBeheadOf != null && (boolean)mayBeheadOf.invoke(player, target);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Takes {@code part} ({@link #HEAD_PART}) off {@code target}, {@code by} striking (Powers' {@code Dismember.sever}). False without Powers, or if it didn't come off. */
	public static boolean sever(LivingEntity target, int part, @Nullable LivingEntity by) {
		lookForHeavyForms();
		try {
			return severOf != null && (boolean)severOf.invoke(target, part, by);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- Z Fighter sagas told as tales (Z Fighter beat sheet Z1) -------------------------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle zfHolds, zfPlace, zfBegin, zfCheck;
	private static boolean lookedForTales;

	private static boolean zfighterTales() {
		if (!lookedForTales) {
			lookedForTales = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> tales = Class.forName("com.jaymospowers.power.zfighter.ZFighterTales");
					java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
					zfHolds = lookup.findStatic(tales, "holds", java.lang.invoke.MethodType.methodType(boolean.class,
						net.minecraft.server.level.ServerPlayer.class, String.class));
					zfPlace = lookup.findStatic(tales, "place", java.lang.invoke.MethodType.methodType(net.minecraft.core.BlockPos.class,
						net.minecraft.server.level.ServerLevel.class, String.class, net.minecraft.core.BlockPos.class));
					zfBegin = lookup.findStatic(tales, "begin", java.lang.invoke.MethodType.methodType(void.class,
						net.minecraft.server.level.ServerPlayer.class, net.minecraft.world.entity.LivingEntity.class, String.class, String.class));
					zfCheck = lookup.findStatic(tales, "check", java.lang.invoke.MethodType.methodType(String.class,
						net.minecraft.server.level.ServerPlayer.class, net.minecraft.world.entity.LivingEntity.class, String.class, String.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Z Fighter tales", e);
					zfHolds = null;
				}
			}
		}
		return zfHolds != null;
	}

	/**
	 * (Jaymo's Powers, Under the Full Moon) {@code player} is found by {@code giver}, the one the tale {@code taleId} (told by
	 * finding them, {@code "by": "found"}) is about: it starts. False if it isn't for them (going, told or barred).
	 */
	public static boolean zfighterFound(net.minecraft.server.level.ServerPlayer player, String taleId, LivingEntity giver) {
		return player.level() instanceof net.minecraft.server.level.ServerLevel level && Tales.found(level, player, taleId, giver);
	}

	/**
	 * (Jaymo's Powers) {@code player} did {@code deed} at {@code scene} (named {@code detail}): a villager who saw it may come
	 * to them about it in a few days ({@link Witnesses}).
	 */
	public static void zfighterWitnessed(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.entity.Entity scene, String deed,
			String detail) {
		Witnesses.saw(player, scene, deed, detail, scene);
	}

	/** (Jaymo's Powers, Under the Full Moon) The guards near {@code at} keep a watch there on full-moon nights from now on ({@link MoonWatch}). */
	public static void zfighterMoonWatch(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos at) {
		MoonWatch.watch(level, at);
	}

	/**
	 * A tale's condition about a Z Fighter ({@code zfighter}, {@code zf:<key>}): Jaymo's Powers' {@code ZFighterTales.holds}
	 * answers ({@code key} "zfighter" for the power itself). False without Powers.
	 */
	public static boolean zfighterHolds(net.minecraft.server.level.ServerPlayer player, String key) {
		if (!zfighterTales()) {
			return false;
		}
		try {
			return (boolean) zfHolds.invoke(player, key);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Where a Z Fighter place ({@code shrine}, {@code tower}, {@code lookout}) lies nearest {@code from}, or null. */
	public static net.minecraft.core.@Nullable BlockPos zfighterPlace(net.minecraft.server.level.ServerLevel level, String key,
			net.minecraft.core.BlockPos from) {
		if (!zfighterTales()) {
			return null;
		}
		try {
			return (net.minecraft.core.BlockPos) zfPlace.invoke(level, key, from);
		} catch (Throwable e) {
			return null;
		}
	}

	/** A tale's {@code "do": "zfighter"} step opens: Powers starts its part ({@code op} with {@code arg}). */
	public static void zfighterBegin(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.entity.@Nullable LivingEntity giver,
			String op, String arg) {
		if (!zfighterTales()) {
			return;
		}
		try {
			zfBegin.invoke(player, giver, op, arg);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers' Z Fighter tale step {} failed to begin", op, e);
		}
	}

	/**
	 * How a {@code "do": "zfighter"} step has come out, or null while it's still going. Without Powers it comes out
	 * {@code "none"} at once, so a tale never hangs on it.
	 */
	public static @Nullable String zfighterCheck(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.entity.@Nullable LivingEntity giver,
			String op, String arg) {
		if (!zfighterTales()) {
			return "none";
		}
		try {
			return (String) zfCheck.invoke(player, giver, op, arg);
		} catch (Throwable e) {
			return "none";
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle powerTouchHas, powerTouchColour, powerTouchDrained;
	private static boolean powerTouchLooked;

	private static boolean powerTouch() {
		if (!powerTouchLooked) {
			powerTouchLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
					Class<?> touch = Class.forName("com.jaymospowers.core.PowerTouch");
					powerTouchHas = lookup.findStatic(touch, "has",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.player.Player.class));
					powerTouchColour = lookup.findStatic(touch, "colour",
						java.lang.invoke.MethodType.methodType(int.class, net.minecraft.world.entity.player.Player.class));
					powerTouchDrained = lookup.findStatic(touch, "drained",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' PowerTouch", e);
					powerTouchHas = null;
				}
			}
		}
		return powerTouchHas != null;
	}

	/** Powers' {@code PowerTouch.has}: {@code player} has a power (false without Powers). */
	public static boolean powerTouchHas(net.minecraft.world.entity.player.Player player) {
		if (!powerTouch()) {
			return false;
		}
		try {
			return (boolean)powerTouchHas.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code PowerTouch.colour}: the colour of {@code player}'s power (a pale gold without one). */
	public static int powerTouchColour(net.minecraft.world.entity.player.Player player) {
		if (powerTouch() && powerTouchColour != null) {
			try {
				return (int)powerTouchColour.invoke(player);
			} catch (Throwable e) {
				// (falls through to the gold)
			}
		}
		return 0xF0E0A0;
	}

	/** Powers' {@code PowerTouch.drained}: the power's cooldowns end, the items' too, and exhaustion eases a step. */
	public static void powerTouchDrained(net.minecraft.server.level.ServerPlayer player) {
		if (powerTouch() && powerTouchDrained != null) {
			try {
				powerTouchDrained.invoke(player);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("Powers' PowerTouch.drained failed: {}", e.toString());
			}
		}
	}

	private static java.lang.invoke.@Nullable MethodHandle strangerMastered, strangerGrant, strangerColour, strangerCorrupt;
	private static boolean strangerLooked;

	private static boolean stranger() {
		if (!strangerLooked) {
			strangerLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
					Class<?> gift = Class.forName("com.jaymospowers.core.StrangerGift");
					strangerMastered = lookup.findStatic(gift, "mastered",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.player.Player.class));
					strangerGrant = lookup.findStatic(gift, "grant", java.lang.invoke.MethodType.methodType(void.class,
						net.minecraft.server.level.ServerPlayer.class, String.class, int.class, String.class));
					strangerColour = lookup.findStatic(gift, "colourOf", java.lang.invoke.MethodType.methodType(int.class, String.class));
					strangerCorrupt = lookup.findStatic(gift, "corruptGift",
						java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.world.entity.Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' StrangerGift", e);
					strangerMastered = null;
				}
			}
		}
		return strangerMastered != null;
	}

	/** Powers' {@code StrangerGift.mastered}: {@code player}'s power fully mastered (false without Powers). */
	public static boolean strangerMastered(net.minecraft.world.entity.player.Player player) {
		if (!stranger()) {
			return false;
		}
		try {
			return (boolean)strangerMastered.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Powers' {@code StrangerGift.grant}: the stranger {@code from}'s move ("ward" or "ruin") given in {@code colour}. */
	public static void strangerGrant(net.minecraft.server.level.ServerPlayer player, String kind, int colour, String from) {
		if (stranger() && strangerGrant != null) {
			try {
				strangerGrant.invoke(player, kind, colour, from);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("Powers' StrangerGift.grant failed: {}", e.toString());
			}
		}
	}

	/** Powers' {@code StrangerGift.colourOf}: the gifted power {@code power}'s colour ("wind"...). */
	public static int strangerColour(String power) {
		if (stranger() && strangerColour != null) {
			try {
				return (int)strangerColour.invoke(power);
			} catch (Throwable e) {
				// (falls through)
			}
		}
		return 0xDDE8F0;
	}

	/** Powers' {@code StrangerGift.corruptGift}: a gifted stranger's power turned dark. */
	public static void strangerCorrupt(net.minecraft.world.entity.Entity entity) {
		if (stranger() && strangerCorrupt != null) {
			try {
				strangerCorrupt.invoke(entity);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("Powers' StrangerGift.corruptGift failed: {}", e.toString());
			}
		}
	}

	/** Powers' {@code FishLog.journalNotes(ServerPlayer)}, looked up once (null without Powers). */
	private static java.lang.invoke.@Nullable MethodHandle fishNotes;
	private static boolean lookedForFish;

	/**
	 * The fish log Powers keeps for {@code player}, as pages for the journal's Bestiary tab: each {@code {String key,
	 * Component name, List<Component> lines, Long day}}, {@code day} above 0 for a kind caught. Empty without Powers.
	 */
	@SuppressWarnings("unchecked")
	public static java.util.List<Object[]> fishNotes(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForFish) {
			lookedForFish = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					fishNotes = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.fishing.FishLog"), "journalNotes",
						java.lang.invoke.MethodType.methodType(java.util.List.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					fishNotes = null;
				}
			}
		}
		if (fishNotes != null) {
			try {
				return (java.util.List<Object[]>)fishNotes.invoke(player);
			} catch (Throwable t) {
				// (no fish pages, then)
			}
		}
		return java.util.List.of();
	}

	// ---- (the Within) learning moves by seeing and stopping them: Powers' combat.Learning ------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle learnLanded, learnThrown;
	private static boolean lookedForLearning;

	private static void lookForLearning() {
		if (lookedForLearning) {
			return;
		}
		lookedForLearning = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
			Class<?> learning = Class.forName("com.jaymospowers.combat.Learning");
			learnLanded = lookup.findStatic(learning, "landed", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, LivingEntity.class,
				String.class));
			learnThrown = lookup.findStatic(learning, "thrown", java.lang.invoke.MethodType.methodType(void.class, LivingEntity.class, String.class,
				int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' move learning (older Powers?)", e);
			learnLanded = learnThrown = null;
		}
	}

	/** Whether Powers' move learning is here: then moves seen are counted there ({@code Watching}). */
	public static boolean learning() {
		lookForLearning();
		return learnLanded != null && learnThrown != null;
	}

	/** Powers' {@code Learning.landed}: {@code doer}'s move {@code key} landed (on {@code on}, if one), and everyone who saw it counts it. */
	public static void learnLanded(LivingEntity doer, @Nullable LivingEntity on, String key) {
		if (!learning()) {
			return;
		}
		try {
			learnLanded.invoke(doer, on, key);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Powers' Learning.landed failed: {}", e.toString());
		}
	}

	/** Powers' {@code Learning.thrown}: {@code by} starts the move {@code key}, due in {@code ticks}, so a block, parry or dodge of it counts. */
	public static void learnThrown(LivingEntity by, String key, int ticks) {
		if (!learning()) {
			return;
		}
		try {
			learnThrown.invoke(by, key, ticks);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Powers' Learning.thrown failed: {}", e.toString());
		}
	}

	/**
	 * Tells Powers' move learning who teaches the weapon forms ({@code Learning.FORM} keys) and the boxing styles
	 * ({@code Learning.BOX}), each with its test of who knows it already ({@code Learning.teacher}), and which weapons are of
	 * a school a player joined ({@code Learning.ownSchool}). Nothing without Powers.
	 */
	public static void learningTeachers(java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, String> teachForm,
		java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, String> knowsForm,
		java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, String> teachBox,
		java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, String> knowsBox,
		java.util.function.BiPredicate<Player, net.minecraft.world.item.ItemStack> ownSchool) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> learning = Class.forName("com.jaymospowers.combat.Learning");
			java.lang.reflect.Method teacher = learning.getMethod("teacher", String.class, java.util.function.BiPredicate.class,
				java.util.function.BiPredicate.class);
			teacher.invoke(null, "form:", teachForm, knowsForm);
			teacher.invoke(null, "box:", teachBox, knowsBox);
			learning.getField("ownSchool").set(null, ownSchool);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't hand Jaymo's Powers' move learning its teachers (older Powers?)", e);
		}
	}

	// ---- (Andy, 2026-12-16, pick m1) the swings offered after a weapon's own: Powers' BetterCombatClash.extraSwings ------------

	private static java.lang.invoke.@Nullable MethodHandle extraSwings;
	private static boolean lookedForExtraSwings;

	/**
	 * The swings Powers offers after {@code stack}'s own Better Combat attacks (Fiery's, the Hellish Quart cuts), in order:
	 * each its animation's id and its blow's share of the clip. Empty without Powers or for a weapon it gives none.
	 */
	@SuppressWarnings("unchecked")
	public static java.util.List<java.util.Map.Entry<String, Float>> extraSwings(net.minecraft.world.item.ItemStack stack) {
		if (!lookedForExtraSwings) {
			lookedForExtraSwings = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					extraSwings = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.compat.BetterCombatClash"),
						"extraSwings", java.lang.invoke.MethodType.methodType(java.util.List.class, net.minecraft.world.item.ItemStack.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' extra swings (older Powers?)", e);
				}
			}
		}
		if (extraSwings == null || stack.isEmpty()) {
			return java.util.List.of();
		}
		try {
			return (java.util.List<java.util.Map.Entry<String, Float>>) extraSwings.invoke(stack);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Powers' extra swings failed: {}", e.toString());
			extraSwings = null;
			return java.util.List.of();
		}
	}

	// ---- (Andy's claw picks, 2026-12-17) the claw arts drawn as Powers' claw rakes: BetterCombatClash.claw ----------------

	private static java.lang.invoke.@Nullable MethodHandle clawRake;
	private static boolean lookedForClawRake;

	/**
	 * Plays Powers' claw clip {@code rake} (its name after {@code fiery_claw_}) on {@code player}'s bare hand, the off hand's if
	 * {@code offHand}, its blow {@code impact} ticks in. False without Powers or Better Combat (then swing the arm instead).
	 */
	public static boolean clawRake(net.minecraft.server.level.ServerPlayer player, String rake, boolean offHand, int impact, double range) {
		if (!lookedForClawRake) {
			lookedForClawRake = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					clawRake = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.compat.BetterCombatClash"),
						"claw", java.lang.invoke.MethodType.methodType(boolean.class, net.minecraft.server.level.ServerPlayer.class, String.class,
							boolean.class, int.class, double.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no claw rakes", e);
				}
			}
		}
		if (clawRake == null) {
			return false;
		}
		try {
			return (boolean) clawRake.invokeExact(player, rake, offHand, impact, range);
		} catch (Throwable e) {
			clawRake = null;
			return false;
		}
	}

	// ---- weapon requirements (GearDemands): Powers' weapon kind, carry and grip ------------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle weaponKindOf, armedKindOf, gripTwoHanded;
	private static boolean lookedForWeaponKinds;

	private static void lookForWeaponKinds() {
		if (lookedForWeaponKinds) {
			return;
		}
		lookedForWeaponKinds = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		var lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			weaponKindOf = lookup.findStatic(Class.forName("com.jaymospowers.gear.WeaponKind"), "of",
				java.lang.invoke.MethodType.methodType(Class.forName("com.jaymospowers.gear.WeaponKind"), net.minecraft.world.item.ItemStack.class));
			// (2026-12-25: how a weapon is carried moved to gear.WeaponKind with the old fight's rip-out)
			Class<?> kinds = Class.forName("com.jaymospowers.gear.WeaponKind");
			armedKindOf = lookup.findStatic(kinds, "carry",
				java.lang.invoke.MethodType.methodType(Class.forName("com.jaymospowers.gear.WeaponKind$Carry"), net.minecraft.world.item.ItemStack.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' weapon kinds (older Powers?)", e);
		}
		try {
			gripTwoHanded = lookup.findStatic(Class.forName("com.jaymospowers.combat.Grip"), "twoHanded",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no grip switch (out with the old fight, 2026-12-25)", e);
		}
	}

	/** Powers' {@code WeaponKind.of(stack)} by name ("SWORD", "POLEARM"...), or null for no weapon it knows (or no Powers). Either side. */
	public static @Nullable String weaponKind(net.minecraft.world.item.ItemStack stack) {
		lookForWeaponKinds();
		if (weaponKindOf == null || stack.isEmpty()) {
			return null;
		}
		try {
			Object kind = weaponKindOf.invoke(stack);
			return kind instanceof Enum<?> e ? e.name() : null;
		} catch (Throwable e) {
			return null;
		}
	}

	/** Powers' {@code Armed.kind(stack)} by name ("ONE_HAND", "TWO_HAND", "POLE"), or null. Either side. */
	public static @Nullable String armedKind(net.minecraft.world.item.ItemStack stack) {
		lookForWeaponKinds();
		if (armedKindOf == null || stack.isEmpty()) {
			return null;
		}
		try {
			Object kind = armedKindOf.invoke(stack);
			return kind instanceof Enum<?> e ? e.name() : null;
		} catch (Throwable e) {
			return null;
		}
	}

	/**
	 * Powers' {@code Grip.twoHanded(body)}: whether {@code body} swings its weapon in both hands just now (a great weapon, a
	 * polearm, a one-hander so gripped). Without Powers: Kingdoms' own two-handed list.
	 */
	public static boolean gripTwoHanded(LivingEntity body) {
		lookForWeaponKinds();
		if (gripTwoHanded == null) {
			return Blows.twoHanded(body.getMainHandItem());
		}
		try {
			return (boolean)gripTwoHanded.invoke(body);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- a bath (Andy's Kingdom Come pick w2) ------------------------------------------------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle bathe;
	private static boolean lookedForBath;

	/** Powers' {@code core.wet.Bathing.bathe}: {@code player} washed of grime, blood and stench, worn pieces mended, feathers rested. */
	public static void bathe(net.minecraft.server.level.ServerPlayer player) {
		if (!lookedForBath) {
			lookedForBath = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					bathe = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wet.Bathing"), "bathe",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' bathing (older Powers?)", e);
				}
			}
		}
		if (bathe != null) {
			try {
				bathe.invoke(player);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("Powers' bathing failed: {}", e.toString());
			}
		}
	}

	// ---- the Solmeri's hard landing ({@link SolmeriFlight#slam}) ------------------------------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle slamImpact, slamPose;
	private static boolean lookedForSlam;
	/** Powers' {@code RunMoves.SAFETY_TAP}: a landing in a crouch. */
	private static final int CROUCHED = 4;

	/** {@code player} came down hard, {@code power} (0 to 1): the ground's cracks, dust and shake, and the crouch everyone sees. Nothing without Powers. */
	static void slammed(net.minecraft.server.level.ServerPlayer player, float power) {
		if (!lookedForSlam) {
			lookedForSlam = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					slamImpact = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.brawl.Spectacle"), "impact",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerLevel.class, net.minecraft.world.phys.Vec3.class, float.class));
					slamPose = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.freerun.moves.RunMoves"), "pose",
						java.lang.invoke.MethodType.methodType(void.class, net.minecraft.server.level.ServerPlayer.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' landings (older Powers?)", e);
				}
			}
		}
		try {
			if (slamImpact != null) {
				slamImpact.invoke(player.level(), player.position(), power);
			}
			if (slamPose != null) {
				slamPose.invoke(player, CROUCHED);
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Powers' landings failed: {}", e.toString());
		}
	}

	// ---- the shut eye ------------------------------------------------------------------------------------------------------

	private static java.lang.invoke.@Nullable MethodHandle mindClosed, mindRefused;
	private static boolean lookedForMinds;

	/** Powers' {@code MindWard.closed}: whether {@code who} wears the charm that keeps other minds out of theirs. False without Powers. */
	public static boolean mindClosed(LivingEntity who) {
		if (!(who instanceof net.minecraft.server.level.ServerPlayer)) {
			return false;
		}
		if (!lookedForMinds) {
			lookedForMinds = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> ward = Class.forName("com.jaymospowers.baubles.MindWard");
					var lookup = java.lang.invoke.MethodHandles.publicLookup();
					mindClosed = lookup.findStatic(ward, "closed", java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
					mindRefused = lookup.findStatic(ward, "refused", java.lang.invoke.MethodType.methodType(void.class,
						net.minecraft.server.level.ServerLevel.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' shut eye (older Powers?)", e);
				}
			}
		}
		if (mindClosed == null) {
			return false;
		}
		try {
			return (boolean)mindClosed.invoke(who);
		} catch (Throwable e) {
			return false;
		}
	}

	/** The glint and click of a mind found shut, at {@code who}'s brow (after {@link #mindClosed}). */
	public static void mindRefused(net.minecraft.server.level.ServerLevel level, LivingEntity who) {
		if (mindRefused != null) {
			try {
				mindRefused.invoke(level, who);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.debug("Powers' shut eye failed: {}", e.toString());
			}
		}
	}
}
