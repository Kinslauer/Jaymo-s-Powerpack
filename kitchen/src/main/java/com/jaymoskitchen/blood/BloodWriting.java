package com.jaymoskitchen.blood;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.KitchenBlood;
import com.jaymoskitchen.butchery.Butchery;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Writing in blood (Andy's pick, 2026-12-17): anyone with a bottle of blood in hand, or bloodied hands (from butchering,
 * a bare-handed kill, or dipping them in fresh blood), holds use on a block and moves the crosshair, and blood is
 * painted in that block's pixels where it points until the blood runs out ({@link #BOTTLE_PIXELS},
 * {@link #HANDS_PIXELS}). The writer's client paints as they go and sends the pixels here ({@link Write}); they're spent
 * from the bottle or the hands and passed on to the players near ({@link Dots}). Whoever listens
 * ({@link #setOnWrite}: Jaymo's Kingdoms) is told now and then: its villagers who see it are afraid, and its guards
 * treat it as a small crime of the forbidden arts.
 */
public final class BloodWriting {
	/** Pixels a bottle of blood writes before it's empty; bloodied hands, and how long they stay bloody (ticks). */
	public static final int BOTTLE_PIXELS = 160, HANDS_PIXELS = 96, HANDS_TICKS = 3600;
	/** How far (blocks) from the writer a pixel may be; pixels in one message at most; players this near see it. */
	static final double REACH = 6.0, RANGE = 48.0;
	public static final int MOST_POINTS = 32;
	/** Whoever listens is told of a writer at most this often (ticks). */
	static final int TELL_EVERY = 40;
	/** A bottle's blood: Kitchen's red. */
	static final int BOTTLE_RED = KitchenBlood.RED;

	/** Bloodied hands: pixels left, in what blood, until when. */
	private record Hands(int pixels, int color, long until) {
	}

	private static final Map<UUID, Hands> HANDS = new HashMap<>();
	private static final Map<UUID, Integer> BOTTLE_USED = new HashMap<>();
	private static final Map<UUID, Long> TOLD = new HashMap<>();
	private static @Nullable BiConsumer<ServerPlayer, BlockPos> onWrite;

	private BloodWriting() {
	}

	/** (Jaymo's Kingdoms) Told of {@code player} writing in blood at a block, now and then. */
	public static void setOnWrite(BiConsumer<ServerPlayer, BlockPos> hook) {
		onWrite = hook;
	}

	/**
	 * Points written: {@code points} holds x, y, z for each (the point on the block's side, a little off it) and
	 * {@code faces} the side each faces (a {@code Direction} ordinal).
	 */
	public record Write(float[] points, byte[] faces) implements CustomPacketPayload {
		public static final Type<Write> TYPE = new Type<>(JaymosKitchen.id("blood_write"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Write> CODEC = CustomPacketPayload.codec(
			(p, buf) -> writePoints(buf, p.points, p.faces),
			buf -> {
				int n = Math.min(buf.readVarInt(), MOST_POINTS);
				float[] points = new float[n * 3];
				byte[] faces = new byte[n];
				readPoints(buf, points, faces);
				return new Write(points, faces);
			});

		@Override
		public Type<Write> type() {
			return TYPE;
		}
	}

	/** The pixels someone near wrote, in {@code color} blood, for this player to paint. */
	public record Dots(int color, float[] points, byte[] faces) implements CustomPacketPayload {
		public static final Type<Dots> TYPE = new Type<>(JaymosKitchen.id("blood_dots"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Dots> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeInt(p.color);
				writePoints(buf, p.points, p.faces);
			},
			buf -> {
				int color = buf.readInt();
				int n = Math.min(buf.readVarInt(), MOST_POINTS);
				float[] points = new float[n * 3];
				byte[] faces = new byte[n];
				readPoints(buf, points, faces);
				return new Dots(color, points, faces);
			});

		@Override
		public Type<Dots> type() {
			return TYPE;
		}
	}

	/** The writer dipped bare hands in fresh blood of {@code color}. */
	public record Dip(int color) implements CustomPacketPayload {
		public static final Type<Dip> TYPE = new Type<>(JaymosKitchen.id("blood_dip"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Dip> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeInt(p.color),
			buf -> new Dip(buf.readInt()));

		@Override
		public Type<Dip> type() {
			return TYPE;
		}
	}

	/** To a player: their hands hold {@code pixels} of {@code color} blood for {@code ticks} more ticks (0: clean). */
	public record HandsNow(int pixels, int color, int ticks) implements CustomPacketPayload {
		public static final Type<HandsNow> TYPE = new Type<>(JaymosKitchen.id("blood_hands"));
		public static final StreamCodec<RegistryFriendlyByteBuf, HandsNow> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.pixels);
				buf.writeInt(p.color);
				buf.writeVarInt(p.ticks);
			},
			buf -> new HandsNow(buf.readVarInt(), buf.readInt(), buf.readVarInt()));

		@Override
		public Type<HandsNow> type() {
			return TYPE;
		}
	}

	private static void writePoints(RegistryFriendlyByteBuf buf, float[] points, byte[] faces) {
		int n = Math.min(faces.length, MOST_POINTS);
		buf.writeVarInt(n);
		for (int i = 0; i < n; i++) {
			buf.writeFloat(points[i * 3]);
			buf.writeFloat(points[i * 3 + 1]);
			buf.writeFloat(points[i * 3 + 2]);
			buf.writeByte(faces[i]);
		}
	}

	private static void readPoints(RegistryFriendlyByteBuf buf, float[] points, byte[] faces) {
		for (int i = 0; i < faces.length; i++) {
			points[i * 3] = buf.readFloat();
			points[i * 3 + 1] = buf.readFloat();
			points[i * 3 + 2] = buf.readFloat();
			faces[i] = buf.readByte();
		}
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Write.TYPE, Write.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Dip.TYPE, Dip.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Dots.TYPE, Dots.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(HandsNow.TYPE, HandsNow.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Write.TYPE, (payload, context) -> write(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(Dip.TYPE, (payload, context) -> {
			// (the client found fresh blood where the player reached: it's only paint)
			bloodyHands(context.player(), payload.color() & 0xFFFFFF);
		});
		// a bare-handed kill bloodies the hands
		ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
			if (source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player && player.getMainHandItem().isEmpty()) {
				int color = KitchenBlood.of(victim);
				if (color != KitchenBlood.NONE) {
					bloodyHands(player, color);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			HANDS.remove(id);
			BOTTLE_USED.remove(id);
			TOLD.remove(id);
		});
	}

	/** {@code player}'s hands are bloodied with {@code color} (butchering, a bare-handed kill, dipped in fresh blood). */
	public static void bloodyHands(@Nullable Player player, int color) {
		if (!(player instanceof ServerPlayer server) || color == KitchenBlood.NONE) {
			return;
		}
		long now = server.level().getGameTime();
		HANDS.put(server.getUUID(), new Hands(HANDS_PIXELS, color & 0xFFFFFF, now + HANDS_TICKS));
		ServerPlayNetworking.send(server, new HandsNow(HANDS_PIXELS, color & 0xFFFFFF, HANDS_TICKS));
	}

	/** {@code player} wrote these pixels: spent from what they write with, and passed on to the players near. */
	static void write(ServerPlayer player, Write payload) {
		if (!(player.level() instanceof ServerLevel level) || player.isSpectator()) {
			return;
		}
		int n = Math.min(payload.faces().length, payload.points().length / 3);
		if (n == 0) {
			return;
		}
		// only pixels within reach
		Vec3 eye = player.getEyePosition();
		float[] points = new float[n * 3];
		byte[] faces = new byte[n];
		int kept = 0;
		for (int i = 0; i < n; i++) {
			float x = payload.points()[i * 3], y = payload.points()[i * 3 + 1], z = payload.points()[i * 3 + 2];
			if (eye.distanceToSqr(x, y, z) <= REACH * REACH && payload.faces()[i] >= 0 && payload.faces()[i] < 6) {
				points[kept * 3] = x;
				points[kept * 3 + 1] = y;
				points[kept * 3 + 2] = z;
				faces[kept++] = payload.faces()[i];
			}
		}
		int color = spend(player, kept);
		if (color < 0 || kept == 0) {
			return;
		}
		float[] sent = java.util.Arrays.copyOf(points, kept * 3);
		byte[] sentFaces = java.util.Arrays.copyOf(faces, kept);
		Vec3 at = new Vec3(sent[0], sent[1], sent[2]);
		for (ServerPlayer other : PlayerLookup.around(level, at, RANGE)) {
			if (other != player) {
				ServerPlayNetworking.send(other, new Dots(color, sent, sentFaces));
			}
		}
		long now = level.getGameTime();
		Long told = TOLD.get(player.getUUID());
		BiConsumer<ServerPlayer, BlockPos> hook = onWrite;
		if (hook != null && (told == null || now - told >= TELL_EVERY)) {
			TOLD.put(player.getUUID(), now);
			try {
				hook.accept(player, BlockPos.containing(at));
			} catch (RuntimeException e) {
				JaymosKitchen.LOGGER.warn("A blood-writing listener failed", e);
			}
		}
	}

	/**
	 * Spends {@code pixels} of {@code player}'s blood: from the bottle in hand (emptied to a glass bottle once it has
	 * written {@link #BOTTLE_PIXELS}), else from bloodied hands. Gives the blood's colour, or -1 if they have none.
	 */
	private static int spend(ServerPlayer player, int pixels) {
		ItemStack held = player.getMainHandItem();
		UUID id = player.getUUID();
		if (held.is(Butchery.BLOOD_BOTTLE)) {
			int used = BOTTLE_USED.getOrDefault(id, 0) + pixels;
			if (used >= BOTTLE_PIXELS) {
				BOTTLE_USED.remove(id);
				if (!player.getAbilities().instabuild) {
					held.shrink(1);
					ItemStack glass = new ItemStack(Items.GLASS_BOTTLE);
					if (held.isEmpty()) {
						player.setItemInHand(InteractionHand.MAIN_HAND, glass);
					} else if (!player.getInventory().add(glass)) {
						player.drop(glass, false, net.minecraft.util.Prediction.SERVER_ONLY);
					}
				}
			} else {
				BOTTLE_USED.put(id, used);
			}
			return BOTTLE_RED;
		}
		Hands hands = HANDS.get(id);
		if (!held.isEmpty() || hands == null || hands.until < player.level().getGameTime() || hands.pixels <= 0) {
			if (hands != null && hands.until < player.level().getGameTime()) {
				HANDS.remove(id);
			}
			return -1;
		}
		int left = hands.pixels - pixels;
		if (left <= 0) {
			HANDS.remove(id);
			ServerPlayNetworking.send(player, new HandsNow(0, hands.color, 0));
		} else {
			HANDS.put(id, new Hands(left, hands.color, hands.until));
		}
		return hands.color;
	}
}
