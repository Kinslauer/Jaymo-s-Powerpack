package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.core.wounds.Downed;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Solmeri's next move wakes in a fight (Andy's picks, 2026-12-26): it is earned as it always was ({@link GravitasKit#LEARN_AT}, the
 * gold's reach), and then waits for a moment that asks for it ({@link #asks}): Thunderclap when they are surrounded, Dash when somebody
 * gets away. The world goes quiet, the move's key shows by the crosshair, and pressing it throws the move, theirs from then on. Let
 * the moment pass and another comes ({@link #AGAIN}). Nothing is said in chat; the Gravitas page says what it is waiting for.
 */
public final class Waking {
	/** How long the key shows (ticks), how long after a missed one until the next can come, how often a fight is looked at. */
	public static final int SHOWS = 70;
	static final int AGAIN = 1200, EVERY = 5;
	/** How strong the move is this once; it starts at a tenth after. */
	static final float FIRST = 0.6F;
	/** A fight: a blow given or taken this lately (ticks), or somebody after them this near. */
	static final int FIGHTING = 100;
	static final double NEAR = 20.0;

	/** Server to client: {@code move} may be woken for {@code ticks} by the key slot {@code slot} is on ({@link WholeGold#SLOT}: the ultimate's); 0: the moment is over. */
	public record Moment(String move, int slot, int ticks, boolean woke) implements CustomPacketPayload {
		public static final Type<Moment> TYPE = new Type<>(JaymosPowers.id("gravitas_waking"));
		public static final StreamCodec<ByteBuf, Moment> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Moment::move, ByteBufCodecs.VAR_INT, Moment::slot,
			ByteBufCodecs.VAR_INT, Moment::ticks, ByteBufCodecs.BOOL, Moment::woke, Moment::new);

		@Override
		public Type<Moment> type() {
			return TYPE;
		}
	}

	/** {@code move}: null for the ultimate ({@link WholeGold}), which comes last. */
	private record Open(@Nullable GravitasMove move, int slot, long until) {
		String id() {
			return this.move == null ? WholeGold.ID : this.move.id();
		}
	}

	private static final Map<UUID, Open> OPEN = new HashMap<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();

	private Waking() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Moment.TYPE, Moment.CODEC);
	}

	static void forget(UUID id) {
		OPEN.remove(id);
		NEXT.remove(id);
	}

	static void clear() {
		OPEN.clear();
		NEXT.clear();
	}

	/** Every tick for one with the blood. */
	static void tick(ServerPlayer player) {
		long now = player.level().getGameTime();
		Open open = OPEN.get(player.getUUID());
		if (open != null) {
			if (now >= open.until() || !player.isAlive() || Downed.isDowned(player)) {
				over(player, open, false);
			}
			return;
		}
		if ((now + player.getId()) % EVERY != 0L || now < NEXT.getOrDefault(player.getUUID(), 0L) || !player.isAlive() || Downed.isDowned(player)) {
			return;
		}
		GravitasMove move = GravitasKit.waking(player);
		boolean whole = move == null && WholeGold.waking(player);
		if (move == null && !whole || GravitasActs.holding(player) || ChargedPunch.busy(player) || NeckGrab.holding(player) || Boulders.holding(player)) {
			return;
		}
		List<LivingEntity> foes = foes(player);
		if (!foes.isEmpty() && (whole ? WholeGold.asks(player, foes) : asks(player, move, foes))) {
			offer(player, move, now);
		}
	}

	private static void offer(ServerPlayer player, @Nullable GravitasMove move, long now) {
		// (the key it will sit on; with every key taken, the last of them, this once)
		int empty = GravitasKit.start(player).slots().indexOf("");
		Open open = new Open(move, move == null ? WholeGold.SLOT : empty >= 0 ? empty : 3, now + SHOWS);
		OPEN.put(player.getUUID(), open);
		ServerPlayNetworking.send(player, new Moment(open.id(), open.slot(), SHOWS, false));
	}

	private static void over(ServerPlayer player, Open open, boolean woke) {
		OPEN.remove(player.getUUID());
		NEXT.put(player.getUUID(), player.level().getGameTime() + AGAIN);
		if (ServerPlayNetworking.canSend(player, Moment.TYPE)) {
			ServerPlayNetworking.send(player, new Moment(open.id(), open.slot(), 0, woke));
		}
	}

	/** An ability key ({@code key}: 0 to 3, with Sneak or without) pressed while a moment is open: the move wakes. The slot it's on, or -1. */
	static int press(ServerLevel level, ServerPlayer player, int key) {
		Open open = OPEN.isEmpty() ? null : OPEN.get(player.getUUID());
		if (open == null || open.move() == null || open.slot() % 4 != key) {
			return -1;
		}
		over(player, open, true);
		GravitasKit.learn(player, open.move());
		GravitasActs.use(level, player, open.move(), FIRST * GravitasKit.grown(player));
		player.sendOverlayMessage(GravitasKit.name(open.move()).copy().withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		Vec3 at = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
		AirFx.shockwave(level, player.position(), 4.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6F, 1.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.5F, 1.4F);
		Shakes.around(level, at, 10.0, 0.6F);
		return open.slot();
	}

	/** C pressed while the ultimate's moment is open: it wakes, and begins. False if there is no such moment. */
	static boolean ultimate(ServerPlayer player) {
		Open open = OPEN.isEmpty() ? null : OPEN.get(player.getUUID());
		if (open == null || open.move() != null) {
			return false;
		}
		over(player, open, true);
		WholeGold.woke(player);
		return true;
	}

	/** Whoever is in a fight with {@code player} now and near. */
	private static List<LivingEntity> foes(ServerPlayer player) {
		List<LivingEntity> foes = new ArrayList<>();
		int now = player.tickCount;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(NEAR), e -> !GravitasActs.spares(player, e) && !Downed.isDowned(e))) {
			boolean struck = player.getLastHurtMob() == e && now - player.getLastHurtMobTimestamp() < FIGHTING;
			boolean striker = player.getLastHurtByMob() == e && now - player.getLastHurtByMobTimestamp() < FIGHTING;
			if (struck || striker || !(e instanceof Player) && e instanceof Mob mob && mob.getTarget() == player && player.hasLineOfSight(mob)) {
				foes.add(e);
			}
		}
		return foes;
	}

	/** Whether this moment of {@code player}'s fight with {@code foes} asks for {@code move}. */
	static boolean asks(ServerPlayer player, GravitasMove move, List<LivingEntity> foes) {
		int close = 0, hands = 0;
		boolean ahead = false, away = false;
		Vec3 look = GravitasActs.forward(player);
		for (LivingEntity foe : foes) {
			double gap = foe.distanceTo(player);
			Vec3 to = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			boolean facing = to.lengthSqr() < 1.0E-4 || to.normalize().dot(look) > 0.7;
			if (gap < 6.0) {
				close++;
			}
			if (gap < 3.6) {
				hands++;
				ahead |= facing;
			}
			// (out of reach, and not coming: backing off, or shooting)
			away |= gap > 5.0 && facing && foe.getDeltaMovement().dot(to) > -0.02 * to.length();
		}
		boolean hurt = player.getHealth() < player.getMaxHealth() * 0.5F;
		return switch (move) {
			case SONIC_PUNCH -> true;
			case DASH -> away;
			case GRAB -> ahead && hands == 1;
			case BARRAGE -> ahead && close == 1;
			case LETHAL_CHOP -> ahead && hands >= 2;
			case SUPER_SPEED -> player.onGround() && player.isSprinting();
			case THUNDERCLAP -> close >= 3;
			case SKY_BREAKER -> ahead && (close >= 2 || hurt);
		};
	}
}
