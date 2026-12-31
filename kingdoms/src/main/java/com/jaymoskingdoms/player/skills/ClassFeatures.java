package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Arcana;
import com.jaymoskingdoms.Followers;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.stealth.Senses;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Fifth-edition class features on our class trees (Andy's Otherworld pick oo-classes; ideas only, our own names and code).
 * Each is a tree node on the class it suits; the classes that already have a feature (the Thief's sneak attack, the Brute's
 * reckless blows, the Cleric's turnings, the Paladin's smite and aura) are left as they are.
 *
 * <p><b>Warlord</b> (fighter and bard): Second Wind (under half health, a mend, once a rest), Action Surge (sneak and the class
 * key: a burst of quickness, once a rest), Indomitable (the first harmful effect to land is shaken off, once a rest),
 * Inspiring Word (sneak and the class key at an ally: their next blow carries a die of extra harm) and the battle song, a
 * choice of two (while the Warlord fights, allies near them are strengthened or hardened). <b>Thief</b> (rogue): Cunning Action
 * (a quick step after each blow), Flanking (a foe pressed by a friend takes more), Uncanny Dodge (one blow in every while
 * halved), Evasion (blasts, fire and magic halved; the Monk's too). <b>Brute</b>: Danger Sense (traps and shot you saw coming).
 * <b>Mage</b>: Arcane Recovery (run dry, win half back, once a rest). <b>Paladin</b> and <b>Monk</b>: Divine Health and Purity of
 * Body (poison and sickness are shaken off). <b>Warlock</b>: one invocation of three: Fiendish Vigor, Armor of Shadows or
 * Agonizing Blast. <b>Ranger</b>: Hunter's Mark. <b>Druid</b>: Natural Recovery. <b>Artificer</b>: Flash of Genius.
 */
public final class ClassFeatures {
	// ---- Warlord ----
	/** Second Wind: health below this share of the most; the mend is {@link #WIND_BASE} plus this per class level. */
	static final float WIND_BELOW = 0.5F, WIND_BASE = 4.0F, WIND_PER_LEVEL = 0.4F;
	/** Action Surge: how long the burst lasts (ticks), and the strength of its quickness and haste (effect levels above the first). */
	static final int SURGE_TICKS = 160, SURGE_SPEED = 1, SURGE_HASTE = 2;
	/** Inspiring Word: how many a short rest, how long an inspiration waits for a blow (ticks), the reach of the word (blocks) and the die. */
	static final int INSPIRE_USES = 3, INSPIRE_TICKS = 1200, INSPIRE_DIE = 6;
	static final double INSPIRE_REACH = 24.0;
	/** The battle song: how near an ally must be (blocks), how long after a blow the Warlord still sings (ticks), and how long the buff lingers (ticks). */
	static final double SONG_RANGE = 12.0;
	static final int SONG_AFTER_FIGHT = 100, SONG_LINGER = 60, SONG_EVERY = 20;
	// ---- Thief ----
	/** Cunning Action: the quickness after each blow (ticks, effect level above the first). */
	static final int CUNNING_TICKS = 40, CUNNING_SPEED = 0;
	/** Flanking: the extra harm to a foe a friend is pressing, and how near that friend stands (blocks). */
	static final float FLANK_BONUS = 3.0F;
	static final double FLANK_REACH = 3.0;
	/** Uncanny Dodge: what a seen blow is multiplied by, and the wait before the next one is halved (ticks). */
	static final float UNCANNY_SHARE = 0.5F;
	static final int UNCANNY_WAIT = 400;
	/** Evasion: what a blast, fire or magic is multiplied by. */
	static final float EVASION_SHARE = 0.5F;
	// ---- Brute ----
	/** Danger Sense: what a trap's harm or a shot is multiplied by. */
	static final float DANGER_SHARE = 0.75F;
	// ---- Mage ----
	/** Arcane Recovery: dry means at or under this share of the most mana; the share won back. */
	static final float RECOVERY_DRY = 0.05F, RECOVERY_BACK = 0.5F;
	// ---- Warlock ----
	/** Fiendish Vigor: absorption from a kill, and the most it piles up to. Armor of Shadows: armour with none worn. Agonizing Blast: what the seal's bolt is multiplied by. */
	static final float VIGOR_GAIN = 4.0F, VIGOR_MAX = 8.0F, SHADOWS_ARMOUR = 6.0F, AGONY_SHARE = 1.25F;
	// ---- Ranger ----
	/** Hunter's Mark: how long a mark holds (ticks) and what the marked foe's harm is multiplied by. */
	static final int MARK_TICKS = 1200;
	static final float MARK_SHARE = 1.2F;
	// ---- Druid ----
	/** Natural Recovery: how long still and sneaking on the living ground before it mends (ticks), and how often and how much after. */
	static final int RECOVER_STILL = 60, RECOVER_EVERY = 40;
	static final float RECOVER_HEAL = 2.0F;
	// ---- Artificer ----
	/** Flash of Genius: how far it reaches (blocks), the blow it must be worth to be worth spending, and what it cuts. */
	static final double FLASH_REACH = 8.0;
	static final float FLASH_MIN = 4.0F, FLASH_CUT = 6.0F;

	public static final String WL_WIND = "wl_wind", WL_SURGE = "wl_surge", WL_INDOM = "wl_indom", WL_INSPIRE = "wl_inspire", WL_WARSONG = "wl_warsong",
		WL_WARDSONG = "wl_wardsong";
	public static final String THIEF_CUNNING = "thief_cunning", THIEF_FLANK = "thief_flank", THIEF_UNCANNY = "thief_uncanny", EVASION = "ft_evasion";
	public static final String BR_DANGER = "br_danger", MAGE_RECOVERY = "mage_recovery", PAL_HEALTH = "pal_health", MONK_PURITY = "monk_purity";
	public static final String WLK_VIGOR = "wlk_vigor", WLK_SHADOWS = "wlk_shadows", WLK_AGONY = "wlk_agony";
	public static final String RANGER_MARK = "ranger_mark", DRU_RECOVERY = "dru_recovery", ART_FLASH = "art_flash";

	/** Pools ({@link Rests}) the once-a-rest features spend: one use each (Inspiring Word has {@link #INSPIRE_USES}); a short rest brings them back. */
	public static final String WIND_POOL = "second_wind", SURGE_POOL = "action_surge", INDOM_POOL = "indomitable", INSPIRE_POOL = "inspiring_word",
		RECOVERY_POOL = "arcane_recovery", FLASH_POOL = "flash_of_genius";

	private static final int NOTE_COLOUR = 0xE8C14A;
	private static final Identifier SHADOWS_ID = JaymosKingdoms.id("armor_of_shadows");
	/** What Indomitable shakes off, Divine Health and Purity of Body keep off ({@link #SICK}). */
	private static final List<Holder<MobEffect>> HARMFUL = List.of(MobEffects.SLOWNESS, MobEffects.WEAKNESS, MobEffects.POISON, MobEffects.BLINDNESS, MobEffects.NAUSEA,
		MobEffects.MINING_FATIGUE, MobEffects.DARKNESS, MobEffects.HUNGER, MobEffects.LEVITATION);
	private static final List<Holder<MobEffect>> SICK = List.of(MobEffects.POISON, MobEffects.HUNGER, MobEffects.NAUSEA);

	/** Inspiring Word: who is inspired (their blow carries a die), until when. */
	private static final Map<UUID, Long> INSPIRED = new HashMap<>();
	/** When each Warlord (or whoever was struck by or struck one) last fought. */
	private static final Map<UUID, Long> FOUGHT = new HashMap<>();
	/** Uncanny Dodge: the tick it is ready again. */
	private static final Map<UUID, Long> UNCANNY_READY = new HashMap<>();
	/** Hunter's Mark: each Ranger's marked foe, and until when. */
	private static final Map<UUID, Marked> MARKED = new HashMap<>();
	/** Indomitable: the harmful effects each Warlord had at the last look. */
	private static final Map<UUID, List<Holder<MobEffect>>> HAD = new HashMap<>();
	/** Natural Recovery: where each Druid stood and since when they have been still. */
	private static final Map<UUID, Vec3> STOOD = new HashMap<>();
	private static final Map<UUID, Long> STILL_SINCE = new HashMap<>();

	private record Marked(UUID foe, long until) {
	}

	private ClassFeatures() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ClassFeatures::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			INSPIRED.clear();
			FOUGHT.clear();
			UNCANNY_READY.clear();
			MARKED.clear();
			HAD.clear();
			STOOD.clear();
			STILL_SINCE.clear();
		});
		// Fiendish Vigor: a kill feeds the Warlock's armour of the pact
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer warlock && killed != warlock && ClassTrees.has(warlock, WLK_VIGOR) > 0) {
				warlock.setAbsorptionAmount(Math.min(VIGOR_MAX, warlock.getAbsorptionAmount() + VIGOR_GAIN));
			}
		});
	}

	// ---- the blow -----------------------------------------------------------------------------------------------------------

	/** What these features do to a blow on {@code target} ({@link TreePerks#dealt}): a blow dealt, then a blow taken. */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		long now = target.level().getGameTime();
		if (source.getEntity() instanceof LivingEntity doer && doer != target) {
			amount = dealtBy(doer, target, source, amount, now);
		}
		if (target instanceof ServerPlayer player) {
			amount = taken(player, source, amount, now);
		}
		return amount;
	}

	private static float dealtBy(LivingEntity doer, LivingEntity target, DamageSource source, float amount, long now) {
		// the battle song is sung while a Warlord fights
		FOUGHT.put(doer.getUUID(), now);
		FOUGHT.put(target.getUUID(), now);
		// Inspiring Word: the next blow carries a die
		Long inspired = INSPIRED.remove(doer.getUUID());
		if (inspired != null && inspired >= now) {
			amount += 1 + doer.getRandom().nextInt(INSPIRE_DIE);
			if (target.level() instanceof ServerLevel level) {
				level.sendParticles(ParticleTypes.NOTE, target.getX(), target.getY(1.0), target.getZ(), 4, 0.3, 0.3, 0.3, 0.0);
			}
		}
		if (!(doer instanceof ServerPlayer player)) {
			return amount;
		}
		boolean blow = source.getDirectEntity() == player;
		if (blow && ClassTrees.has(player, THIEF_FLANK) > 0 && !Senses.cooling(target, source) && flanked(player, target)) {
			amount += FLANK_BONUS * Math.min(1.0F, ClassTrees.power(player, THIEF_FLANK));
		}
		if (blow && ClassTrees.has(player, THIEF_CUNNING) > 0) {
			player.addEffect(new MobEffectInstance(MobEffects.SPEED, CUNNING_TICKS, CUNNING_SPEED, true, false));
		}
		if (ClassTrees.has(player, WLK_AGONY) > 0 && source.is(DamageTypes.INDIRECT_MAGIC) && blow
			&& (player.getMainHandItem().is(Warlocks.SEAL) || player.getOffhandItem().is(Warlocks.SEAL))) {
			amount *= 1.0F + (AGONY_SHARE - 1.0F) * Math.min(1.0F, ClassTrees.power(player, WLK_AGONY));
		}
		if (ClassTrees.has(player, RANGER_MARK) > 0) {
			amount = marked(player, target, amount, now);
		}
		return amount;
	}

	/** Flanking: a friend of {@code player}'s stands near {@code target} and it is after that friend, not them. */
	private static boolean flanked(ServerPlayer player, LivingEntity target) {
		if (!(target instanceof Mob mob) || mob.getTarget() == null || mob.getTarget() == player || !(target.level() instanceof ServerLevel level)) {
			return false;
		}
		return !level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(FLANK_REACH), e -> e == mob.getTarget() && ally(player, e)).isEmpty();
	}

	/** Hunter's Mark: the first foe struck is marked; later blows on it hit harder, till the mark runs out or the foe falls. */
	private static float marked(ServerPlayer ranger, LivingEntity target, float amount, long now) {
		Marked mark = MARKED.get(ranger.getUUID());
		if (mark == null || mark.until < now || !mark.foe.equals(target.getUUID()) && !markedFoeLives(ranger, mark)) {
			MARKED.put(ranger.getUUID(), new Marked(target.getUUID(), now + MARK_TICKS));
			if (target.level() instanceof ServerLevel level) {
				level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(1.0), target.getZ(), 6, 0.3, 0.3, 0.3, 0.1);
			}
			return amount;
		}
		return mark.foe.equals(target.getUUID()) ? amount * (1.0F + (MARK_SHARE - 1.0F) * Math.min(1.0F, ClassTrees.power(ranger, RANGER_MARK))) : amount;
	}

	private static boolean markedFoeLives(ServerPlayer ranger, Marked mark) {
		return ranger.level().getEntity(mark.foe) instanceof LivingEntity foe && foe.isAlive();
	}

	/** A blow on {@code player}: Uncanny Dodge, Evasion, Danger Sense and Flash of Genius. */
	private static float taken(ServerPlayer player, DamageSource source, float amount, long now) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		if (source.getEntity() instanceof LivingEntity && ClassTrees.has(player, THIEF_UNCANNY) > 0 && UNCANNY_READY.getOrDefault(player.getUUID(), 0L) <= now) {
			UNCANNY_READY.put(player.getUUID(), now + UNCANNY_WAIT);
			amount *= 1.0F - (1.0F - UNCANNY_SHARE) * Math.min(1.0F, ClassTrees.power(player, THIEF_UNCANNY));
			if (player.level() instanceof ServerLevel level) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8F, 1.4F);
			}
		}
		if ((source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC))
			&& ClassTrees.has(player, EVASION) > 0) {
			amount *= 1.0F - (1.0F - EVASION_SHARE) * Math.min(1.0F, ClassTrees.power(player, EVASION));
		}
		if (trap(source) && ClassTrees.has(player, BR_DANGER) > 0) {
			amount *= 1.0F - (1.0F - DANGER_SHARE) * Math.min(1.0F, ClassTrees.power(player, BR_DANGER));
		}
		if (amount >= FLASH_MIN && player.level() instanceof ServerLevel level) {
			for (ServerPlayer smith : level.getEntitiesOfClass(ServerPlayer.class, player.getBoundingBox().inflate(FLASH_REACH),
				p -> p.isAlive() && (p == player || ally(p, player)) && ClassTrees.has(p, ART_FLASH) > 0)) {
				if (Rests.spend(smith, FLASH_POOL, 1, 1)) {
					level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY(1.0), player.getZ(), 12, 0.4, 0.5, 0.4, 0.1);
					smith.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.features.flash"));
					return Math.max(0.0F, amount - FLASH_CUT);
				}
			}
		}
		return amount;
	}

	/** A trap, or a shot or a fall of stone: what a Brute with Danger Sense saw coming. */
	private static boolean trap(DamageSource source) {
		return source.is(DamageTypeTags.IS_PROJECTILE) || source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH) || source.is(DamageTypes.FALLING_BLOCK)
			|| source.is(DamageTypes.FALLING_ANVIL) || source.is(DamageTypes.FALLING_STALACTITE);
	}

	// ---- allies ---------------------------------------------------------------------------------------------------------------

	/** Whether {@code e} stands with {@code player}: another player, whoever takes their orders, a pet of theirs. */
	static boolean ally(ServerPlayer player, LivingEntity e) {
		return e != player && e.isAlive() && (e instanceof Player || Followers.takesOrders(e, player)
			|| e instanceof OwnableEntity pet && pet.getOwnerReference() != null && player.getUUID().equals(pet.getOwnerReference().getUUID()));
	}

	// ---- the Warlord's call (sneak and the class key) ---------------------------------------------------------------------------

	/**
	 * Sneak and the class key, for a Warlord: at an ally in sight, Inspiring Word; otherwise Action Surge. False when the
	 * Warlord has neither (the key does what it did).
	 */
	static boolean call(ServerPlayer player) {
		boolean inspire = ClassTrees.has(player, WL_INSPIRE) > 0, surge = ClassTrees.has(player, WL_SURGE) > 0;
		if (!inspire && !surge) {
			return false;
		}
		return inspire && inspire(player) || surge && surge(player);
	}

	/** Inspiring Word on the ally looked at; false with none in reach. */
	static boolean inspire(ServerPlayer player) {
		LivingEntity friend = Arcana.sighted(player);
		if (friend != null && ally(player, friend) && friend.distanceTo(player) <= INSPIRE_REACH) {
			if (!Rests.spend(player, INSPIRE_POOL, 1, INSPIRE_USES)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.features.spent"));
				return true;
			}
			INSPIRED.put(friend.getUUID(), player.level().getGameTime() + INSPIRE_TICKS);
			if (friend instanceof ServerPlayer other) {
				other.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.features.inspired", player.getDisplayName()));
			}
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.features.inspire", friend.getDisplayName()));
			note(player.level(), friend);
			return true;
		}
		return false;
	}

	/** Action Surge; always true (spent, or a word that it is). */
	static boolean surge(ServerPlayer player) {
		if (!Rests.spend(player, SURGE_POOL, 1, 1)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.features.spent"));
			return true;
		}
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, SURGE_TICKS, SURGE_SPEED));
		player.addEffect(new MobEffectInstance(MobEffects.HASTE, SURGE_TICKS, SURGE_HASTE));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.features.surge"));
		Fx.ring(player.level(), new Vec3(player.getX(), player.getY(0.1), player.getZ()), 1.2F, NOTE_COLOUR);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 1.0F, 1.3F);
		return true;
	}

	private static void note(ServerLevel level, LivingEntity at) {
		level.sendParticles(ParticleTypes.NOTE, at.getX(), at.getY(1.8), at.getZ(), 5, 0.3, 0.2, 0.3, 0.0);
		level.playSound(null, at.getX(), at.getY(), at.getZ(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.8F, 1.2F);
	}

	// ---- every tick -----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive() || player.isSpectator() || !(player.level() instanceof ServerLevel level)) {
				continue;
			}
			long now = level.getGameTime();
			if ((now + player.getId()) % 10 == 0) {
				secondWind(player);
				indomitable(player);
				arcaneRecovery(player);
				cleansed(player);
				shadows(player);
			}
			if ((now + player.getId()) % SONG_EVERY == 0) {
				song(level, player, now);
			}
			recovery(level, player, now);
		}
	}

	/** Second Wind: hurt below half, a mend, once a rest. */
	private static void secondWind(ServerPlayer player) {
		if (ClassTrees.has(player, WL_WIND) > 0 && player.getHealth() < player.getMaxHealth() * WIND_BELOW && Rests.spend(player, WIND_POOL, 1, 1)) {
			player.heal((WIND_BASE + WIND_PER_LEVEL * ClassTrees.level(player, PlayerClass.WARLORD)) * Math.min(1.0F, ClassTrees.power(player, WL_WIND)));
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.features.wind"));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 1.0F, 0.9F);
		}
	}

	/** Indomitable: the first harmful effect that wasn't there at the last look is shaken off, once a rest. */
	private static void indomitable(ServerPlayer player) {
		if (ClassTrees.has(player, WL_INDOM) <= 0) {
			HAD.remove(player.getUUID());
			return;
		}
		List<Holder<MobEffect>> now = HARMFUL.stream().filter(player::hasEffect).toList();
		List<Holder<MobEffect>> before = HAD.put(player.getUUID(), now);
		if (before == null) {
			return;
		}
		for (Holder<MobEffect> effect : now) {
			if (!before.contains(effect) && Rests.spend(player, INDOM_POOL, 1, 1)) {
				player.removeEffect(effect);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.features.indomitable"));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.8F, 1.6F);
				HAD.put(player.getUUID(), HARMFUL.stream().filter(player::hasEffect).toList());
				return;
			}
		}
	}

	/** Arcane Recovery: run dry of mana, and half of it comes back, once a rest. */
	private static void arcaneRecovery(ServerPlayer player) {
		if (ClassTrees.has(player, MAGE_RECOVERY) <= 0 || !Mana.hasMana(player)) {
			return;
		}
		float max = Mana.max(player);
		if (max > 0.0F && Mana.current(player) <= max * RECOVERY_DRY && Rests.spend(player, RECOVERY_POOL, 1, 1)) {
			Mana.set(player, Mana.current(player) + max * RECOVERY_BACK * Math.min(1.0F, ClassTrees.power(player, MAGE_RECOVERY)));
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.features.recovery"));
			Fx.ring(player.level(), new Vec3(player.getX(), player.getY(0.1), player.getZ()), 1.0F, 0x4C8DFF);
		}
	}

	/** Divine Health and Purity of Body: poison and sickness don't take. */
	private static void cleansed(ServerPlayer player) {
		if (ClassTrees.has(player, PAL_HEALTH) > 0 || ClassTrees.has(player, MONK_PURITY) > 0) {
			SICK.forEach(player::removeEffect);
		}
	}

	/** Armor of Shadows: with nothing on the body or the legs, the pact's shadow stands in for armour. */
	private static void shadows(ServerPlayer player) {
		AttributeInstance armour = player.getAttribute(Attributes.ARMOR);
		if (armour == null) {
			return;
		}
		boolean bare = player.getItemBySlot(EquipmentSlot.CHEST).isEmpty() && player.getItemBySlot(EquipmentSlot.LEGS).isEmpty();
		if (bare && ClassTrees.has(player, WLK_SHADOWS) > 0) {
			if (armour.getModifier(SHADOWS_ID) == null) {
				armour.addOrUpdateTransientModifier(new AttributeModifier(SHADOWS_ID, SHADOWS_ARMOUR, AttributeModifier.Operation.ADD_VALUE));
			}
		} else if (armour.getModifier(SHADOWS_ID) != null) {
			armour.removeModifier(SHADOWS_ID);
		}
	}

	/** The battle song: while a Warlord fights, allies near them (and they) are strengthened (the war song) or hardened (the ward song). */
	private static void song(ServerLevel level, ServerPlayer player, long now) {
		boolean war = ClassTrees.has(player, WL_WARSONG) > 0, ward = ClassTrees.has(player, WL_WARDSONG) > 0;
		if (!war && !ward || now - FOUGHT.getOrDefault(player.getUUID(), -1000L) > SONG_AFTER_FIGHT) {
			return;
		}
		Holder<MobEffect> gift = war ? MobEffects.STRENGTH : MobEffects.RESISTANCE;
		player.addEffect(new MobEffectInstance(gift, SONG_LINGER, 0, true, false));
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SONG_RANGE), e -> ally(player, e))) {
			e.addEffect(new MobEffectInstance(gift, SONG_LINGER, 0, true, false));
		}
		level.sendParticles(ParticleTypes.NOTE, player.getX(), player.getY(2.1), player.getZ(), 2, 0.3, 0.1, 0.3, 0.0);
	}

	/** Natural Recovery: sneaking still on living ground for a few seconds, the body mends as the land does. */
	private static void recovery(ServerLevel level, ServerPlayer player, long now) {
		UUID id = player.getUUID();
		if (ClassTrees.has(player, DRU_RECOVERY) <= 0) {
			STOOD.remove(id);
			STILL_SINCE.remove(id);
			return;
		}
		Vec3 at = player.position();
		Vec3 was = STOOD.put(id, at);
		var ground = level.getBlockState(player.blockPosition().below());
		boolean living = ground.is(BlockTags.DIRT) || ground.is(BlockTags.LEAVES);
		if (was == null || was.distanceToSqr(at) > 0.0004 || !player.isShiftKeyDown() || !living) {
			STILL_SINCE.put(id, now);
			return;
		}
		long since = now - STILL_SINCE.getOrDefault(id, now);
		if (since >= RECOVER_STILL && (since - RECOVER_STILL) % RECOVER_EVERY == 0 && player.getHealth() < player.getMaxHealth()) {
			player.heal(RECOVER_HEAL * Math.min(1.0F, ClassTrees.power(player, DRU_RECOVERY)));
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY(0.5), player.getZ(), 4, 0.3, 0.3, 0.3, 0.0);
		}
	}
}
