package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.rig.RigHeavy;
import com.jaymospowers.rig.RigHeavyFrame;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Kaiju Busters (Andy, 2026-12-05): "kaiju buster forms called in from the previous model in the future strictly", and
 * "it drops into the world from orbit, visible like a meteor with letterboxes for everyone". Three forms ({@link BusterKind}),
 * in the future only ({@link Future#FUTURE}), against kaiju (the entity tag {@link #KAIJU}: Kingdoms' deep beasts). One is called
 * in three ways:
 * <ul>
 * <li>A future rig ({@link FutureRig}) that sees a kaiju within {@link #RIG_SEES} calls one down beside it ({@link #rigSees}).</li>
 * <li>Or, a coin's toss, the rig itself goes up ({@link #TRANSFORM_SHARE}) and comes back down as a Kaiju Buster: its old body
 * lifts off in flame, and the buster lands where it stood.</li>
 * <li>A player piloting a heavy frame ({@link RigHeavyFrame}) calls one from the Rig menu ({@link #fromFrame}): it lands
 * beside them, and once it has filled in they are put aboard it (their frame waits where they left it).</li>
 * </ul>
 * Every call is the same arrival ({@link #callIn}): it falls from {@link #ORBIT} blocks up as a burning streak, everyone within
 * {@link #WITNESS} blocks gets the film's black bars (the caller, if a player, the meteor shot), and it lands with a shockwave
 * and stands a moment as a blue hologram ({@link KaijuBuster#FORMING}).
 */
public final class KaijuBusters {
	/** The kaiju: what a buster is for (data/jaymospowers/tags/entity_type/kaiju.json). */
	public static final TagKey<EntityType<?>> KAIJU = TagKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("kaiju"));
	/** Its box: about this wide and tall (blocks); the model is drawn to stand as tall. */
	public static final float WIDTH = 7.0F, HEIGHT = 24.0F;
	/** It starts its fall this far over the ground (blocks); its streak is sent this far (blocks); the bars reach this far. */
	static final int ORBIT = 180;
	static final double SEEN = 512.0, WITNESS = 160.0;
	/** How long the bars and the caller's film last (ticks). */
	static final int FILM_TICKS = 100;
	/** A rig calls for one when a kaiju is this near (blocks), at most once in this long (ticks), with none within {@link #SPACE}. */
	static final double RIG_SEES = 64.0, SPACE = 160.0;
	static final int RIG_WAIT = 20 * 60 * 2;
	/** The share of rigs that go up and come back as a buster themselves rather than calling one. */
	static final float TRANSFORM_SHARE = 0.4F;
	/** A player may call one this often (ticks), and only with a kaiju this near (blocks). */
	static final int PLAYER_WAIT = 20 * 60 * 5;
	static final double PLAYER_SEES = 160.0;
	/** It lands this far to the side of its caller (blocks). */
	static final double BESIDE = 14.0;

	public static final Map<BusterKind, EntityType<KaijuBuster>> TYPES = new EnumMap<>(BusterKind.class);
	private static final Map<EntityType<?>, BusterKind> KINDS = new HashMap<>();

	/** Rig → when it may next call; player → when they may next call, and the buster they called. */
	private static final Map<UUID, Long> RIG_READY = new HashMap<>(), PLAYER_READY = new HashMap<>();
	private static final Map<UUID, UUID> CALLED = new HashMap<>();
	/** A buster → the player to put aboard once it has filled in. */
	private static final Map<UUID, UUID> TO_BOARD = new HashMap<>();

	private KaijuBusters() {
	}

	/** Called from {@link FutureRigs#init}. */
	static void init() {
		for (BusterKind kind : BusterKind.values()) {
			ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id(kind.id));
			EntityType<KaijuBuster> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
				EntityType.Builder.<KaijuBuster>of(KaijuBuster::new, MobCategory.MISC).sized(WIDTH, HEIGHT).eyeHeight(HEIGHT * 0.9F)
					.clientTrackingRange(32).noLootTable().build(key));
			FabricDefaultAttributeRegistry.register(type, KaijuBuster.createAttributes(kind));
			TYPES.put(kind, type);
			KINDS.put(type, kind);
		}
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = server.getLevel(Future.FUTURE);
			if (level != null && !TO_BOARD.isEmpty()) {
				boardWhenFormed(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RIG_READY.clear();
			PLAYER_READY.clear();
			CALLED.clear();
			TO_BOARD.clear();
		});
	}

	static BusterKind kindOf(EntityType<?> type) {
		BusterKind kind = KINDS.get(type);
		return kind == null ? BusterKind.TEMPEST : kind;
	}

	public static boolean isKaiju(Entity e) {
		return e.getType().builtInRegistryHolder().is(KAIJU);
	}

	/** The nearest living kaiju within {@code range} of {@code around}, or null. */
	static @Nullable LivingEntity nearestKaiju(ServerLevel level, Entity around, double range) {
		LivingEntity best = null;
		double bestD = range * range;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, around.getBoundingBox().inflate(range), e -> e.isAlive() && isKaiju(e))) {
			double d = e.distanceToSqr(around);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/**
	 * A buster of {@code kind} sent down from orbit to land at {@code at} (on the ground there): {@code player} (or null) owns it
	 * and gets the meteor film; {@code witness} is who the bars are measured from when no player called it. Null if it can't be
	 * made.
	 */
	static @Nullable KaijuBuster callIn(ServerLevel level, Vec3 at, BusterKind kind, @Nullable ServerPlayer player, Entity witness) {
		KaijuBuster buster = TYPES.get(kind).create(level, EntitySpawnReason.EVENT);
		if (buster == null) {
			return null;
		}
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z));
		double top = Math.min(level.getMaxY() - HEIGHT - 2.0, ground + ORBIT);
		buster.snapTo(at.x, top, at.z, witness.getYRot(), 0.0F);
		buster.drop();
		if (player != null) {
			buster.own(player);
		}
		level.addFreshEntity(buster);
		Vec3 landing = new Vec3(at.x, ground, at.z);
		if (player != null) {
			// the caller watches it come down (the meteor's tracking shot); everyone near gets the bars
			UltimateFilm.play(player, UltimateFilm.TRACK, FILM_TICKS, landing, buster, WITNESS);
		} else {
			UltimateFilm.witnessed(witness, UltimateFilm.SKYWARD, FILM_TICKS, landing, buster, WITNESS);
		}
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(landing) < SEEN * SEEN) {
				p.sendOverlayMessage(Component.translatable("message.jaymospowers.kaiju_buster.incoming",
					Component.translatable("entity.jaymospowers." + kind.id)).withStyle(ChatFormatting.AQUA));
			}
		}
		level.playSound(null, landing.x, landing.y, landing.z, SoundEvents.BEACON_ACTIVATE, SoundSource.NEUTRAL, 8.0F, 0.4F);
		return buster;
	}

	/** Spot beside {@code who}, on the side away from {@code from} where there is one. */
	private static Vec3 beside(Entity who, @Nullable Entity from) {
		Vec3 off = from == null ? Vec3.directionFromRotation(0.0F, who.getYRot() + 90.0F) : who.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		if (off.lengthSqr() < 1.0E-4) {
			off = new Vec3(1.0, 0.0, 0.0);
		}
		return who.position().add(off.normalize().scale(BESIDE));
	}

	private static BusterKind pick(ServerLevel level) {
		BusterKind[] all = BusterKind.values();
		return all[level.getRandom().nextInt(all.length)];
	}

	/**
	 * From a future rig's step: it has seen a kaiju near, and calls a buster down beside it, or goes up and comes back as one
	 * ({@link #TRANSFORM_SHARE}). Once in {@link #RIG_WAIT} each, and never with a buster already within {@link #SPACE}.
	 */
	static void rigSees(ServerLevel level, FutureRig rig) {
		if (level.dimension() != Future.FUTURE || !rig.isAlive()) {
			return;
		}
		long now = level.getGameTime();
		if (now < RIG_READY.getOrDefault(rig.getUUID(), 0L)) {
			return;
		}
		LivingEntity kaiju = nearestKaiju(level, rig, RIG_SEES);
		if (kaiju == null || !level.getEntitiesOfClass(KaijuBuster.class, rig.getBoundingBox().inflate(SPACE), KaijuBuster::isAlive).isEmpty()) {
			return;
		}
		RIG_READY.put(rig.getUUID(), now + RIG_WAIT);
		BusterKind kind = pick(level);
		if (level.getRandom().nextFloat() < TRANSFORM_SHARE) {
			// the rig goes up in flame and comes back down a buster, where it stood
			Vec3 at = rig.position();
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, at.x, at.y + 1.0, at.z, 80, 2.0, 1.0, 2.0, 0.1);
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, at.x, at.y + 2.0, at.z, 60, 2.5, 2.0, 2.5, 0.05);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 6.0F, 0.4F);
			callIn(level, at, kind, null, rig);
			rig.discard();
			return;
		}
		callIn(level, beside(rig, kaiju), kind, null, rig);
	}

	/**
	 * The Rig menu's call ({@code RigPicks#FRAME_BUSTER}): {@code player}, piloting their heavy frame in the future with a kaiju
	 * within {@link #PLAYER_SEES}, calls a buster down beside the frame and is put aboard it once it has filled in.
	 */
	public static void fromFrame(ServerPlayer player) {
		RigHeavyFrame frame = RigHeavy.piloting(player);
		if (frame == null) {
			say(player, "no_frame");
			return;
		}
		if (!(player.level() instanceof ServerLevel level) || level.dimension() != Future.FUTURE) {
			say(player, "not_future");
			return;
		}
		LivingEntity kaiju = nearestKaiju(level, player, PLAYER_SEES);
		if (kaiju == null) {
			say(player, "no_kaiju");
			return;
		}
		long now = level.getGameTime();
		long ready = PLAYER_READY.getOrDefault(player.getUUID(), 0L);
		if (now < ready) {
			say(player, "wait", (ready - now + 19) / 20);
			return;
		}
		// one at a time: the last one goes back up
		UUID before = CALLED.get(player.getUUID());
		if (before != null && level.getEntity(before) instanceof KaijuBuster old && old.isAlive()) {
			old.leave();
		}
		KaijuBuster buster = callIn(level, beside(frame, kaiju), pick(level), player, player);
		if (buster == null) {
			return;
		}
		PLAYER_READY.put(player.getUUID(), now + PLAYER_WAIT);
		CALLED.put(player.getUUID(), buster.getUUID());
		TO_BOARD.put(buster.getUUID(), player.getUUID());
	}

	/** Once a called buster has filled in, its caller is put aboard (if they are still near). */
	private static void boardWhenFormed(ServerLevel level) {
		TO_BOARD.entrySet().removeIf(e -> {
			if (!(level.getEntity(e.getKey()) instanceof KaijuBuster buster) || !buster.isAlive()) {
				return true;
			}
			if (!buster.ready()) {
				return false;
			}
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.getValue());
			if (player != null && player.level() == level && player.distanceTo(buster) < 64.0 && !buster.isVehicle()) {
				buster.board(player);
			}
			return true;
		});
	}

	private static void say(ServerPlayer player, String key, Object... args) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.kaiju_buster." + key, args).withStyle(ChatFormatting.GRAY));
	}

	static Identifier id(BusterKind kind) {
		return JaymosPowers.id(kind.id);
	}
}
