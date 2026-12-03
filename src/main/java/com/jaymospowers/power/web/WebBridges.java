package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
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
 * to walk across. It's a row of thin web planks along the line, filling only empty air, and it frays away after
 * {@link #BRIDGE_TICKS}. The same two-point idea as hitching a creature to a block with B. It's Web's starter, and it
 * stays on B for good.
 *
 * <p>(Black Panther port, row A4) Strung while sneaking, it is a <b>shock tripwire</b> instead ({@link #trip}): a bare line, no
 * planks, no longer than {@link #TRIP_LENGTH}, that sparks now and then. The first thing other than its stringer to walk
 * through it is jolted ({@link #TRIP_DAMAGE}, a moment's stun) and stuck fast in web ({@link WebTraps#ensnare}), and the line
 * snaps. A trap, not a shot: it does nothing until something crosses it, and it frays away after {@link #TRIP_TICKS}.
 */
public final class WebBridges {
	/** Longest line, how long it lasts, and the cooldown after stringing one. */
	public static final double MAX_LENGTH = 24.0;
	public static final int BRIDGE_TICKS = 1200;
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

	private record Plank(ResourceKey<Level> dimension, BlockPos pos, long until) {
	}

	/** A webline still standing: its ends, and when it frays away. */
	private record Line(ResourceKey<Level> dimension, Span span, long until) {
	}

	/** A shock tripwire still strung: its line, and who strung it (it never springs on them). */
	private record Trip(Line line, java.util.UUID owner) {
	}

	private static final List<Trip> TRIPS = new ArrayList<>();

	private static final List<Plank> PLANKS = new ArrayList<>();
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
			.setId(key)));
		// (0.19.71) the planks catch and burn like wool
		net.fabricmc.fabric.api.registry.FlammableBlockRegistry.getDefaultInstance().add(BRIDGE, 60, 100);
		ServerTickEvents.END_SERVER_TICK.register(WebBridges::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			// a stopping server takes its weblines with it (nothing left hanging in the save)
			for (Plank plank : PLANKS) {
				ServerLevel level = server.getLevel(plank.dimension());
				if (level != null && level.isLoaded(plank.pos()) && level.getBlockState(plank.pos()).is(BRIDGE)) {
					level.setBlock(plank.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
			PLANKS.clear();
			LINES.clear();
			TRIPS.clear();
			for (ServerLevel level : server.getAllLevels()) {
				level.removeAttached(SPANS);
			}
		});
	}

	/** Strings a webline from {@code from} to {@code to}, in {@code style}. Returns false if it's too long. */
	static boolean string(ServerLevel level, Vec3 from, Vec3 to, int style) {
		double length = from.distanceTo(to);
		if (length > MAX_LENGTH || length < 1.0) {
			return false;
		}
		// planks along the line, each topped out at the line's own height where it crosses that block: an incline
		// rises in small steps, like stairs, so you walk up it without jumping
		java.util.Map<BlockPos, Integer> spots = new java.util.LinkedHashMap<>();
		int steps = (int)Math.ceil(length * 6.0);
		for (int i = 0; i <= steps; i++) {
			Vec3 at = from.lerp(to, i / (double)steps);
			BlockPos pos = BlockPos.containing(at.x, at.y - 0.01, at.z);
			int height = net.minecraft.util.Mth.clamp((int)Math.ceil((at.y - pos.getY()) * 16.0), 1, 16);
			spots.merge(pos.immutable(), height, Math::max);
		}
		for (java.util.Map.Entry<BlockPos, Integer> spot : spots.entrySet()) {
			BlockPos pos = spot.getKey();
			if (level.getBlockState(pos).isAir() && level.getFluidState(pos).isEmpty()) {
				level.setBlock(pos, BRIDGE.defaultBlockState().setValue(WebBridgeBlock.HEIGHT, spot.getValue()).setValue(WebBridgeBlock.STYLE, style),
					Block.UPDATE_ALL);
				PLANKS.add(new Plank(level.dimension(), pos, clock + BRIDGE_TICKS));
			}
		}
		LINES.add(new Line(level.dimension(), new Span(from, to, style), clock + BRIDGE_TICKS));
		syncSpans(level);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 1.3F);
		level.sendParticles(ParticleTypes.ITEM_COBWEB, from.x, from.y, from.z, 6, 0.1, 0.1, 0.1, 0.02);
		level.sendParticles(ParticleTypes.ITEM_COBWEB, to.x, to.y, to.z, 6, 0.1, 0.1, 0.1, 0.02);
		return true;
	}

	/** Strings a shock tripwire from {@code from} to {@code to} for {@code owner}. Returns false if it's too long or too short. */
	static boolean trip(ServerLevel level, Vec3 from, Vec3 to, ServerPlayer owner) {
		double length = from.distanceTo(to);
		if (length > TRIP_LENGTH || length < 1.0) {
			return false;
		}
		Line line = new Line(level.dimension(), new Span(from, to, WebBridgeBlock.WEB), clock + TRIP_TICKS);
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
	private static void spring(ServerLevel level, LivingEntity caught, java.util.UUID owner) {
		Vec3 at = caught.position().add(0.0, caught.getBbHeight() * 0.5, 0.0);
		ServerPlayer stringer = level.getServer().getPlayerList().getPlayer(owner);
		caught.hurtServer(level, stringer != null ? level.damageSources().indirectMagic(stringer, stringer) : level.damageSources().magic(), TRIP_DAMAGE);
		caught.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, TRIP_STUN, 4, false, false));
		WebTraps.ensnare(level, caught, 0, TRIP_HOLD);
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
		LINES.remove(found);
		Vec3 a = found.span().from(), b = found.span().to();
		for (Iterator<Plank> it = PLANKS.iterator(); it.hasNext(); ) {
			Plank plank = it.next();
			if (plank.dimension() != level.dimension() || WebCut.distanceToSegment(Vec3.atCenterOf(plank.pos()), a, b) > 1.0) {
				continue;
			}
			it.remove();
			if (level.isLoaded(plank.pos()) && level.getBlockState(plank.pos()).is(BRIDGE)) {
				level.setBlock(plank.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		syncSpans(level);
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
		for (Iterator<Plank> it = PLANKS.iterator(); it.hasNext(); ) {
			Plank plank = it.next();
			if (clock < plank.until()) {
				continue;
			}
			ServerLevel level = server.getLevel(plank.dimension());
			if (level == null) {
				it.remove();
				continue;
			}
			if (!com.jaymospowers.core.Loaded.made(level, plank.pos())) {
				continue; // wait for its chunk to come back
			}
			it.remove();
			if (level.getBlockState(plank.pos()).is(BRIDGE)) {
				level.setBlock(plank.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				level.sendParticles(ParticleTypes.ITEM_COBWEB, plank.pos().getX() + 0.5, plank.pos().getY() + 0.1, plank.pos().getZ() + 0.5,
					2, 0.3, 0.05, 0.3, 0.0);
			}
		}
	}
}
