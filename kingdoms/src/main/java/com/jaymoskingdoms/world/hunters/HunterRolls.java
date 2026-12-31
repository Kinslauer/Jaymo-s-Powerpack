package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.player.skills.Rangers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * A Hunter's roll tricks (RPG classes, patch 1, row W7; the idea after the Witcher add-on, nothing of it copied): three
 * perks on the Hunter's tree, of which one is taken (a crossroads of three). Each answers Jaymo's
 * Powers' dodge (a dash, a roll or a flip, {@code Dodge.onDodge}) as it starts:
 * <ul>
 * <li><b>Snaring glyph</b> ({@link #GLYPH}): a small glyph of the Glyph sign's kind is left where the roll began
 * ({@link #GLYPH_SIZE} of its size), and roots the first foe to step on it. It is sign work: it wants Mage or Warlock
 * too ({@link HunterSigns#open}).</li>
 * <li><b>Ring of flame</b> ({@link #FLAME}): a puff of fire round the Hunter as they go, a little harm and the foes in it
 * alight. Sign work too.</li>
 * <li><b>Footwork</b> ({@link #FOOTWORK}): for {@link #FOOTWORK_TICKS} after the roll, quicker on the feet and a
 * {@link #FOOTWORK_DODGE} chance that a blow misses.</li>
 * </ul>
 * A trick goes no oftener than {@link #EVERY}; a sign's strength ({@link HunterWays#signStrength}) grows the two signs.
 */
public final class HunterRolls {
	public static final String GLYPH = "hunter_roll_glyph", FLAME = "hunter_roll_flame", FOOTWORK = "hunter_footwork";
	/** A trick goes at most this often (ticks), so a string of dashes isn't a string of glyphs. */
	static final int EVERY = 40;
	/** The glyph left behind is this share of the Glyph sign's. */
	static final float GLYPH_SIZE = 0.7F;
	/** The ring of flame: how far round (blocks), the harm, and the burn (seconds). */
	static final double FLAME_RANGE = 2.5;
	static final float FLAME_DAMAGE = 1.5F, FLAME_BURN = 2.0F;
	/** Footwork: how long it lasts (ticks), the swiftness step, and the chance a blow on the Hunter misses. */
	static final int FOOTWORK_TICKS = 60, FOOTWORK_SPEED = 1;
	static final float FOOTWORK_DODGE = 0.25F;
	/** The ring of flame's colour (the Flame sign's embers) and footwork's (a pale wind). */
	static final int FLAME_COLOUR = 0xFF8A2A, FOOT_COLOUR = 0xDDEEFF;

	/** When each Hunter's trick last went, and until when footwork lasts (game time). */
	private static final Map<UUID, Long> LAST = new HashMap<>(), FOOTWORK_UNTIL = new HashMap<>();

	private HunterRolls() {
	}

	static void register() {
		HunterLink.onDodge(HunterRolls::dodged);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && slipped(player, source)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			LAST.remove(handler.player.getUUID());
			FOOTWORK_UNTIL.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST.clear();
			FOOTWORK_UNTIL.clear();
		});
	}

	/** A dodge began: the trick the Hunter learned, if any, and if it's ready. */
	private static void dodged(ServerPlayer player, Vec3 way) {
		if (!Rangers.hunter(player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < EVERY && now >= last) {
			return;
		}
		boolean went;
		if (ClassTrees.has(player, GLYPH) > 0) {
			went = signWork(player) && glyph(player, level);
		} else if (ClassTrees.has(player, FLAME) > 0) {
			went = signWork(player) && flame(player, level);
		} else if (ClassTrees.has(player, FOOTWORK) > 0) {
			went = footwork(player, level, now);
		} else {
			return;
		}
		if (went) {
			LAST.put(player.getUUID(), now);
		}
	}

	/** Whether {@code player} may work a sign now; if not, they are told (Andy's ruling: signs need Mage or Warlock). */
	private static boolean signWork(ServerPlayer player) {
		if (HunterSigns.open(player)) {
			return true;
		}
		HunterSigns.refuse(player);
		return false;
	}

	private static boolean glyph(ServerPlayer player, ServerLevel level) {
		HunterSigns.lay(player, level, player.position(), GLYPH_SIZE);
		return true;
	}

	private static boolean flame(ServerPlayer player, ServerLevel level) {
		float strength = HunterWays.signStrength(player);
		for (LivingEntity foe : CombatArts.foes(level, player, player.getBoundingBox().inflate(FLAME_RANGE, 1.0, FLAME_RANGE))) {
			if (foe.distanceToSqr(player) <= FLAME_RANGE * FLAME_RANGE) {
				foe.hurtServer(level, level.damageSources().indirectMagic(player, player), FLAME_DAMAGE * strength);
				foe.igniteForSeconds(FLAME_BURN * strength);
			}
		}
		Fx.ring(level, player.position().add(0.0, 0.3, 0.0), (float) FLAME_RANGE, FLAME_COLOUR);
		level.sendParticles(Fx.mote(FLAME_COLOUR, 0.8F), player.getX(), player.getY(0.3), player.getZ(), 14, FLAME_RANGE * 0.4, 0.15, FLAME_RANGE * 0.4, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.6F, 1.4F);
		return true;
	}

	private static boolean footwork(ServerPlayer player, ServerLevel level, long now) {
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, FOOTWORK_TICKS, FOOTWORK_SPEED, false, false, true));
		FOOTWORK_UNTIL.put(player.getUUID(), now + FOOTWORK_TICKS);
		level.sendParticles(Fx.mote(FOOT_COLOUR, 0.5F), player.getX(), player.getY(0.2), player.getZ(), 6, 0.3, 0.05, 0.3, 0.02);
		return true;
	}

	/** A blow on {@code player} that their footwork slips: true when it misses. */
	private static boolean slipped(ServerPlayer player, net.minecraft.world.damagesource.DamageSource source) {
		if (FOOTWORK_UNTIL.isEmpty() || !(source.getEntity() instanceof LivingEntity) || source.getEntity() == player) {
			return false;
		}
		Long until = FOOTWORK_UNTIL.get(player.getUUID());
		if (until == null || until <= player.level().getGameTime() || player.getRandom().nextFloat() >= FOOTWORK_DODGE) {
			return false;
		}
		ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY(0.5), player.getZ(), 4, 0.3, 0.3, 0.3, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.6F, 1.5F);
		return true;
	}
}
