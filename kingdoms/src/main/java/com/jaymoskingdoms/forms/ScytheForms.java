package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.gear.ScytheMowing;
import com.jaymoskingdoms.forms.FormBlows.Met;
import com.jaymoskingdoms.forms.Forms.Family;
import com.jaymoskingdoms.forms.Forms.Form;
import com.jaymoskingdoms.forms.Forms.Kind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * The scythe family's forms (Andy's scythe picks, 2026-12-09: "a scythe family of its own"; his answers on the Scythe Forms
 * Questions page): every scythe ({@code form_scythes}: the war scythes, the tinkered scythe, the Hornscythe, the Gravelight).
 * The levy's sergeants teach them ({@link GuardDrills}), not a school. The crowd arts mow as the scythe's swings do
 * ({@link ScytheMowing}): each foe they catch is cut harder the more there are.
 * <ul>
 * <li>Leg Reap: a wide cut at shin height. Everyone it catches goes down on their back (Powers' leg sweep; a player only as
 * often as any sweep fells one), something not built like a person is slowed.
 * <li>Mower's Walk: three flat cuts in a row, left, right, left, a step into the crowd with each, as a mower walks a field.
 * <li>Neck Hook: the blade reaches round one foe's neck and pulls them to you, off balance. Good against one, which the
 * scythe otherwise isn't.
 * <li>The Last Sheaf (masterstroke, with a fallen foe ahead): one great circle through every fallen foe around you.
 * </ul>
 * Each wind-up is told and can be parried or dashed out of ({@link FormBlows}).
 */
final class ScytheForms {
	static final Form LEG_REAP = new Form("leg_reap", Family.SCYTHE, Kind.ART, 120, 8, 2.0F, 6);
	static final Form MOWERS_WALK = new Form("mowers_walk", Family.SCYTHE, Kind.ART, 160, 6, 2.5F, 6);
	static final Form NECK_HOOK = new Form("neck_hook", Family.SCYTHE, Kind.ART, 100, 6, 1.5F, 6);
	static final Form LAST_SHEAF = new Form("last_sheaf", Family.SCYTHE, Kind.MASTERSTROKE, 400, 12, 3.0F, 4);

	/** Leg Reap: reach (blocks), the arc (cosine of the half-angle: 0 is a half circle), what it deals (times your attack), time on the ground (ticks, more each rank), the slow for what can't fall. */
	static final double REAP_REACH = 3.5, REAP_ARC = 0.0;
	static final float REAP_DAMAGE = 0.7F;
	static final int REAP_DOWN = 40, REAP_DOWN_PER_RANK = 10, REAP_SLOW_TICKS = 40, REAP_SLOW = 2;
	/** Mower's Walk: the cuts, the ticks between them, each cut's reach, arc (cosine) and damage (times your attack), the step forward with each. */
	static final int WALK_CUTS = 3, WALK_GAP = 7;
	static final double WALK_REACH = 3.0, WALK_ARC = 0.26, WALK_STEP = 0.45;
	static final float WALK_DAMAGE = 0.8F;
	/** Neck Hook: reach, how straight ahead (cosine), what it deals, the pull and lift, the poise it wears (Powers), the stagger (slowness ticks, amplifier). */
	static final double HOOK_REACH = 3.6, HOOK_FACING = 0.6, HOOK_PULL = 0.9, HOOK_LIFT = 0.12;
	static final float HOOK_DAMAGE = 0.6F, HOOK_POISE = 16.0F;
	static final int HOOK_STAGGER = 30, HOOK_SLOW = 2;
	/** The Last Sheaf: how far round you it reaches, what it deals (times your attack) and the least (enough to finish the downed). */
	static final double SHEAF_REACH = 4.5;
	static final float SHEAF_DAMAGE = 3.0F, SHEAF_LEAST = 8.0F;
	/** The screen shake of each. */
	static final float REAP_SHAKE = 0.4F, WALK_SHAKE = 0.25F, HOOK_SHAKE = 0.3F, SHEAF_SHAKE = 0.8F;

	/** A Mower's Walk under way: whose, the rank, the cuts left, when the next falls, and every foe a cut landed on. */
	private static final class Walk {
		final int rank;
		int left = WALK_CUTS;
		long next;
		final List<LivingEntity> landed = new ArrayList<>();

		Walk(int rank, long next) {
			this.rank = rank;
			this.next = next;
		}
	}

	private static final Map<UUID, Walk> WALKS = new HashMap<>();

	private ScytheForms() {
	}

	static void addTo(Map<String, Form> forms) {
		forms.put(LEG_REAP.id(), LEG_REAP);
		forms.put(MOWERS_WALK.id(), MOWERS_WALK);
		forms.put(NECK_HOOK.id(), NECK_HOOK);
		forms.put(LAST_SHEAF.id(), LAST_SHEAF);
	}

