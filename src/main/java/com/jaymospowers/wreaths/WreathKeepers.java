package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.farwatch.Farwatch;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The wreaths somebody has to begin with: Verdant Resolve is Bryony's, the druid of the {@link Farwatch}, and Azure Hope is Cael's, its mage.
 * While one of them has theirs no star holds it and it calls nobody ({@link #has}). It's out in the world for good once a player has had it:
 * they die and it goes back up, or they hand it to somebody they trust ({@link #hand}). Whoever comes after them never has one.
 * <p>
 * They wear it as a player would, seen by everyone ({@link #WEARS}, {@link WreathSuit#STATE}), and fight with it beside a player: Bryony breaks
 * the ground under a foe, Cael mends whoever's hurt.
 */
public final class WreathKeepers {
	// ---- tuning ----
	/** How often Bryony breaks the ground and Cael mends (ticks), how near the foe or the hurt must be (blocks), and how much of a player's each does. */
	private static final int SLAM_EVERY = 100, MEND_EVERY = 100;
	private static final double SLAM_NEAR = 9.0;
	private static final float STRENGTH = 1.0F;
	/** Cael mends somebody with less than this share of their health. */
	private static final float HURT = 0.85F;
	/** Their suit goes back this long after their last fight (ticks). */
	private static final int SUIT_STAYS = 160;

	/** On the overworld: the wreaths that have been out in the world, and are never anybody's to begin with again. */
	public static final AttachmentType<List<String>> PARTED = AttachmentRegistry.create(JaymosPowers.id("wreaths_parted"),
		builder -> builder.persistent(Codec.STRING.listOf()));
	/** On one who isn't a player: the wreath over their chest (its ordinal), sent to everyone who sees them. Not saved: they don't stay. */
	public static final AttachmentType<Integer> WEARS = AttachmentRegistry.create(JaymosPowers.id("wreath_worn_by"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT.cast(), AttachmentSyncPredicate.all()));

	/** One of them about just now: when they last fought, and when they next use the wreath's power (server ticks). */
	private static final class Worn {
		final PathfinderMob mob;
		int fought = Integer.MIN_VALUE / 2, next;

		Worn(PathfinderMob mob) {
			this.mob = mob;
		}
	}

	private static final Map<SigilWreath, Worn> ABOUT = new EnumMap<>(SigilWreath.class);
	/** Without Kingdoms and MCA there's nobody of the Farwatch to have one. */
	private static final boolean THERE = KingdomsCompat.loaded() && FabricLoader.getInstance().isModLoaded("mca");

	private WreathKeepers() {
	}

	// ---- whose it is --------------------------------------------------------------------------------------------------

	/** Who has {@code wreath} to begin with, or null. */
	private static Farwatch.@Nullable Who keeper(SigilWreath wreath) {
		for (Farwatch.Who who : Farwatch.Who.values()) {
			if (who.wreath() == wreath) {
				return who;
			}
		}
		return null;
	}

	/** Whether somebody of the Farwatch still has {@code wreath}, so no star holds it and it calls nobody. */
	public static boolean has(MinecraftServer server, SigilWreath wreath) {
		return THERE && keeps(server, wreath);
	}

	/** As {@link #has}, whether or not there's anybody to be them. */
	static boolean keeps(MinecraftServer server, SigilWreath wreath) {
		Farwatch.Who who = keeper(wreath);
		return who != null && SigilWreaths.available(server, wreath) && !server.overworld().getAttachedOrElse(PARTED, List.of()).contains(wreath.id)
			&& Farwatch.first(server, who);
	}

	/** {@code wreath} is out in the world, or was: it's nobody's to begin with from now on. */
	static void parted(MinecraftServer server, SigilWreath wreath) {
		List<String> parted = server.overworld().getAttachedOrElse(PARTED, List.of());
		if (keeper(wreath) != null && !parted.contains(wreath.id)) {
			List<String> more = new ArrayList<>(parted);
			more.add(wreath.id);
			server.overworld().setAttached(PARTED, List.copyOf(more));
		}
	}

	// ---- handed on ----------------------------------------------------------------------------------------------------

	/** Why {@code player} can or can't be handed a wreath. */
	public enum Hands {
		OPEN,
		/** The wreath won't have their blood. */
		BLOOD,
		/** They carry one already. */
		FULL
	}

	public static Hands hands(ServerPlayer player, SigilWreath wreath) {
		return SigilWreaths.refused(player, wreath) ? Hands.BLOOD : WreathCalls.carriesAny(player) ? Hands.FULL : Hands.OPEN;
	}

	/** Whether {@code player} has done enough of what {@code wreath} goes by for it to want them. */
	public static boolean wants(ServerPlayer player, SigilWreath wreath) {
		return WreathDeeds.count(player, wreath) >= WreathDeeds.ENOUGH;
	}

	/** {@code from} takes {@code wreath} off and gives it to {@code player}. False if it isn't theirs to give any more, or {@code player} can't have it. */
	public static boolean hand(LivingEntity from, ServerPlayer player, SigilWreath wreath) {
		ServerLevel level = player.level();
		if (!keeps(level.getServer(), wreath) || hands(player, wreath) != Hands.OPEN) {
			return false;
		}
		Vec3 chest = WreathWork.chest(from);
		if (!WreathCalls.take(player, wreath, WreathWork.chest(player).subtract(0.0, 0.35, 0.0))) {
			return false;
		}
		MagicFx.stroke(level, chest, WreathWork.chest(player), new Vec3(0.0, 0.6, 0.0), 0.2F, wreath.color, 16);
		from.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		off(from);
		return true;
	}

	/** One of them has died where they can be seen: the wreath goes back up. */
	public static void died(LivingEntity body, SigilWreath wreath) {
		if (body.level() instanceof ServerLevel level && body.hasAttached(WEARS)) {
			Vec3 chest = WreathWork.chest(body);
			MagicFx.ring(level, chest, 2.0F, wreath.color);
			MagicFx.orb(level, chest, 0.4F, wreath.color, 20);
			MagicFx.beam(level, chest, chest.add(0.0, 40.0, 0.0), 0.15F, wreath.color, 24);
			WreathWork.sound(level, chest, SoundEvents.BEACON_DEACTIVATE, 1.0F, 1.4F);
			off(body);
		}
	}

	private static void off(LivingEntity body) {
		body.removeAttached(WEARS);
		WreathSuit.putAway(body);
	}

	// ---- worn and used ------------------------------------------------------------------------------------------------

	/** {@code mob} is one of them, come from somewhere: they have {@code wreath} on if it's still theirs. */
	public static void wear(PathfinderMob mob, SigilWreath wreath) {
		if (mob.level() instanceof ServerLevel level && keeps(level.getServer(), wreath)) {
			mob.setAttached(WEARS, wreath.ordinal());
			ABOUT.put(wreath, new Worn(mob));
		}
	}

	/** {@code mob} is fighting: their suit is on, or comes. */
	public static void fights(PathfinderMob mob) {
		Worn worn = worn(mob);
		if (worn != null) {
			worn.fought = mob.level().getServer().getTickCount();
			WreathSuit.call(mob, SigilWreath.values()[mob.getAttachedOrElse(WEARS, 0)]);
		}
	}

	private static @Nullable Worn worn(PathfinderMob mob) {
		for (Worn worn : ABOUT.values()) {
			if (worn.mob == mob && mob.hasAttached(WEARS)) {
				return worn;
			}
		}
		return null;
	}

	/** {@code mob} is at {@code player}'s side, against {@code foe} or nobody: what their wreath does for them both. Called every few ticks. */
	public static void beside(ServerLevel level, ServerPlayer player, PathfinderMob mob, @Nullable Mob foe) {
		Worn worn = worn(mob);
		if (worn == null || !mob.isAlive()) {
			return;
		}
		if (foe != null) {
			fights(mob);
		}
		int now = level.getServer().getTickCount();
		if (now < worn.next) {
			return;
		}
		if (mob.getAttachedOrElse(WEARS, 0) == SigilWreath.RESOLVE.ordinal()) {
			if (foe != null && foe.isAlive() && foe.distanceTo(mob) <= SLAM_NEAR && mob.hasLineOfSight(foe)) {
				worn.next = now + SLAM_EVERY;
				slam(level, player, mob, foe);
			}
		} else if (mend(level, player, mob)) {
			worn.next = now + MEND_EVERY;
		}
	}

	private static void slam(ServerLevel level, ServerPlayer player, PathfinderMob mob, Mob foe) {
		Vec3 at = WreathWork.ground(level, foe.position());
		List<LivingEntity> struck = WreathWork.foes(level, player, at, ResolveWreath.SLAM_RADIUS);
		if (!struck.contains(foe)) {
			struck.add(foe);
		}
		for (LivingEntity body : struck) {
			// (never another player: that's for the two of them to settle)
			if (body != mob && !(body instanceof ServerPlayer) && body.hurtServer(level, mob.damageSources().indirectMagic(mob, mob), ResolveWreath.SLAM_DAMAGE * STRENGTH)) {
				WreathWork.push(body, WreathWork.away(at, body, mob.getLookAngle()).scale(0.25).add(0.0, 0.75, 0.0));
			}
		}
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		ResolveWreath.breaks(level, at);
	}

	/** Heals and washes everyone hurt on {@code player}'s side near {@code mob}, and {@code mob}; false if nobody needs it. */
	private static boolean mend(ServerLevel level, ServerPlayer player, PathfinderMob mob) {
		List<LivingEntity> near = WreathWork.friends(level, player, mob.position(), HopeWreath.MEND_RADIUS);
		if (!near.contains(mob)) {
			near.add(mob);
		}
		if (near.stream().noneMatch(e -> e.isOnFire() || e.getHealth() < e.getMaxHealth() * HURT)) {
			return false;
		}
		HopeWreath.mends(level, near, mob.position(), STRENGTH);
		for (LivingEntity body : near) {
			HopeWreath.wash(body);
		}
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		return true;
	}

	/** Every tick, for those about: their suits, and a wreath that isn't theirs any more comes off. */
	static void tick(MinecraftServer server) {
		if (ABOUT.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		ABOUT.entrySet().removeIf(e -> {
			Worn worn = e.getValue();
			if (worn.mob.isRemoved() || !worn.mob.isAlive()) {
				return true;
			}
			if (now % SigilWreaths.BEAT == 0 && worn.mob.hasAttached(WEARS) && !keeps(server, e.getKey())) {
				off(worn.mob);
			}
			if (now - worn.fought > SUIT_STAYS) {
				WreathSuit.putAway(worn.mob);
			}
			WreathSuit.follow(worn.mob);
			return !worn.mob.hasAttached(WEARS) && !worn.mob.hasAttached(WreathSuit.STATE);
		});
	}

	static void clear() {
		ABOUT.clear();
	}
}
