package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Life at court (Andy's note on pick A4: "npc kings should hold their own courts with jesters as well in the wealthier
 * ones", and his answers q41 and q42, 2026-12-03). While a realm's court sits (its ruler at the throne by day, where the
 * {@link Pleas} come; or its sovereign holding court, {@link Courts}), a few of its grown villagers come and stand by as
 * courtiers along the hall ({@link #COURTIERS}, more in a richer realm), murmuring among themselves, and go back to their
 * day when it rises. Anyone can stand in the crowd and watch.
 * <p>
 * A rich realm ({@link Wealth.Tier#WEALTHY}) keeps a <b>jester</b>: one of its own idle villagers takes the office
 * ({@link Professions#JESTER}) and the fool's belled hood and motley from the tailor's set, in two bright colours. At court
 * they caper in the aisle: they juggle, tumble, and mock whoever is asking, the ruler, and anyone watching (in bubbles);
 * now and then they let a watcher in on a rumour ({@link RumourChains}). A ruler of bad temper (a tyrant or a paranoid
 * one) may lose patience at being mocked and throw them out: they put off the motley and go, and the court keeps no fool
 * for {@link #BANNED_DAYS} days. A realm that grows poor lets its jester go.
 * <p>
 * Once court has risen, a realm with a great hall ({@link Modules#greatHall}, built only by a wealthy kingdom) feasts there of
 * an evening: courtiers come and sit at the high table and along the walls (its marked {@code courtier} places,
 * {@link Spots}), and the fool plays on the runner down the middle (its {@code jester} place), jesting at whoever watches.
 */
final class CourtLife {
	/** How often court is gone over (ticks); how often a jester is looked for (ticks). */
	static final int STEP = 20, EVERY = 200;
	/** Courtiers at a poor, prosperous and wealthy court. */
	static final int[] COURTIERS = {2, 3, 4};
	/** Courtiers come from this near the throne; each stands by this long before another may take their place (ticks). */
	static final double GATHER = 48.0;
	static final long STAY = 3000L;
	/** A ruler holds court this near the throne. */
	static final double AT_THRONE = 3.0;
	/** A jester's turns come this far apart (ticks, least and most); a watcher is this near. */
	static final int TURN_LEAST = 240, TURN_MOST = 480;
	static final double WATCHER = 14.0;
	/** One in this many jests at a watcher is a rumour instead; one in this many at a bad-tempered ruler gets the fool thrown out. */
	static final int RUMOUR_ODDS = 5, OUT_ODDS = 5;
	static final long BANNED_DAYS = 10L;
	/** Lines each (lang {@code court.jaymoskingdoms.courtier.N}, {@code court.jaymoskingdoms.jester.<kind>.N}). */
	static final int LINES = 4;
	/** The motley's two colours, in pairs. */
	static final int[][] MOTLEY = {{0xC8312B, 0xE8C341}, {0x2E5FB8, 0xE8C341}, {0x2F8F3A, 0xC8312B}, {0x7A3FA0, 0xE8C341}, {0xC8312B, 0x1E1E1E},
		{0x2E5FB8, 0xC8312B}};

	/** The realm whose jester a villager is. */
	static final AttachmentType<Integer> JESTER_OF = AttachmentRegistry.create(JaymosKingdoms.id("jester_of"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());
	/** Realm id → the day its court may keep a fool again. On the overworld. */
	static final AttachmentType<Map<String, Long>> BANNED = AttachmentRegistry.create(JaymosKingdoms.id("jester_banned"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private record Courtier(int realm, BlockPos spot, long until) {
	}

	private static final Map<UUID, Courtier> STANDING = new HashMap<>();
	private static final Map<Integer, Long> TURN = new HashMap<>();

	private CourtLife() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CourtLife::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STANDING.clear();
			TURN.clear();
		});
	}

	/** {@code v} is a court's jester. */
	static boolean isJester(LivingEntity v) {
		return v.hasAttached(JESTER_OF);
	}

	/** {@code v} stands at court as a courtier just now. */
	static boolean courtier(LivingEntity v) {
		return STANDING.containsKey(v.getUUID());
	}

	/** Who sits {@code f}'s court just now: its sovereign holding court, or its ruler at the throne by day; null when it isn't sitting. */
	static @Nullable LivingEntity sitting(ServerLevel level, Faction f, Castle.Keep keep) {
		ServerPlayer sovereign = Courts.holding(level.getServer(), f);
		if (sovereign != null) {
			return sovereign;
		}
		if (!Royals.daytime(level) || f.leader().isEmpty() || Crowns.sovereign(level.getServer(), f) != null) {
			return null;
		}
		return level.getEntity(f.leader().get()) instanceof PathfinderMob ruler && ruler.isAlive() && ruler.getTarget() == null
			&& ruler.distanceToSqr(Vec3.atBottomCenterOf(keep.throne())) <= AT_THRONE * AT_THRONE ? ruler : null;
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % STEP != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Faction f : Factions.all(server)) {
			if (!f.type().isRealm() || f.fallen()) {
				continue;
			}
			Castle.Keep keep = Factions.keep(server, f.id());
			if (keep == null || !Loaded.made(level, keep.throne())) {
				continue;
			}
			Villager jester = jesterOf(level, f);
			if (t % EVERY == 0) {
				jester = staff(level, f, keep, jester);
			}
			LivingEntity ruler = sitting(level, f, keep);
			if (ruler != null) {
				BlockPos stand = keep.throne();
				courtiers(level, f, stand, spots(level, keep), ruler, now);
				if (jester != null) {
					caper(level, f, stand, aisle(level, stand), ruler, jester, now);
				}
				continue;
			}
			// (court has risen: of an evening, a great hall's court feasts there, its fool at play: Modules#greatHall)
			Feast feast = feast(level, f);
			if (feast == null) {
				dismiss(level, f.id());
				continue;
			}
			courtiers(level, f, feast.centre(), feast.courtiers(), null, now);
			if (jester != null && feast.fool() != null) {
				caper(level, f, feast.centre(), feast.fool(), null, jester, now);
			}
		}
	}

	// ---- the feast ------------------------------------------------------------------------------------------------------

	/** A great hall's places at a feast: its middle, the court's stools and places along the walls, the fool's floor. */
	private record Feast(BlockPos centre, List<BlockPos> courtiers, @Nullable BlockPos fool) {
	}

	/** {@code f}'s great hall, if it has one finished and it's evening (before the night); else null. */
	private static @Nullable Feast feast(ServerLevel level, Faction f) {
		long t = Royals.timeOfDay(level);
		if (t < Routines.EVENING || t >= Routines.NIGHT) {
			return null;
		}
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (!b.entry().equals(Modules.GREAT_HALL) || b.ruined() != 0L || !Loaded.made(level, b.min(), b.max())) {
				continue;
			}
			List<Spots.Placed> marked = Spots.marked(level, f, b);
			if (marked == null) {
				// (not read yet: next time)
				return null;
			}
			List<BlockPos> places = new ArrayList<>();
			BlockPos fool = null;
			for (Spots.Placed p : marked) {
				if (p.role().equals("courtier")) {
					places.add(p.pos());
				} else if (p.role().equals("jester") && fool == null) {
					fool = p.pos();
				}
			}
			if (!places.isEmpty()) {
				return new Feast(BlockPos.containing(Vec3.atCenterOf(b.min()).add(Vec3.atCenterOf(b.max())).scale(0.5)), places, fool);
			}
		}
		return null;
	}

	// ---- courtiers ------------------------------------------------------------------------------------------------------

	/** The hall's places to stand: down both sides of the aisle, before the throne. */
	private static List<BlockPos> spots(ServerLevel level, Castle.Keep keep) {
		BlockPos stand = keep.throne();
		Direction in = Courts.into(level, stand), side = in.getClockWise();
		List<BlockPos> out = new ArrayList<>();
		for (int ahead : new int[] {2, 4}) {
			for (int s : new int[] {2, -2}) {
				BlockPos p = stand.relative(in, ahead).relative(side, s);
				BlockPos closer = stand.relative(in, ahead).relative(side, s > 0 ? 1 : -1);
				if (standable(level, p)) {
					out.add(p);
				} else if (standable(level, closer)) {
					out.add(closer);
				}
			}
		}
		return out;
	}

	static boolean standable(ServerLevel level, BlockPos p) {
		return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
			&& level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP);
	}

	/**
	 * Courtiers to {@code spots} round {@code centre}: at court, standing by and watching the ruler and whoever asks; at a
	 * feast ({@code ruler} null), sat at their places, watching the fool.
	 */
	private static void courtiers(ServerLevel level, Faction f, BlockPos centre, List<BlockPos> spots, @Nullable LivingEntity ruler, long now) {
		int want = Math.min(spots.size(), COURTIERS[Wealth.of(level.getServer(), f).ordinal()]);
		List<BlockPos> taken = new ArrayList<>();
		for (Iterator<Map.Entry<UUID, Courtier>> it = STANDING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Courtier> e = it.next();
			Courtier c = e.getValue();
			if (c.realm() != f.id()) {
				continue;
			}
			if (!(level.getEntity(e.getKey()) instanceof Villager v) || !v.isAlive() || now > c.until || v.getTarget() != null || Pleas.pleading(v)
				|| McaCompat.busy(v) || !spots.contains(c.spot())) {
				// (gone, or done, or called away; or the court has moved, from the throne to the feast or back)
				if (level.getEntity(e.getKey()) instanceof Villager v) {
					leave(v);
				}
				it.remove();
				continue;
			}
			taken.add(c.spot());
			if (v.distanceToSqr(Vec3.atBottomCenterOf(c.spot())) > 1.5) {
				if (now % (STEP * 2L) == 0) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, c.spot(), Routines.WALK, 0);
				}
				continue;
			}
			v.getNavigation().stop();
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			if (ruler == null) {
				// (at the feast: sat, watching the fool if they're about, else the hall)
				Villager fool = jesterOf(level, f);
				Vec3 at = fool != null && fool.distanceToSqr(v) < WATCHER * WATCHER ? fool.position() : Vec3.atBottomCenterOf(centre);
				if (!GroundSeats.sitDown(v, at)) {
					v.getLookControl().setLookAt(at.x, at.y + 1.0, at.z);
				}
			} else {
				LivingEntity asking = asking(level, f, ruler);
				v.getLookControl().setLookAt(asking != null && v.getRandom().nextBoolean() ? asking : ruler, 30.0F, 30.0F);
			}
			if (v.getRandom().nextInt(60) == 0) {
				Chats.say(level, v, Component.translatable("court.jaymoskingdoms.courtier." + v.getRandom().nextInt(LINES)), Chats.colour(v.getRandom()),
					Chats.Emote.GESTURE);
			}
		}
		if (taken.size() >= want) {
			return;
		}
		for (BlockPos spot : spots) {
			if (taken.size() >= want) {
				return;
			}
			if (taken.contains(spot)) {
				continue;
			}
			Villager v = pick(level, f, centre);
			if (v == null) {
				return;
			}
			STANDING.put(v.getUUID(), new Courtier(f.id(), spot, now + STAY));
			TownWear.court(level, f, v);
			taken.add(spot);
			BehaviorUtils.setWalkAndLookTargetMemories(v, spot, Routines.WALK, 0);
		}
	}

	/** One of the realm's grown villagers near the hall ({@code centre}) with nothing to do: off to court, or the feast. */
	private static @Nullable Villager pick(ServerLevel level, Faction f, BlockPos centre) {
		Vec3 throne = Vec3.atBottomCenterOf(centre);
		List<Villager> free = new ArrayList<>();
		for (Villager v : Villages.people(level, f)) {
			if (!v.isBaby() && v.distanceToSqr(throne) <= GATHER * GATHER && Routines.idle(v) && !Routines.busy(v) && !McaCompat.busy(v)
				&& !Pleas.pleading(v) && !Rulers.is(v) && !McaCompat.isGuard(v) && !isJester(v) && !STANDING.containsKey(v.getUUID())
				&& McaCompat.following(v) == null && v.getTarget() == null && !(f.leader().isPresent() && f.leader().get().equals(v.getUUID()))) {
				free.add(v);
			}
		}
		return free.isEmpty() ? null : free.get(level.getRandom().nextInt(free.size()));
	}

	/** Court has risen: its courtiers go back to their day. */
	private static void dismiss(ServerLevel level, int realm) {
		for (Iterator<Map.Entry<UUID, Courtier>> it = STANDING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Courtier> e = it.next();
			if (e.getValue().realm() == realm) {
				if (level.getEntity(e.getKey()) instanceof Villager v) {
					leave(v);
				}
				it.remove();
			}
		}
	}

	/** A courtier goes back to their day: up from their place (at a feast), no more walking to it. */
	private static void leave(Villager v) {
		TownWear.unmask(v);
		GroundSeats.standUp(v);
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
	}

	/** Whoever stands before the throne asking: the sovereign's petitioner, or one pleading to the ruler. */
	private static @Nullable LivingEntity asking(ServerLevel level, Faction f, @Nullable LivingEntity ruler) {
		LivingEntity heard = Courts.petitioner(level, f.id());
		return heard != null || ruler == null ? heard : Pleas.asking(level, ruler);
	}

	// ---- the jester -----------------------------------------------------------------------------------------------------

	/** {@code f}'s jester, if one is about. */
	static @Nullable Villager jesterOf(ServerLevel level, Faction f) {
		for (Villager v : Villages.people(level, f)) {
			if (v.isAlive() && Integer.valueOf(f.id()).equals(v.getAttached(JESTER_OF))) {
				return v;
			}
		}
		return null;
	}

	/** A rich realm without a fool takes one on; one grown poor lets its fool go. Returns its jester now. */
	private static @Nullable Villager staff(ServerLevel level, Faction f, Castle.Keep keep, @Nullable Villager jester) {
		boolean rich = Wealth.of(level.getServer(), f) == Wealth.Tier.WEALTHY;
		if (jester != null) {
			if (!rich) {
				letGo(level, jester);
				return null;
			}
			return jester;
		}
		long today = Quests.day(level);
		if (!rich || level.getAttachedOrElse(BANNED, Map.of()).getOrDefault(Integer.toString(f.id()), -1L) > today) {
			return null;
		}
		Vec3 throne = Vec3.atBottomCenterOf(keep.throne());
		for (Villager v : Villages.people(level, f)) {
			if (!v.isBaby() && v.distanceToSqr(throne) <= 96.0 * 96.0 && v.getVillagerData().profession().is(VillagerProfession.NONE)
				&& !(v instanceof Worker w && w.role() >= 0) && !Rulers.is(v) && !McaCompat.isGuard(v) && !McaCompat.playerFamily(v)
				&& McaCompat.following(v) == null && !v.hasAttached(Emigrants.MOVE) && !(f.leader().isPresent() && f.leader().get().equals(v.getUUID()))) {
				take(level, f, v);
				return v;
			}
		}
		return null;
	}

	/** {@code v} takes the office: the jester's profession, the belled hood and the motley. */
	private static void take(ServerLevel level, Faction f, Villager v) {
		v.setVillagerData(v.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.wrapAsHolder(Professions.JESTER)));
		// (a little experience, so the game doesn't take the work off them for want of a job site)
		v.setVillagerXp(Math.max(1, v.getVillagerXp()));
		v.setPersistenceRequired();
		v.setAttached(JESTER_OF, f.id());
		int[] colours = MOTLEY[v.getRandom().nextInt(MOTLEY.length)];
		Harness.dress(v, HeraldryWear.twoColoured(HeraldryArmour.stack("jesters_hood"), colours[0], colours[1]),
			HeraldryWear.twoColoured(HeraldryArmour.stack("jesters_motley"), colours[1], colours[0]));
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + 2.1, v.getZ(), 5, 0.3, 0.2, 0.3, 0.0);
	}

	/** {@code v} leaves the office: no more profession, hood or motley. */
	private static void letGo(ServerLevel level, Villager v) {
		v.removeAttached(JESTER_OF);
		if (v.getVillagerData().profession().value() == Professions.JESTER) {
			v.setVillagerData(v.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NONE)));
		}
		for (String piece : new String[] {"jesters_hood", "jesters_motley"}) {
			ItemStack kind = HeraldryArmour.stack(piece);
			Harness.Slot slot = Harness.slotOf(kind);
			if (slot != null && !kind.isEmpty() && Harness.get(v, slot).is(kind.getItem())) {
				Harness.set(v, slot, ItemStack.EMPTY);
			}
		}
		level.sendParticles(ParticleTypes.POOF, v.getX(), v.getY() + 1.0, v.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
	}

	/** The fool's place at court: in the aisle, three before the throne at {@code stand}. */
	private static BlockPos aisle(ServerLevel level, BlockPos stand) {
		Direction in = Courts.into(level, stand);
		BlockPos spot = stand.relative(in, 3).relative(in.getClockWise(), -1);
		return standable(level, spot) ? spot : stand.relative(in, 3);
	}

	/**
	 * At court (or a feast: {@code ruler} null), the fool takes their floor ({@code spot}, near {@code centre}) and, when their
	 * turn comes, does a bit.
	 */
	private static void caper(ServerLevel level, Faction f, BlockPos centre, BlockPos spot, @Nullable LivingEntity ruler, Villager jester, long now) {
		if (jester.getTarget() != null || McaCompat.busy(jester) || jester.distanceToSqr(Vec3.atBottomCenterOf(centre)) > 96.0 * 96.0) {
			return;
		}
		if (jester.distanceToSqr(Vec3.atBottomCenterOf(spot)) > 4.0) {
			if (now % (STEP * 2L) == 0) {
				BehaviorUtils.setWalkAndLookTargetMemories(jester, spot, Routines.WALK, 1);
			}
			return;
		}
		jester.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		long next = TURN.getOrDefault(f.id(), 0L);
		if (now < next) {
			return;
		}
		RandomSource random = jester.getRandom();
		TURN.put(f.id(), now + TURN_LEAST + random.nextInt(TURN_MOST - TURN_LEAST));
		LivingEntity asking = asking(level, f, ruler);
		ServerPlayer watcher = watcher(level, jester, ruler);
		int roll = random.nextInt(10);
		if (asking != null && roll < 3) {
			jest(level, jester, asking, "petitioner", Component.literal(CharacterNames.nameOf(asking).getString()));
		} else if (watcher != null && roll < 6) {
			if (random.nextInt(RUMOUR_ODDS) == 0) {
				Component said = RumourChains.begin(level, jester, watcher);
				if (said != null) {
					Speech.tell(level, jester, watcher, said, Speech.WHITE);
					return;
				}
			}
			jest(level, jester, watcher, "you", watcher.getDisplayName());
		} else if (roll < 8 && ruler != null) {
			jest(level, jester, ruler, "ruler", Component.literal(ruler.getName().getString()));
			Tempers.Temper temper = ruler instanceof ServerPlayer ? null : Tempers.of(f);
			if ((temper == Tempers.Temper.TYRANT || temper == Tempers.Temper.PARANOID) && random.nextInt(OUT_ODDS) == 0) {
				thrownOut(level, f, ruler, jester, temper);
			}
		} else if (random.nextBoolean()) {
			juggle(level, jester);
		} else {
			tumble(level, jester);
		}
	}

	/** A player watching the court (not the one holding it), the nearest. */
	private static @Nullable ServerPlayer watcher(ServerLevel level, Villager jester, @Nullable LivingEntity ruler) {
		ServerPlayer best = null;
		double near = WATCHER * WATCHER;
		for (ServerPlayer p : level.players()) {
			double d = p.distanceToSqr(jester);
			if (p != ruler && !p.isSpectator() && d < near) {
				best = p;
				near = d;
			}
		}
		return best;
	}

	private static void jest(ServerLevel level, Villager jester, LivingEntity at, String kind, Component name) {
		jester.getLookControl().setLookAt(at, 30.0F, 30.0F);
		Chats.say(level, jester, Component.translatable("court.jaymoskingdoms.jester." + kind + "." + jester.getRandom().nextInt(LINES), name),
			Chats.colour(jester.getRandom()), Chats.Emote.POINT);
		level.playSound(null, jester.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 0.5F, 1.4F + jester.getRandom().nextFloat() * 0.4F);
		// (the court laughs)
		for (Map.Entry<UUID, Courtier> e : STANDING.entrySet()) {
			if (level.getEntity(e.getKey()) instanceof Villager v && v.distanceToSqr(jester) < 144.0 && v.getRandom().nextInt(3) == 0) {
				Chats.later(level, v, Component.translatable("court.jaymoskingdoms.laugh." + v.getRandom().nextInt(LINES)), Chats.colour(v.getRandom()),
					15 + v.getRandom().nextInt(20), Chats.Emote.LAUGH);
			}
		}
	}

	private static void juggle(ServerLevel level, Villager jester) {
		jester.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		for (int i = 0; i < 3; i++) {
			double a = jester.getRandom().nextDouble() * Math.PI * 2.0;
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, i == 1 ? Items.APPLE : Items.SNOWBALL), jester.getX() + Math.cos(a) * 0.3,
				jester.getEyeY() + 0.6, jester.getZ() + Math.sin(a) * 0.3, 2, 0.05, 0.25, 0.05, 0.12);
		}
		level.playSound(null, jester.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.4F, 1.6F);
		if (jester.getRandom().nextInt(3) == 0) {
			Chats.say(level, jester, Component.translatable("court.jaymoskingdoms.jester.juggle." + jester.getRandom().nextInt(LINES)),
				Chats.colour(jester.getRandom()), Chats.Emote.GESTURE);
		}
	}

	private static void tumble(ServerLevel level, Villager jester) {
		Vec3 look = jester.getLookAngle();
		jester.setDeltaMovement(look.x * 0.25, 0.45, look.z * 0.25);
		jester.needsSync = true;
		level.sendParticles(ParticleTypes.POOF, jester.getX(), jester.getY() + 0.2, jester.getZ(), 6, 0.3, 0.1, 0.3, 0.02);
		level.playSound(null, jester.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.4F, 1.5F);
		if (jester.getRandom().nextInt(3) == 0) {
			Chats.say(level, jester, Component.translatable("court.jaymoskingdoms.jester.tumble." + jester.getRandom().nextInt(LINES)),
				Chats.colour(jester.getRandom()), Chats.Emote.CLAP);
		}
	}

	/** A bad-tempered ruler has had enough: the fool is thrown out, and the court keeps none for a while. */
	private static void thrownOut(ServerLevel level, Faction f, LivingEntity ruler, Villager jester, Tempers.Temper temper) {
		int colour = Chats.colour(ruler.getRandom());
		Chats.later(level, ruler, Component.translatable("court.jaymoskingdoms.jester.out." + temper.key() + "." + ruler.getRandom().nextInt(2)), colour,
			30, Chats.Emote.POINT);
		Chats.later(level, jester, Component.translatable("court.jaymoskingdoms.jester.gone." + jester.getRandom().nextInt(LINES)), colour, 70,
			Chats.Emote.RUB_HEAD);
		letGo(level, jester);
		Map<String, Long> banned = new HashMap<>(level.getAttachedOrElse(BANNED, Map.of()));
		banned.put(Integer.toString(f.id()), Quests.day(level) + BANNED_DAYS);
		level.setAttached(BANNED, Map.copyOf(banned));
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		if (keep != null) {
			BehaviorUtils.setWalkAndLookTargetMemories(jester, keep.gate(), Routines.WALK, 2);
		}
	}
}
