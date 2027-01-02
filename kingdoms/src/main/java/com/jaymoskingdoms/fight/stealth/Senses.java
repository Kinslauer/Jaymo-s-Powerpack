package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.Arrests;
import com.jaymoskingdoms.Bearers;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.player.skills.Bridges;
import com.jaymoskingdoms.CampSuppers;
import com.jaymoskingdoms.CaptiveConduct;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.faith.Commandments;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.player.skills.FeatsBody;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Followers;
import com.jaymoskingdoms.GuardWatch;
import com.jaymoskingdoms.GuildSeals;
import com.jaymoskingdoms.HallWatch;
import com.jaymoskingdoms.Identities;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.LeafCloak;
import com.jaymoskingdoms.Looters;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Meals;
import com.jaymoskingdoms.NightLights;
import com.jaymoskingdoms.Outlaws;
import com.jaymoskingdoms.player.skills.Paths;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.skills.Rangers;
import com.jaymoskingdoms.player.skills.RogueExtras;
import com.jaymoskingdoms.Routines;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.Sorties;
import com.jaymoskingdoms.Stench;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.player.skills.TinkerPerks;
import com.jaymoskingdoms.TownAlert;
import com.jaymoskingdoms.player.faith.Turning;
import com.jaymoskingdoms.Undertakers;
import com.jaymoskingdoms.WallArchers;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.fight.combat.CritPower;
import com.jaymoskingdoms.fight.combat.FieldWeather;
import com.jaymoskingdoms.fight.pathing.Pace;
import com.jaymoskingdoms.fight.tactics.BreakOff;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.FindAWay;
import com.jaymoskingdoms.fight.tactics.Hiding;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.Scavengers;
import com.jaymoskingdoms.fight.tactics.Turns;
import com.jaymoskingdoms.monsters.MonsterWays;
import com.jaymoskingdoms.night.undead.Awareness;
import com.jaymoskingdoms.night.undead.GreatNecromancer;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import com.jaymoskingdoms.mixin.MobAccessor;
import net.minecraft.ChatFormatting;
import com.jaymoskingdoms.disasters.Mist;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.AbstractDragonSittingPhase;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.111) Mob senses, the Stealth tree's answer to being seen by monsters (the ideas of Dynamic Stealth, written afresh).
 * <ul>
 * <li><b>Sight</b> ({@link #factor}, from {@code LivingEntityVisibilityMixin}): how far a hostile or neutral mob notices a
 * player is its follow range times this. Vanilla's own sight (invisibility, mob heads) and Darktide's veil are applied
 * first and this multiplies on top. It is the light at the eyes (down to {@link #LIGHT_MIN}), sneaking ({@link #SNEAK}, or
 * Quiet Step's), standing still ({@link #STILL}), where the mob looks ({@link #BEHIND} outside its {@link #VIEW_COS} cone,
 * unless within {@link #BEHIND_CLOSE}), a hood ({@link Identities#HOOD_SIGHT}), glowing or burning ({@link #LIT}). A mob
 * already after you, with you in sight, sees you at full range. Creative and spectator players are untouched.
 * Andy (2026-11-13): "the unburied and digger and shadow have all been passive toward me ... they should be
 * hostile no?" They were nearly blind: in the dark sight fell to a quarter, and a mob not looking your way saw a third of
 * that again, so a Shadow (24 blocks' range) in its own darkness noticed a walking player at under two blocks unless it
 * happened to face them. Now the creatures of the night and the dark ({@link #DARKVISION}, the undead among them) see in
 * the dark as in dim light ({@link #DARKVISION_LIGHT}); anyone walking about within {@link #HEARD} blocks who isn't sneaking
 * is heard whatever the light or the way the mob faces (a Ranger's quiet tread, {@link Rangers#quiet}, makes that nearer); and whatever shows a boss bar
 * ({@link BossBars#boss}, the Unburied and the Snow Widow among them) senses as a boss. (2026-11-23) A humanoid (illagers,
 * zombies, skeletons, piglins, the folk, MCA's villagers) sees nothing outside its cone past {@link #BEHIND_CLOSE}: there it
 * only hears ({@link #HUMANOID_BEHIND}); and a mob busy with something else, eating above all, notices half as far ({@link #DISTRACTED}).</li>
 * <li><b>Losing track</b> ({@link WatchGoal}, {@link SearchGoal}): a mob that has not had line of sight to its player target
 * for {@link #LOSE_TRACK_TICKS} drops them, walks to where they were last seen and looks around for
 * {@link #LOOK_TICKS}. Bosses never lose track; the kingdoms' own folk and MCA's villagers do ({@link NpcEyes}). State lives in {@link #TRACKS}, one per mob (not an attachment: Fabric would copy it onto a converted mob). Spiders keep their own memory ({@code wild.SpiderMinds}).</li>
 * <li><b>Hearing</b> ({@link #hear}, from {@link Hearing}): a faint sound at the edge of hearing makes a mob stop and turn
 * its head toward it for {@link #HEED_TICKS} ({@link HeedGoal}); a second near it, {@link #HEED_SECOND} or more after the
 * first and within {@link #HEED_MEMORY}, brings it over,
 * as a loud one does at once. Lured, it searches the spot, then walks back to where it was ({@link #RETURN_SPEED}). A camp's
 * outlaws ({@link Folk}) hear and search too, but never lose a foe they are after.</li>
 * <li><b>The gauge</b> ({@link Gauge}): the nearest mob's state, sent a few times a second only when it changes (a beast
 * stalking you, {@code wild.WolfStalkers}, shows only once you can feel it: {@link #feelsStalkers}); and the
 * stealth meter beside it ({@link Meter}): how far your noise carries, how lit you are, whether you bleed, whether you talk.</li>
 * <li><b>Unaware blows</b> ({@link #dealt}): a melee hit on a monster that isn't after you and can't see you (behind it, or
 * it is searching) and struck from its rear ({@link #REAR_DOT}) is a sneak attack, only with the Sneak Attack perk (its ranks: {@link #SNEAK_ATTACK_RANK_MULT}). The hidden blade's
 * full-strength stab on an unaware one is an assassination ({@link HiddenBlade}, Assassinate).</li>
 * <li><b>Bosses and pets</b> (0.7.114): even they can get got. A boss is harder to catch: stealth cuts its sight no lower
 * than {@link #BOSS_SIGHT_MIN}, it sees in a wider cone ({@link #BOSS_VIEW_COS}), it is only unaware while it is after no
 * one at all (the dragon: only while perched), and a sneak attack or assassination on it deals at most {@link #BOSS_BLOW_SHARE} of its health. A tame pet
 * can be caught unaware like any other mob, except by its own owner (no accidental assassination of your own dog).</li>
 * </ul>
 */
public final class Senses {
	// ---- tuning ----
	/** Light at the eyes: sight in the dark (0) and in the light (15), as a share of a mob's range. */
	static final double LIGHT_MIN = 0.25, LIGHT_MAX = 1.0;
	/** Sneaking, standing still, glowing or burning, as shares of a mob's range. */
	static final double SNEAK = 0.6, STILL = 0.8, LIT = 1.5;
	/** Quiet Step: sneaking by rank 1 and rank 2 instead of {@link #SNEAK}. */
	static final double[] QUIET_STEP_SNEAK = {0.5, 0.4};
	/** Shadowed: per rank, this much less sight, in proportion to how dark it is where you stand. */
	static final double SHADOWED_PER_RANK = 0.1;
	/** A mob sees in front of it within this cosine of its look (0.5: a 120 degree cone; a humanoid's is wider, {@link #HUMANOID_VIEW_COS}); outside, this share, unless closer than {@link #BEHIND_CLOSE} blocks and not sneaking ({@link #close}). */
	static final double VIEW_COS = 0.5, BEHIND = 0.3, BEHIND_CLOSE = 2.0;
	/** A mob with darkvision sees in the dark as in this much light (0 dark, 1 full light). */
	static final double DARKVISION_LIGHT = 0.6;
	/**
	 * (2026-11-19) Andy's clips: a camp's warband saw him from far below at dusk, high on a cliff and outside where they were
	 * looking. Someone more than {@link #ABOVE_FROM} blocks above a mob's eyes is seen at {@link #ABOVE} of the range (nobody
	 * scans the cliffs over their heads), and one steeper than {@link #UP_LIMIT} degrees over its look counts as outside its
	 * view cone, as one behind it ({@link #BEHIND}). Not within {@link #BEHIND_CLOSE}.
	 */
	static final double ABOVE_FROM = 4.0, ABOVE = 0.5, UP_LIMIT = 40.0;
	/** A player walking about (moving, not sneaking) this near (blocks) is heard, whatever the light or where the mob looks. */
	static final double HEARD = 8.0;
	/**
	 * Andy (2026-11-23, stalking a pillager caravan): "all MCA and humanoids should operate on a vision cone, and rely on
	 * hearing for peripheral vision." A humanoid ({@link #humanoid}) sees this share of its range outside its view cone
	 * (none: beyond {@link #BEHIND_CLOSE} it only hears you, {@link #HEARD} and {@link Hearing}); other mobs keep {@link #BEHIND}.
	 */
	static final double HUMANOID_BEHIND = 0.0;
	/**
	 * Dege (2026-12-13): "illagers suffer with tactics too and cant see enemies very well". A humanoid's cone is wider than a
	 * beast's: this cosine (0: 180 degrees, everything in front of it, as TaCZ Hostiles' soldiers see). Past it, only hearing.
	 */
	static final double HUMANOID_VIEW_COS = 0.0;
	/**
	 * Andy's stealth pick s2 (2026-12-17): a person's view has two zones: the full range in the middle {@code 90} degrees (within
	 * this cosine of the look, 45 degrees either way), this share of it out to the sides of the 180.
	 */
	static final double SIDE_COS = 0.7071, SIDE = 0.5;
	/**
	 * Andy (2026-11-23): "all mobs should have reduced visibility while focused on another task, for example if they are
	 * eating". A mob busy with something else ({@link #distracted}) sees and hears this share as far.
	 */
	static final double DISTRACTED = 0.5;
	/** How much a task narrows the view cone ({@link #tunnel}): the least and most, by task, and each one's own spread either way. */
	static final double TUNNEL_MIN = 0.3, TUNNEL_MAX = 0.7, TUNNEL_WORK = 0.35, TUNNEL_BUSY = 0.5, TUNNEL_FIGHT = 0.65, TUNNEL_OWN = 0.05;
	/** Creatures of the night and the dark, that see in it: {@code jaymoskingdoms:darkvision}. */
	public static final TagKey<EntityType<?>> DARKVISION = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("darkvision"));
	/** The least a mob's sight may be cut to. */
	static final double MIN_FACTOR = 0.05;
	/** Horizontal movement (blocks squared per tick) above which a player is moving, not standing still. */
	static final double MOVING_SQR = 0.0004;

	/** Ticks without line of sight before a mob drops its target; Slip the Net divides it by this. */
	public static final int LOSE_TRACK_TICKS = 100, SLIP_THE_NET_DIVISOR = 2;
	/** One at work on a way to its foe ({@link FindAWay#working}) keeps after them this many times as long without seeing them: a wall of cobblestone takes longer to get through than the rest take to give up. */
	static final int WORK_TRACK = 4;
	/** Ticks before dropping a target that was never in line of sight, ticks stalled before dropping an unreachable target, and cooldown before re-acquiring a dropped target. */
	static final int UNSEEN_NEW_TICKS = 20, UNREACHABLE_TICKS = 120, DROP_COOLDOWN = 200;
	/**
	 * A foe given up on (any but a player) stays given up on for up to {@link #DROP_LONGEST} ticks while it keeps its distance (comes no
	 * more than {@link #DROP_NEARER} blocks nearer than when it was dropped). Andy (2026-12-11, a guard
	 * on a tower calling out a creeper far below every 15 s): one he couldn't get to was taken up again 10 s after he gave it
	 * up, cried out again and given up again, over and over.
	 */
	static final int DROP_LONGEST = 1200;
	static final double DROP_NEARER = 4.0;
	/** Within this distance and height difference a melee fighter is in reach; closing by this much counts as headway. */
	static final double REACH_CLOSE = 3.5, REACH_VERTICAL = 2.5, REACH_HEADWAY = 1.0;
	/** Searching: the most ticks to walk to the last-seen spot, ticks spent looking around once there (5 s), and the radius of the looking (blocks). */
	static final int WALK_TICKS = 200, LOOK_TICKS = 100;
	static final double LOOK_RADIUS = 5.0, SEARCH_SPEED = 1.0, WARY_SPEED = 0.7;
	/** How near (blocks) is arrived. */
	public static final double ARRIVED = 2.0;
	/** (0.7.155) Lures ({@link #lure}): how loud losing a target counts as, and the ticks a far lure allows per block of the walk. */
	public static final double LOST_LURE = 8.0;
	static final int LURE_TICKS_PER_BLOCK = 12;
	/** (Andy's stealth pick m1) A player within this (blocks) of a spot a person is drawn to is taken to have gone their own way from it. */
	static final double LURE_HEADING = 24.0;

	/** (Andy, 2026-11-17: "stealth kills need to go onto the skill tree, attacking from behind should be intentional") A sneak attack, only with the Sneak Attack perk, multiplies the blow by this at rank 1 and 2. */
	static final float[] SNEAK_ATTACK_RANK_MULT = {2.5F, 3.0F};
	/** A sneak attack only from the mob's rear: the way from it to the attacker, flat, against its look, at most this (-0.3: the back 145 degrees or so). */
	static final double REAR_DOT = -0.3;

	/** (hs_backstab) A blow from a mob's rear, with no Sneak Attack perk, is this much stronger (the perk's is {@link #SNEAK_ATTACK_RANK_MULT}). */
	static final float BACKSTAB_MULT = 1.25F;
	/** (hs_cover) Standing in grass, a bush or leaves ({@link RogueExtras#inCover}): this share of a mob's range; sprinting: this much more; the player a mob last fought (within this many ticks): this much more. */
	static final double COVER = 0.8, SPRINT = 1.25, REVENGE = 1.5;
	static final int REVENGE_TICKS = 200;

	/** Bosses: stealth cuts their sight no lower than this share; they see within this cosine of their look (-0.5: a 240 degree cone). */
	static final double BOSS_SIGHT_MIN = 0.4, BOSS_VIEW_COS = -0.5;
	/** Bosses: a sneak attack or assassination deals at most this share of their max health, and never less than this times the plain blow. */
	static final float BOSS_BLOW_SHARE = 0.15F, BOSS_BLOW_MIN_MULT = 1.5F;

	/** The gauge: how often it is worked out (ticks), how far it looks (blocks), and how many steps a "noticing" fill has. */
	static final int GAUGE_TICKS = 5;
	public static final int FILL_STEPS = 10;
	static final double GAUGE_RANGE = 40.0;
	/** Stealth level from which a beast stalking you shows on the eye (the Sixth Sense perk shows it at any level). */
	public static final int FEEL_STALKERS_LEVEL = 15;

	/** The gauge's states. */
	public static final int IDLE = 0, NOTICING = 1, SEARCHING = 2, SPOTTED = 3;
	/**
	 * (Andy's crouch overlay pick c3) One on the noticers' list ({@link Noticers}) who hasn't noticed you but could: they
	 * have you in their view cone with a clear line to you. Never the gauge's own state.
	 */
	public static final int WATCHING = 4;

	/** Heeding (Hearing): how long a mob stands and looks toward a faint sound (ticks), and how long and how near (blocks) a second one there brings it over. */
	static final int HEED_TICKS = 60, HEED_MEMORY = 200;
	/** Only a sound this long (ticks) or more after the first it stopped for brings it over: it looks first. */
	static final int HEED_SECOND = 40;
	static final double HEED_NEAR = 8.0;
	/** After a search, a lured mob walks back to where it was, at this speed, if it is further than this (blocks). */
	static final double RETURN_SPEED = 0.8, RETURN_MIN = 4.0;
	/** What {@link #hear} did: nothing, stopped to listen, came to look. */
	public static final int UNHEARD = 0, HEEDED = 1, LURED = 2;

	/**
	 * (0.7.136) Sneaking past: a sneaking, moving player with a monster in sight within {@link #SNEAK_PAST_RANGE} blocks
	 * (that isn't after them or hunting them) counts the time; every {@link #SNEAK_PAST_TICKS} of it is Stealth
	 * experience ({@link Skills#sneakPast}). Within {@link #SNEAK_PAST_CLOSE} blocks it counts twice as fast.
	 */
	static final double SNEAK_PAST_RANGE = 12.0, SNEAK_PAST_CLOSE = 6.0;
	static final int SNEAK_PAST_TICKS = 200;

	private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("c", "bosses"));

	/** What a mob remembers of the player it lost. Not saved: a reload forgets the hunt. */
	public static final class Track {
		/** Ticks without line of sight to the target. */
		int blind;
		/** The player it was after, and where it last saw them. */
		@Nullable public UUID who;
		@Nullable Vec3 seen;
		/** Searching, the spot, ticks left to get there (-1: arrived and looking), and ticks left looking. */
		public boolean searching, started;
		@Nullable public Vec3 spot;
		public int walkLeft, lookLeft;
		/** (0.7.155) How loud what it is searching for was where it stood ({@link Awareness}); a fainter lure doesn't turn it. */
		double lure;
		/** (ey-behind) Ticks left turning toward a blow from a foe it hadn't seen, where it came from, and who struck. */
		int turnLeft;
		@Nullable Vec3 turnAt;
		@Nullable UUID turnWho;
		/** (ey-share) The foe a friend told it of, where it was, and until when (game time). Never passed on. */
		@Nullable UUID toldWho;
		@Nullable Vec3 toldAt;
		long toldUntil;
		/** Heeding a faint sound: where, ticks left looking, until when a second there brings it, whose. */
		@Nullable Vec3 heedAt;
		int heedLeft;
		long heedSince, heedUntil;
		@Nullable UUID heedWho;
		/** Where it was when a sound drew it off, and whether it is walking back there. */
		@Nullable public Vec3 home;
		public boolean returning;
		/** Pursuit headway tracking: position and distance when last making progress, and ticks stalled out of reach. */
		@Nullable Vec3 reachMark;
		double reachDist;
		int reachStall;
		/** Targets recently dropped as unreachable or never seen, and how long they are ignored ({@link Drop}). */
		final Map<UUID, Drop> dropped = new HashMap<>();
	}

	/**
	 * A foe given up on: ignored till {@code until} (game time) whatever it does; any but a player ({@link #DROP_LONGEST}) till
	 * {@code longest} while it stays at least {@code far} off.
	 */
	record Drop(long until, long longest, double far) {
	}

	/** Every hostile or neutral mob's, made when it loads together with its goals. */
	private static final Map<Mob, Track> TRACKS = new WeakHashMap<>();

	/**
	 * Server → player: the stealth meter beside the gauge: how far their noise carries (blocks, to 63), how lit they are
	 * (0 to 15), whether they're bleeding, and how they're speaking ({@link Hearing#QUIET} to {@link Hearing#SHOUT}).
	 * <p>(Andy's crouch overlay pick t4) And {@code ways}: which of the things that change how easily they're seen count
	 * just now, as bits: helping them hide ({@link #CROUCHED}, {@link #STILL_NOW}, {@link #COVERED}, {@link #WEATHER},
	 * {@link #DARK}) and giving them away ({@link #TORCH}, {@link #SPRINTING}, {@link #KNOWN_FACE}, {@link #LIT_UP}).
	 */
	public record Meter(int noise, int light, boolean bleeding, int voice, int ways) implements CustomPacketPayload {
		public static final Type<Meter> TYPE = new Type<>(JaymosKingdoms.id("stealth_meter"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Meter> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeByte(p.noise);
				buf.writeByte(p.light << 4 | (p.bleeding ? 8 : 0) | p.voice);
				buf.writeShort(p.ways);
			},
			buf -> {
				int noise = buf.readByte() & 0xFF;
				int b = buf.readByte() & 0xFF;
				return new Meter(noise, b >> 4, (b & 8) != 0, b & 7, buf.readShort() & 0xFFFF);
			});
		/** Helping them hide: crouched, standing still, in cover (grass, bushes, leaves), rain or mist, the dark. */
		public static final int CROUCHED = 1, STILL_NOW = 2, COVERED = 4, WEATHER = 8, DARK = 16;
		/** Giving them away: a light in hand, sprinting, a face someone watching knows, lit up. */
		public static final int TORCH = 32, SPRINTING = 64, KNOWN_FACE = 128, LIT_UP = 256;
		/** The light (0 to 15) at or under which they count as in the dark. */
		public static final int DARK_AT = 3;

		long packed() {
			return (long) this.ways << 32 | this.noise << 16 | this.light << 8 | (this.bleeding ? 8 : 0) | this.voice;
		}

		@Override
		public Type<Meter> type() {
			return TYPE;
		}
	}

	/** Server → player: what to show on the awareness gauge (state, and for {@link #NOTICING} how full, in {@link #FILL_STEPS}). */
	public record Gauge(int state, int fill) implements CustomPacketPayload {
		public static final Type<Gauge> TYPE = new Type<>(JaymosKingdoms.id("senses_gauge"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Gauge> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeByte(p.state << 4 | p.fill),
			buf -> {
				int b = buf.readByte() & 0xFF;
				return new Gauge(b >> 4, b & 15);
			});

		@Override
		public Type<Gauge> type() {
			return TYPE;
		}
	}

	/**
	 * Server → player: how far a goblin village's suspicion of their disguise has got ({@code Disguise}), in
	 * {@link #FILL_STEPS}; the awareness eye fills with it too (Andy: "The eye should fill"). 0: none.
	 */
	public record Suspicion(int fill) implements CustomPacketPayload {
		public static final Type<Suspicion> TYPE = new Type<>(JaymosKingdoms.id("disguise_suspicion"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Suspicion> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeByte(p.fill), buf -> new Suspicion(buf.readByte()));

		@Override
		public Type<Suspicion> type() {
			return TYPE;
		}
	}

	/** Player → where they were last tick, and whether they moved. */
	private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();
	private static final Map<UUID, Boolean> MOVING = new HashMap<>();
	/** (Andy's stealth pick m1) Each player's way, the last time they moved (a step, flat). */
	private static final Map<UUID, Vec3> HEADING = new HashMap<>();
	/** Player → the gauge last sent, and the meter. */
	private static final Map<UUID, Integer> SENT = new HashMap<>();
	private static final Map<UUID, Long> METERED = new HashMap<>();
	/** Player → {target entity id, game time} of their last sneak attack (one blow, hurt twice, counts once). */
	private static final Map<UUID, long[]> STRUCK = new HashMap<>();
	/** (0.7.136) Player → ticks spent sneaking past monsters toward the next Stealth experience. */
	private static final Map<UUID, Integer> SNEAKING_PAST = new HashMap<>();

	private Senses() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Gauge.TYPE, Gauge.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Meter.TYPE, Meter.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Suspicion.TYPE, Suspicion.CODEC);
		NpcEyes.register();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			boolean folk = entity instanceof Folk;
			// (ey-memory) the folk and MCA's villagers lose track of a foe they can't see like the monsters do; a boss still never does
			boolean people = (folk || McaCompat.isMca(entity)) && entity instanceof Mob p && !boss(p);
			if (entity instanceof Mob mob && (minded(mob) && !(mob instanceof Spider) || people) && !TRACKS.containsKey(mob)) {
				Track track = new Track();
				TRACKS.put(mob, track);
				var goals = ((MobAccessor) mob).jaymoskingdoms$goals();
				// no flags: counts beside everything else; the search and the heeding want the legs and the eyes
				goals.addGoal(0, new WatchGoal(mob, track));
				// (ey-behind) first of all: a blow from behind stops it and turns it round
				goals.addGoal(0, new TurnGoal(mob, track));
				goals.addGoal(folk ? 2 : 1, new SearchGoal(mob, track));
				goals.addGoal(folk ? 2 : 1, new HeedGoal(mob, track));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Senses::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST_POS.clear();
			MOVING.clear();
			SENT.clear();
			METERED.clear();
			STRUCK.clear();
			SNEAKING_PAST.clear();
			TRACKS.clear();
		});
	}

	private static void forget(UUID id) {
		LAST_POS.remove(id);
		MOVING.remove(id);
		HEADING.remove(id);
		SENT.remove(id);
		METERED.remove(id);
		STRUCK.remove(id);
		SNEAKING_PAST.remove(id);
	}

	/**
	 * (2026-11-19) Whose sight of a player follows the light, the way they look and the height ({@link #factor}): every mob that
	 * {@link #sensing senses}, and the folk too (a camp's raiders and archers, a realm's guards) and the outlaws among the
	 * villagers ({@link Outlaws#is}). Andy: the camp folk saw him from as far as their follow range in the dark, from far below.
	 */
	static boolean sighted(Mob mob) {
		return sensing(mob) || mob instanceof Folk || Outlaws.is(mob);
	}

	/** A mob that senses (sight, the gauge, unaware blows): hostile or neutral, bosses too, not one of the kingdoms' own folk. */
	public static boolean sensing(Mob mob) {
		return (mob instanceof Enemy || mob instanceof NeutralMob) && !(mob instanceof Folk);
	}

	/** A mob that also loses track and searches: one that senses, not a boss (a boss never gives up the hunt). */
	static boolean minded(Mob mob) {
		return sensing(mob) && !boss(mob);
	}

	public static boolean boss(Mob mob) {
		EntityType<?> type = mob.getType();
		// and whatever shows a boss bar (the Unburied, the Snow Widow, rulers, warlords, the giants)
		return mob instanceof GreatNecromancer || BossBars.boss(mob) || type == EntityTypes.WITHER || type == EntityTypes.ENDER_DRAGON || type == EntityTypes.WARDEN || type == EntityTypes.ELDER_GUARDIAN
			|| type.builtInRegistryHolder().is(BOSSES);
	}

	private static boolean touched(Entity player) {
		return player instanceof ServerPlayer p && (p.isCreative() || p.isSpectator());
	}

	// ---- sight -------------------------------------------------------------------------------------------------------

	/** Whether {@code looker} is after {@code player} and has them in sight (it keeps seeing them at full range). */
	private static boolean locked(Mob looker, ServerPlayer player) {
		return foeOf(looker) == player && looker.hasLineOfSight(player);
	}

	/** {@code player} is in front of {@code looker}, inside its view cone (a boss's is wider). */
	public static boolean inCone(LivingEntity looker, LivingEntity player) {
		Vec3 to = player.getEyePosition().subtract(looker.getEyePosition());
		double len = to.length();
		if (len < 1.0E-4) {
			return true;
		}
		if (NpcEyes.atFeet(looker, player)) {
			// (ey-feet) something small at its feet, in front of it, is in view though far below its look
			return true;
		}
		Vec3 view = looker.getViewVector(1.0F);
		if (looker instanceof EnderDragon) {
			// (the dragon flies along its yaw's back: its head is where a mob's back would be)
			view = view.multiply(-1.0, 1.0, -1.0);
		}
		double cos = looker instanceof Mob mob && boss(mob) ? BOSS_VIEW_COS : looker instanceof Mob man && humanoid(man) ? HUMANOID_VIEW_COS : VIEW_COS;
		if (looker instanceof Mob busy && !boss(busy)) {
			// (Andy's note on pick t1) its mind on a task, it sees down a narrower cone
			double narrow = tunnel(busy, player);
			if (narrow > 0.0) {
				cos = Math.cos(Math.acos(Mth.clamp(cos, -1.0, 1.0)) * (1.0 - narrow));
			}
		}
		return view.dot(to.scale(1.0 / len)) >= cos;
	}

	/**
	 * Andy (2026-12-17, his note on the stealth picks' t1): "npc vision cone should narrow anywhere from 30 to 70% when they have
	 * a task or goal, to simulate them tunnelvisioning". How much {@code mob}'s view cone is narrowed (0 none; else
	 * {@link #TUNNEL_MIN} to {@link #TUNNEL_MAX} of its width) while it has its mind on something other than {@code other}: the
	 * more it holds them, the narrower. Fighting someone else {@link #TUNNEL_FIGHT}; eating, looting, robbing or carrying off the
	 * dead {@link #TUNNEL_BUSY}; at their work or about an errand {@link #TUNNEL_WORK}. Each a little their own ({@link #TUNNEL_OWN},
	 * by who they are). A guard on watch has no other task: watching is his.
	 */
	static double tunnel(Mob mob, LivingEntity other) {
		double base;
		LivingEntity target = foeOf(mob);
		if (target != null && target != other && target.isAlive()) {
			base = TUNNEL_FIGHT;
		} else if (CampSuppers.eating(mob) || mob instanceof net.minecraft.world.entity.npc.villager.Villager v && Meals.eating(v)
			|| Scavengers.busy(mob) || Looters.busy(mob) || Bearers.busy(mob) || Undertakers.busy(mob)) {
			base = TUNNEL_BUSY;
		} else if (working(mob)) {
			base = TUNNEL_WORK;
		} else {
			return 0.0;
		}
		double own = (Math.floorMod(mob.getUUID().getLeastSignificantBits() >>> 7, 21) - 10) / 10.0 * TUNNEL_OWN;
		return Mth.clamp(base + own, TUNNEL_MIN, TUNNEL_MAX);
	}

	/** At their work, or about one of their day's errands ({@link Routines}): never a guard on watch ({@link Footsteps#guard}). */
	static boolean working(Mob mob) {
		if (Footsteps.guard(mob) || mob.isSleeping()) {
			return false;
		}
		if (mob instanceof Folk folk) {
			return !folk.combatant();
		}
		return mob instanceof net.minecraft.world.entity.npc.villager.Villager v && !v.isBaby()
			&& (Routines.busy(v) || v.getBrain().isActive(net.minecraft.world.entity.schedule.Activity.WORK));
	}

	/** How straight ahead of {@code looker}'s look {@code player} is: 1 dead ahead, 0 square to the side, -1 behind. */
	public static double dot(LivingEntity looker, LivingEntity player) {
		Vec3 to = player.getEyePosition().subtract(looker.getEyePosition());
		double len = to.length();
		return len < 1.0E-4 ? 1.0 : looker.getViewVector(1.0F).dot(to.scale(1.0 / len));
	}

	/** (2026-11-19) {@code player} is more than {@link #UP_LIMIT} degrees above where {@code looker} looks (straight up is 90). */
	static boolean steeplyAbove(LivingEntity looker, LivingEntity player) {
		Vec3 to = player.getEyePosition().subtract(looker.getEyePosition());
		double flat = to.horizontalDistance();
		if (to.y <= 0.0) {
			return false;
		}
		// (its own look up or down: a mob's pitch is negative looking up)
		double up = Math.toDegrees(Math.atan2(to.y, Math.max(flat, 1.0E-4))) + looker.getXRot();
		return up > UP_LIMIT;
	}

	/**
	 * What a mob's range for noticing {@code player} is multiplied by, on top of vanilla's (see the class comment). 1 for a
	 * creative or spectator player, or anything that isn't a hostile or neutral mob. A boss's never drops below {@link #BOSS_SIGHT_MIN}.
	 */
	public static double factor(LivingEntity self, ServerLevel level, Entity looking) {
		if (looking instanceof Mob seer && !(self instanceof Player)) {
			// (ey-npc) when NPCs fight NPCs the same cone, light, sneaking and distance rules apply
			return NpcEyes.factor(self, level, seer);
		}
		if (!(self instanceof ServerPlayer player) || !(looking instanceof Mob looker) || touched(player) || locked(looker, player) || knows(looker, player)) {
			return 1.0;
		}
		if (!sighted(looker)) {
			// (2026-11-23) MCA's other villagers keep their own sight, but only in front of them: at their sides and back they hear you
			return McaCompat.isMca(looker) && !close(looker, player) && (!inCone(looker, player) || steeplyAbove(looker, player))
				? Math.max(MIN_FACTOR, heard(player, level, looker, 0.0)) : 1.0;
		}
		return sight(player, level, looker);
	}

	/**
	 * Close enough ({@link #BEHIND_CLOSE}) to be noticed outside the view cone: only walking up, not sneaking (Andy: "while
	 * not sneaking, if you sneak you can get right up for the takedown").
	 */
	public static boolean close(LivingEntity looker, LivingEntity player) {
		return player.distanceTo(looker) <= BEHIND_CLOSE && !player.isShiftKeyDown();
	}

	/** (2026-11-23) Whose sight stops at the edge of its view cone ({@link #HUMANOID_BEHIND}): the people of the world. */
	static boolean humanoid(Mob mob) {
		return MobCombat.humanoid(mob) || Temperaments.humanoid(mob);
	}

	/**
	 * (2026-11-23) {@code mob} has its mind on something else, so it notices less ({@link #DISTRACTED}): eating (a camp at
	 * supper, a villager at a meal; a scavenger at a body is Jaymo's Kitchen's own, {@code ScavengerSightMixin}), robbing or carrying off the dead, grabbing loot, or fighting
	 * someone other than {@code player}.
	 */
	static boolean distracted(Mob mob, LivingEntity player) {
		LivingEntity target = foeOf(mob);
		return target != null && target != player && target.isAlive()
			|| CampSuppers.eating(mob) || mob instanceof net.minecraft.world.entity.npc.villager.Villager v && Meals.eating(v)
			|| Scavengers.busy(mob) || Looters.busy(mob) || Bearers.busy(mob) || Undertakers.busy(mob);
	}

	/**
	 * The sight share at which {@code player} is heard by {@code looker} rather than seen: someone walking about close by, not
	 * sneaking, is noticed in the dark or behind its back (0 for someone sneaking or standing still). At least {@code f}.
	 */
	private static double heard(ServerPlayer player, ServerLevel level, Mob looker, double f) {
		if (MonsterWays.deafToSteps(looker)) {
			// (Andy's monster pick a2) a skeleton has no ears for footsteps
			return f;
		}
		if (!player.isCrouching() && MOVING.getOrDefault(player.getUUID(), true) && looker.getAttributes().hasAttribute(Attributes.FOLLOW_RANGE)) {
			double range = looker.getAttributeValue(Attributes.FOLLOW_RANGE);
			if (range > 0.0) {
				// (Hearing) quiet or loud ground, wet ground, and soft boots and leggings carry it less or further (ordinary ground as before)
				// (class trees) and Muffled boots (a Tinkerer's infusion) carry it half as far, a Second Storey Thief's tread too; the Syndicate's seal a little less far
				f = Math.max(f, HEARD * Rangers.quiet(player) * TinkerPerks.footfall(player) * RogueExtras.steps(player) * GuildSeals.steps(player) * Footsteps.heardFloor(level, player) / range);
			}
		}
		return f;
	}

	/**
	 * (2026-11-19) Whether {@code looker} notices {@code player} within {@code range} blocks: in its line of sight and near enough
	 * for the light, where it looks, how high above it they are and the rest of {@link #factor} (a captain naming himself only
	 * once he's really seen you, {@code Captains.meet}). Creative and spectator players are never noticed this way.
	 */
	public static boolean notices(Mob looker, ServerPlayer player, double range) {
		if (touched(player) || !looker.hasLineOfSight(player)) {
			return false;
		}
		double f = locked(looker, player) ? 1.0 : sight(player, (ServerLevel) looker.level(), looker);
		return player.distanceTo(looker) <= range * f;
	}

	/** {@link #factor} for a player and a mob it applies to. */
	public static double sight(ServerPlayer player, ServerLevel level, Mob looker) {
		BlockPos eyes = BlockPos.containing(player.getEyePosition());
		// (NightLights) the world's people see by the moon, by what you carry and by their own light
		double light = (NightLights.npc(looker) ? NightLights.light(level, looker, player, player.distanceTo(looker)) : level.getMaxLocalRawBrightness(eyes)) / 15.0;
		// the creatures of the dark see in it
		double seen = looker.getType().builtInRegistryHolder().is(DARKVISION) ? Math.max(light, DARKVISION_LIGHT) : light;
		double f = LIGHT_MIN + (LIGHT_MAX - LIGHT_MIN) * seen;
		f *= 1.0 - SHADOWED_PER_RANK * Skills.rank(player, Skills.Perk.SHADOWED) * (1.0 - light);
		if (player.isCrouching()) {
			int quiet = Skills.rank(player, Skills.Perk.QUIET_STEP);
			f *= Skills.sneakFactor(player, quiet <= 0 ? SNEAK : QUIET_STEP_SNEAK[Math.min(quiet, QUIET_STEP_SNEAK.length) - 1]);
		}
		if (!MOVING.getOrDefault(player.getUUID(), true)) {
			f *= STILL;
		}
		if (Pace.slow(player)) {
			f *= Pace.SIGHT;
		}
		f *= FieldWeather.sight(level, looker);
		// (hs_cover) grass, bushes and leaves hide anyone a little, a runner is given away, and the one a mob last fought is easier to see
		if (RogueExtras.inCover(player)) {
			f *= COVER;
		}
		if (player.isSprinting()) {
			f *= SPRINT;
		}
		if (looker.getLastHurtByMob() == player && looker.tickCount - looker.getLastHurtByMobTimestamp() < REVENGE_TICKS) {
			f *= REVENGE;
		}
		if (!close(looker, player)) {
			// (2026-11-19) well above it, and steeply up out of its sight, as if behind it; (Andy's stealth pick s1) unless it's
			// looking up, and they're on a roof or a wall near it
			double rise = player.getEyeY() - looker.getEyeY();
			boolean roofs = rise > ABOVE_FROM && LookUps.up(looker) && player.distanceTo(looker) <= LookUps.ROOFS && LookUps.built(player);
			if (!inCone(looker, player) || steeplyAbove(looker, player) && !roofs) {
				// (2026-11-23) a person sees nothing out there: only what it hears (below)
				f *= humanoid(looker) ? HUMANOID_BEHIND : BEHIND;
			} else if (humanoid(looker) && !boss(looker) && dot(looker, player) < SIDE_COS) {
				// (Andy's stealth pick s2) the full range in the middle of a person's view, half out to the sides
				f *= SIDE;
			}
			if (rise > ABOVE_FROM && !roofs) {
				f *= ABOVE;
			}
		}
		f *= Identities.hoodSight(player);
		if (player.isOnFire() || player.hasEffect(MobEffects.GLOWING)) {
			f *= LIT;
		}
		// (0.7.513) the old patron's trial and scar: the dead at night and wild beasts see you farther
		f *= Turning.sight(player, looker, level);
		// (Hardrock picks) a smelly player is noticed further off, keen noses most (Stench)
		// (Andy's monster pick a8, a1) keen noses smell it further still: grave-gnawers, trolls, a husk in the heat (MonsterWays)
		f *= 1.0 + (Stench.factor(player, looker) - 1.0) * MonsterWays.nose(looker);
		// a Ranger moves quietly through the country (Rangers)
		f *= Rangers.quiet(player);
		// a ranger's leaf cloak in the woods (LeafCloak)
		f *= LeafCloak.sight(player);
		// a Skulker is hard to see in the dim and when sneaking, a shadow Monk too
		f *= FeatsBody.sight(player, light) * Paths.sight(player, light);
		// morning mist (Mist): a mob sees less far through it, so a player in it is noticed at half the range at its thickest
		f *= Mist.sight(level, player.getEyePosition());
		// (Hoarfrost picks) a blizzard hides a player, a whiteout most (Snowfall)
		f *= com.jaymoskingdoms.disasters.Snowfall.sight(level, player.getEyePosition());
		// Into the Dark: just after a stealth kill (StealthKills)
		f *= StealthKills.sight(player);
		// (Andy's stealth picks d1, d2) the world tier sharpens their eyes
		f *= StealthTiers.sharp(player);
		// (Andy's stealth picks m3, b2) on edge after a search, and a town's guards on alert, see a quarter further
		f *= OnEdge.sight(looker) * TownAlert.sight(looker);
		f = Math.max(boss(looker) ? BOSS_SIGHT_MIN : MIN_FACTOR, f);
		// (class trees) a Stalker Ranger, crouched and still in grass or leaves, isn't seen past six blocks
		f = RogueExtras.stalked(player, looker, !MOVING.getOrDefault(player.getUUID(), true), f);
		// (Andy's monster picks a1-a5, a8) each kind its own eyes: zombies see only what moves past a few blocks, skeletons far
		// down a narrow cone, spiders close, endermen feel a stare, shadows feel warmth in the dark (MonsterWays)
		f = MonsterWays.eyes(player, looker, f, MOVING.getOrDefault(player.getUUID(), true));
		// heard: someone walking about close by, not sneaking, is noticed in the dark or behind its back
		f = heard(player, level, looker, f);
		// (2026-11-23) its mind on its meal (or its fight, or its loot): it sees and hears half as far
		if (distracted(looker, player)) {
			f = Math.max(boss(looker) ? BOSS_SIGHT_MIN : MIN_FACTOR, f * DISTRACTED);
		}
		return f;
	}

	// ---- losing track and searching ----------------------------------------------------------------------------------

	/** Counts the ticks a mob goes without seeing its target, and drops them when it has gone too long. Runs beside everything. */
	static final class WatchGoal extends Goal {
		private final Mob mob;
		private final Track track;

		WatchGoal(Mob mob, Track track) {
			this.mob = mob;
			this.track = track;
		}

		@Override
		public boolean canUse() {
			return true;
		}

		@Override
		public boolean canContinueToUse() {
			return true;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			LivingEntity target = foeOf(this.mob);
			if (target != null) {
				this.track.heedLeft = 0;
				this.track.returning = false;
			} else if (this.track.heedLeft > 0) {
				this.track.heedLeft--;
			}
			if (this.track.turnLeft > 0 && --this.track.turnLeft == 0) {
				endTurn();
			}
			if (target != null && !(target instanceof ServerPlayer p && touched(p))) {
				if (ignored(this.mob, target)) {
					Comrades.stand(this.mob);
					this.mob.getNavigation().stop();
					this.track.blind = 0;
					this.track.reachStall = 0;
					return;
				}
				this.track.searching = false;
				this.track.lure = 0.0;
				if (this.track.who == null || !this.track.who.equals(target.getUUID())) {
					// only record a last-seen position when the mob actually has line of sight
					this.track.who = target.getUUID();
					this.track.seen = this.mob.hasLineOfSight(target) ? target.position() : null;
					this.track.blind = 0;
					resetReach(this.track, this.mob, target);
				}
				if (target instanceof ServerPlayer player) {
					Awareness.called(this.mob, player);
				}
				if (this.mob.tickCount % 2 != 0) {
					return;
				}
				if (this.mob.hasLineOfSight(target)) {
					this.track.blind = 0;
					this.track.who = target.getUUID();
					this.track.seen = target.position();
					// (ey-share) it sees its foe: it tells its friends
					NpcEyes.share(this.mob, target);
					if (stalledUnreachable(this.mob, this.track, target)) {
						dropUnreachable(this.mob, this.track, target);
					}
					return;
				}
				this.track.blind += 2;
				if (this.track.seen == null) {
					if (this.track.blind >= UNSEEN_NEW_TICKS && this.track.turnLeft <= 0) {
						dropUnreachable(this.mob, this.track, target);
					}
					return;
				}
				int limit = LOSE_TRACK_TICKS / (target instanceof ServerPlayer player && Skills.rank(player, Skills.Perk.SLIP_THE_NET) > 0 ? SLIP_THE_NET_DIVISOR : 1);
				if (this.track.blind >= limit && (this.track.blind >= limit * WORK_TRACK || !FindAWay.working(this.mob)) && this.track.who != null && this.track.who.equals(target.getUUID())) {
					lose(this.mob, this.track, target);
				} else if (stalledUnreachable(this.mob, this.track, target)) {
					dropUnreachable(this.mob, this.track, target);
				}
				return;
			}
			this.track.blind = 0;
			this.track.reachStall = 0;
			this.track.reachMark = null;
			if (target != null) {
				this.track.searching = false;
			}
			if (this.track.searching || this.track.returning) {
				search();
			}
		}

		/** The turn to a blow from behind is over: a foe it still can't see isn't gone for. */
		private void endTurn() {
			UUID who = this.track.turnWho;
			this.track.turnWho = null;
			LivingEntity foe = foeOf(this.mob);
			if (who != null && foe != null && who.equals(foe.getUUID()) && !this.mob.hasLineOfSight(foe)) {
				lose(this.mob, this.track, foe);
			}
		}

		/** The walk and the looking round count down here, so that a goal that outranks the search can't make it last for ever. */
		private void search() {
			if (this.track.returning) {
				Vec3 home = this.track.home;
				if (home == null || --this.track.walkLeft <= 0 || this.mob.position().distanceToSqr(home) < ARRIVED * ARRIVED) {
					this.track.returning = false;
					this.track.home = null;
				}
				return;
			}
			if (this.track.lookLeft < 0) {
				boolean near = this.track.spot == null || this.mob.position().distanceToSqr(this.track.spot) < ARRIVED * ARRIVED;
				if (--this.track.walkLeft <= 0 || near || this.track.started && this.mob.getNavigation().isDone() && this.mob.tickCount % 10 == 0) {
					this.track.lookLeft = lookTicks(this.mob, this.track);
				}
			} else if (--this.track.lookLeft <= 0) {
				// (Andy's stealth pick m1) a person's plan has other places to look
				if (SearchPlans.next(this.mob, this.track)) {
					return;
				}
				SearchPlans.ended(this.mob);
				this.track.searching = false;
				this.track.spot = null;
				this.track.lure = 0.0;
				// (Hearing) drawn off by a sound, it goes back to where it was; one that lost its foe, back to its leader or its post
				Vec3 home = this.track.home != null ? this.track.home : back(this.mob);
				if (home != null && this.mob.position().distanceToSqr(home) > RETURN_MIN * RETURN_MIN) {
					this.track.home = home;
					this.track.returning = true;
					this.track.walkLeft = WALK_TICKS;
				} else {
					this.track.home = null;
				}
			}
		}
	}

	/**
	 * Drops {@code foe}; {@code mob} goes to where it last saw them (and back to its leader or its post after, {@link #back}). A guard
	 * at a post and a companion told to wait don't leave their place: they turn and look there instead. A guard making an arrest
	 * keeps after the crook and is never called off it ({@link Arrests}).
	 */
	static void lose(Mob mob, Track track, LivingEntity foe) {
		if (Arrests.busy(mob)) {
			return;
		}
		Comrades.stand(mob);
		if (mob instanceof NeutralMob neutral) {
			neutral.stopBeingAngry();
		}
		mob.setLastHurtByMob(null);
		mob.getNavigation().stop();
		track.blind = 0;
		if (foe instanceof ServerPlayer held && CaptiveConduct.spares(mob, held)) {
			// (Andy, 2026-12-18) let go of their own captive (CaptiveConduct): nobody to search for, they know where they are
			track.searching = false;
			track.spot = null;
			track.heedLeft = 0;
			track.heedAt = null;
			SearchPlans.drop(mob);
			return;
		}
		if (keepsPlace(mob)) {
			long now = mob.level().getGameTime();
			track.searching = false;
			track.spot = null;
			track.home = null;
			track.returning = false;
			if (track.seen != null) {
				track.heedAt = track.seen;
				track.heedWho = foe instanceof Player ? foe.getUUID() : null;
				track.heedSince = now;
				track.heedLeft = HEED_TICKS;
				track.heedUntil = now + HEED_MEMORY;
			}
			return;
		}
		track.searching = true;
		track.started = false;
		track.spot = track.seen;
		track.walkLeft = WALK_TICKS;
		track.lookLeft = -1;
		track.lure = LOST_LURE;
		track.home = null;
		track.returning = false;
		// (Andy's stealth picks m1, m2) a person plans where else to look: the way they went, by what it saw of them
		if (track.seen != null && foe instanceof ServerPlayer player) {
			Vec3 went = heading(player);
			SearchPlans.plan(mob, track, track.seen, went != null ? went : track.seen.subtract(mob.position()), player.getUUID(), true);
		} else {
			SearchPlans.drop(mob);
		}
	}

	/** {@code mob} keeps its place: a companion told to wait ({@link Followers#STAND}), or a guard at a post (the hall, the gate, the wall). */
	static boolean keepsPlace(Mob mob) {
		if (standing(mob)) {
			return true;
		}
		if (!(mob.level() instanceof ServerLevel level) || !(mob instanceof Worker w) || !(mob instanceof net.minecraft.world.entity.PathfinderMob body)) {
			return false;
		}
		if (mob instanceof Folk folk && WallArchers.posted(level, folk)) {
			return true;
		}
		// (a villager wall archer or gunner is held within a block of his post)
		return HallWatch.post(level, body, w) != null || !(mob instanceof Folk) && w.role() == Folk.ARCHER && mob.hasHome() && mob.getHomeRadius() <= 1;
	}

	/** A companion told to wait ({@link Followers#STAND}). */
	static boolean standing(Mob mob) {
		return mob instanceof net.minecraft.world.entity.npc.villager.Villager v && v.getAttached(Followers.ORDER) instanceof Followers.Order order
			&& order.kind() == Followers.STAND;
	}

	/** Where {@code mob} goes back to after searching for a foe it lost: its leader, if it follows one; else its post, if it has strayed from it; else nowhere. */
	static @Nullable Vec3 back(Mob mob) {
		if (mob instanceof net.minecraft.world.entity.npc.villager.Villager v && v.getAttached(Followers.ORDER) instanceof Followers.Order order
			&& (order.kind() == Followers.FOLLOW || order.kind() == Followers.FIGHT) && mob.level().getPlayerByUUID(order.by()) instanceof Player leader) {
			return leader.position();
		}
		return mob.hasHome() && !mob.isWithinHome() ? Vec3.atBottomCenterOf(mob.getHomePosition()) : null;
	}

	/** Whoever {@code mob} is set on (its goals' target, or its brain's attack target), or null. */
	public static @Nullable LivingEntity foeOf(Mob mob) {
		return Comrades.target(mob);
	}

	/** {@code mob} was told where {@code foe} is by a friend who saw them, and still knows ({@link NpcEyes#SHARE_TICKS}). */
	static boolean knows(Mob mob, Entity foe) {
		Track t = TRACKS.get(mob);
		return t != null && t.toldWho != null && t.toldWho.equals(foe.getUUID()) && mob.level().getGameTime() < t.toldUntil;
	}

	/** {@code mob}'s memory of the hunt, if it keeps one. */
	/** Every mob's track (read only: {@link Wariness} looks them over). */
	static Map<Mob, Track> tracks() {
		return java.util.Collections.unmodifiableMap(TRACKS);
	}

	public static @Nullable Track track(Mob mob) {
		return TRACKS.get(mob);
	}

	/**
	 * Whether {@code mob} recently gave up on {@code foe} as unreachable or never seen, and should ignore it until the
	 * cooldown expires. Cleared immediately if {@code foe} strikes {@code mob}.
	 */
	public static boolean ignored(Mob mob, @Nullable LivingEntity foe) {
		if (foe == null) {
			return false;
		}
		Track t = TRACKS.get(mob);
		if (t == null || t.dropped.isEmpty()) {
			return false;
		}
		if (mob.getLastHurtByMob() == foe && mob.tickCount - mob.getLastHurtByMobTimestamp() < 40) {
			t.dropped.remove(foe.getUUID());
			return false;
		}
		Drop drop = t.dropped.get(foe.getUUID());
		if (drop == null) {
			return false;
		}
		long now = mob.level().getGameTime();
		if (now < drop.until()) {
			return true;
		}
		// (still as far out of the way: still let be, for a while)
		if (now < drop.longest() && mob.distanceTo(foe) >= drop.far()) {
			return true;
		}
		t.dropped.remove(foe.getUUID());
		return false;
	}

	private static void rememberDrop(Mob mob, Track track, LivingEntity foe) {
		long now = mob.level().getGameTime();
		// (a player is looked for again soon: hiding from it is the stealth game's, and its own rules keep it fair)
		long longest = foe instanceof Player ? now + DROP_COOLDOWN : now + DROP_LONGEST;
		track.dropped.put(foe.getUUID(), new Drop(now + DROP_COOLDOWN, longest, mob.distanceTo(foe) - DROP_NEARER));
		if (track.dropped.size() > 4) {
			track.dropped.values().removeIf(d -> d.longest() <= now);
		}
	}

	private static void resetReach(Track track, Mob mob, LivingEntity target) {
		track.reachMark = mob.position();
		track.reachDist = mob.distanceTo(target);
		track.reachStall = 0;
	}

	/**
	 * Tracks whether a humanoid NPC has failed to close distance or follow a reaching path to {@code target} for
	 * {@link #UNREACHABLE_TICKS} ticks while outside melee reach. Returns true once it should give up on the target.
	 */
	private static boolean stalledUnreachable(Mob mob, Track track, LivingEntity target) {
		if (!humanoid(mob) || Arrests.busy(mob) || BreakOff.away(mob) || Hiding.hiding(mob) || Turns.waiting(mob)
			|| Sorties.ordered(mob) || keepsPlace(mob) || standing(mob) || FindAWay.working(mob) || Comrades.ranged(mob) && NpcEyes.clearShot(mob, target)) {
			track.reachStall = 0;
			return false;
		}
		double dist = mob.distanceTo(target);
		double dy = Math.abs(target.getY() - mob.getY());
		if (dist <= REACH_CLOSE && dy <= REACH_VERTICAL
			|| mob.getLastHurtMob() == target && mob.tickCount - mob.getLastHurtMobTimestamp() < 40) {
			resetReach(track, mob, target);
			return false;
		}
		if (track.reachMark == null || dist < track.reachDist - REACH_HEADWAY) {
			resetReach(track, mob, target);
			return false;
		}
		var path = mob.getNavigation().getPath();
		if (path != null && path.canReach() && mob.position().distanceTo(track.reachMark) > REACH_HEADWAY) {
			resetReach(track, mob, target);
			return false;
		}
		track.reachStall += 2;
		return track.reachStall >= UNREACHABLE_TICKS;
	}

	/** Drops an unreachable or never-seen target without starting a search walk to its inaccessible position. */
	private static void dropUnreachable(Mob mob, Track track, LivingEntity foe) {
		if (Arrests.busy(mob)) {
			return;
		}
		rememberDrop(mob, track, foe);
		Comrades.stand(mob);
		if (mob instanceof NeutralMob neutral) {
			neutral.stopBeingAngry();
		}
		mob.setLastHurtByMob(null);
		mob.getNavigation().stop();
		track.blind = 0;
		track.searching = false;
		track.spot = null;
		track.home = null;
		track.returning = false;
		track.reachStall = 0;
		track.reachMark = null;
	}

	/** How long (ticks) {@code mob} looks about once there: {@link #LOOK_TICKS}, longer the higher the world tier of whom it seeks ({@link StealthTiers}). */
	static int lookTicks(Mob mob, Track track) {
		ServerPlayer who = track.who == null || mob.level().getServer() == null ? null : mob.level().getServer().getPlayerList().getPlayer(track.who);
		// ((Andy's stealth pick s5) a lazy one gives up sooner, a watchful one looks longer)
		return SearchPlans.lookTicks(mob, (int) Math.round(LOOK_TICKS * StealthTiers.sharp(who) * Watchfulness.search(mob)));
	}

	/**
	 * How fast {@code mob} walks to look: a person (Andy's stealth pick u3, {@link GuardWatch#person}) goes slowly and warily,
	 * weapon half up ({@link Wariness}), at {@link #WARY_SPEED}; a monster at {@link #SEARCH_SPEED}.
	 */
	static double searchSpeed(Mob mob) {
		return GuardWatch.person(mob) ? WARY_SPEED : SEARCH_SPEED;
	}

	/** Walks to where the target was last seen, then looks about. */
	static final class SearchGoal extends Goal {
		private final Mob mob;
		private final Track track;

		SearchGoal(Mob mob, Track track) {
			this.mob = mob;
			this.track = track;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			// (never during an arrest, nor for a companion told to wait: it starts nothing)
			return (this.track.searching && this.track.spot != null || this.track.returning && this.track.home != null) && foeOf(this.mob) == null
				&& !Arrests.busy(this.mob) && !standing(this.mob);
		}

		@Override
		public boolean canContinueToUse() {
			return canUse();
		}

		@Override
		public void start() {
			this.track.started = true;
			Vec3 s = this.track.returning ? this.track.home : this.track.spot;
			if ((this.track.returning || this.track.lookLeft < 0) && s != null) {
				this.mob.getNavigation().moveTo(s.x, s.y, s.z, this.track.returning ? RETURN_SPEED : searchSpeed(this.mob));
			}
		}

		@Override
		public void stop() {
			this.mob.getNavigation().stop();
		}

		@Override
		public void tick() {
			if (this.track.returning) {
				Vec3 home = this.track.home;
				if (home != null && this.mob.tickCount % 20 == 0 && this.mob.getNavigation().isDone()) {
					this.mob.getNavigation().moveTo(home.x, home.y, home.z, RETURN_SPEED);
				}
				return;
			}
			Vec3 s = this.track.spot;
			if (s == null || SearchPlans.check(this.mob, this.track)) {
				return;
			}
			if (this.track.lookLeft < 0) {
				if (this.mob.tickCount % 20 == 0 && this.mob.getNavigation().isDone()) {
					this.mob.getNavigation().moveTo(s.x, s.y, s.z, searchSpeed(this.mob));
				}
				this.mob.getLookControl().setLookAt(s.x, s.y + 1.0, s.z);
				return;
			}
			this.mob.getNavigation().stop();
			if (SearchPlans.looking(this.mob)) {
				return;
			}
			if (this.mob.tickCount % 20 == 0) {
				double angle = this.mob.getRandom().nextDouble() * Mth.TWO_PI;
				this.mob.getLookControl().setLookAt(this.mob.getX() + Math.cos(angle) * LOOK_RADIUS, this.mob.getEyeY() + this.mob.getRandom().nextDouble() - 0.5,
					this.mob.getZ() + Math.sin(angle) * LOOK_RADIUS);
			}
		}
	}

	/** Stands still and looks toward a faint sound it heard (head turned to it, the body coming round), till it hears more or the moment passes. */
	static final class HeedGoal extends Goal {
		private final Mob mob;
		private final Track track;

		HeedGoal(Mob mob, Track track) {
			this.mob = mob;
			this.track = track;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			return this.track.heedLeft > 0 && this.track.heedAt != null && !this.track.searching && foeOf(this.mob) == null;
		}

		@Override
		public boolean canContinueToUse() {
			return canUse();
		}

		@Override
		public void start() {
			this.mob.getNavigation().stop();
		}

		@Override
		public void tick() {
			Vec3 at = this.track.heedAt;
			if (at == null) {
				return;
			}
			this.mob.getNavigation().stop();
			this.mob.getLookControl().setLookAt(at.x, at.y + 1.0, at.z);
			// the body comes round to face it too
			this.mob.setYBodyRot(Mth.rotLerp(0.2F, this.mob.yBodyRot, this.mob.getYHeadRot()));
		}
	}

	/**
	 * (ey-behind) Stops and turns toward where a blow from a foe it hadn't seen came from ({@link NpcEyes#struck}), for up to
	 * {@link NpcEyes#TURN_TICKS}; it goes for the foe only once it sees them.
	 */
	static final class TurnGoal extends Goal {
		private final Mob mob;
		private final Track track;

		TurnGoal(Mob mob, Track track) {
			this.mob = mob;
			this.track = track;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			// (a guard making an arrest doesn't stop chasing or beating the crook to turn: Arrests)
			return this.track.turnLeft > 0 && this.track.turnAt != null && this.mob.isAlive() && !Downed.isDowned(this.mob) && !Arrests.busy(this.mob)
				&& !BreakOff.away(this.mob);
		}

		@Override
		public boolean canContinueToUse() {
			return canUse();
		}

		@Override
		public void start() {
			this.mob.getNavigation().stop();
		}

		@Override
		public void tick() {
			Vec3 at = this.track.turnAt;
			if (at == null) {
				return;
			}
			this.mob.getNavigation().stop();
			this.mob.getLookControl().setLookAt(at.x, at.y, at.z);
			this.mob.setYBodyRot(Mth.rotLerp(NpcEyes.TURN_BODY, this.mob.yBodyRot, this.mob.getYHeadRot()));
			// (it sees them now: the turn is done)
			if (this.track.turnWho != null && this.mob.level() instanceof ServerLevel level && level.getEntity(this.track.turnWho) instanceof LivingEntity striker
				&& this.mob.hasLineOfSight(striker) && inCone(this.mob, striker)) {
				this.track.turnLeft = 1;
				this.track.turnWho = null;
			}
		}
	}

	/**
	 * {@code mob} heard something at {@code spot} ({@link Hearing}) as loud as {@code loudness}. A {@code faint} one (at the
	 * edge of its hearing) only makes it stop and look, unless it heard another near there a moment ago; anything else
	 * draws it there ({@link #lure}). Returns {@link #UNHEARD}, {@link #HEEDED} or {@link #LURED}.
	 */
	public static int hear(Mob mob, Vec3 spot, @Nullable UUID who, double loudness, boolean faint) {
		Track t = TRACKS.get(mob);
		if (t == null || !mob.isAlive() || foeOf(mob) != null) {
			return UNHEARD;
		}
		long now = mob.level().getGameTime();
		// ((Andy's stealth pick m3) on edge after a search, a second sound sends it straight to look)
		faint &= !OnEdge.on(mob);
		boolean near = t.heedAt != null && now < t.heedUntil && t.heedAt.distanceToSqr(spot) < HEED_NEAR * HEED_NEAR;
		if (faint && !t.searching && near && now < t.heedSince + HEED_SECOND) {
			// (still listening: the steps it hears meanwhile only keep it listening, and it looks to the latest)
			t.heedAt = spot;
			t.heedLeft = Math.max(t.heedLeft, HEED_SECOND - (int) (now - t.heedSince));
			return HEEDED;
		}
		if (faint && !near && !t.searching) {
			t.heedAt = spot;
			t.heedWho = who;
			t.heedSince = now;
			t.heedLeft = HEED_TICKS;
			t.heedUntil = now + HEED_MEMORY;
			return HEEDED;
		}
		return lure(mob, spot, who, loudness) ? LURED : UNHEARD;
	}

	/** {@code mob} has stopped to listen for a sound {@code player} made. */
	public static boolean heeding(Mob mob, Player player) {
		Track t = TRACKS.get(mob);
		return t != null && t.heedLeft > 0 && player.getUUID().equals(t.heedWho);
	}

	/**
	 * (0.7.155) {@code mob} heard, saw or smelled something at {@code spot} ({@link Awareness}) as loud as {@code loudness}, and
	 * goes to look, the same search as for a player it lost. Only when it is after no one, and only if it isn't already
	 * searching for something louder: mobs always go for the louder noise. {@code who}, if anyone, is the player it gave
	 * away (their gauge shows it searching, and it is unaware of them). False if it didn't turn.
	 */
	public static boolean lure(Mob mob, Vec3 spot, @Nullable UUID who, double loudness) {
		Track t = TRACKS.get(mob);
		if (t == null || !mob.isAlive() || foeOf(mob) != null || t.searching && t.lure > loudness) {
			return false;
		}
		ServerPlayer sought = who == null || mob.level().getServer() == null ? null : mob.level().getServer().getPlayerList().getPlayer(who);
		if (sought != null && CaptiveConduct.spares(mob, sought)) {
			// (Andy, 2026-12-18) word or a sound of their own captive: nothing to go and look into (their misdeeds are CaptiveConduct's)
			return false;
		}
		if (!t.searching && !t.returning) {
			// (where it was, to go back to after: Hearing)
			t.home = mob.position();
		}
		t.returning = false;
		t.heedLeft = 0;
		t.heedAt = null;
		t.searching = true;
		t.started = false;
		t.who = who;
		t.seen = spot;
		t.spot = spot;
		t.lure = loudness;
		double speed = searchSpeed(mob);
		t.walkLeft = (int) (Math.max(WALK_TICKS, (int) (mob.position().distanceTo(spot) * LURE_TICKS_PER_BLOCK)) * SEARCH_SPEED / speed);
		t.lookLeft = -1;
		mob.getNavigation().moveTo(spot.x, spot.y, spot.z, speed);
		// (Andy's stealth picks m1, m2) a person looking for a player plans where else to look; anything else, no plan
		if (sought != null && GuardWatch.person(mob)) {
			if (SearchPlans.on(mob, who, spot)) {
				// (word of them again near where it's looking already: the plan stands)
				return true;
			}
			Vec3 went = sought.distanceToSqr(spot) < LURE_HEADING * LURE_HEADING ? heading(sought) : null;
			SearchPlans.plan(mob, t, spot, went != null ? went : spot.subtract(mob.position()), who, false);
		} else {
			SearchPlans.drop(mob);
		}
		return true;
	}

	/** The way {@code player} went, the last time they moved; null if unknown. */
	static @Nullable Vec3 heading(Player player) {
		return HEADING.get(player.getUUID());
	}

	/** {@code mob} is hunting for {@code player}, who slipped away. */
	public static boolean searchingFor(Mob mob, Player player) {
		Track t = TRACKS.get(mob);
		return t != null && t.searching && player.getUUID().equals(t.who);
	}

	// ---- the tick: movement, the gauge ---------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		boolean gauge = server.getTickCount() % GAUGE_TICKS == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Loaded.under(player)) {
				continue;
			}
			Vec3 now = player.position();
			Vec3 was = LAST_POS.put(player.getUUID(), now);
			double dx = was == null ? 0.0 : now.x - was.x, dz = was == null ? 0.0 : now.z - was.z;
			MOVING.put(player.getUUID(), dx * dx + dz * dz > MOVING_SQR);
			if (dx * dx + dz * dz > MOVING_SQR) {
				HEADING.put(player.getUUID(), new Vec3(dx, 0.0, dz));
			}
			if (gauge) {
				sync(player);
			}
		}
	}

	/** Works out what {@code player}'s gauge shows, and sends it if it changed. */
	private static void sync(ServerPlayer player) {
		int state = IDLE, fill = 0;
		// (0.7.136) how near the nearest monster in sight is, sneaking past it: 0 none, 1 near, 2 close
		int past = 0;
		boolean sneaking = player.isCrouching() && MOVING.getOrDefault(player.getUUID(), false);
		// (Andy's stealth picks u1, u4) each one noticing them, and the first that has spotted them
		java.util.List<Noticers.Notice> notices = new java.util.ArrayList<>();
		Mob spotter = null;
		// (Andy's crouch overlay picks c3, t4) crouched, those who could spot them come too; and whether one watching knows their face
		boolean low = crouchedLow(player);
		boolean known = false;
		if (!touched(player) && player.isAlive() && player.level() instanceof ServerLevel level) {
			boolean feels = feelsStalkers(player);
			for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(GAUGE_RANGE),
				m -> m.isAlive() && (sensing(m) || com.jaymoskingdoms.wild.WolfStalkers.after(m, player) || GuardWatch.watching(m)))) {
				int ms = IDLE, mf = 0;
				if (mob.getTarget() == player) {
					ms = SPOTTED;
					if (spotter == null) {
						spotter = mob;
					}
				} else if (com.jaymoskingdoms.wild.WolfStalkers.stalking(mob, player)) {
					// a stalking beast keeps its interest to itself, unless the one it hunts can feel it: the eye fills as it creeps in
					if (feels) {
						ms = NOTICING;
						mf = Math.max(1, (int) Math.round(com.jaymoskingdoms.wild.WolfStalkers.closeness(mob, player, GAUGE_RANGE) * FILL_STEPS));
					}
				} else if (searchingFor(mob, player)) {
					ms = SEARCHING;
				} else if (heeding(mob, player)) {
					// (stopped to listen for you: the eye half fills)
					ms = NOTICING;
					mf = FILL_STEPS / 2;
				} else {
					// (ThinkFirst) it has picked you out and is making up its mind: the eye fills over that time; (GuardWatch) a
					// guard's suspicion of you fills it the same way
					double thinking = Math.max(ThinkFirst.filling(mob, player), GuardWatch.of(mob, player.getUUID()));
					if (thinking > 0.0) {
						ms = NOTICING;
						mf = Math.max(1, (int) Math.round(thinking * FILL_STEPS));
					}
					if (mob instanceof Enemy) {
						int f = noticing(level, mob, player);
						if (f > 0) {
							ms = NOTICING;
							mf = Math.max(mf, f);
						}
						if (sneaking && past < 2 && mob.getTarget() == null) {
							double d = mob.distanceTo(player);
							if (d < SNEAK_PAST_RANGE && mob.hasLineOfSight(player)) {
								past = Math.max(past, d < SNEAK_PAST_CLOSE ? 2 : 1);
							}
						}
					}
				}
				if (ms == IDLE) {
					if (low && (feels || !com.jaymoskingdoms.wild.WolfStalkers.stalkerKind(mob)) && couldSpot(mob, player)) {
						notices.add(new Noticers.Notice(mob, WATCHING, 0));
						known |= Looks.knows(mob, player);
					}
					continue;
				}
				notices.add(new Noticers.Notice(mob, ms, mf));
				known |= Looks.knows(mob, player);
				if (ms == SPOTTED) {
					state = SPOTTED;
				} else if (ms == SEARCHING) {
					state = Math.max(state, SEARCHING);
				} else if (state <= NOTICING) {
					state = NOTICING;
					fill = Math.max(fill, mf);
				}
			}
		}
		Noticers.send(player, notices);
		Integer before = SENT.get(player.getUUID());
		if (state == SPOTTED && spotter != null && (before == null || before >> 4 != SPOTTED)) {
			Noticers.spotted(player, spotter);
		}
		sneakPast(player, past, state == SPOTTED || state == SEARCHING);
		if (state != NOTICING) {
			fill = 0;
		}
		int packed = state << 4 | fill;
		Integer last = SENT.put(player.getUUID(), packed);
		if ((last == null ? 0 : last) != packed) {
			ServerPlayNetworking.send(player, new Gauge(state, fill));
		}
		meter(player, known);
	}

	/**
	 * (Andy's crouch overlay pick c1: "crouch not sneak") Whether {@code player} is down low enough for the crouch overlay:
	 * the Sneak bit down (Jaymo's Powers' low crouch and kneel hold it) or prone. The client shows the ring only in
	 * the low crouch and prone; a plain sneak here only costs the server a few more sight lines.
	 */
	public static boolean crouchedLow(ServerPlayer player) {
		return player.isShiftKeyDown() || PowersCompat.prone(player);
	}

	/**
	 * (Andy's crouch overlay pick c3) Whether {@code mob}, which hasn't noticed {@code player}, could spot them: a monster, a
	 * person who fights or a golem (no peaceful beast, and none of the player's own), within its
	 * sight (its follow range, at most {@link #GAUGE_RANGE}), in its view cone (or close by) and not steeply above its look,
	 * with a clear line to them. Light, sneaking and the rest of {@link #sight} don't come into it: that's how far it
	 * would notice them, which the eye's fill already shows.
	 */
	public static boolean couldSpot(Mob mob, ServerPlayer player) {
		if (mob.isSleeping() || mob.isNoAi() || !(mob instanceof Enemy || GuardWatch.person(mob) || mob instanceof AbstractGolem)) {
			return false;
		}
		// (nor their own: a follower, a hired hand, a pet or a servant, or one on their team)
		if (mob.isAlliedTo(player) || mob instanceof OwnableEntity owned && owned.getOwner() == player || Followers.takesOrders(mob, player)) {
			return false;
		}
		double range = GAUGE_RANGE;
		if (mob.getAttributes().hasAttribute(Attributes.FOLLOW_RANGE)) {
			range = Math.min(range, Math.max(mob.getAttributeValue(Attributes.FOLLOW_RANGE), HEARD));
		}
		if (mob.distanceToSqr(player) > range * range) {
			return false;
		}
		if (!close(mob, player) && (!inCone(mob, player) || steeplyAbove(mob, player))) {
			return false;
		}
		return mob.hasLineOfSight(player);
	}

	/**
	 * Andy (2026-11-18): the predators that stalk you don't set off the eye "until your stealth is sufficient or a perk on
	 * tree": Stealth at {@link #FEEL_STALKERS_LEVEL}, or Sixth Sense.
	 */
	static boolean feelsStalkers(Player player) {
		return Skills.rank(player, Skills.Perk.SIXTH_SENSE) > 0 || Skills.of(player).level(Skills.Pillar.STEALTH) >= FEEL_STALKERS_LEVEL;
	}

	/**
	 * The stealth meter: how far {@code player}'s noise carries, how lit they are, whether they bleed or talk, and (Andy's
	 * crouch overlay pick t4) what's helping them hide or giving them away ({@code known}: one watching them knows their
	 * face); sent when it changes.
	 */
	private static void meter(ServerPlayer player, boolean known) {
		Meter m;
		if (touched(player) || !player.isAlive()) {
			m = new Meter(0, 0, false, Hearing.QUIET, 0);
		} else {
			BlockPos eyes = BlockPos.containing(player.getEyePosition());
			int held = Awareness.heldLight(player);
			int light = Mth.clamp(Math.max(player.level().getMaxLocalRawBrightness(eyes), held), 0, 15);
			int noise = (int) Math.min(63L, Math.round(Hearing.noiseOf(player)));
			m = new Meter(noise, light, Awareness.bleeding(player), Hearing.voiceOf(player.getUUID()), ways(player, light, held, known));
		}
		Long last = METERED.put(player.getUUID(), m.packed());
		if (last == null || last != m.packed()) {
			ServerPlayNetworking.send(player, m);
		}
	}

	/** {@link Meter#ways}: the same things {@link #sight} weighs, as bits (lit up counts the light that gives you away). */
	private static int ways(ServerPlayer player, int light, int held, boolean known) {
		int ways = 0;
		if (player.isCrouching()) {
			ways |= Meter.CROUCHED;
		}
		if (!MOVING.getOrDefault(player.getUUID(), true)) {
			ways |= Meter.STILL_NOW;
		}
		if (RogueExtras.inCover(player)) {
			ways |= Meter.COVERED;
		}
		ServerLevel level = player.level();
		if (level.isRainingAt(player.blockPosition()) || Mist.sight(level, player.getEyePosition()) < 1.0) {
			ways |= Meter.WEATHER;
		}
		if (light <= Meter.DARK_AT && !player.isOnFire() && !player.hasEffect(MobEffects.GLOWING)) {
			ways |= Meter.DARK;
		}
		if (held > 0) {
			ways |= Meter.TORCH;
		}
		if (player.isSprinting()) {
			ways |= Meter.SPRINTING;
		}
		if (known) {
			ways |= Meter.KNOWN_FACE;
		}
		if (light >= Noticers.LIT || player.isOnFire() || player.hasEffect(MobEffects.GLOWING)) {
			ways |= Meter.LIT_UP;
		}
		return ways;
	}

	/**
	 * (0.7.136) Andy: "sneaking near enemies undetected should passively grow your stealth skill". Every gauge update
	 * {@code player} spends sneaking past an unaware monster ({@code past}: 1 near, 2 close) counts toward a little Stealth
	 * experience. Spotted or hunted, the count starts over.
	 */
	private static void sneakPast(ServerPlayer player, int past, boolean seen) {
		if (seen) {
			SNEAKING_PAST.remove(player.getUUID());
			return;
		}
		if (past <= 0) {
			return;
		}
		int ticks = SNEAKING_PAST.getOrDefault(player.getUUID(), 0) + GAUGE_TICKS * past;
		if (ticks >= SNEAK_PAST_TICKS) {
			ticks -= SNEAK_PAST_TICKS;
			Skills.sneakPast(player);
		}
		SNEAKING_PAST.put(player.getUUID(), ticks);
	}

	/** 0 if {@code mob} takes no notice of {@code player}; else 1 to {@link #FILL_STEPS}, as they come from where it could just see them to where it would spot them. */
	private static int noticing(ServerLevel level, Mob mob, ServerPlayer player) {
		double follow = mob.getAttributes().hasAttribute(Attributes.FOLLOW_RANGE) ? mob.getAttributeValue(Attributes.FOLLOW_RANGE) : 16.0;
		// (0.7.600) a stalking wolf keeps its interest to itself
		if (mob.getTarget() != null || mob.distanceTo(player) >= follow || !mob.hasLineOfSight(player) || com.jaymoskingdoms.wild.WolfStalkers.stalking(mob)) {
			return 0;
		}
		double spot = Math.max(2.0, follow * player.getVisibilityPercent(level, mob));
		double dist = mob.distanceTo(player);
		if (dist >= follow || spot >= follow) {
			return dist < spot ? FILL_STEPS : 0;
		}
		double share = dist <= spot ? 1.0 : (follow - dist) / (follow - spot);
		return Math.max(1, (int) Math.round(share * FILL_STEPS));
	}

	// ---- unaware blows -------------------------------------------------------------------------------------------------

	/**
	 * {@code target} is a hostile or neutral mob that isn't after {@code player} and can't see them: they're behind it, or it
	 * is searching. A boss only while it is after no one at all (the dragon, which never targets anyone, only while perched);
	 * a tame pet (a wolf: other pets aren't hostile or neutral) never of its own owner.
	 */
	public static boolean unaware(LivingEntity target, ServerPlayer player) {
		if (!(target instanceof Mob mob) || !sensing(mob) || mob instanceof TamableAnimal tame && tame.isOwnedBy(player) || !mob.isAlive()
			|| mob.getTarget() == player || com.jaymoskingdoms.wild.WolfStalkers.stalking(mob, player) || boss(mob) && mob.getTarget() != null
			|| mob instanceof EnderDragon dragon && !(dragon.getPhaseManager().getCurrentPhase() instanceof AbstractDragonSittingPhase)) {
			return false;
		}
		return searchingFor(mob, player) || !inCone(mob, player);
	}

	/** {@code target} is still in its hurt cooldown and would turn this blow away (vanilla's {@code hurtServer}): no bonus, no feedback. */
	public static boolean cooling(LivingEntity target, DamageSource source) {
		return target.damageCooldownTime > 10 && !source.is(DamageTypeTags.BYPASSES_COOLDOWN);
	}

	/**
	 * What an unaware blow of {@code blow} deals {@code target}: on a boss, no more than {@link #BOSS_BLOW_SHARE} of its health,
	 * never less than {@link #BOSS_BLOW_MIN_MULT} times {@code plain} (more than the plain blow, so the hurt mixin still sees
	 * the hidden blade's assassination as its own and doesn't add a sneak attack on top).
	 */
	public static float unawareBlow(LivingEntity target, float plain, float blow) {
		if (!(target instanceof Mob mob) || !boss(mob)) {
			return blow;
		}
		return Math.max(plain * BOSS_BLOW_MIN_MULT, Math.min(blow, mob.getMaxHealth() * BOSS_BLOW_SHARE));
	}

	/** Whether {@code player}'s hidden blade can assassinate {@code target} (Assassinate, and it is unaware of them). */
	public static boolean assassinable(LivingEntity target, ServerPlayer player) {
		return Skills.rank(player, Skills.Perk.ASSASSINATE) > 0 && unaware(target, player);
	}

	/** Whether {@code player} strikes {@code target} from its rear ({@link #REAR_DOT}), flat, against where it looks. */
	public static boolean fromRear(LivingEntity target, ServerPlayer player) {
		Vec3 to = player.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		Vec3 look = target.getViewVector(1.0F).multiply(1.0, 0.0, 1.0);
		if (target instanceof EnderDragon) {
			// (the dragon's look runs backwards, as in inCone)
			look = look.scale(-1.0);
		}
		if (to.lengthSqr() < 1.0E-4 || look.lengthSqr() < 1.0E-4) {
			return false;
		}
		return to.normalize().dot(look.normalize()) <= REAR_DOT;
	}

	/**
	 * What a blow deals, from {@code amount}: a player's melee blow on a monster that is unaware of them is a sneak attack
	 * (Sneak Attack's {@link #SNEAK_ATTACK_RANK_MULT}, with the perk and from its rear, {@link #REAR_DOT}). Never on a player, or one of the Combat Arts' own blows.
	 */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		float mult = sneakAttack(target, source);
		if (mult <= 0.0F) {
			return backstabbed(target, source, amount);
		}
		if (!(source.getEntity() instanceof ServerPlayer sp)) {
			return amount;
		}
		long now = sp.level().getGameTime();
		long[] last = STRUCK.get(sp.getUUID());
		if (last != null && last[0] == target.getId() && last[1] == now) {
			return amount;
		}
		STRUCK.put(sp.getUUID(), new long[] {target.getId(), now});
		if (sp.level() instanceof ServerLevel level) {
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.8F, 0.8F);
			level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 10, 0.25, 0.3, 0.25, 0.2);
			PowersCompat.critCue(level, target.position().add(0.0, target.getBbHeight() * 0.6, 0.0), sp);
		}
		sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.senses.sneak_attack").withStyle(ChatFormatting.GRAY));
		Skills.sneakAttack(sp, now);
		// (0.7.514) Ambusher and Cutthroat
		Bridges.sneakAttack(sp, target);
		return unawareBlow(target, amount, amount * mult);
	}

	/**
	 * What {@link #dealt} would multiply this blow by as a sneak attack, or 0 if it isn't one. Changes nothing, so it can be
	 * asked earlier in the same blow ({@link ThiefSneak}, whose burst doesn't stack with it).
	 */
	public static float sneakAttack(LivingEntity target, DamageSource source) {
		if (CombatArts.striking() || target instanceof Player || !(source.getEntity() instanceof ServerPlayer sp)
			|| source.getDirectEntity() != sp || !source.is(DamageTypes.PLAYER_ATTACK) || sp.isSpectator() || target == sp || !unaware(target, sp)) {
			return 0.0F;
		}
		int rank = Skills.rank(sp, Skills.Perk.SNEAK_ATTACK);
		if (rank <= 0 || !fromRear(target, sp) || cooling(target, source)) {
			return 0.0F;
		}
		// Jaymo's Powers' sneak attack power (a held dagger, the hidden blade) multiplies it
		return SNEAK_ATTACK_RANK_MULT[Math.min(rank, SNEAK_ATTACK_RANK_MULT.length) - 1] * CritPower.sneak(sp);
	}

	/**
	 * (hs_backstab) What a melee blow from a mob's rear deals for anyone: {@link #BACKSTAB_MULT} times {@code amount}. Not with the
	 * Sneak Attack perk (its own is bigger and unchanged), not a Thief (whose burst is {@link ThiefSneak}), not on a boss, a pet of
	 * theirs or a mob already after them, and none for a player sworn to a patron whose law holds {@code sneak_attack}: it never
	 * rewards what that law forbids (and this adds no break: the commandment's own hook is untouched).
	 */
	static float backstabbed(LivingEntity target, DamageSource source, float amount) {
		if (CombatArts.striking() || !(target instanceof Mob mob) || !sensing(mob) || boss(mob) || !(source.getEntity() instanceof ServerPlayer sp)
			|| source.getDirectEntity() != sp || !source.is(DamageTypes.PLAYER_ATTACK) || sp.isSpectator() || mob.getTarget() == sp
			|| mob instanceof TamableAnimal tame && tame.isOwnedBy(sp)
			|| Skills.rank(sp, Skills.Perk.SNEAK_ATTACK) > 0 || Classes.is(sp, Classes.PlayerClass.THIEF) || Commandments.forbids(sp, "sneak_attack")
			|| !mob.isAlive() || !fromRear(mob, sp) || cooling(mob, source)) {
			return amount;
		}
		if (sp.level() instanceof ServerLevel level) {
			Vec3 at = mob.position().add(0.0, mob.getBbHeight() * 0.6, 0.0);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.5F, 1.0F);
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 5, 0.2, 0.25, 0.2, 0.2);
			PowersCompat.critCue(level, at, sp);
		}
		// (hs_attrs) the sneak attack power scales the bonus part: a dagger backstabs harder
		return amount * (1.0F + (BACKSTAB_MULT - 1.0F) * CritPower.sneak(sp));
	}
}
