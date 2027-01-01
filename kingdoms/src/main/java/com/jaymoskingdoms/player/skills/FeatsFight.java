package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Counterspell;
import com.jaymoskingdoms.player.skills.Feats.Feat;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.fight.combat.Opportunity;
import com.jaymoskingdoms.fight.tactics.Blows;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The feats that change a fight (see {@link Feats}):
 * <ul>
 * <li><b>Sentinel</b>: free blows come twice as often ({@link #SENTINEL_GAP} ticks, {@link Opportunity}) and stop whoever they land on, even
 * one breaking off.</li>
 * <li><b>Shield Master</b>: the shove ({@link Shoves}) comes round in {@link #SHIELD_SHOVE_GAP} ticks, wins {@link #SHIELD_SHOVE_ODDS} more
 * often and throws {@link #SHIELD_PUSH}x as hard; a raised shield takes the blast down to {@link #SHIELD_BLAST_LEFT}.</li>
 * <li><b>Mage Slayer</b>: a caster whose spell is in its window ({@link Counterspell}) is struck down by a Slayer within
 * {@link #SLAYER_REACH} blocks (the blow, and the spell is snuffed); blows on a casting mob land {@link #SLAYER_CASTING}x; spell
 * damage on them lands at {@link #SLAYER_MAGIC_LEFT}.</li>
 * <li><b>Mounted Fighter</b>: blows from the saddle land {@link #MOUNTED_BLOW}x, the mount takes {@link #MOUNTED_LEFT} of what would hurt
 * it, and a horse trusts the rider {@link #MOUNTED_TRUST}x sooner ({@link ClassPerks#trust}).</li>
 * <li><b>Charger</b>: a blow after {@link #CHARGE_TICKS} ticks of running flat out lands {@link #CHARGE_BONUS} harder and throws the foe back,
 * once every {@link #CHARGE_GAP} ticks.</li>
 * <li><b>Crossbow Expert</b>: the crossbow loads in {@link #CROSSBOW_LOAD} of the time ({@code CrossbowChargeMixin}) and its bolts
 * hit {@link #CROSSBOW_BOLT}x.</li>
 * <li><b>Great Weapon Master</b>: a full-strength blow with a heavy weapon ({@link Blows#heavy}) lands {@link #GWM_BLOW}x, and felling a foe
 * with one gives {@link #GWM_HASTE_TICKS} ticks of haste, for the next swing.</li>
 * <li><b>Sharpshooter</b>: an arrow or bolt from a bow or crossbow hits {@link #SHARP_SHOT}x on a foe {@link #SHARP_RANGE} blocks off or more.</li>
 * <li><b>Polearm Master</b>: a polearm ({@link Opportunity#POLEARMS}) reaches {@link #POLE_ATTACK} blocks further, its free blow ({@link Opportunity}) is
 * {@link #POLE_REACH} blocks longer, and the free blow on a foe stepping in lands {@link #POLE_LINE}x.</li>
 * <li><b>Savage Attacker</b>: once every {@link #SAVAGE_GAP} ticks a blow is rolled twice, the better kept: up to {@link #SAVAGE_SPREAD} more.</li>
 * <li><b>Tavern Brawler</b>: bare fists and things that are no weapon (a tool, a bottle, a stick) hit {@link #TAVERN_BLOW} harder.</li>
 * <li><b>Defensive Duelist</b>: with a light blade or a one-handed sword in hand, a blow from a foe's own hand is turned aside to
 * {@link #DUEL_LEFT} of its strength, once every {@link #DUEL_GAP} ticks.</li>
 * <li><b>Dual Wielder</b>: a one-handed blade, axe or mace in each hand swings {@link #DUAL_SPEED} faster and turns {@link #DUAL_ARMOR} more armour.</li>
 * <li><b>Grappler</b>: a shove or trip ({@link Shoves}) also pins the foe for {@link #PIN_TICKS} ticks (slowed hard, and your blows on it land
 * {@link #PIN_BLOW}x); nets, grabs and holds are broken sooner ({@link FeatsBody#saves}).</li>
 * <li><b>Heavy Armor Master</b>: each piece of heavy armour takes {@link #HEAVY_FLAT} off a blow that armour stops (at most {@link #HEAVY_MOST} of it),
 * and weighs half as much ({@link FeatsBody#carry}).</li>
 * </ul>
 */
public final class FeatsFight {
	public static final int SENTINEL_GAP = 20;
	public static final int SHIELD_SHOVE_GAP = 12;
	public static final float SHIELD_SHOVE_ODDS = 0.25F, SHIELD_PUSH = 1.4F, SHIELD_BLAST_LEFT = 0.7F;
	static final double SLAYER_REACH = 5.0;
	public static final int SLAYER_GAP = 40;
	static final float SLAYER_BLOW = 4.0F, SLAYER_CASTING = 1.5F, SLAYER_MAGIC_LEFT = 0.8F;
	static final float MOUNTED_BLOW = 1.2F, MOUNTED_LEFT = 0.6F, MOUNTED_TRUST = 1.5F;
	static final int CHARGE_TICKS = 30, CHARGE_GAP = 80;
	static final float CHARGE_BONUS = 4.0F, CHARGE_PUSH = 0.9F;
	static final float CROSSBOW_LOAD = 0.6F, CROSSBOW_BOLT = 1.15F;
	/** Great Weapon Master: the full-strength heavy blow's strength, and the haste (ticks) a kill gives. */
	static final float GWM_BLOW = 1.2F;
	static final int GWM_HASTE_TICKS = 60;
	/** Sharpshooter: the range (blocks) from which a shot lands harder, and its strength. */
	static final double SHARP_RANGE = 18.0;
	static final float SHARP_SHOT = 1.25F;
	/** Polearm Master: blocks of reach the polearm gains in the hand and in the free blow, and the strength of the free blow on a foe stepping in. */
	static final double POLE_ATTACK = 0.75, POLE_REACH = 1.0;
	static final float POLE_LINE = 1.3F;
	/** Savage Attacker: the gap (ticks) between two double rolls, and how much more a roll can add. */
	static final int SAVAGE_GAP = 80;
	static final float SAVAGE_SPREAD = 0.6F;
	/** Tavern Brawler: damage added to an improvised blow. */
	static final float TAVERN_BLOW = 3.0F;
	/** Defensive Duelist: the share of a blow left when turned aside, and the ticks before the next. */
	static final float DUEL_LEFT = 0.5F;
	static final int DUEL_GAP = 30;
	/** Dual Wielder: the share more swing speed, and the armour. */
	static final double DUAL_SPEED = 0.2, DUAL_ARMOR = 1.0;
	/** Grappler: how long (ticks) a shoved foe is pinned, and the strength of blows on it. */
	static final int PIN_TICKS = 60;
	static final float PIN_BLOW = 1.2F;
	/** Heavy Armor Master: health points off a blow for each heavy piece worn, and the most share of a blow it can take. */
	static final float HEAVY_FLAT = 0.75F, HEAVY_MOST = 0.5F;

	/** The game time each Savage Attacker last rolled twice, and each Duelist last turned a blow; until when each foe is pinned (by id). */
	private static final Map<UUID, Long> SAVAGED = new HashMap<>(), PARRIED = new HashMap<>();
	private static final Map<Integer, Long> PINNED = new HashMap<>();
	/** Whether a polearm's free blow on a foe stepping in is under way. */
	private static boolean line;

	/** How long each Charger has run flat out, and when each last charged. */
	private static final Map<UUID, Integer> RUNNING = new HashMap<>();
	private static final Map<UUID, Long> CHARGED = new HashMap<>();

	private FeatsFight() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FeatsFight::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RUNNING.clear();
			CHARGED.clear();
			SAVAGED.clear();
			PARRIED.clear();
			PINNED.clear();
		});
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer p && source.getDirectEntity() == p && Feats.has(p, Feat.GREAT_WEAPON_MASTER) && Blows.heavy(p.getMainHandItem())) {
				p.addEffect(new MobEffectInstance(MobEffects.HASTE, GWM_HASTE_TICKS, 1, false, true, true));
			}
		});
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (server.getTickCount() % 5 == 0 && (Feats.has(player, Feat.POLEARM_MASTER) || Feats.has(player, Feat.DUAL_WIELDER))) {
				carry(player);
			}
			if (!Feats.has(player, Feat.CHARGER)) {
				continue;
			}
			if (player.isSprinting() && !player.isPassenger()) {
				RUNNING.merge(player.getUUID(), 1, Integer::sum);
			} else {
				RUNNING.remove(player.getUUID());
			}
		}
	}

	/** The feats that work through attributes, set (or taken off) for what {@code p} holds now: Polearm Master's reach, Dual Wielder's pace and guard. */
	static void carry(ServerPlayer p) {
		boolean pole = Feats.has(p, Feat.POLEARM_MASTER) && Opportunity.polearm(p.getMainHandItem());
		boolean dual = Feats.has(p, Feat.DUAL_WIELDER) && dual(p);
		Skills.modifier(p, Attributes.ENTITY_INTERACTION_RANGE, "feat_polearm", pole ? POLE_ATTACK : 0.0, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(p, Attributes.ATTACK_SPEED, "feat_dual", dual ? DUAL_SPEED : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		Skills.modifier(p, Attributes.ARMOR, "feat_dual", dual ? DUAL_ARMOR : 0.0, AttributeModifier.Operation.ADD_VALUE);
	}

	/** A weapon one hand can swing: a sword, axe, light blade or mace. */
	private static boolean blade(ItemStack stack) {
		return !stack.isEmpty() && (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ClassPerks.LIGHT_BLADES) || stack.is(Items.MACE)) && !Blows.twoHanded(stack);
	}

	/** Whether {@code p} has a one-handed weapon in each hand. */
	static boolean dual(Player p) {
		return blade(p.getMainHandItem()) && blade(p.getOffhandItem());
	}

	/** Whether {@code stack} is no weapon: a bare hand, a tool, a bottle, a stick. */
	private static boolean improvised(ItemStack stack) {
		return stack.isEmpty() || !(stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SPEARS) || stack.is(ClassPerks.LIGHT_BLADES)
			|| stack.is(ClassPerks.TWO_HANDED) || stack.is(ClassPerks.BLUDGEONS) || stack.is(Opportunity.POLEARMS) || stack.is(Items.MACE) || stack.is(Items.TRIDENT)
			|| stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem);
	}

	/** How much further (blocks) {@code striker}'s polearm reaches for a free blow (Polearm Master). */
	public static double poleReach(LivingEntity striker) {
		return striker instanceof ServerPlayer p && Feats.has(p, Feat.POLEARM_MASTER) ? POLE_REACH : 0.0;
	}

	/** A polearm's free blow on a foe stepping in is under way ({@link Opportunity}). */
	public static void holdTheLine(boolean on) {
		line = on;
	}

	/** A shove or trip by {@code player} landed on {@code foe}: a Grappler pins it. */
	public static void pin(ServerLevel level, ServerPlayer player, LivingEntity foe) {
		if (!Feats.has(player, Feat.GRAPPLER)) {
			return;
		}
		if (PINNED.size() > 256) {
			PINNED.clear();
		}
		PINNED.put(foe.getId(), level.getGameTime() + PIN_TICKS);
		foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, PIN_TICKS, 3, false, false, false), player);
	}

	/** Whether {@code who} (a Sentinel) lands a free blow twice as often. */
	public static boolean sentinel(LivingEntity who) {
		return who instanceof ServerPlayer p && Feats.has(p, Feat.SENTINEL);
	}

	public static boolean shieldMaster(ServerPlayer player) {
		return Feats.has(player, Feat.SHIELD_MASTER);
	}

	/** Mounted Fighter's trust bonus for a horse's gain. */
	static float trust(Player player, float delta) {
		return delta > 0.0F && Feats.has(player, Feat.MOUNTED_FIGHTER) ? delta * MOUNTED_TRUST : delta;
	}

	/** Crossbow Expert: how long a crossbow takes to load for {@code who}, given {@code ticks}. */
	public static int loading(LivingEntity who, int ticks) {
		return who instanceof ServerPlayer p && Feats.has(p, Feat.CROSSBOW_EXPERT) ? Math.max(1, Math.round(ticks * CROSSBOW_LOAD)) : ticks;
	}

	/** The Mage Slayer's blow at a cast in its window: a Slayer within reach strikes the caster down. True if one did. */
	public static boolean slay(ServerLevel level, net.minecraft.world.entity.PathfinderMob caster, ServerPlayer slayer) {
		if (!Feats.has(slayer, Feat.MAGE_SLAYER) || slayer.distanceToSqr(caster) > SLAYER_REACH * SLAYER_REACH || slayer.getMainHandItem().isEmpty()
			|| !slayer.hasLineOfSight(caster)) {
			return false;
		}
		slayer.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		caster.hurtServer(level, level.damageSources().playerAttack(slayer), SLAYER_BLOW);
		return true;
	}

	/** Whether {@code p} holds a blade fit for turning blows aside: a light blade, or a one-handed sword. */
	private static boolean duelling(Player p) {
		ItemStack hand = p.getMainHandItem();
		return hand.is(ClassPerks.LIGHT_BLADES) || hand.is(ItemTags.SWORDS) && !Blows.twoHanded(hand);
	}

	/** What the fighting feats do to a blow. */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (target instanceof ServerPlayer p) {
			if (source.getEntity() != null && !source.is(DamageTypeTags.BYPASSES_ARMOR) && Feats.has(p, Feat.HEAVY_ARMOR_MASTER)) {
				amount -= Math.min(amount * HEAVY_MOST, HEAVY_FLAT * FeatsBody.heavyPieces(p));
			}
			if (source.getEntity() instanceof LivingEntity && source.getDirectEntity() == source.getEntity() && !source.is(DamageTypeTags.BYPASSES_ARMOR)
				&& Feats.has(p, Feat.DEFENSIVE_DUELIST) && duelling(p)) {
				long now = p.level().getGameTime();
				if (now - PARRIED.getOrDefault(p.getUUID(), -1000L) >= DUEL_GAP) {
					PARRIED.put(p.getUUID(), now);
					amount *= DUEL_LEFT;
					p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.7F, 1.6F);
					((ServerLevel) p.level()).sendParticles(ParticleTypes.CRIT, p.getX(), p.getY(1.0), p.getZ(), 6, 0.3, 0.3, 0.3, 0.2);
				}
			}
			if (shieldMaster(p) && p.isBlocking() && source.is(DamageTypeTags.IS_EXPLOSION)) {
				amount *= SHIELD_BLAST_LEFT;
			}
			if (Feats.has(p, Feat.MAGE_SLAYER) && (source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC))) {
				amount *= SLAYER_MAGIC_LEFT;
			}
		}
		if (target.getControllingPassenger() instanceof ServerPlayer rider && Feats.has(rider, Feat.MOUNTED_FIGHTER)) {
			amount *= MOUNTED_LEFT;
		}
		if (!(source.getEntity() instanceof ServerPlayer sp) || sp == target) {
			return amount;
		}
		if (source.getDirectEntity() instanceof AbstractArrow arrow) {
			ItemStack weapon = arrow.getWeaponItem();
			if (weapon != null && weapon.getItem() instanceof CrossbowItem && Feats.has(sp, Feat.CROSSBOW_EXPERT)) {
				amount *= CROSSBOW_BOLT;
			}
			if (weapon != null && (weapon.getItem() instanceof BowItem || weapon.getItem() instanceof CrossbowItem) && Feats.has(sp, Feat.SHARPSHOOTER)
				&& sp.distanceToSqr(target) >= SHARP_RANGE * SHARP_RANGE) {
				amount *= SHARP_SHOT;
			}
			return amount;
		}
		if (source.getDirectEntity() != sp) {
			return amount;
		}
		long clock = sp.level().getGameTime();
		ItemStack hand = sp.getMainHandItem();
		if (Feats.has(sp, Feat.GREAT_WEAPON_MASTER) && Blows.heavy(hand) && CombatArts.fullStrength(sp, clock)) {
			amount *= GWM_BLOW;
		}
		if (line && Feats.has(sp, Feat.POLEARM_MASTER)) {
			amount *= POLE_LINE;
		}
		if (Feats.has(sp, Feat.SAVAGE_ATTACKER) && clock - SAVAGED.getOrDefault(sp.getUUID(), -1000L) >= SAVAGE_GAP) {
			SAVAGED.put(sp.getUUID(), clock);
			amount *= 1.0F + SAVAGE_SPREAD * Math.max(sp.getRandom().nextFloat(), sp.getRandom().nextFloat());
		}
		if (Feats.has(sp, Feat.TAVERN_BRAWLER) && improvised(hand)) {
			amount += TAVERN_BLOW;
		}
		if (PINNED.getOrDefault(target.getId(), 0L) > clock && Feats.has(sp, Feat.GRAPPLER)) {
			amount *= PIN_BLOW;
		}
		if (sp.isPassenger() && Feats.has(sp, Feat.MOUNTED_FIGHTER)) {
			amount *= MOUNTED_BLOW;
		}
		if (target instanceof Mob mob && Counterspell.casting(mob) && Feats.has(sp, Feat.MAGE_SLAYER)) {
			amount *= SLAYER_CASTING;
		}
		if (Feats.has(sp, Feat.CHARGER) && sp.level() instanceof ServerLevel level) {
			long now = level.getGameTime();
			if (RUNNING.getOrDefault(sp.getUUID(), 0) >= CHARGE_TICKS && now - CHARGED.getOrDefault(sp.getUUID(), -1000L) >= CHARGE_GAP) {
				CHARGED.put(sp.getUUID(), now);
				RUNNING.remove(sp.getUUID());
				amount += CHARGE_BONUS;
				Vec3 away = target.position().subtract(sp.position()).multiply(1.0, 0.0, 1.0);
				if (away.lengthSqr() > 1.0E-4) {
					away = away.normalize().scale(CHARGE_PUSH);
					target.setDeltaMovement(away.x, Math.max(target.getDeltaMovement().y, 0.2), away.z);
					target.syncVelocity = true;
				}
				level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 10, 0.3, 0.3, 0.3, 0.2);
				level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.7F);
			}
		}
		return amount;
	}
}
