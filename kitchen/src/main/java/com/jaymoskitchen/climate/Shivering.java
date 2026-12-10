package com.jaymoskitchen.climate;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.JaymosKitchen;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * Shivering and frostbite (Andy, 2026-12-08: "add shivering fov from cold, 10s into shiver take slow frostbite damage").
 * From {@link BodyHeat#CHILLY} you shiver lightly, from {@link BodyHeat#FREEZING} hard ({@link #LIGHT}, {@link #HARD}).
 * Everyone sees it ({@link #SHIVER}, synced to all): your own view twitches in short bursts and trembles side to side
 * ({@code ShiverView}), and your arms and shoulders tremble on your body ({@code ShiverPose}); in a hard shiver your teeth
 * chatter, loud enough for anyone near to hear ({@link #CHATTER_EVERY}).
 * <p>
 * {@link #FROSTBITE_AFTER} seconds into a hard shiver, frostbite starts: half a heart every {@link #SLOWEST} seconds,
 * quickening to every {@link #FASTEST} at {@link BodyHeat#FROSTBITE} and below. It keeps hurting a downed body (Andy's
 * pick: someone has to carry you in out of the cold). The count starts again only once you've been out of the hard
 * shiver for {@link #RESET_AFTER} seconds, so a moment by a fire doesn't reset it but real warming does. The frosted
 * screen and slowed steps of freezing ({@link BodyHeat#tick}) stay as they are.
 */
public final class Shivering {
	/** Not shivering, a light shiver, a hard shiver: the values of {@link #SHIVER}. */
	public static final int NONE = 0, LIGHT = 1, HARD = 2;
	/** Seconds into a hard shiver before frostbite; seconds out of it before that count starts again. */
	static final int FROSTBITE_AFTER = 10, RESET_AFTER = 5;
	/** Seconds between frostbite's hurts: at the start of a hard shiver, and at {@link BodyHeat#FROSTBITE} and below. */
	static final float SLOWEST = 6.0F, FASTEST = 3.0F;
	/** Each frostbite hurt: half a heart. */
	static final float HURT = 1.0F;
	/** Teeth chatter rolls once in this many seconds on average, in a hard shiver. */
	static final int CHATTER_EVERY = 3;

	/** How hard someone shivers ({@link #NONE}, {@link #LIGHT}, {@link #HARD}): synced to everyone, for the view and the body. */
	public static final AttachmentType<Integer> SHIVER = AttachmentRegistry.create(JaymosKitchen.id("shiver"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Teeth chattering: jaymoskitchen:climate.chatter ({@code tools/gen_cold_thirst_sounds.py}). */
	public static SoundEvent CHATTER;

	/** Seconds in the hard shiver so far, and seconds out of it since. */
	private static final Map<UUID, Integer> HARD_SECONDS = new HashMap<>(), OUT_SECONDS = new HashMap<>();
	/** Frostbite owed, in hurts: a hurt lands each time it reaches 1. */
	private static final Map<UUID, Float> OWED = new HashMap<>();

	private Shivering() {
	}

	static void register() {
		Identifier chatter = JaymosKitchen.id("climate.chatter");
		CHATTER = Registry.register(BuiltInRegistries.SOUND_EVENT, chatter, SoundEvent.createVariableRangeEvent(chatter));
	}

	/** How hard {@code player} shivers. Both sides. */
	public static int of(Player player) {
		return player.getAttachedOrElse(SHIVER, NONE);
	}

	/** How hard a body at {@code body} heat shivers. */
	static int level(float body) {
		return body <= BodyHeat.FREEZING ? HARD : body <= BodyHeat.CHILLY ? LIGHT : NONE;
	}

	/** Every second, after the body has moved ({@link BodyHeat#second}); {@code temperate} places hold you comfortable. */
	static void second(ServerPlayer player, float body, boolean temperate) {
		UUID id = player.getUUID();
		int shiver = temperate || player.isCreative() || player.isSpectator() ? NONE : level(body);
		if (shiver != of(player)) {
			if (shiver == NONE) {
				player.removeAttached(SHIVER);
			} else {
				player.setAttached(SHIVER, shiver);
			}
		}
		if (shiver != HARD) {
			if (!HARD_SECONDS.containsKey(id)) {
				return;
			}
			int out = OUT_SECONDS.merge(id, 1, Integer::sum);
			if (out >= RESET_AFTER) {
				OUT_SECONDS.remove(id);
				HARD_SECONDS.remove(id);
				OWED.remove(id);
			}
			return;
		}
		OUT_SECONDS.remove(id);
		int hard = HARD_SECONDS.merge(id, 1, Integer::sum);
		ServerLevel level = player.level();
		if (player.getRandom().nextInt(CHATTER_EVERY) == 0 && !player.isUnderWater()) {
			// teeth knocking together, heard by anyone near
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), CHATTER, SoundSource.PLAYERS,
				0.45F, 0.95F + player.getRandom().nextFloat() * 0.1F);
		}
		if (hard < FROSTBITE_AFTER) {
			return;
		}
		// the first hurt lands as frostbite starts; then one every SLOWEST seconds, down to FASTEST in the deepest cold
		float deep = KMth.clamp((BodyHeat.FREEZING - body) / (BodyHeat.FREEZING - BodyHeat.FROSTBITE), 0.0F, 1.0F);
		float every = Mth.lerp(deep, SLOWEST, FASTEST);
		float owed = hard == FROSTBITE_AFTER ? 1.0F : OWED.getOrDefault(id, 0.0F) + 1.0F / every;
		if (owed >= 1.0F) {
			owed -= 1.0F;
			// downed or not: a body left lying in the cold keeps freezing
			player.hurtServer(level, player.damageSources().freeze(), HURT);
		}
		OWED.put(id, owed);
	}

	static void forget(UUID id) {
		HARD_SECONDS.remove(id);
		OUT_SECONDS.remove(id);
		OWED.remove(id);
	}
}
