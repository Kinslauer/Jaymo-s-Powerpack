package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Fear;
import com.jaymoskingdoms.fight.tactics.NpcKits;
import com.jaymoskingdoms.night.changelings.BorrowedFaces;
import com.jaymoskingdoms.player.skills.TreeLocks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import com.jaymoskingdoms.mixin.MobAccessor;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.490) Heritage kits (Andy: "using the weakness/abilities"; docs/Races-Plan.md). Every heritage and look has a Runic Races
 * style kit: one active ability on the heritage key ({@code ;}), one passive (a gift) and one weakness (a flaw), shown as
 * Ability / Gift / Flaw on the heritage card. A kit sits on top of the heritage's own gifts and flaws (they stay as they were,
 * and a kit never repeats one: where the heritage already has the passive or the weakness, the kit's slot is {@link Perk#NONE}).
 * Where a heritage already has an ability (the Frostborn's ice prison, the Stormborn's Thunderclap, the Dawnborn's Sunflare,
 * the Verdant's stretch: Jaymo's Powers' left mouse holds; the Bio-built's and Rubber-folk's engulfing on the heritage key) the
 * kit points at it. A look with a race of its own (the Beastfolk, the Hollow, the Sylvan fae and elves, the Stoneborn,
 * Dragonblood, Heartlander and Earthling looks) takes that race's kit; every other look has its heritage's.
 * <p>
 * Runic Races (Otectus, MIT) gave the ideas, names and rough numbers; the code is ours. Villagers of a heritage get its kit's
 * passives and weaknesses ({@link #attributes}, {@link #tick}, {@link #taken}, {@link #dealt}), and (Andy, 2026-12-01) use its
 * ability in a fight ({@link NpcKits}, {@link #castNpc}).
 */
public final class HeritageKits {
	// ---- tuning: the moves ----
	/** Cooldowns are on each {@link Move}. Durations in seconds, amplifiers from 0. */
	static final int SHADOWMELD_SECONDS = 8, TREMOR_SECONDS = 10, TREMOR_RANGE = 24, FORGE_SECONDS = 12, WALL_SECONDS = 6, WARD_SECONDS = 15;
	static final float FORGE_MEND = 0.25F;
	public static final double LEAP_UP = 0.9, LEAP_FORWARD = 1.0, DASH = 1.7, POUNCE_FORWARD = 1.3, POUNCE_UP = 0.45, WIND_UP = 1.4, STEP_RANGE = 12.0;
	/** Breaths: reach, how wide the cone (dot of look and the line to the foe), harm, seconds alight or chilled. */
	public static final double BREATH_RANGE = 8.0, BREATH_CONE = 0.7;
	static final float FIRE_BREATH_DAMAGE = 5.0F, FROST_BREATH_DAMAGE = 4.0F;
	static final int FIRE_BREATH_BURN = 6, FROST_BREATH_SECONDS = 5;
	/** The storm and acid breaths: harm, and seconds of slowing or poison. A storm-blooded body takes this share of lightning. */
	static final float STORM_BREATH_DAMAGE = 5.0F, ACID_BREATH_DAMAGE = 3.0F, STORM_SCALES_TAKEN = 0.4F;
	static final int STORM_BREATH_SECONDS = 3, ACID_BREATH_SECONDS = 6;
	public static final double QUAKE_RANGE = 5.0;
	static final float QUAKE_DAMAGE = 4.0F;
	static final float TIDAL_HEAL = 4.0F;
	static final int TIDAL_SECONDS = 10, SNARE_SECONDS = 4, WEB_SECONDS = 5;
	public static final double SNARE_RANGE = 8.0, WEB_RANGE = 14.0;
	static final int CRY_SECONDS = 10, WIND_SECONDS = 8;
	public static final double CRY_RANGE = 8.0, HOWL_RANGE = 12.0, WOLF_RANGE = 16.0;
	static final float WIND_HEAL = 6.0F, HALO_HEAL = 4.0F, HALO_SMITE = 6.0F, REAP_DAMAGE = 3.0F, REAP_HEAL = 1.5F, REAP_HEAL_MAX = 6.0F, BLOOM_HEAL = 4.0F;
	public static final double HALO_RANGE = 8.0, HALO_SMITE_RANGE = 6.0, REAP_RANGE = 6.0, BLOOM_RANGE = 6.0, CHILL_RANGE = 6.0, FOXFIRE_RANGE = 12.0, CHARM_RANGE = 12.0;
	static final int BLOOM_GROWS = 12, BLOOM_REACH = 4;
	/** Lifesteal (Undying Hunger, Blood Frenzy): how long (ticks) and the share of a blow's harm that comes back. */
	static final int HUNGER_TICKS = 200, FRENZY_TICKS = 200;
	static final float HUNGER_STEAL = 0.3F, FRENZY_STEAL = 0.25F;
	/** Pounce: the next blow within this long lands this much harder (a factor). */
	static final int POUNCE_TICKS = 40;
	static final float POUNCE_DAMAGE = 1.5F;
	/** Conscript the Dead: how many rise, how long they stand (ticks), how near they are called, how far they look for a foe. */
	static final int CONSCRIPT_COUNT = 2, CONSCRIPT_TICKS = 600;
	public static final double CONSCRIPT_REACH = 16.0;
	/** Phasing (Spectral Phase, Phase Shift): how long (ticks) nothing can touch them. */
	static final int SPECTRAL_TICKS = 80, PHASE_TICKS = 40;
	/** Arcane Reflex: how long (ticks) blows land at {@code REFLEX_TAKEN}. */
	static final int REFLEX_TICKS = 60;
	static final float REFLEX_TAKEN = 0.3F;
	/** (0.7.490) Arcane Reflex: how hard a blow that lands throws its striker back, and up. */
	static final double REFLEX_SHOVE = 0.6, REFLEX_LIFT = 0.2;
	/** Faerie Bargain: the health paid (it needs more than {@code BARGAIN_FLOOR} to strike) and the seconds of strength bought. */
	public static final float BARGAIN_COST = 4.0F, BARGAIN_FLOOR = 8.0F;
	public static final int BARGAIN_SECONDS = 15, MIRROR_RANGE = 16, VEIL_SECONDS = 8, VEIL_NIGHT_SECONDS = 12;
	// ---- tuning: the gifts and flaws ----
	static final float FIRE_FRAIL_TAKEN = 1.5F, TRIPLE_FIRE_TAKEN = 3.0F, COLD_IRON_TAKEN = 1.35F, WARDED_TAKEN = 0.7F, SPIRIT_MAGIC_TAKEN = 1.4F;
	static final float GLACIAL_TAKEN = 0.85F, BONES_TAKEN = 1.1F, GLASS_TAKEN = 1.2F, GLASS_DEALT = 1.2F, BRITTLE_TAKEN = 1.5F, HOLY_TAKEN = 1.3F;
	static final float BLOODSCENT_DEALT = 1.1F, ARCHER_DEALT = 1.15F;
	static final int VENOM_TICKS = 60;
	/** Healing taken, as a factor, for the half-healed, the less-healed, and the Hollow. */
	static final float HALF_HEALING = 0.5F, LESS_HEALING = 0.75F;
	/** Hunger drain, as a factor. */
	static final float RAVENOUS_HUNGER = 1.3F, HUNGRY_HUNGER = 1.15F, STOMACH_HUNGER = 0.6F, DRY_HUNGER = 1.3F;
	/** Sun decay: the harm and how often (ticks). Sun, wet, cold and the rest: the shares off blows and speed. */
	static final float SUN_DECAY_DAMAGE = 1.0F;
	static final int SUN_DECAY_EVERY = 40, PHOTO_EVERY = 60, DRY_LIMIT_TICKS = 6000;
	/**
	 * The Hollow's sun-rot as its own damage type. It was plain {@code generic} damage, which the hurt line could only call
	 * "What was that?!": Andy, a risen Hollow, lost a heart every few seconds in daylight and couldn't tell why (clip
	 * 2026-11-27 13:51, "the player needs to always know why they are taking damage so they can prevent it").
	 */
	public static final ResourceKey<DamageType> SUN_DECAY_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE, JaymosKingdoms.id("sun_decay"));
	/**
	 * Set on a player burning in the sun (Andy, same thread: "you should catch fire if burning from sunlight, so players
	 * know"): they're alight while they stand in it, like any of the risen dead, and the flames go out in shade. The fire
	 * itself does no harm while it's set (the sun-rot already does); Powers' hurt line reads it to say it's the sun.
	 */
	public static final String SUNBURN_TAG = "jaymos_sunburn";
	/** The sun's flames are kept lit this long ahead (ticks); checked each second. */
	static final int SUN_FIRE_TICKS = 50;
	static final float PHOTO_HEAL = 1.0F, SOUL_TAKER_HEAL = 3.0F;
	static final double SUN_WEAK_DAMAGE = 0.12, SUN_HOLY_DAMAGE = 0.10, SUN_HOLY_SPEED = 0.05, WET_DAMAGE = 0.15, WET_SPEED = 0.15;
	static final double COLD_BLOOD_DAMAGE = 0.15, COLD_BLOOD_SPEED = 0.20, DRY_DAMAGE = 0.15, DRY_SPEED = 0.10, LAND_SPEED = 0.05;
	static final double HEAVY_SPEED = 0.15, GROUNDED_DAMAGE = 0.12, MOON_SPEED = 0.05;
	/**
	 * (0.7.490) Heavy in water: each tick in water, the swim's sideways speed is kept at this factor (about 15% slower, sprinting
	 * or not) and they're pulled down this much (blocks per tick), as a stone sinks. Swimming ignores speed attributes.
	 */
	public static final double HEAVY_DRAG = 0.97, HEAVY_SINK = 0.012;
	/** Nine Lives: they live again, at 1 health, at most this often (ticks). */
	static final int NINE_LIVES_COOLDOWN = 6000;
	/** Night vision lasts this long each time it's given (ticks), over the 1 s between looks. */
	static final int EYES_TICKS = 300;
	/** Gossamer flight: while sneaking in the air they fall like a feather, refreshed this often (ticks). */
	static final int GOSSAMER_EVERY = 4, GOSSAMER_TICKS = 12;
	// ---- tuning: Blood Awakening per-blood upgrades (Patch 1, added on top of PR #2117's shared rule) ----
	/** Heartlander: extra Luck while awakened, kill-drop bonus chance (base + per Luck, capped), and crit cooldown shave (ticks, rate limit). */
	static final double HEARTLANDER_AWAKENED_LUCK = 2.0;
	static final float HEARTLANDER_LOOT_BASE = 0.25F, HEARTLANDER_LOOT_PER_LUCK = 0.05F, HEARTLANDER_LOOT_MAX = 0.75F;
	static final int HEARTLANDER_CRIT_SHAVE = 60, HEARTLANDER_CRIT_EVERY = 10;
	/** Sunfreckled: extra dash velocity multiplier, lift, and extra cooldown factor on top of shared 0.5x. */
	static final double DASH_AWAKENED_MULT = 1.4, DASH_AWAKENED_UP = 0.2;
	static final float DASH_AWAKENED_CDR = 0.7F;
	/** Skymarked: base stand seconds, extra seconds when awakened, and share of Heavy Footed kept while awakened. */
	static final int STAND_SECONDS = 5, STAND_AWAKENED_EXTRA = 3;
	static final double HEAVY_FOOTED_AWAKENED_SHARE = 0.5;
	/** Stoneborn: extra Shield Wall seconds on top of shared 1.5x, and knockback resistance while active. */
	static final int WALL_AWAKENED_EXTRA = 3;
	static final double WALL_AWAKENED_KB = 1.0;
	/** Obsidian: extra Rune of Warding seconds, ground ward radius, colour, and blast rewind delay/span/batch. */
	static final int WARD_AWAKENED_EXTRA = 5, WARD_COLOUR = 0x7A42D8;
	static final double WARD_AURA_RADIUS = 10.0;
	static final int WARD_REWIND_DELAY = 25, WARD_REWIND_SPAN = 40, WARD_REWIND_STEP = 2, WARD_REWIND_PER_STEP = 6, WARD_SIGIL_EVERY = 40;
	/** Magmavein: awakened leap height/forward boost and window (ticks) to cast a second leap before cooldown. */
	static final double LEAP_AWAKENED_UP = 1.25, LEAP_AWAKENED_FORWARD = 1.15;
	static final int LEAP_DOUBLE_WINDOW = 100;
	/** Earthling: awakened Second Wind heal and seconds the Hungry flaw pauses after casting (scaled by shared 1.5x). */
	static final float WIND_AWAKENED_HEAL = 10.0F;
	static final int WIND_HUNGER_PAUSE_SECONDS = 20;
	/** Inkmarked: awakened Arcane Overflow blast radius/damage/shove/colour, and share of Frail kept. */
	static final double OVERFLOW_BURST_RANGE = 8.0, OVERFLOW_BURST_SHOVE = 0.85, FRAIL_AWAKENED_SHARE = 0.5;
	static final float OVERFLOW_BURST_DAMAGE = 6.0F;
	static final int OVERFLOW_COLOUR = 0x9B6BFF;
	/** Warriorborn: awakened War Cry ally aura radius, fear radius, fear duration (seconds), and roar shove. */
	static final double CRY_AWAKENED_AURA_RANGE = 12.0, CRY_FEAR_RANGE = 16.0, CRY_FEAR_SHOVE = 0.55;
	static final int CRY_FEAR_SECONDS = 6, CRY_COLOUR = 0xD85030;
	/** Emberborn (Steam stride + forge-hot edge): burn seconds on blessed weapon hit, and steam hiss cadence (ticks). */
	static final float FORGE_EDGE_BURN = 4.0F;
	static final int STEAM_HISS_EVERY = 16;
	/** Frostborn: eased Fire Frail multiplier while Frostbind is active, and Powers' FrostBeam active scoreboard tag. */
	static final float FROST_AWAKENED_FIRE_TAKEN = 0.85F;
	static final String FROST_BEAMING_TAG = "jaymospowers_frost_beaming";
	// ---- tuning: Blood Awakening per-blood upgrades (Patch 2: the sea, the deep, the End, the Divine and the dragons) ----
	/** Tideborn: how far each look's breath reaches foes, and how much longer rain keeps an awakened Tideborn wet (a factor). */
	static final double TIDE_LOOK_RANGE = 6.0, TIDE_LURE_RANGE = 12.0, TIDE_STING_RANGE = 4.0, TIDE_PUFF_RANGE = 3.5, TIDE_LUNGE = 1.6;
	static final float TIDE_STING_DAMAGE = 3.0F, TIDE_PUFF_DAMAGE = 3.0F, TIDE_LUNGE_DAMAGE = 5.0F;
	static final int TIDE_LOOK_SECONDS = 6;
	public static final int TIDE_RAIN_SOAK = 2;
	/** Deepborn: awakened Tremorsense reach, how far ore is felt, and how many ore blocks at most are shown. */
	static final int TREMOR_AWAKENED_RANGE = 40, ORE_SENSE_REACH = 12, ORE_SENSE_MAX = 48;
	/** Endborn: awakened step reach, and the window (ticks) for a second step before the wait begins. */
	static final double STEP_AWAKENED_RANGE = 20.0;
	static final int STEP_DOUBLE_WINDOW = 60;
	/** Divine: awakened Halo Pulse reach and heal, and the share of the Soft flaw kept. */
	static final double HALO_AWAKENED_RANGE = 12.0, SOFT_AWAKENED_SHARE = 0.5;
	static final float HALO_AWAKENED_HEAL = 6.0F;
	/** The dragons: awakened breath reach; the fire trail's and the acid pool's size, life (seconds) and harm. */
	static final double BREATH_AWAKENED_RANGE = 12.0, FIRE_TRAIL_RADIUS = 1.3, ACID_POOL_RADIUS = 2.5;
	static final int FIRE_TRAIL_SECONDS = 5, FIRE_TRAIL_BURN = 3, ACID_POOL_SECONDS = 6;
	static final float ACID_POOL_DAMAGE = 1.0F;
	static final int FIRE_TRAIL_COLOUR = 0xFF7A20, ACID_COLOUR = 0x8BD12A, STORM_COLOUR = 0x9FD8FF;
	/** Goldscale: awakened quake reach, and the share of Heavy Footed kept. */
	static final double QUAKE_AWAKENED_RANGE = 8.0, GOLDSCALE_HEAVY_SHARE = 0.5;
	/** Rimewyrm: extra frozen ticks and slowing seconds when awakened, and Fire Frail eased to this factor. */
	static final int FROST_AWAKENED_FREEZE = 140, FROST_AWAKENED_EXTRA_SECONDS = 3;
	static final float RIMEWYRM_FIRE_TAKEN = 1.2F;
	/** Stormwyrm: how many more foes each struck one's lightning jumps to, how far, and how hard. */
	static final int STORM_CHAIN_JUMPS = 2;
	static final double STORM_CHAIN_RANGE = 6.0;
	static final float STORM_CHAIN_DAMAGE = 3.0F;
	/** Venomscale: the share of Cold Blooded kept while awakened. */
	static final double VENOM_COLD_SHARE = 0.5;
	// ---- tuning: Blood Awakening per-blood upgrades (Patch 3: the Sylvan, the fae and the elves) ----
	/** Sylvan: extra snare seconds, and how far round a snared foe the roots slow others (and for how long). */
	static final int SNARE_AWAKENED_EXTRA = 2, SNARE_SPREAD_SECONDS = 4;
	static final double SNARE_SPREAD = 3.5;
	/** Dryad: awakened bloom heal; reach and crops grown at once; then how long, how far and how many a second the land keeps quickening. */
	static final float BLOOM_AWAKENED_HEAL = 7.0F;
	static final int BLOOM_AWAKENED_REACH = 7, BLOOM_AWAKENED_GROWS = 30, BLOOM_QUICKEN_SECONDS = 20, BLOOM_QUICKEN_PER_SECOND = 4;
	/** Changeling: extra seconds unseen and quick after a Mirror Shift; the share of Hollow Self kept. */
	static final int MIRROR_AWAKENED_EXTRA = 3;
	static final double HOLLOW_SELF_SHARE = 0.5;
	/** Sprite and Wraith: extra phasing (ticks). Glass Cannon, Brittle, Spirit Frail and Hollow Bones: the share kept awakened. */
	static final int PHASE_AWAKENED_EXTRA = 40, SPECTRAL_AWAKENED_EXTRA = 60;
	static final double MAX_HEALTH_FLAW_SHARE = 0.5;
	/** Nymph: awakened charm reach; how much longer they last away from water. */
	static final double CHARM_AWAKENED_RANGE = 18.0;
	static final int DRY_AWAKENED_FACTOR = 2;
	/** Faerie: the trade blessing's amplifier (Hero of the Village: villagers' prices drop); Cold Iron eased to this. */
	static final int BARGAIN_TRADE_LEVEL = 1;
	static final float FAERIE_IRON_TAKEN = 1.15F;
	/** High elf: extra reflex window (ticks), the share of a blow that still lands, and a harder throw-back. */
	static final int REFLEX_AWAKENED_EXTRA = 40;
	static final float REFLEX_AWAKENED_TAKEN = 0.2F;
	static final double REFLEX_AWAKENED_SHOVE = 1.0;
	/** Moon elf: extra veil seconds; the share of Sun Weak kept. */
	static final int VEIL_AWAKENED_EXTRA = 4;
	static final double SUN_WEAK_SHARE = 0.5;
	/** Blood elf: extra frenzy (ticks). The scent's reach (blocks) is the client's ({@code DeepSense}). */
	static final int FRENZY_AWAKENED_EXTRA = 100;
	// ---- tuning: Blood Awakening per-blood upgrades (Patch 4: the Beastfolk and their looks) ----
	/** Each Beastfolk look's own run after its move: seconds and Speed amplifier; Tawny's Feral Sprint amplifier awakened. */
	static final int BEAST_RUN_SECONDS = 4, BEAST_RUN_LEVEL = 1, SPRINT_AWAKENED_LEVEL = 3;
	/** Beastfolk and Canine: how long Hungry pauses after the run; Ravenous eased to this. */
	static final int SPRINT_HUNGER_PAUSE_SECONDS = 15;
	static final float RAVENOUS_AWAKENED_HUNGER = 1.1F;
	/** Arachnid: extra web seconds; awakened venom (ticks, amplifier). */
	static final int WEB_AWAKENED_EXTRA = 3, VENOM_AWAKENED_TICKS = 100, VENOM_AWAKENED_LEVEL = 1;
	/** Avian: how far round the burst throws foes, and how hard. */
	static final double WIND_PUSH_RANGE = 6.0, WIND_PUSH = 1.6;
	/** Canine: the howl's reach for allies, and its amplifier for them. */
	static final double HOWL_AWAKENED_RANGE = 18.0;
	/** Feline: pounce reach factor; the share of Hates Water kept. */
	static final double POUNCE_AWAKENED = 1.45, HATES_WATER_SHARE = 0.5;
	/** Kitsune: blue foxfire bolts (how many foes, harm, seconds burning), and the sorcery their blood lends every spell. */
	static final int FOXFIRE_BOLTS = 5, FOXFIRE_BLIND = 3, FOXFIRE_BLUE = 0x4AA8FF;
	static final float FOXFIRE_DAMAGE = 6.0F;
	public static final float KITSUNE_SPELL_POWER = 1.35F, KITSUNE_MANA_COST = 0.75F;
	/** Serpen and Scalebound: extra protection after the shed; the share of Cold Blooded kept; the Scalebound's keen aim (ticks, harm factor). */
	static final int SHED_AWAKENED_RESIST = 4, SHED_REGEN = 5;
	static final double SHED_COLD_SHARE = 0.5;
	static final int AIM_TICKS = 200;
	static final float AIM_DEALT = 1.3F;
	public static final float AIM_DRAW = 1.5F, AIM_SPREAD = 0.25F;
	// ---- tuning: Blood Awakening per-blood upgrades (Patch 5: the Hollow and their looks) ----
	/** Hollow: Grave Chill's harm, and how long it holds them frozen (ticks). */
	static final float CHILL_DAMAGE = 4.0F;
	static final int CHILL_FREEZE = 100;
	/** Zombie: awakened Undying Hunger's first mouthful and lifesteal share. */
	static final float HUNGER_AWAKENED_HEAL = 6.0F, HUNGER_AWAKENED_STEAL = 0.45F;
	/** Skeleton: how many rise when awakened. */
	static final int CONSCRIPT_AWAKENED_COUNT = 4;
	/** Reaper: awakened harvest per foe and at most, and a kill's mend. */
	static final float REAP_AWAKENED_HEAL = 2.5F, REAP_AWAKENED_MAX = 10.0F, SOUL_TAKER_AWAKENED_HEAL = 5.0F;

	/** The tracked static attributes' modifier ids start with this. */
	private static final String KIT_ID = "heritage_kit_";

	/** One tuned attribute change. */
	record Mod(Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
		static Mod add(Holder<Attribute> attribute, double amount) {
			return new Mod(attribute, amount, AttributeModifier.Operation.ADD_VALUE);
		}

		static Mod share(Holder<Attribute> attribute, double amount) {
			return new Mod(attribute, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
	}

	/** The abilities, each with its cooldown (seconds). The first few are existing left-mouse holds in Jaymo's Powers, or the engulfing key. */
	public enum Move {
		NONE(0), FROSTBIND(0), THUNDERCLAP(0), SUNFLARE(0), STRETCH(0), ENGULF(0),
		SHADOWMELD(45), TREMORSENSE(30), FORGE_BLESSING(60), SHIELD_WALL(40), RUNE_OF_WARDING(60), MOUNTAIN_LEAP(20), ENDER_STEP(20),
		FIRE_BREATH(30), FROST_BREATH(30), TERRA_QUAKE(30), TIDAL_BREATH(40), ROOT_SNARE(35), WAR_CRY(60), SECOND_WIND(60),
		ARCANE_OVERFLOW(75), STROKE_OF_FORTUNE(120), MESSENGERS_DASH(15), UNBREAKABLE_STAND(60), HALO_PULSE(45),
		FERAL_SPRINT(30), WEB_SNARE(25), WIND_BURST(25), HOWL(60), POUNCE(15), FOXFIRE(40), SHED_SKIN(60),
		GRAVE_CHILL(35), UNDYING_HUNGER(40), CONSCRIPT_THE_DEAD(60), SPECTRAL_PHASE(60), SOUL_HARVEST(30),
		VERDANT_BLOOM(45), MIRROR_SHIFT(20), PHASE_SHIFT(30), SIRENS_CHARM(45), FAERIE_BARGAIN(45),
		ARCANE_REFLEX(25), MOONLIT_VEIL(40), BLOOD_FRENZY(60), STORM_BREATH(30), ACID_BREATH(30), HORN_CHARGE(25),
		// (Cogtail picks) a Cogtail's parts run past their limit for a few seconds, then run hot (Cogtails)
		OVERCLOCK(45);

		public final int cooldown;

		Move(int cooldown) {
			this.cooldown = cooldown;
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		/**
		 * Held on left mouse in Jaymo's Powers (or the heritage key's own engulfing), not cast on the heritage key here.
		 * (Andy 2026-12-13) Frostbind, Thunderclap and Sunflare are no longer held: {@link #press} sends them on to the ice
		 * prison and to Powers' {@code HeritageMoves#cast}. Villagers still don't cast these ({@link #castNpc}).
		 */
		public boolean existing() {
			return this == FROSTBIND || this == THUNDERCLAP || this == SUNFLARE || this == STRETCH || this == ENGULF;
		}
	}

	/** The passives and the weaknesses. {@code mods}: the plain attribute ones; the rest are done in the hooks below. */
	public enum Perk {
		NONE,
		// attributes (gifts, then flaws)
		LUCKY(Mod.add(Attributes.LUCK, 1.0)), SWIFT(Mod.share(Attributes.MOVEMENT_SPEED, 0.04)), STURDY(Mod.add(Attributes.KNOCKBACK_RESISTANCE, 0.25)),
		TOUGH(Mod.add(Attributes.ARMOR, 2.0)), FEATHERFALL(Mod.add(Attributes.SAFE_FALL_DISTANCE, 6.0)), GHOSTLY(Mod.add(Attributes.SAFE_FALL_DISTANCE, 20.0)),
		QUICK_HANDS(Mod.share(Attributes.ATTACK_SPEED, 0.10)), SNEAKY(Mod.share(Attributes.SNEAKING_SPEED, 0.3)),
		SOFT(Mod.add(Attributes.ARMOR, -1.0)), HEAVY_FOOTED(Mod.share(Attributes.MOVEMENT_SPEED, -0.04)), FRAIL(Mod.add(Attributes.MAX_HEALTH, -4.0)),
		HOLLOW_BONES(Mod.add(Attributes.MAX_HEALTH, -2.0)), GLASS_CANNON(Mod.add(Attributes.MAX_HEALTH, -6.0)), HOLLOW_SELF(Mod.add(Attributes.ARMOR, -3.0)),
		BRITTLE(Mod.add(Attributes.MAX_HEALTH, -2.0)), SPIRIT_FRAIL(Mod.add(Attributes.MAX_HEALTH, -4.0)),
		// hooks
		NIGHT_EYES, DEEP_EYES, MOONSIGHT, GLACIAL, ICE_SCALES, POISON_PROOF, VENOM, ARCHER, BLOODSCENT, SOUL_TAKER, NINE_LIVES, PHOTOSYNTH, AQUATIC,
		GOSSAMER, WARDED, UNDEAD_STOMACH,
		// (Andy's nanite picks B6, Q3) the Swarm's: an iron ingot pressed in mends them; no food or water, minerals for the swarm (Swarms)
		IRON_MEND, MINERAL_DIET,
		FIRE_FRAIL, TRIPLE_FIRE, COLD_IRON, SUN_WEAK, SUN_HOLY, SUN_DECAY, HATES_WATER, COLD_BLOODED, BOUND_TO_WATER, LANDBOUND, HEAVY_WATER,
		WET_GROUNDED, HALF_HEALING, LESS_HEALING, RAVENOUS, HUNGRY, STORM_SCALES,
		// (Cogtail picks) fits parts like a skilled Tinkerer and takes more strain (Cogtails); steel that carries lightning
		TINKER_HANDS, CONDUCTIVE;

		public final Mod[] mods;

		Perk(Mod... mods) {
			this.mods = mods;
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** A kit: its ability, its gift, its flaw. */
	public record Kit(Move move, Perk gift, Perk flaw) {
		boolean has(Perk perk) {
			return this.gift == perk || this.flaw == perk;
		}
	}

	private static final Map<Heritage.Kind, Kit> KINDS = new EnumMap<>(Heritage.Kind.class);
	private static final Map<HeritageVariants.Variant, Kit> LOOKS = new EnumMap<>(HeritageVariants.Variant.class);

	private static void kind(Heritage.Kind kind, Move move, Perk gift, Perk flaw) {
		KINDS.put(kind, new Kit(move, gift, flaw));
	}

	private static void look(HeritageVariants.Variant look, Move move, Perk gift, Perk flaw) {
		LOOKS.put(look, new Kit(move, gift, flaw));
	}

	static {
		// the heritages (their nearest Runic race, docs/Races-Plan.md)
		kind(Heritage.Kind.HEARTLANDER, Move.STROKE_OF_FORTUNE, Perk.LUCKY, Perk.SOFT);
		kind(Heritage.Kind.STONEBORN, Move.SHIELD_WALL, Perk.NONE, Perk.NONE);
		kind(Heritage.Kind.TIDEBORN, Move.TIDAL_BREATH, Perk.NONE, Perk.LANDBOUND);
		kind(Heritage.Kind.ELVEN, Move.ARCANE_REFLEX, Perk.QUICK_HANDS, Perk.FRAIL);
		kind(Heritage.Kind.SYLVAN, Move.ROOT_SNARE, Perk.NONE, Perk.NONE);
		kind(Heritage.Kind.VERDANT, Move.STRETCH, Perk.NONE, Perk.NONE);
		kind(Heritage.Kind.EMBERBORN, Move.FORGE_BLESSING, Perk.NONE, Perk.HEAVY_WATER);
		kind(Heritage.Kind.FROSTBORN, Move.FROSTBIND, Perk.GLACIAL, Perk.FIRE_FRAIL);
		kind(Heritage.Kind.NIGHTBORN, Move.SHADOWMELD, Perk.NIGHT_EYES, Perk.NONE);
		kind(Heritage.Kind.WARRIORBORN, Move.WAR_CRY, Perk.NONE, Perk.NONE);
		// (0.7.490) every heritage has a flaw: the Earthling's body needs more feeding than a blooded one's
		kind(Heritage.Kind.EARTHLING, Move.SECOND_WIND, Perk.NONE, Perk.HUNGRY);
		kind(Heritage.Kind.STORMBORN, Move.THUNDERCLAP, Perk.NONE, Perk.WET_GROUNDED);
		kind(Heritage.Kind.DAWNBORN, Move.SUNFLARE, Perk.NONE, Perk.NONE);
		kind(Heritage.Kind.ENDBORN, Move.ENDER_STEP, Perk.NONE, Perk.NONE);
		kind(Heritage.Kind.DRAGONBLOOD, Move.FIRE_BREATH, Perk.NONE, Perk.NONE);
		kind(Heritage.Kind.DEEPBORN, Move.TREMORSENSE, Perk.DEEP_EYES, Perk.NONE);
		// (0.7.490) the Divine-born never hunger, so theirs is a softer skin
		kind(Heritage.Kind.DIVINE, Move.HALO_PULSE, Perk.NONE, Perk.SOFT);
		kind(Heritage.Kind.BIOBUILT, Move.ENGULF, Perk.NONE, Perk.NONE);
		kind(Heritage.Kind.RUBBERFOLK, Move.ENGULF, Perk.NONE, Perk.NONE);
		kind(Heritage.Kind.BEASTFOLK, Move.FERAL_SPRINT, Perk.SWIFT, Perk.HUNGRY);
		kind(Heritage.Kind.HOLLOW, Move.GRAVE_CHILL, Perk.UNDEAD_STOMACH, Perk.LESS_HEALING);
		// the illagers' blood: no move; its gift (axes, crossbows, the tongue) and flaw (golems, guards) are IllagerBlood's
		kind(Heritage.Kind.ILLAGER, Move.NONE, Perk.NONE, Perk.NONE);
		// (Andy's nanite picks B6, Q3) the Swarm's move is its nanites (Jaymo's Powers' power wheel)
		kind(Heritage.Kind.SWARM, Move.NONE, Perk.IRON_MEND, Perk.MINERAL_DIET);
		// the Hornkin: the horn charge; their gift and flaw (fire's half harm, the Nether sickness) are HornkinBlood's
		kind(Heritage.Kind.HORNKIN, Move.HORN_CHARGE, Perk.NONE, Perk.NONE);
		// the Solmeri: no move; gifts and flaws are their golden arms' (Gravitas, whose All of It is on the heritage key)
		kind(Heritage.Kind.SOLMERI, Move.NONE, Perk.NONE, Perk.NONE);
		// the looks with a race of their own
		// (0.7.490) the look's own +3% speed is its gift: no second SWIFT on top
		look(HeritageVariants.Variant.SUNFRECKLED, Move.MESSENGERS_DASH, Perk.NONE, Perk.HUNGRY);
		look(HeritageVariants.Variant.SKYMARKED, Move.UNBREAKABLE_STAND, Perk.STURDY, Perk.HEAVY_FOOTED);
		look(HeritageVariants.Variant.OBSIDIAN, Move.RUNE_OF_WARDING, Perk.WARDED, Perk.NONE);
		look(HeritageVariants.Variant.MAGMAVEIN, Move.MOUNTAIN_LEAP, Perk.FEATHERFALL, Perk.NONE);
		// (0.7.490) the Terra drake's matching weakness: earth-heavy, slow on its feet
		look(HeritageVariants.Variant.GOLDSCALE, Move.TERRA_QUAKE, Perk.STURDY, Perk.HEAVY_FOOTED);
		look(HeritageVariants.Variant.RIMEWYRM, Move.FROST_BREATH, Perk.ICE_SCALES, Perk.FIRE_FRAIL);
		// a dragon's blood: its breath, its resistance and its weakness (fire's is the base; frost, storm and acid have their own)
		look(HeritageVariants.Variant.STORMWYRM, Move.STORM_BREATH, Perk.STORM_SCALES, Perk.WET_GROUNDED);
		look(HeritageVariants.Variant.VENOMSCALE, Move.ACID_BREATH, Perk.POISON_PROOF, Perk.COLD_BLOODED);
		look(HeritageVariants.Variant.INKMARKED, Move.ARCANE_OVERFLOW, Perk.WARDED, Perk.FRAIL);
		look(HeritageVariants.Variant.DRYAD, Move.VERDANT_BLOOM, Perk.PHOTOSYNTH, Perk.TRIPLE_FIRE);
		look(HeritageVariants.Variant.CHANGELING, Move.MIRROR_SHIFT, Perk.SNEAKY, Perk.HOLLOW_SELF);
		look(HeritageVariants.Variant.SPRITE, Move.PHASE_SHIFT, Perk.GOSSAMER, Perk.GLASS_CANNON);
		look(HeritageVariants.Variant.NYMPH, Move.SIRENS_CHARM, Perk.AQUATIC, Perk.BOUND_TO_WATER);
		look(HeritageVariants.Variant.FAERIE, Move.FAERIE_BARGAIN, Perk.LUCKY, Perk.COLD_IRON);
		look(HeritageVariants.Variant.HIGHELF, Move.ARCANE_REFLEX, Perk.QUICK_HANDS, Perk.FRAIL);
		look(HeritageVariants.Variant.MOONELF, Move.MOONLIT_VEIL, Perk.MOONSIGHT, Perk.SUN_WEAK);
		look(HeritageVariants.Variant.BLOODELF, Move.BLOOD_FRENZY, Perk.BLOODSCENT, Perk.LESS_HEALING);
		look(HeritageVariants.Variant.ARACHNID, Move.WEB_SNARE, Perk.VENOM, Perk.FIRE_FRAIL);
		look(HeritageVariants.Variant.AVIAN, Move.WIND_BURST, Perk.FEATHERFALL, Perk.HOLLOW_BONES);
		look(HeritageVariants.Variant.CANINE, Move.HOWL, Perk.SWIFT, Perk.RAVENOUS);
		look(HeritageVariants.Variant.FELINE, Move.POUNCE, Perk.NINE_LIVES, Perk.HATES_WATER);
		look(HeritageVariants.Variant.KITSUNE, Move.FOXFIRE, Perk.LUCKY, Perk.SPIRIT_FRAIL);
		look(HeritageVariants.Variant.SERPEN, Move.SHED_SKIN, Perk.POISON_PROOF, Perk.COLD_BLOODED);
		// the Scalebound, the sellswords' kin: a lizard's shed skin, a bowman's aim, a lizard's cold blood
		look(HeritageVariants.Variant.SCALEBOUND, Move.SHED_SKIN, Perk.ARCHER, Perk.COLD_BLOODED);
		look(HeritageVariants.Variant.ZOMBIE, Move.UNDYING_HUNGER, Perk.TOUGH, Perk.SUN_DECAY);
		look(HeritageVariants.Variant.SKELETON, Move.CONSCRIPT_THE_DEAD, Perk.ARCHER, Perk.BRITTLE);
		look(HeritageVariants.Variant.WRAITH, Move.SPECTRAL_PHASE, Perk.GHOSTLY, Perk.SUN_HOLY);
		look(HeritageVariants.Variant.REAPER, Move.SOUL_HARVEST, Perk.SOUL_TAKER, Perk.HALF_HEALING);
		// (Cogtail picks) all three of the Frostborn's Cogtail looks: Overclock, a tinker's hands, conductive steel
		look(HeritageVariants.Variant.COGTAIL_LIGHT, Move.OVERCLOCK, Perk.TINKER_HANDS, Perk.CONDUCTIVE);
		look(HeritageVariants.Variant.COGTAIL, Move.OVERCLOCK, Perk.TINKER_HANDS, Perk.CONDUCTIVE);
		look(HeritageVariants.Variant.COGTAIL_FULL, Move.OVERCLOCK, Perk.TINKER_HANDS, Perk.CONDUCTIVE);
	}

	/** Static attributes the kits touch (each gets a modifier per operation, set or taken off together). */
	private static final List<Holder<Attribute>> TRACKED = List.of(Attributes.LUCK, Attributes.MOVEMENT_SPEED, Attributes.KNOCKBACK_RESISTANCE,
		Attributes.ARMOR, Attributes.SAFE_FALL_DISTANCE, Attributes.ATTACK_SPEED, Attributes.SNEAKING_SPEED, Attributes.MAX_HEALTH);

	/**
	 * Per player: when the ability is ready again (game time), and the windows the abilities open. (0.7.490) {@code READY} and
	 * {@code LIVED} outlast a logout, so a relog doesn't reset a cooldown.
	 */
	/** Synced while an awakened Emberborn's Forge Blessing is up: Heavy Water stops slowing/sinking them on both sides. */
	public static final AttachmentType<Boolean> STEAM_STRIDE = AttachmentRegistry.create(JaymosKingdoms.id("steam_stride"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Synced to an awakened Nightborn while Shadowmeld is up: Darkvision reaches twice as far. */
	public static final AttachmentType<Boolean> MELD_VISION = AttachmentRegistry.create(JaymosKingdoms.id("meld_vision"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	private static final Map<UUID, Long> READY = new HashMap<>();
	private static final Map<UUID, Long> PHASED = new HashMap<>(), REFLEX = new HashMap<>(), POUNCED = new HashMap<>(), LIVED = new HashMap<>(), LAST_WET = new HashMap<>();
	private static final Map<UUID, Long> SHIELD_WALL_UNTIL = new HashMap<>(), DOUBLE_LEAP_UNTIL = new HashMap<>(), HUNGER_PAUSED = new HashMap<>(),
		FORGE_BLESSING_UNTIL = new HashMap<>(), HEARTLANDER_CRIT_LAST = new HashMap<>();
	/** Last Blood Awakening state applied to each player's static kit attributes, so learning or respec refreshes them at once. */
	private static final Map<UUID, Boolean> AWAKENED_ATTRS = new HashMap<>();
	/** Nightborn Shadowmeld window: {@code {untilGameTime, killHalvedFlag}}. */
	private static final Map<UUID, long[]> MELDED_UNTIL = new HashMap<>();
	private static final Map<UUID, long[]> STEAL = new HashMap<>();
	private static final Map<UUID, Float> HEALTH = new HashMap<>();
	/** Obsidian awakened Rune of Warding ground circle: protects allies and rewinds explosion block damage inside it. */
	private record ObsidianWard(ServerLevel level, UUID owner, Vec3 at, long until) {
	}

	/** One block recorded from an explosion inside an Obsidian ward, waiting to rewind back into place. */
	private record RewindBlock(ServerLevel level, BlockPos pos, BlockState state, long restoreAt) {
	}

	private static final Map<UUID, ObsidianWard> OBSIDIAN_WARDS = new HashMap<>();
	private static final List<RewindBlock> WARD_REWINDS = new ArrayList<>();

	/** A patch of ground an awakened dragon's breath left behind: burning ({@code acid} false) or an acid pool. */
	private record GroundPatch(ServerLevel level, UUID owner, Vec3 at, double radius, boolean acid, long until) {
	}

	private static final List<GroundPatch> GROUND_PATCHES = new ArrayList<>();

	/** An awakened Dryad's bloom: the land round {@code at} keeps quickening until {@code until}. */
	private record Quickening(ServerLevel level, BlockPos at, long until) {
	}

	private static final List<Quickening> QUICKENINGS = new ArrayList<>();
	/** A Scalebound fresh from shedding: their aim is keen until this game time. */
	private static final Map<UUID, Long> KEEN_AIM = new HashMap<>();

	/**
	 * Ore an awakened Deepborn feels through stone: glowing outlines only that player's client is sent ({@code ids}, one per
	 * block in {@code at}; 0 once taken off), all taken off at {@code until}.
	 */
	private record OreGlow(UUID player, ServerLevel level, int[] ids, BlockPos[] at, long until) {
	}

	private static final List<OreGlow> ORE_GLOWS = new ArrayList<>();
	/** The risen skeletons (id → its caller and the game time it falls) and where to find them. */
	private record Conscript(ServerLevel level, UUID owner, long until) {
	}

	private static final Map<UUID, Conscript> CONSCRIPTS = new HashMap<>();
	/** (0.7.490) The scoreboard tag on a risen skeleton, so one that outlives its entry is found and dropped when it loads. */
	public static final String CONSCRIPT_TAG = "jaymoskingdoms_conscript";

	private HeritageKits() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HeritageKits::tickAll);
		LootTableEvents.MODIFY_DROPS.register(HeritageKits::heartlanderLoot);
		// phased: nothing touches them; a risen skeleton never hurts a player
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (phased(entity) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				return false;
			}
			// the sun's flames on a Hollow are its sign, not more harm: the sun-rot (SUN_DECAY_TYPE) is the hurt
			if (entity instanceof ServerPlayer player && source.is(DamageTypes.ON_FIRE) && player.entityTags().contains(SUNBURN_TAG)) {
				return false;
			}
			Entity by = source.getEntity();
			return !(entity instanceof Player && by != null && CONSCRIPTS.containsKey(by.getUUID()));
		});
		// (0.7.490) venom, the pounce and lifesteal: only for a blow that got through
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			landed(entity, source, taken, blocked);
			reflexed(entity, source, taken, blocked);
			heartlanderCrit(entity, source, taken, blocked);
		});
		// Nine Lives: the Feline gets up at one health, now and then
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			// (0.7.490) a risen skeleton cut down crumbles: no bones, arrows or experience for its caller to farm
			if (entity.entityTags().contains(CONSCRIPT_TAG)) {
				dismiss(entity.getUUID());
				CONSCRIPTS.remove(entity.getUUID());
				entity.discard();
				return false;
			}
			return !(entity instanceof ServerPlayer player) || !nineLives(player, source);
		});
		// Soul Taker: a kill mends the Reaper; awakened Nightborn halves Shadowmeld's remaining wait on a kill while melded
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer dead) {
				// (a new life starts at full health: that is not a mend to cut)
				HEALTH.remove(dead.getUUID());
				clearAwakenedWindows(dead);
			} else {
				// (0.7.490) a dead villager's dry count goes with it
				LAST_WET.remove(entity.getUUID());
				forgetNpc(entity.getUUID());
			}
			if (source.getEntity() instanceof LivingEntity killer && killer != entity && killer.isAlive()) {
				Kit kit = kit(killer);
				if (kit != null && kit.has(Perk.SOUL_TAKER)) {
					killer.heal(awake(killer) ? SOUL_TAKER_AWAKENED_HEAL : SOUL_TAKER_HEAL);
					if (killer.level() instanceof ServerLevel level) {
						level.sendParticles(ParticleTypes.SOUL, killer.getX(), killer.getY(0.6), killer.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
					}
				}
				if (killer instanceof ServerPlayer sp && TreeLocks.awakened(sp) && sp.level() instanceof ServerLevel level) {
					nightbornKill(sp, level);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			// (0.7.490) READY and LIVED stay: cooldowns run on through a relog
			PHASED.remove(id);
			REFLEX.remove(id);
			POUNCED.remove(id);
			LAST_WET.remove(id);
			STEAL.remove(id);
			HEALTH.remove(id);
			HEARTLANDER_CRIT_LAST.remove(id);
			if (DOUBLE_LEAP_UNTIL.remove(id) != null) {
				READY.put(id, handler.player.level().getGameTime() + doubleWait(handler.player));
			}
			ORE_GLOWS.removeIf(g -> g.player().equals(id));
			KEEN_AIM.remove(id);
			HUNGER_PAUSED.remove(id);
			OBSIDIAN_WARDS.remove(id);
			AWAKENED_ATTRS.remove(id);
			clearAwakenedWindows(handler.player);
		});
		// (0.7.490) an unloaded villager's dry count is dropped (a player's is kept until they log off)
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (!(entity instanceof ServerPlayer)) {
				LAST_WET.remove(entity.getUUID());
				// and the windows a villager's own ability opened (NpcKits)
				forgetNpc(entity.getUUID());
			}
		});
		// (0.7.490) a risen skeleton left behind in an unloaded chunk (or saved over a restart) falls when it loads again
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(CONSCRIPT_TAG) && !CONSCRIPTS.containsKey(entity.getUUID())) {
				entity.discard();
			}
			// (Patch 4) a keen-eyed Scalebound's arrow flies truer: most of the bow's scatter is taken out of it
			if (entity instanceof AbstractArrow arrow && arrow.tickCount == 0 && arrow.getOwner() instanceof ServerPlayer shooter && keenAim(shooter)) {
				Vec3 v = arrow.getDeltaMovement();
				double speed = v.length();
				if (speed > 0.1) {
					Vec3 aim = shooter.getLookAngle().scale(speed);
					arrow.setDeltaMovement(aim.add(v.subtract(aim).scale(AIM_SPREAD)));
					arrow.syncVelocity = true;
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID id : new ArrayList<>(CONSCRIPTS.keySet())) {
				dismiss(id);
			}
			CONSCRIPTS.clear();
			flushWardRewinds();
			OBSIDIAN_WARDS.clear();
			SHIELD_WALL_UNTIL.clear();
			DOUBLE_LEAP_UNTIL.clear();
			HUNGER_PAUSED.clear();
			FORGE_BLESSING_UNTIL.clear();
			MELDED_UNTIL.clear();
			HEARTLANDER_CRIT_LAST.clear();
			AWAKENED_ATTRS.clear();
			GROUND_PATCHES.clear();
			ORE_GLOWS.clear();
			QUICKENINGS.clear();
			KEEN_AIM.clear();
		});
	}

	// ---- whose kit ---------------------------------------------------------------------------------------------------

	/** The kit of {@code entity} (a player's or a villager's heritage and look), or null: no heritage, or a brood. */
	public static @Nullable Kit kit(Entity entity) {
		Heritage.Kind kind = VillagerHeritage.of(entity);
		if (kind == null) {
			return null;
		}
		HeritageVariants.Variant look = HeritageVariants.of(entity);
		Kit own = look == null || look.heritage != kind ? null : LOOKS.get(look);
		return own != null ? own : KINDS.get(kind);
	}

	/** The kit of {@code kind}'s look {@code look} (null: the first look), for the heritage card. */
	public static @Nullable Kit kit(Heritage.Kind kind, HeritageVariants.@Nullable Variant look) {
		Kit own = look == null || look.heritage != kind ? null : LOOKS.get(look);
		return own != null ? own : KINDS.get(kind);
	}

	/** The card rows of a kit: its ability, its gift, its flaw (keys end in {@code .move}, {@code .gift}, {@code .flaw}). */
	public static List<Component> card(@Nullable Kit kit) {
		List<Component> out = new ArrayList<>();
		if (kit == null) {
			return out;
		}
		if (kit.move != Move.NONE) {
			String how = kit.move == Move.ENGULF ? "engulf" : kit.move == Move.WAR_CRY ? "sneak" : kit.move == Move.STRETCH ? "hold" : "key";
			out.add(Component.translatable("kit.jaymoskingdoms.card.move." + how, Component.translatable("kit.jaymoskingdoms.move." + kit.move.key()),
				Component.translatable("kit.jaymoskingdoms.move." + kit.move.key() + ".desc")));
		}
		if (kit.gift != Perk.NONE) {
			out.add(Component.translatable("kit.jaymoskingdoms.card.gift", Component.translatable("kit.jaymoskingdoms.perk." + kit.gift.key())));
		}
		if (kit.flaw != Perk.NONE) {
			out.add(Component.translatable("kit.jaymoskingdoms.card.flaw", Component.translatable("kit.jaymoskingdoms.perk." + kit.flaw.key())));
		}
		return out;
	}

	// ---- attributes (players and villagers) -------------------------------------------------------------------------

	/** Puts the kit's plain attribute changes on {@code entity}, and takes any other's off. */
	public static void attributes(LivingEntity entity) {
		Kit kit = kit(entity);
		boolean awakened = awake(entity);
		for (Holder<Attribute> attribute : TRACKED) {
			for (AttributeModifier.Operation op : new AttributeModifier.Operation[] {AttributeModifier.Operation.ADD_VALUE, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL}) {
				double amount = 0.0;
				if (kit != null) {
					for (Perk perk : new Perk[] {kit.gift, kit.flaw}) {
						for (Mod m : perk.mods) {
							if (m.attribute().equals(attribute) && m.operation() == op) {
								double val = m.amount();
								if (awakened) {
									// Blood Awakening per-blood attribute adjustments (Patch 1)
									if (perk == Perk.LUCKY && kit.move == Move.STROKE_OF_FORTUNE && attribute.equals(Attributes.LUCK)) {
										val += HEARTLANDER_AWAKENED_LUCK;
									} else if (perk == Perk.HEAVY_FOOTED && kit.move == Move.UNBREAKABLE_STAND) {
										val *= HEAVY_FOOTED_AWAKENED_SHARE;
									} else if (perk == Perk.FRAIL && kit.move == Move.ARCANE_OVERFLOW) {
										val *= FRAIL_AWAKENED_SHARE;
									} else if (perk == Perk.SOFT && kit.move == Move.HALO_PULSE) {
										// (Patch 2) the Divine's softer skin, half as soft
										val *= SOFT_AWAKENED_SHARE;
									} else if (perk == Perk.HEAVY_FOOTED && kit.move == Move.TERRA_QUAKE) {
										// (Patch 2) the Goldscale's heavy feet, half as heavy
										val *= GOLDSCALE_HEAVY_SHARE;
									} else if (perk == Perk.HOLLOW_SELF) {
										// (Patch 3) the Changeling's hollow self, half as hollow
										val *= HOLLOW_SELF_SHARE;
									} else if (perk == Perk.FRAIL && kit.move == Move.ARCANE_REFLEX || perk == Perk.GLASS_CANNON || perk == Perk.HOLLOW_BONES
										|| perk == Perk.SPIRIT_FRAIL || perk == Perk.BRITTLE) {
										// (Patches 3-5) the high elf's, the sprite's, the avian's, the kitsune's and the skeleton's thin bodies, half as thin
										val *= MAX_HEALTH_FLAW_SHARE;
									}
								}
								amount += val;
							}
						}
					}
				}
				put(entity, attribute, KIT_ID + path(attribute) + (op == AttributeModifier.Operation.ADD_VALUE ? "_add" : "_share"), amount, op);
			}
		}
		if (entity.getHealth() > entity.getMaxHealth()) {
			entity.setHealth(entity.getMaxHealth());
		}
	}

	private static String path(Holder<Attribute> attribute) {
		return attribute.unwrapKey().map(k -> k.identifier().getPath()).orElse("x").replace('.', '_');
	}

	private static void put(LivingEntity entity, Holder<Attribute> attribute, String id, double amount, AttributeModifier.Operation op) {
		AttributeInstance instance = entity.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		Identifier key = JaymosKingdoms.id(id);
		if (amount == 0.0) {
			instance.removeModifier(key);
		} else {
			instance.addOrUpdateTransientModifier(new AttributeModifier(key, amount, op));
		}
	}

	// ---- places ---------------------------------------------------------------------------------------------------------

	private static boolean sun(Entity e) {
		Level level = e.level();
		BlockPos pos = e.blockPosition().above();
		return level.isBrightOutside() && !shaded(e) && !level.isRainingAt(pos);
	}

	/** A roof over {@code e}'s head: what shelters the undead from the sun, and anyone from the Sun Herald's supernova. */
	public static boolean shaded(Entity e) {
		return !e.level().canSeeSky(e.blockPosition().above());
	}

	private static boolean dark(Entity e) {
		Level level = e.level();
		BlockPos pos = e.blockPosition();
		return level.getMaxLocalRawBrightness(pos) <= Heritage.DARK_LIGHT || level.isDarkOutside() && level.canSeeSky(pos);
	}

	private static boolean night(Entity e) {
		return e.level().isDarkOutside() && e.level().canSeeSky(e.blockPosition());
	}

	private static boolean cold(Entity e) {
		return e.level().getBiome(e.blockPosition()).value().getBaseTemperature() <= Heritage.COLD;
	}

	private static boolean wet(Entity e) {
		return e instanceof ServerPlayer player ? Heritage.wet(player) : e.isInWaterOrRain();
	}

	private static boolean phased(LivingEntity body) {
		Long until = PHASED.get(body.getUUID());
		return until != null && body.level().getGameTime() < until;
	}

	// ---- every second ---------------------------------------------------------------------------------------------------

	private static void tickAll(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % GOSSAMER_EVERY == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Kit kit = kit(player);
				if (kit != null && kit.has(Perk.GOSSAMER) && !player.onGround() && player.isShiftKeyDown() && !player.isInWater()) {
					player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, GOSSAMER_TICKS, 0, true, false, false));
				}
			}
			tickAwakenedWindows(server, tick);
		}
		if (tick % WARD_REWIND_STEP == 0 && !WARD_REWINDS.isEmpty()) {
			stepWardRewinds();
		}
		if (tick % 10 == 0) {
			tickGroundPatches(tick);
			tickOreGlows(server);
		}
		if (tick % 20 == 0 && !QUICKENINGS.isEmpty()) {
			tickQuickenings();
		}
		if (tick % 2 == 0 && !KEEN_AIM.isEmpty()) {
			tickKeenAim(server);
		}
		if (tick % Heritage.TICK_EVERY == 0) {
			if (!CONSCRIPTS.isEmpty()) {
				conscripts(server);
			}
			tickObsidianWards(server, tick);
			tickDoubleLeapAndHunger(server);
		}
	}

	/**
	 * Called every second from {@code Heritage.tick} for each player and from {@code VillagerHeritage.tick} for each villager:
	 * the weaknesses and passives that depend on where they stand, and (a player's) mending and sight.
	 */
	public static void tick(LivingEntity entity, int serverTick) {
		Kit kit = kit(entity);
		dynamics(entity, kit);
		if (kit == null) {
			if (entity instanceof ServerPlayer player) {
				HEALTH.remove(player.getUUID());
				if (player.removeTag(SUNBURN_TAG)) {
					player.clearFire();
				}
			}
			return;
		}
		if (kit.has(Perk.ICE_SCALES) && entity.getTicksFrozen() > 0) {
			entity.setTicksFrozen(0);
		}
		if (kit.has(Perk.CONDUCTIVE) && serverTick % Cogtails.SPARK_EVERY == 0 && entity.isInWaterOrRain()) {
			// (Cogtail picks) rain on the plates spits sparks
			Cogtails.spark(entity);
		}
		if (kit.has(Perk.POISON_PROOF) || kit.has(Perk.UNDEAD_STOMACH)) {
			entity.removeEffect(MobEffects.POISON);
			if (kit.has(Perk.UNDEAD_STOMACH)) {
				entity.removeEffect(MobEffects.HUNGER);
			}
		}
		if (!(entity instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		boolean awakened = TreeLocks.awakened(player);
		if (!Boolean.valueOf(awakened).equals(AWAKENED_ATTRS.put(player.getUUID(), awakened))) {
			attributes(player);
		}
		// (the eyes' gifts, night eyes, deep eyes and moonsight, are darkvision now: grey shapes out to 16 blocks, seen on the player's
		// own screen alone, see Darkvision; no Night Vision is given)
		if (kit.has(Perk.AQUATIC) && player.isInWater()) {
			player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, Heritage.TICK_EVERY * 3, 0, true, false, false));
			player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, Heritage.TICK_EVERY * 3, 0, true, false, false));
		}
		if (kit.has(Perk.PHOTOSYNTH) && serverTick % PHOTO_EVERY == 0 && sun(player) && player.getHealth() < player.getMaxHealth()) {
			player.heal(PHOTO_HEAL);
		}
		boolean sunburnt = kit.has(Perk.SUN_DECAY) && sun(player) && player.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && !player.isCreative()
			&& !player.isSpectator() && !player.isInWater();
		if (sunburnt) {
			// alight while in the sun, so it's plain why it hurts
			player.addTag(SUNBURN_TAG);
			player.setRemainingFireTicks(Math.max(player.getRemainingFireTicks(), SUN_FIRE_TICKS));
			if (serverTick % SUN_DECAY_EVERY == 0) {
				level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY(1.0), player.getZ(), 6, 0.3, 0.5, 0.3, 0.02);
				// (Patch 5) the sun rots an awakened Zombie half as fast
				player.hurtServer(level, level.damageSources().source(SUN_DECAY_TYPE), awakened ? SUN_DECAY_DAMAGE * 0.5F : SUN_DECAY_DAMAGE);
			}
		} else if (player.removeTag(SUNBURN_TAG)) {
			// out of the sun (shade, a hat, rain): its flames go out
			player.clearFire();
		}
		if (player.isInWaterOrRain()) {
			LAST_WET.put(player.getUUID(), level.getGameTime());
		}
		healing(player, kit);
	}

	/** The shares off blows and speed, and off swimming, that change with the weather and the land: set, or taken off, together. */
	private static void dynamics(LivingEntity entity, @Nullable Kit kit) {
		double damage = 0.0, speed = 0.0;
		boolean awakened = awake(entity);
		if (kit != null) {
			boolean sunny = kit.has(Perk.SUN_WEAK) || kit.has(Perk.SUN_HOLY) ? sun(entity) : false;
			// (Blood Awakening, Patches 3-5) awakened, the moon elf's and the wraith's sun and the feline's wet bite half as hard
			double flawShare = awakened ? SUN_WEAK_SHARE : 1.0;
			if (kit.has(Perk.SUN_WEAK) && sunny) {
				damage -= SUN_WEAK_DAMAGE * flawShare;
			}
			if (kit.has(Perk.SUN_HOLY) && sunny) {
				damage -= SUN_HOLY_DAMAGE * flawShare;
				speed -= SUN_HOLY_SPEED * flawShare;
			}
			if (kit.has(Perk.HATES_WATER) && entity.isInWaterOrRain()) {
				double wetShare = awakened ? HATES_WATER_SHARE : 1.0;
				damage -= WET_DAMAGE * wetShare;
				speed -= WET_SPEED * wetShare;
			}
			if (kit.has(Perk.COLD_BLOODED) && cold(entity)) {
				// (Patches 2 and 4) an awakened Venomscale's, Serpen's or Scalebound's cold blood bites half as hard
				double share = awakened && kit.move == Move.ACID_BREATH ? VENOM_COLD_SHARE : awakened && kit.move == Move.SHED_SKIN ? SHED_COLD_SHARE : 1.0;
				damage -= COLD_BLOOD_DAMAGE * share;
				speed -= COLD_BLOOD_SPEED * share;
			}
			if (kit.has(Perk.BOUND_TO_WATER) && dry(entity)) {
				damage -= DRY_DAMAGE;
				speed -= DRY_SPEED;
			}
			// (Patch 2) an awakened Tideborn is at ease on land the whole time it rains, roofed or not
			if (kit.has(Perk.LANDBOUND) && !wet(entity) && !(awakened && entity.level().isRaining())) {
				speed -= LAND_SPEED;
			}
			if (kit.has(Perk.HEAVY_WATER) && entity.isInWater() && !Boolean.TRUE.equals(entity.getAttached(STEAM_STRIDE))) {
				// (0.7.490) wading; the swim itself is slowed in travelInWater ({@link #heavyInWater})
				speed -= HEAVY_SPEED;
			}
			// (Blood Awakening) a Stormborn's Wet Grounded lifts in rain; an awakened Stormwyrm's is gone altogether
			if (kit.has(Perk.WET_GROUNDED) && entity.isInWater()
				&& !(awakened && (entity.level().isRaining() || kit.move == Move.STORM_BREATH))) {
				damage -= GROUNDED_DAMAGE;
			}
			if (kit.has(Perk.MOONSIGHT) && night(entity)) {
				speed += MOON_SPEED * Heritage.grow(entity);
			}
		}
		put(entity, Attributes.ATTACK_DAMAGE, KIT_ID + "place_damage", damage, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		put(entity, Attributes.MOVEMENT_SPEED, KIT_ID + "place_speed", speed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	/** (0.7.500) Whether {@code entity} is cold-blooded (the Serpen): Kitchen's body heat never overheats them ({@link KitchenCompat}). */
	public static boolean coldBlooded(LivingEntity entity) {
		Kit kit = kit(entity);
		return kit != null && kit.has(Perk.COLD_BLOODED);
	}

	/**
	 * (0.7.490) Whether {@code entity} is heavy in water (the Emberborn's flaw): read on both sides, from the synced heritage, by
	 * {@code mixin.heritage.LivingEntityHeavyWaterMixin} after each tick's swim.
	 */
	public static boolean heavyInWater(LivingEntity entity) {
		if (Boolean.TRUE.equals(entity.getAttached(STEAM_STRIDE))) {
			return false;
		}
		Kit kit = kit(entity);
		return kit != null && kit.has(Perk.HEAVY_WATER);
	}

	/** A bound-to-water one who's been out of water and rain for {@link #DRY_LIMIT_TICKS} (a villager's count starts when it's loaded). */
	private static boolean dry(LivingEntity entity) {
		if (entity.isInWaterOrRain()) {
			// (0.7.490) wetting restarts the count for villagers too, not only players
			LAST_WET.put(entity.getUUID(), entity.level().getGameTime());
			return false;
		}
		Long last = LAST_WET.get(entity.getUUID());
		if (last == null) {
			LAST_WET.put(entity.getUUID(), entity.level().getGameTime());
			return false;
		}
		// (Patch 3) an awakened Nymph lasts twice as long away from water
		long limit = awake(entity) ? (long) DRY_LIMIT_TICKS * DRY_AWAKENED_FACTOR : DRY_LIMIT_TICKS;
		return entity.level().getGameTime() - last > limit;
	}

	/** Healing taken at less than its worth (the Reaper's, the Blood elf's, the Hollow's): the gain since last second is cut. */
	private static void healing(ServerPlayer player, Kit kit) {
		float factor = kit.has(Perk.HALF_HEALING) ? HALF_HEALING : kit.has(Perk.LESS_HEALING) ? LESS_HEALING : 1.0F;
		if (kit.has(Perk.HALF_HEALING) && TreeLocks.awakened(player)) {
			// (Patch 5) an awakened Reaper heals at the Hollow's three quarters, not half
			factor = LESS_HEALING;
		}
		Float last = HEALTH.get(player.getUUID());
		float now = player.getHealth();
		if (factor < 1.0F && last != null && player.isAlive() && now > last + 0.05F && now < player.getMaxHealth() + 0.001F) {
			now = last + (now - last) * factor;
			player.setHealth(now);
		}
		HEALTH.put(player.getUUID(), now);
	}

	/** After a blow, so the damage taken isn't read as healing's loss next second. */
	static void settle(ServerPlayer player) {
		if (HEALTH.containsKey(player.getUUID())) {
			HEALTH.put(player.getUUID(), player.getHealth());
		}
	}

	// ---- hunger -----------------------------------------------------------------------------------------------------------

	/** The factor on {@code player}'s hunger drain from their kit. */
	static float hunger(ServerPlayer player) {
		Kit kit = kit(player);
		if (kit == null) {
			return 1.0F;
		}
		float f = 1.0F;
		if (kit.has(Perk.RAVENOUS)) {
			// (Patch 4) an awakened Canine's hunger is less ravenous
			f *= TreeLocks.awakened(player) ? RAVENOUS_AWAKENED_HUNGER : RAVENOUS_HUNGER;
		}
		if (kit.has(Perk.HUNGRY)) {
			Long paused = HUNGER_PAUSED.get(player.getUUID());
			if (paused == null || player.level().getGameTime() >= paused) {
				f *= HUNGRY_HUNGER;
			}
		}
		if (kit.has(Perk.UNDEAD_STOMACH)) {
			f *= Heritage.saving(player, STOMACH_HUNGER);
		}
		if (kit.has(Perk.BOUND_TO_WATER) && dry(player)) {
			f *= DRY_HUNGER;
		}
		return f;
	}

	// ---- blows -------------------------------------------------------------------------------------------------------------

	/** What {@code target} takes from {@code source} given its kit's flaws and gifts (from {@code Heritage.dealt}). */
	/** Whether a Dragonblood look breathes a breath of its own kind of dragon (frost, storm or acid), not the fire its blood began with. */
	public static boolean ownBreath(HeritageVariants.@org.jspecify.annotations.Nullable Variant v) {
		return v == HeritageVariants.Variant.RIMEWYRM || v == HeritageVariants.Variant.STORMWYRM || v == HeritageVariants.Variant.VENOMSCALE;
	}

	static float taken(LivingEntity target, DamageSource source, float amount) {
		Kit kit = kit(target);
		if (kit == null) {
			return amount;
		}
		boolean fire = source.is(DamageTypeTags.IS_FIRE);
		boolean magic = source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC);
		if (fire && kit.has(Perk.FIRE_FRAIL)) {
			if (target instanceof ServerPlayer p && Heritage.is(p, Heritage.Kind.FROSTBORN) && TreeLocks.awakened(p)
				&& (FrostPrison.active(p) || p.entityTags().contains(FROST_BEAMING_TAG) || p.getTicksFrozen() > 0)) {
				amount *= FROST_AWAKENED_FIRE_TAKEN;
			} else if (kit.move == Move.FROST_BREATH && awake(target)) {
				// (Patch 2) an awakened Rimewyrm's scales take fire less badly
				amount *= RIMEWYRM_FIRE_TAKEN;
			} else {
				amount *= FIRE_FRAIL_TAKEN;
			}
		}
		if (fire && kit.has(Perk.TRIPLE_FIRE)) {
			amount *= TRIPLE_FIRE_TAKEN;
		}
		if (kit.has(Perk.STORM_SCALES) && source.is(DamageTypeTags.IS_LIGHTNING)) {
			amount *= STORM_SCALES_TAKEN;
		}
		if (kit.has(Perk.CONDUCTIVE) && source.is(DamageTypeTags.IS_LIGHTNING)) {
			// (Cogtail picks) steel carries it, wet steel more so
			amount *= target.isInWaterOrRain() ? Cogtails.WET_LIGHTNING_TAKEN : Cogtails.LIGHTNING_TAKEN;
		}
		boolean awake = awake(target);
		if (kit.has(Perk.COLD_IRON) && ironBlow(source)) {
			// (Patch 3) cold iron burns an awakened Faerie less
			amount *= awake ? FAERIE_IRON_TAKEN : COLD_IRON_TAKEN;
		}
		if (magic && kit.has(Perk.WARDED)) {
			amount *= Heritage.saving(target, WARDED_TAKEN);
		}
		if (magic && kit.has(Perk.SPIRIT_FRAIL)) {
			amount *= SPIRIT_MAGIC_TAKEN;
		}
		if (kit.has(Perk.GLACIAL) && (cold(target) || target.getTicksFrozen() > 0)) {
			amount *= Heritage.saving(target, GLACIAL_TAKEN);
		}
		if (kit.has(Perk.HOLLOW_BONES) && !awake) {
			// (Patch 4) an awakened Avian's bones are hollow no more
			amount *= BONES_TAKEN;
		}
		if (kit.has(Perk.GLASS_CANNON)) {
			amount *= GLASS_TAKEN;
		}
		if (kit.has(Perk.BRITTLE) && (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.IS_EXPLOSION))) {
			// (Patch 5) an awakened Skeleton's bones shatter less: half the extra
			amount *= awake ? 1.0F + (BRITTLE_TAKEN - 1.0F) * 0.5F : BRITTLE_TAKEN;
		}
		if (kit.has(Perk.SUN_HOLY) && source.getEntity() != null && holy(source.getEntity())) {
			// (Patch 5) the holy burn an awakened Wraith half as much more
			amount *= awake ? 1.0F + (HOLY_TAKEN - 1.0F) * 0.5F : HOLY_TAKEN;
		}
		{
			// (a villager's Arcane Reflex too, NpcKits)
			Long until = REFLEX.get(target.getUUID());
			if (until != null && target.level().getGameTime() < until) {
				// (0.7.490) only the factor here: the shove is for a blow that lands (reflexed); (Patch 3) less still for an awakened high elf
				amount *= awake ? REFLEX_AWAKENED_TAKEN : REFLEX_TAKEN;
			}
		}
		return amount;
	}

	/** A blow struck by {@code striker} at {@code target}: its kit's gifts and flaws, and the windows its abilities opened. */
	static float dealt(LivingEntity striker, LivingEntity target, DamageSource source, float amount) {
		Kit kit = kit(striker);
		if (kit == null) {
			return amount;
		}
		if (kit.has(Perk.GLASS_CANNON)) {
			amount *= Heritage.boost(striker, GLASS_DEALT);
		}
		if (kit.has(Perk.BLOODSCENT) && target.getHealth() < target.getMaxHealth() * 0.5F) {
			amount *= Heritage.boost(striker, BLOODSCENT_DEALT);
		}
		if (kit.has(Perk.ARCHER) && source.is(DamageTypeTags.IS_PROJECTILE)) {
			// (Patch 4) a Scalebound fresh from shedding shoots keener
			amount *= Heritage.boost(striker, keenAim(striker) ? AIM_DEALT : ARCHER_DEALT);
		}
		if (melee(striker, target, source)) {
			// (0.7.490) only the factor here: the pounce is spent by a blow that lands (landed)
			Long pounce = POUNCED.get(striker.getUUID());
			if (pounce != null && striker.level().getGameTime() < pounce) {
				amount *= POUNCE_DAMAGE;
			}
		}
		return amount;
	}

	private static boolean melee(LivingEntity striker, LivingEntity target, DamageSource source) {
		return striker != target && source.getEntity() == source.getDirectEntity() && source.getDirectEntity() == striker;
	}

	/**
	 * (0.7.490) A blow by {@code striker} that {@code target} has actually taken ({@code taken} after armour, past the
	 * invulnerable ticks and the shield): the venom, the pounce spent, and the lifesteal on what got through.
	 */
	private static void landed(LivingEntity target, DamageSource source, float taken, boolean blocked) {
		if (blocked || taken <= 0.0F || !(source.getEntity() instanceof LivingEntity striker) || !melee(striker, target, source)) {
			return;
		}
		Kit kit = kit(striker);
		if (kit == null) {
			return;
		}
		if (kit.has(Perk.VENOM) && target.isAlive()) {
			// (Patch 4) an awakened Arachnid's venom is stronger and longer
			boolean strong = awake(striker);
			target.addEffect(new MobEffectInstance(MobEffects.POISON, strong ? VENOM_AWAKENED_TICKS : VENOM_TICKS, strong ? VENOM_AWAKENED_LEVEL : 0), striker);
		}
		POUNCED.remove(striker.getUUID());
		long[] steal = STEAL.get(striker.getUUID());
		if (steal != null && striker.level().getGameTime() < steal[0] && striker.isAlive()) {
			striker.heal(taken * steal[1] / 100.0F);
		}
		// Emberborn Blood Awakening (A forge-hot edge): held weapon hits briefly ignite the foe with sparks while Forge Blessing lasts
		if (striker instanceof ServerPlayer sp && target.isAlive() && !sp.getMainHandItem().isEmpty()
			&& sp.level() instanceof ServerLevel level) {
			Long until = FORGE_BLESSING_UNTIL.get(sp.getUUID());
			if (until != null && level.getGameTime() < until) {
				target.igniteForSeconds(FORGE_EDGE_BURN);
				level.sendParticles(ParticleTypes.LAVA, target.getX(), target.getY(0.6), target.getZ(), 4, 0.25, 0.3, 0.25, 0.02);
				level.sendParticles(ParticleTypes.FLAME, target.getX(), target.getY(0.6), target.getZ(), 6, 0.25, 0.3, 0.25, 0.04);
				level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.4F, 1.5F);
			}
		}
	}

	/** (0.7.490) Arcane Reflex: a blow that got through inside the window throws its striker back. */
	private static void reflexed(LivingEntity target, DamageSource source, float taken, boolean blocked) {
		if (blocked || taken <= 0.0F) {
			return;
		}
		LivingEntity player = target;
		Long until = REFLEX.get(player.getUUID());
		if (until == null || player.level().getGameTime() >= until || !(source.getEntity() instanceof LivingEntity striker) || striker == player) {
			return;
		}
		Vec3 away = striker.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(awake(player) ? REFLEX_AWAKENED_SHOVE : REFLEX_SHOVE);
		striker.setDeltaMovement(striker.getDeltaMovement().add(away.x, REFLEX_LIFT, away.z));
		striker.syncVelocity = true;
	}

	private static boolean ironBlow(DamageSource source) {
		Entity by = source.getEntity();
		if (by instanceof IronGolem) {
			return true;
		}
		if (by instanceof LivingEntity living) {
			Identifier id = BuiltInRegistries.ITEM.getKey(living.getMainHandItem().getItem());
			return id.getPath().startsWith("iron_");
		}
		return false;
	}

	/** The holy: the Dawnborn and the Divine-born (a blow in their hand, or a Dawnborn's burning sun). */
	private static boolean holy(Entity by) {
		Heritage.Kind kind = VillagerHeritage.of(by);
		return kind == Heritage.Kind.DAWNBORN || kind == Heritage.Kind.DIVINE;
	}

	private static boolean nineLives(ServerPlayer player, DamageSource source) {
		Kit kit = kit(player);
		if (kit == null || !kit.has(Perk.NINE_LIVES) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		long now = player.level().getGameTime();
		Long lived = LIVED.get(player.getUUID());
		if (lived != null && now - lived < NINE_LIVES_COOLDOWN && now >= lived) {
			return false;
		}
		LIVED.put(player.getUUID(), now);
		player.setHealth(1.0F);
		player.removeAllEffects();
		fx(player, MobEffects.REGENERATION, 6, 1);
		fx(player, MobEffects.ABSORPTION, 10, 1);
		fx(player, MobEffects.RESISTANCE, 4, 1);
		if (player.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY(0.5), player.getZ(), 24, 0.4, 0.6, 0.4, 0.3);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.6F, 1.4F);
		}
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.kit.nine_lives").withStyle(ChatFormatting.GOLD), true);
		return true;
	}

	// ---- the ability key ------------------------------------------------------------------------------------------------

	/** The heritage key was pressed: cast {@code player}'s ability (if it has one on this key and is ready). */
	static void press(ServerPlayer player) {
		Kit kit = kit(player);
		if (kit == null || kit.move == Move.NONE || !player.isAlive() || player.isSpectator() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		Move move = kit.move;
		// (Andy 2026-12-13, "Frostbind laser should no longer be on left click hold, only bindable and otherwise. Same with
		// thunderclap and sunflare") these three are this key's (and the heritage wheel's) now, not left-mouse holds in Powers
		if (move == Move.FROSTBIND) {
			FrostPrison.cast(player);
			return;
		}
		if (move == Move.THUNDERCLAP || move == Move.SUNFLARE) {
			PowersCompat.sprintMove("com.jaymospowers.power.heritage.HeritageMoves", "cast", player);
			return;
		}
		if (move.existing()) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.kit.held", Component.translatable("kit.jaymoskingdoms.move." + move.key()))
				.withStyle(ChatFormatting.GRAY), true);
			return;
		}
		long now = level.getGameTime();
		Long ready = READY.get(player.getUUID());
		// (Blood Awakening) every blood has its move from the start; awakened, it comes back in half the time and what it gives lasts longer
		boolean awakened = TreeLocks.awakened(player);
		long cooldown = awakened ? Math.round(move.cooldown * 20L * TreeLocks.AWAKENED_WAIT) : move.cooldown * 20L;
		if (awakened && move == Move.MESSENGERS_DASH) {
			cooldown = Math.max(20L, Math.round(cooldown * DASH_AWAKENED_CDR));
		}
		// Magmavein and Endborn Blood Awakening: a second leap or step may fire within the window before cooldown begins
		Long leapWindow = awakened && twice(move) ? DOUBLE_LEAP_UNTIL.get(player.getUUID()) : null;
		boolean secondLeap = leapWindow != null && now < leapWindow;
		if (!secondLeap && ready != null && now < ready && ready - now <= move.cooldown * 20L) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.kit.cooldown", Component.translatable("kit.jaymoskingdoms.move." + move.key()),
				(ready - now + 19) / 20).withStyle(ChatFormatting.GRAY), true);
			return;
		}
		longer = awakened ? TreeLocks.AWAKENED_LONGER : 1.0F;
		boolean cast;
		try {
			cast = cast(player, level, move, now, awakened, null);
		} finally {
			longer = 1.0F;
		}
		if (cast) {
			if (awakened && twice(move) && !secondLeap) {
				DOUBLE_LEAP_UNTIL.put(player.getUUID(), now + (move == Move.ENDER_STEP ? STEP_DOUBLE_WINDOW : LEAP_DOUBLE_WINDOW));
			} else {
				DOUBLE_LEAP_UNTIL.remove(player.getUUID());
				READY.put(player.getUUID(), now + cooldown);
			}
			settle(player);
			// (temperament picks) those who saw it say what they make of it
			TemperamentWays.sawPower(player, level);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.kit.cast", Component.translatable("kit.jaymoskingdoms.move." + move.key()))
				.withStyle(ChatFormatting.GOLD), true);
		}
	}

	/**
	 * (Andy 2026-12-13) For the heritage wheel's tile: {@code {ticks left, ticks the wait runs}} on {@code player}'s kit
	 * move, {@code {0, 0}} when it's ready or has no wait here.
	 */
	static int[] wait(ServerPlayer player) {
		Kit kit = kit(player);
		if (kit == null || kit.move == Move.NONE || !(player.level() instanceof ServerLevel level)) {
			return new int[] {0, 0};
		}
		long now = level.getGameTime();
		if (kit.move == Move.FROSTBIND) {
			Long last = player.getAttached(FrostPrison.LAST);
			long total = TreeLocks.awakened(player) ? Math.round(FrostPrison.COOLDOWN_TICKS * TreeLocks.AWAKENED_WAIT) : FrostPrison.COOLDOWN_TICKS;
			long left = last == null || now < last ? 0L : total - (now - last);
			return left <= 0L ? new int[] {0, 0} : new int[] {(int)left, (int)total};
		}
		if (kit.move == Move.THUNDERCLAP || kit.move == Move.SUNFLARE) {
			int left = PowersCompat.intMove("com.jaymospowers.power.heritage.HeritageMoves", "readyIn", player);
			return left <= 0 ? new int[] {0, 0}
				: new int[] {left, Math.max(left, PowersCompat.intMove("com.jaymospowers.power.heritage.HeritageMoves", "readyTotal", player))};
		}
		if (kit.move.existing()) {
			return new int[] {0, 0};
		}
		Long ready = READY.get(player.getUUID());
		boolean awakened = TreeLocks.awakened(player);
		long total = awakened ? Math.round(kit.move.cooldown * 20L * TreeLocks.AWAKENED_WAIT) : kit.move.cooldown * 20L;
		if (awakened && kit.move == Move.MESSENGERS_DASH) {
			total = Math.max(20L, Math.round(total * DASH_AWAKENED_CDR));
		}
		if (ready == null || now >= ready || ready - now > kit.move.cooldown * 20L) {
			return new int[] {0, 0};
		}
		return new int[] {(int)(ready - now), (int)Math.max(total, ready - now)};
	}

	/**
	 * The ability goes off for {@code p}: a player (from the heritage key) or a villager ({@link #castNpc}, aimed at {@code aim}).
	 * A player, or a villager or folk who has lived long enough ({@link NpcKits#awakened}), may be {@code awakened}.
	 */
	private static boolean cast(LivingEntity p, ServerLevel level, Move move, long now, boolean awakened, @Nullable LivingEntity aim) {
		switch (move) {
			case SHADOWMELD -> {
				fx(p, MobEffects.INVISIBILITY, SHADOWMELD_SECONDS, 0);
				fx(p, MobEffects.SPEED, SHADOWMELD_SECONDS, 0);
				calm(p, 16.0);
				if (awakened) {
					long until = now + Math.round(SHADOWMELD_SECONDS * 20 * longer);
					MELDED_UNTIL.put(p.getUUID(), new long[] {until, 0L});
					p.setAttached(MELD_VISION, Boolean.TRUE);
				}
				burst(p, ParticleTypes.SMOKE, 24);
				sound(p, SoundEvents.ENDERMAN_TELEPORT, 0.5F, 0.6F);
			}
			case TREMORSENSE -> {
				for (LivingEntity e : around(p, awakened ? TREMOR_AWAKENED_RANGE : TREMOR_RANGE, e -> true)) {
					fx(e, MobEffects.GLOWING, TREMOR_SECONDS, 0);
				}
				if (awakened) {
					// Deepborn Blood Awakening: the ore round them is felt through the stone, outlined on their screen alone
					if (p instanceof ServerPlayer sp) {
						oreSense(sp, level, now + Math.round(TREMOR_SECONDS * 20 * longer));
					}
				}
				ring(p, ParticleTypes.SCULK_SOUL, 20);
				sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8F, 0.5F);
			}
			case FORGE_BLESSING -> {
				ItemStack held = p.getMainHandItem();
				if (held.isDamageableItem() && held.getDamageValue() > 0) {
					held.setDamageValue(Math.max(0, held.getDamageValue() - Math.round(held.getMaxDamage() * FORGE_MEND)));
				}
				fx(p, MobEffects.HASTE, FORGE_SECONDS, 1);
				fx(p, MobEffects.STRENGTH, FORGE_SECONDS, 0);
				if (awakened) {
					long until = now + Math.round(FORGE_SECONDS * 20 * longer);
					FORGE_BLESSING_UNTIL.put(p.getUUID(), until);
					p.setAttached(STEAM_STRIDE, Boolean.TRUE);
				}
				burst(p, ParticleTypes.FLAME, 24);
				sound(p, SoundEvents.FIRECHARGE_USE, 0.8F, 0.8F);
			}
			case SHIELD_WALL -> {
				int secs = awakened ? WALL_SECONDS + WALL_AWAKENED_EXTRA : WALL_SECONDS;
				fx(p, MobEffects.RESISTANCE, secs, 1);
				fx(p, MobEffects.SLOWNESS, secs, 0);
				if (awakened) {
					long until = now + Math.round(secs * 20 * longer);
					SHIELD_WALL_UNTIL.put(p.getUUID(), until);
					put(p, Attributes.KNOCKBACK_RESISTANCE, KIT_ID + "wall_kb", WALL_AWAKENED_KB, AttributeModifier.Operation.ADD_VALUE);
					put(p, Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, KIT_ID + "wall_kb", WALL_AWAKENED_KB, AttributeModifier.Operation.ADD_VALUE);
				}
				burst(p, ParticleTypes.CRIT, 20);
				// a wall of stone rises before them (Avatar Addon earth looks)
				Vec3 front = p.position().add(p.getLookAngle().multiply(1.0, 0.0, 1.0).normalize().scale(1.2)).add(0.0, 1.0, 0.0);
				Fx.shape(level, Fx.SIGIL, front, p.getLookAngle().multiply(1.0, 0.0, 1.0).normalize(), 1.1F, 0x8F867A, 16);
				Fx.boulder(level, front.add(0.0, -1.2, 0.0), front, 0.9F, 0x8F867A, 6);
				sound(p, SoundEvents.SHIELD_BLOCK.value(), 1.0F, 0.7F);
			}
			case RUNE_OF_WARDING -> {
				int secs = awakened ? WARD_SECONDS + WARD_AWAKENED_EXTRA : WARD_SECONDS;
				fx(p, MobEffects.ABSORPTION, secs, 2);
				fx(p, MobEffects.RESISTANCE, secs, 0);
				if (awakened) {
					long until = now + Math.round(secs * 20 * longer);
					for (LivingEntity ally : around(p, WARD_AURA_RADIUS, e -> ally(p, e))) {
						fx(ally, MobEffects.ABSORPTION, secs, 2);
						fx(ally, MobEffects.RESISTANCE, secs, 0);
					}
					OBSIDIAN_WARDS.put(p.getUUID(), new ObsidianWard(level, p.getUUID(), p.position(), until));
					Fx.sigil(level, p.position().add(0.0, 0.05, 0.0), (float) WARD_AURA_RADIUS, WARD_COLOUR, WARD_SIGIL_EVERY);
				}
				burst(p, Fx.GLYPH, 40);
				sound(p, SoundEvents.EVOKER_CAST_SPELL, 0.8F, 1.2F);
			}
			case MOUNTAIN_LEAP -> {
				Vec3 look = flat(p);
				double fwd = awakened ? LEAP_FORWARD * LEAP_AWAKENED_FORWARD : LEAP_FORWARD;
				double up = awakened ? LEAP_AWAKENED_UP : LEAP_UP;
				launch(p, look.x * fwd, up, look.z * fwd);
				fx(p, MobEffects.SLOW_FALLING, 4, 0);
				burst(p, ParticleTypes.POOF, 16);
			}
			case ENDER_STEP -> {
				// a villager steps to its foe's side, not past it
				double stepRange = awakened ? STEP_AWAKENED_RANGE : STEP_RANGE;
				if (aim != null && !(p instanceof Player)) {
					stepRange = Math.min(stepRange, p.distanceTo(aim) - 1.5);
				}
				if (!step(p, level, stepRange)) {
					return false;
				}
			}
			case FIRE_BREATH -> {
				double reach = awakened ? BREATH_AWAKENED_RANGE : BREATH_RANGE;
				breath(p, level, ParticleTypes.FLAME, FIRE_BREATH_DAMAGE, reach, e -> e.igniteForSeconds(FIRE_BREATH_BURN));
				if (awakened) {
					// Dragonblood Blood Awakening: the stream leaves the ground burning behind it a while
					fireTrail(p, level, reach, now + Math.round(FIRE_TRAIL_SECONDS * 20 * longer));
				}
				sound(p, SoundEvents.FIRECHARGE_USE, 1.0F, 0.6F);
			}
			case FROST_BREATH -> {
				int extra = awakened ? FROST_AWAKENED_EXTRA_SECONDS : 0;
				int frozen = awakened ? FROST_AWAKENED_FREEZE : 40;
				breath(p, level, ParticleTypes.SNOWFLAKE, FROST_BREATH_DAMAGE, BREATH_RANGE, e -> {
					fx(e, MobEffects.SLOWNESS, FROST_BREATH_SECONDS + extra, 2);
					e.setTicksFrozen(e.getTicksRequiredToFreeze() + frozen);
				});
				sound(p, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.0F, 0.6F);
			}
			case STORM_BREATH -> {
				List<LivingEntity> struck = breath(p, level, ParticleTypes.ELECTRIC_SPARK, STORM_BREATH_DAMAGE, BREATH_RANGE, e -> {
					fx(e, MobEffects.SLOWNESS, STORM_BREATH_SECONDS, 1);
					level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY(0.5), e.getZ(), 6, 0.3, 0.4, 0.3, 0.1);
				});
				if (awakened) {
					// Stormwyrm Blood Awakening: the lightning jumps on from each foe it strikes
					chainLightning(p, level, struck);
				}
				sound(p, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.6F, 1.6F);
			}
			case ACID_BREATH -> {
				breath(p, level, ParticleTypes.SNEEZE, ACID_BREATH_DAMAGE, BREATH_RANGE, e -> fx(e, MobEffects.POISON, ACID_BREATH_SECONDS, 1));
				if (awakened) {
					// Venomscale Blood Awakening: the acid lies on the ground in a pool a while
					acidPool(p, level, now + Math.round(ACID_POOL_SECONDS * 20 * longer));
				}
				sound(p, SoundEvents.SPIDER_HURT, 1.0F, 0.5F);
			}
			case TERRA_QUAKE -> {
				double reach = awakened ? QUAKE_AWAKENED_RANGE : QUAKE_RANGE;
				if (awakened) {
					Fx.ring(level, p.position().add(0.0, 0.1, 0.0), (float) reach, 0xC8A040);
				}
				for (LivingEntity e : around(p, reach, e -> foe(p, e))) {
					e.hurtServer(level, attack(level, p), QUAKE_DAMAGE);
					e.setDeltaMovement(e.getDeltaMovement().add(0.0, 0.5, 0.0));
					e.syncVelocity = true;
					fx(e, MobEffects.SLOWNESS, 3, 1);
				}
				ring(p, ParticleTypes.POOF, 24);
				sound(p, SoundEvents.GENERIC_EXPLODE.value(), 0.7F, 0.6F);
			}
			case TIDAL_BREATH -> {
				p.setAirSupply(p.getMaxAirSupply());
				p.heal(TIDAL_HEAL);
				p.clearFire();
				fx(p, MobEffects.DOLPHINS_GRACE, TIDAL_SECONDS, 0);
				fx(p, MobEffects.WATER_BREATHING, TIDAL_SECONDS, 0);
				burst(p, ParticleTypes.BUBBLE_POP, 30);
				// (the Deep Mother's Voice, at its end: a surge of tide)
				if (p instanceof ServerPlayer sp) {
					HeritagePaths.tidalBreath(sp, level);
				}
				if (awakened) {
					// Tideborn Blood Awakening: the breath leaves water behind, and each look's breath carries its own sea
					tideLook(p, level, now);
				}
				sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8F, 1.6F);
			}
			case ROOT_SNARE -> {
				for (LivingEntity e : around(p, SNARE_RANGE, e -> foe(p, e))) {
					fx(e, MobEffects.SLOWNESS, awakened ? SNARE_SECONDS + SNARE_AWAKENED_EXTRA : SNARE_SECONDS, 4);
					burst(e, ParticleTypes.HAPPY_VILLAGER, 8);
					if (awakened) {
						// Sylvan Blood Awakening: the roots spread, slowing mobs about the snared one a little
						for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(SNARE_SPREAD),
							n -> n != e && n != p && n instanceof Mob && n.isAlive() && !ally(p, n) && n.distanceToSqr(e) <= SNARE_SPREAD * SNARE_SPREAD)) {
							fx(near, MobEffects.SLOWNESS, SNARE_SPREAD_SECONDS, 0);
							burst(near, ParticleTypes.HAPPY_VILLAGER, 4);
						}
					}
				}
				ring(p, ParticleTypes.HAPPY_VILLAGER, 24);
			}
			case WAR_CRY -> {
				double auraRange = awakened ? CRY_AWAKENED_AURA_RANGE : CRY_RANGE;
				for (LivingEntity e : around(p, auraRange, e -> awakened ? ally(p, e) : friend(p, e))) {
					fx(e, MobEffects.STRENGTH, CRY_SECONDS, 0);
					fx(e, MobEffects.SPEED, CRY_SECONDS, 0);
					if (awakened) {
						fx(e, MobEffects.RESISTANCE, CRY_SECONDS, 0);
					}
				}
				fx(p, MobEffects.STRENGTH, CRY_SECONDS, 0);
				fx(p, MobEffects.SPEED, CRY_SECONDS, 0);
				if (awakened) {
					fx(p, MobEffects.RESISTANCE, CRY_SECONDS, 0);
					int fearTicks = Math.round(CRY_FEAR_SECONDS * 20 * longer);
					for (LivingEntity e : around(p, CRY_FEAR_RANGE, e -> foe(p, e))) {
						Fear.expose(e, p, fearTicks);
						if (e instanceof Mob mob && (mob.getTarget() == p || mob.getTarget() != null && ally(p, mob.getTarget()))) {
							mob.setTarget(null);
						}
						Vec3 away = e.position().subtract(p.position()).multiply(1.0, 0.0, 1.0);
						if (away.lengthSqr() > 1.0E-4) {
							away = away.normalize().scale(CRY_FEAR_SHOVE);
							e.setDeltaMovement(e.getDeltaMovement().add(away.x, 0.15, away.z));
							e.syncVelocity = true;
						}
					}
					Fx.ring(level, p.position().add(0.0, 0.2, 0.0), (float) (CRY_FEAR_RANGE * 0.5), CRY_COLOUR);
				}
				ring(p, ParticleTypes.ANGRY_VILLAGER, 16);
				sound(p, SoundEvents.RAVAGER_ROAR, 1.0F, 1.0F);
			}
			case SECOND_WIND -> {
				p.heal(awakened ? WIND_AWAKENED_HEAL : WIND_HEAL);
				fx(p, MobEffects.REGENERATION, 5, 0);
				p.removeEffect(MobEffects.SLOWNESS);
				p.removeEffect(MobEffects.WEAKNESS);
				if (awakened) {
					p.removeEffect(MobEffects.HUNGER);
					HUNGER_PAUSED.put(p.getUUID(), now + Math.round(WIND_HUNGER_PAUSE_SECONDS * 20 * longer));
				}
				burst(p, ParticleTypes.HAPPY_VILLAGER, 16);
				sound(p, SoundEvents.PLAYER_LEVELUP, 0.6F, 1.2F);
			}
			case ARCANE_OVERFLOW -> {
				fx(p, MobEffects.HASTE, 15, 1);
				fx(p, MobEffects.REGENERATION, 10, 0);
				fx(p, MobEffects.LUCK, 30, 0);
				if (awakened) {
					for (LivingEntity e : around(p, OVERFLOW_BURST_RANGE, e -> foe(p, e))) {
						e.hurtServer(level, level.damageSources().indirectMagic(p, p), OVERFLOW_BURST_DAMAGE);
						Vec3 away = e.position().subtract(p.position()).multiply(1.0, 0.0, 1.0);
						if (away.lengthSqr() > 1.0E-4) {
							away = away.normalize().scale(OVERFLOW_BURST_SHOVE);
							e.setDeltaMovement(e.getDeltaMovement().add(away.x, 0.25, away.z));
							e.syncVelocity = true;
						}
					}
					Fx.blast(level, p.getBoundingBox().getCenter(), (float) OVERFLOW_BURST_RANGE, OVERFLOW_COLOUR);
					Fx.ring(level, p.position().add(0.0, 0.1, 0.0), (float) OVERFLOW_BURST_RANGE, OVERFLOW_COLOUR);
					burst(p, Fx.GLYPH, 80);
				} else {
					burst(p, Fx.GLYPH, 50);
				}
				sound(p, SoundEvents.EVOKER_CAST_SPELL, 0.8F, 1.0F);
			}
			case STROKE_OF_FORTUNE -> {
				fx(p, MobEffects.LUCK, 90, 2);
				fx(p, MobEffects.HASTE, 30, 0);
				burst(p, ParticleTypes.HAPPY_VILLAGER, 24);
				sound(p, SoundEvents.PLAYER_LEVELUP, 0.7F, 1.6F);
			}
			case MESSENGERS_DASH -> {
				Vec3 look = flat(p);
				double speed = awakened ? DASH * DASH_AWAKENED_MULT : DASH;
				launch(p, look.x * speed, awakened ? DASH_AWAKENED_UP : 0.15, look.z * speed);
				fx(p, MobEffects.SPEED, 4, 1);
				burst(p, ParticleTypes.POOF, 12);
			}
			case UNBREAKABLE_STAND -> {
				int secs = awakened ? STAND_SECONDS + STAND_AWAKENED_EXTRA : STAND_SECONDS;
				fx(p, MobEffects.RESISTANCE, secs, 2);
				if (!awakened) {
					fx(p, MobEffects.SLOWNESS, secs, 0);
				}
				p.setDeltaMovement(Vec3.ZERO);
				burst(p, ParticleTypes.CRIT, 24);
				sound(p, SoundEvents.SHIELD_BLOCK.value(), 1.0F, 0.5F);
			}
			case HALO_PULSE -> {
				if (awakened) {
					// Divine Blood Awakening: the pulse mends every ally near, folk and pets too, and mends more
					for (LivingEntity e : around(p, HALO_AWAKENED_RANGE, e -> ally(p, e))) {
						e.heal(HALO_AWAKENED_HEAL);
						fx(e, MobEffects.REGENERATION, 4, 0);
						burst(e, Fx.LIGHT, 6);
					}
					p.heal(HALO_AWAKENED_HEAL);
					Fx.ring(level, p.position().add(0.0, 0.2, 0.0), (float) HALO_AWAKENED_RANGE, 0xFFE9A0);
				} else {
					for (LivingEntity e : around(p, HALO_RANGE, e -> friend(p, e))) {
						e.heal(HALO_HEAL);
					}
					p.heal(HALO_HEAL);
				}
				for (LivingEntity e : around(p, HALO_SMITE_RANGE, e -> e.is(EntityTypeTags.UNDEAD))) {
					e.hurtServer(level, attack(level, p), HALO_SMITE);
				}
				ring(p, Fx.LIGHT, 28);
				sound(p, SoundEvents.BEACON_ACTIVATE, 0.8F, 1.4F);
			}
			case FERAL_SPRINT -> {
				fx(p, MobEffects.SPEED, 6, awakened ? SPRINT_AWAKENED_LEVEL : 2);
				fx(p, MobEffects.JUMP_BOOST, 6, awakened ? 1 : 0);
				if (awakened) {
					// Beastfolk Blood Awakening: Hungry rests a while after the sprint
					HUNGER_PAUSED.put(p.getUUID(), now + Math.round((6 + SPRINT_HUNGER_PAUSE_SECONDS) * 20 * longer));
				}
				burst(p, ParticleTypes.POOF, 14);
			}
			case WEB_SNARE -> {
				LivingEntity target = sighted(p, aim);
				if (target == null || target.distanceTo(p) > WEB_RANGE) {
					target = nearest(p, WEB_RANGE, e -> foe(p, e));
				}
				if (target == null) {
					say(p, "message.jaymoskingdoms.kit.nothing");
					return false;
				}
				int webSecs = awakened ? WEB_SECONDS + WEB_AWAKENED_EXTRA : WEB_SECONDS;
				fx(target, MobEffects.SLOWNESS, webSecs, 5);
				fx(target, MobEffects.WEAKNESS, webSecs, 0);
				if (awakened) {
					// the Arachnid's own run: they skitter off up the strand
					beastRun(p, 0, true);
				}
				burst(target, ParticleTypes.ITEM_COBWEB, 30);
				sound(p, SoundEvents.SPIDER_AMBIENT, 0.8F, 1.4F);
			}
			case WIND_BURST -> {
				launch(p, p.getDeltaMovement().x, WIND_UP, p.getDeltaMovement().z);
				fx(p, MobEffects.SLOW_FALLING, WIND_SECONDS, 0);
				if (awakened) {
					// Avian Blood Awakening: the burst throws the foes round them far back; their own run is the wind at their back
					for (LivingEntity e : around(p, WIND_PUSH_RANGE, e -> foe(p, e))) {
						shove(e, p.position(), WIND_PUSH, 0.5);
					}
					Fx.ring(level, p.position().add(0.0, 0.2, 0.0), (float) WIND_PUSH_RANGE, 0xE8F4FF);
					beastRun(p, BEAST_RUN_LEVEL, false);
				}
				ring(p, ParticleTypes.POOF, 16);
				sound(p, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 0.9F, 1.2F);
			}
			case HOWL -> {
				// Canine Blood Awakening: the howl carries further, to every ally (folk and pets too), and lifts them higher
				for (LivingEntity e : around(p, awakened ? HOWL_AWAKENED_RANGE : HOWL_RANGE, e -> awakened ? ally(p, e) && !(e instanceof Wolf) : friend(p, e))) {
					fx(e, MobEffects.STRENGTH, CRY_SECONDS, awakened ? 1 : 0);
					fx(e, MobEffects.SPEED, CRY_SECONDS, awakened ? 1 : 0);
				}
				if (awakened) {
					beastRun(p, BEAST_RUN_LEVEL, false);
				}
				for (LivingEntity e : around(p, WOLF_RANGE, e -> e instanceof Wolf)) {
					fx(e, MobEffects.STRENGTH, CRY_SECONDS + 5, 1);
					fx(e, MobEffects.SPEED, CRY_SECONDS + 5, 1);
				}
				fx(p, MobEffects.STRENGTH, CRY_SECONDS, 0);
				fx(p, MobEffects.SPEED, CRY_SECONDS, 0);
				ring(p, ParticleTypes.NOTE, 12);
				sound(p, SoundEvents.ENDER_DRAGON_GROWL, 0.8F, 1.7F);
			}
			case POUNCE -> {
				Vec3 look = p.getLookAngle();
				double reach = awakened ? POUNCE_FORWARD * POUNCE_AWAKENED : POUNCE_FORWARD;
				launch(p, look.x * reach, awakened ? POUNCE_UP * 1.2 : POUNCE_UP, look.z * reach);
				if (awakened) {
					// the Feline's own run, after it lands
					beastRun(p, BEAST_RUN_LEVEL, false);
				}
				POUNCED.put(p.getUUID(), now + POUNCE_TICKS);
				burst(p, ParticleTypes.CRIT, 10);
			}
			case FOXFIRE -> {
				for (LivingEntity e : around(p, FOXFIRE_RANGE, e -> e instanceof Mob)) {
					if (e instanceof Mob mob && mob.getTarget() == p) {
						mob.setTarget(null);
					}
					if (foe(p, e)) {
						fx(e, MobEffects.BLINDNESS, 3, 0);
					}
				}
				fx(p, MobEffects.SPEED, 5, awakened ? BEAST_RUN_LEVEL : 0);
				if (awakened) {
					// Kitsune Blood Awakening (Andy: "flames should be blue, and kitsune are VERY powerful sorcerers"): blue foxfire seeks the foes round them
					foxfire(p, level);
				}
				ring(p, ParticleTypes.SOUL_FIRE_FLAME, awakened ? 48 : 24);
				sound(p, SoundEvents.EVOKER_CAST_SPELL, 0.7F, 1.6F);
			}
			case SHED_SKIN -> {
				for (MobEffectInstance e : new ArrayList<>(p.getActiveEffects())) {
					if (!e.getEffect().value().isBeneficial()) {
						p.removeEffect(e.getEffect());
					}
				}
				p.heal(4.0F);
				p.clearFire();
				fx(p, MobEffects.RESISTANCE, awakened ? SHED_AWAKENED_RESIST : 4, awakened ? 1 : 0);
				if (awakened) {
					// Serpen and Scalebound Blood Awakening: the old skin takes the frost, the bleeding and the rot with it, and they slither off
					p.setTicksFrozen(0);
					p.removeEffect(MobEffects.HUNGER);
					fx(p, MobEffects.REGENERATION, SHED_REGEN, 0);
					beastRun(p, BEAST_RUN_LEVEL, false);
					Kit own = kit(p);
					if (own != null && own.has(Perk.ARCHER)) {
						// the Scalebound's eye is keen fresh from the shed: truer, quicker, harder shots
						KEEN_AIM.put(p.getUUID(), now + Math.round(AIM_TICKS * longer));
					}
				}
				burst(p, ParticleTypes.POOF, 20);
			}
			case GRAVE_CHILL -> {
				for (LivingEntity e : around(p, CHILL_RANGE, e -> foe(p, e))) {
					fx(e, MobEffects.SLOWNESS, 5, 1);
					fx(e, MobEffects.WEAKNESS, 5, 0);
					if (awakened) {
						// Hollow Blood Awakening: the grave's cold bites, and holds
						e.hurtServer(level, level.damageSources().indirectMagic(p, p), CHILL_DAMAGE);
						e.setTicksFrozen(Math.max(e.getTicksFrozen(), e.getTicksRequiredToFreeze() + CHILL_FREEZE));
						burst(e, ParticleTypes.SNOWFLAKE, 10);
					}
				}
				ring(p, ParticleTypes.SNOWFLAKE, 24);
				sound(p, SoundEvents.SOUL_ESCAPE.value(), 0.8F, 0.6F);
			}
			case UNDYING_HUNGER -> {
				// Zombie Blood Awakening: the hunger feeds them more, first mouthful and every bite after
				STEAL.put(p.getUUID(), new long[] {now + HUNGER_TICKS, Math.round((awakened ? HUNGER_AWAKENED_STEAL : HUNGER_STEAL) * 100.0F)});
				p.heal(awakened ? HUNGER_AWAKENED_HEAL : 2.0F);
				burst(p, ParticleTypes.SOUL, 14);
				sound(p, SoundEvents.ZOMBIE_VILLAGER_CURE, 0.7F, 0.6F);
			}
			case CONSCRIPT_THE_DEAD -> {
				if (!conscript(p, level, now, awakened ? CONSCRIPT_AWAKENED_COUNT : CONSCRIPT_COUNT)) {
					return false;
				}
			}
			case SPECTRAL_PHASE -> {
				// Wraith Blood Awakening: the phase holds longer
				PHASED.put(p.getUUID(), now + (awakened ? Math.round((SPECTRAL_TICKS + SPECTRAL_AWAKENED_EXTRA) * longer) : SPECTRAL_TICKS));
				fx(p, MobEffects.INVISIBILITY, 4, 0);
				fx(p, MobEffects.SPEED, 4, 1);
				calm(p, 20.0);
				ring(p, ParticleTypes.SOUL, 20);
				sound(p, SoundEvents.SOUL_ESCAPE.value(), 0.9F, 0.8F);
			}
			case SOUL_HARVEST -> {
				float healed = 0.0F;
				for (LivingEntity e : around(p, REAP_RANGE, e -> foe(p, e))) {
					e.hurtServer(level, level.damageSources().magic(), REAP_DAMAGE);
					burst(e, ParticleTypes.SOUL, 6);
					// Reaper Blood Awakening: more taken from each soul
					healed = awakened ? Math.min(REAP_AWAKENED_MAX, healed + REAP_AWAKENED_HEAL) : Math.min(REAP_HEAL_MAX, healed + REAP_HEAL);
				}
				if (healed <= 0.0F) {
					say(p, "message.jaymoskingdoms.kit.nothing");
					return false;
				}
				p.heal(healed);
				ring(p, ParticleTypes.SCULK_SOUL, 20);
				sound(p, SoundEvents.SOUL_ESCAPE.value(), 0.9F, 1.2F);
			}
			case VERDANT_BLOOM -> {
				float heal = awakened ? BLOOM_AWAKENED_HEAL : BLOOM_HEAL;
				for (LivingEntity e : around(p, BLOOM_RANGE, e -> friend(p, e))) {
					e.heal(heal);
					fx(e, MobEffects.REGENERATION, 8, awakened ? 1 : 0);
				}
				p.heal(heal);
				fx(p, MobEffects.REGENERATION, 8, awakened ? 1 : 0);
				if (awakened) {
					// Dryad Blood Awakening: more grows at once, and the land round them keeps quickening a while
					grow(p, level, BLOOM_AWAKENED_REACH, BLOOM_AWAKENED_GROWS);
					QUICKENINGS.add(new Quickening(level, p.blockPosition(), now + Math.round(BLOOM_QUICKEN_SECONDS * 20 * longer)));
				} else {
					grow(p, level, BLOOM_REACH, BLOOM_GROWS);
				}
				ring(p, ParticleTypes.HAPPY_VILLAGER, 30);
				sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8F, 1.3F);
			}
			case MIRROR_SHIFT -> {
				LivingEntity target = sighted(p, aim);
				// a villager in sight: their face is taken; nobody in sight while wearing one: it comes off (BorrowedFaces)
				if (target instanceof net.minecraft.world.entity.npc.villager.Villager v && target.distanceTo(p) <= MIRROR_RANGE && p instanceof ServerPlayer sp && BorrowedFaces.wear(sp, v)
					|| target == null && p instanceof ServerPlayer sp2 && BorrowedFaces.drop(sp2)) {
					fx(p, MobEffects.INVISIBILITY, awakened ? 2 + MIRROR_AWAKENED_EXTRA : 2, 0);
					burst(p, Fx.HEX, 20);
					sound(p, SoundEvents.ENDERMAN_TELEPORT, 0.6F, 1.2F);
					break;
				}
				Vec3 mine = p.position();
				// (0.7.490) only a mob, never a player or a great one, and only where each fits in the other's place
				if (!(target instanceof Mob) || unmirrorable(target) || target.distanceTo(p) > MIRROR_RANGE
					|| !level.noCollision(target, target.getBoundingBox().move(mine.subtract(target.position())))
					|| !level.noCollision(p, p.getBoundingBox().move(target.position().subtract(mine)))) {
					say(p, "message.jaymoskingdoms.kit.nothing");
					return false;
				}
				Vec3 theirs = target.position();
				target.teleportTo(level, mine.x, mine.y, mine.z, Set.<Relative>of(), target.getYRot(), target.getXRot(), false);
				p.teleportTo(level, theirs.x, theirs.y, theirs.z, Set.<Relative>of(), p.getYRot(), p.getXRot(), false);
				// Changeling Blood Awakening: the mirror holds longer
				fx(p, MobEffects.INVISIBILITY, awakened ? 2 + MIRROR_AWAKENED_EXTRA : 2, 0);
				fx(p, MobEffects.SPEED, awakened ? 4 + MIRROR_AWAKENED_EXTRA : 4, 1);
				if (target instanceof Mob mob) {
					mob.setTarget(null);
				}
				burst(p, Fx.HEX, 20);
				sound(p, SoundEvents.ENDERMAN_TELEPORT, 0.6F, 1.5F);
			}
			case PHASE_SHIFT -> {
				// Sprite Blood Awakening: the phase holds longer
				PHASED.put(p.getUUID(), now + (awakened ? Math.round((PHASE_TICKS + PHASE_AWAKENED_EXTRA) * longer) : PHASE_TICKS));
				Vec3 look = flat(p);
				launch(p, look.x * 1.2, 0.2, look.z * 1.2);
				fx(p, MobEffects.INVISIBILITY, awakened ? 5 : 3, 0);
				fx(p, MobEffects.SLOW_FALLING, 6, 0);
				burst(p, Fx.LIGHT, 20);
				sound(p, SoundEvents.EVOKER_CAST_SPELL, 0.6F, 1.8F);
			}
			case SIRENS_CHARM -> {
				// Nymph Blood Awakening: the charm reaches further and takes any beast or monster that isn't a friend, not only monsters
				List<LivingEntity> foes = awakened ? around(p, CHARM_AWAKENED_RANGE, e -> e instanceof Mob && !ally(p, e) && !unmirrorable(e))
					: around(p, CHARM_RANGE, e -> foe(p, e));
				if (foes.isEmpty()) {
					say(p, "message.jaymoskingdoms.kit.nothing");
					return false;
				}
				for (LivingEntity e : foes) {
					if (e instanceof Mob mob) {
						mob.setTarget(null);
					}
					fx(e, MobEffects.SLOWNESS, 6, 1);
					Vec3 pull = p.position().subtract(e.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.5);
					e.setDeltaMovement(e.getDeltaMovement().add(pull.x, 0.1, pull.z));
					e.syncVelocity = true;
					burst(e, ParticleTypes.HEART, 5);
				}
				ring(p, ParticleTypes.NOTE, 16);
				sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0F, 1.9F);
			}
			case FAERIE_BARGAIN -> {
				if (p.getHealth() <= BARGAIN_FLOOR) {
					say(p, "message.jaymoskingdoms.kit.too_weak");
					return false;
				}
				p.setHealth(p.getHealth() - BARGAIN_COST);
				fx(p, MobEffects.STRENGTH, BARGAIN_SECONDS, 1);
				fx(p, MobEffects.SPEED, BARGAIN_SECONDS, 1);
				fx(p, MobEffects.LUCK, BARGAIN_SECONDS * 4, awakened ? 2 : 1);
				if (awakened) {
					// Faerie Blood Awakening: the bargain carries into the market; folk sell to them cheap a while
					fx(p, MobEffects.HERO_OF_THE_VILLAGE, BARGAIN_SECONDS * 4, BARGAIN_TRADE_LEVEL);
				}
				burst(p, Fx.HEX, 30);
				sound(p, SoundEvents.EVOKER_CAST_SPELL, 0.8F, 0.8F);
			}
			case ARCANE_REFLEX -> {
				// High elf Blood Awakening: the reflex holds longer (and the blows through it land lighter, and are thrown back harder)
				REFLEX.put(p.getUUID(), now + (awakened ? Math.round((REFLEX_TICKS + REFLEX_AWAKENED_EXTRA) * longer) : REFLEX_TICKS));
				burst(p, Fx.GLYPH, 30);
				sound(p, SoundEvents.EVOKER_CAST_SPELL, 0.6F, 1.7F);
			}
			case MOONLIT_VEIL -> {
				// Moon elf Blood Awakening: the veil holds longer
				int veil = (night(p) ? VEIL_NIGHT_SECONDS : VEIL_SECONDS) + (awakened ? VEIL_AWAKENED_EXTRA : 0);
				fx(p, MobEffects.INVISIBILITY, veil, 0);
				fx(p, MobEffects.SPEED, veil, 0);
				calm(p, 16.0);
				burst(p, Fx.LIGHT, 20);
				sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7F, 0.7F);
			}
			case BLOOD_FRENZY -> {
				// Blood elf Blood Awakening: the frenzy holds longer
				STEAL.put(p.getUUID(), new long[] {now + (awakened ? Math.round((FRENZY_TICKS + FRENZY_AWAKENED_EXTRA) * longer) : FRENZY_TICKS),
					Math.round(FRENZY_STEAL * 100.0F)});
				fx(p, MobEffects.SPEED, 10, 0);
				burst(p, ParticleTypes.ANGRY_VILLAGER, 12);
				sound(p, SoundEvents.RAVAGER_ROAR, 0.7F, 1.5F);
			}
			case HORN_CHARGE -> {
				return HornkinBlood.charge(p, level, now, awakened);
			}
			case OVERCLOCK -> {
				return Cogtails.overclock(p, level, now, longer);
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	// ---- a villager's own ability (NpcKits) ----------------------------------------------------------------------------------

	/**
	 * {@code npc} (a villager or a realm's folk of this blood, never a player) uses its kit's ability on {@code foe}, as a
	 * player's heritage key would: the same move, the same numbers, and awakened as a player's is once it has lived long
	 * enough ({@link NpcKits#awakened}). {@link NpcKits} picks when.
	 */
	public static boolean castNpc(Mob npc, ServerLevel level, Move move, LivingEntity foe, boolean awakened) {
		if (move == Move.NONE || move.existing()) {
			return false;
		}
		longer = awakened ? TreeLocks.AWAKENED_LONGER : 1.0F;
		try {
			return cast(npc, level, move, level.getGameTime(), awakened, foe);
		} finally {
			longer = 1.0F;
		}
	}

	/** The windows a villager's ability opened, dropped once it is gone. */
	private static void forgetNpc(UUID id) {
		PHASED.remove(id);
		REFLEX.remove(id);
		POUNCED.remove(id);
		STEAL.remove(id);
	}

	// ---- the helpers of the abilities ----------------------------------------------------------------------------------------

	/** While a heritage-key move is cast: how many times as long what it gives lasts ({@link TreeLocks#AWAKENED_LONGER} once awakened). */
	private static float longer = 1.0F;

	private static void fx(LivingEntity e, Holder<MobEffect> effect, int seconds, int amplifier) {
		e.addEffect(new MobEffectInstance(effect, Math.round(seconds * 20 * longer), amplifier));
	}

	private static void sound(Entity e, SoundEvent sound, float volume, float pitch) {
		e.level().playSound(null, e.getX(), e.getY(), e.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static void burst(Entity e, ParticleOptions particle, int count) {
		if (e.level() instanceof ServerLevel level) {
			level.sendParticles(particle, e.getX(), e.getY(0.5), e.getZ(), count, 0.4, 0.6, 0.4, 0.05);
		}
	}

	private static void ring(Entity e, ParticleOptions particle, int count) {
		if (e.level() instanceof ServerLevel level) {
			for (int i = 0; i < count; i++) {
				double a = i * Math.PI * 2.0 / count;
				level.sendParticles(particle, e.getX() + Math.cos(a) * 1.4, e.getY(0.3), e.getZ() + Math.sin(a) * 1.4, 1, 0.0, 0.1, 0.0, 0.02);
			}
		}
	}

	/** Their look, flat (no up or down), normalised; straight ahead if they stare at the sky. */
	private static Vec3 flat(Entity e) {
		Vec3 look = e.getLookAngle().multiply(1.0, 0.0, 1.0);
		return look.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, e.getYRot()) : look.normalize();
	}

	private static void launch(LivingEntity p, double x, double y, double z) {
		p.setDeltaMovement(x, y, z);
		p.syncVelocity = true;
		p.resetFallDistance();
		if (!(p instanceof Player)) {
			// (a villager thrown forward lands soft, as a player's own leap does)
			p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 30, 0, false, false));
		}
	}

	/** The living within {@code range} of {@code p} (not them) that pass {@code filter}. */
	private static List<LivingEntity> around(LivingEntity p, double range, Predicate<LivingEntity> filter) {
		return p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range),
			e -> e != p && e.isAlive() && e.distanceToSqr(p) <= range * range && !CONSCRIPTS.containsKey(e.getUUID()) && filter.test(e));
	}

	private static @Nullable LivingEntity nearest(LivingEntity p, double range, Predicate<LivingEntity> filter) {
		LivingEntity best = null;
		double d = Double.MAX_VALUE;
		for (LivingEntity e : around(p, range, filter)) {
			if (e.distanceToSqr(p) < d) {
				d = e.distanceToSqr(p);
				best = e;
			}
		}
		return best;
	}

	/** A monster, not tamed by or kin to {@code p}. */
	private static boolean foe(LivingEntity p, LivingEntity e) {
		if (!(p instanceof Player) && p instanceof Mob mob) {
			// a villager's or folk's foes: whoever is on the other side of its fight (NpcKits)
			return NpcKits.foe(mob, e);
		}
		return e instanceof Enemy && !(e instanceof Player);
	}

	/** Who a heal or a rallying cry reaches: a player's fellow players; a villager's or folk's own side ({@link NpcKits#ally}). */
	private static boolean friend(LivingEntity p, LivingEntity e) {
		if (!(p instanceof Player) && p instanceof Mob mob) {
			return NpcKits.ally(mob, e);
		}
		return e instanceof Player;
	}

	/** A word to a player caster on the bar; a villager says nothing. */
	private static void say(LivingEntity p, String key) {
		if (p instanceof ServerPlayer player) {
			player.sendSystemMessage(Component.translatable(key).withStyle(ChatFormatting.GRAY), true);
		}
	}

	/** The blow of {@code p}: a player's, or a mob's. */
	private static DamageSource attack(ServerLevel level, LivingEntity p) {
		return p instanceof Player player ? level.damageSources().playerAttack(player) : level.damageSources().mobAttack(p);
	}

	/** What {@code p} has its eye on: a player's crosshair, a villager's foe. */
	private static @Nullable LivingEntity sighted(LivingEntity p, @Nullable LivingEntity aim) {
		return p instanceof ServerPlayer player ? Arcana.sighted(player) : aim;
	}

	/** Monsters within {@code range} forget {@code p}. */
	private static void calm(LivingEntity p, double range) {
		for (LivingEntity e : around(p, range, e -> e instanceof Mob)) {
			if (e instanceof Mob mob && mob.getTarget() == p) {
				mob.setTarget(null);
			}
		}
	}

	/** A cone of {@code particle} {@code reach} long in front of {@code p}; each foe in it takes {@code damage} and {@code then}. Returns them. */
	private static List<LivingEntity> breath(LivingEntity p, ServerLevel level, ParticleOptions particle, float damage, double reach,
		java.util.function.Consumer<LivingEntity> then) {
		Vec3 look = p.getLookAngle();
		Vec3 eye = p.getEyePosition();
		int puffs = (int) Math.round(reach * 2.0);
		for (int i = 1; i <= puffs; i++) {
			double d = i * reach / puffs;
			level.sendParticles(particle, eye.x + look.x * d, eye.y + look.y * d - 0.2, eye.z + look.z * d, 3, d * 0.08, d * 0.08, d * 0.08, 0.02);
		}
		List<LivingEntity> hit = new ArrayList<>();
		for (LivingEntity e : around(p, reach, e -> true)) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			if (to.lengthSqr() > 1.0E-4 && to.normalize().dot(look) >= BREATH_CONE && foe(p, e)) {
				e.hurtServer(level, attack(level, p), damage);
				then.accept(e);
				hit.add(e);
			}
		}
		return hit;
	}

	/** Ender Step: along the look to the last free spot within {@code range}. */
	private static boolean step(LivingEntity p, ServerLevel level, double range) {
		Vec3 look = p.getLookAngle();
		Vec3 at = null;
		for (double d = 1.0; d <= range; d += 1.0) {
			AABB box = p.getBoundingBox().move(look.x * d, look.y * d, look.z * d);
			if (!level.noCollision(p, box)) {
				break;
			}
			at = p.position().add(look.x * d, look.y * d, look.z * d);
		}
		if (at == null) {
			say(p, "message.jaymoskingdoms.kit.nothing");
			return false;
		}
		sound(p, SoundEvents.ENDERMAN_TELEPORT, 0.8F, 1.2F);
		p.teleportTo(level, at.x, at.y, at.z, Set.<Relative>of(), p.getYRot(), p.getXRot(), false);
		p.resetFallDistance();
		sound(p, SoundEvents.ENDERMAN_TELEPORT, 0.8F, 1.2F);
		burst(p, Fx.VOID, 30);
		return true;
	}

	/** Verdant Bloom: the crops round {@code p} (within {@code reach}) grow a stage, up to {@code most} of them. */
	private static void grow(LivingEntity p, ServerLevel level, int reach, int most) {
		int grown = 0;
		BlockPos centre = p.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-reach, -1, -reach), centre.offset(reach, 1, reach))) {
			if (grown < most && BoneMealItem.growCrop(new ItemStack(Items.BONE_MEAL), level, pos)) {
				grown++;
			}
		}
	}

	/** (0.7.490) Mirror Shift: the great ones (and anything a player rides or is riding) are not to be swapped. */
	private static boolean unmirrorable(LivingEntity target) {
		return target instanceof WitherBoss || target instanceof EnderDragon || target instanceof ElderGuardian || target instanceof Warden
			|| target.isVehicle() || target.isPassenger();
	}

	// ---- conscripts ---------------------------------------------------------------------------------------------------------------

	private static boolean conscript(LivingEntity p, ServerLevel level, long now, int count) {
		// (0.7.490) on Peaceful a skeleton is gone the moment it rises: the call fails and costs nothing
		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			say(p, "message.jaymoskingdoms.kit.nothing");
			return false;
		}
		int risen = 0;
		// (Skeleton Blood Awakening: more of the dead answer)
		for (int i = 0; i < count; i++) {
			if (!(EntityTypes.SKELETON.create(level, EntitySpawnReason.MOB_SUMMONED) instanceof Mob mob)) {
				continue;
			}
			double a = p.getRandom().nextDouble() * Math.PI * 2.0;
			BlockPos at = BlockPos.containing(p.getX() + Math.cos(a) * 2.0, p.getY(), p.getZ() + Math.sin(a) * 2.0);
			mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot(), 0.0F);
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.MOB_SUMMONED, null);
			mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
			mob.setDropChance(EquipmentSlot.HEAD, 0.0F);
			// (0.7.490) the risen keep their 30 seconds in daylight: they don't burn
			mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, CONSCRIPT_TICKS + 40, 0, false, false));
			// (0.7.490) not kept for good, tagged (so a stray one is dropped on load), and blind to players: they pick foes only by conscripts()
			mob.addTag(CONSCRIPT_TAG);
			((MobAccessor) mob).jaymoskingdoms$targets().removeAllGoals(g -> g instanceof NearestAttackableTargetGoal<?>);
			CONSCRIPTS.put(mob.getUUID(), new Conscript(level, p.getUUID(), now + CONSCRIPT_TICKS));
			if (!level.addFreshEntity(mob)) {
				CONSCRIPTS.remove(mob.getUUID());
				continue;
			}
			level.sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY(0.5), mob.getZ(), 10, 0.3, 0.5, 0.3, 0.02);
			risen++;
		}
		if (risen == 0) {
			return false;
		}
		sound(p, SoundEvents.SOUL_ESCAPE.value(), 0.9F, 0.5F);
		return true;
	}

	/** Every second: the risen go after the nearest monster and fall when their time is up (or their caller is gone). */
	private static void conscripts(MinecraftServer server) {
		for (UUID id : new ArrayList<>(CONSCRIPTS.keySet())) {
			Conscript c = CONSCRIPTS.get(id);
			Entity e = c.level().getEntity(id);
			// the caller: a player still here, or a villager still standing in that world
			Entity owner = server.getPlayerList().getPlayer(c.owner());
			if (owner == null) {
				owner = c.level().getEntity(c.owner());
			}
			if (!(e instanceof Mob mob) || !mob.isAlive() || c.level().getGameTime() >= c.until() || owner == null || !owner.isAlive()) {
				dismiss(id);
				CONSCRIPTS.remove(id);
				continue;
			}
			// (0.7.490) the sun sets them alight each tick; the fire resistance keeps it harmless, and this puts it out
			if (mob.isOnFire()) {
				mob.clearFire();
			}
			LivingEntity prey = null;
			double d = CONSCRIPT_REACH * CONSCRIPT_REACH;
			for (LivingEntity near : c.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(CONSCRIPT_REACH),
				x -> x instanceof Enemy && !(x instanceof Player) && x.isAlive() && !CONSCRIPTS.containsKey(x.getUUID()))) {
				if (near.distanceToSqr(mob) < d) {
					d = near.distanceToSqr(mob);
					prey = near;
				}
			}
			if (prey != null || mob.getTarget() instanceof Player) {
				mob.setTarget(prey);
			}
		}
	}

	private static void dismiss(UUID id) {
		Conscript c = CONSCRIPTS.get(id);
		if (c != null && c.level().getEntity(id) instanceof Mob mob) {
			c.level().sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY(0.5), mob.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
			mob.discard();
		}
	}

	// ---- Blood Awakening per-blood helpers (Patch 1) ------------------------------------------------------------------------

	/** Someone {@code p} treats as an ally for War Cry and Rune of Warding: players, kingdom folk, or their own pets. */
	private static boolean ally(LivingEntity p, LivingEntity e) {
		if (!(p instanceof Player) && p instanceof Mob mob) {
			return NpcKits.ally(mob, e);
		}
		return e instanceof Player || e instanceof Folk || e instanceof OwnableEntity owned && p.equals(owned.getOwner());
	}

	/** Clears transient Blood Awakening windows and attachments on {@code player} (death or disconnect). */
	private static void clearAwakenedWindows(ServerPlayer player) {
		UUID id = player.getUUID();
		if (SHIELD_WALL_UNTIL.remove(id) != null) {
			put(player, Attributes.KNOCKBACK_RESISTANCE, KIT_ID + "wall_kb", 0.0, AttributeModifier.Operation.ADD_VALUE);
			put(player, Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, KIT_ID + "wall_kb", 0.0, AttributeModifier.Operation.ADD_VALUE);
		}
		if (FORGE_BLESSING_UNTIL.remove(id) != null || player.hasAttached(STEAM_STRIDE)) {
			player.removeAttached(STEAM_STRIDE);
		}
		if (MELDED_UNTIL.remove(id) != null || player.hasAttached(MELD_VISION)) {
			player.removeAttached(MELD_VISION);
		}
	}

	/** Heartlander Blood Awakening: Luck raises loot quality on mob kills (bonus stackable drop scaled by Luck). */
	private static void heartlanderLoot(Holder<LootTable> table, LootContext context, List<ItemStack> drops) {
		if (drops.isEmpty() || table.unwrapKey().map(k -> !k.identifier().getPath().startsWith("entities/")).orElse(true)) {
			return;
		}
		Player killer = context.getOptional(LootContextParams.LAST_DAMAGE_PLAYER);
		if (!(killer instanceof ServerPlayer sp) || !TreeLocks.awakened(sp)) {
			return;
		}
		Kit kit = kit(sp);
		if (kit == null || kit.move != Move.STROKE_OF_FORTUNE || !kit.has(Perk.LUCKY)) {
			return;
		}
		float chance = Math.min(HEARTLANDER_LOOT_MAX, HEARTLANDER_LOOT_BASE + Math.max(0.0F, sp.getLuck()) * HEARTLANDER_LOOT_PER_LUCK);
		if (context.getRandom().nextFloat() >= chance) {
			return;
		}
		List<ItemStack> stackable = new ArrayList<>();
		for (ItemStack stack : drops) {
			if (!stack.isEmpty() && stack.getMaxStackSize() > 1) {
				stackable.add(stack);
			}
		}
		if (stackable.isEmpty()) {
			return;
		}
		ItemStack pick = stackable.get(context.getRandom().nextInt(stackable.size()));
		drops.add(pick.copyWithCount(1));
		Vec3 at = context.getOptional(LootContextParams.ORIGIN);
		if (at != null) {
			context.getLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, at.x, at.y + 0.5, at.z, 6, 0.3, 0.3, 0.3, 0.02);
		}
	}

	/** Heartlander Blood Awakening: a critical strike shaves seconds off Stroke of Fortune's remaining wait. */
	private static void heartlanderCrit(LivingEntity target, DamageSource source, float taken, boolean blocked) {
		if (blocked || taken <= 0.0F || !(source.getEntity() instanceof ServerPlayer sp) || sp == target || !TreeLocks.awakened(sp)) {
			return;
		}
		Kit kit = kit(sp);
		if (kit == null || kit.move != Move.STROKE_OF_FORTUNE) {
			return;
		}
		boolean crit = source.getDirectEntity() instanceof AbstractArrow arrow ? arrow.isCritArrow()
			: source.getDirectEntity() == sp && sp.fallDistance > 0.0 && !sp.onGround() && !sp.onClimbable()
				&& !sp.isInWater() && !sp.isPassenger() && !sp.hasEffect(MobEffects.BLINDNESS);
		if (!crit) {
			return;
		}
		long now = sp.level().getGameTime();
		Long last = HEARTLANDER_CRIT_LAST.get(sp.getUUID());
		if (last != null && now - last < HEARTLANDER_CRIT_EVERY && now >= last) {
			return;
		}
		Long ready = READY.get(sp.getUUID());
		if (ready == null || ready <= now) {
			return;
		}
		HEARTLANDER_CRIT_LAST.put(sp.getUUID(), now);
		READY.put(sp.getUUID(), Math.max(now, ready - HEARTLANDER_CRIT_SHAVE));
		sp.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, sp.getX(), sp.getY(0.9), sp.getZ(), 5, 0.25, 0.25, 0.25, 0.02);
	}

	/** Nightborn Blood Awakening: killing a living foe while melded halves Shadowmeld's remaining cooldown (once per meld). */
	private static void nightbornKill(ServerPlayer killer, ServerLevel level) {
		long[] meld = MELDED_UNTIL.get(killer.getUUID());
		long now = level.getGameTime();
		if (meld == null || now >= meld[0] || meld[1] != 0L) {
			return;
		}
		Long ready = READY.get(killer.getUUID());
		if (ready == null || ready <= now) {
			return;
		}
		meld[1] = 1L;
		READY.put(killer.getUUID(), now + (ready - now) / 2L);
		level.sendParticles(ParticleTypes.SMOKE, killer.getX(), killer.getY(0.7), killer.getZ(), 10, 0.3, 0.4, 0.3, 0.02);
		sound(killer, SoundEvents.AMETHYST_BLOCK_CHIME, 0.6F, 0.7F);
	}

	/** Whether {@code e} has woken its blood: a player by the Blood Awakening, a villager or folk by long life ({@link NpcKits#awakened}). */
	static boolean awake(@Nullable Entity e) {
		return e instanceof Player p ? TreeLocks.awakened(p) : e != null && NpcKits.awakened(e);
	}

	/** The player, or a villager or folk (awakened by long life, {@link NpcKits#awakened}), of {@code id}, wherever they are loaded. */
	private static @Nullable LivingEntity living(MinecraftServer server, UUID id) {
		ServerPlayer player = server.getPlayerList().getPlayer(id);
		if (player != null) {
			return player;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getEntity(id) instanceof LivingEntity e) {
				return e;
			}
		}
		return null;
	}

	/** Every 4 ticks: maintains active Blood Awakening windows (Shield Wall knockback block, Emberborn steam/edge, Nightborn meld sight). */
	private static void tickAwakenedWindows(MinecraftServer server, int tick) {
		if (!SHIELD_WALL_UNTIL.isEmpty()) {
			for (UUID id : new ArrayList<>(SHIELD_WALL_UNTIL.keySet())) {
				LivingEntity p = living(server, id);
				if (p == null || !p.isAlive() || p.level().getGameTime() >= SHIELD_WALL_UNTIL.get(id)) {
					SHIELD_WALL_UNTIL.remove(id);
					if (p != null) {
						put(p, Attributes.KNOCKBACK_RESISTANCE, KIT_ID + "wall_kb", 0.0, AttributeModifier.Operation.ADD_VALUE);
						put(p, Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, KIT_ID + "wall_kb", 0.0, AttributeModifier.Operation.ADD_VALUE);
					}
				}
			}
		}
		if (!FORGE_BLESSING_UNTIL.isEmpty()) {
			for (UUID id : new ArrayList<>(FORGE_BLESSING_UNTIL.keySet())) {
				LivingEntity p = living(server, id);
				if (p == null || !p.isAlive() || !(p instanceof Player pl ? Heritage.is(pl, Heritage.Kind.EMBERBORN) : VillagerHeritage.of(p) == Heritage.Kind.EMBERBORN)
					|| p.level().getGameTime() >= FORGE_BLESSING_UNTIL.get(id)) {
					FORGE_BLESSING_UNTIL.remove(id);
					if (p != null && p.hasAttached(STEAM_STRIDE)) {
						p.removeAttached(STEAM_STRIDE);
					}
					continue;
				}
				ServerLevel level = (ServerLevel) p.level();
				if (p.isInWaterOrRain()) {
					// Steam stride: water boils off in rising steam while Forge Blessing holds
					level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(0.5), p.getZ(), 4, 0.35, 0.4, 0.35, 0.02);
					if (tick % STEAM_HISS_EVERY == 0) {
						level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.35F, 1.5F);
					}
				}
				if (!p.getMainHandItem().isEmpty()) {
					// A forge-hot edge: held weapon sparks hot while the blessing lasts
					Vec3 look = p.getLookAngle();
					double yaw = Math.toRadians(p.getYRot());
					Vec3 at = p.getEyePosition().add(look.scale(0.65)).add(-Math.cos(yaw) * 0.3, -0.35, -Math.sin(yaw) * 0.3);
					level.sendParticles(ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 2, 0.12, 0.12, 0.12, 0.01);
				}
			}
		}
		if (!MELDED_UNTIL.isEmpty()) {
			for (UUID id : new ArrayList<>(MELDED_UNTIL.keySet())) {
				LivingEntity p = living(server, id);
				long[] meld = MELDED_UNTIL.get(id);
				if (p == null || !p.isAlive() || !(p instanceof Player pl ? Heritage.is(pl, Heritage.Kind.NIGHTBORN) : VillagerHeritage.of(p) == Heritage.Kind.NIGHTBORN)
					|| p.level().getGameTime() >= meld[0]) {
					MELDED_UNTIL.remove(id);
					if (p != null && p.hasAttached(MELD_VISION)) {
						p.removeAttached(MELD_VISION);
					}
				}
			}
		}
	}

	/** The awakened moves that may be cast twice before their wait starts: the Magmavein's leap and the Endborn's step. */
	private static boolean twice(Move move) {
		return move == Move.MOUNTAIN_LEAP || move == Move.ENDER_STEP;
	}

	/** The awakened wait (ticks) that starts once {@code player}'s second-cast window closes unused. */
	private static long doubleWait(ServerPlayer player) {
		Kit kit = kit(player);
		Move move = kit != null && twice(kit.move) ? kit.move : Move.MOUNTAIN_LEAP;
		return Math.round(move.cooldown * 20L * TreeLocks.AWAKENED_WAIT);
	}

	/** Every second: expires unused Magmavein double-leap windows (starting their cooldown) and Earthling hunger pauses. */
	private static void tickDoubleLeapAndHunger(MinecraftServer server) {
		if (!DOUBLE_LEAP_UNTIL.isEmpty()) {
			for (UUID id : new ArrayList<>(DOUBLE_LEAP_UNTIL.keySet())) {
				ServerPlayer p = server.getPlayerList().getPlayer(id);
				if (p == null) {
					DOUBLE_LEAP_UNTIL.remove(id);
					continue;
				}
				long now = p.level().getGameTime();
				if (now >= DOUBLE_LEAP_UNTIL.get(id)) {
					DOUBLE_LEAP_UNTIL.remove(id);
					READY.put(id, now + doubleWait(p));
				}
			}
		}
		if (!HUNGER_PAUSED.isEmpty()) {
			for (UUID id : new ArrayList<>(HUNGER_PAUSED.keySet())) {
				ServerPlayer p = server.getPlayerList().getPlayer(id);
				if (p == null || p.level().getGameTime() >= HUNGER_PAUSED.get(id)) {
					HUNGER_PAUSED.remove(id);
				}
			}
		}
	}

	/** Every second: expires finished Obsidian ground wards and refreshes their visible ground sigil. */
	private static void tickObsidianWards(MinecraftServer server, int tick) {
		if (OBSIDIAN_WARDS.isEmpty()) {
			return;
		}
		for (UUID id : new ArrayList<>(OBSIDIAN_WARDS.keySet())) {
			ObsidianWard ward = OBSIDIAN_WARDS.get(id);
			LivingEntity owner = living(server, id);
			if (owner == null || !owner.isAlive() || ward.level().getGameTime() >= ward.until()) {
				OBSIDIAN_WARDS.remove(id);
				continue;
			}
			if (tick % WARD_SIGIL_EVERY == 0) {
				Fx.sigil(ward.level(), ward.at().add(0.0, 0.05, 0.0), (float) WARD_AURA_RADIUS, WARD_COLOUR, WARD_SIGIL_EVERY);
			}
		}
	}

	/**
	 * (From {@link BlastMend#noted}) An explosion is about to break {@code targets}: any block inside an active awakened
	 * Obsidian Rune of Warding circle is cleared without dropping items and queued to rewind back into place like the court
	 * wizard's ward.
	 */
	/** Whether {@code pos} lies inside a live Rune of Warding's circle ({@link WardMend}: a crater there repairs itself). */
	public static boolean obsidianWarded(ServerLevel level, BlockPos pos) {
		if (OBSIDIAN_WARDS.isEmpty()) {
			return false;
		}
		long now = level.getGameTime();
		for (ObsidianWard w : OBSIDIAN_WARDS.values()) {
			if (w.level() == level && now < w.until() && pos.distToCenterSqr(w.at()) <= WARD_AURA_RADIUS * WARD_AURA_RADIUS) {
				return true;
			}
		}
		return false;
	}

	public static void obsidianWardBlast(ServerLevel level, Vec3 center, List<BlockPos> targets) {
		if (OBSIDIAN_WARDS.isEmpty() || targets.isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		List<ObsidianWard> local = new ArrayList<>();
		for (ObsidianWard w : OBSIDIAN_WARDS.values()) {
			if (w.level() == level && now < w.until() && w.at().distanceToSqr(center) <= (WARD_AURA_RADIUS + 16.0) * (WARD_AURA_RADIUS + 16.0)) {
				local.add(w);
			}
		}
		if (local.isEmpty()) {
			return;
		}
		List<BlockPos> caught = new ArrayList<>();
		List<BlockState> states = new ArrayList<>();
		for (Iterator<BlockPos> it = targets.iterator(); it.hasNext(); ) {
			BlockPos pos = it.next();
			boolean inside = false;
			for (ObsidianWard w : local) {
				if (pos.distToCenterSqr(w.at()) <= WARD_AURA_RADIUS * WARD_AURA_RADIUS) {
					inside = true;
					break;
				}
			}
			if (!inside) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
				|| state.getDestroySpeed(level, pos) < 0.0F || state.is(Blocks.TNT)) {
				continue;
			}
			caught.add(pos.immutable());
			states.add(state);
			// remove from the explosion's block list and clear without drops so rewinding never duplicates items
			it.remove();
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		if (caught.isEmpty()) {
			return;
		}
		// sort lowest-Y first so supporting blocks rewind before blocks resting on them
		List<Integer> order = new ArrayList<>(caught.size());
		for (int i = 0; i < caught.size(); i++) {
			order.add(i);
		}
		order.sort(Comparator.comparingInt(i -> caught.get(i).getY()));
		int total = order.size();
		for (int idx = 0; idx < total; idx++) {
			int i = order.get(idx);
			long at = now + WARD_REWIND_DELAY + (long) idx * WARD_REWIND_SPAN / Math.max(1, total);
			WARD_REWINDS.add(new RewindBlock(level, caught.get(i), states.get(i), at));
		}
		Fx.ring(level, center, 3.0F, WARD_COLOUR);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 0.7F);
	}

	/** Rewinds due blocks from Obsidian ward blast captures, never overwriting blocks placed since. */
	private static void stepWardRewinds() {
		int restored = 0;
		for (Iterator<RewindBlock> it = WARD_REWINDS.iterator(); it.hasNext() && restored < WARD_REWIND_PER_STEP; ) {
			RewindBlock rb = it.next();
			ServerLevel level = rb.level();
			if (level.getGameTime() < rb.restoreAt()) {
				continue;
			}
			if (!Loaded.made(level, rb.pos())) {
				if (!level.isLoaded(rb.pos())) {
					it.remove();
				}
				continue; // (still being loaded: tried again next step)
			}
			it.remove();
			BlockState current = level.getBlockState(rb.pos());
			if (!current.isAir() && !current.canBeReplaced()) {
				continue;
			}
			level.setBlock(rb.pos(), rb.state(), Block.UPDATE_ALL);
			level.sendParticles(Fx.mote(WARD_COLOUR, 0.8F), rb.pos().getX() + 0.5, rb.pos().getY() + 0.5, rb.pos().getZ() + 0.5, 4, 0.25, 0.25, 0.25, 0.02);
			level.playSound(null, rb.pos().getX(), rb.pos().getY(), rb.pos().getZ(), rb.state().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.45F, 1.2F);
			restored++;
		}
	}

	/** Restores any pending rewound blocks immediately on server stop so restarts leave no un-rewound holes. */
	private static void flushWardRewinds() {
		for (RewindBlock rb : WARD_REWINDS) {
			ServerLevel level = rb.level();
			if (level.isLoaded(rb.pos())) {
				BlockState current = level.getBlockState(rb.pos());
				if (current.isAir() || current.canBeReplaced()) {
					level.setBlock(rb.pos(), rb.state(), Block.UPDATE_ALL);
				}
			}
		}
		WARD_REWINDS.clear();
	}

	// ---- Blood Awakening per-blood helpers (Patch 2) ------------------------------------------------------------------------

	/** A water source at {@code pos} if it's open and stands on firm ground; where water boils away (the Nether) it hisses off as steam. */
	private static void spring(ServerLevel level, BlockPos pos) {
		if (level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES, pos)) {
			level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.02);
			level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 1.4F);
			return;
		}
		BlockState here = level.getBlockState(pos);
		boolean open = here.isAir() || here.canBeReplaced() && here.getFluidState().isEmpty() && !here.hasBlockEntity();
		if (open && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)) {
			level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
			level.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 8, 0.3, 0.1, 0.3, 0.1);
		}
	}

	/** Pushes {@code e} away from {@code from} (flat), with a little lift. */
	private static void shove(LivingEntity e, Vec3 from, double strength, double lift) {
		Vec3 away = e.position().subtract(from).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : away.normalize();
		e.setDeltaMovement(e.getDeltaMovement().add(away.x * strength, lift, away.z * strength));
		e.syncVelocity = true;
	}

	/**
	 * Tideborn Blood Awakening (Andy: "each look needs their own"): Tidal Breath leaves a water source where they stand, and
	 * every Tideborn look's breath carries the sea it came from. The Shoalkin (no look) opens a little spring of five.
	 */
	private static void tideLook(LivingEntity p, ServerLevel level, long now) {
		HeritageVariants.Variant look = HeritageVariants.of(p);
		if (look != null && look.heritage != Heritage.Kind.TIDEBORN) {
			look = null;
		}
		BlockPos feet = p.blockPosition();
		spring(level, feet);
		Vec3 at = p.position();
		int secs = TIDE_LOOK_SECONDS;
		if (look == null) {
			for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
				spring(level, feet.relative(d));
			}
			return;
		}
		switch (look) {
			case REEFCROWNED -> {
				// the reef's shelter: coral-hard water about them
				fx(p, MobEffects.ABSORPTION, secs * 2, 1);
				Fx.ring(level, at.add(0.0, 0.2, 0.0), 2.5F, 0xE2A486);
			}
			case ABYSSAL -> {
				// the dark of the deep sea spills out round them
				for (LivingEntity e : around(p, TIDE_LOOK_RANGE, e -> foe(p, e))) {
					fx(e, MobEffects.DARKNESS, secs, 0);
					fx(e, MobEffects.SLOWNESS, secs, 1);
				}
				Fx.pool(level, at.add(0.0, 0.05, 0.0), (float) TIDE_LOOK_RANGE, 0x102438, secs * 20);
			}
			case GREYFIN -> {
				// blood in the water: the wounded show, and the shark in them wakes
				for (LivingEntity e : around(p, TIDE_LURE_RANGE, e -> foe(p, e) && e.getHealth() < e.getMaxHealth() * 0.5F)) {
					fx(e, MobEffects.GLOWING, secs, 0);
				}
				fx(p, MobEffects.STRENGTH, secs, 0);
				burst(p, Fx.mote(0x8A1A1A, 0.6F), 16);
			}
			case MANTAWING -> {
				// a manta's glide: the breath throws them up and on, and they ride the water down
				Vec3 fwd = flat(p);
				launch(p, fwd.x * 1.4, 0.6, fwd.z * 1.4);
				fx(p, MobEffects.SLOW_FALLING, secs, 0);
			}
			case EIGHTARM -> {
				// a cloud of ink: foes near can't see
				for (LivingEntity e : around(p, TIDE_LOOK_RANGE, e -> foe(p, e))) {
					fx(e, MobEffects.BLINDNESS, 4, 0);
					if (e instanceof Mob mob && mob.getTarget() == p) {
						mob.setTarget(null);
					}
				}
				level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 1.0, at.z, 80, 1.6, 1.0, 1.6, 0.05);
			}
			case LANTERNJAW -> {
				// the lure: foes round about are drawn in towards its light, and show
				for (LivingEntity e : around(p, TIDE_LURE_RANGE, e -> foe(p, e))) {
					fx(e, MobEffects.GLOWING, secs, 0);
					Vec3 pull = at.subtract(e.position()).multiply(1.0, 0.0, 1.0);
					if (pull.lengthSqr() > 1.0E-4) {
						pull = pull.normalize().scale(0.6);
						e.setDeltaMovement(e.getDeltaMovement().add(pull.x, 0.1, pull.z));
						e.syncVelocity = true;
					}
				}
				Fx.orb(level, p.getEyePosition().add(0.0, 0.6, 0.0), 0.35F, 0xC8F0A0, secs * 20);
			}
			case DRIFTBELL -> {
				// the jellyfish's sting, all round
				for (LivingEntity e : around(p, TIDE_STING_RANGE, e -> foe(p, e))) {
					e.hurtServer(level, level.damageSources().indirectMagic(p, p), TIDE_STING_DAMAGE);
					fx(e, MobEffects.POISON, 4, 0);
				}
				Fx.ring(level, at.add(0.0, 0.3, 0.0), (float) TIDE_STING_RANGE, 0xD8C8F0);
			}
			case MORAY -> {
				// the eel's slip: nothing holds them
				p.removeEffect(MobEffects.SLOWNESS);
				p.removeEffect(MobEffects.WEAKNESS);
				p.setTicksFrozen(0);
				fx(p, MobEffects.SPEED, secs, 1);
			}
			case SHELLCLAW -> {
				// the crab braces in its shell
				fx(p, MobEffects.RESISTANCE, secs, 1);
				burst(p, ParticleTypes.CRIT, 16);
			}
			case SPINEPUFF -> {
				// it swells, and its spines stand out
				for (LivingEntity e : around(p, TIDE_PUFF_RANGE, e -> foe(p, e))) {
					e.hurtServer(level, level.damageSources().thorns(p), TIDE_PUFF_DAMAGE);
					shove(e, at, 0.7, 0.2);
				}
				burst(p, ParticleTypes.CRIT, 30);
			}
			case LIONMANE -> {
				// a lionfish's venom, misted on the breath
				for (LivingEntity e : around(p, TIDE_LOOK_RANGE, e -> foe(p, e))) {
					fx(e, MobEffects.POISON, secs, 1);
				}
				level.sendParticles(Fx.miasma(0xD89078, 0.8F), at.x, at.y + 1.0, at.z, 30, 2.0, 0.8, 2.0, 0.01);
			}
			case WEEDFROND -> {
				// a sea dragon in the kelp: gone from sight
				fx(p, MobEffects.INVISIBILITY, secs, 0);
				calm(p, 16.0);
				burst(p, ParticleTypes.HAPPY_VILLAGER, 16);
			}
			case SWORDBILL -> {
				// the swordfish's lunge, bill first through whatever is ahead
				Vec3 dir = p.getLookAngle();
				launch(p, dir.x * TIDE_LUNGE, Math.max(0.15, dir.y * TIDE_LUNGE), dir.z * TIDE_LUNGE);
				for (LivingEntity e : around(p, 4.0, e -> foe(p, e))) {
					Vec3 to = e.getBoundingBox().getCenter().subtract(p.getEyePosition());
					if (to.lengthSqr() > 1.0E-4 && to.normalize().dot(dir) >= 0.6) {
						e.hurtServer(level, attack(level, p), TIDE_LUNGE_DAMAGE);
					}
				}
			}
			case FRILLBACK -> {
				// a bright wave of brine that throws foes back
				for (LivingEntity e : around(p, TIDE_LOOK_RANGE, e -> foe(p, e))) {
					shove(e, at, 1.1, 0.35);
				}
				Fx.wave(level, at.add(0.0, 0.5, 0.0), flat(p), TIDE_LOOK_RANGE, 3.0F, 0x5A6AD0, 20);
				fx(p, MobEffects.LUCK, secs * 4, 0);
			}
			case OLDSHELL -> {
				// the old turtle's heavy tide: a wider pool, and foes in it wade slow
				for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
					spring(level, feet.relative(d));
					spring(level, feet.relative(d).relative(d.getClockWise()));
				}
				for (LivingEntity e : around(p, TIDE_LOOK_RANGE, e -> foe(p, e))) {
					fx(e, MobEffects.SLOWNESS, secs, 2);
				}
				fx(p, MobEffects.RESISTANCE, secs, 0);
			}
			default -> {
			}
		}
	}

	/**
	 * Deepborn Blood Awakening: the ore within {@link #ORE_SENSE_REACH} is felt through the stone. Each of the nearest
	 * {@link #ORE_SENSE_MAX} is outlined (a glowing, unseen block-sized marker sent to this player's client alone, never
	 * added to the world) until {@code until}.
	 */
	private static void oreSense(ServerPlayer p, ServerLevel level, long until) {
		dropOreGlows(p);
		BlockPos c = p.blockPosition();
		List<BlockPos> ores = new ArrayList<>();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int r = ORE_SENSE_REACH;
		for (int y = -r; y <= r; y++) {
			for (int z = -r; z <= r; z++) {
				for (int x = -r; x <= r; x++) {
					at.set(c.getX() + x, c.getY() + y, c.getZ() + z);
					// only ore still shut in the stone: what is open to the air is seen already, and an outline there would stand in the pick's way
					if (HeritagePaths.ore(level.getBlockState(at)) && !open(level, at)) {
						ores.add(at.immutable());
					}
				}
			}
		}
		if (ores.isEmpty()) {
			return;
		}
		ores.sort(Comparator.comparingDouble(pos -> pos.distSqr(c)));
		int n = Math.min(ORE_SENSE_MAX, ores.size());
		int[] ids = new int[n];
		BlockPos[] spots = new BlockPos[n];
		for (int i = 0; i < n; i++) {
			BlockPos pos = ores.get(i);
			spots[i] = pos;
			net.minecraft.world.entity.monster.Shulker marker = new net.minecraft.world.entity.monster.Shulker(EntityTypes.SHULKER, level);
			double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
			marker.setPos(x, y, z);
			marker.setInvisible(true);
			marker.setGlowingTag(true);
			marker.setNoGravity(true);
			marker.setSilent(true);
			ids[i] = marker.getId();
			p.connection.send(new net.minecraft.network.protocol.game.ClientboundAddEntityPacket(marker.getId(), marker.getUUID(), x, y, z, 0.0F, 0.0F,
				EntityTypes.SHULKER, 0, Vec3.ZERO, 0.0));
			List<net.minecraft.network.syncher.SynchedEntityData.DataValue<?>> data = marker.getEntityData().getNonDefaultValues();
			if (data != null && !data.isEmpty()) {
				p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(marker.getId(), data));
			}
		}
		ORE_GLOWS.add(new OreGlow(p.getUUID(), level, ids, spots, until));
		sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 0.5F);
	}

	/** Takes {@code p}'s ore outlines off their screen now. */
	private static void dropOreGlows(ServerPlayer p) {
		for (Iterator<OreGlow> it = ORE_GLOWS.iterator(); it.hasNext(); ) {
			OreGlow g = it.next();
			if (g.player().equals(p.getUUID())) {
				unglow(p, g.ids());
				it.remove();
			}
		}
	}

	/** Sends the removal of the outlines still up in {@code ids} (0 = already gone). */
	private static void unglow(ServerPlayer p, int[] ids) {
		int[] live = java.util.Arrays.stream(ids).filter(id -> id != 0).toArray();
		if (live.length > 0) {
			p.connection.send(new net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket(live));
		}
	}

	/** Whether the block at {@code pos} has a face open to air, water or anything that isn't a whole block. */
	private static boolean open(ServerLevel level, BlockPos pos) {
		for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
			BlockPos n = pos.relative(d);
			BlockState next = level.getBlockState(n);
			if (next.isAir() || !next.getFluidState().isEmpty() || !next.isCollisionShapeFullBlock(level, n)) {
				return true;
			}
		}
		return false;
	}

	/** Every half second: ore outlines whose time is up are taken off their player's screen. */
	private static void tickOreGlows(MinecraftServer server) {
		if (ORE_GLOWS.isEmpty()) {
			return;
		}
		for (Iterator<OreGlow> it = ORE_GLOWS.iterator(); it.hasNext(); ) {
			OreGlow g = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(g.player());
			if (p == null) {
				it.remove();
			} else if (p.level().getGameTime() >= g.until() || !p.isAlive() || p.level() != g.level()) {
				unglow(p, g.ids());
				it.remove();
			} else {
				// an ore dug out, or opened to the air by digging to it, loses its outline at once (so the pick can reach it)
				for (int i = 0; i < g.ids().length; i++) {
					if (g.ids()[i] != 0 && (!HeritagePaths.ore(g.level().getBlockState(g.at()[i])) || open(g.level(), g.at()[i]))) {
						p.connection.send(new net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket(g.ids()[i]));
						g.ids()[i] = 0;
					}
				}
			}
		}
	}

	/** The ground under {@code at} (within a few blocks up or down), or null if there's none near. */
	private static @Nullable Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos start = BlockPos.containing(at.x, at.y + 2.0, at.z);
		for (int dy = 0; dy <= 6; dy++) {
			BlockPos pos = start.below(dy);
			BlockState here = level.getBlockState(pos);
			if ((here.isAir() || here.canBeReplaced()) && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)) {
				return new Vec3(at.x, pos.getY(), at.z);
			}
		}
		return null;
	}

	/** Dragonblood Blood Awakening: patches of burning ground along the breath's line, no real fire set (it burns foes, not the land). */
	private static void fireTrail(LivingEntity p, ServerLevel level, double reach, long until) {
		Vec3 fwd = flat(p);
		for (double d = 2.0; d <= reach; d += 2.5) {
			Vec3 on = ground(level, p.position().add(fwd.scale(d)));
			if (on != null) {
				GROUND_PATCHES.add(new GroundPatch(level, p.getUUID(), on, FIRE_TRAIL_RADIUS, false, until));
				level.sendParticles(ParticleTypes.FLAME, on.x, on.y + 0.1, on.z, 10, FIRE_TRAIL_RADIUS * 0.5, 0.05, FIRE_TRAIL_RADIUS * 0.5, 0.01);
			}
		}
	}

	/** Venomscale Blood Awakening: a pool of acid where the breath lands, about halfway along it. */
	private static void acidPool(LivingEntity p, ServerLevel level, long until) {
		Vec3 on = ground(level, p.position().add(flat(p).scale(BREATH_RANGE * 0.5)));
		if (on == null) {
			return;
		}
		GROUND_PATCHES.add(new GroundPatch(level, p.getUUID(), on, ACID_POOL_RADIUS, true, until));
		Fx.pool(level, on.add(0.0, 0.05, 0.0), (float) ACID_POOL_RADIUS, ACID_COLOUR, (int) Math.max(20, until - level.getGameTime()));
		level.playSound(null, on.x, on.y, on.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.PLAYERS, 0.5F, 1.6F);
	}

	/** Every half second: the burning ground and the acid pools burn and eat at the foes in them, and go out in time. */
	private static void tickGroundPatches(int tick) {
		if (GROUND_PATCHES.isEmpty()) {
			return;
		}
		for (Iterator<GroundPatch> it = GROUND_PATCHES.iterator(); it.hasNext(); ) {
			GroundPatch g = it.next();
			ServerLevel level = g.level();
			if (level.getGameTime() >= g.until() || !level.isLoaded(BlockPos.containing(g.at()))) {
				it.remove();
				continue;
			}
			Vec3 at = g.at();
			double r = g.radius();
			if (g.acid()) {
				level.sendParticles(Fx.miasma(ACID_COLOUR, 0.5F), at.x, at.y + 0.15, at.z, 5, r * 0.5, 0.05, r * 0.5, 0.0);
			} else {
				level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.1, at.z, 5, r * 0.5, 0.05, r * 0.5, 0.01);
				level.sendParticles(ParticleTypes.SMOKE, at.x, at.y + 0.3, at.z, 2, r * 0.4, 0.1, r * 0.4, 0.01);
			}
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(g.owner());
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at.x - r, at.y - 0.5, at.z - r, at.x + r, at.y + 2.0, at.z + r),
				e -> e.isAlive() && e instanceof Enemy && !(e instanceof Player) && !CONSCRIPTS.containsKey(e.getUUID())
					&& e.position().multiply(1.0, 0.0, 1.0).distanceToSqr(at.x, 0.0, at.z) <= r * r)) {
				if (g.acid()) {
					if (tick % 20 == 0) {
						e.hurtServer(level, owner != null ? level.damageSources().indirectMagic(owner, owner) : level.damageSources().magic(), ACID_POOL_DAMAGE);
						e.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 1), owner);
					}
				} else {
					e.igniteForSeconds(FIRE_TRAIL_BURN);
				}
			}
		}
	}

	/** Stormwyrm Blood Awakening: from each foe the breath struck, lightning jumps on to the nearest others, foe to foe. */
	private static void chainLightning(LivingEntity p, ServerLevel level, List<LivingEntity> struck) {
		Set<UUID> hit = new java.util.HashSet<>();
		for (LivingEntity e : struck) {
			hit.add(e.getUUID());
		}
		boolean any = false;
		for (LivingEntity first : struck) {
			LivingEntity from = first;
			for (int j = 0; j < STORM_CHAIN_JUMPS; j++) {
				LivingEntity src = from;
				LivingEntity next = null;
				double best = STORM_CHAIN_RANGE * STORM_CHAIN_RANGE;
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, src.getBoundingBox().inflate(STORM_CHAIN_RANGE),
					e -> e != src && e.isAlive() && foe(p, e) && !hit.contains(e.getUUID()) && !CONSCRIPTS.containsKey(e.getUUID()))) {
					double d = e.distanceToSqr(src);
					if (d < best) {
						best = d;
						next = e;
					}
				}
				if (next == null) {
					break;
				}
				hit.add(next.getUUID());
				Fx.stroke(level, src.getBoundingBox().getCenter(), next.getBoundingBox().getCenter(), 0.12F, STORM_COLOUR);
				next.hurtServer(level, attack(level, p), STORM_CHAIN_DAMAGE);
				fx(next, MobEffects.SLOWNESS, STORM_BREATH_SECONDS, 0);
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, next.getX(), next.getY(0.5), next.getZ(), 10, 0.3, 0.4, 0.3, 0.1);
				from = next;
				any = true;
			}
		}
		if (any) {
			sound(p, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.5F, 1.8F);
		}
	}

	// ---- Blood Awakening per-blood helpers (Patches 3 and 4) ----------------------------------------------------------------

	/**
	 * Beastfolk Blood Awakening (Andy: "each look needs their own"): Tawny's Feral Sprint runs faster, and every other look
	 * gets its own run after its own move: Speed at {@code level} for {@link #BEAST_RUN_SECONDS} (the Arachnid's a skitter
	 * with a spring in it, {@code jump}).
	 */
	private static void beastRun(LivingEntity p, int level, boolean jump) {
		fx(p, MobEffects.SPEED, BEAST_RUN_SECONDS, level);
		if (jump) {
			fx(p, MobEffects.JUMP_BOOST, BEAST_RUN_SECONDS, 1);
		}
		burst(p, ParticleTypes.POOF, 8);
	}

	/** Kitsune Blood Awakening: blue foxfire leaps from them to the nearest foes, searing and blinding each. */
	private static void foxfire(LivingEntity p, ServerLevel level) {
		List<LivingEntity> foes = around(p, FOXFIRE_RANGE, e -> foe(p, e));
		foes.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
		Vec3 from = p.getEyePosition().subtract(0.0, 0.3, 0.0);
		for (int i = 0; i < Math.min(FOXFIRE_BOLTS, foes.size()); i++) {
			LivingEntity e = foes.get(i);
			Vec3 to = e.getBoundingBox().getCenter();
			Fx.beam(level, from, to, 0.12F, FOXFIRE_BLUE, 8);
			Fx.orb(level, to, 0.5F, FOXFIRE_BLUE, 12);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, to.x, to.y, to.z, 14, 0.3, 0.4, 0.3, 0.03);
			e.hurtServer(level, level.damageSources().indirectMagic(p, p), FOXFIRE_DAMAGE * (p instanceof Player pl ? kitsuneSorcery(pl) : KITSUNE_SPELL_POWER));
			fx(e, MobEffects.BLINDNESS, FOXFIRE_BLIND, 0);
		}
	}

	/** How much harder an awakened Kitsune's spells hit (1 for anyone else): kitsune are very powerful sorcerers. */
	public static float kitsuneSorcery(Player player) {
		return awakenedKitsune(player) ? KITSUNE_SPELL_POWER : 1.0F;
	}

	/** How much of a spell's mana an awakened Kitsune pays (1 for anyone else). */
	public static float kitsuneMana(Player player) {
		return awakenedKitsune(player) ? KITSUNE_MANA_COST : 1.0F;
	}

	private static boolean awakenedKitsune(Player player) {
		Kit kit = kit(player);
		return kit != null && kit.move == Move.FOXFIRE && TreeLocks.awakened(player);
	}

	/** Every second: the land round an awakened Dryad's bloom keeps quickening, a few crops and saplings at a time. */
	private static void tickQuickenings() {
		for (Iterator<Quickening> it = QUICKENINGS.iterator(); it.hasNext(); ) {
			Quickening q = it.next();
			ServerLevel level = q.level();
			if (level.getGameTime() >= q.until() || !Loaded.made(level, q.at())) {
				it.remove();
				continue;
			}
			int r = BLOOM_AWAKENED_REACH, grown = 0;
			// a few tries each second (most spots are bare ground), up to BLOOM_QUICKEN_PER_SECOND growths
			for (int i = 0; i < BLOOM_QUICKEN_PER_SECOND * 6 && grown < BLOOM_QUICKEN_PER_SECOND; i++) {
				BlockPos pos = q.at().offset(level.getRandom().nextInt(r * 2 + 1) - r, level.getRandom().nextInt(3) - 1, level.getRandom().nextInt(r * 2 + 1) - r);
				if (!Loaded.made(level, pos)) {
					continue; // the spot is in a neighbouring chunk that isn't made yet: skip it rather than wait for it
				}
				if (BoneMealItem.growCrop(new ItemStack(Items.BONE_MEAL), level, pos)) {
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3, 0.25, 0.25, 0.25, 0.0);
					grown++;
				}
			}
		}
	}

	/** A Scalebound fresh from shedding, with a keen eye. */
	static boolean keenAim(LivingEntity e) {
		Long until = KEEN_AIM.get(e.getUUID());
		return until != null && e.level().getGameTime() < until;
	}

	/** Every other tick: a keen-eyed Scalebound draws a bow half again as fast (as the hunter in the saddle does, {@link HunterBow}). */
	private static void tickKeenAim(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Long>> it = KEEN_AIM.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null || p.level().getGameTime() >= e.getValue()) {
				it.remove();
				continue;
			}
			if (p.isUsingItem() && p.getUseItem().getItem() instanceof net.minecraft.world.item.BowItem && p.getTicksUsingItem() < 20) {
				com.jaymoskingdoms.mixin.jobs.HunterDrawAccessor draw = (com.jaymoskingdoms.mixin.jobs.HunterDrawAccessor) p;
				draw.jaymoskingdoms$left(draw.jaymoskingdoms$left() - 1);
			}
		}
	}
}
