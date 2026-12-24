package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Aether Dragon's raids on the Aether's settlements (Andy, 2026-12-24: "it should attack kingdoms up there and be
 * dreaded by all npcs. they fight it with everything they have. and it leaves when below 35%. none of them have been able
 * to kill it yet"). The dragon itself ({@code dragons.AetherDragon}) chooses when to come down on a sky village, town or
 * the sky castle and whom to go for; this is the people's side of it:
 * <ul>
 * <li><b>Everyone dreads it.</b> Whoever isn't a fighter runs from it and hides ({@link Frights#scare}), as from a meteor,
 * again and again while it's over them. (Below, in the realms, it is one of the {@code feared_beasts}: a wild one there is
 * run from on sight, by {@link Bloodshed#feared}.)</li>
 * <li><b>They fight it with everything they have.</b> The guards and archers, the sky lord and his wardens, and the brave
 * loose arrows up at it ({@link #SHOT_EVERY}); the villages' elders call the wind-faith's light down on it
 * ({@link #CAST_EVERY}, through its scales). The first to see it cries the alarm.</li>
 * </ul>
 * Their blows never bring it down: what they do stops at the share of its health where it breaks off and leaves, so no one
 * up there has ever killed it ({@code AetherDragon#LEAVE_AT}). A player still can, if they bring it down before it gets away.
 */
public final class SkyDragonRaids {
	/** A settlement is this many grown or young folk near one another, looked for this far round the first one seen. */
	public static final int MIN_FOLK = 4;
	static final double CLUSTER = 40.0;
	/** Who of a settlement has a part in a raid: this far round its middle (blocks). */
	public static final double REACH = 56.0;
	/** A defender shoots from this near (blocks), this often (ticks, with a little more at random); an elder casts this often. */
	static final double SHOT_RANGE = 44.0;
	static final int SHOT_EVERY = 40, CAST_EVERY = 60;
	/** The elder's light: its damage (magic, through its scales), and colour. */
	static final float CAST_DAMAGE = 6.0F;
	static final int CAST_COLOR = 0xFFF4C8;
	/** Lines for the alarm (lang {@code talk.jaymoskingdoms.aether_dragon.raid.<n>}). */
	static final int CRY_LINES = 4;

	/** When each defender may next shoot or cast (game time). */
	private static final Map<UUID, Long> NEXT = new HashMap<>();

	private SkyDragonRaids() {
	}

	/** One of the Aether's people: an MCA villager up there. */
	public static boolean folk(LivingEntity e) {
		return e instanceof Villager v && v.isAlive() && SkyFolk.in(v) && !Downed.isDowned(v) && !Captives.bound(v);
	}

	/**
	 * The middle of a settlement of the Aether's people within {@code reach} of {@code dragon} (the nearest of them it can
	 * see, and those about them), or null if no {@link #MIN_FOLK} live together there.
	 */
	public static @Nullable Vec3 settlement(ServerLevel level, Mob dragon, double reach) {
		Villager first = null;
		double best = reach * reach;
		for (Villager v : level.getEntitiesOfClass(Villager.class, dragon.getBoundingBox().inflate(reach), SkyDragonRaids::folk)) {
			double d = v.distanceToSqr(dragon);
			if (d < best) {
				best = d;
				first = v;
			}
		}
		if (first == null) {
			return null;
		}
		List<Villager> about = level.getEntitiesOfClass(Villager.class, first.getBoundingBox().inflate(CLUSTER), SkyDragonRaids::folk);
		if (about.size() < MIN_FOLK) {
			return null;
		}
		double x = 0.0, y = 0.0, z = 0.0;
		for (Villager v : about) {
			x += v.getX();
			y += v.getY();
			z += v.getZ();
		}
		return new Vec3(x / about.size(), y / about.size(), z / about.size());
	}

	/** Whom it comes down on in the settlement at {@code at}: the nearest of its people, null if none is left out of doors. */
	public static @Nullable LivingEntity prey(ServerLevel level, Mob dragon, Vec3 at) {
		Villager best = null;
		double bestD = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(at, at).inflate(REACH, REACH * 0.5, REACH), SkyDragonRaids::folk)) {
			double d = v.distanceToSqr(dragon);
			if (d < bestD && level.canSeeSky(v.blockPosition().above())) {
				bestD = d;
				best = v;
			}
		}
		return best;
	}

	/** It has come down on the settlement at {@code at}: the nearest who sees it cries the alarm. */
	public static void alarm(ServerLevel level, Mob dragon, Vec3 at) {
		Villager crier = null;
		double best = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(at, at).inflate(REACH), SkyDragonRaids::folk)) {
			double d = v.distanceToSqr(dragon);
			if (d < best && !v.isBaby()) {
				best = d;
				crier = v;
			}
		}
		if (crier != null) {
			Speech.say(level, crier, Component.translatable("talk.jaymoskingdoms.aether_dragon.raid." + level.getRandom().nextInt(CRY_LINES)),
				Speech.RED, REACH);
			level.playSound(null, crier.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.0F, 1.3F);
		}
	}

	/**
	 * Every so often while the raid lasts: the settlement at {@code at} answers {@code dragon}. The fighters and the brave
	 * shoot, the elders cast, and everyone else runs from it and hides.
	 */
	public static void answer(ServerLevel level, Mob dragon, Vec3 at) {
		long now = level.getGameTime();
		if (NEXT.size() > 512) {
			NEXT.values().removeIf(t -> t < now);
		}
		Vec3 aim = dragon.getBoundingBox().getCenter();
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(at, at).inflate(REACH, REACH * 0.5, REACH), SkyDragonRaids::folk)) {
			boolean elder = v.entityTags().contains(SkyCourt.ELDER_TAG);
			if (!v.isBaby() && (elder || fighter(v))) {
				if (now < NEXT.getOrDefault(v.getUUID(), 0L) || v.distanceToSqr(dragon) > SHOT_RANGE * SHOT_RANGE || !v.hasLineOfSight(dragon)) {
					continue;
				}
				v.getLookControl().setLookAt(dragon, 30.0F, 30.0F);
				if (elder) {
					cast(level, v, dragon, aim);
					NEXT.put(v.getUUID(), now + CAST_EVERY + level.getRandom().nextInt(20));
				} else {
					loose(level, v, aim);
					NEXT.put(v.getUUID(), now + SHOT_EVERY + level.getRandom().nextInt(20));
				}
			} else if (!Frights.afraid(v.getUUID())) {
				Frights.scare(level, v, dragon.position());
			}
		}
	}

	/** One who turns out against it: a guard or archer, the sky lord or a warden, or one of the brave. */
	static boolean fighter(Villager v) {
		return Downed.isGuard(v) || McaCompat.isGuard(v) || Temperaments.fearless(v) || v.entityTags().contains(SkyCourt.WARDEN_TAG)
			|| v.entityTags().contains(SkyCourt.LORD_TAG);
	}

	/** An arrow loosed up at it. */
	private static void loose(ServerLevel level, Villager archer, Vec3 aim) {
		ItemStack ammo = new ItemStack(Items.ARROW);
		Arrow arrow = new Arrow(level, archer, ammo, null);
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		double dx = aim.x - archer.getX(), dy = aim.y - arrow.getY(), dz = aim.z - archer.getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		archer.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Projectile.spawnProjectileUsingShoot(arrow, level, ammo, dx, dy + flat * 0.1, dz, 2.2F, 4.0F);
		level.playSound(null, archer.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 0.9F, 1.0F);
	}

	/** An elder's light: a stroke of the wind-faith's light from their hands up to it. */
	private static void cast(ServerLevel level, Villager elder, Mob dragon, Vec3 aim) {
		Vec3 from = elder.getEyePosition();
		Fx.beam(level, from, aim, 0.25F, CAST_COLOR, 8);
		level.playSound(null, elder.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 1.2F, 1.4F);
		dragon.hurtServer(level, level.damageSources().indirectMagic(elder, elder), CAST_DAMAGE);
	}
}
