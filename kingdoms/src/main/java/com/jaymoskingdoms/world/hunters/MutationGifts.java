package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.world.hunters.Mutagens.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What each mutation ({@link Mutagens}) does, step by step (index = step, 1 to 3; the numbers are the tuning at the top).
 * <ul>
 * <li><b>Beast</b> (forest): 1 more damage, and meat feeds more; 2 a speed burst on each hit, and faster at night; 3 more of
 * each, and at night a hit marks its foe (glowing).</li>
 * <li><b>Water</b> (sea): 1 breath and swim speed; 2 more of both, regeneration while in water, heavy knockback; 3 more of all.
 * Fire hurts more from the first step, and more each step.</li>
 * <li><b>Hollow</b> (cold): 1 night sight (the grey sight of {@link Darkvision}), less damage taken; 2 knockback resistance, slower
 * hunger, and a wall climb; 3 more of each. Weak in the sun (less damage and speed) at every step. The wall climb is
 * {@link #CLIMB_SHARE} of a ladder's 0.2 a tick: about 0.09 and 0.12, where the symbiote's Wall Crawl bounds up at about 0.2 on
 * average (Jaymo's Powers' {@code WebSymbioteClient} BOUND_* numbers) and a webbed-fist cling climbs at 0.09 (WebParkour).</li>
 * <li><b>Necrotic</b> (decay): 1 raw meat heals, no hunger effect, counted undead: smite bites them and undead mobs let them be
 * unless provoked; weak in the sun; 2 poison and wither can't take hold, an attacker is poisoned, and healing and harm potions
 * are turned about (as for the dead); 3 a hit withers its foe, and the wake from being left for dead is much longer
 * (Powers' {@code Mortality.LONGER_BLACK}, with the vignette: the sure wakes and the final death are decided as ever).</li>
 * <li><b>Infernal</b> (heat): 1 less burn, attackers set alight; 2 more of both, and logs charred by hand (sneak and use one);
 * 3 immune to fire and lava, and every hit burns its foe. Weak in water and rain at every step.</li>
 * <li><b>Spirit</b> (Nether): 1 less harm from phantoms and vexes, half fall damage; magic hurts more; 2 slow falling, and a chance
 * to slip a blow and go unseen a moment; 3 slips more, and its strike echoes a second time (no spirits sent out: a free
 * projectile); magic hurts more still.</li>
 * </ul>
 * Attribute shares are put on and taken off each second ({@link #refresh}); hits, blows taken, food and potions are the events
 * and mixins ({@code MutationEntityMixin}, {@code MutationEatMixin}, {@code MutationExhaustionMixin}) calling here.
 */
public final class MutationGifts {
	// ---- tuning (index = step) ----
	static final double[] BEAST_DAMAGE = {0, 0.08, 0.16, 0.24}, BEAST_NIGHT_SPEED = {0, 0, 0.08, 0.15};
	static final int[] BEAST_BURST_TICKS = {0, 0, 50, 80};
	static final int BEAST_MARK_TICKS = 160;
	static final float[] BEAST_MEAT = {0, 0.35F, 0.6F, 1.0F};
	static final double[] WATER_BREATH = {0, 4, 8, 12}, WATER_SWIM = {0, 0.3, 0.6, 0.9}, WATER_KNOCK = {0, 0, 0.6, 1.4};
	static final float[] WATER_FIRE = {1, 1.25F, 1.5F, 1.8F};
	static final float[] HOLLOW_TAKEN = {0, 0.10F, 0.15F, 0.22F}, HOLLOW_HUNGER = {1, 1, 0.75F, 0.5F};
	static final double[] HOLLOW_KNOCKBACK = {0, 0, 0.4, 0.8}, CLIMB_SHARE = {0, 0, 0.45, 0.6};
	/** The share off damage and speed in the sun (hollow and necrotic) and in water and rain (infernal). */
	static final double[] SUN_WEAK = {0, 0.08, 0.12, 0.16}, WET_WEAK = {0, 0.10, 0.15, 0.20};
	static final float[] NECRO_RAW_HEAL = {0, 3, 4, 6};
	static final int[] NECRO_POISON_TICKS = {0, 0, 80, 140}, NECRO_BLACK = {0, 0, 160, 400};
	static final int NECRO_WITHER_TICKS = 60;
	/** Damage a Smite level adds against the undead in vanilla; the same for a necrotic body. */
	static final float SMITE_PER_LEVEL = 2.5F;
	/** A recently hurt undead mob remembers who for this long (ticks): provoked, it still goes for a necrotic body. */
	static final int PROVOKED_TICKS = 400;
	static final float[] INFERNAL_FIRE = {0, 0.25F, 0.5F, 1.0F};
	static final double[] INFERNAL_BURN = {0, 0.35, 0.55, 0.8};
	static final int[] INFERNAL_ALIGHT = {0, 2, 4, 5};
	static final int INFERNAL_HIT_SECONDS = 4, CHAR_COOLDOWN = 10;
	static final float[] GHOSTLY = {0, 0.3F, 0.4F, 0.5F}, SPIRIT_MAGIC = {1, 1.2F, 1.35F, 1.5F}, SPIRIT_SLIP = {0, 0, 0.10F, 0.18F};
	static final int SLIP_UNSEEN_TICKS = 30, SLIP_LOSE_RANGE = 16;
	static final float ECHO_SHARE = 0.5F;
	static final int ECHO_DELAY = 10;

	/** Every attribute these put a share on, and the ids' stem. */
	private static final List<Holder<Attribute>> TRACKED = List.of(Attributes.ATTACK_DAMAGE, Attributes.MOVEMENT_SPEED, Attributes.KNOCKBACK_RESISTANCE,
		Attributes.ATTACK_KNOCKBACK, Attributes.OXYGEN_BONUS, Attributes.WATER_MOVEMENT_EFFICIENCY, Attributes.FALL_DAMAGE_MULTIPLIER, Attributes.BURNING_TIME);

	/** A second blow waiting its time: the foe, who struck, when, and how hard. */
	private record Echo(UUID target, UUID by, long due, float damage) {
	}

	private static final List<Echo> ECHOES = new ArrayList<>();
	private static boolean echoing;

	private MutationGifts() {
	}

	static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> allow(entity, source));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> after(entity, source, taken, blocked));
		// sneaking with a log in hand, an infernal body chars it
		UseItemCallback.EVENT.register((player, level, hand) -> chars(player, level, hand));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> chars(player, level, hand));
	}

	// ---- the attributes and the hidden effects, each second ---------------------------------------------------------------------------

	/** Puts what {@code e}'s mutation gives and takes by the place and the hour on it, or takes it all off if it has none. */
	static void refresh(LivingEntity e) {
		Kind kind = Mutagens.kind(e);
		int s = Mutagens.step(e);
		double damage = 0, speed = 0, knock = 0, attackKnock = 0, breath = 0, swim = 0, fall = 0, burn = 0;
		if (kind != null && s > 0) {
			boolean night = night(e), sun = sun(e), wet = e.isInWaterOrRain();
			switch (kind) {
				case BEAST -> {
					damage += BEAST_DAMAGE[s];
					speed += night ? BEAST_NIGHT_SPEED[s] : 0;
				}
				case WATER -> {
					breath = WATER_BREATH[s];
					swim = WATER_SWIM[s];
					attackKnock = WATER_KNOCK[s];
					if (s >= 2 && e.isInWater()) {
						hidden(e, MobEffects.REGENERATION, s - 2);
					}
				}
				case HOLLOW -> {
					knock = HOLLOW_KNOCKBACK[s];
					if (sun) {
						damage -= SUN_WEAK[s];
						speed -= SUN_WEAK[s];
					}
				}
				case NECROTIC -> {
					if (sun) {
						damage -= SUN_WEAK[s];
						speed -= SUN_WEAK[s];
					}
				}
				case INFERNAL -> {
					burn = -INFERNAL_BURN[s];
					if (wet) {
						damage -= WET_WEAK[s];
						speed -= WET_WEAK[s];
					}
					if (s >= 3) {
						hidden(e, MobEffects.FIRE_RESISTANCE, 0);
					}
				}
				case SPIRIT -> {
					fall = -0.5;
					if (s >= 2) {
						hidden(e, MobEffects.SLOW_FALLING, 0);
					}
				}
			}
		}
		put(e, Attributes.ATTACK_DAMAGE, damage, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		put(e, Attributes.MOVEMENT_SPEED, speed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		put(e, Attributes.KNOCKBACK_RESISTANCE, knock, AttributeModifier.Operation.ADD_VALUE);
		put(e, Attributes.ATTACK_KNOCKBACK, attackKnock, AttributeModifier.Operation.ADD_VALUE);
		put(e, Attributes.OXYGEN_BONUS, breath, AttributeModifier.Operation.ADD_VALUE);
		put(e, Attributes.WATER_MOVEMENT_EFFICIENCY, swim, AttributeModifier.Operation.ADD_VALUE);
		put(e, Attributes.FALL_DAMAGE_MULTIPLIER, fall, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		put(e, Attributes.BURNING_TIME, burn, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		if (kind == Mutagens.Kind.WATER && s >= 2 && e.isInWater() && e.level() instanceof ServerLevel level && level.getRandom().nextInt(3) == 0) {
			level.sendParticles(Fx.mote(kind.color, 0.5F), e.getX(), e.getY(0.5), e.getZ(), 2, 0.3, 0.4, 0.3, 0.01);
		}
	}

	private static void put(LivingEntity e, Holder<Attribute> attribute, double amount, AttributeModifier.Operation op) {
		AttributeInstance instance = e.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		var id = JaymosKingdoms.id("mutagen_" + attribute.unwrapKey().map(k -> k.identifier().getPath()).orElse("x").replace('.', '_'));
		if (amount == 0.0) {
			instance.removeModifier(id);
		} else {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
		}
	}

	/** A hidden effect (no icon, no swirls), lasting a few seconds so it is renewed each second. */
	private static void hidden(LivingEntity e, Holder<net.minecraft.world.effect.MobEffect> effect, int amp) {
		hidden(e, effect, amp, 60);
	}

	private static void hidden(LivingEntity e, Holder<net.minecraft.world.effect.MobEffect> effect, int amp, int ticks) {
		MobEffectInstance now = e.getEffect(effect);
		if (now == null || now.getAmplifier() < amp || now.getDuration() < ticks - 30 && now.getAmplifier() == amp) {
			e.addEffect(new MobEffectInstance(effect, ticks, amp, true, false, false));
		}
	}

	private static boolean night(Entity e) {
		return e.level().isDarkOutside();
	}

	private static boolean sun(Entity e) {
		Level level = e.level();
		BlockPos pos = e.blockPosition().above();
		return level.isBrightOutside() && level.canSeeSky(pos) && !level.isRainingAt(pos);
	}

	// ---- blows taken ----------------------------------------------------------------------------------------------------------------

	/** The blow {@code amount} that {@code self} takes (from the hurt mixin): by what it is, and by what it meets. */
	public static float taken(LivingEntity self, DamageSource source, float amount) {
		Kind kind = Mutagens.kind(self);
		int s = Mutagens.step(self);
		if (kind == null || s == 0 || amount <= 0.0F) {
			return amount;
		}
		switch (kind) {
			case WATER -> {
				if (source.is(DamageTypeTags.IS_FIRE)) {
					amount *= WATER_FIRE[s];
				}
			}
			case HOLLOW -> amount *= 1.0F - HOLLOW_TAKEN[s];
			case NECROTIC -> amount += smite(self, source);
			case INFERNAL -> {
				if (source.is(DamageTypeTags.IS_FIRE)) {
					amount *= 1.0F - INFERNAL_FIRE[s];
				}
			}
			case SPIRIT -> {
				if (source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC)) {
					amount *= SPIRIT_MAGIC[s];
				}
				Entity by = source.getEntity();
				if (by != null && (by.getType() == EntityTypes.PHANTOM || by.getType() == EntityTypes.VEX)) {
					amount *= 1.0F - GHOSTLY[s];
				}
			}
			default -> {
			}
		}
		return amount;
	}

	/** A necrotic body is counted among the undead: the Smite on a weapon in its attacker's hand bites. */
	private static float smite(LivingEntity self, DamageSource source) {
		if (!(source.getEntity() instanceof LivingEntity by) || !(self.level() instanceof ServerLevel level)) {
			return 0.0F;
		}
		Holder<Enchantment> smite = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SMITE);
		return SMITE_PER_LEVEL * EnchantmentHelper.getItemEnchantmentLevel(smite, by.getMainHandItem());
	}

	/** Whether the blow goes through at all: fire and lava can't touch the deepest infernal, wither can't touch a necrotic, a spirit may slip one. */
	private static boolean allow(LivingEntity e, DamageSource source) {
		Kind kind = Mutagens.kind(e);
		int s = Mutagens.step(e);
		if (kind == null || s == 0 || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return true;
		}
		if (kind == Kind.INFERNAL && s >= 3 && source.is(DamageTypeTags.IS_FIRE)) {
			e.clearFire();
			return false;
		}
		if (kind == Kind.NECROTIC && s >= 2 && source.is(DamageTypes.WITHER)) {
			return false;
		}
		if (kind == Kind.SPIRIT && SPIRIT_SLIP[s] > 0.0F && source.getEntity() instanceof LivingEntity by && by != e && e.level() instanceof ServerLevel level
			&& level.getRandom().nextFloat() < SPIRIT_SLIP[s]) {
			slip(level, e);
			return false;
		}
		return true;
	}

	/** A spirit slips a blow: a step aside, unseen a moment, and whatever was after it loses it. */
	private static void slip(ServerLevel level, LivingEntity e) {
		level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ALLAY_ITEM_TAKEN, SoundSource.PLAYERS, 0.8F, 0.6F);
		level.sendParticles(Fx.wisp(Kind.SPIRIT.color, 0.9F), e.getX(), e.getY(0.5), e.getZ(), 12, 0.3, 0.6, 0.3, 0.04);
		e.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, SLIP_UNSEEN_TICKS, 0, true, false, false));
		for (Mob mob : level.getEntitiesOfClass(Mob.class, e.getBoundingBox().inflate(SLIP_LOSE_RANGE), m -> m.getTarget() == e)) {
			mob.setTarget(null);
		}
	}

	/** After a blow that landed: what it does to whoever struck it, and what the striker's own body adds. */
	private static void after(LivingEntity victim, DamageSource source, float taken, boolean blocked) {
		if (blocked || taken <= 0.0F || !(victim.level() instanceof ServerLevel level) || !(source.getEntity() instanceof LivingEntity striker) || striker == victim
			|| source.getDirectEntity() != striker) {
			return;
		}
		Kind vk = Mutagens.kind(victim);
		int vs = Mutagens.step(victim);
		if (vk == Kind.NECROTIC && vs >= 2 && NECRO_POISON_TICKS[vs] > 0) {
			striker.addEffect(new MobEffectInstance(MobEffects.POISON, NECRO_POISON_TICKS[vs], 0), victim);
			level.sendParticles(Fx.miasma(vk.color, 0.7F), victim.getX(), victim.getY(0.6), victim.getZ(), 5, 0.3, 0.4, 0.3, 0.01);
		}
		if (vk == Kind.INFERNAL && vs >= 1 && !striker.fireImmune()) {
			striker.igniteForSeconds(INFERNAL_ALIGHT[vs]);
			level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.5F, 1.4F);
			level.sendParticles(Fx.mote(vk.color, 0.6F), victim.getX(), victim.getY(0.6), victim.getZ(), 5, 0.3, 0.4, 0.3, 0.03);
		}
		Kind sk = Mutagens.kind(striker);
		int ss = Mutagens.step(striker);
		if (sk == null || ss == 0) {
			return;
		}
		switch (sk) {
			case BEAST -> {
				if (BEAST_BURST_TICKS[ss] > 0) {
					hidden(striker, MobEffects.SPEED, ss - 2, BEAST_BURST_TICKS[ss]);
					level.sendParticles(Fx.mote(sk.color, 0.6F), striker.getX(), striker.getY(0.3), striker.getZ(), 4, 0.3, 0.2, 0.3, 0.05);
				}
				if (ss >= 3 && night(striker)) {
					victim.addEffect(new MobEffectInstance(MobEffects.GLOWING, BEAST_MARK_TICKS, 0, true, false, false), striker);
					level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.FOX_BITE, SoundSource.PLAYERS, 0.5F, 1.3F);
				}
			}
			case NECROTIC -> {
				if (ss >= 3) {
					victim.addEffect(new MobEffectInstance(MobEffects.WITHER, NECRO_WITHER_TICKS, 0), striker);
					level.sendParticles(Fx.miasma(sk.color, 0.7F), victim.getX(), victim.getY(0.6), victim.getZ(), 5, 0.3, 0.4, 0.3, 0.01);
				}
			}
			case INFERNAL -> {
				if (ss >= 3 && !victim.fireImmune()) {
					victim.igniteForSeconds(INFERNAL_HIT_SECONDS);
				}
			}
			case SPIRIT -> {
				if (ss >= 3 && !echoing) {
					ECHOES.add(new Echo(victim.getUUID(), striker.getUUID(), level.getGameTime() + ECHO_DELAY, taken * ECHO_SHARE));
				}
			}
			default -> {
			}
		}
	}

	/** Each tick: the second blows come due. */
	static void tick(MinecraftServer server) {
		if (ECHOES.isEmpty()) {
			return;
		}
		for (Echo echo : List.copyOf(ECHOES)) {
			ServerLevel level = server.overworld();
			Entity target = null, by = null;
			for (ServerLevel l : server.getAllLevels()) {
				target = l.getEntity(echo.target());
				if (target != null) {
					level = l;
					by = l.getEntity(echo.by());
					break;
				}
			}
			if (target == null || level.getGameTime() < echo.due()) {
				if (target == null && level.getGameTime() > echo.due() + 200) {
					ECHOES.remove(echo);
				}
				continue;
			}
			ECHOES.remove(echo);
			if (!(target instanceof LivingEntity foe) || !foe.isAlive() || !(by instanceof LivingEntity striker) || !striker.isAlive()) {
				continue;
			}
			DamageSource hit = striker instanceof Player p ? level.damageSources().playerAttack(p) : level.damageSources().mobAttack(striker);
			echoing = true;
			try {
				foe.damageCooldownTime = 0;
				foe.hurtServer(level, hit, echo.damage());
			} finally {
				echoing = false;
			}
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.9F, 1.5F);
			level.sendParticles(Fx.rune(Kind.SPIRIT.color, 0.8F), foe.getX(), foe.getY(0.6), foe.getZ(), 6, 0.3, 0.4, 0.3, 0.05);
		}
	}

	// ---- food, hunger, effects, climbing, the grey sight -------------------------------------------------------------------------

	/** {@code player} is about to finish eating {@code stack}: a beast's meat feeds more, a necrotic body's raw meat heals. */
	public static void ate(ServerPlayer player, ItemStack stack) {
		Kind kind = Mutagens.kind(player);
		int s = Mutagens.step(player);
		FoodProperties food = stack.get(DataComponents.FOOD);
		if (kind == null || s == 0 || food == null) {
			return;
		}
		if (kind == Kind.BEAST && stack.is(ItemTags.MEAT)) {
			int more = Math.round(food.nutrition() * BEAST_MEAT[s]);
			player.getFoodData().eat(more, food.saturation() * BEAST_MEAT[s]);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FOX_SNIFF, SoundSource.PLAYERS, 0.5F, 0.9F);
		} else if (kind == Kind.NECROTIC && isRaw(stack)) {
			player.heal(NECRO_RAW_HEAL[s]);
			if (player.level() instanceof ServerLevel level) {
				level.sendParticles(Fx.miasma(kind.color, 0.7F), player.getX(), player.getY(1.0), player.getZ(), 6, 0.3, 0.4, 0.3, 0.01);
			}
		}
	}

	private static boolean isRaw(ItemStack stack) {
		return stack.is(Items.BEEF) || stack.is(Items.PORKCHOP) || stack.is(Items.MUTTON) || stack.is(Items.CHICKEN) || stack.is(Items.RABBIT)
			|| stack.is(Items.COD) || stack.is(Items.SALMON) || stack.is(Items.ROTTEN_FLESH);
	}

	/** How much of the food they burn {@code player} does: a hollow body is slow to hunger. */
	public static float exhaustion(Player player) {
		return Mutagens.kind(player) == Kind.HOLLOW ? HOLLOW_HUNGER[Mutagens.step(player)] : 1.0F;
	}

	/** Whether {@code effect} can't take hold on {@code e}: a necrotic body has no hunger, and no poison or wither once deeper. */
	public static boolean immune(LivingEntity e, MobEffectInstance effect) {
		if (Mutagens.kind(e) != Kind.NECROTIC) {
			return false;
		}
		int s = Mutagens.step(e);
		return s >= 1 && effect.getEffect().equals(MobEffects.HUNGER) || s >= 2 && (effect.getEffect().equals(MobEffects.POISON) || effect.getEffect().equals(MobEffects.WITHER));
	}

	/** Whether healing hurts {@code e} and harm heals it, as for the dead: a necrotic body from the second step. */
	public static boolean inverted(LivingEntity e) {
		return Mutagens.is(e, Kind.NECROTIC, 2);
	}

	/**
	 * Whether the undead mob {@code mob} lets {@code target} be: a necrotic body is counted among the dead, so zombies, skeletons
	 * and the other undead (the type tag, and our dead kind) don't hunt it, unless it hurt them lately.
	 */
	public static boolean ignores(Mob mob, LivingEntity target) {
		if (!Mutagens.is(target, Kind.NECROTIC, 1)) {
			return false;
		}
		if (!mob.is(EntityTypeTags.UNDEAD) && !MonsterKinds.is(mob, MonsterKinds.DEAD)) {
			return false;
		}
		return !(mob.getLastHurtByMob() == target && mob.tickCount - mob.getLastHurtByMobTimestamp() < PROVOKED_TICKS);
	}

	/** Whether a hollow body in {@code player}'s place holds on to the wall it presses into (from the second step), as a ladder. */
	public static boolean climbs(Player player) {
		return Mutagens.is(player, Kind.HOLLOW, 2) && !player.isSpectator() && !player.isInWater() && !player.isFallFlying();
	}

	/** A hollow body's climb up a wall is this share of a ladder's speed (1 if it isn't climbing a wall). */
	public static double climbShare(Player player) {
		return Mutagens.is(player, Kind.HOLLOW, 2) && !player.getInBlockState().is(net.minecraft.tags.BlockTags.CLIMBABLE) ? CLIMB_SHARE[Mutagens.step(player)] : 1.0;
	}

	/** {@code {extra ticks, vignette}} of black before {@code player} wakes from being left for dead: the deep necrotic's (Powers' {@code LONGER_BLACK}). */
	static int @Nullable [] longerBlack(ServerPlayer player) {
		int s = Mutagens.step(player);
		return Mutagens.kind(player) == Kind.NECROTIC && NECRO_BLACK[s] > 0 ? new int[] {NECRO_BLACK[s], 0x14301A} : null;
	}

	// ---- charring wood by hand ----------------------------------------------------------------------------------------------------

	/** Sneaking, an infernal body (second step) with a log in hand chars it to charcoal: one log a use, a moment between. */
	private static InteractionResult chars(Player player, Level level, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!Mutagens.is(player, Kind.INFERNAL, 2) || !player.isShiftKeyDown() || player.isSpectator() || !stack.is(ItemTags.LOGS_THAT_BURN)
			|| player.getCooldowns().isOnCooldown(stack)) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
			player.getCooldowns().addCooldown(stack, CHAR_COOLDOWN);
			stack.shrink(1);
			ItemStack coal = new ItemStack(Items.CHARCOAL);
			if (!sp.getInventory().add(coal)) {
				sp.drop(coal, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			Vec3 at = player.position().add(player.getLookAngle().scale(0.8)).add(0.0, 1.0, 0.0);
			server.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.6F, 0.8F);
			server.sendParticles(Fx.mote(Kind.INFERNAL.color, 0.6F), at.x, at.y, at.z, 6, 0.15, 0.15, 0.15, 0.03);
			server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, at.x, at.y, at.z, 4, 0.1, 0.1, 0.1, 0.01);
		}
		return InteractionResult.SUCCESS;
	}
}
