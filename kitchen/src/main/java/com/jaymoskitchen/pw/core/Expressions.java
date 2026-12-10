package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.BlockSfx;
import com.jaymoskitchen.pw.JaymosPowers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Expressions (Andy's picks E1 and E2, 2026-12-03, after Fable II: "the social immersion was better in fable 2"). Twenty
 * of them in four topics, on the ] wheel's Expressions slot (Andy: "they should go to where the emotes are on ]"):
 * <ul>
 * <li><b>Scary</b>: growl, threaten, crack your knuckles, a finger across the throat, roar.</li>
 * <li><b>Flirty</b>: blow a kiss, wink, pose, follow me, beckon.</li>
 * <li><b>Funny</b>: dance, flex, the chicken, belch, fart.</li>
 * <li><b>Calm</b>: bow, curtsy, salute, kneel, pray.</li>
 * </ul>
 * In Jaymo's Powers only the bow is known from the start and the rest are learned from Jaymo's Kingdoms ({@link #LEARNED});
 * Kitchen has no Kingdoms to teach them, so all twenty are known from the start ({@link #knows}).
 * <p>
 * Each is <b>built and let go</b> (Andy's answer: "hold to build it; a small ring fills by the crosshair. Let go in the
 * bright band at the top for a strong one; too early is weak; too late backfires"): the client starts it ({@link Start})
 * and lets it go ({@link LetGo}); the server times it on its own clock. Let go before {@link #BAND} ticks it's
 * {@link #WEAK}; from {@link #BAND} to {@link #FULL} it's {@link #STRONG}; past {@link #FULL} it {@link #BACKFIRE}s (a
 * belch that goes wrong is just disgusting), and held to {@link #GIVE_UP} it backfires by itself. It shows for
 * {@link #TICKS} on everyone's screen ({@link #EXPRESSING}, drawn by the client's {@code ExpressionPose}) with its sound,
 * and Jaymo's Kingdoms' crowd takes it as its people like ({@code KingdomsCompat#expressed}).
 */
public final class Expressions {
	/** The expressions, by index. */
	public static final String[] NAMES = {"growl", "threaten", "knuckles", "throat", "roar", "kiss", "wink", "pose", "follow_me", "beckon",
		"dance", "flex", "chicken", "belch", "fart", "bow", "curtsy", "salute", "kneel", "pray"};
	/** The topics, five expressions each in {@link #NAMES} order. */
	public static final String[] TOPICS = {"scary", "flirty", "funny", "calm"};
	public static final int PER_TOPIC = 5;
	/** The bow, known to everyone. */
	public static final int BOW = 15;
	/** How long each shows (ticks). */
	public static final int[] TICKS = {32, 34, 30, 30, 40, 26, 20, 40, 34, 30, 70, 40, 50, 30, 26, 34, 34, 30, 50, 60};
	/** Built this long (ticks): before {@link #BAND} weak, to {@link #FULL} strong, past it a backfire; at {@link #GIVE_UP} it backfires by itself. */
	public static final int BAND = 22, FULL = 32, GIVE_UP = 44;
	/** How it went. */
	public static final int WEAK = 0, STRONG = 1, BACKFIRE = 2;
	/** The least time between two (ticks). */
	static final int GAP = 10;

	/** The expressions learned (bits by index); the bow is always known. Saved, kept through death, synced to its owner. */
	public static final AttachmentType<Integer> LEARNED = AttachmentRegistry.create(JaymosPowers.id("expressions_learned"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/**
	 * The expression this player is making, packed: when it began (game time) shifted up eight bits, the index shifted up
	 * two, and how it went ({@link #WEAK}, {@link #STRONG}, {@link #BACKFIRE}) in the low two. Synced to everyone; taken
	 * off once it's done.
	 */
	public static final AttachmentType<Long> EXPRESSING = AttachmentRegistry.create(JaymosPowers.id("expressing"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** Client → server: start building expression {@code index}. */
	public record Start(int index) implements CustomPacketPayload {
		public static final Type<Start> TYPE = new Type<>(JaymosPowers.id("expression_start"));
		public static final StreamCodec<ByteBuf, Start> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Start::index, Start::new);

		@Override
		public Type<Start> type() {
			return TYPE;
		}
	}

	/** Client → server: let the one being built go. */
	public record LetGo() implements CustomPacketPayload {
		public static final Type<LetGo> TYPE = new Type<>(JaymosPowers.id("expression_let_go"));
		public static final StreamCodec<ByteBuf, LetGo> CODEC = StreamCodec.unit(new LetGo());

		@Override
		public Type<LetGo> type() {
			return TYPE;
		}
	}

	/** One being built: which, and since when (game time). */
	private record Building(int index, long since) {
	}

	private static final Map<UUID, Building> BUILDING = new HashMap<>();
	/** Who has one showing, and when it ends (game time). */
	private static final Map<UUID, Long> ENDS = new HashMap<>();
	/** When each player last let one go (game time). */
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private Expressions() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Start.TYPE, Start.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(LetGo.TYPE, LetGo.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Start.TYPE, (payload, ctx) -> start(ctx.player(), payload.index()));
		ServerPlayNetworking.registerGlobalReceiver(LetGo.TYPE, (payload, ctx) -> letGo(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(Expressions::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			BUILDING.remove(handler.player.getUUID());
			ENDS.remove(handler.player.getUUID());
			LAST.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BUILDING.clear();
			ENDS.clear();
			LAST.clear();
		});
	}

	/** The index of expression {@code name}, or -1. */
	public static int index(String name) {
		for (int i = 0; i < NAMES.length; i++) {
			if (NAMES[i].equals(name)) {
				return i;
			}
		}
		return -1;
	}

	/** {@code player} knows expression {@code index} (either side: synced to its owner). */
	public static boolean knows(Player player, int index) {
		// (Kitchen: all known, no Kingdoms to teach them)
		return index >= 0 && index < NAMES.length;
	}

	/** (For Jaymo's Kingdoms, by reflection) {@code player} knows expression {@code name}. */
	public static boolean knows(Player player, String name) {
		return knows(player, index(name));
	}

	/**
	 * (For Jaymo's Kingdoms, by reflection) {@code player} learns expression {@code name}: true if it was new to them. A soft
	 * chime marks it; nothing is written (no discovery text).
	 */
	public static boolean learn(ServerPlayer player, String name) {
		int i = index(name);
		if (i < 0 || knows(player, i)) {
			return false;
		}
		player.setAttached(LEARNED, player.getAttachedOrElse(LEARNED, 0) | 1 << i);
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 1.4F);
		return true;
	}

	private static boolean able(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !com.jaymoskitchen.pw.core.wounds.Downed.isDowned(player);
	}

	private static void start(ServerPlayer player, int index) {
		if (index < 0 || index >= NAMES.length || !knows(player, index) || !able(player)) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < GAP && now >= last) {
			// (the one before has only just gone)
			return;
		}
		BUILDING.put(player.getUUID(), new Building(index, now));
	}

	private static void letGo(ServerPlayer player) {
		Building b = BUILDING.remove(player.getUUID());
		if (b == null || !able(player)) {
			return;
		}
		long held = player.level().getGameTime() - b.since;
		perform(player, b.index, held < BAND ? WEAK : held <= FULL ? STRONG : BACKFIRE);
	}

	/** {@code player} makes expression {@code index}, {@code how} it went: the pose, the sound, and the crowd. */
	static void perform(ServerPlayer player, int index, int how) {
		long now = player.level().getGameTime();
		LAST.put(player.getUUID(), now);
		if (index == BOW && how != BACKFIRE) {
			// (the ] wheel's own bow: its pose, its rustle, and a ruler's regard)
			Emotes.perform(player, Emotes.BOW);
		} else {
			player.setAttached(EXPRESSING, now << 8 | (long)index << 2 | how);
			ENDS.put(player.getUUID(), now + TICKS[index]);
		}
		sound(player, index, how);
		com.jaymoskitchen.pw.compat.KingdomsCompat.expressed(player, NAMES[index], TOPICS[index / PER_TOPIC], how);
	}

	/** Its sound (vanilla's, pitched for a person), louder for a strong one, sour for a backfire. */
	private static void sound(ServerPlayer player, int index, int how) {
		SoundEvent sound;
		float pitch;
		switch (NAMES[index]) {
			case "growl" -> {
				sound = SoundEvents.POLAR_BEAR_WARNING;
				pitch = 1.5F;
			}
			case "threaten" -> {
				sound = SoundEvents.PIGLIN_ANGRY;
				pitch = 1.3F;
			}
			case "knuckles" -> {
				sound = BlockSfx.breakOf(SoundEvents.BONE_BLOCK);
				pitch = 1.8F;
			}
			case "throat" -> {
				sound = SoundEvents.PLAYER_ATTACK_SWEEP;
				pitch = 1.6F;
			}
			case "roar" -> {
				sound = SoundEvents.RAVAGER_ROAR;
				pitch = 1.6F;
			}
			case "kiss", "wink" -> {
				sound = SoundEvents.AMETHYST_BLOCK_CHIME;
				pitch = "kiss".equals(NAMES[index]) ? 1.9F : 2.0F;
			}
			case "dance" -> {
				sound = SoundEvents.NOTE_BLOCK_BANJO.value();
				pitch = 1.2F;
			}
			case "chicken" -> {
				sound = com.jaymoskitchen.BlockSfx.get(SoundEvents.BABY_CHICKEN_SOUND_SET.ambientSound());
				pitch = 0.8F;
			}
			case "belch" -> {
				sound = SoundEvents.PLAYER_BURP;
				pitch = how == BACKFIRE ? 0.5F : 0.8F;
			}
			case "fart" -> {
				sound = SoundEvents.SLIME_SQUISH_SMALL;
				pitch = how == BACKFIRE ? 0.35F : 0.55F;
			}
			case "pray" -> {
				sound = SoundEvents.NOTE_BLOCK_CHIME.value();
				pitch = 0.7F;
			}
			case "follow_me", "beckon", "pose" -> {
				sound = SoundEvents.ARMOR_EQUIP_LEATHER.value();
				pitch = 1.2F;
			}
			default -> {
				// (flex, bow, curtsy, salute, kneel: a rustle of clothes)
				sound = SoundEvents.ARMOR_EQUIP_LEATHER.value();
				pitch = 0.9F;
			}
		}
		float volume = how == STRONG ? 1.1F : how == WEAK ? 0.5F : 0.8F;
		float p = pitch + (player.getRandom().nextFloat() - 0.5F) * 0.1F - (how == BACKFIRE ? 0.15F : 0.0F);
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, volume, p);
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Building>> it = BUILDING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Building> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !able(player)) {
				it.remove();
				continue;
			}
			if (player.level().getGameTime() - e.getValue().since >= GIVE_UP) {
				// held too long: it goes wrong by itself
				it.remove();
				perform(player, e.getValue().index, BACKFIRE);
			}
		}
		for (Iterator<Map.Entry<UUID, Long>> it = ENDS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
			} else if (player.level().getGameTime() >= e.getValue() || !player.isAlive()) {
				player.removeAttached(EXPRESSING);
				it.remove();
			}
		}
	}

	/** Which expression {@code player} is making, or -1. */
	public static int showing(Player player) {
		Long packed = player.getAttached(EXPRESSING);
		return packed == null ? -1 : (int)(packed >> 2 & 63L);
	}

	/** How {@code player}'s expression went ({@link #WEAK}, {@link #STRONG}, {@link #BACKFIRE}). */
	public static int how(Player player) {
		Long packed = player.getAttached(EXPRESSING);
		return packed == null ? WEAK : (int)(packed & 3L);
	}

	/** How far into their expression {@code player} is (ticks), or -1. */
	public static float showingTime(Player player, float partialTicks) {
		Long packed = player.getAttached(EXPRESSING);
		if (packed == null) {
			return -1.0F;
		}
		int i = (int)(packed >> 2 & 63L);
		float t = player.level().getGameTime() - (packed >> 8) + partialTicks;
		return i < TICKS.length && t >= 0.0F && t < TICKS[i] ? t : -1.0F;
	}

	/** The topic of expression {@code index} ({@link #TOPICS}), or null. */
	public static @Nullable String topic(int index) {
		return index < 0 || index >= NAMES.length ? null : TOPICS[index / PER_TOPIC];
	}
}
