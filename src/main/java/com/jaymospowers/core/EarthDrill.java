package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.gravity.GravityMeteorCrater;
import com.jaymospowers.power.xenoform.XenoformPower;
import com.jaymospowers.power.xenoform.forms.ultimate.Worldmaw;
import io.netty.buffer.ByteBuf;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * <b>Deepbore</b>: a drill the size of a house, turned out of the ground itself (Andy's pick, 2026-12-27, after God Wand's Earth Drill).
 * It has two owners and one body:
 * <ul>
 * <li>Gorger's Worldmaw ({@link Worldmaw}) <i>is</i> the drill: it goes down at its own feet, runs under the ground, and comes up under
 * whoever it was after. Everything in its gut goes into the size of it.</li>
 * <li>An Earth Sorcerer casts it (Kingdoms' {@code ElementSpells}, through {@link GodTier#spell}): the ground about their mark is torn up,
 * packs into a drill high over it, and comes down.</li>
 * </ul>
 * {@link #STRIKE} as it breaks through and {@link #GRINDS} grinds of {@link #GRIND_DAMAGE} after: 120 to a foe in the middle, twice the
 * Meteor, falling off to nothing {@link #RADIUS} blocks out. The crater stays, and where it came down from above so does the shaft it bored.
 *
 * <p>Cost: one record a caster, synced once; foes looked for five times; the shaft is taken {@link #SHAFT_PER_TICK} blocks a tick. The
 * drill is drawn by each client alone ({@code EarthDrillRenderer}). The code is our own.
 */
public final class EarthDrill {
	// ---- tuning ----
	static final double RANGE = 64.0;
	/** Ticks: it is made (or runs under the ground); it comes down (or up); it grinds; it crumbles. */
	public static final int GATHER = 40, FALL = 10, GRIND = 40, FADE = 20;
	/** Of the gathering, how long the Worldmaw takes to go under. */
	public static final int UNDER = 14;
	static final float STRIKE = 80.0F, GRIND_DAMAGE = 10.0F;
	static final int GRINDS = 4, GRIND_EVERY = 9;
	public static final double RADIUS = 22.0, WIDE = 4.5, TALL = 16.0, HIGH = 26.0;
	private static final double CRATER = 11.0, THROW = 1.3, GRIND_REACH = 7.0, SHAFT = 2.6;
	private static final int SHAFT_DEEP = 18, SHAFT_PER_TICK = 24, FILM_TICKS = 50;
	/** A Worldmaw with an empty gut, and with a full one. A Sorcerer's is 1. */
	static final float LEAN = 0.75F, STUFFED = 1.25F;
	public static final int EARTH = 0xB08A4E;

	/** One of them: since when, from where, where to, its size, whether it is a body that went under the ground, and the seed clients draw it by. */
	public record Bore(long start, Vec3 from, Vec3 at, float size, boolean body, int seed) {
		static final StreamCodec<ByteBuf, Bore> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Bore::start,
			Vec3.STREAM_CODEC, Bore::from,
			Vec3.STREAM_CODEC, Bore::at,
			ByteBufCodecs.FLOAT, Bore::size,
			ByteBufCodecs.BOOL, Bore::body,
			ByteBufCodecs.INT, Bore::seed,
			Bore::new);

		/** Whether whoever this is lies under the ground {@code t} ticks on, and isn't drawn. */
		public boolean under(float t) {
			return this.body && t >= UNDER && t < STRUCK + 4;
		}
	}

	/** The tick it breaks through, and the tick it is over. */
	public static final int STRUCK = GATHER + FALL, OVER = STRUCK + GRIND + FADE;

	public static final AttachmentType<Bore> BORE = AttachmentRegistry.create(JaymosPowers.id("earth_drill"),
		builder -> builder.syncWith(Bore.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Gorger's Worldmaw's, at the last rank. */
	public static final GodTier.Move BODY = GodTier.register(new GodTier.Move("deepbore_body", "power.jaymospowers.earth_drill.name",
		player -> Mastery.rank(player) >= Training.RANKS, EarthDrill::busy, EARTH, RANGE, 8.0, EarthDrill::dive));
	/** An Earth Sorcerer's: Kingdoms says who that is. */
	static final GodTier.Move SPELL = GodTier.register(new GodTier.Move("deepbore", "power.jaymospowers.earth_drill.name",
		player -> false, EarthDrill::busy, EARTH, RANGE, 8.0, EarthDrill::call));

	private static final class Live {
		final ServerLevel level;
		final Map<UUID, Float> taken = new HashMap<>();
		final Map<Long, Boolean> settled = new HashMap<>();
		final Deque<BlockPos> shaft = new ArrayDeque<>();

		Live(ServerLevel level) {
			this.level = level;
		}
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();

	private EarthDrill() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(EarthDrill::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LIVE.clear());
	}

	public static boolean busy(Player player) {
		return player.hasAttached(BORE);
	}

	/** How big a Worldmaw's is with this much in its gut. */
	static float fed(int gut) {
		return LEAN + (STUFFED - LEAN) * Math.clamp(gut / (float)Worldmaw.GUT_MAX, 0.0F, 1.0F);
	}

	private static void dive(ServerPlayer player, Vec3 at, boolean first) {
		start(player, at, fed(XenoformPower.spendGut(player)), true, first);
	}

	private static void call(ServerPlayer player, Vec3 at, boolean first) {
		start(player, at, 1.0F, false, first);
	}

	private static void start(ServerPlayer player, Vec3 at, float size, boolean body, boolean first) {
		ServerLevel level = player.level();
		player.setAttached(BORE, new Bore(level.getGameTime(), player.position(), at, size, body, player.getRandom().nextInt()));
		LIVE.put(player.getUUID(), new Live(level));
		if (first) {
			UltimateFilm.play(player, body ? UltimateFilm.PUSH_IN : UltimateFilm.SKYWARD, FILM_TICKS, at, null, 64.0);
		}
		Vec3 heard = body ? player.position() : at;
		level.playSound(null, heard.x, heard.y, heard.z, SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 5.0F, 0.6F);
		level.playSound(null, heard.x, heard.y, heard.z, SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 4.0F, 0.5F);
		Shakes.around(level, heard, 48.0, 2.0F);
	}

	private static void tick(MinecraftServer server) {
		if (LIVE.isEmpty()) {
			return;
		}
		for (UUID id : List.copyOf(LIVE.keySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				LIVE.remove(id);
			} else {
				tick(player, LIVE.get(id));
			}
		}
	}

	private static void tick(ServerPlayer player, Live live) {
		Bore bore = player.getAttached(BORE);
		int t = bore == null ? -1 : (int)(live.level.getGameTime() - bore.start());
		if (bore == null || t < 0 || t >= OVER || !player.isAlive() || player.level() != live.level) {
			lost(player);
			return;
		}
		ServerLevel level = live.level;
		if (bore.body() && t < STRUCK) {
			under(player, level, bore, t);
		} else if (!bore.body() && t < GATHER && t % 4 == 0) {
			torn(level, bore.at(), 9.0 * bore.size(), player);
		}
		if (t == STRUCK) {
			strike(player, level, bore, live);
		} else if (t > STRUCK && (t - STRUCK) % GRIND_EVERY == 0 && (t - STRUCK) / GRIND_EVERY <= GRINDS) {
			for (LivingEntity foe : around(player, level, bore.at(), GRIND_REACH * bore.size())) {
				GodTier.harm(player, level, foe, GRIND_DAMAGE * bore.size(), GodTier.PLAYER_MOST, live.taken, null);
			}
			level.playSound(null, bore.at().x, bore.at().y, bore.at().z, SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 5.0F, 0.6F);
			Shakes.around(level, bore.at(), 48.0, 1.5F);
		}
		for (int i = 0; i < SHAFT_PER_TICK && !live.shaft.isEmpty(); i++) {
			BlockPos pos = live.shaft.poll();
			if (GodTier.mayTear(player, level, live.settled, pos)) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
	}

	/** The Worldmaw's own body: held where it goes down, then where it will come up, with the ground heaving along the way between. */
	private static void under(ServerPlayer player, ServerLevel level, Bore bore, int t) {
		player.setDeltaMovement(Vec3.ZERO);
		player.syncVelocity = true;
		player.resetFallDistance();
		if (t < UNDER) {
			torn(level, bore.from(), 2.0, player);
			return;
		}
		if (t == UNDER) {
			level.playSound(null, bore.from().x, bore.from().y, bore.from().z, SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 4.0F, 0.8F);
		}
		Vec3 way = bore.from().lerp(bore.at(), Math.clamp((t - UNDER) / (double)(GATHER - UNDER), 0.0, 1.0));
		torn(level, way, 1.5, player);
		if (t % 5 == 0) {
			level.playSound(null, way.x, way.y, way.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 3.0F, 0.5F);
			Shakes.around(level, way, 20.0, 1.0F);
		}
	}

	/** The ground {@code out} blocks about {@code at} jumps: a few clods of whatever lies there. */
	private static void torn(ServerLevel level, Vec3 at, double out, ServerPlayer player) {
		for (int i = 0; i < 5; i++) {
			double a = player.getRandom().nextDouble() * Math.PI * 2.0, r = Math.sqrt(player.getRandom().nextDouble()) * out;
			BlockPos pos = BlockPos.containing(at.x + Math.cos(a) * r, at.y + 1.5, at.z + Math.sin(a) * r);
			for (int down = 0; down < 5 && Loaded.made(level, pos); down++, pos = pos.below()) {
				BlockState ground = level.getBlockState(pos);
				if (ground.isSolid()) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 8, 0.4, 0.2, 0.4, 0.15);
					break;
				}
			}
		}
	}

	private static List<LivingEntity> around(ServerPlayer player, ServerLevel level, Vec3 at, double out) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at.x - out, at.y - 8.0, at.z - out, at.x + out, at.y + TALL, at.z + out), e -> {
			double dx = e.getX() - at.x, dz = e.getZ() - at.z;
			return dx * dx + dz * dz <= out * out && !GodTier.spared(player, e);
		});
	}

	private static void strike(ServerPlayer player, ServerLevel level, Bore bore, Live live) {
		Vec3 at = bore.at();
		double radius = RADIUS * bore.size();
		if (bore.body()) {
			// up through the ground, if there is room for it there: under a low roof it comes up where it went down
			if (level.noCollision(player, player.getBoundingBox().move(at.add(0.0, 0.1, 0.0).subtract(player.position())))) {
				player.stopRiding();
				player.teleportTo(level, at.x, at.y + 0.1, at.z, java.util.Set.of(), player.getYRot(), player.getXRot(), false);
			}
			player.setDeltaMovement(0.0, 1.1, 0.0);
			player.syncVelocity = true;
			player.resetFallDistance();
		}
		for (LivingEntity foe : around(player, level, at, radius)) {
			Vec3 away = foe.position().subtract(at).multiply(1.0, 0.0, 1.0);
			double distance = away.length();
			float damage = damage(distance / bore.size()) * bore.size();
			if (damage > 0.0F) {
				GodTier.harm(player, level, foe, damage, GodTier.PLAYER_MOST, live.taken, null);
			}
			double give = (1.0 - distance / radius) * (1.0 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
			// it comes up under them: up they go. It comes down on them: they are ground into the hole, and those by it thrown back
			Vec3 out = distance < 0.1 ? Vec3.ZERO : away.normalize();
			boolean held = !bore.body() && distance < WIDE;
			foe.push(held ? 0.0 : out.x * THROW * give, bore.body() ? 1.3 * give : 0.4 * give, held ? 0.0 : out.z * THROW * give);
			foe.syncVelocity = true;
		}
		GravityMeteorCrater.dig(level, player, at, CRATER * bore.size(), 0, true);
		if (!bore.body() && player.mayBuild() && level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			live.shaft.addAll(shaft(BlockPos.containing(at)));
		}
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 6.0F * bore.size(), EARTH, 12);
		MagicFx.ring(level, at.add(0.0, 0.8, 0.0), null, (float)radius, EARTH, 16);
		Shakes.around(level, at, 112.0, 7.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 9.0F, 0.45F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 8.0F, 0.5F);
	}

	/** What the breaking through does {@code distance} blocks out, at a size of 1. */
	static float damage(double distance) {
		float share = (float)Math.clamp(1.0 - (distance - WIDE) / (RADIUS - WIDE), 0.0, 1.0);
		return STRIKE * share * share;
	}

	/** The hole it bores, from the top down, narrowing to its point. */
	static List<BlockPos> shaft(BlockPos top) {
		List<BlockPos> out = new ArrayList<>();
		for (int down = 0; down <= SHAFT_DEEP; down++) {
			double r = SHAFT * Math.min(1.0, (SHAFT_DEEP - down + 1) / 6.0);
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					if (dx * dx + dz * dz <= r * r) {
						out.add(top.offset(dx, -down, dz));
					}
				}
			}
		}
		return out;
	}

	/** Over, dead, gone elsewhere, or no longer a Worldmaw. */
	public static void lost(ServerPlayer player) {
		LIVE.remove(player.getUUID());
		player.removeAttached(BORE);
	}

	/** Sneak + C held as a Worldmaw, this; {@code tap}: what a tap does. */
	public static boolean key(ServerPlayer player, boolean down, @Nullable Runnable tap) {
		return busy(player) || GodTier.key(player, down, BODY, tap);
	}
}
