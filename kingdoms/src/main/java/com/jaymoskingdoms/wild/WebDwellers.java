package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.mixin.MobAccessor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Spiders live where the webs are (Andy, 2026-12-14: "spiders should actually live in cobwebbed areas like this, as they
 * are small enough now", of a dark, cobwebbed storeroom). Now that every spider is small ({@link SpiderMinds}), a
 * webbed room, a mineshaft or a ruin's cellar is a spider's home:
 * <ul>
 * <li><b>They come to the webs</b>: now and then, round each player, a dark spot with cobwebs in it (at least
 * {@link #MIN_WEBS} in one 16-block cube, so a single stray web doesn't count) brings out a spider in one of its webs,
 * out of every player's sight and at least {@link #MIN_PLAYER} blocks off, as the game's own spawning would. It follows
 * the game's spawn rules: dark enough for a monster, not on peaceful, not with mob spawning off, and no more than
 * {@link #WEB_CAP} spiders at one web nest or {@link #AROUND_CAP} round the player. They come as ordinary spiders
 * and leave as ordinary spiders do once no one is near; come back and the webs are lived in again.</li>
 * <li><b>They stay at the webs</b>: an idle spider with cobwebs near by goes to one, climbs into it and clings there,
 * still, for a while, then wanders off and comes back. A spider is never caught in a web (the game's own rule), so the
 * web holds it up instead. In the dark it drops on whoever comes within {@link #AMBUSH_RANGE}; in daylight it keeps
 * the game's spider temper (ruling, 2026-11-24) and only fights back.</li>
 * </ul>
 * Cheap by design: the webs are found through each chunk section's palette (a section with no cobweb in its palette is
 * passed over without reading a block), one section is read through a pass, a pass comes every {@link #EVERY} ticks,
 * and a spider looks for a web only now and then while it has nothing to do.
 */
public final class WebDwellers {
	// ---- spawning ----
	/** How often (ticks) the webs round each player are looked at. */
	static final int EVERY = 200;
	/** The chance a pass with webs near by brings a spider. */
	static final float SPAWN_CHANCE = 0.5F;
	/** How far round the player (chunks) webs are looked for, and how far up and down (blocks). */
	static final int CHUNK_RADIUS = 2, HEIGHT = 24;
	/** A section needs at least this many cobwebs to be a spiders' place. */
	static final int MIN_WEBS = 2;
	/** No closer to any player than this (blocks); players this close are checked for sight of the spot. */
	static final double MIN_PLAYER = 10.0, SIGHT_RANGE = 32.0;
	/** At most this many spiders at one nest (within NEST_RANGE of the web), and round the player (within AROUND_RANGE). */
	static final int WEB_CAP = 2, AROUND_CAP = 6;
	static final double NEST_RANGE = 8.0, AROUND_RANGE = 48.0;

	// ---- dwelling ----
	/** Chance a goal check (while idle) that a spider goes looking for a web; how far it looks sideways and up and down. */
	static final float SEEK_CHANCE = 1.0F / 100.0F;
	static final int SEEK_RADIUS = 8, SEEK_HEIGHT = 4;
	/** A web this many blocks over the floor can still be reached by climbing straight up into it. */
	static final int CLIMB_UP = 4;
	/** It gives up getting there after this long (ticks). */
	static final int TRAVEL_TICKS = 300;
	/** It clings in its web this long (plus up to as much again), then won't seek one again for REST_TICKS. */
	static final int LURK_TICKS = 1200, REST_TICKS = 400;
	/** It drops on a player this close, in the dark (the game's own spider light rule). */
	static final double AMBUSH_RANGE = 5.0;
	static final float DARK = 0.5F;
	/** How fast it climbs from the floor up into a web over it (blocks a tick). */
	static final double CLIMB_SPEED = 0.2;

	/** Spiders already given the goal (goals aren't saved; a reload gives it again to the new spider). */
	private static final Set<Spider> GIVEN = Collections.newSetFromMap(new WeakHashMap<>());

	private WebDwellers() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Spider spider && GIVEN.add(spider)) {
				// beside the bite (4) and the other idle plans: only one of them runs at a time
				((MobAccessor) spider).jaymoskingdoms$goals().addGoal(4, new DwellGoal(spider));
			}
		});
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % EVERY != 0L || level.getDifficulty() == Difficulty.PEACEFUL
				|| !level.getGameRules().get(GameRules.SPAWN_MOBS)) {
				return;
			}
			for (ServerPlayer player : List.copyOf(level.players())) {
				if (!player.isSpectator() && level.getRandom().nextFloat() < SPAWN_CHANCE) {
					bring(level, player);
				}
			}
		});
	}

	/** A spider comes out in one of the webs round {@code player}, if there's a dark, unseen web nest with room. */
	private static void bring(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		BlockPos centre = player.blockPosition();
		if (level.getEntitiesOfClass(Spider.class, new AABB(centre).inflate(AROUND_RANGE), Spider::isAlive).size() >= AROUND_CAP) {
			return;
		}
		List<LevelChunkSection> sections = new ArrayList<>();
		List<BlockPos> origins = new ArrayList<>();
		int minY = Math.max(level.getMinY(), centre.getY() - HEIGHT), maxY = Math.min(level.getMaxY(), centre.getY() + HEIGHT);
		for (int cx = (centre.getX() >> 4) - CHUNK_RADIUS; cx <= (centre.getX() >> 4) + CHUNK_RADIUS; cx++) {
			for (int cz = (centre.getZ() >> 4) - CHUNK_RADIUS; cz <= (centre.getZ() >> 4) + CHUNK_RADIUS; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
					int index = chunk.getSectionIndexFromSectionY(sy);
					if (index < 0 || index >= chunk.getSectionsCount()) {
						continue;
					}
					LevelChunkSection section = chunk.getSection(index);
					if (!section.hasOnlyAir() && section.maybeHas(WebDwellers::web)) {
						sections.add(section);
						origins.add(new BlockPos(cx << 4, sy << 4, cz << 4));
					}
				}
			}
		}
		if (sections.isEmpty()) {
			return;
		}
		// one section read through a pass
		int pick = random.nextInt(sections.size());
		List<BlockPos> webs = webs(sections.get(pick), origins.get(pick));
		if (webs.size() < MIN_WEBS) {
			return;
		}
		BlockPos at = webs.get(random.nextInt(webs.size()));
		if (!level.isLoaded(at) || !Monster.isDarkEnoughToSpawn(level, at, random) || near(level, at)
			|| level.getEntitiesOfClass(Spider.class, new AABB(at).inflate(NEST_RANGE), Spider::isAlive).size() >= WEB_CAP) {
			return;
		}
		Spider spider = EntityTypes.SPIDER.create(level, EntitySpawnReason.NATURAL);
		if (spider == null) {
			return;
		}
		spider.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		// its small size first, so the room it needs is a small spider's (it's set again, by kind, as it loads)
		SpiderMinds.size(spider);
		spider.refreshDimensions();
		if (!level.noCollision(spider)) {
			return;
		}
		spider.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.NATURAL, null);
		level.addFreshEntityWithPassengers(spider);
	}

	/** Every cobweb in one section (its corner at {@code origin}). */
	private static List<BlockPos> webs(LevelChunkSection section, BlockPos origin) {
		List<BlockPos> webs = new ArrayList<>();
		for (int x = 0; x < 16; x++) {
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					if (web(section.getBlockState(x, y, z))) {
						webs.add(origin.offset(x, y, z));
					}
				}
			}
		}
		return webs;
	}

	static boolean web(BlockState state) {
		return state.is(Blocks.COBWEB);
	}

	/** Whether a player is too close to {@code at}, or near enough to see it. */
	private static boolean near(ServerLevel level, BlockPos at) {
		Vec3 spot = Vec3.atCenterOf(at);
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			double d = player.position().distanceTo(spot);
			if (d < MIN_PLAYER) {
				return true;
			}
			if (d < SIGHT_RANGE && level.clip(new ClipContext(player.getEyePosition(), spot, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
				player)).getType() == HitResult.Type.MISS) {
				return true;
			}
		}
		return false;
	}

	/** The nearest cobweb within reach of {@code from}, read only from sections whose palette holds one; null if none. */
	static @Nullable BlockPos nearestWeb(Level level, BlockPos from, int radius, int height) {
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		int minY = Math.max(level.getMinY(), from.getY() - height), maxY = Math.min(level.getMaxY(), from.getY() + height);
		for (int cx = (from.getX() - radius) >> 4; cx <= (from.getX() + radius) >> 4; cx++) {
			for (int cz = (from.getZ() - radius) >> 4; cz <= (from.getZ() + radius) >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
					int index = chunk.getSectionIndexFromSectionY(sy);
					if (index < 0 || index >= chunk.getSectionsCount()) {
						continue;
					}
					LevelChunkSection section = chunk.getSection(index);
					if (section.hasOnlyAir() || !section.maybeHas(WebDwellers::web)) {
						continue;
					}
					// only the part of this section inside the box
					int x0 = Math.max(from.getX() - radius, cx << 4), x1 = Math.min(from.getX() + radius, (cx << 4) + 15);
					int y0 = Math.max(minY, sy << 4), y1 = Math.min(maxY, (sy << 4) + 15);
					int z0 = Math.max(from.getZ() - radius, cz << 4), z1 = Math.min(from.getZ() + radius, (cz << 4) + 15);
					for (int x = x0; x <= x1; x++) {
						for (int y = y0; y <= y1; y++) {
							for (int z = z0; z <= z1; z++) {
								if (web(section.getBlockState(x & 15, y & 15, z & 15))) {
									double d = from.distSqr(new BlockPos(x, y, z));
									if (d < bestDistance) {
										bestDistance = d;
										best = new BlockPos(x, y, z);
									}
								}
							}
						}
					}
				}
			}
		}
		return best;
	}

	/** An idle spider goes to a web near by, clings in it, and waits there. */
	private static final class DwellGoal extends Goal {
		private final Spider spider;
		/** The web it lives in, and the floor under it it walks to first when it can't walk into the web itself. */
		private @Nullable BlockPos web;
		private @Nullable BlockPos floor;
		private int ticks, lurkFor;
		private boolean lurking;
		/** Game time it may seek a web again. */
		private long restUntil;

		DwellGoal(Spider spider) {
			this.spider = spider;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP));
		}

		private boolean idle() {
			return this.spider.getTarget() == null && !this.spider.isVehicle() && !this.spider.isPassenger() && !this.spider.isInWater();
		}

		private boolean inWeb() {
			return web(this.spider.level().getBlockState(this.spider.blockPosition()));
		}

		@Override
		public boolean canUse() {
			if (!this.idle() || this.spider.level().getGameTime() < this.restUntil) {
				return false;
			}
			if (this.inWeb()) {
				// already in one (it came out in it, or walked in): it stays
				this.web = this.spider.blockPosition();
				this.floor = null;
				return true;
			}
			return this.spider.getRandom().nextFloat() < SEEK_CHANCE && this.find();
		}

		@Override
		public boolean canContinueToUse() {
			BlockPos web = this.web;
			if (!this.idle() || web == null || !web(this.spider.level().getBlockState(web))) {
				// prey, or the web was cut down
				return false;
			}
			return this.lurking ? this.ticks < this.lurkFor && this.inWeb() : this.ticks < TRAVEL_TICKS;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			this.ticks = 0;
			this.lurking = this.inWeb();
			this.lurkFor = LURK_TICKS + this.spider.getRandom().nextInt(LURK_TICKS + 1);
			this.walk();
		}

		@Override
		public void stop() {
			if (this.lurking) {
				this.restUntil = this.spider.level().getGameTime() + REST_TICKS;
			}
			this.web = null;
			this.floor = null;
			this.lurking = false;
		}

		private void walk() {
			BlockPos to = this.floor != null ? this.floor : this.web;
			if (!this.lurking && to != null) {
				this.spider.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0);
			}
		}

		@Override
		public void tick() {
			this.ticks++;
			BlockPos web = this.web;
			if (web == null) {
				return;
			}
			if (this.lurking) {
				this.spider.getNavigation().stop();
				// the web holds it up: a spider isn't caught in webs, so without this it would drop through
				Vec3 v = this.spider.getDeltaMovement();
				if (v.y < 0.0) {
					this.spider.setDeltaMovement(v.x * 0.5, 0.0, v.z * 0.5);
				}
				if (this.ticks % 5 == 0) {
					this.ambush();
				}
				return;
			}
			if (this.spider.blockPosition().equals(web)) {
				this.lurking = true;
				this.ticks = 0;
				return;
			}
			Vec3 to = Vec3.atBottomCenterOf(web).subtract(this.spider.position());
			if (this.floor != null && to.horizontalDistance() < 1.0 && to.y > 0.0) {
				// under it: straight up the wall or the air into the web
				this.spider.getNavigation().stop();
				this.spider.setDeltaMovement(to.x * 0.2, CLIMB_SPEED, to.z * 0.2);
			} else if (this.spider.getNavigation().isDone() && this.ticks % 20 == 0) {
				this.walk();
			}
		}

		/** In the dark, whoever comes close gets dropped on. */
		private void ambush() {
			if (this.spider.getLightLevelDependentMagicValue() >= DARK) {
				return;
			}
			Player prey = this.spider.level().getNearestPlayer(this.spider, AMBUSH_RANGE);
			if (prey != null && !prey.isCreative() && !prey.isSpectator() && !prey.isInvisible() && this.spider.hasLineOfSight(prey)) {
				this.spider.setTarget(prey);
			}
		}

		/** The nearest web it can get into: walked to, or climbed up into from the floor under it. */
		private boolean find() {
			Level level = this.spider.level();
			BlockPos web = nearestWeb(level, this.spider.blockPosition(), SEEK_RADIUS, SEEK_HEIGHT);
			if (web == null) {
				return false;
			}
			if (this.spider.getNavigation().createPath(web, 0) != null) {
				this.web = web;
				this.floor = null;
				return true;
			}
			// up out of reach: the floor under it, if the web isn't too high over it
			BlockPos.MutableBlockPos at = web.mutable();
			for (int down = 1; down <= CLIMB_UP; down++) {
				at.move(Direction.DOWN);
				BlockState state = level.getBlockState(at);
				if (!state.getCollisionShape(level, at).isEmpty()) {
					BlockPos floor = at.above();
					if (floor.equals(web) || this.spider.getNavigation().createPath(floor, 0) == null) {
						return false;
					}
					this.web = web;
					this.floor = floor;
					return true;
				}
			}
			return false;
		}
	}
}
