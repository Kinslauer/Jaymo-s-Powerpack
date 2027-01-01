package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;

/**
 * Weblines: a taut web strung between two points you aim at (press B on the first, let go on the second), thick enough
 * to walk across. It's a row of thin web planks along the line, filling only empty air, and it stays, saved with the world,
 * until somebody cuts it or it burns. Each slinger may have {@link #MOST} up at once: stringing another takes down their oldest. The same two-point idea as hitching a creature to a block with B. It's Web's starter, and it
 * stays on B for good.
 *
 * <p>(Black Panther port, row A4) Strung while sneaking, it is a <b>shock tripwire</b> instead ({@link #trip}): a bare line, no
 * planks, no longer than {@link #TRIP_LENGTH}, that sparks now and then. The first thing other than its stringer to walk
 * through it is jolted ({@link #TRIP_DAMAGE}, a moment's stun) and stuck fast in web ({@link WebTraps#ensnare}), and the line
 * snaps. A trap, not a shot: it does nothing until something crosses it, and it frays away after {@link #TRIP_TICKS}.
 */
public final class WebBridges {
	/** Longest line, how many one slinger may have up at a time, and the cooldown after stringing one. */
	public static final double MAX_LENGTH = 24.0;
	public static final int MOST = 6;
	public static final int COOLDOWN = 160;
	/** How far you can reach to either end. */
	public static final double REACH = 24.0;
	/** The shock tripwire: its longest, how long it stays strung, the jolt, the stun and the web's hold (ticks), and how close counts as crossing. */
	public static final double TRIP_LENGTH = 12.0;
	public static final int TRIP_TICKS = 6000;
	public static final float TRIP_DAMAGE = 3.0F;
	public static final int TRIP_STUN = 30, TRIP_HOLD = 80;
	static final double TRIP_TOUCH = 0.15;
	static final int TRIP_SPARK_EVERY = 30, TRIP_COLOR = 0xBFE8FF;

	public static Block BRIDGE;

	/**
	 * A webline's two ends and its {@code style} ({@link WebBridgeBlock#WEB}, {@link WebBridgeBlock#ROPE} from the suit,
	 * {@link WebBridgeBlock#TENDRIL} from Living Armor), for drawing: on each level, synced to everyone. A plain web's
	 * planks are unseen (only the line shows); a symbiote's platform shows, made of what its line is.
	 */
	public record Span(Vec3 from, Vec3 to, int style) {
		public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Span> STREAM_CODEC =
			net.minecraft.network.codec.StreamCodec.composite(Vec3.STREAM_CODEC, Span::from, Vec3.STREAM_CODEC, Span::to,
				net.minecraft.network.codec.ByteBufCodecs.VAR_INT, Span::style, Span::new);
	}

