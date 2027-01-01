package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Going out of town for the day's pleasure. Andy (2026-12-08): "villagers may ... go for a walk during the day outside the
 * city limits, or for a hunt etc." His picks (r6 to r9, on the suggestions):
 * <ul>
 * <li><b>A walk out</b> (r6): by day, alone or with a friend, past the town's edge (by the roads, {@link DayPlans#roads}) to a
 * meadow, a riverbank or a view; they linger (pick a flower, sit a while, skip stones on the water) and are home before dusk.
 * Not with monsters about, nor while the realm is at war.</li>
 * <li><b>A hunt</b> (r7): those who like it (the bold, the hotheaded, butchers and leatherworkers) go out with a friend, not
 * only when the storehouse is short ({@link Hunters#pastime}); the kill comes home to the storehouse.</li>
 * <li><b>Other outings</b> (r8): a fishing trip (a real line, {@link Anglers}, the catch to the storehouse), gathering berries,
 * herbs or firewood (an armful home), a picnic with a friend or family, a courting couple's walk.</li>
 * <li><b>How often</b> (r9): each grown townsperson about once every two or three days ({@link #EVERY_DAYS}).</li>
 * </ul>
 * Asked what they're doing, a person with an outing ahead today says so ({@link #line}). While out they're nobody else's:
 * {@link Routines#idle} counts them busy.
 */
public final class Outings {
	enum Kind {
		WALK, HUNT, FISH, GATHER, PICNIC, COURT;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	private enum Stage { GO, STAY, BACK }

	/** Looked at this often (ticks); round a seat this far (blocks). */
	static final int EVERY = 20;
	static final double WATCHED = 96.0;
	/** (r9) Days between one person's outings: at least, and by chance up to one more. */
	static final int EVERY_DAYS = 2, EVERY_DAYS_MORE = 2;
	/** By day: setting out in the morning from {@link #MORNING_FROM} or the afternoon from {@link #AFTERNOON_FROM}, never after {@link #LAST_OUT}; home by {@link #HOME_BY}. */
	static final long MORNING_FROM = 1000L, MORNING_TO = 3500L, AFTERNOON_FROM = 7000L, LAST_OUT = 9500L, HOME_BY = 11400L;
	/** The chance each look that someone whose day it is sets out. */
	static final float START_CHANCE = 0.03F;
	/** How far out past the seat they go (blocks: at least, and by chance up to this much more). */
	static final int OUT_MIN = 36, OUT_MORE = 24;
	/** A leg of the way (blocks): a long walk is taken a stretch at a time. */
	static final double LEG = 14.0, THERE = 3.0, WITH = 3.5;
	/** How long they stay out there (ticks: at least, and by chance up to this much more); the longest the way there may take. */
	static final int STAY_MIN = 500, STAY_MORE = 600, WAY_TICKS = 2400;
	/** Monsters this near send them home, and keep them from setting out. */
	static final double DANGER = 24.0;
	/** Their pace; a courting couple's stroll. */
	static final float PACE = 0.5F, STROLL = 0.42F;
	/** Lines each outing has (lang {@code outing.jaymoskingdoms.<kind>.N}, {@code plan.jaymoskingdoms.later.outing_<kind>.N}). */
	static final int LINES = 3;

	private static final class Party {
		final Kind kind;
		final int faction;
		final Villager lead;
		@Nullable Villager with;
		BlockPos spot;
		@Nullable BlockPos thing;
		Stage stage = Stage.GO;
		long since, stayUntil;
		@Nullable Item carry;
		int took;

		Party(Kind kind, int faction, Villager lead, BlockPos spot, long since) {
			this.kind = kind;
			this.faction = faction;
			this.lead = lead;
			this.spot = spot;
			this.since = since;
		}
	}

	private static final List<Party> PARTIES = new ArrayList<>();
	private static final Map<Villager, Party> BY_WHO = new IdentityHashMap<>();
	/** Each person's next outing day, and what it will be. */
	private static final Map<UUID, Long> NEXT_DAY = new HashMap<>();
	private static final Map<UUID, Kind> TODAY = new HashMap<>();

	private Outings() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Outings::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PARTIES.clear();
			BY_WHO.clear();
			NEXT_DAY.clear();
			TODAY.clear();
		});
	}

	/** {@code v} is out on an outing just now. */
	public static boolean busy(Villager v) {
		return BY_WHO.containsKey(v);
	}

	/** {@link NpcTasks}: the outing {@code v} is on ({@link Kind#key}), or null. */
	static @Nullable String doing(Villager v) {
		Party p = BY_WHO.get(v);
		return p == null ? null : p.kind.key();
	}

	/** (r11) What {@code v} would say of an outing still ahead of them today, or null. */
	static @Nullable Component line(ServerLevel level, Villager v) {
		Kind k = TODAY.get(v.getUUID());
		if (k == null || busy(v) || NEXT_DAY.getOrDefault(v.getUUID(), Long.MAX_VALUE) != day(level) || Royals.timeOfDay(level) >= LAST_OUT) {
			return null;
		}
		return Component.translatable("plan.jaymoskingdoms.later.outing_" + k.key() + "." + level.getRandom().nextInt(2));
	}

	private static long day(ServerLevel level) {
		return level.getOverworldClockTime() / 24000L;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Party p : new ArrayList<>(PARTIES)) {
			if (!step(level, p, now)) {
				// ((b2) stopped on the way out or while out, not on the way home: the outing is theirs again later today)
				boolean cut = !ok(p.lead) && p.stage != Stage.BACK && p.kind != Kind.HUNT && p.lead.isAlive();
				end(level, p);
				if (cut) {
					NEXT_DAY.put(p.lead.getUUID(), day(level));
					TODAY.put(p.lead.getUUID(), p.kind);
				}
			}
		}
		long t = Royals.timeOfDay(level);
		boolean window = t >= MORNING_FROM && t < MORNING_TO || t >= AFTERNOON_FROM && t < LAST_OUT;
		if (!window) {
			return;
		}
		long day = day(level);
		RandomSource random = level.getRandom();
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !f.type().isRealm() || !level.isPositionEntityTicking(f.seat()) || Economy.atWar(server, f)) {
				continue;
			}
			List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(WATCHED), Villager::isAlive);
			for (Villager v : folk) {
				if (v.isBaby() || busy(v) || Rulers.is(v) || Visitors.is(v)) {
					continue;
				}
				long next = NEXT_DAY.computeIfAbsent(v.getUUID(), id -> day + random.nextInt(EVERY_DAYS + EVERY_DAYS_MORE));
				if (next > day) {
					continue;
				}
				if (next < day) {
					// (a day that came and went with no outing: the next comes round soon)
					NEXT_DAY.put(v.getUUID(), day + random.nextInt(2));
					TODAY.remove(v.getUUID());
					continue;
				}
				Kind kind = TODAY.computeIfAbsent(v.getUUID(), id -> pick(v, random));
				if (random.nextFloat() >= START_CHANCE || !Routines.free(v, t) || Routines.busy(v) || Meals.eating(v) || danger(level, v.blockPosition())) {
					continue;
				}
				if (start(level, f, v, folk, kind, now, random)) {
					NEXT_DAY.put(v.getUUID(), day + EVERY_DAYS + random.nextInt(EVERY_DAYS_MORE));
					TODAY.remove(v.getUUID());
				}
			}
		}
	}

	/** The outing that's theirs today, leaning on who they are. */
	private static Kind pick(Villager v, RandomSource random) {
		List<Kind> kinds = new ArrayList<>(List.of(Kind.WALK, Kind.WALK, Kind.GATHER, Kind.PICNIC, Kind.FISH));
		String job = net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		if (job.equals("butcher") || job.equals("leatherworker") || Temperaments.is(v, Temperaments.Temperament.BRAVE)
			|| Temperaments.is(v, Temperaments.Temperament.HOTHEADED)) {
			kinds.addAll(List.of(Kind.HUNT, Kind.HUNT, Kind.HUNT));
		}
		if (job.equals("fisherman") || Anglers.fisherman(v)) {
			kinds.addAll(List.of(Kind.FISH, Kind.FISH));
		}
		if (job.equals("farmer") || job.equals("cleric")) {
			kinds.add(Kind.GATHER);
		}
		if (partner(v) != null) {
			kinds.addAll(List.of(Kind.COURT, Kind.PICNIC));
		}
		return kinds.get(random.nextInt(kinds.size()));
	}

	/** Sets out, with company if it suits: true if they went. */
	private static boolean start(ServerLevel level, Faction f, Villager v, List<Villager> folk, Kind kind, long now, RandomSource random) {
		Villager with = null;
		if (kind == Kind.COURT) {
			with = partnerIn(v, folk);
			if (with == null) {
				kind = Kind.WALK;
			}
		} else if (kind == Kind.PICNIC || kind == Kind.HUNT || random.nextInt(2) == 0) {
			with = DayPlans.friend(v, folk);
			if (with == null && kind == Kind.PICNIC) {
				with = partnerIn(v, folk);
			}
		}
		if (with != null && (busy(with) || !Routines.free(with, Royals.timeOfDay(level)) || Routines.busy(with) || Meals.eating(with)
			|| with.distanceToSqr(v) > WATCHED * WATCHED)) {
			with = null;
		}
		if (kind == Kind.HUNT) {
			// (the hunt itself is Hunters'; a friend goes along)
			if (!Hunters.pastime(level, f, v)) {
				kind = Kind.WALK;
			} else {
				if (with != null) {
					Party tag = new Party(Kind.HUNT, f.id(), with, v.blockPosition(), now);
					tag.with = v;
					PARTIES.add(tag);
					BY_WHO.put(with, tag);
					say(level, with, Kind.HUNT, random);
				}
				return true;
			}
		}
		BlockPos spot = null;
		BlockPos thing = null;
		for (int tries = 0; tries < 12 && spot == null; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = OUT_MIN + random.nextInt(OUT_MORE);
			BlockPos column = f.seat().offset((int) (Math.cos(angle) * r), 0, (int) (Math.sin(angle) * r));
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getFluidState(ground.below()).isEmpty() || danger(level, ground)) {
				continue;
			}
			thing = switch (kind) {
				case FISH -> near(level, ground, 7, (st, p) -> level.getFluidState(p).is(FluidTags.WATER) && level.getBlockState(p.above()).isAir());
				case GATHER -> near(level, ground, 7, (st, p) -> st.is(Blocks.SWEET_BERRY_BUSH) || st.is(BlockTags.LOGS) || st.is(BlockTags.SMALL_FLOWERS)
					|| st.is(Blocks.FERN) || st.is(Blocks.BROWN_MUSHROOM) || st.is(Blocks.RED_MUSHROOM));
				default -> near(level, ground, 6, (st, p) -> st.is(BlockTags.SMALL_FLOWERS) || level.getFluidState(p).is(FluidTags.WATER));
			};
			if ((kind == Kind.FISH || kind == Kind.GATHER) && thing == null) {
				continue;
			}
			spot = ground;
		}
		if (spot == null) {
			return false;
		}
		Party p = new Party(kind, f.id(), v, spot, now);
		p.thing = thing;
		p.with = with;
		PARTIES.add(p);
		BY_WHO.put(v, p);
		if (with != null) {
			BY_WHO.put(with, p);
		}
		say(level, v, kind, random);
		toward(v, spot, kind == Kind.COURT ? STROLL : PACE);
		return true;
	}

	/** One look at a party out; false once it's over. */
	private static boolean step(ServerLevel level, Party p, long now) {
		Villager v = p.lead;
		if (!ok(v) || p.with != null && !ok(p.with)) {
			return false;
		}
		RandomSource random = level.getRandom();
		long t = Royals.timeOfDay(level);
		if (p.kind == Kind.HUNT) {
			// (a friend along on someone's hunt: at their side while it lasts)
			Villager hunter = p.with;
			if (hunter == null || !Hunters.busy(hunter) || now - p.since > WAY_TICKS * 3) {
				return false;
			}
			if (v.distanceToSqr(hunter) > WITH * WITH * 2 && v.getNavigation().isDone()) {
				toward(v, hunter.blockPosition(), PACE + 0.1F);
			}
			return true;
		}
		if (p.stage != Stage.BACK && (t >= HOME_BY || danger(level, v.blockPosition()))) {
			// (dusk coming on, or something about: home)
			back(level, p);
		}
		switch (p.stage) {
			case GO -> {
				// ((g1) there, or as near as a path gets and in sight of it: Courses)
				if (Courses.there(v, p.spot, null, THERE)) {
					p.stage = Stage.STAY;
					p.stayUntil = now + STAY_MIN + random.nextInt(STAY_MORE);
					v.getNavigation().stop();
				} else if (now - p.since > Math.max(WAY_TICKS, Courses.travel(v, p.spot))) {
					back(level, p);
				} else if (Courses.noWay(v, p.spot, null, THERE)) {
					// ((g2) no way out to it: a word on it, and somewhere else nearby will do)
					Courses.gaveUp(level, v, "place");
					BlockPos here = Courses.aim(level, v, v.blockPosition().offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4), 3);
					p.spot = here;
					p.thing = null;
				} else if (v.getNavigation().isDone() || Courses.straying(v, p.spot)) {
					// ((g4) kept on course)
					toward(v, p.spot, p.kind == Kind.COURT ? STROLL : PACE);
				}
				follow(p);
			}
			case STAY -> {
				if (now >= p.stayUntil) {
					back(level, p);
					return true;
				}
				stay(level, p, now, random);
			}
			case BACK -> {
				BlockPos home = home(level, v);
				if (Courses.there(v, home, null, THERE + 1.0) || now - p.since > WAY_TICKS * 3) {
					return false;
				}
				if (v.getNavigation().isDone() || Courses.straying(v, home)) {
					toward(v, home, PACE);
				}
				follow(p);
			}
		}
		return true;
	}

	/** Out there: what the outing is for. */
	private static void stay(ServerLevel level, Party p, long now, RandomSource random) {
		Villager v = p.lead;
		if (p.with != null && p.with.distanceToSqr(v) > WITH * WITH && p.with.getNavigation().isDone()) {
			toward(p.with, v.blockPosition(), PACE);
		}
		if (p.with != null && random.nextInt(6) == 0) {
			// (company: a word, a laugh)
			Villager talker = random.nextBoolean() ? v : p.with;
			Villager other = talker == v ? p.with : v;
			talker.getLookControl().setLookAt(other, 30.0F, 30.0F);
			Chats.emote(level, talker, random.nextInt(3) == 0 ? Chats.Emote.LAUGH : Chats.Emote.GESTURE);
		}
		switch (p.kind) {
			case WALK -> {
				if (p.thing != null && level.getFluidState(p.thing).is(FluidTags.WATER)) {
					// (skipping stones)
					if (random.nextInt(4) == 0) {
						v.getLookControl().setLookAt(Vec3.atCenterOf(p.thing));
						v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						for (int i = 0; i < 3; i++) {
							level.sendParticles(ParticleTypes.SPLASH, p.thing.getX() + 0.5 + i * 0.8 * (random.nextFloat() - 0.5), p.thing.getY() + 1.0,
								p.thing.getZ() + 0.5 + i * 0.8, 3, 0.1, 0.0, 0.1, 0.0);
						}
						level.playSound(null, p.thing, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 0.3F, 1.6F);
					}
				} else if (p.thing != null && p.carry == null && Courses.there(v, p.thing, p.thing, 2.5)) {
					// (a flower picked to take home)
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.thing.getX() + 0.5, p.thing.getY() + 0.6, p.thing.getZ() + 0.5, 3, 0.2, 0.2, 0.2, 0.0);
					hold(v, p, Items.POPPY);
				} else if (p.thing != null && p.carry == null && v.getNavigation().isDone()) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, p.thing, PACE, 1);
				} else {
					sit(v, random);
				}
			}
			case PICNIC -> {
				sit(v, random);
				if (p.with != null) {
					sit(p.with, random);
				}
				if (random.nextInt(4) == 0) {
					Villager eater = p.with != null && random.nextBoolean() ? p.with : v;
					eater.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, Items.BREAD), eater.getX(), eater.getEyeY() - 0.2,
						eater.getZ(), 4, 0.1, 0.1, 0.1, 0.05);
					level.playSound(null, eater.getX(), eater.getY(), eater.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
					if (p.took++ == 0) {
						TownHunger.ate(eater);
					}
				}
			}
			case COURT -> {
				if (p.with != null) {
					v.getLookControl().setLookAt(p.with, 30.0F, 30.0F);
					p.with.getLookControl().setLookAt(v, 30.0F, 30.0F);
					if (random.nextInt(5) == 0) {
						level.sendParticles(ParticleTypes.HEART, (v.getX() + p.with.getX()) / 2.0, v.getEyeY() + 0.4, (v.getZ() + p.with.getZ()) / 2.0,
							1, 0.2, 0.1, 0.2, 0.0);
					}
					if (random.nextInt(6) == 0 && v.getNavigation().isDone()) {
						// (strolling on together, a little way at a time)
						BlockPos on = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
							p.spot.offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4));
						BehaviorUtils.setWalkAndLookTargetMemories(v, on, STROLL, 1);
					}
				}
			}
			case FISH -> {
				if (p.thing != null && !Anglers.angling(v) && random.nextInt(3) == 0) {
					Faction f = Factions.get(level.getServer(), p.faction);
					Anglers.cast(level, v, Vec3.atCenterOf(p.thing).add(0.0, 0.4, 0.0), caught -> {
						if (f != null && !caught.isEmpty()) {
							Storage.put(level, f, caught);
						}
					});
				}
			}
			case GATHER -> {
				if (p.thing == null) {
					return;
				}
				if (!Courses.there(v, p.thing, p.thing, 2.5)) {
					if (Courses.noWay(v, p.thing, p.thing, 2.5)) {
						// ((g2) can't get at it: a word on it, and they sit a while instead)
						Courses.gaveUp(level, v, "place");
						p.thing = null;
					} else if (v.getNavigation().isDone()) {
						BehaviorUtils.setWalkAndLookTargetMemories(v, p.thing, PACE, 1);
					}
					return;
				}
				v.getNavigation().stop();
				v.getLookControl().setLookAt(Vec3.atCenterOf(p.thing));
				if (random.nextInt(2) == 0) {
					BlockState st = level.getBlockState(p.thing);
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), p.thing.getX() + 0.5, p.thing.getY() + 0.6, p.thing.getZ() + 0.5,
						4, 0.25, 0.2, 0.25, 0.05);
					level.playSound(null, p.thing, st.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.4F, 1.0F);
					p.took++;
					hold(v, p, st.is(BlockTags.LOGS) ? Items.STICK : st.is(Blocks.SWEET_BERRY_BUSH) ? Items.SWEET_BERRIES
						: st.is(Blocks.BROWN_MUSHROOM) || st.is(Blocks.RED_MUSHROOM) ? st.getBlock().asItem() : Items.FERN);
				}
			}
			case HUNT -> {
			}
		}
	}

	/** Home: the way back, and an armful into the storehouse. */
	private static void back(ServerLevel level, Party p) {
		p.stage = Stage.BACK;
		p.since = level.getGameTime();
		standUp(p.lead);
		if (p.with != null) {
			standUp(p.with);
		}
		toward(p.lead, home(level, p.lead), PACE);
	}

	private static void end(ServerLevel level, Party p) {
		PARTIES.remove(p);
		BY_WHO.remove(p.lead);
		if (p.with != null && BY_WHO.get(p.with) == p) {
			BY_WHO.remove(p.with);
		}
		standUp(p.lead);
		if (p.with != null) {
			standUp(p.with);
			// (a day out together warms them to each other)
			if (p.kind != Kind.HUNT) {
				Neighbours.shift(p.lead, p.with, 1);
			}
		}
		if (p.carry != null) {
			Faction f = Factions.get(level.getServer(), p.faction);
			if (f != null && p.kind == Kind.GATHER && p.took > 0) {
				Storage.put(level, f, p.carry, Math.min(6, 1 + p.took / 3));
			}
			ItemStack held = p.lead.getMainHandItem();
			if (WorkScenes.isMarked(held)) {
				p.lead.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			}
		}
		if (p.kind == Kind.FISH && Anglers.angling(p.lead)) {
			Anglers.reelIn(p.lead);
		}
		McaCompat.cheer(p.lead, 1);
	}

	/** Still fit to be out: alive, awake, unafraid, not set on or downed, nobody keeping them. */
	private static boolean ok(Villager v) {
		return v.isAlive() && !v.isSleeping() && !v.isPassenger() && !Downed.isDowned(v) && Comrades.target(v) == null && !Frights.afraid(v.getUUID())
			&& !Frights.scared(v.getUUID()) && !McaCompat.panicking(v) && !Approaches.talking(v) && !McaCompat.busy(v) && v.hurtTime == 0;
	}

	/** Monsters near {@code at}. */
	private static boolean danger(ServerLevel level, BlockPos at) {
		return !level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(DANGER), e -> e.isAlive() && e instanceof Enemy).isEmpty();
	}

	/** Their home, or their town's seat. */
	private static BlockPos home(ServerLevel level, Villager v) {
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home != null && home.dimension() == level.dimension()) {
			return home.pos();
		}
		Party p = BY_WHO.get(v);
		Faction f = p == null ? null : Factions.get(level.getServer(), p.faction);
		return f != null ? f.seat() : v.blockPosition();
	}

	/** A walk toward {@code to}, a stretch at a time if it's far. */
	private static void toward(Villager v, BlockPos to, float pace) {
		Vec3 from = v.position();
		Vec3 way = Vec3.atBottomCenterOf(to).subtract(from);
		BlockPos leg = to;
		if (way.horizontalDistance() > LEG) {
			Vec3 step = from.add(way.normalize().scale(LEG));
			leg = v.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(step));
		}
		BehaviorUtils.setWalkAndLookTargetMemories(v, leg, pace, 1);
	}

	/** The one along keeps at the leader's side. */
	private static void follow(Party p) {
		Villager w = p.with;
		if (w != null && w.distanceToSqr(p.lead) > WITH * WITH && w.getNavigation().isDone()) {
			toward(w, p.lead.blockPosition(), PACE + 0.08F);
		}
	}

	/** Sitting down in the grass a while (or getting up). */
	private static void sit(Villager v, RandomSource random) {
		v.getNavigation().stop();
		if (v.getPose() == Pose.STANDING && random.nextInt(4) == 0) {
			v.setPose(Pose.CROUCHING);
		}
	}

	private static void standUp(Villager v) {
		if (v.getPose() == Pose.CROUCHING) {
			v.setPose(Pose.STANDING);
		}
	}

	private static void hold(Villager v, Party p, Item item) {
		if (p.carry == null && v.getMainHandItem().isEmpty()) {
			v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(item));
		}
		p.carry = item;
	}

	private static void say(ServerLevel level, Villager v, Kind kind, RandomSource random) {
		Speech.say(level, v, Component.translatable("outing.jaymoskingdoms." + kind.key() + "." + random.nextInt(LINES)), Speech.WHITE, Routines.SPEECH_RANGE);
	}

	/** Their partner (married, engaged or promised), by MCA's family tree, if any. */
	private static @Nullable UUID partner(Villager v) {
		for (String[] f : McaCompat.family(v)) {
			if (f.length > 2 && f[2].startsWith("spouse")) {
				try {
					return UUID.fromString(f[0]);
				} catch (IllegalArgumentException e) {
					return null;
				}
			}
		}
		return null;
	}

	private static @Nullable Villager partnerIn(Villager v, List<Villager> folk) {
		for (Villager o : folk) {
			if (o != v && !o.isBaby() && McaCompat.kin(v, o) == McaCompat.PARTNER) {
				return o;
			}
		}
		return null;
	}

	private interface Fits {
		boolean test(BlockState state, BlockPos pos);
	}

	/** The nearest block round {@code at} (this far, a little up and down) that fits, or null. */
	private static @Nullable BlockPos near(ServerLevel level, BlockPos at, int reach, Fits fits) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-reach, -2, -reach), at.offset(reach, 2, reach))) {
			if (!Loaded.made(level, p)) {
				continue;
			}
			BlockState st = level.getBlockState(p);
			if (fits.test(st, p)) {
				double d = p.distSqr(at);
				if (d < bestD) {
					bestD = d;
					best = p.immutable();
				}
			}
		}
		return best;
	}
}
