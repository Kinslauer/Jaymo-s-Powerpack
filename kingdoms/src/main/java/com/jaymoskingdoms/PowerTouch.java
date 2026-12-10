package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Lasso;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * Andy's picks D4 and D5 (q59, q60, 2026-12-03, after inFAMOUS): a power laid on someone downed, from Powers' body menu
 * (a tap of use on the body: a hold of use is the drag, a hold of attack the execution, so the menu is where these go).
 * Only for a player with a power ({@code PowersCompat.powerTouchHas}) and an empty main hand:
 * <ul>
 * <li><b>Mend</b> (light): the power steadies them ({@value #MEND_TICKS} ticks): the bleeding stops and they get up, at low
 * health ({@value #MEND_HEALTH} of it at most). Once every {@value #MEND_COOLDOWN} ticks.</li>
 * <li><b>Bind</b> (light): a downed person is bound by the power ({@value #BIND_TICKS} ticks), hogtied as the lasso does it,
 * in knots they can't work out of ({@link Lasso#bind}): taken alive, for the court and the bounty board
 * ({@link Captures}).</li>
 * <li><b>Drain</b> (blood): pull the power's reserve back out of someone downed or bound ({@value #DRAIN_TICKS} ticks):
 * every cooldown the power has running ends, the items' too, and exhaustion eases a step (Powers'
 * {@code PowerTouch.drained}). A villager drained dies of it (an execution: murder, {@link Justice}); anyone else stays
 * out cold far longer ({@value #DRAIN_OUT} ticks), withered and weak when they wake. Heavy blood either way, which feeds the
 * power's corruption (Powers' KarmaFeed).</li>
 * </ul>
 * Each is drawn in the power's colour (the drain dark red), and fills a bar as a revive does.
 */
public final class PowerTouch {
	static final int MEND_TICKS = 40, BIND_TICKS = 30, DRAIN_TICKS = 60;
	static final int MEND_COOLDOWN = 600;
	static final float MEND_HEALTH = 0.3F;
	/** Karma: light for a mend and a bind, blood for a drain. */
	static final float MEND_LIGHT = 3.0F, BIND_LIGHT = 1.0F, DRAIN_BLOOD = 6.0F;
	/** A foe drained: out cold this long, and weak and slow this long after. */
	static final int DRAIN_OUT = 6000, WITHERED = 2400;
	static final int DRAIN_COLOUR = 0x7A1020;

	/** What each player is doing: the body, the kind, ticks in. Not saved. */
	private record Doing(UUID body, String kind, int ticks) {
	}

	private static final Map<UUID, Doing> DOING = new HashMap<>();
	private static final Map<UUID, Long> MENDED_AT = new HashMap<>();

	private PowerTouch() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DOING.clear();
			MENDED_AT.clear();
		});
		PowersCompat.bodyOption("power_mend", 11, PowerTouch::canMend, (player, body) -> step(player, body, "mend"));
		PowersCompat.bodyOption("power_bind", 21, PowerTouch::canBind, (player, body) -> step(player, body, "bind"));
		PowersCompat.bodyOption("power_drain", 60, PowerTouch::canDrain, (player, body) -> step(player, body, "drain"));
	}

	private static boolean able(ServerPlayer player, LivingEntity body) {
		return body != player && body.isAlive() && player.getMainHandItem().isEmpty() && !Downed.isDowned(player)
			&& PowersCompat.powerTouchHas(player);
	}

	static boolean canMend(ServerPlayer player, LivingEntity body) {
		return able(player, body) && Downed.isDowned(body) && !Lasso.hogtied(body)
			&& player.level().getGameTime() >= MENDED_AT.getOrDefault(player.getUUID(), 0L);
	}

	static boolean canBind(ServerPlayer player, LivingEntity body) {
		if (!able(player, body) || !Downed.isDowned(body) || Lasso.hogtied(body)) {
			return false;
		}
		if (body instanceof ServerPlayer other) {
			return !Parties.allied(player, other);
		}
		return Temperaments.humanoid(body);
	}

	static boolean canDrain(ServerPlayer player, LivingEntity body) {
		return able(player, body) && (Downed.isDowned(body) || Lasso.hogtied(body));
	}

	/** One tick of {@code kind} on {@code body}: true while it goes on. */
	private static boolean step(ServerPlayer player, LivingEntity body, String kind) {
		boolean still = switch (kind) {
			case "mend" -> canMend(player, body);
			case "bind" -> canBind(player, body);
			default -> canDrain(player, body);
		};
		Doing d = DOING.get(player.getUUID());
		if (!still) {
			DOING.remove(player.getUUID());
			return false;
		}
		if (d == null || !d.body().equals(body.getUUID()) || !d.kind().equals(kind)) {
			d = new Doing(body.getUUID(), kind, 0);
		}
		int ticks = d.ticks() + 1;
		DOING.put(player.getUUID(), new Doing(d.body(), kind, ticks));
		ServerLevel level = player.level();
		int need = switch (kind) {
			case "mend" -> MEND_TICKS;
			case "bind" -> BIND_TICKS;
			default -> DRAIN_TICKS;
		};
		boolean dark = kind.equals("drain");
		int colour = dark ? DRAIN_COLOUR : PowersCompat.powerTouchColour(player);
		if (ticks % 8 == 1) {
			Vec3 at = body.position().add(0.0, 0.3, 0.0);
			if (dark) {
				// (drawn out of them into the hand)
				Fx.stroke(level, at, player.position().add(0.0, 1.1, 0.0), 0.12F, colour);
			} else {
				Fx.ring(level, at, 0.7F, colour);
			}
			player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, body.getX(), body.getY(), body.getZ(), dark ? SoundEvents.SCULK_CATALYST_BLOOM : SoundEvents.AMETHYST_BLOCK_CHIME,
				SoundSource.PLAYERS, 0.5F, dark ? 0.6F : 1.3F);
		}
		if (ticks < need) {
			if (ticks % 2 == 0) {
				HudBars.hold(player, "power_touch", ticks / (float)need, dark ? HudBars.DARK_RED : kind.equals("bind") ? HudBars.AQUA : HudBars.GREEN,
					Component.translatable("bar.jaymoskingdoms.power_" + kind, body.getDisplayName()), false);
			}
			return true;
		}
		DOING.remove(player.getUUID());
		switch (kind) {
			case "mend" -> mend(level, player, body);
			case "bind" -> bind(level, player, body);
			default -> drain(level, player, body);
		}
		return false;
	}

	private static void mend(ServerLevel level, ServerPlayer player, LivingEntity body) {
		MENDED_AT.put(player.getUUID(), level.getGameTime() + MEND_COOLDOWN);
		PowersCompat.getUp(level, body);
		body.setHealth(Math.max(1.0F, Math.min(body.getHealth(), body.getMaxHealth() * MEND_HEALTH)));
		Fx.orb(level, body.position().add(0.0, 1.0, 0.0), 0.6F, PowersCompat.powerTouchColour(player), 20);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.2F);
		Karma.light(player, MEND_LIGHT, "power_mend");
		TwoStrangers.mended(player);
	}

	private static void bind(ServerLevel level, ServerPlayer player, LivingEntity body) {
		Lasso.bind(level, body, true);
		Fx.ring(level, body.position().add(0.0, 0.2, 0.0), 1.0F, PowersCompat.powerTouchColour(player));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.power_touch.bound", body.getDisplayName()));
		Karma.light(player, BIND_LIGHT, "power_bind");
	}

	private static void drain(ServerLevel level, ServerPlayer player, LivingEntity body) {
		PowersCompat.powerTouchDrained(player);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0F, 0.7F);
		Fx.orb(level, player.position().add(0.0, 1.1, 0.0), 0.5F, DRAIN_COLOUR, 16);
		Karma.blood(player, DRAIN_BLOOD, "power_drain");
		TwoStrangers.drained(player);
		if (body instanceof Villager) {
			// (a villager doesn't survive it: an execution, the murder's blood besides)
			PowersCompat.executeByPlayer(level, body, player);
			return;
		}
		PowersCompat.knockOut(level, body, DRAIN_OUT);
		body.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, DRAIN_OUT + WITHERED, 1));
		body.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, DRAIN_OUT + WITHERED, 0));
	}
}
