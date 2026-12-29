package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.ZFighterRogue;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Sends the {@link IronCopy copies} down. The first comes when a root is broken, or by itself from day {@link #FROM_DAY}. Beat it and a row
 * of them stands up along the ridge: that's how many there are, and the ground can't be won. From then on they come down off it one after
 * another, more at once for every one beaten, never over {@link #MOST}. Those on the ridge are only drawn ({@link Sync}).
 */
public final class Copies {
	// ---- tuning ----
	static final int FROM_DAY = 7, MOST = 6;
	/** How often it's looked at (ticks), how long till the first and between those after, and how near a root somebody has to be (blocks). */
	private static final int LOOKS = 20, FIRST = 240, NEXT = 700;
	private static final double NEAR = 110.0, ABOUT = 96.0;
	/** The row: how many, and more for each world it has had; how far off it stands (blocks), how much of the way round, and how far you go before it's another ridge. */
	private static final int ROW = 9, ROW_MORE = 4;
	private static final int ROW_FROM = 44, ROW_TO = 92;
	private static final double ROW_WIDE = Math.toRadians(110.0), ROW_MOVES = 120.0;
	/** Come this near one on the ridge and it's gone from there (blocks). */
	private static final double ROW_NEAR = 24.0;

	/** One hold's copies: how many are beaten, and where the row stands. */
	record Fight(int hold, int beaten, List<BlockPos> row) {
		static final Fight NONE = new Fight(-1, 0, List.of());
		static final Codec<Fight> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("hold").forGetter(Fight::hold),
			Codec.INT.optionalFieldOf("beaten", 0).forGetter(Fight::beaten),
			BlockPos.CODEC.listOf().optionalFieldOf("row", List.of()).forGetter(Fight::row)).apply(i, Fight::new));

		Fight row(List<BlockPos> row) {
			return new Fight(this.hold, this.beaten, List.copyOf(row));
		}

		/** The most of them awake at once now. */
		int most() {
			return Math.min(MOST, 1 + this.beaten);
		}
	}

	/** Server → client: where the row stands, on the world it holds. */
	public record Sync(int world, List<BlockPos> row) implements CustomPacketPayload {
		public static final Sync NONE = new Sync(Parthenon.NONE, List.of());
		public static final Type<Sync> TYPE = new Type<>(JaymosPowers.id("parthenon_row"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.world - Parthenon.NONE);
				buf.writeVarInt(p.row.size());
				p.row.forEach(buf::writeBlockPos);
			},
			buf -> {
				int world = buf.readVarInt() + Parthenon.NONE, many = buf.readVarInt();
				List<BlockPos> row = new ArrayList<>();
				for (int i = 0; i < many; i++) {
					row.add(buf.readBlockPos());
				}
				return new Sync(world, List.copyOf(row));
			});

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}

	/** On the Overworld: this hold's, or the last's. */
	static final AttachmentType<Fight> FIGHT = AttachmentRegistry.create(JaymosPowers.id("parthenon_copies"), b -> b.persistent(Fight.CODEC));

	public static EntityType<IronCopy> COPY;

	/** Ticks till the next is sent. */
	private static int next = FIRST;
	/** The client's. */
	private static volatile Sync seen = Sync.NONE;

	private Copies() {
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("iron_copy"));
		COPY = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<IronCopy>of(IronCopy::new, MobCategory.MONSTER)
			.sized(0.6F, 1.9F).eyeHeight(1.7F).clientTrackingRange(10).fireImmune().noLootTable().build(key));
		FabricDefaultAttributeRegistry.register(COPY, ZFighterRogue.createAttributes());
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !(entity instanceof IronCopy copy && copy.goesDown(source)));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ServerPlayNetworking.send(handler.player, sync(server)));
	}

	static void forget() {
		next = FIRST;
		seen = Sync.NONE;
		Moves.forget();
	}

	/** The client's row. */
	public static Sync seen() {
		return seen;
	}

	public static void seen(Sync sync) {
		seen = sync;
	}

	static Fight at(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(FIGHT, Fight.NONE);
	}

	private static Sync sync(MinecraftServer server) {
		Parthenon.Star star = Parthenon.at(server);
		Fight fight = at(server);
		return star.holds() && fight.hold == star.hold() ? new Sync(star.world(), fight.row) : Sync.NONE;
	}

	private static void set(MinecraftServer server, Fight fight) {
		server.overworld().setAttached(FIGHT, fight);
		Sync sync = sync(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(player, sync);
		}
	}

	/** The hold's over: they drop with everything else of its ({@link Roots#over}), and nothing's on the ridge. */
	static void over(MinecraftServer server) {
		next = FIRST;
		set(server, Fight.NONE);
	}

	/** (Every tick somebody's on the world it holds.) */
	static void tick(MinecraftServer server, ServerLevel level, Parthenon.Star star) {
		if (server.getTickCount() % LOOKS != 0) {
			return;
		}
		Fight fight = at(server);
		if (fight.hold != star.hold()) {
			fight = new Fight(star.hold(), 0, List.of());
			set(server, fight);
		}
		Roots.Site site = Roots.at(server);
		ServerPlayer near = near(level, site);
		if (near == null) {
			return;
		}
		if (fight.beaten > 0) {
			fight = ridge(server, level, near, fight, star);
		}
		if (site.down() == 0 && fight.beaten == 0 && star.day() < FROM_DAY) {
			return;
		}
		next -= LOOKS;
		if (next > 0 || level.getEntitiesOfClass(IronCopy.class, near.getBoundingBox().inflate(ABOUT), LivingEntity::isAlive).size() >= fight.most()) {
			return;
		}
		if (send(server, level, near, fight) != null) {
			next = NEXT;
		}
	}

	/** Somebody they may be sent at: alive, playing, and near one of the roots. */
	private static @Nullable ServerPlayer near(ServerLevel level, Roots.Site site) {
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isCreative() && !player.isSpectator()
				&& site.roots().stream().anyMatch(r -> r.seated() && Math.hypot(player.getX() - r.foot().getX(), player.getZ() - r.foot().getZ()) < NEAR)) {
				return player;
			}
		}
		return null;
	}

	/** One comes at {@code player}: off the ridge if there's a row there, else down from the star. */
	static @Nullable IronCopy send(MinecraftServer server, ServerLevel level, ServerPlayer player, Fight fight) {
		Vec3 from;
		if (fight.row.isEmpty()) {
			Vec3 spot = level.dimensionType().hasCeiling() ? Roots.spot(level, player.blockPosition(), 8, 20) : null;
			double a = level.getRandom().nextDouble() * Math.PI * 2.0;
			from = spot != null ? spot : player.position().add(Math.cos(a) * 14.0, 26.0, Math.sin(a) * 14.0);
		} else {
			BlockPos one = fight.row.get(level.getRandom().nextInt(fight.row.size()));
			if (!Loaded.made(level, one)) {
				return null;
			}
			from = Vec3.atBottomCenterOf(one).add(0.0, 0.2, 0.0);
		}
		IronCopy copy = spawn(level, from);
		if (copy != null) {
			copy.setTarget(player);
			level.playSound(null, from.x, from.y, from.z, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 3.0F, 1.5F);
		}
		return copy;
	}

	static @Nullable IronCopy spawn(ServerLevel level, Vec3 at) {
		IronCopy copy = COPY.create(level, EntitySpawnReason.EVENT);
		if (copy == null) {
			return null;
		}
		copy.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		copy.make(level);
		level.addFreshEntity(copy);
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 1.0, at.z, 30, 0.3, 0.8, 0.3, 0.05);
		return copy;
	}

	/** One is beaten for good. */
	static void fell(ServerLevel level, IronCopy copy) {
		MinecraftServer server = level.getServer();
		Parthenon.Star star = Parthenon.at(server);
		Fight fight = at(server);
		if (!star.holds() || fight.hold != star.hold() || Parthenon.level(server, star.world()) != level) {
			return;
		}
		set(server, new Fight(fight.hold, fight.beaten + 1, fight.row));
		if (fight.beaten == 0) {
			next = FIRST;
			level.players().forEach(p -> level.playSound(null, p.getX(), p.getY() + 10.0, p.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 24.0F, 0.5F));
		}
	}

	// ---------------------------------------------------------------- the ridge

	/** Keeps the row in sight of {@code player}: set along the highest ground round them, moved if they go far off, and gone from wherever they come up to it. */
	private static Fight ridge(MinecraftServer server, ServerLevel level, ServerPlayer player, Fight fight, Parthenon.Star star) {
		boolean near = false;
		for (BlockPos one : fight.row) {
			near |= Math.hypot(one.getX() - player.getX(), one.getZ() - player.getZ()) < ROW_MOVES;
		}
		Fight now = fight;
		if (!near) {
			now = fight.row(row(level, player.blockPosition(), ROW + ROW_MORE * star.visits()));
		} else {
			List<BlockPos> left = new ArrayList<>(fight.row);
			for (ServerPlayer p : level.players()) {
				left.removeIf(one -> Vec3.atBottomCenterOf(one).distanceToSqr(p.position()) < ROW_NEAR * ROW_NEAR);
			}
			now = left.size() == fight.row.size() ? fight : fight.row(left);
		}
		if (now != fight && !now.row.equals(fight.row)) {
			set(server, now);
		}
		return now;
	}

	/** Places for {@code many} of them along the skyline seen from {@code from}; under a roof of rock, wherever there's floor. */
	static List<BlockPos> row(ServerLevel level, BlockPos from, int many) {
		List<BlockPos> row = new ArrayList<>();
		if (level.dimensionType().hasCeiling()) {
			for (int i = 0; i < many; i++) {
				Vec3 at = Roots.spot(level, from, 26, 48);
				if (at != null) {
					row.add(BlockPos.containing(at));
				}
			}
			return row;
		}
		// (the way that has the highest ground, taken all along it)
		double best = -Double.MAX_VALUE, way = 0.0;
		for (int i = 0; i < 16; i++) {
			double a = Math.PI * 2.0 * i / 16, high = 0.0;
			for (int j = -2; j <= 2; j++) {
				BlockPos top = top(level, from, a + ROW_WIDE * j / 5.0);
				high += top == null ? -40.0 : top.getY() - from.getY();
			}
			if (high > best) {
				best = high;
				way = a;
			}
		}
		for (int i = 0; i < many; i++) {
			BlockPos top = top(level, from, way + ROW_WIDE * (many == 1 ? 0.0 : i / (many - 1.0) - 0.5));
			if (top != null) {
				row.add(top);
			}
		}
		return row;
	}

	/** Where the skyline is, {@code a} round from {@code from}: the ground that stands highest to the eye; null where no land's made. */
	private static @Nullable BlockPos top(ServerLevel level, BlockPos from, double a) {
		BlockPos found = null;
		double steepest = -Double.MAX_VALUE;
		for (int off = ROW_FROM; off <= ROW_TO; off += 4) {
			int x = from.getX() + (int) Math.round(Math.cos(a) * off), z = from.getZ() + (int) Math.round(Math.sin(a) * off);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			double steep = (y - from.getY() - 1.6) / off;
			if (steep > steepest && level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) {
				steepest = steep;
				found = new BlockPos(x, y, z);
			}
		}
		return found;
	}

	/** Those within {@code box}, for a test or a command to look at. */
	static List<IronCopy> in(ServerLevel level, AABB box) {
		return level.getEntitiesOfClass(IronCopy.class, box, LivingEntity::isAlive);
	}
}
