package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Casting;
import com.jaymoskingdoms.EarlyGuns;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.GunBall;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.OfficerArmour;
import com.jaymoskingdoms.TaczGuns;
import com.jaymoskingdoms.TaczPerks;
import com.jaymoskingdoms.WeaponModGuns;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.bosses.Legendary;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.mixin.jobs.HunterDrawAccessor;
import com.jaymoskingdoms.night.vampires.NightGifts;
import com.jaymoskingdoms.player.gear.Javelins;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Archer and Marksman class-tree ranged nodes after Mercenaries &amp; Artificers (CC0, cleannrooster; design only, our own
 * code and art, credit in {@code licenses/mercenaries-and-artificers/CREDIT.md}). Every shot spends real ammunition from the
 * quiver, pouch or chamber; nothing conjures an arrow or a round.
 * <ul>
 * <li><b>Cadence</b> (Ranger passive): landing bow or crossbow hits builds up to {@link #CADENCE_MAX} stacks of draw-speed
 * haste ({@link #CADENCE_PER_STACK} faster per stack) for {@link #CADENCE_TICKS} ticks.</li>
 * <li><b>Deadeye</b> (Ranger &amp; Marksman skill): primes your next ranged hit to deal double damage; if that hit kills the
 * target, the skill's cooldown is refunded at once.</li>
 * <li><b>Breach Roll</b> (Marksman skill): dashes forward in a roll movement, instantly reloads a gun or crossbow in hand
 * using real ammunition from the pack, and grants {@link #PIERCE_TICKS} ticks (8 s) of armour-piercing shots.</li>
 * <li><b>Scatterblast</b> (Marksman skill): fires a wide blunderbuss cone blast from a gun, spending the chambered load or
 * real powder and shot from the pack, dealing heavier damage and knockback up close.</li>
 * <li><b>Frost Shot</b> &amp; <b>Searing Shot</b> (Ranger &amp; Marksman readied skills): primes the next real arrow, bolt or
 * gun shot to burst in freezing cold (slowing and freezing foes, adding chill for Frost Trackers) or searing fire (igniting
 * and scorching nearby foes).</li>
 * </ul>
 */
public final class RangedArts {
	// ---- tuning -------------------------------------------------------------------------------------------------------------

	/** Cadence: maximum stacks, draw-speed gain per stack, and how long stacks last without a fresh hit (ticks). */
	static final int CADENCE_MAX = 5, CADENCE_TICKS = 20 * 8;
	static final float CADENCE_PER_STACK = 0.12F;

	/** Readied shot window (ticks) for Deadeye, Frost Shot and Searing Shot. */
	static final int READY_TICKS = 20 * 15;
	/** Deadeye: damage multiplier on the primed hit, and ticks a struck foe is remembered for a kill refund. */
	static final float DEADEYE_MULT = 2.0F;
	static final int DEADEYE_KILL_WINDOW = 4;

	/** Breach Roll: forward roll velocity curve per tick (blocks/tick), matching a roll movement, and armour-pierce window (8 s). */
	static final double[] ROLL_SPEED = {0.54, 0.56, 0.52, 0.46, 0.40, 0.34, 0.26, 0.18, 0.12, 0.06};
	static final int PIERCE_TICKS = 20 * 8, PIERCE_DEBUFF_TICKS = 20 * 6;
	/** Breach Roll: share of target armour sundered on hit, and per-armour-point bonus on the piercing shot itself. */
	static final double PIERCE_SHARE = 0.50;
	static final float PIERCE_BONUS_PER_ARMOUR = 0.02F, PIERCE_BONUS_CAP = 0.40F;

	/** Scatterblast: base cone reach (blocks), half-angle (degrees), damage, point-blank bonus and knockback. */
	static final double BLAST_REACH = 9.0, BLAST_CHOKED_REACH = 12.0;
	static final double BLAST_HALF_ANGLE = 28.0, BLAST_CHOKED_ANGLE = 18.0;
	static final float BLAST_DAMAGE = 10.0F, BLAST_CLOSE_BONUS = 0.40F;
	static final double BLAST_KNOCKBACK = 1.1, BLAST_RECOIL = 0.35;

	/** Frost Shot: bonus direct damage, splash damage, splash radius (blocks), slow (ticks/level) and extra freeze ticks. */
	static final float FROST_DIRECT = 4.0F, FROST_SPLASH = 2.5F;
	static final double FROST_RADIUS = 3.0;
	static final int FROST_SLOW_TICKS = 20 * 4, FROST_SLOW_LEVEL = 1, FROST_FREEZE_TICKS = 100, FROST_CHILL_STACKS = 2;

	/** Searing Shot: bonus direct damage, splash damage, splash radius (blocks), burn duration (seconds) and flight ignite. */
	static final float SEAR_DIRECT = 4.5F, SEAR_SPLASH = 2.5F, SEAR_BURN = 5.0F, SEAR_FLIGHT_FIRE = 60.0F;
	static final double SEAR_RADIUS = 2.5;

	static final int COLOUR_GOLD = 0xE8C24A, COLOUR_FROST = 0x8ED6F5, COLOUR_SEAR = 0xF06A24, COLOUR_STEEL = 0xB8C4D0;

	/** Saved entity tag so projectiles reloaded with a chunk are never treated as freshly fired shots. */
	static final String SEEN_TAG = "jaymoskingdoms.ranged_arts_seen";
	static final Identifier PIERCE_MOD_ID = JaymosKingdoms.id("breach_roll_pierce");

	// ---- node and spell keys ------------------------------------------------------------------------------------------------

	public static final String CADENCE = "ranged_cadence";
	public static final String DEADEYE = "deadeye", BREACH_ROLL = "breach_roll", SCATTERBLAST = "scatterblast",
		FROST_SHOT = "frost_shot", SEARING_SHOT = "searing_shot";
	static final String PREFIX = "ranged_";
	static final List<String> SKILLS = List.of(DEADEYE, BREACH_ROLL, SCATTERBLAST, FROST_SHOT, SEARING_SHOT);
	static final Set<String> ELEMENT_SHOTS = Set.of(FROST_SHOT, SEARING_SHOT);
	static final String SOURCE = "jaymoskingdoms_ranged_arts";
	static final Identifier HANDLER = JaymosKingdoms.id("ranged_art");

	// ---- runtime state ------------------------------------------------------------------------------------------------------

	private static final class Cadence {
		int stacks;
		long until;
		float carry;
	}

	private record Ready(String skill, long until) {
	}

	private static final class Roll {
		final Vec3 dir;
		int tick;

		Roll(Vec3 dir) {
			this.dir = dir;
		}
	}

	private static final class ElementShot {
		final String skill;
		final UUID by;
		@Nullable Vec3 last;

		ElementShot(String skill, UUID by) {
			this.skill = skill;
			this.by = by;
		}
	}

	private record DeadeyeHit(UUID by, long tick) {
	}

	private static final Map<UUID, Cadence> CADENCES = new HashMap<>();
	private static final Map<UUID, Long> DEADEYE_READY = new HashMap<>();
	private static final Map<UUID, Long> DEADEYE_FIRE_TICK = new HashMap<>();
	private static final Map<Projectile, UUID> DEADEYE_SHOTS = new WeakHashMap<>();
	private static final Map<LivingEntity, DeadeyeHit> DEADEYE_STRUCK = new WeakHashMap<>();
	private static final Map<UUID, Ready> ELEMENT_READY = new HashMap<>();
	private static final Map<UUID, Ready> ELEMENT_FIRE_TICK = new HashMap<>();
	private static final Map<Projectile, ElementShot> ELEMENT_PROJECTILES = new HashMap<>();
	private static final Map<UUID, Roll> ROLLS = new HashMap<>();
	private static final Map<UUID, Long> PIERCE_UNTIL = new HashMap<>();
	private static final Map<LivingEntity, Long> PIERCED = new WeakHashMap<>();

	private RangedArts() {
	}

	public static String nodeOf(String skill) {
		return PREFIX + skill;
	}

	static Identifier spellId(String skill) {
		return JaymosKingdoms.id(PREFIX + skill);
	}

	static boolean has(Player player, String node) {
		return ClassTrees.has(player, node) > 0;
	}

	/** Whether {@code spell} is one of this class's ranged skills (no words or free hand needed). */
	public static boolean ours(@Nullable Identifier spell) {
		return skillOf(spell) != null;
	}

	static @Nullable String skillOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(PREFIX)) {
			return null;
		}
		String name = spell.getPath().substring(PREFIX.length());
		return SKILLS.contains(name) ? name : null;
	}

	/** From {@link TreePerks#register}. */
	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register(RangedArts::onEntityLoad);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(RangedArts::onAfterDamage);
		ServerLivingEntityEvents.AFTER_DEATH.register(RangedArts::onAfterDeath);
		ServerTickEvents.END_SERVER_TICK.register(RangedArts::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			CADENCES.remove(id);
			DEADEYE_READY.remove(id);
			DEADEYE_FIRE_TICK.remove(id);
			ELEMENT_READY.remove(id);
			ELEMENT_FIRE_TICK.remove(id);
			ROLLS.remove(id);
			PIERCE_UNTIL.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CADENCES.clear();
			DEADEYE_READY.clear();
			DEADEYE_FIRE_TICK.clear();
			DEADEYE_SHOTS.clear();
			DEADEYE_STRUCK.clear();
			ELEMENT_READY.clear();
			ELEMENT_FIRE_TICK.clear();
			ELEMENT_PROJECTILES.clear();
			ROLLS.clear();
			PIERCE_UNTIL.clear();
			PIERCED.clear();
		});
		if (FabricLoader.getInstance().isModLoaded("spell_engine")) {
			Hooks.init();
		}
	}

	// ---- skill bar ----------------------------------------------------------------------------------------------------------

	/** Which ranged skills sit on {@code player}'s Spell Engine bar right now, based on what they hold. */
	public static List<String> spells(Player player) {
		ItemStack main = player.getMainHandItem();
		boolean bow = ArcherSkills.bow(main);
		boolean gun = Workshop.gun(main);
		if (!bow && !gun) {
			return List.of();
		}
		boolean crossbow = main.getItem() instanceof CrossbowItem;
		List<String> out = new ArrayList<>();
		if (has(player, nodeOf(DEADEYE))) {
			out.add(JaymosKingdoms.MOD_ID + ":" + PREFIX + DEADEYE);
		}
		if ((gun || crossbow) && has(player, nodeOf(BREACH_ROLL))) {
			out.add(JaymosKingdoms.MOD_ID + ":" + PREFIX + BREACH_ROLL);
		}
		if (gun && has(player, nodeOf(SCATTERBLAST))) {
			out.add(JaymosKingdoms.MOD_ID + ":" + PREFIX + SCATTERBLAST);
		}
		if (has(player, nodeOf(FROST_SHOT))) {
			out.add(JaymosKingdoms.MOD_ID + ":" + PREFIX + FROST_SHOT);
		}
		if (has(player, nodeOf(SEARING_SHOT))) {
			out.add(JaymosKingdoms.MOD_ID + ":" + PREFIX + SEARING_SHOT);
		}
		return out;
	}

	static boolean cast(ServerPlayer player, String skill) {
		if (!has(player, nodeOf(skill)) || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		ItemStack main = player.getMainHandItem();
		return switch (skill) {
			case DEADEYE -> readyDeadeye(level, player, main);
			case BREACH_ROLL -> breachRoll(level, player);
			case SCATTERBLAST -> scatterblast(level, player, main);
			case FROST_SHOT, SEARING_SHOT -> readyElement(level, player, main, skill);
			default -> false;
		};
	}

	// ---- E1: Cadence (draw-speed stacks) ------------------------------------------------------------------------------------

	/** Crossbow charge duration adjusted by Cadence stacks (from {@code CrossbowChargeMixin}). */
	public static int loading(LivingEntity user, int ticks) {
		if (!(user instanceof ServerPlayer player) || !has(player, CADENCE)) {
			return ticks;
		}
		int stacks = cadenceStacks(player);
		if (stacks <= 0) {
			return ticks;
		}
		return Math.max(1, Math.round(ticks / (1.0F + stacks * CADENCE_PER_STACK)));
	}

	private static int cadenceStacks(ServerPlayer player) {
		Cadence c = CADENCES.get(player.getUUID());
		if (c == null || c.until <= player.level().getGameTime()) {
			return 0;
		}
		return c.stacks;
	}

	private static void addCadence(ServerLevel level, ServerPlayer player) {
		if (!has(player, CADENCE)) {
			return;
		}
		long now = level.getGameTime();
		Cadence c = CADENCES.computeIfAbsent(player.getUUID(), id -> new Cadence());
		if (c.until <= now) {
			c.stacks = 0;
			c.carry = 0.0F;
		}
		int before = c.stacks;
		c.stacks = Math.min(CADENCE_MAX, c.stacks + 1);
		c.until = now + CADENCE_TICKS;
		if (c.stacks > before) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(),
				SoundSource.PLAYERS, 0.35F, 1.0F + c.stacks * 0.12F);
			if (c.stacks == CADENCE_MAX) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.cadence_max"));
			}
		}
	}

	// ---- E3: Deadeye (doubled next hit, refunded on kill) -------------------------------------------------------------------

	private static boolean readyDeadeye(ServerLevel level, ServerPlayer player, ItemStack main) {
		if (!ArcherSkills.bow(main) && !Workshop.gun(main)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.need_ranged"));
			return false;
		}
		DEADEYE_READY.put(player.getUUID(), level.getGameTime() + READY_TICKS);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.deadeye_ready"));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 0.9F, 1.3F);
		level.sendParticles(ParticleTypes.CRIT, player.getX(), player.getEyeY(), player.getZ(), 8, 0.25, 0.2, 0.25, 0.05);
		return true;
	}

	private static boolean consumeDeadeyeForShot(ServerPlayer player, long now) {
		Long firedTick = DEADEYE_FIRE_TICK.get(player.getUUID());
		if (firedTick != null && firedTick == now) {
			return true;
		}
		Long until = DEADEYE_READY.get(player.getUUID());
		if (until != null && until >= now) {
			DEADEYE_READY.remove(player.getUUID());
			DEADEYE_FIRE_TICK.put(player.getUUID(), now);
			return true;
		}
		return false;
	}

	// ---- E4: Breach Roll (dash-in + instant real reload + 8 s armour pierce) ------------------------------------------------

	private static boolean breachRoll(ServerLevel level, ServerPlayer player) {
		ItemStack weapon = reloadableHeld(player);
		if (weapon == null && !Workshop.gun(player.getMainHandItem()) && !(player.getMainHandItem().getItem() instanceof CrossbowItem)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.need_gun_or_crossbow"));
			return false;
		}
		Vec3 flat = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		if (flat.lengthSqr() < 1.0E-4) {
			flat = new Vec3(0.0, 0.0, 1.0);
		} else {
			flat = flat.normalize();
		}
		ROLLS.put(player.getUUID(), new Roll(flat));
		NightGifts.fallsSoftly(player);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 1.3F);
		level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY(0.2), player.getZ(), 10, 0.3, 0.1, 0.3, 0.04);

		// instant reload from real ammunition in the player's inventory (never conjured)
		boolean reloaded = false;
		boolean neededReload = false;
		if (weapon != null) {
			neededReload = true;
			reloaded = instantReload(level, player, weapon);
		}
		if (reloaded) {
			Casting.gesture(player, Casting.Gesture.SPIN, COLOUR_STEEL);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 0.9F, 1.35F);
		}

		// 8 seconds of armour-piercing shots
		PIERCE_UNTIL.put(player.getUUID(), level.getGameTime() + PIERCE_TICKS);
		Fx.ring(level, player.position().add(0.0, 0.15, 0.0), 1.4F, COLOUR_STEEL);
		if (neededReload && !reloaded) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.breach_no_ammo"));
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.breach_ready"));
		}
		return true;
	}

	/** First unloaded gun or crossbow in the player's hands, or null if all held ranged weapons are already loaded. */
	private static @Nullable ItemStack reloadableHeld(ServerPlayer player) {
		for (ItemStack stack : List.of(player.getMainHandItem(), player.getOffhandItem())) {
			if (EarlyGuns.Rung.of(stack) != null && !EarlyGuns.loaded(stack)) {
				return stack;
			}
			if (Javelins.WEAPONMOD_LOADED && WeaponModGuns.canReload(stack)) {
				return stack;
			}
			if (stack.getItem() instanceof CrossbowItem && !CrossbowItem.isCharged(stack)) {
				return stack;
			}
		}
		return null;
	}

	/** Loads {@code weapon} immediately using real ammunition from {@code player}'s inventory; false if none is available. */
	private static boolean instantReload(ServerLevel level, ServerPlayer player, ItemStack weapon) {
		if (EarlyGuns.Rung.of(weapon) != null) {
			if (EarlyGuns.loaded(weapon)) {
				return false;
			}
			if (player.hasInfiniteMaterials()) {
				EarlyGuns.load(weapon, new ItemStack(Items.IRON_NUGGET));
				return true;
			}
			ItemStack powder = findInPack(player, s -> s.is(Items.GUNPOWDER));
			ItemStack shot = findInPack(player, s -> s.is(EarlyGuns.SHOT));
			if (powder.isEmpty() || shot.isEmpty()) {
				return false;
			}
			ItemStack one = shot.split(1);
			powder.shrink(1);
			EarlyGuns.load(weapon, one);
			return true;
		}
		if (TaczGuns.any(weapon)) {
			// a TaCZ gun's own reload, done at once (TaczPerks): its rounds taken from the pack as TaCZ takes them
			return TaczPerks.rushReload(player, weapon);
		}
		if (Javelins.WEAPONMOD_LOADED && WeaponModGuns.canReload(weapon)) {
			return WeaponModGuns.reloadReal(level, player, weapon);
		}
		if (weapon.getItem() instanceof CrossbowItem && !CrossbowItem.isCharged(weapon)) {
			ItemStack ammo = player.getProjectile(weapon);
			if (ammo.isEmpty()) {
				return false;
			}
			ItemStack one = player.hasInfiniteMaterials() ? ammo.copyWithCount(1) : ammo.split(1);
			weapon.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.ofNonEmpty(List.of(one)));
			return true;
		}
		return false;
	}

	private static boolean piercing(ServerPlayer player, long now) {
		Long until = PIERCE_UNTIL.get(player.getUUID());
		return until != null && until >= now;
	}

	private static void applyPierce(ServerLevel level, LivingEntity target) {
		AttributeInstance armour = target.getAttribute(Attributes.ARMOR);
		if (armour == null) {
			return;
		}
		armour.addOrUpdateTransientModifier(new AttributeModifier(PIERCE_MOD_ID, -PIERCE_SHARE, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		PIERCED.put(target, level.getGameTime() + PIERCE_DEBUFF_TICKS);
		Vec3 at = target.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 10, 0.25, 0.3, 0.25, 0.12);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.75F, 1.25F);
	}

	// ---- E4: Scatterblast (blunderbuss cone blast) --------------------------------------------------------------------------

	private static boolean scatterblast(ServerLevel level, ServerPlayer player, ItemStack gun) {
		if (!Workshop.gun(gun)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.need_gun"));
			return false;
		}
		if (player.isUnderWater()) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.7F, 1.3F);
			return false;
		}
		if (!spendGunRound(level, player, gun)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.no_shot"));
			return false;
		}
		long now = level.getGameTime();
		boolean choked = Workshop.has(gun, Workshop.CHOKED);
		double reach = choked ? BLAST_CHOKED_REACH : BLAST_REACH;
		double cosLimit = Math.cos(Math.toRadians(choked ? BLAST_CHOKED_ANGLE : BLAST_HALF_ANGLE));
		Vec3 eye = player.getEyePosition().add(0.0, -0.1, 0.0);
		Vec3 look = player.getLookAngle().normalize();

		boolean deadeye = consumeDeadeyeForShot(player, now);
		boolean pierce = piercing(player, now);
		String element = consumeElementForShot(player, now);

		float baseDamage = BLAST_DAMAGE;
		if (Classes.is(player, PlayerClass.MARKSMAN)) {
			baseDamage *= 1.0F + Workshop.GUN_SHARE * ClassTrees.level(player, PlayerClass.MARKSMAN);
		}
		if (deadeye) {
			baseDamage *= DEADEYE_MULT;
		}

		// cone visuals: wide pellet sparks, muzzle smoke and flame
		Vec3 muzzle = eye.add(look.scale(0.8));
		level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 10, 0.2, 0.2, 0.2, 0.04);
		level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 8, 0.15, 0.15, 0.15, 0.08);
		net.minecraft.util.RandomSource rng = level.getRandom();
		double spreadRad = Math.toRadians(choked ? BLAST_CHOKED_ANGLE : BLAST_HALF_ANGLE);
		for (int i = 0; i < 14; i++) {
			float yawOff = (float) ((rng.nextDouble() * 2.0 - 1.0) * spreadRad);
			float pitchOff = (float) ((rng.nextDouble() * 2.0 - 1.0) * spreadRad * 0.6);
			Vec3 ray = look.yRot(yawOff).add(0.0, pitchOff, 0.0).normalize();
			double dist = 1.5 + rng.nextDouble() * (reach - 1.5);
			Vec3 p = muzzle.add(ray.scale(dist));
			level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
			if (i % 2 == 0) {
				level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.01);
			}
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.1F, 1.25F);

		// recoil push
		Vec3 kick = look.scale(-BLAST_RECOIL);
		player.push(kick.x, 0.05, kick.z);
		player.syncVelocity = true;

		AABB box = new AABB(eye, eye.add(look.scale(reach))).inflate(reach * 0.55);
		for (LivingEntity foe : CombatArts.foes(level, player, box)) {
			Vec3 to = foe.getBoundingBox().getCenter().subtract(eye);
			double d = to.length();
			if (d > reach + foe.getBbWidth() * 0.5) {
				continue;
			}
			if (d > 0.4 && to.scale(1.0 / d).dot(look) < cosLimit) {
				continue;
			}
			if (!player.hasLineOfSight(foe)) {
				continue;
			}
			float close = (float) Math.max(0.0, 1.0 - d / reach);
			float dmg = baseDamage * (1.0F + BLAST_CLOSE_BONUS * close);
			if (pierce) {
				dmg *= 1.0F + Math.min(PIERCE_BONUS_CAP, foe.getArmorValue() * PIERCE_BONUS_PER_ARMOUR);
			}
			if (deadeye) {
				DEADEYE_STRUCK.put(foe, new DeadeyeHit(player.getUUID(), now));
			}
			boolean hit = foe.hurtServer(level, level.damageSources().playerAttack(player), dmg);
			if (hit && foe.isAlive()) {
				if (pierce) {
					applyPierce(level, foe);
				}
				if (!Legendary.boss(foe)) {
					Vec3 away = foe.position().subtract(player.position());
					foe.knockback(BLAST_KNOCKBACK * (0.4 + 0.6 * close), -away.x, -away.z, level.damageSources().playerAttack(player), 1.0F);
					foe.needsSync = true;
				}
				if (FROST_SHOT.equals(element)) {
					frostImpact(level, player, foe.getBoundingBox().getCenter(), foe);
				} else if (SEARING_SHOT.equals(element)) {
					searingImpact(level, player, foe.getBoundingBox().getCenter(), foe);
				}
			}
		}
		if (!Workshop.spared(gun, player)) {
			gun.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		}
		return true;
	}

	/** Spends the chambered round in {@code gun}, or real powder + shot from {@code player}'s pack. */
	private static boolean spendGunRound(ServerLevel level, ServerPlayer player, ItemStack gun) {
		if (EarlyGuns.loaded(gun)) {
			EarlyGuns.unload(gun);
			return true;
		}
		if (TaczGuns.any(gun)) {
			// a TaCZ gun fires what's in it: a round out of its magazine
			return TaczGuns.spend(gun) || player.hasInfiniteMaterials();
		}
		if (Javelins.WEAPONMOD_LOADED && WeaponModGuns.reloaded(gun)) {
			WeaponModGuns.unload(gun);
			return true;
		}
		if (player.hasInfiniteMaterials()) {
			return true;
		}
		ItemStack powder = findInPack(player, s -> s.is(Items.GUNPOWDER));
		ItemStack shot = findInPack(player, RangedArts::isGunAmmo);
		if (powder.isEmpty() || shot.isEmpty()) {
			return false;
		}
		powder.shrink(1);
		shot.shrink(1);
		return true;
	}

	private static boolean isGunAmmo(ItemStack stack) {
		if (stack.is(EarlyGuns.SHOT)) {
			return true;
		}
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		return id.equals("weaponmod:shot") || id.equals("weaponmod:bullet");
	}

	// ---- E7: Frost Shot and Searing Shot ------------------------------------------------------------------------------------

	private static boolean readyElement(ServerLevel level, ServerPlayer player, ItemStack main, String skill) {
		if (!ArcherSkills.bow(main) && !Workshop.gun(main)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.need_ranged"));
			return false;
		}
		ELEMENT_READY.put(player.getUUID(), new Ready(skill, level.getGameTime() + READY_TICKS));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.readied",
			Component.translatable("spell.jaymoskingdoms." + PREFIX + skill + ".name")));
		if (FROST_SHOT.equals(skill)) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.POWDER_SNOW_STEP, SoundSource.PLAYERS, 0.8F, 1.5F);
			level.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getEyeY(), player.getZ(), 10, 0.25, 0.2, 0.25, 0.03);
		} else {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.7F, 1.3F);
			level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getEyeY(), player.getZ(), 10, 0.25, 0.2, 0.25, 0.03);
		}
		return true;
	}

	private static @Nullable String consumeElementForShot(ServerPlayer player, long now) {
		Ready sameTick = ELEMENT_FIRE_TICK.get(player.getUUID());
		if (sameTick != null && sameTick.until == now) {
			return sameTick.skill;
		}
		Ready ready = ELEMENT_READY.get(player.getUUID());
		if (ready != null && ready.until >= now) {
			ELEMENT_READY.remove(player.getUUID());
			ELEMENT_FIRE_TICK.put(player.getUUID(), new Ready(ready.skill, now));
			return ready.skill;
		}
		return null;
	}

	private static void frostImpact(ServerLevel level, ServerPlayer shooter, Vec3 at, @Nullable LivingEntity direct) {
		level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 26, 0.6, 0.4, 0.6, 0.06);
		Fx.ring(level, at.add(0.0, 0.1, 0.0), (float) FROST_RADIUS, COLOUR_FROST);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.75F, 1.5F);
		for (LivingEntity foe : CombatArts.foes(level, shooter, new AABB(at, at).inflate(FROST_RADIUS))) {
			if (foe.position().distanceTo(at) > FROST_RADIUS + foe.getBbWidth() * 0.5) {
				continue;
			}
			float bonus = foe == direct ? FROST_DIRECT : FROST_SPLASH;
			foe.hurtServer(level, level.damageSources().freeze(), bonus);
			if (foe.isAlive()) {
				foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, FROST_SLOW_TICKS, FROST_SLOW_LEVEL), shooter);
				if (foe.canFreeze()) {
					int need = foe.getTicksRequiredToFreeze();
					foe.setTicksFrozen(Math.max(foe.getTicksFrozen(), need + FROST_FREEZE_TICKS));
				}
				if (ArcherWays.has(shooter, ArcherWays.CHILL)) {
					ArcherWays.chill(level, shooter, foe, FROST_CHILL_STACKS);
				}
			}
		}
	}

	private static void searingImpact(ServerLevel level, ServerPlayer shooter, Vec3 at, @Nullable LivingEntity direct) {
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 24, 0.5, 0.35, 0.5, 0.08);
		level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 6, 0.3, 0.2, 0.3, 0.02);
		Fx.ring(level, at.add(0.0, 0.1, 0.0), (float) SEAR_RADIUS, COLOUR_SEAR);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.85F, 1.15F);
		for (LivingEntity foe : CombatArts.foes(level, shooter, new AABB(at, at).inflate(SEAR_RADIUS))) {
			if (foe.position().distanceTo(at) > SEAR_RADIUS + foe.getBbWidth() * 0.5) {
				continue;
			}
			float bonus = foe == direct ? SEAR_DIRECT : SEAR_SPLASH;
			foe.hurtServer(level, level.damageSources().onFire(), bonus);
			if (foe.isAlive()) {
				foe.igniteForSeconds(SEAR_BURN);
			}
		}
	}

	// ---- projectile & damage hooks ------------------------------------------------------------------------------------------

	public static boolean isRangedShot(Projectile shot, ServerPlayer shooter) {
		if (shot instanceof GunBall) {
			return true;
		}
		if (shot instanceof AbstractArrow arrow) {
			ItemStack w = arrow.getWeaponItem();
			if (w != null && (w.getItem() instanceof ProjectileWeaponItem || w.is(ClassPerks.GUNS))) {
				return true;
			}
			return ArcherSkills.bow(shooter.getMainHandItem()) || Workshop.gun(shooter.getMainHandItem()) || Workshop.gun(shooter.getOffhandItem());
		}
		return Workshop.gun(shooter.getMainHandItem()) || Workshop.gun(shooter.getOffhandItem());
	}

	private static void onEntityLoad(Entity entity, ServerLevel level) {
		if (!(entity instanceof Projectile shot) || shot.tickCount != 0 || !(shot.getOwner() instanceof ServerPlayer shooter)) {
			return;
		}
		if (!isRangedShot(shot, shooter) || !shot.addTag(SEEN_TAG)) {
			return;
		}
		long now = level.getGameTime();
		if (consumeDeadeyeForShot(shooter, now)) {
			DEADEYE_SHOTS.put(shot, shooter.getUUID());
		}
		String element = consumeElementForShot(shooter, now);
		if (element != null && ELEMENT_SHOTS.contains(element)) {
			if (SEARING_SHOT.equals(element)) {
				shot.igniteForSeconds(SEAR_FLIGHT_FIRE);
			}
			ELEMENT_PROJECTILES.put(shot, new ElementShot(element, shooter.getUUID()));
		}
	}

	/** What these ranged nodes do to a blow on {@code target} (from {@link TreePerks#dealt}). */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (amount <= 0.0F || !(source.getEntity() instanceof ServerPlayer shooter) || target == shooter
			|| !(target.level() instanceof ServerLevel level)) {
			return amount;
		}
		Entity direct = source.getDirectEntity();
		if (!(direct instanceof Projectile shot)) {
			return amount;
		}
		long now = level.getGameTime();
		// E3: Deadeye doubled hit
		boolean deadeye = DEADEYE_SHOTS.remove(shot) != null
			|| isRangedShot(shot, shooter) && consumeDeadeyeForShot(shooter, now);
		if (deadeye) {
			amount *= DEADEYE_MULT;
			DEADEYE_STRUCK.put(target, new DeadeyeHit(shooter.getUUID(), now));
			level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 16, 0.3, 0.4, 0.3, 0.25);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 1.25F);
		}
		// E4: Breach Roll 8 s armour pierce
		if (piercing(shooter, now) && isRangedShot(shot, shooter)) {
			amount *= 1.0F + Math.min(PIERCE_BONUS_CAP, target.getArmorValue() * PIERCE_BONUS_PER_ARMOUR);
		}
		// a Marksman in the officer's armour shoots harder for each piece
		if (isRangedShot(shot, shooter)) {
			amount *= OfficerArmour.rangedBonus(shooter);
		}
		return amount;
	}

	private static void onAfterDamage(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
		if (blocked || taken <= 0.0F || !(source.getEntity() instanceof ServerPlayer shooter) || victim == shooter
			|| !(victim.level() instanceof ServerLevel level) || !(source.getDirectEntity() instanceof Projectile shot)) {
			return;
		}
		long now = level.getGameTime();
		if (shot instanceof AbstractArrow arrow && ArcherSkills.bowShot(arrow)) {
			addCadence(level, shooter);
		}
		if (piercing(shooter, now) && isRangedShot(shot, shooter) && victim.isAlive()) {
			applyPierce(level, victim);
		}
		ElementShot el = ELEMENT_PROJECTILES.remove(shot);
		if (el != null) {
			triggerElement(level, shooter, el.skill, victim.getBoundingBox().getCenter(), victim);
		}
	}

	private static void onAfterDeath(LivingEntity dead, DamageSource source) {
		if (!(dead.level() instanceof ServerLevel level) || !(source.getEntity() instanceof ServerPlayer shooter) || dead == shooter) {
			return;
		}
		long now = level.getGameTime();
		// E1: a killing bow/crossbow shot still grants Cadence
		if (source.getDirectEntity() instanceof AbstractArrow arrow && ArcherSkills.bowShot(arrow)) {
			addCadence(level, shooter);
		}
		// E7: a killing Frost/Searing shot still bursts
		if (source.getDirectEntity() instanceof Projectile shot) {
			ElementShot el = ELEMENT_PROJECTILES.remove(shot);
			if (el != null) {
				triggerElement(level, shooter, el.skill, dead.getBoundingBox().getCenter(), dead);
			}
		}
		// E3: Deadeye kill refunds cooldown
		DeadeyeHit hit = DEADEYE_STRUCK.remove(dead);
		if (hit != null && hit.by.equals(shooter.getUUID()) && now - hit.tick <= DEADEYE_KILL_WINDOW) {
			if (FabricLoader.getInstance().isModLoaded("spell_engine")) {
				Hooks.resetCooldown(shooter, spellId(DEADEYE));
			}
			Fx.ring(level, shooter.position().add(0.0, 0.15, 0.0), 1.3F, COLOUR_GOLD);
			level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.9F, 1.5F);
			shooter.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranged.deadeye_refund"));
		}
	}

	private static void triggerElement(ServerLevel level, ServerPlayer shooter, String skill, Vec3 at, @Nullable LivingEntity direct) {
		if (FROST_SHOT.equals(skill)) {
			frostImpact(level, shooter, at, direct);
		} else if (SEARING_SHOT.equals(skill)) {
			searingImpact(level, shooter, at, direct);
		}
	}

	// ---- tick ---------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		// E1: Cadence bow draw acceleration (crossbows use CrossbowChargeMixin so they don't double-dip)
		if (!CADENCES.isEmpty()) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Cadence c = CADENCES.get(player.getUUID());
				if (c == null) {
					continue;
				}
				long now = player.level().getGameTime();
				if (c.until <= now || !has(player, CADENCE)) {
					CADENCES.remove(player.getUUID());
					continue;
				}
				ItemStack held = player.getUseItem();
				if (player.isUsingItem() && held.getItem() instanceof ProjectileWeaponItem && !(held.getItem() instanceof CrossbowItem)) {
					c.carry += c.stacks * CADENCE_PER_STACK;
					HunterDrawAccessor draw = (HunterDrawAccessor) player;
					while (c.carry >= 1.0F && draw.jaymoskingdoms$left() > 1) {
						draw.jaymoskingdoms$left(draw.jaymoskingdoms$left() - 1);
						c.carry -= 1.0F;
					}
				} else {
					c.carry = 0.0F;
				}
			}
		}

		// E4: Breach Roll forward roll movement
		if (!ROLLS.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Roll>> it = ROLLS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Roll> e = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				Roll roll = e.getValue();
				if (player == null || !player.isAlive() || roll.tick >= ROLL_SPEED.length) {
					it.remove();
					continue;
				}
				double spd = ROLL_SPEED[roll.tick++];
				Vec3 cur = player.getDeltaMovement();
				player.setDeltaMovement(roll.dir.x * spd, cur.y, roll.dir.z * spd);
				player.syncVelocity = true;
				if (roll.tick % 3 == 0) {
					player.level().sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY(0.1), player.getZ(), 2, 0.15, 0.05, 0.15, 0.01);
				}
			}
		}

		// E7: in-flight Frost/Searing shots trail particles and burst if they land in a block
		if (!ELEMENT_PROJECTILES.isEmpty()) {
			for (Iterator<Map.Entry<Projectile, ElementShot>> it = ELEMENT_PROJECTILES.entrySet().iterator(); it.hasNext();) {
				Map.Entry<Projectile, ElementShot> e = it.next();
				Projectile shot = e.getKey();
				ElementShot el = e.getValue();
				if (shot.isRemoved() || !(shot.level() instanceof ServerLevel level)) {
					it.remove();
					continue;
				}
				Vec3 pos = shot.position();
				if (shot.tickCount % 2 == 0) {
					level.sendParticles(FROST_SHOT.equals(el.skill) ? ParticleTypes.SNOWFLAKE : ParticleTypes.FLAME,
						pos.x, pos.y, pos.z, 2, 0.05, 0.05, 0.05, 0.01);
				}
				boolean landed = el.last != null && shot.tickCount > 2 && pos.distanceToSqr(el.last) < 1.0E-4;
				el.last = pos;
				if (landed) {
					ServerPlayer by = server.getPlayerList().getPlayer(el.by);
					if (by != null && by.level() == level) {
						triggerElement(level, by, el.skill, pos, null);
					}
					it.remove();
				}
			}
		}

		// expire armour-pierce debuffs on targets
		if (!PIERCED.isEmpty() && server.getTickCount() % 10 == 0) {
			for (Iterator<Map.Entry<LivingEntity, Long>> it = PIERCED.entrySet().iterator(); it.hasNext();) {
				Map.Entry<LivingEntity, Long> e = it.next();
				LivingEntity foe = e.getKey();
				if (foe == null || !foe.isAlive() || foe.level().getGameTime() >= e.getValue()) {
					if (foe != null) {
						AttributeInstance armour = foe.getAttribute(Attributes.ARMOR);
						if (armour != null) {
							armour.removeModifier(PIERCE_MOD_ID);
						}
					}
					it.remove();
				}
			}
		}

		// periodic cleanup of expired readied windows
		if (server.getTickCount() % 40 == 0) {
			long now = server.overworld().getGameTime();
			DEADEYE_READY.values().removeIf(until -> until < now);
			ELEMENT_READY.values().removeIf(r -> r.until < now);
			PIERCE_UNTIL.values().removeIf(until -> until < now);
		}
	}

	private static ItemStack findInPack(Player player, java.util.function.Predicate<ItemStack> what) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack s = player.getItemInHand(hand);
			if (what.test(s)) {
				return s;
			}
		}
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (what.test(s)) {
				return s;
			}
		}
		return ItemStack.EMPTY;
	}

	/** Isolated so Spell Engine classes load only when Spell Engine is present. */
	private static final class Hooks {
		static void init() {
			net.spell_engine.internals.container.SpellContainerSource.addSource(new net.spell_engine.internals.container.SpellContainerSource.Entry(SOURCE,
				(player, name) -> {
					List<String> spells = spells(player);
					return spells.isEmpty() ? List.of() : List.of(new net.spell_engine.internals.container.SpellContainerSource.SourcedContainer(name, null,
						new net.spell_engine.api.spell.container.SpellContainer(net.spell_engine.api.spell.container.SpellContainer.ContentType.NONE, "", "", "", 0,
							spells, 0)));
				}, RangedArts::spells), net.spell_engine.internals.container.SpellContainerSource.MAIN_HAND.name());
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(HANDLER, (level, spell, caster, targets, context, position) -> {
				String skill = skillOf(spell.unwrapKey().map(key -> key.identifier()).orElse(null));
				return skill != null && caster instanceof ServerPlayer player && cast(player, skill);
			});
		}

		static void resetCooldown(ServerPlayer player, Identifier id) {
			if (player instanceof net.spell_engine.internals.casting.SpellCaster.Player caster) {
				caster.getCooldownManager().reset(id);
			}
		}
	}
}
