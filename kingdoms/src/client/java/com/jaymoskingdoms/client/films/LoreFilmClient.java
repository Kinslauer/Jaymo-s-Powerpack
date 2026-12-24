package com.jaymoskingdoms.client.films;

import com.geckolib.animatable.GeoEntity;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.films.FilmActor;
import com.jaymoskingdoms.films.LoreFilms;
import com.jaymoskingdoms.films.Moves;
import com.jaymoskingdoms.inhabitants.Draugr;
import com.jaymoskingdoms.nether.Imp;
import com.jaymoskingdoms.nether.Imps;
import com.jaymoskingdoms.inhabitants.Inhabitants;
import com.jaymoskingdoms.client.music.SceneMusic;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.math.Transformation;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import net.minecraft.util.Brightness;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A lore film ({@link LoreFilms}) played on this game alone: a story staged in front of you with actors and a set only
 * your game sees, shot through letterbox bars with the HUD cleared and no words on screen (sounds only). Sneak held for a
 * second skips it.
 * <p>
 * <b>Recorded, then replayed</b> (Andy: "captured from within the engine, then replayed. Not drawn up every time"). A
 * film is staged once, in the game, with the tape running ({@code /kingdomfilm record <film>}): who stood where each
 * tick, every move started, every sound, particle, bolt and flying head goes onto a {@link FilmTape}. That tape ships
 * with the mod and is what everyone sees, the same performance every time, set down on whatever ground they stand on.
 * Only when there is no tape is the film staged afresh. Everything the staging does that can be seen or heard goes
 * through the few calls under "what a film can do", which do it and put it on the tape; the player does the same
 * calls back off it.
 * <p>
 * <b>The actors</b> are {@link FilmActor}s (and, for the Warrior-born, draugr drawn alive): GeckoLib bodies with elbows
 * and knees, moved by the humanoid move library ({@link Moves}). They walk, run, guard, swing, block, kneel and die by
 * its animations; nothing is posed by hand here.
 * <p>
 * <b>The Long Defence</b> (just under two minutes), staged on the ground ahead of where you stand, as a memory, in one
 * take (Andy, 2026-12-23: "Replace it with the one-take version: hero to hero down the line, clearings spread through
 * the wood, then the chase, about two minutes"). Its script is {@link LongDefenceTake}, which tells the whole of it; its
 * ground is {@link LongDefenceSet} (Andy: "The setting should be a fairly wooded forest, with a Keep off in the
 * distance"), laid in real blocks on this screen only; its camera is one path ({@link FilmCamera}), never cut. What
 * Andy asked of the film over time is all still in it: "the battle should be spanning the entire shot, as it was large
 * in scale and legendary"; "several finishers going off and blood, heads and limbs flying"; "Lightning should strike
 * when the sorcerer summons his legion", and the dead come up "in random groups at random intervals not all at once or
 * at all uniform"; Varro's move on his orc, his alone ("so whatever he does will be exclusive to him": he slips inside
 * the axe, wrenches it out of its hand, kicks the knee from under it and sets his ki mark on its brow, and it turns on
 * the dead for him); each of the four's working in their own colour; the fifth, the Quiet One, whose white cloak is
 * alive ("the cloak takes form of his webbing and tendrils, he uses them for mobility and combat alike ... moving as if
 * it also has a mind of its own"), running at the sorcerer "past bolts of mana from the sorcerer"; "and he lunges, but
 * the sorcerer fades away". The dead drop where they stand. Nobody says who he was, and there are no words on screen.
 * <p>
 * <b>The camera</b> (Andy: "consider the 180 degree rule and the rule of thirds") never crosses the battle line: the
 * whole take is from the same side of it ({@code s > 0}), so the defenders are always on the left and going right, the
 * host on the right.
 */
public final class LoreFilmClient {
	/** How long The Long Defence runs (ticks); its beats are {@link LongDefenceTake}'s. */
	static final int LENGTH = LoreFilms.FILM_TICKS;
	/** When Varro's orc reaches him. */
	static final int VARRO = LongDefenceTake.VARRO;
	/** Varro's move, beat by beat: the orc runs in, raises its axe, chops; the disarm, the kick, its knees, his grip, the mark, its bow, it rises. */
	static final int ORC_CHARGE = VARRO - 34, CHOP_UP = VARRO + 12, CHOP = VARRO + 16, DISARM = VARRO + 20, KICK = VARRO + 26, KNEES = VARRO + 29,
		GRIP = VARRO + 33, MARK_SET = VARRO + 42, BOW = VARRO + 56, MARK_RISE = VARRO + 66;
	/**
	 * The imps come through rifts. Andy: "The imps can also open portals like the arsenal uses to travel through, that
	 * should be how they make their entrance to the overworld in the long defence scene". A tear of nether light opens in
	 * the air where each will fly (GATE_OPENS ticks to its full GATE_SIZE across, half as tall again), the imp comes out
	 * of it, and GATE_STAYS ticks after it began the tear draws shut behind it over GATE_SHUTS. The sorcerer's four come
	 * GATE_FIRST ticks after the dead begin to rise, one every GATE_EVERY ticks.
	 */
	static final int GATE_OPENS = 8, GATE_STAYS = 20, GATE_SHUTS = 8, GATE_FIRST = 6, GATE_EVERY = 9, GATE_IDS = 900_000;
	static final float GATE_SIZE = 2.4F;
	static final int RIFT_RIM = 0xF2D8FF;
	static final int VARRO_READY = 44;
	static final int PALE = 0xF4F4FF;
	/** Fading in and out (ticks), and how long sneak is held to skip. */
	static final int FADE = 20, SKIP_HOLD = 20;
	/** How far Thessaly's wall of light rolls out (blocks). */
	static final double WARD_ROLL = 7.0;
	static final double[] VARRO_AT = {67.1, 0.3}, MARKED_AT = {75.5, 1.2};
	/** A Sylvan is drawn smaller than a man (BodySizes: the smallest of the heritages). */
	static final double SYLVAN_SCALE = 0.92;
	/**
	 * What the heroes wear. Andy: "ichorcloth robes on thessaly, steel armor on varro, no helmet, ambrose in the wizard
	 * robes, grimsby with the ranger hood and armor". Thessaly, Varro, Ambrose, Grimsby; head, chest, legs, feet.
	 * Then (2026-11-15), where Fantasy Armor is loaded: "thellassy in lady maria, Varro in the golden horns w/ no helm,
	 * Grimsby in the thief gear, Ambrose the wandering wizard" (drawn by FantasyArmourLayer); the first is worn where the
	 * game has it, else the next.
	 */
	static final EquipmentSlot[] GEAR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	static final String[][] HERO_GEAR = {
		{"fantasy_armor:lady_maria_helmet", "fantasy_armor:lady_maria_chestplate|jaymospowers:ichorcloth_robe",
			"fantasy_armor:lady_maria_leggings|jaymospowers:ichorcloth_leggings", "fantasy_armor:lady_maria_boots|jaymospowers:ichorcloth_boots"},
		{"", "fantasy_armor:golden_horns_chestplate|jaymoskingdoms:steel_plate_chestplate",
			"fantasy_armor:golden_horns_leggings|jaymoskingdoms:steel_plate_leggings", "fantasy_armor:golden_horns_boots|jaymoskingdoms:steel_plate_boots"},
		{"fantasy_armor:wandering_wizard_helmet|wizards:wizard_robe_head", "fantasy_armor:wandering_wizard_chestplate|wizards:wizard_robe_chest",
			"fantasy_armor:wandering_wizard_leggings|wizards:wizard_robe_legs", "fantasy_armor:wandering_wizard_boots|wizards:wizard_robe_feet"},
		{"fantasy_armor:thief_helmet|archers:ranger_armor_head", "fantasy_armor:thief_chestplate|archers:ranger_armor_chest",
			"fantasy_armor:thief_leggings|archers:ranger_armor_legs", "fantasy_armor:thief_boots|archers:ranger_armor_feet"}};
	/**
	 * Andy (2026-11-15), where Fantasy Armor is loaded: "the quiet one should wear that redeemer plate in the film" (it
	 * goes on as the white comes up and "should weave onto his body like the symbiote usually does": FantasyArmourLayer), and "The grue should wear the dark
	 * lord plate, while summoning a few dark covered orc" (the risen that {@link LongDefenceTake} marks COVERED).
	 */
	static final String QUIET_PLATE = "redeemer", GRUE_PLATE = "dark_lord", RISEN_PLATE = "dark_cover";
	static final String[] FANTASY_PIECES = {"_helmet", "_chestplate", "_leggings", "_boots"};
	/**
	 * What the hearthlanders of the line wear. Andy: "they should all have different combinations of leather and iron or
	 * chainmail". What there is for the head, the chest, the legs and the feet; each man has his own pick of them, never a
	 * whole suit of one make (FilmGear draws it on him filthy).
	 */
	static final String[][] SOLDIER_WEAR = {
		{"minecraft:iron_helmet", "minecraft:chainmail_helmet", "minecraft:leather_helmet"},
		{"minecraft:iron_chestplate", "minecraft:chainmail_chestplate", "minecraft:leather_chestplate"},
		{"minecraft:iron_leggings", "minecraft:chainmail_leggings", "minecraft:leather_leggings"},
		{"minecraft:iron_boots", "minecraft:chainmail_boots", "minecraft:leather_boots"}};
	/** Steps down the list of every such pick from one man to the next (shares no factor with how many picks there are). */
	static final int WEAR_STEP = 37, WEAR_FIRST = 11;
	static final int VIOLET = 0xB98CFF, GOLD = 0xFFD35A;
	/** How many fight on each side at the start (one pair each), and how many dead are raised. */
	static final int DEAD = 52;
	/** Orcs are drawn bigger than a man (as BodySizes draws the real ones). */
	static final double ORC_SCALE = 1.12;

	// ---- the set ----
	static final float SET_VIEW_RANGE = 6.0F;

	// ---- the battle ----
	/** How fast fighters walk (blocks a tick), how near a foe they stand, and how far a defender will go to meet one. */
	static final double WALK = 0.14, REACH = 1.7, STAND_OFF = 1.4;
	/** Blows: the shortest gap between one fighter's (ticks) and how much longer it may be. */
	static final int SWING_GAP = 10, SWING_SPREAD = 16;
	/** A finisher starts about once in this many ticks; a pair must have been at it this long; one takes this long. */
	static final int FINISH_TICKS = 24;
	/** A finisher: the head off (on its knees first), the weapon arm off and then cut down, or run through. */
	static final int BEHEAD = 0, SEVER = 1, IMPALE = 2;
	/** How much lower a kneeling actor's head and shoulders are (blocks, times its scale), and how fast actors rise and sink. */
	static final double KNEEL = 0.375, SINK_RATE = 0.12;
	/** The cuts a fighter makes; how often the one cut at gets something up to it, and how long that keeps it from its own next blow. */
	static final String[] SWINGS = {"swing_across", "swing_down", "swing_back"};
	/** How fast a head leaves along the line of the cut that took it (blocks a tick). */
	static final double HEAD_OFF = 0.26;
	static final float BLOCKED = 0.3F;
	static final int BLOCK_TICKS = 12;
	/**
	 * Steel on steel. Andy: "blades clashing and some of the fighters should have shields so the fight looks realistic,
	 * sparks flying from parries and splintering wood from shattering shields". A blow at a shield is caught on it more
	 * often (SHIELDED); CLASHED of the rest are met by the other's own cut, blade on blade. LANDS ticks into the swing the
	 * two meet: sparks off a parry or a clash (PARRY_SPARKS, CLASH_SPARKS, thrown at SPARK_SPEED), chips off a shield, and a
	 * shield that has taken as many blows as it can bear breaks: splinters (SPLINTERS), a couple of slivers of it sent
	 * flying (SLATS: each {long, thick, wide} in blocks; they lie SLAT_LIES ticks and are gone), and its bearer knocked
	 * back for SHATTER_STUN ticks. One orc of the host in ORC_SHIELDS carries one too. Andy, of whole boards thrown from
	 * nearly every shield in the film: "wooden signs seem to be dropping everywhere". So what flies is a splinter of a
	 * stave, as thin as a stick, it doesn't stay on the ground, and of every SHIELD_ONE_IN shields in the line and the
	 * host only one can be broken at all (after SHIELD_LASTS blows, or up to SHIELD_SPREAD - 1 more); the rest hold. The
	 * reserve's, which come late to the fight, break at SHIELD_LASTS.
	 */
	static final float SHIELDED = 0.62F, CLASHED = 0.22F;
	static final int LANDS = 4, PARRY_SPARKS = 9, CLASH_SPARKS = 16, CHIPS = 5, SPLINTERS = 26, SHIELD_LASTS = 3, SHIELD_SPREAD = 3,
		SHIELD_ONE_IN = 3, SHATTER_STUN = 12, SLAT_LIES = 50;
	static final float[][] SLATS = {{0.3F, 0.04F, 0.045F}, {0.2F, 0.035F, 0.04F}};
	static final double SPARK_SPEED = 1.1, MEET_HIGH = 1.25;
	static final int PARRY = 0, CLASH = 1, SHIELD = 2;
	/** Flying heads, limbs and Varro's orc's axe: gravity (blocks a tick, a tick), and how much of its speed one bounce keeps. */
	static final double GRAVITY = 0.045, BOUNCE = 0.35;

	// ---- the dead ----
	/** How far under the ground a hidden actor waits; the dead rise this fast (blocks a tick) or up to this much faster. */
	static final double HIDDEN = 3.2;

	// ---- Varro's orc ----
	/** How fast it runs at him and hunts after, and how far in front of where he stands it pulls up to chop. */
	static final double MARKED_RUN = 0.36, MARKED_HUNT = 0.2, MARKED_STOPS = 2.0;
	/** How long getting up off its knees takes it (the "rise" move, ticks). */
	static final int RISE_TICKS = 16;

	// ---- the imps ----
	/**
	 * The imps. Andy: "add the new imps too when they are ready, their fireballs also catch the trees and surroundings in a
	 * blaze". They are the game's own imps (nether.Imp), on the sorcerer's side: each flies a ring over the field
	 * (IMP_RINGS: {middle f, middle s, how wide, where on it it starts}; IMP_TURN round it a tick, IMP_HIGH up and IMP_STEP
	 * more for each next one). From IMP_FIRST, every IMP_EVERY ticks (each IMP_STAGGER after the last), one hangs in the air,
	 * gathers a fireball over its head for IMP_CHARGE ticks and IMP_RELEASE after that throws it (BALL_SPEED) into the crown
	 * of a tree not yet alight between IMP_NEAR and IMP_FAR of it, which lights every tree within BALL_LIGHTS. IMP_SWOOP
	 * ticks into each round it dives to IMP_LOW over the fighting for IMP_SWOOP_TICKS. When the sorcerer is gone they fly
	 * off (IMP_FLEE a tick, up to IMP_AWAY).
	 */
	static final double[][] IMP_RINGS = {{78.0, -8.0, 6.0, 0.0}, {84.0, 6.5, 5.0, 2.0}, {72.5, -10.0, 5.0, 4.0}, {89.0, -6.0, 5.5, 1.0}};
	static final String[] IMP_SKINS = {"imp", "imp", "zombified_imp", "imp"};
	static final int IMP_FIRST = LongDefenceTake.RISING + 40, IMP_EVERY = 170, IMP_STAGGER = 40, IMP_CHARGE = 60, IMP_RELEASE = 5, IMP_SWOOP = 100, IMP_SWOOP_TICKS = 16;
	static final double IMP_TURN = 0.05, IMP_HIGH = 4.0, IMP_STEP = 0.5, IMP_SPEED = 0.45, IMP_NEAR = 4.0, IMP_FAR = 15.0, IMP_LOW = 1.9,
		IMP_CLIMB = 0.2, BALL_SPEED = 0.7, BALL_HEIGHT = 1.85, IMP_FLEE = 0.6, IMP_AWAY = 14.0;
	// ---- the fifth ----
	/**
	 * Until then. Andy: "The quiet one should stand in the back until his time comes, then he dons the suit with the anti
	 * symbiote. Before then he is just in tattered cloths". From {@link LongDefenceTake#DON} the white comes up out of the
	 * ground over him (motes of it climbing him every tick): his trunk and arms are in it first (QUIET_HALF), and just
	 * before {@link LongDefenceTake#WHIP} all of him is (QUIET_SUIT), with the plate woven over it and the cloak out of
	 * it in its cords. Then his run.
	 */
	static final String QUIET_RAGS = "stranger_rags", QUIET_HALF = "stranger_half", QUIET_SUIT = "stranger";
	static final int WHITE = 0xF2F0E6;
	/** The sorcerer's mana bolts. */
	static final int MANA_BOLT = 0xA050FF, SUMMON_SIGIL = 0x4A1A6A;
	static final String QUIET_BLADE = "jaymospowers:iron_rapier|minecraft:iron_sword";
	/**
	 * Andy: "Whenever quiet flips the cape should return to him, so it all animates as one". Through a flip or a roll
	 * the cloak is whole on his back and every cord in (the tape's CLOAK_GATHERED); then it comes apart again and throws
	 * for the next tree.
	 */
	static final int CLOAK_GATHERED = 2;
	/**
	 * Andy, of the wide shot: "you should still be able to make out varro's shiny armor and grimsby should have an imbued
	 * wind blade glowing visibly with currents so that you can tell them apart from the crowd". Varro's steel is lit as
	 * if by VARRO_SHINE block light whatever the night (Grimsby and his blade by GRIMSBY_SHINE), and the wind runs on
	 * Grimsby's blade all film long (the tape's AURA: the light, and AURA_WIND).
	 */
	static final int VARRO_SHINE = 13, GRIMSBY_SHINE = 9, AURA_WIND = 16;
	/** How far under the ground the sorcerer is put once he's gone. */
	static final double GONE_UNDER = 40.0;

	// ---- the tape ----
	/** An actor goes on the tape again once it has moved this far (blocks) or turned this much (degrees). */
	static final double TAPE_MOVED = 0.004, TAPE_TURNED = 0.25;
	/** Set (to true) on a game that stages the films: every film played there is staged afresh and taped, as {@code /kingdomfilm record} does. */
	static final String RECORD_PROPERTY = "jaymoskingdoms.filmRecord";
	/** For looking a staging over while it's built: -Djaymoskingdoms.filmCam=f,s,up,f,s,up holds the camera there, looking at the second point. */
	static final double @Nullable [] DEV_CAMERA = devCamera();

	private static double @Nullable [] devCamera() {
		String[] parts = System.getProperty("jaymoskingdoms.filmCam", "").split(",");
		if (parts.length != 6) {
			return null;
		}
		double[] out = new double[6];
		for (int i = 0; i < 6; i++) {
			out[i] = Double.parseDouble(parts[i]);
		}
		return out;
	}

	// ---- the screen ----
	/** The dark over the screen as the sorcerer calls. */
	static final float SUMMONING = 0.45F;
	static final float BAR_SHARE = 0.11F;
	/** The vanilla HUD hidden while a film plays. */
	private static final Identifier[] HIDDEN_HUD = {VanillaHudElements.CROSSHAIR, VanillaHudElements.HOTBAR, VanillaHudElements.ARMOR_BAR,
		VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH,
		VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS};

	enum Role {
		SOLDIER, MAGE, STRANGER, SORCERER, DEAD, HOST, MARKED, GUARD, IMP
	}

	/** What a fighter is made of: what flies off it, and how its blood is drawn. */
	enum Flesh {
		MAN(null, Blocks.IRON_BLOCK, Blocks.IRON_BLOCK, false),
		WARRIOR(null, Blocks.IRON_BLOCK, Blocks.POLISHED_DEEPSLATE, false),
		ORC(Items.ZOMBIE_HEAD, Blocks.MOSS_BLOCK, Blocks.MOSS_BLOCK, false),
		DEAD_ORC(Items.ZOMBIE_HEAD, Blocks.MOSS_BLOCK, Blocks.MOSS_BLOCK, true),
		PIGLIN(Items.PIGLIN_HEAD, Blocks.CHERRY_PLANKS, Blocks.CHERRY_PLANKS, true);

		/** Its head as an item, or (helmed) as a block; its arm as a block; old blood, dark. */
		final @Nullable Item head;
		final Block helm, limb;
		final boolean dark;

		Flesh(@Nullable Item head, Block helm, Block limb, boolean dark) {
			this.head = head;
			this.helm = helm;
			this.limb = limb;
			this.dark = dark;
		}
	}

	/** One actor: its entity, where it stands on the stage and where it's headed, how far under the ground, whom it fights. */
	static final class Actor {
		final LivingEntity e;
		/** Its number in the cast (what a tape knows it by). */
		final int index;
		final Role role;
		Flesh flesh = Flesh.MAN;
		double f, s, toF, toS;
		double sink, sinkTo, sinkRate = SINK_RATE, speed = WALK, scale = 1.0;
		/** 0 the defenders, 1 the sorcerer's. */
		int team;
		/** Left to its own script (the battle doesn't move it). */
		boolean scripted;
		/** Varro's orc, once it is his and has its axe back. */
		boolean hunter;
		/** The blows its shield has taken, and how many it can. */
		int shieldHits, shieldLasts = SHIELD_LASTS;
		/** An imp: where on its ring it is, when it began to gather its fireball (-1 not), and the tree that's for. */
		double ring;
		int chargeAt = -1;
		double @Nullable [] aim;
		/** An imp's way in: where its rift opens ({f, s, how high}); it comes through at {@code riseAt}. */
		double @Nullable [] gate;
		@Nullable Actor foe, facing;
		int engagedAt = -1, nextSwing, busyUntil, stunUntil, riseAt = -1, bleedUntil;
		double bleedUp;
		int fallAt = -1;
		boolean down, fled;
		/** Still coming up out of the ground (the dead); set down where it is this tick, not moved there. */
		boolean clawing, snap = true;
		float yaw, restYaw = Float.NaN;
		int gone;
		/** How it falls when it does (a move), or null for whichever way it goes. */
		@Nullable String death;
		/** What the tape last has of it: {f, s, up, the way it faces}. */
		final float[] taped = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};

		Actor(LivingEntity e, int index, Role role, double f, double s, float yaw) {
			this.e = e;
			this.index = index;
			this.role = role;
			this.f = this.toF = f;
			this.s = this.toS = s;
			this.yaw = yaw;
		}

		boolean up() {
			return !this.down && this.fallAt < 0 && this.sink < 0.5 && !this.fled;
		}
	}

	/** A finisher under way: who wins, who loses, how, and since when. */
	record Finish(Actor winner, Actor loser, int kind, int start) {
	}

	/** Two fighters' weapons about to meet: when, whose blow and who meets it, and how (PARRY, CLASH, SHIELD). */
	record Meet(int tick, Actor striker, Actor other, int kind) {
	}

	/** Something sent flying (a head, an arm, an axe): a display moved by hand each tick until it comes to rest. */
	static final class Gib {
		final Display e;
		final int id;
		/** Lies where it first lands (the axe), not bounced. */
		final boolean flat;
		double x, y, z, vx, vy, vz;
		float turn, spin;
		boolean bounced, rest;
		/** The film's tick it is gone at, where it doesn't lie for good (0: it stays). Kept by the staging alone: a tape has it as the thing's going. */
		int until;

		Gib(Display e, int id, boolean flat, Vec3 at, Vec3 speed, float turn, float spin) {
			this.e = e;
			this.id = id;
			this.flat = flat;
			this.x = at.x;
			this.y = at.y;
			this.z = at.z;
			this.vx = speed.x;
			this.vy = speed.y;
			this.vz = speed.z;
			this.turn = turn;
			this.spin = spin;
		}
	}

	/** One of the sorcerer's bolts of mana: where it is, how it moves a tick, how long it has left, and whether it ends in a tree. */
	static final class Mana {
		Vec3 at;
		final Vec3 step;
		int left;
		final boolean tree;

		Mana(Vec3 at, Vec3 step, int left, boolean tree) {
			this.at = at;
			this.step = step;
			this.left = left;
			this.tree = tree;
		}
	}

	/** A film that is its own script, staged afresh each time on the world's own ground and never taped (the teaser's parts). */
	interface Script {
		/** The film's tick {@code t}: everyone where it has them. */
		void tick(int t);

		/** Whatever it did to this game beyond its cast and its blocks is undone (the film is over, or was cut short). */
		void end();

		/** The camera: {x, y, z, yaw, pitch}. */
		double[] view(Minecraft minecraft, float t);

		/** Its fades and whatever else it lays over the picture. */
		void screen(GuiGraphicsExtractor graphics, float t, int width, int height, int bar);

		/** The hour this game's clocks read just now. */
		long hour();

		/** Whether it wants the screen filter {@code id} left on. */
		boolean keeps(Identifier id);

		/** Whether its clock stands at tick {@code t} for now (asked every tick of the game's until it says no: land it is about to show is still on its way). */
		default boolean waits(int t) {
			return false;
		}

		/**
		 * Whether nothing but the film is drawn over its picture: none of the game's readouts or anyone else's (a map,
		 * a quest's tracker, chat, a title), and its fades still drawn with the readouts switched off (F1). A film made
		 * to be recorded says yes.
		 */
		default boolean alone() {
			return false;
		}
	}

	/** A film playing: the stage (where you stood, which way you faced), how far in, its actors and its set. */
	static final class Film {
		final String name;
		final ClientLevel level;
		final Vec3 origin, fwd, right;
		final float yaw;
		final RandomSource rnd = RandomSource.create();
		/** The tape being made of this staging, or the one being played back (then nothing below is staged, only replayed). */
		@Nullable FilmTape rec, play;
		/** A played tape's particles, by their numbers on it. */
		ParticleOptions[] palette = new ParticleOptions[0];
		final List<Actor> actors = new ArrayList<>();
		/** Everyone in the battle: the defenders' line, the host, the dead (once up), Varro's orc (once marked). */
		final List<Actor> fighters = new ArrayList<>();
		/** The host and the dead: everything the mages strike at. */
		final List<Actor> legion = new ArrayList<>();
		final List<Actor> soldiers = new ArrayList<>();
		final Map<Entity, Actor> byEntity = new IdentityHashMap<>();
		/** The set and everything else that isn't an actor: trees, the Keep, lightning, what's sent flying. */
		final List<Entity> props = new ArrayList<>();
		/** The trees ({@link LongDefenceSet#wood}). */
		final List<double[]> trees = new ArrayList<>();
		final List<Finish> finishes = new ArrayList<>();
		final List<Meet> meets = new ArrayList<>();
		final List<Gib> gibs = new ArrayList<>();
		final List<Mana> mana = new ArrayList<>();
		/** The imps, and their fireballs in the air ({@link Mana#tree}: always). */
		final List<Actor> imps = new ArrayList<>();
		final List<Mana> balls = new ArrayList<>();
		/** Every flame by its number, and the light each one that is big enough throws (a block of light, put back when it's out). */
		final Map<Integer, BlockPos> lights = new HashMap<>();
		final Map<Integer, Display.BlockDisplay> flames = new HashMap<>();
		@Nullable Actor grimsby, thessaly, ambrose, varro, stranger, sorcerer, marked;
		@Nullable Gib axe;
		@Nullable CameraType viewBefore;
		int tick, skip, lungeAt = -1, gibIds;
		/** How long it runs (ticks). The Second Defence's closing ({@link Morning}): set at the ford, the keep this far behind the stage's origin. */
		int length = LENGTH;
		boolean second;
		/** Staged on a kingdom's seat: the real seat stands where the Keep does, so the film builds none and lays no hill under it. */
		boolean onSeat;
		double keepBack;
		/** The weather as it was when a film that clears it began. */
		float rain, thunder;
		/** Waiting in the dark for its ground to be drawn ({@link #settled}), and for how many ticks so far. */
		boolean held;
		int settle;
		/** The film's particles so far (low-end mode shows every other one). */
		int thinned;
		/** The Long Defence's own script (a staging of it; null for a tape of it and for the Second Defence). */
		@Nullable LongDefenceTake take;
		/** A film that is its own script (the teaser's parts: {@link TeaserField}, {@link TeaserCity}), on the world's own ground. */
		@Nullable Script script;
		/** The height you stood at (the land is levelled to it), and where the camera last was (what's heard is heard from there). */
		int base;
		@Nullable Vec3 eye;
		/** Set while something is done that every game works out for itself, a staging and a replay alike: it isn't put on the tape. */
		boolean untaped;
		float flash, flashO;
		/** The land the film laid over the world's: what each block it changed was (put back when it ends), and how high each column now stands. */
		final Map<BlockPos, BlockState> land = new java.util.LinkedHashMap<>();
		double @Nullable [] landY;
		int landX, landZ, landWide;

		Film(String name, ClientLevel level, Vec3 origin, float yaw) {
			this.name = name;
			this.level = level;
			this.origin = origin;
			this.yaw = yaw;
			// (square to the world where it can be: exactly so, for a set built of blocks)
			Vec3 ahead = Vec3.directionFromRotation(0.0F, yaw);
			this.fwd = new Vec3(Math.abs(ahead.x - Math.rint(ahead.x)) < 1.0E-4 ? Math.rint(ahead.x) : ahead.x, 0.0,
				Math.abs(ahead.z - Math.rint(ahead.z)) < 1.0E-4 ? Math.rint(ahead.z) : ahead.z);
			this.right = new Vec3(-this.fwd.z, 0.0, this.fwd.x);
			this.rain = level.getRainLevel(1.0F);
			this.thunder = level.getThunderLevel(1.0F);
		}

		/** The stage point {@code f} ahead and {@code s} aside, {@code up} over the ground there. */
		Vec3 at(double f, double s, double up) {
			double x = this.origin.x + this.fwd.x * f + this.right.x * s, z = this.origin.z + this.fwd.z * f + this.right.z * s;
			return new Vec3(x, ground(x, z) + up, z);
		}

		/** {@code p} in the stage's measure: {f, s, up over the ground there}. */
		float[] staged(Vec3 p) {
			double x = p.x - this.origin.x, z = p.z - this.origin.z;
			return new float[] {(float)(x * this.fwd.x + z * this.fwd.z), (float)(x * this.right.x + z * this.right.z), (float)(p.y - ground(p.x, p.z))};
		}

		/** A speed in the stage's measure ({ahead, aside, up}), and back into the world's. */
		float[] stagedWay(Vec3 v) {
			return new float[] {(float)(v.x * this.fwd.x + v.z * this.fwd.z), (float)(v.x * this.right.x + v.z * this.right.z), (float)v.y};
		}

		Vec3 way(double ahead, double aside, double up) {
			return new Vec3(this.fwd.x * ahead + this.right.x * aside, up, this.fwd.z * ahead + this.right.z * aside);
		}

		/** The ground's height at {@code x, z}: the film's own land where it has laid some, else the world's. */
		double ground(double x, double z) {
			int ix = Mth.floor(x) - this.landX, iz = Mth.floor(z) - this.landZ;
			if (this.landY != null && ix >= 0 && iz >= 0 && ix < this.landWide && iz < this.landY.length / this.landWide
				&& !Double.isNaN(this.landY[iz * this.landWide + ix])) {
				return this.landY[iz * this.landWide + ix];
			}
			return this.real(x, z);
		}

		/** How high the film's own land stands at the column {@code x, z} (NaN where it laid none). */
		double laid(int x, int z) {
			int ix = x - this.landX, iz = z - this.landZ;
			return this.landY == null || ix < 0 || iz < 0 || ix >= this.landWide || iz >= this.landY.length / this.landWide ? Double.NaN
				: this.landY[iz * this.landWide + ix];
		}

		/** The world's own ground at {@code x, z}, looked for near the height you stood at (so a cave or a house has a floor). */
		double real(double x, double z) {
			int top = Mth.floor(this.origin.y) + 6;
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(x), top, Mth.floor(z));
			boolean airAbove = false;
			for (int y = top; y > top - 20; y--) {
				pos.setY(y);
				boolean solid = !this.level.getBlockState(pos).getCollisionShape(this.level, pos).isEmpty();
				if (solid && airAbove) {
					return y + 1;
				}
				airAbove = !solid;
			}
			return this.origin.y;
		}

		/** The way an actor faces to look along the stage's {@code (df, ds)} (degrees). */
		float yawOf(double df, double ds) {
			double x = this.fwd.x * df + this.right.x * ds, z = this.fwd.z * df + this.right.z * ds;
			return (float)Math.toDegrees(Math.atan2(-x, z));
		}
	}

	private static @Nullable Film film;
	private static int nextId = -1_700_000;
	private static float bars, barsO;

	private LoreFilmClient() {
	}

	public static void register() {
		ShadowFlameParticle.register();
		// (Kitchen's interact key asks here: while a film has the screen it picks nothing, so nothing near you is outlined)
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:film_has_screen",
			(java.util.function.BooleanSupplier) LoreFilmClient::locked);
		ClientPlayNetworking.registerGlobalReceiver(LoreFilms.Play.TYPE,
			(payload, context) -> context.client().execute(() -> start(context.client(), payload.film(), Boolean.getBoolean(RECORD_PROPERTY), payload.ford(), payload.keep(),
				payload.seat(), payload.site().stream().mapToInt(Integer::intValue).toArray())));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) {
				tick(minecraft);
			}
		});
		for (Identifier id : HIDDEN_HUD) {
			HudElementRegistry.replaceElement(id, old -> (graphics, delta) -> {
				if (film == null) {
					old.extractRenderState(graphics, delta);
				}
			});
		}
		HudElementRegistry.addLast(JaymosKingdoms.id("lore_film"), (HudElement)LoreFilmClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			film = null;
			bars = barsO = 0.0F;
		});
		// for whoever stages the films (creative only): play one here, or stage it afresh with the tape running
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("kingdomfilm")
			.then(ClientCommands.literal("play").then(ClientCommands.argument("film", StringArgumentType.word())
				.executes(c -> command(c.getSource().getClient(), StringArgumentType.getString(c, "film"), false))))
			.then(ClientCommands.literal("record").then(ClientCommands.argument("film", StringArgumentType.word())
				.executes(c -> command(c.getSource().getClient(), StringArgumentType.getString(c, "film"), true))))));
	}

	private static int command(Minecraft minecraft, String name, boolean record) {
		if (minecraft.player == null || !minecraft.player.isCreative() || !LoreFilms.ALL.contains(name)) {
			return 0;
		}
		// (once the chat screen has closed)
		minecraft.execute(() -> start(minecraft, name, record, null, null, false, null));
		return 1;
	}

	/** Whether a film is playing (movement keys don't answer). */
	public static boolean locked() {
		return film != null;
	}

	/**
	 * Whose screen this is just now: the lore film that plays, or null for the world's own. The big smoke of fires is
	 * kept apart by it ({@code disasters.FireSmoke}): a film's sky holds only the smoke of its own fires.
	 */
	public static @Nullable Object screen() {
		return film;
	}

	/** Whether the lore film now playing put the block at {@code pos} on this screen itself (a fire of its own set). */
	public static boolean own(BlockPos pos) {
		Film f = film;
		return f != null && f.land.containsKey(pos);
	}

	/**
	 * Whether smoke that rose from the campfire in the column at {@code x}, {@code z} has no place on this screen just now:
	 * a film plays, and a shot of it has that fire out for its time ({@code TeaserCity.Scene#clearSmoke}).
	 */
	public static boolean quenched(int x, int z) {
		return film != null && TeaserCity.quenched(x, z);
	}

	/**
	 * Whether {@code entity} is put by while a film plays (FilmHidesViewerMixin): you, and everyone and every animal of the
	 * place itself, so that only the film's own cast is seen (Andy's pick: "They are hidden on my screen until it ends...
	 * Nothing happens to them in the world"). What a film puts into the world has a number under zero; nothing of the
	 * server's ever has. Armour stands are furniture, and stay. What the hidden loose or throw goes with them (a guard's
	 * arrow at a hidden foe would cross the shot from nobody's bow), and so does whatever else names a maker
	 * ({@link net.minecraft.world.entity.TraceableEntity}): a spell's cloud (a town wizard's thunderstorm hung dark over
	 * the market in a take, lightning and all), a lingering potion's, an evoker's fangs, lit powder. What merely lies
	 * dropped names one too, and stays where it lies. So does the world's own lightning go: a film's sky is its own (its
	 * own bolts carry numbers under zero).
	 */
	public static boolean hides(Entity entity) {
		return film != null && entity.getId() >= 0 && (entity instanceof LivingEntity && !(entity instanceof net.minecraft.world.entity.decoration.ArmorStand)
			|| entity instanceof net.minecraft.world.entity.projectile.Projectile || entity instanceof LightningBolt
			|| entity instanceof net.minecraft.world.entity.TraceableEntity && !(entity instanceof net.minecraft.world.entity.item.ItemEntity));
	}

	/** The hour a film is set at (ticks into the day: night, the moon well up), and a day's length. */
	static final long NIGHT = 15500L, DAY = 24000L, DAWN = 23350L;
	/**
	 * The film's night under its moon (Andy, of the one take: "brighter", strong moonlight that the firelight then takes
	 * over from): how bright (the lightmap's sky factor: 1 is day, about a quarter a plain night), the moon's colour (a
	 * plain night's is a deep blue), and the least light anything has, under the trees too. The moon is kept well short
	 * of day so that a fire still lights the ground round it, and fire and torch light are warmer than the game's own
	 * (FIRELIGHT). A shader pack lights its own night and takes none of this.
	 */
	public static final float MOONLIGHT = 1.0F;
	public static final org.joml.Vector3fc MOON = new Vector3f(0.52F, 0.63F, 0.88F), MOON_FILL = new Vector3f(0.15F, 0.18F, 0.26F),
		FIRELIGHT = new Vector3f(1.0F, 0.6F, 0.26F);
	/**
	 * The air of that night, as the drawn film has it: a moonlit haze the far wood and the sky's rim fade into (it starts
	 * HAZE_FROM blocks off and is whole at HAZE_TO; the sky is in it from HAZE_SKY), and where the wood burns the game's
	 * own fire smoke ({@code FireSmoke#haze}) turns it to firelit smoke you see SMOKE_TO through. Without this the smoke
	 * would be as black as any night's and would close the wood in. It is the game's own fog, so a shader pack that
	 * draws its own air shows none of it.
	 */
	public static final float HAZE_FROM = 5.0F, HAZE_TO = 132.0F, HAZE_SKY = 80.0F, SMOKE_TO = 76.0F;
	public static final float[] HAZE = {0.28F, 0.35F, 0.50F}, SMOKE = {0.42F, 0.29F, 0.24F};

	/** The film's night air on this frame's fog ({@code burning}: how thick the fire smoke is at the camera, 0 to 1). */
	public static void haze(net.minecraft.client.renderer.fog.FogData fog, float burning) {
		if (!night()) {
			return;
		}
		float b = Mth.clamp(burning, 0.0F, 1.0F);
		fog.color.set(Mth.lerp(b, HAZE[0], SMOKE[0]), Mth.lerp(b, HAZE[1], SMOKE[1]), Mth.lerp(b, HAZE[2], SMOKE[2]), fog.color.w());
		fog.environmentalStart = HAZE_FROM;
		fog.environmentalEnd = Mth.lerp(b, HAZE_TO, SMOKE_TO);
		fog.skyEnd = Math.min(fog.skyEnd, HAZE_SKY);
		fog.cloudEnd = Math.min(fog.cloudEnd, HAZE_TO);
	}

	/** The hour this game's clocks read while a film plays, on the day {@code time} is in (FilmNightMixin). */
	public static long nightTime(long time) {
		Film f = film;
		return time - Math.floorMod(time, DAY) + (f != null && f.script != null ? f.script.hour() : f != null && f.second ? DAWN : NIGHT);
	}

	/** Whether the film playing wants the screen filter {@code id} left on (FilmNoFiltersMixin puts every other by). */
	public static boolean keepsFilter(Identifier id) {
		Film f = film;
		return f != null && f.script != null && f.script.keeps(id);
	}

	/** How many times slower this game's clock runs while a film plays, for filming one on a slow machine (a JVM flag; 1 without it). */
	private static final float SLOW = slowFlag();

	private static float slowFlag() {
		try {
			return Mth.clamp(Float.parseFloat(System.getProperty("jaymoskingdoms.filmSlow", "1")), 1.0F, 40.0F);
		} catch (NumberFormatException e) {
			return 1.0F;
		}
	}

	/** (FilmSlowClockMixin) */
	public static float slowed() {
		return film != null ? SLOW : 1.0F;
	}

	/** The next number for something a film puts into the world itself (none of the server's are ever under zero). */
	static int propId() {
		return nextId--;
	}

	/** Whether a film set at night is playing (its night is lit its own way, DarkNights). */
	public static boolean night() {
		Film f = film;
		return f != null && !f.second && f.script == null;
	}

	/**
	 * The fog. Andy: "a low rolling fog from the sorcerers side, volumetric like the smoke ability and ambient like there is
	 * on some areas of the map". It comes over the field from behind the sorcerer: its front is at FOG_FROM when the film
	 * opens and FOG_TO by the time he is gone, and behind the front, FOG_HALF either side of the road, FOG_PUFFS puffs a tick roll
	 * along the ground toward the Keep (FOG_DRIFT a tick), none higher than FOG_HIGH. It is this game's own (not on the
	 * tape: the same fog rolls over a staging and a replay).
	 */
	static final double FOG_FROM = 94.0, FOG_TO = 60.0, FOG_HALF = 30.0, FOG_HIGH = 0.4, FOG_DRIFT = 0.03, FOG_DEEP = 34.0;
	/** Banks begun a tick, how long one lasts (ticks), how big it is across (blocks, and as much again at random), its grey and how solid. */
	static final int FOG_PUFFS = 5, FOG_LIFE = 160;
	static final float FOG_SIZE = 1.0F, FOG_GREY = 0.62F, FOG_ALPHA = 0.3F;

	private static void fog(Film f) {
		if (f.second || f.tick > LongDefenceTake.T_HIT + FADE) {
			// (his fog: it stops coming once he's gone)
			return;
		}
		double front = Mth.lerp(Math.min(1.0, f.tick / (double)LongDefenceTake.T_HIT), FOG_FROM, FOG_TO);
		var rnd = f.level.getRandom();
		for (int i = 0; i < FOG_PUFFS; i++) {
			// (thickest at the front, thinning back toward where it comes from)
			double back = rnd.nextDouble();
			Vec3 p = f.at(front + back * back * FOG_DEEP, (rnd.nextDouble() * 2.0 - 1.0) * FOG_HALF, 0.25 + rnd.nextDouble() * FOG_HIGH);
			Vec3 drift = f.fwd.scale(-FOG_DRIFT * (0.5 + rnd.nextDouble()));
			com.jaymoskingdoms.client.disasters.StormsClient.fog(f.level, p.x, p.y, p.z, drift.x, drift.z, FOG_SIZE * (1.0F + rnd.nextFloat()),
				FOG_LIFE + rnd.nextInt(FOG_LIFE / 2), FOG_GREY + rnd.nextFloat() * 0.1F, FOG_ALPHA);
		}
	}

	// ---- the land ---------------------------------------------------------------------------------------------------------

	/**
	 * The land. Andy: "there should also be more hills in the landscape, to make it look like a real area of the world".
	 * Over the stage the film lays its own ground ({@link LongDefenceSet}: the Keep's hill, the road, the stream and its
	 * ford, the wood and its low hills) on top of the world's, on this screen only, and takes it away again when it ends.
	 * Everyone and everything on the stage stands on it.
	 */
	static final double LAND_BACK = LongDefenceSet.BACK, LAND_FRONT = LongDefenceSet.FRONT, LAND_HALF = LongDefenceSet.HALF;
	private static final int LAND_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
	/** What {@link #level} gives for a column it left as it lies. */
	static final int LEFT = Integer.MIN_VALUE;

	/** On a kingdom's seat: how much of the hills is laid at {@code (fw, s)}: none within SEAT_BARE of the seat, all of it SEAT_EASE beyond that. */
	static final double SEAT_BARE = 38.0, SEAT_EASE = 26.0;

	static double seatClear(double fw, double s) {
		return Mth.clamp((Math.sqrt((fw - LongDefenceSet.KEEP) * (fw - LongDefenceSet.KEEP) + s * s) - SEAT_BARE) / SEAT_EASE, 0.0, 1.0);
	}

	/**
	 * Lays the film's ground: each column of the stage is levelled ({@link #level}), raised into its hill and topped with
	 * what lies there, the stream dug and filled (stones under the water where it is forded, so a man stands shin deep),
	 * and then the wood, the road's torches and the Keep are built on it. {@link #unlay} takes it all away.
	 */
	static void lay(Film f) {
		double[][] corners = {{LAND_BACK, -LAND_HALF}, {LAND_BACK, LAND_HALF}, {LAND_FRONT, -LAND_HALF}, {LAND_FRONT, LAND_HALF}};
		int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
		for (double[] corner : corners) {
			int x = Mth.floor(f.origin.x + f.fwd.x * corner[0] + f.right.x * corner[1]), z = Mth.floor(f.origin.z + f.fwd.z * corner[0] + f.right.z * corner[1]);
			x0 = Math.min(x0, x);
			x1 = Math.max(x1, x);
			z0 = Math.min(z0, z);
			z1 = Math.max(z1, z);
		}
		int wide = x1 - x0 + 1, deep = z1 - z0 + 1;
		double[] heights = new double[wide * deep];
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockState earth = Blocks.DIRT.defaultBlockState(), water = Blocks.WATER.defaultBlockState();
		int base = Mth.floor(f.real(f.origin.x, f.origin.z));
		f.base = base;
		for (int z = z0; z <= z1; z++) {
			for (int x = x0; x <= x1; x++) {
				int i = (z - z0) * wide + (x - x0);
				heights[i] = Double.NaN;
				double dx = x + 0.5 - f.origin.x, dz = z + 0.5 - f.origin.z, fw = dx * f.fwd.x + dz * f.fwd.z, s = dx * f.right.x + dz * f.right.z;
				if (fw < LAND_BACK || fw > LAND_FRONT || Math.abs(s) > LAND_HALF || !f.level.hasChunkAt(pos.set(x, 0, z))) {
					continue;
				}
				double own = f.onSeat ? seatClear(fw, s) : 1.0, by = own * levelled(fw, s);
				boolean wet = own >= 1.0 && LongDefenceSet.wet(fw, s);
				int up = wet ? 0 : (int)Math.round(LongDefenceSet.lie(fw, s) * own), ground = level(f, x, z, base, by, up > 0);
				if (ground == LEFT) {
					continue;
				}
				if (wet && ground == base) {
					boolean forded = Math.abs(s - LongDefenceSet.road(fw)) < LongDefenceSet.FORD_HALF;
					put(f, pos.set(x, base - 2, z), LongDefenceSet.bed(fw, s));
					put(f, pos.set(x, base - 1, z), forded ? LongDefenceSet.ford(fw, s) : water);
					heights[i] = forded ? base - LongDefenceSet.WADE : base - 1.0;
					continue;
				}
				for (int y = ground; y < ground + up - 1; y++) {
					put(f, pos.set(x, y, z), earth);
				}
				int top = ground + up;
				// (who stands on the Keep's wall stands on its walk)
				heights[i] = !f.onSeat && LongDefenceSet.walk(fw, s) ? base + LongDefenceSet.RISE + LongDefenceSet.WALL : top;
				BlockState had = f.level.getBlockState(pos.set(x, top - 1, z));
				if (by < 1.0 && up == 0 && !had.is(Blocks.GRASS_BLOCK) && !had.is(Blocks.DIRT)) {
					// (the stage's edge, where the world's own ground isn't soil: left bare as it is)
					continue;
				}
				BlockState turf = LongDefenceSet.top(fw, s);
				put(f, pos, turf);
				if (f.level.getBlockState(pos.set(x, top, z)).isAir()) {
					switch (LongDefenceSet.grows(fw, s, turf)) {
						case 1 -> put(f, pos, Blocks.SHORT_GRASS.defaultBlockState());
						case 2 -> put(f, pos, Blocks.FERN.defaultBlockState());
						case 3 -> LongDefenceSet.tallGrass(f, pos);
						default -> {
						}
					}
				}
			}
		}
		f.landY = heights;
		f.landX = x0;
		f.landZ = z0;
		f.landWide = wide;
		LongDefenceSet.wood(f);
		LongDefenceSet.posts(f);
		if (!f.onSeat) {
			LongDefenceSet.keep(f, base);
		}
	}

	/**
	 * The level field. Andy, of the film played out in the wilds: "the cutscene broke near the end, and alot of the quiet
	 * one's shot wasnt there" (the fight had gone down into a pond and behind a hillside, and the camera after it). The
	 * film was shot on a flat field, so it makes one of the land it is played on, on this screen only: over the stage the
	 * world's own ground is cut down or filled up to the height you stand at, its ponds filled and its trees cleared, easing
	 * back to the land as it lies over the last LEVEL_EDGE blocks of the stage (and toward a kingdom's seat, which is left
	 * standing). Only wild ground is touched: a column with somebody's building on it is left alone. A drop deeper than
	 * LEVEL_DEEP below you is bridged, not filled.
	 */
	static final double LEVEL_EDGE = 22.0;
	static final int LEVEL_DEEP = 24, LEVEL_SOIL = 3;

	/** How much of the levelling is done at the stage's {@code (fw, s)}: all of it inside, none at the stage's edge. */
	static double levelled(double fw, double s) {
		return smooth((float)(Math.min(Math.min(fw - LAND_BACK, LAND_FRONT - fw), LAND_HALF - Math.abs(s)) / LEVEL_EDGE));
	}

	/** Whether {@code state} is somebody's work (a house's boards, steps, walls and windows), not the land's. */
	private static boolean built(BlockState state) {
		return state.is(BlockTags.PLANKS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS) || state.is(BlockTags.WALLS) || state.is(BlockTags.FENCES)
			|| state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.WOOL) || state.is(BlockTags.STONE_BRICKS) || state.is(BlockTags.BEDS)
			|| state.is(BlockTags.IMPERMEABLE) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.BRICKS);
	}

	/**
	 * Levels the column at {@code x, z} toward {@code base} by {@code by} (0: left as it lies; 1: brought right to it) and
	 * gives the height its ground is at then ({@link #LEFT}: it was left alone). {@code raised}: a hill is about to be laid on it, so it wants no turf of its own.
	 */
	private static int level(Film f, int x, int z, int base, double by, boolean raised) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, 0, z);
		// (in a stacked world, the top of the band the film is in, not an Aether island over it: MapBand)
		int top = com.jaymoskingdoms.client.MapBand.ground(f.level, com.jaymoskingdoms.client.MapBand.at(f.level, base), Heightmap.Types.WORLD_SURFACE, x, z),
			low = base - LEVEL_DEEP, ground = low;
		boolean wild = true;
		for (int y = top - 1; y >= low; y--) {
			BlockState state = f.level.getBlockState(pos.setY(y));
			if (built(state)) {
				wild = false;
				break;
			}
			if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.getCollisionShape(f.level, pos).isEmpty()) {
				// (air, water, plants and trees: not ground)
				continue;
			}
			ground = y + 1;
			break;
		}
		if (by <= 0.0 || !wild) {
			// (somebody's building, or beyond the film's field: as it is)
			return LEFT;
		}
		int to = (int)Math.round(Mth.lerp(by, ground, base));
		for (int y = top - 1; y >= to; y--) {
			BlockState state = f.level.getBlockState(pos.setY(y));
			if (!state.isAir() && state.getFluidState().isEmpty()) {
				// (water over the field's height is left lying: it only ever is at the field's edges)
				put(f, pos, Blocks.AIR.defaultBlockState());
			}
		}
		for (int y = to == ground ? to : Math.min(ground, to - LEVEL_SOIL); y < to; y++) {
			put(f, pos.setY(y), !raised && y == to - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState());
		}
		return to;
	}

	static void put(Film f, BlockPos pos, BlockState state) {
		f.land.putIfAbsent(pos.immutable(), f.level.getBlockState(pos));
		f.level.setBlock(pos, state, LAND_FLAGS);
	}

	/** Puts the world's own ground back. */
	private static void unlay(Film f) {
		List<Map.Entry<BlockPos, BlockState>> was = new ArrayList<>(f.land.entrySet());
		for (int i = was.size() - 1; i >= 0; i--) {
			f.level.setBlock(was.get(i).getKey(), was.get(i).getValue(), LAND_FLAGS);
		}
		f.land.clear();
		f.landY = null;
	}

	// ---- staging ------------------------------------------------------------------------------------------------------------

	/**
	 * Plays {@code name} where you stand: off its tape (this game's own recording, else the one shipped), or staged
	 * afresh when there's none or {@code record} asks for a new tape to be made of it.
	 */
	private static void start(Minecraft minecraft, String name, boolean record, @Nullable BlockPos ford, @Nullable BlockPos keep, boolean seat, int @Nullable [] site) {
		if (!LoreFilms.ALL.contains(name) || minecraft.level == null || minecraft.player == null) {
			return;
		}
		stop(minecraft);
		if (LoreFilms.SECOND_DEFENCE.equals(name)) {
			startMorning(minecraft, name, record, ford, keep);
			return;
		}
		if (LoreFilms.TEASER.equals(name)) {
			// (staged afresh each time, on the ground you stand on: it has no tape)
			lowEnd = null;
			Film f = new Film(name, minecraft.level, minecraft.player.position(), minecraft.player.getYRot());
			f.length = LoreFilms.TEASER_TICKS;
			f.viewBefore = minecraft.options.getCameraType();
			film = f;
			TeaserField field = new TeaserField(f);
			f.script = field;
			field.stage();
			return;
		}
		if (LoreFilms.TEASER_CITY.equals(name)) {
			if (site == null || site.length < com.jaymoskingdoms.FilmCity.SIZE) {
				return;
			}
			lowEnd = null;
			Film f = new Film(name, minecraft.level, minecraft.player.position(), 0.0F);
			f.length = LoreFilms.TEASER_CITY_TICKS;
			f.viewBefore = minecraft.options.getCameraType();
			film = f;
			TeaserCity city = new TeaserCity(f, site);
			f.script = city;
			city.stage();
			return;
		}
		// (staged on a kingdom's seat: the stage's origin is on the land outside it, facing away, the seat standing where the Keep does)
		boolean onSeat = seat && ford != null && keep != null && (ford.getX() != keep.getX() || ford.getZ() != keep.getZ());
		Vec3 origin = onSeat ? Vec3.atBottomCenterOf(ford) : minecraft.player.position();
		float yaw = onSeat ? (float)(Math.atan2(-(ford.getX() - keep.getX()), ford.getZ() - keep.getZ()) * 180.0 / Math.PI) : minecraft.player.getYRot();
		if (!onSeat) {
			// (its set is built of blocks: square to the world, and on whole blocks)
			yaw = Math.round(yaw / 90.0F) * 90.0F;
			origin = new Vec3(Math.floor(origin.x), origin.y, Math.floor(origin.z));
		}
		// (low-end mode can have been switched since the last film)
		lowEnd = null;
		Film f = new Film(name, minecraft.level, origin, yaw);
		f.onSeat = onSeat;
		f.viewBefore = minecraft.options.getCameraType();
		film = f;
		lay(f);
		FilmTape tape = record ? null : FilmTape.find(name);
		if (tape != null && load(f, tape)) {
			return;
		}
		if (tape != null) {
			// (a tape that asked for something this game hasn't got: clear away what it had set up)
			stop(minecraft);
			f = new Film(name, minecraft.level, origin, yaw);
			f.onSeat = onSeat;
			f.viewBefore = minecraft.options.getCameraType();
			film = f;
			lay(f);
		}
		if (record) {
			f.rec = new FilmTape();
		}
		f.take = new LongDefenceTake(f);
		f.take.stage();
	}

	/**
	 * The Second Defence's closing, set where it was fought: the stage's origin is the ford, and it faces away from the
	 * keep, over the water, at the ground the legion rose from. Nothing is laid over the world. (Staged from a command with
	 * no ford to go by: where you stand, the keep taken to be behind you.)
	 */
	private static void startMorning(Minecraft minecraft, String name, boolean record, @Nullable BlockPos ford, @Nullable BlockPos keep) {
		Vec3 origin = ford == null ? minecraft.player.position() : Vec3.atBottomCenterOf(ford);
		float yaw = minecraft.player.getYRot();
		double back = Morning.NO_KEEP;
		if (ford != null && keep != null && (ford.getX() != keep.getX() || ford.getZ() != keep.getZ())) {
			double dx = ford.getX() - keep.getX(), dz = ford.getZ() - keep.getZ();
			yaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
			back = Math.sqrt(dx * dx + dz * dz);
		}
		Film f = new Film(name, minecraft.level, origin, yaw);
		f.second = true;
		f.length = LoreFilms.SECOND_TICKS;
		f.keepBack = back;
		f.rain = minecraft.level.getRainLevel(1.0F);
		f.thunder = minecraft.level.getThunderLevel(1.0F);
		f.viewBefore = minecraft.options.getCameraType();
		film = f;
		FilmTape tape = record ? null : FilmTape.find(name);
		if (tape != null && load(f, tape)) {
			return;
		}
		if (tape != null) {
			stop(minecraft);
			Film again = new Film(name, minecraft.level, origin, yaw);
			again.second = true;
			again.length = f.length;
			again.keepBack = back;
			again.rain = f.rain;
			again.thunder = f.thunder;
			again.viewBefore = f.viewBefore;
			film = f = again;
		}
		if (record) {
			f.rec = new FilmTape();
		}
		Morning.stage(f);
	}

	/**
	 * The morning after the Second Defence (the story thread's ask: "the same wood and ford, dawn, the keep's light
	 * burning, the dead going back into the ground, a slow look across the water"; no words). DEAD of the old legion still
	 * stand on the far bank (FAR_NEAR to FAR_FAR past the ford, FAR_HALF either side), turned to the keep. From FIRST on,
	 * one every EVERY ticks or so bows and goes down into the ground (SINK a tick) with its soul let go. Three shots: from
	 * among them back over the water (until WATER), a slow look across the water (until KEEP), then the keep and its light.
	 */
	static final class Morning {
		static final int DEAD = 16, FIRST = 24, EVERY = 9, EVERY_SPREAD = 7, WATER = 120, KEEP = 220, BELL = 232;
		/** Where the first shot's camera goes ({f, s}), and how far the dead are kept from it. */
		static final double[] LENS = {25.5, 5.0, 4.0};
		static final double FAR_NEAR = 8.0, FAR_FAR = 25.0, FAR_HALF = 13.0, APART = 2.2, SINK = 0.04, UNDER = 3.0, NO_KEEP = 30.0, LIGHT_UP = 5.0;
		/** The defenders on the near bank: at most this many, from this near the ford, this far back from the water, this far apart. */
		static final int HELD_MOST = 6;
		static final double HELD_NEAR = 96.0, HELD_BACK = 4.0, HELD_APART = 2.0;

		private Morning() {
		}

		static void stage(Film f) {
			List<double[]> stood = new ArrayList<>();
			for (int tries = 0; stood.size() < DEAD && tries < 400; tries++) {
				double df = FAR_NEAR + f.rnd.nextDouble() * (FAR_FAR - FAR_NEAR), ds = (f.rnd.nextDouble() * 2.0 - 1.0) * FAR_HALF;
				// (not where the first shot's camera stands)
				boolean room = distance(df, ds, LENS[0], LENS[1]) > LENS[2];
				for (double[] other : stood) {
					room &= distance(df, ds, other[0], other[1]) > APART;
				}
				if (!room) {
					continue;
				}
				stood.add(new double[] {df, ds});
				Actor a = dead(f, stood.size() - 1, df, ds, 180.0F + (float)spread(f, 25.0));
				if (a == null) {
					continue;
				}
				// (standing, not under the ground waiting)
				a.sink = a.sinkTo = 0.0;
				a.clawing = false;
				a.sinkRate = SINK;
				a.riseAt = FIRST + (stood.size() - 1) * EVERY + f.rnd.nextInt(EVERY_SPREAD);
				gait(f, a, Moves.IDLE, Moves.SHAMBLE);
				place(f, a);
			}
			defenders(f);
			sound(f, SoundEvents.BELL_RESONATE, 0.7F, 0.5F);
		}

		/**
		 * The ones who held it, standing on the near bank as the dead go down: you, and every other player near the ford
		 * (up to {@link #HELD_MOST}), each in their own skin with what they hold, in a loose line between the water and the keep.
		 */
		static void defenders(Film f) {
			Minecraft minecraft = Minecraft.getInstance();
			List<net.minecraft.client.player.AbstractClientPlayer> held = new ArrayList<>();
			if (minecraft.player != null) {
				held.add(minecraft.player);
			}
			if (minecraft.level != null) {
				for (net.minecraft.client.player.AbstractClientPlayer p : minecraft.level.players()) {
					if (held.size() < HELD_MOST && p != minecraft.player && !p.isSpectator() && p.position().distanceTo(f.origin) < HELD_NEAR) {
						held.add(p);
					}
				}
			}
			for (int i = 0; i < held.size(); i++) {
				net.minecraft.client.player.AbstractClientPlayer p = held.get(i);
				double side = (i - (held.size() - 1) / 2.0) * HELD_APART + spread(f, 0.4);
				double fwd = -HELD_BACK - f.rnd.nextDouble() * 1.5;
				boolean slim = p.getSkin().model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
				Actor a = cast(f, new FilmTape.Cast(0, FilmGear.PLAYER + p.getUUID(), slim ? FilmActor.SLIM : FilmActor.WIDE, 0, false,
					Role.SOLDIER.ordinal(), Flesh.MAN.ordinal(), false, id(p.getMainHandItem().getItem()), id(p.getOffhandItem().getItem()),
					new float[] {(float)fwd, (float)side, 0.0F, (float)spread(f, 10.0), 1.0F}));
				if (a != null) {
					gait(f, a, Moves.GUARD, Moves.RUN);
					place(f, a);
				}
			}
		}
	}

	/** One tick of the morning after: each of the dead, at its turn, bows and goes down. */
	private static void morning(Film f, int t) {
		BlockParticleOption earth = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState());
		for (Actor a : f.actors) {
			if (t == a.riseAt) {
				act(f, a, "kneel_bow");
				a.sinkTo = Morning.UNDER;
				sound(f, SoundEvents.SOUL_ESCAPE.value(), 0.6F + f.rnd.nextFloat() * 0.3F, 0.35F);
				sound(f, SoundEvents.ROOTED_DIRT_BREAK, 0.6F, 0.3F);
			}
			if (a.sink != a.sinkTo) {
				a.sink = Math.min(a.sinkTo, a.sink + a.sinkRate);
				Vec3 feet = f.at(a.f, a.s, 0.0);
				if (t % 2 == 0) {
					particle(f, earth, feet.add(spread(f, 0.4), 0.1, spread(f, 0.4)), 0.0, 0.05, 0.0);
				}
				if (t % 5 == 0) {
					particle(f, ParticleTypes.SOUL, feet.add(spread(f, 0.3), 0.4 + f.rnd.nextDouble() * 0.8, spread(f, 0.3)), 0.0, 0.04, 0.0);
				}
				if (a.sink >= a.sinkTo) {
					hide(f, a);
				}
			}
			place(f, a);
			record(f, a, false);
		}
		if (t == Morning.BELL) {
			sound(f, SoundEvents.BELL_BLOCK, 0.6F, 0.4F);
		}
	}

	/** Sets up a tape's set and cast; false if it can't be. */
	private static boolean load(Film f, FilmTape tape) {
		f.play = tape;
		for (FilmTape.Box box : tape.set) {
			float[] at = box.at();
			box(f, block(box.block()), at[0], at[1], at[2], at[3], at[4], at[5], at[6], at[7], box.lit());
		}
		for (FilmTape.Cast c : tape.cast) {
			if (spawn(f, c) == null) {
				return false;
			}
		}
		f.palette = new ParticleOptions[tape.particles.size()];
		for (int i = 0; i < f.palette.length; i++) {
			f.palette[i] = particle(tape.particles.get(i));
		}
		f.varro = named(f, tape, "varro");
		f.thessaly = named(f, tape, "thessaly");
		f.grimsby = named(f, tape, "grimsby");
		f.ambrose = named(f, tape, "ambrose");
		f.stranger = named(f, tape, "stranger");
		f.sorcerer = named(f, tape, "sorcerer");
		f.marked = named(f, tape, "marked");
		return true;
	}

	private static @Nullable Actor named(Film f, FilmTape tape, String name) {
		Integer index = tape.named.get(name);
		return index == null || index < 0 || index >= f.actors.size() ? null : f.actors.get(index);
	}

	static void name(Film f, String name, @Nullable Actor a) {
		if (a != null && f.rec != null) {
			f.rec.named.put(name, a.index);
		}
	}

	/** One of the line: a hearthlander in plate, a sword or an axe, some with shields. */
	static @Nullable Actor soldier(Film f, int i, double fwd, double side, float turn) {
		Actor a = cast(f, new FilmTape.Cast(0, "soldier_" + i % 3, FilmActor.WIDE, 0, false, Role.SOLDIER.ordinal(), Flesh.MAN.ordinal(), false,
			id(i % 3 == 1 ? Items.IRON_AXE : Items.IRON_SWORD), id(i % 2 == 0 ? Items.SHIELD : null), new float[] {(float)fwd, (float)side, 0.0F, turn, 1.0F}));
		if (a != null) {
			// real armour and a helmet on every one of them (Andy: "like the draugr the human soldiers should have real armor and helmets on"),
			// no two of them in the same
			int[] wear = wear(i);
			for (int j = 0; j < GEAR_SLOTS.length; j++) {
				hold(f, a, GEAR_SLOTS[j], SOLDIER_WEAR[j][wear[j]]);
			}
			f.soldiers.add(a);
			f.fighters.add(a);
		}
		return a;
	}

	/** Which of SOLDIER_WEAR's the {@code i}th man has on his head, chest, legs and feet: mixed, and his own. */
	static int[] wear(int i) {
		List<int[]> picks = new ArrayList<>();
		for (int head = 0; head < SOLDIER_WEAR[0].length; head++) {
			for (int chest = 0; chest < SOLDIER_WEAR[1].length; chest++) {
				for (int legs = 0; legs < SOLDIER_WEAR[2].length; legs++) {
					for (int feet = 0; feet < SOLDIER_WEAR[3].length; feet++) {
						if (chest != legs || legs != feet) {
							picks.add(new int[] {head, chest, legs, feet});
						}
					}
				}
			}
		}
		return picks.get((WEAR_FIRST + i * WEAR_STEP) % picks.size());
	}

	static @Nullable Actor mage(Film f, String skin, int body, double[] at, @Nullable Item main, @Nullable Item off) {
		Actor a = cast(f, new FilmTape.Cast(0, skin, body, 0, false, Role.MAGE.ordinal(), Flesh.MAN.ordinal(), false, id(main), id(off),
			new float[] {(float)at[0], (float)at[1], 0.0F, 0.0F, 1.0F}));
		if (a != null) {
			a.restYaw = f.yaw;
		}
		return a;
	}

	/** An orc (or a dead one): in its skin, bigger than a man, with one of the two orc heads (tusks, brow, ears). */
	static @Nullable Actor orc(Film f, String skin, int n, Role role, Flesh flesh, @Nullable Item main, double fwd, double side, double up,
		float turn) {
		return cast(f, new FilmTape.Cast(0, skin, FilmActor.WIDE, 1 + n % 2, false, role.ordinal(), flesh.ordinal(), false, id(main), "",
			new float[] {(float)fwd, (float)side, (float)up, turn, (float)ORC_SCALE}));
	}

	/** A Warrior-born of the host: a draugr's helm, mail and fur, worn by the living man in better days (Andy). */
	static @Nullable Actor warriorBorn(Film f, int i, double fwd, double side, float turn) {
		return cast(f, new FilmTape.Cast(1, "", 0, 0, false, Role.HOST.ordinal(), Flesh.WARRIOR.ordinal(), i % 3 == 0, "", "",
			new float[] {(float)fwd, (float)side, 0.0F, turn, 1.0F}));
	}

	/** One of the dead the sorcerer raises, waiting under the ground: dead orcs and zombified piglins, half and half. */
	static @Nullable Actor dead(Film f, int i, double fwd, double side, float turn) {
		if (i % 2 == 0) {
			return orc(f, "dead_orc_" + (i / 2) % 3, i / 2, Role.DEAD, Flesh.DEAD_ORC, i % 6 == 0 ? Items.STONE_AXE : null, fwd, side, -HIDDEN, turn);
		}
		return cast(f, new FilmTape.Cast(0, "", FilmActor.PIGLIN, 0, false, Role.DEAD.ordinal(), Flesh.PIGLIN.ordinal(), false,
			id(i % 3 == 0 ? Items.IRON_SWORD : Items.GOLDEN_SWORD), "", new float[] {(float)fwd, (float)side, (float)-HIDDEN, turn, 1.0F}));
	}

	/** Casts {@code c} in the staging (and onto the tape being made of it). */
	static @Nullable Actor cast(Film f, FilmTape.Cast c) {
		Actor a = spawn(f, c);
		if (a != null && f.rec != null) {
			f.rec.cast.add(c);
		}
		return a;
	}

	/** One of the cast, made and set on the stage as {@code c} has it (a staging and a tape alike). */
	private static @Nullable Actor spawn(Film f, FilmTape.Cast c) {
		Role role = Role.values()[Mth.clamp(c.role(), 0, Role.values().length - 1)];
		LivingEntity e;
		if (c.kind() == 2) {
			Imp imp = (c.skin().startsWith("zombified") ? Imps.ZOMBIFIED_IMP : Imps.IMP).create(f.level, EntitySpawnReason.LOAD);
			if (imp == null) {
				return null;
			}
			e = imp;
		} else if (c.kind() == 1) {
			Draugr draugr = Inhabitants.DRAUGR.create(f.level, EntitySpawnReason.LOAD);
			if (draugr == null) {
				return null;
			}
			draugr.stageLiving(c.axe());
			draugr.stageGait(Moves.GUARD, Moves.RUN);
			e = draugr;
		} else {
			FilmActor actor = FilmActor.TYPE.create(f.level, EntitySpawnReason.LOAD);
			if (actor == null) {
				return null;
			}
			actor.skin = c.skin();
			actor.body = c.body();
			actor.orc = c.orc();
			actor.cloak = c.cloak();
			actor.still = switch (role) {
				case SOLDIER, HOST, MARKED, GUARD -> Moves.GUARD;
				case DEAD -> Moves.CLAW_UP;
				default -> Moves.IDLE;
			};
			actor.moving = switch (role) {
				case DEAD -> Moves.SHAMBLE;
				case STRANGER, MARKED, GUARD -> Moves.SPRINT;
				default -> Moves.RUN;
			};
			actor.setItemSlot(EquipmentSlot.MAINHAND, stack(c.main()));
			actor.setItemSlot(EquipmentSlot.OFFHAND, stack(c.off()));
			e = actor;
		}
		float[] at = c.at();
		var scale = e.getAttribute(Attributes.SCALE);
		if (scale != null && at[4] != 1.0F) {
			scale.setBaseValue(at[4]);
		}
		Actor a = new Actor(e, f.actors.size(), role, at[0], at[1], f.yaw + at[3]);
		a.flesh = Flesh.values()[Mth.clamp(c.flesh(), 0, Flesh.values().length - 1)];
		a.scale = at[4];
		a.sink = a.sinkTo = -at[2];
		a.clawing = role == Role.DEAD;
		e.setId(nextId--);
		place(f, a);
		f.level.addEntity(e);
		f.actors.add(a);
		f.byEntity.put(e, a);
		return a;
	}

	/** Sets {@code a}'s entity where the actor is and facing as it faces (moved there over the tick, or set down there at once). */
	static void place(Film f, Actor a) {
		Vec3 at = f.at(a.f, a.s, -a.sink);
		LivingEntity e = a.e;
		if (a.snap) {
			e.snapTo(at.x, at.y, at.z, a.yaw, 0.0F);
			e.yBodyRotO = e.yHeadRotO = a.yaw;
			a.snap = false;
		} else {
			e.setPos(at.x, at.y, at.z);
		}
		e.setYRot(a.yaw);
		e.setYHeadRot(a.yaw);
		e.setYBodyRot(a.yaw);
		e.setRemainingFireTicks(0);
	}

	static String id(@Nullable Item item) {
		return item == null ? "" : BuiltInRegistries.ITEM.getKey(item).toString();
	}

	/** {@code item} in hand: an item's id, or several with {@code |} between (the first this game has), or nothing. */
	private static ItemStack stack(String item) {
		for (String one : item.split("\\|")) {
			Identifier id = one.isEmpty() ? null : Identifier.tryParse(one);
			Item found = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
			if (found != null) {
				// (a stone or wooden tool is Jaymo's Powers' Tinkers one, as in the world)
				return com.jaymoskingdoms.Crude.stack(found);
			}
		}
		return ItemStack.EMPTY;
	}

	private static Block block(String block) {
		Identifier id = Identifier.tryParse(block);
		return id == null ? Blocks.STONE : BuiltInRegistries.BLOCK.getOptional(id).orElse(Blocks.STONE);
	}

	private static void stop(Minecraft minecraft) {
		Film f = film;
		if (f == null) {
			return;
		}
		film = null;
		if (f.script != null) {
			f.script.end();
		}
		if (minecraft.level == f.level) {
			f.level.setRainLevel(f.rain);
			f.level.setThunderLevel(f.thunder);
			for (Actor a : f.actors) {
				f.level.removeEntity(a.e.getId(), Entity.RemovalReason.DISCARDED);
			}
			for (Entity prop : f.props) {
				f.level.removeEntity(prop.getId(), Entity.RemovalReason.DISCARDED);
			}
			unlay(f);
		}
		if (f.viewBefore != null) {
			minecraft.options.setCameraType(f.viewBefore);
		}
	}

	// ---- what a film can do (each done here, and put on the tape when one is being made) ------------------------------------------

	private static final float[] NONE = {};

	private static void tape(Film f, byte type, int a, int b, float[] v, String s) {
		if (f.rec != null && !f.untaped) {
			f.rec.frame(f.tick).events.add(new FilmTape.Event(type, a, b, v, s));
		}
	}

	/** {@code a} starts {@code move} (one of the library's one-off or held moves). */
	static void act(Film f, Actor a, String move) {
		tape(f, FilmTape.ACT, a.index, 0, NONE, move);
		if (a.e instanceof GeoEntity geo) {
			geo.triggerAnim("action", move);
		}
	}

	/** {@code a} lets go of whatever move it holds, back to how it stands or goes. */
	static void rest(Film f, Actor a) {
		tape(f, FilmTape.REST, a.index, 0, NONE, "");
		if (a.e instanceof GeoEntity geo) {
			geo.stopTriggeredAnim("action", null);
		}
	}

	/** The loops {@code a} stands and moves in from now on. */
	static void gait(Film f, Actor a, String still, String moving) {
		tape(f, FilmTape.GAIT, a.index, 0, NONE, still + " " + moving);
		if (a.e instanceof FilmActor actor) {
			actor.still = still;
			actor.moving = moving;
		} else if (a.e instanceof Draugr draugr) {
			draugr.stageGait(still, moving);
		}
	}

	/**
	 * {@code a} in Fantasy Armor's {@code set}, the pieces from {@code from} (0 the helm) up to {@code to} (4: through the
	 * boots), where that mod is loaded; elsewhere they keep what they had (the tape holds both, so a tape recorded in
	 * either kind of game plays right in the other).
	 */
	static void fantasy(Film f, Actor a, String set, int from, int to) {
		for (int j = from; j < to; j++) {
			ItemStack had = a.e.getItemBySlot(GEAR_SLOTS[j]);
			String kept = had.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(had.getItem()).toString();
			hold(f, a, GEAR_SLOTS[j], FantasyArmourLayer.MOD + ":" + set + FANTASY_PIECES[j] + "|" + kept);
		}
	}

	/** {@code item} (an id; none for an empty hand) in {@code a}'s hand. */
	static void hold(Film f, Actor a, EquipmentSlot slot, String item) {
		tape(f, FilmTape.ITEM, a.index, slot.ordinal(), NONE, item);
		a.e.setItemSlot(slot, stack(item));
	}

	/** A head or an arm gone: not drawn from here on. */
	static void maim(Film f, Actor a, int what) {
		tape(f, FilmTape.MAIM, a.index, what, NONE, "");
		a.gone |= what;
		if (a.e instanceof FilmActor actor) {
			actor.gone |= what;
		} else if (a.e instanceof Draugr draugr) {
			draugr.stageMaim(what == FilmActor.NO_HEAD ? Draugr.MAIM_HEAD : Draugr.MAIM_ARM);
		}
	}

	/** {@code a} flinches red. */
	static void hurt(Film f, Actor a) {
		tape(f, FilmTape.HURT, a.index, 0, NONE, "");
		a.e.hurtTime = a.e.hurtDuration = 10;
	}

	static void hide(Film f, Actor a) {
		tape(f, FilmTape.HIDE, a.index, 0, NONE, "");
		a.e.setInvisible(true);
	}

	/** {@code a}, hidden until now, is seen. */
	static void show(Film f, Actor a) {
		tape(f, FilmTape.HIDE, a.index, 1, NONE, "");
		a.e.setInvisible(false);
	}

	/** Tether {@code which} of {@code a}'s cloak thrown at {@code to} (null: let go). */
	static void tether(Film f, Actor a, int which, @Nullable Vec3 to) {
		tape(f, FilmTape.TETHER, a.index, which, to == null ? NONE : f.staged(to), "");
		if (a.e instanceof FilmActor actor) {
			actor.tether(which, to);
		}
	}

	static void sound(Film f, SoundEvent sound, float pitch, float volume) {
		if (f.rec != null) {
			Identifier id = BuiltInRegistries.SOUND_EVENT.getKey(sound);
			if (id != null) {
				tape(f, FilmTape.SOUND, 0, 0, new float[] {pitch, volume}, id.toString());
			}
		}
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
	}

	/** How far off the camera still hears what is made on the stage (blocks): it fades to nothing over that. */
	static final double HEARD = 30.0;

	/**
	 * {@code sound} made at {@code at}: as loud as the camera is near it. The one take's camera goes the length of the
	 * field, so a fight is heard as it passes and not from the far end of the wood.
	 */
	static void sound(Film f, Vec3 at, SoundEvent sound, float pitch, float volume) {
		if (f.rec != null && !f.untaped) {
			Identifier id = BuiltInRegistries.SOUND_EVENT.getKey(sound);
			if (id != null) {
				float[] p = f.staged(at);
				tape(f, FilmTape.SOUND, 0, 0, new float[] {pitch, volume, p[0], p[1], p[2]}, id.toString());
			}
		}
		float near = f.eye == null ? 1.0F : (float)Mth.clamp(1.0 - f.eye.distanceTo(at) / HEARD, 0.0, 1.0);
		if (near > 0.03F) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume * near * near));
		}
	}

	static void particle(Film f, ParticleOptions type, Vec3 p, double vx, double vy, double vz) {
		if (f.rec != null && !f.untaped) {
			float[] at = f.staged(p), way = f.stagedWay(new Vec3(vx, vy, vz));
			tape(f, FilmTape.PARTICLE, f.rec.particle(name(type)), 0, new float[] {at[0], at[1], at[2], way[0], way[1], way[2]}, "");
		}
		// (low-end mode shows every other particle of the film's; what isn't taped keeps to its own, lower, most a tick)
		if (!f.untaped && lowEnd() && (f.thinned++ & 1) == 1) {
			return;
		}
		f.level.addParticle(type, true, true, p.x, p.y, p.z, vx, vy, vz);
	}

	/** Powers' magic shapes by number (MagicFx.BEAM and the rest). */
	static final int FX_BEAM = 0, FX_BLAST = 1, FX_RING = 2, FX_ORB = 3, FX_SIGIL = 4, FX_WAVE = 5, FX_STROKE = 6;
	/** Powers' {@code MagicFxClient.shape}, looked up once (null: Jaymo's Powers isn't here). */
	private static java.lang.invoke.@Nullable MethodHandle fxShape;
	private static boolean lookedForShape;

	/**
	 * One of the magic system's shapes (docs/MagicFx.md), taped: {@code d} is a beam's or stroke's reach, the way a ring or
	 * a sigil faces (zero: flat on the ground), or how far a wave rolls. Nothing is drawn without Jaymo's Powers.
	 */
	static void shape(Film f, int kind, Vec3 at, Vec3 d, float size, int color, int ticks) {
		if (f.rec != null) {
			float[] p = f.staged(at), way = f.stagedWay(d);
			tape(f, FilmTape.SHAPE, kind, color, new float[] {p[0], p[1], p[2], way[0], way[1], way[2], size, ticks}, "");
		}
		if (!lookedForShape) {
			lookedForShape = true;
			if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					fxShape = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.fx.MagicFxClient"), "shape",
						java.lang.invoke.MethodType.methodType(void.class, int.class, Vec3.class, Vec3.class, float.class, int.class, int.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' magic shapes for the films", e);
				}
			}
		}
		if (fxShape != null) {
			try {
				fxShape.invoke(kind, at, d, size, color, ticks);
			} catch (Throwable e) {
				// (nothing drawn)
			}
		}
	}

	/** A spell's mark standing in the air at {@code at}, facing {@code way}. */
	static void sigil(Film f, Vec3 at, Vec3 way, float size, int color, int ticks) {
		shape(f, FX_SIGIL, at, way, size, color, ticks);
	}

	/** A particle as a tape names it: its id, or a block's, or dust's colour and size, or one of the magic system's ("fx kind colour size"). */
	static String name(ParticleOptions type) {
		if (type instanceof Record r && type.getClass().getSimpleName().equals("Wisp")) {
			try {
				Class<?> c = r.getClass();
				return "fx " + c.getMethod("kind").invoke(r) + " " + c.getMethod("color").invoke(r) + " " + c.getMethod("size").invoke(r);
			} catch (ReflectiveOperationException e) {
				// (falls through to its id)
			}
		}
		if (type instanceof BlockParticleOption block) {
			return "block " + BuiltInRegistries.BLOCK.getKey(block.getState().getBlock());
		}
		if (type instanceof DustParticleOptions dust) {
			Vector3f colour = dust.getColor();
			return "dust " + (ARGB.colorFromFloat(1.0F, colour.x, colour.y, colour.z) & 0xFFFFFF) + " " + dust.getScale();
		}
		return String.valueOf(BuiltInRegistries.PARTICLE_TYPE.getKey(type.getType()));
	}

	/** And back (smoke for one this game doesn't know). */
	static ParticleOptions particle(String name) {
		String[] parts = name.split(" ");
		try {
			if (parts.length == 2 && parts[0].equals("block")) {
				return new BlockParticleOption(ParticleTypes.BLOCK, block(parts[1]).defaultBlockState());
			}
			if (parts.length == 3 && parts[0].equals("dust")) {
				return new DustParticleOptions(Integer.parseInt(parts[1]), Float.parseFloat(parts[2]));
			}
			if (parts.length == 4 && parts[0].equals("fx")) {
				int color = Integer.parseInt(parts[2]);
				float size = Float.parseFloat(parts[3]);
				return switch (Integer.parseInt(parts[1])) {
					case 1 -> Fx.miasma(color, size);
					case 2 -> Fx.spark(color, size);
					case 3 -> Fx.rune(color, size);
					default -> Fx.mote(color, size);
				};
			}
			Identifier id = Identifier.tryParse(name);
			if (id != null && BuiltInRegistries.PARTICLE_TYPE.getOptional(id).orElse(null) instanceof ParticleOptions simple) {
				return simple;
			}
		} catch (NumberFormatException e) {
			// (falls through)
		}
		return ParticleTypes.SMOKE;
	}

	/** The screen lit, this much. */
	static void flash(Film f, float much) {
		tape(f, FilmTape.FLASH, 0, 0, new float[] {much}, "");
		f.flash = Math.max(f.flash, much);
	}

	/** {@code a}'s cloak comes apart into its ribbons ({@code loose}), or winds back over it and sets whole. */
	static void cloak(Film f, Actor a, boolean loose) {
		tape(f, FilmTape.CLOAK, a.index, loose ? 1 : 0, NONE, "");
		if (a.e instanceof FilmActor actor) {
			actor.cloak(loose);
		}
	}

	/** {@code a}'s cloak is whole on its back at once and every cord of it in, to go with a move that turns the whole body over. */
	static void gather(Film f, Actor a) {
		tape(f, FilmTape.CLOAK, a.index, CLOAK_GATHERED, NONE, "");
		if (a.e instanceof FilmActor actor) {
			actor.gather();
		}
	}

	/** {@code a} is lit as if by {@code shine} block light at the least (bright steel), and its blade has the wind on it or not. */
	static void aura(Film f, Actor a, int shine, boolean wind) {
		tape(f, FilmTape.AURA, a.index, shine | (wind ? AURA_WIND : 0), NONE, "");
		if (a.e instanceof FilmActor actor) {
			actor.shine = shine;
			actor.wind = wind;
		}
	}

	/** {@code a} is in another skin, with or without the cloak. */
	static void dress(Film f, Actor a, String skin, boolean cloak) {
		tape(f, FilmTape.DRESS, a.index, cloak ? 1 : 0, NONE, skin);
		if (a.e instanceof FilmActor actor) {
			actor.skin = skin;
			actor.cloak = cloak;
		}
	}

	static void charge(Film f, Actor a, int charge) {
		tape(f, FilmTape.CHARGE, a.index, charge, NONE, "");
		if (a.e instanceof Imp imp) {
			imp.stageCharge(charge);
		}
	}

	/** Flame {@code id} takes at the stage point {@code at}, turned {@code turn}: nothing to see until it's given a size. */
	static void flame(Film f, int id, float[] at, float turn) {
		flame(f, id, at, turn, false);
	}

	/** ...or, for {@code rift}, a pane of nether-portal light in its place (an imp's way in), sized the same way. */
	static void flame(Film f, int id, float[] at, float turn, boolean rift) {
		tape(f, FilmTape.IGNITE, id, rift ? 1 : 0, new float[] {at[0], at[1], at[2], turn}, "");
		Display.BlockDisplay e = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, f.level);
		e.setBlockState((rift ? Blocks.NETHER_PORTAL : Blocks.FIRE).defaultBlockState());
		e.setViewRange(SET_VIEW_RANGE);
		e.setBrightnessOverride(new Brightness(15, 15));
		e.setTransformation(new Transformation(new Vector3f(), null, new Vector3f(0.0F), null));
		Vec3 p = f.at(at[0], at[1], at[2]);
		e.setId(nextId--);
		e.snapTo(p.x, p.y, p.z, f.yaw + turn, 0.0F);
		f.level.addEntity(e);
		f.props.add(e);
		f.flames.put(id, e);
	}

	/** Flame {@code id} grows or shrinks to {@code size} across. */
	static void flameSize(Film f, int id, float size) {
		tape(f, FilmTape.FLAME, id, 0, new float[] {size}, "");
		Display.BlockDisplay e = f.flames.get(id);
		if (e != null) {
			e.setTransformationInterpolationDuration(3);
			e.setTransformationInterpolationDelay(0);
			e.setTransformation(new Transformation(new Vector3f(-size / 2.0F, 0.0F, -size / 2.0F), null, new Vector3f(size, size * 1.25F, size), null));
			if (size >= LIT_FROM && !f.lights.containsKey(id) && !e.getBlockState().is(Blocks.NETHER_PORTAL) && !lowEnd()) {
				BlockPos.MutableBlockPos pos = e.blockPosition().mutable();
				for (int up = 0; up < 3 && !f.level.getBlockState(pos).isAir(); up++) {
					pos.move(0, 1, 0);
				}
				if (f.level.getBlockState(pos).isAir()) {
					put(f, pos, Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, size >= 2.0F ? 15 : 12));
					f.lights.put(id, pos.immutable());
				}
			}
		}
	}

	/**
	 * A flame this big or bigger lights the ground and whoever stands by it (Andy, of the one take: "brighter", the
	 * firelight taking over from the moon): a block of light where it burns, gone when it's out. Not in low-end mode.
	 */
	static final float LIT_FROM = 0.7F;
	private static @Nullable Boolean lowEnd;

	/** Whether Jaymo's Powers' low-end mode is on (it isn't here: then it's off). */
	static boolean lowEnd() {
		if (lowEnd == null) {
			lowEnd = false;
			try {
				lowEnd = (Boolean)Class.forName("com.jaymospowers.client.LowEndMode").getMethod("on").invoke(null);
			} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
				// (no Powers here)
			}
		}
		return lowEnd;
	}

	/** Flame {@code id} is out. */
	static void quench(Film f, int id) {
		tape(f, FilmTape.QUENCH, id, 0, NONE, "");
		Display.BlockDisplay e = f.flames.remove(id);
		BlockPos light = f.lights.remove(id);
		if (light != null && f.level.getBlockState(light).is(Blocks.LIGHT)) {
			f.level.setBlock(light, Blocks.AIR.defaultBlockState(), LAND_FLAGS);
		}
		if (e != null) {
			f.level.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED);
		}
	}

	/** A bolt of lightning at {@code (fwd, side)}: seen and heard on this game alone, and the screen lit by it. */
	static void lightning(Film f, double fwd, double side) {
		tape(f, FilmTape.BOLT, 0, 0, new float[] {(float)fwd, (float)side}, "");
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(f.level, EntitySpawnReason.LOAD);
		if (bolt == null) {
			return;
		}
		bolt.setVisualOnly(true);
		Vec3 at = f.at(fwd, side, 0.0);
		bolt.setId(nextId--);
		bolt.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		f.level.addEntity(bolt);
		f.props.add(bolt);
		f.flash = Math.max(f.flash, 0.55F);
	}

	/**
	 * Sends something flying from {@code at} at {@code speed}, turning over as it goes: an item ({@code what} its id, drawn
	 * {@code w} times its size) or a box of a block ({@code w} by {@code h} by {@code d}). {@code flat}: it lies where it lands.
	 */
	static Gib fling(Film f, boolean item, String what, float w, float h, float d, Vec3 at, Vec3 speed, float spin, boolean flat) {
		float[] from = f.staged(at), way = f.stagedWay(speed);
		return fling(f, f.gibIds++, item, what, w, h, d, from, way, spin, f.rnd.nextFloat() * 360.0F, flat);
	}

	static Gib fling(Film f, int id, boolean item, String what, float w, float h, float d, float[] from, float[] way, float spin, float turn,
		boolean flat) {
		tape(f, FilmTape.GIB, id, (item ? 1 : 0) | (flat ? 2 : 0), new float[] {from[0], from[1], from[2], way[0], way[1], way[2], spin, turn, w, h, d}, what);
		Display e;
		if (item) {
			Display.ItemDisplay display = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, f.level);
			display.setItemStack(stack(what));
			display.setItemTransform(ItemDisplayContext.NONE);
			display.setTransformation(new Transformation(new Vector3f(), null, new Vector3f(w), null));
			e = display;
		} else {
			Display.BlockDisplay display = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, f.level);
			display.setBlockState(block(what).defaultBlockState());
			display.setTransformation(new Transformation(new Vector3f(-w / 2.0F, -h / 2.0F, -d / 2.0F), null, new Vector3f(w, h, d), null));
			e = display;
		}
		Vec3 at = f.at(from[0], from[1], from[2]);
		e.setId(nextId--);
		e.snapTo(at.x, at.y, at.z, turn, 0.0F);
		f.level.addEntity(e);
		f.props.add(e);
		Gib gib = new Gib(e, id, flat, at, f.way(way[0], way[1], way[2]), turn, spin);
		f.gibs.add(gib);
		return gib;
	}

	/** Something sent flying is picked up again: gone. */
	static void ungib(Film f, int id) {
		tape(f, FilmTape.UNGIB, id, 0, NONE, "");
		for (Iterator<Gib> it = f.gibs.iterator(); it.hasNext(); ) {
			Gib gib = it.next();
			if (gib.id == id) {
				f.level.removeEntity(gib.e.getId(), Entity.RemovalReason.DISCARDED);
				it.remove();
			}
		}
	}

	// ---- the tape ------------------------------------------------------------------------------------------------------------

	/** Puts where {@code a} is on the tape, if it has moved or turned since the tape last had it. */
	private static void record(Film f, Actor a, boolean snapped) {
		FilmTape tape = f.rec;
		if (tape == null) {
			return;
		}
		float up = (float)-a.sink, turn = Mth.wrapDegrees(a.yaw - f.yaw);
		float[] had = a.taped;
		if (!snapped && Math.abs(a.f - had[0]) <= TAPE_MOVED && Math.abs(a.s - had[1]) <= TAPE_MOVED && Math.abs(up - had[2]) <= TAPE_MOVED
			&& Math.abs(Mth.wrapDegrees(turn - had[3])) <= TAPE_TURNED) {
			return;
		}
		if (snapped) {
			tape(f, FilmTape.PLACE, a.index, 0, NONE, "");
		}
		had[0] = (float)a.f;
		had[1] = (float)a.s;
		had[2] = up;
		had[3] = turn;
		tape.frame(f.tick).moves.add(new float[] {a.index, had[0], had[1], up, turn});
	}

	/** One tick off the tape: what happened in it, then where everyone is. */
	private static void replay(Film f, FilmTape tape, int t) {
		if (t < tape.frames.size()) {
			FilmTape.Frame frame = tape.frames.get(t);
			boolean[] skip = new boolean[frame.events.size()];
			oldSparks(f, frame.events, skip);
			for (int i = 0; i < frame.events.size(); i++) {
				if (!skip[i]) {
					happen(f, frame.events.get(i));
				}
			}
			for (float[] m : frame.moves) {
				int index = (int)m[0];
				if (index >= 0 && index < f.actors.size()) {
					Actor a = f.actors.get(index);
					a.f = m[1];
					a.s = m[2];
					a.sink = -m[3];
					a.yaw = f.yaw + m[4];
				}
			}
		}
		for (Actor a : f.actors) {
			place(f, a);
		}
	}

	private static void happen(Film f, FilmTape.Event e) {
		Actor a = e.a() >= 0 && e.a() < f.actors.size() ? f.actors.get(e.a()) : null;
		float[] v = e.v();
		switch (e.type()) {
			case FilmTape.ACT -> {
				if (a != null) {
					act(f, a, e.s());
				}
			}
			case FilmTape.REST -> {
				if (a != null) {
					rest(f, a);
				}
			}
			case FilmTape.GAIT -> {
				String[] loops = e.s().split(" ");
				if (a != null && loops.length == 2) {
					gait(f, a, loops[0], loops[1]);
				}
			}
			case FilmTape.ITEM -> {
				if (a != null && e.b() >= 0 && e.b() < EquipmentSlot.values().length) {
					hold(f, a, EquipmentSlot.values()[e.b()], e.s());
				}
			}
			case FilmTape.MAIM -> {
				if (a != null) {
					maim(f, a, e.b());
				}
			}
			case FilmTape.HURT -> {
				if (a != null) {
					hurt(f, a);
				}
			}
			case FilmTape.HIDE -> {
				if (a != null && e.b() == 1) {
					show(f, a);
				} else if (a != null) {
					hide(f, a);
				}
			}
			case FilmTape.PLACE -> {
				if (a != null) {
					a.snap = true;
				}
			}
			case FilmTape.TETHER -> {
				if (a != null && e.b() >= 0 && e.b() < FilmActor.TETHERS) {
					tether(f, a, e.b(), v.length >= 3 ? f.at(v[0], v[1], v[2]) : null);
				}
			}
			case FilmTape.SOUND -> {
				Identifier id = Identifier.tryParse(e.s());
				SoundEvent sound = id == null ? null : BuiltInRegistries.SOUND_EVENT.getOptional(id).orElse(null);
				if (sound != null && v.length >= 5) {
					sound(f, f.at(v[2], v[3], v[4]), sound, v[0], v[1]);
				} else if (sound != null && v.length >= 2) {
					sound(f, sound, v[0], v[1]);
				}
			}
			case FilmTape.PARTICLE -> {
				if (e.a() >= 0 && e.a() < f.palette.length && v.length >= 6) {
					Vec3 way = f.way(v[3], v[4], v[5]);
					particle(f, f.palette[e.a()], f.at(v[0], v[1], v[2]), way.x, way.y, way.z);
				}
			}
			case FilmTape.SHAPE -> {
				if (v.length >= 8) {
					shape(f, e.a(), f.at(v[0], v[1], v[2]), f.way(v[3], v[4], v[5]), v[6], e.b(), Math.round(v[7]));
				}
			}
			case FilmTape.CLASH -> {
				if (v.length >= 3 && !shower(f, f.at(v[0], v[1], v[2]), e.a(), e.b() / 10.0F)) {
					particle(f, ParticleTypes.CRIT, f.at(v[0], v[1], v[2]), 0.0, 0.2, 0.0);
				}
			}
			case FilmTape.BOLT -> {
				if (v.length >= 2) {
					lightning(f, v[0], v[1]);
				}
			}
			case FilmTape.FLASH -> {
				if (v.length >= 1) {
					flash(f, v[0]);
				}
			}
			case FilmTape.GIB -> {
				if (v.length >= 11) {
					fling(f, e.a(), (e.b() & 1) != 0, e.s(), v[8], v[9], v[10], new float[] {v[0], v[1], v[2]}, new float[] {v[3], v[4], v[5]}, v[6], v[7],
						(e.b() & 2) != 0);
				}
			}
			case FilmTape.UNGIB -> ungib(f, e.a());
			case FilmTape.IGNITE -> {
				if (v.length >= 4) {
					flame(f, e.a(), new float[] {v[0], v[1], v[2]}, v[3], e.b() == 1);
				}
			}
			case FilmTape.FLAME -> {
				if (v.length >= 1) {
					flameSize(f, e.a(), v[0]);
				}
			}
			case FilmTape.QUENCH -> quench(f, e.a());
			case FilmTape.CHARGE -> {
				if (a != null) {
					charge(f, a, e.b());
				}
			}
			case FilmTape.CLOAK -> {
				if (a != null) {
					if (e.b() == CLOAK_GATHERED) {
						gather(f, a);
					} else {
						cloak(f, a, e.b() != 0);
					}
				}
			}
			case FilmTape.AURA -> {
				if (a != null) {
					aura(f, a, e.b() & (AURA_WIND - 1), (e.b() & AURA_WIND) != 0);
				}
			}
			case FilmTape.DRESS -> {
				if (a != null) {
					dress(f, a, e.s(), e.b() != 0);
				}
			}
			default -> {
			}
		}
	}

	// ---- the set ------------------------------------------------------------------------------------------------------------

	/**
	 * A box of {@code block}, {@code w} wide, {@code h} high and {@code d} deep, its foot centred on the stage point
	 * {@code (fwd, side)}, {@code up} over the ground at {@code (anchorF, anchorS)} (so a building's parts all stand on
	 * the one level): a block display, seen from far off.
	 */
	private static void box(Film f, Block block, double anchorF, double anchorS, double fwd, double side, double up, float w, float h, float d, boolean lit) {
		if (f.rec != null) {
			f.rec.set.add(new FilmTape.Box(BuiltInRegistries.BLOCK.getKey(block).toString(),
				new float[] {(float)anchorF, (float)anchorS, (float)fwd, (float)side, (float)up, w, h, d}, lit));
		}
		Display.BlockDisplay e = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, f.level);
		e.setBlockState(block.defaultBlockState());
		e.setTransformation(new Transformation(new Vector3f(-w / 2.0F, 0.0F, -d / 2.0F), null, new Vector3f(w, h, d), null));
		e.setViewRange(SET_VIEW_RANGE);
		if (lit) {
			e.setBrightnessOverride(new Brightness(15, 15));
		}
		Vec3 at = f.at(fwd, side, 0.0);
		e.setId(nextId--);
		e.snapTo(at.x, f.at(anchorF, anchorS, 0.0).y + up, at.z, f.yaw, 0.0F);
		f.level.addEntity(e);
		f.props.add(e);
	}

	static double distance(double f1, double s1, double f2, double s2) {
		return Math.sqrt((f1 - f2) * (f1 - f2) + (s1 - s2) * (s1 - s2));
	}

	// ---- the film, tick by tick ---------------------------------------------------------------------------------------------

	/**
	 * The Long Defence's ground has only just been laid: before its first tick the film waits in the dark until this game
	 * has lit it and drawn it (SETTLE_LEAST ticks at the least; a slow game gets going anyway after SETTLE_MOST).
	 */
	static final int SETTLE_LEAST = 10, SETTLE_MOST = LoreFilms.SETTLE_TICKS;
	/** The HUD's own pieces stay away this long after a frame of a film (milliseconds: longer than a slow game takes over a frame). */
	static final long HUD_AWAY = 500L;

	private static boolean settled(Minecraft minecraft, Film f) {
		if (f.second || f.script != null) {
			return true;
		}
		f.held = true;
		f.settle++;
		return f.settle > SETTLE_MOST
			|| f.settle > SETTLE_LEAST && minecraft.levelRenderer.hasRenderedAllSections() && !f.level.getLightEngine().hasLightWork();
	}

	private static void tick(Minecraft minecraft) {
		barsO = bars;
		Film f = film;
		bars += ((f != null ? 1.0F : 0.0F) - bars) * 0.25F;
		// music under it, in with the bars and lingering after them ({@link SceneMusic})
		// (the teaser's frozen field has the hosts' own drums and horns, and then nothing: no score under it)
		SceneMusic.scene("lore_film", f != null && f.script == null && minecraft.level == f.level && minecraft.player != null);
		if (f == null) {
			return;
		}
		if (minecraft.level != f.level || minecraft.player == null) {
			// a new level (a dimension change, a respawn): its actors went with the old one; give the camera back
			film = null;
			if (f.script != null) {
				f.script.end();
			}
			if (f.viewBefore != null) {
				minecraft.options.setCameraType(f.viewBefore);
			}
			return;
		}
		if (minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
			minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		}
		// (a tape being made is never cut short)
		f.skip = minecraft.options.keyShift.isDown() && f.rec == null ? f.skip + 1 : 0;
		// Powers' skip key (Skip Film) does what holding sneak does (Andy's accessibility picks, 2026-12-19)
		if (f.rec == null && com.jaymoskingdoms.client.MotionPrefs.filmSkipped()) {
			f.skip = SKIP_HOLD;
		}
		if (f.skip == SKIP_HOLD && f.tick < f.length - FADE) {
			f.tick = f.length - FADE;
		}
		f.flashO = f.flash;
		f.flash *= 0.82F;
		// a clear night, or a clear morning, on this screen, whatever the weather is doing
		f.level.setRainLevel(0.0F);
		f.level.setThunderLevel(0.0F);
		if (f.tick == 0 && !settled(minecraft, f)) {
			return;
		}
		if (f.script != null && f.script.waits(f.tick)) {
			f.held = true;
			return;
		}
		f.held = false;
		int t = f.tick;
		if (f.script == null) {
			fog(f);
			if (!f.second) {
				LongDefenceTake.ambient(f, t);
			}
		}
		if (f.script != null) {
			f.script.tick(t);
		} else if (f.play != null) {
			replay(f, f.play, t);
		} else if (f.second) {
			morning(f, t);
		} else if (f.take != null) {
			f.take.beats(t);
			marking(f, t);
			battle(f, t);
			gates(f, t);
			imps(f, t);
			for (Iterator<Finish> it = f.finishes.iterator(); it.hasNext(); ) {
				if (finish(f, it.next(), t)) {
					it.remove();
				}
			}
			for (Actor a : f.actors) {
				boolean snapped = a.snap;
				move(f, a, t);
				record(f, a, snapped);
			}
		}
		things(f);
		if (++f.tick >= f.length) {
			if (f.rec != null) {
				try {
					f.rec.save(f.name);
					JaymosKingdoms.LOGGER.info("lore film {}: taped to {}", f.name, FilmTape.local(f.name));
				} catch (IOException e) {
					JaymosKingdoms.LOGGER.warn("lore film {}: its tape couldn't be saved", f.name, e);
				}
			}
			stop(minecraft);
		}
	}

	/**
	 * Varro's own move, and the mark. The orc runs at him and chops; he slips inside it, catches the wrist, wrenches the
	 * axe away (it flies), kicks the knee from under it, takes its head in his hand as it kneels and sets his ki mark on
	 * its brow. It bows, rises, takes up its axe and turns on the dead. His side of it is one move of the library
	 * ("disarm"), the orc's another ("disarmed"); the beats here are when each part of them lands.
	 */
	static void marking(Film f, int t) {
		Actor orc = f.marked, varro = f.varro;
		if (orc == null || varro == null) {
			return;
		}
		double kneelF = VARRO_AT[0] + MARKED_STOPS;
		if (t == ORC_CHARGE - VARRO_READY) {
			// out of the fight he has been in and back to his ground, his axe to his left hand: his right is the one he marks with
			leave(f, varro, VARRO_AT);
			hold(f, varro, EquipmentSlot.OFFHAND, id(varro.e.getMainHandItem().getItem()));
			hold(f, varro, EquipmentSlot.MAINHAND, "");
			gait(f, varro, Moves.IDLE, Moves.RUN);
			varro.restYaw = f.yaw;
		}
		if (t == ORC_CHARGE) {
			orc.toF = kneelF;
			orc.toS = VARRO_AT[1];
			varro.facing = orc;
		}
		if (t == CHOP_UP) {
			orc.facing = varro;
			act(f, orc, "overhead");
		}
		if (t == CHOP) {
			act(f, orc, "chop");
			sound(f, orc.e.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 0.8F);
			// inside the blow
			varro.toF = VARRO_AT[0] + 0.45;
			varro.toS = VARRO_AT[1] - 0.75;
			act(f, varro, "disarm");
		}
		if (t == DISARM) {
			act(f, orc, "disarmed");
			String axe = id(orc.e.getMainHandItem().getItem());
			hold(f, orc, EquipmentSlot.MAINHAND, "");
			Vec3 hand = orc.e.position().add(0.0, 1.3, 0.0).subtract(f.fwd.scale(0.6));
			f.axe = fling(f, true, axe, 1.0F, 1.0F, 1.0F, hand, f.fwd.scale(0.085).add(f.right.scale(0.075)).add(0.0, 0.42, 0.0), 38.0F, true);
			sound(f, orc.e.position(), SoundEvents.SHIELD_BLOCK.value(), 1.3F, 0.9F);
			sound(f, orc.e.position(), SoundEvents.ANVIL_LAND, 1.6F, 0.25F);
		}
		if (t == KICK) {
			sound(f, orc.e.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.7F, 0.9F);
		}
		if (t == KNEES) {
			hurt(f, orc);
			sound(f, orc.e.position(), SoundEvents.ANVIL_LAND, 0.5F, 0.35F);
			for (int i = 0; i < 8; i++) {
				particle(f, ParticleTypes.CLOUD, orc.e.position().add(spread(f, 0.5), 0.1, spread(f, 0.5)), spread(f, 0.03), 0.01, spread(f, 0.03));
			}
		}
		if (t == GRIP) {
			// in front of it, his hand on its head, its face forced up to him
			varro.toF = kneelF - 1.1;
			varro.toS = VARRO_AT[1];
			act(f, orc, "kneel_up");
		}
		Vec3 brow = orc.e.position().add(0.0, (1.55 - KNEEL) * ORC_SCALE, 0.0).subtract(f.fwd.scale(0.3));
		if (t == MARK_SET) {
			// the ki mark burns on its brow
			sound(f, orc.e.position(), SoundEvents.FIRECHARGE_USE, 0.7F, 0.8F);
			sound(f, orc.e.position(), SoundEvents.BEACON_POWER_SELECT, 0.6F, 0.8F);
			flash(f, 0.14F);
			for (int i = 0; i < 24; i++) {
				double turn = i * Math.PI / 12.0;
				particle(f, i % 2 == 0 ? ParticleTypes.FLAME : Fx.LIGHT, brow.add(f.right.scale(Math.cos(turn) * 0.35)).add(0.0, Math.sin(turn) * 0.35, 0.0),
					0.0, 0.01, 0.0);
			}
		}
		if (t > MARK_SET && t < MARK_RISE && t % 4 == 0) {
			particle(f, ParticleTypes.SMALL_FLAME, brow, 0.0, 0.005, 0.0);
		}
		if (t > MARK_RISE + 14 && t < LongDefenceTake.T_END && t % 4 == 0 && !orc.down) {
			particle(f, ParticleTypes.SMALL_FLAME, orc.e.position().add(0.0, 1.6 * ORC_SCALE, 0.0), 0.0, 0.005, 0.0);
		}
		if (t == BOW) {
			act(f, orc, "kneel_bow");
			rest(f, varro);
		}
		if (t == MARK_RISE) {
			// up, its axe taken back, and turned on the dead
			act(f, orc, "rise");
			act(f, varro, "point");
			gait(f, orc, Moves.GUARD, Moves.RUN);
			sound(f, orc.e.position(), SoundEvents.RAVAGER_ROAR, 0.9F, 0.7F);
		}
		if (t == MARK_RISE + RISE_TICKS) {
			// it goes for its axe
			orc.facing = null;
			orc.speed = MARKED_HUNT;
			if (f.axe != null) {
				float[] to = f.staged(new Vec3(f.axe.x, f.axe.y, f.axe.z));
				orc.toF = to[0];
				orc.toS = to[1];
			}
		}
		if (t > MARK_RISE + RISE_TICKS && !orc.hunter && (t >= MARK_RISE + RISE_TICKS + 26 || distance(orc.f, orc.s, orc.toF, orc.toS) < 0.6)) {
			if (f.axe != null) {
				hold(f, orc, EquipmentSlot.MAINHAND, id(Items.IRON_AXE));
				ungib(f, f.axe.id);
				f.axe = null;
			}
			// (armed, and the defenders' own: what it does to the dead is its scene's, LongDefenceTake)
			orc.team = 0;
			orc.hunter = true;
		}
	}

	/** A bolt's sigil, beam and the burst where it lands (blocks). */
	static final float BOLT_SIGIL = 0.4F, BOLT_BEAM = 0.07F, BOLT_BLAST = 0.8F;

	/** The imps' way in: each one's rift opens, it comes through, and the rift draws shut behind it. */
	private static void gates(Film f, int t) {
		for (Actor a : f.actors) {
			double[] gate = a.gate;
			if (gate == null) {
				continue;
			}
			int g = t - (a.riseAt - GATE_OPENS), id = GATE_IDS + a.index;
			if (g < 0 || g > GATE_STAYS + GATE_SHUTS) {
				continue;
			}
			float tall = GATE_SIZE * 1.25F;
			if (g == 0) {
				flame(f, id, new float[] {(float)gate[0], (float)gate[1], (float)gate[2] - tall * 0.35F}, 0.0F, true);
				sound(f, f.at(gate[0], gate[1], gate[2]), SoundEvents.PORTAL_TRIGGER, 1.6F, 0.25F);
			}
			float open = g <= GATE_OPENS ? g / (float)GATE_OPENS : g <= GATE_STAYS ? 1.0F : 1.0F - (g - GATE_STAYS) / (float)GATE_SHUTS;
			if (g == GATE_STAYS + GATE_SHUTS) {
				quench(f, id);
				continue;
			}
			flameSize(f, id, Math.max(0.02F, GATE_SIZE * smooth(open)));
			// its rim, bright, and the motes it sheds
			Vec3 middle = f.at(gate[0], gate[1], gate[2] - tall * 0.35 + tall * smooth(open) * 0.5);
			for (int i = 0; i < 12; i++) {
				double turn = t * 0.3 + i * Math.PI / 6.0, wide = GATE_SIZE * 0.55 * smooth(open), high = tall * 0.55 * smooth(open);
				Vec3 p = middle.add(f.right.scale(Math.cos(turn) * wide)).add(0.0, Math.sin(turn) * high, 0.0);
				particle(f, i % 3 == 0 ? Fx.VOID : Fx.mote(RIFT_RIM, 1.0F), p, 0.0, 0.0, 0.0);
			}
			if (g == GATE_OPENS) {
				// through it
				a.f = a.toF = gate[0];
				a.s = a.toS = gate[1];
				a.sink = a.sinkTo = -gate[2];
				a.snap = true;
				sound(f, f.at(gate[0], gate[1], gate[2]), SoundEvents.ENDERMAN_TELEPORT, 0.7F, 0.5F);
				sound(f, f.at(gate[0], gate[1], gate[2]), SoundEvents.PHANTOM_FLAP, 1.2F, 0.5F);
				for (int i = 0; i < 14; i++) {
					particle(f, Fx.VOID, middle.add(spread(f, 0.6), spread(f, 0.8), spread(f, 0.3)), 0.0, 0.0, 0.0);
				}
			}
		}
	}

	/** {@code hero} breaks off its fight and goes to {@code to}: whoever was on it looks for someone else. */
	static void leave(Film f, Actor hero, double[] to) {
		hero.scripted = true;
		hero.foe = null;
		hero.facing = null;
		hero.toF = to[0];
		hero.toS = to[1];
		rest(f, hero);
		for (Actor o : f.legion) {
			if (o.foe == hero) {
				o.foe = null;
				o.engagedAt = -1;
			}
		}
	}

	/** Varro's fire. */
	static final int FIRE = 0xFF7A1A;

	// ---- the imps -----------------------------------------------------------------------------------------------------------

	/** The sorcerer's imps, each tick: round their rings, a dive now and then, and in turn a fireball into a tree. */
	private static void imps(Film f, int t) {
		for (int i = 0; i < f.imps.size(); i++) {
			Actor a = f.imps.get(i);
			if (t <= a.riseAt || a.riseAt < 0) {
				// (not through its rift yet)
				continue;
			}
			if (f.lungeAt >= 0) {
				if (!a.fled) {
					// no one to fly for
					a.fled = true;
					a.chargeAt = -1;
					charge(f, a, 0);
					rest(f, a);
					a.restYaw = Float.NaN;
					a.speed = IMP_FLEE;
					a.toF = a.f + 30.0;
					a.toS = a.s * 1.5;
					a.sinkTo = -IMP_AWAY;
				}
				continue;
			}
			int round = t - IMP_FIRST - i * IMP_STAGGER, into = round < 0 ? -1 : round % IMP_EVERY;
			if (into == 0) {
				a.aim = null;
				double nearest = IMP_FAR;
				for (double[] tree : f.trees) {
					double d = distance(tree[0], tree[1], a.f, a.s);
					if (d > IMP_NEAR && d < nearest && tree[5] > t) {
						nearest = d;
						a.aim = tree;
					}
				}
				if (a.aim != null) {
					a.chargeAt = t;
					a.restYaw = f.yawOf(a.aim[0] - a.f, a.aim[1] - a.s);
					act(f, a, "charge");
					sound(f, a.e.position(), SoundEvents.FIRECHARGE_USE, 0.6F, 0.5F);
				}
			}
			if (a.chargeAt >= 0 && a.aim != null) {
				// hung in the air, the ball swelling over its head
				int charged = t - a.chargeAt;
				a.toF = a.f;
				a.toS = a.s;
				if (charged <= IMP_CHARGE) {
					charge(f, a, Math.max(1, charged));
				}
				if (charged == IMP_CHARGE) {
					act(f, a, "throw");
				}
				if (charged >= IMP_CHARGE + IMP_RELEASE) {
					charge(f, a, 0);
					Vec3 from = a.e.position().add(0.0, BALL_HEIGHT, 0.0), to = f.at(a.aim[0], a.aim[1], 0.0).add(0.0, a.aim[2] + 0.6, 0.0);
					int ticks = Math.max(2, (int)Math.ceil(from.distanceTo(to) / BALL_SPEED));
					f.balls.add(new Mana(from, to.subtract(from).scale(1.0 / ticks), ticks, true));
					sound(f, a.e.position(), SoundEvents.BLAZE_SHOOT, 0.8F, 0.6F);
					a.chargeAt = -1;
					a.restYaw = Float.NaN;
				}
				continue;
			}
			double[] ring = IMP_RINGS[i % IMP_RINGS.length];
			a.ring += IMP_TURN;
			a.toF = ring[0] + ring[2] * Math.cos(a.ring);
			a.toS = ring[1] + ring[2] * Math.sin(a.ring);
			boolean dive = into >= IMP_SWOOP && into < IMP_SWOOP + IMP_SWOOP_TICKS;
			a.sinkTo = -(dive ? IMP_LOW : IMP_HIGH + i * IMP_STEP);
			if (into == IMP_SWOOP) {
				act(f, a, "swoop");
				sound(f, a.e.position(), SoundEvents.PHANTOM_SWOOP, 1.3F, 0.4F);
			}
			if (t % 11 == i) {
				sound(f, a.e.position(), SoundEvents.PHANTOM_FLAP, 1.6F, 0.12F);
			}
		}
		for (Iterator<Mana> it = f.balls.iterator(); it.hasNext(); ) {
			Mana ball = it.next();
			for (int i = 0; i < 5; i++) {
				particle(f, ParticleTypes.FLAME, ball.at.add(spread(f, 0.3), spread(f, 0.3), spread(f, 0.3)), spread(f, 0.02), spread(f, 0.02), spread(f, 0.02));
			}
			particle(f, f.rnd.nextInt(3) == 0 ? ParticleTypes.LAVA : ParticleTypes.SMOKE, ball.at, 0.0, 0.0, 0.0);
			ball.at = ball.at.add(ball.step);
			if (--ball.left <= 0) {
				it.remove();
				sound(f, ball.at, SoundEvents.FIRECHARGE_USE, 0.5F, 0.9F);
				flash(f, 0.12F);
				for (int i = 0; i < 22; i++) {
					particle(f, i % 4 == 0 ? ParticleTypes.LAVA : i % 4 == 1 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.FLAME, ball.at.add(spread(f, 0.8), spread(f, 0.8), spread(f, 0.8)),
						spread(f, 0.18), f.rnd.nextDouble() * 0.15, spread(f, 0.18));
				}
			}
		}
	}

	// ---- the fire -----------------------------------------------------------------------------------------------------------

	// ---- the battle ---------------------------------------------------------------------------------------------------------

	/**
	 * The fight: every fighter its script has set on a foe ({@link LongDefenceTake}) closes with it and trades blows until
	 * the script ends it. Nobody picks a fight of their own.
	 */
	private static void battle(Film f, int t) {
		for (Iterator<Meet> it = f.meets.iterator(); it.hasNext(); ) {
			Meet meet = it.next();
			if (t >= meet.tick) {
				it.remove();
				if (meet.striker.up() && meet.other.up()) {
					meet(f, meet);
				}
			}
		}
		for (Actor a : f.fighters) {
			if (a.down || a.fallAt >= 0 || a.sink > 0.0 || a.scripted || a.fled || t < a.busyUntil || t < a.stunUntil) {
				continue;
			}
			if (a.foe != null && !a.foe.up()) {
				a.foe = null;
				a.engagedAt = -1;
			}
			if (a.foe == null) {
				a.toF = a.f;
				a.toS = a.s;
				continue;
			}
			double df = a.f - a.foe.f, ds = a.s - a.foe.s, d = Math.max(0.01, Math.sqrt(df * df + ds * ds));
			if (d > REACH) {
				a.toF = a.foe.f + df / d * STAND_OFF;
				a.toS = a.foe.s + ds / d * STAND_OFF;
				a.engagedAt = -1;
				continue;
			}
			a.toF = a.f;
			a.toS = a.s;
			if (a.engagedAt < 0) {
				a.engagedAt = t;
			}
			if (t >= a.nextSwing) {
				swing(f, a);
				a.nextSwing = t + SWING_GAP + f.rnd.nextInt(SWING_SPREAD);
				if (f.rnd.nextInt(4) == 0) {
					sound(f, a.e.position(), f.rnd.nextBoolean() ? SoundEvents.ZOMBIE_ATTACK_IRON_DOOR : SoundEvents.PLAYER_ATTACK_STRONG, 0.8F + f.rnd.nextFloat() * 0.4F, 0.22F);
				}
			}
		}
	}

	/** A blow: one of the library's cuts; whoever it's at may catch it on a shield, turn it with an arm or a blade, or meet it with a cut of their own. */
	private static void swing(Film f, Actor a) {
		act(f, a, SWINGS[f.rnd.nextInt(SWINGS.length)]);
		Actor foe = a.foe;
		if (foe == null || foe.foe != a || !foe.up() || f.tick < foe.busyUntil || f.tick < foe.stunUntil) {
			return;
		}
		boolean shield = foe.e.getOffhandItem().is(Items.SHIELD);
		float roll = f.rnd.nextFloat(), blocked = shield ? SHIELDED : BLOCKED;
		if (roll < blocked) {
			act(f, foe, "block");
			foe.nextSwing = Math.max(foe.nextSwing, f.tick + BLOCK_TICKS);
			f.meets.add(new Meet(f.tick + LANDS, a, foe, shield ? SHIELD : PARRY));
		} else if (roll < blocked + CLASHED && !a.e.getMainHandItem().isEmpty() && !foe.e.getMainHandItem().isEmpty()) {
			act(f, foe, SWINGS[f.rnd.nextInt(SWINGS.length)]);
			foe.nextSwing = f.tick + SWING_GAP + f.rnd.nextInt(SWING_SPREAD);
			f.meets.add(new Meet(f.tick + LANDS, a, foe, CLASH));
		}
	}

	/** The blow lands on what was put up to it: sparks off steel, chips off a shield, and a shield that has had enough comes apart. */
	private static void meet(Film f, Meet meet) {
		Actor a = meet.striker, b = meet.other;
		Vec3 from = a.e.position(), to = b.e.position(), line = to.subtract(from);
		line = line.lengthSqr() < 1.0E-6 ? f.fwd : line.normalize();
		Vec3 at = from.lerp(to, meet.kind == SHIELD ? 0.7 : 0.5).add(0.0, MEET_HIGH * b.scale, 0.0);
		if (meet.kind != SHIELD) {
			boolean clash = meet.kind == CLASH;
			sparks(f, at, clash ? CLASH_SPARKS : PARRY_SPARKS);
			sound(f, at, SoundEvents.ANVIL_LAND, 1.7F + f.rnd.nextFloat() * 0.3F, clash ? 0.2F : 0.13F);
			if (clash) {
				sound(f, at, SoundEvents.TRIDENT_HIT, 1.2F + f.rnd.nextFloat() * 0.3F, 0.35F);
			}
			return;
		}
		BlockParticleOption wood = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState());
		if (++b.shieldHits < b.shieldLasts) {
			sound(f, at, SoundEvents.SHIELD_BLOCK.value(), 0.85F + f.rnd.nextFloat() * 0.3F, 0.4F);
			for (int i = 0; i < CHIPS; i++) {
				particle(f, wood, at, -line.x * 0.2 + spread(f, 0.1), 0.1, -line.z * 0.2 + spread(f, 0.1));
			}
			return;
		}
		// it breaks: splinters, a couple of slivers of it thrown wide, and the arm behind it knocked back
		hold(f, b, EquipmentSlot.OFFHAND, "");
		sound(f, at, SoundEvents.SHIELD_BREAK.value(), 0.9F + f.rnd.nextFloat() * 0.2F, 0.7F);
		sound(f, at, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 1.3F, 0.25F);
		BlockParticleOption dark = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState());
		for (int i = 0; i < SPLINTERS; i++) {
			particle(f, i % 4 == 0 ? dark : wood, at.add(spread(f, 0.3), spread(f, 0.35), spread(f, 0.3)), line.x * 0.25 + spread(f, 0.3), 0.15 + f.rnd.nextDouble() * 0.2,
				line.z * 0.25 + spread(f, 0.3));
		}
		for (int i = 0; i < SLATS.length; i++) {
			fling(f, false, id(i % 2 == 0 ? Items.OAK_PLANKS : Items.SPRUCE_PLANKS), SLATS[i][0], SLATS[i][1], SLATS[i][2], at,
				new Vec3(line.x * 0.12 + spread(f, 0.16), 0.2 + f.rnd.nextDouble() * 0.18, line.z * 0.12 + spread(f, 0.16)), 28.0F + f.rnd.nextFloat() * 20.0F, false).until = f.tick + SLAT_LIES;
		}
		sparks(f, at, PARRY_SPARKS / 2);
		act(f, b, "stagger");
		b.stunUntil = f.tick + SHATTER_STUN;
		b.nextSwing = Math.max(b.nextSwing, f.tick + SHATTER_STUN + 4);
	}

	/** Sparks struck off steel at {@code at}: Jaymo's Powers' clash sparks ({@code ClashFx}), the same shower every fight in the game throws. */
	static void sparks(Film f, Vec3 at, int many) {
		float scale = many >= CLASH_SPARKS ? CLASH_SCALE : CLASH_SCALE * 0.8F;
		if (shower(f, at, many, scale)) {
			particle(f, ParticleTypes.CRIT, at, spread(f, 0.3), 0.2, spread(f, 0.3));
			return;
		}
		// (without Jaymo's Powers: sparks of our own)
		for (int i = 0; i < many; i++) {
			particle(f, ParticleTypes.ELECTRIC_SPARK, at, spread(f, SPARK_SPEED), f.rnd.nextDouble() * SPARK_SPEED, spread(f, SPARK_SPEED));
			if (i % 3 == 0) {
				particle(f, new DustParticleOptions(i % 2 == 0 ? 0xFFB347 : 0xFFE9A8, 0.45F), at.add(spread(f, 0.25), spread(f, 0.25), spread(f, 0.25)), 0.0, 0.0, 0.0);
			}
		}
		particle(f, ParticleTypes.CRIT, at, spread(f, 0.3), 0.2, spread(f, 0.3));
	}

	/** Size of a clash's shower in Powers' own measure ({@code ClashFx.CLASH_SCALE}). */
	static final float CLASH_SCALE = 1.2F;
	/** Powers' {@code ClashFxClient.sparks(ClientLevel, Vec3, Vec3, int, float)}, looked up once (null: Jaymo's Powers isn't here). */
	private static java.lang.invoke.@Nullable MethodHandle clashShower;
	private static boolean lookedForClash;

	private static boolean clashHere() {
		if (!lookedForClash) {
			lookedForClash = true;
			if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					clashShower = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.combat.ClashFxClient"), "sparks",
						java.lang.invoke.MethodType.methodType(void.class, ClientLevel.class, Vec3.class, Vec3.class, int.class, float.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' clash sparks for the films", e);
				}
			}
		}
		return clashShower != null;
	}

	/** A shower of Powers' clash sparks at {@code at} (taped as one), false if Jaymo's Powers isn't here to throw it. */
	private static boolean shower(Film f, Vec3 at, int many, float scale) {
		if (!clashHere()) {
			return false;
		}
		if (f.rec != null) {
			float[] staged = f.staged(at);
			tape(f, FilmTape.CLASH, many, Math.round(scale * 10.0F), new float[] {staged[0], staged[1], staged[2]}, "");
		}
		try {
			clashShower.invoke(f.level, at, (Vec3)null, many, scale);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * A tape made before the clash sparks was staged with its own sparks: a burst of electric sparks all at one point, in
	 * one tick, and the embers beside them. On a game with Jaymo's Powers each such burst is thrown as its one shower of
	 * clash sparks instead (the burst's size is the shower's). Marks the events it took over in {@code skip}.
	 */
	private static void oldSparks(Film f, List<FilmTape.Event> events, boolean[] skip) {
		if (!clashHere()) {
			return;
		}
		Map<String, List<Integer>> bursts = new HashMap<>();
		for (int i = 0; i < events.size(); i++) {
			FilmTape.Event e = events.get(i);
			if (e.type() == FilmTape.PARTICLE && e.a() >= 0 && e.a() < f.palette.length && f.palette[e.a()] == ParticleTypes.ELECTRIC_SPARK && e.v().length >= 3) {
				bursts.computeIfAbsent(e.v()[0] + "," + e.v()[1] + "," + e.v()[2], k -> new ArrayList<>()).add(i);
			}
		}
		for (List<Integer> burst : bursts.values()) {
			if (burst.size() < 3) {
				continue;
			}
			float[] v = events.get(burst.get(0)).v();
			Vec3 at = f.at(v[0], v[1], v[2]);
			for (int i : burst) {
				skip[i] = true;
			}
			for (int i = 0; i < events.size(); i++) {
				FilmTape.Event e = events.get(i);
				// the embers thrown with them (small orange and pale dust within a block)
				if (e.type() == FilmTape.PARTICLE && e.a() >= 0 && e.a() < f.palette.length && f.palette[e.a()] instanceof DustParticleOptions dust
					&& Math.abs(dust.getScale() - 0.45F) < 0.01F && e.v().length >= 3 && f.at(e.v()[0], e.v()[1], e.v()[2]).distanceToSqr(at) < 1.0) {
					skip[i] = true;
				}
			}
			shower(f, at, burst.size(), burst.size() >= CLASH_SPARKS ? CLASH_SCALE : CLASH_SCALE * 0.8F);
		}
	}

	static Finish begin(Film f, Actor winner, Actor loser, int kind, int t) {
		winner.busyUntil = loser.busyUntil = t + FINISH_TICKS;
		winner.facing = loser;
		loser.facing = winner;
		winner.toF = winner.f;
		winner.toS = winner.s;
		loser.toF = loser.f;
		loser.toS = loser.s;
		return new Finish(winner, loser, kind, t);
	}

	/** One tick of a finisher; true when it's done. */
	private static boolean finish(Film f, Finish fin, int t) {
		Actor w = fin.winner, l = fin.loser;
		int into = t - fin.start;
		double df = l.f - w.f, ds = l.s - w.s, d = Math.max(0.01, Math.sqrt(df * df + ds * ds));
		// the way the blow goes (the world's), and across it
		Vec3 along = f.fwd.scale(df / d).add(f.right.scale(ds / d)), across = new Vec3(-along.z, 0.0, along.x);
		Vec3 chest = l.e.position().add(0.0, 1.1 * l.scale, 0.0);
		switch (fin.kind) {
			case BEHEAD -> {
				// (on its knees, bent toward whoever put it there)
				Vec3 neck = l.e.position().add(0.0, (1.45 - KNEEL) * l.scale, 0.0).subtract(along.scale(0.2 * l.scale));
				if (into == 0) {
					// beaten to its knees
					act(f, w, "swing_across");
					hurt(f, l);
					act(f, l, "kneel");
					blood(f, chest, along, 6, l.flesh.dark);
					sound(f, chest, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.8F, 0.5F);
				}
				if (into == 7) {
					// (Andy: "the beheading chop a lot of the soldiers do is vertical rather than horizontal": drawn back level, and through level)
					act(f, w, "wind_side");
				}
				if (into == 13) {
					act(f, w, "behead");
					sound(f, chest, SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F, 0.7F);
				}
				if (into == 15) {
					maim(f, l, FilmActor.NO_HEAD);
					// (the head goes the way the blade went: off to the striker's left)
					Vec3 speed = across.scale(-HEAD_OFF).add(along.scale(0.08)).add(0.0, 0.3 + f.rnd.nextDouble() * 0.1, 0.0);
					if (l.flesh.head != null) {
						fling(f, true, id(l.flesh.head), (float)l.scale, 1.0F, 1.0F, neck.add(0.0, 0.2, 0.0), speed, 30.0F, false);
					} else {
						fling(f, false, BuiltInRegistries.BLOCK.getKey(l.flesh.helm).toString(), 0.5F, 0.5F, 0.5F, neck.add(0.0, 0.2, 0.0), speed, 30.0F, false);
					}
					blood(f, neck, new Vec3(0.0, 1.0, 0.0), 16, l.flesh.dark);
					l.bleedUntil = t + 14;
					l.bleedUp = (1.45 - KNEEL) * l.scale;
					sound(f, chest, SoundEvents.PLAYER_ATTACK_STRONG, 0.6F, 0.8F);
				}
				if (into == 19) {
					l.death = "death_headless";
					l.fallAt = t;
				}
			}
			case SEVER -> {
				if (into == 0) {
					// the weapon arm, off at the shoulder
					act(f, w, "swing_down");
					hurt(f, l);
					maim(f, l, FilmActor.NO_RIGHT_ARM);
					hold(f, l, EquipmentSlot.MAINHAND, "");
					act(f, l, "maimed");
					Vec3 shoulder = l.e.position().add(0.0, 1.35 * l.scale, 0.0);
					fling(f, false, BuiltInRegistries.BLOCK.getKey(l.flesh.limb).toString(), 0.26F, 0.72F, 0.26F, shoulder,
						across.scale(f.rnd.nextBoolean() ? 0.17 : -0.17).add(along.scale(0.05)).add(0.0, 0.36 + f.rnd.nextDouble() * 0.1, 0.0), 34.0F, false);
					blood(f, shoulder, across, 14, l.flesh.dark);
					l.bleedUntil = t + 12;
					l.bleedUp = 1.3 * l.scale;
					sound(f, chest, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 0.7F);
					sound(f, chest, SoundEvents.PLAYER_ATTACK_STRONG, 0.6F, 0.7F);
				}
				if (into == 8) {
					act(f, w, "wind_high");
				}
				if (into == 13) {
					// and cut down across, shoulder to hip
					act(f, w, "hew");
					blood(f, chest, along, 10, l.flesh.dark);
					sound(f, chest, SoundEvents.PLAYER_ATTACK_STRONG, 0.7F, 0.6F);
				}
				if (into == 15) {
					l.death = "death_back";
					l.fallAt = t;
				}
			}
			default -> {
				if (into == 0) {
					// run through
					act(f, w, "thrust");
					w.toF = w.f + df / d * 0.4;
					w.toS = w.s + ds / d * 0.4;
				}
				if (into == 4) {
					hurt(f, l);
					act(f, l, "impaled");
					blood(f, chest.add(along.scale(0.35)), along, 16, l.flesh.dark);
					sound(f, chest, SoundEvents.PLAYER_ATTACK_STRONG, 0.6F, 0.8F);
				}
				if (into == 13) {
					// the blade drawn back out
					rest(f, w);
					w.toF = w.f - df / d * 0.4;
					w.toS = w.s - ds / d * 0.4;
					blood(f, chest, along.scale(-1.0), 8, l.flesh.dark);
				}
				if (into == 15) {
					l.death = "death_front";
					l.fallAt = t;
				}
			}
		}
		if (into >= FINISH_TICKS - 2) {
			rest(f, w);
			w.facing = null;
			l.facing = null;
			return true;
		}
		return false;
	}

	/** Blood out of {@code at}, thrown the way of {@code way}: red (or the dead's, dark and thick). */
	static void blood(Film f, Vec3 at, Vec3 way, int much, boolean dark) {
		BlockState wet = (dark ? Blocks.NETHER_WART_BLOCK : Blocks.REDSTONE_BLOCK).defaultBlockState();
		for (int i = 0; i < much; i++) {
			Vec3 p = at.add(spread(f, 0.15), spread(f, 0.15), spread(f, 0.15));
			particle(f, new BlockParticleOption(ParticleTypes.BLOCK, wet), p, way.x * 0.3 + spread(f, 0.1), way.y * 0.3 + 0.12, way.z * 0.3 + spread(f, 0.1));
			if (i % 2 == 0) {
				particle(f, new DustParticleOptions(dark ? 0x3A0A12 : 0x9A0C0C, 1.1F), p.add(way.scale(0.3 * f.rnd.nextDouble())), 0.0, 0.0, 0.0);
			}
		}
	}

	/** What's in the air: heads, limbs and the axe fall and come to rest; the sorcerer's bolts fly and burst; the wounded bleed. */
	private static void things(Film f) {
		List<Integer> gone = null;
		for (Gib g : f.gibs) {
			if (g.until > 0 && f.tick >= g.until) {
				gone = gone == null ? new ArrayList<>() : gone;
				gone.add(g.id);
			}
			if (g.rest) {
				continue;
			}
			g.vy -= GRAVITY;
			g.x += g.vx;
			g.y += g.vy;
			g.z += g.vz;
			g.turn += g.spin;
			double floor = f.ground(g.x, g.z) + 0.2;
			if (g.y <= floor) {
				g.y = floor;
				if (g.bounced || g.flat) {
					g.rest = true;
				} else {
					g.bounced = true;
					g.vx *= BOUNCE;
					g.vz *= BOUNCE;
					g.vy = -g.vy * BOUNCE;
					g.spin *= 0.5F;
				}
			}
			g.e.setPos(g.x, g.y, g.z);
			g.e.setYRot(g.turn);
			g.e.setXRot(g.rest ? (g.flat ? 125.0F : 90.0F) : g.turn * 0.7F);
		}
		if (gone != null) {
			for (int id : gone) {
				ungib(f, id);
			}
		}
		for (Iterator<Mana> it = f.mana.iterator(); it.hasNext(); ) {
			Mana m = it.next();
			for (int i = 0; i < 4; i++) {
				Vec3 p = m.at.add(m.step.scale(i / 4.0));
				if (i % 2 == 0) {
					particle(f, Fx.HEX, p, 0.0, 0.0, 0.0);
				}
			}
			shape(f, FX_ORB, m.at, Vec3.ZERO, 0.35F, MANA_BOLT, 2);
			m.at = m.at.add(m.step);
			if (--m.left <= 0) {
				it.remove();
				sound(f, m.at, m.tree ? SoundEvents.ZOMBIE_ATTACK_IRON_DOOR : SoundEvents.FIRECHARGE_USE, m.tree ? 1.4F : 0.6F, 0.45F);
				shape(f, FX_BLAST, m.at, Vec3.ZERO, 1.0F, MANA_BOLT, 10);
				for (int i = 0; i < 16; i++) {
					particle(f, Fx.HEX, m.at.add(spread(f, 0.4), spread(f, 0.4), spread(f, 0.4)), spread(f, 0.15), f.rnd.nextDouble() * 0.2, spread(f, 0.15));
					if (m.tree) {
						particle(f, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_LOG.defaultBlockState()), m.at, spread(f, 0.2), 0.15, spread(f, 0.2));
					} else if (i % 2 == 0) {
						particle(f, ParticleTypes.LARGE_SMOKE, m.at, spread(f, 0.05), 0.06, spread(f, 0.05));
					}
				}
			}
		}
		for (Actor a : f.actors) {
			if (f.tick < a.bleedUntil) {
				blood(f, a.e.position().add(0.0, a.bleedUp, 0.0), new Vec3(0.0, 1.0, 0.0), 2, a.flesh.dark);
			}
		}
	}

	/** Moves one actor toward where it's headed, rises or sinks it, turns it, and drops it when its time comes. */
	private static void move(Film f, Actor a, int t) {
		if (a.fallAt >= 0 && t >= a.fallAt && !a.down) {
			a.down = true;
			a.sinkTo = Math.min(a.sinkTo, 0.0);
			hurt(f, a);
			act(f, a, a.death != null ? a.death : f.rnd.nextBoolean() ? "death_back" : "death_front");
			if (a.role == Role.DEAD) {
				particle(f, ParticleTypes.LARGE_SMOKE, a.e.position().add(0.0, 0.8, 0.0), 0.0, 0.05, 0.0);
			}
		}
		double df = a.toF - a.f, ds = a.toS - a.s, d = Math.sqrt(df * df + ds * ds);
		boolean moving = !a.down && d > 0.05 && a.sink < 0.5;
		if (moving) {
			double step = Math.min(d, a.speed);
			a.f += df / d * step;
			a.s += ds / d * step;
			// round the trees, not through them
			if (a.role != Role.STRANGER) {
				for (double[] tree : f.trees) {
					double tf = a.f - tree[6], ts = a.s - tree[7], near = Math.sqrt(tf * tf + ts * ts);
					if (near < tree[8] && near > 1.0E-4) {
						a.f = tree[6] + tf / near * tree[8];
						a.s = tree[7] + ts / near * tree[8];
					}
				}
			}
		}
		if (a.sink != a.sinkTo) {
			a.sink = a.sink < a.sinkTo ? Math.min(a.sinkTo, a.sink + a.sinkRate) : Math.max(a.sinkTo, a.sink - a.sinkRate);
		}
		if (a.clawing && a.sink <= 0.0) {
			// out of the ground, and on its feet
			a.clawing = false;
			gait(f, a, Moves.GUARD, Moves.SHAMBLE);
		}
		// facing: whoever its scene has it face, its foe, the way it's going, or as it stood
		Actor toward = a.facing != null ? a.facing : a.foe != null && distance(a.f, a.s, a.foe.f, a.foe.s) < 7.0 ? a.foe : null;
		float want = a.yaw;
		if (a.down) {
			want = a.yaw;
		} else if (toward != null) {
			want = f.yawOf(toward.f - a.f, toward.s - a.s);
		} else if (moving && d > 0.3) {
			want = f.yawOf(df, ds);
		} else if (!Float.isNaN(a.restYaw)) {
			want = a.restYaw;
		}
		a.yaw = Mth.rotLerp(0.35F, a.yaw, want);
		place(f, a);
		if (a.role == Role.SORCERER && !a.fled && f.tick % 3 == 0) {
			particle(f, Fx.HEX, a.e.position().add(spread(f, 0.6), 1.2 + f.rnd.nextDouble(), spread(f, 0.6)), 0.0, 0.02, 0.0);
		}
	}

	/**
	 * Shadowflame at {@code (fwd, side)}. Andy: "The shadowflame should be soulfire, but black, retaining the blue soul
	 * wisps, and the black particles, but make sure the smoke is added". A black soul flame licking up out of the ground,
	 * black motes with it, smoke off the top of it, and now and then a blue soul let go.
	 */
	static void shadowFlame(Film f, double fwd, double side, double rise) {
		Vec3 p = f.at(fwd, side, 0.1);
		particle(f, LoreFilms.SHADOWFLAME, p.add(0.0, f.rnd.nextDouble() * 0.5, 0.0), spread(f, 0.01), rise * 0.35 + f.rnd.nextDouble() * 0.03, spread(f, 0.01));
		if (f.rnd.nextInt(2) == 0) {
			particle(f, ParticleTypes.SQUID_INK, p, spread(f, 0.03), rise + f.rnd.nextDouble() * 0.08, spread(f, 0.03));
		}
		if (f.rnd.nextInt(3) == 0) {
			particle(f, f.rnd.nextInt(3) == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, p.add(0.0, 0.7 + f.rnd.nextDouble() * 0.6, 0.0), spread(f, 0.02),
				0.05 + f.rnd.nextDouble() * 0.04, spread(f, 0.02));
		}
		if (f.rnd.nextInt(7) == 0) {
			particle(f, ParticleTypes.SOUL, p.add(0.0, 0.4, 0.0), spread(f, 0.02), 0.04 + rise * 0.2, spread(f, 0.02));
		}
	}

	static double spread(Film f, double by) {
		return (f.rnd.nextDouble() * 2.0 - 1.0) * by;
	}

	// ---- the camera ---------------------------------------------------------------------------------------------------------

	/**
	 * Where the camera is and which way it looks this frame ({x, y, z, yaw, pitch}), or null when no film is playing.
	 * The Long Defence's is {@link LongDefenceTake#view}, one unbroken take from the {@code s > 0} side of the battle line
	 * (the 180 degree rule).
	 */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		Film f = film;
		if (f == null || minecraft.player == null || minecraft.getCameraEntity() != minecraft.player || minecraft.level != f.level) {
			return null;
		}
		// (clear on this screen at every frame: the weather's own news comes in between the film's ticks)
		f.level.setRainLevel(0.0F);
		f.level.setThunderLevel(0.0F);
		float t = Math.min(f.tick + (f.held ? 0.0F : partialTicks), f.length);
		Vec3 pos;
		Vec3 look;
		if (f.script != null) {
			return f.script.view(minecraft, t);
		}
		if (f.second) {
			if (t < Morning.WATER) {
				// from among the last of them on the far bank, back over the water at the keep
				float k = smooth(t / Morning.WATER);
				pos = f.at(27.0 - 3.0 * k, 5.0, 1.7);
				look = f.at(11.0, -2.0, 1.0);
			} else if (t < Morning.KEEP) {
				// a slow look across the water, bank to bank, as the last go under
				float k = smooth((t - Morning.WATER) / (Morning.KEEP - Morning.WATER));
				pos = f.at(-5.0 + k, 0.0, 1.6);
				look = f.at(16.0, -11.0 + 22.0 * k, 0.8);
			} else {
				// the keep, its light still burning, and away
				float k = smooth((t - Morning.KEEP) / (f.length - Morning.KEEP));
				pos = f.at(7.0 + 4.0 * k, 3.0, 1.5 + 2.0 * k);
				look = f.at(-f.keepBack, 0.0, Morning.LIGHT_UP);
			}
		} else if (DEV_CAMERA == null) {
			return LongDefenceTake.view(f, minecraft, t);
		} else {
			pos = look = f.origin;
		}
		if (DEV_CAMERA != null) {
			pos = f.at(DEV_CAMERA[0], DEV_CAMERA[1], DEV_CAMERA[2]);
			look = f.at(DEV_CAMERA[3], DEV_CAMERA[4], DEV_CAMERA[5]);
		}
		Vec3 dir = look.subtract(pos);
		dir = dir.lengthSqr() < 1.0E-6 ? f.fwd : dir.normalize();
		double yaw = Math.toDegrees(Math.atan2(-dir.x, dir.z)), pitch = Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)));
		return new double[] {pos.x, pos.y, pos.z, yaw, pitch};
	}

	static float smooth(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	// ---- the screen ---------------------------------------------------------------------------------------------------------

	/** The bars, the dark (dim as a memory, deeper as the sorcerer calls), lightning and Ambrose's light, and the fades. */
	/** A film that has the screen to itself ({@link Script#alone}) draws what it lays over its picture, and says so: nothing else is to be drawn there. */
	public static boolean alone(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (!alone()) {
			return false;
		}
		render(graphics, delta);
		return true;
	}

	/** Whether a film that has the screen to itself ({@link Script#alone}) is playing. */
	public static boolean alone() {
		Film f = film;
		return f != null && f.script != null && f.script.alone();
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float shown = Mth.lerp(partial, barsO, bars);
		if (shown <= 0.01F) {
			return;
		}
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		Film f = film;
		if (f != null) {
			HudZones.hideFor(HUD_AWAY);
			float t = f.tick + (f.held ? 0.0F : partial);
			if (f.script != null) {
				// (its own fades, the stopped clock's light, and the card it ends on; no bars over that)
				f.script.screen(graphics, t, width, height, Math.round(height * BAR_SHARE * shown));
				if (Boolean.getBoolean("jaymoskingdoms.filmClock")) {
					// (a dev flag: the film's tick in the corner, to find a frame of a capture by)
					graphics.fill(0, 0, 40, 14, 0xC0000000);
					graphics.text(Minecraft.getInstance().font, String.valueOf(f.tick), 4, 3, 0xFFFFFF00);
				}
				return;
			}
			float dark = 0.0F;
			if (!f.second && t >= LongDefenceTake.SUMMON && t < LongDefenceTake.RISING + 30) {
				// the dark gathers as he raises his arms, and lets go once the dead are coming
				float in = smooth((t - LongDefenceTake.SUMMON) / (LongDefenceTake.STRIKE - LongDefenceTake.SUMMON)), out = smooth((t - LongDefenceTake.RISING) / 30.0F);
				dark = in * (1.0F - out) * SUMMONING;
			}
			float fade = Math.max(1.0F - t / FADE, (t - (f.length - FADE)) / FADE);
			dark = Math.max(dark, Mth.clamp(fade, 0.0F, 1.0F));
			graphics.fill(0, 0, width, height, (Math.round(dark * 255.0F) << 24) | 0x05060C);
			float light = Mth.lerp(partial, f.flashO, f.flash);
			if (light > 0.01F) {
				graphics.fill(0, 0, width, height, (Math.round(light * 255.0F) << 24) | 0xFFF6DC);
			}
		}
		int bar = Math.round(height * BAR_SHARE * shown);
		graphics.fill(0, 0, width, bar, 0xFF000000);
		graphics.fill(0, height - bar, width, height, 0xFF000000);
	}
}
