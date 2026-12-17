package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The convict's brand (Andy's Kingdom Come pick w5: "a visible mark after a third conviction in a realm; its folk are wary
 * of you"). The third time a realm's court sentences a player ({@link Busts#OFFENCES}, counted as each sentence is carried
 * out, {@code Hearings}), the jailer brands them: a seared mark on the right cheek that never heals, seen by everyone
 * ({@link #BRANDED}, drawn by the client's {@code BrandLook}; a helmet or a mask over the face hides it as it hides the skin).
 * That realm's folk are wary of them for good: their trust falls by {@link #TRUST} ({@link Bearings}: dearer prices, more
 * refusals, no looking away from a crime) and they greet them as a known crook ({@code Hails}). One brand a realm; other
 * realms' folk only see a mark.
 */
public final class Brands {
	/** Sentences in one realm before its court brands you. */
	static final int BRAND_AT = 3;
	/** How much less its folk trust one it branded. */
	static final int TRUST = 35;
	/** The searing: how much it hurts, never past this much health. */
	static final float HURT = 2.0F, SPARES = 4.0F;

	/** On a player: the realms (ids) that branded them. Saved, kept through death, synced to everyone (the mark is drawn). */
	public static final AttachmentType<List<Integer>> BRANDED = AttachmentRegistry.create(JaymosKingdoms.id("crime_brands"),
		builder -> builder.persistent(Codec.INT.listOf()).copyOnDeath()
			.syncWith(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));

	private Brands() {
	}

	/** Whether {@code body} wears anyone's brand (client and server). */
	public static boolean branded(LivingEntity body) {
		List<Integer> brands = body.getAttached(BRANDED);
		return brands != null && !brands.isEmpty();
	}

	/** Whether realm {@code realm} branded {@code player}. */
	static boolean by(ServerPlayer player, int realm) {
		List<Integer> brands = player.getAttached(BRANDED);
		return brands != null && brands.contains(realm);
	}

	/** Whether the realm {@code who} belongs to branded {@code player} (so they're wary). */
	static boolean wary(LivingEntity who, ServerPlayer player) {
		if (!branded(player)) {
			return false;
		}
		Faction f = Bearings.realm(who);
		return f != null && by(player, f.id());
	}

	/**
	 * ({@code Hearings}, as a sentence is carried out) {@code player} now has {@code convictions} in {@code f}: the third
	 * brands them, by {@code by}'s hand (the jailer, or whoever's at the bench).
	 */
	static void sentenced(ServerLevel level, ServerPlayer player, Faction f, int convictions, @Nullable LivingEntity by) {
		if (convictions < BRAND_AT || by(player, f.id())) {
			return;
		}
		List<Integer> brands = new ArrayList<>(player.getAttachedOrElse(BRANDED, List.of()));
		brands.add(f.id());
		player.setAttached(BRANDED, List.copyOf(brands));
		if (by != null) {
			by.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			Speech.sayTo(level, by, player, Component.translatable("brand.jaymoskingdoms.seared." + level.getRandom().nextInt(3), f.name()), Speech.RED);
		}
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.PLAYERS, 0.8F, 1.4F);
		if (player.getHealth() > SPARES) {
			player.hurtServer(level, by != null ? level.damageSources().mobAttack(by) : level.damageSources().inFire(), Math.min(HURT, player.getHealth() - SPARES));
		}
	}
}
