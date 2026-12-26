package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.List;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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

	/** On the other one of them, come to stop them (Powers' {@code wroth.WrothTwin} has the same), and what {@link ZFighterFolk} takes them for. */
	static final String TWIN_TAG = "jaymospowers_wroth_twin", TWIN_KIND = "wroth_twin";
	/** A town is this many of its people this near (blocks); one of them this fond of a player trusts them (MCA's hearts). */
	private static final int TOWN = 4, FOND = 40;
	private static final double NEAR = 40.0;
	/** A realm this near has heard of them (blocks). */
	private static final double HEARD = 1200.0;

	/** On a player who's one, for good; everyone sees it. */
	public static final AttachmentType<Boolean> SOUL = AttachmentRegistry.create(JaymosKingdoms.id("wroth_soul"),
		b -> b.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private WrothSoul() {
	}

	public static boolean is(Player player) {
		return player.getAttachedOrElse(SOUL, false);
	}

	static @Nullable ServerLevel level(ServerPlayer player) {
		return player.level().getServer().getLevel(WROTH);
	}

	/** The hold {@code player} will wake in, or null (no such world, or no village near its middle). */
	static @Nullable BlockPos hold(ServerPlayer player) {
		return level(player) == null ? null : PowersCompat.wrothHold(player);
	}

	// ---------------------------------------------------------------- the other one of them (called by Powers, by name)

	private static List<Villager> people(ServerLevel level, BlockPos at, double near) {
		return level.getEntitiesOfClass(Villager.class, new AABB(at).inflate(near, near * 0.5, near), v -> v.isAlive() && !v.isBaby() && ZFighterFolk.kind(v) == null);
	}

	/** A place among the people of a town round {@code at}, or null if there isn't one. */
	public static @Nullable BlockPos town(ServerLevel level, BlockPos at) {
		List<Villager> people = people(level, at, NEAR);
		return people.size() < TOWN || !McaCompat.LOADED ? null : people.get(level.getRandom().nextInt(people.size())).blockPosition();
	}

	/** Somebody with {@code player}'s own face and name at {@code at}: one of the town, or, {@code come} to stop them, Powers' to move. Null without MCA. */
	public static @Nullable LivingEntity twin(ServerPlayer player, ServerLevel level, Vec3 at, boolean come) {
		return McaCompat.LOADED ? McaBridge.twin(player, level, at, come ? TWIN_TAG : "") : null;
	}

	/** Everyone round {@code at} thinks this much better of {@code player}, or worse. */
	public static void hearts(ServerLevel level, BlockPos at, ServerPlayer player, int hearts) {
		if (McaCompat.LOADED) {
			people(level, at, NEAR * 2.0).forEach(v -> McaBridge.hearts(v, player, hearts));
		}
	}

	/** The realm nearest {@code player} puts {@code emeralds} more on their head. False with no realm near enough to have heard. */
	public static boolean price(ServerPlayer player, int emeralds) {
		ServerLevel level = player.level();
		Faction near = Bounties.court(level.getServer(), Factions.near(level.getServer(), player.blockPosition(), HEARD));
		if (near == null) {
			return false;
		}
		Bounties.bill(player, level, near, Theft.Crime.VILLAGER.cry, emeralds);
		return true;
	}

	/** Whether {@code who} is fond of {@code player}. */
	public static boolean fond(LivingEntity who, ServerPlayer player) {
		return McaCompat.LOADED && who instanceof Villager v && McaBridge.hearts(v, player) >= FOND;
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
