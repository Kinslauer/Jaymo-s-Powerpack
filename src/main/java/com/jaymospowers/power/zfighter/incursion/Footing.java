package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.gravity.GravityOverturn;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.zfighter.incursion.Upfall.Pull;
import com.jaymospowers.power.zfighter.incursion.Upfall.Stage;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jspecify.annotations.Nullable;

/**
 * A player's own weight under a falling world ({@link Upfall}; Andy's pick, "you surges"). From the third day you're lighter:
 * you jump higher and land softer. In the last few minutes it surges, and lifts you off the ground for a few seconds.
 * <ul>
 * <li>A roof stops you. Sneaking on the ground as it surges, or on a ladder, you hold on and stay.</li>
 * <li>Whoever has the Gravity power keeps their own weight ("steady gravity"), and so does everyone in an Immense Field or
 * near Dunna of the Farwatch ({@link Upfall#held}).</li>
 * <li>Over the {@link Crossing line} between the two worlds you fall up, onto the other one.</li>
 * </ul>
 */
final class Footing {
	// ---- tuning ----
	/** The weight off you as the third day ends and as the last few minutes begin (shares), and the further you fall free then. */
	private static final double LIGHTER = 0.35, LIGHTEST = 0.55, SOFTER = 9.0;
	/** The weight off you while it surges: a little more than all of it, so you rise about eight blocks. */
	private static final double SURGE = 1.06;
	/** How long a surge lasts, how long between them (least, and up to this much more), and how long before one it's heard (ticks). */
	private static final int LASTS = 70, BETWEEN = 500, SPREAD = 400, HEARD = 40;
	private static final int EVERY = 5;
	private static final Identifier WEIGHT_ID = JaymosPowers.id("upfall_weight"), FALL_ID = JaymosPowers.id("upfall_safe_fall");

	/** When the next surge is, and when the one that's on ends (server ticks); -1 for none. */
	private static int next = -1, until = -1;
	/** Whoever is holding on to the ground through one. */
	private static final Set<UUID> GRIPS = new HashSet<>();
	/** Whoever is over the {@link Crossing line}, falling up. */
	private static final Set<UUID> TURNED = new HashSet<>();

	private Footing() {
	}

	static void forget() {
		next = until = -1;
		GRIPS.clear();
		TURNED.clear();
	}

	/** Whether it's surging now, under a {@code pull} that's come that far (one clock does for them all). */
	static boolean surging(@Nullable Pull pull) {
		return until >= 0 && pull != null && pull.has(Stage.SURGES);
	}

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		Crossing.tick(server, player -> TURNED.contains(player.getUUID()));
		if (now % EVERY != 0) {
			return;
		}
		surge(server, now);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			weigh(player);
		}
	}

	/** On with the surges' clock: it only runs in the last few minutes of any. */
	private static void surge(MinecraftServer server, int now) {
		if (Incursion.state(server).near() < Stage.SURGES.from) {
			next = until = -1;
			return;
		}
		if (next < 0) {
			next = now + BETWEEN / 2;
		}
		if (until >= 0 && now >= until) {
			until = -1;
			next = now + BETWEEN + server.overworld().getRandom().nextInt(SPREAD);
		} else if (until < 0 && now >= next) {
			until = now + LASTS;
		} else if (until < 0 && now >= next - HEARD && now < next - HEARD + EVERY) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Pull pull = Upfall.on(player.level());
				if (pull != null && pull.has(Stage.SURGES) && Upfall.reaches(player.level(), player.getY())) {
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.AMBIENT, 0.8F, 0.5F);
				}
			}
		}
	}

	private static void weigh(ServerPlayer player) {
		ServerLevel level = player.level();
		Pull pull = Upfall.on(level);
		boolean light = pull != null && pull.has(Stage.GATHERING) && player.isAlive() && !player.isSpectator() && !own(player) && Adrift.open(level, player);
		boolean over = light && player.getY() > Crossing.line(level, pull);
		boolean lifts = light && (surging(pull) || over) && pull.left() >= 1.0F && !player.isPassenger() && !player.isInWater() && !player.isSleeping() && !flies(player);
		boolean grips = lifts && (player.onGround() && player.isShiftKeyDown() || player.onClimbable());
		grip(player, grips && !player.onClimbable());
		if (over && lifts && !grips) {
			if (TURNED.add(player.getUUID())) {
				Crossing.turns(player);
			}
		} else {
			TURNED.remove(player.getUUID());
		}
		double off = light ? lighter(pull) : 0.0;
		set(player, Attributes.GRAVITY, WEIGHT_ID, lifts && !grips ? over ? -1.0 - Crossing.TURNED : -SURGE : -off, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		set(player, Attributes.SAFE_FALL_DISTANCE, FALL_ID, off / LIGHTEST * SOFTER, AttributeModifier.Operation.ADD_VALUE);
	}

	/** The share of your weight that's off you between surges. */
	static double lighter(Pull pull) {
		double off = pull.has(Stage.FOLK) ? Mth.lerp((double) pull.into(Stage.FOLK), LIGHTER, LIGHTEST) : LIGHTER * pull.into(Stage.GATHERING);
		return off * pull.left();
	}

	/** Whose weight is their own: only a Gravity user says what {@code player} weighs. */
	private static boolean own(ServerPlayer player) {
		return Powers.has(player, GravityPower.INSTANCE) || GravityPower.lifted(player) || player.getAttached(GravityOverturn.FLIPPED) != null;
	}

	/** Whether they're flying by themselves already. */
	private static boolean flies(ServerPlayer player) {
		Power power = Powers.of(player);
		return player.getAbilities().flying || player.isFallFlying() || power != null && power.allowsFloating(player);
	}

	/** Down on the ground, holding on to it, or done with that. */
	private static void grip(ServerPlayer player, boolean grips) {
		if (grips ? GRIPS.add(player.getUUID()) : GRIPS.remove(player.getUUID())) {
			if (grips) {
				player.setAttached(GravityOverturn.GRASP, player.level().getGameTime());
			} else {
				player.removeAttached(GravityOverturn.GRASP);
			}
		}
	}

	private static void set(ServerPlayer player, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		AttributeModifier now = instance.getModifier(id);
		if (Math.abs(amount) < 1.0E-3) {
			if (now != null) {
				instance.removeModifier(id);
			}
		} else if (now == null || Math.abs(now.amount() - amount) > 1.0E-3) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
		}
	}
}
