package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the {@link Orchestrator} took from the patrons, and whoever kills him has after him (Andy: "You can gain the ... world
 * breaking/creating power by killing him"). Two sides of one thing, both on the ] wheel's Heritage slice, kept through death:
 * <ul>
 * <li><b>World Breaking.</b> A falling world that's closing in is cracked half through: twice, and it's in pieces. With none, the
 * ground you look at is torn up and thrown.</li>
 * <li><b>World Making.</b> On the joined land it puts the old one back, once everyone on the server is by you, crouching, unless the
 * last incursion sealed it ({@link LastIncursion}). With a world lost,
 * it makes that one whole out of its pieces. With neither, land comes up where you look.</li>
 * </ul>
 * Where land may not be changed (mob griefing off, a town's own ground) neither changes any.
 */
public final class WorldPower {
	// ---- tuning ----
	/** The wait after a world's worth of it, and after a piece of ground's (ticks). */
	private static final int WORLD_WAIT = 24000, LAND_WAIT = 400;
	/** How much of a falling world one use breaks, and how far off ground can be reached (blocks). */
	private static final float CRACKS = 0.5F;
	private static final double REACH = 64.0;
	/** Breaking ground: how many pieces, how big each may be (blocks), how far round (blocks), what it does to whoever stands there. */
	private static final int PIECES = 7, PIECE = 44;
	private static final double ROUND = 7.0;
	private static final float HURTS = 14.0F;
	/** Making ground: how far round and how high (blocks). */
	private static final int WIDE = 6, HIGH = 5;
	/** Everyone has to be this near for the old land to come back (blocks). */
	private static final double BY = 24.0;

	/** Who has it. */
	public static final AttachmentType<Boolean> HELD = AttachmentRegistry.create(JaymosPowers.id("world_power"),
		b -> b.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));
	/** When each side can be used again (game time: breaking, making). */
	public static final AttachmentType<List<Long>> READY = AttachmentRegistry.create(JaymosPowers.id("world_power_ready"),
		b -> b.persistent(Codec.LONG.listOf()).copyOnDeath());

	/** Client → server: used, to break or to {@code make}. */
	public record Use(boolean make) implements CustomPacketPayload {
		public static final Type<Use> TYPE = new Type<>(JaymosPowers.id("world_power_use"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Use> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeBoolean(p.make), buf -> new Use(buf.readBoolean()));

		@Override
		public Type<Use> type() {
			return TYPE;
		}
	}

	private WorldPower() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, context) -> use(context.player(), payload.make()));
	}

	public static boolean has(Player player) {
		return player.getAttachedOrElse(HELD, false);
	}

	static void give(ServerPlayer player) {
		player.setAttached(HELD, true);
		ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.0, player.getZ(), 120, 0.5, 1.0, 0.5, 0.25);
		level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2.0F, 0.5F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.world_power.taken"));
	}

	private static void use(ServerPlayer player, boolean make) {
		if (!has(player) || !player.isAlive() || player.isSpectator()) {
			return;
		}
		int side = make ? 1 : 0;
		long now = player.level().getServer().overworld().getGameTime(), ready = player.getAttachedOrElse(READY, List.of(0L, 0L)).get(side);
		if (now < ready) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.world_power.wait", Math.max(1, (ready - now) / 20)));
			return;
		}
		int wait = make ? make(player) : breaks(player);
		if (wait > 0) {
			Footprint.leave(player, make ? Footprint.Kind.MAKING : Footprint.Kind.BREAKING);
			List<Long> all = new ArrayList<>(player.getAttachedOrElse(READY, List.of(0L, 0L)));
			all.set(side, now + wait);
			player.setAttached(READY, List.copyOf(all));
		}
	}

	// ---------------------------------------------------------------- breaking

	/** How long till it can be done again (ticks); 0 if nothing came of it. */
	private static int breaks(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = player.level();
		Incursion.State state = Incursion.about(level, player.position());
		if (state.closing() && !Landing.on(level)) {
			level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 4.0F, 0.4F);
			Shakes.around(level, player.position(), 96.0, 3.0F);
			Blows.crack(server, state.target(), player, Blows.BREAK * Blows.among(server) * CRACKS);
			return WORLD_WAIT;
		}
		Vec3 at = aimed(player);
		if (at == null) {
			return 0;
		}
		level.playSound(null, BlockPos.containing(at), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 3.0F, 0.5F);
		Shakes.around(level, at, 48.0, 2.4F);
		for (int i = 0; i < PIECES; i++) {
			double a = i * 2.399963, r = ROUND * Math.sqrt(i / (double) PIECES);
			Clump torn = Upheaval.tear(level, BlockPos.containing(at.x + Math.cos(a) * r, at.y, at.z + Math.sin(a) * r), PIECE);
			if (torn != null) {
				torn.setPos(torn.position().add(0.0, 4.0, 0.0));
				torn.setDeltaMovement(Math.cos(a) * 0.22, 0.9 + 0.35 * level.getRandom().nextDouble(), Math.sin(a) * 0.22);
				torn.needsSync = true;
			}
		}
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(BlockPos.containing(at)).inflate(ROUND), b -> b != player && b.isAlive())) {
			if (body.hurtServer(level, level.damageSources().indirectMagic(player, player), HURTS)) {
				body.addDeltaMovement(new Vec3(0.0, 0.9, 0.0));
				body.needsSync = true;
			}
		}
		return LAND_WAIT;
	}

	// ---------------------------------------------------------------- making

	/** How long till it can be done again (ticks); 0 if nothing came of it. */
	static int make(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = player.level();
		int wrong = Orchestrator.wrong(server);
		if (wrong == Orchestrator.JOINED) {
			for (ServerPlayer other : server.getPlayerList().getPlayers()) {
				if (other != player && (other.level() != level || other.distanceTo(player) > BY || !other.isShiftKeyDown())) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.world_power.needs", other.getDisplayName()));
					other.sendOverlayMessage(Component.translatable("message.jaymospowers.world_power.asks", player.getDisplayName()));
					return 0;
				}
			}
			level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 4.0F, 0.5F);
			Orchestrator.undo(server);
			return WORLD_WAIT;
		}
		if (wrong == Orchestrator.LOST) {
			LostWorlds.mend(server);
			level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 3.0F, 0.5F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.world_power.mended"));
			return WORLD_WAIT;
		}
		Vec3 at = aimed(player);
		if (at != null && raise(level, BlockPos.containing(at))) {
			return LAND_WAIT;
		}
		if (level == server.overworld() && com.jaymospowers.power.zfighter.pangaea.PangaeaWay.open() && LastIncursion.sealed(server)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.world_power.sealed"));
		}
		return 0;
	}

	/** A low hill of the ground's own stuff comes up round {@code middle}, and lifts whoever stands there; false where none may. */
	static boolean raise(ServerLevel level, BlockPos middle) {
		if (!Upheaval.allowed(level) || ZFighterKingdoms.protectedLand(level, middle, WIDE)) {
			return false;
		}
		int put = 0;
		for (int dx = -WIDE; dx <= WIDE; dx++) {
			for (int dz = -WIDE; dz <= WIDE; dz++) {
				int high = (int) Math.round(HIGH * (1.0 - (dx * dx + dz * dz) / (double) (WIDE * WIDE)) + level.getRandom().nextDouble() * 0.8 - 0.4);
				BlockPos top = high <= 0 ? null : Upheaval.top(level, middle.offset(dx, HIGH, dz));
				if (top == null) {
					continue;
				}
				// (the top goes up on what's under it)
				BlockState crust = level.getBlockState(top), under = level.getBlockState(top.below());
				BlockState fill = under.isCollisionShapeFullBlock(level, top.below()) && !under.hasBlockEntity() && under.getDestroySpeed(level, top.below()) >= 0.0F ? under : crust;
				int room = 0;
				while (room < high && level.getBlockState(top.above(room + 1)).canBeReplaced()) {
					room++;
				}
				for (int y = 0; y < room; y++) {
					level.setBlock(top.above(y), fill, Block.UPDATE_ALL);
				}
				if (room > 0) {
					level.setBlock(top.above(room), crust, Block.UPDATE_ALL);
					put += room;
				}
			}
		}
		if (put == 0) {
			return false;
		}
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(middle).inflate(WIDE, HIGH, WIDE), LivingEntity::isAlive)) {
			for (int y = 0; y <= HIGH + 1 && !level.noCollision(body); y++) {
				body.teleportTo(body.getX(), Math.floor(body.getY()) + 1.0, body.getZ());
			}
		}
		Vec3 at = Vec3.atCenterOf(middle);
		level.playSound(null, middle, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.6F, 0.4F);
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 1.0, at.z, 40, WIDE * 0.5, 1.0, WIDE * 0.5, 0.03);
		Shakes.around(level, at, 32.0, 1.6F);
		return true;
	}

	private static @org.jspecify.annotations.Nullable Vec3 aimed(ServerPlayer player) {
		HitResult hit = player.pick(REACH, 1.0F, false);
		return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? Vec3.atBottomCenterOf(block.getBlockPos().above()) : null;
	}
}
