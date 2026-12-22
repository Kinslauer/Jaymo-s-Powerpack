package com.jaymospowers.power.nanite.server;

import com.jaymospowers.combat.ColdHits;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.ArrowRules;
import com.jaymospowers.power.nanite.form.ChillRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.unbound.Unbound;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.item.Items;

/**
 * The chill (see ChillRules), on the world's side: cold hitting a nanite body, the chill wearing off, and warmth or a jolt
 * ending it early. While it lasts, the body's state says so (NanoState.chillEnds): that's what stops the powers, on both
 * sides, and what each player's game draws (the frost on the cubes and at the screen's edges).
 */
public final class ChillServer {
	private ChillServer() {
	}

	/** A run of chills: how many so far (0: the first), and when the last one started (game time). */
	private record Run(int chain, long at) {
	}

	private static final Map<UUID, Run> RUNS = new HashMap<>();
	/** How many snowballs stack (16 in the plain game): they're what chills nanites, so they come by the stack. */
	public static final int SNOWBALL_STACK = 64;

	public static void init() {
		DefaultItemComponentEvents.MODIFY.register(context -> context.modify(Items.SNOWBALL,
			builder -> builder.set(DataComponents.MAX_STACK_SIZE, SNOWBALL_STACK)));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			// (not the frost's own bite in powder snow: being in it does that already; snowballs, which don't hurt, come by NaniteSnowballMixin)
			if (blocked || !(entity instanceof ServerPlayer player) || source.is(DamageTypes.FREEZE) && source.getEntity() == null) {
				return;
			}
			if (ArrowRules.strays(source.getDirectEntity()) || ColdHits.cold(player, source)) {
				chill(player, source.getMsgId());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> RUNS.remove(handler.getPlayer().getUUID()));
	}

	/** Can cold get to this player's nanites? (Not in creative; as The Unbound, a freezing hit ends it instead: see Unbound.) */
	private static boolean coldable(final ServerPlayer player) {
		return NanoAttachments.get(player).absorbed() && !player.isCreative() && !player.isSpectator() && player.isAlive() && !Unbound.on(player);
	}

	/** A cold hit: this player's nanites chill. Returns whether they could. */
	public static boolean chill(final ServerPlayer player, final String what) {
		if (!coldable(player)) {
			return false;
		}
		final long now = player.level().getGameTime();
		final Run last = RUNS.get(player.getUUID());
		// right after another chill, a shorter one; a while unhit, a full one again
		final int chain = last == null || now - last.at() > ChillRules.CHAIN_RESET ? 0 : last.chain() + 1;
		RUNS.put(player.getUUID(), new Run(chain, now));
		hold(player, now + ChillRules.length(chain), what);
		return true;
	}

	/** Keeps this player chilled until at least {@code until} (a longer chill already on stays as it is). */
	private static void hold(final ServerPlayer player, final long until, final String what) {
		final NanoState state = NanoAttachments.get(player);
		if (state.chilled() && state.chillEnds() >= until) {
			return;
		}
		final boolean fresh = !state.chilled();
		final NanoState next = state.withChill(until);
		NanoServer.setForm(player, fresh ? ontoGlider(player, next) : next);
		if (fresh) {
			final ServerLevel level = player.level();
			level.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + player.getBbHeight() * 0.55, player.getZ(), 26,
				player.getBbWidth() * 0.45, player.getBbHeight() * 0.3, player.getBbWidth() * 0.45, 0.02);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 0.8F, 1.35F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BUCKET_FILL_POWDER_SNOW, SoundSource.PLAYERS, 0.9F, 1.2F);
			player.sendOverlayMessage(Txt.t("chill.chilled", "Chilled: your nanites are too cold to reshape").withStyle(ChatFormatting.AQUA));
			NaniteBody.event("[nanotech] {} was chilled by {} ({} ticks)", player.getName().getString(), what, until - level.getGameTime());
		}
	}

	/** Up in the air on thrusters or as the swarm when the nanites stop: the glider catches you (as when energy runs out). */
	private static NanoState ontoGlider(final ServerPlayer player, final NanoState state) {
		if ((state.form() == NanoForm.THRUST || state.form() == NanoForm.SWARM) && state.feature(NanoFeatures.GLIDER) && !player.onGround()
			&& !player.isInWater() && !player.isPassenger()
			&& player.level().noCollision(player, player.getBoundingBox().expandTowards(0.0, -3.0, 0.0))) {
			player.resetFallDistance();
			player.startFallFlying();
			return state.withForm(NanoForm.GLIDER);
		}
		return state;
	}

	/** Warmed up (Medical Nanites, a kinetic charge let off, lava, fire, a big fall): the chill is over. */
	public static void warm(final ServerPlayer player, final String why) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.chilled()) {
			return;
		}
		NanoServer.setForm(player, state.withChill(0L));
		final ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + player.getBbHeight() * 0.5, player.getZ(), 10,
			player.getBbWidth() * 0.4, player.getBbHeight() * 0.3, player.getBbWidth() * 0.4, 0.01);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.35F, 1.7F);
		NaniteBody.event("[nanotech] {} warmed up ({})", player.getName().getString(), why);
	}

	/** Every tick, for every player (before their powers): powder snow keeps a chill on; warmth and water end it early. */
	public static void tick(final ServerPlayer player) {
		final NanoState before = NanoAttachments.get(player);
		if (!before.chilled() && !player.isInPowderSnow) {
			if (before.chillEnds() != 0L) {
				NanoServer.setForm(player, before.withChill(0L)); // (the nanites are out: no chill left)
			}
			return;
		}
		if (!coldable(player)) {
			if (before.chilled()) {
				NanoServer.setForm(player, before.withChill(0L));
			}
			return;
		}
		final long now = player.level().getGameTime();
		if (player.isInPowderSnow) {
			hold(player, now + ChillRules.POWDER_SNOW, "powder snow");
		}
		final NanoState state = NanoAttachments.get(player);
		if (player.isInLava() || player.isOnFire()) {
			warm(player, player.isInLava() ? "lava" : "fire");
		} else if (player.isInWater() && state.chillEnds() > now + ChillRules.WATER_LEFT) {
			NanoServer.setForm(player, state.withChill(now + ChillRules.WATER_LEFT));
		} else if (now >= state.chillEnds()) {
			// worn off
			NanoServer.setForm(player, state.withChill(0L));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.35F, 2.0F);
		}
	}

	/** Landed from a fall this high: a big one shakes the cold off (a smaller one some of it). */
	public static void landed(final ServerPlayer player, final double fallDistance) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.chilled()) {
			return;
		}
		final long now = player.level().getGameTime();
		final int left = (int) Math.max(0L, state.chillEnds() - now);
		final int after = ChillRules.afterFall(left, fallDistance);
		if (after <= 0) {
			warm(player, "a fall");
		} else if (after < left) {
			NanoServer.setForm(player, state.withChill(now + after));
		}
	}
}
