package com.jaymoskingdoms.monsters;

import com.jaymoskingdoms.night.undead.Awareness;
import com.jaymoskingdoms.fight.stealth.Hearing;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.Identities;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.fight.stealth.ScentTrails;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.blossomland.Unburied;
import com.jaymoskingdoms.creatures.Shadow;
import com.jaymoskingdoms.creatures.Troll;
import com.jaymoskingdoms.mixin.MobAccessor;
import com.jaymoskingdoms.mixin.eyes.PhantomAccessor;
import com.jaymoskingdoms.monsters.corpse.GraveGnawer;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's monster picks (2026-12-17, from the Assassin's Creed AI video: "monsters should all have unique ways"). Each kind
 * gets one strength and one weakness, so you can learn how to slip past it. People (guards, camp folk, outlaws, piglins)
 * keep the guards' suspicion ({@link GuardWatch}); this is everything else.
 * <ul>
 * <li><b>Zombies</b> (a1: zombies, husks, drowned, zombie villagers, risen players) keep their ears and nose but have bad
 * eyes: past {@link #ZOMBIE_EYES} blocks they make out only what moves, so standing still loses one that hasn't got you
 * ({@link #eyes}). Husks smell further in the heat ({@link #nose}); the drowned hear you through water ({@link #ears},
 * {@link #waterEars}).</li>
 * <li><b>Skeletons</b> (a2) have no ears to speak of: only loud things reach them ({@link #ears}: shots, blasts, a kill, a
 * call), and no footsteps ({@link #deafToSteps}). But they see far down a narrow cone ({@link #SKELETON_CONE}) and catch
 * movement fast; keep still in shadow and they pass you by.</li>
 * <li><b>Spiders</b> (a3) feel anyone walking on the ground or wall they touch, sneaking or not ({@link #feel}), and their
 * web carries it further; their eyes reach only {@link #SPIDER_EYES} blocks.</li>
 * <li><b>Creepers</b> (a4) follow your trail ({@link ScentTrails}) to find you ({@link TrailGoal}), then creep in only while
 * you look away, as before.</li>
 * <li><b>Endermen</b> (a5) feel being looked at from anywhere in sight, whatever the light ({@link #eyes}), but a hooded or
 * masked face doesn't anger them ({@link #faceHidden}, from {@code mixin.heritage.EndermanStareMixin}). An angered one
 * that loses you goes to where you looked from, then (Andy's note on a5: "they also teleport around you, searching until
 * they despawn") keeps teleporting round you, looking, until it finds you again or, after {@link #ENDER_SEARCH}, is gone.</li>
 * <li><b>Witches</b> (a6) sense magic: a spell, a power or a potion used within {@link #MAGIC_REACH} blocks draws them to
 * look, seen or not ({@link #magic}).</li>
 * <li><b>Phantoms</b> (a7) hunt from above, by open sky: under leaves or a roof they lose you, and lights at night draw them
 * ({@link #phantoms}).</li>
 * <li><b>Our own night things</b> (a8): shadows feel living warmth in the dark but won't cross light; grave-gnawers smell
 * the dead and blood from far off, and a body you carry draws them; trolls have keen noses and poor ears; the Unburied
 * goes where the dead lie thickest.</li>
 * <li><b>Piglins</b> (a9) count as people already, and look twice at anyone without gold on them ({@link #suspicion}).</li>
 * </ul>
 * Kept in memory, not saved: a reload forgets an enderman's search.
 */
public final class MonsterWays {
	// ---- tuning --------------------------------------------------------------------------------------------------------

	/** Past this many blocks a zombie sees only what moves. */
	static final double ZOMBIE_EYES = 6.0;
	/** A husk's nose in a biome at least this hot, and how much further it smells there. */
	static final float HOT = 1.5F;
	static final double HUSK_NOSE = 1.5;
	/** A drowned in water hears this much further, the water no wall to it. */
	static final double DROWNED_EARS = 1.5;
	/** A skeleton's narrow cone (cosine of half of 60 degrees), how much further it sees down it, how much less outside it. */
	static final double SKELETON_CONE = 0.866, SKELETON_FAR = 1.4, SKELETON_SIDE = 0.6;
	/** How much more it sees someone moving, and less someone keeping still. */
	static final double SKELETON_MOVING = 1.25, SKELETON_STILL = 0.7;
	/** The only noises that reach a skeleton: anything carrying this far, or an action (a kill) carrying this far. */
	static final double LOUD = 20.0, KILL_LOUD = 12.0;
	/** How far a spider's eyes reach. */
	static final double SPIDER_EYES = 8.0;
	/** How far (blocks) a spider feels through the ground or wall it touches, and through its web. */
	static final double FEEL = 10.0, WEB_FEEL = 16.0;
	/** The most blocks it follows the feeling through, and how often one spider may feel (ticks). */
	static final int FEEL_NODES = 320, FEEL_AGAIN = 40;
	/** How far a creeper looks for a trail (blocks), how fresh it must be (ticks), how near the step. */
	static final double TRAIL_FIND = 48.0, TRAIL_NEAR = 12.0;
	static final int TRAIL_FRESH = 1200, TRAIL_EVERY = 20, TRAIL_WALK = 100;
	/** Endermen: how long an angered one keeps searching (ticks), how often it teleports while it does, and where round you. */
	static final int ENDER_SEARCH = 20 * 60 * 4, HOP_MIN = 60, HOP_MAX = 140;
	static final double HOP_NEAR = 10.0, HOP_FAR = 24.0, ENDER_SEES = 24.0, ENDER_ROUND = 64.0;
	/** Witches: how far magic is felt, and how loud a lure it is. One a spot this often (ticks). */
	static final double MAGIC_REACH = 24.0, MAGIC_LOUD = 12.0;
	static final int MAGIC_EVERY = 20;
	/** Phantoms: how far a light draws them, the least block light that does, how high over it they circle, how often. */
	static final double LIGHT_DRAW = 48.0;
	static final int DRAWING_LIGHT = 11, CIRCLE_OVER = 18, DRAW_EVERY = 60, DRAW_SAMPLES = 16;
	/** Shadows: in light below this (block light) they feel your warmth, however dark. */
	static final double WARMTH = 1.0;
	/** Grave-gnawers: how much further they smell blood, and from how far a carried body draws them. */
	static final double GNAWER_NOSE = 2.0, CARRIED_SCENT = 48.0, CARRIED_LOUD = 10.0;
	/** Trolls: keen noses, poor ears. */
	static final double TROLL_NOSE = 1.5, TROLL_EARS = 0.5;
	/** The Unburied: how far it feels the dead, the size of a patch it weighs, how often it goes. */
	static final double DEAD_FELT = 64.0;
	static final int DEAD_PATCH = 8, DEAD_EVERY = 200;
	/** Piglins look this much harder at anyone without gold on them. */
	static final double GOLDLESS = 2.0;
	/** The most a nose multiplies (for the search box). */
	public static final double NOSE_MOST = Math.max(GNAWER_NOSE, Math.max(HUSK_NOSE, TROLL_NOSE));

	// ---- state ---------------------------------------------------------------------------------------------------------

	/** An angered enderman's search for the one who looked at it. */
	static final class Hunt {
		final UUID who;
		Vec3 from;
		long until, hopAt;
		boolean wentToSpot;

		Hunt(UUID who, Vec3 from, long now) {
			this.who = who;
			this.from = from;
			this.until = now + ENDER_SEARCH;
		}
	}

	private static final Map<Enderman, Hunt> HUNTS = new WeakHashMap<>();
	private static final Map<Spider, Long> FELT = new WeakHashMap<>();
	private static final Map<UUID, Vec3> WAS = new HashMap<>();
	private static final Map<ServerLevel, Map<Long, Long>> MAGIC = new WeakHashMap<>();
	private static final Set<Mob> GIVEN = Collections.newSetFromMap(new WeakHashMap<>());

	private MonsterWays() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Creeper creeper && GIVEN.add(creeper)) {
				((MobAccessor) creeper).jaymoskingdoms$goals().addGoal(4, new TrailGoal(creeper));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(MonsterWays::tick);
		// (a6) a potion drunk or thrown is magic too
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack held = player.getItemInHand(hand);
			if (level instanceof ServerLevel server && held.has(DataComponents.POTION_CONTENTS)) {
				magic(server, player.position(), player.getUUID());
			}
			return InteractionResult.PASS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HUNTS.clear();
			FELT.clear();
			WAS.clear();
			MAGIC.clear();
		});
	}

	// ---- eyes, ears and noses ------------------------------------------------------------------------------------------

	static boolean zombie(Mob mob) {
		return mob instanceof Zombie || mob.getType().builtInRegistryHolder().is(Awareness.AWARE);
	}

	/**
	 * {@code looker}'s own way of seeing {@code player} (moving or not), on top of everything {@link Senses#sight} worked out
	 * ({@code f}, a share of its follow range).
	 */
	public static double eyes(ServerPlayer player, Mob looker, double f, boolean moving) {
		double range = looker.getAttributes().hasAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE)
			? looker.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE) : 16.0;
		if (range <= 0.0) {
			return f;
		}
		if (zombie(looker)) {
			// (a1) bad eyes: past a few blocks, only what moves
			return moving ? f : Math.min(f, ZOMBIE_EYES / range);
		}
		if (looker instanceof AbstractSkeleton) {
			// (a2) far down a narrow cone, catching movement; little to the sides
			f *= Senses.dot(looker, player) >= SKELETON_CONE ? SKELETON_FAR : SKELETON_SIDE;
			return f * (moving ? SKELETON_MOVING : SKELETON_STILL);
		}
		if (looker instanceof Spider) {
			// (a3) short eyes
			return Math.min(f, SPIDER_EYES / range);
		}
		if (looker instanceof Enderman enderman && staring(player, enderman)) {
			// (a5) it feels being looked at from anywhere in sight, whatever the light
			return Math.max(f, 1.0);
		}
		if (looker instanceof Shadow && player.level().getBrightness(LightLayer.BLOCK, BlockPos.containing(player.getEyePosition())) < Shadow.LAMP_LIGHT) {
			// (a8) living warmth in the dark
			return Math.max(f, WARMTH);
		}
		return f;
	}

	/** (a2) Whether footsteps and the like don't reach {@code mob} at all (a skeleton). */
	public static boolean deafToSteps(Mob mob) {
		return mob instanceof AbstractSkeleton;
	}

	/** What share of a noise's reach {@code mob} hears ({@link Hearing}): 0 not at all, 1 as anyone. */
	public static double ears(Mob mob, Hearing.Kind kind, double reach) {
		if (mob instanceof AbstractSkeleton) {
			// (a2) only loud things: shots, blasts, strikes, calls, a kill, a bell
			return kind.urgent || reach >= LOUD || kind == Hearing.Kind.ACTION && reach >= KILL_LOUD ? 1.0 : 0.0;
		}
		if (mob instanceof Troll) {
			// (a8) poor ears
			return TROLL_EARS;
		}
		if (waterEars(mob)) {
			// (a1) the drowned hear through water
			return DROWNED_EARS;
		}
		return 1.0;
	}

	/** (a1) A drowned in the water: water and what's in it don't muffle a sound to it. */
	public static boolean waterEars(Mob mob) {
		return mob instanceof Drowned && mob.isInWater();
	}

	/** How much further than others {@code mob} smells (blood, and a dirty player: {@link Stench}). */
	public static double nose(Mob mob) {
		if (mob instanceof GraveGnawer) {
			return GNAWER_NOSE;
		}
		if (mob instanceof Troll) {
			return TROLL_NOSE;
		}
		if (mob instanceof Husk && mob.level().getBiome(mob.blockPosition()).value().getBaseTemperature() >= HOT) {
			return HUSK_NOSE;
		}
		return 1.0;
	}

	/** (a9) How much faster {@code mob} grows suspicious of {@code player}: a piglin of someone with no gold on. */
	public static double suspicion(Mob mob, @Nullable Player player) {
		return mob instanceof AbstractPiglin && player != null && !PiglinAi.isWearingSafeArmor(player) ? GOLDLESS : 1.0;
	}

	// ---- endermen ------------------------------------------------------------------------------------------------------

	/** (a5) A hood or a mask hides the face, so a stare doesn't anger an enderman. */
	public static boolean faceHidden(Player player) {
		return Identities.hoodKey(player) != null || Identities.maskKey(player) != null;
	}

	/** Whether {@code player} looks {@code enderman} in the face (the game's own test, without its reach). */
	static boolean staring(Player player, Enderman enderman) {
		if (faceHidden(player) || Heritage.is(player, Heritage.Kind.ENDBORN)) {
			return false;
		}
		Vec3 to = enderman.getEyePosition().subtract(player.getEyePosition());
		double d = to.length();
		if (d < 1.0E-4) {
			return true;
		}
		return player.getViewVector(1.0F).normalize().dot(to.scale(1.0 / d)) > 1.0 - 0.025 / d && player.hasLineOfSight(enderman);
	}

	/** (From {@code EndermanStareMixin}) {@code player} stares {@code enderman} in the face: it remembers where from. */
	public static void staredAt(Enderman enderman, Player player) {
		if (!(enderman.level() instanceof ServerLevel level)) {
			return;
		}
		Hunt h = HUNTS.get(enderman);
		if (h == null || !h.who.equals(player.getUUID())) {
			HUNTS.put(enderman, new Hunt(player.getUUID(), player.position(), level.getGameTime()));
		} else {
			h.from = player.position();
			h.until = level.getGameTime() + ENDER_SEARCH;
			h.wentToSpot = false;
		}
	}

	private static void endermen(ServerLevel level, long now) {
		for (Iterator<Map.Entry<Enderman, Hunt>> it = HUNTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Enderman, Hunt> e = it.next();
			Enderman man = e.getKey();
			Hunt h = e.getValue();
			if (man.level() != level) {
				continue;
			}
			if (!man.isAlive() || man.isRemoved()) {
				it.remove();
				continue;
			}
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(h.who);
			boolean here = player != null && player.level() == level && player.isAlive() && !player.isSpectator() && !player.isCreative();
			if (man.getTarget() != null) {
				// on them now: the search starts afresh once it loses them
				h.until = now + ENDER_SEARCH;
				if (here && man.getTarget() == player) {
					h.from = player.position();
				}
				h.wentToSpot = false;
				h.hopAt = now + HOP_MIN;
				continue;
			}
			if (here && man.distanceTo(player) <= ENDER_SEES && Senses.notices(man, player, ENDER_SEES)) {
				// found them again
				man.setTarget(player);
				continue;
			}
			if (now >= h.until) {
				it.remove();
				// the search is over: it goes back where it came from, unseen, unless it's kept or holds a block
				if (!man.isPersistenceRequired() && man.getCarriedBlock() == null && !(here && player.hasLineOfSight(man))) {
					level.playSound(null, man.getX(), man.getY(), man.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.8F, 1.0F);
					man.discard();
				}
				continue;
			}
			if (now < h.hopAt) {
				continue;
			}
			h.hopAt = now + HOP_MIN + man.getRandom().nextInt(HOP_MAX - HOP_MIN);
			Vec3 round;
			if (!h.wentToSpot) {
				// first, to where they looked from
				h.wentToSpot = true;
				round = h.from;
				hop(man, round, 0.0, 3.0);
			} else {
				// then round them (or round that spot, if they've gone far), looking
				round = here && player.distanceTo(man) <= ENDER_ROUND * 2.0 ? player.position() : h.from;
				hop(man, round, HOP_NEAR, HOP_FAR);
			}
			man.getLookControl().setLookAt(round.x, round.y + 1.0, round.z);
		}
	}

	/** Teleports {@code man} somewhere {@code near} to {@code far} blocks round {@code at}; a few tries. */
	private static void hop(Enderman man, Vec3 at, double near, double far) {
		for (int i = 0; i < 8; i++) {
			double a = man.getRandom().nextDouble() * Math.PI * 2.0;
			double r = near + man.getRandom().nextDouble() * (far - near);
			if (man.teleport(at.x + Math.cos(a) * r, at.y + man.getRandom().nextInt(7), at.z + Math.sin(a) * r)) {
				return;
			}
		}
	}

	// ---- witches -------------------------------------------------------------------------------------------------------

	/** (a6, from Powers' magic effects) Magic at {@code at}, nobody's in particular. */
	public static void magicAt(ServerLevel level, Vec3 at) {
		magic(level, at, null);
	}

	/**
	 * (a6) Magic was worked at {@code at} ({@code who}'s, if anyone's): a spell, a power or a potion. Every witch within
	 * {@link #MAGIC_REACH} blocks after no one goes to look, seen or not.
	 */
	public static void magic(ServerLevel level, Vec3 at, @Nullable UUID who) {
		long now = level.getGameTime();
		Map<Long, Long> seen = MAGIC.computeIfAbsent(level, l -> new HashMap<>());
		long cell = BlockPos.asLong(Mth.floor(at.x) >> 3, Mth.floor(at.y) >> 3, Mth.floor(at.z) >> 3);
		Long last = seen.get(cell);
		if (last != null && now - last < MAGIC_EVERY) {
			return;
		}
		if (seen.size() > 256) {
			seen.values().removeIf(t -> now - t >= MAGIC_EVERY);
		}
		seen.put(cell, now);
		for (Witch witch : level.getEntitiesOfClass(Witch.class, new AABB(at, at).inflate(MAGIC_REACH),
			w -> w.isAlive() && w.getTarget() == null && w.distanceToSqr(at) <= MAGIC_REACH * MAGIC_REACH)) {
			if (witch.distanceToSqr(at) > Senses.ARRIVED * Senses.ARRIVED) {
				Senses.lure(witch, at, who, MAGIC_LOUD);
			}
		}
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % 5 != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) {
				continue;
			}
			long now = level.getGameTime();
			phantoms(level, now, t % DRAW_EVERY == 0);
			shadows(level);
			if (t % 10 == 0) {
				endermen(level, now);
				spiders(level, now);
			}
			if (t % 40 == 0) {
				carried(level);
			}
			if (t % DEAD_EVERY == 0) {
				unburied(level);
			}
		}
	}

	// ---- phantoms ------------------------------------------------------------------------------------------------------

	/** (a7) Whether {@code player} is under leaves or a roof, out of a phantom's sight. */
	static boolean underCover(Player player) {
		return player.level().getHeight(Heightmap.Types.MOTION_BLOCKING, player.getBlockX(), player.getBlockZ()) > player.getEyeY();
	}

	private static void phantoms(ServerLevel level, long now, boolean draw) {
		Set<Phantom> done = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			for (Phantom phantom : level.getEntitiesOfClass(Phantom.class, player.getBoundingBox().inflate(64.0), p -> p.isAlive() && !p.isNoAi())) {
				if (!done.add(phantom)) {
					continue;
				}
				if (phantom.getTarget() instanceof Player hunted && underCover(hunted)) {
					// under the trees or a roof: lost
					phantom.setTarget(null);
				}
				if (draw && phantom.getTarget() == null && Vampires.night(level.getServer().overworld().getOverworldClockTime())) {
					drawn(level, phantom);
				}
			}
		}
	}

	/** A light at night draws a phantom that's after no one: it circles over the brightest it finds near it. */
	private static void drawn(ServerLevel level, Phantom phantom) {
		BlockPos best = null;
		int bestLight = DRAWING_LIGHT - 1;
		for (int i = 0; i < DRAW_SAMPLES; i++) {
			int x = Mth.floor(phantom.getX() + (phantom.getRandom().nextDouble() * 2.0 - 1.0) * LIGHT_DRAW);
			int z = Mth.floor(phantom.getZ() + (phantom.getRandom().nextDouble() * 2.0 - 1.0) * LIGHT_DRAW);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
			int light = level.getBrightness(LightLayer.BLOCK, top);
			if (light > bestLight) {
				bestLight = light;
				best = top;
			}
		}
		if (best != null) {
			((PhantomAccessor) phantom).jaymoskingdoms$anchor(best.above(CIRCLE_OVER));
		}
	}

	// ---- shadows -------------------------------------------------------------------------------------------------------

	/** (a8) A shadow won't cross light: one whose path runs into it stops at its edge. */
	private static void shadows(ServerLevel level) {
		Set<Shadow> done = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			for (Shadow shadow : level.getEntitiesOfClass(Shadow.class, player.getBoundingBox().inflate(32.0), Entity::isAlive)) {
				if (!done.add(shadow)) {
					continue;
				}
				Path path = shadow.getNavigation().getPath();
				if (path == null || path.isDone()) {
					continue;
				}
				for (int i = path.getNextNodeIndex(); i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 3); i++) {
					if (lit(level, path.getNodePos(i))) {
						shadow.getNavigation().stop();
						break;
					}
				}
			}
		}
	}

	/** A spot a shadow won't go: a lamp's light there (the light that unmakes it). */
	public static boolean lit(ServerLevel level, BlockPos at) {
		return level.getBrightness(LightLayer.BLOCK, at) >= Shadow.LAMP_LIGHT || level.getBrightness(LightLayer.BLOCK, at.above()) >= Shadow.LAMP_LIGHT;
	}

	/** The brightest light {@code player} holds (0 to 15). */
	public static int held(ServerPlayer player) {
		return Awareness.heldLight(player);
	}

	// ---- spiders -------------------------------------------------------------------------------------------------------

	private static void spiders(ServerLevel level, long now) {
		for (ServerPlayer player : level.players()) {
			Vec3 was = WAS.put(player.getUUID(), player.position());
			if (was == null || player.isCreative() || player.isSpectator() || !player.isAlive()
				|| was.subtract(player.position()).horizontalDistanceSqr() < 0.04) {
				continue;
			}
			boolean webbed = level.getBlockState(player.blockPosition()).is(Blocks.COBWEB);
			if (!player.onGround() && !webbed && !player.onClimbable()) {
				continue;
			}
			for (Spider spider : level.getEntitiesOfClass(Spider.class, player.getBoundingBox().inflate(webbed ? WEB_FEEL : FEEL + 1.0),
				s -> s.isAlive() && s.getTarget() == null && !s.isNoAi())) {
				Long last = FELT.get(spider);
				if (last != null && now - last < FEEL_AGAIN) {
					continue;
				}
				if (webbed && spider.distanceTo(player) <= WEB_FEEL || feel(level, spider, player)) {
					FELT.put(spider, now);
					com.jaymoskingdoms.wild.SpiderMinds.heard(spider, player.position());
				}
			}
		}
		WAS.keySet().retainAll(level.getServer().getPlayerList().getPlayers().stream().map(Entity::getUUID).toList());
	}

	/**
	 * (a3) Whether {@code spider} feels {@code player} walking: the ground or wall they're on runs unbroken, within
	 * {@link #FEEL} blocks of the spider, to a block the spider touches (the one under it, the wall it clings to).
	 */
	static boolean feel(ServerLevel level, Spider spider, Player player) {
		if (spider.distanceTo(player) > FEEL) {
			return false;
		}
		Set<BlockPos> touched = new HashSet<>();
		touched.add(spider.getOnPos());
		BlockPos at = spider.blockPosition();
		if (spider.isClimbing()) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (solid(level, at.relative(d))) {
					touched.add(at.relative(d));
				}
			}
		}
		if (level.getBlockState(at).is(Blocks.COBWEB)) {
			touched.add(at);
		}
		BlockPos start = player.getOnPos();
		if (!solid(level, start)) {
			return false;
		}
		Vec3 centre = spider.position();
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		open.add(start);
		seen.add(start);
		while (!open.isEmpty() && seen.size() < FEEL_NODES) {
			BlockPos p = open.poll();
			if (touched.contains(p)) {
				return true;
			}
			for (Direction d : Direction.values()) {
				BlockPos n = p.relative(d);
				if (seen.contains(n) || n.distToCenterSqr(centre) > FEEL * FEEL || !solid(level, n)) {
					continue;
				}
				seen.add(n);
				open.add(n);
			}
		}
		return false;
	}

	/** Something a spider could feel through: solid, or web. */
	private static boolean solid(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.is(Blocks.COBWEB) || !state.getCollisionShape(level, pos).isEmpty();
	}

	// ---- grave-gnawers and the Unburied --------------------------------------------------------------------------------

	/** (a8) A body carried in the arms draws the grave-gnawers that smell it. */
	private static void carried(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || KitchenCompat.carriedBy(player) == null) {
				continue;
			}
			for (GraveGnawer gnawer : level.getEntitiesOfClass(GraveGnawer.class, player.getBoundingBox().inflate(CARRIED_SCENT),
				g -> g.isAlive() && g.getTarget() == null && g.distanceTo(player) <= CARRIED_SCENT)) {
				Senses.lure(gnawer, player.position(), player.getUUID(), CARRIED_LOUD);
			}
		}
	}

	/** (a8) The Unburied, after no one, goes where the dead lie thickest near it. */
	private static void unburied(ServerLevel level) {
		if (!KitchenCompat.corpsesExist()) {
			return;
		}
		Set<Unburied> done = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			for (Unburied u : level.getEntitiesOfClass(Unburied.class, player.getBoundingBox().inflate(96.0), Entity::isAlive)) {
				if (!done.add(u) || u.getTarget() != null || u.isNoAi()) {
					continue;
				}
				Map<Long, int[]> patches = new HashMap<>();
				Map<Long, Vec3> where = new HashMap<>();
				for (Entity body : level.getEntities((Entity) null, u.getBoundingBox().inflate(DEAD_FELT), KitchenCompat::isCorpse)) {
					long key = BlockPos.asLong(Mth.floor(body.getX()) / DEAD_PATCH, 0, Mth.floor(body.getZ()) / DEAD_PATCH);
					patches.computeIfAbsent(key, k -> new int[1])[0]++;
					where.putIfAbsent(key, body.position());
				}
				Vec3 best = null;
				int most = 1;
				for (Map.Entry<Long, int[]> p : patches.entrySet()) {
					if (p.getValue()[0] > most) {
						most = p.getValue()[0];
						best = where.get(p.getKey());
					}
				}
				if (best != null && u.position().distanceToSqr(best) > DEAD_PATCH * DEAD_PATCH) {
					u.getNavigation().moveTo(best.x, best.y, best.z, 0.8);
				}
			}
		}
	}

	// ---- creepers ------------------------------------------------------------------------------------------------------

	/** (a4) A creeper after no one picks up a player's fresh trail near it and follows it, step by fresher step. */
	static final class TrailGoal extends Goal {
		final Creeper creeper;
		@Nullable Vec3 step;
		int walked;

		TrailGoal(Creeper creeper) {
			this.creeper = creeper;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if ((this.creeper.tickCount + this.creeper.getId()) % TRAIL_EVERY != 0 || this.creeper.getTarget() != null
				|| !(this.creeper.level() instanceof ServerLevel level)) {
				return false;
			}
			Senses.Track track = Senses.track(this.creeper);
			if (track != null && track.searching) {
				return false;
			}
			Vec3 best = null;
			double bestD = TRAIL_FIND * TRAIL_FIND;
			for (ServerPlayer player : level.players()) {
				double d = player.distanceToSqr(this.creeper);
				if (d >= bestD || player.isCreative() || player.isSpectator() || !player.isAlive()) {
					continue;
				}
				Vec3 s = ScentTrails.freshest(player.getUUID(), level, this.creeper.position(), TRAIL_NEAR, TRAIL_FRESH);
				if (s != null && s.distanceToSqr(this.creeper.position()) > 4.0) {
					best = s;
					bestD = d;
				}
			}
			this.step = best;
			return best != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.creeper.getTarget() == null && !this.creeper.getNavigation().isDone() && this.walked < TRAIL_WALK;
		}

		@Override
		public void start() {
			this.walked = 0;
			if (this.step != null) {
				this.creeper.getNavigation().moveTo(this.step.x, this.step.y, this.step.z, 1.0);
			}
		}

		@Override
		public void tick() {
			this.walked++;
		}

		@Override
		public void stop() {
			this.step = null;
		}
	}
}
