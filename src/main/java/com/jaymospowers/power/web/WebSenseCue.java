package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.fight.Dodge;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * The danger sense's window (Black Panther port, row A3; Andy: "this would make the sense dodges and counters more skill
 * based and fair"). Spider-Sense no longer dodges for you. Just before a blow can land it tingles ({@link #CUE}: the bolts
 * flash and a chime only you hear), and for {@link #WINDOW} ticks a dodge ({@link Dodge}: a dash, a roll or a flip in the
 * air) takes it: for {@link #SLIP_TICKS} from that dodge, a blow misses you and opens the counter ({@link WebAscension#slip},
 * {@link WebCounter}), as many as your sense charges allow. A dodge with no tingle before it is only a dodge, and a blow
 * you didn't dodge for lands. A Web Zip fired in the window takes it just as a dodge does.
 * <p>What tingles: a mob that has you as its target, in a fighting mood, within its melee reach (no oftener than every
 * {@link #REST} ticks while it stays there), or a shot that isn't yours coming straight at you from within {@link #SHOT_NEAR}.
 */
public final class WebSenseCue {
	// ---- tuning ----
	/** How long after the tingle a dodge still takes it (ticks). */
	public static final int WINDOW = 10;
	/** The least time between two tingles (ticks). */
	static final int REST = 16;
	/** A taken window: blows miss for this long from the dodge (ticks). */
	static final int SLIP_TICKS = 10;
	/** A shot tingles when it is this near (blocks) and headed this straight at you (cosine). */
	static final double SHOT_NEAR = 8.0, SHOT_AIM = 0.94;
	/** The scan runs this often (ticks). */
	static final int SCAN_EVERY = 2;

	/** The game time of the last tingle (synced to everyone: the bolts flash over the head; the owner's screen edges). */
	public static final AttachmentType<Long> CUE = AttachmentRegistry.create(JaymosPowers.id("web_sense_cue"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** Until when (game time) a taken window makes blows miss. */
	private static final Map<UUID, Long> SLIP_UNTIL = new HashMap<>();

	private WebSenseCue() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WebSenseCue::tick);
		Dodge.onDodge((player, way) -> {
			take(player);
		});
		// a blade the dodge itself left cutting the air, in a taken window, still opens the counter
		Dodge.onPerfect((player, source) -> {
			if (slipping(player)) {
				WebAscension.slip(player, source, false);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SLIP_UNTIL.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SLIP_UNTIL.clear());
	}

	/** {@code player} got out of the way just now, by a dodge or a Web Zip: with the tingle still fresh, blows miss for a moment. */
	static void take(ServerPlayer player) {
		long now = player.level().getGameTime();
		if (Powers.has(player, WebPower.INSTANCE) && cued(player, now)) {
			SLIP_UNTIL.put(player.getUUID(), now + SLIP_TICKS);
		}
	}

	/** Whether the tingle was at most {@link #WINDOW} ticks ago. */
	private static boolean cued(Player player, long now) {
		Long at = player.getAttached(CUE);
		return at != null && now - at <= WINDOW;
	}

	/** Whether this player took the window with a dodge and blows still miss. */
	static boolean slipping(ServerPlayer player) {
		Long until = SLIP_UNTIL.get(player.getUUID());
		return until != null && player.level().getGameTime() <= until;
	}

	/** Client: how many ticks into the tingle's window, or -1 (the bolts flash meanwhile). */
	public static float cueing(Player player, float partialTick) {
		Long at = player.getAttached(CUE);
		if (at == null) {
			return -1.0F;
		}
		float t = player.level().getGameTime() + partialTick - at;
		return t >= 0.0F && t <= WINDOW ? t : -1.0F;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SCAN_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isAlive() && !player.isSpectator() && Powers.has(player, WebPower.INSTANCE)) {
				scan(player);
			}
		}
	}

	private static void scan(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = player.getAttached(CUE);
		if (last != null && now - last < REST) {
			return;
		}
		if (danger(player, level)) {
			player.setAttached(CUE, now);
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5F, 2.0F);
		}
	}

	/** Something is about to hit: a mob at you within its reach, or a shot headed straight for you. */
	private static boolean danger(ServerPlayer player, ServerLevel level) {
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(4.0),
			m -> m.isAlive() && m.getTarget() == player && m.isAggressive())) {
			if (mob.isWithinMeleeAttackRange(player)) {
				return true;
			}
		}
		Vec3 body = player.getBoundingBox().getCenter();
		for (Projectile shot : level.getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(SHOT_NEAR),
			p -> p.getOwner() != player && p.getDeltaMovement().lengthSqr() > 0.04)) {
			Vec3 to = body.subtract(shot.position());
			Vec3 v = shot.getDeltaMovement();
			if (to.lengthSqr() > 1.0E-4 && to.normalize().dot(v.normalize()) >= SHOT_AIM) {
				return true;
			}
		}
		return false;
	}
}
