package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import java.util.Set;
import com.jaymospowers.core.wounds.Downed;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Dismemberment: a bladed weapon's blow can take off a head, an arm or a leg (humanoids only: {@link #DISMEMBERABLE}).
 * Any blade does it at {@link #BLADE_CHANCE}; Darktide's katana slash at {@link #KATANA_CHANCE} against humanoid mobs.
 * A player hit always has {@link #PLAYER_CHANCE}, whatever the weapon. Where the blow lands picks the part: a player's
 * aim (the height and side of the target their crosshair crosses), a mob's at random.
 * <ul>
 * <li>The part flies off as a {@link SeveredPart} and the body is drawn without it, to the corpse (Jaymo's Kitchen reads
 * the {@code jaymoskitchen.missing.<part>} tags).</li>
 * <li><b>Head</b>: a player dies on the spot and sees through their fallen head until they respawn. Zombies and
 * skeletons ({@link #HEADLESS_UNDEAD}) fight on without one, blind: they go by sound alone ({@link BlindHead}), and a
 * headless skeleton's arrows go wild, loosed at the noise. Any other mob either
 * drops dead or staggers about blind for a few seconds first ({@link #STAGGER_CHANCE}).</li>
 * <li><b>Arm</b>: whatever that hand held falls, and it holds nothing more.</li>
 * <li><b>Leg</b>: slowed hard, and with both gone barely moving and never jumping.</li>
 * </ul>
 * A player's lost limbs never grow back by themselves, not even by dying (Andy, 0.18.87: a respawn keeps every lost arm
 * and leg, only a lost head comes back): only a Hermit Bean, being Verdant, or a Kingdoms heritage that mends (Bio-built on its own, Rubber-folk with a swallow) regrows them ({@link #regrow}). A blunt blow breaks a limb instead ({@link Fractures}).
 * <p>
 * (0.14.2) Wounds phase 3: no more flat random sever. A part comes off on <b>overkill</b> ({@link #severOnOverkill},
 * called by {@code Wounds}): a blade's blow on a limb that's already broken, or one that takes the head past zero, for more
 * than {@link #SEVER_OVERKILL} of that part's health, at {@code min(1, SEVER_BASE * scale)}. The old chances are the
 * scale: {@link #RATE} times the blade's chance over a plain blade's ({@link #BLADE_CHANCE}; the katana's is four
 * times), skeletons {@link #SKELETON_CHANCE_SCALE} times. A severed limb stays at zero and broken in Wounds.
 */
public final class Dismember {
	/**
	 * Andy (2026-12-21: "The head comes off with the whole spine", picked "Only when the head is torn, blown or crushed off",
	 * "and only a low chance"): a head torn or blown off (never a blade's clean chop, {@link #CLEAN_CUTS}) pulls the whole spine
	 * out of the body after it this often ({@link SeveredPart#hasSpine}). A crushed skull leaves no head to pull one. Jaymo's
	 * Kitchen's Vanilla+ severing uses the same.
	 */
	public static final float SPINE_CHANCE = 0.2F;
	public static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_LEG = 8, LEFT_LEG = 16;
	public static final int ARMS = RIGHT_ARM | LEFT_ARM, LEGS = RIGHT_LEG | LEFT_LEG;
	public static final int[] PARTS = {HEAD, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG};
	/** Chances per blow: any blade against a humanoid mob, the katana slash, any blow against a player. */
	public static final float BLADE_CHANCE = 0.05F, KATANA_CHANCE = 0.20F, PLAYER_CHANCE = 0.05F;
	/** Skeletons' bones resist being knocked off easily (harder hits and more blows to break loose). */
	public static final float SKELETON_CHANCE_SCALE = 0.75F;
	/**
	 * (0.11.101) Every chance to sever, times this (Andy: "way too many dismemberments and decapitations ... 50%"); halved
	 * again (Andy, 2026-11-29: "further increase dismember rarity").
	 */
	public static final float RATE = 0.25F;
	/** A blow has to land at least this hard (after armour) to sever anything: no taking heads with a tap. */
	public static final float MIN_DAMAGE = 3.0F;
	/** Share of the body from the top that's the head, and from the feet up that's the legs. */
	public static final double HEAD_SHARE = 0.22, LEG_SHARE = 0.4;
	/** A mob's blow picks the head this often; the rest is arms and legs evenly. */
	public static final float MOB_HEAD_CHANCE = 0.2F;
	/** A beheaded mob (not undead) staggers about first this often, for this long (ticks), else drops at once. */
	public static final float STAGGER_CHANCE = 0.5F;
	public static final int STAGGER_MIN = 40, STAGGER_MAX = 90;
	/** Speed and jump lost per leg, and with both gone. */
	public static final double LEG_SPEED = -0.45, LEGS_SPEED = -0.85, LEG_JUMP = -0.5;
	/** A headless archer's arrows are thrown off by up to this much (degrees). */
	public static final float BLIND_SPREAD = 28.0F;
	/**
	 * A fresh stump spurts with each heartbeat (Andy's pick from Limb by Limb, 2026-12-21: "A stump spurts with each
	 * heartbeat, then drips"): a beat every {@link #HEARTBEAT_TICKS}, each weaker than the last, for {@link #SPURT_TICKS}
	 * (never below {@link #LEAST_BEAT}); then it drips, slower and slower (each client's, Kitchen's {@code Heartbeat}), and on
	 * as its bleeding runs ({@code Bleeding}'s drips). A stump whose part bleeds heavily, or a body cut in half, keeps beating
	 * at {@link #HEAVY_BEAT} till it's stemmed (or dies); a scabbed, seared, bound or crusted stump stops at once. A Verdant's
	 * stump beats at {@link #VERDANT_BEAT} till the limb grows back. The beats are sent to Kitchen ({@link TearLink}), which
	 * throws the blood on each client with its own settings; with an older Kitchen they spurt as before ({@link #spurt}).
	 */
	public static final int HEARTBEAT_TICKS = 14, SPURT_TICKS = 84;
	public static final float LEAST_BEAT = 0.25F, HEAVY_BEAT = 0.4F, VERDANT_BEAT = 0.3F;
	/**
	 * (0.21.50) Andy: the stump's bleed "looks just like lava drips, it can stay but the particle should be red, and it should
	 * shoot multiple at once, in larger spurts as they fall if they do, less if they stay standing". Each spurt from a fresh
	 * stump, with an older Kitchen (at a beat's full strength): this many drops (fallen: this many), thrown out this fast
	 * (fallen: this fast), this scattered, this big (fallen: this big; 1 = a man's blow).
	 */
	public static final int SPURT_DROPS = 4, SPURT_DROPS_FALLEN = 7;
	public static final double SPURT_SPEED = 0.16, SPURT_SPEED_FALLEN = 0.3, SPURT_SPREAD = 0.06;
	public static final float SPURT_SIZE = 0.45F, SPURT_SIZE_FALLEN = 0.8F;
	/** (0.14.2) Overkill: a blow past this share of a part's health (on a broken limb, or past the head's zero) can sever it. */
	public static final float SEVER_OVERKILL = 0.5F;
	/**
	 * (Andy: "armour on a part lowers the chance that part comes off") Each armour point on the slots over a part cuts the
	 * chance to sever it by this share (of the bare chance), at most {@link #ARMOUR_GUARD_MAX} in all. The slots: head =
	 * helmet, arms = chestplate, legs = leggings and boots. Diamond or netherite chestplate (8 points): 24% off; a full set
	 * of diamond over a leg (leggings 6 + boots 3): 27% off; iron helmet (2): 6% off. Armour toughness doesn't count.
	 */
	public static final float ARMOUR_GUARD = 0.03F, ARMOUR_GUARD_MAX = 0.6F;
	/** (0.14.2) Overkill's chance to sever, times the blade's scale ({@link #scale}). */
	public static final float SEVER_BASE = 0.6F;
	/**
	 * Andy: "smaller enemies like the digger should dismember more often". A mob standing shorter than this (blocks) loses
	 * parts more often to a cutting blow or a blast, by {@code (SMALL_HEIGHT / height)^2}, at most {@link #SMALL_MAX} times:
	 * a goblin scout (1.2) about 1.8 times, a Digger (1.1) about 2.1, a loot goblin or a baby zombie (1.0 and under) 2.5.
	 * Anything this tall or taller is as before. Players keep their own chance, and village children aren't cut more.
	 */
	public static final float SMALL_HEIGHT = 1.6F, SMALL_MAX = 2.5F;

	/** The parts this creature has lost (a {@link #HEAD}... bitmask). Saved, synced to everyone, not kept through death. */
	/** (0.18.87) Kingdoms' Rubber-folk heritage tag: a blade severs their limbs this many times as often. */
	static final String RUBBER_TAG = "jaymoskingdoms_heritage_rubberfolk";
	static final float RUBBER_SEVER_SCALE = 2.0F;
	/**
	 * (0.20.61) A double leg cleave ({@link #cleave}): an axe or greatsword blow of at least this much damage that cuts off one
	 * leg takes the other too at this chance (zombies at the zombie one).
	 */
	public static final float CLEAVE_DAMAGE = 10.0F, CLEAVE_CHANCE = 0.125F, ZOMBIE_CLEAVE_CHANCE = 0.3F;
	/** (0.20.61) Cut in half at the waist ({@link #halve}): an axe or greatsword blow to the torso this hard, at this chance. */
	public static final float HALVE_DAMAGE = 16.0F, HALVE_CHANCE = 0.1F, ZOMBIE_HALVE_CHANCE = 0.25F;
	/**
	 * (0.20.61) Andy: "rubber folk can survive any of these dismemberments ... as long as they absorb within 10s of a torso
	 * chop, they will start to regenerate. it is slow, so it takes them out of the fight". Cut in half, Rubber-folk go down
	 * instead of dying, tagged {@link #SPLIT_TAG}: a swallow within this long (Kingdoms' RubberFolk swaps it for
	 * {@link #MENDING_TAG}) and they mend, staying down till both legs are back; none, and they die.
	 */
	public static final int SPLIT_TICKS = 200;
	/**
	 * (0.20.95) Andy: "I also didnt bleed out after being cleaved in two, that should happen within 10s". A halving that
	 * doesn't kill outright (the blow left health over) bleeds the body out within this long (ticks); Rubber-folk and zombies
	 * are spared it (they mend, or crawl on).
	 */
	public static final int HALVE_BLEED_OUT_TICKS = 160;
	public static final String SPLIT_TAG = "jaymospowers_rubber_split", MENDING_TAG = "jaymospowers_rubber_mending";
	/**
	 * Split head to toe ({@link #splitHeadToToe}): the half of the head and trunk a body has lost, with that side's arm and leg (kept
	 * in {@link #MISSING} beside the parts; not in {@link #PARTS}, as the half comes and goes with its arm and leg).
	 */
	public static final int RIGHT_SIDE = 64, LEFT_SIDE = 128, SIDES = RIGHT_SIDE | LEFT_SIDE;
	/**
	 * Cut from shoulder to hip ({@link #cleaveDiagonal}; Andy, 2026-12-01: "add them"): the piece above the slant is gone, the
	 * head and the arm on its side with it ({@link #RIGHT_DIAGONAL}: the right arm, the cut running from the left shoulder
	 * down to the right hip). Its head and arm have their own bits too; the trunk is drawn cut along the slant.
	 */
	public static final int RIGHT_DIAGONAL = 256, LEFT_DIAGONAL = 512, DIAGONALS = RIGHT_DIAGONAL | LEFT_DIAGONAL;
	/** Every way a body can be cut through the trunk into two pieces besides the waist: split head to toe, or shoulder to hip. */
	public static final int CLEAVES = SIDES | DIAGONALS;
	/**
	 * A split's blow: a weapon's at least this hard ({@link #HALVE_DAMAGE}'s), a power's cut at least this hard, at this
	 * chance (zombies at the zombie one), times Grim Hand, Rubber-folk, a small body and the helmet's guard. Lower than a
	 * halving's: it takes a chop square down through the crown (and halved, Andy 2026-11-29: "further increase dismember rarity").
	 */
	/**
	 * Gore 5: a blade's blow (or a power's cut) to the trunk at least this hard is a deep cut, and spills the guts of a
	 * living body ({@link #spillGuts}), once a body.
	 */
	public static final float DEEP_CUT_DAMAGE = 12.0F;
	public static final float SPLIT_DAMAGE = HALVE_DAMAGE, POWER_SPLIT_DAMAGE = 12.0F, SPLIT_CHANCE = 0.05F, ZOMBIE_SPLIT_CHANCE = 0.125F;
	public static final AttachmentType<Integer> MISSING = AttachmentRegistry.create(JaymosPowers.id("missing_parts"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/**
	 * Which of the parts in {@link #MISSING} a blade took off (Andy, 2026-12-21: "give clean cuts a clean look, and vary all
	 * tears otherwise"): its stump, and the part itself, are drawn cut short and even; every other loss (a blast, a crush, a
	 * beast's teeth, a knock, a limb rotted or torn away) is drawn torn. Kept with {@link #MISSING}, for everyone to see.
	 * Jaymo's Kitchen's corpses read the same from {@link #cleanTag}.
	 */
	public static final AttachmentType<Integer> CLEAN_CUTS = AttachmentRegistry.create(JaymosPowers.id("clean_cuts"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Who can lose parts: people and things built like them. */
	public static final TagKey<EntityType<?>> DISMEMBERABLE = TagKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("dismemberable"));
	/**
	 * Monsters built enough like a person to lose an arm, a leg or the head ({@link #DISMEMBERABLE}), and no person: they're
	 * hit anywhere in their box (no man-shaped {@link LimbBoxes}: a mutant zombie hunches on arms longer than its legs), and
	 * torn whenever the blow is enough, not only once the fight's gone out of them ({@link BlastGore#fightOver}). Andy
	 * (2026-12-03), asked if the mutant zombies could be dismembered: "Yes make your mutant changes".
	 */
	public static final TagKey<EntityType<?>> BRUTES = TagKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("brutes"));
	/** Who fights on without a head. */
	public static final TagKey<EntityType<?>> HEADLESS_UNDEAD = TagKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("headless_undead"));
	/** Weapons that cut (besides swords and axes, and anything named like a blade). */
	public static final TagKey<net.minecraft.world.item.Item> SEVERING = TagKey.create(Registries.ITEM, JaymosPowers.id("severing"));
	public static final ResourceKey<DamageType> DECAPITATION = ResourceKey.create(Registries.DAMAGE_TYPE, JaymosPowers.id("decapitation"));
	/**
	 * Andy (2026-12-23): "add a sound effect to a decapitation, like a crushing gourd and ripping paper". Played where a head
	 * of flesh comes off ({@code sounds/gore/decapitation_1..4}, made by {@code tools/gen_decapitation_sounds.py}); not for
	 * bone or metal heads, nor for the quiet pieces of a body a blast tears apart.
	 */
	public static final SoundEvent DECAPITATION_SOUND = SoundEvent.createVariableRangeEvent(JaymosPowers.id("gore.decapitation"));

	private static final String[] BLADE_WORDS = {"sword", "katana", "knife", "dagger", "cleaver", "glaive", "machete", "saber", "sabre",
		"ninjato", "scythe", "kunai", "halberd", "blade", "claymore", "hatchet", "war_axe", "battleaxe", "battle_axe", "scimitar", "rapier",
		"cutlass", "falchion", "tanto", "wakizashi", "naginata"};
	private static final Identifier LEG_SPEED_ID = JaymosPowers.id("missing_leg_speed");
	private static final Identifier LEG_JUMP_ID = JaymosPowers.id("missing_leg_jump");

	/** A beheaded mob staggering about: until when, and which way it's lurching. */
	private static final Map<LivingEntity, long[]> STAGGERING = new HashMap<>();
	/** Fresh stumps beating ({@link #HEARTBEAT_TICKS}): the creature, and its {@link Beats}. */
	private static final Map<LivingEntity, Beats> BEATING = new HashMap<>();

	/** A body's stumps beating: when each part was lost (game time by its place in {@link #PARTS}; 0: not beating), and more. */
	private static final class Beats {
		final long[] since = new long[PARTS.length];
		/** Cut in half: it pours till then (game time). */
		long pourUntil;
		/** A Verdant: its open stumps beat till the limbs grow back. */
		boolean verdant;
	}
	/** (0.20.61) A Rubber-folk cut in half → the game time their swallow must come by ({@link #SPLIT_TICKS}). */
	private static final Map<LivingEntity, Long> SPLIT = new java.util.WeakHashMap<>();
	/** (0.20.95) Cut in half and not yet dead: the creature → the game time it bleeds out, and who cut it. */
	private static final Map<LivingEntity, Object[]> HALVED = new java.util.WeakHashMap<>();
	/** A player split head to toe ({@link #splitHeadToToe}) → the parts they'd lost before it (all they come back without). */
	private static final Map<java.util.UUID, Integer> SPLIT_BEFORE = new HashMap<>();
	/** Bodies that have spilled their guts already ({@link #spillGuts}): once a body. */
	private static final Set<LivingEntity> SPILLED = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
	/** Split head to toe by a blow that didn't kill: the body → who split it, ended on the next tick. */
	private static final Map<LivingEntity, LivingEntity> SPLIT_DEATHS = new java.util.WeakHashMap<>();
	/** Players missing an arm (their hand is kept empty). */
	private static final List<ServerPlayer> ONE_ARMED = new ArrayList<>();
	/** Set while a power deals its own cut ({@link #cut}), so the held weapon's roll doesn't roll it again. */
	private static boolean rolling;

	/** (0.14.2) A power's own cut in progress: whom it's aimed at, where, by whom, its scale, and whether it took the part. */
	private static final class Cut {
		final LivingEntity target;
		final LivingEntity attacker;
		final int part;
		final float scale;
		boolean severed;

		Cut(LivingEntity target, LivingEntity attacker, int part, float scale) {
			this.target = target;
			this.attacker = attacker;
			this.part = part;
			this.scale = scale;
		}
	}

	private static @Nullable Cut cutting;

	private Dismember() {
	}

	public static void init() {
		SeveredPart.register();
		// (0.18.82) wooden and iron limbs
		Prosthetics.init();
		Fractures.init();
		HangingLimbs.init();
		com.jaymospowers.combat.HitShare.init();
		BladeBlood.init();
		// (gore 6) the vaporization
		Vaporize.init();
		// (0.14.2) no blade roll of its own any more: Wounds calls severOnOverkill
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Projectile projectile) {
				blindShot(projectile);
			}
			if (entity instanceof LivingEntity living && missing(living) != 0) {
				// back from a reload: the leg modifiers are saved, the rest is ticking state
				track(living);
				if (living instanceof Mob mob) {
					BlindHead.track(mob);
				}
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			// (Andy: lost limbs don't grow back on death) the stumps come along; only a lost head is back
			// (0.20.61) a halving's hold ends with the life it was in
			newPlayer.removeTag(SPLIT_TAG);
			newPlayer.removeTag(MENDING_TAG);
			int mask = missing(newPlayer) & ~HEAD & ~CLEAVES;
			Integer before = SPLIT_BEFORE.remove(newPlayer.getUUID());
			if (before != null && !alive) {
				// (split head to toe, or shoulder to hip: a gib, so only what they'd lost before it stays lost)
				mask = before & ~HEAD & ~CLEAVES;
			}
			newPlayer.removeTag(tag(RIGHT_SIDE));
			newPlayer.removeTag(tag(LEFT_SIDE));
			newPlayer.removeTag(tag(RIGHT_DIAGONAL));
			newPlayer.removeTag(tag(LEFT_DIAGONAL));
			for (int part : PARTS) {
				if ((mask & part) != 0) {
					newPlayer.addTag(tag(part));
				} else {
					newPlayer.removeTag(tag(part));
				}
			}
			if (mask == 0) {
				newPlayer.removeAttached(MISSING);
				legs(newPlayer, 0);
				return;
			}
			newPlayer.setAttached(MISSING, mask);
			track(newPlayer);
			legs(newPlayer, mask);
			if (!alive) {
				// a severed limb stays broken and at zero in Wounds, as a born-without one does
				for (int part : PARTS) {
					com.jaymospowers.core.wounds.BodyPart lost = (mask & part) != 0 ? com.jaymospowers.core.wounds.Breaks.part(part) : null;
					if (lost != null) {
						com.jaymospowers.core.wounds.Wounds.breakPart(newPlayer, lost, null);
					}
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Dismember::tick);
		ServerTickEvents.END_SERVER_TICK.register(Dismember::tickSplit);
		// (0.20.67) blasts blow bodies apart and take limbs off survivors (after the respawn hook above: it fixes up after it)
		BlastGore.init();
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			STAGGERING.clear();
			BEATING.clear();
			HALVED.clear();
			SPLIT_BEFORE.clear();
			SPLIT_DEATHS.clear();
			ONE_ARMED.clear();
		});
	}

	// ---- queries -------------------------------------------------------------------------------------------------------

	public static int missing(Entity entity) {
		Integer mask = entity.getAttached(MISSING);
		return mask == null ? 0 : mask;
	}

	public static boolean headless(Entity entity) {
		return (missing(entity) & HEAD) != 0;
	}

	private static boolean frostFittedLooked;
	private static @Nullable AttachmentType<Integer> frostFitted;

	/**
	 * The lost limbs {@code entity} has a stand-in fitted on: a {@link Prosthetics} limb, or a smith's limb on a Kingdoms
	 * villager ({@code FrostTech.FITTED}, read once by reflection when Kingdoms is loaded).
	 */
	@SuppressWarnings("unchecked")
	public static int standIn(Entity entity) {
		int mask = Prosthetics.fitted(entity);
		if (!frostFittedLooked) {
			frostFittedLooked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
				try {
					frostFitted = (AttachmentType<Integer>) Class.forName("com.jaymoskingdoms.FrostTech").getField("FITTED").get(null);
				} catch (ReflectiveOperationException | LinkageError ignored) {
				}
			}
		}
		if (frostFitted != null) {
			Integer raw = entity.getAttached(frostFitted);
			if (raw != null) {
				mask |= (raw | raw >> 8 | raw >> 16) & LIMBS;
			}
		}
		return mask;
	}

	/** Whether {@code entity} (a mob or NPC, never a player) has lost both arms with nothing fitted in their place. */
	public static boolean armless(LivingEntity entity) {
		return !(entity instanceof Player) && (missing(entity) & ~standIn(entity) & ARMS) == ARMS;
	}

	/** Whether an armless creature can still bite: a zombie that still has its head. */
	public static boolean biter(LivingEntity entity) {
		return !headless(entity) && (zombie(entity) || entity instanceof Zombie);
	}

	/** Whether {@code entity} still has at least one leg (or stand-in leg) to kick with. */
	public static boolean hasLegs(LivingEntity entity) {
		return (missing(entity) & ~standIn(entity) & LEGS) != LEGS;
	}

	/**
	 * Whether {@code entity} can make a melee attack at all: anyone with an arm left attacks as before; with both arms
	 * gone, only biters (headed zombies) may bite and only those with a leg left may kick.
	 */
	public static boolean canAttack(LivingEntity entity) {
		return !armless(entity) || biter(entity) || hasLegs(entity);
	}

	/** The sound of an armless mob's blow landing: a zombie's bite, or a kick. */
	public static void armlessBlow(ServerLevel level, Mob mob, LivingEntity target) {
		if (biter(mob)) {
			level.playSound(null, target.getX(), target.getY(0.5), target.getZ(), SoundEvents.GENERIC_EAT.value(),
				mob.getSoundSource(), 0.7F, 0.7F + level.getRandom().nextFloat() * 0.2F);
		} else {
			level.playSound(null, target.getX(), target.getY(0.4), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK,
				mob.getSoundSource(), 0.7F, 0.85F);
		}
	}

	public static boolean canLoseParts(LivingEntity entity) {
		return entity instanceof Player || entity.getType().builtInRegistryHolder().is(DISMEMBERABLE);
	}

	/** Whether {@code entity} is one of the {@link #BRUTES}: a monster that loses parts as a person does, without being one. */
	public static boolean brute(LivingEntity entity) {
		return !(entity instanceof Player) && entity.getType().builtInRegistryHolder().is(BRUTES);
	}

	/** Whether {@code stack} cuts: swords, axes (not pickaxes), and anything with a blade in its name. */
	public static boolean blade(ItemStack stack) {
		// (Andy's Kingdom Come pick m4) a waster is never a blade, even a blunted steel one
		if (stack.isEmpty() || com.jaymospowers.combat.Wasters.is(stack)) {
			return false;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		// a crushing weapon in the swords tag (a cudgel, a maul) is no blade; a flanged mace's flanges still cut
		if (stack.is(Fractures.CRUSHING) && !path.contains("flanged")) {
			return false;
		}
		if (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(SEVERING)) {
			return true;
		}
		if (path.contains("pickaxe")) {
			return false;
		}
		for (String word : BLADE_WORDS) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/** The scoreboard tag beside {@link #tag} when a blade took the part ({@link #CLEAN_CUTS}), for Jaymo's Kitchen's corpses. */
	public static String cleanTag(int part) {
		return "jaymoskitchen.clean." + name(part);
	}

	/** The parts {@code entity} has lost that a blade took off ({@link #CLEAN_CUTS}). */
	public static int cleanCuts(Entity entity) {
		Integer mask = entity.getAttached(CLEAN_CUTS);
		return mask == null ? 0 : mask;
	}

	/** Notes whether {@code part}, just lost, was a blade's clean cut or torn off. */
	private static void cutClean(LivingEntity target, int part, boolean clean) {
		int mask = clean ? cleanCuts(target) | part : cleanCuts(target) & ~part;
		if (mask == 0) {
			target.removeAttached(CLEAN_CUTS);
		} else {
			target.setAttached(CLEAN_CUTS, mask);
		}
		if (clean) {
			target.addTag(cleanTag(part));
		} else {
			target.removeTag(cleanTag(part));
		}
	}

	/** The scoreboard tag Jaymo's Kitchen reads off a dying body for each missing part. */
	public static String tag(int part) {
		return "jaymoskitchen.missing." + name(part);
	}

	public static String name(int part) {
		return switch (part) {
			case HEAD -> "head";
			case RIGHT_ARM -> "right_arm";
			case LEFT_ARM -> "left_arm";
			case RIGHT_LEG -> "right_leg";
			case RIGHT_SIDE -> "right_side";
			case LEFT_SIDE -> "left_side";
			case RIGHT_DIAGONAL -> "right_diagonal";
			case LEFT_DIAGONAL -> "left_diagonal";
			default -> "left_leg";
		};
	}

	// ---- where a blow lands ----------------------------------------------------------------------------------------------

	/**
	 * The part a blow from {@code attacker} lands on: for a player locked on with a region picked, that region's part
	 * ({@link LockOnRegions#aimedLimb}); for any other player, the part their crosshair crosses
	 * ({@link LimbBoxes#aimedPart}; for a body without parts, by height: top {@link #HEAD_SHARE} the head, bottom
	 * {@link #LEG_SHARE} a leg, between an arm, the side it's on picking which); for anything else, at random.
	 */
	public static int aimedPart(LivingEntity attacker, LivingEntity target) {
		if (!(attacker instanceof Player)) {
			var random = target.getRandom();
			if (random.nextFloat() < MOB_HEAD_CHANCE) {
				return HEAD;
			}
			return switch (random.nextInt(4)) {
				case 0 -> RIGHT_ARM;
				case 1 -> LEFT_ARM;
				case 2 -> RIGHT_LEG;
				default -> LEFT_LEG;
			};
		}
		// locked on with the head, an arm or the legs picked: that part (LockOnRegions)
		Integer locked = LockOnRegions.aimedLimb(attacker, target);
		if (locked != null) {
			return locked;
		}
		Vec3 eye = attacker.getEyePosition();
		Vec3 look = attacker.getLookAngle();
		Integer limb = LimbBoxes.aimedPart(target, eye, look);
		if (limb != null) {
			return limb;
		}
		AABB box = target.getBoundingBox();
		Vec3 at = box.inflate(0.1).clip(eye, eye.add(look.scale(16.0))).orElse(null);
		if (at == null) {
			// (a sweep that didn't cross it): where the look passes at its distance
			double flat = Math.max(0.01, look.horizontalDistance());
			double dist = Math.sqrt(Math.pow(target.getX() - eye.x, 2) + Math.pow(target.getZ() - eye.z, 2));
			at = new Vec3(target.getX(), eye.y + look.y / flat * dist, target.getZ());
		}
		double share = (at.y - box.minY) / Math.max(0.01, box.getYsize());
		// its right, as it faces
		Vec3 right = Vec3.directionFromRotation(0.0F, target.yBodyRot + 90.0F);
		boolean onRight = at.subtract(target.position()).dot(right) < 0.0;
		if (share >= 1.0 - HEAD_SHARE) {
			return HEAD;
		}
		if (share <= LEG_SHARE) {
			return onRight ? RIGHT_LEG : LEFT_LEG;
		}
		return onRight ? RIGHT_ARM : LEFT_ARM;
	}

	/**
	 * A power's own cut: the blow is dealt by the caller inside {@code blow}, landing on {@code part} (Wounds routes it
	 * there), and it takes the part off on overkill ({@link #severOnOverkill}) at this cut's own scale: {@code mobChance}
	 * against a humanoid mob as against {@link #BLADE_CHANCE} (a player always as {@link #PLAYER_CHANCE}). (0.14.2) Before,
	 * a flat roll after the blow. True if the part came off.
	 */
	public static boolean cut(LivingEntity attacker, LivingEntity target, int part, float mobChance, Runnable blow) {
		float before = target.getHealth();
		Cut cut = new Cut(target, attacker, part, scale(target, mobChance));
		Cut outer = cutting;
		cutting = cut;
		boolean was = rolling;
		rolling = true;
		try {
			blow.run();
		} finally {
			rolling = was;
			cutting = outer;
		}
		BladeBlood.splash(target, before - target.getHealth());
		return cut.severed;
	}

	/** (0.14.2) Where a power's cut on {@code victim} is aimed (Wounds lands the blow there), or null if none is. */
	public static com.jaymospowers.core.wounds.@Nullable BodyPart cutAim(LivingEntity victim) {
		Cut cut = cutting;
		return cut != null && cut.target == victim ? com.jaymospowers.core.wounds.Breaks.part(cut.part) : null;
	}

	/**
	 * (0.14.2) Overkill on {@code part} of {@code target} (Wounds has checked the blow: a broken limb, or the head past
	 * zero, by more than {@link #SEVER_OVERKILL}). A power's cut ({@link #cut}) rolls at its own scale; any other blow only
	 * with a blade in the striking hand, at a plain blade's. Rolls {@code min(1, SEVER_BASE * scale)} and cuts it off.
	 * True if it came off.
	 */
	public static boolean severOnOverkill(LivingEntity target, int part, DamageSource source) {
		return severOnOverkill(target, part, source, 0.0F);
	}

	/**
	 * (0.20.61) As {@link #severOnOverkill(LivingEntity, int, DamageSource)}, with the blow's damage ({@code taken}): a leg
	 * cut off by a heavy chop may take the other leg with it ({@link #cleave}).
	 */
	public static boolean severOnOverkill(LivingEntity target, int part, DamageSource source, float taken) {
		if (!(target.level() instanceof ServerLevel) || !canLoseParts(target) || target instanceof Player p && (p.isCreative() || p.isSpectator())
			|| (missing(target) & part) != 0) {
			return false;
		}
		Cut cut = cutting;
		LivingEntity attacker;
		float scale;
		if (cut != null && cut.target == target) {
			attacker = cut.attacker;
			scale = cut.scale;
		} else {
			if (rolling || !(source.getDirectEntity() instanceof LivingEntity striker) || source.getEntity() != striker || striker == target
				|| !blade(striker.getMainHandItem())) {
				return false;
			}
			attacker = striker;
			// a deeper blade (diamond, netherite, Sharpness) takes a limb off likelier, a shallow one (wood, stone) seldomer
			scale = scale(target, BLADE_CHANCE) * com.jaymospowers.core.wounds.CutDepth.severScale(target.level(), striker.getMainHandItem());
		}
		// (0.18.87) Andy: rubber limbs come off easier (they grow back with a swallow, Kingdoms' RubberFolk)
		if (target.entityTags().contains(RUBBER_TAG)) {
			scale *= RUBBER_SEVER_SCALE;
		}
		// (0.17.183) Will's Grim Hand: likelier (Kingdoms)
		scale *= com.jaymospowers.core.wounds.WillSkill.severScale(attacker, target);
		// small bodies come apart easier
		scale *= smallScale(target);
		// (Andy) armour over the part guards it
		scale *= armourGuard(target, part);
		// (Andy's Visceral pick) a limb already hanging by a strip comes off at the next cut; a near miss leaves one hanging
		float chance = Math.min(1.0F, SEVER_BASE * scale);
		float roll = target.getRandom().nextFloat();
		if (!HangingLimbs.hangs(target, part) && roll >= chance) {
			if (roll < chance * HangingLimbs.NEAR && target.level() instanceof ServerLevel level) {
				HangingLimbs.hang(level, target, part, attacker);
			}
			return false;
		}
		boolean severed = sever(target, part, attacker);
		if (severed && cut != null && cut.target == target) {
			cut.severed = true;
		}
		if (severed && (part == RIGHT_LEG || part == LEFT_LEG)) {
			cleave(target, part, attacker, taken, scale / scale(target, BLADE_CHANCE));
		}
		return severed;
	}

	/**
	 * (0.20.61) Andy: "cleave both legs off once I'm strong enough", "more often on zombie humanoids than anyone else". A
	 * leg just cut off by an axe or a greatsword blow of at least {@link #CLEAVE_DAMAGE} goes through to the other leg at
	 * {@link #CLEAVE_CHANCE} ({@link #ZOMBIE_CLEAVE_CHANCE} on zombies), times {@code extra} (Grim Hand, Rubber-folk; the
	 * cut's own scale over a plain blade's), at most certain.
	 */
	private static void cleave(LivingEntity target, int part, @Nullable LivingEntity attacker, float taken, float extra) {
		int other = part == RIGHT_LEG ? LEFT_LEG : RIGHT_LEG;
		if (attacker == null || taken < CLEAVE_DAMAGE || (missing(target) & other) != 0) {
			return;
		}
		com.jaymospowers.core.finisher.Finishers.Kind kind = com.jaymospowers.core.finisher.Finishers.kind(attacker.getMainHandItem());
		if (kind != com.jaymospowers.core.finisher.Finishers.Kind.AXE && kind != com.jaymospowers.core.finisher.Finishers.Kind.GREATSWORD) {
			return;
		}
		float chance = zombie(target) ? ZOMBIE_CLEAVE_CHANCE : CLEAVE_CHANCE;
		if (target.getRandom().nextFloat() < Math.min(1.0F, chance * Math.max(1.0F, extra))) {
			sever(target, other, attacker);
		}
	}

	/**
	 * Whether {@code source} is a blow that could cut {@code target} in half ({@link #halve}): a heavy axe or greatsword blow
	 * struck by hand, on a body with both legs still on. Rolls nothing and changes nothing (the last hold stands aside for it).
	 */
	public static boolean halvable(LivingEntity target, DamageSource source, float amount) {
		// (a player on their feet is halved only by a blow that many times as hard: PlayerToughness)
		if (!canLoseParts(target) || com.jaymospowers.core.wounds.PlayerToughness.felt(target, source, amount) < HALVE_DAMAGE || (missing(target) & (RIGHT_LEG | LEFT_LEG)) != 0
			|| !(source.getDirectEntity() instanceof LivingEntity striker) || source.getEntity() != striker || striker == target) {
			return false;
		}
		com.jaymospowers.core.finisher.Finishers.Kind kind = com.jaymospowers.core.finisher.Finishers.kind(striker.getMainHandItem());
		return kind == com.jaymospowers.core.finisher.Finishers.Kind.AXE || kind == com.jaymospowers.core.finisher.Finishers.Kind.GREATSWORD;
	}

	/** Set while {@link #cutAlongSwing} cuts: the halving or split goes ahead without its weapon, aim or chance. */
	private static boolean alongSwing;
	/**
	 * A cut within this much of upright (of a half turn's 255) splits head to toe, one within {@link #LEVEL_WITHIN} of level
	 * cuts across the waist, and anything between slants from shoulder to hip.
	 */
	static final int UPRIGHT_WITHIN = 43, LEVEL_WITHIN = 22;

	/**
	 * Andy's Visceral pick (2026-12-01): "cut in two along the swing". A blade's killing blow worth all of the body's most
	 * health cuts it in two along the line the blade swung ({@code SwingCuts}): an upright or steep chop splits it head to
	 * toe ({@link #splitHeadToToe}), a level cut takes it in two across the waist ({@link #halve}), and a slanting one cuts
	 * from shoulder to hip ({@link #cleaveDiagonal}; Andy, 2026-12-01: "add them"). No chance
	 * rolled: a blow that heavy always goes through. A thrust, or a blow with no swing noted, cuts nothing this way. True if
	 * it happened.
	 */
	public static boolean cutAlongSwing(LivingEntity target, DamageSource source, float amount) {
		if (!(target.level() instanceof ServerLevel level) || !canLoseParts(target) || amount < target.getMaxHealth()
			|| !(source.getDirectEntity() instanceof LivingEntity striker) || source.getEntity() != striker || striker == target
			|| !blade(striker.getMainHandItem()) || BlastGore.stone(target) || !gibsBoss(target)) {
			return false;
		}
		int angle = com.jaymospowers.core.wounds.SwingCuts.angle(striker, level.getGameTime());
		if (angle < 0) {
			return false;
		}
		boolean upright = Math.abs(angle - 128) <= UPRIGHT_WITHIN;
		boolean level0 = angle <= LEVEL_WITHIN || angle >= 255 - LEVEL_WITHIN;
		alongSwing = true;
		try {
			if (upright) {
				return splitHeadToToe(target, source, amount, true);
			}
			if (level0) {
				return halve(target, source, amount, true);
			}
			// rising to the striker's right ("/") enters at the foe's left shoulder, so the piece above takes its right arm
			return cleaveDiagonal(target, striker, angle < 128);
		} finally {
			alongSwing = false;
		}
	}

	/**
	 * (0.20.61) Andy: "why not splitting a torso clean off too". A heavy axe or greatsword blow (at least
	 * {@link #HALVE_DAMAGE}) that lands on the torso ({@code torso}; null: worked out from a player's aim, a mob's lands
	 * there by chance) may cut the body in half at the waist: both legs come off at once and the upper half is left. At
	 * {@link #HALVE_CHANCE}, zombies at {@link #ZOMBIE_HALVE_CHANCE}, times Grim Hand and Rubber-folk. Called on a blow that
	 * kills or downs (Downed lets a halved body die, as a beheaded one does) and, for zombies only, on any blow (the upper
	 * half crawls on). True if it happened.
	 */
	public static boolean halve(LivingEntity target, DamageSource source, float amount, @Nullable Boolean torso) {
		if (!(target.level() instanceof ServerLevel) || !canLoseParts(target) || amount < HALVE_DAMAGE
			|| target instanceof Player p && (p.isCreative() || p.isSpectator()) || (missing(target) & (RIGHT_LEG | LEFT_LEG)) != 0
			|| !(source.getDirectEntity() instanceof LivingEntity striker) || source.getEntity() != striker || striker == target) {
			return false;
		}
		com.jaymospowers.core.finisher.Finishers.Kind kind = com.jaymospowers.core.finisher.Finishers.kind(striker.getMainHandItem());
		if (!alongSwing && kind != com.jaymospowers.core.finisher.Finishers.Kind.AXE && kind != com.jaymospowers.core.finisher.Finishers.Kind.GREATSWORD) {
			return false;
		}
		if (alongSwing) {
			torso = true;
		}
		if (torso == null) {
			torso = !(striker instanceof Player)
				|| Integer.valueOf(LimbBoxes.TORSO).equals(LimbBoxes.aimedPart(target, striker.getEyePosition(), striker.getLookAngle()));
		}
		if (!torso) {
			return false;
		}
		float extra = target.entityTags().contains(RUBBER_TAG) ? RUBBER_SEVER_SCALE : 1.0F;
		extra *= com.jaymospowers.core.wounds.WillSkill.severScale(striker, target);
		extra *= smallScale(target);
		// the chestplate guards the waist too
		extra *= armourGuard(target, RIGHT_ARM);
		float chance = alongSwing ? 1.0F : zombie(target) ? ZOMBIE_HALVE_CHANCE : HALVE_CHANCE;
		if (!alongSwing && target.getRandom().nextFloat() >= Math.min(1.0F, chance * extra)) {
			return false;
		}
		boolean right = sever(target, RIGHT_LEG, striker);
		boolean left = sever(target, LEFT_LEG, striker);
		if (right || left) {
			spillGuts(target, striker);
		}
		if ((right || left) && !rubber(target) && !zombie(target) && target.isAlive()) {
			// (0.20.95) nobody lives long cut in two: dead within the bleed-out, whatever the blow left (a killing one ends it now)
			HALVED.put(target, new Object[] {target.level().getGameTime() + HALVE_BLEED_OUT_TICKS, striker});
			if (target instanceof ServerPlayer player) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.halved").withStyle(ChatFormatting.DARK_RED));
			}
		}
		return right || left;
	}

	/**
	 * Andy (2026-11-14): "I should be able to drag myself along without legs ... even for a little after the torso is
	 * severed". A player cut in two by a killing blow ({@link #halve}) has gone down instead of dying ({@code Downed}): they
	 * drag the upper half by the arms till {@link #HALVE_BLEED_OUT_TICKS} is up, then die of it, credited to the striker.
	 */
	public static void halvedDown(LivingEntity target, DamageSource source) {
		HALVED.put(target, new Object[] {target.level().getGameTime() + HALVE_BLEED_OUT_TICKS, source.getEntity()});
		if (target instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.halved").withStyle(ChatFormatting.DARK_RED));
		}
	}

	/** Whether {@code target} is cut in two and bleeding out of it ({@link #halvedDown}). Server side. */
	public static boolean halved(LivingEntity target) {
		return HALVED.containsKey(target);
	}

	/**
	 * Gore task 4 (Andy, 2026-11-27: "Both"): a body split down the middle, head to toe. A hard overhead axe or greatsword
	 * blow ({@link #splitBlow}) or a power's cut strong enough ({@link #cut}) may cleave it: the side it loses goes as one
	 * {@link SeveredPart} (that arm, that leg and that half of the head and trunk, {@link #RIGHT_SIDE} or {@link #LEFT_SIDE}),
	 * and the body keeps the other half. It's a gib: the body is dead, never downed (Downed lets it die), and both halves
	 * fall where they stand. Never Stoneborn; bosses only with {@code gore_bosses=true}; a player only once they're down
	 * (their head goes in half: {@link #playerHeadMayGo}). Rubber-folk go down and mend with a swallow, as from a halving.
	 * True if it happened.
	 */
	public static boolean splitHeadToToe(LivingEntity target, DamageSource source, float amount, @Nullable Boolean head) {
		if (!(target.level() instanceof ServerLevel level) || !canLoseParts(target) || (missing(target) & SIDES) != 0
			|| target instanceof Player p && (p.isCreative() || p.isSpectator()) || !playerHeadMayGo(target)
			|| BlastGore.stone(target) || !gibsBoss(target)) {
			return false;
		}
		LivingEntity striker;
		float chance;
		Cut cut = cutting;
		if (cut != null && cut.target == target) {
			// a power's own cut, strong enough (one that never severs, the Frost Beam's, never splits either)
			if (amount < POWER_SPLIT_DAMAGE || cut.attacker == null || cut.scale <= 0.0F) {
				return false;
			}
			striker = cut.attacker;
			chance = zombie(target) ? ZOMBIE_SPLIT_CHANCE : SPLIT_CHANCE;
		} else if (alongSwing) {
			striker = (LivingEntity) source.getDirectEntity();
			chance = 1.0F;
		} else {
			if (rolling || !splitBlow(target, source, amount)) {
				return false;
			}
			striker = (LivingEntity) source.getDirectEntity();
			if (head == null) {
				// overhead: a player's chop lands on the head (or on someone lying down); a mob's anywhere, by chance
				head = !(striker instanceof Player) || Downed.isDowned(target)
					|| Integer.valueOf(HEAD).equals(LimbBoxes.aimedPart(target, striker.getEyePosition(), striker.getLookAngle()));
			}
			if (!head) {
				return false;
			}
			chance = zombie(target) ? ZOMBIE_SPLIT_CHANCE : SPLIT_CHANCE;
		}
		float extra = target.entityTags().contains(RUBBER_TAG) ? RUBBER_SEVER_SCALE : 1.0F;
		extra *= com.jaymospowers.core.wounds.WillSkill.severScale(striker, target);
		extra *= smallScale(target);
		// the helmet guards the crown the blow comes down on
		extra *= armourGuard(target, HEAD);
		if (!alongSwing && target.getRandom().nextFloat() >= Math.min(1.0F, chance * extra)) {
			return false;
		}
		cleaveSide(level, target, striker);
		return true;
	}

	/**
	 * Whether {@code source} is a weapon blow that could split {@code target} head to toe ({@link #splitHeadToToe}): the same heavy
	 * axe or greatsword blow by hand as a waist halving ({@link #halvable}), on a body with both arms and legs still on.
	 * Rolls nothing.
	 */
	public static boolean splitBlow(LivingEntity target, DamageSource source, float amount) {
		if (!canLoseParts(target) || amount < SPLIT_DAMAGE || (missing(target) & (LIMBS | SIDES)) != 0
			|| !(source.getDirectEntity() instanceof LivingEntity striker) || source.getEntity() != striker || striker == target) {
			return false;
		}
		com.jaymospowers.core.finisher.Finishers.Kind kind = com.jaymospowers.core.finisher.Finishers.kind(striker.getMainHandItem());
		return kind == com.jaymospowers.core.finisher.Finishers.Kind.AXE || kind == com.jaymospowers.core.finisher.Finishers.Kind.GREATSWORD;
	}

	/**
	 * Gore 5 (Andy, 2026-11-27): a body cut through the trunk (halved, split head to toe, or a deep cut, {@link #deepCut})
	 * spills its guts out of the living body, not only from eaten corpses: Kitchen's organs and ropes of gut fall from it,
	 * away from {@code by}, seen only by players on the Brutal gore preset. Once a body; never one that doesn't bleed;
	 * nothing without Kitchen.
	 */
	public static void spillGuts(LivingEntity target, @Nullable Entity by) {
		if (!(target.level() instanceof ServerLevel) || !BladeBlood.bleeds(target) || !SPILLED.add(target)) {
			return;
		}
		Vec3 away = by == null ? Vec3.ZERO : target.position().subtract(by.position()).multiply(1.0, 0.0, 1.0);
		com.jaymospowers.power.web.KitchenCompat.livingGuts(target, away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize());
	}

	/**
	 * Gore 5: a blow that landed on the trunk ({@code torso}) and cut deep: a blade in the striking hand, or a power's own
	 * cut, of at least {@link #DEEP_CUT_DAMAGE}. True if it spilled the guts ({@link #spillGuts}).
	 */
	public static boolean deepCut(LivingEntity target, DamageSource source, float amount, boolean torso) {
		if (!torso || amount < DEEP_CUT_DAMAGE || !canLoseParts(target) || SPILLED.contains(target)
			|| target instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return false;
		}
		Cut cut = cutting;
		LivingEntity by;
		if (cut != null && cut.target == target) {
			if (cut.scale <= 0.0F) {
				return false;
			}
			by = cut.attacker;
		} else if (source.getDirectEntity() instanceof LivingEntity striker && source.getEntity() == striker && striker != target
			&& blade(striker.getMainHandItem())) {
			by = striker;
		} else {
			return false;
		}
		spillGuts(target, by);
		return true;
	}

	/** Whether {@code target} has been split head to toe ({@link #splitHeadToToe}) or cut from shoulder to hip ({@link #cleaveDiagonal}). */
	public static boolean cleft(LivingEntity target) {
		return (missing(target) & CLEAVES) != 0;
	}

	/**
	 * Cut from shoulder to hip (Andy, 2026-12-01: "add them", of the cut along the swing's slant): the piece above the slant
	 * comes away as one {@link SeveredPart} (the head, the arm on that side and the wedge of trunk between,
	 * {@link #RIGHT_DIAGONAL} or {@link #LEFT_DIAGONAL}), and the body keeps the rest, its other arm and both legs. A gib, as
	 * a split head to toe is: never Stoneborn, bosses only with {@code gore_bosses=true}, a player only once they're down.
	 * True if it happened.
	 */
	public static boolean cleaveDiagonal(LivingEntity target, LivingEntity by, boolean rightArm) {
		if (!(target.level() instanceof ServerLevel level) || !canLoseParts(target) || (missing(target) & (CLEAVES | HEAD)) != 0
			|| target instanceof Player p && (p.isCreative() || p.isSpectator()) || !playerHeadMayGo(target)
			|| BlastGore.stone(target) || !gibsBoss(target)) {
			return false;
		}
		int arm = rightArm ? RIGHT_ARM : LEFT_ARM;
		if ((missing(target) & arm) != 0) {
			// that arm's already off: the slant takes the other way down
			rightArm = !rightArm;
			arm = rightArm ? RIGHT_ARM : LEFT_ARM;
			if ((missing(target) & arm) != 0) {
				return false;
			}
		}
		int diagonal = rightArm ? RIGHT_DIAGONAL : LEFT_DIAGONAL;
		if (target instanceof ServerPlayer player) {
			SPLIT_BEFORE.put(player.getUUID(), missing(player));
		}
		emptyHand(level, target, arm);
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST}) {
			dropArmour(level, target, slot);
		}
		int mask = missing(target) | diagonal | HEAD | arm;
		target.setAttached(MISSING, mask);
		for (int part : new int[] {diagonal, HEAD, arm}) {
			target.addTag(tag(part));
		}
		SeveredPart.spawn(level, target, diagonal, target.position());
		spillGuts(target, by);
		if (target.getType().builtInRegistryHolder().is(BladeBlood.METAL_BODIES)) {
			Vec3 at = stump(target, diagonal);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 30, 0.4, 0.3, 0.15, 0.25);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.HOSTILE, 1.0F, 1.1F);
		} else if (!BladeBlood.bleeds(target)) {
			Vec3 at = stump(target, diagonal);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), at.x, at.y, at.z,
				24, 0.4, 0.3, 0.15, 0.2);
		} else {
			gore(level, target, diagonal);
		}
		track(target);
		legs(target, mask);
		com.jaymospowers.core.wounds.BodyPart lost = com.jaymospowers.core.wounds.Breaks.part(arm);
		if (lost != null) {
			com.jaymospowers.core.wounds.Wounds.breakPart(target, lost, by);
		}
		if (target instanceof Mob mob) {
			com.jaymospowers.core.wounds.ArmlessMobs.sync(mob);
		}
		if (target.isAlive()) {
			SPLIT_DEATHS.put(target, by);
		}
		return true;
	}

	/** Whether a gib may take {@code target}: anyone but a boss, and bosses too with {@code gore_bosses=true} (gore tasks 4 and 6). */
	public static boolean gibsBoss(LivingEntity target) {
		return !com.jaymospowers.core.wounds.Mortality.boss(target) || com.jaymospowers.power.zfighter.ZFighterRealism.goreBosses();
	}

	/**
	 * The split itself: one side, picked at random, comes away as a single {@link SeveredPart}, its arm and leg with it. What
	 * that hand held falls, and so does the armour (no half a body wears a whole helmet or chestplate).
	 */
	private static void cleaveSide(ServerLevel level, LivingEntity target, LivingEntity by) {
		boolean right = target.getRandom().nextBoolean();
		int side = right ? RIGHT_SIDE : LEFT_SIDE;
		int arm = right ? RIGHT_ARM : LEFT_ARM, leg = right ? RIGHT_LEG : LEFT_LEG;
		if (target instanceof ServerPlayer player) {
			// (a split is a gib, not a lasting wound: they come back with only what they'd lost before it)
			SPLIT_BEFORE.put(player.getUUID(), missing(player));
		}
		emptyHand(level, target, arm);
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			dropArmour(level, target, slot);
		}
		int mask = missing(target) | side | arm | leg;
		target.setAttached(MISSING, mask);
		for (int part : new int[] {side, arm, leg}) {
			target.addTag(tag(part));
		}
		// it falls away from the half the body keeps
		SeveredPart.spawn(level, target, side, target.position());
		spillGuts(target, by);
		if (target.getType().builtInRegistryHolder().is(BladeBlood.METAL_BODIES)) {
			Vec3 at = stump(target, side);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 30, 0.15, 0.5, 0.15, 0.25);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.HOSTILE, 1.0F, 1.1F);
		} else if (!BladeBlood.bleeds(target)) {
			Vec3 at = stump(target, side);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), at.x, at.y, at.z,
				24, 0.15, 0.5, 0.15, 0.2);
		} else {
			gore(level, target, side);
		}
		track(target);
		legs(target, mask);
		for (int part : new int[] {arm, leg}) {
			com.jaymospowers.core.wounds.BodyPart lost = com.jaymospowers.core.wounds.Breaks.part(part);
			if (lost != null) {
				com.jaymospowers.core.wounds.Wounds.breakPart(target, lost, by);
			}
		}
		if (target instanceof Mob mob) {
			com.jaymospowers.core.wounds.ArmlessMobs.sync(mob);
		}
		if (target.isAlive()) {
			// a gib on a blow that wasn't killing (through Wounds): it ends them next tick, out of the blow ({@link #tick})
			SPLIT_DEATHS.put(target, by);
		}
	}

	/** (0.20.61) Whether {@code target} is Rubber-folk (Kingdoms' heritage tag). */
	public static boolean rubber(LivingEntity target) {
		return target.entityTags().contains(RUBBER_TAG);
	}

	/** (0.20.61) A Rubber-folk just cut in half ({@link Downed} has put them down): the clock on their swallow starts. */
	public static void split(LivingEntity target) {
		target.removeTag(MENDING_TAG);
		target.addTag(SPLIT_TAG);
		SPLIT.put(target, target.level().getGameTime() + SPLIT_TICKS);
		if (target instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rubber_split").withStyle(ChatFormatting.LIGHT_PURPLE));
		}
	}

	/**
	 * (0.20.61) Whether a Rubber-folk cut in half is still being held down by it: waiting on a swallow, or mending with a
	 * leg still to grow back. {@link Downed} lets no one up while it holds.
	 */
	public static boolean pulledApart(LivingEntity target) {
		Set<String> tags = target.entityTags();
		return tags.contains(SPLIT_TAG) || tags.contains(MENDING_TAG) && (missing(target) & (RIGHT_LEG | LEFT_LEG)) != 0;
	}

	/** (0.20.61) Each tick: a halved Rubber-folk with no swallow in time dies of it; one whose legs are back is let up. */
	private static void tickSplit(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Set<String> tags = player.entityTags();
			if (tags.contains(MENDING_TAG) && (missing(player) & (RIGHT_LEG | LEFT_LEG)) == 0) {
				player.removeTag(MENDING_TAG);
			}
			if (!tags.contains(SPLIT_TAG)) {
				SPLIT.remove(player);
				continue;
			}
			long now = player.level().getGameTime();
			Long by = SPLIT.get(player);
			if (by == null) {
				// (back from a reload: the clock starts again)
				SPLIT.put(player, now + SPLIT_TICKS);
				continue;
			}
			if (!player.isAlive() || !Downed.isDowned(player)) {
				player.removeTag(SPLIT_TAG);
				SPLIT.remove(player);
				continue;
			}
			if (now >= by) {
				player.removeTag(SPLIT_TAG);
				SPLIT.remove(player);
				Downed.letDie(player.level(), player, null);
			}
		}
	}

	/** (0.20.61) Whether {@code target} is a zombie (cleaves and halvings come more often, and its upper half fights on). */
	public static boolean zombie(LivingEntity target) {
		return target.getType().builtInRegistryHolder().is(EntityTypeTags.ZOMBIES);
	}

	/**
	 * (0.14.2) A blow's scale on overkill's chance: the old chance it had ({@code base} against a humanoid mob, raised for
	 * skeletons; {@link #PLAYER_CHANCE} against a player) over a plain blade's, times {@link #RATE}.
	 */
	static float scale(LivingEntity target, float base) {
		float chance = target instanceof Player ? PLAYER_CHANCE : mobChance(target, base);
		return RATE * chance / BLADE_CHANCE;
	}

	/**
	 * How much more often {@code target} loses parts for being small ({@link #SMALL_HEIGHT}, {@link #SMALL_MAX}): 1 for
	 * players, village children and anything full-sized. Its standing height, so a crouch or a crawl doesn't count, but a
	 * baby's or a shrunken body's size does.
	 */
	public static float smallScale(LivingEntity target) {
		if (target instanceof Player || target.isBaby() && !(target instanceof net.minecraft.world.entity.monster.Enemy)) {
			return 1.0F;
		}
		float height = target.getDimensions(net.minecraft.world.entity.Pose.STANDING).height();
		if (height >= SMALL_HEIGHT || height <= 0.0F) {
			return 1.0F;
		}
		float ratio = SMALL_HEIGHT / height;
		return Math.min(SMALL_MAX, ratio * ratio);
	}

	/** A humanoid mob's chance to lose a part to a blow ({@code base}), raised for skeletons. */
	static float mobChance(LivingEntity target, float base) {
		return target.getType().builtInRegistryHolder().is(EntityTypeTags.SKELETONS) ? Math.min(1.0F, base * SKELETON_CHANCE_SCALE) : base;
	}

	// ---- severing --------------------------------------------------------------------------------------------------------

	/**
	 * Andy: "knockback has a chance to blow off zombie and other undead limbs instead of the usual effect. highest chance on
	 * weakened zombies and husks". The chance a knock takes an arm or a leg off one of the undead in place of throwing it
	 * back: any of them, a zombie, and a husk or a weakened zombie (under {@link #KNOCK_WEAK_HEALTH} of its health, or
	 * under Weakness); and the least push that can do it.
	 */
	public static final float KNOCK_UNDEAD_CHANCE = 0.03F, KNOCK_ZOMBIE_CHANCE = 0.06F, KNOCK_WEAK_CHANCE = 0.175F, KNOCK_WEAK_HEALTH = 0.5F;
	public static final double KNOCK_MIN_POWER = 0.3;
	/**
	 * Andy (2026-11-29): "blunt attacks dont really have a way to dismember ... limited to extreme speed impacts, slashing,
	 * lasers, beams, and crushing". A knock takes a limb off only behind a cutting or crushing blow ({@link #tears}), or
	 * when it's this hard by itself (an extreme-speed impact: far past any weapon's knockback).
	 */
	public static final double KNOCK_EXTREME_POWER = 2.0;
	private static final int LIMBS = RIGHT_ARM | LEFT_ARM | RIGHT_LEG | LEFT_LEG;

	/**
	 * A knock of {@code power} on {@code target} from the side ({@code xd}, {@code zd}) (as {@code LivingEntity.knockback}
	 * has them). True when it took a limb off instead, so the body isn't thrown back. Only the undead that can lose parts,
	 * and never the newly turned (MCA's villager zombies: they are still whole).
	 */
	public static boolean knockedApart(LivingEntity target, double power, double xd, double zd, @Nullable DamageSource source) {
		if (!(target.level() instanceof ServerLevel) || power < KNOCK_MIN_POWER || power < KNOCK_EXTREME_POWER && !tears(target, source)
			|| target instanceof Player || !target.isAlive()
			|| !target.getType().builtInRegistryHolder().is(EntityTypeTags.UNDEAD) || !canLoseParts(target)
			|| "mca".equals(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).getNamespace())) {
			return false;
		}
		int left = LIMBS & ~missing(target);
		if (left == 0) {
			return false;
		}
		boolean weak = target.getHealth() <= target.getMaxHealth() * KNOCK_WEAK_HEALTH || target.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS);
		float chance = target.getType() == net.minecraft.world.entity.EntityTypes.HUSK || zombie(target) && weak ? KNOCK_WEAK_CHANCE
			: zombie(target) ? KNOCK_ZOMBIE_CHANCE : KNOCK_UNDEAD_CHANCE;
		if (target.getRandom().nextFloat() >= chance) {
			return false;
		}
		int part = Integer.lowestOneBit(left);
		for (int skip = target.getRandom().nextInt(Integer.bitCount(left)); skip > 0; skip--) {
			left &= ~part;
			part = Integer.lowestOneBit(left);
		}
		LivingEntity by = source != null && source.getEntity() instanceof LivingEntity living ? living : null;
		return blastOff(target, part, by, target.position().add(xd, 0.0, zd), false);
	}

	/**
	 * Andy (2026-11-16): "Any single hit that would kill a humanoid should dismember, attacks targeting the head do that 50% of
	 * the time"; then "armor should still lower the chance, and this should happen with blunt weapons but for breaks instead,
	 * very low dismember chance. Also daggers and short blades do this less but 75% to the head, change other dismembers down
	 * to 25%". A hit that kills a humanoid mob, or downs it (it would have killed), may take off the part it landed on: a head
	 * at {@link #LETHAL_HEAD_CHANCE}, an arm or a leg at {@link #LETHAL_LIMB_CHANCE}; daggers and short blades
	 * ({@link #shortBlade}) at their own (all halved, Andy 2026-11-29: "further increase dismember rarity"). A blunt blow (or
	 * a bare fist) breaks the part instead and never severs it (Andy, 2026-11-29: "blunt attacks dont really have a way to
	 * dismember"); only a crushing blow tears it off ({@link BlastGore#CRUSH_SEVER}). Every chance is lowered by the armour over the part ({@link #armourGuard}). A hit on the
	 * body picks an arm or a leg (after a halving's own roll), and so does one on a part already gone. A beheaded humanoid
	 * isn't downed: it dies. Players, village children, shots and blasts keep their own rules.
	 */
	public static final float LETHAL_HEAD_CHANCE = 0.25F, LETHAL_LIMB_CHANCE = 0.125F;
	public static final float LETHAL_SHORT_HEAD_CHANCE = 0.375F, LETHAL_SHORT_LIMB_CHANCE = 0.0625F;
	/** Set on {@link #lethalPart}'s answer: break the part, don't sever it. */
	public static final int LETHAL_BREAK = 1 << 8;
	/** Set on {@link #lethalPart}'s answer (with {@link #HEAD}): crush the skull ({@link #crushSkull}). */
	public static final int LETHAL_CRUSH = 1 << 9;
	/** A lethal hit already rolled on this body this tick (game time): its death's later hooks don't roll it again. */
	private static final Map<LivingEntity, Long> LETHAL_ROLLED = new java.util.WeakHashMap<>();

	/** Whether a lethal hit was already rolled on {@code target} this tick ({@link #lethalPart}). */
	public static boolean lethalRolled(LivingEntity target) {
		Long at = LETHAL_ROLLED.get(target);
		return at != null && at == target.level().getGameTime();
	}

	/**
	 * Andy (2026-11-29): dismemberment is "limited to extreme speed impacts, slashing, lasers, beams, and crushing damage
	 * types". Whether {@code source} (on {@code target}) is a blow that can tear a part off: a blade in the striking hand, a
	 * power's own cut, a crushing blow ({@link BlastGore#crushing}) or a blast. Null (a knock with no blow behind it): no.
	 */
	public static boolean tears(LivingEntity target, @Nullable DamageSource source) {
		if (source == null) {
			return false;
		}
		if (cutting != null && cutting.target == target || BlastGore.blast(source) || BlastGore.crushedNow(target)) {
			return true;
		}
		return source.getDirectEntity() instanceof LivingEntity striker && source.getEntity() == striker && blade(striker.getMainHandItem());
	}

	/** Whether {@code source} is a hit that dismembers {@code target} when it kills ({@link #LETHAL_HEAD_CHANCE}): a blow struck by hand, or a power's cut. */
	public static boolean lethalHit(LivingEntity target, DamageSource source) {
		return target.level() instanceof ServerLevel && !(target instanceof Player) && canLoseParts(target)
			&& !(target.isBaby() && !(target instanceof net.minecraft.world.entity.monster.Enemy))
			&& source.getEntity() instanceof LivingEntity attacker && attacker != target
			&& (source.getDirectEntity() == attacker || cutting != null && cutting.target == target);
	}

	/** Daggers, knives and other short blades (Better Combat's dagger and claw kinds, {@link com.jaymospowers.combat.WeaponKind}). */
	public static boolean shortBlade(ItemStack stack) {
		com.jaymospowers.combat.WeaponKind kind = com.jaymospowers.combat.WeaponKind.of(stack);
		return kind == com.jaymospowers.combat.WeaponKind.DAGGER || kind == com.jaymospowers.combat.WeaponKind.CLAW;
	}

	/**
	 * What a lethal hit ({@link #lethalHit}) does to {@code target}: the part it takes off, with {@link #LETHAL_BREAK} set if
	 * it only breaks it, or 0 for nothing. The part is where it {@code landed} (Wounds' part, if known; else the attacker's
	 * aim, {@link #aimedPart}). Rolled once a tick per body.
	 */
	public static int lethalPart(LivingEntity target, DamageSource source, com.jaymospowers.core.wounds.@Nullable BodyPart landed) {
		if (!lethalHit(target, source) || lethalRolled(target)) {
			return 0;
		}
		LETHAL_ROLLED.put(target, target.level().getGameTime());
		LivingEntity attacker = (LivingEntity) source.getEntity();
		int part = landed != null ? com.jaymospowers.core.wounds.Breaks.limb(landed) : aimedPart(attacker, target);
		int left = LIMBS & ~missing(target);
		if (part == HEAD) {
			if (headless(target)) {
				return 0;
			}
		} else if (part == 0 || (left & part) == 0) {
			// (the body, or a part already gone: an arm or a leg still on)
			if (left == 0) {
				return 0;
			}
			for (int skip = target.getRandom().nextInt(Integer.bitCount(left)); skip > 0; skip--) {
				left &= ~Integer.lowestOneBit(left);
			}
			part = Integer.lowestOneBit(left);
		}
		ItemStack weapon = attacker.getMainHandItem();
		boolean cut = cutting != null && cutting.target == target || blade(weapon);
		boolean blunt = !cut && (weapon.isEmpty() || Fractures.blunt(weapon));
		// (Andy, 2026-11-19) "maces and blunt weapons should crush skulls upon a blow that connects on [the head] and kills":
		// a mace's, hammer's or club's killing blow to the head crushes it, unless the helmet turns it
		if (part == HEAD && !cut && Fractures.blunt(weapon) && target.getRandom().nextFloat() < armourGuard(target, HEAD)) {
			return HEAD | LETHAL_CRUSH;
		}
		// (Andy, 2026-11-18) a crushing blow (a mutant's slam) tears off what it lands on; (Andy, 2026-11-29) "blunt attacks
		// dont really have a way to dismember": anything else that doesn't cut (a club, a fist, a tool) takes nothing off
		float chance = BlastGore.crushedNow(target) ? BlastGore.CRUSH_SEVER : !cut ? 0.0F
			: shortBlade(weapon) ? (part == HEAD ? LETHAL_SHORT_HEAD_CHANCE : LETHAL_SHORT_LIMB_CHANCE)
			: part == HEAD ? LETHAL_HEAD_CHANCE : LETHAL_LIMB_CHANCE;
		if (part == HEAD && blade(weapon)) {
			// (Andy's g6, 2026-12-17) a blade's killing blow at the head over its guard takes the head more often
			chance *= com.jaymospowers.combat.OpenLines.headOff(attacker, target);
		}
		float guard = armourGuard(target, part);
		if (target.getRandom().nextFloat() < chance * guard) {
			return part;
		}
		// a blunt blow that didn't sever breaks the part (armour may turn that too)
		return blunt && target.getRandom().nextFloat() < guard ? part | LETHAL_BREAK : 0;
	}

	/**
	 * Andy (2026-11-19): players "who take a decapitating or head crushing blow ... cannot be revived, and [it] forces a
	 * reincarnation". The blow that finishes a downed player ({@code Downed}), if it lands on the head (where Wounds routed
	 * it, else the attacker's aim, {@link #aimedPart}): a blade takes the head off as a killing blow takes a mob's
	 * ({@link #LETHAL_HEAD_CHANCE}, a short blade's {@link #LETHAL_SHORT_HEAD_CHANCE}), a blunt weapon crushes it
	 * ({@link #crushSkull}); the helmet may turn either ({@link #armourGuard}). Only the downed ({@link #playerHeadMayGo}),
	 * never in creative. Headless, the death is Mortality's beheading: final, past any reviving. True if the head went.
	 */
	public static boolean playerHeadBlow(LivingEntity target, DamageSource source, com.jaymospowers.core.wounds.@Nullable BodyPart landed) {
		if (!(target instanceof Player player) || player.isCreative() || player.isSpectator() || !playerHeadMayGo(target) || headless(target)
			|| !(source.getEntity() instanceof LivingEntity attacker) || attacker == target || source.getDirectEntity() != attacker) {
			return false;
		}
		int part = landed != null ? com.jaymospowers.core.wounds.Breaks.limb(landed) : aimedPart(attacker, target);
		if (part != HEAD) {
			return false;
		}
		ItemStack weapon = attacker.getMainHandItem();
		float guard = armourGuard(target, HEAD);
		if (blade(weapon)) {
			// (Andy's g6, 2026-12-17: more often over the guard, com.jaymospowers.combat.OpenLines)
			float chance = (shortBlade(weapon) ? LETHAL_SHORT_HEAD_CHANCE : LETHAL_HEAD_CHANCE) * com.jaymospowers.combat.OpenLines.headOff(attacker, target);
			return target.getRandom().nextFloat() < chance * guard && sever(target, HEAD, attacker);
		}
		return Fractures.blunt(weapon) && target.getRandom().nextFloat() < guard && crushSkull(target, attacker);
	}

	/** Does what {@link #lethalPart} picked: severs the part (a skeleton's shatters), or breaks it. True if anything happened. */
	public static boolean lethalSever(LivingEntity target, int part, DamageSource source) {
		LivingEntity by = source.getEntity() instanceof LivingEntity living ? living : null;
		if (part == 0) {
			return false;
		}
		boolean bones = target.getType().builtInRegistryHolder().is(EntityTypeTags.SKELETONS);
		if ((part & LETHAL_CRUSH) != 0) {
			// (a skeleton's skull shatters as its bones always have)
			return bones ? shatter(target, HEAD, by) : crushSkull(target, by);
		}
		if ((part & LETHAL_BREAK) != 0) {
			part &= ~LETHAL_BREAK;
			// (a skeleton's bones break as Fractures breaks them: they shatter)
			return bones ? shatter(target, part, by) : by != null && Fractures.breakBone(target, part, by);
		}
		return bones ? shatter(target, part, by) : sever(target, part, by);
	}

	/** Does whatever a lethal hit does ({@link #lethalPart}, {@link #lethalSever}). True if anything happened. */
	public static boolean lethalBlow(LivingEntity target, DamageSource source, com.jaymospowers.core.wounds.@Nullable BodyPart landed) {
		return lethalSever(target, lethalPart(target, source, landed), source);
	}

	/**
	 * Andy (2026-12-01): "lasers should now take off limbs on contact, but not the head unless downed". A laser's line from
	 * {@code from} toward {@code to} (run on through the body, as a laser cuts clean through) takes off every arm and leg of
	 * {@code target} it touches, {@code radius} blocks either side of the line counting as touching ({@link LimbBoxes}; a
	 * body without parts falls back to its plain box by height, as {@link #aimedPart} does). The head goes only when
	 * {@code target} is downed. A laser's cut is seared shut as it goes: the stump flares and doesn't bleed. Never in
	 * creative or spectator, never a Stoneborn. True if anything came off.
	 */
	public static boolean laser(LivingEntity target, @Nullable LivingEntity by, Vec3 from, Vec3 to, double radius) {
		return laserCutOff(target, laserTouches(target, from, to, radius, false), by, false);
	}

	/**
	 * Andy (2026-12-01), of the Frost-born's beams: "these beams should frost the wounds shut and they have to focus on the limb
	 * for a second to get the dismember, otherwise it deals damage and chills like before". Called each tick {@code by}'s beam
	 * lies on {@code target} (its line {@code from} to {@code to}, {@code radius} either side): the first limb it touches (the
	 * head only on the downed) comes off once the beam has stayed on that same limb {@link #LASER_FOCUS_TICKS}, with a gap of
	 * no more than {@link #LASER_FOCUS_GAP} ticks; moving off it starts the count again. {@code frost}: the stump is frosted
	 * shut (rime, no bleeding), else seared. True if a limb came off.
	 */
	public static boolean laserFocus(LivingEntity by, LivingEntity target, Vec3 from, Vec3 to, double radius, boolean frost) {
		long now = target.level().getGameTime();
		int part = laserTouches(target, from, to, radius, true);
		LaserFocus was = LASER_FOCUS.get(by.getUUID());
		if (part == 0) {
			LASER_FOCUS.remove(by.getUUID());
			return false;
		}
		long since = was != null && was.target() == target.getId() && was.part() == part && now - was.last() <= LASER_FOCUS_GAP ? was.since() : now;
		if (now - since < LASER_FOCUS_TICKS) {
			LASER_FOCUS.put(by.getUUID(), new LaserFocus(target.getId(), part, since, now));
			return false;
		}
		LASER_FOCUS.remove(by.getUUID());
		return laserCutOff(target, part, by, frost);
	}

	/** How long a focused beam ({@link #laserFocus}) must stay on one limb (ticks: a second), and the longest gap it may leave. */
	public static final int LASER_FOCUS_TICKS = 20, LASER_FOCUS_GAP = 3;

	/** Where each beam is held ({@link #laserFocus}): on which body and part, since when, and the last tick it was. */
	private record LaserFocus(int target, int part, long since, long last) {
	}

	private static final Map<java.util.UUID, LaserFocus> LASER_FOCUS = new HashMap<>();

	/**
	 * The parts of {@code target} a laser's line touches ({@link #laser}): the ones still on, the head only if downed, and
	 * none on a body that can't lose them (or is in creative, or a Stoneborn), nor on one still in the fight (over
	 * {@link BlastGore#FIGHT_OVER_HEALTH} of its health and on its feet). {@code first}: only the first along the line.
	 */
	private static int laserTouches(LivingEntity target, Vec3 from, Vec3 to, double radius, boolean first) {
		if (!(target.level() instanceof ServerLevel) || !canLoseParts(target) || !target.isAlive()
			|| target instanceof Player p && (p.isCreative() || p.isSpectator()) || BlastGore.stone(target)
			// (Andy: humanoids resist it "unless they are below 20% health, so it acts more like an execution/ fight ender")
			|| !BlastGore.fightOver(target)) {
			return 0;
		}
		Vec3 dir = to.subtract(from);
		double length = dir.length();
		if (length < 1.0E-4) {
			return 0;
		}
		dir = dir.scale(1.0 / length);
		// through the body and out the other side
		double through = Math.max(length, from.distanceTo(target.getBoundingBox().getCenter())) + target.getBbWidth() + target.getBbHeight();
		Vec3 end = from.add(dir.scale(through));
		int open = ~missing(target) & (Downed.isDowned(target) ? HEAD | LIMBS : LIMBS);
		int touched = 0;
		double nearest = Double.MAX_VALUE;
		java.util.List<LimbBoxes.Box> boxes = LimbBoxes.of(target);
		if (!boxes.isEmpty()) {
			for (LimbBoxes.Box box : boxes) {
				if (box.part() == LimbBoxes.TORSO || (open & box.part()) == 0) {
					continue;
				}
				double[] half = box.half();
				LimbBoxes.Box wide = new LimbBoxes.Box(box.part(), box.center(), box.axes(),
					new double[] {half[0] + radius, half[1] + radius, half[2] + radius});
				double at = wide.clip(from, end);
				if (at < 0.0) {
					continue;
				}
				if (!first) {
					touched |= box.part();
				} else if (at < nearest) {
					nearest = at;
					touched = box.part();
				}
			}
		} else {
			// (a body hit by its box) where the line crosses it, by height and side
			AABB box = target.getBoundingBox().inflate(radius);
			Vec3 at = box.clip(from, end).orElse(null);
			if (at != null) {
				double share = (at.y - box.minY) / Math.max(0.01, box.getYsize());
				Vec3 right = Vec3.directionFromRotation(0.0F, target.yBodyRot + 90.0F);
				boolean onRight = at.subtract(target.position()).dot(right) < 0.0;
				touched = open & (share >= 1.0 - HEAD_SHARE ? HEAD : share <= LEG_SHARE ? (onRight ? RIGHT_LEG : LEFT_LEG) : (onRight ? RIGHT_ARM : LEFT_ARM));
			}
		}
		return touched;
	}

	/** Takes off the parts in {@code touched} as a laser does: seared shut, or {@code frost}ed shut. True if any came off. */
	private static boolean laserCutOff(LivingEntity target, int touched, @Nullable LivingEntity by, boolean frost) {
		if (touched == 0) {
			return false;
		}
		boolean bones = target.getType().builtInRegistryHolder().is(EntityTypeTags.SKELETONS);
		boolean any = false;
		int was = laserCut;
		laserCut = frost ? LASER_FROST : LASER_HEAT;
		try {
			// limbs first, the head (which ends a downed body) last
			for (int part : new int[] {RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG, HEAD}) {
				if ((touched & part) != 0 && target.isAlive()) {
					any |= bones ? shatter(target, part, by) : sever(target, part, by);
				}
			}
		} finally {
			laserCut = was;
		}
		return any;
	}

	/** While a laser ({@link #laser}) takes a part off: the stump is seared shut as by a hot blade, or frosted shut. */
	private static int laserCut;
	private static final int LASER_HEAT = 1, LASER_FROST = 2;

	/**
	 * Cuts that added up on one limb ({@code CutTotals}) tear {@code part} off, by the same rules as any severing: a body
	 * that can lose parts, a player only while downed, never the head. True if it came off.
	 */
	public static boolean tearOff(LivingEntity target, int part, @Nullable LivingEntity by) {
		if (part == HEAD || !canLoseParts(target) || (missing(target) & part) != 0
			|| target instanceof Player p && (p.isCreative() || p.isSpectator() || !Downed.isDowned(p))) {
			return false;
		}
		return sever(target, part, by);
	}

	/** Takes {@code part} off {@code target} (if it still has it), with everything that follows. True if it came off. */
	public static boolean sever(LivingEntity target, int part, @Nullable LivingEntity by) {
		return lose(target, part, by, false, null, false);
	}

	/**
	 * (0.20.67) A blast takes {@code part} off ({@link BlastGore}): it flies away from {@code from} (the blast's centre), and a
	 * skeleton's shatters instead. {@code quiet}: one of several parts going at once (a body blown apart), so each bleeds
	 * only a little (Andy, #961: blood toned down). True if it came off.
	 */
	public static boolean blastOff(LivingEntity target, int part, @Nullable LivingEntity by, @Nullable Vec3 from, boolean quiet) {
		boolean bones = target.getType().builtInRegistryHolder().is(EntityTypeTags.SKELETONS);
		return lose(target, part, by, bones, from, quiet);
	}

	/**
	 * (0.20.67) Sets the parts {@code target} is missing to exactly {@code mask}, quietly: what isn't in it grows back with
	 * no show (a player blown apart comes back with only the parts they'd lost before the blast, {@link BlastGore}).
	 */
	static void restore(LivingEntity target, int mask) {
		int before = missing(target);
		int back = before & ~mask;
		if (back == 0) {
			return;
		}
		for (int part : new int[] {HEAD, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG, RIGHT_SIDE, LEFT_SIDE, RIGHT_DIAGONAL, LEFT_DIAGONAL}) {
			if ((back & part) != 0) {
				target.removeTag(tag(part));
			}
		}
		int now = mendSides(target, before & mask);
		if (now == 0) {
			target.removeAttached(MISSING);
		} else {
			target.setAttached(MISSING, now);
		}
		legs(target, now);
		Prosthetics.sync(target);
		if (target instanceof Mob mob) {
			com.jaymospowers.core.wounds.ArmlessMobs.sync(mob);
		}
		com.jaymospowers.core.wounds.Breaks.regrown(target, back);
	}

	/**
	 * A half split off ({@link #RIGHT_SIDE}, {@link #LEFT_SIDE}) is whole again once its arm or its leg has grown back
	 * (Rubber-folk mending from a split): its bit and tag go from {@code mask}, which is returned.
	 */
	private static int mendSides(LivingEntity target, int mask) {
		if ((mask & RIGHT_SIDE) != 0 && (mask & (RIGHT_ARM | RIGHT_LEG)) != (RIGHT_ARM | RIGHT_LEG)) {
			mask &= ~RIGHT_SIDE;
			target.removeTag(tag(RIGHT_SIDE));
		}
		if ((mask & LEFT_SIDE) != 0 && (mask & (LEFT_ARM | LEFT_LEG)) != (LEFT_ARM | LEFT_LEG)) {
			mask &= ~LEFT_SIDE;
			target.removeTag(tag(LEFT_SIDE));
		}
		// cut from shoulder to hip: whole again once the head or that arm is back
		if ((mask & RIGHT_DIAGONAL) != 0 && (mask & (HEAD | RIGHT_ARM)) != (HEAD | RIGHT_ARM)) {
			mask &= ~RIGHT_DIAGONAL;
			target.removeTag(tag(RIGHT_DIAGONAL));
		}
		if ((mask & LEFT_DIAGONAL) != 0 && (mask & (HEAD | LEFT_ARM)) != (HEAD | LEFT_ARM)) {
			mask &= ~LEFT_DIAGONAL;
			target.removeTag(tag(LEFT_DIAGONAL));
		}
		return mask;
	}

	/** Just {@code part} grows back, with no show of its own (the caller has its own: the symbiote's, WebSymbioteMend). */
	public static void regrowQuietly(LivingEntity target, int part) {
		restore(target, missing(target) & ~part);
	}

	/** While {@link #tearHeadWithSpine} takes a head off: torn, never cut clean, the spine coming out after it. */
	private static boolean spineTear;
	/** The head that just came off ({@link #lose}) pulled its spine out: nothing staggers about after that. */
	private static boolean spinePulled;

	/**
	 * For a later wave's executions (a raging brute's or an orc's tearing finisher, a mutant zombie tearing a head off):
	 * {@code target}'s head torn off by {@code by} with the whole spine coming out of the body after it, torn (never a clean
	 * cut, whatever {@code by} holds) and {@code by} credited with the kill (as any beheading: headless undead fight on
	 * blind). True if it came off.
	 */
	public static boolean tearHeadWithSpine(LivingEntity target, @Nullable LivingEntity by) {
		if (!canLoseParts(target) || headless(target)) {
			return false;
		}
		spineTear = true;
		try {
			return lose(target, HEAD, by, false, null, false);
		} finally {
			spineTear = false;
		}
	}

	/**
	 * A raging Brute's or an orc's split by hand ({@code Finishers.Kind.TEAR_SPLIT}, after Limb by Limb's): {@code target} torn
	 * down the middle from the crown to the groin by {@code by}, in the split's own look ({@link #cleaveSide}: one half comes
	 * away as a part with its arm and leg and falls away from the other, the guts out), torn, never a clean cut. A gib, as
	 * any split is: never Stoneborn, bosses only with {@code gore_bosses=true}, a player only once they're down. The
	 * execution that calls it is the death and the credit. True if it came apart.
	 */
	public static boolean tearInTwo(LivingEntity target, LivingEntity by) {
		if (!(target.level() instanceof ServerLevel level) || !canLoseParts(target) || (missing(target) & SIDES) != 0
			|| target instanceof Player p && (p.isCreative() || p.isSpectator()) || !playerHeadMayGo(target)
			|| BlastGore.stone(target) || !gibsBoss(target)) {
			return false;
		}
		cleaveSide(level, target, by);
		return true;
	}

	/**
	 * On a body held up by a mob tearing its head off ({@code MobExecutions}' tear, a mutant zombie's): the game time the
	 * lift began. Synced to everyone, who draw it struggling in the grip, the neck stretching; not saved.
	 */
	public static final AttachmentType<Long> HOISTED = AttachmentRegistry.create(JaymosPowers.id("hoisted_for_tear"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));

	/** Whether {@code target}'s head can come off with a spine: a body of flesh or bare bone, not a machine's. */
	private static boolean hasSpine(LivingEntity target) {
		var type = target.getType().builtInRegistryHolder();
		return !type.is(BladeBlood.METAL_BODIES) && (BladeBlood.bleeds(target) || type.is(EntityTypeTags.SKELETONS));
	}

	/**
	 * (0.15.148) Jaymo's Kingdoms (an Archer's headshot, by reflection): {@code target}'s head comes off, and instead of
	 * flying it's nailed to the wall at {@code wall}, facing {@code yaw}. The body is left as any beheading leaves it.
	 * True if the head came off.
	 */
	public static boolean beheadPinned(LivingEntity target, @Nullable LivingEntity by, Vec3 wall, float yaw) {
		if (!canLoseParts(target)) {
			return false;
		}
		SeveredPart.pinNextAt = wall;
		SeveredPart.pinNextYaw = yaw;
		try {
			return lose(target, HEAD, by, false, null, false);
		} finally {
			SeveredPart.pinNextAt = null;
		}
	}

	/**
	 * A skeleton's part smashed to pieces by a blunt blow ({@link Fractures}): gone like a severed one, but nothing flies
	 * off and nothing bleeds, just a shower of bone and a bone or two on the ground. True if it went.
	 */
	public static boolean shatter(LivingEntity target, int part, @Nullable LivingEntity by) {
		return lose(target, part, by, true, null, false);
	}

	/**
	 * Andy (2026-11-19): "maces and blunt weapons should crush skulls upon a blow that connects on [the head] and kills.
	 * crushing should leave white debris and smaller offal like pebbles called brain matter". The killing blow of a blunt
	 * weapon on {@code target}'s head ({@link #lethalPart}) caves it in: the head is gone as a severed one is, but nothing
	 * flies off whole. A crack and a burst of white bone and blood, and Jaymo's Kitchen throws pieces of skull and jaw and
	 * lumps of brain and leaves brain matter on the ground ({@link com.jaymospowers.power.web.KitchenCompat#skullCrushed}). The helmet falls. True if it
	 * went.
	 */
	public static boolean crushSkull(LivingEntity target, @Nullable LivingEntity by) {
		if (!(target.level() instanceof ServerLevel level) || headless(target) || !playerHeadMayGo(target)) {
			return false;
		}
		Vec3 at = stump(target, HEAD);
		target.setAttached(MISSING, missing(target) | HEAD);
		target.addTag(tag(HEAD));
		Fractures.crack(level, target, HEAD);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), at.x, at.y, at.z, 30,
			0.2, 0.2, 0.2, 0.3);
		if (BladeBlood.bleeds(target)) {
			gore(level, target, HEAD);
		}
		com.jaymospowers.power.web.KitchenCompat.skullCrushed(target, at);
		ItemStack helmet = target.getItemBySlot(EquipmentSlot.HEAD);
		if (!helmet.isEmpty()) {
			target.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			drop(level, target, helmet);
		}
		track(target);
		// (only ever a killing blow's: the death goes on as it was, so no staggering about headless)
		return true;
	}

	/**
	 * (0.17.1) Jaymo's Kingdoms (a life story's "unarmed" start, by reflection): {@code target} has long been without
	 * {@code part} (an arm or a leg), an old stump healed over: missing like any lost part, but nothing flies off, nothing
	 * bleeds, nothing shows. It grows back the usual ways. True if it went.
	 */
	public static boolean bornWithout(LivingEntity target, int part) {
		if (part == HEAD || !(target.level() instanceof ServerLevel level) || (missing(target) & part) != 0) {
			return false;
		}
		int mask = missing(target) | part;
		target.setAttached(MISSING, mask);
		target.addTag(tag(part));
		track(target);
		com.jaymospowers.core.wounds.BodyPart lost = com.jaymospowers.core.wounds.Breaks.part(part);
		if (lost != null) {
			com.jaymospowers.core.wounds.Wounds.breakPart(target, lost, null);
		}
		if (part == RIGHT_ARM || part == LEFT_ARM) {
			emptyHand(level, target, part);
			if (target instanceof Mob mob) {
				com.jaymospowers.core.wounds.ArmlessMobs.sync(mob);
			}
		} else {
			legs(target, mask);
		}
		return true;
	}

	/**
	 * Vaporization ({@link Vaporize}) takes {@code mask}'s parts off {@code target} as it dies: burnt to nothing, or
	 * ({@code fall}) left lying when the trunk that held them is what burnt. What they held and wore falls; nothing bleeds.
	 * A player comes back with only what they had lost before.
	 */
	static void burnAway(ServerLevel level, LivingEntity target, int mask, boolean fall) {
		int before = missing(target);
		mask &= ~before;
		if (mask == 0) {
			return;
		}
		if (target instanceof ServerPlayer player) {
			SPLIT_BEFORE.putIfAbsent(player.getUUID(), before);
		}
		target.setAttached(MISSING, before | mask);
		for (int part : PARTS) {
			if ((mask & part) == 0) {
				continue;
			}
			target.addTag(tag(part));
			if (fall) {
				SeveredPart.searNext = true;
				SeveredPart.spawn(level, target, part, target.position());
			}
			if (!canLoseParts(target)) {
				continue;
			}
			if (part == HEAD) {
				dropArmour(level, target, EquipmentSlot.HEAD);
			} else if ((part & ARMS) != 0) {
				emptyHand(level, target, part);
				if (rigArms(target)) {
					dropArmour(level, target, EquipmentSlot.LEGS);
				}
			} else {
				dropArmour(level, target, EquipmentSlot.FEET);
				if (((before | mask) & LEGS) == LEGS && !rigArms(target)) {
					dropArmour(level, target, EquipmentSlot.LEGS);
				}
			}
		}
		track(target);
	}

	/** A vaporized body that lived after all (a totem): whole as it was, {@code mask} missing. */
	static void unburn(LivingEntity target, int mask) {
		if (target instanceof Player) {
			SPLIT_BEFORE.remove(target.getUUID());
		}
		restore(target, mask);
	}

	private static boolean lose(LivingEntity target, int part, @Nullable LivingEntity by, boolean shattered, @Nullable Vec3 blast,
		boolean quiet) {
		if (!(target.level() instanceof ServerLevel level) || (missing(target) & part) != 0) {
			return false;
		}
		if (part == HEAD && blast == null && !playerHeadMayGo(target)) {
			return false;
		}
		int mask = missing(target) | part;
		target.setAttached(MISSING, mask);
		target.addTag(tag(part));
		// a blade's cut (a blade in the hand that struck, a power's own cut, a laser) is clean; a blast, a crush, a knock, a
		// beast's teeth, a bone shattered or a limb that rotted or tore away is torn
		boolean clean = !spineTear && blast == null && !shattered && (laserCut != 0 || cutting != null && cutting.target == target
			|| by != null && by != target && blade(by.getMainHandItem()));
		cutClean(target, part, clean);
		HangingLimbs.clear(target, part);
		// taken off by a hot blade (FireSear): the stump is seared shut as it goes, and neither spurts nor bleeds
		boolean frosted = blast == null && laserCut == LASER_FROST;
		boolean seared = blast == null && (laserCut != 0 || com.jaymospowers.combat.FireSear.searsStump(target, by));
		if (shattered) {
			Fractures.crack(level, target, part);
			// (the jolt, cry and crack on each client)
			TearLink.torn(target, part, BladeBlood.color(target), TearLink.BONE | (target.isAlive() ? TearLink.CRY : 0));
			Vec3 at = stump(target, part);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), at.x, at.y, at.z,
				quiet ? 10 : 30, 0.2, 0.2, 0.2, 0.3);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.SKELETON_HURT, SoundSource.HOSTILE, 1.0F, 0.6F);
			drop(level, target, new ItemStack(net.minecraft.world.item.Items.BONE, 1 + target.getRandom().nextInt(2)));
		} else {
			Vec3 from = blast != null ? blast : by != null ? by.position() : target.position().add(target.getLookAngle().scale(-1.0));
			SeveredPart.searNext = seared;
			SeveredPart.frostNext = frosted;
			SeveredPart.cleanNext = clean;
			// torn or blown off (never a blade's clean chop), a head now and then pulls the whole spine out after it
			spinePulled = part == HEAD && hasSpine(target) && (spineTear || !clean && !seared && target.getRandom().nextFloat() < SPINE_CHANCE);
			SeveredPart.spineNext = spinePulled;
			SeveredPart.spawn(level, target, part, from);
			if (target.getType().builtInRegistryHolder().is(BladeBlood.METAL_BODIES)) {
				// a machine (the future's androids) loses the part in sparks and torn metal, nothing bleeds
				Vec3 at = stump(target, part);
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, quiet ? 8 : 24, 0.15, 0.15, 0.15, 0.25);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState()), at.x, at.y, at.z,
					quiet ? 6 : 16, 0.15, 0.15, 0.15, 0.2);
				if (!quiet) {
					level.playSound(null, at.x, at.y, at.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.HOSTILE, 1.0F, 1.3F);
				}
			} else if (!BladeBlood.bleeds(target)) {
				// (0.21.50) Andy: "skeletons should not bleed": a body with no blood loses the part in chips of bone, and no stump bleeds
				Vec3 at = stump(target, part);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), at.x, at.y, at.z,
					quiet ? 6 : 16, 0.15, 0.15, 0.15, 0.2);
			} else if (frosted) {
				// a frost beam's cut: the stump is frosted shut, rime and ice thrown off, no blood
				Vec3 at = stump(target, part);
				level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 16, 0.15, 0.15, 0.15, 0.04);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState()), at.x, at.y, at.z, 12,
					0.15, 0.15, 0.15, 0.2);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.HOSTILE, 1.0F, 0.8F);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 0.7F, 1.4F);
			} else if (seared) {
				// a hot blade's cut: the stump flares and is seared shut, no blood (FireSear)
				Vec3 at = stump(target, part);
				com.jaymospowers.combat.FireSear.flare(level, at, 6.0F, 0.15);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 1.0F, 0.6F);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.0F, 0.8F);
			} else if (quiet) {
				// (0.20.67) one of a blown-apart body's parts: a fleck or two, no sounds of its own (the blast is loud enough)
				Vec3 at = stump(target, part);
				if (!com.jaymospowers.core.blood.BloodBurn.burning(target)) {
					level.sendParticles(com.jaymospowers.core.blood.BloodParticles.fleck(BladeBlood.color(target), 1.4F), at.x, at.y, at.z, 6,
						0.15, 0.15, 0.15, 0.1);
				}
			} else {
				gore(level, target, part);
			}
			if (target.isAlive() && BladeBlood.bleeds(target) && !seared) {
				startBeating(level, target, part);
			}
			if (part == HEAD && !quiet && BladeBlood.bleeds(target) && !target.getType().builtInRegistryHolder().is(BladeBlood.METAL_BODIES)) {
				// the neck gives: a gourd caving in and a wet rip
				Vec3 at = stump(target, HEAD);
				level.playSound(null, at.x, at.y, at.z, DECAPITATION_SOUND, SoundSource.HOSTILE, 1.0F, 0.9F + target.getRandom().nextFloat() * 0.2F);
			}
			if (!quiet) {
				// Limb by Limb's tear on each client (Kitchen): the body jolts away with a cry and a crack, bits of flesh burst out
				torn(target, part, seared || frosted);
			}
		}
		track(target);
		if (part != HEAD) {
			// (0.14.2) the part is gone from Wounds too: at zero, broken, never healing until it grows back
			com.jaymospowers.core.wounds.BodyPart lost = com.jaymospowers.core.wounds.Breaks.part(part);
			if (lost != null) {
				com.jaymospowers.core.wounds.Wounds.breakPart(target, lost, by);
				if (!shattered && !seared) {
					// (0.14.4) and the stump bleeds until it's seared shut (cautery)
					com.jaymospowers.core.wounds.Bleeding.stump(target, lost);
				}
			}
		}
		switch (part) {
			case HEAD -> {
				ItemStack helmet = target.getItemBySlot(EquipmentSlot.HEAD);
				if (!helmet.isEmpty()) {
					target.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
					drop(level, target, helmet);
				}
				beheaded(level, target, by);
				spinePulled = false;
				// (0.17.183) Will's Last Look: the weaker who saw it run (Kingdoms)
				com.jaymospowers.core.wounds.WillSkill.beheaded(by, target);
			}
			case RIGHT_ARM, LEFT_ARM -> {
				emptyHand(level, target, part);
				// a Rig's Arms (worn in the leggings slot) are plate on both arms, one piece: it comes away with the first arm
				if (rigArms(target)) {
					dropArmour(level, target, EquipmentSlot.LEGS);
				}
			}
			default -> {
				legs(target, mask);
				// (Andy: leg armour falls with the leg) boots are one item for both feet: they go with the first leg; the
				// leggings go with the second (not a Rig's Arms, which go with an arm).
				dropArmour(level, target, EquipmentSlot.FEET);
				if ((mask & (RIGHT_LEG | LEFT_LEG)) == (RIGHT_LEG | LEFT_LEG) && !rigArms(target)) {
					dropArmour(level, target, EquipmentSlot.LEGS);
				}
			}
		}
		if (target instanceof Mob mob) {
			com.jaymospowers.core.wounds.ArmlessMobs.sync(mob);
		}
		return true;
	}

	/**
	 * (0.21.34) Andy: "decapitations should only ever happen to downed players". A player keeps their head unless they're
	 * downed: no crit, overkill, finisher, mob chop, archer pin or beam takes it off a player still on their feet (the blow
	 * lands as it otherwise would, without the beheading). Mobs and villagers are as before. A body blown apart by a blast
	 * ({@link BlastGore}) still goes all at once.
	 */
	public static boolean playerHeadMayGo(LivingEntity target) {
		return !(target instanceof Player) || Downed.isDowned(target);
	}

	/**
	 * Lost parts grown back (Andy: a living player only ever regrows them as a Verdant or with a Hermit Bean; dying
	 * doesn't, 0.18.87): every one, or just the first still missing. True if anything grew back.
	 */
	public static boolean regrow(LivingEntity target, boolean all) {
		return regrow(target, all, 0);
	}

	/** As {@link #regrow(LivingEntity, boolean)}, but the parts in {@code keep} stay missing. */
	public static boolean regrow(LivingEntity target, boolean all, int keep) {
		if (all) {
			// (a limb hanging by a strip is mended with the rest)
			HangingLimbs.clear(target, HangingLimbs.hanging(target) & ~keep);
		}
		int mask = missing(target);
		if ((mask & ~keep) == 0) {
			return false;
		}
		int before = mask;
		for (int part : PARTS) {
			if ((mask & part & ~keep) != 0) {
				mask &= ~part;
				target.removeTag(tag(part));
				if (!all) {
					break;
				}
			}
		}
		mask = mendSides(target, mask);
		if (mask == 0) {
			target.removeAttached(MISSING);
		} else {
			target.setAttached(MISSING, mask);
		}
		legs(target, mask);
		// (0.18.82) a wooden or iron limb comes off when the real one is back
		Prosthetics.sync(target);
		if (target instanceof Mob mob) {
			com.jaymospowers.core.wounds.ArmlessMobs.sync(mob);
		}
		// (0.14.2) what grew back heals from where it is
		com.jaymospowers.core.wounds.Breaks.regrown(target, before & ~mask);
		if (target.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 14,
				0.35, 0.5, 0.35, 0.0);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CHORUS_FLOWER_GROW, SoundSource.PLAYERS, 1.0F, 1.2F);
		}
		return true;
	}

	private static void beheaded(ServerLevel level, LivingEntity target, @Nullable LivingEntity by) {
		if (!target.isAlive()) {
			// a dead body loses its head: nothing more to it
			return;
		}
		if (target instanceof Player) {
			kill(level, target, by);
			return;
		}
		if (target.getType().builtInRegistryHolder().is(HEADLESS_UNDEAD)) {
			// it never needed it, but it can't see without it (BlindHead)
			if (target instanceof Mob mob) {
				BlindHead.track(mob);
			}
			return;
		}
		if (!spinePulled && target.getRandom().nextFloat() < STAGGER_CHANCE && target instanceof Mob) {
			long until = level.getGameTime() + Mth.nextInt(target.getRandom(), STAGGER_MIN, STAGGER_MAX);
			STAGGERING.put(target, new long[] {until, Float.floatToIntBits(target.getYRot())});
			if (target instanceof Mob mob) {
				mob.setTarget(null);
				mob.getNavigation().stop();
			}
			return;
		}
		kill(level, target, by);
	}

	private static void kill(ServerLevel level, LivingEntity target, @Nullable LivingEntity by) {
		DamageSource source = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DECAPITATION), by);
		target.setInvulnerableTime(0);
		target.hurtServer(level, source, Float.MAX_VALUE);
	}

	/** Whatever the lost (or broken) arm's hand held falls. */
	public static void emptyHand(ServerLevel level, LivingEntity target, int part) {
		InteractionHand hand = hand(target, part);
		ItemStack held = target.getItemInHand(hand);
		if (!held.isEmpty()) {
			target.setItemInHand(hand, ItemStack.EMPTY);
			drop(level, target, held);
		}
	}

	/** The hand on the side of {@code part} (an arm). */
	public static InteractionHand hand(LivingEntity target, int part) {
		HumanoidArm side = part == RIGHT_ARM ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
		return target.getMainArm() == side ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
	}

	/** Whether {@code target}'s leggings slot holds a Rig's Arms (arm plate, not leg armour). */
	private static boolean rigArms(LivingEntity target) {
		return com.jaymospowers.rig.Rig.ARMS != null && target.getItemBySlot(EquipmentSlot.LEGS).is(com.jaymospowers.rig.Rig.ARMS);
	}

	/** What {@code target} wears in {@code slot} comes off and drops (the way a severed head's helmet does). */
	private static void dropArmour(ServerLevel level, LivingEntity target, EquipmentSlot slot) {
		ItemStack worn = target.getItemBySlot(slot);
		if (!worn.isEmpty()) {
			target.setItemSlot(slot, ItemStack.EMPTY);
			drop(level, target, worn);
		}
	}

	/**
	 * (Andy: armour guards against severing) The armour points worn on the slots that cover {@code part}: a helmet for the
	 * head, the chestplate for an arm, leggings and boots for a leg.
	 */
	static double armourOn(LivingEntity target, int part) {
		double points = 0.0;
		EquipmentSlot[] slots = switch (part) {
			case HEAD -> new EquipmentSlot[] {EquipmentSlot.HEAD};
			case RIGHT_ARM, LEFT_ARM -> new EquipmentSlot[] {EquipmentSlot.CHEST};
			default -> new EquipmentSlot[] {EquipmentSlot.LEGS, EquipmentSlot.FEET};
		};
		for (EquipmentSlot slot : slots) {
			ItemStack worn = target.getItemBySlot(slot);
			if (worn.isEmpty()) {
				continue;
			}
			double[] sum = {0.0};
			worn.forEachModifier(slot, (attribute, modifier) -> {
				if (attribute.is(Attributes.ARMOR) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
					sum[0] += modifier.amount();
				}
			});
			points += sum[0];
		}
		return points;
	}

	/** (Andy: armour guards against severing) What's left of the chance to sever {@code part} after the armour over it: 1 bare. */
	public static float armourGuard(LivingEntity target, int part) {
		if (part == HEAD && ArmourFace.skipped(target)) {
			return 1.0F;
		}
		return 1.0F - (float) Math.min(ARMOUR_GUARD_MAX, armourOn(target, part) * ARMOUR_GUARD);
	}

	private static void drop(ServerLevel level, LivingEntity target, ItemStack stack) {
		if (target instanceof ServerPlayer player) {
			player.drop(stack, false, Prediction.SERVER_ONLY);
		} else {
			target.spawnAtLocation(level, stack);
		}
	}

	/** Whether {@code target} carries the lost legs' slowness or weak jump (right or not: {@link #legs} reworks it). */
	public static boolean legsSlowed(LivingEntity target) {
		AttributeInstance speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeInstance jump = target.getAttribute(Attributes.JUMP_STRENGTH);
		return speed != null && speed.getModifier(LEG_SPEED_ID) != null || jump != null && jump.getModifier(LEG_JUMP_ID) != null;
	}

	/**
	 * A new life's body ({@code Mortality#endLife}): the old one's lost parts are already wiped with its other marks, so the
	 * stump tags go too and the legs' slowness is taken off (it is a saved modifier, so it outlived the wipe).
	 */
	public static void bodyRenewed(LivingEntity target) {
		for (int part : PARTS) {
			target.removeTag(tag(part));
		}
		Prosthetics.apply(target);
	}

	/** Slowed by the legs it's lost (none: back to normal). */
	public static void legs(LivingEntity target, int mask) {
		// (Andy's Limb by Limb picks) a player hops on one leg and crawls on none by their own handicaps (HandicapMovement,
		// Crutches), and a mob by Kitchen's (core/handicap/MobHandicaps): neither carries this flat slowness any more
		if (target instanceof Player || target instanceof Mob mob && com.jaymospowers.core.handicap.MobHandicaps.update(mob)) {
			mask = 0;
		}
		// (0.18.82) a leg with a prosthetic isn't bare: Prosthetics adds its own, smaller penalty
		mask &= ~Prosthetics.fitted(target);
		int legs = ((mask & RIGHT_LEG) != 0 ? 1 : 0) + ((mask & LEFT_LEG) != 0 ? 1 : 0);
		AttributeInstance speed = target.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeInstance jump = target.getAttribute(Attributes.JUMP_STRENGTH);
		if (legs == 0) {
			if (speed != null) {
				speed.removeModifier(LEG_SPEED_ID);
			}
			if (jump != null) {
				jump.removeModifier(LEG_JUMP_ID);
			}
			return;
		}
		if (speed != null) {
			speed.addOrReplacePermanentModifier(new AttributeModifier(LEG_SPEED_ID, legs == 2 ? LEGS_SPEED : LEG_SPEED,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		if (jump != null) {
			jump.addOrReplacePermanentModifier(new AttributeModifier(LEG_JUMP_ID, legs == 2 ? -1.0 : LEG_JUMP,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		target.setSprinting(false);
	}

	/**
	 * (0.21.50) A fresh stump spurts: several red drops (the body's own blood) thrown out of it at once, away from the body
	 * (up from a neck), more, faster and bigger once the body has fallen (dying, downed or lying) than while it stands, and
	 * fewer and slower as the heartbeat weakens ({@code strength}, 0 to 1). Nothing from a body with no blood. With Kitchen's
	 * tear ({@link TearLink}) each client throws the beat itself instead.
	 */
	static void spurt(ServerLevel level, LivingEntity body, int part, float strength) {
		if (!BladeBlood.bleeds(body) || com.jaymospowers.core.blood.BloodBurn.burning(body)) {
			return;
		}
		boolean fallen = body.isDeadOrDying() || com.jaymospowers.core.wounds.Downed.isDowned(body)
			|| body.getPose() != net.minecraft.world.entity.Pose.STANDING && body.getPose() != net.minecraft.world.entity.Pose.CROUCHING;
		Vec3 at = stump(body, part);
		Vec3 out = at.subtract(body.position()).multiply(1.0, 0.0, 1.0);
		out = part == HEAD || out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : out.normalize().add(0.0, part == RIGHT_LEG || part == LEFT_LEG
			? -0.3 : 0.4, 0.0).normalize();
		double speed = (fallen ? SPURT_SPEED_FALLEN : SPURT_SPEED) * (0.5 + strength);
		int drops = Math.max(1, Math.round((fallen ? SPURT_DROPS_FALLEN : SPURT_DROPS) * strength));
		var spray = com.jaymospowers.core.blood.BloodParticles.Spray.jet(BladeBlood.color(body), fallen ? SPURT_SIZE_FALLEN : SPURT_SIZE, true);
		var random = level.getRandom();
		for (int i = 0; i < drops; i++) {
			double push = speed * (0.7 + random.nextDouble() * 0.6);
			Vec3 v = out.scale(push).add((random.nextDouble() - 0.5) * 2.0 * SPURT_SPREAD, (random.nextDouble() - 0.5) * SPURT_SPREAD,
				(random.nextDouble() - 0.5) * 2.0 * SPURT_SPREAD);
			level.sendParticles(spray, true, false, at.x, at.y, at.z, 0, v.x, v.y, v.z, 1.0);
		}
	}

	/**
	 * Every stump {@code body} has that no prosthetic covers beats with the heartbeat ({@link #VERDANT_BEAT}). Andy
	 * (2026-11-19): a Verdant's stump spurts its green blood until the limb grows back in. Called now and then while any is
	 * open; the beats keep their own time.
	 */
	public static void spurtStumps(ServerLevel level, LivingEntity body) {
		if ((missing(body) & ~Prosthetics.fitted(body) & (HEAD | ARMS | LEGS)) != 0) {
			BEATING.computeIfAbsent(body, b -> new Beats()).verdant = true;
		}
	}

	/** {@code part} just came off live {@code body}: its stump beats from now. */
	private static void startBeating(ServerLevel level, LivingEntity body, int part) {
		for (int i = 0; i < PARTS.length; i++) {
			if (PARTS[i] == part) {
				BEATING.computeIfAbsent(body, b -> new Beats()).since[i] = level.getGameTime();
			}
		}
	}

	/**
	 * One heartbeat for {@code body}: each of its stumps still beating spurts, weaker the longer since it was torn, harder
	 * while it bleeds heavily or the body is cut in half. False once nothing of it beats any more.
	 */
	private static boolean beat(LivingEntity body, Beats beats) {
		if (body.isRemoved() || !body.isAlive() || !(body.level() instanceof ServerLevel level)) {
			return false;
		}
		long now = level.getGameTime();
		int open = missing(body) & ~Prosthetics.fitted(body);
		boolean pouring = beats.pourUntil > now;
		int parts = 0;
		float strength = 0.0F;
		boolean any = pouring;
		for (int i = 0; i < PARTS.length; i++) {
			int part = PARTS[i];
			if ((open & part) == 0) {
				beats.since[i] = 0L;
				continue;
			}
			if (beats.since[i] == 0L) {
				if (pouring) {
					parts |= part;
					strength = Math.max(strength, HEAVY_BEAT);
				} else if (beats.verdant) {
					parts |= part;
					strength = Math.max(strength, VERDANT_BEAT);
					any = true;
				}
				continue;
			}
			if (!stillBleeding(body, part)) {
				// scabbed, seared, bound or crusted over: it stops
				beats.since[i] = 0L;
				continue;
			}
			long age = now - beats.since[i];
			float beat;
			if (age <= SPURT_TICKS) {
				beat = Math.max(LEAST_BEAT, 1.0F - (float) age / SPURT_TICKS);
			} else if (pouring || heavy(body, part)) {
				beat = HEAVY_BEAT;
			} else if (beats.verdant) {
				beat = VERDANT_BEAT;
			} else {
				// its beats are spent: it drips from here (Kitchen's Heartbeat, Bleeding's own drips)
				beats.since[i] = 0L;
				continue;
			}
			parts |= part;
			strength = Math.max(strength, beat);
			any = true;
		}
		beats.verdant = false;
		if (parts != 0 && BladeBlood.bleeds(body) && !com.jaymospowers.core.blood.BloodBurn.burning(body)
			&& !TearLink.beat(body, parts, BladeBlood.color(body), strength)) {
			for (int part : PARTS) {
				if ((parts & part) != 0) {
					spurt(level, body, part, strength);
				}
			}
		}
		return any;
	}

	/**
	 * Whether {@code body}'s stump {@code part} still bleeds, by its {@code Bleeding} (scabbed, seared, bound, crusted: no). A
	 * part Bleeding doesn't keep (the neck, a body it has no plan for) runs its beats out.
	 */
	private static boolean stillBleeding(LivingEntity body, int part) {
		com.jaymospowers.core.wounds.BodyPart lost = com.jaymospowers.core.wounds.Breaks.part(part);
		com.jaymospowers.core.wounds.BodyPlan plan = com.jaymospowers.core.wounds.BodyPlan.of(body);
		if (lost == null || lost.vital() || plan == null || plan.index(lost) < 0 || rubber(body)) {
			return true;
		}
		return (com.jaymospowers.core.wounds.Bleeding.bleeding(body) & 1 << lost.ordinal()) != 0;
	}

	/** Whether {@code body}'s part {@code part} bleeds heavily (a heavy bleed there when it came off, not yet stemmed). */
	private static boolean heavy(LivingEntity body, int part) {
		com.jaymospowers.core.wounds.BodyPart lost = com.jaymospowers.core.wounds.Breaks.part(part);
		return lost != null && com.jaymospowers.core.wounds.Bleeding.heavy(body, lost) > 0;
	}

	/**
	 * Tells each client that {@code part} came off {@code target} (Kitchen's tear, {@link TearLink}): a body with blood throws
	 * bits of flesh and its stump bleeds; a {@code closed} one (seared or frosted shut) only jolts, cries and cracks.
	 */
	private static void torn(LivingEntity target, int part, boolean closed) {
		boolean metal = target.getType().builtInRegistryHolder().is(BladeBlood.METAL_BODIES);
		boolean blood = BladeBlood.bleeds(target);
		int flags = target.isAlive() && !metal ? TearLink.CRY : 0;
		if (!metal) {
			if (!blood) {
				flags |= TearLink.BONE;
			} else if (!closed && !com.jaymospowers.core.blood.BloodBurn.burning(target)) {
				// (gore() played the tearing)
				flags |= TearLink.FLESH | TearLink.SOUNDED;
			} else {
				flags |= TearLink.SOUNDED;
			}
		}
		TearLink.torn(target, part, blood ? BladeBlood.color(target) : 0, flags);
	}

	private static void gore(ServerLevel level, LivingEntity target, int part) {
		Vec3 at = stump(target, part);
		if (!com.jaymospowers.core.blood.BloodBurn.burning(target)) {
			// a burning body's blood boils away before it shows
			var blood = com.jaymospowers.core.blood.BloodParticles.fleck(BladeBlood.color(target), 1.4F);
			level.sendParticles(blood, at.x, at.y, at.z, 30, 0.2, 0.2, 0.2, 0.0);
			level.sendParticles(com.jaymospowers.core.blood.BloodParticles.fleck(BladeBlood.color(target), 2.0F), at.x, at.y, at.z, 24,
				0.15, 0.15, 0.15, 0.25);
		}
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 4, 0.1, 0.1, 0.1, 0.1);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 1.0F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.0F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.HONEY_BLOCK_BREAK, SoundSource.HOSTILE, 0.8F, 0.6F);
	}

	/** Where a part joins the body (in the world). */
	static Vec3 stump(LivingEntity target, int part) {
		double h = target.getBbHeight();
		Vec3 right = Vec3.directionFromRotation(0.0F, target.yBodyRot + 90.0F).scale(-target.getBbWidth() * 0.6);
		return switch (part) {
			case HEAD -> target.position().add(0.0, h * 0.78, 0.0);
			case RIGHT_ARM -> target.position().add(0.0, h * 0.72, 0.0).add(right);
			case LEFT_ARM -> target.position().add(0.0, h * 0.72, 0.0).subtract(right);
			case RIGHT_LEG -> target.position().add(0.0, h * 0.38, 0.0).add(right.scale(0.4));
			// a half split head to toe: the middle of that half
			case RIGHT_SIDE -> target.position().add(0.0, h * 0.55, 0.0).add(right.scale(0.3));
			case LEFT_SIDE -> target.position().add(0.0, h * 0.55, 0.0).subtract(right.scale(0.3));
			// cut from shoulder to hip: the middle of the slant
			case RIGHT_DIAGONAL, LEFT_DIAGONAL -> target.position().add(0.0, h * 0.6, 0.0);
			default -> target.position().add(0.0, h * 0.38, 0.0).subtract(right.scale(0.4));
		};
	}

	// ---- every tick ------------------------------------------------------------------------------------------------------

	private static void track(LivingEntity entity) {
		if (entity instanceof ServerPlayer player && (missing(player) & (RIGHT_ARM | LEFT_ARM)) != 0 && !ONE_ARMED.contains(player)) {
			ONE_ARMED.add(player);
		}
	}

	private static void tick(MinecraftServer server) {
		if (!SPLIT_DEATHS.isEmpty()) {
			for (Map.Entry<LivingEntity, LivingEntity> e : List.copyOf(SPLIT_DEATHS.entrySet())) {
				LivingEntity body = e.getKey();
				SPLIT_DEATHS.remove(body);
				if (body.isRemoved() || !body.isAlive() || !(body.level() instanceof ServerLevel level)) {
					continue;
				}
				if (!Downed.isDowned(body)) {
					// (Downed lets a split body die, or puts a Rubber-folk down to mend)
					kill(level, body, e.getValue());
				} else if (rubber(body)) {
					split(body);
				} else {
					Downed.letDie(level, body, new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE)
						.getOrThrow(DECAPITATION), e.getValue()));
				}
			}
		}
		if (!HALVED.isEmpty()) {
			for (Iterator<Map.Entry<LivingEntity, Object[]>> it = HALVED.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<LivingEntity, Object[]> e = it.next();
				LivingEntity body = e.getKey();
				if (body.isRemoved() || !body.isAlive() || !(body.level() instanceof ServerLevel level)) {
					it.remove();
					continue;
				}
				if (level.getGameTime() >= (Long)e.getValue()[0]) {
					it.remove();
					DamageSource felled = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE)
						.getOrThrow(com.jaymospowers.core.wounds.Bleeding.BLEEDING_DAMAGE), (Entity)e.getValue()[1]);
					com.jaymospowers.core.wounds.Downed.letDie(level, body, felled);
				} else if (level.getGameTime() % 10L == 0L) {
					// (it pours out of them meanwhile: its stumps beat hard till it dies)
					Beats beats = BEATING.computeIfAbsent(body, b -> new Beats());
					beats.pourUntil = Math.max(beats.pourUntil, (Long)e.getValue()[0]);
				}
			}
		}
		if (!STAGGERING.isEmpty()) {
			for (Iterator<Map.Entry<LivingEntity, long[]>> it = STAGGERING.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<LivingEntity, long[]> e = it.next();
				LivingEntity mob = e.getKey();
				if (mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
					it.remove();
					continue;
				}
				if (level.getGameTime() >= e.getValue()[0]) {
					it.remove();
					kill(level, mob, null);
				}
			}
		}
		if (!BEATING.isEmpty() && server.getTickCount() % HEARTBEAT_TICKS == 0) {
			for (Iterator<Map.Entry<LivingEntity, Beats>> it = BEATING.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<LivingEntity, Beats> e = it.next();
				if (!beat(e.getKey(), e.getValue())) {
					it.remove();
				}
			}
		}
		if (!ONE_ARMED.isEmpty()) {
			for (Iterator<ServerPlayer> it = ONE_ARMED.iterator(); it.hasNext(); ) {
				ServerPlayer player = it.next();
				int mask = missing(player);
				if (player.isRemoved() || (mask & (RIGHT_ARM | LEFT_ARM)) == 0) {
					it.remove();
					continue;
				}
				if (!player.isAlive()) {
					continue;
				}
				for (int arm : new int[] {RIGHT_ARM, LEFT_ARM}) {
					// (0.18.82) a wooden or iron arm holds things
					if ((mask & arm) != 0 && (Prosthetics.fitted(player) & arm) == 0 && !player.getItemInHand(hand(player, arm)).isEmpty()) {
						// nothing to hold it with
						emptyHand(player.level(), player, arm);
					}
				}
			}
		}
	}

	/**
	 * A beheaded mob staggering: no thinking, no target, lurching forward and veering about. Called in place of its AI
	 * step; false if it isn't staggering.
	 */
	public static boolean stagger(Mob mob) {
		long[] state = STAGGERING.get(mob);
		if (state == null) {
			// (Andy: headless undead go blind) a zombie or skeleton that fights on has no sight: it goes by what it hears
			return BlindHead.step(mob);
		}
		mob.setTarget(null);
		mob.getNavigation().stop();
		float yaw = Float.intBitsToFloat((int) state[1]) + (mob.getRandom().nextFloat() - 0.5F) * 40.0F;
		state[1] = Float.floatToIntBits(yaw);
		mob.setYRot(yaw);
		mob.setYBodyRot(yaw);
		mob.setYHeadRot(yaw);
		mob.setSpeed((float) mob.getAttributeValue(Attributes.MOVEMENT_SPEED) * 0.6F);
		mob.setZza(mob.getRandom().nextFloat() < 0.8F ? 0.7F : 0.0F);
		mob.setXxa((mob.getRandom().nextFloat() - 0.5F) * 0.6F);
		mob.setJumping(false);
		return true;
	}

	/** A headless archer can't see what it shoots at: its arrows fly wide. */
	private static void blindShot(Projectile projectile) {
		if (projectile.tickCount > 0 || !(projectile.getOwner() instanceof Mob shooter) || !headless(shooter)) {
			return;
		}
		Vec3 v = projectile.getDeltaMovement();
		if (v.lengthSqr() < 1.0E-4) {
			return;
		}
		// (Andy: headless undead go blind) a blind archer's arrow flies at the spot the noise came from, not at the player
		Vec3 toNoise = BlindHead.aim(projectile, v);
		if (toNoise != null) {
			v = toNoise;
		}
		var random = shooter.getRandom();
		float yaw = (random.nextFloat() * 2.0F - 1.0F) * BLIND_SPREAD;
		float pitch = (random.nextFloat() * 2.0F - 1.0F) * BLIND_SPREAD * 0.6F;
		Vec3 turned = v.yRot(yaw * Mth.DEG_TO_RAD).xRot(pitch * Mth.DEG_TO_RAD);
		projectile.setDeltaMovement(turned);
		projectile.syncVelocity = true;
	}
}
