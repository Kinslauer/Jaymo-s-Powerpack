package com.jaymospowers.power.cryo;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Training;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * <b>Stillwinter</b>, Cryokinesis' god-tier ultimate (Andy's pick, 2026-12-27, after God Wand's Ice Domain): for a Frostborn at the last
 * rank ({@link GodTier}). A dome of ice {@link #RADIUS} blocks out closes over where they stand, and in it everything stops: foes,
 * arrows in the air, the very snow. They walk about in it for twelve seconds ({@link #SHATTER}), with all their other moves, and C
 * looses the <b>Long Cut</b>, a flat stroke of cold out to {@link #CUT_REACH} blocks ({@link #CUTS} of them). Then it all breaks, and
 * whatever was held breaks with it.
 * <ul>
 * <li>Foes are held in memory only (as a Stasis Field's are, through {@code ChronoHooks}), so nothing is written to them. A shot in the
 * air is parked, and falls when it ends. The Dragon, the Wither and a boss that shrugs it off are hurt by it and not held.</li>
 * <li>Another player who can be hurt isn't held, only slowed to a crawl: twelve seconds of nothing to do is no fight.</li>
 * <li>Friends, the caster's beasts and peaceful folk go on as they were ({@link GodTier#spared}).</li>
 * <li>The cold stays on the land: snow lies and water freezes as the dome goes out, only where mobs may grief and never by a
 * settlement.</li>
 * </ul>
 * All of it together does 120 to a foe in the middle: three cuts and the breaking.
 *
 * <p>Cost: one record a caster, synced as it opens and at each cut; foes and shots looked for every fourth tick; at most
 * {@link #COLUMNS} columns of ground a tick while the frost goes out. The dome, the hanging snow and the ice above are drawn by each
 * client alone ({@code CryoStillwinterRenderer}). The code is our own; the idea of time held under a dome is God Wand's.
 */
public final class CryoStillwinter {
	// ---- tuning ----
	public static final double RADIUS = 48.0;
	/** Ticks: the dome is whole, it breaks, and the last of it is gone. */
	public static final int SPREAD = 30, SHATTER = SPREAD + 240, END = SHATTER + 30;
	static final int LOOK_EVERY = 4;
	/** The Long Cut: how many, the wait between, how far, how wide either side (cosine), how far over and under the caster's feet, and what it does. */
	static final int CUTS = 3, CUT_WAIT = 30;
	public static final double CUT_REACH = 40.0, CUT_HALF = Math.toRadians(60.0);
	static final double CUT_BELOW = 3.0, CUT_ABOVE = 6.0;
	static final float CUT_DAMAGE = 20.0F;
	/** The breaking: what it does in the middle (half that at the edge). */
	static final float SHATTER_DAMAGE = 60.0F;
	/** Foes that break with a burst of ice of their own, at most. */
	static final int SHOWN_BREAKING = 24;
	static final int COLUMNS = 160;
	static final int FILM_TICKS = 50;
	/** The caster this far outside it: it ends. */
	static final double LEASH = 20.0;
	public static final int ICE = 0xBFE9FF, DEEP = 0x5FB4E8;

	/** One standing: since when, where, the seed clients lay its ice out by, and the last cut (the tick since the start, or -1) and which way (radians). */
	public record Still(long start, Vec3 at, int seed, int cut, float way) {
		static final StreamCodec<ByteBuf, Still> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Still::start,
			Vec3.STREAM_CODEC, Still::at,
			ByteBufCodecs.INT, Still::seed,
			ByteBufCodecs.INT, Still::cut,
			ByteBufCodecs.FLOAT, Still::way,
			Still::new);
	}

	public static final AttachmentType<Still> STILL = AttachmentRegistry.create(JaymosPowers.id("cryo_stillwinter"),
		builder -> builder.syncWith(Still.STREAM_CODEC, AttachmentSyncPredicate.all()));

	static final GodTier.Move MOVE = GodTier.register(new GodTier.Move("stillwinter", "power.jaymospowers.cryo.stillwinter.name",
		player -> CryoPower.frostBorn(player) && Mastery.rank(player) >= Training.RANKS, CryoStillwinter::busy, DEEP, 0.0, 8.0, CryoStillwinter::open));

	/** A shot parked in the air: where, and whether it had no weight before. */
	private record Parked(Vec3 at, boolean weightless) {
	}

	/** The server's side of one. */
	private static final class Live {
		final Set<LivingEntity> held = Collections.newSetFromMap(new IdentityHashMap<>());
		final Set<LivingEntity> free = Collections.newSetFromMap(new IdentityHashMap<>());
		final Map<Projectile, Parked> parked = new IdentityHashMap<>();
		final Map<UUID, Float> taken = new HashMap<>();
		final Map<Long, Boolean> settled = new HashMap<>();
		int cuts, column;
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();
	/** Every column within the dome, nearest first; made the first time one opens. */
	private static List<int[]> columns = List.of();

	private CryoStillwinter() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LIVE.values().forEach(CryoStillwinter::letGo);
			LIVE.clear();
		});
	}

	public static boolean busy(Player player) {
		return player.hasAttached(STILL);
	}

	/** Whether {@code entity} is held still by one ({@code ChronoHooks}, whose mixin stops its mind and its body). Server side. */
	public static boolean held(Entity entity) {
		if (LIVE.isEmpty() || !(entity instanceof LivingEntity)) {
			return false;
		}
		for (Live live : LIVE.values()) {
			if (live.held.contains(entity)) {
				return true;
			}
		}
		return false;
	}

	/** Sneak + C held brings it (a tap is still the Blizzard); C while it stands is the Long Cut. */
	static boolean key(ServerPlayer player, boolean down) {
		if (busy(player)) {
			if (down) {
				cut(player);
			}
			return true;
		}
		return GodTier.key(player, down, MOVE, () -> CryoBlizzard.start(player));
	}

	private static void open(ServerPlayer player, Vec3 at, boolean first) {
		ServerLevel level = player.level();
		player.setAttached(STILL, new Still(level.getGameTime(), at, player.getRandom().nextInt(), -1, 0.0F));
		LIVE.put(player.getUUID(), new Live());
		CryoBlizzard.end(player, true);
		if (first) {
			UltimateFilm.play(player, UltimateFilm.CRANE, FILM_TICKS, RADIUS);
		}
		MagicFx.sigil(level, at.add(0.0, 0.05, 0.0), 6.0F, ICE, SPREAD * 2);
		MagicFx.ring(level, at.add(0.0, 0.2, 0.0), null, (float)RADIUS, ICE, SPREAD);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 3.0F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 5.0F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 3.0F, 0.6F);
		Shakes.around(level, at, RADIUS * 1.5, 3.0F);
	}

	/** Every tick for the caster. */
	static void tick(ServerPlayer player) {
		GodTier.tick(player, MOVE);
		Still still = player.getAttached(STILL);
		if (still == null) {
			return;
		}
		ServerLevel level = player.level();
		Live live = LIVE.get(player.getUUID());
		int t = (int)(level.getGameTime() - still.start());
		if (live == null || t < 0 || t >= END || !player.isAlive()) {
			lost(player);
			return;
		}
		if (t >= SHATTER) {
			if (t == SHATTER) {
				shatter(player, level, still, live);
			}
			return;
		}
		if (player.position().distanceToSqr(still.at()) > (RADIUS + LEASH) * (RADIUS + LEASH)) {
			// walked out of it: it breaks now, on every client too
			player.setAttached(STILL, new Still(level.getGameTime() - SHATTER, still.at(), still.seed(), -1, 0.0F));
			shatter(player, level, still, live);
			return;
		}
		double reach = RADIUS * Math.min(1.0, t / (double)SPREAD);
		if (t % LOOK_EVERY == 0) {
			hold(player, level, still.at(), reach, live);
		}
		live.held.removeIf(foe -> foe.isRemoved() || !foe.isAlive());
		for (LivingEntity foe : live.held) {
			if (foe instanceof Creeper creeper && creeper.getSwellDir() > 0) {
				creeper.setSwellDir(-1);
			}
		}
		live.parked.keySet().removeIf(Entity::isRemoved);
		live.parked.forEach((shot, was) -> {
			shot.setPos(was.at());
			if (shot.getDeltaMovement().lengthSqr() > 0.0) {
				shot.setDeltaMovement(Vec3.ZERO);
				shot.needsSync = true;
			}
		});
		frost(player, level, still.at(), reach, live);
		if (t % 40 == 20) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 0.5F);
		}
	}

	private static void hold(ServerPlayer player, ServerLevel level, Vec3 at, double reach, Live live) {
		for (Entity e : level.getEntities((Entity)null, new AABB(at, at).inflate(reach), e -> e instanceof LivingEntity || e instanceof Projectile)) {
			if (e.position().distanceToSqr(at) > reach * reach) {
				continue;
			}
			if (e instanceof Projectile shot) {
				if (shot.getOwner() != player && !(shot instanceof FishingHook) && shot.getDeltaMovement().lengthSqr() > 1.0E-4 && !live.parked.containsKey(shot)) {
					live.parked.put(shot, new Parked(shot.position(), shot.isNoGravity()));
					shot.setDeltaMovement(Vec3.ZERO);
					shot.setNoGravity(true);
					shot.needsSync = true;
				}
				continue;
			}
			LivingEntity foe = (LivingEntity)e;
			if (GodTier.spared(player, foe) || live.held.contains(foe)) {
				continue;
			}
			if (foe instanceof Mob && !live.free.contains(foe)) {
				if (foe instanceof EnderDragon || foe instanceof WitherBoss || KingdomsCompat.shrugs(foe)) {
					live.free.add(foe);
				} else {
					live.held.add(foe);
					foe.setDeltaMovement(Vec3.ZERO);
					foe.syncVelocity = true;
					foe.setTicksFrozen(Math.max(foe.getTicksFrozen(), foe.getTicksRequiredToFreeze() - 1));
				}
			} else if (foe instanceof Player) {
				foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, LOOK_EVERY * 3, 4, false, true), player);
			}
		}
	}

	/** Snow lies and water skins over as the dome goes out. */
	private static void frost(ServerPlayer player, ServerLevel level, Vec3 at, double reach, Live live) {
		List<int[]> all = columns();
		if (live.column >= all.size() || !level.getGameRules().get(GameRules.MOB_GRIEFING) || !player.mayBuild()) {
			return;
		}
		for (int n = 0; n < COLUMNS && live.column < all.size(); n++) {
			int[] c = all.get(live.column);
			if (c[0] * c[0] + c[1] * c[1] > reach * reach) {
				return;
			}
			live.column++;
			BlockPos column = BlockPos.containing(at.x + c[0], at.y, at.z + c[1]);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			long area = BlockPos.asLong(top.getX() >> 4, 0, top.getZ() >> 4);
			if (Math.abs(top.getY() - at.y) > RADIUS || !level.mayInteract(player, top)
				|| live.settled.computeIfAbsent(area, a -> ZFighterKingdoms.protectedLand(level, top, 16.0))) {
				continue;
			}
			BlockState under = level.getBlockState(top.below());
			if (under.is(Blocks.WATER) && under.getFluidState().is(Fluids.WATER)) {
				level.setBlockAndUpdate(top.below(), Blocks.ICE.defaultBlockState());
			} else if (level.getBlockState(top).isAir() && Blocks.SNOW.defaultBlockState().canSurvive(level, top)) {
				level.setBlockAndUpdate(top, Blocks.SNOW.defaultBlockState());
			}
		}
	}

	private static List<int[]> columns() {
		if (columns.isEmpty()) {
			List<int[]> all = new ArrayList<>();
			int r = (int)RADIUS;
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					if (x * x + z * z <= r * r) {
						all.add(new int[] {x, z});
					}
				}
			}
			all.sort((a, b) -> Integer.compare(a[0] * a[0] + a[1] * a[1], b[0] * b[0] + b[1] * b[1]));
			columns = List.copyOf(all);
		}
		return columns;
	}

	/** The Long Cut: flat, wide and far, through everything held. */
	private static void cut(ServerPlayer player) {
		Still still = player.getAttached(STILL);
		Live live = LIVE.get(player.getUUID());
		ServerLevel level = player.level();
		int t = (int)(level.getGameTime() - still.start());
		if (live == null || t < SPREAD || t >= SHATTER || live.cuts >= CUTS || still.cut() >= 0 && t - still.cut() < CUT_WAIT) {
			return;
		}
		live.cuts++;
		Vec3 look = player.getViewVector(1.0F), flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : flat.normalize();
		player.setAttached(STILL, new Still(still.start(), still.at(), still.seed(), t, (float)Math.atan2(flat.z, flat.x)));
		Vec3 from = player.position();
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, from).inflate(CUT_REACH, CUT_ABOVE + 2.0, CUT_REACH), e -> !GodTier.spared(player, e))) {
			if (crosses(foe.getBoundingBox().getCenter().subtract(from), flat)) {
				GodTier.harm(player, level, foe, CUT_DAMAGE, GodTier.PLAYER_MOST, live.taken, null);
			}
		}
		player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 3.0F, 0.5F);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 3.0F, 0.6F);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 3.0F, 0.6F);
		Shakes.around(level, from, 48.0, 2.5F);
	}

	/** Whether what stands at {@code to} from the caster's feet is in the way of a cut going {@code flat} (level, one long). */
	static boolean crosses(Vec3 to, Vec3 flat) {
		double out = Math.sqrt(to.x * to.x + to.z * to.z);
		return out <= CUT_REACH && to.y >= -CUT_BELOW && to.y <= CUT_ABOVE + out * 0.08
			&& (out < 1.5 || (to.x * flat.x + to.z * flat.z) / out >= Math.cos(CUT_HALF));
	}

	/** It breaks, and everything it held with it. */
	private static void shatter(ServerPlayer player, ServerLevel level, Still still, Live live) {
		Vec3 at = still.at();
		List<LivingEntity> foes = new ArrayList<>(live.held);
		letGo(live);
		Set<LivingEntity> all = new HashSet<>(foes);
		all.addAll(level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(RADIUS), e -> e.position().distanceToSqr(at) <= RADIUS * RADIUS));
		int shown = 0;
		for (LivingEntity foe : all) {
			if (foe.level() != level || GodTier.spared(player, foe)) {
				continue;
			}
			double out = Math.min(1.0, foe.position().distanceTo(at) / RADIUS);
			if (shown++ < SHOWN_BREAKING) {
				MagicFx.shardBurst(level, foe.getBoundingBox().getCenter(), 8, 2.2F, 0.5F, ICE, 16);
			}
			GodTier.harm(player, level, foe, SHATTER_DAMAGE * (float)(1.0 - 0.5 * out), GodTier.PLAYER_MOST, live.taken, null);
		}
		Vec3 by = player.position();
		level.playSound(null, by.x, by.y, by.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 6.0F, 0.4F);
		level.playSound(null, by.x, by.y, by.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 6.0F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 5.0F, 0.7F);
		Shakes.around(level, at, RADIUS * 2.0, 6.0F);
	}

	/** Everything held or parked goes free; a shot drops where it hung. */
	private static void letGo(Live live) {
		live.held.clear();
		live.parked.forEach((shot, was) -> {
			if (!shot.isRemoved()) {
				shot.setNoGravity(was.weightless());
				shot.needsSync = true;
			}
		});
		live.parked.clear();
	}

	/** Downed, gone, or the power went away: it is over at once, with no breaking. */
	static void lost(ServerPlayer player) {
		GodTier.forget(player);
		Live live = LIVE.remove(player.getUUID());
		if (live != null) {
			letGo(live);
		}
		player.removeAttached(STILL);
	}
}
