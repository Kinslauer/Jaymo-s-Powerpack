package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

/**
 * Getting used to where you live (Andy's Cold Sweat picks, 2026-12-24; Cold Sweat's acclimation idea, by Mikul, written
 * afresh on our body heat). Time spent where the air itself is cold lets the cold take a little less off you, and time
 * where it is hot does the same for the heat: up to {@link #MOST} body heat each way, reached after about
 * {@link #FULL_SECONDS} seconds of it (three in-game days). In mild air both wear off at half that speed, and in the other
 * extreme twice as fast, so someone settled in the snow feels a desert harder than a traveller would.
 * <p>
 * Read from the place's own push ({@link BodyHeat.Heat#air}: before clothes, meals and drinks), so a fur coat doesn't
 * stop you getting used to the cold. Kept through death (the body is still yours); a brand-new character starts again
 * ({@link BodyHeat#newCharacter}).
 */
public final class Acclimation {
	/** The most the cold (or the heat) can be eased, in body heat. */
	static final float MOST = 12.0F;
	/** Seconds of cold (or hot) air to get fully used to it. */
	static final float FULL_SECONDS = 3.0F * 20 * 60;
	/** The place's own push past this counts as cold (or, positive, hot) air to get used to. */
	static final float COLD_AIR = -25.0F, HOT_AIR = 25.0F;
	/** How fast it wears off in mild air, and in the other extreme, as shares of the speed it comes. */
	static final float MILD_FADE = 0.5F, OPPOSITE_FADE = 2.0F;

	/** How used to the cold and to the heat someone is, each 0 to {@link #MOST}. */
	public record Used(float cold, float heat) {
		static final Codec<Used> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.fieldOf("cold").forGetter(Used::cold),
			Codec.FLOAT.fieldOf("heat").forGetter(Used::heat)
		).apply(i, Used::new));
		static final Used NONE = new Used(0.0F, 0.0F);
	}

	public static final AttachmentType<Used> USED = AttachmentRegistry.create(JaymosKitchen.id("acclimation"),
		builder -> builder.persistent(Used.CODEC).copyOnDeath());

	private Acclimation() {
	}

	static Used of(ServerPlayer player) {
		return player.getAttachedOrElse(USED, Used.NONE);
	}

	/** A second in the place whose own push is {@code air}: a little more used to it, or a little less. */
	static void second(ServerPlayer player, float air) {
		Used was = of(player);
		float step = MOST / FULL_SECONDS;
		float cold = was.cold(), heat = was.heat();
		if (air <= COLD_AIR) {
			cold += step;
			heat -= step * OPPOSITE_FADE;
		} else if (air >= HOT_AIR) {
			heat += step;
			cold -= step * OPPOSITE_FADE;
		} else {
			cold -= step * MILD_FADE;
			heat -= step * MILD_FADE;
		}
		cold = Mth.clamp(cold, 0.0F, MOST);
		heat = Mth.clamp(heat, 0.0F, MOST);
		if (cold == was.cold() && heat == was.heat()) {
			return;
		}
		if (cold == 0.0F && heat == 0.0F) {
			player.removeAttached(USED);
		} else {
			player.setAttached(USED, new Used(cold, heat));
		}
		// a line once each way when you're fully used to it
		if (cold >= MOST && was.cold() < MOST) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.body_heat.used_to_cold").withStyle(ChatFormatting.AQUA));
		} else if (heat >= MOST && was.heat() < MOST) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.body_heat.used_to_heat").withStyle(ChatFormatting.GOLD));
		}
	}

	/** {@code ambient} (where the world pushes the body) as someone used to the cold or heat feels it; never past comfortable. */
	static float ease(ServerPlayer player, float ambient) {
		Used used = of(player);
		if (ambient < 0.0F) {
			return Math.min(0.0F, ambient + used.cold());
		}
		if (ambient > 0.0F) {
			return Math.max(0.0F, ambient - used.heat());
		}
		return ambient;
	}
}
