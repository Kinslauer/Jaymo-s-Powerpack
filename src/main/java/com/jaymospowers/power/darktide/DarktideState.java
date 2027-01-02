package com.jaymospowers.power.darktide;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * Darktide's attachments (every one of them is declared here, so {@code JaymosPowers.registerAttachments()} loads this
 * one class):
 * <ul>
 * <li>{@link #SAVE}: saved, kept through death, server only: katana parries toward ascension, stored shadows, the
 * real items Tide Arms put away, and until when the corruption is cured;</li>
 * <li>{@link #HUD}: the owner's HUD (Flow, cooldowns, empowerment, Veil, Tide Arms...), synced to the owner only;</li>
 * <li>{@link #GUARD}: when the guard went up (game time), synced to everyone for the pose;</li>
 * <li>{@link #MOVE}: the move being played (strikes, stances, reels), synced to everyone for the pose;</li>
 * <li>{@link #STUN}, {@link #CRIPPLE}: until when a creature is stunned / crippled (crawling), synced to everyone;</li>
 * <li>{@link #VEIL}: the veil is up and hides the name tag (synced to everyone);</li>
 * <li>{@link #CURED}: the corruption is cured for now (synced to everyone, for the name and the HUD);</li>
 * <li>{@link #RISEN}: a risen shadow (Necromancy), synced to everyone so it's drawn dark;</li>
 * <li>{@link #HOLLOW}: (0.11.103) a harvested villager raised as itself, back at its own life: saved, synced to everyone so
 * it's drawn ashen;</li>
 * <li>{@link #SHADE}: a user walking as their own shadow after dying at night (until the next nightfall), synced to everyone so they're drawn dark.</li>
 * </ul>
 */
public final class DarktideState {
	/** Ability slots for cooldowns. */
	public static final int STRIKE = 0, POUNCE = 1, CRESCENT = 2, INK_CROSS = 3, BARRAGE = 4, UNDERTOW = 5, BLACK_TIDE = 6, DASH = 7,
		GEDAN = 8, ARMS = 9, DROWN = 10, RAISE = 11, MAELSTROM = 12, SLOTS = 13;

	/** Tide Arms: what's conjured. */
	public static final int ARMS_BARE = 0, ARMS_DAGGERS = 1, ARMS_KATANA = 2, ARMS_FISTS = 3, ARMS_TRIDENT = 4;

	/**
	 * Saved: katana parries counted toward ascension, stored shadows (entity type ids; a villager's is its whole saved data, so it rises as itself), Tide Arms' stored items and slot,
	 * the overworld clock time the cure lasts until (the next nightfall; 0: corrupted), the overworld clock time a shade
	 * (died at night and came back as their shadow, {@link DarktideShade}) is flesh again (0: not a shade), and the Flow
	 * they had (written every few seconds, so it's there after a relog).
	 */
	public record Save(int parries, List<String> shadows, ItemContainerContents stored, int storedSlot, long curedUntil, long shadeUntil, int flow) {
		public static final Save NONE = new Save(0, List.of(), ItemContainerContents.EMPTY, -1, 0L, 0L, 0);
		public static final Codec<Save> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.optionalFieldOf("parries", 0).forGetter(Save::parries),
				Codec.STRING.listOf().optionalFieldOf("shadows", List.of()).forGetter(Save::shadows),
				ItemContainerContents.CODEC.optionalFieldOf("stored", ItemContainerContents.EMPTY).forGetter(Save::stored),
				Codec.INT.optionalFieldOf("stored_slot", -1).forGetter(Save::storedSlot),
				Codec.LONG.optionalFieldOf("cured_until", 0L).forGetter(Save::curedUntil),
				Codec.LONG.optionalFieldOf("shade_until", 0L).forGetter(Save::shadeUntil),
				Codec.INT.optionalFieldOf("flow", 0).forGetter(Save::flow))
			.apply(i, Save::new));

		Save withParries(int value) {
			return new Save(value, shadows, stored, storedSlot, curedUntil, shadeUntil, flow);
		}

		Save withShadows(List<String> value) {
			return new Save(parries, List.copyOf(value), stored, storedSlot, curedUntil, shadeUntil, flow);
		}

		Save withStored(ItemContainerContents value, int slot) {
			return new Save(parries, shadows, value, slot, curedUntil, shadeUntil, flow);
		}

		Save withCuredUntil(long value) {
			return new Save(parries, shadows, stored, storedSlot, value, shadeUntil, flow);
		}

		Save withFlow(int value) {
			return new Save(parries, shadows, stored, storedSlot, curedUntil, shadeUntil, value);
		}

		Save withShadeUntil(long value) {
			return new Save(parries, shadows, stored, storedSlot, curedUntil, value, flow);
		}
	}

	/** What the owner's HUD shows. Cooldown ends are game times; lengths are for the chips' shading. */
	public record Hud(int flow, long[] until, int[] length, long empoweredUntil, boolean veil, int arms, int shadows, int parries,
			long guardLockedUntil, int risen) {
		public static final Hud NONE = new Hud(0, new long[SLOTS], new int[SLOTS], 0L, false, 0, 0, 0, 0L, 0);
		public static final StreamCodec<ByteBuf, Hud> STREAM_CODEC = StreamCodec.of((buf, hud) -> {
			ByteBufCodecs.VAR_INT.encode(buf, hud.flow);
			for (int i = 0; i < SLOTS; i++) {
				ByteBufCodecs.VAR_LONG.encode(buf, hud.until[i]);
				ByteBufCodecs.VAR_INT.encode(buf, hud.length[i]);
			}
			ByteBufCodecs.VAR_LONG.encode(buf, hud.empoweredUntil);
			ByteBufCodecs.BOOL.encode(buf, hud.veil);
			ByteBufCodecs.VAR_INT.encode(buf, hud.arms);
			ByteBufCodecs.VAR_INT.encode(buf, hud.shadows);
			ByteBufCodecs.VAR_INT.encode(buf, hud.parries);
			ByteBufCodecs.VAR_LONG.encode(buf, hud.guardLockedUntil);
			ByteBufCodecs.VAR_INT.encode(buf, hud.risen);
		}, buf -> {
			int flow = ByteBufCodecs.VAR_INT.decode(buf);
			long[] until = new long[SLOTS];
			int[] length = new int[SLOTS];
			for (int i = 0; i < SLOTS; i++) {
				until[i] = ByteBufCodecs.VAR_LONG.decode(buf);
				length[i] = ByteBufCodecs.VAR_INT.decode(buf);
			}
			return new Hud(flow, until, length, ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.BOOL.decode(buf),
				ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
				ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf));
		});

		public long cooldownLeft(int slot, long now) {
			return Math.max(0L, until[slot] - now);
		}

		boolean same(Hud other) {
			return flow == other.flow && java.util.Arrays.equals(until, other.until) && java.util.Arrays.equals(length, other.length)
				&& empoweredUntil == other.empoweredUntil && veil == other.veil && arms == other.arms && shadows == other.shadows
				&& parries == other.parries && guardLockedUntil == other.guardLockedUntil && risen == other.risen;
		}
	}

	/** A move being played on an entity (see {@link DarktideMove}): which, since when (game time), for how long, and a variant. */
	public record Move(int kind, long start, int duration, int variant) {
		public static final StreamCodec<ByteBuf, Move> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Move::kind,
			ByteBufCodecs.VAR_LONG, Move::start,
			ByteBufCodecs.VAR_INT, Move::duration,
			ByteBufCodecs.VAR_INT, Move::variant,
			Move::new);
	}

	public static final AttachmentType<Save> SAVE = AttachmentRegistry.create(JaymosPowers.id("darktide_save"),
		builder -> builder.persistent(Save.CODEC).copyOnDeath());
	public static final AttachmentType<Hud> HUD = AttachmentRegistry.create(JaymosPowers.id("darktide_hud"),
		builder -> builder.syncWith(Hud.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));
	public static final AttachmentType<Long> GUARD = AttachmentRegistry.create(JaymosPowers.id("darktide_guard"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Move> MOVE = AttachmentRegistry.create(JaymosPowers.id("darktide_move"),
		builder -> builder.syncWith(Move.STREAM_CODEC, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Long> STUN = AttachmentRegistry.create(JaymosPowers.id("darktide_stun"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Long> CRIPPLE = AttachmentRegistry.create(JaymosPowers.id("darktide_cripple"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Boolean> VEIL = AttachmentRegistry.create(JaymosPowers.id("darktide_veil"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Boolean> CURED = AttachmentRegistry.create(JaymosPowers.id("darktide_cured"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Integer> RISEN = AttachmentRegistry.create(JaymosPowers.id("darktide_risen"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	public static final AttachmentType<Boolean> HOLLOW = AttachmentRegistry.create(JaymosPowers.id("darktide_hollow"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** The tide a user stands at ({@link DarktideFlow#HIGH} or {@link DarktideFlow#SPRING}; absent at ebb), synced to everyone for the look. */
	public static final AttachmentType<Integer> TIDE = AttachmentRegistry.create(JaymosPowers.id("darktide_tide"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/**
	 * Until when (game time) the tide's pool lies at a user's feet: from a move's start or an attack, for
	 * {@link #POOL_FADE} ticks after the last one ({@code DarktidePower#stir}). Synced to everyone for the look.
	 */
	public static final AttachmentType<Long> POOLED = AttachmentRegistry.create(JaymosPowers.id("darktide_pooled"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** Until when (game time) the eyes stay lit by something that isn't a move of its own: the Maelstrom, its mode, the surf. Synced to everyone. */
	public static final AttachmentType<Long> EYES = AttachmentRegistry.create(JaymosPowers.id("darktide_eyes"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** The feet pool lasts this long after the last move or attack (ticks), the last {@link #POOL_SHRINK} of it shrinking away. */
	public static final int POOL_FADE = 40, POOL_SHRINK = 12;

	/** The mirror shade is up beside this user ({@code DarktideMirror}). Synced to everyone, who draw it. */
	public static final AttachmentType<Boolean> MIRROR = AttachmentRegistry.create(JaymosPowers.id("darktide_mirror"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Where the mirror shade stands beside its user: this far to the right and this far back (blocks). Both sides. */
	public static final double MIRROR_SIDE = 1.3, MIRROR_BACK = 0.6;

	public static final AttachmentType<Boolean> SHADE = AttachmentRegistry.create(JaymosPowers.id("darktide_shade"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** When someone went under with Undertow held ({@link DarktideUnder}): sinking, then a pool on the ground. Synced to everyone. */
	public static final AttachmentType<Long> UNDER = AttachmentRegistry.create(JaymosPowers.id("darktide_under"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** Dragged under by someone, or in someone's bucket ({@link DarktideUnder.Held}). Synced to everyone. */
	public static final AttachmentType<DarktideUnder.Held> HELD = AttachmentRegistry.create(JaymosPowers.id("darktide_held"),
		builder -> builder.syncWith(DarktideUnder.Held.STREAM_CODEC, AttachmentSyncPredicate.all()));

	private DarktideState() {
	}

	public static Hud hud(Entity player) {
		Hud hud = player.getAttached(HUD);
		return hud == null ? Hud.NONE : hud;
	}

	public static Save save(Entity player) {
		Save save = player.getAttached(SAVE);
		return save == null ? Save.NONE : save;
	}

	static List<String> mutable(List<String> list) {
		return new ArrayList<>(list);
	}
}
