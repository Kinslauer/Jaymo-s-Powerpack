package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Aliens;
import com.jaymoskingdoms.Assassins;
import com.jaymoskingdoms.BetterCombatBridge;
import com.jaymoskingdoms.Careers;
import com.jaymoskingdoms.player.skills.ClassPerks;
import com.jaymoskingdoms.Crewmen;
import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.ForestRangers;
import com.jaymoskingdoms.IllagerBlood;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Oddities;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Relation;
import com.jaymoskingdoms.Relations;
import com.jaymoskingdoms.Reputation;
import com.jaymoskingdoms.player.gear.ScytheMowing;
import com.jaymoskingdoms.player.training.StreetBoxers;
import com.jaymoskingdoms.Theft;
import com.jaymoskingdoms.player.training.TrainingPartners;
import com.jaymoskingdoms.player.gear.WeaponForms;
import com.jaymoskingdoms.player.gear.WeaponNeeds;
import com.jaymoskingdoms.player.training.WithinOpponents;
import com.jaymoskingdoms.bosses.Duellists;
import com.jaymoskingdoms.night.vampires.Accusations;
import com.jaymoskingdoms.night.vampires.Vampires;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Better Mob Combat, our own way: when Better Combat is loaded, humanoid melee mobs (our fighting {@link Folk} first,
 * and armed zombies, vindicators, wither skeletons and the like) fight with their weapon's Better Combat moves instead of
 * vanilla's poke. Each swing is that weapon's next attack in its combo: a wind-up (its upswing), then one blow that
 * strikes every foe in the attack's arc and reach, at the attack's damage multiplier, with its swing sound; the mob
 * slows as it swings, as a player does. (0.7.30) Only {@link WeaponForms#experienced} mobs know a weapon's whole combo;
 * the rest have its one or two basic swings. Watchers' clients play the attack's animation on the mob
 * ({@code MobSwing}, client {@code MobAnimations}), when Player Animation Library is there to read it.
 * <p>
 * Fighting folk also <b>sidestep</b>: a player's blow that would land may be dodged (a hop to the side, no damage), now
 * and then, with a cooldown.
 * <p>
 * Everything is off without Better Combat ({@link #ENABLED}); its classes are only touched in
 * {@link BetterCombatBridge}. The vanilla goal hands its attacks over in {@code MeleeAttackGoalMixin}. Piglins (whose
 * brains attack without a goal) keep vanilla's blow.
 */
public final class MobCombat {
	/** Better Combat's mod id; nothing here runs without it. */
	public static final String BETTER_COMBAT = "bettercombat";
	public static final boolean ENABLED = FabricLoader.getInstance().isModLoaded(BETTER_COMBAT);

	/** A mob's reach before its weapon's bonus (a player's is 3). */
	static final double BASE_REACH = 3.0;
	/**
	 * A swing starts only when the target is within this share of the reach (so the blow lands as it steps in). Andy:
	 * "enemies should ... get closer before swinging": at 0.9 a fighter started its swing from almost 3 blocks off.
	 */
	static final double START_REACH_SHARE = 0.7;
	/** Mobs swing this much slower than a player with the same weapon (time to see it coming). */
	static final double MOB_TEMPO = 1.35;
	/** The shortest and longest swing (ticks). */
	public static final int MIN_SWING_TICKS = 10, MAX_SWING_TICKS = 40;
	/** How much longer a blow's wind-up is than its weapon's own pace gives ({@link #slowed}). */
	static final double WINDUP_SCALE = 2.0;
	/** The blow lands no sooner than this into the swing (ticks). */
	static final int MIN_UPSWING_TICKS = 4;
	/**
	 * Andy (2026-12-15), sparring a guard: "it was completely unreadable ... i only blocked one attack and it was by luck". A
	 * blow now comes on a line picked as it starts and shows it (Powers' guard stances: the star at that height, an up arrow, a
	 * down arrow or a straight line), at anyone ("everyone fighting period, it should all be one combat system. with
	 * directional readable attacks"), and a blow at a player winds up at least this long (ticks) so that shape stands solid
	 * for it, as a monster's does (Powers' {@code AttackTells.SHAPE_SOLID}, 0.8 s, his 2026-12-11 pick). A red one's star and
	 * shape come out this long before it lands.
	 */
	static final int LINE_SOLID = 16;
	/**
	 * Andy: "the barbarian that approached seemed unable to hit them himself". A spider small enough to squash
	 * ({@link com.jaymoskingdoms.wild.SpiderSquash#squashable}) skitters a block or two in a slow swing's wind-up and was
	 * out of reach when the blow fell, every time. At one the blow comes down at once ({@link #MIN_UPSWING_TICKS}), and
	 * still finds it this much further off (blocks) than the reach (it dies to one blow).
	 */
	static final double SMALL_FOE_SLACK = 1.0;
	/** A pause between swings (ticks), on top of the swing itself. */
	static final int RECOVERY_TICKS = 4;
	/**
	 * (Andy's unarmed picks, 2026-12-18: "NPC fist fighters get vanilla pace too") A bare-handed person's punch: up in this
	 * many ticks, done a tick later, the next this many after (on average: the half ticks carry over, {@link Swing#fistCarry}).
	 * Two and a half in all, twice vanilla's full-strength punch, as players' fists went twice as quick (Andy, 2026-12-22:
	 * "can you double the base fist attack speed?"; it was 2 up and 2 rest, five in all, before). Andy's pick on
	 * the line warning: "Vanilla pace, no line warning": a plain punch comes on no line and shows no star or shape, so a
	 * guard is held, not read punch by punch (a red one still tells as ever).
	 */
	static final int FIST_UPSWING = 1;
	static final float FIST_REST = 0.5F;
	/** The combo starts over after this long without a swing (ticks). */
	static final int COMBO_RESET_TICKS = 40;
	/** Half-width of the arc for a stab (forward box) and for an overhead (vertical plane), in degrees. */
	static final double STAB_HALF_ANGLE = 18.0, OVERHEAD_HALF_ANGLE = 28.0;
	/** (0.7.67) Two-handed weapons sweep this much wider, as they do for players (Powers' TwoHanded). Their reach is the weapon's own. */
	static final double TWO_HANDED_ARC = 1.25;
	/** Most foes one swing can strike. */
	static final int MAX_TARGETS = 5;
	/** A player's base attack speed (attacks a second), before the weapon's modifiers. */
	static final double BASE_ATTACK_SPEED = 4.0;

	/** The sidestep: chance a player's blow is dodged, by role (guards, archers, leaders, barbarians). */
	static final float DODGE_GUARD = 0.15F, DODGE_ARCHER = 0.10F, DODGE_LEADER = 0.25F, DODGE_BARBARIAN = 0.10F;
	/** The sidestep's push (blocks a tick, sideways), a little back, and up; and the wait before another (ticks). */
	static final double DODGE_SIDE = 0.55, DODGE_BACK = 0.2, DODGE_UP = 0.22;
	static final int DODGE_COOLDOWN = 60;
	/**
	 * (Andy's fast-NPC pick r2, 2026-12-18: the quickest moves are for the best fighters) by {@link FightSkill} step: a green
	 * fighter never sidesteps; a trained one's hop is this share of {@link #DODGE_SIDE} (about 7 blocks a second); a master
	 * sidesteps this much more often than its role's chance.
	 */
	static final double DODGE_TRAINED_SHARE = 0.64;
	static final float DODGE_MASTER_MORE = 0.05F;
	/**
	 * The sidestep for the MCA villagers who fight in leather (the Huntsman's rangers, ship crews): their chance. Anyone,
	 * folk or villager, wearing a piece of plate (armour outside {@code #jaymoskingdoms:light_armor}) never sidesteps,
	 * as a player in plate can't slip a blow stepping back.
	 */
	static final float DODGE_LIGHT_VILLAGER = 0.12F;

	/**
	 * (0.7.267) Attack tells: as a swing begins, a glint at the mob's weapon, white for a blow you can parry, red for a
	 * heavy one you can't (a two-handed weapon's, or any at least {@link #HEAVY_DAMAGE} times its weight): dodge or block
	 * those. The tag Jaymo's Powers' guard reads while a heavy blow lands.
	 */
	static final double HEAVY_DAMAGE = 1.4;
	/** (enemy damage balance) When a combo comes round to a heavy move, the chance it's thrown (else a plain one is). */
	static final float HEAVY_PICK_CHANCE = 0.25F;
	/**
	 * Andy (2026-11-24): "armed enemies should [not] attack with unblockables EVERY attack anymore, it should be closer to
	 * 20%". A two-handed weapon's swings, and the plain blows of a heavy hitter ({@link #PLAIN_HEAVY_DAMAGE}), are red only
	 * this share of the time; the rest glint white and can be parried. A one-handed weapon's heavy move is already thrown
	 * only now and then ({@link #HEAVY_PICK_CHANCE}) and stays red when it is.
	 */
	static final float RED_CHANCE = 0.2F;
	/** The red share for a band reading a parrier's guard ({@link FoeLore}): any blow of theirs, this often. */
	static final float READ_RED_CHANCE = 0.35F;
	/**
	 * Andy: "the windup should be longer so players can react". A red swing winds up this much longer than the same swing
	 * would white, at least {@link #RED_MIN_WINDUP} ticks and at most {@link #RED_MAX_WINDUP} (the incoming-blow cue's
	 * longest), unless it was already longer. The whole swing is stretched to fit, so its animation's blow still falls on
	 * the hit; never past {@link #RED_MAX_SWING} ticks.
	 */
	static final double RED_WINDUP_SCALE = 1.6;
	static final int RED_MIN_WINDUP = 18, RED_MAX_WINDUP = 30, RED_MAX_SWING = 80;
	/**
	 * Andy (2026-12-02): "the red glint should appear right before the attack comes out ... not at the beginning. so the
	 * timings can get very unpredictable from skilled players", and "npcs should use EVERYTHING we can". A red swing is
	 * charged as a player's held heavy is: its wind-up is that red one times {@link #RED_CHARGE_LEAST} to
	 * {@link #RED_CHARGE_MOST} (still inside {@link #RED_CHARGE_FLOOR} to {@link #RED_MAX_WINDUP}), with no star as it
	 * starts; the red star and the crosshair cue come {@link #RED_LEAD_LEAST} to {@link #RED_LEAD_MOST} ticks before it
	 * lands ({@link #redTell}).
	 */
	static final double RED_CHARGE_LEAST = 0.75, RED_CHARGE_MOST = 1.3;
	static final int RED_CHARGE_FLOOR = 14, RED_LEAD_LEAST = 5, RED_LEAD_MOST = 8;
	static final int TELL_COLOR = 0xFFFFFF, HEAVY_TELL_COLOR = 0xE02020;
	static final float TELL_SIZE = 1.2F;
	public static final String UNPARRYABLE_TAG = "jaymospowers.unparryable";
	/** Powers' tag on an attacker whose blow a guard can't block, only parry or dodge ({@code Guard.UNBLOCKABLE_TAG}): the yellow tier. */
	public static final String UNBLOCKABLE_TAG = "jaymospowers.unblockable";
	/** The tag Jaymo's Powers reads while a weapon's own swing lands: the blow answers to the weapon's distance, as a player's does. */
	public static final String WEAPON_SWING_TAG = "jaymospowers.weapon_swing";
	/** (0.7.622) Powers' Crowds: a foe waiting its turn in a crowd. */
	public static final String WAITING_TAG = "jaymospowers.waiting_turn";
	/** (0.7.267) A gun's red glint comes this long (ticks) before the shot; an aim not fired this long after goes stale. */
	public static final int GUN_WINDUP = 10, AIM_STALE = 20;
	/**
	 * (0.7.283) A plain blow (fists, or a weapon Better Combat doesn't know) from an MCA villager: it lands this share into
	 * the swing, at least {@link #MIN_UPSWING_TICKS} after its glint; a blow this hard (attack damage) glints red.
	 */
	static final double PLAIN_UPSWING = 0.45, PLAIN_HEAVY_DAMAGE = 10.0;
	/** (0.7.283) The plain blow's animations (Better Combat's own): fists punch, anything else is swung across. */
	static final String PUNCH = "bettercombat:one_handed_punch", UPPERCUT = "bettercombat:one_handed_uppercut_right",
		CUT = "bettercombat:one_handed_slash_horizontal_right";

	/**
	 * Feints (Andy, 2026-12-01: "some npcs should feint too to give them more difficulty"). An experienced fighter
	 * ({@link WeaponForms#experienced}) swinging white at a player draws this share of its swings back
	 * {@link #FEINT_LEAD} ticks before the blow would land, tell and all, and comes again at once with a quicker swing
	 * ({@link #quicken}): a parry raised for the feint has spent its window by then (Powers' guard gives a raise that soon
	 * after a wasted one no parry window). No two feints within {@link #FEINT_GAP} ticks; never a red swing.
	 */
	static final float FEINT_CHANCE = 0.25F;
	/**
	 * (Andy's sprint picks o3, 2026-12-17) A sprint attack's share of its swing before the blow (Powers' sprint clips land
	 * at tick 8 of 20), and the push of the run carrying it in (blocks a tick).
	 */
	static final double SPRINT_UPSWING = 0.4, SPRINT_PUSH = 0.45;
	/**
	 * (Andy's fast-NPC pick r3, 2026-12-18) the run's carry by {@link FightSkill} step: a green fighter swings with no lunge, a
	 * trained one lunges at two thirds, veterans and masters in full.
	 */
	static final double[] SPRINT_PUSH_SHARE = {0.0, 2.0 / 3.0, 1.0, 1.0};

	/** (FightSkill) The share of blows out of a bind a trained fighter or better throws as the bind's technique. */
	static final float BIND_SHARE = 0.5F;
	/** A technique's share of its swing before the blow (Powers' {@code BetterCombatClash} technique peak). */
	static final float BIND_UPSWING = 0.4F;
	static final int FEINT_LEAD = 3, FEINT_GAP = 80;
	/** The animation name a {@link MobSwing} carries to stop the one playing (a feint drawn back). */
	public static final String STOP_ANIMATION = "!stop";

	/** A punishing swing ({@link #quicken}): its share of a swing's usual time, and how long the chance stays open (ticks). */
	static final double QUICK_SWING = 0.7;
	static final int QUICK_WINDOW = 30;
	private static final Identifier COMBO_DAMAGE = JaymosKingdoms.id("combo_damage");
	/** A scythe swing's mowing (ScytheMowing): harder the more foes it caught. */
	private static final Identifier MOW_DAMAGE = JaymosKingdoms.id("mow_damage");
	private static final Identifier SWING_SLOW = JaymosKingdoms.id("swing_slow");

	/** A weapon's moves, read from Better Combat ({@link BetterCombatBridge}) so nothing else touches its classes. */
	/** A pair's string (Powers' DualWield#clip): a cut from each hand, the X cross, the double sweep; and their pace. */
	static final String[] PAIR_CLIPS = {"fiery_dual_pair_slash_vertical", "fiery_dual_pair_slash_vertical", "fiery_dual_pair_cross_vertical",
		"fiery_dual_pair_sweep_horizontal_right"};
	/** (Andy's claw picks, 2026-12-17) A pair of claws' string (Powers' Claws#pairClip): a rake from each hand, a level rake, the double rake. */
	static final String[] CLAW_PAIR_CLIPS = {"fiery_claw_one_handed_rake_down", "fiery_claw_one_handed_rake_down",
		"fiery_claw_one_handed_rake_level_right", "fiery_claw_pair_double_rake"};
	static final double PAIR_UPSWING = 0.5;
	/** A two-blade blow against one blade's (Powers' DualWield#bothShare with an even pair). */
	static final double PAIR_BOTH = 1.08;

	/** Whether {@code held} is a claw with Powers' rakes (Powers' Claws#is: a claw, not a sickle or a kama). */
	static boolean claw(net.minecraft.world.item.ItemStack held) {
		if (!"CLAW".equals(PowersCompat.weaponKind(held))) {
			return false;
		}
		String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
		return !path.contains("sickle") && !path.contains("kama");
	}

	public record Moves(double reach, boolean twoHanded, List<Move> attacks) {
	}

	/**
	 * One attack of a combo: its hitbox ({@code shape}: 0 forward box, 1 vertical plane, 2 horizontal plane), arc
	 * ({@code angle}, degrees), damage multiplier, reach multiplier, upswing (share of the swing before the blow),
	 * movement while swinging, its animation's id and its swing sound (null for none).
	 */
	public record Move(int shape, double angle, double damage, double reachScale, double upswing, double movement,
		@Nullable String animation, @Nullable String sound, float volume, float pitch, float pitchSpread,
		boolean needsShield, boolean needsEmptyOffhand) {
	}

	/** A mob's swing in progress, and its combo. */
	private static final class Swing {
		@Nullable LivingEntity target;
		@Nullable Move move;
		long hitAt = -1, endsAt = -1, lastSwing = -1000;
		/** The pause after this swing before the next (ticks): {@link #RECOVERY_TICKS}, or a punch's {@link #FIST_REST}. */
		int rest = RECOVERY_TICKS;
		/** A bare-handed punch at its quick pace ({@link #FIST_UPSWING}): no line, no tell of its own. */
		boolean fist;
		/** The part of a tick a punch's rest left over ({@link #FIST_REST} goes in halves), for the next. */
		float fistCarry;
		int combo;
		/** (0.7.283) A plain blow ({@link #plainBlow}): one target, no Better Combat move. */
		boolean plain;
		/** This swing is a red one (rolled as it starts): it can't be parried. */
		boolean red;
		/** A red swing's star shows at this game time, just before its blow (-1: none to come). */
		long tellAt = -1;
		/** ({@link Duellists}) Until this game time the next swing is a quick one ({@link #quicken}). */
		long quickUntil;
		/** (st-dodge) This swing is the off hand's blade's, two blades going hand after hand ({@link DualBlades}). */
		boolean offHand;
		/** A feint ({@link #FEINT_CHANCE}): at this game time the swing is drawn back unlanded (-1 none), and when the last was. */
		long feintAt = -1, lastFeint = -1000;
		/** (Hellish Quart picks) The side the last feint stepped to (1 left, -1 right, 0 none): the next swing steps in on the other. */
		int feintStep;
		/** The line this swing's blow comes on (Powers' guard stances, picked as it starts), or {@link Integer#MIN_VALUE} for none. */
		int line = Integer.MIN_VALUE;
		/** How far a plain blow reaches (blocks): a flail's further ({@link #flailBlow}). */
		double reach = BASE_REACH;
		/** A sprint attack, thrown running in (Powers' {@code SprintAttacks}): it lands harder and staggers. */
		boolean sprint;
	}

	private static final Map<Mob, Swing> SWINGS = new WeakHashMap<>();
	private static final Map<LivingEntity, Long> DODGED = new WeakHashMap<>();
	/** (0.7.267) A gunman aiming → when the shot goes (game time). */
	private static final Map<Mob, Long> AIMS = new WeakHashMap<>();

	/**
	 * Server → watchers: play {@code animation} on the mob, stretched over {@code length} ticks; {@code mirror}ed for an off-hand blade's
	 * swing ({@link DualBlades}). With a {@code windup} (ticks to the blow; 0: none), the swing is drawn back to where it
	 * starts and held there till just before the blow instead (Andy's pick t3, 2026-12-22), a {@code heavy} one drawn further.
	 */
	public record MobSwing(int entityId, String animation, int length, float upswing, boolean mirror, int windup, boolean heavy)
		implements CustomPacketPayload {
		public static final Type<MobSwing> TYPE = new Type<>(JaymosKingdoms.id("mob_swing"));
		public static final StreamCodec<RegistryFriendlyByteBuf, MobSwing> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entityId);
				buf.writeUtf(p.animation);
				buf.writeVarInt(p.length);
				buf.writeFloat(p.upswing);
				buf.writeBoolean(p.mirror);
				buf.writeVarInt(p.windup);
				buf.writeBoolean(p.heavy);
			},
			buf -> new MobSwing(buf.readVarInt(), buf.readUtf(256), buf.readVarInt(), buf.readFloat(), buf.readBoolean(), buf.readVarInt(),
				buf.readBoolean()));

		public MobSwing(int entityId, String animation, int length, float upswing) {
			this(entityId, animation, length, upswing, false, 0, false);
		}

		public MobSwing(int entityId, String animation, int length, float upswing, boolean mirror) {
			this(entityId, animation, length, upswing, mirror, 0, false);
		}

		@Override
		public Type<MobSwing> type() {
			return TYPE;
		}
	}

	private MobCombat() {
	}

	/** The packet is always registered (both sides agree with or without Better Combat); the rest only with it. */
	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(MobSwing.TYPE, MobSwing.CODEC);
		if (!ENABLED) {
			return;
		}
		JaymosKingdoms.LOGGER.info("Better Combat is here: humanoid mobs fight with its weapon moves");
		ServerTickEvents.END_SERVER_TICK.register(MobCombat::tick);
		StreetBoxers.register();
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(MobCombat::allowDamage);
	}

	/** Whether this mob fights Better Combat's way: a humanoid with a weapon Better Combat knows. */
	public static boolean handles(Mob mob) {
		if (!ENABLED || !humanoid(mob)) {
			return false;
		}
		if (mob instanceof Folk folk && (!folk.combatant() || folk.role() == Folk.ARCHER)) {
			return false;
		}
		// ((Andy 2026-12-16, w11) and a flail, which Better Combat need not know: its own blow, flailBlow)
		return BetterCombatBridge.moves(mob.getMainHandItem()) != null || Arsenal.flail(mob.getMainHandItem());
	}

	/**
	 * (Powers' {@code HitClips}, Andy's Spirit of Fight pick h2, 2026-12-18) Plays the heavy hit clip {@code clip} on
	 * {@code body}, stretched over {@code length} ticks, for everyone watching, as its swings are drawn: only on the humanoids
	 * drawn with Better Combat's clips ({@link #humanoid}). True if it was sent.
	 */
	public static boolean hitClip(net.minecraft.world.entity.LivingEntity body, String clip, int length) {
		if (!(body instanceof Mob mob) || !humanoid(mob) || !(mob.level() instanceof net.minecraft.server.level.ServerLevel)) {
			return false;
		}
		MobSwing packet = new MobSwing(mob.getId(), clip, Math.max(1, length), 0.5F);
		for (ServerPlayer player : PlayerLookup.tracking(mob)) {
			if (ServerPlayNetworking.canSend(player, MobSwing.TYPE)) {
				ServerPlayNetworking.send(player, packet);
			}
		}
		return true;
	}

	/**
	 * Humanoid melee mobs that can carry a weapon: our folk, zombies (and their kin), illagers, skeletons, piglins, and
	 * (0.7.283) MCA's villagers (guards, crews, rulers, the gifted, brawlers), whose own melee task hands its blows over in
	 * {@code McaMeleeSwingMixin}.
	 */
	public static boolean humanoid(Mob mob) {
		return mob instanceof Folk || mob instanceof Zombie || mob instanceof AbstractIllager || mob instanceof AbstractSkeleton
			|| mob instanceof AbstractPiglin || McaCompat.isMca(mob) || WithinOpponents.figure(mob);
	}

	/**
	 * Andy (2026-11-24): "can you make npcs that attack with two handed weapons use both hands? especially the zombies,
	 * that would give the slower swing more sense". The pose a humanoid ({@link #humanoid}) holds its two-handed weapon in
	 * between swings, both hands on it, as a player holds it (Better Combat's pose for that weapon): the client's
	 * {@code MobAnimations} lays it over the model while no swing plays (the swings themselves are already two-handed).
	 * Null when it doesn't hold one, or isn't standing (lying downed, sleeping, swimming).
	 * <p>
	 * (2026-12-09) Andy, of a realm's guard on the life story's realm cards ("hand clipping and broken spear idle"): the
	 * guard held a spear and a shield, and this hold took both arms: the shield arm came across the body onto the shaft, its
	 * hand through the shield, and the spear hung point-down from a hand the pose had lowered (the hold turns the weapon with
	 * the arm only, not with the pose's own item bones). Now nothing is held in both hands while the other hand holds
	 * something (a shield, a torch: there's no hand free for it), and the game's spears keep the game's own held-out pose
	 * (Andy, 2026-11-28: "revert the spear's vanilla functionality ... animated held out like before"; Powers'
	 * {@code ArmedPose#heldOut}).
	 */
	public static @Nullable String holdPose(Mob mob) {
		if (!ENABLED || !mob.isAlive() || mob.getPose() != net.minecraft.world.entity.Pose.STANDING
			&& mob.getPose() != net.minecraft.world.entity.Pose.CROUCHING || !humanoid(mob)
			|| PowersCompat.sheathed(mob) || !(mob instanceof Zombie) && PowersCompat.fightingStance(mob)
			|| !mob.getOffhandItem().isEmpty() || mob.getMainHandItem().is(net.minecraft.tags.ItemTags.SPEARS)) {
			return null;
		}
		return BetterCombatBridge.holdPose(mob.getMainHandItem());
	}

	/**
	 * Called every tick its melee goal would attack ({@code MeleeAttackGoal.checkAndPerformAttack}, which then does
	 * nothing more): starts the next swing of the combo when the target is in reach and the last swing is over.
	 */
	public static void attackTick(Mob mob, LivingEntity target) {
		Duellists.engaged(mob, target);
		// ((0.7.622) one waiting its turn in a crowd holds its blow: Powers' Crowds, and a fight among people, Turns)
		if (!(mob.level() instanceof ServerLevel level) || mob.entityTags().contains(WAITING_TAG) || Turns.waiting(mob) || FightStances.breathing(mob)) {
			return;
		}
		if (Arsenal.flail(mob.getMainHandItem())) {
			flailBlow(level, mob, target);
			return;
		}
		Moves moves = BetterCombatBridge.moves(mob.getMainHandItem());
		if (moves == null || moves.attacks().isEmpty()) {
			return;
		}
		// ((st-dodge) two blades go hand after hand: the off hand's turn swings its own blade's moves, if Better Combat knows it;
		// else a plain blow of the off arm's)
		boolean offHand = false;
		if (DualBlades.offNext(mob)) {
			Moves off = BetterCombatBridge.moves(mob.getOffhandItem());
			if (off == null || off.attacks().isEmpty()) {
				plainBlow(mob, target);
				return;
			}
			moves = off;
			offHand = true;
		}
		long now = level.getGameTime();
		Swing swing = SWINGS.computeIfAbsent(mob, m -> new Swing());
		// ((fighting AI patch 3, ml-crit) and never sooner than its weapon's full charge after the last: no spam)
		if (now < swing.endsAt + swing.rest || swing.hitAt >= 0 || !Blows.charged(mob, now - swing.lastSwing)) {
			return;
		}
		// (a training partner repeating one attack: the same move each time, TrainingPartners)
		boolean repeating = TrainingPartners.repeating(mob);
		if (now - swing.endsAt > COMBO_RESET_TICKS || repeating) {
			swing.combo = 0;
		}
		ItemStack weapon = offHand ? mob.getOffhandItem() : mob.getMainHandItem();
		Move move = pick(mob, moves, weapon, swing.combo);
		move = aimed(mob, target, moves, weapon, swing.combo, move, offHand);
		double reach = moves.reach() * move.reachScale();
		if (gap(mob, target) > reach * START_REACH_SHARE || !mob.getSensing().hasLineOfSight(target)) {
			return;
		}
		// (Andy, 2026-12-17) an archer up close swipes with the bow once or twice, then draws its sidearm (CloseBows)
		if (!offHand && CloseBows.drawsInstead(level, mob, target, now)) {
			return;
		}
		start(level, mob, target, moves, move, TrainingPartners.red(mob, !repeating && red(mob, moves, weapon, move)), swing, now, offHand);
		// (ml-crit) a heavy weapon's blow may be timed to fall from a jump
		Blows.plan(mob, target, swing.hitAt, now);
	}

	/**
	 * Starts {@code move} at {@code target}: the tell, the wind-up, the slow, and the animation for those watching. A
	 * {@code red} swing winds up longer ({@link #redLength}).
	 */
	private static void start(ServerLevel level, Mob mob, LivingEntity target, Moves moves, Move move, boolean red, Swing swing, long now, boolean offHand) {
		int length = swingTicks(mob);
		// (Andy's KingdomCome pick n2) every blow costs it a little wind, a red one more (NpcStamina); a tired one still swings
		NpcStamina.spend(mob, red ? NpcStamina.RED_BLOW_COST : NpcStamina.BLOW_COST);
		// (FightSkill) a fighter who knows its weapon answers a bind with the manuals' technique (Powers' Bind), drawn
		// whole-body and landing a little harder: trained and up, half the time
		// (a Within opponent throwing your string throws its swings as set: no technique in their place)
		boolean scripted = WithinOpponents.scripted(mob);
		String technique = !red && !scripted && FightSkill.atLeast(mob, FightSkill.TRAINED) && mob.getRandom().nextFloat() < BIND_SHARE
			? PowersCompat.bindTechnique(mob) : null;
		if (technique != null) {
			move = new Move(move.shape(), move.angle(), move.damage() * PowersCompat.bindBonus(), move.reachScale(), BIND_UPSWING,
				move.movement(), JaymosKingdoms.MOD_ID + ":" + technique, move.sound(), move.volume(), move.pitch(), move.pitchSpread(),
				move.needsShield(), move.needsEmptyOffhand());
			offHand = false;
		}
		// (Andy's sprint picks o3, 2026-12-17) running in at its foe, the first blow is its weapon's sprint attack (Powers'
		// SprintAttacks): that clip, a quarter harder, and it staggers what it lands on
		String sprint = technique == null && !red && !scripted && !offHand && swing.combo == 0 ? PowersCompat.sprintClip(mob) : null;
		swing.sprint = sprint != null;
		if (sprint != null) {
			move = new Move(move.shape(), move.angle(), move.damage() * PowersCompat.sprintHarder(), move.reachScale(), SPRINT_UPSWING,
				move.movement(), sprint, move.sound(), move.volume(), move.pitch(), move.pitchSpread(), move.needsShield(),
				move.needsEmptyOffhand());
			sprintCarry(mob, target);
		}
		// (Andy's Spirit of Fight pick m9, 2026-12-18) a vindicator swings its own three blows, drawn on its own rig: the running
		// blow coming in at a run, the counter swing just after it was struck, the swipe otherwise; never quicker than their
		// clips' own pace allows
		String vindicator = technique == null && !scripted && !offHand && mob.getType() == net.minecraft.world.entity.EntityTypes.VINDICATOR
			? vindicatorBlow(mob, sprint != null) : null;
		if (vindicator != null) {
			int at = vindicatorAt(vindicator);
			move = new Move(move.shape(), move.angle(), move.damage(), move.reachScale(), VINDICATOR_UPSWING[at], move.movement(),
				vindicator, move.sound(), move.volume(), move.pitch(), move.pitchSpread(), move.needsShield(), move.needsEmptyOffhand());
			length = Math.max(length, VINDICATOR_LEAST[at]);
		}
		// (2026-12-17) two blades swing a pair's string, as a player's (Powers' DualWield): a cut from each hand in turn, then
		// the X cross with both, then the double sweep with both, landing for both blades
		if (technique == null && sprint == null && !scripted && !red && DualBlades.dual(mob)) {
			// (a claw in each hand rakes hand about to the double rake instead)
			boolean claws = claw(mob.getMainHandItem()) && claw(mob.getOffhandItem());
			String[] clips = claws ? CLAW_PAIR_CLIPS : PAIR_CLIPS;
			int place = Math.floorMod(swing.combo, clips.length);
			boolean together = claws ? place == clips.length - 1 : place >= 2;
			offHand = !together && offHand;
			move = new Move(move.shape(), move.angle(), move.damage() * (together ? PAIR_BOTH : 1.0), move.reachScale(), PAIR_UPSWING,
				move.movement(), JaymosKingdoms.MOD_ID + ":" + clips[place], move.sound(), move.volume(), move.pitch(),
				move.pitchSpread(), move.needsShield(), move.needsEmptyOffhand());
		}
		boolean both = NpcGrip.twoHanded(mob), one = !both && NpcGrip.oneHanded(mob);
		if (!offHand && (both || one)) {
			// (FightSkill) a master in the other grip: a one-hander in both hands swings slower and harder, a great weapon in one
			// hand quicker and lighter, as a player's grip (Powers' Grip)
			length = Math.max(MIN_SWING_TICKS, Math.round(length * (both ? NpcGrip.TWO_PACE : NpcGrip.ONE_PACE)));
			move = new Move(move.shape(), move.angle(), move.damage() * (both ? NpcGrip.TWO_DAMAGE : NpcGrip.ONE_DAMAGE), move.reachScale(), move.upswing(),
				move.movement(), move.animation(), move.sound(), move.volume(), move.pitch(), move.pitchSpread(), move.needsShield(),
				move.needsEmptyOffhand());
		}
		if (com.jaymoskingdoms.player.gear.GearDemands.shortNow(mob)) {
			// (weapon requirements) short of what its weapon asks: it swings it slower (its blows land lighter in GearDemands.dealt)
			length = Math.round(length * WeaponNeeds.SHORT_PACE);
		}
		if (swing.feintStep != 0) {
			// (Hellish Quart picks) the feint step: after stepping aside with the feint, in on the other side with the real blow
			if (now < swing.quickUntil) {
				feintStep(mob, target, -swing.feintStep, true);
			}
			swing.feintStep = 0;
		}
		if (now < swing.quickUntil) {
			// (Duellists) a punishing swing comes quicker
			length = Math.max(MIN_SWING_TICKS, (int) Math.round(length * QUICK_SWING));
			swing.quickUntil = 0;
		}
		if (red && !small(target)) {
			length = redLength(length, move.upswing(), mob);
		}
		int natural = length;
		length = slowed(length, red, target);
		length = lined(length, move.upswing(), target);
		int upswing = small(target) ? MIN_UPSWING_TICKS : Math.max(MIN_UPSWING_TICKS, (int) Math.round(length * move.upswing()));
		// (a swing stretched for its line keeps its own recovery: only the wind-up is longer)
		int recovery = natural - (small(target) ? MIN_UPSWING_TICKS : Math.max(MIN_UPSWING_TICKS, (int) Math.round(natural * move.upswing())));
		swing.target = target;
		swing.move = move;
		swing.plain = false;
		swing.red = red;
		swing.offHand = offHand;
		swing.hitAt = now + Math.min(upswing, length - 1);
		swing.feintAt = -1;
		if (!red && target instanceof Player && swing.hitAt - now > FEINT_LEAD + 1 && now - swing.lastFeint > FEINT_GAP
			&& mob.getRandom().nextFloat() < (FightStances.person(mob) || WithinOpponents.figure(mob) ? FightSkill.feintChance(mob)
				: WeaponForms.experienced(mob) ? FEINT_CHANCE : 0.0F)) {
			swing.feintAt = swing.hitAt - FEINT_LEAD;
		}
		swing.fist = false;
		// (the Within's opponent: the left version of a swing you set is thrown mirrored, WithinOpponents)
		boolean mirrored = scripted && WithinOpponents.thrown(mob);
		// (Andy's pick t1, 2026-12-22) the blow's line and side are read off the swing it throws, as drawn
		redTell(level, mob, target, red, swing, now, move.animation(), offHand || mirrored);
		// (Andy's pick m1, 2026-12-16) a swing a player learns tells Powers' ledger as it starts, so seeing it land, blocking
		// it and stopping it count toward it (Learning)
		if (offered(offHand ? mob.getOffhandItem() : mob.getMainHandItem(), move.animation())) {
			PowersCompat.learnThrown(mob, "swing:" + move.animation(), (int) (swing.hitAt - now));
		}
		// (st-dodge) a bandit or assassin who sees it coming may roll out of it
		NpcDodge.incoming(target, mob, (int) (swing.hitAt - now));
		swing.endsAt = length > natural ? Math.min(now + length, swing.hitAt + Math.max(1, recovery)) : now + length;
		swing.lastSwing = now;
		swing.rest = RECOVERY_TICKS;
		swing.combo++;
		// Fiery Combat owns the shared slowdown when Powers is present; otherwise the move's own modifier remains.
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (!PowersCompat.fieryGrounded(mob, length) && speed != null && move.movement() < 1.0) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(SWING_SLOW, move.movement() - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		// watchers see the swing: Better Combat's animation where their client can play it, vanilla's arm swing otherwise
		if (move.animation() != null) {
			// (2026-12-17) a stock swing drawn as Powers' hand-keyed one of its shape (Powers' StockSwings)
			String drawn = PowersCompat.stockSwing(mob, offHand ? mob.getOffhandItem() : mob.getMainHandItem(), move.animation(), move.upswing());
			// (Andy's pick t3, 2026-12-22) drawn back to where the swing starts and held there till the blow
			MobSwing packet = new MobSwing(mob.getId(), drawn, length, (float) move.upswing(), offHand || mirrored, (int) (swing.hitAt - now), red);
			for (ServerPlayer player : PlayerLookup.tracking(mob)) {
				if (ServerPlayNetworking.canSend(player, MobSwing.TYPE)) {
					ServerPlayNetworking.send(player, packet);
				}
			}
		} else {
			mob.swingForAttack(offHand ? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND);
		}
		mob.setAggressive(true);
	}

	/** (m9) The vindicator's blows (Spirit of Fight's clips, converted by {@code tools/sof_clips.py}): swipe, counter, running. */
	static final String[] VINDICATOR_BLOWS = {JaymosKingdoms.MOD_ID + ":sof_vindicator_swipe", JaymosKingdoms.MOD_ID + ":sof_vindicator_counter",
		JaymosKingdoms.MOD_ID + ":sof_vindicator_sprint"};
	/** Where each lands (share of the clip: the axe's fall, read off the right arm's keys) and the fewest ticks it is drawn over (3/4 of its own length). */
	static final double[] VINDICATOR_UPSWING = {0.48, 0.51, 0.44};
	static final int[] VINDICATOR_LEAST = {18, 33, 26};
	/** How soon after being struck a vindicator answers with the counter swing (ticks). */
	static final int VINDICATOR_COUNTER_TICKS = 30;

	/** Which of its blows a vindicator swings now. */
	static String vindicatorBlow(Mob mob, boolean running) {
		if (running) {
			return VINDICATOR_BLOWS[2];
		}
		boolean struck = mob.getLastHurtByMob() != null && mob.tickCount - mob.getLastHurtByMobTimestamp() < VINDICATOR_COUNTER_TICKS;
		return VINDICATOR_BLOWS[struck ? 1 : 0];
	}

	private static int vindicatorAt(String clip) {
		for (int i = 0; i < VINDICATOR_BLOWS.length; i++) {
			if (VINDICATOR_BLOWS[i].equals(clip)) {
				return i;
			}
		}
		return 0;
	}

	/**
	 * A closing blow ({@link Duellists}): the weapon's heaviest move this mob knows, started now from out of reach (the
	 * leap that follows carries it in; the blow still only lands on what is in reach when it falls). False if the mob
	 * is mid-swing, waiting its turn or has no moves.
	 */
	public static boolean lunge(Mob mob, LivingEntity target) {
		if (!(mob.level() instanceof ServerLevel level) || mob.entityTags().contains(WAITING_TAG) || !handles(mob) || FightStances.breathing(mob)) {
			return false;
		}
		Moves moves = BetterCombatBridge.moves(mob.getMainHandItem());
		if (moves == null || moves.attacks().isEmpty()) {
			return false;
		}
		long now = level.getGameTime();
		Swing swing = SWINGS.computeIfAbsent(mob, m -> new Swing());
		if (now < swing.endsAt + swing.rest || swing.hitAt >= 0 || !Blows.charged(mob, now - swing.lastSwing)) {
			return false;
		}
		Move heaviest = pick(mob, moves, mob.getMainHandItem(), 0);
		for (int i = 1; i < moves.attacks().size(); i++) {
			Move other = pick(mob, moves, mob.getMainHandItem(), i);
			if (other.damage() > heaviest.damage()) {
				heaviest = other;
			}
		}
		swing.combo = 0;
		// (the closing blow is rare already: red whenever its move is heavy)
		start(level, mob, target, moves, heaviest, heavy(moves, heaviest), swing, now, false);
		return true;
	}

	/** ({@link Duellists}) Its next swing, if it starts within {@link #QUICK_WINDOW} ticks, takes {@link #QUICK_SWING} of the time. */
	public static void quicken(Mob mob) {
		SWINGS.computeIfAbsent(mob, m -> new Swing()).quickUntil = mob.level().getGameTime() + QUICK_WINDOW;
	}

	/**
	 * (0.7.283) Andy: "it doesnt seem like MCA villagers have animations when attacking". An MCA villager's blow that
	 * isn't a Better Combat move (fists, or a weapon it doesn't know) still winds up like one: the glint, an animation
	 * watchers see (a punch or uppercut barehanded, a cut with anything else), and the blow a moment later if the target
	 * is still in reach and sight. Called every tick its melee task would strike; does nothing mid-swing.
	 */
	public static void plainBlow(Mob mob, LivingEntity target) {
		Duellists.engaged(mob, target);
		// ((0.7.622) one waiting its turn in a crowd holds its blow: Powers' Crowds, and a fight among people, Turns)
		if (!(mob.level() instanceof ServerLevel level) || mob.entityTags().contains(WAITING_TAG) || Turns.waiting(mob) || FightStances.breathing(mob)) {
			return;
		}
		long now = level.getGameTime();
		Swing swing = SWINGS.computeIfAbsent(mob, m -> new Swing());
		if (now < swing.endsAt + swing.rest || swing.hitAt >= 0 || !Blows.charged(mob, now - swing.lastSwing)) {
			return;
		}
		// (a training partner repeating one attack: the same blow each time, never red, TrainingPartners)
		boolean repeating = TrainingPartners.repeating(mob);
		if (now - swing.endsAt > COMBO_RESET_TICKS || repeating) {
			swing.combo = 0;
		}
		// (0.7.577) only at a foe in reach and sight, as a Better Combat swing starts (attackTick): MCA's melee task asks
		// from further off, so a guard after someone beyond a nearer body (Jung's clip: "Trespasser!" at him past a
		// skeleton) swung at the air over and over, glinting and whiffing, and never landed a blow
		if (gap(mob, target) > BASE_REACH * START_REACH_SHARE && !mob.isWithinMeleeAttackRange(target) || !mob.getSensing().hasLineOfSight(target)) {
			return;
		}
		// (Andy, 2026-12-17: "an archer should switch to a secondary weapon if fighting close like this, only one or two bow
		// swipes for distance") a bow in hand swipes once or twice, then the sidearm comes out and this blow waits for it
		if (CloseBows.drawsInstead(level, mob, target, now)) {
			return;
		}
		// (Andy's bow picks n1, 2026-12-18) a bow's swipe is Spirit of Fight's limb jab, then its kick, at their pace or slower
		String bowSwipe = CloseBows.swipeClip(mob);
		double share = bowSwipe != null ? CloseBows.swipeUpswing(bowSwipe) : PLAIN_UPSWING;
		boolean red = TrainingPartners.red(mob, !repeating && (plainHeavy(mob) || FoeLore.reading(mob)) && mob.getRandom().nextFloat() < redChance(mob));
		int length = swingTicks(mob);
		if (bowSwipe != null) {
			length = Math.max(length, CloseBows.swipeLeast(bowSwipe));
		}
		if (red && !small(target)) {
			length = redLength(length, share, mob);
		}
		int natural = length;
		length = slowed(length, red, target);
		length = lined(length, share, target);
		int upswing = small(target) ? MIN_UPSWING_TICKS : Math.max(MIN_UPSWING_TICKS, (int) Math.round(length * share));
		int recovery = natural - (small(target) ? MIN_UPSWING_TICKS : Math.max(MIN_UPSWING_TICKS, (int) Math.round(natural * share)));
		swing.rest = RECOVERY_TICKS;
		swing.fist = !red && !repeating && mob.getMainHandItem().isEmpty();
		if (swing.fist) {
			// (Andy, 2026-12-18) bare fists at their own quick pace (twice vanilla's since 2026-12-22), on no line (a lesson's
			// slow steps still slow a trainer down)
			float lesson = TrainingPartners.pace(mob);
			upswing = Math.max(1, Math.round(FIST_UPSWING * lesson));
			length = natural = upswing + 1;
			recovery = 1;
			float rest = FIST_REST * lesson + swing.fistCarry;
			swing.rest = (int) rest;
			swing.fistCarry = Mth.clamp(rest - swing.rest, 0.0F, 1.0F);
		}
		// ((st-dodge) two blades go hand after hand: the off hand's turn is the game's off-arm swing)
		boolean offHand = DualBlades.offNext(mob);
		// (Andy's sprint picks o3) running in bare-handed: the first blow is a fist's sprint attack (Powers' SprintAttacks)
		String sprint = !red && !repeating && !offHand && swing.combo == 0 && mob.getMainHandItem().isEmpty() ? PowersCompat.sprintClip(mob) : null;
		swing.sprint = sprint != null;
		swing.target = target;
		swing.move = null;
		swing.plain = true;
		swing.reach = BASE_REACH;
		swing.red = red;
		swing.offHand = offHand;
		swing.hitAt = now + Math.min(upswing, length - 1);
		String animation = sprint != null ? sprint : bowSwipe != null ? bowSwipe : mob.getMainHandItem().isEmpty() ? (swing.combo % 3 == 2 ? UPPERCUT : PUNCH) : CUT;
		// (Andy's pick t1, 2026-12-22) on the line and from the side of the swing it throws
		redTell(level, mob, target, red, swing, now, animation, offHand);
		// (st-dodge) a bandit or assassin who sees it coming may roll out of it
		NpcDodge.incoming(target, mob, (int) (swing.hitAt - now));
		swing.endsAt = length > natural ? Math.min(now + length, swing.hitAt + Math.max(1, recovery)) : now + length;
		swing.lastSwing = now;
		PowersCompat.fieryGrounded(mob, length);
		swing.combo++;
		if (sprint != null) {
			sprintCarry(mob, target);
		} else if (!offHand && StreetBoxers.boxes(mob)) {
			// (Andy's pick m4, 2026-12-16) bare-handed, a person boxes in its style: Powers' boxing poses draw the punch
			StreetBoxers.punch(mob, (int) (swing.hitAt - now));
			mob.setAggressive(true);
			return;
		}
		// (Andy's pick t3) a weapon's cut is drawn back and held till the blow; a punch goes at its own quick pace
		MobSwing packet = new MobSwing(mob.getId(), animation, length, (float) (sprint != null ? SPRINT_UPSWING : share), false,
			swing.fist ? 0 : (int) (swing.hitAt - now), red);
		boolean animated = false;
		for (ServerPlayer player : offHand ? List.<ServerPlayer>of() : PlayerLookup.tracking(mob)) {
			if (ServerPlayNetworking.canSend(player, MobSwing.TYPE)) {
				ServerPlayNetworking.send(player, packet);
				animated = true;
			}
		}
		if (!animated) {
			mob.swingForAttack(offHand ? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND);
		}
		mob.setAggressive(true);
	}

	/** (w11) A flail's whirl is this share of its blow, the slam the rest; at least this long (ticks); it reaches this far (blocks). */
	static final double FLAIL_UPSWING = 0.6, FLAIL_REACH = 3.6;
	static final int FLAIL_LEAST = 24;
	/** The flail comes down on its one foe as Better Combat's one-handed slam. */
	public static final String SLAM = "bettercombat:one_handed_slam";

	/**
	 * Andy (2026-12-16, pick w11: "it should be a single target attack"): a fighter with Balkon's flail whirls it overhead and brings it
	 * down on its one foe, as a player's flail is whirled and let fall ({@code Lash}) but plain: one target, no sweep. The whirl is the
	 * wind-up ({@link #FLAIL_UPSWING} of a blow {@link #FLAIL_LEAST} ticks at least), always on the high line (Powers' guard
	 * stances: an overhead blow, guarded high), its star and the incoming cue for the one it's at as any blow's; Powers draws the chain
	 * and ball whirling and falling ({@link PowersCompat#npcFlail}). A heavy one now and then is red, as any blow.
	 */
	static void flailBlow(ServerLevel level, Mob mob, LivingEntity target) {
		long now = level.getGameTime();
		Swing swing = SWINGS.computeIfAbsent(mob, m -> new Swing());
		if (now < swing.endsAt + swing.rest || swing.hitAt >= 0 || !Blows.charged(mob, now - swing.lastSwing)) {
			return;
		}
		boolean repeating = TrainingPartners.repeating(mob);
		if (gap(mob, target) > FLAIL_REACH * START_REACH_SHARE && !mob.isWithinMeleeAttackRange(target) || !mob.getSensing().hasLineOfSight(target)) {
			return;
		}
		boolean red = TrainingPartners.red(mob, !repeating && mob.getRandom().nextFloat() < redChance(mob));
		int length = Math.max(FLAIL_LEAST, swingTicks(mob));
		if (red && !small(target)) {
			length = redLength(length, FLAIL_UPSWING, mob);
		}
		int natural = length;
		length = lined(length, FLAIL_UPSWING, target);
		int upswing = Math.max(MIN_UPSWING_TICKS, (int) Math.round(length * FLAIL_UPSWING));
		int recovery = natural - Math.max(MIN_UPSWING_TICKS, (int) Math.round(natural * FLAIL_UPSWING));
		swing.target = target;
		swing.move = null;
		swing.plain = true;
		swing.reach = FLAIL_REACH;
		swing.red = red;
		swing.offHand = false;
		swing.hitAt = now + Math.min(upswing, length - 1);
		// (overhead, always: the line is the weapon's, not picked)
		swing.line = lines(target) && PowersCompat.aimLine(mob, FLAIL_LINE, swing.hitAt + 2) ? FLAIL_LINE : Integer.MIN_VALUE;
		swing.fist = false;
		tellLead(level, mob, target, red, swing, now);
		NpcDodge.incoming(target, mob, (int) (swing.hitAt - now));
		swing.endsAt = length > natural ? Math.min(now + length, swing.hitAt + Math.max(1, recovery)) : now + length;
		swing.lastSwing = now;
		swing.rest = RECOVERY_TICKS;
		swing.combo++;
		PowersCompat.fieryGrounded(mob, length);
		PowersCompat.npcFlail(mob, now, swing.hitAt, target.getId());
		MobSwing packet = new MobSwing(mob.getId(), SLAM, length, (float) FLAIL_UPSWING, false, (int) (swing.hitAt - now), red);
		boolean animated = false;
		for (ServerPlayer player : PlayerLookup.tracking(mob)) {
			if (ServerPlayNetworking.canSend(player, MobSwing.TYPE)) {
				ServerPlayNetworking.send(player, packet);
				animated = true;
			}
		}
		if (!animated) {
			mob.swingForAttack(net.minecraft.world.InteractionHand.MAIN_HAND);
		}
		mob.setAggressive(true);
	}

	/** Powers' high line (its guard stances' {@code HIGH}): a flail's blow always comes from overhead. */
	static final int FLAIL_LINE = 1;

	/** (0.7.283) A plain blow too heavy to parry. */
	static boolean plainHeavy(Mob mob) {
		AttributeInstance damage = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		return damage != null && damage.getValue() >= PLAIN_HEAVY_DAMAGE;
	}

	/** (0.7.283) The plain blow lands on its one target, if it's still in reach and sight; a miss is heard. */
	private static void plainStrike(ServerLevel level, Mob mob, @Nullable LivingEntity target, boolean heavy, boolean offHand, double reach,
		boolean sprint) {
		Blows.blown(mob);
		// ((st-dodge) the blow is this hand's: an off hand's strikes with its own blade, DualBlades)
		DualBlades.swung(mob, offHand);
		// ((st-dodge) a bandit or assassin who rolled out of it is missed)
		if (target != null && NpcDodge.dodged(target, mob)) {
			target = null;
		}
		if (target == null || !target.isAlive() || target.level() != level
			|| gap(mob, target) > reach + 0.25 + slack(target) && !mob.isWithinMeleeAttackRange(target) || !mob.getSensing().hasLineOfSight(target)) {
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, mob.getSoundSource(), 0.6F, 0.8F);
			// (Andy's pick a1, 2026-12-17) a swing that misses leaves it open for a moment (Powers' OpenLines)
			PowersCompat.whiffed(mob);
			if (heavy) {
				// (Andy's Kingdom Come pick t2) a red that found nobody: a lesson's step out of it
				TrainingPartners.redMissed(mob);
			}
			return;
		}
		if (heavy) {
			mob.addTag(UNPARRYABLE_TAG);
		}
		AttributeInstance damage = sprint ? mob.getAttribute(Attributes.ATTACK_DAMAGE) : null;
		if (damage != null) {
			// (a sprint attack lands a quarter harder, Powers' SprintAttacks)
			damage.addOrUpdateTransientModifier(new AttributeModifier(COMBO_DAMAGE, PowersCompat.sprintHarder() - 1.0,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		try {
			boolean landed = mob.doHurtTarget(level, target);
			// (a bow swipe shoves its foe back, for room to shoot: CloseBows)
			if (landed && !offHand) {
				CloseBows.landed(level, mob, target);
			}
			// (Andy's pick m4) a boxer's punch landing is seen by everyone watching, toward its style
			if (landed && !offHand && StreetBoxers.boxing(mob)) {
				StreetBoxers.landed(level, mob, target);
			}
			if (landed && sprint) {
				PowersCompat.sprintLanded(mob, target);
			}
		} finally {
			if (damage != null) {
				damage.removeModifier(COMBO_DAMAGE);
			}
			if (heavy) {
				mob.removeTag(UNPARRYABLE_TAG);
			}
		}
	}

	/** A sprint attack's run carries {@code mob} on at {@code target} ({@link #SPRINT_PUSH}), stopping short of it. */
	private static void sprintCarry(Mob mob, LivingEntity target) {
		Vec3 to = new Vec3(target.getX() - mob.getX(), 0.0, target.getZ() - mob.getZ());
		double room = to.length() - mob.getBbWidth() * 0.5 - target.getBbWidth() * 0.5 - 0.6;
		if (room <= 0.0 || to.lengthSqr() < 1.0E-4) {
			return;
		}
		double share = SPRINT_PUSH_SHARE[FightSkill.of(mob)];
		if (share <= 0.0) {
			return;
		}
		Vec3 push = to.normalize().scale(Math.min(SPRINT_PUSH * share, room * 0.5));
		mob.setDeltaMovement(push.x, mob.getDeltaMovement().y, push.z);
		mob.syncVelocity = true;
	}

	/** (0.7.267) A blow too heavy to parry. */
	static boolean heavy(Moves moves, Move move) {
		return moves.twoHanded() || move.damage() >= HEAVY_DAMAGE;
	}

	/**
	 * Whether this swing of {@code move} is red ({@link #RED_CHANCE}): a one-handed weapon's heavy move, which {@link #pick}
	 * throws only now and then, always is; a two-handed weapon's swing (every one heavy), or a heavy move with nothing
	 * plainer to swap for, only by the roll. A band reading a parrier ({@link FoeLore}) rolls on any swing, more often.
	 */
	static boolean red(Mob mob, Moves moves, ItemStack weapon, Move move) {
		boolean heavy = heavy(moves, move);
		if (heavy && !moves.twoHanded() && usable(mob, moves, weapon).stream().anyMatch(other -> !heavy(moves, other))) {
			return true;
		}
		return (heavy || FoeLore.reading(mob)) && mob.getRandom().nextFloat() < redChance(mob);
	}

	/** The share of {@code mob}'s heavy swings that are red. */
	static float redChance(Mob mob) {
		return FoeLore.reading(mob) ? READ_RED_CHANCE : RED_CHANCE;
	}

	/**
	 * A red swing's length: {@code length} stretched so its wind-up ({@code share} of it) is {@link #RED_WINDUP_SCALE}
	 * longer, inside {@link #RED_MIN_WINDUP} to {@link #RED_MAX_WINDUP} ticks (never shorter than it was), then charged
	 * for longer or shorter by {@code mob}'s roll ({@link #RED_CHARGE_LEAST} to {@link #RED_CHARGE_MOST}).
	 */
	static int redLength(int length, double share, Mob mob) {
		double at = Math.max(share, 0.1);
		int windup = (int) Math.round(length * at);
		int wanted = Math.max(windup, Math.min(RED_MAX_WINDUP, Math.max(RED_MIN_WINDUP, (int) Math.round(windup * RED_WINDUP_SCALE))));
		double charge = RED_CHARGE_LEAST + mob.getRandom().nextDouble() * (RED_CHARGE_MOST - RED_CHARGE_LEAST);
		// (never shorter than the white swing's own wind-up)
		wanted = Mth.clamp((int) Math.round(wanted * charge), Math.min(wanted, Math.max(windup, RED_CHARGE_FLOOR)), Math.max(wanted, RED_MAX_WINDUP));
		return Math.max(length, Math.min(RED_MAX_SWING, (int) Math.ceil(wanted / at)));
	}

	/**
	 * A swing's tell as it starts: a white one's star and cue now; a red one's held back till {@link #RED_LEAD_LEAST} to
	 * {@link #RED_LEAD_MOST} ticks before its blow (the tick shows it), or now if the blow is that close already.
	 */
	private static void redTell(ServerLevel level, Mob mob, LivingEntity target, boolean red, Swing swing, long now,
		@Nullable String animation, boolean mirrored) {
		// (Andy, 2026-12-15) the blow's line is picked now and kept till it lands, so what it shows is true; (Andy's pick t1,
		// 2026-12-22) it's the line of the swing it throws ({@code animation}, mirrored for an off hand's), and so is its side
		swing.line = !lines(target) || swing.fist ? Integer.MIN_VALUE
			: animation != null ? PowersCompat.lineForSwing(mob, target, swing.hitAt + 2, animation, mirrored)
			: PowersCompat.lineFor(mob, target, swing.hitAt + 2);
		tellLead(level, mob, target, red, swing, now);
	}

	/** A swing's tell on the line it already has ({@link Swing#line}): now, or (a red one) held back till just before its blow. */
	private static void tellLead(ServerLevel level, Mob mob, LivingEntity target, boolean red, Swing swing, long now) {
		int lead = !red ? 0 : swing.line != Integer.MIN_VALUE && target instanceof Player ? LINE_SOLID : RED_LEAD_LEAST + mob.getRandom().nextInt(RED_LEAD_MOST - RED_LEAD_LEAST + 1);
		if (red && swing.hitAt - now > lead) {
			swing.tellAt = swing.hitAt - lead;
			return;
		}
		swing.tellAt = -1;
		tellSwing(level, mob, target, red, swing, (int) (swing.hitAt - now));
	}

	/** A swing's tell, {@code ticks} before it lands: on its line where it has one (the star, the shape, the cue), else the glint and the cue. */
	private static void tellSwing(ServerLevel level, Mob mob, LivingEntity target, boolean red, Swing swing, int ticks) {
		if (swing.fist && !red) {
			// (a punch at vanilla's pace shows nothing: the blow is still known to be coming, for the guard's timing)
			PowersCompat.tellIncoming(mob, target, ticks, false);
			return;
		}
		if (swing.line != Integer.MIN_VALUE && PowersCompat.tellLine(level, mob, target, swing.line, red, ticks)) {
			return;
		}
		tell(level, mob, red, ticks);
		PowersCompat.tellIncoming(mob, target, ticks, red);
	}

	/** Whether a blow at {@code target} comes on a shown line: anyone but a small thing underfoot, with Jaymo's Powers there to show it. */
	private static boolean lines(LivingEntity target) {
		return !small(target) && PowersCompat.blowLines();
	}

	/**
	 * A swing's length with its wind-up made {@link #WINDUP_SCALE} times as long, its recovery kept (the caller's {@code
	 * natural}): Andy's pick w3 (2026-12-23), NPCs' blows at the same longer timing as a player's (Powers' {@code
	 * StringEngine.IMPACT}, doubled that day) so a fight stays even. A red swing keeps its own long wind-up, and a blow at
	 * something small enough to squash comes down at once.
	 */
	static int slowed(int length, boolean red, LivingEntity target) {
		if (red || small(target)) {
			return length;
		}
		return Math.max(length, Math.min(RED_MAX_SWING, (int) Math.round(length * WINDUP_SCALE)));
	}

	/** A swing at {@code target} of {@code length} ticks, stretched at a player so its wind-up ({@code share} of it) is {@link #LINE_SOLID} at least. */
	static int lined(int length, double share, LivingEntity target) {
		if (!(target instanceof Player) || !lines(target)) {
			return length;
		}
		double at = Math.max(share, 0.1);
		if (Math.round(length * at) >= LINE_SOLID) {
			return length;
		}
		return Math.max(length, Math.min(RED_MAX_SWING, (int) Math.ceil(LINE_SOLID / at)));
	}

	/** (0.7.267) The glint as a swing begins, at the weapon hand, for the usual wind-up. */
	public static void tell(ServerLevel level, Mob mob, boolean heavy) {
		tell(level, mob, heavy, 0);
	}

	/** The glint as a swing begins, at the weapon hand; it holds for the {@code windup} (ticks; 0 for the usual). */
	static void tell(ServerLevel level, Mob mob, boolean heavy, int windup) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, mob.getYHeadRot());
		Vec3 side = new Vec3(-facing.z, 0.0, facing.x).scale(mob.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? -0.35 : 0.35);
		Vec3 at = mob.getEyePosition().add(facing.scale(0.4)).add(side).add(0.0, -0.2, 0.0);
		// (0.7.505) Powers' star and warning bell; the old dust and a bell without it
		if (PowersCompat.tellGlint(level, at, heavy, windup, mob)) {
			return;
		}
		level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(heavy ? HEAVY_TELL_COLOR : TELL_COLOR, TELL_SIZE),
			at.x, at.y, at.z, heavy ? 8 : 5, 0.08, 0.08, 0.08, 0.0);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 3, 0.05, 0.05, 0.05, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.HOSTILE, 0.9F, heavy ? 1.1F : 1.9F);
	}

	/**
	 * (0.7.267) A gun's tell (Andy: "All guns should red glint too"): the first call glints red at the muzzle with a
	 * flint's click and returns false; once {@link #GUN_WINDUP} ticks have passed it returns true and the shot goes. An
	 * aim not taken up within {@link #AIM_STALE} ticks of being ready starts over.
	 */
	public static boolean aimed(ServerLevel level, Mob mob, LivingEntity foe) {
		long now = level.getGameTime();
		Long fireAt = AIMS.get(mob);
		if (fireAt != null && now < fireAt) {
			return false;
		}
		if (fireAt != null && now <= fireAt + AIM_STALE) {
			AIMS.remove(mob);
			return true;
		}
		AIMS.put(mob, now + GUN_WINDUP);
		mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		PowersCompat.tellIncoming(mob, foe, GUN_WINDUP, true);
		Vec3 to = foe.getEyePosition().subtract(mob.getEyePosition());
		Vec3 at = mob.getEyePosition().add(to.lengthSqr() > 1.0E-4 ? to.normalize().scale(0.8) : Vec3.ZERO).add(0.0, -0.25, 0.0);
		// (0.7.505) Powers' red star and warning bell when it's loaded
		if (!PowersCompat.tellGlint(level, at, true, 0, mob)) {
			level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(HEAVY_TELL_COLOR, TELL_SIZE), at.x, at.y, at.z, 8, 0.06, 0.06, 0.06, 0.0);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 3, 0.04, 0.04, 0.04, 0.05);
		}
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.HOSTILE, 0.7F, 1.4F);
		return false;
	}

	/** (0.7.267) A gun's ball or shot: nobody parries it (Jaymo's Powers' guard reads the tag); a shield still blocks it. */
	public static void unparryable(net.minecraft.world.entity.Entity shot) {
		shot.addTag(UNPARRYABLE_TAG);
	}

	/** (sh-shooter) Whether this gunman has its gun up on a foe just now (its red glint, {@link #aimed}), the shot to come. */
	static boolean aiming(Mob mob) {
		Long fireAt = AIMS.get(mob);
		return fireAt != null && mob.level().getGameTime() <= fireAt + AIM_STALE;
	}

	/**
	 * Jaymo's Powers' push and pull (its {@code combat.Tempo}; Andy, 2026-12-01: enemies "should have ample time to return
	 * blows during my swing and recovery"): {@code mob} answers {@code target}, its poise having held through a blow, or
	 * ({@code quick}) punishes a swing of theirs that missed with a quicker one ({@link #quicken}). Its next swing starts now
	 * if it can ({@link #hasten}: its weapon's charge and its turn in a crowd still hold it back). True when this mob's
	 * swings are ours to start (a fighter, or an MCA villager's plain blow), whether or not one started; false leaves it to
	 * Powers' own wind-up.
	 */
	public static boolean answer(Mob mob, LivingEntity target, boolean quick) {
		boolean fighter = handles(mob);
		if (!ENABLED || !fighter && !McaCompat.isMca(mob)) {
			return false;
		}
		if (swinging(mob)) {
			return true;
		}
		if (quick) {
			quicken(mob);
		}
		hasten(mob);
		if (fighter) {
			attackTick(mob, target);
		} else {
			plainBlow(mob, target);
		}
		return true;
	}

	/** Powers' {@code combat.Tempo}: {@code mob}'s poise broke, and the blow it was winding up is spoiled. False if it had none. */
	public static boolean spoil(Mob mob) {
		Swing swing = SWINGS.get(mob);
		if (swing == null || swing.hitAt < 0) {
			return false;
		}
		checkBlow(mob);
		return true;
	}

	/** (0.7.267) Its next swing may start at once (a parry answered, {@link MobParry}). */
	public static void hasten(Mob mob) {
		Swing swing = SWINGS.get(mob);
		if (swing != null && swing.hitAt < 0) {
			swing.endsAt = Math.min(swing.endsAt, mob.level().getGameTime() - RECOVERY_TICKS);
		}
	}

	/** The attack the combo is on, skipping those whose conditions this mob doesn't meet. */
	private static Move pick(Mob mob, Moves moves, ItemStack weapon, int combo) {
		if (WithinOpponents.scripted(mob)) {
			// (the Within's opponent throwing a string you set: its swing, from the weapon's moves and those offered after them)
			List<Move> pool = new ArrayList<>(moves.attacks());
			pool.addAll(extras(moves.attacks(), weapon));
			Move scripted = WithinOpponents.move(mob, pool);
			if (scripted != null) {
				return scripted;
			}
		}
		List<Move> usable = usable(mob, moves, weapon);
		Move move = usable.get(Math.floorMod(combo, usable.size()));
		if (!moves.twoHanded() && heavy(moves, move) && mob.getRandom().nextFloat() >= HEAVY_PICK_CHANCE) {
			// (enemy damage balance, Andy: basic attacks most of the time, the heavy ones only now and then) a heavy move in
			// the combo is mostly swapped for a plain one; a two-handed weapon's every blow is heavy, so it keeps them
			for (Move plain : usable) {
				if (!heavy(moves, plain)) {
					return plain;
				}
			}
		}
		return move;
	}

	/**
	 * Andy's picks t1 and t2 (2026-12-22, of KenshiCraft: "i like how the npcs clearly indicate their attack directions, but
	 * i dont want the rigid attack directions"): the swing decides where a blow comes from (Powers' {@code SwingPaths}), so a
	 * fighter who wants a line picks a swing that goes there. A trained one wants the line your guard leaves open (Powers'
	 * {@code AttackTells.wantedLine}), a training partner the line it's held to; a skilled duellist ({@link Duellists#skilled})
	 * keeps the old left-right flip as a habit, so its next swing starts on the side its weapon ended on. Anyone else throws
	 * the combo's next swing from wherever it starts. The combo's own next swing is kept when it already fits; otherwise the
	 * first that fits both, then the line alone, then the side alone, in the combo's order from there. A heavy one is only
	 * taken for a heavy one.
	 */
	private static Move aimed(Mob mob, LivingEntity target, Moves moves, ItemStack weapon, int combo, Move move, boolean offHand) {
		if (move.animation() == null || !lines(target) || WithinOpponents.scripted(mob) || TrainingPartners.repeating(mob)) {
			// (a training partner repeating one attack keeps it: its line is held anyway)
			return move;
		}
		int line = PowersCompat.wantedLine(mob, target);
		int side = Duellists.skilled(mob) ? PowersCompat.nextSide(mob) : Integer.MIN_VALUE;
		if (line == Integer.MIN_VALUE && side == Integer.MIN_VALUE) {
			return move;
		}
		if (fits(move, line, side, offHand) == 2) {
			return move;
		}
		List<Move> usable = usable(mob, moves, weapon);
		boolean heavy = heavy(moves, move);
		Move lineOnly = null, sideOnly = null;
		for (int i = 0; i < usable.size(); i++) {
			Move other = usable.get(Math.floorMod(combo + i, usable.size()));
			if (other.animation() == null || heavy(moves, other) && !heavy) {
				continue;
			}
			int fit = fits(other, line, side, offHand);
			if (fit == 2) {
				return other;
			}
			if (fit == 1 && lineOnly == null) {
				lineOnly = other;
			} else if (fit == -1 && sideOnly == null) {
				sideOnly = other;
			}
		}
		return lineOnly != null ? lineOnly : sideOnly != null ? sideOnly : move;
	}

	/** How {@code move} fits a wanted {@code line} and {@code side} (either {@link Integer#MIN_VALUE}: any): 2 both, 1 the line only, -1 the side only, 0 neither. */
	private static int fits(Move move, int line, int side, boolean offHand) {
		boolean onLine = line == Integer.MIN_VALUE || PowersCompat.swingLine(move.animation(), offHand) == line;
		boolean onSide = side == Integer.MIN_VALUE || PowersCompat.swingSide(move.animation(), offHand) == side;
		if (onLine && onSide) {
			return 2;
		}
		// (only one of the two fits: worth anything only when both were wanted)
		boolean both = line != Integer.MIN_VALUE && side != Integer.MIN_VALUE;
		return !both ? 0 : onLine ? 1 : onSide ? -1 : 0;
	}

	/**
	 * The moves of {@code moves} ({@code weapon}'s) this mob can throw: those whose conditions it meets; a person's own
	 * handful of the weapon's whole pool ({@link #handful}); only the basic ones for a green monster.
	 */
	private static List<Move> usable(Mob mob, Moves moves, ItemStack weapon) {
		List<Move> usable = new ArrayList<>();
		boolean shield = !mob.getOffhandItem().isEmpty() && mob.getOffhandItem().has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
		boolean emptyOffhand = mob.getOffhandItem().isEmpty();
		for (Move move : moves.attacks()) {
			if ((!move.needsShield() || shield) && (!move.needsEmptyOffhand() || emptyOffhand)) {
				usable.add(move);
			}
		}
		if (usable.isEmpty()) {
			usable = moves.attacks();
		}
		// (0.7.30) only the experienced know the whole combo; (Andy's picks m1-m2, 2026-12-16) a person throws its own handful
		// of the weapon's whole pool, the swings offered after its own attacks too, as many as its step allows
		if (FightStances.person(mob)) {
			usable = handful(mob, usable, weapon);
		} else if (!WeaponForms.experienced(mob)) {
			usable = WeaponForms.basic(usable, Move::animation);
		} else {
			// (Andy's pick t4, 2026-12-22) a monster that knows its weapon swings from every angle it has: its own attacks and
			// the swings offered after them, as a master does; a green one keeps to its basic two
			List<Move> all = new ArrayList<>(usable);
			all.addAll(extras(usable, weapon));
			usable = all;
		}
		return usable;
	}

	/** A person's handful, kept: the weapon it was picked for, the pool's size and its step then, and the places kept. */
	private record Handful(net.minecraft.world.item.Item weapon, int pool, int step, int[] kept) {
	}

	private static final Map<Mob, Handful> HANDFULS = new WeakHashMap<>();

	/**
	 * (Andy's picks m1-m2, 2026-12-16: "they should also use any of the various moves so you can learn them for your
	 * moveset") {@code mob}'s own handful of {@code weapon}'s whole pool: its own attacks it can throw ({@code own}) and the
	 * swings Powers offers after them ({@link #extras}), as many as its step allows ({@link FightSkill#handful}), picked
	 * once by who it is and the weapon and kept, so different fighters throw (and teach) different swings and a master
	 * all of them. The weapon's opening attack is always in it; a fighter of a school holding its school's weapon picks the
	 * offered swings first (the school's moves, {@code Learning}'s). In the weapon's own order.
	 */
	private static List<Move> handful(Mob mob, List<Move> own, ItemStack weapon) {
		List<Move> pool = new ArrayList<>(own);
		pool.addAll(extras(own, weapon));
		int length = FightSkill.handful(mob, pool.size());
		if (length >= pool.size() || pool.isEmpty()) {
			return pool;
		}
		int step = FightSkill.of(mob);
		Handful kept = HANDFULS.get(mob);
		if (kept == null || kept.weapon() != weapon.getItem() || kept.pool() != pool.size() || kept.step() != step) {
			List<Integer> order = new ArrayList<>();
			for (int i = 1; i < pool.size(); i++) {
				order.add(i);
			}
			long seed = mob.getUUID().getMostSignificantBits() * 31L ^ mob.getUUID().getLeastSignificantBits()
				^ BuiltInRegistries.ITEM.getKey(weapon.getItem()).hashCode();
			java.util.Collections.shuffle(order, new java.util.Random(seed));
			if (schoolWeapon(mob, weapon)) {
				// (a school's fighter favours its school's swings: the offered ones first, shuffled among themselves)
				int ownSize = own.size();
				order.sort(java.util.Comparator.comparingInt(i -> i >= ownSize ? 0 : 1));
			}
			int[] places = new int[length];
			places[0] = 0;
			for (int i = 1; i < length; i++) {
				places[i] = order.get(i - 1);
			}
			java.util.Arrays.sort(places);
			kept = new Handful(weapon.getItem(), pool.size(), step, places);
			HANDFULS.put(mob, kept);
		}
		List<Move> out = new ArrayList<>(kept.kept().length);
		for (int place : kept.kept()) {
			out.add(pool.get(place));
		}
		return out;
	}

	/** Whether {@code mob} fights for a fighting school (a master, or posted in its land) and {@code weapon} is that school's. */
	private static boolean schoolWeapon(Mob mob, ItemStack weapon) {
		if (!(mob.level() instanceof ServerLevel level)) {
			return false;
		}
		com.jaymoskingdoms.forms.Schools.School school = com.jaymoskingdoms.forms.SchooledGuards.schoolOf(level, mob);
		return school != null && school.family().holds(weapon);
	}

	/**
	 * The swings Powers offers after {@code weapon}'s own attacks, as moves: each struck like the weapon's own attack whose
	 * blow falls nearest the same share of its swing (its hitbox, arc, damage, reach and sound), playing its own clip.
	 */
	private static List<Move> extras(List<Move> own, ItemStack weapon) {
		if (own.isEmpty()) {
			return List.of();
		}
		List<Move> out = new ArrayList<>();
		for (Map.Entry<String, Float> extra : PowersCompat.extraSwings(weapon)) {
			double share = Mth.clamp(extra.getValue(), 0.1F, 0.9F);
			Move like = own.get(0);
			for (Move other : own) {
				if (Math.abs(other.upswing() - share) < Math.abs(like.upswing() - share)) {
					like = other;
				}
			}
			out.add(new Move(like.shape(), like.angle(), like.damage(), like.reachScale(), share, like.movement(), extra.getKey(),
				like.sound(), like.volume(), like.pitch(), like.pitchSpread(), false, false));
		}
		return out;
	}

	/** Whether {@code animation} is one of the swings Powers offers after {@code weapon}'s own attacks: one a player learns. */
	static boolean offered(ItemStack weapon, @Nullable String animation) {
		if (animation == null) {
			return false;
		}
		for (Map.Entry<String, Float> extra : PowersCompat.extraSwings(weapon)) {
			if (extra.getKey().equals(animation)) {
				return true;
			}
		}
		return false;
	}

	/** A swing's length (ticks): the weapon's attack speed, slowed for mobs. */
	public static int swingTicks(Mob mob) {
		double attacksPerSecond = attackSpeed(mob);
		int ticks = (int) Math.round(20.0 / Math.max(0.25, attacksPerSecond) * MOB_TEMPO);
		// (Andy's Kingdom Come pick t2) a lesson's slow steps: the trainer winds up slower
		return Math.round(Mth.clamp(ticks, MIN_SWING_TICKS, MAX_SWING_TICKS) * TrainingPartners.pace(mob));
	}

	/** Its attack speed: the attribute if it has one (folk don't), or a player's base with the weapon's modifiers. */
	static double attackSpeed(Mob mob) {
		AttributeInstance attribute = mob.getAttribute(Attributes.ATTACK_SPEED);
		if (attribute != null) {
			return attribute.getValue();
		}
		double[] add = {BASE_ATTACK_SPEED, 0.0, 1.0};
		ItemStack weapon = mob.getMainHandItem();
		weapon.getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
			.forEach(EquipmentSlot.MAINHAND, (holder, modifier) -> {
				if (holder.is(Attributes.ATTACK_SPEED)) {
					switch (modifier.operation()) {
						case ADD_VALUE -> add[0] += modifier.amount();
						case ADD_MULTIPLIED_BASE -> add[1] += modifier.amount();
						case ADD_MULTIPLIED_TOTAL -> add[2] *= 1.0 + modifier.amount();
					}
				}
			});
		return add[0] * (1.0 + add[1]) * add[2];
	}

	/** Whether {@code target} is a spider small enough to squash: struck quick ({@link #SMALL_FOE_SLACK}). */
	private static boolean small(LivingEntity target) {
		return com.jaymoskingdoms.wild.SpiderSquash.squashable(target);
	}

	/** How much further off than the reach a blow still finds {@code target}. */
	private static double slack(LivingEntity target) {
		return small(target) ? SMALL_FOE_SLACK : 0.0;
	}

	/** Distance from the mob's eyes to the nearest point of the target's box. */
	public static double gap(LivingEntity from, LivingEntity to) {
		Vec3 eye = from.getEyePosition();
		AABB box = to.getBoundingBox();
		double x = Mth.clamp(eye.x, box.minX, box.maxX);
		double y = Mth.clamp(eye.y, box.minY, box.maxY);
		double z = Mth.clamp(eye.z, box.minZ, box.maxZ);
		return eye.distanceTo(new Vec3(x, y, z));
	}

	/** A swing this many ticks or fewer from landing as its fighter is killed still lands (an afterblow). */
	static final int AFTERBLOW_TICKS = 6;

	private static void tick(MinecraftServer server) {
		if (SWINGS.isEmpty()) {
			return;
		}
		for (Map.Entry<Mob, Swing> entry : new ArrayList<>(SWINGS.entrySet())) {
			Mob mob = entry.getKey();
			Swing swing = entry.getValue();
			if (mob == null || !(mob.level() instanceof ServerLevel level)) {
				continue;
			}
			long now = level.getGameTime();
			if (!mob.isAlive() || mob.isRemoved()) {
				SWINGS.remove(mob);
				// (Andy's Hellish Quart pick, 2026-12-12: afterblows for everyone) killed with the blow already falling, it
				// lands all the same, so both can fall
				if (!mob.isRemoved() && swing.hitAt >= now && swing.hitAt - now <= AFTERBLOW_TICKS
					&& swing.target != null && swing.target.isAlive()) {
					plainStrike(level, mob, swing.target, swing.red, swing.offHand, swing.reach, false);
				}
				continue;
			}
			if (swing.tellAt >= 0 && now >= swing.tellAt) {
				// a red swing's charge comes out: its star and cue, just before the blow
				swing.tellAt = -1;
				if (swing.hitAt > now && swing.target != null && swing.target.isAlive()) {
					tellSwing(level, mob, swing.target, true, swing, (int) (swing.hitAt - now));
				}
			}
			if (swing.feintAt >= 0 && swing.hitAt >= 0 && now >= swing.feintAt) {
				feint(mob, swing, now);
			}
			if (swing.hitAt >= 0 && now >= swing.hitAt) {
				swing.hitAt = -1;
				if (swing.plain) {
					plainStrike(level, mob, swing.target, swing.red, swing.offHand, swing.reach, swing.sprint);
				} else if (swing.move != null && !(swing.offHand ? mob.getOffhandItem() : mob.getMainHandItem()).isEmpty()) {
					strike(level, mob, swing.move, swing.target, swing.red, swing.offHand, swing.sprint);
				}
			}
			if (now >= swing.endsAt) {
				AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
				if (speed != null) {
					speed.removeModifier(SWING_SLOW);
				}
				if (now - swing.lastSwing > COMBO_RESET_TICKS * 4L) {
					SWINGS.remove(mob);
				}
			}
		}
	}

	/** (Hellish Quart picks) How hard a feint steps aside, and the real blow after it steps in on the other side (blocks a tick). */
	static final double FEINT_STEP_ASIDE = 0.32, FEINT_STEP_IN = 0.36;
	/** (Hellish Quart picks) How much of the step in goes to the side (the rest toward the foe). */
	static final double FEINT_STEP_ACROSS = 0.6;

	/**
	 * (Hellish Quart picks) {@code mob} steps off its feet, {@code side} 1 to its left and -1 to its right: only aside, or
	 * ({@code in}) in toward {@code foe} as well.
	 */
	private static void feintStep(Mob mob, LivingEntity foe, int side, boolean in) {
		if (!mob.onGround() || mob.isInWater() || mob.isPassenger()) {
			return;
		}
		Vec3 to = new Vec3(foe.getX() - mob.getX(), 0.0, foe.getZ() - mob.getZ());
		to = to.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, mob.getYRot()) : to.normalize();
		Vec3 left = new Vec3(to.z, 0.0, -to.x);
		Vec3 way = in ? to.scale(1.0 - FEINT_STEP_ACROSS).add(left.scale(side * FEINT_STEP_ACROSS)) : left.scale(side);
		way = way.normalize().scale(in ? FEINT_STEP_IN : FEINT_STEP_ASIDE);
		mob.push(way.x, 0.0, way.z);
		mob.needsSync = true;
	}

	/** {@code mob}'s swing is drawn back unlanded ({@link #FEINT_CHANCE}), and the next comes at once, quicker. */
	private static void feint(Mob mob, Swing swing, long now) {
		PowersCompat.fieryGroundedEnd(mob);
		// (its star and line's shape go with it: the next swing shows its own)
		PowersCompat.untell(mob);
		swing.line = Integer.MIN_VALUE;
		swing.hitAt = -1;
		swing.feintAt = -1;
		swing.lastFeint = now;
		swing.endsAt = now - RECOVERY_TICKS;
		// (charged at once: the feint spent none of the weapon's swing)
		swing.lastSwing = now - Blows.fullCharge(mob);
		swing.quickUntil = now + QUICK_WINDOW;
		// (Hellish Quart picks) the feint step: it steps aside with the feint, and in on the other side with the real blow
		LivingEntity foe = swing.target != null ? swing.target : mob.getTarget();
		swing.feintStep = foe == null ? 0 : mob.getRandom().nextBoolean() ? 1 : -1;
		if (foe != null) {
			feintStep(mob, foe, swing.feintStep, false);
		}
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(SWING_SLOW);
		}
		MobSwing packet = new MobSwing(mob.getId(), STOP_ANIMATION, 1, 0.0F);
		for (ServerPlayer player : PlayerLookup.tracking(mob)) {
			if (ServerPlayNetworking.canSend(player, MobSwing.TYPE)) {
				ServerPlayNetworking.send(player, packet);
			}
		}
	}

	/** The blow: every foe in the arc and reach, at the attack's damage multiplier; a {@code heavy} (red) one can't be parried. */
	private static void strike(ServerLevel level, Mob mob, Move move, @Nullable LivingEntity primary, boolean heavy, boolean offHand, boolean sprint) {
		Moves moves = BetterCombatBridge.moves(offHand ? mob.getOffhandItem() : mob.getMainHandItem());
		if (moves == null) {
			return;
		}
		Blows.blown(mob);
		// ((st-dodge) the blow is this hand's: an off hand's strikes with its own blade, DualBlades)
		DualBlades.swung(mob, offHand);
		double reach = moves.reach() * move.reachScale();
		double half = switch (move.shape()) {
			case 2 -> Math.max(STAB_HALF_ANGLE, move.angle() / 2.0);
			case 1 -> Math.max(OVERHEAD_HALF_ANGLE, Math.min(move.angle(), 60.0) / 2.0);
			default -> STAB_HALF_ANGLE;
		};
		if (moves.twoHanded()) {
			half = Math.min(180.0, half * TWO_HANDED_ARC);
		}
		float yaw = mob.getYHeadRot();
		Vec3 facing = Vec3.directionFromRotation(0.0F, yaw);
		List<LivingEntity> hits = new ArrayList<>();
		// ((st-dodge) a bandit or assassin who rolled out of it is missed)
		boolean dodged = primary != null && NpcDodge.dodged(primary, mob);
		if (primary != null && !dodged && primary.isAlive() && gap(mob, primary) <= reach + 0.25 + slack(primary) && mob.getSensing().hasLineOfSight(primary)) {
			hits.add(primary);
		}
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(reach + 1.0),
			e -> e != mob && e != primary && e.isAlive() && e.isAttackable() && !mob.isAlliedTo(e) && !mob.isPassengerOfSameVehicle(e))) {
			if (hits.size() >= MAX_TARGETS) {
				break;
			}
			if (gap(mob, other) > reach || !foe(mob, other) || !mob.hasLineOfSight(other)) {
				continue;
			}
			Vec3 to = new Vec3(other.getX() - mob.getX(), 0.0, other.getZ() - mob.getZ());
			if (to.lengthSqr() > 1.0E-4) {
				double angle = Math.toDegrees(Math.acos(Mth.clamp(to.normalize().dot(facing), -1.0, 1.0)));
				if (angle > half) {
					continue;
				}
			}
			hits.add(other);
		}
		if (move.sound() != null) {
			Holder<SoundEvent> sound = soundHolder(move.sound());
			float pitch = move.pitch() + (mob.getRandom().nextFloat() - 0.5F) * move.pitchSpread();
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), sound, mob.getSoundSource(), move.volume(), pitch);
		}
		if (hits.isEmpty()) {
			// (Andy's pick a1) a swing that strikes no one leaves it open for a moment
			PowersCompat.whiffed(mob);
			if (heavy) {
				TrainingPartners.redMissed(mob);
			}
			return;
		}
		AttributeInstance damage = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		if (damage != null && move.damage() != 1.0) {
			damage.addOrUpdateTransientModifier(new AttributeModifier(COMBO_DAMAGE, move.damage() - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		// a scythe mows: harder the more it caught, clumsy on one, and the draw cut slides them (Andy: "same bonus, same push")
		boolean mows = ScytheMowing.mows(offHand ? mob.getOffhandItem() : mob.getMainHandItem());
		if (mows && damage != null) {
			damage.addOrUpdateTransientModifier(new AttributeModifier(MOW_DAMAGE, ScytheMowing.factor(hits.size()) - 1.0,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		boolean whirl = move.angle() >= ScytheMowing.WHIRL_ARC;
		int side = ScytheMowing.side(move.animation());
		if (heavy) {
			mob.addTag(UNPARRYABLE_TAG);
		}
		mob.addTag(WEAPON_SWING_TAG);
		try {
			for (LivingEntity victim : hits) {
				boolean landed = mob.doHurtTarget(level, victim);
				if (landed && sprint) {
					PowersCompat.sprintLanded(mob, victim);
				}
				// (a bow swipe shoves its foe back, for room to shoot: CloseBows)
				if (landed && !offHand) {
					CloseBows.landed(level, mob, victim);
				}
				if (mows) {
					ScytheMowing.draw(mob, victim, facing, side, whirl);
				}
			}
		} finally {
			mob.removeTag(WEAPON_SWING_TAG);
			if (damage != null) {
				damage.removeModifier(COMBO_DAMAGE);
				damage.removeModifier(MOW_DAMAGE);
			}
			if (heavy) {
				mob.removeTag(UNPARRYABLE_TAG);
			}
		}
	}

	private static Holder<SoundEvent> soundHolder(String id) {
		Identifier key = Identifier.tryParse(id);
		if (key == null) {
			return Holder.direct(SoundEvents.PLAYER_ATTACK_SWEEP);
		}
		return BuiltInRegistries.SOUND_EVENT.get(key).<Holder<SoundEvent>>map(h -> h)
			.orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(key)));
	}

	/** Who a sweep may strike besides its target: whoever is fighting the mob, and those it would fight anyway. */
	public static boolean foe(Mob mob, LivingEntity other) {
		if (other == mob.getTarget() || other instanceof Mob m && m.getTarget() == mob) {
			return true;
		}
		if (mob instanceof Folk folk) {
			MinecraftServer server = mob.level().getServer();
			if (other instanceof Folk them) {
				return server != null && !folk.sameSide(them) && Relations.between(server, folk.factionId(), them.factionId()) == Relation.WAR;
			}
			boolean wild = folk.style() == FactionType.BARBARIAN;
			if (other instanceof ServerPlayer player) {
				return !player.isCreative() && !player.isSpectator()
					&& (wild || Reputation.get(player, folk.factionId()) <= Reputation.HOSTILE && !Careers.passes(player, folk.factionId()) || Theft.wanted(player, folk.factionId())
						|| Aliens.feared(player, folk.factionId()) || IllagerBlood.hunted(player, folk.factionId()) || Vampires.exposed(player) && !Vampires.isVampire(folk) || Accusations.wolfExposed(player));
			}
			return !wild && (other instanceof Enemy && !(other instanceof Creeper) || Oddities.hunted(other) || Vampires.exposed(other) && !Vampires.isVampire(folk));
		}
		// a monster's sweep catches players, never its own kind
		return other instanceof Player player && !player.isCreative() && !player.isSpectator() && !(other instanceof Enemy);
	}

	/** Whether this mob is mid-swing (between its wind-up and the end of its swing). */
	public static boolean swinging(Mob mob) {
		Swing swing = SWINGS.get(mob);
		return swing != null && mob.level().getGameTime() < swing.endsAt;
	}

	/** ({@link WithinOpponents}) When {@code mob}'s blow falls (game time; -1 none coming) and when its swing is over; null with none kept. */
	public static long @Nullable [] swingTimes(Mob mob) {
		Swing swing = SWINGS.get(mob);
		return swing == null ? null : new long[] {swing.hitAt, swing.endsAt};
	}

	/**
	 * Whether this mob is winding up a red (heavy) swing that hasn't landed yet. A player's heavy blow that lands now
	 * interrupts it, and that floors the mob as a ragdoll (Powers' Fighting, Kitchen's CombatMode).
	 */
	public static boolean redWindingUp(Mob mob) {
		Swing swing = SWINGS.get(mob);
		return swing != null && swing.red && swing.hitAt >= 0 && mob.level().getGameTime() < swing.hitAt;
	}

	/** (0.7.105) Whether this mob's blow is about to land: wound up, landing within {@code ticks} ({@link BladeClash}). */
	public static boolean blowWithin(Mob mob, int ticks) {
		Swing swing = SWINGS.get(mob);
		return swing != null && swing.hitAt >= 0 && swing.hitAt - mob.level().getGameTime() <= ticks;
	}

	/** (0.7.105) Its blow is stopped short (a clash, {@link BladeClash}): the swing runs out without landing. */
	public static void checkBlow(Mob mob) {
		PowersCompat.fieryGroundedEnd(mob);
		Swing swing = SWINGS.get(mob);
		if (swing != null) {
			swing.hitAt = -1;
		}
	}

	/** The sidestep: fighting folk, and rangers and crewmen in leather or mail, may dodge a player's blow. */
	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof Mob mob) || !(entity.level() instanceof ServerLevel level)) {
			return true;
		}
		if (NpcDodge.dodger(mob) || Assassins.is(mob)) {
			// (st-dodge) a bandit or assassin rolls out of blows instead (NpcDodge); one still in disguise takes it, and is found out
			return true;
		}
		Folk folk = mob instanceof Folk f && f.combatant() ? f : null;
		boolean villager = folk == null && !(mob instanceof Folk) && (mob.entityTags().contains(ForestRangers.TAG) || Crewmen.tagged(mob));
		if (folk == null && !villager) {
			return true;
		}
		if (!(source.getEntity() instanceof Player player) || source.getDirectEntity() != player || source.isCreativePlayer()) {
			return true;
		}
		if (!mob.onGround() || mob.isPassenger() || swinging(mob) || mob.hurtTime > 0 || !light(mob)) {
			return true;
		}
		// (Andy's fast-NPC pick r2, 2026-12-18) a green fighter takes the blow
		int step = FightSkill.of(mob);
		if (step < FightSkill.TRAINED) {
			return true;
		}
		long now = level.getGameTime();
		Long last = DODGED.get(mob);
		if (last != null && now - last < DODGE_COOLDOWN) {
			return true;
		}
		float chance = (folk != null ? dodgeChance(folk) : DODGE_LIGHT_VILLAGER) + (step >= FightSkill.MASTER ? DODGE_MASTER_MORE : 0.0F);
		if (mob.getRandom().nextFloat() >= chance) {
			return true;
		}
		DODGED.put(mob, now);
		Vec3 away = new Vec3(mob.getX() - player.getX(), 0.0, mob.getZ() - player.getZ());
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, mob.getYRot()).reverse() : away.normalize();
		Vec3 side = new Vec3(-away.z, 0.0, away.x).scale(mob.getRandom().nextBoolean() ? 1.0 : -1.0);
		double hop = step == FightSkill.TRAINED ? DODGE_TRAINED_SHARE : 1.0;
		mob.setDeltaMovement(side.scale(DODGE_SIDE * hop).add(away.scale(DODGE_BACK * hop)).add(0.0, DODGE_UP, 0.0));
		mob.syncVelocity = true;
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.NEUTRAL, 1.0F, 1.2F);
		level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + 0.1, mob.getZ(), 6, 0.3, 0.05, 0.3, 0.02);
		return false;
	}

	/** Whether {@code body} wears no plate: every armour piece it has on (helmet, chest, legs, boots) is in {@code #jaymoskingdoms:light_armor}. */
	static boolean light(LivingEntity body) {
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack piece = body.getItemBySlot(slot);
			if (!piece.isEmpty() && !piece.is(ClassPerks.LIGHT_ARMOR) && armoured(piece)) {
				return false;
			}
		}
		return true;
	}

	private static boolean armoured(ItemStack piece) {
		for (ItemAttributeModifiers.Entry e : piece.getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
			if (e.attribute().is(Attributes.ARMOR) && e.modifier().amount() > 0.0) {
				return true;
			}
		}
		return false;
	}

	static float dodgeChance(Folk folk) {
		if (folk.leader()) {
			return DODGE_LEADER;
		}
		if (folk.style() == FactionType.BARBARIAN) {
			return DODGE_BARBARIAN;
		}
		return folk.role() == Folk.ARCHER ? DODGE_ARCHER : DODGE_GUARD;
	}
}
