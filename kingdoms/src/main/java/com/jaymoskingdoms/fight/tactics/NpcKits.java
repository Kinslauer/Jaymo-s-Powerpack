package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Aging;
import com.jaymoskingdoms.BioBuilt;
import com.jaymoskingdoms.Casting;
import com.jaymoskingdoms.CourtWizards;
import com.jaymoskingdoms.Dialects;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.FrostPrison;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageHold;
import com.jaymoskingdoms.HeritageKits;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.RubberFolk;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.player.skills.TreeLocks;
import com.jaymoskingdoms.VillagerHeritage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01): "All npcs should use all the skills that they have available, for example you should see dawnborn
 * sunflaring especially guards against undead, and any powers other NPCs may have." Every villager and realm's folk is of
 * some blood ({@link VillagerHeritage}), and until now they had its gifts and flaws but never its ability. Now, in a fight,
 * they use it as a player would, with the player's own numbers and cooldowns (never awakened):
 * <ul>
 * <li><b>The kit's ability</b> ({@link HeritageKits.Move}, the heritage key's for a player): each move has its moment
 * ({@link #fits}): a heal when hurt, a ward or a rallying cry as the foe closes, a leap or a dash or a step at a foe
 * a way off, a breath or a snare at one in front, a veil or a phase to get clear when badly hurt. Cast by
 * {@link HeritageKits#castNpc}.</li>
 * <li><b>The blood's own holds</b> (Jaymo's Powers' left mouse holds for a player): a Dawnborn's <b>Sunflare</b> by day
 * when the undead come near (a guard, or anyone of that blood, whether or not it is fighting them yet) or its foe is
 * close; a Stormborn's <b>Thunderclap</b> on a foe under open sky a way off; a Frostborn's <b>ice prison</b> on its foe,
 * once a day as a player's; a Verdant's <b>stretch punch</b> at a foe just out of reach; an Emberborn's <b>Kindle</b>, a
 * gush of flame from the palm at a foe up close, which sets the ground about it alight too, so (Andy, 2026-12-01: "it
 * should definetly set blocks alight, so the npc should only ever use it away from home") it is used only away from any
 * settlement or bed; a fire it spreads past what it meant to light it turns and beats out, with a word in its own
 * temperament ("they should fight the flame, and comment about it based on temperament"), and what it lit it puts out
 * before it moves on.</li>
 * <li><b>Engulfing</b> (the Bio-built and the Rubber-folk): a monster that is down or weak enough close by is drawn in and
 * shrinks away over a few seconds, and mends them as it does a player; harm breaks it off. Never a person.</li>
 * </ul>
 * The sunflare and the thunderclap gather for a second first ({@link #WINDUP}), so they are seen coming. A child, the downed
 * and the bound use nothing.
 * <p>
 * A <b>Sylvan</b> on its way somewhere out in the wilds, or after a foe, with trees in the straight line there, takes the
 * <b>wood path</b> through them (Powers' {@code npcWoodPath}; "you should still be able to see them using it, maybe the
 * ranger npcs, that can randomly spawn sylvan": some of the Huntsman's rangers are, {@link ForestRangers#SYLVAN_RANGER}).
 * <p>
 * <b>Grown long, they wake their blood</b> (Andy, 2026-12-01: "sufficiently advanced npcs, (ones that live a certain amount
 * of days, so you can see them grow ) should gain awakening unlocks"): one grown {@link #AWAKEN_DAYS} days wakes it, with
 * a flare of light round them, and from then on everything they use is the awakened one, as a player's Blood Awakening:
 * the kit's move with its awakened gifts and half the wait, an arcing Thunderclap, a Sunflare that sears the dead, an ice
 * prison that chills those round it, and a Frostborn's beam ({@link #BEAM_TICKS}), and their kit's awakened gifts and eased
 * flaws ({@link HeritageKits#awake}).
 */
public final class NpcKits {
	/** How far off a foe may be for anything to be used on it (blocks). */
	static final double REACH = 24.0;
	/** Between any two of one villager's abilities (ticks), so a fight isn't all powers. */
	static final int GAP = 60;
	/** Hurt enough to heal (a share of their health), badly enough to get clear. */
	static final float HURT = 0.5F, BADLY = 0.35F;
	/** Sunflare and Thunderclap gather this long before they go off (ticks; the driver runs every second). */
	static final int WINDUP = 20;
	/** Sunflare's reach and cooldown (Powers' HeritageMoves: FLARE_RADIUS, FLARE_COOLDOWN), Thunderclap's (CLAP_RANGE, plain and in a storm). */
	static final double FLARE_RADIUS = 6.0, CLAP_MIN = 5.0, CLAP_RANGE = 32.0;
	static final int FLARE_COOLDOWN = 1200, CLAP_COOLDOWN = 1200, CLAP_STORM_COOLDOWN = 400;
	/** The stretch punch (Powers' RaceMoves: STRETCH_RANGE, STRETCH_COOLDOWN). */
	static final double STRETCH_MIN = 3.0, STRETCH_RANGE = 6.0;
	static final int STRETCH_COOLDOWN = 40;
	/** Kindle at a foe up close: its reach, how long the foe burns (seconds), the fire's harm, and how often. */
	static final double KINDLE_RANGE = 4.0;
	static final int KINDLE_BURN = 4, KINDLE_COOLDOWN = 160;
	static final float KINDLE_DAMAGE = 2.0F;
	/** Engulfing: how long it takes (ticks), and how often. */
	static final int ENGULF_TICKS = 60, ENGULF_COOLDOWN = 600;
	/** Kindle sets this many blocks about its foe alight; it's kept from any settlement this far off and any bed this near (blocks). */
	static final int KINDLE_FIRES = 2;
	static final double KINDLE_HOME = 96.0;
	static final int KINDLE_BED = 48;
	/** A stray fire: looked for this far round what they lit; beaten out from this near; given up on after this long (ticks). */
	static final double STRAY_REACH = 10.0, BEAT_REACH = 2.6;
	static final int STRAY_TICKS = 1200;
	/** Lines for each temperament on a stray fire (and for one with none). */
	static final int STRAY_LINES = 2;
	/** Grown this many days, a villager or folk wakes its blood (an elder at {@link CourtWizards#ELDER_DAYS}; old age from {@link OldAge#OLD_AGE_DAYS}). */
	static final int AWAKEN_DAYS = 12;
	/** On a villager or folk whose blood is woken. */
	static final String AWAKENED_TAG = "jaymoskingdoms_blood_woken";
	/** An awakened Frostborn's beam: how far, how long it's held on the foe (ticks), and how often. */
	static final double BEAM_RANGE = 24.0;
	static final int BEAM_TICKS = 30, BEAM_COOLDOWN = 160;
	/** The wood path (Powers' HeritageMoves: PATH_COOLDOWN): how often; how far on it goes at most; how near it's worth it; how many trees on the way. */
	static final int PATH_COOLDOWN = 800;
	static final double PATH_FAR = 16.0, PATH_NEAR = 5.0;
	static final int PATH_WOOD = 2;
	/** No wood path this near a settlement's seat (its houses are planks). */
	static final double PATH_TOWN = 64.0;

	/** The keys of the cooldowns kept for each villager beside their kit's move. */
	private static final String FLARE = "sunflare", CLAP = "thunderclap", FROST = "frostbind", STRETCH = "stretch", KINDLE = "kindle", ENGULF = "engulf",
		BEAM = "beam", PATH = "wood_path";
	/** A cast gathering: what, at whom, and when it goes off. */
	private record Gathering(String what, LivingEntity foe, long at) {
	}

	/** An engulfing under way: the monster, and when it began. */
	private record Engulfing(LivingEntity foe, long since, float health) {
	}

	private static final Map<UUID, Map<String, Long>> READY = new HashMap<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	private static final Map<UUID, Gathering> GATHERING = new HashMap<>();
	private static final Map<UUID, Engulfing> ENGULFING = new HashMap<>();

	/** The fires an Emberborn's Kindle lit: where, since when, and whether it has had its word on a stray one yet. */
	private static final class Kindled {
		final List<BlockPos> lit = new ArrayList<>();
		long since;
		boolean spoke;
	}

	private static final Map<UUID, Kindled> KINDLED = new HashMap<>();
	private static final DustParticleOptions SLIME_GREEN = new DustParticleOptions(0x6FBF3A, 0.9F);
	private static final DustParticleOptions BIO = new DustParticleOptions(0xE8A23C, 0.8F), PINK = new DustParticleOptions(0xF08CB8, 0.8F);

	private NpcKits() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> forget(entity.getUUID(), entity));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Engulfing e : ENGULFING.values()) {
				HeritageHold.shrink(e.foe(), 0.0);
			}
			READY.clear();
			NEXT.clear();
			GATHERING.clear();
			ENGULFING.clear();
			KINDLED.clear();
		});
	}

	private static void forget(UUID id, net.minecraft.world.entity.Entity entity) {
		READY.remove(id);
		NEXT.remove(id);
		GATHERING.remove(id);
		KINDLED.remove(id);
		Engulfing e = ENGULFING.remove(id);
		if (e != null) {
			HeritageHold.shrink(e.foe(), 0.0);
		}
	}

	// ---- whose side -----------------------------------------------------------------------------------------------------

	/** The foe {@code npc} is fighting now (the one it's set on, or who hurt it last a moment ago), or null. */
	static @Nullable LivingEntity foeOf(Mob npc) {
		LivingEntity foe = Comrades.target(npc);
		if (foe == null) {
			LivingEntity hurtBy = npc.getLastHurtByMob();
			if (hurtBy != null && npc.tickCount - npc.getLastHurtByMobTimestamp() <= 100) {
				foe = hurtBy;
			}
		}
		if (foe == null || foe == npc || !foe.isAlive() || foe.level() != npc.level() || Downed.isDowned(foe) || npc.distanceTo(foe) > REACH
			|| foe instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return null;
		}
		if (com.jaymoskingdoms.forms.FriendlyBouts.between(npc, foe)) {
			// (Andy, 2026-12-15: his sparring partner froze him with its frost beam and ice prison) a friendly bout is fought
			// with the weapon only: the blood's gifts and the kit's moves stay put
			return null;
		}
		return foe;
	}

	/**
	 * Whether {@code e} is on the other side of {@code npc}'s fight: the one it's set on, anything set on it, a realm's
	 * folk's foes ({@link MobCombat#foe}), or a monster not of its own side (a thrall, a risen skeleton). A player is a foe
	 * only when it's set on them, or they on it.
	 */
	public static boolean foe(Mob npc, LivingEntity e) {
		if (e == npc || !e.isAlive() || Downed.isDowned(e) || e.entityTags().contains(HeritageKits.CONSCRIPT_TAG)) {
			// (a skeleton someone called up fights monsters on their side, for its half minute)
			return false;
		}
		if (e == Comrades.target(npc) || e instanceof Mob m && Comrades.target(m) == npc) {
			return true;
		}
		if (npc instanceof Folk) {
			return MobCombat.foe(npc, e);
		}
		if (e instanceof Player) {
			return false;
		}
		return e instanceof Enemy && !Comrades.side(e).equals(Comrades.side(npc));
	}

	/** Whether {@code e} stands with {@code npc}: its own side, or players, villagers, townsfolk and golems not in the fight against it. */
	public static boolean ally(Mob npc, LivingEntity e) {
		if (e == npc || !e.isAlive() || foe(npc, e)) {
			return false;
		}
		if (Comrades.side(e).equals(Comrades.side(npc))) {
			return true;
		}
		return e instanceof Player || e instanceof AbstractVillager || e instanceof Folk folk && VillagerHeritage.humanFolk(folk.role()) || e instanceof IronGolem
			|| e instanceof OwnableEntity owned && owned.getOwner() instanceof Player;
	}

	// ---- every second ---------------------------------------------------------------------------------------------------

	/** Called every second for each villager and townsfolk of a blood ({@link VillagerHeritage}). */
	public static void tick(LivingEntity body, Heritage.Kind kind) {
		if (!(body instanceof Mob npc) || !(npc.level() instanceof ServerLevel level) || npc.isBaby() || npc.isNoAi() || !npc.isAlive()
			|| Downed.isDowned(npc) || npc.isPassenger()) {
			return;
		}
		long now = level.getGameTime();
		UUID id = npc.getUUID();
		ripen(level, npc, kind);
		if (engulfing(level, npc, kind, now)) {
			return;
		}
		Gathering gathering = GATHERING.remove(id);
		if (gathering != null) {
			release(level, npc, gathering, now);
			return;
		}
		if (NEXT.getOrDefault(id, 0L) > now) {
			return;
		}
		LivingEntity foe = foeOf(npc);
		// an Emberborn's fire got away from it: it turns to beat it out
		if (kind == Heritage.Kind.EMBERBORN && strayFire(level, npc, foe, now)) {
			return;
		}
		// a Sylvan takes the wood path through the trees in its way
		if (kind == Heritage.Kind.SYLVAN && ready(id, PATH, now) && woodPath(level, npc, foe)) {
			cool(id, PATH, now + wait(npc, PATH_COOLDOWN));
			return;
		}
		// a Dawnborn's light goes up against the undead coming, whether or not it's fighting them yet
		if (kind == Heritage.Kind.DAWNBORN && ready(id, FLARE, now) && level.isBrightOutside()) {
			LivingEntity dead = nearestUndead(level, npc);
			if (dead != null || foe != null && npc.distanceTo(foe) <= FLARE_RADIUS) {
				gather(level, npc, FLARE, dead != null ? dead : foe, now);
				return;
			}
		}
		if (foe == null) {
			return;
		}
		if (blood(level, npc, kind, foe, now) || kit(level, npc, foe, now)) {
			NEXT.put(id, now + GAP);
		}
	}

	private static boolean ready(UUID id, String what, long now) {
		return READY.getOrDefault(id, Map.of()).getOrDefault(what, 0L) <= now;
	}

	private static void cool(UUID id, String what, long until) {
		READY.computeIfAbsent(id, k -> new HashMap<>()).put(what, until);
	}

	/** The wait after a use: halved for one whose blood is woken, as a player's is ({@link TreeLocks#AWAKENED_WAIT}). */
	private static long wait(Mob npc, long ticks) {
		return awakened(npc) ? Math.round(ticks * TreeLocks.AWAKENED_WAIT) : ticks;
	}

	// ---- waking the blood -----------------------------------------------------------------------------------------------

	/** Whether {@code e}, a villager or folk, has woken its blood by long life. */
	public static boolean awakened(Entity e) {
		return e.entityTags().contains(AWAKENED_TAG);
	}

	/** Grown {@link #AWAKEN_DAYS} days, {@code npc}'s blood wakes: seen, a column of light and a ring round them, and heard. */
	private static void ripen(ServerLevel level, Mob npc, Heritage.Kind kind) {
		if (awakened(npc) || kind.brood || !(npc instanceof Aging a) || CourtWizards.grownDays(level, a) < AWAKEN_DAYS) {
			// (a goblin's or orc's brood blood never wakes, as a player's can't)
			return;
		}
		npc.addTag(AWAKENED_TAG);
		int colour = 0xFFE9A0;
		Casting.gesture(npc, Casting.Gesture.RAISE, colour);
		Fx.ring(level, npc.position().add(0.0, 0.1, 0.0), 2.5F, colour);
		level.sendParticles(Fx.LIGHT, npc.getX(), npc.getY(0.5), npc.getZ(), 40, 0.3, 1.2, 0.3, 0.05);
		level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.NEUTRAL, 0.8F, 1.3F);
		Speech.say(level, npc, Dialects.trShared(npc, "npc_kits.jaymoskingdoms.awakened." + level.getRandom().nextInt(STRAY_LINES)), Speech.GOLD, 16.0);
	}

	private static @Nullable LivingEntity nearestUndead(ServerLevel level, Mob npc) {
		LivingEntity best = null;
		double d = FLARE_RADIUS * FLARE_RADIUS;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(FLARE_RADIUS),
			e -> e.isAlive() && e.is(EntityTypeTags.UNDEAD) && e instanceof Enemy && foe(npc, e))) {
			if (e.distanceToSqr(npc) < d) {
				d = e.distanceToSqr(npc);
				best = e;
			}
		}
		return best;
	}

	/** Turned to face {@code foe} square, so a look-aimed move goes its way. */
	private static void face(Mob npc, LivingEntity foe) {
		npc.lookAt(foe, 360.0F, 360.0F);
		npc.setYHeadRot(npc.getYRot());
		npc.yBodyRot = npc.getYRot();
		npc.getLookControl().setLookAt(foe, 30.0F, 30.0F);
	}

	/** Turned away from {@code foe}, to get clear of it. */
	private static void faceAway(Mob npc, LivingEntity foe) {
		Vec3 away = npc.position().subtract(foe.position());
		float yaw = (float)(Math.atan2(away.z, away.x) * 180.0 / Math.PI) - 90.0F;
		npc.setYRot(yaw);
		npc.setXRot(0.0F);
		npc.setYHeadRot(yaw);
		npc.yBodyRot = yaw;
	}

	// ---- the blood's own holds ------------------------------------------------------------------------------------------

	private static boolean blood(ServerLevel level, Mob npc, Heritage.Kind kind, LivingEntity foe, long now) {
		UUID id = npc.getUUID();
		double d = npc.distanceTo(foe);
		boolean seen = npc.getSensing().hasLineOfSight(foe);
		switch (kind) {
			case STORMBORN -> {
				if (ready(id, CLAP, now) && d >= CLAP_MIN && d <= CLAP_RANGE && seen && level.canSeeSky(foe.blockPosition().above())) {
					gather(level, npc, CLAP, foe, now);
					return true;
				}
			}
			case FROSTBORN -> {
				if (ready(id, FROST, now) && seen && d <= 16.0 && !FrostPrison.jailed(foe)) {
					face(npc, foe);
					if (FrostPrison.castNpc(npc, foe, awakened(npc))) {
						npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						return true;
					}
					// the day's ice is spent: asked again in a while, not every second
					cool(id, FROST, now + 1200);
				}
				// woken, the beam from the hand, held on the foe a moment
				if (awakened(npc) && ready(id, BEAM, now) && seen && d <= BEAM_RANGE) {
					face(npc, foe);
					if (PowersCompat.npcBeam(npc, foe, false, BEAM_TICKS, true)) {
						npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						cool(id, BEAM, now + wait(npc, BEAM_COOLDOWN));
						return true;
					}
					cool(id, BEAM, now + 200);
				}
			}
			case VERDANT -> {
				if (ready(id, STRETCH, now) && seen && d >= STRETCH_MIN && d <= STRETCH_RANGE) {
					stretch(level, npc, foe);
					cool(id, STRETCH, now + wait(npc, STRETCH_COOLDOWN));
					// the stretch is a blow, not a power: it doesn't hold back the next one
					return false;
				}
			}
			case EMBERBORN -> {
				if (ready(id, KINDLE, now) && seen && d <= KINDLE_RANGE && !npc.isInWaterOrRain()) {
					if (!awayFromHome(level, npc)) {
						// (it lights what it touches: never where anyone lives)
						cool(id, KINDLE, now + 200);
						return false;
					}
					kindle(level, npc, foe, now);
					cool(id, KINDLE, now + wait(npc, KINDLE_COOLDOWN));
					return true;
				}
			}
			case BIOBUILT, RUBBERFOLK -> {
				if (ready(id, ENGULF, now)) {
					LivingEntity meal = meal(level, npc, kind);
					if (meal != null) {
						ENGULFING.put(id, new Engulfing(meal, now, npc.getHealth()));
						npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						cool(id, ENGULF, now + wait(npc, ENGULF_COOLDOWN));
						return true;
					}
				}
			}
			default -> {
			}
		}
		return false;
	}

	/** The gathering before a Sunflare or a Thunderclap: light, or sparks, round the hands, and a sound. */
	private static void gather(ServerLevel level, Mob npc, String what, LivingEntity foe, long now) {
		face(npc, foe);
		GATHERING.put(npc.getUUID(), new Gathering(what, foe, now + WINDUP));
		NEXT.put(npc.getUUID(), now + GAP);
		boolean flare = FLARE.equals(what);
		Casting.gesture(npc, flare ? Casting.Gesture.RAISE : Casting.Gesture.PUSH, flare ? 0xFFE9A0 : 0x9FD8FF);
		level.sendParticles(flare ? Fx.LIGHT : Fx.CRACKLE, npc.getX(), npc.getY(0.6), npc.getZ(), 14, 0.35, 0.4, 0.35, 0.02);
		level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), flare ? SoundEvents.BEACON_AMBIENT : SoundEvents.TRIDENT_THUNDER.value(),
			SoundSource.HOSTILE, flare ? 1.0F : 0.4F, flare ? 1.6F : 1.8F);
	}

	/** It goes off, if it still can. */
	private static void release(ServerLevel level, Mob npc, Gathering g, long now) {
		UUID id = npc.getUUID();
		if (FLARE.equals(g.what())) {
			if (PowersCompat.npcSunflare(npc, foeOf(npc), awakened(npc))) {
				cool(id, FLARE, now + wait(npc, FLARE_COOLDOWN));
			} else {
				// (no Powers, or the sun went down) not asked again every second
				cool(id, FLARE, now + 200);
			}
		} else if (g.foe().isAlive() && !Downed.isDowned(g.foe())) {
			face(npc, g.foe());
			if (PowersCompat.npcThunderclap(npc, g.foe(), awakened(npc))) {
				cool(id, CLAP, now + wait(npc, level.isThundering() ? CLAP_STORM_COOLDOWN : CLAP_COOLDOWN));
			} else {
				cool(id, CLAP, now + 200);
			}
		}
	}

	/** A Verdant's arm shoots out to a foe a few blocks off, and strikes it as a blow would. */
	private static void stretch(ServerLevel level, Mob npc, LivingEntity foe) {
		face(npc, foe);
		npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 from = npc.getEyePosition().add(0.0, -0.3, 0.0), to = foe.getBoundingBox().getCenter();
		for (int i = 0; i <= 10; i++) {
			Vec3 at = from.lerp(to, i / 10.0);
			level.sendParticles(SLIME_GREEN, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0.0);
		}
		level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.SLIME_JUMP_SMALL, SoundSource.HOSTILE, 0.8F, 1.6F);
		npc.doHurtTarget(level, foe);
	}

	/**
	 * An Emberborn's palm gushes flame at a foe up close: it catches and takes a little harm, and the ground about it is set
	 * alight ({@link #KINDLE_FIRES} blocks), remembered so that what spreads past them is put out ({@link #strayFire}).
	 */
	private static void kindle(ServerLevel level, Mob npc, LivingEntity foe, long now) {
		face(npc, foe);
		npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Vec3 from = npc.getEyePosition().add(0.0, -0.4, 0.0), to = foe.getBoundingBox().getCenter();
		for (int i = 1; i <= 12; i++) {
			double t = i / 12.0;
			Vec3 at = from.lerp(to, t);
			level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 2, 0.06 + t * 0.2, 0.06 + t * 0.2, 0.06 + t * 0.2, 0.01);
		}
		level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 0.8F, 1.2F);
		foe.igniteForSeconds(KINDLE_BURN);
		foe.hurtServer(level, level.damageSources().onFire(), KINDLE_DAMAGE);
		Kindled k = KINDLED.computeIfAbsent(npc.getUUID(), id -> new Kindled());
		k.since = now;
		BlockPos feet = foe.blockPosition();
		int lit = 0;
		for (int tries = 0; tries < 8 && lit < KINDLE_FIRES; tries++) {
			BlockPos at = tries == 0 ? feet : feet.offset(level.getRandom().nextInt(3) - 1, 0, level.getRandom().nextInt(3) - 1);
			if (level.getBlockState(at).isAir() && BaseFireBlock.canBePlacedAt(level, at, Direction.UP) && level.mayInteract(npc, at)) {
				level.setBlock(at, BaseFireBlock.getState(level, at), Block.UPDATE_ALL);
				k.lit.add(at.immutable());
				lit++;
			}
		}
	}

	/**
	 * Away from home: no settlement within {@link #KINDLE_HOME}, no bed within {@link #KINDLE_BED}. Not while any of the
	 * land in bed range is unloaded: the bed search would read that land's beds from disk on the server thread (this runs
	 * every second in a fight), and an unknown bed counts as home, so the fire waits and is asked again after the wait.
	 */
	private static boolean awayFromHome(ServerLevel level, Mob npc) {
		BlockPos at = npc.blockPosition();
		return Factions.around(level.getServer(), level, at, KINDLE_HOME) == null
			&& Loaded.poiReady(level, at, KINDLE_BED)
			&& level.getPoiManager().findAll(type -> type.is(PoiTypes.HOME), p -> true, at, KINDLE_BED, PoiManager.Occupancy.ANY).findAny().isEmpty();
	}

	/**
	 * An Emberborn's fires after a Kindle: one that spread past what it lit (a stray: grass, a tree) it goes to and beats
	 * out, the first time with a word in its own temperament; once the fight is done, what it lit itself goes out too.
	 * True while it's at it (nothing else is used meanwhile).
	 */
	private static boolean strayFire(ServerLevel level, Mob npc, @Nullable LivingEntity foe, long now) {
		Kindled k = KINDLED.get(npc.getUUID());
		if (k == null) {
			return false;
		}
		if (now - k.since > STRAY_TICKS) {
			KINDLED.remove(npc.getUUID());
			return false;
		}
		boolean fighting = foe != null && npc.distanceTo(foe) <= 6.0;
		BlockPos stray = null, own = null;
		double strayD = Double.MAX_VALUE, ownD = Double.MAX_VALUE;
		int r = (int)Math.ceil(STRAY_REACH);
		java.util.Set<BlockPos> seen = new java.util.HashSet<>();
		for (BlockPos centre : k.lit) {
			for (BlockPos p : BlockPos.betweenClosed(centre.offset(-r, -3, -r), centre.offset(r, 6, r))) {
				if (!Loaded.made(level, p) || !level.getBlockState(p).is(BlockTags.FIRE) || !seen.add(p.immutable())) {
					continue;
				}
				double d = p.distToCenterSqr(npc.position());
				if (k.lit.contains(p)) {
					if (d < ownD) {
						ownD = d;
						own = p.immutable();
					}
				} else if (d < strayD) {
					strayD = d;
					stray = p.immutable();
				}
			}
		}
		if (stray == null && own == null) {
			if (!fighting) {
				KINDLED.remove(npc.getUUID());
			}
			return false;
		}
		if (stray == null && fighting) {
			// its own fires burn on while the fight lasts
			return false;
		}
		if (stray != null && !k.spoke) {
			k.spoke = true;
			Temperaments.Temperament t = Temperaments.of(npc);
			String who = t == null ? "none" : t.key();
			Speech.say(level, npc, Dialects.trShared(npc, "npc_kits.jaymoskingdoms.stray_fire." + who + "." + level.getRandom().nextInt(STRAY_LINES)),
				t == Temperaments.Temperament.HOTHEADED || t == Temperaments.Temperament.SPITEFUL ? Speech.RED : Speech.YELLOW, 16.0);
		}
		BlockPos fire = stray != null ? stray : own;
		Vec3 at = Vec3.atCenterOf(fire);
		if (npc.position().distanceTo(at) > BEAT_REACH) {
			npc.getNavigation().moveTo(at.x, at.y, at.z, 1.0);
			return true;
		}
		npc.getNavigation().stop();
		npc.getLookControl().setLookAt(at.x, at.y, at.z);
		npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.setBlock(fire, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		level.playSound(null, fire, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.7F, 1.4F);
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 8, 0.3, 0.2, 0.3, 0.02);
		k.lit.remove(fire);
		if (k.lit.isEmpty()) {
			// (it still looks round where the last one was: a stray may be burning on)
			k.lit.add(fire);
		}
		return true;
	}

	// ---- the wood path --------------------------------------------------------------------------------------------------

	/**
	 * A Sylvan on its way (where it's walking to, or at its foe) with trees straight between: out in the wilds (no
	 * settlement within {@link #PATH_TOWN}), {@link #PATH_WOOD} or more logs or leaves at its body's height on the line
	 * there, and nothing else solid in it. It walks the line through them, up to {@link #PATH_FAR} on. True if it went.
	 */
	private static boolean woodPath(ServerLevel level, Mob npc, @Nullable LivingEntity foe) {
		if (PowersCompat.npcWalking(npc) || !npc.onGround() || npc.isInWater()) {
			return false;
		}
		Vec3 goal;
		if (foe != null) {
			goal = foe.position();
		} else {
			BlockPos target = npc.getNavigation().isInProgress() ? npc.getNavigation().getTargetPos() : null;
			if (target == null) {
				return false;
			}
			goal = Vec3.atBottomCenterOf(target);
		}
		Vec3 from = npc.position();
		Vec3 flat = new Vec3(goal.x - from.x, 0.0, goal.z - from.z);
		double far = flat.length();
		if (far < PATH_NEAR || Math.abs(goal.y - from.y) > 3.0) {
			return false;
		}
		Vec3 dir = flat.scale(1.0 / far);
		double reach = Math.min(far, PATH_FAR);
		Vec3 to = new Vec3(from.x + dir.x * reach, far <= PATH_FAR ? goal.y : from.y, from.z + dir.z * reach);
		if (Factions.around(level.getServer(), level, npc.blockPosition(), PATH_TOWN) != null) {
			return false;
		}
		int wood = 0;
		java.util.Set<BlockPos> looked = new java.util.HashSet<>();
		for (double t = 0.5; t <= reach; t += 0.5) {
			Vec3 on = from.add(dir.scale(t));
			for (int up = 0; up <= 1; up++) {
				BlockPos p = BlockPos.containing(on.x, Math.floor(from.y) + up + 0.1, on.z);
				if (!looked.add(p)) {
					continue;
				}
				BlockState state = level.getBlockState(p);
				if (state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)) {
					wood++;
				} else if (!state.getCollisionShape(level, p).isEmpty()) {
					// stone, earth, a wall: the wood path is no way through that
					return false;
				}
			}
		}
		if (wood < PATH_WOOD) {
			return false;
		}
		return PowersCompat.npcWoodPath(npc, to, foe != null ? 1.2 : 0.8);
	}

	/** A monster close by that a Bio-built may take in (down or crippled) or a Rubber-folk swallow (small, or down). */
	private static @Nullable LivingEntity meal(ServerLevel level, Mob npc, Heritage.Kind kind) {
		double reach = kind == Heritage.Kind.BIOBUILT ? BioBuilt.ABSORB_REACH : RubberFolk.ABSORB_REACH;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(reach),
			e -> e != npc && e.isAlive() && e instanceof Enemy && !(e instanceof Player) && !(e instanceof Villager) && !(e instanceof Folk)
				&& !(e instanceof OwnableEntity owned && owned.getOwner() != null) && e.distanceTo(npc) <= reach
				&& (kind == Heritage.Kind.BIOBUILT ? BioBuilt.helpless(e) : RubberFolk.weak(e)))) {
			return e;
		}
		return null;
	}

	/** One second of an engulfing: drawn in, shrinking; done, it's gone and they're mended. Harm breaks it off. True while it runs. */
	private static boolean engulfing(ServerLevel level, Mob npc, Heritage.Kind kind, long now) {
		Engulfing e = ENGULFING.get(npc.getUUID());
		if (e == null) {
			return false;
		}
		LivingEntity foe = e.foe();
		double reach = kind == Heritage.Kind.BIOBUILT ? BioBuilt.ABSORB_REACH : RubberFolk.ABSORB_REACH;
		if (!foe.isAlive() || foe.level() != level || npc.distanceTo(foe) > reach + 1.5 || npc.getHealth() < e.health()) {
			ENGULFING.remove(npc.getUUID());
			HeritageHold.shrink(foe, 0.0);
			return false;
		}
		DustParticleOptions fx = kind == Heritage.Kind.BIOBUILT ? BIO : PINK;
		double progress = Math.min(1.0, (now - e.since()) / (double)ENGULF_TICKS);
		face(npc, foe);
		foe.setDeltaMovement(npc.position().subtract(foe.position()).multiply(0.15, 0.0, 0.15));
		foe.needsSync = true;
		HeritageHold.shrink(foe, progress * HeritageHold.SHRINK);
		HeritageHold.pull(level, foe, npc, fx, progress);
		level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), kind == Heritage.Kind.BIOBUILT ? SoundEvents.SCULK_BLOCK_SPREAD : SoundEvents.SLIME_SQUISH_SMALL,
			SoundSource.HOSTILE, 0.6F, 0.5F + (float)progress * 0.8F);
		if (progress < 1.0) {
			return true;
		}
		ENGULFING.remove(npc.getUUID());
		float heal = kind == Heritage.Kind.BIOBUILT ? Math.min(BioBuilt.ABSORB_HEAL_MAX, foe.getMaxHealth() * BioBuilt.ABSORB_HEAL_SHARE)
			: Math.clamp(foe.getMaxHealth() * RubberFolk.ABSORB_HEAL_SHARE, RubberFolk.ABSORB_HEAL_MIN, RubberFolk.ABSORB_HEAL_MAX);
		level.sendParticles(fx, foe.getX(), foe.getY(0.5), foe.getZ(), 20, 0.3, 0.3, 0.3, 0.0);
		foe.discard();
		npc.heal(heal);
		return true;
	}

	// ---- the kit's ability ----------------------------------------------------------------------------------------------

	private static boolean kit(ServerLevel level, Mob npc, LivingEntity foe, long now) {
		HeritageKits.Kit kit = HeritageKits.kit(npc);
		if (kit == null || kit.move() == HeritageKits.Move.NONE || kit.move().existing()) {
			return false;
		}
		HeritageKits.Move move = kit.move();
		UUID id = npc.getUUID();
		if (!ready(id, move.key(), now) || !fits(level, npc, move, foe)) {
			return false;
		}
		if (escape(move)) {
			faceAway(npc, foe);
		} else {
			face(npc, foe);
		}
		if (!HeritageKits.castNpc(npc, level, move, foe, awakened(npc))) {
			// it found nothing to work on: asked again in a few seconds
			cool(id, move.key(), now + 100);
			return false;
		}
		cool(id, move.key(), now + wait(npc, move.cooldown * 20L));
		Casting.Gesture gesture = gesture(move);
		if (gesture != null) {
			Casting.gesture(npc, gesture, 0xE4DCFF);
		} else {
			npc.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		return true;
	}

	/** The moves cast to get clear of a foe (turned away from it first). */
	private static boolean escape(HeritageKits.Move move) {
		return switch (move) {
			case PHASE_SHIFT, WIND_BURST -> true;
			default -> false;
		};
	}

	/** The worked spells' gestures (the hands as a caster's); the rest is a body's own doing, and only swings. */
	private static Casting.@Nullable Gesture gesture(HeritageKits.Move move) {
		return switch (move) {
			case RUNE_OF_WARDING, ARCANE_REFLEX -> Casting.Gesture.WARD;
			case ARCANE_OVERFLOW, STROKE_OF_FORTUNE, FAERIE_BARGAIN -> Casting.Gesture.RAISE;
			case HALO_PULSE, VERDANT_BLOOM -> Casting.Gesture.GIVE;
			case CONSCRIPT_THE_DEAD, GRAVE_CHILL, ROOT_SNARE -> Casting.Gesture.GROUND;
			case SOUL_HARVEST, UNDYING_HUNGER -> Casting.Gesture.DRAW;
			case FOXFIRE, SIRENS_CHARM, WEB_SNARE -> Casting.Gesture.PUSH;
			default -> null;
		};
	}

	/** Whether now is the moment for {@code move}, against {@code foe}. */
	private static boolean fits(ServerLevel level, Mob npc, HeritageKits.Move move, LivingEntity foe) {
		double d = npc.distanceTo(foe);
		boolean seen = npc.getSensing().hasLineOfSight(foe);
		float health = npc.getHealth() / npc.getMaxHealth();
		boolean hurt = health <= HURT, badly = health <= BADLY;
		return switch (move) {
			// heals: once hurt
			case SECOND_WIND -> hurt;
			case SHED_SKIN -> badly || npc.isOnFire() || harmed(npc);
			case TIDAL_BREATH -> hurt || npc.isOnFire() || npc.getAirSupply() < npc.getMaxAirSupply() / 3;
			case VERDANT_BLOOM -> hurt || allyHurt(level, npc, HeritageKits.BLOOM_RANGE);
			case HALO_PULSE -> hurt || allyHurt(level, npc, HeritageKits.HALO_RANGE)
				|| foe.is(EntityTypeTags.UNDEAD) && d <= HeritageKits.HALO_SMITE_RANGE;
			// getting clear: badly hurt
			case SHADOWMELD, MOONLIT_VEIL, SPECTRAL_PHASE, FOXFIRE, PHASE_SHIFT -> badly;
			case WIND_BURST -> badly && d <= 4.0;
			case MIRROR_SHIFT -> badly && foe instanceof Mob && d <= HeritageKits.MIRROR_RANGE;
			case SIRENS_CHARM -> (badly || foes(level, npc, HeritageKits.CHARM_RANGE) >= 3) && d <= HeritageKits.CHARM_RANGE;
			// readying for the blows: the foe close
			case SHIELD_WALL, UNBREAKABLE_STAND, RUNE_OF_WARDING, ARCANE_REFLEX -> d <= 4.0;
			case FORGE_BLESSING, ARCANE_OVERFLOW, STROKE_OF_FORTUNE, BLOOD_FRENZY, UNDYING_HUNGER -> d <= 5.0;
			case FAERIE_BARGAIN -> d <= 5.0 && npc.getHealth() > HeritageKits.BARGAIN_FLOOR + HeritageKits.BARGAIN_COST;
			case WAR_CRY -> d <= HeritageKits.CRY_RANGE;
			case HOWL -> d <= HeritageKits.HOWL_RANGE;
			// closing in: the foe a way off
			case MOUNTAIN_LEAP, MESSENGERS_DASH, FERAL_SPRINT -> d >= 5.0 && d <= 14.0 && seen;
			case POUNCE -> d >= 3.0 && d <= 8.0 && seen;
			case ENDER_STEP -> d >= 5.0 && d <= HeritageKits.STEP_RANGE && seen;
			// at the foe
			case FIRE_BREATH, FROST_BREATH, STORM_BREATH, ACID_BREATH -> d <= HeritageKits.BREATH_RANGE - 1.0 && seen;
			case WEB_SNARE -> d <= HeritageKits.WEB_RANGE && seen;
			case TERRA_QUAKE -> d <= HeritageKits.QUAKE_RANGE;
			case ROOT_SNARE -> d <= HeritageKits.SNARE_RANGE;
			case GRAVE_CHILL -> d <= HeritageKits.CHILL_RANGE;
			case SOUL_HARVEST -> d <= HeritageKits.REAP_RANGE;
			case TREMORSENSE -> !seen || foe.isInvisible();
			// the risen fight monsters only (they never harm a player): called against a monster
			case CONSCRIPT_THE_DEAD -> foe instanceof Enemy && d <= HeritageKits.CONSCRIPT_REACH;
			default -> false;
		};
	}

	private static boolean harmed(LivingEntity npc) {
		for (MobEffectInstance e : npc.getActiveEffects()) {
			if (!e.getEffect().value().isBeneficial()) {
				return true;
			}
		}
		return false;
	}

	private static boolean allyHurt(ServerLevel level, Mob npc, double range) {
		List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(range),
			e -> e != npc && e.distanceToSqr(npc) <= range * range && e.getHealth() <= e.getMaxHealth() * HURT && ally(npc, e));
		return !near.isEmpty();
	}

	private static int foes(ServerLevel level, Mob npc, double range) {
		return level.getEntitiesOfClass(LivingEntity.class, npc.getBoundingBox().inflate(range),
			e -> e.distanceToSqr(npc) <= range * range && foe(npc, e)).size();
	}
}
