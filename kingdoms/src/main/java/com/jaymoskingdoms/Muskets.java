package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Hearing;
import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.RangedTactics;
import com.jaymoskingdoms.fight.tactics.WeaponSense;
import com.jaymoskingdoms.player.gear.Javelins;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.64) The richest kingdoms ({@link #ARM_TREASURY} emeralds or more) arm about one guard in {@link #SHARE} with a
 * musket: Balkon's WeaponMod musket with an iron bayonet when it's loaded (a crossbow without it). A musketeer fires at a
 * foe in sight from {@link #NEAREST} to {@link #FURTHEST} blocks, then reloads slowly, closing in with the bayonet
 * meanwhile; he throws no javelins. The shot spares his own side as a javelin does ({@link Javelins#harms}). Should the
 * treasury fall below {@link #KEEP_TREASURY}, the muskets are sold and the guards take up their swords again.
 * <p>
 * The musket is the top rung of the realms' gun ladder now ({@link EarlyGuns}): who carries one is {@link EarlyGuns#issue}'s
 * to say (a wealthy kingdom's picked guards, by {@link Wealth}), and a realm short of that hands its picked guards an
 * arquebus or a handgonne instead. {@link #ARM_TREASURY} and {@link #KEEP_TREASURY} still say who can afford cannon.
 */
public final class Muskets {
	/** A kingdom with this many emeralds arms its musketeers; they keep their muskets till it has fewer than {@link #KEEP_TREASURY}. */
	static final long ARM_TREASURY = 1000L, KEEP_TREASURY = 800L;
	/** One guard in this many carries a musket (picked by who he is, so always the same men). */
	static final int SHARE = 3;
	/** How often a guard's arms are looked over (ticks). */
	static final int CHECK = 100;
	/** He fires from this far to this far (blocks). */
	static final double NEAREST = 3.0, FURTHEST = 26.0;
	/**
	 * Reloading takes this long (ticks), plus up to {@link #JITTER} more: the player's TaCZ musket's reload, 3.2 s
	 * (tools/gen_tacz_flintlocks.py's GUNS), the same gun in the same hands (Andy, 2026-12-18), give or take a fumble.
	 */
	static final int RELOAD = 64, JITTER = 16;
	/** A ball hits for this much: the player's TaCZ musket's ball (and WeaponMod's own musket's), the same gun. */
	static final float DAMAGE = 20.0F;
	/** How fast the ball flies, and how wide it may stray. */
	static final float SPEED = 4.0F, SPREAD = 2.5F;

	/** The TaCZ musket musketeers are handed: the iron bayonet musket. */
	static final String BAYONET = "musket_bayonet_iron";

	private static final Map<Folk, Long> NEXT = new WeakHashMap<>();
	private static @Nullable Item musket;

	private Muskets() {
	}

	/** WeaponMod's musket with an iron bayonet (or its plain musket); a crossbow without WeaponMod. */
	public static Item musket() {
		if (musket == null) {
			Item found = Items.AIR;
			if (Javelins.WEAPONMOD_LOADED) {
				for (String name : new String[] {"musketbayonet.iron", "musket"}) {
					found = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(Javelins.WEAPONMOD, name));
					if (found != Items.AIR) {
						break;
					}
				}
			}
			musket = found == Items.AIR ? Items.CROSSBOW : found;
		}
		return musket;
	}

	/**
	 * The musket a guard is handed: Jaymo's Powers' TaCZ musket when TaCZ is in (Andy: everyone uses the new guns), else
	 * WeaponMod's (or a crossbow). (0.7.172) The TaCZ musket was gone from the pack for a while (Andy didn't like the old
	 * TaCZ flintlocks); it's back, remade. Musketeers carry the iron bayonet musket again (Andy, 2026-12-09); pirates and
	 * the early gunners keep the plain musket.
	 */
	static ItemStack musketStack() {
		ItemStack gun = TaczGuns.gun(BAYONET);
		return gun.isEmpty() ? new ItemStack(musket()) : gun;
	}

	/** Whether {@code stack} is a musket a guard carries: the TaCZ one or WeaponMod's (or the crossbow standing in). */
	public static boolean isMusket(ItemStack stack) {
		return stack.is(musket()) || TaczGuns.is(stack, "musket") || TaczGuns.bayonet(stack);
	}

	/** Whether {@code stack} is the musket guards are handed now ({@link #musketStack}): an older one is swapped for it. */
	static boolean current(ItemStack stack) {
		return TaczGuns.LOADED ? TaczGuns.is(stack, BAYONET) : stack.is(musket());
	}

	/** A guard with his musket in hand. */
	public static boolean armed(Folk folk) {
		ItemStack held = folk.getMainHandItem();
		return folk.role() == Folk.GUARD && isMusket(held);
	}

	/** Whether {@code f} can afford guns: a standing realm with {@code treasury} emeralds or more. */
	static boolean afford(@Nullable Faction f, long treasury) {
		return f != null && f.type().isRealm() && !f.fallen() && f.treasury() >= treasury;
	}

	/** From {@link Folk#customServerAiStep}: his musket handed out (or taken back), and fired when it's loaded and his foe in sight. */
	static void tick(ServerLevel level, Folk folk) {
		// (a caravan's guard keeps his musketoon)
		if (folk.role() != Folk.GUARD || Musketoon.holds(folk)) {
			return;
		}
		boolean armed = armed(folk);
		if ((folk.tickCount + folk.getId()) % CHECK == 0) {
			Faction f = Factions.get(level.getServer(), folk.factionId());
			EarlyGuns.Issue issue = EarlyGuns.issue(level.getServer(), f, folk);
			boolean should = issue == EarlyGuns.Issue.MUSKET;
			// (one still carrying WeaponMod's musket gets the TaCZ one)
			if (should && !current(folk.getMainHandItem())) {
				folk.setItemSlot(EquipmentSlot.MAINHAND, musketStack());
				folk.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
				folk.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
				NEXT.put(folk, level.getGameTime() + level.getRandom().nextInt(JITTER));
				armed = true;
			} else if (!should && armed) {
				folk.rearm(level);
				return;
			} else if (!should) {
				// (a realm short of muskets: an arquebus or a handgonne, or its gun given back)
				EarlyGuns.hand(level, folk, issue);
			}
		}
		LivingEntity foe = folk.getTarget();
		// (a boar or a wolf gets his sidearm, not a ball, when he has one: WeaponSense)
		if (!armed || foe == null || !foe.isAlive() || WeaponSense.swordsFor(folk, foe)) {
			return;
		}
		long now = level.getGameTime();
		if ((folk.tickCount + folk.getId()) % EarlyGuns.CHECK == 0 && folk.hasLineOfSight(foe)) {
			// (ShotSense) held in sight through the reload too, for a steadier shot
			ShotSense.see(folk, foe, now);
		}
		if (now < NEXT.getOrDefault(folk, 0L)) {
			return;
		}
		double d = folk.distanceTo(foe);
		if (d < NEAREST || d > FURTHEST || !folk.hasLineOfSight(foe) || ShotSense.friendInLine(level, folk, foe) || !MobCombat.aimed(level, folk, foe)) {
			return;
		}
		int wait = FrontierPerks.reload(folk, RELOAD) + level.getRandom().nextInt(JITTER);
		NEXT.put(folk, now + wait);
		RangedTactics.reload(folk, wait);
		fire(level, folk, foe);
	}

	/** One shot at {@code foe} (a folk musketeer's; a realm's MCA musketeer's, from {@link EarlyGuns}). */
	static void fire(ServerLevel level, PathfinderMob folk, LivingEntity foe) {
		// a tuning key's jam (Jaymo's Powers): a click, nothing fired
		if (GunJams.jammed(folk)) {
			GunJams.misfire(level, folk);
			return;
		}
		// a wet pan flashes and nothing more, as a player's flintlock does (TaczPerks): his ball stays in
		if (TaczPerks.wetMisfire(folk)) {
			TaczPerks.flash(level, folk);
			return;
		}
		// a ball from his pouch: none left, no shot till he restocks (MobAmmo)
		if (!MobAmmo.spend(folk, MobAmmo.Kind.SHOT)) {
			return;
		}
		Projectile ball = Javelins.WEAPONMOD_LOADED ? WeaponModJavelins.bullet(level, folk, DAMAGE) : null;
		if (ball == null) {
			AbstractArrow bolt = ProjectileUtil.getMobArrow(folk, new ItemStack(Items.ARROW), 1.0F, Folk.firingWeapon(folk));
			bolt.setBaseDamage(DAMAGE / SPEED);
			bolt.pickup = AbstractArrow.Pickup.DISALLOWED;
			ball = bolt;
		}
		Javelins.mark(ball);
		MobCombat.unparryable(ball);
		double dx = foe.getX() - folk.getX(), dz = foe.getZ() - folk.getZ();
		double dy = foe.getY(0.5) - ball.getY();
		double flat = Math.sqrt(dx * dx + dz * dz);
		folk.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		if (!RangedTactics.active(folk)) {
			folk.getNavigation().stop();
		}
		Projectile.spawnProjectileUsingShoot(ball, level, ItemStack.EMPTY, dx, dy + flat * 0.02, dz, SPEED, SPREAD * ShotSense.spread(folk, foe, FURTHEST));
		// black powder: heard far, even when the ball is an arrow without WeaponMod (Hearing)
		Hearing.fired(level, ball);
		Vec3 muzzle = folk.getEyePosition().add(new Vec3(dx, dy, dz).normalize().scale(1.1));
		level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 6, 0.1, 0.1, 0.1, 0.02);
		level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 2, 0.05, 0.05, 0.05, 0.01);
		// on TaCZ, the musket's own report, as the player's sounds to those around
		String gun = TaczGuns.name(folk.getMainHandItem());
		if (!PowersCompat.gunSound(folk, TaczGuns.OURS + (gun.isEmpty() ? "musket" : gun), "shoot_3p", EarlyGuns.REPORT_RANGE, 1.0F,
			0.9F + level.getRandom().nextFloat() * 0.2F)) {
			level.playSound(null, folk.getX(), folk.getY(), folk.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE,
				0.9F, 1.7F + level.getRandom().nextFloat() * 0.2F);
		}
	}
}
