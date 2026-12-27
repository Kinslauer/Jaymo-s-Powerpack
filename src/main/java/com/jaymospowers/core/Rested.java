package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterSites;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Training pays off in your sleep (Andy, 2026-12-26: "every training method should only give gains while you sleep, to further
 * incentivizse that, goes for everyone that can benefit from trainining"). Whatever a training method would have given is put by here
 * ({@link #bank}) and comes all at once on waking from a night's sleep; a night on the floor by a fire brings half and keeps the rest
 * for the next, one away from a fire brings none ({@link NightRest}). Each thing trained holds a day's worth at the most
 * ({@link #kind}): past that more work teaches nothing until you have slept.
 * <p>
 * What is had by living with a power (a point a minute), by levels, quests and gifts is no training and comes as it always did.
 * Kingdoms puts its own training by here too, by reflection ({@link #bank}, {@link #kind}, {@link #waiting}).
 */
public final class Rested {
	/** One sort of training: the most of it that can wait for the night, whether it comes in whole points, and what pays it out. */
	private record Kind(float most, boolean whole, BiConsumer<ServerPlayer, Map.Entry<String, Float>> pays) {
	}

	/** What waits for the night, by {@code kind} or {@code kind/which}. Saved, kept through death; its player sees it. */
	public static final AttachmentType<Map<String, Float>> WAITING = AttachmentRegistry.create(JaymosPowers.id("training_waiting"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.FLOAT)).copyOnDeath()
			.syncWith(ByteBufCodecs.<io.netty.buffer.ByteBuf, String, Float, Map<String, Float>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.FLOAT), AttachmentSyncPredicate.targetOnly()));

	private static final Map<String, Kind> KINDS = new HashMap<>();
	/** The overworld clock when each sleeper lay down. */
	private static final Map<ServerPlayer, Long> LAY_DOWN = new WeakHashMap<>();
	/** Who has been told since they last slept that a day's worth is in. */
	private static final Set<UUID> TOLD = new HashSet<>();

	private Rested() {
	}

	public static void init() {
		EntitySleepEvents.START_SLEEPING.register((entity, pos) -> {
			if (entity instanceof ServerPlayer player) {
				LAY_DOWN.put(player, player.level().getOverworldClockTime());
			}
		});
		EntitySleepEvents.STOP_SLEEPING.register((entity, pos) -> {
			if (entity instanceof ServerPlayer player) {
				Long from = LAY_DOWN.remove(player);
				if (from != null && player.isAlive() && player.level().getOverworldClockTime() - from >= com.jaymospowers.core.wounds.PartStrain.NIGHT_TICKS) {
					slept(player, NightRest.strength(player));
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TOLD.clear());
	}

	/**
	 * A sort of training, {@code id}: at most {@code most} of each {@code id/which} waits for the night, in {@code whole} points or not,
	 * and {@code pays} is given the {@code which} ("" for none) and how much of it came.
	 */
	public static void kind(String id, float most, boolean whole, BiConsumer<ServerPlayer, Map.Entry<String, Float>> pays) {
		KINDS.put(id, new Kind(most, whole, pays));
	}

	private static @Nullable Kind of(String id) {
		int slash = id.indexOf('/');
		return KINDS.get(slash < 0 ? id : id.substring(0, slash));
	}

	/** The most of {@code id} that can wait: a day's worth, more in the Time Chamber, where a day is longer. */
	private static float most(Player player, Kind kind) {
		return kind.most() * (player.level().dimension() == ZFighterSites.TIME_CHAMBER ? ZFighterSites.CHAMBER_TRAINING : 1.0F);
	}

	/** Puts {@code amount} of {@code id} ({@code kind} or {@code kind/which}) by for {@code player}'s next night's sleep. */
	public static void bank(ServerPlayer player, String id, float amount) {
		Kind kind = of(id);
		if (kind == null || !(amount > 0.0F)) {
			return;
		}
		Map<String, Float> had = player.getAttachedOrElse(WAITING, Map.of());
		float before = had.getOrDefault(id, 0.0F), after = Math.min(Math.max(before, most(player, kind)), before + amount);
		if (after > before) {
			Map<String, Float> now = new HashMap<>(had);
			now.put(id, after);
			player.setAttached(WAITING, Map.copyOf(now));
		} else if (TOLD.add(player.getUUID())) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.training.enough").withStyle(ChatFormatting.GRAY));
		}
	}

	/** How much of {@code id} waits for {@code player}'s next night's sleep. Works on both sides. */
	public static float waiting(Player player, String id) {
		return player.getAttachedOrElse(WAITING, Map.of()).getOrDefault(id, 0.0F);
	}

	/** Everything that waits for {@code player}'s next night's sleep, by {@code kind} or {@code kind/which}. Works on both sides. */
	public static Map<String, Float> all(Player player) {
		return player.getAttachedOrElse(WAITING, Map.of());
	}

	/** How much of a day's worth of {@code id} waits (0 to 1, or -1 for a kind this side doesn't know). Works on both sides. */
	public static float share(Player player, String id) {
		Kind kind = of(id);
		return kind == null ? -1.0F : Math.min(1.0F, waiting(player, id) / most(player, kind));
	}

	/** What waits of {@code id} is gone (the power it was for is another now). */
	static void forget(ServerPlayer player, String id) {
		Map<String, Float> had = player.getAttachedOrElse(WAITING, Map.of());
		if (had.containsKey(id)) {
			Map<String, Float> now = new HashMap<>(had);
			now.remove(id);
			player.setAttached(WAITING, Map.copyOf(now));
		}
	}

	/** {@code player} has slept a night worth {@code strength} (1 in a bed): that share of what waits is theirs. */
	public static void slept(ServerPlayer player, float strength) {
		Map<String, Float> had = player.getAttachedOrElse(WAITING, Map.of());
		if (had.isEmpty() || strength <= 0.0F) {
			return;
		}
		TOLD.remove(player.getUUID());
		Map<String, Float> left = new HashMap<>(), due = new HashMap<>();
		for (Map.Entry<String, Float> entry : had.entrySet()) {
			Kind kind = of(entry.getKey());
			float pay = kind == null ? 0.0F : entry.getValue() * Math.min(1.0F, strength);
			if (kind != null && kind.whole()) {
				pay = (float)Math.floor(pay + 1.0E-3F);
			}
			if (pay > 0.0F) {
				due.put(entry.getKey(), pay);
			}
			if (entry.getValue() - pay > 1.0E-3F) {
				left.put(entry.getKey(), entry.getValue() - pay);
			}
		}
		// (taken off first, so nothing is ever paid twice)
		if (left.isEmpty()) {
			player.removeAttached(WAITING);
		} else {
			player.setAttached(WAITING, Map.copyOf(left));
		}
		if (due.isEmpty()) {
			return;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.training.rested").withStyle(ChatFormatting.GREEN));
		due.forEach((id, pay) -> {
			int slash = id.indexOf('/');
			try {
				of(id).pays().accept(player, Map.entry(slash < 0 ? "" : id.substring(slash + 1), pay));
			} catch (RuntimeException | LinkageError e) {
				JaymosPowers.LOGGER.error("Training {} could not be paid out", id, e);
			}
		});
	}
}
