package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The Vile soul born in the Wroth, our Overworld's evil double (Andy, 2026-12-26: "it should swap whoever you made, as vile
 * souls are picked at the end, so in the screen you'd see an evil alternate of your character"). You're whoever you made, the
 * same blood and the same face, as that world made them: eyes like coals, cracked and sooty ({@code client.WrothLook}). You wake
 * at the bottom of a hold's crew (Powers' {@code wroth.WrothStart}).
 */
public final class WrothSoul {
	/** The world it is. */
	static final ResourceKey<Level> WROTH = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "wroth"));
	/** How far round its hold the land is made before they wake (chunks). */
	static final int LAND = 5;

	/** On a player who's one, for good; everyone sees it. */
	public static final AttachmentType<Boolean> SOUL = AttachmentRegistry.create(JaymosKingdoms.id("wroth_soul"),
		b -> b.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private WrothSoul() {
	}

	public static boolean is(Player player) {
		return player.getAttachedOrElse(SOUL, false);
	}

	/** Called by Powers (by name): whether {@code player} was born there. */
	public static boolean born(Player player) {
		return is(player);
	}

	static @Nullable ServerLevel level(ServerPlayer player) {
		return player.level().getServer().getLevel(WROTH);
	}

	/** The hold {@code player} will wake in, or null (no such world, or no village near its middle). */
	static @Nullable BlockPos hold(ServerPlayer player) {
		return level(player) == null ? null : PowersCompat.wrothHold(player);
	}

	/** Wakes {@code player} at the bottom of the hold's crew. False if they couldn't be put there. */
	static boolean wake(ServerPlayer player, BlockPos back) {
		if (!PowersCompat.otherWorld(player, "wroth", back, (level, at) -> true)) {
			return false;
		}
		player.setAttached(SOUL, true);
		return true;
	}
}
