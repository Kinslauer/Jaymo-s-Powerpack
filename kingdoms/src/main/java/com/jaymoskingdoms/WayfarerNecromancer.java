package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.Reaper;
import com.jaymoskingdoms.night.undead.RisenBodies;
import com.jaymoskingdoms.night.undead.RisenSelves;
import com.jaymoskingdoms.night.undead.Thralls;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Necromancer's calling (Margery Crowle; docs/TravellerNPCs-Plan.md, patch 4). Andy's pick: she "brings back a dead NPC
 * you befriended, at a price" and "has a reaper spirit, and death magic"; his answers of 2026-12-08 settle the rest:
 * <ul>
 * <li><b>Who:</b> anyone at all, friend or not (n2): any person whose body lies free near her, head on ({@link RisenSelves#raisable}).
 * Gibbed, burned to nothing or lost at sea, there's no body and no coming back (n3). A grave dug up gives its body back.</li>
 * <li><b>The price:</b> a life for a life (n4): someone downed, lying near her, for her Reaper to take. Each time the same one is
 * raised the price doubles (n5): one life, then two, then four ({@link #lives}). The lives taken are the Reaper's Toll: it
 * grows on them ({@link Reaper}).</li>
 * <li><b>What comes back:</b> Reaper-risen but themselves ({@link RisenSelves}).</li>
 * <li><b>Her own death magic</b> (n7): while she lives with you and is home, a monster that comes onto your home finds her
 * fighting it, from a distance, staff in hand: she raises the fallen (bodies near, or the earth's own dead) as thralls for
 * a few minutes, on your side, and throws death bolts that blight and wither.</li>
 * </ul>
 * "Bring them back" is on the hail wheel for her host, as the other callings' help is ({@link WayfarerHelp}).
 */
public final class WayfarerNecromancer {
	// ===== the knobs ================================================================================================
	/** How near her the body must lie, and the downed who pay for it (blocks). */
	static final double BODY_NEAR = 6.0, PRICE_NEAR = 8.0;
	/** How far she sees a monster on the home to fight it, how far she keeps from it (blocks), and how often she casts (ticks). */
	static final double SEES = 18.0, KEEP_AWAY = 6.0;
	static final int CAST_EVERY = 40;
	/** Her thralls: how many at once, how long they stay up (ticks), how long between raisings (ticks), how far she finds bodies. */
	static final int MOST_THRALLS = 3, THRALL_LIFE = 20 * 120, RAISE_EVERY = 20 * 20;
	static final double CORPSES_NEAR = 12.0;
	/** Her death bolt: damage, and the blight and wither it leaves (ticks). */
	static final float BOLT = 5.0F;
	static final int BLIGHT_TICKS = 160;
	/** Her pace in a fight. */
	static final double FIGHT_SPEED = 0.55;
	/** Lines each moment has ({@code wayfarer.jaymoskingdoms.help.raise.<moment>.<n>}). */
	static final int LINES = 3;
	// ================================================================================================================

	/** When she may raise from the earth again (game time), by her id. */
	private static final Map<UUID, Long> NEXT_RAISE = new HashMap<>();
	/** Her foe just now, by her id. */
	private static final Map<UUID, UUID> FOES = new HashMap<>();
	/** She took up a staff for the fight (and will put it down after). */
	private static final Map<UUID, ItemStack> PUT_DOWN = new HashMap<>();

	private WayfarerNecromancer() {
	}

	static void clear() {
		NEXT_RAISE.clear();
		FOES.clear();
		PUT_DOWN.clear();
	}

	/** Lives the raising of this body costs: 1, doubling with each time they were raised before. */
	static int lives(Entity corpse) {
		return 1 << Math.min(10, RisenSelves.times(corpse));
	}

	private static void line(ServerLevel level, Villager v, ServerPlayer player, String moment, Object... args) {
		Speech.sayTo(level, v, player, Component.translatable(Wayfarers.helpKey(v, "raise." + moment) + "." + level.getRandom().nextInt(LINES), args),
			Speech.WHITE);
	}

	// ---- bringing them back -----------------------------------------------------------------------------------------

	/** {@code player} asks her to bring back the body lying near her. */
	static void raise(ServerLevel level, ServerPlayer player, Villager margery) {
		if (!Reaper.has(margery)) {
			// (her Reaper is part of her; one who somehow hasn't it can't do this)
			line(level, margery, player, "none");
			return;
		}
		Entity body = level.getEntities(margery, margery.getBoundingBox().inflate(BODY_NEAR), RisenSelves::raisable).stream()
			.min(Comparator.comparingDouble(margery::distanceToSqr)).orElse(null);
		if (body == null) {
			line(level, margery, player, "no_body");
			return;
		}
		int lives = lives(body);
		List<LivingEntity> price = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, margery.getBoundingBox().inflate(PRICE_NEAR),
			e -> e != margery && e != player && e.isAlive() && Downed.isDowned(e) && !(e instanceof ServerPlayer) && !Wayfarers.is(e)));
		if (price.size() < lives) {
			line(level, margery, player, "price", lives == 1 ? Component.translatable("wayfarer.jaymoskingdoms.help.raise.lives.one")
				: Component.translatable("wayfarer.jaymoskingdoms.help.raise.lives.many", lives));
			return;
		}
		price.sort(Comparator.comparingDouble(margery::distanceToSqr));
		margery.getNavigation().stop();
		margery.getLookControl().setLookAt(body);
		Casting.gesture(margery, Casting.Gesture.DRAW, Necromancy.VIOLET);
		// a life for a life: the Reaper takes them
		for (int i = 0; i < lives; i++) {
			LivingEntity paid = price.get(i);
			Sorcery.beam(level, margery, paid.getBoundingBox().getCenter(), Necromancy.VIOLET);
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL, paid.getX(), paid.getY(0.5), paid.getZ(), 16, 0.3, 0.4, 0.3, 0.04);
			level.playSound(null, paid.getX(), paid.getY(), paid.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.NEUTRAL, 1.2F, 0.8F);
			PowersCompat.executeBy(level, paid, margery);
		}
		feed(level, margery, Reaper.TOLL_REAP * lives);
		Mob back = RisenSelves.raise(level, body, margery);
		if (back == null) {
			line(level, margery, player, "wont");
			return;
		}
		Sorcery.beam(level, margery, back.getBoundingBox().getCenter(), Necromancy.VIOLET);
		Casting.gesture(margery, Casting.Gesture.GROUND, Necromancy.VIOLET);
		line(level, margery, player, "done", back.getName());
	}

	/** The dead have paid {@code toll} to her Reaper: it grows on them, and it's fed. */
	private static void feed(ServerLevel level, Villager margery, int toll) {
		Reaper.State state = margery.getAttached(Reaper.REAPER);
		if (state != null) {
			margery.setAttached(Reaper.REAPER, state.withToll(Math.min(Reaper.MAX_TOLL, state.toll() + toll), Production.day(level.getServer())));
		}
	}

	// ---- her death magic --------------------------------------------------------------------------------------------

	/**
	 * (each second, from {@link Wayfarers}, for a Necromancer who lives with her host) A monster on her home: she fights it.
	 * True while she has a fight on (her day waits).
	 */
	static boolean fight(ServerLevel level, Villager margery, Wayfarers.Stay stay, long now) {
		UUID host = Wayfarers.hostId(stay);
		if (host == null || Downed.isDowned(margery) || !Reaper.has(margery)) {
			return done(margery);
		}
		AABB ground = WayfarerHelp.home(level, host, stay.home());
		if (ground == null || !ground.contains(margery.getX(), ground.minY + 1.0, margery.getZ())) {
			return done(margery);
		}
		LivingEntity foe = foe(level, margery, ground);
		if (foe == null) {
			return done(margery);
		}
		FOES.put(margery.getUUID(), foe.getUUID());
		if (!PUT_DOWN.containsKey(margery.getUUID())) {
			PUT_DOWN.put(margery.getUUID(), margery.getMainHandItem().copy());
			margery.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Arcana.BONE_STAFF));
		}
		margery.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		double d = margery.distanceTo(foe);
		if (!margery.getSensing().hasLineOfSight(foe) || d > Sorcery.RANGE) {
			margery.getNavigation().moveTo(foe, FIGHT_SPEED);
			return true;
		}
		if (d < KEEP_AWAY) {
			Vec3 away = margery.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? margery.getLookAngle().reverse() : away.normalize();
			Vec3 to = margery.position().add(away.scale(KEEP_AWAY));
			margery.getNavigation().moveTo(to.x, to.y, to.z, FIGHT_SPEED);
		} else {
			margery.getNavigation().stop();
		}
		if (now % CAST_EVERY < 20) {
			cast(level, margery, foe, host, now);
		}
		return true;
	}

	/** The fight's over: the staff goes back to whatever she held. False. */
	private static boolean done(Villager margery) {
		FOES.remove(margery.getUUID());
		ItemStack was = PUT_DOWN.remove(margery.getUUID());
		if (was != null) {
			margery.setItemSlot(EquipmentSlot.MAINHAND, was);
		}
		return false;
	}

	/** The monster she fights: the one she has while it's on the home and in reach, else the nearest she sees there. */
	private static @Nullable LivingEntity foe(ServerLevel level, Villager margery, AABB ground) {
		UUID had = FOES.get(margery.getUUID());
		if (had != null && level.getEntity(had) instanceof LivingEntity e && monster(e, ground) && margery.distanceTo(e) <= SEES + 4.0) {
			return e;
		}
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, margery.getBoundingBox().inflate(SEES), e -> monster(e, ground))) {
			double d = margery.distanceToSqr(e);
			if (d < bestD && margery.getSensing().hasLineOfSight(e)) {
				best = e;
				bestD = d;
			}
		}
		return best;
	}

	/** A monster on the home, alive and up, and none of the Reaper's raised for her side. */
	private static boolean monster(LivingEntity e, AABB ground) {
		if (!(e instanceof Enemy) || !e.isAlive() || Downed.isDowned(e) || !ground.contains(e.getX(), ground.minY + 1.0, e.getZ())) {
			return false;
		}
		Thralls.Tag t = Thralls.tag(e);
		return t == null || !t.player();
	}

	/** One cast at {@code foe}: the fallen raised for her host's side when she can, else a death bolt. */
	private static void cast(ServerLevel level, Villager margery, LivingEntity foe, UUID host, long now) {
		if (SpellParts.canSpeak(margery) && now >= NEXT_RAISE.getOrDefault(margery.getUUID(), 0L) && Thralls.count(host) < MOST_THRALLS) {
			NEXT_RAISE.put(margery.getUUID(), now + RAISE_EVERY);
			raiseFallen(level, margery, foe, host);
			return;
		}
		Casting.gesture(margery, Casting.Gesture.PUSH, Necromancy.VIOLET);
		Sorcery.beam(level, margery, foe.getBoundingBox().getCenter(), Necromancy.VIOLET);
		foe.hurtServer(level, level.damageSources().indirectMagic(margery, margery), BOLT);
		Necromancy.blight(foe, BLIGHT_TICKS);
		foe.addEffect(new MobEffectInstance(MobEffects.WITHER, BLIGHT_TICKS, Necromancy.BLIGHT_WITHER), margery);
		level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.2F), foe.getX(), foe.getY(0.5), foe.getZ(), 10, 0.3, 0.4, 0.3, 0.01);
		level.playSound(null, margery.getX(), margery.getY(), margery.getZ(), SoundEvents.WITHER_SHOOT, SoundSource.NEUTRAL, 0.6F, 1.3F);
	}

	/** The fallen near her get up as thralls on her host's side (as a player's thralls: they fight monsters and her host's foes, never a player). */
	private static void raiseFallen(ServerLevel level, Villager margery, LivingEntity foe, UUID host) {
		Casting.gesture(margery, Casting.Gesture.GROUND, Necromancy.VIOLET);
		int room = MOST_THRALLS - Thralls.count(host);
		int raised = 0;
		Climate climate = Climate.at(level, margery.blockPosition());
		if (KitchenCompat.loaded()) {
			List<Entity> corpses = level.getEntities(margery, margery.getBoundingBox().inflate(CORPSES_NEAR), KitchenCompat::isRaisableCorpse);
			corpses.sort(Comparator.comparingDouble(margery::distanceToSqr));
			for (Entity corpse : corpses) {
				if (raised >= room) {
					break;
				}
				EntityType<? extends Mob> type = RisenBodies.risesAs(level, Sorcery.risenAs(KitchenCompat.sourceType(corpse), climate), corpse, climate);
				Mob up = type == null ? null : Thralls.raise(level, type, corpse.position(), -1, host, true, THRALL_LIFE, foe);
				if (up != null) {
					RisenBodies.raised(level, corpse, up);
					Sorcery.beam(level, margery, corpse.position().add(0.0, 0.3, 0.0), Necromancy.VIOLET);
					corpse.discard();
					raised++;
				}
			}
		}
		// (no bodies near: the earth's own dead, one at a time)
		if (raised == 0 && room > 0) {
			EntityType<? extends Mob> type = level.getRandom().nextBoolean() ? Sorcery.zombieOf(climate) : Sorcery.skeletonOf(climate);
			Thralls.raise(level, type, Sorcery.groundNear(level, margery), -1, host, true, THRALL_LIFE, foe);
		}
		level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.6F), margery.getX(), margery.getY() + 1.0, margery.getZ(), 20, 0.4, 0.7, 0.4, 0.01);
		level.playSound(null, margery.getX(), margery.getY(), margery.getZ(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.NEUTRAL, 1.1F, 0.7F);
	}
}
