package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.arsenal.ArsenalDamocles;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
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
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A storm of cuts: the open ground {@link #RADIUS} blocks round the caster in which every foe is cut again and again, then one last cut
 * that goes a long way past it. Two god-tier ultimates are this, each in its own way ({@link Kind}): Darktide's Deadwater
 * ({@code DarktideDeadwater}) and the red symbiote's Red Harvest ({@code WebRedHarvest}); Andy's picks, 2026-12-27, after God Wand's
 * Crimson Shrine ("give a variation to the red symbiote with tendril swipes").
 * <ul>
 * <li>{@link Kind#WATER}: a drowned shrine rises behind the caster, and the cuts are black water; the last is the Long Wave, a tall blade of water straight ahead.</li>
 * <li>{@link Kind#FLESH}: tendrils out of the ground; the last is the Reaping, all of them lashed together and swung round.</li>
 * </ul>
 * C looses the last cut early (the storm ends with it); left alone it comes when the storm is spent. Both do 120 in all to a foe who
 * stands through everything.
 *
 * <p>Cost: one record a caster, synced as it opens and as the last cut goes; foes looked for every {@link #BEAT} ticks, at most
 * {@link #MOST} cut (and shown cut) at a time; the ground of the last cut listed once and dug at most {@link #DUG} blocks a tick. The
 * scar stays. Everything else is drawn by each client alone ({@code CutStormRenderer}). The code is our own.
 */
public final class CutStorm {
	// ---- tuning ----
	public static final double RADIUS = 32.0;
	static final double BELOW = 6.0, ABOVE = 16.0;
	/** Ticks: it has opened, the cuts are over, and the last cut goes by itself. */
	public static final int OPEN = 20, SPENT = OPEN + 160, WAIT = SPENT + 100;
	static final int BEAT = 10, MOST = 24;
	static final float CUT_DAMAGE = 4.0F, LAST_DAMAGE = 56.0F;
	/** How likely a cut and the last cut are to take a limb off a mob ({@link Dismember#cut}). */
	private static final float SEVER = 0.08F, LAST_SEVER = 0.6F;
	private static final int[] LIMBS = {Dismember.LEFT_ARM, Dismember.RIGHT_ARM, Dismember.LEFT_LEG, Dismember.RIGHT_LEG};
	/** The last cut: how long its front runs, and until all is over (it is still digging meanwhile). */
	public static final int RUN = 15, OVER = 40;
	/** The Long Wave: how far, how wide either side of its line, how deep and how high. */
	public static final double WAVE_REACH = 90.0, WAVE_HALF = 2.5, WAVE_BELOW = 5.0, WAVE_ABOVE = 16.0;
	/** The Reaping: how far, and how much of the way round either side of the look (radians), how low and how high. */
	public static final double REAP_REACH = 34.0, REAP_HALF = Math.toRadians(110.0), REAP_BELOW = 4.0, REAP_ABOVE = 9.0;
	/** The furrows the Reaping leaves, by how far out. */
	private static final double[] FURROWS = {12.0, 20.0, 28.0};
	static final int DUG = 450;
	private static final float HARDEST = 50.0F;
	private static final double LEASH = 24.0;
	private static final int FILM_TICKS = 50;

	public enum Kind {
		WATER(0x0E1830, 0x6FA8D8), FLESH(0x5A0A10, 0xE0323A);

		/** The dark of it, and the edge of a cut. */
		public final int deep, edge;

		Kind(int deep, int edge) {
			this.deep = deep;
			this.edge = edge;
		}
	}

	/** One standing: since when, where, the seed clients lay it out by, which, the last cut (the tick since the start, or -1), from where, and which way (radians; until the last cut, the way they faced as it opened). */
	public record Storm(long start, Vec3 at, int seed, int kind, int last, Vec3 from, float way) {
		static final StreamCodec<ByteBuf, Storm> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Storm::start,
			Vec3.STREAM_CODEC, Storm::at,
			ByteBufCodecs.INT, Storm::seed,
			ByteBufCodecs.VAR_INT, Storm::kind,
			ByteBufCodecs.INT, Storm::last,
			Vec3.STREAM_CODEC, Storm::from,
			ByteBufCodecs.FLOAT, Storm::way,
			Storm::new);

		public Kind which() {
			return this.kind == Kind.FLESH.ordinal() ? Kind.FLESH : Kind.WATER;
		}
	}

	public static final AttachmentType<Storm> STORM = AttachmentRegistry.create(JaymosPowers.id("cut_storm"),
		builder -> builder.syncWith(Storm.STREAM_CODEC, AttachmentSyncPredicate.all()));

	private static final class Live {
		final Map<UUID, Float> taken = new HashMap<>();
		final Set<UUID> reaped = new HashSet<>();
		final Map<Long, Boolean> settled = new HashMap<>();
		/** The last cut's ground, the first it comes to first. */
		List<int[]> ground = List.of();
		int dug;
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();

	private CutStorm() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LIVE.clear());
	}

	public static boolean busy(Player player, Kind kind) {
		Storm storm = player.getAttached(STORM);
		return storm != null && storm.which() == kind;
	}

	/** C pressed or let go; true when it was {@code move}'s. {@code tap}: what a tap of Sneak + C did before. */
	public static boolean key(ServerPlayer player, boolean down, GodTier.Move move, Runnable tap) {
		if (player.hasAttached(STORM)) {
			if (down) {
				last(player);
			}
			return true;
		}
		return GodTier.key(player, down, move, tap);
	}

	public static void open(ServerPlayer player, Vec3 at, boolean first, Kind kind) {
		ServerLevel level = player.level();
		player.setAttached(STORM, new Storm(level.getGameTime(), at, player.getRandom().nextInt(), kind.ordinal(), -1, Vec3.ZERO, (float)Math.toRadians(player.getYRot() + 90.0F)));
		LIVE.put(player.getUUID(), new Live());
		if (first) {
			UltimateFilm.play(player, UltimateFilm.CRANE, FILM_TICKS, RADIUS);
		}
		MagicFx.pool(level, at, (float)RADIUS, kind.deep, WAIT, OPEN);
		MagicFx.ring(level, at.add(0.0, 0.2, 0.0), null, (float)RADIUS, kind.edge, OPEN);
		boolean water = kind == Kind.WATER;
		level.playSound(null, at.x, at.y, at.z, water ? SoundEvents.ELDER_GUARDIAN_CURSE : SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 2.0F, water ? 0.5F : 1.3F);
		level.playSound(null, at.x, at.y, at.z, water ? SoundEvents.GENERIC_SPLASH : SoundEvents.SLIME_BLOCK_BREAK, SoundSource.PLAYERS, 3.0F, 0.4F);
		Shakes.around(level, at, RADIUS * 1.5, 3.0F);
	}

	/** Every tick for the caster. */
	public static void tick(ServerPlayer player, GodTier.Move move) {
		GodTier.tick(player, move);
		Storm storm = player.getAttached(STORM);
		if (storm == null) {
			return;
		}
		ServerLevel level = player.level();
		Live live = LIVE.get(player.getUUID());
		int t = (int)(level.getGameTime() - storm.start());
		if (live == null || t < 0 || !player.isAlive() || storm.last() >= 0 && t - storm.last() >= OVER) {
			lost(player);
			return;
		}
		if (storm.last() >= 0) {
			reap(player, level, storm, live, t - storm.last());
			return;
		}
		if (t >= WAIT || player.position().distanceToSqr(storm.at()) > (RADIUS + LEASH) * (RADIUS + LEASH)) {
			last(player);
			return;
		}
		if (t >= OPEN && t < SPENT && t % BEAT == 0) {
			beat(player, level, storm, live);
		}
	}

	/** One beat: every foe on the open ground is cut once. */
	private static void beat(ServerPlayer player, ServerLevel level, Storm storm, Live live) {
		Vec3 at = storm.at();
		Kind kind = storm.which();
		RandomSource random = player.getRandom();
		AABB box = new AABB(at.x - RADIUS, at.y - BELOW, at.z - RADIUS, at.x + RADIUS, at.y + ABOVE, at.z + RADIUS);
		List<LivingEntity> foes = level.getEntitiesOfClass(LivingEntity.class, box, e -> within(e.position().subtract(at)) && !GodTier.spared(player, e));
		if (foes.size() > MOST) {
			// (the nearest to the caster first)
			foes.sort(Comparator.comparingDouble(player::distanceToSqr));
			foes = foes.subList(0, MOST);
		}
		for (LivingEntity foe : foes) {
			Vec3 middle = foe.getBoundingBox().getCenter();
			double turn = random.nextDouble() * Math.PI * 2.0, tilt = random.nextDouble() * 1.6 - 0.8, r = 1.2 + foe.getBbWidth();
			if (kind == Kind.WATER) {
				Vec3 along = new Vec3(Math.cos(turn), tilt, Math.sin(turn)).normalize().scale(r * 1.5);
				MagicFx.stroke(level, middle.subtract(along), middle.add(along), new Vec3(0.0, 0.5, 0.0), 0.35F, kind.edge, 7);
			} else {
				// a tendril up out of the ground beside it, across it and down again
				Vec3 out = new Vec3(Math.cos(turn), 0.0, Math.sin(turn)).scale(r + 1.0), foot = foe.position();
				MagicFx.stroke(level, foot.add(out), foot.subtract(out), new Vec3(0.0, foe.getBbHeight() + 1.0, 0.0), 0.45F, kind.edge, 9);
			}
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, BEAT + 6, 2, false, false), player);
			cut(player, level, foe, CUT_DAMAGE, live, SEVER);
		}
		if (!foes.isEmpty()) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), kind == Kind.WATER ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.SLIME_ATTACK,
				SoundSource.PLAYERS, 1.2F, 0.6F + random.nextFloat() * 0.5F);
		}
	}

	/** A real blade's cut: an arm or a leg may come off by the usual rules. */
	private static void cut(ServerPlayer player, ServerLevel level, LivingEntity foe, float damage, Live live, float sever) {
		int part = LIMBS[player.getRandom().nextInt(LIMBS.length)];
		Dismember.cut(player, foe, part, sever, () -> GodTier.harm(player, level, foe, damage, GodTier.PLAYER_MOST, live.taken, null));
	}

	static boolean within(Vec3 from) {
		return from.x * from.x + from.z * from.z <= RADIUS * RADIUS && from.y >= -BELOW && from.y <= ABOVE;
	}

	/** C, or the storm is spent: the last cut goes, the way they look. */
	private static void last(ServerPlayer player) {
		Storm storm = player.getAttached(STORM);
		Live live = LIVE.get(player.getUUID());
		ServerLevel level = player.level();
		int t = (int)(level.getGameTime() - storm.start());
		if (live == null || storm.last() >= 0 || t < OPEN) {
			return;
		}
		Vec3 look = player.getViewVector(1.0F), flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : flat.normalize();
		Vec3 from = player.position();
		Kind kind = storm.which();
		player.setAttached(STORM, new Storm(storm.start(), storm.at(), storm.seed(), storm.kind(), t, from, (float)Math.atan2(flat.z, flat.x)));
		live.ground = level.getGameRules().get(GameRules.MOB_GRIEFING) ? ground(kind, from, Math.atan2(flat.z, flat.x)) : List.of();
		player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		boolean water = kind == Kind.WATER;
		level.playSound(null, from.x, from.y, from.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 5.0F, 0.4F);
		level.playSound(null, from.x, from.y, from.z, water ? SoundEvents.TRIDENT_RIPTIDE_3.value() : SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.PLAYERS, 5.0F, 0.6F);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 4.0F, 0.6F);
		Shakes.around(level, from, 96.0, 5.0F);
	}

	/** How much of the way the last cut has come, {@code age} ticks on. */
	public static double front(float age) {
		return Mth.clamp((age + 1.0F) / RUN, 0.0F, 1.0F);
	}

	/**
	 * How far along the last cut a place is (0 where it starts, 1 where it ends), or -1 out of its way. {@code to}: from the caster's feet;
	 * {@code room}: how much over its edge still counts (half a foe's width).
	 */
	static double along(Kind kind, Vec3 to, double way, double room) {
		double cos = Math.cos(way), sin = Math.sin(way);
		if (kind == Kind.WATER) {
			double s = to.x * cos + to.z * sin, w = to.z * cos - to.x * sin;
			return s >= -1.0 && s <= WAVE_REACH + room && Math.abs(w) <= WAVE_HALF + room && to.y >= -WAVE_BELOW && to.y <= WAVE_ABOVE ? Mth.clamp(s / WAVE_REACH, 0.0, 1.0) : -1.0;
		}
		double out = Math.sqrt(to.x * to.x + to.z * to.z);
		if (out > REAP_REACH + room || to.y < -REAP_BELOW || to.y > REAP_ABOVE) {
			return -1.0;
		}
		// it swings from their right to their left
		double angle = Math.atan2(to.z * cos - to.x * sin, to.x * cos + to.z * sin);
		return Math.abs(angle) <= REAP_HALF || out < 2.0 ? Mth.clamp(0.5 - angle / (REAP_HALF * 2.0), 0.0, 1.0) : -1.0;
	}

	private static void reap(ServerPlayer player, ServerLevel level, Storm storm, Live live, int age) {
		double front = front(age);
		Kind kind = storm.which();
		if (age <= RUN) {
			double reach = kind == Kind.WATER ? WAVE_REACH + 2.0 : REAP_REACH + 2.0;
			for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(storm.from(), storm.from()).inflate(reach, WAVE_ABOVE + 2.0, reach),
				e -> !live.reaped.contains(e.getUUID()) && !GodTier.spared(player, e))) {
				double s = along(kind, foe.getBoundingBox().getCenter().subtract(storm.from()), storm.way(), foe.getBbWidth() * 0.5);
				if (s >= 0.0 && s <= front) {
					live.reaped.add(foe.getUUID());
					cut(player, level, foe, LAST_DAMAGE, live, LAST_SEVER);
				}
			}
		}
		int size = live.ground.size();
		for (int n = 0; n < DUG && live.dug < size && live.dug < size * front; n++) {
			int[] cell = live.ground.get(live.dug++);
			BlockPos pos = BlockPos.containing(storm.from()).offset(cell[0], cell[1], cell[2]);
			if (tear(player, level, live, pos)) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
	}

	/** The blocks the last cut goes through, from the caster's own block, as it comes to them; what they stand on is left. */
	static List<int[]> ground(Kind kind, Vec3 from, double way) {
		List<int[]> all = new ArrayList<>();
		List<Double> when = new ArrayList<>();
		int reach = (int)Math.ceil(kind == Kind.WATER ? WAVE_REACH : FURROWS[FURROWS.length - 1] + 2.0);
		int low = kind == Kind.WATER ? -(int)WAVE_BELOW : -2, high = kind == Kind.WATER ? (int)WAVE_ABOVE : 6;
		double cos = Math.cos(way), sin = Math.sin(way);
		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				double out = Math.sqrt(x * x + z * z);
				if (out < 3.0 || kind == Kind.WATER && (Math.abs(z * cos - x * sin) > 1.4 || x * cos + z * sin < 0.0) || kind == Kind.FLESH && !furrow(out)) {
					continue;
				}
				double s = along(kind, new Vec3(x, 0.0, z), way, 0.0);
				if (s < 0.0) {
					continue;
				}
				for (int y = high; y >= low; y--) {
					all.add(new int[] {x, y, z});
					when.add(s);
				}
			}
		}
		Integer[] order = new Integer[all.size()];
		for (int i = 0; i < order.length; i++) {
			order[i] = i;
		}
		java.util.Arrays.sort(order, Comparator.comparingDouble(when::get));
		List<int[]> sorted = new ArrayList<>(order.length);
		for (int i : order) {
			sorted.add(all.get(i));
		}
		return sorted;
	}

	private static boolean furrow(double out) {
		for (double f : FURROWS) {
			if (Math.abs(out - f) <= 1.1) {
				return true;
			}
		}
		return false;
	}

	/** Whether the last cut may take this block: not an ore, nothing that holds something, no liquid, nothing as hard as obsidian, and never by a settlement. */
	private static boolean tear(ServerPlayer player, ServerLevel level, Live live, BlockPos pos) {
		if (!Loaded.made(level, pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		float hardness = state.isAir() ? -1.0F : state.getDestroySpeed(level, pos);
		if (hardness < 0.0F || hardness >= HARDEST || !state.getFluidState().isEmpty() || state.hasBlockEntity() || state.is(BlockTags.ORES)) {
			return false;
		}
		long area = BlockPos.asLong(pos.getX() >> 4, 0, pos.getZ() >> 4);
		return !live.settled.computeIfAbsent(area, a -> ZFighterKingdoms.protectedLand(level, new BlockPos(pos.getX() & ~15 | 8, pos.getY(), pos.getZ() & ~15 | 8), 16.0))
			&& ArsenalDamocles.mayBreak(player, level, pos, state);
	}

	/** Over, downed, gone, or the power went away. */
	public static void lost(ServerPlayer player) {
		GodTier.forget(player);
		LIVE.remove(player.getUUID());
		player.removeAttached(STORM);
	}
}
