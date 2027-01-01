package com.jaymoskingdoms.fight.combat;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Struggling free of a hold that had none of its own (a net, webs and roots, a hold spell, a clear cube's insides). While a
 * player is in one, their client sends a {@link Heave} on every fresh press of jump, sneak or a walk key, and on every swing
 * at nothing; one heave counts each {@link #GAP} ticks. Each hold ({@link #add}) keeps its own {@link Tear} and says how many
 * heaves it takes ({@link #needed}); the player sees a {@link Bar} in the HUD focus band. The hold's old ways out still work
 * alongside.
 */
public final class Struggles {
	/** At most one heave counts in this many ticks. */
	public static final int GAP = 4;
	/** Left alone this long (ticks), a tear slips back one heave, and another every {@link #SLIP_EVERY} ticks after. */
	static final int SLIP_AFTER = 20, SLIP_EVERY = 10;

	/** What a player is struggling against (its bar's words). */
	public enum Kind {
		NET, WEB, HELD, SWALLOWED;

		/** The bar's line, {@code hud.jaymoskingdoms.struggle.<kind>}. */
		public String key() {
			return "hud.jaymoskingdoms.struggle." + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** A player's struggle bar: against what ({@link Kind} ordinal) and how far torn, 0 to 100. */
	public record Bar(int kind, int torn) {
		public static final StreamCodec<io.netty.buffer.ByteBuf, Bar> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Bar::kind,
			ByteBufCodecs.VAR_INT, Bar::torn, Bar::new);

		public Kind what() {
			Kind[] all = Kind.values();
			return all[Math.floorMod(kind, all.length)];
		}
	}

	/** Present only while a player struggles against something, synced to them for the bar (and so their client sends heaves). */
	public static final AttachmentType<Bar> BAR = AttachmentRegistry.create(JaymosKingdoms.id("struggle_bar"),
		b -> b.syncWith(Bar.CODEC, AttachmentSyncPredicate.targetOnly()));

	/**
	 * Until when (game time) a player's client sends heaves for a hold that draws its own bar or line (a pin, a rope, fangs),
	 * synced to them. Kept topped up by {@link #listen} while the hold lasts; it runs out by itself after.
	 */
	public static final AttachmentType<Long> HEAVING = AttachmentRegistry.create(JaymosKingdoms.id("struggle_heaving"),
		b -> b.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
	/** How far ahead {@link #listen} keeps a player's heaving open (ticks). */
	static final int LISTEN = 40;

	/** Player → server: a heave against whatever holds them. */
	public record Heave() implements CustomPacketPayload {
		public static final Type<Heave> TYPE = new Type<>(JaymosKingdoms.id("struggle_heave"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Heave> CODEC = StreamCodec.unit(new Heave());

		@Override
		public Type<Heave> type() {
			return TYPE;
		}
	}

	/** A hold a player can struggle against: true if it took the heave ({@code player} is in it). */
	@FunctionalInterface
	public interface Hold {
		boolean heave(ServerPlayer player, long now);
	}

	/** One struggle's count of heaves. */
	public static final class Tear {
		public int heaves;
		long lastHeave = Long.MIN_VALUE / 2, lastSlip;

		/** Counts a heave at {@code now}. */
		public void heave(long now) {
			heaves++;
			lastHeave = now;
			lastSlip = now;
		}

		/** Left alone, the tear slips back a heave at a time; true if it slipped. */
		public boolean slip(long now) {
			if (heaves > 0 && now - lastHeave >= SLIP_AFTER && now - lastSlip >= SLIP_EVERY) {
				heaves--;
				lastSlip = now;
				return true;
			}
			return false;
		}
	}

	private static final List<Hold> HOLDS = new ArrayList<>();
	private static final Map<Player, Long> LAST = new WeakHashMap<>();

	private Struggles() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Heave.TYPE, Heave.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Heave.TYPE, (payload, context) -> heave(context.player()));
	}

	/** Adds a hold that players can struggle against (the first that takes a heave gets it). */
	public static void add(Hold hold) {
		HOLDS.add(hold);
	}

	private static void heave(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator()) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = LAST.get(player);
		if (last != null && now - last < GAP && now >= last) {
			return;
		}
		for (Hold hold : HOLDS) {
			if (hold.heave(player, now)) {
				LAST.put(player, now);
				return;
			}
		}
	}

	/** Heaves that break a hold for {@code player}: {@code most} with none of {@code save}'s stat, down to {@code least} at the top. */
	public static int needed(Player player, Saves.Kind save, int most, int least) {
		return Math.round(most - (most - least) * Saves.share(player, save.stat));
	}

	/** Shows {@code player} their bar against {@code kind}, {@code heaves} of {@code needed} (sent only when it changes). */
	public static void show(Player player, Kind kind, int heaves, int needed) {
		Bar bar = new Bar(kind.ordinal(), Math.min(100, Math.round(100.0F * heaves / Math.max(1, needed))));
		if (!bar.equals(player.getAttached(BAR))) {
			player.setAttached(BAR, bar);
		}
	}

	/** Keeps {@code player}'s client sending heaves a little longer (call each tick while a hold with its own bar has them). */
	public static void listen(Player player) {
		long now = player.level().getGameTime();
		Long until = player.getAttached(HEAVING);
		if (until == null || until - now < LISTEN / 2) {
			player.setAttached(HEAVING, now + LISTEN);
		}
	}

	/** Takes {@code player}'s bar away if it is against {@code kind}. */
	public static void hide(Player player, Kind kind) {
		Bar bar = player.getAttached(BAR);
		if (bar != null && bar.what() == kind) {
			player.removeAttached(BAR);
		}
	}
}