	public static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<List<Span>> SPANS =
		net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(JaymosPowers.id("web_weblines"),
			builder -> builder.syncWith(Span.STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list()),
				net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));

	/** A webline as it's saved: its ends, what it's made of, and who strung it. */
	public record Kept(Vec3 from, Vec3 to, int style, UUID owner) {
		static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(Vec3.CODEC.fieldOf("from").forGetter(Kept::from),
			Vec3.CODEC.fieldOf("to").forGetter(Kept::to), Codec.INT.fieldOf("style").forGetter(Kept::style),
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Kept::owner)).apply(i, Kept::new));
	}

	/** On each level: the weblines up in it, saved with the world (the oldest first). */
	static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<List<Kept>> KEPT =
		net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(JaymosPowers.id("web_weblines_kept"), builder -> builder.persistent(Kept.CODEC.listOf()));

	/** A webline still standing: its ends, who strung it, and when it frays away (a tripwire; a walkable line never does). */
	private record Line(ResourceKey<Level> dimension, Span span, UUID owner, long until) {
		boolean stays() {
			return until == Long.MAX_VALUE;
		}
	}

	/** A shock tripwire still strung: its line, and who strung it (it never springs on them). */
	private record Trip(Line line, UUID owner) {
	}

	private static final List<Trip> TRIPS = new ArrayList<>();

	private static final List<Line> LINES = new ArrayList<>();
	private static long clock;

	private WebBridges() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("web_bridge"));
		BRIDGE = Registry.register(BuiltInRegistries.BLOCK, key, new WebBridgeBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOL)
			.strength(0.2F)
			.noLootTable()
			.noOcclusion()
			.sound(SoundType.WOOL)
			.pushReaction(PushReaction.POPPED)
			.randomTicks()
			.setId(key)));
		// (0.19.71) the planks catch and burn like wool
		net.fabricmc.fabric.api.registry.FlammableBlockRegistry.getDefaultInstance().add(BRIDGE, 60, 100);
		ServerTickEvents.END_SERVER_TICK.register(WebBridges::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			// the lines the world was saved with
			for (ServerLevel level : server.getAllLevels()) {
				List<Kept> kept = level.getAttached(KEPT);
				if (kept != null) {
					for (Kept line : kept) {
						LINES.add(new Line(level.dimension(), new Span(line.from(), line.to(), line.style()), line.owner(), Long.MAX_VALUE));
					}
					syncSpans(level);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LINES.clear();
			TRIPS.clear();
		});
	}

	/**
	 * Strings a webline from {@code from} to {@code to}, in {@code style}, for {@code owner}: their oldest comes down when they have
	 * {@link #MOST} already. Returns false if it's too long.
	 */
	static boolean string(ServerLevel level, Vec3 from, Vec3 to, int style, UUID owner) {
		double length = from.distanceTo(to);
		if (length > MAX_LENGTH || length < 1.0) {
			return false;
		}
		while (up(owner) >= MOST) {
			Line oldest = null;
			for (Line line : LINES) {
				if (line.stays() && line.owner().equals(owner)) {
					oldest = line;
					break;
				}
			}
			ServerLevel there = oldest == null ? null : level.getServer().getLevel(oldest.dimension());
			if (there == null) {
				LINES.remove(oldest);
				continue;
			}
			takeDown(there, oldest);
		}
		for (Map.Entry<BlockPos, Integer> spot : spots(from, to).entrySet()) {
			BlockPos pos = spot.getKey();
			if (level.getBlockState(pos).isAir() && level.getFluidState(pos).isEmpty()) {
				level.setBlock(pos, BRIDGE.defaultBlockState().setValue(WebBridgeBlock.HEIGHT, spot.getValue()).setValue(WebBridgeBlock.STYLE, style),
					Block.UPDATE_ALL);
			}
		}
		LINES.add(new Line(level.dimension(), new Span(from, to, style), owner, Long.MAX_VALUE));
		syncSpans(level);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 1.3F);
		level.sendParticles(ParticleTypes.ITEM_COBWEB, from.x, from.y, from.z, 6, 0.1, 0.1, 0.1, 0.02);
		level.sendParticles(ParticleTypes.ITEM_COBWEB, to.x, to.y, to.z, 6, 0.1, 0.1, 0.1, 0.02);
		return true;
	}

	/** How many walkable lines {@code owner} has up, in every world. */
	static int up(UUID owner) {
		int n = 0;
		for (Line line : LINES) {
			if (line.stays() && line.owner().equals(owner)) {
				n++;
			}
		}
		return n;
	}

	/**
	 * The blocks a line from {@code from} to {@code to} runs through, each with the line's own height where it crosses it: an incline
	 * rises in small steps, like stairs, so you walk up it without jumping.
	 */
	private static Map<BlockPos, Integer> spots(Vec3 from, Vec3 to) {
		Map<BlockPos, Integer> spots = new java.util.LinkedHashMap<>();
		int steps = (int)Math.ceil(from.distanceTo(to) * 6.0);
		for (int i = 0; i <= steps; i++) {
			Vec3 at = from.lerp(to, i / (double)steps);
			BlockPos pos = BlockPos.containing(at.x, at.y - 0.01, at.z);
			int height = net.minecraft.util.Mth.clamp((int)Math.ceil((at.y - pos.getY()) * 16.0), 1, 16);
			spots.merge(pos.immutable(), height, Math::max);
		}
		return spots;
	}

	/** Whether a walkable line still runs through {@code pos}. */
	private static boolean held(ServerLevel level, BlockPos pos) {
		for (Line line : LINES) {
			if (line.stays() && line.dimension() == level.dimension()
				&& WebCut.distanceToSegment(Vec3.atCenterOf(pos), line.span().from(), line.span().to()) < 1.5 && spots(line.span().from(), line.span().to()).containsKey(pos)) {
				return true;
			}
		}
		return false;
	}

	/** Now and then, from the plank itself: one whose line is gone (cut while its land was asleep) goes too. */
	static void fray(ServerLevel level, BlockPos pos) {
		if (!held(level, pos)) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			level.sendParticles(ParticleTypes.ITEM_COBWEB, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 2, 0.3, 0.05, 0.3, 0.0);
		}
	}

	/** {@code line} comes down, planks and all (any in land that's asleep go once it wakes: {@link #fray}). */
	private static void takeDown(ServerLevel level, Line line) {
		LINES.remove(line);
		if (line.stays()) {
			for (BlockPos pos : spots(line.span().from(), line.span().to()).keySet()) {
				if (com.jaymospowers.core.Loaded.made(level, pos) && level.getBlockState(pos).is(BRIDGE) && !held(level, pos)) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		syncSpans(level);
	}

	/** Strings a shock tripwire from {@code from} to {@code to} for {@code owner}. Returns false if it's too long or too short. */
	static boolean trip(ServerLevel level, Vec3 from, Vec3 to, ServerPlayer owner) {
		double length = from.distanceTo(to);
		if (length > TRIP_LENGTH || length < 1.0) {
			return false;
		}
		Line line = new Line(level.dimension(), new Span(from, to, WebBridgeBlock.WEB), owner.getUUID(), clock + TRIP_TICKS);
		LINES.add(line);
		TRIPS.add(new Trip(line, owner.getUUID()));
		syncSpans(level);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.TRIPWIRE_ATTACH, SoundSource.PLAYERS, 1.0F, 1.2F);
		MagicFx.stroke(level, from, to, 0.05F, TRIP_COLOR);
		return true;
	}

	/** Every tick: a tripwire that something walks into springs; now and then each one sparks. */
	private static void tickTrips(MinecraftServer server) {
		for (Iterator<Trip> it = TRIPS.iterator(); it.hasNext(); ) {
			Trip trip = it.next();
			if (!LINES.contains(trip.line())) {
				// frayed, burnt or cut
				it.remove();
				continue;
			}
			ServerLevel level = server.getLevel(trip.line().dimension());
			Vec3 a = trip.line().span().from(), b = trip.line().span().to();
			if (level == null || !com.jaymospowers.core.Loaded.made(level, BlockPos.containing(a)) || !com.jaymospowers.core.Loaded.made(level, BlockPos.containing(b))) {
				continue;
			}
			if (clock % TRIP_SPARK_EVERY == 0) {
				Vec3 at = a.lerp(b, level.getRandom().nextDouble());
				level.sendParticles(MagicFx.spark(TRIP_COLOR, 0.5F), at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0.02);
			}
			net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(a, b).inflate(1.0);
			LivingEntity caught = null;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator() && !e.getUUID().equals(trip.owner()))) {
				if (crosses(e.getBoundingBox().inflate(TRIP_TOUCH), a, b)) {
					caught = e;
					break;
				}
			}
			if (caught == null) {
				continue;
			}
			it.remove();
			LINES.remove(trip.line());
			syncSpans(level);
			spring(level, caught, trip.owner());
		}
	}

	/** Whether the segment from {@code a} to {@code b} passes through {@code box}. */
	private static boolean crosses(net.minecraft.world.phys.AABB box, Vec3 a, Vec3 b) {
		return box.contains(a) || box.contains(b) || box.clip(a, b).isPresent();
	}

	/** The jolt: a spark through it, a moment's stun, stuck in web, and the line snaps. */
	private static void spring(ServerLevel level, LivingEntity caught, UUID owner) {
		Vec3 at = caught.position().add(0.0, caught.getBbHeight() * 0.5, 0.0);
		ServerPlayer stringer = level.getServer().getPlayerList().getPlayer(owner);
		caught.hurtServer(level, stringer != null ? level.damageSources().indirectMagic(stringer, stringer) : level.damageSources().magic(), TRIP_DAMAGE);
		caught.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, TRIP_STUN, 4, false, false));
		WebTraps.ensnare(level, caught, 0, TRIP_HOLD);
		// (Andy, 2027-01-01) and the line whips them off to the nearest wall, or up to hang
		if (caught.isAlive()) {
			WebHanging.whip(level, caught, stringer);
		}
		MagicFx.burst(level, at.x, at.y, at.z, TRIP_COLOR, 0.4F, 12, 0.3, 0.4, 0.3);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 16, 0.3, 0.5, 0.3, 0.2);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.PLAYERS, 1.0F, 1.2F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEEHIVE_SHEAR, SoundSource.PLAYERS, 0.4F, 1.6F);
		level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.COPPER_BULB_TURN_ON, SoundSource.PLAYERS, 1.0F, 1.6F);
	}

	/** Someone punched a webline (the one from {@code from} to {@code to}): it comes down, planks and all. */
	static boolean cut(ServerLevel level, Vec3 from, Vec3 to) {
		Line found = null;
		for (Line line : LINES) {
			if (line.dimension() == level.dimension() && (line.span().from().distanceTo(from) < 1.0 && line.span().to().distanceTo(to) < 1.0
				|| line.span().from().distanceTo(to) < 1.0 && line.span().to().distanceTo(from) < 1.0)) {
				found = line;
				break;
			}
		}
		if (found == null) {
			return false;
		}
		takeDown(level, found);
		return true;
	}

	/**
	 * (0.19.71) A webline that runs through fire, or that anything alight crosses, burns through and comes down, planks
	 * and all; a symbiote's (rope or tendril) recoils from it and pulls itself down the same way.
	 */
	private static void burn(MinecraftServer server) {
		for (Line line : List.copyOf(LINES)) {
			ServerLevel level = server.getLevel(line.dimension());
			if (level == null || !com.jaymospowers.core.Loaded.made(level, BlockPos.containing(line.span().from())) || !com.jaymospowers.core.Loaded.made(level, BlockPos.containing(line.span().to()))) {
				continue;
			}
			Vec3 at = WebHeft.burning(level, line.span().from(), line.span().to(), null, null);
			if (at == null) {
				continue;
			}
			if (line.span().style() == WebBridgeBlock.WEB) {
				WebHeft.burnFx(level, at);
			} else {
				WebHeft.recoilFx(level, at);
			}
			cut(level, line.span().from(), line.span().to());
		}
	}

	private static void syncSpans(ServerLevel level) {
		List<Span> spans = new ArrayList<>();
		for (Line line : LINES) {
			if (line.dimension() == level.dimension()) {
				spans.add(line.span());
			}
		}
		if (spans.isEmpty()) {
			level.removeAttached(SPANS);
		} else {
			level.setAttached(SPANS, spans);
		}
		List<Kept> kept = new ArrayList<>();
		for (Line line : LINES) {
			if (line.stays() && line.dimension() == level.dimension()) {
				kept.add(new Kept(line.span().from(), line.span().to(), line.span().style(), line.owner()));
			}
		}
		if (kept.isEmpty()) {
			level.removeAttached(KEPT);
		} else {
			level.setAttached(KEPT, kept);
		}
	}

	private static void tick(MinecraftServer server) {
		clock++;
		if (!TRIPS.isEmpty()) {
			tickTrips(server);
		}
		if (clock % WebHeft.BURN_EVERY == 0) {
			burn(server);
		}
		for (Iterator<Line> it = LINES.iterator(); it.hasNext(); ) {
			Line line = it.next();
			if (clock >= line.until()) {
				it.remove();
				ServerLevel level = server.getLevel(line.dimension());
				if (level != null) {
					syncSpans(level);
				}
			}
		}
	}
}
