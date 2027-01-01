package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.NoOneShot;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.20.67) Andy: "explosions (dependent on proximity) have a higher chance to gib mobs and players on death and
 * dismember survivors." How close a body was to a blast ({@link #closeness}: 1 at its centre, 0 at the edge of its reach,
 * weighed by how big the blast is, a TNT's or more counting in full) sets two chances:
 * <ul>
 * <li><b>Gibbed</b>, killed by it ({@link #gibChance}): the body is blown apart. A person's head and every limb fly off
 * ({@link Dismember#blastOff}; a skeleton's shatter), and Jaymo's Kitchen bursts what's left of a mob into chunks (it
 * reads {@link #GIB_TAG}; {@link #NO_GIB_TAG} keeps the body whole). A player leaves only their torso as a corpse, and
 * comes back with just the parts they had lost before it (a blast that tears you apart isn't a lasting wound).</li>
 * <li><b>Dismembered</b>, surviving it, standing or downed ({@link #limbChance}): an arm or a leg comes off, two now and
 * then. Never the head: that's a killing.</li>
 * </ul>
 * The rules stay: a person a blast would kill goes down instead unless it gibs them (as a beheading or a halving ends
 * them, {@code Downed}); Rubber-folk it gibs lose every limb but keep their head and go down, to mend with a swallow in
 * time as when cut in half ({@link Dismember#split}); beheading still kills them. Their limbs come off easier, as on a
 * blade ({@link Dismember#RUBBER_SEVER_SCALE}), and Will's Grim Hand counts for whoever is behind the blast.
 * <p>A blunderbuss's shot (our TaCZ one's or WeaponMod's: {@link #blunderShot}) at close range tears like a blast, its closeness by how near the
 * shooter stood ({@link #SHOT_REACH}), all its pellets counting as one hit ({@link #SHOT_TICKS}). Most often it takes a
 * limb, from the living or the dead ({@link #SHOT_LIMB_SCALE}); it blows a body apart only when that one shot killed it
 * from full health ({@link #ONE_SHOT_HEALTH}).
 * <p>Andy (2026-11-18, a mutant zombie's slams through a pillager camp): "the slams and any attack of that magnitude should
 * dismember more often and knockback especially if the enemy is downed, theres just simply no place else for that force to
 * go, so obviously they get gibbed." A <b>crushing blow</b> ({@link #crushing}: a slam's shockwave ({@link #CRUSHING}: the
 * mutant zombie's and the Hulk Hammer's), or a blow struck by hand or body, not shot or blown, of {@link #CRUSH_DAMAGE} or
 * more from something at least {@link #CRUSH_BULK} times the body's bulk, or of {@link #CRUSH_ANY} from anyone) tears like a
 * blast at point-blank:
 * <ul>
 * <li>On someone <b>downed</b> it bursts them ({@link #CRUSH_DOWNED_GIB}): the ground takes what the body can't. One knocked
 * out cold is no safer ({@code Downed}). Rubber-folk lose every limb and stay down to mend, as from a blast.</li>
 * <li>Killing, or downing, someone standing, it bursts them {@link #CRUSH_GIB} of the time; else the part it lands on comes
 * off more often than a club's ({@link Dismember#lethalPart}, {@link #CRUSH_SEVER}).</li>
 * <li>Lived through, it takes an arm or a leg {@link #CRUSH_LIMB} of the time (a second now and then), and throws the body
 * ({@link #CRUSH_THROW}, {@link #CRUSH_LIFT}), less as it resists being knocked back. A throw is set after the tick's moves,
 * so the one striking (a mutant's seismic wave nudges what it hits) can't soften it.</li>
 * </ul>
 * Only the Stoneborn are never burst, as with blasts.
 * <p>Andy (2026-11-20, a mule burst by one crossbow bolt to the head): "gibs need to be turned down realistically". A body
 * comes apart only under force far beyond what kills it:
 * <ul>
 * <li>A body bigger than a man is that much harder to burst ({@link #sizeScale}): the chance is cut by its bulk over a
 * man's ({@link #MAN_BULK}), so a horse or a mule bursts about a fifth as often, a cow about half as often. Smaller bodies
 * are no easier than a man.</li>
 * <li>A crushing blow bursts someone on their feet only if the one blow could have killed them from full health
 * ({@link #CRUSH_GIB_OVERKILL}); a lesser killing blow still takes the part it lands on as before.</li>
 * <li>A crushing blow is struck in reach ({@link #CRUSH_REACH}): a spell or a shot that counts as the caster's own hand
 * (another mod's damage with no projectile) is never one.</li>
 * </ul>
 * Someone downed under a slam still bursts as before: the ground takes what the body can't.
 * <p>Andy (2026-11-21, a guard burst in a fight at a drill): "bodies should not be exploding like that especially not
 * from a sword slice". A blow from a blade ({@link #blade}: a sword or an axe in hand) cuts; it is never a crushing blow,
 * however hard it lands.
 */
public final class BlastGore {
	/** A blast this big (radius; TNT's is 4) counts in full; a smaller one's closeness is scaled by the root of its share. */
	public static final float FULL_RADIUS = 4.0F;
	/** Gibbed on death: none at or below this closeness, rising evenly to {@link #GIB_MAX} at the centre. */
	public static final float GIB_FROM = 0.25F, GIB_MAX = 0.95F;
	/** A survivor loses a limb: none at or below this closeness, rising evenly to {@link #LIMB_MAX} at the centre. */
	public static final float LIMB_FROM = 0.15F, LIMB_MAX = 0.25F;
	/**
	 * Andy (2026-11-24): "blasts on downed enemies should blow limbs off". A body already down when a blast hits it loses a
	 * limb at this many times a standing survivor's chance ({@link #limbChance}): half the time at the blast's centre.
	 */
	public static final float DOWNED_LIMB_SCALE = 2.0F;
	/** After one limb, a second goes at this share of the chance. */
	public static final float SECOND_LIMB = 0.4F;
	/** A body killed but not gibbed keeps this share of a survivor's chance to lose a limb onto the corpse. */
	public static final float CORPSE_LIMB = 0.6F;
	/** A blunderbuss shot's closeness: 1 with the shooter on top of the body, 0 this far away (blocks) or more. */
	public static final double SHOT_REACH = 6.0;
	/** A blunderbuss shot's pellets landing on a body within this many ticks of the first are the one shot. */
	public static final int SHOT_TICKS = 4;
	/** A shot takes a limb this much more readily than a blast (at most certain); the corpse's lesser share doesn't apply. */
	public static final float SHOT_LIMB_SCALE = 2.0F;
	/** A shot gibs only a body it killed from at least this share of its health (from full, give or take). */
	public static final float ONE_SHOT_HEALTH = 0.99F;
	/** WeaponMod's blunderbuss shot. */
	private static final Identifier BLUNDER_SHOT = Identifier.fromNamespaceAndPath("weaponmod", "shot");
	/** With no blast to measure from (another mod's blast damage), this much damage counts as point-blank. */
	public static final float FALLBACK_FULL_DAMAGE = 40.0F;
	/** Kingdoms' Stoneborn heritage tag: Andy, "noone but stoneborn are exempt" (from being blown apart; they still lose limbs). */
	public static final String STONE_TAG = "jaymoskingdoms_heritage_stoneborn";
	/** The scoreboard tags Jaymo's Kitchen reads on a body dying of a blast: blown apart, or left whole. */
	public static final String GIB_TAG = "jaymoskitchen.gib", NO_GIB_TAG = "jaymoskitchen.no_gib";
	/** Damage that's always a crushing blow ({@link #crushing}): a slam's shockwave. */
	public static final net.minecraft.tags.TagKey<net.minecraft.world.damagesource.DamageType> CRUSHING_TYPES =
		net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE, JaymosPowers.id("crushing"));
	/** A crushing blow ({@link #crushing}): this much damage from a body at least {@link #CRUSH_BULK} times as bulky, or {@link #CRUSH_ANY} from any. */
	public static final float CRUSH_DAMAGE = 9.0F, CRUSH_BULK = 3.0F, CRUSH_ANY = 18.0F;
	/** A crushing blow bursts someone downed this often, and someone it kills (or downs) on their feet this often. */
	public static final float CRUSH_DOWNED_GIB = 1.0F, CRUSH_GIB = 0.35F;
	/** A crushing blow that kills or downs without bursting takes the part it landed on this often (a club's never does: {@link Dismember#lethalPart}). */
	public static final float CRUSH_SEVER = 0.25F;
	/** Someone living through a crushing blow loses a limb this often (before small bodies, Rubber-folk and Grim Hand). */
	public static final float CRUSH_LIMB = 0.175F;
	/**
	 * A crushing blow of {@link #CRUSH_DAMAGE} throws the body this fast across (blocks a tick; more for more, up to half
	 * again) and up: a few blocks, not across the field (Andy, of ragdolls flung by a bear: "the super knockback ragdolls
	 * are back. can we tame them"). A body knocked limp by it takes less still (Kitchen caps a ragdoll's carry).
	 */
	public static final double CRUSH_THROW = 0.5, CRUSH_LIFT = 0.3;
	/**
	 * Bodies burst {@link #BURSTS_MORE_SCALE} times as often as their bulk alone allows ({@link #sizeScale}): Andy
	 * (2026-12-03), of the mutant zombies, so rarely blown apart for their size: "Reduce rarity by 15% for now".
	 */
	public static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> BURSTS_MORE =
		net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, JaymosPowers.id("bursts_more"));
	public static final float BURSTS_MORE_SCALE = 1.15F;
	/** A man's bulk (a player's box: 0.6 by 0.6 by 1.8): a bulkier body's burst chance is cut by its bulk over this ({@link #sizeScale}). */
	public static final double MAN_BULK = 0.6 * 0.6 * 1.8;
	/** A crushing blow bursts someone standing only if it was at least this share of their full health (one blow that could kill them from full). */
	public static final float CRUSH_GIB_OVERKILL = 1.0F;
	/** A crushing blow by hand or body lands within this many blocks of the body's edge, measured from the striker's edge. */
	public static final double CRUSH_REACH = 3.5;

	private static final Identifier PHASE = JaymosPowers.id("blast_gib");
	/** Before anything else hears of a blow (Downed takes a blow on the downed for itself): whether it's crushing. */
	private static final Identifier CRUSH_PHASE = JaymosPowers.id("crushing_blow");
	private static final int[] LIMBS = {Dismember.RIGHT_ARM, Dismember.LEFT_ARM, Dismember.RIGHT_LEG, Dismember.LEFT_LEG};

	/** A vanilla blast going off ({@link #begin}/{@link #end}, by BlastGoreMixin): its centre and radius, innermost last. */
	private record Blast(Vec3 centre, float radius) {
	}

	private static final Deque<Blast> GOING_OFF = new ArrayDeque<>();
	/** A body's gib already rolled for the blow that's killing it (game time, and whether it's gibbed). */
	private static final Map<LivingEntity, long[]> ROLLED = new WeakHashMap<>();
	/** A body under a blunderbuss shot: the tick its first pellet landed, its health before it, and whether a limb was rolled. */
	private static final Map<LivingEntity, long[]> SHOTS = new WeakHashMap<>();
	/** A body already down that a blast's limbs were rolled for this tick (game time), so its after-damage doesn't roll again. */
	private static final Map<LivingEntity, Long> DOWNED_ROLLED = new WeakHashMap<>();
	/** A body under a crushing blow this tick (game time). */
	private static final Map<LivingEntity, Long> CRUSHING = new WeakHashMap<>();
	/** Bodies a crushing blow throws at the end of this tick: the way across (a unit vector) and how fast. */
	private static final Map<LivingEntity, double[]> THROWS = new WeakHashMap<>();
	/**
	 * A player or an NPC (built like a person) a crushing blow throws is floored this often, as the throw is real knockback
	 * (Andy, "lower that chance by 80% and require targeted hits to the legs, knockback or explosions", then "npcs can get
	 * the same resilience", then "players 1 in 5, npcs 1 in 2"; a player's then goes through {@code fight.Footing}). Only when Kitchen's own heavy-blow roll didn't
	 * count the blow as knockback already ({@link #kitchenCounts}), so no blow gets two rolls. The topple is small: the
	 * throw itself is in their speed, which Kitchen's limp carries on.
	 */
	public static final float PLAYER_THROW_FLOOR_CHANCE = 0.2F, NPC_THROW_FLOOR_CHANCE = 0.5F;
	private static final double THROW_TOPPLE = 0.1, THROW_TOPPLE_LIFT = 0.04;
	/** A player blown apart → the parts they'd lost before it (all they come back without). */
	private static final Map<UUID, Integer> BEFORE = new HashMap<>();

	private BlastGore() {
	}

	public static void init() {
		// after Downed's last word: the death goes through, so the body may be blown apart (Downed rolls its own first)
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(Event.DEFAULT_PHASE, PHASE);
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(com.jaymospowers.core.wounds.Downed.lastPhase(), PHASE);
		ServerLivingEntityEvents.ALLOW_DEATH.register(PHASE, (entity, source, amount) -> {
			if (gore(entity, source) && entity.level() instanceof ServerLevel) {
				boolean gib = gibs(entity, source, amount);
				entity.removeTag(gib ? NO_GIB_TAG : GIB_TAG);
				entity.addTag(gib ? GIB_TAG : NO_GIB_TAG);
			} else {
				// (Kitchen takes a gib tag on any death as a shot's, so none is left over from a death that didn't happen)
				entity.removeTag(GIB_TAG);
			}
			return true;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (gore(entity, source) && entity.level() instanceof ServerLevel) {
				died(entity, source);
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.addPhaseOrdering(CRUSH_PHASE, Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(CRUSH_PHASE, (entity, source, amount) -> {
			if (crushing(entity, source, amount)) {
				CRUSHING.put(entity, entity.level().getGameTime());
			}
			return true;
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (blunderShot(source) && entity.level() instanceof ServerLevel) {
				shot(entity);
			}
			if (gore(entity, source) && entity.level() instanceof ServerLevel) {
				before(entity);
			}
			return true;
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!blocked && gore(entity, source) && entity.isAlive() && entity.level() instanceof ServerLevel) {
				survived(entity, source, taken);
			}
			if (!blocked && crushedNow(entity) && entity.isAlive()) {
				thrown(entity, source, base);
			}
		});
		// (a blast that threw mid-way leaves nothing behind for the next)
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			GOING_OFF.clear();
			throwAll();
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			newPlayer.removeTag(GIB_TAG);
			newPlayer.removeTag(NO_GIB_TAG);
			Integer before = BEFORE.remove(newPlayer.getUUID());
			if (before != null && !alive) {
				// (Dismember has just carried the stumps over: those the blast made grow back)
				Dismember.restore(newPlayer, before & ~Dismember.HEAD);
			}
		});
	}

	// ---- the blast going off ---------------------------------------------------------------------------------------------

	/** A vanilla explosion starts hurting things (BlastGoreMixin). */
	public static void begin(ServerExplosion explosion) {
		GOING_OFF.push(new Blast(explosion.center(), explosion.radius()));
	}

	/** ...and is done. */
	public static void end() {
		GOING_OFF.poll();
	}

	public static boolean blast(DamageSource source) {
		return source.is(DamageTypeTags.IS_EXPLOSION) || blasting != null && source.getEntity() == blasting;
	}

	/** Whose blows count as a blast just now ({@link #asBlast}), or null. */
	private static @Nullable Entity blasting;

	/**
	 * Andy (2026-12-01), of a Z Fighter's ki blast: "it should just operate like an explosive". The blows {@code by} deals in
	 * {@code hurt} (with their own damage, not an explosion's) count as a blast of {@code radius} going off at {@code centre}:
	 * bodies killed close in may be blown apart and survivors may lose limbs, as under any explosion ({@link #closeness}).
	 */
	public static void asBlast(Entity by, Vec3 centre, float radius, Runnable hurt) {
		Entity before = blasting;
		blasting = by;
		GOING_OFF.push(new Blast(centre, radius));
		try {
			hurt.run();
		} finally {
			GOING_OFF.poll();
			blasting = before;
		}
	}

	/**
	 * Andy (2026-12-01): "humanoids resist the gibbing and laser dismember unless they are below 20% health, so it acts more like
	 * an execution/ fight ender". Someone built like a person ({@link Dismember#canLoseParts}) is burst, or loses a limb to a
	 * blast, shot or laser, only at or under this share of their health, or downed.
	 */
	public static final float FIGHT_OVER_HEALTH = 0.2F;
	/** Each body's health and whether it was down as the first gore of this tick reached it: {game time, health bits, downed}. */
	private static final Map<LivingEntity, long[]> HIT_FROM = new WeakHashMap<>();

	/** Notes {@code entity}'s state before this tick's first gore blow ({@link #fightOver}). */
	private static void before(LivingEntity entity) {
		long now = entity.level().getGameTime();
		long[] was = HIT_FROM.get(entity);
		if (was == null || was[0] != now) {
			HIT_FROM.put(entity, new long[] {now, Float.floatToIntBits(entity.getHealth()),
				com.jaymospowers.core.wounds.Downed.isDowned(entity) ? 1 : 0});
		}
	}

	/**
	 * Whether {@code entity}'s fight is over enough to be torn ({@link #FIGHT_OVER_HEALTH}): anything not built like a person
	 * always is; a person only if down, or at or under the share of their health, as they were before this tick's first blast,
	 * shot or crushing blow on them (or now, if none has landed this tick).
	 */
	public static boolean fightOver(LivingEntity entity) {
		// (a brute, a mutant zombie, loses parts as a person does but isn't one: the rule is for people)
		if (!Dismember.canLoseParts(entity) || Dismember.brute(entity)) {
			return true;
		}
		long[] was = HIT_FROM.get(entity);
		boolean fresh = was != null && was[0] == entity.level().getGameTime();
		float health = fresh ? Float.intBitsToFloat((int) was[1]) : entity.getHealth();
		boolean down = fresh ? was[2] != 0 : com.jaymospowers.core.wounds.Downed.isDowned(entity);
		return down || health <= entity.getMaxHealth() * FIGHT_OVER_HEALTH;
	}

	/** {@code entity} is being torn by a blast, a blunderbuss shot or a crushing blow ({@link #crushedNow}). */
	static boolean gore(LivingEntity entity, DamageSource source) {
		return blast(source) || blunderShot(source) || crushedNow(entity);
	}

	/**
	 * Whether {@code source}'s blow of {@code amount} on {@code target} is a crushing one: a slam's shockwave
	 * ({@link #CRUSHING_TYPES}), or struck by a living thing with its own hand or body (a golem's swing; not an arrow, a
	 * thrown thing or a blast), of {@link #CRUSH_ANY} or more, or of {@link #CRUSH_DAMAGE} or more from something at least
	 * {@link #CRUSH_BULK} times the body's bulk.
	 */
	public static boolean crushing(LivingEntity target, DamageSource source, float amount) {
		if (!(target.level() instanceof ServerLevel) || blast(source) || blunderShot(source) || source.getEntity() == target) {
			return false;
		}
		if (bookkept(source, amount)) {
			// (Andy: a digger "has no realistic way" to burst someone) a death let come, credited to whoever felled them, is
			// dealt as one endless blow; it is no blow of theirs, so their size and strength decide nothing here
			return false;
		}
		if (source.is(CRUSHING_TYPES)) {
			return true;
		}
		if (amount < CRUSH_DAMAGE || blade(source) || !(source.getEntity() instanceof LivingEntity by) || source.getDirectEntity() != by || !inReach(by, target)) {
			return false;
		}
		return amount >= CRUSH_ANY || bulk(by) >= CRUSH_BULK * bulk(target);
	}

	/**
	 * Whether this is no blow at all but a death dealt by the rules: a downed body finished ({@code Downed}), a head or body
	 * gone black ({@code Wounds}), a bleed-out, or any kill dealt as {@code Float.MAX_VALUE}. A crushing blow that led to it
	 * was already counted when it landed ({@link #crushedNow}, the same tick).
	 */
	private static boolean bookkept(DamageSource source, float amount) {
		return amount >= Float.MAX_VALUE || source.is(com.jaymospowers.core.wounds.Wounds.WOUNDS_DAMAGE)
			|| source.is(com.jaymospowers.core.wounds.Bleeding.BLEEDING_DAMAGE);
	}

	/**
	 * {@code target} dies under something's whole weight this tick (a ravager's or the warden's execution,
	 * {@code MobExecutions}): its death is a crushing one, as a slam's is.
	 */
	public static void crushes(LivingEntity target) {
		if (target.level() instanceof ServerLevel) {
			CRUSHING.put(target, target.level().getGameTime());
		}
	}

	/** Whether {@code source}'s blow was struck with a blade (a sword or an axe), which cuts and never crushes. */
	private static boolean blade(DamageSource source) {
		net.minecraft.world.item.ItemStack weapon = source.getWeaponItem();
		return weapon != null && !Fractures.blunt(weapon) && (weapon.is(net.minecraft.tags.ItemTags.SWORDS) || weapon.is(net.minecraft.tags.ItemTags.AXES));
	}

	/** Whether {@code by} stands close enough to {@code target} to have struck it by hand or body ({@link #CRUSH_REACH} between their edges). */
	private static boolean inReach(LivingEntity by, LivingEntity target) {
		double dx = by.getX() - target.getX(), dz = by.getZ() - target.getZ();
		double across = Math.sqrt(dx * dx + dz * dz) - (by.getBbWidth() + target.getBbWidth()) * 0.5;
		return across <= CRUSH_REACH;
	}

	/**
	 * How much harder {@code body} is to burst than a man: 1 for a man-sized body or smaller, else a man's bulk over its own
	 * ({@link #MAN_BULK}). Andy: a shot to a mule's head shouldn't obliterate it.
	 */
	public static float sizeScale(LivingEntity body) {
		double bulk = bulk(body);
		return bulk <= MAN_BULK ? 1.0F : (float) (MAN_BULK / bulk);
	}

	/** Whether {@code target} is under a crushing blow this tick ({@link #crushing}). */
	public static boolean crushedNow(LivingEntity target) {
		Long at = CRUSHING.get(target);
		return at != null && at == target.level().getGameTime();
	}

	/** How bulky a body is: its box's width across both ways, times its height (or what an op set, times a man's). */
	public static double bulk(LivingEntity e) {
		Float set = com.jaymospowers.core.reader.GoreOverrides.weight(e.getType());
		if (set != null) {
			return set * MAN_BULK;
		}
		return (double) e.getBbWidth() * e.getBbWidth() * e.getBbHeight();
	}

	/** A body that lived through a crushing blow of {@code base} is thrown away from whoever struck it, at the tick's end. */
	private static void thrown(LivingEntity entity, DamageSource source, float base) {
		Vec3 from = source.getSourcePosition();
		if (from == null) {
			return;
		}
		double dx = entity.getX() - from.x, dz = entity.getZ() - from.z;
		double length = Math.sqrt(dx * dx + dz * dz);
		if (length < 0.01) {
			double angle = entity.getRandom().nextDouble() * Math.PI * 2.0;
			dx = Math.cos(angle);
			dz = Math.sin(angle);
			length = 1.0;
		}
		double resist = Mth.clamp(entity.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
		double speed = CRUSH_THROW * Mth.clamp(base / CRUSH_DAMAGE, 1.0F, 1.5F) * (1.0 - resist);
		// (the way across, how fast, and how much of the lift: what it doesn't resist)
		if (speed > 0.05) {
			boolean person = entity instanceof ServerPlayer
				|| entity instanceof net.minecraft.world.entity.Mob && com.jaymospowers.core.wounds.Wounds.plan(entity) == BodyPlan.HUMANOID;
			boolean floor = person && !source.is(DamageTypeTags.IS_EXPLOSION) && !kitchenCounts(entity, source);
			THROWS.put(entity, new double[] {dx / length, dz / length, speed, 1.0 - resist, floor ? 1.0 : 0.0});
		}
	}

	/** Every body a crushing blow threw this tick flies (unless it's already going faster: the blow's own throw, a slam into the ground). */
	private static void throwAll() {
		if (THROWS.isEmpty()) {
			return;
		}
		for (Map.Entry<LivingEntity, double[]> e : List.copyOf(THROWS.entrySet())) {
			LivingEntity body = e.getKey();
			double[] t = e.getValue();
			if (body.isRemoved() || !body.isAlive() || body.isPassenger()) {
				continue;
			}
			Vec3 v = body.getDeltaMovement();
			if (v.lengthSqr() >= t[2] * t[2]) {
				continue;
			}
			body.setDeltaMovement(t[0] * t[2], Math.max(v.y, CRUSH_LIFT * t[3]), t[1] * t[2]);
			body.needsSync = true;
			body.syncVelocity = true;
			if (t[4] > 0.0 && (body instanceof Player p ? com.jaymospowers.fight.Footing.falls(p, PLAYER_THROW_FLOOR_CHANCE) : body.getRandom().nextFloat() < NPC_THROW_FLOOR_CHANCE)) {
				if (body instanceof ServerPlayer player) {
					com.jaymospowers.power.web.KitchenCompat.knockLimp(player, t[0] * THROW_TOPPLE, THROW_TOPPLE_LIFT, t[1] * THROW_TOPPLE);
				} else if (body instanceof net.minecraft.world.entity.Mob mob) {
					// (floored from the way the blow came: the throw it's already taking carries the body on)
					com.jaymospowers.power.web.KitchenCompat.floorMob(mob, mob.position().subtract(t[0], 0.0, t[1]));
				}
			}
		}
		THROWS.clear();
	}

	/**
	 * Whether Kitchen's heavy-blow check (its LivingRagdolls.knocksBack) already counts this blow as knockback: the
	 * attacker's own attack knockback, a player's sprinting swing, or a Knockback weapon. Kept the same as Kitchen's.
	 */
	private static boolean kitchenCounts(LivingEntity target, DamageSource source) {
		float knock = 0.0F;
		if (source.getEntity() instanceof LivingEntity attacker && source.getDirectEntity() == attacker) {
			net.minecraft.world.entity.ai.attributes.AttributeInstance attribute =
				attacker.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_KNOCKBACK);
			if (attribute != null) {
				knock += (float) attribute.getValue();
			}
			if (attacker instanceof Player hitter && hitter.isSprinting()) {
				knock += 1.0F;
			}
		}
		net.minecraft.world.item.ItemStack weapon = source.getWeaponItem();
		if (weapon != null && !weapon.isEmpty() && target.level() instanceof ServerLevel level) {
			knock = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyKnockback(level, weapon, target, source, knock);
		}
		return knock > 0.0F;
	}

	/** A WeaponMod blunderbuss's shot, fired by someone (the closeness is measured from them). */
	public static boolean blunderShot(DamageSource source) {
		return source.getDirectEntity() != null && source.getEntity() != null
			&& (source.getDirectEntity() instanceof com.jaymospowers.armory.LeadShot shot && shot.kind() == com.jaymospowers.armory.LeadShot.Kind.PELLET
			|| BLUNDER_SHOT.equals(BuiltInRegistries.ENTITY_TYPE.getKey(source.getDirectEntity().getType())));
	}

	/** The blunderbuss shot {@code victim} is under: begun by this pellet if none landed in the last {@link #SHOT_TICKS}. */
	private static long[] shot(LivingEntity victim) {
		long now = victim.level().getGameTime();
		long[] shot = SHOTS.get(victim);
		if (shot == null || now - shot[0] > SHOT_TICKS) {
			shot = new long[] {now, Float.floatToIntBits(victim.getHealth()), 0};
			SHOTS.put(victim, shot);
		}
		return shot;
	}

	/** Whether the shot {@code victim} is under found them at full health (so it killed them with the one shot). */
	private static boolean fromFull(LivingEntity victim) {
		long[] shot = shot(victim);
		return Float.intBitsToFloat((int) shot[1]) >= victim.getMaxHealth() * ONE_SHOT_HEALTH;
	}

	/** Whether this shot may still take a limb from {@code victim} (once per shot), and it now has. */
	private static boolean limbRoll(LivingEntity victim) {
		long[] shot = shot(victim);
		boolean first = shot[2] == 0;
		shot[2] = 1;
		return first;
	}

	/**
	 * How close {@code victim} was to the blast hurting it, 0 to 1: one less its distance over the blast's reach (twice its
	 * radius, as vanilla measures it), times the root of the blast's size over {@link #FULL_RADIUS} (at most 1). With no
	 * vanilla blast going off, the damage stands in for it ({@link #FALLBACK_FULL_DAMAGE}).
	 */
	public static float closeness(LivingEntity victim, DamageSource source, float amount) {
		if (blunderShot(source)) {
			return (float) Mth.clamp(1.0 - Math.sqrt(victim.distanceToSqr(source.getEntity())) / SHOT_REACH, 0.0, 1.0);
		}
		Blast blast = GOING_OFF.peek();
		if (blast == null) {
			return Mth.clamp(amount / FALLBACK_FULL_DAMAGE, 0.0F, 1.0F);
		}
		double reach = Math.max(0.01, blast.radius() * 2.0);
		float near = (float) Mth.clamp(1.0 - Math.sqrt(victim.distanceToSqr(blast.centre())) / reach, 0.0, 1.0);
		return near * (float) Math.sqrt(Math.min(1.0F, blast.radius() / FULL_RADIUS));
	}

	// ---- which parts the blast can reach ----------------------------------------------------------------------------------

	/** Where each body's exposure to the blast going off was last worked out: {game time, centre, mask}. */
	private static final Map<LivingEntity, Object[]> EXPOSURE = new WeakHashMap<>();
	/** How far a part's sample point sits from the body's axis, as a share of its box's width, for an arm, a leg and a wing. */
	private static final double ARM_SIDE = 0.45, LEG_SIDE = 0.2, WING_SIDE = 0.7;

	/**
	 * The parts of {@code victim} that have a clear line to the vanilla blast hurting it ({@code source}), as a mask of
	 * {@link BodyPart#ordinal} bits: a part behind a wall, or a pillar, isn't hit. -1 when this isn't a blast with a known
	 * centre (every part counts), and if no part is clear (the blast reached it some other way) every part is too.
	 */
	public static int exposure(LivingEntity victim, DamageSource source) {
		Blast blast = GOING_OFF.peek();
		BodyPlan plan = BodyPlan.of(victim);
		if (!blast(source) || blast == null || plan == null || !(victim.level() instanceof ServerLevel level)) {
			return -1;
		}
		long now = level.getGameTime();
		Object[] cached = EXPOSURE.get(victim);
		if (cached != null && (Long) cached[0] == now && blast.centre().equals(cached[1])) {
			return (Integer) cached[2];
		}
		int mask = 0;
		for (int i = 0; i < plan.size(); i++) {
			BodyPart part = plan.part(i);
			if (clear(level, blast.centre(), samplePoint(victim, plan, part))) {
				mask |= 1 << part.ordinal();
			}
		}
		if (mask == 0) {
			mask = -1;
		}
		EXPOSURE.put(victim, new Object[] {now, blast.centre(), mask});
		return mask;
	}

	/** Whether {@code limb} (a {@link Dismember} bit) is in {@code exposed} (from {@link #exposure}). */
	private static boolean open(int exposed, int limb) {
		BodyPart part = com.jaymospowers.core.wounds.Breaks.part(limb);
		return exposed == -1 || part == null || (exposed >> part.ordinal() & 1) != 0;
	}

	/** Whether {@code from} sees {@code to} with no block between. */
	private static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
		return level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty())).getType()
			== net.minecraft.world.phys.HitResult.Type.MISS;
	}

	/** About where {@code part} of {@code victim} is: a person's from its {@link LimbBoxes}, any other body's by height and side. */
	private static Vec3 samplePoint(LivingEntity victim, BodyPlan plan, com.jaymospowers.core.wounds.BodyPart part) {
		if (plan == BodyPlan.HUMANOID) {
			int limb = part == BodyPart.BODY ? LimbBoxes.TORSO : com.jaymospowers.core.wounds.Breaks.limb(part);
			for (LimbBoxes.Box box : LimbBoxes.of(victim)) {
				if (box.part() == limb) {
					return part == BodyPart.LEFT_FOOT || part == BodyPart.RIGHT_FOOT ? box.center().subtract(0.0, box.half()[1] * 0.8, 0.0) : box.center();
				}
			}
		}
		net.minecraft.world.phys.AABB box = victim.getBoundingBox();
		double h = box.getYsize(), w = box.getXsize();
		Vec3 right = Vec3.directionFromRotation(0.0F, victim.yBodyRot + 90.0F);
		Vec3 forward = Vec3.directionFromRotation(0.0F, victim.yBodyRot);
		Vec3 mid = new Vec3(victim.getX(), box.minY, victim.getZ());
		return switch (part) {
			case HEAD -> mid.add(forward.scale(plan == BodyPlan.QUADRUPED ? w * 0.4 : 0.0)).add(0.0, h * 0.88, 0.0);
			case LEFT_ARM -> mid.add(right.scale(-w * ARM_SIDE)).add(0.0, h * 0.6, 0.0);
			case RIGHT_ARM -> mid.add(right.scale(w * ARM_SIDE)).add(0.0, h * 0.6, 0.0);
			case LEFT_LEG -> mid.add(right.scale(-w * LEG_SIDE)).add(0.0, h * 0.25, 0.0);
			case RIGHT_LEG -> mid.add(right.scale(w * LEG_SIDE)).add(0.0, h * 0.25, 0.0);
			case LEFT_FOOT -> mid.add(right.scale(-w * LEG_SIDE)).add(0.0, h * 0.05, 0.0);
			case RIGHT_FOOT -> mid.add(right.scale(w * LEG_SIDE)).add(0.0, h * 0.05, 0.0);
			case FRONT_LEGS -> mid.add(forward.scale(w * 0.3)).add(0.0, h * 0.2, 0.0);
			case HIND_LEGS -> mid.add(forward.scale(-w * 0.3)).add(0.0, h * 0.2, 0.0);
			case LEGS -> mid.add(0.0, h * 0.2, 0.0);
			case WINGS -> mid.add(right.scale(w * WING_SIDE)).add(0.0, h * 0.6, 0.0);
			default -> mid.add(0.0, h * 0.55, 0.0);
		};
	}

	/** The blast's centre, if a vanilla one is going off (the way parts fly from). */
	private static @Nullable Vec3 centre(DamageSource source) {
		Blast blast = GOING_OFF.peek();
		return blast != null ? blast.centre() : source.getSourcePosition();
	}

	/** The chance a body killed this close ({@link #closeness}) is blown apart. */
	public static float gibChance(float closeness) {
		return GIB_MAX * Mth.clamp((closeness - GIB_FROM) / (1.0F - GIB_FROM), 0.0F, 1.0F);
	}

	/** The chance a survivor this close loses a limb (before Rubber-folk and Grim Hand). */
	public static float limbChance(float closeness) {
		return LIMB_MAX * Mth.clamp((closeness - LIMB_FROM) / (1.0F - LIMB_FROM), 0.0F, 1.0F);
	}

	// ---- dying of it -----------------------------------------------------------------------------------------------------

	/**
	 * Whether the blast killing {@code entity} blows it apart: rolled once per killing blow (Downed asks first, to let the
	 * gibbed die rather than go down; then the death itself). Creative and spectating players never are.
	 */
	public static boolean gibs(LivingEntity entity, DamageSource source, float amount) {
		// (a player on their feet takes a blast as that many times softer: PlayerToughness)
		amount = com.jaymospowers.core.wounds.PlayerToughness.felt(entity, source, amount);
		// (a player at full health goes down instead of dying to the one blow: NoOneShot)
		if (NoOneShot.spared(entity, source)) {
			return false;
		}
		if (!gore(entity, source) || entity instanceof Player p && (p.isCreative() || p.isSpectator()) || stone(entity)
			|| !fightOver(entity)) {
			return false;
		}
		long now = entity.level().getGameTime();
		long[] rolled = ROLLED.get(entity);
		if (rolled != null && rolled[0] == now) {
			return rolled[1] != 0;
		}
		boolean crush = !blast(source) && !blunderShot(source);
		// (a crushing blow lands as a blast's centre does)
		float closeness = crush ? 1.0F : closeness(entity, source, amount);
		boolean downedCrush = crush && com.jaymospowers.core.wounds.Downed.isDowned(entity);
		float chance = downedCrush ? CRUSH_DOWNED_GIB : crush ? CRUSH_GIB : gibChance(closeness);
		if (!downedCrush) {
			// (Andy: "gibs need to be turned down realistically") only overwhelming force bursts a body: a big one far less
			// often, and a crushing blow on someone standing only if it could have killed them from full
			chance *= sizeScale(entity);
			if (entity.getType().builtInRegistryHolder().is(BURSTS_MORE)) {
				chance = Math.min(1.0F, chance * BURSTS_MORE_SCALE);
			}
			if (crush && amount < entity.getMaxHealth() * CRUSH_GIB_OVERKILL) {
				chance = 0.0F;
			}
		}
		boolean gib = (!blunderShot(source) || fromFull(entity)) && entity.getRandom().nextFloat() < chance;
		ROLLED.put(entity, new long[] {now, gib ? 1 : 0, Float.floatToIntBits(closeness)});
		return gib;
	}

	/**
	 * (Downed, on a blast that gibs a Rubber-folk) every limb comes off, the head stays: they go down to mend, as when cut in
	 * half. True if anything came off (else they're whole of limb already, and a gib leaves nothing to save).
	 */
	public static boolean tearLimbs(LivingEntity entity, DamageSource source) {
		LivingEntity by = source.getEntity() instanceof LivingEntity living ? living : null;
		Vec3 from = centre(source);
		boolean any = false;
		for (int limb : LIMBS) {
			any |= Dismember.blastOff(entity, limb, by, from, true);
		}
		return any;
	}

	/** Whether {@code entity} is Stoneborn (never blown apart). */
	public static boolean stone(LivingEntity entity) {
		return entity.entityTags().contains(STONE_TAG);
	}

	/** A body just died of a blast: blown apart if it was rolled to be, else maybe a limb off onto the corpse. */
	private static void died(LivingEntity entity, DamageSource source) {
		long[] rolled = ROLLED.remove(entity);
		boolean gib = rolled != null && rolled[1] != 0;
		float closeness = rolled != null ? Float.intBitsToFloat((int) rolled[2]) : closeness(entity, source, 0.0F);
		if (!Dismember.canLoseParts(entity) || Vaporize.burnt(entity) || entity instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return;
		}
		LivingEntity by = source.getEntity() instanceof LivingEntity living ? living : null;
		Vec3 from = centre(source);
		if (gib) {
			if (entity instanceof ServerPlayer player) {
				BEFORE.put(player.getUUID(), Dismember.missing(player));
			}
			for (int part : Dismember.PARTS) {
				Dismember.blastOff(entity, part, by, from, true);
			}
			return;
		}
		boolean shot = blunderShot(source);
		if (shot && !limbRoll(entity) || !fightOver(entity)) {
			return;
		}
		if (entity.getRandom().nextFloat() < (shot ? 1.0F : CORPSE_LIMB) * chance(entity, by, limbBase(source, closeness), source)) {
			loseLimb(entity, by, from, source);
		}
	}

	// ---- living through it -----------------------------------------------------------------------------------------------

	/** A body that lived through a blast (standing, or just downed by it) may lose an arm or a leg, now and then two. */
	private static void survived(LivingEntity entity, DamageSource source, float taken) {
		boolean shot = blunderShot(source);
		// (a shot's pellets each hit light: the shot counts as one blow, rolled on its first pellet)
		if (!shot && taken < Dismember.MIN_DAMAGE || !Dismember.canLoseParts(entity) || entity instanceof Player p && (p.isCreative() || p.isSpectator())
			|| !fightOver(entity)) {
			return;
		}
		if (shot && !limbRoll(entity)) {
			return;
		}
		long[] rolled = ROLLED.get(entity);
		if (rolled != null && rolled[0] == entity.level().getGameTime() && rolled[1] != 0) {
			// a Rubber-folk the blast tore apart already (Downed): nothing more to take
			return;
		}
		Long downedAt = DOWNED_ROLLED.get(entity);
		if (downedAt != null && downedAt == entity.level().getGameTime()) {
			// (down before it hit: rolled already, at the downed's chance)
			return;
		}
		LivingEntity by = source.getEntity() instanceof LivingEntity living ? living : null;
		Vec3 from = centre(source);
		float chance = chance(entity, by, limbBase(source, closeness(entity, source, taken)), source);
		if (entity.getRandom().nextFloat() >= chance) {
			return;
		}
		if (loseLimb(entity, by, from, source) && entity.isAlive() && entity.getRandom().nextFloat() < chance * SECOND_LIMB) {
			loseLimb(entity, by, from, source);
		}
	}

	/**
	 * A blast hits {@code entity} while it's down and doesn't end it (Downed, before the damage, which the downed state may
	 * keep for itself): an arm or a leg comes off at {@link #DOWNED_LIMB_SCALE} times a survivor's chance, now and then two.
	 */
	public static void downedBlast(LivingEntity entity, DamageSource source, float amount) {
		if (!blast(source) || amount < Dismember.MIN_DAMAGE || !Dismember.canLoseParts(entity)
			|| entity instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return;
		}
		long now = entity.level().getGameTime();
		Long at = DOWNED_ROLLED.get(entity);
		if (at != null && at == now) {
			return;
		}
		DOWNED_ROLLED.put(entity, now);
		LivingEntity by = source.getEntity() instanceof LivingEntity living ? living : null;
		Vec3 from = centre(source);
		float chance = Math.min(1.0F, DOWNED_LIMB_SCALE * chance(entity, by, limbChance(closeness(entity, source, amount)), source));
		if (entity.getRandom().nextFloat() >= chance) {
			return;
		}
		if (loseLimb(entity, by, from, source) && entity.isAlive() && entity.getRandom().nextFloat() < chance * SECOND_LIMB) {
			loseLimb(entity, by, from, source);
		}
	}

	/** A survivor's chance to lose a limb before it's raised: a crushing blow's own, else by how close the blast was. */
	private static float limbBase(DamageSource source, float closeness) {
		return blast(source) || blunderShot(source) ? limbChance(closeness) : CRUSH_LIMB;
	}

	/** A survivor's (or a corpse's) chance from {@code base} ({@link #limbBase}), raised for a shot, for Rubber-folk and by Grim Hand, at most certain. */
	private static float chance(LivingEntity entity, @Nullable LivingEntity by, float base, DamageSource source) {
		float chance = base;
		if (blunderShot(source)) {
			chance *= SHOT_LIMB_SCALE;
		}
		if (Dismember.rubber(entity)) {
			chance *= Dismember.RUBBER_SEVER_SCALE;
		}
		chance *= com.jaymospowers.core.wounds.WillSkill.severScale(by, entity);
		// small bodies lose limbs to a blast more often too
		chance *= Dismember.smallScale(entity);
		return Math.min(1.0F, chance);
	}

	/** One limb it still has, at random, comes off. True if one did. */
	private static boolean loseLimb(LivingEntity entity, @Nullable LivingEntity by, @Nullable Vec3 from, DamageSource source) {
		int mask = Dismember.missing(entity);
		// (a blast takes only a limb it had a clear line to)
		int exposed = exposure(entity, source);
		for (int limb : LIMBS) {
			if (!open(exposed, limb)) {
				mask |= limb;
			}
		}
		int left = 0;
		for (int limb : LIMBS) {
			if ((mask & limb) == 0) {
				left++;
			}
		}
		if (left == 0) {
			return false;
		}
		int pick = entity.getRandom().nextInt(left);
		for (int limb : LIMBS) {
			if ((mask & limb) == 0 && pick-- == 0) {
				return Dismember.blastOff(entity, limb, by, from, false);
			}
		}
		return false;
	}
}
