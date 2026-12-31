package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import java.util.Locale;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Asking about work, or what someone is doing there, goes by where the two of you stand. Andy: "ask about work should be
 * contextual, maybe the character says what do you all do up here when on an airship like we were, or down here or out here
 * respectively, also another talk option to ask what they are doing there if work doesnt apply."
 */
public final class WhatHere {
	/** "Ask what they're doing here" on MCA's menu: on anyone who has no work to talk about. */
	public static final String ANSWER = "jaymoskingdoms_doing";
	/** From this height up it's "up here", whatever is underfoot: a sky island, a mountain top. */
	static final int HIGH = 180;
	/** This far under the top of the ground, with no daylight, it's "down here". */
	static final int DEEP = 8;
	/** How many ways there are to say each answer. */
	static final int WAYS = 4;

	/**
	 * Where a talk is: in a town or a home, up in the air, underground, or out at sea and in the wilds; or, wherever they are, with one of the
	 * Patrol, or another of Powers' own characters, whose work is no town's (Andy, 2026-12-31: he asked the patrolman he'd landed with about
	 * "any work going in this town").
	 */
	public enum Place {
		HERE, ALOFT, BELOW, OUT, PATROL, THEIRS;

		public String key() {
			return this.name().toLowerCase(Locale.ROOT);
		}
	}

	/** On a player: the {@link Place} of the talk they are in, as its menu came up (synced to them, for what they say). */
	public static final AttachmentType<Integer> PLACE = AttachmentRegistry.create(JaymosKingdoms.id("talk_place"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	private WhatHere() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("Talk goes by place: {}", PLACE);
	}

	/** Where {@code who} is. */
	public static Place place(ServerLevel level, LivingEntity who) {
		if (ZFighterFolk.PATROL_KIND.equals(ZFighterFolk.kind(who))) {
			return Place.PATROL;
		}
		Ship ship = Ships.aboard(who);
		if (ship != null && ship.flying() || who.getY() >= HIGH) {
			return Place.ALOFT;
		}
		BlockPos at = who.blockPosition();
		if (ship == null && (level.dimensionType().hasCeiling() || level.getBrightness(LightLayer.SKY, at.above()) == 0
			&& level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) - at.getY() > DEEP)) {
			return Place.BELOW;
		}
		// (Powers' own characters keep their posts and cities, which aren't towns of ours)
		return ZFighterFolk.is(who) ? Place.THEIRS : StreetFolk.town(level, at) != null ? Place.HERE : Place.OUT;
	}

	/** {@code player}'s talk with {@code who} is coming up: where it is goes with it. */
	public static void opens(ServerPlayer player, LivingEntity who) {
		int now = place(player.level(), who).ordinal();
		if (player.getAttachedOrElse(PLACE, 0) != now) {
			player.setAttached(PLACE, now);
		}
	}

	/** Whether {@code who} is asked what they're doing here: nobody's hand, with no work of a town's or a ship's to speak of. */
	public static boolean canAsk(Villager who) {
		return !Careers.offersWork(who) && !ShipTalk.offersWork(who) && !ZFighterFolk.is(who);
	}

	/** What {@code who} is about, in their words: what they're at first (tied up, with someone, a child), then where they are. */
	public static Component answer(ServerLevel level, Villager who) {
		String about = Captives.bound(who) ? "bound" : who.isBaby() ? "child" : McaCompat.following(who) != null ? "following"
			: Ships.aboard(who) != null ? "aboard" : place(level, who).key();
		return Component.translatable("talk.jaymoskingdoms.doing." + about + "." + who.getRandom().nextInt(WAYS));
	}
}