	/** Called from {@link Forms#register}. */
	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ScytheForms::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WALKS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WALKS.clear());
	}

	static void perform(ServerPlayer player, Form form, int rank) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (form == LEG_REAP) {
			legReap(level, player, rank);
		} else if (form == MOWERS_WALK) {
			if (!WALKS.containsKey(player.getUUID())) {
				WALKS.put(player.getUUID(), new Walk(rank, level.getGameTime()));
			}
		} else if (form == NECK_HOOK) {
			neckHook(level, player, rank);
		} else if (form == LAST_SHEAF) {
			lastSheaf(level, player, rank);
		}
	}

	/** The look, flat; null when looking straight up or down. */
	private static Vec3 flatLook(ServerPlayer player) {
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		return look.lengthSqr() < 1.0E-4 ? null : look.normalize();
	}

	/** {@code player}'s foes within {@code reach} and inside {@code arc} (cosine of the half-angle) of {@code look}. */
	private static List<LivingEntity> inArc(ServerLevel level, ServerPlayer player, Vec3 look, double reach, double arc) {
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity foe : Forms.targets(level, player, player.getBoundingBox().inflate(reach, 1.0, reach))) {
			Vec3 to = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			double d = to.length();
			if (d <= reach + foe.getBbWidth() / 2.0 && (d < 1.0E-3 || to.scale(1.0 / d).dot(look) > arc)) {
				out.add(foe);
			}
		}
		return out;
	}

	/** The blade's line round the arc ({@code half} its half-angle, radians), at {@code height} above the feet. */
	private static void arcTrail(ServerLevel level, ServerPlayer player, Vec3 look, double reach, double half, double height, boolean leftward) {
		Vec3 before = null;
		for (int i = -6; i <= 6; i++) {
			double a = (leftward ? -i : i) / 6.0 * half;
			Vec3 dir = new Vec3(look.x * Math.cos(a) - look.z * Math.sin(a), 0.0, look.x * Math.sin(a) + look.z * Math.cos(a));
			Vec3 at = player.position().add(dir.scale(reach * 0.85)).add(0.0, height, 0.0);
			if (before != null) {
				Trails.blade(level, before, at);
			}
			before = at;
		}
	}

	// ---- Leg Reap ----

	private static void legReap(ServerLevel level, ServerPlayer player, int rank) {
		Vec3 look = flatLook(player);
		if (look == null) {
			return;
		}
		double reach = Forms.reach(REAP_REACH, rank);
		List<LivingEntity> caught = inArc(level, player, look, reach, REAP_ARC);
		arcTrail(level, player, look, reach, Math.acos(REAP_ARC), 0.25, false);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.55F);
		float mow = ScytheMowing.factor(caught.size());
		List<LivingEntity> hits = new ArrayList<>();
		for (LivingEntity foe : caught) {
			Met met = FormBlows.strike(level, player, foe, Forms.damage(player, REAP_DAMAGE, rank) * mow, false);
			if (met == Met.PARRIED) {
				continue;
			}
			if (met != Met.LANDED || !foe.isAlive()) {
				continue;
			}
			hits.add(foe);
			// down on their back; a player only as often as any sweep fells one (Andy's rule for players)
			if (!PowersCompat.legSweep(foe, REAP_DOWN + REAP_DOWN_PER_RANK * (rank - 1), !(foe instanceof Player))) {
				foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, REAP_SLOW_TICKS, REAP_SLOW), player);
			}
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, foe.getX(), foe.getY() + 0.3, foe.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		}
		PowersCompat.shake(player, REAP_SHAKE);
		Forms.landed(player, LEG_REAP, hits);
	}

	// ---- Mower's Walk ----

	private static void tick(MinecraftServer server) {
		if (WALKS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Walk>> it = WALKS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Walk> entry = it.next();
			Walk walk = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			// (the walk ends with the scythe out of the hand, or a dash, as a wind-up does)
			if (player == null || !player.isAlive() || !(player.level() instanceof ServerLevel level) || !Family.SCYTHE.holds(player.getMainHandItem())
				|| PowersCompat.dodging(player)) {
				if (player != null) {
					Forms.landed(player, MOWERS_WALK, walk.landed);
				}
				it.remove();
				continue;
			}
			if (level.getGameTime() < walk.next) {
				continue;
			}
			walk.next = level.getGameTime() + WALK_GAP;
			// left, right, left: the first cut goes right to left
			boolean leftward = (WALK_CUTS - walk.left) % 2 == 0;
			walk.left--;
			cut(level, player, walk, leftward);
			if (walk.left <= 0) {
				Forms.landed(player, MOWERS_WALK, walk.landed);
				it.remove();
			}
		}
	}

	/** One cut of the walk: a step in, then a flat cut, the foes in it slid the way the blade goes. */
	private static void cut(ServerLevel level, ServerPlayer player, Walk walk, boolean leftward) {
		Vec3 look = flatLook(player);
		if (look == null) {
			return;
		}
		if (player.onGround()) {
			player.setDeltaMovement(player.getKnownMovement().add(look.x * WALK_STEP, 0.0, look.z * WALK_STEP));
			player.needsSync = true;
			player.syncVelocity = true;
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		double reach = Forms.reach(WALK_REACH, walk.rank);
		List<LivingEntity> caught = inArc(level, player, look, reach, WALK_ARC);
		arcTrail(level, player, look, reach, Math.acos(WALK_ARC), 1.0, leftward);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9F,
			0.7F + 0.1F * (WALK_CUTS - walk.left));
		float mow = ScytheMowing.factor(caught.size());
		for (LivingEntity foe : caught) {
			Met met = FormBlows.strike(level, player, foe, Forms.damage(player, WALK_DAMAGE, walk.rank) * mow, false);
			if (met == Met.LANDED) {
				ScytheMowing.draw(player, foe, look, leftward ? ScytheMowing.TO_LEFT : ScytheMowing.TO_RIGHT, false);
				if (!walk.landed.contains(foe)) {
					walk.landed.add(foe);
				}
			}
		}
		PowersCompat.shake(player, WALK_SHAKE);
	}

	// ---- Neck Hook ----

	private static void neckHook(ServerLevel level, ServerPlayer player, int rank) {
		LivingEntity foe = FormBlows.ahead(level, player, Forms.reach(HOOK_REACH, rank), HOOK_FACING);
		if (foe == null) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8F, 0.8F);
			Forms.landed(player, NECK_HOOK, new ArrayList<>());
			return;
		}
		Vec3 neck = foe.getEyePosition().add(0.0, -0.25, 0.0);
		Met met = FormBlows.strike(level, player, foe, Forms.damage(player, HOOK_DAMAGE, rank), true);
		List<LivingEntity> hits = new ArrayList<>();
		if (met == Met.LANDED && foe.isAlive()) {
			// the blade round the back of the neck, and the pull
			Vec3 in = player.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
			if (in.lengthSqr() > 1.0E-4) {
				in = in.normalize().scale(HOOK_PULL);
				foe.setDeltaMovement(foe.getDeltaMovement().add(in.x, HOOK_LIFT, in.z));
				foe.needsSync = true;
			}
			PowersCompat.wearPoise(foe, HOOK_POISE);
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, HOOK_STAGGER, HOOK_SLOW), player);
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
			hits.add(foe);
		}
		Vec3 side = new Vec3(-player.getLookAngle().z, 0.0, player.getLookAngle().x).normalize().scale(0.6);
		Trails.blade(level, neck.add(side), neck.subtract(side));
		level.sendParticles(ParticleTypes.CRIT, neck.x, neck.y, neck.z, 8, 0.2, 0.15, 0.2, 0.12);
		PowersCompat.shake(player, HOOK_SHAKE);
		Forms.landed(player, NECK_HOOK, hits);
	}

	// ---- The Last Sheaf ----

	private static void lastSheaf(ServerLevel level, ServerPlayer player, int rank) {
		if (Forms.masterTarget(player) == null) {
			return;
		}
		double reach = Forms.reach(SHEAF_REACH, rank);
		List<LivingEntity> fallen = new ArrayList<>();
		for (LivingEntity e : Forms.targets(level, player, player.getBoundingBox().inflate(reach, 1.5, reach))) {
			if (Forms.fallen(e) && e.distanceToSqr(player) <= reach * reach) {
				fallen.add(e);
			}
		}
		// one great circle, low over the fallen
		Vec3 look = flatLook(player);
		arcTrail(level, player, look == null ? new Vec3(0.0, 0.0, 1.0) : look, reach, Math.PI, 0.35, false);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.2F, 0.45F);
		List<LivingEntity> hits = new ArrayList<>();
		float amount = Math.max(SHEAF_LEAST, Forms.damage(player, SHEAF_DAMAGE, rank));
		for (LivingEntity foe : fallen) {
			Vec3 at = foe.getBoundingBox().getCenter();
			CombatArts.strike(level, player, foe, amount);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState()),
				at.x, foe.getY() + 0.2, at.z, 10, 0.3, 0.1, 0.3, 0.1);
			hits.add(foe);
		}
		PowersCompat.impactFrame(level, player.position().add(0.0, 1.0, 0.0));
		PowersCompat.shake(player, SHEAF_SHAKE);
		Forms.landed(player, LAST_SHEAF, hits);
	}
}
