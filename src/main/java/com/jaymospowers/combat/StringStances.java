package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Stances: saved strings (Andy, 2026-12-12: "There shoukd be a new stance skill on the wheel that you save strings to, and
 * you can swap between saved stances as move loadouts. Putting it in the ] menu allows for it to swap mid fight."). A stance
 * is a copy of every string picked ({@link StringPicks#PICKS}: each weapon kind's, each boxing style's, a Z Fighter's
 * hands), kept in one of {@link #MAX} places. The ] wheel's Stances slot opens a small wheel of them
 * ({@code client.combat.StanceWheelScreen}): an empty place takes your strings as they are, a saved one puts its strings
 * back in place of yours, mid fight too (the next blow throws them, the string goes on where it was), and a tap of ]
 * goes on to the next saved stance. The Strings and Styles tab has the same, as a page.
 * <p>
 * Stances outlast a death; the stance worn last ({@link #WORN}) is worn again on the way back, so your strings come back
 * with it. Nothing is checked on the way in: each blow already checks its pick against what's in hand
 * ({@link StringPicks#picked} and its kin), so a stance saved with a weapon you've lost the means to pick throws defaults.
 */
public final class StringStances {
	/** How many stances can be kept. */
	public static final int MAX = 4;
	/** What a {@link Use} does with its place. */
	public static final int SAVE = 0, WEAR = 1, CLEAR = 2;
	/** No stance worn. */
	public static final int NONE = -1;

	private static final StreamCodec<ByteBuf, Map<String, List<Integer>>> PICKS_SYNC = ByteBufCodecs.<ByteBuf, String, List<Integer>, Map<String, List<Integer>>>map(
		HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()));

	/** Each player's stances, by place ("0" to "3"): a copy of their picks when saved. Saved, kept through death; the owner's client sees it. */
	public static final AttachmentType<Map<String, Map<String, List<Integer>>>> SAVED = AttachmentRegistry.create(JaymosPowers.id("string_stances"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()))).copyOnDeath()
			.syncWith(ByteBufCodecs.<ByteBuf, String, Map<String, List<Integer>>, Map<String, Map<String, List<Integer>>>>map(HashMap::new,
				ByteBufCodecs.STRING_UTF8, PICKS_SYNC), AttachmentSyncPredicate.targetOnly()));

	/** The place of the stance each player wore last ({@link #NONE} for none). Saved, kept through death; the owner's client sees it. */
	public static final AttachmentType<Integer> WORN = AttachmentRegistry.create(JaymosPowers.id("string_stance_worn"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** Client to server: {@link #SAVE}, {@link #WEAR} or {@link #CLEAR} the stance at {@code place}. */
	public record Use(int action, int place) implements CustomPacketPayload {
		public static final Type<Use> TYPE = new Type<>(JaymosPowers.id("string_stance"));
		public static final StreamCodec<ByteBuf, Use> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Use::action, ByteBufCodecs.VAR_INT, Use::place, Use::new);

		@Override
		public Type<Use> type() {
			return TYPE;
		}
	}

	private StringStances() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, ctx) -> use(ctx.player(), payload.action(), payload.place()));
		// the stance worn last comes back with you, and your strings with it
		ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> {
			int worn = worn(now);
			Map<String, List<Integer>> stance = stance(now, worn);
			if (!alive && stance != null) {
				now.setAttached(StringPicks.PICKS, Map.copyOf(stance));
			}
		});
	}

	/** {@code player}'s stance at {@code place}, or null where none is saved. Either side. */
	public static @Nullable Map<String, List<Integer>> stance(Player player, int place) {
		return place < 0 || place >= MAX ? null : player.getAttachedOrElse(SAVED, Map.of()).get(Integer.toString(place));
	}

	/** The place of the stance {@code player} wore last, or {@link #NONE}. Either side. */
	public static int worn(Player player) {
		int worn = player.getAttachedOrElse(WORN, NONE);
		return stance(player, worn) != null ? worn : NONE;
	}

	/** How many strings the stance at {@code place} holds (0 for none saved, or one saved with nothing picked). Either side. */
	public static int strings(Player player, int place) {
		Map<String, List<Integer>> stance = stance(player, place);
		// (a manner kept with the strings is no string: Manners)
		return stance == null ? 0 : (int) stance.keySet().stream().filter(key -> !key.startsWith(Manners.KEY)).count();
	}

	/** The next saved stance after the one worn, going round, or {@link #NONE} with none saved. Either side. */
	public static int next(Player player) {
		int from = worn(player);
		for (int step = 1; step <= MAX; step++) {
			int place = Math.floorMod(from + step, MAX);
			if (stance(player, place) != null) {
				return place;
			}
		}
		return NONE;
	}

	private static void use(ServerPlayer player, int action, int place) {
		if (place < 0 || place >= MAX || !player.isAlive()) {
			return;
		}
		String key = Integer.toString(place);
		Map<String, Map<String, List<Integer>>> all = new HashMap<>(player.getAttachedOrElse(SAVED, Map.of()));
		Component name = Component.translatable("screen.jaymospowers.stance_wheel.slot", place + 1);
		switch (action) {
			case SAVE -> {
				all.put(key, Map.copyOf(player.getAttachedOrElse(StringPicks.PICKS, Map.of())));
				player.setAttached(SAVED, Map.copyOf(all));
				player.setAttached(WORN, place);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.stance.saved", name));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.0F);
			}
			case WEAR -> {
				Map<String, List<Integer>> stance = all.get(key);
				if (stance == null) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.stance.empty", name));
					return;
				}
				player.setAttached(StringPicks.PICKS, Map.copyOf(stance));
				player.setAttached(WORN, place);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.stance.worn", name));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.7F,
					0.9F + place * 0.08F);
			}
			case CLEAR -> {
				if (all.remove(key) == null) {
					return;
				}
				player.setAttached(SAVED, Map.copyOf(all));
				if (player.getAttachedOrElse(WORN, NONE) == place) {
					player.setAttached(WORN, NONE);
				}
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.stance.cleared", name));
			}
			default -> {
			}
		}
	}
}
