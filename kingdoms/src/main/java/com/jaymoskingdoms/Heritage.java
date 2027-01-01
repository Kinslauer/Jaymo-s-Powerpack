package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.Knowledge;
import com.jaymoskingdoms.night.vampires.Kinship;
import com.jaymoskingdoms.night.vampires.NightbornBlood;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.player.skills.TreeLocks;
import com.jaymoskingdoms.storm.StormSpells;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.57) Heritage, the idea of Origins remade as a step of character creation (MCA's destiny, then this, then the
 * class): where your blood comes from. Each heritage gives a point or two free in the attributes ({@link Stats}), a gift
 * and a flaw, all passive: powers stay the Powers mod's to find. Picked once, for life (an op can change it:
 * {@code /kingdom heritage set|clear|get}).
 *
 * <ul>
 * <li><b>Heartlander:</b> plain folk: two attribute points of your own choosing, no flaw.</li>
 * <li><b>Stoneborn:</b> mines faster; a little slower on foot.</li>
 * <li><b>Tideborn:</b> long breath, swims and mines well under water; (0.7.80) wet from touching water until 2 minutes
 * out of it, and hit harder while wet, harder again in the sea on the spring and king tides (with Jaymo's Powers); hungrier
 * once dry.</li>
 * <li><b>Sylvan:</b> lands soft, sneaks unseen; hits lighter.</li>
 * <li><b>Verdant:</b> green skin and antennae ({@link Verdants}), hunger drains slow in the sun; burns longer.</li>
 * <li><b>Emberborn:</b> (0.7.75) fire, lava and burning never hurt them, and they thrive in the heat; the cold (cold lands,
 * snow and freezing) saps their strength and speed and starves them. Embers glow under the skin of
 * their hands and in their eyes, and small flames rise off their hands (0.7.77, client EmberLook).</li>
 * <li><b>Frostborn:</b> never freezes, thrives in the cold; starves in the heat.</li>
 * <li><b>Nightborn:</b> stronger and quicker in the dark; weaker under the open sun.</li>
 * <li><b>Warrior-born:</b> starts far weaker than anyone (lighter blows, fewer hearts), and grows out of it as their
 * character level climbs; hits harder the worse they're hurt; always hungry.</li>
 * <li><b>Earthling:</b> (0.7.75) the Z Fighters' training-born race: the skill tree learns 25% faster; (0.7.92) near death
 * their ki flares with a random buff for a while ({@link EarthlingSurge}).</li>
 * <li><b>Stormborn:</b> (0.7.106) quicker under the open sky, and lightning never hurts them; in a thunderstorm their blows
 * throw a spark to a monster nearby. Deep underground they're sluggish. (0.7.154) Any rain sparks, the spark leaps on to a
 * second monster, and lightning charges them (Speed II, Strength I); Jaymo's Powers gives them Thunderclap on the left
 * hold, to call it down.</li>
 * <li><b>Dawnborn:</b> (0.7.106) Nightborn's mirror: stronger and slowly healing under the open sun, hitting the undead
 * harder; in the dark they hit lighter and hunger faster. (0.7.154) By day their blows set the undead alight; Jaymo's
 * Powers gives them Sunflare on the left hold.</li>
 * <li><b>Endborn:</b> (0.7.106, earned) now and then blink aside from an arrow or anything thrown; endermen don't mind
 * their stare. Water and rain hurt them a little, like an enderman.</li>
 * <li><b>Dragonblood:</b> (0.7.106, earned) fire and dragon's breath do them half harm; the hoard: the more gold they
 * carry the harder they hit, and carrying none they hit lighter.</li>
 * <li><b>Deepborn:</b> (0.7.106, earned) sneaking, they sense the creatures round them through walls (client); they never
 * set off sculk (the Warden can't hear them either). Blasts stun them, and the open sun dulls them.</li>
 * <li><b>Divine-born:</b> (0.7.262) the celestial blood: a halo and gold-touched skin, mends faster, smites the wicked, takes to
 * healing magic; (0.7.320) no need for food or sleep ({@link DivineBorn}).</li>
 * <li><b>Bio-built:</b> (0.7.262) a made being that absorbs downed foes to evolve through three forms, drains life from what
 * it hits and, at the last form, buds small copies ({@link BioBuilt}).</li>
 * <li><b>Rubber-folk:</b> (0.7.262) pink and stretchy: a longer reach, lost limbs regrown, weak foes swallowed for a heal, a
 * sweet tooth; rubber burns and pops ({@link RubberFolk}).</li>
 * <li><b>Beastfolk:</b> (0.7.490, Andy: missing Runic Races come in by family, races as variants) picked at the start: Arachnid,
 * Avian, Canine, Feline, Kitsune and Serpen are their looks ({@link HeritageVariants}). <b>Hollow:</b> earned: the risen dead (Zombie,
 * Skeleton, Wraith, Reaper) wake in one the undead struck down who got up again ({@link #hollowCheck}). (0.7.490) Every heritage and
 * look has a kit now, an ability, a gift and a flaw ({@link HeritageKits}); see docs/Races-Plan.md.</li>
 * </ul>
 * (0.7.106) Endborn, Dragonblood and Deepborn are earned, not picked at the start ({@link Kind#earned}): seeing the Ender
 * Dragon fall wakes the first two, slaying or taming any other dragon the Dragonblood, and killing a Warden or seeing
 * one dig away the Deepborn ({@link #unlockChecks}, {@link #died}). (0.7.140) The Stormborn is earned too: it wakes in a
 * Wind user whose power the storm corrupts (Jaymo's Powers' Stormbound). (0.7.320, Andy) The Divine-born too: it wakes in one
 * of the dead who dies again in the afterlife (Jaymo's Powers' Other World, {@link PowersCompat#amongTheDead}). (0.7.184) Earning one ({@link #UNLOCKED}) no
 * longer changes your own blood (the Blood Rite is gone): your children are born to your heritage or one you've earned
 * ({@link VillagerHeritage#passed}), and you take it up by living on as one of them ({@link Lineage}).
 * (0.7.75) Earthling, Warrior-born, Frostborn and Verdant are the Z Fighter lineages too: Jaymo's Powers gives anyone of
 * that blood its race (a Warrior-born's tail, a Verdant's mending and stretch punch, a Frostborn's ice prison
 * ({@link FrostPrison}) on left mouse held), Z Fighter or not. The heritage key ({@code ;}) wraps a Warrior-born's tail
 * away or lets it out.
 * (0.7.79) Every heritage but Heartlander and Warrior-born has a look of its own too, like the Emberborn's: marks on
 * the hands and forearms that glow in the dark, glowing eyes for most, a Tideborn's gills and fins (client HeritageLooks).
 * Each player carries an entity tag {@code jaymoskingdoms_heritage_<key>} for their heritage, so Jaymo's Powers can read
 * it without Kingdoms classes (a Z Fighter's lineage comes from it).
 * Villagers are born to a heritage too, MCA's and the settlements' own folk, with the same attachment and tag
 * ({@link VillagerHeritage}: the weights, their looks, a Warrior-born villager's tail wrapped or cut, their talk).
 */
public final class Heritage {
	/** Stoneborn: block break speed (a share), and walking speed lost (a share). */
	static final double STONE_MINING = 0.15, STONE_SLOW = 0.06;
	/** How much stronger a Stormborn's lightning spells are (Spell Power's lightning school; no lightning spell harms them, storm.StormShock). */
	static final double STORM_SPELL_POWER = 0.10;
	/** Tideborn: breath, swimming and mining under water; hunger out of the wet, as a factor. */
	static final double TIDE_OXYGEN = 3.0, TIDE_SWIM = 0.5, TIDE_SUBMERGED_MINING = 0.6;
	static final float TIDE_DRY_HUNGER = 1.2F;
	/**
	 * (0.7.80) Tideborn are wet from touching water (or rain) until this long out of it (2 min): then they're dry, and
	 * the hunger flaw sets in. Wet, their blows land this much harder (a share).
	 */
	static final int TIDE_WET_TICKS = 2400;
	static final double TIDE_WET_DAMAGE = 0.15;
	/**
	 * In sea water on the spring tides (new and full moon: the Pale Moon's pull, from Jaymo's Powers' tide model), a Tideborn's
	 * blows land this much harder again (a share), and this much at a king tide (Powers' {@code docs/Solar-Day-Plan.md} T4).
	 */
	static final double TIDE_SPRING_DAMAGE = 0.10, TIDE_KING_DAMAGE = 0.20;
	/** Sylvan: blocks you can fall without harm, the share off how far sneaking is seen, and the share off your blows. */
	static final double SYLVAN_SAFE_FALL = 1.5, SYLVAN_SNEAK = 0.1, SYLVAN_WEAK = 0.1;
	/** Verdant: hunger in the sun, as a factor, and how much longer fire burns (a share). */
	static final float VERDANT_SUN_HUNGER = 0.65F;
	/** (0.7.123) Verdant hunger in the spring sun, as a factor (Kitchen's seasons). */
	static final float VERDANT_SPRING_HUNGER = 0.5F;
	static final double VERDANT_BURN = 0.5;
	/**
	 * Emberborn: fire never hurts them and never stays lit on them. In the cold their blows and their walking speed drop
	 * by these shares; freezing (powder snow) takes the bigger ones. Both Emberborn and Frostborn: hunger where they
	 * thrive and where they don't. Wool clothes take a share of an Emberborn's cold penalties off a piece
	 * ({@link WoolClothes#WOOL_COLD_SHARE}).
	 */
	static final double EMBER_COLD_WEAK = 0.15, EMBER_COLD_SLOW = 0.10, EMBER_FREEZING_WEAK = 0.30, EMBER_FREEZING_SLOW = 0.20;
	static final float THRIVE_HUNGER = 0.8F, WILT_HUNGER = 1.25F;
	/** A biome this hot (base temperature) or hotter is hot; this cold or colder is cold. */
	static final float HOT = 1.0F, COLD = 0.2F;
	/**
	 * (0.7.123) With Kitchen's seasons, how much warmer a temperate land is in summer and colder in winter for {@link #hot}
	 * and {@link #cold}: plains (0.8) are hot in summer and cold in winter.
	 */
	static final float SUMMER_WARMTH = 0.25F, WINTER_CHILL = 0.8F;
	/** Nightborn: blows and speed in the dark (shares), blows in the sun (a share off). Dark: night, or light this low. */
	static final double NIGHT_DAMAGE = 0.1, NIGHT_SPEED = 0.05, SUN_WEAK = 0.1;
	static final int DARK_LIGHT = 7;
	/** Each Knowledge level adds this share to a player's heritage's percentage gifts (twice as strong at Knowledge 5, as Tough grows); flat gifts stay. */
	static final double GROWTH_PER_LEVEL = 0.2;
	/** A hunger or damage factor a gift lowers never grows below this. */
	static final float GROWN_FACTOR_FLOOR = 0.25F;
	/**
	 * Warrior-born: below {@code WOUNDED} of their health their blows land harder, from {@code FURY} there up to
	 * {@code FURY_MAX} at {@code DESPERATE} of their health (shares), and they're knocked back less, up to
	 * {@code FURY_KNOCKBACK}; hunger, as a factor.
	 */
	public static final float WARRIOR_WOUNDED = 0.5F, WARRIOR_DESPERATE = 0.15F;
	static final double WARRIOR_FURY = 0.10, WARRIOR_FURY_MAX = 0.35, WARRIOR_FURY_KNOCKBACK = 0.3;
	static final float WARRIOR_HUNGER = 1.2F;
	/** Earthling: skill experience, as a factor. */
	static final float EARTHLING_XP = 1.25F;
	/**
	 * (0.7.106) Stormborn: walking speed under the open sky, and lost deep underground (no sky, (0.7.154) below
	 * {@code STORM_DEEP_Y}), as shares. In a thunderstorm under the sky a blow throws a spark of this much harm to the
	 * nearest monster this close to what they hit. (0.7.154) Andy's buffs: any rain will do, and the spark leaps on to
	 * {@code STORM_SPARK_CHAIN} monsters in all, each the nearest to the last.
	 */
	static final double STORM_SKY_SPEED = 0.12, STORM_DEEP_SLOW = 0.08, STORM_SPARK_RANGE = 4.0;
	static final float STORM_SPARK_DAMAGE = 4.0F;
	static final int STORM_SPARK_CHAIN = 2, STORM_DEEP_Y = 0;
	/**
	 * (0.7.154) Charged: lightning that strikes a Stormborn (it never hurts) gives them Speed II and Strength I for this
	 * long (ticks). Jaymo's Powers' Thunderclap calls it down on purpose.
	 */
	static final int STORM_CHARGED_TICKS = 600;
	/** (0.7.106) A Stormborn throws a spark at most this often (ticks), so a target's hurt-immunity doesn't let them spam it. */
	static final int STORM_SPARK_EVERY = 10;
	/**
	 * (0.7.106) Dawnborn: blows in the sun, the share more against the undead, blows lost in the dark (shares); in the sun
	 * they heal this much this often (ticks); hunger in the dark, as a factor. (0.7.154) Andy's buffs: the numbers up, and
	 * by day their blows set the undead alight for {@code DAWN_UNDEAD_BURN} seconds.
	 */
	static final double DAWN_SUN_DAMAGE = 0.15, DAWN_DARK_WEAK = 0.1;
	static final float DAWN_UNDEAD = 0.3F, DAWN_HEAL = 1.0F, DAWN_DARK_HUNGER = 1.2F;
	static final int DAWN_HEAL_EVERY = 160, DAWN_UNDEAD_BURN = 4;
	/**
	 * (0.7.106) Endborn: the chance a projectile misses as they blink aside, how far they may land, and how long before
	 * they can again (ticks); water and rain hurt this much this often (ticks).
	 */
	static final float END_BLINK_CHANCE = 0.25F, END_WET_DAMAGE = 1.0F;
	static final double END_BLINK_RANGE = 8.0;
	static final int END_BLINK_COOLDOWN = 60, END_WET_EVERY = 40;
	/**
	 * (0.7.106) Dragonblood: the share of fire and dragon's breath they take; the hoard: blows harder by up to
	 * {@code DRAGON_HOARD_MAX} (a share) as their gold rises to {@code DRAGON_HOARD_FULL} ingots' worth (a nugget a
	 * ninth, a block nine), and lighter by {@code DRAGON_POOR} carrying none.
	 */
	static final float DRAGON_FIRE_TAKEN = 0.5F;
	static final double DRAGON_HOARD_MAX = 0.15, DRAGON_POOR = 0.1, DRAGON_HOARD_FULL = 64.0;
	/** (0.7.106) Deepborn: how long a blast stuns them (ticks); blows lost in the open sun (a share). */
	static final int DEEP_STUN_TICKS = 60;
	static final double DEEP_SUN_WEAK = 0.1;
	/**
	 * (0.7.106) The unlocks: seeing the Ender Dragon die within this far; a tamed dragon of theirs, or a digging Warden,
	 * within this far; looked for this often (ticks).
	 */
	static final double UNLOCK_DRAGON_RANGE = 192.0, UNLOCK_NEAR_RANGE = 20.0;
	static final int UNLOCK_EVERY = 100;
	/** The tag Jaymo's Powers reads to wrap a Warrior-born's tail away or let it out (it takes the tag off). */
	static final String TAIL_TOGGLE_TAG = "jaymoskingdoms_tail_toggle";
	/**
	 * Warrior-born start far weaker, to balance their potential: blows this much lighter and this much less max health
	 * (shares), both shrinking evenly to nothing by character level {@link #WARRIOR_GROWN_LEVEL}. Health is a share, not
	 * hearts: an empty stomach leaves four hearts, and taking four more off left a newcomer with half of one.
	 */
	static final double WARRIOR_GREEN_DAMAGE = 0.4, WARRIOR_GREEN_HEALTH = 0.4;
	/** The early weakness in health goes in this many even steps, so the bar doesn't flicker as they grow. */
	private static final int GREEN_HEALTH_STEPS = 4;
	static final int WARRIOR_GROWN_LEVEL = 20;
	/** The entity tag every player of a heritage carries: this, then the heritage's key. */
	public static final String TAG = "jaymoskingdoms_heritage_";
	/** How often the heritages that change with the light and the frost are looked at (ticks). */
	static final int TICK_EVERY = 20;
	/** (Motion patch 2) A swimming Tideborn's Dolphin's Grace outlasts each check by this many ticks, so it never flickers. */
	static final int TIDE_KICK_SLACK = 10;
	/**
	 * (0.7.87) Andy: "max height should only be accessible to verdant". (0.7.290) Every heritage's MCA Size and Width
	 * are kept to its body ({@link BodySizes}), checked this often (ticks) and whenever they save their MCA look.
	 */
	static final int SIZE_CHECK_EVERY = 200;

	/**
	 * The heritages: free points to spend as you like, an icon, and the attributes each gives a free point in (one entry a
	 * point). (0.7.106) An earned one isn't offered at the start: it's woken in play ({@link #UNLOCKED}) and (0.7.184) passed to
	 * your children ({@link VillagerHeritage#passed}).
	 */
	public enum Kind {
		// (Andy 2026-12-11) the birthplace page offers nine bloods: Hearthlander, Earthling, Sylvan, Emberborn, Frostborn,
		// Nightborn, Warrior-born, Dawnborn and Rubber-folk. The Stoneborn, Tideborn, Verdant and Beastfolk are earned now:
		// they wake in one who talks with their folk in a haven of theirs (Stoneborn, Tideborn, Beastfolk), reaches the
		// Verdant World (Verdant) or kills the beast that keeps a lair (Beastfolk) ({@link BloodWakes})
		HEARTLANDER(2, Items.WHEAT),
		STONEBORN(true, 0, Items.IRON_PICKAXE, Stats.Stat.GRIT, Stats.Stat.ENDURANCE),
		TIDEBORN(true, 0, Items.NAUTILUS_SHELL, Stats.Stat.AGILITY, Stats.Stat.ENDURANCE),
		SYLVAN(0, Items.OAK_SAPLING, Stats.Stat.AGILITY, Stats.Stat.FINESSE),
		VERDANT(true, 0, Items.MOSS_BLOCK, Stats.Stat.ENDURANCE, Stats.Stat.WITS),
		EMBERBORN(0, Items.BLAZE_POWDER, Stats.Stat.MIGHT, Stats.Stat.MIGHT),
		FROSTBORN(0, Items.SNOWBALL, Stats.Stat.GRIT, Stats.Stat.MIGHT),
		NIGHTBORN(0, Items.PHANTOM_MEMBRANE, Stats.Stat.FINESSE, Stats.Stat.WITS),
		WARRIORBORN(0, Items.IRON_SWORD, Stats.Stat.MIGHT, Stats.Stat.ENDURANCE),
		EARTHLING(0, Items.BOOK, Stats.Stat.WITS, Stats.Stat.ENDURANCE),
		STORMBORN(true, 0, Items.LIGHTNING_ROD.weathering().unaffected(), Stats.Stat.AGILITY, Stats.Stat.FINESSE),
		DAWNBORN(0, Items.SUNFLOWER, Stats.Stat.MIGHT, Stats.Stat.GRIT),
		ENDBORN(true, 0, Items.ENDER_PEARL, Stats.Stat.WITS, Stats.Stat.FINESSE),
		DRAGONBLOOD(true, 0, Items.DRAGON_BREATH, Stats.Stat.MIGHT, Stats.Stat.ENDURANCE),
		DEEPBORN(true, 0, Items.ECHO_SHARD, Stats.Stat.ENDURANCE, Stats.Stat.WITS),
		// (0.7.262, Andy's NOEA picks) three new bloods, picked at the start like the first ten; (0.7.320, Andy) the Divine-born
		// is earned now: it wakes in one who dies again in the afterlife ({@link #died})
		DIVINE(true, 0, Items.TOTEM_OF_UNDYING, Stats.Stat.ENDURANCE, Stats.Stat.WITS),
		// (0.7.501, Andy) earned now: it wakes in one who meets the Mad Tinkerer or is made an android ({@link #unlockChecks})
		BIOBUILT(true, 0, Items.COPPER_INGOT, Stats.Stat.MIGHT, Stats.Stat.GRIT),
		RUBBERFOLK(0, Items.PINK_PETALS, Stats.Stat.AGILITY, Stats.Stat.ENDURANCE),
		// (0.7.292) Andy: goblins and orcs as MCA villagers, "still monstrous with their proportions, Orcs are bigger,
		// goblins smaller, both green and repulsive with variations" ({@link Greenskins}): broods, never a player's
		GOBLIN(true, true, 0, Items.ROTTEN_FLESH, Stats.Stat.AGILITY, Stats.Stat.FINESSE),
		ORC(true, true, 0, Items.BONE, Stats.Stat.MIGHT, Stats.Stat.GRIT),
		// (0.7.490, Andy: missing Runic Races come in by family, races as variants, docs/Races-Plan.md) the beastfolk are picked at
		// the start (arachnid, avian, canine, feline, kitsune, serpen); the Hollow, the risen dead, are earned: they wake in one
		// the dead killed and who got up again ({@link #hollowCheck}). Appended last: ordinals are in packets and life stories.
		BEASTFOLK(true, 0, Items.RABBIT_FOOT, Stats.Stat.AGILITY, Stats.Stat.ENDURANCE),
		HOLLOW(true, 0, Items.SKELETON_SKULL, Stats.Stat.ENDURANCE, Stats.Stat.GRIT),
		// (Andy's nanite picks B2 to B7, 2026-12-09) the Swarm: a body part nanite, a mind kept as a stack. Earned: it wakes in a
		// Tinkerer who dies with the Mad Tinkerer's nanites in them, or who has opened every nanite power ({@link Swarms}).
		// Never passed to children (Q2). Appended last: ordinals are in packets and life stories.
		SWARM(true, 0, Items.AMETHYST_SHARD, Stats.Stat.WITS, Stats.Stat.AGILITY),
		// (Andy 2026-12-11, nonhuman starts b2 to b6) two peoples a player can be born to on the "Raised by another people" road
		// (LifeStory.Start#GREENSKIN, RaisedPeoples): the Hornkin, the Nether's bull-folk (HornkinBlood), and the illagers
		// (IllagerBlood). Earned: never offered on the first page; the road makes you one and they pass to your children.
		// Appended last: ordinals are in packets and life stories.
		HORNKIN(true, 0, Items.GOAT_HORN, Stats.Stat.MIGHT, Stats.Stat.ENDURANCE),
		ILLAGER(true, 0, Items.CROSSBOW, Stats.Stat.WITS, Stats.Stat.FINESSE),
		// (Andy, 2026-12-24) the Solmeri, who left for a heavier world: golden arms from birth ({@link Gravitas}, whose gifts and
		// flaws are the blood's). Earned: it wakes in whoever takes their throne ({@link GravitasPlayers#wake}), who may then pass it to
		// their children; but anyone may be born to it from their first life (Andy, 2026-12-24: "make it accessible from the start",
		// {@link #FROM_THE_START}). Appended last: ordinals are in packets and life stories.
		SOLMERI(true, 0, Items.GOLD_INGOT, Stats.Stat.MIGHT, Stats.Stat.GRIT),
		// Append to keep the ordinals in saved life stories stable.
		ELVEN(0, Items.BOW, Stats.Stat.FINESSE, Stats.Stat.WITS);

		/** Attribute points to spend as you like. */
		public final int freePoints;
		public final Item icon;
		public final List<Stats.Stat> bonuses;
		/** (0.7.106) Woken in play, not picked at the start. */
		public final boolean earned;
		/** (0.7.292) A monstrous brood (goblins, orcs): only ever born to their own, never a player's, never woken. */
		public final boolean brood;

		Kind(int freePoints, Item icon, Stats.Stat... bonuses) {
			this(false, freePoints, icon, bonuses);
		}

		Kind(boolean earned, int freePoints, Item icon, Stats.Stat... bonuses) {
			this(earned, false, freePoints, icon, bonuses);
		}

		Kind(boolean earned, boolean brood, int freePoints, Item icon, Stats.Stat... bonuses) {
			this.earned = earned;
			this.brood = brood;
			this.freePoints = freePoints;
			this.icon = icon;
			this.bonuses = List.of(bonuses);
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** (0.7.292) Every heritage a player could ever have: all but the broods. */
		public static Kind[] playable() {
			return java.util.Arrays.stream(values()).filter(k -> !k.brood).toArray(Kind[]::new);
		}

		/** Free points in {@code stat}. */
		public int bonus(Stats.Stat stat) {
			int n = 0;
			for (Stats.Stat s : this.bonuses) {
				if (s == stat) {
					n++;
				}
			}
			return n;
		}

		public static @Nullable Kind byKey(String key) {
			for (Kind k : values()) {
				if (k.key().equals(key)) {
					return k;
				}
			}
			return null;
		}

		/** What the screen lists for it: the free points, the gift, the flaw. */
		public List<Component> card() {
			return card(null);
		}

		/** (0.7.490) The card with the kit of look {@code variant} (null: the first look, the heritage's own kit). */
		public List<Component> card(HeritageVariants.@Nullable Variant variant) {
			List<Component> out = new ArrayList<>();
			if (this.freePoints > 0) {
				out.add(Component.translatable("heritage.jaymoskingdoms.free", this.freePoints * Stats.GIFT_STEP));
			}
			for (Stats.Stat stat : Stats.Stat.values()) {
				int n = bonus(stat);
				if (n > 0) {
					out.add(Component.translatable("heritage.jaymoskingdoms.bonus", n * Stats.GIFT_STEP, Component.translatable("stat.jaymoskingdoms." + stat.key())));
				}
			}
			// (0.7.490) a Rimewyrm takes no halving from fire (dealt), so its card leaves that out
			out.add(Component.translatable("heritage.jaymoskingdoms." + key() + (this == DRAGONBLOOD && HeritageKits.ownBreath(variant) ? ".gift_" + variant.key() : ".gift")));
			out.add(Component.translatable("heritage.jaymoskingdoms." + key() + ".flaw"));
			// (0.7.490) the kit: its ability, its gift, its flaw (the look's own once a look is picked, see card(Variant))
			out.addAll(HeritageKits.card(HeritageKits.kit(this, variant)));
			// (fifth edition) bloods that see in the dark as grey shapes ({@link Darkvision})
			if (Darkvision.has(this, variant)) {
				out.add(Component.translatable("heritage.jaymoskingdoms.darkvision"));
			}
			// (fifth edition) the race traits our bloods took ({@link BloodTraits})
			out.addAll(BloodTraits.card(this));
			// shared everyday physiology (diet, rest habits, reach and world presence)
			out.addAll(HeritagePhysiology.card(this, variant));
			// (0.7.221) and how far from human folk think it ({@link Prejudice})
			int shunned = Prejudice.degree(this);
			if (shunned > 0) {
				// (0.7.490) the Beastfolk and the Hollow have a line each (their degrees repeat another blood's)
				out.add(Component.translatable("heritage.jaymoskingdoms.shunned." + (this == BEASTFOLK || this == HOLLOW || this == ILLAGER ? key() : String.valueOf(shunned))));
			} else if (this == VERDANT) {
				// Andy: "verdants should also have the weakness shunned, but people dont necessarily show it": folk deal with
				// them anyway, so it's the card's line only, no worse prices or trust (Prejudice)
				out.add(Component.translatable("heritage.jaymoskingdoms.shunned.verdant"));
			}
			return out;
		}
	}

	/**
	 * Each player's heritage (its key). Saved, kept through death, synced to everyone (its own player's screens, and since
	 * 0.7.75 everyone's view of an Emberborn's glow, client EmberLook).
	 */
	public static final AttachmentType<String> HERITAGE = AttachmentRegistry.create(JaymosKingdoms.id("heritage"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));

	/**
	 * On a Hollow: the golden blood they were born to before they were turned, by its look ({@link #GOLDEN_BASE}: the first;
	 * empty: they weren't).
	 * Being turned takes a life's heritage and never the power someone has, and Gravitas is the Solmeri's
	 * ({@link #goldenBlood}). Saved, kept through death, synced to everyone; any other new heritage takes it off.
	 */
	static final AttachmentType<String> GOLDEN_BEFORE = AttachmentRegistry.create(JaymosKingdoms.id("golden_before"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));
	static final String GOLDEN_BASE = "solmeri";

	/**
	 * (0.7.80) What every client needs for a heritage's look ({@code client/HeritageLooks}): {@link #LOOK_WET} a Tideborn
	 * who's wet, {@link #LOOK_UNSEEN} a Sylvan whose glow goes out entirely when they sneak (a Thief, or with a Stealth
	 * perk). Synced to everyone, not saved.
	 */
	public static final AttachmentType<Integer> LOOK = AttachmentRegistry.create(JaymosKingdoms.id("heritage_look"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final int LOOK_WET = 1, LOOK_UNSEEN = 2;
	/**
	 * How much of the early weakness of the Warrior-born and the Solmeri is left ({@link #green}), in hundredths, for their own
	 * client: a Solmeri's flight goes slower with it ({@link SolmeriFlight#top}). Not saved.
	 */
	public static final AttachmentType<Integer> GREEN = AttachmentRegistry.create(JaymosKingdoms.id("heritage_green"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
	/** (0.7.80) A Tideborn's ticks left wet. Saved. */
	static final AttachmentType<Integer> WET = AttachmentRegistry.create(JaymosKingdoms.id("heritage_wet"), builder -> builder.persistent(Codec.INT));

	/**
	 * (0.7.106) The earned heritages a player has woken (their keys). Saved, kept through death, synced to its own player
	 * (the screen shows them).
	 */
	public static final AttachmentType<List<String>> UNLOCKED = AttachmentRegistry.create(JaymosKingdoms.id("heritage_unlocked"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath()
			.syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));

	/**
	 * Earned heritages woken since this player last died, shown as one toast when they next respawn after a death
	 * ({@link Awoke}), never as a chat line (Andy, 2026-12-10). Saved, kept through death.
	 */
	static final AttachmentType<List<String>> UNSHOWN = AttachmentRegistry.create(JaymosKingdoms.id("heritage_unshown"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	/**
	 * (0.7.106) The Blood Rite. (0.7.184) Gone, replaced by {@link Lineage}: still registered so the ones players carry
	 * load, and read, it crumbles and tells them where their blood went.
	 */
	public static Item RITE_ITEM;
	/** (0.7.106) When each Endborn may next blink aside (game time). */
	private static final Map<UUID, Long> BLINK_READY = new HashMap<>();
	/** (0.7.106) When each Stormborn last threw a spark (game time). */
	private static final Map<UUID, Long> SPARKED = new HashMap<>();

	/**
	 * Server → player: pick a heritage (the screen opens; {@code forced}: it can't be shut without picking).
	 */
	public record Open(boolean forced) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("heritage_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.forced), buf -> new Open(buf.readBoolean()));

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** Player → server: they picked heritage {@code kind} (its ordinal), (0.7.214) in its look {@code variant} (0: the first). */
	public record Choose(int kind, int variant) implements CustomPacketPayload {
		public static final Type<Choose> TYPE = new Type<>(JaymosKingdoms.id("heritage_choose"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Choose> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.kind);
				buf.writeVarInt(p.variant);
			}, buf -> new Choose(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Choose> type() {
			return TYPE;
		}
	}

	/** Server → player, on respawning after a death: the earned heritages woken since (their keys), for the toast. */
	public record Awoke(List<String> keys) implements CustomPacketPayload {
		public static final Type<Awoke> TYPE = new Type<>(JaymosKingdoms.id("heritage_awoke"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Awoke> CODEC = CustomPacketPayload.codec(
			(p, buf) -> ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).encode(buf, p.keys),
			buf -> new Awoke(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).decode(buf)));

		@Override
		public Type<Awoke> type() {
			return TYPE;
		}
	}

	private Heritage() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("blood_rite"));
		RITE_ITEM = Registry.register(BuiltInRegistries.ITEM, key, new Rite(new Item.Properties().setId(key).stacksTo(16).rarity(Rarity.RARE)));
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Choose.TYPE, Choose.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Awoke.TYPE, Awoke.CODEC);
		// back from a death: the heritages woken since come up as one toast
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> {
			if (!alive) {
				showWoken(player);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Choose.TYPE, (payload, context) -> choose(context.player(), payload.kind(), payload.variant()));
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.player;
			if (HeritageVariants.legacyElf(player)) {
				set(player, Kind.ELVEN, true);
				HeritageVariants.set(player, HeritageVariants.of(player));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Heritage::tick);
		// (a Solmeri's fists are theirs only while the hand is empty, from the tick it empties to the tick it fills)
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.EQUIPMENT_CHANGE.register((entity, slot, previous, next) -> {
			if (slot == net.minecraft.world.entity.EquipmentSlot.MAINHAND && entity instanceof ServerPlayer player) {
				solmeriFists(player);
			}
		});
		// (0.7.645) a heritage's own blood, for Powers' bleeding
		PowersCompat.heritageBlood();
		// (0.7.490) the risen are forgotten with the world, so singleplayer's next world never wakes a Hollow from this one
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RISEN.clear());
		// Emberborn: fire, lava, hot floors and burning never hurt
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player
			&& source.is(DamageTypeTags.IS_FIRE) && is(player, Kind.EMBERBORN)));
		// (0.7.106) Stormborn: lightning never hurts ((0.7.154) it charges them); Endborn: now and then blink aside from
		// what's thrown or shot
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player)
			|| !(source.is(DamageTypeTags.IS_LIGHTNING) && is(player, Kind.STORMBORN) && charged(player)) && !blink(player, source));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && taken > 0.0F) {
				stunned(player, source);
				// (0.7.490) so the blow isn't read as a heal lost next second (HeritageKits.healing)
				HeritageKits.settle(player);
			}
			if (taken > 0.0F) {
				struck(entity, source);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register(Heritage::died);
		// (0.7.490) the kits: the abilities, the gifts and the flaws of every heritage and look (HeritageKits)
		HeritageKits.register();
		HornkinBlood.register();
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			BLINK_READY.remove(handler.player.getUUID());
			SPARKED.remove(handler.player.getUUID());
		});
	}

	public static @Nullable Kind of(Player player) {
		String key = player.getAttached(HERITAGE);
		return key == null ? null : Kind.byKey(key);
	}

	public static boolean is(Player player, Kind kind) {
		return of(player) == kind;
	}

	/**
	 * Whether {@code player} was born to the Solmeri's golden blood: one of them, or a Hollow who was one before they were
	 * turned. Everything of the gold asks this, never the heritage itself. Called by Powers too (reflection). Either side.
	 */
	public static boolean goldenBlood(Player player) {
		Kind kind = of(player);
		return kind == Kind.SOLMERI || kind == Kind.HOLLOW && !player.getAttachedOrElse(GOLDEN_BEFORE, "").isEmpty();
	}

	/** {@code player} is turned into a Hollow, quietly ({@link Hollows}): the gold in them, if they were born with it, stays. */
	public static void turnHollow(ServerPlayer player) {
		HeritageVariants.Variant look = HeritageVariants.of(player);
		String before = !goldenBlood(player) ? "" : player.getAttachedOrElse(GOLDEN_BEFORE, look == null ? GOLDEN_BASE : look.key());
		set(player, Kind.HOLLOW, true);
		player.setAttached(GOLDEN_BEFORE, before);
		Skills.refresh(player);
	}

	/**
	 * One turned before {@link #GOLDEN_BEFORE} was kept gets it back: only those born to the blood ever learn to fly by flying
	 * or come home to Solmere, and a new life wipes both.
	 */
	static void recallGold(ServerPlayer player) {
		if (of(player) == Kind.HOLLOW && !player.hasAttached(GOLDEN_BEFORE) && Gravitas.of(player) != null
			&& (player.hasAttached(SolmeriFlight.WINGS) || player.hasAttached(GravitasPlayers.HOME_FOUND))) {
			player.setAttached(GOLDEN_BEFORE, GOLDEN_BASE);
			Skills.refresh(player);
		}
	}

	/**
	 * (Awakening pick) Whether {@code player}'s body mends fast enough to take metal into the bone (Jaymo's Powers' Bonding Vat
	 * asks by reflection): the Verdant, and vampires and werewolves.
	 */
	public static boolean healsFast(Player player) {
		return is(player, Kind.VERDANT) || Kinship.monster(player);
	}

	/** Opens the heritage screen for {@code player} (if their client has this mod). */
	public static void ask(ServerPlayer player, boolean forced) {
		if (ServerPlayNetworking.canSend(player, Open.TYPE)) {
			ServerPlayNetworking.send(player, new Open(forced));
		}
	}

	/** Whether the heritage screen can be put up for {@code player} (their client has this mod). */
	public static boolean canAsk(ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, Open.TYPE);
	}

	private static void choose(ServerPlayer player, int ordinal, int variant) {
		Kind[] all = Kind.values();
		if (ordinal < 0 || ordinal >= all.length) {
			return;
		}
		Kind kind = all[ordinal];
		if (of(player) != null) {
			return;
		}
		if (kind.earned && !unlocked(player, kind)) {
			return;
		}
		set(player, kind);
		HeritageVariants.choose(player, kind, variant);
		// (character creation: the class comes next)
		if (!Classes.decided(player)) {
			Classes.ask(player, true);
		}
	}

	/** Makes {@code player} of heritage {@code kind}: its look (a Verdant's green), its attributes, the word of it. */
	static void set(ServerPlayer player, Kind kind) {
		set(player, kind, false);
	}

	/** (0.7.525) {@link #set(ServerPlayer, Kind)}; {@code quiet}: no word of it (one turned says it their own way: {@link Hollows}). */
	static void set(ServerPlayer player, Kind kind, boolean quiet) {
		Kind was = of(player);
		player.setAttached(HERITAGE, kind.key());
		player.removeAttached(GOLDEN_BEFORE);
		tag(player, kind);
		look(player, was, kind);
		Stats.settle(player);
		Skills.refresh(player);
		if (McaCompat.LOADED) {
			McaBridge.keepBody(player);
		}
		if (quiet) {
			return;
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.0F);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.heritage.chosen", Component.translatable("heritage.jaymoskingdoms." + kind.key()))
			.withStyle(ChatFormatting.GOLD));
		Fanfare.title(player, Component.translatable("heritage.jaymoskingdoms." + kind.key()), Component.translatable("message.jaymoskingdoms.heritage.title"));
	}

	/** {@code /unlockall undo}: the heritage's tag and what hangs off it brought back in line with the saved heritage. */
	static void retag(ServerPlayer player) {
		tag(player, of(player));
		Stats.settle(player);
		Skills.refresh(player);
		if (McaCompat.LOADED) {
			McaBridge.keepBody(player);
		}
	}

	/** Takes {@code player}'s heritage away (and asks again). */
	static void clear(ServerPlayer player) {
		Kind was = of(player);
		player.removeAttached(HERITAGE);
		player.removeAttached(GOLDEN_BEFORE);
		tag(player, null);
		look(player, was, null);
		Stats.settle(player);
		Skills.refresh(player);
	}

	/** Puts the tag of heritage {@code kind} on {@code player}, and takes every other heritage's off. */
	private static void tag(ServerPlayer player, @Nullable Kind kind) {
		for (Kind k : Kind.values()) {
			if (k == kind) {
				player.addTag(TAG + k.key());
			} else {
				player.removeTag(TAG + k.key());
			}
		}
	}

	/** A Verdant is green ({@link Verdants#SHADE}, seen by everyone); leaving it behind takes the green away. */
	private static void look(ServerPlayer player, @Nullable Kind was, @Nullable Kind now) {
		if (now == Kind.VERDANT && !Verdants.is(player)) {
			player.setAttached(Verdants.SHADE, (player.getRandom().nextFloat() + player.getRandom().nextFloat()) / 2.0F);
		} else if (was == Kind.VERDANT && now != Kind.VERDANT) {
			player.removeAttached(Verdants.SHADE);
		}
	}

	// ---- effects -----------------------------------------------------------------------------------------------

	/** How much a percentage gift of {@code entity}'s heritage has grown: 1 and a fifth more for each Knowledge level (players only). */
	static double grow(LivingEntity entity) {
		return entity instanceof Player player ? 1.0 + GROWTH_PER_LEVEL * Knowledge.level(player) : 1.0;
	}

	/** A factor that lowers something (0.8: a fifth less) with the share it lowers by grown, down to {@link #GROWN_FACTOR_FLOOR}. */
	static float saving(LivingEntity entity, float factor) {
		return Math.max(GROWN_FACTOR_FLOOR, (float) (1.0 - (1.0 - factor) * grow(entity)));
	}

	/** A factor above 1 that raises something (1.1: a tenth more) with the share it raises by grown. */
	static float boost(LivingEntity entity, float factor) {
		return 1.0F + (float) ((factor - 1.0F) * grow(entity));
	}

	/** Puts {@code player}'s heritage on them as they stand (the attributes that don't change with the light). */
	public static void attributes(ServerPlayer player) {
		Kind kind = of(player);
		if (kind != null && !player.entityTags().contains(TAG + kind.key())) {
			// (picked before the tags were kept)
			tag(player, kind);
		}
		if (kind == Kind.VERDANT && !Verdants.is(player)) {
			// (the green isn't kept through death on its own)
			look(player, null, kind);
		}
		Skills.modifier(player, Attributes.BLOCK_BREAK_SPEED, "heritage_mining", kind == Kind.STONEBORN ? STONE_MINING * grow(player) : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		Skills.modifier(player, Attributes.MOVEMENT_SPEED, "heritage_slow", kind == Kind.STONEBORN ? -STONE_SLOW : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		Skills.modifier(player, Attributes.OXYGEN_BONUS, "heritage_breath", kind == Kind.TIDEBORN ? TIDE_OXYGEN : 0.0, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(player, Attributes.WATER_MOVEMENT_EFFICIENCY, "heritage_swim", kind == Kind.TIDEBORN ? TIDE_SWIM : 0.0, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(player, Attributes.SUBMERGED_MINING_SPEED, "heritage_submerged", kind == Kind.TIDEBORN ? TIDE_SUBMERGED_MINING : 0.0, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(player, Attributes.SAFE_FALL_DISTANCE, "heritage_soft", kind == Kind.SYLVAN ? SYLVAN_SAFE_FALL : 0.0, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_weak", kind == Kind.SYLVAN ? -SYLVAN_WEAK : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		Skills.modifier(player, Attributes.BURNING_TIME, "heritage_burn",
			kind == Kind.VERDANT ? VERDANT_BURN : kind == Kind.EMBERBORN ? -1.0 : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		if (kind != Kind.EMBERBORN) {
			Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_chill", 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			Skills.modifier(player, Attributes.MOVEMENT_SPEED, "heritage_chill", 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
		if (kind != Kind.NIGHTBORN) {
			Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_night", 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			Skills.modifier(player, Attributes.MOVEMENT_SPEED, "heritage_night", 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
		if (kind != Kind.WARRIORBORN) {
			Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_fury", 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			Skills.modifier(player, Attributes.KNOCKBACK_RESISTANCE, "heritage_fury", 0.0, AttributeModifier.Operation.ADD_VALUE);
		}
		if (kind != Kind.TIDEBORN) {
			Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_tide", 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_tide_spring", 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
		// (0.7.106) the new bloods' modifiers that change with where they stand, taken off everyone else
		if (kind != Kind.STORMBORN) {
			Skills.modifier(player, Attributes.MOVEMENT_SPEED, "heritage_sky", 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
		// a Stormborn's lightning spells (Spell Power's lightning school, when it is there) a little stronger
		Holder<Attribute> sky = StormSpells.lightningPower();
		if (sky != null) {
			Skills.modifier(player, sky, "heritage_storm_spells", kind == Kind.STORMBORN ? STORM_SPELL_POWER : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
		if (kind != Kind.DAWNBORN && kind != Kind.DEEPBORN) {
			Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_sun", 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
		if (kind != Kind.DRAGONBLOOD) {
			Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_hoard", 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
		green(player, kind);
		solmeriFists(player);
		// (0.7.262) the Bio-built's form, the Rubber-folk's stretch and burn (taken off everyone else)
		BioBuilt.attributes(player, kind);
		RubberFolk.attributes(player, kind);
		// the Hornkin's body, and the sickness and chill taken off everyone else
		HornkinBlood.attributes(player, kind);
		// the illager-born's height
		IllagerBlood.attributes(player, kind);
		// a born orc's bigger body
		RaisedPeoples.attributes(player, kind);
		// a Solmeri's golden hands, and (born to the blood, never won at a throne) whether they are a lodestone
		if (goldenBlood(player)) {
			GravitasPlayers.born(player, 0);
			Gravitas.settleLodestone(player);
		}
		// (0.7.214) the variant's trait
		HeritageVariants.traits(player);
		// (0.7.490) and the kit's gifts and flaws that are plain attributes
		HeritageKits.attributes(player);
		// everyday physiology attributes (such as Endborn reach)
		HeritagePhysiology.attributes(player);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % TICK_EVERY != 0) {
			return;
		}
		boolean sizes = McaCompat.LOADED && server.getTickCount() % SIZE_CHECK_EVERY == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Loaded.under(player)) {
				continue;
			}
			Kind kind = of(player);
			look(player, kind);
			recallGold(player);
			// (0.7.364) Andy: "stoneborn can now breath underwater because they dont need air"
			if (kind == Kind.STONEBORN && player.getAirSupply() < player.getMaxAirSupply()) {
				player.setAirSupply(player.getMaxAirSupply());
			}
			if (sizes) {
				McaBridge.keepBody(player);
			}
			if (kind == Kind.NIGHTBORN) {
				// stronger and quicker in the dark, weaker under the open sun
				double damage = 0.0, speed = 0.0;
				if (dark(player)) {
					// (0.7.88) a Nightborn vampire's grows under a Blood Moon
					double bonus = NightbornBlood.darkBonus(player);
					damage = NIGHT_DAMAGE * bonus * grow(player);
					speed = NIGHT_SPEED * bonus * grow(player);
				} else if (inSun(player)) {
					damage = -SUN_WEAK;
				}
				Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_night", damage, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
				Skills.modifier(player, Attributes.MOVEMENT_SPEED, "heritage_night", speed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			} else if (kind == Kind.WARRIORBORN) {
				// the worse they're hurt, the harder they fight
				float rage = rage(player);
				Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_fury", fury(rage) * grow(player), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
				Skills.modifier(player, Attributes.KNOCKBACK_RESISTANCE, "heritage_fury", WARRIOR_FURY_KNOCKBACK * rage * grow(player), AttributeModifier.Operation.ADD_VALUE);
				green(player, kind);
			} else if (kind == Kind.EMBERBORN) {
				// flame won't take on them; the cold saps them, freezing worst of all
				if (player.isOnFire()) {
					player.clearFire();
				}
				double weak = 0.0, slow = 0.0;
				if (player.getTicksFrozen() > 0) {
					weak = EMBER_FREEZING_WEAK;
					slow = EMBER_FREEZING_SLOW;
				} else if (chilled(player)) {
					weak = EMBER_COLD_WEAK;
					slow = EMBER_COLD_SLOW;
				}
				// knitted wool keeps some of it off, a share a piece
				double bare = 1.0 - WoolClothes.warmth(player);
				Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_chill", -weak * bare, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
				Skills.modifier(player, Attributes.MOVEMENT_SPEED, "heritage_chill", -slow * bare, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			} else if (kind == Kind.FROSTBORN && player.getTicksFrozen() > 0) {
				player.setTicksFrozen(0);
			} else if (kind == Kind.STORMBORN) {
				// quicker under the open sky, sluggish deep underground
				double speed = openSky(player) ? STORM_SKY_SPEED * grow(player) : deep(player) ? -STORM_DEEP_SLOW : 0.0;
				Skills.modifier(player, Attributes.MOVEMENT_SPEED, "heritage_sky", speed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			} else if (kind == Kind.DAWNBORN) {
				// the sun strengthens and mends them; the dark dulls them
				boolean sun = inSun(player);
				Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_sun", sun ? DAWN_SUN_DAMAGE * grow(player) : dark(player) ? -DAWN_DARK_WEAK : 0.0,
					AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
				if (sun && server.getTickCount() % DAWN_HEAL_EVERY == 0 && player.getHealth() < player.getMaxHealth() && !PowersCompat.dead(player)) {
					player.heal(DAWN_HEAL);
				}
			} else if (kind == Kind.ENDBORN) {
				// water burns them like an enderman
				if (player.isInWaterOrRain() && server.getTickCount() % END_WET_EVERY == 0 && !player.isCreative() && !player.isSpectator()) {
					player.hurtServer(player.level(), player.damageSources().drown(), END_WET_DAMAGE);
				}
			} else if (kind == Kind.DRAGONBLOOD) {
				Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_hoard", hoard(player), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			} else if (kind == Kind.DEEPBORN) {
				Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_sun", inSun(player) ? -DEEP_SUN_WEAK : 0.0,
					AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			} else if (goldenBlood(player)) {
				// weak at first, as the Warrior-born, and growing out of it with the level
				green(player, kind);
			}
			// (0.7.490) the kit's gifts and flaws that follow the weather and the land
			HeritageKits.tick(player, server.getTickCount());
			// everyday physiology ticks (insomnia pace, creeper aversion)
			HeritagePhysiology.tick(player, server.getTickCount());
			if (server.getTickCount() % UNLOCK_EVERY == 0) {
				unlockChecks(player);
			}
		}
	}

	/**
	 * (0.7.80) A Tideborn gets wet touching water (or rain) and dries {@link #TIDE_WET_TICKS} after; wet, they hit harder.
	 * A Sylvan who's a Thief or has a Stealth perk can't be seen glowing while sneaking. Both go on {@link #LOOK}.
	 */
	private static void look(ServerPlayer player, @Nullable Kind kind) {
		int look = 0;
		if (kind == Kind.TIDEBORN) {
			// (Blood Awakening, Patch 2) rain soaks an awakened Tideborn through: they stay wet twice as long after it
			int soak = TreeLocks.awakened(player) && !player.isInWater() && player.isInWaterOrRain() ? HeritageKits.TIDE_RAIN_SOAK : 1;
			int left = player.isInWaterOrRain() ? TIDE_WET_TICKS * soak : Math.max(0, player.getAttachedOrElse(WET, 0) - TICK_EVERY);
			player.setAttached(WET, left);
			boolean wet = left > 0;
			Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_tide", wet ? TIDE_WET_DAMAGE * grow(player) : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_tide_spring", springTide(player) * grow(player), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			look = wet ? LOOK_WET : 0;
			// (Powers' Motion patch 2) the faster kick: only Tideborn (and Jaymo's Powers' swimming Xeno forms)
			// swim with a dolphin's grace (Andy: "only tideborn or swimming xeno get the boost")
			if (player.isSwimming()) {
				player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DOLPHINS_GRACE,
					TICK_EVERY + TIDE_KICK_SLACK, 0, true, false));
			}
		} else if (kind == Kind.SYLVAN && unseen(player)) {
			look = LOOK_UNSEEN;
		}
		if (player.getAttachedOrElse(LOOK, 0) != look) {
			if (look == 0) {
				player.removeAttached(LOOK);
			} else {
				player.setAttached(LOOK, look);
			}
		}
	}

	/** A Thief, or anyone who's learned a Stealth perk. */
	static boolean unseen(ServerPlayer player) {
		if (Classes.is(player, Classes.PlayerClass.THIEF)) {
			return true;
		}
		Skills.Progress progress = Skills.of(player);
		for (Skills.Perk perk : Skills.Perk.values()) {
			if (perk.pillar == Skills.Pillar.STEALTH && progress.rank(perk) > 0) {
				return true;
			}
		}
		return false;
	}

	/** A Tideborn's share more on the big tides: in sea water at a spring tide ({@link #TIDE_SPRING_DAMAGE}) or a king tide ({@link #TIDE_KING_DAMAGE}); 0 otherwise. */
	static double springTide(ServerPlayer player) {
		if (!player.isInWater() || !player.level().getBiome(player.blockPosition()).is(net.minecraft.tags.BiomeTags.IS_OCEAN)
			&& !player.level().getBiome(player.blockPosition()).is(net.minecraft.tags.BiomeTags.IS_BEACH)) {
			return 0.0;
		}
		return PowersCompat.kingTide(player.level()) ? TIDE_KING_DAMAGE : PowersCompat.springTide(player.level()) ? TIDE_SPRING_DAMAGE : 0.0;
	}

	/** A Tideborn who's still wet (touched water within {@link #TIDE_WET_TICKS}). */
	static boolean wet(ServerPlayer player) {
		return player.isInWaterOrRain() || player.getAttachedOrElse(WET, 0) > 0;
	}

	/** What is left of {@code player}'s early weakness, 1 (none grown) to 0, as their client has it too ({@link #GREEN}). */
	public static double greenLeft(Player player) {
		return player.getAttachedOrElse(GREEN, 0) / 100.0;
	}

	/** How much of a Warrior-born's early weakness is left, 1 (none grown) to 0 (character level {@link #WARRIOR_GROWN_LEVEL}). */
	static double greenness(ServerPlayer player) {
		return Math.clamp(1.0 - Stats.characterLevel(Skills.of(player)) / (double)WARRIOR_GROWN_LEVEL, 0.0, 1.0);
	}

	/**
	 * A Warrior-born's early weakness, as it stands now (taken off everyone else). (Andy, 2026-12-24: "all Solmeri start
	 * relatively weaker. like Warriorborn") one born Solmeri has the same, and Powers' Gravitas moves read it off this
	 * modifier ({@code GravitasKit#strength}) so they grow with the level too.
	 */
	private static void green(ServerPlayer player, @Nullable Kind kind) {
		double left = kind == Kind.WARRIORBORN || goldenBlood(player) ? greenness(player) : 0.0;
		int hundredths = (int)Math.round(left * 100.0);
		if (player.getAttachedOrElse(GREEN, 0) != hundredths) {
			player.setAttached(GREEN, hundredths);
		}
		Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_green", -WARRIOR_GREEN_DAMAGE * left, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		Skills.modifier(player, Attributes.MAX_HEALTH, "heritage_green_health", -WARRIOR_GREEN_HEALTH * Math.ceil(GREEN_HEALTH_STEPS * left) / GREEN_HEALTH_STEPS,
			AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		if (player.getHealth() > player.getMaxHealth()) {
			player.setHealth(player.getMaxHealth());
		}
	}

	/**
	 * What a Solmeri's bare hand adds to their blows (Andy, 2026-12-26: "Solmeri punches should hit as hard as a stone sword to
	 * start and only increase from there"): enough that the punch lands with a stone sword's blow while their early weakness
	 * ({@link #green}) is whole, so growing out of it only adds. Nothing while they hold anything.
	 */
	private static void solmeriFists(ServerPlayer player) {
		double more = 0.0;
		if (goldenBlood(player) && player.getMainHandItem().isEmpty()) {
			double bare = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
			more = Math.max(0.0, stoneSword(bare) / (1.0 - WARRIOR_GREEN_DAMAGE) - bare);
		}
		Skills.modifier(player, Attributes.ATTACK_DAMAGE, "heritage_solmeri_fists", more, AttributeModifier.Operation.ADD_VALUE);
	}

	/** A stone sword's blow in a hand that hits for {@code bare} on its own. */
	static double stoneSword(double bare) {
		return new ItemStack(Items.STONE_SWORD).getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,
			net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY).compute(Attributes.ATTACK_DAMAGE, bare, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
	}

	/** Night where they stand, or a dark place. */
	public static boolean dark(ServerPlayer player) {
		Level level = player.level();
		BlockPos pos = player.blockPosition();
		return level.getMaxLocalRawBrightness(pos) <= DARK_LIGHT || level.isDarkOutside() && level.canSeeSky(pos);
	}

	/** Day, under the open sky, no rain. */
	static boolean inSun(ServerPlayer player) {
		Level level = player.level();
		BlockPos pos = player.blockPosition().above();
		return level.isBrightOutside() && level.canSeeSky(pos) && !level.isRainingAt(pos) && !Parasols.shade(player);
	}

	/** The factor on {@code player}'s hunger drain from their heritage, where they are now. */
	public static float exhaustion(ServerPlayer player) {
		Kind kind = of(player);
		if (kind == null) {
			return 1.0F;
		}
		// (0.7.490) times the kit's (the Canine's ravenous, the risen's small appetite)
		return HeritageKits.hunger(player) * switch (kind) {
			case TIDEBORN -> wet(player) ? 1.0F : TIDE_DRY_HUNGER;
			case VERDANT -> inSun(player) ? saving(player, spring(player) ? VERDANT_SPRING_HUNGER : VERDANT_SUN_HUNGER) : 1.0F;
			case EMBERBORN -> hot(player) ? saving(player, THRIVE_HUNGER)
				: chilled(player) ? 1.0F + (WILT_HUNGER - 1.0F) * (float) (1.0 - WoolClothes.warmth(player)) : 1.0F;
			case FROSTBORN -> cold(player) ? saving(player, THRIVE_HUNGER) : hot(player) ? WILT_HUNGER : 1.0F;
			case WARRIORBORN -> WARRIOR_HUNGER;
			case DAWNBORN -> dark(player) ? DAWN_DARK_HUNGER : 1.0F;
			case HORNKIN -> HornkinBlood.hunger(player);
			default -> 1.0F;
		};
	}

	/**
	 * (0.7.123) The land's warmth where {@code player} stands: its biome's, and with Kitchen's seasons a temperate land
	 * (plains, forests) is warmer in summer and colder in winter, enough to be hot or cold for an Emberborn or Frostborn.
	 */
	private static float temperature(ServerPlayer player) {
		float base = player.level().getBiome(player.blockPosition()).value().getBaseTemperature();
		if (!KitchenCompat.temperate(base)) {
			return base;
		}
		String season = KitchenCompat.season(player.level());
		return "summer".equals(season) ? base + SUMMER_WARMTH : "winter".equals(season) ? base - WINTER_CHILL : base;
	}

	/** (0.7.123) Verdant in spring: everything's growing, so the sun feeds them even more. */
	static boolean spring(ServerPlayer player) {
		return "spring".equals(KitchenCompat.season(player.level()));
	}

	static boolean hot(ServerPlayer player) {
		return temperature(player) >= HOT;
	}

	static boolean cold(ServerPlayer player) {
		return temperature(player) <= COLD;
	}

	/** In the cold, for an Emberborn: a cold land (snow, ice, the frozen peaks, a temperate land in winter), or freezing. */
	static boolean chilled(ServerPlayer player) {
		return cold(player) || player.getTicksFrozen() > 0;
	}

	/**
	 * (0.7.96) How furious a wounded Warrior-born (or anyone, on the client's side: health is synced) is: 0 above
	 * {@link #WARRIOR_WOUNDED} of their health, rising to 1 at {@link #WARRIOR_DESPERATE}.
	 */
	public static float rage(LivingEntity entity) {
		float share = entity.getHealth() / Math.max(1.0F, entity.getMaxHealth());
		return share >= WARRIOR_WOUNDED ? 0.0F : Math.clamp((WARRIOR_WOUNDED - share) / (WARRIOR_WOUNDED - WARRIOR_DESPERATE), 0.0F, 1.0F);
	}

	/** The extra blow (a share) at {@code rage}: none at 0, {@link #WARRIOR_FURY} as it starts, {@link #WARRIOR_FURY_MAX} at 1. */
	static double fury(float rage) {
		return rage <= 0.0F ? 0.0 : WARRIOR_FURY + (WARRIOR_FURY_MAX - WARRIOR_FURY) * rage;
	}

	/** Earthling: the factor on skill experience. */
	public static float xpFactor(Player player) {
		return is(player, Kind.EARTHLING) ? 1.0F + (float) ((EARTHLING_XP - 1.0F) * grow(player)) : 1.0F;
	}

	/** Jaymo's Powers' bodies that reform on their next ability (Regenerators#abilityUsed). */
	static final String REGENERATORS = "com.jaymospowers.core.handicap.Regenerators";

	/** The heritage key: a Warrior-born's tail, a Bio-built's or Rubber-folk's engulfing, else the kit's ability ({@link HeritageKits#press}). */
	static void gift(ServerPlayer player) {
		Kind kind = of(player);
		// (Andy's Limb by Limb picks, Jaymo's Powers) a Bio-built, Rubber-folk or Verdant down for want of legs gets them back
		// on their ability, and the key goes on to do what it does
		PowersCompat.sprintMove(REGENERATORS, "abilityUsed", player);
		// (Powerborne picks) sprinting: a Divine-born's healing ward, an Emberborn's rise and crash (Jaymo's Powers)
		if (player.isSprinting() && !player.isShiftKeyDown()) {
			if ((kind == Kind.DIVINE || PowersCompat.stayedDivine(player)) && PowersCompat.sprintMove("com.jaymospowers.divine.DivineWard", "ward", player)) {
				return;
			}
			if (kind == Kind.EMBERBORN && PowersCompat.sprintMove("com.jaymospowers.power.ember.EmberCrash", "crash", player)) {
				return;
			}
		}
		// one who stayed at the Judge: Alight when there are feathers to bring back, else their own heritage's key
		if (kind != Kind.DIVINE && !player.isShiftKeyDown() && PowersCompat.stayedDivine(player) && PowersCompat.alight(player)) {
			return;
		}
		// (Awakening pick) a Rubber-folk or a Verdant, sprinting: the stretching grab (Jaymo's Powers)
		if ((kind == Kind.RUBBERFOLK || kind == Kind.VERDANT) && player.isSprinting() && !player.isShiftKeyDown() && PowersCompat.reel(player)) {
			return;
		}
		// (Blood Awakening, Andy 2026-11-23) a Verdant who has learned it grows a lost limb back now (Jaymo's Powers); with
		// nothing lost, the key is as it was
		if (kind == Kind.VERDANT && TreeLocks.awakened(player)
			&& PowersCompat.sprintMove("com.jaymospowers.power.zfighter.ZFighterLineage", "regrowNow", player)) {
			return;
		}
		if (kind == Kind.SYLVAN && player.isShiftKeyDown()) {
			// (Avatar Addon pick) sneaking, a Sylvan's key is the vines: the grapple at what they aim at, the hook looking up
			VineArts.sylvan(player);
		} else if (kind == Kind.STONEBORN && player.isShiftKeyDown()) {
			// (Avatar Addon pick) sneaking, a Stoneborn's key is Earth Search: ore straight below
			StoneSense.search(player);
		} else if (kind == Kind.WARRIORBORN) {
			if (player.isShiftKeyDown()) {
				// (0.7.490) sneaking, the key is the war cry instead
				HeritageKits.press(player);
			} else {
				player.addTag(TAIL_TOGGLE_TAG);
			}
		} else if (kind == Kind.FROSTBORN && player.isShiftKeyDown() && Cogtails.is(HeritageVariants.of(player))) {
			// (Cogtail picks) sneaking, a Cogtail's key folds the tail flat up the back, or lets it down
			Cogtails.fold(player);
		} else if (kind == Kind.BIOBUILT) {
			// (0.7.288) on a downed foe it starts (or stops) absorbing it; else, in the last form, it buds copies
			BioBuilt.press(player);
		} else if (kind == Kind.RUBBERFOLK) {
			// (0.7.288) starts (or stops) swallowing a weak foe
			RubberFolk.press(player);
		} else if (kind == Kind.DIVINE && !player.isShiftKeyDown() && PowersCompat.alight(player)) {
			// Alight (Jaymo's Powers): the feathers come back; sneaking, the key is still the kit's ability
		} else {
			// (0.7.490) every other heritage and look: its kit's ability (or, for a left-mouse hold, a word on how to use it)
			HeritageKits.press(player);
		}
	}

	/**
	 * Jaymo's Powers calls this by name: one of the just chose to stay in the high places at the Judge. Their own blood
	 * stays what it is (Andy: "they just get the buffs and the halo, no change in heritage otherwise"): Powers marks them,
	 * {@link DivineBorn} counts them as its own, and here the Divine-born heritage and the afterlife's road open to them
	 * as for one who died there.
	 */
	public static void stayed(ServerPlayer player) {
		unlock(player, Kind.DIVINE);
		Deeds.done(player, RoadLocks.DIVINE_DEED);
	}

	/** Sylvan: the share off how far sneaking is seen. */
	public static double sneak(Player player) {
		return is(player, Kind.SYLVAN) ? SYLVAN_SNEAK * grow(player) : 0.0;
	}

	// ---- (0.7.106) the new bloods -----------------------------------------------------------------------------------

	/** Under the open sky (nothing overhead), in the Overworld's light: a Stormborn's home. */
	static boolean openSky(ServerPlayer player) {
		return player.level().canSeeSky(player.blockPosition().above());
	}

	/** Deep underground: no sky overhead and (0.7.154, was below the sea) below {@link #STORM_DEEP_Y}. */
	static boolean deep(ServerPlayer player) {
		return !player.level().canSeeSky(player.blockPosition().above()) && player.getY() < STORM_DEEP_Y;
	}

	/** A Dragonblood's hoard: their blows' share more (or less, carrying no gold at all) for the gold they carry. */
	static double hoard(ServerPlayer player) {
		double gold = 0.0;
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.is(Items.GOLD_INGOT) || stack.is(Items.RAW_GOLD)) {
				gold += stack.getCount();
			} else if (stack.is(Items.GOLD_NUGGET)) {
				gold += stack.getCount() / 9.0;
			} else if (stack.is(Items.GOLD_BLOCK)) {
				gold += stack.getCount() * 9.0;
			}
		}
		return gold <= 0.0 ? -DRAGON_POOR : DRAGON_HOARD_MAX * grow(player) * Math.min(1.0, gold / DRAGON_HOARD_FULL);
	}

	/** An Endborn shot at or hit by something thrown: now and then they blink aside, and it misses (true). */
	private static boolean blink(ServerPlayer player, DamageSource source) {
		if (!source.is(DamageTypeTags.IS_PROJECTILE) || !is(player, Kind.ENDBORN) || player.isDeadOrDying()
			|| !(player.level() instanceof ServerLevel level) || player.isInvulnerableTo(level, source)) {
			return false;
		}
		long now = player.level().getGameTime();
		Long ready = BLINK_READY.get(player.getUUID());
		if (ready != null && now < ready || player.getRandom().nextFloat() >= Math.min(0.9, END_BLINK_CHANCE * grow(player))) {
			return false;
		}
		for (int tries = 0; tries < 16; tries++) {
			double x = player.getX() + (player.getRandom().nextDouble() - 0.5) * 2.0 * END_BLINK_RANGE;
			double y = player.getY() + player.getRandom().nextInt(5) - 2;
			double z = player.getZ() + (player.getRandom().nextDouble() - 0.5) * 2.0 * END_BLINK_RANGE;
			double fromX = player.getX(), fromY = player.getY(), fromZ = player.getZ();
			if (player.randomTeleport(x, y, z, true, state -> false)) {
				BLINK_READY.put(player.getUUID(), now + END_BLINK_COOLDOWN);
				player.level().playSound(null, fromX, fromY, fromZ, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 1.2F);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 1.2F);
				return true;
			}
		}
		return false;
	}

	/** A Deepborn caught in a blast: the noise stuns them for a moment. */
	private static void stunned(ServerPlayer player, DamageSource source) {
		if (source.is(DamageTypeTags.IS_EXPLOSION) && is(player, Kind.DEEPBORN)) {
			player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, DEEP_STUN_TICKS + 40, 0, false, false, true));
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, DEEP_STUN_TICKS, 2, false, false, true));
		}
	}

	/**
	 * Called from the hurt mixin ({@code LivingEntityHurtMixin}) for every blow to {@code target}: a Dragonblood (player or
	 * villager) takes half from fire and dragon's breath; a Dawnborn hits the undead harder.
	 */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		Kind mine = VillagerHeritage.of(target);
		if (mine == Kind.DRAGONBLOOD && !HeritageKits.ownBreath(HeritageVariants.of(target)) && (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypes.DRAGON_BREATH))) {
			amount *= saving(target, DRAGON_FIRE_TAKEN);
		} else if (mine == Kind.BIOBUILT && (source.is(DamageTypeTags.IS_LIGHTNING) || source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC))) {
			// (0.7.262) a made body is brittle to lightning and magic
			amount *= BioBuilt.BRITTLE;
		} else if (mine == Kind.RUBBERFOLK) {
			// (0.7.262) rubber pops
			amount *= RubberFolk.taken(source);
		}
		// (0.7.490) the kits: what each look's flaws and gifts do to a blow taken, and to one dealt
		if (mine == Kind.BIOBUILT && target instanceof ServerPlayer player) {
			amount = BioResponses.taken(player, source, amount);
		}
		amount = HeritageKits.taken(target, source, amount);
		amount = BloodTraits.taken(target, source, amount);
		amount = HornkinBlood.taken(target, source, amount);
		if (source.getEntity() instanceof LivingEntity striker) {
			amount = HeritageKits.dealt(striker, target, source, amount);
			amount = IllagerBlood.dealt(striker, source, amount);
		}
		Entity by = source.getEntity();
		if (!(by instanceof LivingEntity attacker) || by != source.getDirectEntity() || target.level().isClientSide()) {
			return amount;
		}
		Kind kind = VillagerHeritage.of(attacker);
		if (kind == Kind.DAWNBORN && target.is(EntityTypeTags.UNDEAD)) {
			amount *= 1.0F + (float) (DAWN_UNDEAD * grow(attacker));
			// (0.7.154) by day the sun in their blows sets the dead alight
			if (target.level().isBrightOutside()) {
				target.igniteForSeconds(DAWN_UNDEAD_BURN);
			}
		} else if (kind == Kind.DIVINE) {
			// (0.7.262) the Divine-born smite the wicked
			amount *= DivineBorn.smite(attacker, target);
		}
		return BloodTraits.savage(attacker, amount);
	}

	/**
	 * (0.7.154) Lightning struck a Stormborn: charged, Speed II and Strength I for a while, and the crackle of it. Always
	 * true (the strike still does them no harm).
	 */
	private static boolean charged(ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, STORM_CHARGED_TICKS, 1));
		player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, STORM_CHARGED_TICKS, 0));
		player.level().sendParticles(Fx.CRACKLE, player.getX(), player.getY(0.5), player.getZ(), 12, 0.3, 0.6, 0.3, 0.1);
		return true;
	}

	/**
	 * A blow that landed on {@code target}: a Stormborn player's, in a thunderstorm ((0.7.154) or any rain) under open
	 * sky, throws a spark.
	 */
	private static void struck(LivingEntity target, DamageSource source) {
		if (source.getEntity() instanceof Player attacker && source.getEntity() == source.getDirectEntity() && is(attacker, Kind.STORMBORN)
			&& attacker.level().isRaining() && attacker.level().canSeeSky(attacker.blockPosition().above())
			&& attacker.level() instanceof ServerLevel level) {
			spark(level, attacker, target);
		}
	}

	/** A Stormborn's spark: from what they hit to the nearest monster close by (not them, not it); one a swing at most. */
	private static void spark(ServerLevel level, LivingEntity attacker, LivingEntity target) {
		long now = level.getGameTime();
		Long last = SPARKED.get(attacker.getUUID());
		if (last != null && now - last < STORM_SPARK_EVERY && now >= last) {
			return;
		}
		SPARKED.put(attacker.getUUID(), now);
		// (0.7.154) it leaps on from each it strikes to the nearest monster not yet struck
		List<LivingEntity> struck = new ArrayList<>();
		LivingEntity from = target;
		for (int n = 0; n < STORM_SPARK_CHAIN; n++) {
			LivingEntity at = from;
			LivingEntity nearest = null;
			double best = STORM_SPARK_RANGE * STORM_SPARK_RANGE;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, at.getBoundingBox().inflate(STORM_SPARK_RANGE),
				e -> e != attacker && e != target && !struck.contains(e) && e.isAlive() && e instanceof Enemy)) {
				double d = e.distanceToSqr(at);
				if (d < best) {
					best = d;
					nearest = e;
				}
			}
			if (nearest == null) {
				return;
			}
			// a line of sparks between them
			double fx = at.getX(), fy = at.getY(0.6), fz = at.getZ();
			double tx = nearest.getX(), ty = nearest.getY(0.6), tz = nearest.getZ();
			for (int i = 0; i <= 8; i++) {
				double t = i / 8.0;
				level.sendParticles(Fx.CRACKLE, fx + (tx - fx) * t, fy + (ty - fy) * t, fz + (tz - fz) * t, 2, 0.05, 0.05, 0.05, 0.0);
			}
			level.playSound(null, tx, ty, tz, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.4F, 1.6F);
			nearest.hurtServer(level, level.damageSources().lightningBolt(), STORM_SPARK_DAMAGE);
			struck.add(nearest);
			from = nearest;
		}
	}

	// ---- (0.7.106) earned heritages ------------------------------------------------------------------------------

	/** (Andy, 2026-12-24) The earned bloods anyone may be born to from their first life, woken or not. */
	static final java.util.Set<Kind> FROM_THE_START = java.util.Set.of(Kind.SOLMERI);

	/**
	 * Whether {@code player} may be born to {@code kind}: any heritage that isn't earned, one open {@link #FROM_THE_START}, or an
	 * earned one they have woken ({@link #woken}).
	 */
	public static boolean unlocked(Player player, Kind kind) {
		return FROM_THE_START.contains(kind) || woken(player, kind);
	}

	/**
	 * Whether {@code player} has woken earned heritage {@code kind} (one that isn't earned always counts). A blood open
	 * {@link #FROM_THE_START} counts only once its deed is done, not for having been born to it.
	 */
	public static boolean woken(Player player, Kind kind) {
		if (kind.brood) {
			// (0.7.292) a goblin's or an orc's blood is never a player's
			return false;
		}
		if (!kind.earned) {
			return true;
		}
		// (0.7.501) a blood a player already has is theirs (a Bio-built from before it was earned keeps it)
		if (kind == of(player) && !FROM_THE_START.contains(kind)) {
			return true;
		}
		List<String> keys = player.getAttached(UNLOCKED);
		return keys != null && keys.contains(kind.key());
	}

	/** Opens earned heritage {@code kind} to {@code player} without a word (a new life finding what an old one woke, {@link Swarms#newLife}). */
	static void unlockQuietly(ServerPlayer player, Kind kind) {
		if (!kind.earned || kind.brood || unlocked(player, kind)) {
			return;
		}
		List<String> keys = new ArrayList<>(player.getAttachedOrElse(UNLOCKED, List.of()));
		keys.add(kind.key());
		player.setAttached(UNLOCKED, List.copyOf(keys));
	}

	/**
	 * Wakes earned heritage {@code kind} in {@code player} even while it is the blood they were born to: one who is Stoneborn
	 * from before that blood was earned still has to wake it for a later life ({@link BloodWakes}). The toast comes as for
	 * {@link #unlock}.
	 */
	static void unlockForLater(ServerPlayer player, Kind kind) {
		List<String> keys = player.getAttachedOrElse(UNLOCKED, List.of());
		if (kind == of(player) && !keys.contains(kind.key()) && kind.earned && !kind.brood) {
			List<String> next = new ArrayList<>(keys);
			next.add(kind.key());
			player.setAttached(UNLOCKED, List.copyOf(next));
			List<String> unshown = new ArrayList<>(player.getAttachedOrElse(UNSHOWN, List.of()));
			unshown.add(kind.key());
			player.setAttached(UNSHOWN, List.copyOf(unshown));
			return;
		}
		unlock(player, kind);
	}

	/**
	 * Wakes earned heritage {@code kind} in {@code player}, once ((0.7.184) their children can carry it). They hear of it as
	 * a toast the next time they respawn after a death ({@link #showWoken}).
	 */
	public static void unlock(ServerPlayer player, Kind kind) {
		if (!kind.earned || kind.brood || woken(player, kind)) {
			return;
		}
		List<String> keys = new ArrayList<>(player.getAttachedOrElse(UNLOCKED, List.of()));
		keys.add(kind.key());
		player.setAttached(UNLOCKED, List.copyOf(keys));
		// (Andy, 2026-12-10) no chat line: it waits for their next respawn after a death, and comes up there as a toast
		List<String> unshown = new ArrayList<>(player.getAttachedOrElse(UNSHOWN, List.of()));
		unshown.add(kind.key());
		player.setAttached(UNSHOWN, List.copyOf(unshown));
	}

	/** {@code player} is back from a death: the earned heritages woken since come up as one toast (the chime plays with it). */
	private static void showWoken(ServerPlayer player) {
		List<String> unshown = player.getAttached(UNSHOWN);
		if (unshown == null || unshown.isEmpty() || !ServerPlayNetworking.canSend(player, Awoke.TYPE)) {
			return;
		}
		ServerPlayNetworking.send(player, new Awoke(unshown));
		player.removeAttached(UNSHOWN);
	}

	/**
	 * Every {@link #UNLOCK_EVERY} ticks, what's round {@code player} that wakes an earned heritage: the Ender Dragon dying
	 * near them (Endborn and Dragonblood), a dragon of any mod tamed by them close by (Dragonblood), a Warden digging
	 * away close by (Deepborn).
	 */
	static void unlockChecks(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || player.isSpectator()) {
			return;
		}
		hollowCheck(player);
		// (/unlockall) a new character of one who unlocked everything has every earned heritage open again
		if (TestUnlocks.everything(player)) {
			TestUnlocks.heritages(player);
		}
		// (Andy's nanite pick B4) a Tinkerer who has opened every nanite power wakes the Swarm
		Swarms.unlockCheck(player);
		// (0.7.501, Andy) the Bio-built wake in one who meets the Mad Tinkerer (Jaymo's Powers' wandering scientist) or is made an
		// android by him; the cast-out road opens with it
		if (!unlocked(player, Kind.BIOBUILT) && (PowersCompat.android(player) || !level.getEntities((Entity)null,
			player.getBoundingBox().inflate(UNLOCK_NEAR_RANGE), e -> e.entityTags().contains(PowersCompat.TINKERER_TAG)).isEmpty())) {
			unlock(player, Kind.BIOBUILT);
			Deeds.done(player, RoadLocks.BIOBUILT_DEED);
		}
		// (getDragons() leaves out a dying dragon: its health is already 0)
		for (EnderDragon dragon : level.getEntities(EntityTypes.ENDER_DRAGON, d -> d.dragonDeathTime > 0)) {
			if (dragon.distanceTo(player) < UNLOCK_DRAGON_RANGE) {
				unlock(player, Kind.ENDBORN);
				unlock(player, Kind.DRAGONBLOOD);
			}
		}
		// (0.7.140) a wind the storm has taken (Jaymo's Powers' Stormbound) wakes the Stormborn
		if (!unlocked(player, Kind.STORMBORN) && "wind".equals(PowersCompat.power(player)) && PowersCompat.corrupted(player)) {
			unlock(player, Kind.STORMBORN);
		}
		var near = player.getBoundingBox().inflate(UNLOCK_NEAR_RANGE);
		if (!unlocked(player, Kind.DEEPBORN)) {
			if (!level.getEntitiesOfClass(Warden.class, near, w -> w.getPose() == Pose.DIGGING).isEmpty()) {
				unlock(player, Kind.DEEPBORN);
			}
		}
		if (!unlocked(player, Kind.DRAGONBLOOD)) {
			for (LivingEntity tame : level.getEntitiesOfClass(LivingEntity.class, near, e -> e instanceof OwnableEntity && dragon(e))) {
				if (((OwnableEntity)tame).getOwner() == player) {
					unlock(player, Kind.DRAGONBLOOD);
				}
			}
		}
	}

	/**
	 * (0.7.490) The Hollow wake in one who was killed by the undead and got up again, a moment after rising, each of them once.
	 * Held in memory only, and cleared when the server stops: a restart in between forgets who was struck down, so the wake is missed, never given by mistake.
	 */
	public static final java.util.Set<UUID> RISEN = new java.util.HashSet<>();
	/** (0.7.490) How long after rising before the Hollow wake (ticks of the check; they must live through it). */
	static final int HOLLOW_RISE_GRACE = 1;

	private static void hollowCheck(ServerPlayer player) {
		if (RISEN.contains(player.getUUID()) && player.isAlive() && player.tickCount > HOLLOW_RISE_GRACE) {
			RISEN.remove(player.getUUID());
			unlock(player, Kind.HOLLOW);
		}
	}

	/** A dragon of any mod (its id says so), the Ender Dragon too. */
	static boolean dragon(Entity entity) {
		return entity instanceof EnderDragon || BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath().contains("dragon");
	}

	/**
	 * Something died: a dragon slain by a player wakes their Dragonblood, a Warden their Deepborn. (0.7.320) One of the dead
	 * dying again in the afterlife wakes their Divine-born.
	 */
	private static void died(LivingEntity entity, DamageSource source) {
		if (entity instanceof ServerPlayer dead && !unlocked(dead, Kind.HOLLOW) && source.getEntity() instanceof LivingEntity killer
			&& killer.is(EntityTypeTags.UNDEAD)) {
			// (0.7.490) struck down by the dead: if you get up again, it is not quite as you were ({@link #hollowCheck})
			RISEN.add(dead.getUUID());
		}
		if (entity instanceof ServerPlayer dead && PowersCompat.amongTheDead(dead)) {
			unlock(dead, Kind.DIVINE);
			// (0.7.606) and the afterlife's road with it
			Deeds.done(dead, RoadLocks.DIVINE_DEED);
		}
		if (!(source.getEntity() instanceof ServerPlayer player)) {
			return;
		}
		if (dragon(entity)) {
			unlock(player, Kind.DRAGONBLOOD);
		} else if (entity instanceof Warden) {
			unlock(player, Kind.DEEPBORN);
		}
	}

	/** (0.7.106) The Blood Rite. (0.7.184) Read, it crumbles: an earned blood is taken up through your children now. */
	static final class Rite extends Item {
		Rite(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (player instanceof ServerPlayer sp) {
				sp.getItemInHand(hand).consume(1, sp);
				level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.SAND_BREAK, SoundSource.PLAYERS, 0.8F, 0.8F);
				sp.sendSystemMessage(Component.translatable("message.jaymoskingdoms.heritage.rite_crumbles").withStyle(ChatFormatting.GRAY));
			}
			return InteractionResult.SUCCESS;
		}
	}

	// ---- for ops ------------------------------------------------------------------------------------------------

	/** {@code /kingdom heritage set|clear|get|unlock}, for ops. */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		var players = Commands.argument("players", EntityArgument.players());
		// (0.7.106) wake an earned heritage in them, as if they'd earned it
		var unlockPlayers = Commands.argument("players", EntityArgument.players());
		for (Kind kind : Kind.values()) {
			if (!kind.earned || kind.brood) {
				continue;
			}
			unlockPlayers.then(Commands.literal(kind.key()).executes(c -> {
				int n = 0;
				for (ServerPlayer p : EntityArgument.getPlayers(c, "players")) {
					if (kind == Kind.SWARM) {
						// (Andy 2026-12-10) woken as if earned: kept on the world, so it opens again in a new life
						Swarms.wake(p);
					}
					unlock(p, kind);
					n++;
				}
				int count = n;
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.heritage.unlocked", count,
					Component.translatable("heritage.jaymoskingdoms." + kind.key())), true);
				return n;
			}));
		}
		for (Kind kind : Kind.values()) {
			if (kind.brood) {
				// (0.7.292) goblins and orcs are villagers only
				continue;
			}
			players.then(Commands.literal(kind.key()).executes(c -> {
				int n = 0;
				for (ServerPlayer p : EntityArgument.getPlayers(c, "players")) {
					set(p, kind);
					n++;
				}
				int count = n;
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.heritage.set", count,
					Component.translatable("heritage.jaymoskingdoms." + kind.key())), true);
				return n;
			}));
		}
		return Commands.literal("heritage").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("set").then(players))
			.then(Commands.literal("unlock").then(unlockPlayers))
			.then(Commands.literal("clear").then(Commands.argument("players", EntityArgument.players()).executes(c -> {
				int n = 0;
				for (ServerPlayer p : EntityArgument.getPlayers(c, "players")) {
					clear(p);
					ask(p, true);
					n++;
				}
				int count = n;
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.heritage.cleared", count), true);
				return n;
			})))
			.then(Commands.literal("get").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
				ServerPlayer p = EntityArgument.getPlayer(c, "player");
				Kind kind = of(p);
				c.getSource().sendSuccess(() -> kind == null ? Component.translatable("command.jaymoskingdoms.heritage.none", p.getDisplayName())
					: Component.translatable("command.jaymoskingdoms.heritage.is", p.getDisplayName(), Component.translatable("heritage.jaymoskingdoms." + kind.key())), false);
				return 1;
			})));
	}
}
