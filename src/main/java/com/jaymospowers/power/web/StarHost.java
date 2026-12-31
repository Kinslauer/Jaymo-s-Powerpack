package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.HeavyBlood;
import com.jaymospowers.core.LastAnswer;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.mortal.gravitas.GravitasKit;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The star's host (Andy's picks, 2026-12-30; docs/Reef-Invasion-Plan.md). Once the sky has been shut {@link #NIGHTS} nights, a piece of the
 * star the Reef swallowed, brought home and held up under the black, settles in whoever holds it, one of them at a time, till the sky
 * breaks. What it gives:
 * <ul>
 * <li>Whatever they hit with burns, and hurts him and his the more ({@link ReefKing#starred}); one blow throws back whoever he's taken and
 * burns the black out of them ({@link Taken}).</li>
 * <li>"This can give a non Solmeri their power and gravitas": the gold up to the shoulder, all eight moves at their full strength, All of It
 * on C and the flight that goes with it (Kingdoms' {@code GravitasPlayers.lend}). Somebody with a power of their own has it put aside for
 * these, or has it back, on the powers screen ({@link #keys}).</li>
 * <li>"And give a Solmeri a new ultimate": {@link StarWeight}, on Sneak + C held.</li>
 * </ul>
 * What they had of the gold before, if anything, is put back as it was when it leaves them.
 */
public final class StarHost {
	// ---- tuning ----
	/** The sky has to have been shut this many nights. */
	static final int NIGHTS = 5;
	/** Held up this long (looks, {@link #LOOK} ticks apart), it settles; carried, it rings this often (looks). */
	private static final int HELD = 6, RINGS = 12, LOOK = 10;
	/** What burning weapons do: seconds alight, and this much of the blow again to anything of his. */
	private static final float ALIGHT = 5.0F, MORE = 0.5F;
	private static final double THROWS = 1.3;
	static final int GOLD = 0xFFD070, WHITE = 0xFFF0C8;

	private static final int ON = 1, LENT = 2, KEYS = 4;

	/** On the host: that they are ({@link #ON}), that the gold in them is only lent, and that it's on their keys. Told to them alone. */
	private static final AttachmentType<Integer> HOST = AttachmentRegistry.create(JaymosPowers.id("reef_star_host"),
		b -> b.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
	/** On the host: the moves they knew in some earlier life, kept for them while the star's are there. */
	private static final AttachmentType<GravitasKit.Kit> BEFORE = AttachmentRegistry.create(JaymosPowers.id("reef_star_before"),
		b -> b.persistent(GravitasKit.Kit.CODEC).copyOnDeath());
	/** On the Overworld: who it's in. */
	private static final AttachmentType<UUID> WHOSE = AttachmentRegistry.create(JaymosPowers.id("reef_star_whose"), b -> b.persistent(UUIDUtil.CODEC));

	/** Client to server: the star's moves on the keys, or their own power's. */
	public record PutKeys(boolean star) implements CustomPacketPayload {
		public static final Type<PutKeys> TYPE = new Type<>(JaymosPowers.id("reef_star_keys"));
		public static final StreamCodec<ByteBuf, PutKeys> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, PutKeys::star, PutKeys::new);

		@Override
		public Type<PutKeys> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, Integer> LOOKS = new HashMap<>();
	/** A blow of the star's own is landing: it lights nothing more. */
	private static boolean burning;

	private StarHost() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(PutKeys.TYPE, PutKeys.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(PutKeys.TYPE, (payload, context) -> keys(context.player(), payload.star()));
		StarWeight.register();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (sun(player)) {
					StarWeight.tick(player);
				}
				if ((server.getTickCount() + player.getId()) % LOOK == 0) {
					look(server, player);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LOOKS.clear());
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (taken > 0.0F && !blocked && !burning) {
				burns(entity, source, taken);
			}
		});
	}

	// ---- either side --------------------------------------------------------------------------------------------------

	/** Whether the star is in {@code player}. */
	public static boolean is(Player player) {
		return flags(player) != 0;
	}

	/** Whether the gold in {@code player} is the star's, and not their own blood's. */
	public static boolean lent(Player player) {
		return (flags(player) & LENT) != 0;
	}

	/** Whether the star's moves are on {@code player}'s keys, whatever power they have besides. */
	public static boolean keys(Player player) {
		return (flags(player) & (LENT | KEYS)) == (LENT | KEYS);
	}

	/** Whether {@code player} is a Solmeri with the star in them, who has {@link StarWeight}. */
	public static boolean sun(Player player) {
		return is(player) && !lent(player);
	}

	/** C pressed or let go by one of the Solmeri: true if it was {@link StarWeight}'s; {@code tap}: what a short press does. */
	public static boolean sunKey(ServerPlayer player, boolean down, Runnable tap) {
		return sun(player) && (StarWeight.MOVE.running().test(player) || GodTier.key(player, down, StarWeight.MOVE, tap));
	}

	private static int flags(Player player) {
		return player.getAttachedOrElse(HOST, 0);
	}

	// ---- it comes, and it goes ----------------------------------------------------------------------------------------

	/** Whether it can settle in anybody now. */
	static boolean may(MinecraftServer server) {
		return BlackShell.here(server) && ShellNights.nights(server) >= NIGHTS;
	}

	private static void look(MinecraftServer server, ServerPlayer player) {
		if (is(player)) {
			UUID whose = server.overworld().getAttached(WHOSE);
			if (!BlackShell.here(server) || whose == null || !whose.equals(player.getUUID())) {
				leaves(player);
			} else if (player.isAlive() && !player.isSpectator()) {
				glows(player);
			}
			return;
		}
		boolean held = player.getMainHandItem().is(PodFuel.STAR_PIECE) || player.getOffhandItem().is(PodFuel.STAR_PIECE);
		if (!held && player.tickCount / LOOK % RINGS != 0 || player.level().dimension() != Level.OVERWORLD || player.isSpectator() || !player.isAlive() || Downed.isDowned(player)
			|| !may(server) || taken(server)) {
			LOOKS.remove(player.getUUID());
			return;
		}
		ServerLevel level = player.level();
		if (!held) {
			if (player.getInventory().contains(stack -> stack.is(PodFuel.STAR_PIECE))) {
				// (it knows where it is: it rings in the bag till somebody holds it up)
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 0.7F);
				level.sendParticles(MagicFx.wisp(GOLD, 1.0F), player.getX(), player.getY() + 1.0, player.getZ(), 5, 0.3, 0.3, 0.3, 0.02);
			}
			return;
		}
		int looks = LOOKS.merge(player.getUUID(), 1, Integer::sum);
		Vec3 at = player.getEyePosition().add(player.getViewVector(1.0F).scale(0.8));
		MagicFx.orb(level, at, 0.2F + 0.12F * looks, GOLD, LOOK + 2);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2F, 0.5F + 0.12F * looks);
		if (looks >= HELD) {
			LOOKS.remove(player.getUUID());
			ItemStack piece = player.getMainHandItem().is(PodFuel.STAR_PIECE) ? player.getMainHandItem() : player.getItemInHand(InteractionHand.OFF_HAND);
			if (!player.isCreative()) {
				piece.shrink(1);
			}
			settles(player);
		}
	}

	/** Whether somebody who's about has it already (one who has left it waits for no longer than that). */
	private static boolean taken(MinecraftServer server) {
		UUID whose = server.overworld().getAttached(WHOSE);
		return whose != null && server.getPlayerList().getPlayer(whose) instanceof ServerPlayer host && is(host);
	}

	/** It's in {@code player} now. */
	static void settles(ServerPlayer player) {
		ServerLevel level = player.level();
		boolean own = HeavyBlood.is(player);
		level.getServer().overworld().setAttached(WHOSE, player.getUUID());
		if (own) {
			player.setAttached(HOST, ON);
			// (theirs at once: the star offers itself to nobody)
			LastAnswer.first(player, StarWeight.ID);
		} else {
			player.setAttached(HOST, ON | LENT | KEYS);
			player.setAttached(BEFORE, GravitasKit.of(player));
			GravitasKit.lend(player);
			KingdomsCompat.call("GravitasPlayers", "lend", new Class<?>[] {ServerPlayer.class}, null, player);
			Powers.releaseKeys(player);
		}
		Vec3 at = player.position();
		MagicFx.beam(level, at.add(0.0, 60.0, 0.0), at, 1.2F, GOLD, 50);
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 6.0F, GOLD);
		MagicFx.ring(level, at.add(0.0, 0.2, 0.0), 14.0F, WHITE);
		Shakes.around(level, at, 32.0, 0.9F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2.5F, 0.7F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 1.0F, 1.5F);
		player.setHealth(player.getMaxHealth());
		player.sendOverlayMessage(Component.translatable(own ? "message.jaymospowers.star_host.sun" : Powers.of(player) != null ? "message.jaymospowers.star_host.beside"
			: "message.jaymospowers.star_host.lent", Component.keybind("key.sneak"), Component.keybind("key.jaymospowers.ultimate")).withStyle(ChatFormatting.GOLD));
	}

	/** It has gone out of {@code player}: what was only lent goes with it, and what they had before is back. */
	static void leaves(ServerPlayer player) {
		boolean lent = lent(player);
		if (keys(player)) {
			Powers.releaseKeys(player);
		}
		StarWeight.lost(player);
		player.removeAttached(HOST);
		if (lent) {
			GravitasKit.takeBack(player, player.getAttachedOrElse(BEFORE, GravitasKit.Kit.NONE));
			player.removeAttached(BEFORE);
			KingdomsCompat.call("GravitasPlayers", "takeBack", new Class<?>[] {ServerPlayer.class}, null, player);
		}
		ServerLevel home = player.level().getServer().overworld();
		if (player.getUUID().equals(home.getAttached(WHOSE))) {
			home.removeAttached(WHOSE);
		}
		ServerLevel level = player.level();
		Vec3 at = player.position().add(0.0, 1.0, 0.0);
		MagicFx.beam(level, at, at.add(0.0, 60.0, 0.0), 0.5F, GOLD, 40);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.5F, 1.2F);
	}

	private static void keys(ServerPlayer player, boolean star) {
		if (lent(player) && keys(player) != star) {
			Powers.releaseKeys(player);
			player.setAttached(HOST, star ? flags(player) | KEYS : flags(player) & ~KEYS);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, star ? 1.2F : 0.6F);
		}
	}

	// ---- what it does ------------------------------------------------------------------------------------------------

	/** Fire runs along whatever they fight with. */
	private static void glows(ServerPlayer player) {
		ServerLevel level = player.level();
		if (player.getMainHandItem().isEmpty() && !com.jaymospowers.fight.FightMode.on(player)) {
			return;
		}
		double yaw = Math.toRadians(player.yBodyRot), side = player.getMainArm() == HumanoidArm.RIGHT ? 1.0 : -1.0;
		Vec3 hand = player.position().add(-Math.cos(yaw) * 0.45 * side - Math.sin(yaw) * 0.35, player.getBbHeight() * 0.5, -Math.sin(yaw) * 0.45 * side + Math.cos(yaw) * 0.35);
		level.sendParticles(MagicFx.wisp(GOLD, 0.9F), hand.x, hand.y, hand.z, 4, 0.12, 0.3, 0.12, 0.02);
	}

	private static void burns(LivingEntity victim, DamageSource source, float taken) {
		if (!(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player || !is(player) || victim == player || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 at = victim.position().add(0.0, victim.getBbHeight() * 0.6, 0.0);
		level.sendParticles(MagicFx.wisp(GOLD, 1.1F), at.x, at.y, at.z, 6, 0.25, 0.3, 0.25, 0.05);
		if (victim instanceof Mob mob && Taken.is(mob) && mob.isAlive()) {
			Vec3 away = victim.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			Vec3 out = away.lengthSqr() < 1.0E-4 ? player.getViewVector(1.0F) : away.normalize();
			Taken.free(level, mob, player);
			mob.push(out.x * THROWS, 0.5, out.z * THROWS);
			mob.syncVelocity = true;
			MagicFx.blast(level, at, 2.0F, GOLD);
			return;
		}
		if (victim instanceof Player other && !player.canHarmPlayer(other)) {
			return;
		}
		victim.igniteForSeconds(ALIGHT);
		if (his(victim) && victim.isAlive()) {
			burning = true;
			try {
				victim.damageCooldownTime = 0;
				victim.hurtServer(level, level.damageSources().playerAttack(player), taken * MORE);
			} finally {
				burning = false;
			}
		}
	}

	/** Whether {@code e} is one of his: a drake, a wearer of the black, himself (whose own fight reckons it: {@link ReefKing#starred}). */
	private static boolean his(LivingEntity e) {
		return !ReefKing.is(e) && (WebInhabit.isHost(e) || e.getType() == ReefWorld.DRAKE);
	}
}
