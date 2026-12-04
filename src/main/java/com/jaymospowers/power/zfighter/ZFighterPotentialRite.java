package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.fx.MagicFx;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * The Unlocked Potential rite as a long, still scene (Z Fighter beat sheet L7). You sit; the Keeper (or a Verdant elder)
 * walks slowly round you, saying nothing, for a whole night, which on your screen runs by in about {@link #RITE_TICKS}
 * ticks (a real minute: {@code ZFighterScenes#NIGHT}, the stars wheeling, the moon going down, the east paling; the
 * world's own time is untouched). At dawn he stops, your view is drawn to the sunrise, and your potential wakes
 * ({@link ZFighterPotential#rite}). Get up or move and he starts over, without a word, once you've settled again.
 * <p>
 * While he walks he carries the {@code jaymospowers_led} tag, which Jaymo's Kingdoms' post-keeping leaves alone; after,
 * he's set back where he stood.
 */
public final class ZFighterPotentialRite {
	/** How long the night runs (ticks), how far round you he walks, and how long one round takes. */
	static final int RITE_TICKS = 1200, LAP_TICKS = 300;
	static final double ROUND = 2.2;
	/** Moved this far (blocks, flat) and the rite starts over; this far and it's left. Still this long, it starts again. */
	static final double FIDGET = 0.35, LEFT = 10.0;
	static final int SETTLE_TICKS = 30;
	/** The dawn: how long your view is drawn to the sunrise before your potential wakes. */
	static final int DAWN_TICKS = 70;
	static final String LED_TAG = "jaymospowers_led";
	static final int LIGHT = 0xFFE6B0;

	private static final class Rite {
		final UUID player;
		final LivingEntity elder;
		final Vec3 post;
		final float postYaw;
		Vec3 centre;
		/** Ticks of the night (0 while waiting to settle), ticks still since moving, ticks of the dawn (0 before it). */
		int t, still, dawn;
		boolean waiting;
		double angle;

		Rite(UUID player, LivingEntity elder, Vec3 centre) {
			this.player = player;
			this.elder = elder;
			this.post = elder.position();
			this.postYaw = elder.getYRot();
			this.centre = centre;
		}
	}

	private static final Map<UUID, Rite> RITES = new HashMap<>();

	private ZFighterPotentialRite() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterPotentialRite::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Rite r : RITES.values()) {
				release(r);
			}
			RITES.clear();
		});
	}

	/** {@code elder} holds the rite for {@code player}: at night, with a form mastered, it begins. */
	static void begin(ServerPlayer player, LivingEntity elder) {
		ServerLevel level = player.level();
		if (ZFighterPotential.strongest(player) == 0) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_potential_unready").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!level.isDarkOutside()) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_potential_night").withStyle(ChatFormatting.GRAY));
			return;
		}
		for (Rite r : RITES.values()) {
			if (r.elder == elder || r.player.equals(player.getUUID())) {
				return;
			}
		}
		Rite rite = new Rite(player.getUUID(), elder, player.position());
		Vec3 from = elder.position().subtract(player.position());
		rite.angle = Math.atan2(from.z, from.x);
		RITES.put(player.getUUID(), rite);
		elder.addTag(LED_TAG);
		if (elder instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		Meditate.sitHere(player);
		ZFighterScenes.night(player, RITE_TICKS);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.6F, 0.5F);
	}

	private static void tick(MinecraftServer server) {
		Iterator<Rite> it = RITES.values().iterator();
		while (it.hasNext()) {
			Rite r = it.next();
			if (step(server, r)) {
				release(r);
				it.remove();
			}
		}
	}

	/** A tick of one rite. True when it's over (done or left). */
	private static boolean step(MinecraftServer server, Rite r) {
		ServerPlayer player = server.getPlayerList().getPlayer(r.player);
		LivingEntity elder = r.elder;
		if (player == null || !player.isAlive() || !elder.isAlive() || player.level() != elder.level() || flat(player.position(), r.post) > LEFT) {
			if (player != null) {
				ZFighterScenes.night(player, 0);
			}
			return true;
		}
		ServerLevel level = player.level();
		if (r.dawn > 0) {
			// dawn: he's stopped, facing you; then it wakes
			face(elder, player.position());
			if (++r.dawn >= DAWN_TICKS) {
				ZFighterPotential.rite(player, elder);
				return true;
			}
			return false;
		}
		boolean moved = flat(player.position(), r.centre) > FIDGET || Math.abs(player.getY() - r.centre.y) > 0.6 || !Meditate.seated(player);
		if (!r.waiting && moved) {
			// fidgeted: he starts over, and says nothing
			r.waiting = true;
			r.still = 0;
			r.t = 0;
			ZFighterScenes.night(player, 0);
		}
		if (r.waiting) {
			face(elder, player.position());
			r.still = flat(player.position(), r.centre) > 0.05 ? 0 : r.still + 1;
			r.centre = player.position();
			if (r.still >= SETTLE_TICKS) {
				if (Meditate.sitHere(player)) {
					r.waiting = false;
					r.centre = player.position();
					ZFighterScenes.night(player, RITE_TICKS);
				}
			}
			return false;
		}
		r.t++;
		r.angle += Math.PI * 2.0 / LAP_TICKS;
		double x = r.centre.x + Math.cos(r.angle) * ROUND, z = r.centre.z + Math.sin(r.angle) * ROUND;
		elder.setPos(x, r.centre.y, z);
		// facing the way he walks
		float yaw = (float)(r.angle * Mth.RAD_TO_DEG);
		elder.setYRot(yaw);
		elder.setYBodyRot(yaw);
		elder.setYHeadRot(yaw);
		if (r.t % 40 == 0) {
			level.sendParticles(MagicFx.wisp(LIGHT, 0.8F), x, r.centre.y + 0.1, z, 2, 0.1, 0.0, 0.1, 0.0);
		}
		if (r.t >= RITE_TICKS) {
			r.dawn = 1;
			// the dawn shot: your view to the sunrise, in the east
			ZFighterScenes.look(player, player.getEyePosition().add(80.0, 6.0, 0.0), DAWN_TICKS);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.7F, 0.6F);
		}
		return false;
	}

	/** He goes back to where he stood, and his post is his again. */
	private static void release(Rite r) {
		LivingEntity elder = r.elder;
		elder.removeTag(LED_TAG);
		if (elder.isAlive()) {
			elder.setPos(r.post.x, r.post.y, r.post.z);
			elder.setYRot(r.postYaw);
			elder.setYBodyRot(r.postYaw);
			elder.setYHeadRot(r.postYaw);
		}
	}

	private static void face(LivingEntity elder, Vec3 at) {
		Vec3 to = at.subtract(elder.position());
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		elder.setYRot(yaw);
		elder.setYBodyRot(yaw);
		elder.setYHeadRot(yaw);
	}

	private static double flat(Vec3 a, Vec3 b) {
		double dx = a.x - b.x, dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}
}
