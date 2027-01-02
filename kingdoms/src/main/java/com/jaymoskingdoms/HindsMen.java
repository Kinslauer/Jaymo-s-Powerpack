package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.DrownedCrews;
import com.jaymoskingdoms.night.vampires.Accusations;
import com.jaymoskingdoms.seas.BosunAnchor;
import com.jaymoskingdoms.whaling.Whaling;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Hind's men (Lore.md, "The Hind's men"; Andy's pick o2, 2027-01-01, after the film): a crew drowned with a temple's bell
 * in their hold. On the dark of the moon, now and then, nine of them come up out of the sea by a coastal town that has a
 * bell: a captain with his lantern, a great bosun with the ship's anchor ({@link BosunAnchor}), a harpooner and six seamen.
 * They walk for the town's burying ground and stand there. They want nothing else: they strike only at what comes close or
 * strikes them, and the town's guards let them by while nobody does.
 * <ul>
 * <li><b>The bell.</b> Once they're at the burying ground, each stroke somebody rings on a bell near it lays one man down
 * ({@link #rung}), the captain last. Rung while they're still on the way, they stop and turn to it. All of them laid to rest
 * by it, the bosun's anchor lies where he did and the town thinks better of whoever was by.</li>
 * <li><b>Steel.</b> They can be killed like any drowned; the anchor may be left then too.</li>
 * <li><b>Dawn.</b> Those still standing go back under before the light comes.</li>
 * </ul>
 * Nothing of a crew is saved: its men carry {@link #CREW}, and any found in the world with no crew going are taken out of it.
 */
public final class HindsMen {
	// ---- tuning ----
	/** How often (ticks) the coast's towns are looked at, and the chance each dark of the moon that one has them. */
	static final int LOOK_EVERY = 300;
	static final float CHANCE = 0.35F;
	/** The time of day (ticks) they may come up between, and go back under at. */
	static final int START_FROM = 13500, START_TO = 18000, DAWN = 22600;
	/** A player must be this near the town's seat, and none this near where they come up (blocks). */
	static final double PLAYER_NEAR = 90.0, START_UNSEEN = 22.0;
	/** How far from the seat the sea is looked for, how deep it must be, and how far off the burying ground may be (blocks). */
	static final int SEA_MOST = 84, SEA_DEEP = 3, GROUND_MOST = 90;
	/** They stand this near the burying ground's middle; a bell is heard there from this far (blocks). */
	static final double ARRIVE = 5.0, AT_GROUND = 10.0, HEAR = 64.0;
	/** Strokes come no quicker than this (ticks); one with nobody there to lie down is lost after so long; how long they listen on the way. */
	static final int STROKE_GAP = 15, STROKE_LOST = 60, LISTEN = 50;
	/** They strike at what's this near (blocks); struck at, they fight for this long (ticks) at up to this far. */
	static final double CLOSE = 2.6, FIGHT_REACH = 18.0;
	static final int ANGRY = 400;
	/** Their walk (a share of a drowned's pace), and how far ahead each goes at a time (blocks). */
	static final double PACE = 0.72, WAYPOINT = 12.0;
	/** One that hasn't moved a block in this long (ticks) is helped along. */
	static final int STUCK = 160;
	/** How long one takes to go down into the ground (ticks), and how far. */
	static final int SINK = 40;
	static final double SINK_DEEP = 2.2;
	/** The bosun: his size, his hearts, and how often he throws (ticks), from how near to how far (blocks), and his wind-up. */
	static final double BOSUN_SIZE = 1.3, BOSUN_HEALTH = 56.0, THROW_LEAST = 4.0, THROW_MOST = 11.0;
	static final int THROW_EVERY = 130, WIND_UP = 22;
	static final float ANCHOR_DROP = 0.5F, HARPOON_DROP = 0.25F;
	/** What the town thinks of those who rang them down. */
	static final int THANKS = 12;
	/** How many there are. */
	public static final int MEN = 9;

	/** On one of them: the town they came to. Saved, so one left in the world after a restart is known and taken out. */
	static final AttachmentType<Integer> CREW = AttachmentRegistry.create(JaymosKingdoms.id("hinds_crew"), b -> b.persistent(Codec.INT));

	/** One crew ashore. */
	static final class Crew {
		final int realm;
		final BlockPos ground;
		/** The captain, the bosun, the harpooner, the seamen. */
		final List<UUID> men;
		final Set<UUID> gone = new HashSet<>();
		/** Those who have struck one of them, for as long as they're angry. */
		final Set<UUID> foes = new HashSet<>();
		final Map<UUID, Vec3> lastAt = new HashMap<>();
		final Map<UUID, Long> lastMoved = new HashMap<>();
		boolean arrived, told;
		/** (the game tests) Dawn never comes for them. */
		boolean noDawn;
		int strokes, laid;
		long lastStroke, lastRung, listenTill, angryTill, nextThrow, throwAt = -1L;
		@Nullable BlockPos bell;

		Crew(int realm, BlockPos ground, List<UUID> men) {
			this.realm = realm;
			this.ground = ground;
			this.men = men;
		}
	}

	/** One going down: when it began, and from what height. */
	private record Sinking(Mob man, long from, double y) {
	}

	private static final Map<Integer, Crew> CREWS = new HashMap<>();
	private static final Map<UUID, Crew> BY_MAN = new HashMap<>();
	private static final List<Sinking> SINKING = new ArrayList<>();
	/** The day each town was last asked about. */
	private static final Map<Integer, Long> ASKED = new HashMap<>();
	private static final List<Entity> ORPHANS = new ArrayList<>();

	private HindsMen() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.hasAttached(CREW) && !BY_MAN.containsKey(entity.getUUID())) {
				ORPHANS.add(entity);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			Crew c = CREWS.isEmpty() ? null : BY_MAN.get(entity.getUUID());
			if (c != null && source.getEntity() instanceof LivingEntity by && by.isAlive() && !BY_MAN.containsKey(by.getUUID())
				&& !(by instanceof ServerPlayer p && (p.isCreative() || p.isSpectator()))) {
				c.angryTill = entity.level().getGameTime() + ANGRY;
				c.foes.add(by.getUUID());
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Crew c = CREWS.isEmpty() ? null : BY_MAN.get(entity.getUUID());
			if (c != null) {
				c.gone.add(entity.getUUID());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(HindsMen::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CREWS.clear();
			BY_MAN.clear();
			SINKING.clear();
			ASKED.clear();
			ORPHANS.clear();
		});
	}

	// ---- who lets whom be ---------------------------------------------------------------------------------------------------

	/** Whether {@code e} is one of them, walking in peace. */
	static boolean quiet(Entity e) {
		Crew c = CREWS.isEmpty() ? null : BY_MAN.get(e.getUUID());
		return c != null && e.level().getGameTime() >= c.angryTill;
	}

	/** (each who-may-I-strike) Nobody starts on them while they're quiet; they start on nobody out of reach who hasn't struck them. */
	public static boolean spares(LivingEntity by, LivingEntity at) {
		if (CREWS.isEmpty()) {
			return false;
		}
		Crew c = BY_MAN.get(by.getUUID());
		return c == null ? by instanceof Mob && quiet(at)
			: BY_MAN.containsKey(at.getUUID()) || !c.foes.contains(at.getUUID()) && by.distanceToSqr(at) > CLOSE * CLOSE;
	}

	// ---- each tick ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!ORPHANS.isEmpty()) {
			for (Entity e : List.copyOf(ORPHANS)) {
				if (!e.isRemoved()) {
					e.discard();
				}
			}
			ORPHANS.clear();
		}
		ServerLevel level = Factions.level(server);
		if (server.getTickCount() % LOOK_EVERY == 0 && level.getDifficulty() != Difficulty.PEACEFUL) {
			look(level);
		}
		if (!SINKING.isEmpty()) {
			sink(level.getGameTime());
		}
		if (!CREWS.isEmpty() && server.getTickCount() % 2 == 0) {
			for (Crew c : List.copyOf(CREWS.values())) {
				step(level, c);
			}
		}
	}

	private static long timeOfDay(ServerLevel level) {
		return Math.floorMod(level.getOverworldClockTime(), 24000L);
	}

	// ---- coming up ----------------------------------------------------------------------------------------------------------

	private static void look(ServerLevel level) {
		long time = timeOfDay(level);
		if (time < START_FROM || time > START_TO
			|| level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, BlockPos.ZERO) != MoonPhase.NEW_MOON) {
			return;
		}
		long day = level.getOverworldClockTime() / 24000L;
		for (Faction f : Factions.all(level.getServer())) {
			BlockPos seat = f.seat();
			if (f.fallen() || f.is(FactionType.BARBARIAN) || seat == null || CREWS.containsKey(f.id()) || Long.valueOf(day).equals(ASKED.get(f.id()))
				|| !Loaded.made(level, seat) || level.getNearestPlayer(seat.getX(), seat.getY(), seat.getZ(), PLAYER_NEAR, false) == null) {
				continue;
			}
			ASKED.put(f.id(), day);
			BlockPos bell = WarAlert.findBell(level, seat);
			if (bell == null || level.getRandom().nextFloat() >= CHANCE) {
				continue;
			}
			BlockPos ground = ground(level, f, bell);
			BlockPos sea = sea(level, ground, SEA_MOST);
			if (sea != null) {
				form(level, f.id(), ground, sea);
				return;
			}
		}
	}

	/** The town's burying ground (its first grave), or where its bell hangs if it has none near. */
	private static BlockPos ground(ServerLevel level, Faction f, BlockPos bell) {
		BlockPos grave = Bearers.firstGrave(level, f.id());
		return grave != null && grave.distSqr(f.seat()) <= GROUND_MOST * GROUND_MOST && Loaded.made(level, grave) ? grave : bell;
	}

	/** The nearest open sea to {@code ground} deep enough to come up out of, with nobody by; null for none within {@code most}. */
	static @Nullable BlockPos sea(ServerLevel level, BlockPos ground, int most) {
		for (int r = 10; r <= most; r += 4) {
			int ways = Math.max(8, r / 2);
			for (int i = 0; i < ways; i++) {
				double a = Math.PI * 2.0 * i / ways;
				int x = ground.getX() + (int)Math.round(Math.cos(a) * r), z = ground.getZ() + (int)Math.round(Math.sin(a) * r);
				if (!Loaded.made(level, x, z)) {
					continue;
				}
				int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
				BlockPos at = new BlockPos(x, top - 1, z);
				if (top - floor < SEA_DEEP || !level.getFluidState(at).is(FluidTags.WATER)
					|| !(level.getBiome(at).is(BiomeTags.IS_OCEAN) || level.getBiome(at).is(BiomeTags.IS_BEACH))
					|| level.getNearestPlayer(x, top, z, START_UNSEEN, false) != null) {
					continue;
				}
				return new BlockPos(x, floor, z);
			}
		}
		return null;
	}

	/** The nine of them stand on the sea floor about {@code sea}, bound for {@code ground}. */
	static Crew form(ServerLevel level, int realm, BlockPos ground, BlockPos sea) {
		RandomSource random = level.getRandom();
		Vec3 toward = Vec3.atCenterOf(ground).subtract(Vec3.atCenterOf(sea)).multiply(1.0, 0.0, 1.0).normalize();
		Vec3 side = new Vec3(-toward.z, 0.0, toward.x);
		List<Drowned> made = new ArrayList<>();
		for (int i = 0; i < MEN; i++) {
			Drowned man = EntityTypes.DROWNED.create(level, EntitySpawnReason.EVENT);
			if (man == null) {
				continue;
			}
			// (the captain ahead, the rest two and two behind him)
			double back = i == 0 ? 0.0 : 1.8 * ((i + 1) / 2), across = i == 0 ? 0.0 : i % 2 == 0 ? 0.9 : -0.9;
			Vec3 at = Vec3.atBottomCenterOf(sea).subtract(toward.scale(back)).add(side.scale(across));
			int floor = Loaded.made(level, Mth.floor(at.x), Mth.floor(at.z)) ? level.getHeight(Heightmap.Types.OCEAN_FLOOR, Mth.floor(at.x), Mth.floor(at.z)) : sea.getY();
			man.snapTo(at.x, Math.abs(floor - sea.getY()) > 6 ? sea.getY() : floor, at.z, (float)(Mth.atan2(toward.z, toward.x) * Mth.RAD_TO_DEG) - 90.0F, 0.0F);
			man.setBaby(false);
			man.setPersistenceRequired();
			man.setCanPickUpLoot(false);
			man.setAttached(CREW, realm);
			// (nothing of a drowned's own wandering: back to the water, up the beach, round about)
			man.getGoalSelector().removeAllGoals(goal -> goal instanceof RandomStrollGoal || goal instanceof MoveToBlockGoal
				|| goal.getClass().getName().contains("Drowned$DrownedSwimUp") || goal.getClass().getName().contains("Drowned$DrownedGoTo"));
			outfit(man, i, random);
			made.add(man);
		}
		List<UUID> men = new ArrayList<>();
		made.forEach(man -> men.add(man.getUUID()));
		Crew c = new Crew(realm, ground.immutable(), List.copyOf(men));
		CREWS.put(realm, c);
		men.forEach(id -> BY_MAN.put(id, c));
		made.forEach(level::addFreshEntity);
		level.playSound(null, sea, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 3.0F, 0.5F);
		JaymosKingdoms.LOGGER.debug("The Hind's men come up at {} for {}", sea.toShortString(), ground.toShortString());
		return c;
	}

	private static void outfit(Drowned man, int i, RandomSource random) {
		switch (i) {
			case 0 -> {
				DrownedCrews.dress(man, DrownedCrews.Role.CAPTAIN, random.nextInt(8));
				give(man, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD), 0.05F);
				give(man, EquipmentSlot.OFFHAND, new ItemStack(Items.SOUL_LANTERN), 0.0F);
				health(man, 36.0);
			}
			case 1 -> {
				DrownedCrews.dress(man, DrownedCrews.Role.SEAMAN);
				give(man, EquipmentSlot.MAINHAND, new ItemStack(BosunAnchor.ITEM), ANCHOR_DROP);
				AttributeInstance size = man.getAttribute(Attributes.SCALE), firm = man.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
				if (size != null) {
					size.setBaseValue(BOSUN_SIZE);
				}
				if (firm != null) {
					firm.setBaseValue(0.7);
				}
				health(man, BOSUN_HEALTH);
			}
			case 2 -> {
				DrownedCrews.dress(man, DrownedCrews.Role.WHALER);
				give(man, EquipmentSlot.MAINHAND, new ItemStack(Whaling.HARPOON_ITEM), HARPOON_DROP);
			}
			default -> {
				DrownedCrews.dress(man, DrownedCrews.Role.SEAMAN);
				give(man, EquipmentSlot.MAINHAND, ItemStack.EMPTY, 0.0F);
			}
		}
	}

	private static void give(Mob man, EquipmentSlot slot, ItemStack stack, float drop) {
		man.setItemSlot(slot, stack);
		man.setDropChance(slot, drop);
	}

	private static void health(Mob man, double most) {
		AttributeInstance health = man.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(most);
			man.setHealth((float)most);
		}
	}

	// ---- ashore -------------------------------------------------------------------------------------------------------------

	private static List<Mob> up(ServerLevel level, Crew c) {
		List<Mob> up = new ArrayList<>();
		for (UUID id : c.men) {
			if (!c.gone.contains(id) && level.getEntity(id) instanceof Mob m && m.isAlive()) {
				up.add(m);
			}
		}
		return up;
	}

	private static void step(ServerLevel level, Crew c) {
		long now = level.getGameTime();
		long time = timeOfDay(level);
		boolean over = !c.noDawn && (time >= DAWN || time < START_FROM - 1000);
		if (c.gone.size() >= c.men.size()) {
			end(level, c);
			return;
		}
		List<Mob> up = up(level, c);
		if (up.isEmpty()) {
			// (nobody near them: they're found and taken out if the land's loaded again once the night's done)
			if (over) {
				end(level, c);
			}
			return;
		}
		if (over) {
			for (Mob m : up) {
				lay(level, c, m, now);
			}
			return;
		}
		boolean angry = now < c.angryTill;
		if (!angry) {
			c.foes.clear();
		}
		strokes(level, c, up, now);
		boolean listening = now < c.listenTill && c.bell != null;
		for (int i = 0; i < up.size(); i++) {
			Mob m = up.get(i);
			if (c.gone.contains(m.getUUID())) {
				continue;
			}
			LivingEntity foe = m.getTarget();
			if (foe != null && (!foe.isAlive() || Downed.isDowned(foe) || m.distanceToSqr(foe) > (angry ? FIGHT_REACH * FIGHT_REACH : CLOSE * CLOSE * 2.0))) {
				m.setTarget(null);
				foe = null;
			}
			if (foe == null && angry && (foe = nearestFoe(level, c, m)) != null) {
				m.setTarget(foe);
			}
			if (BosunAnchor.carries(m)) {
				foe = heave(level, c, m, foe, now) ? m : foe;
			}
			if (foe != null) {
				c.lastMoved.put(m.getUUID(), now);
				continue;
			}
			if (listening) {
				m.getNavigation().stop();
				m.getLookControl().setLookAt(Vec3.atCenterOf(c.bell));
				continue;
			}
			walk(level, c, m, c.men.indexOf(m.getUUID()), now);
		}
		if (!c.told && c.arrived) {
			tell(level, c, up.get(0));
		}
		if (level.getRandom().nextInt(240) == 0) {
			// (the bell they went down with)
			level.playSound(null, up.get(0).blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 1.2F, 0.5F);
		}
	}

	private static @Nullable LivingEntity nearestFoe(ServerLevel level, Crew c, Mob m) {
		LivingEntity best = null;
		double near = FIGHT_REACH * FIGHT_REACH;
		for (UUID id : c.foes) {
			if (level.getEntity(id) instanceof LivingEntity e && e.isAlive() && !Downed.isDowned(e) && m.distanceToSqr(e) < near) {
				best = e;
				near = m.distanceToSqr(e);
			}
		}
		return best;
	}

	/** {@code m} goes on toward its own place at the burying ground, out of the sea if it's still in it; there, it stands. */
	private static void walk(ServerLevel level, Crew c, Mob m, int place, long now) {
		double angle = place * 2.4, out = place == 0 ? 0.0 : 1.6 + place * 0.28;
		Vec3 spot = Vec3.atBottomCenterOf(c.ground).add(Math.cos(angle) * out, 0.0, Math.sin(angle) * out);
		Vec3 go = new Vec3(spot.x - m.getX(), 0.0, spot.z - m.getZ());
		double d = go.length();
		if (d < 1.6 || d < ARRIVE && m.getNavigation().isDone()) {
			c.arrived = true;
			c.lastMoved.put(m.getUUID(), now);
			m.getNavigation().stop();
			m.getLookControl().setLookAt(c.ground.getX() + 0.5, c.ground.getY(), c.ground.getZ() + 0.5);
			return;
		}
		Vec3 way = go.scale(1.0 / d);
		if (m.isInWater()) {
			// along the sea's floor and up its slope: a drowned left to itself swims in rings under the bank
			Vec3 v = m.getDeltaMovement();
			double y = m.horizontalCollision ? 0.24 : m.isUnderWater() ? 0.03 : v.y;
			m.setDeltaMovement(Mth.lerp(0.3, v.x, way.x * 0.13), y, Mth.lerp(0.3, v.z, way.z * 0.13));
			m.setYRot((float)(Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F);
			m.yBodyRot = m.getYRot();
		} else if (m.getNavigation().isDone() || now % 40 < 2) {
			Vec3 point = d <= WAYPOINT ? spot : m.position().add(way.scale(WAYPOINT));
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(point));
			m.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, PACE);
		}
		UUID id = m.getUUID();
		Vec3 last = c.lastAt.get(id);
		if (last == null || last.distanceToSqr(m.position()) > 1.0) {
			c.lastAt.put(id, m.position());
			c.lastMoved.put(id, now);
		} else if (now - c.lastMoved.getOrDefault(id, now) > STUCK) {
			c.lastMoved.put(id, now);
			help(level, m, way);
		}
	}

	/** One held up by a wall or a bank comes up out of the ground a little further on, if nobody's watching; else it tries a hop. */
	private static void help(ServerLevel level, Mob m, Vec3 way) {
		BlockPos on = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(m.position().add(way.scale(4.0))));
		ServerPlayer near = level.getNearestPlayer(m, 24.0) instanceof ServerPlayer p ? p : null;
		if (near == null || !near.hasLineOfSight(m)) {
			if (Loaded.made(level, on) && level.noCollision(m, m.getBoundingBox().move(Vec3.atBottomCenterOf(on).subtract(m.position())))) {
				m.teleportTo(on.getX() + 0.5, on.getY(), on.getZ() + 0.5);
			}
			return;
		}
		m.setDeltaMovement(way.x * 0.25, 0.45, way.z * 0.25);
	}

	/** The bosun's throw: true while he's winding up or has it out, and is at nothing else. */
	private static boolean heave(ServerLevel level, Crew c, Mob bosun, @Nullable LivingEntity foe, long now) {
		if (BosunAnchor.hasOut(bosun)) {
			bosun.getNavigation().stop();
			return true;
		}
		if (c.throwAt >= 0L) {
			bosun.getNavigation().stop();
			if (foe != null) {
				bosun.getLookControl().setLookAt(foe, 60.0F, 60.0F);
			}
			if (now < c.throwAt) {
				return true;
			}
			c.throwAt = -1L;
			c.nextThrow = now + THROW_EVERY;
			if (foe != null) {
				Vec3 to = foe.getBoundingBox().getCenter().subtract(bosun.getEyePosition());
				double flat = to.horizontalDistance();
				// (a little up, for the drop of it over the way there)
				float pitch = (float)(-Mth.atan2(to.y + flat * flat * 0.007, flat) * Mth.RAD_TO_DEG);
				bosun.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				BosunAnchor.cast(bosun, pitch, (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F);
			}
			return true;
		}
		if (foe == null || now < c.nextThrow || !bosun.hasLineOfSight(foe)) {
			return false;
		}
		double d = bosun.distanceTo(foe);
		if (d < THROW_LEAST || d > THROW_MOST) {
			return false;
		}
		c.throwAt = now + WIND_UP;
		level.playSound(null, bosun.blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 1.6F, 0.5F);
		level.playSound(null, bosun.blockPosition(), SoundEvents.DROWNED_AMBIENT, SoundSource.HOSTILE, 1.4F, 0.6F);
		return true;
	}

	// ---- the bell -----------------------------------------------------------------------------------------------------------

	/** (each stroke somebody rings on a bell) Heard at the burying ground near, it's one man's; heard on the way, they stop and turn to it. */
	public static void rung(ServerLevel level, BlockPos bell) {
		if (CREWS.isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		double hear = level.getBlockState(bell).is(RingersBell.BELL) ? RingersBell.CARRY : HEAR;
		for (Crew c : CREWS.values()) {
			if (c.ground.distSqr(bell) > hear * hear || level != Factions.level(level.getServer())) {
				continue;
			}
			c.bell = bell.immutable();
			c.lastRung = now;
			// (whatever they were at, it stops them)
			c.angryTill = 0L;
			c.foes.clear();
			for (Mob m : up(level, c)) {
				m.setTarget(null);
				m.setLastHurtByMob(null);
			}
			if (c.arrived) {
				c.strokes = Math.min(c.strokes + 1, MEN);
			} else {
				c.listenTill = now + LISTEN;
			}
		}
	}

	private static void strokes(ServerLevel level, Crew c, List<Mob> up, long now) {
		if (c.strokes <= 0 || now - c.lastStroke < STROKE_GAP) {
			return;
		}
		Mob next = null;
		int turn = -1;
		for (Mob m : up) {
			if (Math.hypot(m.getX() - c.ground.getX() - 0.5, m.getZ() - c.ground.getZ() - 0.5) > AT_GROUND) {
				continue;
			}
			// (the seamen first, then the harpooner, the bosun, and the captain when there's nobody else)
			int place = c.men.indexOf(m.getUUID());
			if (place > turn && !(place == 0 && up.size() > 1)) {
				next = m;
				turn = place;
			}
		}
		if (next == null) {
			if (now - c.lastRung > STROKE_LOST) {
				c.strokes = 0;
			}
			return;
		}
		c.strokes--;
		c.lastStroke = now;
		c.laid++;
		if (BosunAnchor.carries(next)) {
			ItemEntity anchor = new ItemEntity(level, next.getX(), next.getY() + 0.4, next.getZ(), new ItemStack(BosunAnchor.ITEM));
			anchor.setUnlimitedLifetime();
			level.addFreshEntity(anchor);
		}
		level.playSound(null, next.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.NEUTRAL, 0.8F, 0.8F);
		lay(level, c, next, now);
		if (c.gone.size() >= c.men.size() && c.laid > 0) {
			rested(level, c);
		}
	}

	/**
	 * Called by Powers (by name): {@code man} was given his life back, or taken, by a stroke inside the Maelstrom's water, and is gone from the
	 * world. If he was one of theirs, that stroke was his.
	 */
	public static void taken(ServerLevel level, Entity man) {
		Crew c = BY_MAN.get(man.getUUID());
		if (c == null || !c.gone.add(man.getUUID())) {
			return;
		}
		c.strokes = Math.max(0, c.strokes - 1);
		c.laid++;
		if (c.gone.size() >= c.men.size()) {
			rested(level, c);
		}
	}

	/** {@code man} lies down for good: he goes into the ground where he stands. */
	private static void lay(ServerLevel level, Crew c, Mob man, long now) {
		c.gone.add(man.getUUID());
		man.setTarget(null);
		man.getNavigation().stop();
		man.setNoAi(true);
		man.setNoGravity(true);
		man.setPermanentlyInvulnerable(true);
		man.noPhysics = true;
		man.setSilent(true);
		man.setDeltaMovement(Vec3.ZERO);
		SINKING.add(new Sinking(man, now, man.getY()));
		level.playSound(null, man.blockPosition(), SoundEvents.DROWNED_AMBIENT, SoundSource.NEUTRAL, 0.7F, 0.55F);
	}

	private static void sink(long now) {
		for (Iterator<Sinking> i = SINKING.iterator(); i.hasNext();) {
			Sinking s = i.next();
			long t = now - s.from;
			if (s.man.isRemoved() || t >= SINK) {
				s.man.discard();
				i.remove();
				continue;
			}
			double share = t / (double)SINK;
			s.man.setPos(s.man.getX(), s.y - share * share * SINK_DEEP * s.man.getScale(), s.man.getZ());
			if (t % 4 == 0 && s.man.level() instanceof ServerLevel level) {
				level.sendParticles(ParticleTypes.FALLING_WATER, s.man.getX(), s.y + 1.0, s.man.getZ(), 6, 0.3, 0.5, 0.3, 0.0);
				level.sendParticles(ParticleTypes.SPLASH, s.man.getX(), s.y + 0.1, s.man.getZ(), 5, 0.3, 0.05, 0.3, 0.0);
			}
		}
	}

	// ---- what the town says ---------------------------------------------------------------------------------------------------

	/** Somebody of the town awake near {@code at}: a priest before anyone. */
	private static @Nullable Villager witness(ServerLevel level, Vec3 at) {
		return level.getEntitiesOfClass(Villager.class, new AABB(at, at).inflate(40.0, 16.0, 40.0), v -> v.isAlive() && !v.isBaby() && !v.isSleeping()
			&& !Downed.isDowned(v) && !v.hasAttached(Captives.CAPTIVE)).stream()
			.min(Comparator.<Villager>comparingInt(v -> Accusations.priest(v) ? 0 : 1).thenComparingDouble(v -> v.distanceToSqr(at))).orElse(null);
	}

	/** The first time they stand at the burying ground, somebody says what they think it is they want. */
	private static void tell(ServerLevel level, Crew c, Mob by) {
		c.told = true;
		Villager v = witness(level, by.position());
		if (v != null) {
			Speech.say(level, v, Component.translatable("speech.jaymoskingdoms.hinds_men." + (Accusations.priest(v) ? "priest" : "seen") + "." + level.getRandom().nextInt(2)),
				Speech.WHITE, 40.0);
		}
		RoadWord.word(level, "hinds_men", "", "", "", "", c.ground, 0);
	}

	/** The last of them lay down to the bell. */
	private static void rested(ServerLevel level, Crew c) {
		Faction town = null;
		for (Faction f : Factions.all(level.getServer())) {
			town = f.id() == c.realm ? f : town;
		}
		Vec3 at = Vec3.atCenterOf(c.ground);
		if (town != null) {
			for (ServerPlayer p : level.players()) {
				if (!p.isSpectator() && p.position().distanceToSqr(at) <= HEAR * HEAR) {
					Reputation.change(p, town, THANKS);
				}
			}
		}
		Villager v = witness(level, at);
		if (v != null) {
			Speech.say(level, v, Component.translatable("speech.jaymoskingdoms.hinds_men.rested" + (c.laid >= MEN ? "" : ".some")), Speech.WHITE, 40.0);
		}
		RoadWord.word(level, "hinds_rested", "", "", "", "", c.ground, 0);
	}

	private static void end(ServerLevel level, Crew c) {
		CREWS.remove(c.realm);
		for (UUID id : c.men) {
			BY_MAN.remove(id);
		}
	}

	/** (the game tests) The crew {@code man} is of, or null. */
	static @Nullable Crew crew(Entity man) {
		return BY_MAN.get(man.getUUID());
	}

	/** (the game tests) Ends {@code c} and takes its men out of the world. */
	static void clear(ServerLevel level, Crew c) {
		for (UUID id : c.men) {
			if (level.getEntity(id) instanceof Entity e) {
				e.discard();
			}
		}
		end(level, c);
	}
}
