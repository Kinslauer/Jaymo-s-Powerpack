package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.Powers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Arsenal's four stances (stylish combat, pick {@code ar-leanings}; Andy, 2026-12-02): one is always held, picked
 * with the arrow keys, right Close, left Far, up Footwork, down Guard (the client's {@code ArsenalStanceKeys}). Close is
 * the sword master's: only in it do weapons show their own arts (Andy: "all weapon abilities should only be accessible
 * through sword master"), which are the relics' arts, the Grand Shield's throwback and Sunfang's spinning throw
 * ({@link RelicWeapons#arts}).
 * <p>
 * <b>One stance button</b> (Andy, 2026-12-03: "a single button to activate the stance abilities ... make it F"): the
 * guard key (F) is each stance's move while there is one to make ({@link #ownsGuardKey}), and the plain guard otherwise.
 * Close: always the plain guard (Andy, 2026-12-12: "change close so that F is always guard"); its moves are on F's
 * clicks instead ({@link ArsenalClose}): F + left click throws the weapon in hand (Sunfang spinning) or calls a relic or
 * the pinned weapon home, F + right click is the blade spin with a blade and the relic's art with a relic. The Grand
 * Shield is raised on F like any shield and turns shots back, and right click still raises the guard of whatever in hand
 * blocks ({@code GuardKeyClient}). Far: held, it draws the ranged weapon in hand and charges the shot; let go, it looses
 * ({@link ArsenalFar}). Footwork: the rift step ({@link ArsenalFootwork}). Guard: the rift arms ({@link ArsenalGuard}).
 */
public final class ArsenalLeaning {
	public static final int CLOSE = 0, FAR = 1, FOOTWORK = 2, GUARD = 3, COUNT = 4;
	private static final String[] NAMES = {"close", "far", "footwork", "guard"};

	/** The rifts' colours: the nether-portal purple (ArsenalPower#color), and the void's deep purple. */
	public static final int PORTAL_COLOR = 0x9B5CFF, VOID_COLOR = 0x5A1A8C;
	/** The void's name is shouted a lighter purple than its motes, so it reads. */
	static final int VOID_NAME_COLOR = 0xA77BE0;
	/** The flash (ticks, Andy's pick: about half a second), the poses each stance takes in turn, and the motes. */
	public static final int FLASH_TICKS = 10, POSES = 3;
	static final int MOTES = 24;
	/** How far away the switch is seen, and the shouted name heard (blocks). */
	static final double SEEN = 64.0, HAIL = 24.0;

	/** Each player's next pose in each stance (they come in turn). */
	private static final Map<UUID, int[]> TURNS = new HashMap<>();

	/** A player switched stance: everyone near draws the flash and the pose ({@code ArsenalStanceShow}). */
	public record Show(int entity, int stance, int variant) implements CustomPacketPayload {
		public static final Type<Show> TYPE = new Type<>(JaymosPowers.id("arsenal_stance_show"));
		public static final StreamCodec<ByteBuf, Show> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Show::entity, ByteBufCodecs.VAR_INT,
			Show::stance, ByteBufCodecs.VAR_INT, Show::variant, Show::new);

		@Override
		public Type<Show> type() {
			return TYPE;
		}
	}

	/** Synced to everyone: other players draw the stance's portal light on the weapons in hand ({@link ArsenalImbue}). */
	public static final AttachmentType<Integer> LEANING = AttachmentRegistry.create(JaymosPowers.id("arsenal_leaning"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** The client picked a stance (one of the arrow keys). */
	public record Pick(int stance) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("arsenal_stance"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pick::stance, Pick::new);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	private ArsenalLeaning() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Show.TYPE, Show.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, ctx) -> pick(ctx.player(), payload.stance()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
	}

	/** {@code player}'s stance (Close until they change it). */
	public static int of(Player player) {
		Integer leaning = player.getAttached(LEANING);
		return leaning == null ? CLOSE : Math.floorMod(leaning, COUNT);
	}

	/** Whether {@code player} is an Arsenal in {@code stance}. */
	public static boolean in(Player player, int stance) {
		return Powers.has(player, ArsenalPower.INSTANCE) && of(player) == stance;
	}

	/** Whether {@code player} is an Arsenal in the Close stance. */
	public static boolean close(Player player) {
		return in(player, CLOSE);
	}

	/**
	 * Whether the guard key (F) is {@code player}'s stance move just now instead of the plain guard: never in Close (its
	 * moves are on F's clicks, {@link ArsenalClose}), Far with a weapon that is held to shoot, Footwork and Guard always.
	 */
	public static boolean ownsGuardKey(Player player) {
		if (!Powers.has(player, ArsenalPower.INSTANCE) || !player.isAlive() || player.isSpectator()) {
			return false;
		}
		return switch (of(player)) {
			case CLOSE -> false;
			case FAR -> ArsenalFar.heldShot(player.getMainHandItem()) || ArsenalFar.heldShot(player.getOffhandItem())
				|| ArsenalWing.unlocked(player) && (player.isShiftKeyDown() || player.getAttached(ArsenalWing.WING) != null);
			default -> true;
		};
	}

	/** The guard key went down for {@code player} (told by the client, {@link ArsenalGuard.Hold}): Far and Footwork's moves. */
	static void guardPressed(ServerPlayer player) {
		if (!ownsGuardKey(player)) {
			return;
		}
		switch (of(player)) {
			case FAR -> {
				if (!ArsenalFarMoves.tryStartRainStorm(player)) {
					ArsenalWing.farGuardKey(player, true);
				}
			}
			case FOOTWORK -> ArsenalFootwork.step(player);
			default -> {
			}
		}
	}

	/** The guard key came up for {@code player}: finishes Far stance's Rain Storm and Attendant Blade tap orders. */
	static void guardReleased(ServerPlayer player) {
		ArsenalFarMoves.cancelRainStorm(player);
		ArsenalWing.farGuardKey(player, false);
	}

	private static void pick(ServerPlayer player, int stance) {
		if (stance < 0 || stance >= COUNT || !Powers.has(player, ArsenalPower.INSTANCE) || !player.isAlive()) {
			return;
		}
		ArsenalFarMoves.cancelRainStorm(player);
		player.setAttached(LEANING, stance);
		show(player, stance);
	}

	/**
	 * The switch, shown (Andy, 2026-12-03, from his clips: "the Arsenal user should flash and pose whenever"; picks: the
	 * flash about half a second in the rifts' colours, the chain's clink with a rift's whoosh, seen by everyone nearby; each
	 * stance's three poses taken in turn; the name "like a hail, in the portal color, so everyone sees, kinda like he's
	 * shouting the ability name"). Portal motes burst off the body here; the pose, the flash on the body and the big name
	 * over the ability bar are the client's ({@code ArsenalStanceShow}), told by {@link Show}; the name is shouted aloud over
	 * the head (Kingdoms' Speech).
	 */
	private static void show(ServerPlayer player, int stance) {
		ServerLevel level = player.level();
		boolean voidRift = ArsenalVoid.isVoid(player);
		int color = voidRift ? VOID_COLOR : PORTAL_COLOR;
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.7F,
			0.9F + stance * 0.12F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.45F,
			1.3F + stance * 0.1F);
		double height = player.getBbHeight();
		level.sendParticles(voidRift ? MagicFx.VOID : MagicFx.mote(color, 1.0F), player.getX(), player.getY() + height * 0.5, player.getZ(), MOTES,
			player.getBbWidth() * 0.6, height * 0.35, player.getBbWidth() * 0.6, 0.06);
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), null, 1.2F, color, FLASH_TICKS);
		int[] turns = TURNS.computeIfAbsent(player.getUUID(), id -> new int[COUNT]);
		int variant = turns[stance];
		turns[stance] = (variant + 1) % POSES;
		Show show = new Show(player.getId(), stance, variant);
		for (ServerPlayer viewer : level.players()) {
			if (viewer.distanceToSqr(player) < SEEN * SEEN && ServerPlayNetworking.canSend(viewer, Show.TYPE)) {
				ServerPlayNetworking.send(viewer, show);
			}
		}
		Component name = Component.translatable("message.jaymospowers.arsenal.hail", Component.translatable("arsenal.jaymospowers.leaning." + NAMES[stance]))
			.withStyle(ChatFormatting.BOLD);
		KingdomsCompat.call("Speech", "say", new Class<?>[] {ServerLevel.class, Entity.class, Component.class, int.class, double.class},
			null, level, player, name, voidRift ? VOID_NAME_COLOR : color, (double) HAIL);
	}

	/** Forget {@code id}'s turn through the poses (they left). */
	public static void forget(UUID id) {
		TURNS.remove(id);
	}
}
