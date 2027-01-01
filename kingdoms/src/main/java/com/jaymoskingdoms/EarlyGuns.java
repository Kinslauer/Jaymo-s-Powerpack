package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Deafened;
import com.jaymoskingdoms.fight.tactics.MatchlockLine;
import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.RangedTactics;
import com.jaymoskingdoms.fight.tactics.Sidearms;
import com.jaymoskingdoms.fight.tactics.WeaponSense;
import com.jaymoskingdoms.player.skills.WarExtras;
import com.jaymoskingdoms.player.skills.Workshop;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The guns before the flintlock (the idea from Knights &amp; Heraldry; the guns, numbers, art and code are ours), and the
 * gun ladder they begin. Three rungs: the <b>handgonne</b> (an iron tube on a pole, touched off with a match), the
 * <b>arquebus</b> (a matchlock: a lever drops the match into the pan), then Balkon's WeaponMod musket.
 * <ul>
 * <li><b>In a player's hands</b> ({@link Gun}): hold use to load ({@link Rung#load} ticks, then let go); it takes one
 * pinch of gunpowder and one ball ({@link #SHOT}) out of the pack, and nothing loads without both. Use it again and let go
 * to fire: the shot goes as the click is let go, the handgonne's once the match has been held to the touch-hole for
 * {@link Rung#touch} ticks (let go before and it doesn't fire). Its {@link GunBall} hits for {@link Rung#damage}. Both are fired by a burning
 * match, so neither fires in the rain or under water: it fizzles and stays loaded.</li>
 * <li><b>The ladder</b>: each barrel is forged on Jaymo's Tinkering's Smithing Anvil and put on its stock at the Tool
 * Station ({@code tinkering/WeaponParts}); the anvil refuses the handgonne's below the {@link Rung#tier} world tier
 * Borderlands, the arquebus's below Wildlands ({@link #gate}). The musket waits for Dread (the item tags
 * {@code jaymoskingdoms:tier_gate/*}).</li>
 * <li><b>On TaCZ</b> (Andy, 2026-12-18: "make all the medieval weapons into tacz? so that it is consistent"): with TaCZ
 * and Jaymo's Powers in, both are Powers' TaCZ guns ({@link TaczGuns}, the gunpack's {@code handgonne} and {@code arquebus})
 * in everyone's hands, and this item only stands in a pack without TaCZ (Powers swaps any that turns up, the Tool
 * Station's too, keeping its forging grade). A player loads one with TaCZ's reload, its whole drill (6 s and 4 s), from the
 * same loose powder and ball, and fires it with the click; the shot is still this one ({@link #taczFired}): the handgonne's
 * a half second after the click while its match sputters at the touch-hole, the arquebus's at once, its ball the same
 * {@link GunBall} and blow, its grade's, and it fizzles in the wet or jams just as here, the round kept.</li>
 * <li><b>The realms' guards</b> (Andy: "each tier of realm in terms of wealth has guards equipped with one. now the
 * richest would be considered 1000 gold"): about one guard in {@link Muskets#SHARE} of every standing realm carries the
 * gun its purse runs to ({@link #issue}): handgonnes in a poor kingdom and in every fiefdom, arquebuses in a prosperous
 * kingdom, muskets in a wealthy one ({@link Wealth}). A gunner fires at a foe in sight within his gun's range, a ball
 * from his pouch each time ({@link MobAmmo.Kind#SHOT}), then is a long while loading; his match is no better in the
 * rain than a player's. A realm that grows richer or poorer changes its guards' guns ({@link #KEEP}).</li>
 * <li><b>Mohknee's clans</b> (Andy's pick mo-matchlock): every settlement of theirs, villages too, and their patrols on foot
 * hand one man in {@link Muskets#SHARE} the arquebus whatever their purse, and those fight in a line ({@link MatchlockLine}).</li>
 * </ul>
 */
public final class EarlyGuns {
	/** The two guns: what each is in a player's hands, and in a guard's. */
	public enum Rung {
		HANDGONNE(1, 120, 10, 9.0F, 2.2, 5.0F, 8.0F, 0.3, 120, 0.8F, 5.0F, 4.0, 14.0, 200),
		ARQUEBUS(2, 80, 0, 14.0F, 3.0, 2.0F, 5.0F, 0.2, 180, 1.2F, 7.0F, 4.0, 20.0, 160);

		/** The world tier (an ordinal) its barrel can be forged from. */
		final int tier;
		/** A player holds use this long (ticks) to load it; loaded, this long to touch it off (0: it fires at once). */
		final int load, touch;
		/** Its ball's blow from a player, how fast the ball flies (blocks a tick) and how wide it may stray (degrees). */
		final float damage;
		final double speed;
		final float spread;
		/** How far the shot throws its shooter's aim up (degrees), and shoves him back (blocks per tick). */
		final float kick;
		final double recoil;
		/** How many shots one lasts, and the pitch of its report. */
		final int durability;
		final float pitch;
		/** From a guard: his ball's blow, the range he fires at (blocks), and how long he is loading (ticks, plus up to {@link #JITTER}). */
		final float guardDamage;
		final double nearest, furthest;
		final int guardReload;

		public Item item;

		Rung(int tier, int load, int touch, float damage, double speed, float spread, float kick, double recoil, int durability, float pitch,
			float guardDamage, double nearest, double furthest, int guardReload) {
			this.tier = tier;
			this.load = load;
			this.touch = touch;
			this.damage = damage;
			this.speed = speed;
			this.spread = spread;
			this.kick = kick;
			this.recoil = recoil;
			this.durability = durability;
			this.pitch = pitch;
			this.guardDamage = guardDamage;
			this.nearest = nearest;
			this.furthest = furthest;
			this.guardReload = guardReload;
		}

		public String id() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		public static @Nullable Rung of(ItemStack stack) {
			for (Rung rung : values()) {
				if (stack.is(rung.item) || TaczGuns.is(stack, rung.id())) {
					return rung;
				}
			}
			return null;
		}

		/** One to hand out: Powers' TaCZ gun with TaCZ in, else Kingdoms' own. */
		public ItemStack stack() {
			ItemStack gun = TaczGuns.gun(this.id());
			return gun.isEmpty() ? new ItemStack(this.item) : gun;
		}
	}

	/** What a realm hands its gunners. */
	enum Issue {
		NONE, HANDGONNE, ARQUEBUS, MUSKET
	}

	/** After a shot (or a load) a gun can't be used for this long (ticks). */
	static final int SETTLE = 10;
	/** A realm's gunners keep the gun they have until its worth falls below this share of the bar it was handed out at. */
	static final double KEEP = 0.8;
	/** How often a guard's gun is looked over (ticks), and how often each gunner is looked at for a shot. */
	public static final int ISSUE_CHECK = 100, CHECK = 5;
	/** A guard's loading takes up to this much longer (ticks). */
	static final int JITTER = 60;
	/** A dead gunner's chance to drop his gun (none: the ladder is climbed at the anvil). */
	static final float DROP = 0.0F;
	/** The tag on a guard whose gun is his realm's issue. */
	public static final String ISSUED = "jaymoskingdoms.gunner";

	/** What they're loaded with, beside the powder: a musket ball (WeaponMod's), or an iron nugget. */
	public static final TagKey<Item> SHOT = TagKey.create(Registries.ITEM, JaymosKingdoms.id("gun_shot"));

	/** The gunners, and when each may fire next (game time). */
	private static final Map<PathfinderMob, Long> GUNNERS = new WeakHashMap<>();
	/** When each guard's issue is next looked over (game time). */
	private static final Map<PathfinderMob, Long> LOOKED = new WeakHashMap<>();

	private EarlyGuns() {
	}

	static void register() {
		for (Rung rung : Rung.values()) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(rung.id()));
			rung.item = Registry.register(BuiltInRegistries.ITEM, key, new Gun(rung, new Item.Properties().setId(key).durability(rung.durability)
				.component(DataComponents.LORE, new ItemLore(List.of(
					Component.translatable("item.jaymoskingdoms." + rung.id() + ".hint").withStyle(ChatFormatting.GRAY))))));
		}
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof PathfinderMob mob && gunner(mob)) {
				GUNNERS.putIfAbsent(mob, 0L);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(EarlyGuns::tick);
		ServerTickEvents.END_SERVER_TICK.register(EarlyGuns::touchOff);
		MatchlockLine.register();
		gate();
		hookTacz();
	}

	/** Whether {@code stack}, an early gun, has its charge in: a TaCZ one a round, Kingdoms' own its ball as a charge. */
	public static boolean loaded(ItemStack stack) {
		if (taczGun(stack)) {
			return TaczGuns.rounds(stack) > 0;
		}
		return !stack.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).isEmpty();
	}

	/** Whether {@code stack} is one of the early guns on TaCZ. */
	static boolean taczGun(ItemStack stack) {
		return TaczGuns.is(stack, Rung.HANDGONNE.id()) || TaczGuns.is(stack, Rung.ARQUEBUS.id());
	}

	/** Puts {@code ball} (with its powder, taken by the caller) into the early gun {@code stack}. */
	public static void load(ItemStack stack, ItemStack ball) {
		if (taczGun(stack)) {
			TaczGuns.setRounds(stack, 1);
		} else {
			stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.ofNonEmpty(List.of(ball)));
		}
	}

	/** Spends the charge in the early gun {@code stack}. */
	public static void unload(ItemStack stack) {
		if (taczGun(stack)) {
			TaczGuns.setRounds(stack, 0);
		} else {
			stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
		}
	}

	/** Whether {@code mob} has a handgonne or an arquebus in hand. */
	public static boolean holds(LivingEntity mob) {
		return Rung.of(mob.getMainHandItem()) != null;
	}

	/**
	 * Whether {@code mob} is a gunner: an early gun in hand, or (a guard of a wealthy realm) the musket he was issued; or either
	 * slung at his belt while his sidearm is out ({@link Sidearms}), so his kit and hands stay a gunner's.
	 */
	public static boolean gunner(LivingEntity mob) {
		ItemStack slung = Sidearms.belt(mob);
		return holds(mob) || mob.entityTags().contains(ISSUED) && Muskets.isMusket(mob.getMainHandItem())
			|| Rung.of(slung) != null || mob.entityTags().contains(ISSUED) && Muskets.isMusket(slung);
	}

	/** A soaked gunner's powder (Jaymo's Powers' Soaked) is damp: this share of his shots fizzle out of the rain too. */
	static final float DAMP_FIZZLE = 0.5F;

	/** A match burns in neither rain nor water, and damp powder often won't take (decided on the server). */
	private static boolean wet(LivingEntity shooter) {
		// (class trees) a Marksman's Dry Powder takes in rain, standing water or a soaking
		if (WarExtras.dryPowder(shooter)) {
			return false;
		}
		return shooter.isInWaterOrRain()
			|| shooter.level() instanceof ServerLevel && PowersCompat.soaked(shooter) && shooter.getRandom().nextFloat() < DAMP_FIZZLE;
	}

	/** {@code dir}, strayed by up to about {@code degrees}. */
	private static Vec3 stray(Vec3 dir, float degrees, RandomSource random) {
		double s = Math.tan(Math.toRadians(degrees));
		return dir.add(random.triangle(0.0, s), random.triangle(0.0, s), random.triangle(0.0, s)).normalize();
	}

	/** The ball's blow times the gun's forging grade: Poor to Legendary (an ungraded gun, or no Powers, is Well Forged). */
	static final float[] GRADE_DAMAGE = {0.85F, 1.0F, 1.1F, 1.25F, 1.4F, 1.5F};

	private static float gradeFactor(ItemStack gun) {
		int grade = GradedTrades.gradeIndex(gun);
		return grade < 0 ? 1.0F : GRADE_DAMAGE[Math.min(grade, GRADE_DAMAGE.length - 1)];
	}

	/** Out of {@code shooter}'s hands: the ball, the noise, and (with Jaymo's Powers) the blast at its muzzle. */
	private static void fire(ServerLevel level, LivingEntity shooter, ItemStack gun, Rung rung, Vec3 aim, float damage, float aimShare) {
		// (class trees) a Marksman's Steady Aim: less stray; a guard's own aim (ShotSense)
		Vec3 dir = stray(aim, rung.spread * Workshop.spread(shooter) * aimShare, level.getRandom());
		boolean muffled = Workshop.muffled(gun);
		Vec3 eye = shooter.getEyePosition().add(0.0, -0.1, 0.0);
		Vec3 muzzle = eye.add(dir);
		GunBall.shot(level, shooter, eye, dir, rung.speed, damage * gradeFactor(gun));
		if (!PowersCompat.gunFired(shooter, gun)) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 8, 0.12, 0.12, 0.12, 0.03);
			level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 3, 0.06, 0.06, 0.06, 0.02);
		}
		// (class trees) a Muffled barrel: a cough, not a bang; on TaCZ, the gun's own report (its gunpack's "fire" sound)
		float pitch = rung.pitch + level.getRandom().nextFloat() * 0.2F;
		if (!taczGun(gun) || !PowersCompat.gunSound(shooter, TaczGuns.OURS + rung.id(), "fire", REPORT_RANGE, muffled ? 0.15F : 1.0F,
			0.9F + level.getRandom().nextFloat() * 0.2F)) {
			level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.GENERIC_EXPLODE.value(),
				shooter instanceof Player ? SoundSource.PLAYERS : SoundSource.HOSTILE, muffled ? 0.15F : 1.1F, pitch);
		}
		if (!muffled) {
			Deafened.blast(level, muzzle, Deafened.MUZZLE);
		}
	}

	/** The match hisses out: nothing fires. */
	private static void fizzle(ServerLevel level, LivingEntity shooter) {
		Vec3 at = shooter.getEyePosition().add(shooter.getLookAngle().scale(0.6));
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y - 0.2, at.z, 5, 0.05, 0.05, 0.05, 0.01);
		level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5F, 1.6F);
		if (shooter instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable(player.isInWaterOrRain() ? "message.jaymoskingdoms.early_gun.wet"
				: "message.jaymoskingdoms.early_gun.damp"));
		}
	}

	// ---- the realms' gunners -----------------------------------------------------------------------------------------------

	/**
	 * The gun {@code guard} should carry for {@code f}: none unless he is one of the {@link Muskets#SHARE} picked (by who
	 * he is, so always the same men) of a standing realm; then by its wealth. A fiefdom's riches go to its overlord, so
	 * its gunners carry handgonnes. A gun in hand is kept down to {@link #KEEP} of its bar.
	 */
	static Issue issue(MinecraftServer server, @Nullable Faction f, PathfinderMob guard) {
		if (f != null && !f.fallen() && BlossomClans.of(server, f) != null) {
			return matchlockMan(guard.getUUID().hashCode()) && !Cavalry.mounted(guard) ? Issue.ARQUEBUS : Issue.NONE;
		}
		if (f == null || !f.type().isRealm() || f.fallen() || Math.floorMod(guard.getUUID().hashCode(), Muskets.SHARE) != 0) {
			return Issue.NONE;
		}
		if (f.type() != FactionType.KINGDOM) {
			return Issue.HANDGONNE;
		}
		long worth = Wealth.worth(server, f);
		ItemStack held = guard.getMainHandItem();
		if (worth >= Wealth.WEALTHY || Muskets.isMusket(held) && worth >= Wealth.WEALTHY * KEEP) {
			return Issue.MUSKET;
		}
		if (worth >= Wealth.PROSPEROUS || Rung.of(held) == Rung.ARQUEBUS && worth >= Wealth.PROSPEROUS * KEEP) {
			return Issue.ARQUEBUS;
		}
		return Issue.HANDGONNE;
	}

	/** One of a clan's men is a matchlock man (the same man always is, or never; picked apart from its sworn samurai, {@link BlossomVillages#sworn}). */
	static boolean matchlockMan(int hash) {
		return Math.floorMod(hash >>> 8, Muskets.SHARE) == 0;
	}

	/** From {@code Workers.step}: one of a realm's MCA guards, his gun looked over every {@link #ISSUE_CHECK} ticks. */
	static void garrison(ServerLevel level, PathfinderMob guard, int factionId) {
		// (a caravan's guard keeps his musketoon)
		long now = level.getGameTime();
		// (nor while his sidearm is out: his gun is slung, not lost)
		if (Musketoon.holds(guard) || Sidearms.drawn(guard) || now < LOOKED.getOrDefault(guard, 0L)) {
			return;
		}
		LOOKED.put(guard, now + ISSUE_CHECK);
		handOut(level, guard, Factions.get(level.getServer(), factionId));
	}

	/** {@code guard} of {@code f} is handed the gun it issues him; a clan's gunner fights in its line. */
	static void handOut(ServerLevel level, PathfinderMob guard, @Nullable Faction f) {
		hand(level, guard, issue(level.getServer(), f, guard));
		if (f != null && holds(guard) && BlossomClans.of(level.getServer(), f) != null) {
			guard.addTag(MatchlockLine.TAG);
		} else {
			guard.removeTag(MatchlockLine.TAG);
		}
	}

	/**
	 * {@code guard} is handed the gun of {@code issue} (his blade put away), or gives back the one he had. One of our own
	 * folk gets his musket from {@link Muskets}, which fires it too.
	 */
	static void hand(ServerLevel level, PathfinderMob guard, Issue issue) {
		@Nullable Item want = switch (issue) {
			case HANDGONNE -> Rung.HANDGONNE.item;
			case ARQUEBUS -> Rung.ARQUEBUS.item;
			case MUSKET -> guard instanceof Folk ? null : Muskets.musket();
			case NONE -> null;
		};
		// (an early gun is the TaCZ one when TaCZ is in)
		@Nullable Rung rung = switch (issue) {
			case HANDGONNE -> Rung.HANDGONNE;
			case ARQUEBUS -> Rung.ARQUEBUS;
			default -> null;
		};
		boolean musket = issue == Issue.MUSKET;
		boolean has = guard instanceof Folk ? holds(guard) : gunner(guard);
		if (want == null) {
			if (has && issue == Issue.NONE) {
				guard.removeTag(ISSUED);
				if (guard instanceof Folk folk) {
					folk.rearm(level);
				} else {
					// (MCA arms its guard again when it finds his hand empty)
					guard.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				}
			}
			return;
		}
		// (a musket is the TaCZ one when TaCZ is in: WeaponMod's is swapped for it)
		if (has && (musket ? Muskets.current(guard.getMainHandItem()) : rung != null && Rung.of(guard.getMainHandItem()) == rung
			&& taczGun(guard.getMainHandItem()) == TaczGuns.LOADED)) {
			return;
		}
		guard.setItemSlot(EquipmentSlot.MAINHAND, musket ? Muskets.musketStack() : rung != null ? rung.stack() : new ItemStack(want));
		guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		guard.setDropChance(EquipmentSlot.MAINHAND, DROP);
		guard.addTag(ISSUED);
		MobAmmo.left(guard, MobAmmo.Kind.SHOT);
		GUNNERS.put(guard, level.getGameTime() + level.getRandom().nextInt(JITTER));
	}

	private static void tick(MinecraftServer server) {
		if (GUNNERS.isEmpty() || server.getTickCount() % CHECK != 0) {
			return;
		}
		MatchlockLine.muster(GUNNERS);
		for (Iterator<Map.Entry<PathfinderMob, Long>> it = GUNNERS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<PathfinderMob, Long> e = it.next();
			PathfinderMob guard = e.getKey();
			if (guard.isRemoved() || !guard.isAlive() || !gunner(guard)) {
				it.remove();
				continue;
			}
			Rung rung = Rung.of(guard.getMainHandItem());
			// (a folk musketeer's shots are Muskets'; one with his sidearm out has his gun slung)
			if (!(guard.level() instanceof ServerLevel level) || Downed.isDowned(guard) || rung == null && guard instanceof Folk || Sidearms.drawn(guard)) {
				continue;
			}
			long now = level.getGameTime();
			LivingEntity foe = Rulers.target(guard);
			boolean sight = foe != null && foe.isAlive() && guard.hasLineOfSight(foe);
			if (sight) {
				// (ShotSense) held in sight through the reload too, for a steadier shot
				ShotSense.see(guard, foe, now);
			}
			// (a boar or a wolf gets his sidearm, not a ball, when he has one: WeaponSense)
			if (now < e.getValue() || foe == null || !foe.isAlive() || WeaponSense.swordsFor(guard, foe)) {
				continue;
			}
			double d = guard.distanceTo(foe);
			if (d < (rung == null ? Muskets.NEAREST : rung.nearest) || d > (rung == null ? Muskets.FURTHEST : rung.furthest)
				|| rung != null && (wet(guard) || GunJams.jammed(guard)) || !sight || ShotSense.friendInLine(level, guard, foe)
				|| MatchlockLine.waits(guard, foe) || !MobCombat.aimed(level, guard, foe)) {
				continue;
			}
			if (rung == null) {
				int wait = FrontierPerks.reload(guard, Muskets.RELOAD) + level.getRandom().nextInt(Muskets.JITTER);
				e.setValue(now + wait);
				RangedTactics.reload(guard, wait);
				Muskets.fire(level, guard, foe);
				continue;
			}
			if (!MobAmmo.spend(guard, MobAmmo.Kind.SHOT)) {
				continue;
			}
			int wait = FrontierPerks.reload(guard, rung.guardReload) + level.getRandom().nextInt(JITTER);
			e.setValue(now + wait);
			if (!MatchlockLine.is(guard)) {
				// (a clan's line loads where it stands)
				RangedTactics.reload(guard, wait);
			}
			aimAndFire(level, guard, foe, rung);
			MatchlockLine.smoke(level, guard, foe);
		}
	}

	private static void aimAndFire(ServerLevel level, PathfinderMob guard, LivingEntity foe, Rung rung) {
		guard.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		// (the ball drops as it flies: aimed a little over him, more the further he is)
		Vec3 from = guard.getEyePosition();
		Vec3 to = new Vec3(foe.getX(), foe.getY(0.5), foe.getZ());
		double flat = Math.sqrt((to.x - from.x) * (to.x - from.x) + (to.z - from.z) * (to.z - from.z));
		double time = flat / rung.speed;
		fire(level, guard, guard.getMainHandItem(), rung, to.add(0.0, 0.5 * GunBall.GRAVITY * time * time, 0.0).subtract(from).normalize(),
			rung.guardDamage, ShotSense.spread(guard, foe, rung.furthest));
	}

	/** ({@link DownedGuns}) One shot from the floor with the gun in hand, a ball spent; wet or jammed, it fizzles. Ticks to reload. */
	static int shoot(ServerLevel level, PathfinderMob guard, LivingEntity foe) {
		Rung rung = Rung.of(guard.getMainHandItem());
		if (rung == null) {
			return -1;
		}
		if (GunJams.jammed(guard)) {
			GunJams.misfire(level, guard);
		} else if (wet(guard)) {
			fizzle(level, guard);
		} else if (MobAmmo.spend(guard, MobAmmo.Kind.SHOT)) {
			aimAndFire(level, guard, foe, rung);
		}
		return FrontierPerks.reload(guard, rung.guardReload) + level.getRandom().nextInt(JITTER);
	}

	// ---- on TaCZ ----------------------------------------------------------------------------------------------------------

	/** How far (blocks) a TaCZ early gun's report is heard. */
	static final int REPORT_RANGE = 96;

	/** A handgonne whose match is at the touch-hole: whose, and when it goes off (game time). */
	private record Touched(ServerPlayer player, Rung rung, long at) {
	}

	private static final List<Touched> TOUCHED = new java.util.ArrayList<>();

	/** TaCZ's gun fire, heard by reflection (nothing of TaCZ is compiled against): a player's TaCZ early gun clicked. */
	private static void hookTacz() {
		if (!TaczGuns.LOADED) {
			return;
		}
		try {
			Class<?> event = Class.forName("com.tacz.guns.api.event.common.GunFireEvent");
			Class<?> callback = Class.forName("com.tacz.guns.api.event.common.GunFireEvent$Callback");
			Method shooter = event.getMethod("getShooter"), stack = event.getMethod("getGunItemStack"), side = event.getMethod("getLogicalSide"),
				cancel = event.getMethod("setCanceled", boolean.class);
			Object listener = Proxy.newProxyInstance(EarlyGuns.class.getClassLoader(), new Class<?>[] {callback}, (proxy, method, args) -> {
				if (method.getDeclaringClass() == Object.class) {
					return switch (method.getName()) {
						case "hashCode" -> System.identityHashCode(proxy);
						case "equals" -> proxy == args[0];
						default -> "EarlyGuns";
					};
				}
				try {
					Object fired = args[0];
					if ("SERVER".equals(String.valueOf(side.invoke(fired))) && shooter.invoke(fired) instanceof ServerPlayer who
						&& who.level() instanceof ServerLevel level && stack.invoke(fired) instanceof ItemStack held && taczGun(held)
						&& !taczFired(level, who, held)) {
						cancel.invoke(fired, true);
					}
				} catch (ReflectiveOperationException | RuntimeException e) {
					// never get in the way of the shot itself
				}
				return null;
			});
			@SuppressWarnings("unchecked")
			net.fabricmc.fabric.api.event.Event<Object> hook = (net.fabricmc.fabric.api.event.Event<Object>) event.getField("CALLBACK").get(null);
			hook.register(listener);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't hook TaCZ's gun fire for the handgonne's and arquebus's shot: {}", e.toString());
		}
	}

	/**
	 * A player's TaCZ handgonne or arquebus was clicked (its round not yet spent; TaCZ's own shot is a harmless puff, its
	 * sound only the lock's). Jammed, or wet: false, and TaCZ is told to call it off, so the round stays in (the match
	 * sputters or the pan flashes, and that's all). Else the shot goes: the arquebus's now, the handgonne's once its match
	 * has been at the touch-hole {@link Rung#touch} ticks ({@link #touchOff}).
	 */
	static boolean taczFired(ServerLevel level, ServerPlayer player, ItemStack gun) {
		Rung rung = Rung.of(gun);
		if (rung == null) {
			return true;
		}
		if (GunJams.jammed(player)) {
			GunJams.misfire(level, player);
			return false;
		}
		if (wet(player)) {
			fizzle(level, player);
			return false;
		}
		// (class trees) a Gunslinger's match comes down twice as fast just after the draw
		int touch = Math.round(rung.touch * WarExtras.draw(player));
		if (touch <= 0) {
			taczShot(level, player, gun, rung);
		} else {
			TOUCHED.add(new Touched(player, rung, level.getGameTime() + touch));
		}
		return true;
	}

	/** The handgonnes whose match has taken go off, if they're still in hand (one put away or dropped is wasted). */
	private static void touchOff(MinecraftServer server) {
		if (TOUCHED.isEmpty()) {
			return;
		}
		for (Iterator<Touched> it = TOUCHED.iterator(); it.hasNext();) {
			Touched t = it.next();
			if (!(t.player().level() instanceof ServerLevel level) || level.getGameTime() < t.at() && !t.player().isRemoved()) {
				continue;
			}
			it.remove();
			ItemStack held = t.player().getMainHandItem();
			if (t.player().isAlive() && !t.player().isRemoved() && taczGun(held) && Rung.of(held) == t.rung()) {
				taczShot(level, t.player(), held, t.rung());
			}
		}
	}

	/** Out of {@code player}'s TaCZ early gun: the ball, the report and blast, the kick up and the shove back. */
	private static void taczShot(ServerLevel level, ServerPlayer player, ItemStack gun, Rung rung) {
		fire(level, player, gun, rung, player.getLookAngle(), rung.damage, 1.0F);
		kickUp(player, rung);
		Vec3 back = player.getLookAngle().scale(-rung.recoil);
		player.push(back.x, 0.05, back.z);
		player.syncVelocity = true;
		player.awardStat(Stats.ITEM_USED.get(gun.getItem()));
	}

	/** Throws {@code player}'s aim up by {@link Rung#kick}: their own view is theirs, so it has to be told as well as the server's. */
	private static void kickUp(Player player, Rung rung) {
		player.setXRot(player.getXRot() - rung.kick);
		if (player instanceof ServerPlayer shooter) {
			shooter.connection.send(new ClientboundPlayerRotationPacket(0.0F, true, -rung.kick, true));
		}
	}

	// ---- the ladder at Jaymo's Tinkering's Smithing Anvil (reached by reflection: Kingdoms runs without Powers) -------------

	/** The anvil refuses a barrel to a smith whose world tier hasn't reached its gun. */
	private static void gate() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> forging = Class.forName("com.jaymospowers.tinkering.smithing.Forging");
			Class<?> check = Class.forName("com.jaymospowers.tinkering.smithing.Forging$Check");
			Method id = Class.forName("com.jaymospowers.tinkering.smithing.Forging$Option").getMethod("id");
			Object proxy = Proxy.newProxyInstance(EarlyGuns.class.getClassLoader(), new Class<?>[] {check}, (self, method, args) -> {
				if (method.getDeclaringClass() == Object.class) {
					return switch (method.getName()) {
						case "hashCode" -> System.identityHashCode(self);
						case "equals" -> self == args[0];
						default -> "EarlyGuns.gate";
					};
				}
				// refuse(ServerPlayer smith, SmithingAnvilEntity anvil, Option option)
				ServerPlayer smith = (ServerPlayer) args[0];
				String option = (String) id.invoke(args[2]);
				for (Rung rung : Rung.values()) {
					// (class trees: a Tinkerer's eye opens the tiers early, TierGate.gearTier)
					if (option.contains("weapon/" + rung.id() + "_barrel") && !smith.isCreative() && TierGate.gearTier(smith) < rung.tier) {
						return Component.translatable("message.jaymoskingdoms.early_gun.tier." + rung.id());
					}
				}
				return null;
			});
			@SuppressWarnings("unchecked")
			List<Object> checks = (List<Object>) forging.getField("CHECKS").get(null);
			checks.add(proxy);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("EarlyGuns: couldn't reach Jaymo's Tinkering's forging checks; the gun barrels stay open", e);
		}
	}

	// ---- the gun -----------------------------------------------------------------------------------------------------------

	/** The item: loaded with powder and ball by holding use (let go early and it is not), fired as the click on it loaded is let go. */
	static final class Gun extends Item {
		private final Rung rung;

		Gun(Rung rung, Item.Properties properties) {
			super(properties);
			this.rung = rung;
		}

		/** The first of {@code what} in {@code player}'s pack (his other hand first), or empty. */
		private static ItemStack find(Player player, java.util.function.Predicate<ItemStack> what) {
			for (InteractionHand hand : InteractionHand.values()) {
				if (what.test(player.getItemInHand(hand))) {
					return player.getItemInHand(hand);
				}
			}
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				ItemStack stack = player.getInventory().getItem(i);
				if (what.test(stack)) {
					return stack;
				}
			}
			return ItemStack.EMPTY;
		}

		private static ItemStack powder(Player player) {
			return find(player, stack -> stack.is(Items.GUNPOWDER));
		}

		private static ItemStack ball(Player player) {
			return find(player, stack -> stack.is(SHOT));
		}

		@Override
		public ItemUseAnimation getUseAnimation(ItemStack stack) {
			return loaded(stack) ? ItemUseAnimation.NONE : ItemUseAnimation.CROSSBOW;
		}

		@Override
		public int getUseDuration(ItemStack stack, LivingEntity user) {
			return 72000;
		}

		/** Ticks the handgonne's match takes to come down to the touch-hole (none for the arquebus's lock). */
		private int touch(LivingEntity user) {
			// (class trees) a Gunslinger's match comes down twice as fast just after the draw
			return Math.round(this.rung.touch * WarExtras.draw(user));
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack gun = player.getItemInHand(hand);
			if (!loaded(gun)) {
				if ((powder(player).isEmpty() || ball(player).isEmpty()) && !player.hasInfiniteMaterials()) {
					return InteractionResult.FAIL;
				}
				player.startUsingItem(hand);
				return InteractionResult.CONSUME;
			}
			if (GunJams.jammed(player)) {
				if (level instanceof ServerLevel server) {
					GunJams.misfire(server, player);
				}
				return InteractionResult.FAIL;
			}
			if (wet(player)) {
				if (level instanceof ServerLevel server) {
					fizzle(server, player);
				}
				player.getCooldowns().addCooldown(gun, SETTLE);
				return InteractionResult.FAIL;
			}
			if (this.rung.touch > 0 && level instanceof ServerLevel) {
				// the match comes down to the touch-hole
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TNT_PRIMED, SoundSource.PLAYERS, 0.5F, 1.6F);
			}
			// held ready: the shot goes as the click is let go (releaseUsing)
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}

		private void shoot(Level level, Player player, ItemStack gun, InteractionHand hand) {
			if (level instanceof ServerLevel server) {
				gun.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
				fire(server, player, gun, this.rung, player.getLookAngle(), this.rung.damage, 1.0F);
				kickUp(player, this.rung);
				Vec3 back = player.getLookAngle().scale(-this.rung.recoil);
				player.push(back.x, 0.05, back.z);
				player.syncVelocity = true;
				player.awardStat(Stats.ITEM_USED.get(this));
				// (class trees) a gun on a Gunsmith's barrel wears slower
				if (!Workshop.spared(gun, player)) {
					gun.hurtAndBreak(1, player, hand);
				}
			}
			player.getCooldowns().addCooldown(gun, SETTLE);
		}

		@Override
		public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
			if (loaded(stack) || !(level instanceof ServerLevel)) {
				return;
			}
			int held = this.getUseDuration(stack, user) - remaining;
			if (Workshop.primed(user) && user instanceof Player && this.loadNow(stack, level, (Player) user)) {
				// (class trees) Speed Load: loaded at once, with a spin of the gun
				Workshop.spin(user);
				user.stopUsingItem();
				return;
			}
			// (quicker in the Ranger's harness: FrontierPerks)
			int load = Workshop.reload(user, FrontierPerks.reload(user, this.rung.load));
			if (held == load / 3 || held == load * 2 / 3) {
				// the powder down, then the ball rammed home
				level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS, 0.7F, 0.6F);
			} else if (held == load) {
				level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 1.0F, 0.6F);
			}
		}

		@Override
		public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
			if (user instanceof Player shooter && loaded(stack)) {
				// (Andy: "it should release the shot as you release right click") the shot goes as the click is let go,
				// the handgonne's once its match is down (let go sooner and the match is lifted away unfired)
				if (this.getUseDuration(stack, user) - remaining < this.touch(user)) {
					return false;
				}
				if (GunJams.jammed(shooter)) {
					if (level instanceof ServerLevel server) {
						GunJams.misfire(server, shooter);
					}
					return false;
				}
				if (wet(shooter)) {
					if (level instanceof ServerLevel server) {
						fizzle(server, shooter);
					}
					shooter.getCooldowns().addCooldown(stack, SETTLE);
					return false;
				}
				this.shoot(level, shooter, stack, shooter.getUsedItemHand());
				return true;
			}
			// unloaded: the reload hold, which a let-go before it's done throws away
			if (!(user instanceof Player player) || loaded(stack) || this.getUseDuration(stack, user) - remaining < Workshop.reload(user, FrontierPerks.reload(user, this.rung.load))) {
				return false;
			}
			return this.loadNow(stack, level, player);
		}

		/** Powder and ball into {@code stack}, out of {@code player}'s pack; false if they haven't both. */
		private boolean loadNow(ItemStack stack, Level level, Player player) {
			if (loaded(stack)) {
				return false;
			}
			ItemStack powder = powder(player), ball = ball(player);
			if ((powder.isEmpty() || ball.isEmpty()) && !player.hasInfiniteMaterials()) {
				return false;
			}
			if (level instanceof ServerLevel) {
				// (in creative with none in the pack, a ball from nowhere)
				ItemStack one = ball.isEmpty() ? new ItemStack(Items.IRON_NUGGET) : ball.copyWithCount(1);
				powder.consume(1, player);
				ball.consume(1, player);
				stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.ofNonEmpty(List.of(one)));
				player.getCooldowns().addCooldown(stack, SETTLE);
			}
			return true;
		}
	}
}
