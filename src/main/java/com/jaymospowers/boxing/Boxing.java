package com.jaymospowers.boxing;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.HandPlace;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * (Jung) The boxing styles: who knows which, at what level, and which one a player boxes in. The punches, guards and dodges
 * themselves are the fight core's ({@code fight/Fists}, {@code fight/Guard}, {@code fight/Dodge}); teaching and levels are
 * {@link BoxingTraining}'s. A player learns one style, and another only once every one they know is mastered
 * ({@link #MAX_LEVEL}). Levels never add damage.
 *
 * <p>Kingdoms' teachers, monks and pit find {@link #learn}, {@link #level}, {@link #grantAll} and {@link Style#byId} here by
 * name: keep their signatures.
 */
public final class Boxing {
	/** The top level of a style: full mastery. */
	public static final int MAX_LEVEL = 10;

	/** The styles. Their order is saved: add new ones at the end. */
	public enum Style {
		/** Inside pressure, behind both forearms. */
		ARROW_SLIT("arrow_slit"),
		/** Range and control. */
		LONG_GUARD("long_guard"),
		/** Counters, southpaw, side on. */
		BASTION("bastion"),
		/** (Andy, 2026-12-17) Kicks. */
		BRANCHING("branching");

		public final String id;

		Style(String id) {
			this.id = id;
		}

		/** The style with this {@link #id}, or null. */
		public static @Nullable Style byId(String id) {
			for (Style style : values()) {
				if (style.id.equals(id)) {
					return style;
				}
			}
			return null;
		}
	}

	/** The style a player boxes in: 0 for none, else its place in {@link Style} plus one. Saved, kept through death, told to everyone. */
	public static final AttachmentType<Integer> STYLE = AttachmentRegistry.create(JaymosPowers.id("boxing_style"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** Every style's level, four bits each in {@link Style} order (0: not learned). Saved, kept through death, told to its owner. */
	public static final AttachmentType<Integer> LEVELS = AttachmentRegistry.create(JaymosPowers.id("boxing_levels"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** Client to server: box in the style in that place of {@link Style} plus one, or 0 for none (the ] wheel's ring). */
	public record Use(int style) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Use> TYPE = new Type<>(JaymosPowers.id("boxing_use_style"));
		public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Use> CODEC =
			net.minecraft.network.codec.StreamCodec.composite(ByteBufCodecs.VAR_INT, Use::style, Use::new);

		@Override
		public Type<Use> type() {
			return TYPE;
		}
	}

	private Boxing() {
	}

	static void init() {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, context) -> {
			Style[] all = Style.values();
			if (payload.style() >= 0 && payload.style() <= all.length) {
				use(context.player(), payload.style() == 0 ? null : all[payload.style() - 1]);
			}
		});
	}

	/** The style {@code player} boxes in, or null: none taken up, or one they only had while in creative and don't know now. */
	public static @Nullable Style style(Player player) {
		int index = player.getAttachedOrElse(STYLE, 0);
		Style style = index >= 1 && index <= Style.values().length ? Style.values()[index - 1] : null;
		return style != null && known(player, style) ? style : null;
	}

	/** The style {@code player}'s fists fight in just now, or null: none, or something else in the hands. */
	public static @Nullable Style boxing(Player player) {
		Style style = style(player);
		return style != null && com.jaymospowers.fight.Fists.style(player) == com.jaymospowers.fight.Style.FIST && bareOrGear(player)
			&& com.jaymospowers.fight.FightMode.on(player) ? style : null;
	}

	/** {@code player}'s level in {@code style}: 0 if not learned, else 1 to {@link #MAX_LEVEL}. */
	public static int level(Player player, Style style) {
		return Mth.clamp(player.getAttachedOrElse(LEVELS, 0) >> style.ordinal() * 4 & 0xF, 0, MAX_LEVEL);
	}

	/**
	 * Whether {@code player} may box in {@code style}: learnt, or in creative, where every style is open (Andy, 2026-12-15:
	 * "Yes, unlock in creative") without changing any level.
	 */
	public static boolean known(Player player, Style style) {
		return level(player, style) > 0 || player.isCreative();
	}

	public static boolean mastered(Player player, Style style) {
		return level(player, style) >= MAX_LEVEL;
	}

	/** Whether {@code player} may learn {@code style} now: not known yet, and every style they do know is mastered. */
	public static boolean canLearn(Player player, Style style) {
		if (level(player, style) > 0) {
			return false;
		}
		for (Style known : Style.values()) {
			int level = level(player, known);
			if (level > 0 && level < MAX_LEVEL) {
				return false;
			}
		}
		return true;
	}

	/** Teaches {@code style} at level 1 and makes it the one {@code player} boxes in; false if they can't learn it yet. */
	public static boolean learn(ServerPlayer player, Style style) {
		if (!canLearn(player, style)) {
			return false;
		}
		setLevel(player, style, 1);
		return use(player, style);
	}

	/**
	 * (Andy, 2026-12-17: "monk should start with all fist and kick styles unlocked") Every style {@code player} doesn't know
	 * yet, at level 1, and the Arrow Slit to box in if they box in none. How many were new. For Kingdoms' Monks.
	 */
	public static int grantAll(ServerPlayer player) {
		int granted = 0;
		for (Style style : Style.values()) {
			if (level(player, style) <= 0) {
				setLevel(player, style, 1);
				granted++;
			}
		}
		if (style(player) == null) {
			use(player, Style.ARROW_SLIT);
		}
		return granted;
	}

	/** Makes {@code style} (null: none) the one {@code player} boxes in; false if they don't know it. */
	public static boolean use(ServerPlayer player, @Nullable Style style) {
		if (style != null && !known(player, style)) {
			return false;
		}
		player.setAttached(STYLE, style == null ? 0 : style.ordinal() + 1);
		return true;
	}

	/** Sets {@code player}'s level in {@code style} (0 forgets it, and stops them boxing in it). */
	public static void setLevel(ServerPlayer player, Style style, int level) {
		int shift = style.ordinal() * 4;
		player.setAttached(LEVELS, player.getAttachedOrElse(LEVELS, 0) & ~(0xF << shift) | Mth.clamp(level, 0, MAX_LEVEL) << shift);
		if (level <= 0 && player.getAttachedOrElse(STYLE, 0) == style.ordinal() + 1) {
			player.setAttached(STYLE, 0);
		}
	}

	/** A styled punch's stamina at the first level and the last ({@link com.jaymospowers.stamina.Feathers}' units, at the pace they were set for), and how many times that a kick costs. */
	static final float COST_FIRST = 2.0F, COST_LAST = 0.5F, WIND_REFERENCE = 11.0F, KICK_COST = 1.5F;
	/** This little stamina left is tiring (four icons). */
	public static final int TIRING_FEATHERS = 8 * com.jaymospowers.stamina.Feathers.SCALE;
	/** The breath of a tiring and of a gassed boxer: a puff every this many ticks, and how many wisps a gassed one is. */
	static final int TIRING_BREATH = 50, GASSED_BREATH = 20, GASSED_PUFFS = 3;

	/** Whether {@code player} is boxing with nothing left: weak and slow, and no evades, till the bar is back to three tenths. Both sides. */
	public static boolean gassed(Player player) {
		return !player.isCreative() && boxing(player) != null && com.jaymospowers.stamina.Feathers.exhausted(player);
	}

	/** Takes what a punch or a kick costs {@code player} in the style they box in; a gassed one, and one with no style, costs nothing. */
	public static void wind(ServerPlayer player, boolean kick) {
		Style style = com.jaymospowers.fight.FightModules.BOXING ? boxing(player) : null;
		if (style != null) {
			float cost = Mth.lerp((Math.max(1, level(player, style)) - 1.0F) / (MAX_LEVEL - 1.0F), COST_FIRST, COST_LAST);
			com.jaymospowers.stamina.Feathers.drain(player, cost * (kick ? KICK_COST : 1.0F) * Math.min(1.0F, com.jaymospowers.fight.Fists.pace(player) / WIND_REFERENCE));
		}
	}

	/** Every tick, a boxer's breath: a faint puff now and then when tiring, a clear one with every breath when gassed. No sound. */
	static void breath(ServerPlayer player) {
		if (player.tickCount % (TIRING_BREATH / 5) != 0 || player.isCreative() || boxing(player) == null) {
			return;
		}
		boolean gassed = com.jaymospowers.stamina.Feathers.exhausted(player);
		if (player.tickCount % (gassed ? GASSED_BREATH : TIRING_BREATH) != 0 || !gassed && com.jaymospowers.stamina.Feathers.view(player).feathers() > TIRING_FEATHERS) {
			return;
		}
		net.minecraft.world.phys.Vec3 mouth = player.getEyePosition().add(player.getLookAngle().scale(0.35)).add(0.0, -0.2, 0.0);
		player.level().sendParticles(net.minecraft.core.particles.ParticleTypes.WHITE_SMOKE, mouth.x, mouth.y, mouth.z, gassed ? GASSED_PUFFS : 1, 0.03, 0.02, 0.03, 0.005);
	}

	/**
	 * Whether {@code player}'s main hand is a boxer's, for what counts toward a style in or out of combat mode: nothing, worn
	 * fist gear or fighting knuckles. A Z Fighter's bare hands are his own art's.
	 */
	public static boolean bareOrGear(Player player) {
		if (BoxingGear.strapsOn(player.getMainHandItem())) {
			return false;
		}
		ItemStack main = HandPlace.main(player);
		return BoxingGear.isGear(main) || BoxingKit.knuckles(main) >= 0 || main.isEmpty() && !Powers.has(player, ZFighterPower.INSTANCE);
	}
}
