package com.jaymospowers.power.nanite.server;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.unbound.Unbound;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A moment of lava protection (Andy's pick s4, from Nanotech Body): fall into lava with nanites in you (the switch on, and at
 * least {@link #LEAST} energy) and your cubes harden into a glowing shell for up to {@link #LONGEST} ticks. It comes up the
 * moment the lava first touches you, so not even that first burn gets through. Inside it lava and fire do you no harm, and it
 * shoves you up and back toward where you last stood (or the nearest bank); it costs {@link #COST} energy a second and cracks
 * when that runs out (then lava hurts as usual). Once out, your cubes smother the flames. Then it needs {@link #COOLDOWN} ticks
 * before it can come back: it saves you from a slip, not a swim.
 */
public final class LavaShellServer {
	private LavaShellServer() {
	}

	public static final float LEAST = 15.0F;
	public static final float COST = 15.0F;
	public static final int LONGEST = 40;
	public static final int COOLDOWN = 600;
	/** How far the shell looks for a bank when it doesn't know where you last stood (blocks). */
	private static final int BANK = 6;
	/** Where you last stood counts while it's no farther than this (blocks). */
	private static final double BACK_TO = 24.0;

	/** How fast it lifts you out of the lava, and how much of that goes each tick once you're above it (blocks a tick). */
	private static final double RISE = 0.42;
	private static final double FALL = 0.08;

	/** A shell that's up: until when (game time), and where it pushes its player (null: straight up). */
	private record Shell(long until, @Nullable Vec3 toward) {
	}

	private static final Map<UUID, Shell> SHELLS = new HashMap<>();
	/** When each player's shell can come back (game time). */
	private static final Map<UUID, Long> COOL = new HashMap<>();
	/** Where each player with nanites last stood out of lava. */
	private static final Map<UUID, Vec3> SAFE = new HashMap<>();

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(LavaShellServer::tick);
		// after everything else that keeps fire off someone: the shell comes up only for a burn that would have landed
		final Identifier last = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "lava_shell");
		ServerLivingEntityEvents.ALLOW_DAMAGE.addPhaseOrdering(Event.DEFAULT_PHASE, last);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(last, (entity, source, amount) -> !(entity instanceof ServerPlayer player) || !keepsOff(player, source));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SHELLS.remove(handler.getPlayer().getUUID());
			SAFE.remove(handler.getPlayer().getUUID());
		});
	}

	/** Lava or fire about to burn this player: does the shell take it (coming up for the lava's first touch)? */
	private static boolean keepsOff(final ServerPlayer player, final DamageSource source) {
		return source.is(DamageTypeTags.IS_FIRE) && (up(player) || touchesLava(player) && start(player));
	}

	/** In lava, or just reaching it (the burn comes before the game has noted that they're in it). */
	private static boolean touchesLava(final ServerPlayer player) {
		return player.isInLava() || BlockPos.betweenClosedStream(player.getBoundingBox()).anyMatch(pos -> player.level().getFluidState(pos).is(FluidTags.LAVA));
	}

	/** Is this player's shell up right now? */
	public static boolean up(final ServerPlayer player) {
		return SHELLS.containsKey(player.getUUID());
	}

	/** Brings the shell up if it can: the switch on, enough energy, not waiting, and no other protection from fire. */
	private static boolean start(final ServerPlayer player) {
		final UUID id = player.getUUID();
		final long now = player.level().getGameTime();
		if (player.isSpectator() || player.isCreative() || !player.isAlive() || now < COOL.getOrDefault(id, Long.MIN_VALUE)
			|| player.hasEffect(MobEffects.FIRE_RESISTANCE) || !NanoAttachments.get(player).feature(NanoFeatures.LAVA_SHELL)
			|| Unbound.on(player) || !EnergyRules.affords(player, LEAST)) {
			return false;
		}
		Vec3 toward = SAFE.get(id);
		if (toward == null || toward.distanceToSqr(player.position()) > BACK_TO * BACK_TO || toward.subtract(player.position()).horizontalDistance() < 1.0) {
			final BlockPos bank = bank(player.level(), player.blockPosition());
			toward = bank != null ? Vec3.atBottomCenterOf(bank) : null;
		}
		SHELLS.put(id, new Shell(now + LONGEST, toward));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 0.8F);
		tell(player, NanoPayloads.LavaShell.UP);
		push(player, toward, true);
		NaniteBody.event("[nanotech] {}'s lava shell came up at {}", player.getName().getString(), player.blockPosition().toShortString());
		return true;
	}

	/** The nearest spot on solid ground beside a lava pool, with room to stand (null: none close by). */
	private static @Nullable BlockPos bank(final ServerLevel level, final BlockPos from) {
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-BANK, -4, -BANK), from.offset(BANK, 8, BANK))) {
			final double distance = pos.distSqr(from);
			if (distance < bestDistance && Loaded.made(level, pos) && open(level, pos) && open(level, pos.above()) && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
				best = pos.immutable();
				bestDistance = distance;
			}
		}
		return best;
	}

	/** Nothing to bump into here, and nothing wet or burning. */
	private static boolean open(final ServerLevel level, final BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getFluidState(pos).isEmpty();
	}

	private static void tick(final MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			tick(player);
		}
	}

	/** Every tick, for every player with nanites: where they last stood safe, and their shell while it's up. */
	public static void tick(final ServerPlayer player) {
		if (!NanoAttachments.get(player).absorbed()) {
			return;
		}
		// (over land that isn't made yet there is no lava to read, and no safe spot to keep: looked at again next tick)
		if (!Loaded.under(player)) {
			return;
		}
		final Shell shell = SHELLS.get(player.getUUID());
		if (shell == null) {
			if (player.onGround() && !player.isInLava() && !player.isOnFire() && !overLava(player)) {
				SAFE.put(player.getUUID(), player.position());
			}
			return;
		}
		// up: it pays its way, and shoves you out (and on over the lava to the bank, if you come out above it)
		final boolean spent = player.level().getGameTime() > shell.until();
		if (spent || !NanoServer.drain(player, COST / 20.0F)) {
			end(player, !spent);
		} else if (player.isInLava()) {
			push(player, shell.toward(), true);
		} else if (!player.onGround() && overLava(player)) {
			push(player, shell.toward(), false);
		} else {
			end(player, false);
		}
	}

	/** Is there lava under this player (before anything solid, a few blocks down)? */
	private static boolean overLava(final ServerPlayer player) {
		final BlockPos.MutableBlockPos pos = player.blockPosition().mutable();
		for (int down = 0; down < 6; down++, pos.move(Direction.DOWN)) {
			if (player.level().getFluidState(pos).is(FluidTags.LAVA)) {
				return true;
			}
			if (!player.level().getBlockState(pos).getCollisionShape(player.level(), pos).isEmpty()) {
				return false;
			}
		}
		return false;
	}

	/** Back toward the bank (straight up when there's none known): in the lava, up and back; above it, on over it as you fall. */
	private static void push(final ServerPlayer player, final @Nullable Vec3 toward, final boolean up) {
		Vec3 back = Vec3.ZERO;
		if (toward != null) {
			final Vec3 way = new Vec3(toward.x - player.getX(), 0.0, toward.z - player.getZ());
			if (way.lengthSqr() > 1.0E-4) {
				back = way.normalize().scale(Math.min(0.32, way.length() * 0.5));
			}
		}
		player.setDeltaMovement(back.x, up ? RISE : Math.min(player.getKnownMovement().y, RISE) - FALL, back.z);
		player.needsSync = true;
		player.syncVelocity = true; // (a player moves themselves: this is what sends it to their own game)
		player.resetFallDistance();
	}

	/** The shell comes down: run out (cracked: energy gone) or done; then the wait. */
	private static void end(final ServerPlayer player, final boolean cracked) {
		SHELLS.remove(player.getUUID());
		COOL.put(player.getUUID(), player.level().getGameTime() + COOLDOWN);
		if (!player.isInLava()) {
			player.clearFire(); // (your cubes smother the flames)
		}
		if (cracked) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		}
		tell(player, cracked ? NanoPayloads.LavaShell.CRACKED : NanoPayloads.LavaShell.DOWN);
	}

	/** The glowing shell, for you and everyone who can see you. */
	private static void tell(final ServerPlayer player, final int state) {
		NanoServer.show(player, new NanoPayloads.LavaShell(player.getId(), state));
	}
}
