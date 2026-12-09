package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.PowersCompat;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Grimsby the duelist (Andy, 2026-12-08, spirit-stands pick f1: "All three: the lunge, Shed the cloak (faster, takes more),
 * and afterimages once the cloak is shed").
 * <ul>
 * <li><b>The lunge</b> (level {@value #LUNGE_LEVEL}): the blade shoots out up to {@link #LUNGE_REACH} blocks, runs the foe
 * through and holds it on the point; {@link #TWIST_AFTER} ticks later it twists for more; the foe is stunned
 * {@link #STUN_TICKS} ticks (a second and a quarter) in all.</li>
 * <li><b>Shed the cloak</b> (level {@value #CLOAK_LEVEL}, a toggle, {@link SpiritState#CLOAK}): the old wizard throws off his
 * grey cloak; his moves and strikes come {@link #CLOAK_FASTER} sooner, and every blow on his keeper lands
 * {@link #CLOAK_HURT} times as hard. Put away, the cloak is back on.</li>
 * <li><b>Afterimages</b> (with the cloak shed): {@link #IMAGES} pale copies of him flicker about his keeper; each blow on
 * the keeper has a {@link #IMAGE_TAKES} chance of landing on one instead (it bursts and the blow is gone); a lost one comes
 * back each {@link #IMAGE_BACK} ticks.</li>
 * </ul>
 */
public final class GrimsbyDuel {
	static final int LUNGE_LEVEL = 4, CLOAK_LEVEL = 6;
	/** The lunge: reach (blocks), its cone (degrees either side), the thrust's and the twist's hurt, the twist's delay, the stun. */
	static final double LUNGE_REACH = 6.0, LUNGE_CONE = 20.0;
	static final float LUNGE_DAMAGE = 7.0F, TWIST_DAMAGE = 5.0F;
	static final int TWIST_AFTER = 10, STUN_TICKS = 25;
	/** Shed the cloak: the share off every wait, and what every blow on the keeper is multiplied by. */
	static final float CLOAK_FASTER = 0.2F, CLOAK_HURT = 1.25F;
	/** The afterimages: how many, the chance one takes a blow, and the ticks for a lost one to come back. */
	static final int IMAGES = 5, IMAGE_BACK = 60;
	static final float IMAGE_TAKES = 0.4F;
	/** How far about the keeper the afterimages flicker (blocks). */
	static final double IMAGE_RING = 1.4;

	private static final int COLOR = 0x9AB8FF;

	/** A foe held on the blade: who holds it, where it is held, when the twist comes, and how hard. */
	private static final class Held {
		final LivingEntity caster;
		final UUID foe;
		final Vec3 at;
		final long twistAt, until;
		final float scale;
		boolean twisted;

		Held(LivingEntity caster, LivingEntity foe, long now, float scale) {
			this.caster = caster;
			this.foe = foe.getUUID();
			this.at = foe.position();
			this.twistAt = now + TWIST_AFTER;
			this.until = now + STUN_TICKS;
			this.scale = scale;
		}
	}

	/** The cloak shed: the afterimages left, and when the next comes back. */
	private static final class Images {
		int left = IMAGES;
		long back;
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();
	private static final Map<UUID, Images> IMAGES_LEFT = new HashMap<>();

	static final Move LUNGE = new Ambrose.Def("lunge", 14.0F, 140, LUNGE_LEVEL, Poses.SPEAR, Mana.HARM, GrimsbyDuel::lunge);
	static final Move CLOAK = new Ambrose.Def("shed_cloak", 10.0F, 40, CLOAK_LEVEL, Poses.ARMOUR, Mana.WILL, GrimsbyDuel::cloak);

	private GrimsbyDuel() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(GrimsbyDuel::tick);
		// (an afterimage takes the blow: before every other turn, so it is spent first)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && image(player, source, amount)));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			IMAGES_LEFT.clear();
		});
	}

	static void forget(UUID id) {
		IMAGES_LEFT.remove(id);
		HELD.values().removeIf(h -> h.caster.getUUID().equals(id));
	}

	/** Whether {@code e}'s Grimsby has his cloak off now. */
	static boolean shed(LivingEntity e) {
		SpiritState state = Spirits.state(e);
		return state != null && state.out() && state.kind() == Spirits.GRIMSBY && state.toggled(SpiritState.CLOAK) && !Grue.born(state);
	}

	/** What {@code player}'s waits are multiplied by: a fifth off with the cloak shed. */
	static float waitTimes(ServerPlayer player) {
		return shed(player) ? 1.0F - CLOAK_FASTER : 1.0F;
	}

	/** What a blow on {@code e} is multiplied by: a quarter more with the cloak shed. */
	static float hurtTimes(LivingEntity e) {
		return shed(e) ? CLOAK_HURT : 1.0F;
	}

	// ---- the lunge ----------------------------------------------------------------------------------------------------

	private static boolean lunge(ServerPlayer player, SpiritState state, int charge) {
		List<LivingEntity> foes = SpiritFoes.cone(player, LUNGE_REACH, LUNGE_CONE, true);
		if (foes.isEmpty()) {
			return false;
		}
		LivingEntity foe = foes.get(0);
		Spirits.show(player, Poses.SPEAR, player.distanceTo(foe));
		return lunge(player, foe, Spirits.damageScale(state));
	}

	/** {@code caster}'s blade runs {@code foe} through and holds it. */
	static boolean lunge(LivingEntity caster, LivingEntity foe, float scale) {
		if (!(caster.level() instanceof ServerLevel level) || HELD.containsKey(caster.getUUID()) || !foe.isAlive()) {
			return false;
		}
		Vec3 from = caster.getEyePosition().add(0.0, -0.3, 0.0), to = foe.getBoundingBox().getCenter();
		Fx.stroke(level, from, to, 0.18F, COLOR);
		foe.setInvulnerableTime(0);
		SpiritFoes.strike(level, caster, foe, LUNGE_DAMAGE * scale);
		Staggered.stagger(caster, foe, STUN_TICKS);
		if (foe instanceof Mob mob) {
			mob.setTarget(null);
		}
		HELD.put(caster.getUUID(), new Held(caster, foe, level.getGameTime(), scale));
		level.sendParticles(ParticleTypes.CRIT, to.x, to.y, to.z, 10, 0.2, 0.2, 0.2, 0.3);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.0F, 1.2F);
		if (caster instanceof ServerPlayer player) {
			PowersCompat.shake(player, 0.25F);
		}
		return true;
	}

	// ---- the cloak ------------------------------------------------------------------------------------------------------

	private static boolean cloak(ServerPlayer player, SpiritState state, int charge) {
		ServerLevel level = (ServerLevel)player.level();
		Vec3 p = player.position();
		if (state.toggled(SpiritState.CLOAK)) {
			Spirits.toggle(player, SpiritState.CLOAK, false);
			IMAGES_LEFT.remove(player.getUUID());
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spirit.cloak.on").withStyle(ChatFormatting.GRAY));
			level.playSound(null, p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 0.8F);
			// (putting it back on costs nothing)
			return false;
		}
		Spirits.toggle(player, SpiritState.CLOAK, true);
		Images images = new Images();
		images.back = level.getGameTime() + IMAGE_BACK;
		IMAGES_LEFT.put(player.getUUID(), images);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spirit.cloak.off").withStyle(ChatFormatting.AQUA));
		Fx.ring(level, p.add(0.0, 0.1, 0.0), (float)IMAGE_RING, COLOR);
		Mana.sendSeen(level, GrimsbyBlades.EDGE, p.x, p.y + 1.2, p.z, 24, 0.6, 0.6, 0.6, 0.05);
		level.playSound(null, p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 1.0F, 1.4F);
		if (player.getRandom().nextFloat() < 0.5F) {
			SpiritVoice.say(player, "move");
		}
		return true;
	}

	/** A blow on {@code player}: an afterimage may take it. True when one did (the blow is gone). */
	private static boolean image(ServerPlayer player, DamageSource source, float amount) {
		Images images = IMAGES_LEFT.get(player.getUUID());
		if (images == null || amount <= 0.0F || images.left <= 0 || source.getEntity() == null || source.getEntity() == player) {
			return false;
		}
		if (!shed(player)) {
			IMAGES_LEFT.remove(player.getUUID());
			return false;
		}
		if (player.getRandom().nextFloat() >= IMAGE_TAKES) {
			return false;
		}
		ServerLevel level = (ServerLevel)player.level();
		if (images.left == IMAGES) {
			images.back = level.getGameTime() + IMAGE_BACK;
		}
		images.left--;
		Vec3 at = imageAt(player, player.getRandom().nextInt(IMAGES), level.getGameTime());
		Fx.burst(level, at.x, at.y + 1.0, at.z, COLOR, 0.8F, 14, 0.25, 0.5, 0.25);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.9F, 1.4F);
		player.setInvulnerableTime(10);
		return true;
	}

	/** Where afterimage {@code i} stands about {@code player} at {@code now}: a slow ring. */
	private static Vec3 imageAt(LivingEntity player, int i, long now) {
		double a = now * 0.05 + i * Math.PI * 2.0 / IMAGES;
		return player.position().add(Math.cos(a) * IMAGE_RING, 0.0, Math.sin(a) * IMAGE_RING);
	}

	// ---- every tick -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (Iterator<Held> it = HELD.values().iterator(); it.hasNext();) {
			Held h = it.next();
			if (!(h.caster.level() instanceof ServerLevel level) || !h.caster.isAlive()) {
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			if (!(level.getEntity(h.foe) instanceof LivingEntity foe) || !foe.isAlive() || now > h.until) {
				it.remove();
				continue;
			}
			// held on the point
			foe.setDeltaMovement(Vec3.ZERO);
			if (foe.position().distanceToSqr(h.at) > 0.04) {
				foe.teleportTo(h.at.x, h.at.y, h.at.z);
			}
			if (!h.twisted && now >= h.twistAt) {
				h.twisted = true;
				foe.setInvulnerableTime(0);
				SpiritFoes.strike(level, h.caster, foe, TWIST_DAMAGE * h.scale);
				Vec3 c = foe.getBoundingBox().getCenter();
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 1, 0.0, 0.0, 0.0, 0.0);
				Mana.sendSeen(level, GrimsbyBlades.EDGE, c.x, c.y, c.z, 12, 0.3, 0.3, 0.3, 0.05);
				level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.7F);
				if (h.caster instanceof ServerPlayer player) {
					Spirits.show(player, Poses.SWORD, player.distanceTo(foe));
				}
			}
		}
		if (IMAGES_LEFT.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Images>> it = IMAGES_LEFT.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Images> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !shed(player)) {
				it.remove();
				continue;
			}
			Images images = e.getValue();
			ServerLevel level = player.level();
			long now = level.getGameTime();
			if (images.left < IMAGES && now >= images.back) {
				images.left++;
				images.back = now + IMAGE_BACK;
			}
			if ((now + player.getId()) % 4L == 0L) {
				// (the pale copies flicker about their keeper)
				for (int i = 0; i < images.left; i++) {
					Vec3 at = imageAt(player, i, now);
					Mana.sendSeen(level, GrimsbyBlades.EDGE, at.x, at.y + 0.9, at.z, 2, 0.12, 0.5, 0.12, 0.0);
				}
			}
		}
	}
}
