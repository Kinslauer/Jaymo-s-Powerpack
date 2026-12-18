package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Life in the rooftop camps, for the stories in them (Andy, 2026-12-18: "i need all this visible and interactable for
 * storytelling purposes"; his picks: leader jobs, trade, rest in a camp that trusts you, a notice board with the news,
 * radio broadcasts from other camps; overrun camps left as they fell with the last entries on the board).
 * <ul>
 * <li><b>The leader</b> ({@link #LEADER}) of a camp has work for anyone the crew trusts ({@link #options}): clear the hive
 * nearest the camp, fetch what they're short of, hold the camp through a raid that's coming, or see one of theirs across
 * to a friendly camp. One job at a time ({@link #JOB}); it lapses after {@link #JOB_DAYS} days. Done, the leader pays in
 * trust ({@link #REWARD}) and kit. At {@link FutureCrews#JOIN} trust they offer you a place and the crew's armband.</li>
 * <li><b>The board</b> (the camp's lectern): opened, it shows the news of the rooftops, nearest first ({@link #board}):
 * raids, camps held and taken, camps overrun, cleared and settled. An overrun camp's board keeps its last entries.</li>
 * <li><b>The radio</b>: now and then ({@link #RADIO_EVERY}) while you're near a held camp's radio, it crackles with
 * another camp's voice and the one by it says what it said: where a camp is, what befell one, or nothing but static.</li>
 * <li><b>The lookout</b> stays on his crate; an <b>escorted</b> survivor keeps up with you ({@link #escort}).</li>
 * </ul>
 */
public final class FutureCampLife {
	/** On a camp's leader and its lookout. */
	static final String LEADER = "jaymospowers_camp_leader", LOOKOUT = "jaymospowers_camp_lookout";

	/** A player's job: its kind, the camp's key, where (a hive, a camp), what to bring and how many, done yet, until when, who to see across. */
	public record Job(String kind, long camp, BlockPos target, String item, int need, boolean done, long until, String who) {
		public static final Codec<Job> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("kind").forGetter(Job::kind),
			Codec.LONG.fieldOf("camp").forGetter(Job::camp),
			BlockPos.CODEC.fieldOf("target").forGetter(Job::target),
			Codec.STRING.fieldOf("item").forGetter(Job::item),
			Codec.INT.fieldOf("need").forGetter(Job::need),
			Codec.BOOL.fieldOf("done").forGetter(Job::done),
			Codec.LONG.fieldOf("until").forGetter(Job::until),
			Codec.STRING.fieldOf("who").forGetter(Job::who)).apply(i, Job::new));

		Job finished() {
			return new Job(this.kind, this.camp, this.target, this.item, this.need, true, this.until, this.who);
		}
	}

	public static final AttachmentType<Job> JOB = AttachmentRegistry.create(JaymosPowers.id("camp_job"),
		builder -> builder.persistent(Job.CODEC));
	/** On the future: the rooftops' news, newest last, as "day|kind|crew|other|x|z". */
	public static final AttachmentType<List<String>> NEWS = AttachmentRegistry.create(JaymosPowers.id("rooftop_news"),
		builder -> builder.persistent(Codec.STRING.listOf()));

	/** How long a job stands (days); the trust a done one earns; a hive this near the camp, an escort's camp this far at most (blocks). */
	static final int JOB_DAYS = 2, REWARD = 6;
	static final double HIVE_RANGE = 220.0, ESCORT_RANGE = 220.0;
	/** What a fetch asks for: item ids and how many. */
	static final String[][] FETCH = {{"minecraft:iron_ingot", "6"}, {"minecraft:copper_ingot", "8"}, {"minecraft:bread", "8"},
		{"minecraft:string", "10"}, {"minecraft:oak_planks", "16"}, {"minecraft:redstone", "12"}, {"vectorbots:jacket_cell", "2"}};
	/** An escorted survivor this far behind, out of your sight, catches you up (blocks); arrived this near the other fire. */
	static final double ESCORT_LAG = 12.0, ESCORT_HOME = 6.0;
	/** News kept, news on a board. */
	static final int NEWS_KEPT = 40, NEWS_SHOWN = 8;
	/** The radio: this near it to hear (blocks), once in about this long (ticks), and the lines of static there are. */
	static final double RADIO_NEAR = 20.0;
	static final int RADIO_EVERY = 2400, RADIO_SPREAD = 2400, STATIC_LINES = 4;

	/** Escorted survivors and whom they follow. */
	private static final Map<UUID, UUID> ESCORTS = new HashMap<>();
	/** When each camp's radio speaks next. */
	private static final Map<Long, Long> RADIO = new HashMap<>();

	private FutureCampLife() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ESCORTS.clear();
			RADIO.clear();
		});
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
			ESCORTS.values().removeIf(id -> id.equals(handler.getPlayer().getUUID())));
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			// a camp's board shows the news as it is now
			if (world instanceof ServerLevel level && level.dimension() == Future.FUTURE
				&& level.getBlockState(hit.getBlockPos()).getBlock() instanceof LecternBlock) {
				FutureRoofs.Roof roof = FutureRoofs.at(hit.getBlockPos());
				if (roof != null && roof.board().equals(hit.getBlockPos()) && roof.state() == FutureRoofs.HELD) {
					board(level, hit.getBlockPos(), roof);
				}
			}
			return InteractionResult.PASS;
		});
	}

	/** Camp {@code key}'s chunk went: its radio's turn is forgotten. */
	static void forget(long key) {
		RADIO.remove(key);
	}

	// ---------------------------------------------------------------- talk

	/** The leader's and the crew's own options in a trusted player's talk with {@code survivor}. */
	static void options(ServerLevel level, ServerPlayer player, LivingEntity survivor, List<ZFighterNpcs.Option> options) {
		FutureCrews.Crew crew = FutureCrews.of(survivor);
		// (a Frostborn recruit takes work from any trooper at an outpost; a crew's from its leader)
		boolean trooperWork = FutureTroopers.is(survivor) && FutureWakeups.recruit(player);
		if (!trooperWork && (crew == null || !crew.people() || MawHoldouts.in(level) || !survivor.entityTags().contains(LEADER))) {
			return;
		}
		FutureRoofs.Roof roof = FutureRoofs.at(survivor.blockPosition());
		Long key = roof == null ? null : FutureRoofs.keyOf(roof.fire());
		Job job = player.getAttached(JOB);
		if (job != null && level.getGameTime() > job.until()) {
			if ("debt".equals(job.kind())) {
				// (the raiders' debt gone unpaid: they mark you and send for it)
				FutureWakeups.lapse(level, player, job);
			}
			player.removeAttached(JOB);
			job = null;
		}
		if (key != null && job == null) {
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.camp.option.work", true, () -> give(level, player, survivor, roof, key)));
		} else if (key != null && job.camp() == key) {
			Job held = job;
			if (held.done() || ("fetch".equals(held.kind()) || "debt".equals(held.kind())) && count(player, held.item()) >= held.need()) {
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.camp.option.done", true, () -> pay(level, player, survivor, held)));
			} else {
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.camp.option.again", true, () -> ZFighterNpcs.ask(player, survivor, ask(level, held, roof), List.of())));
			}
		}
		if (crew != null && FutureCrews.mayJoin(player, crew)) {
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.camp.option.join", true, () -> {
				FutureCrews.join(player, crew);
				ZFighterNpcs.ask(player, survivor, FutureSurvivors.line(level, survivor, "joined"), List.of());
			}));
		}
	}

	/** {@code player} owes {@code survivor}'s crew (the raiders who dug them out): their leader will hear them out to be paid. */
	static boolean owes(Player player, LivingEntity survivor) {
		Job job = player.getAttached(JOB);
		return job != null && "debt".equals(job.kind()) && survivor.entityTags().contains(LEADER)
			&& FutureCrews.of(survivor) == FutureCrews.Crew.RAIDERS;
	}

	/** The leader gives {@code player} a job, by what there is near: a hive, a raid to hold, a camp to walk one of theirs to, else a fetch. */
	private static void give(ServerLevel level, ServerPlayer player, LivingEntity leader, FutureRoofs.Roof roof, long key) {
		RandomSource random = level.getRandom();
		long until = level.getGameTime() + JOB_DAYS * 24000L;
		List<Job> can = new ArrayList<>();
		BlockPos hive = FutureHives.nearestSpot(level, roof.fire(), HIVE_RANGE);
		if (hive != null && !FutureHives.cleared(level, hive)) {
			can.add(new Job("hive", key, hive, "", 0, false, until, ""));
		}
		if (FutureRaids.raider(roof.crewOf(), random) != null && !roof.bridges().isEmpty()) {
			can.add(new Job("raid", key, roof.fire(), "", 0, false, until, ""));
		}
		FutureRoofs.Roof other = friendlyCamp(level, roof);
		if (other != null) {
			for (Mob m : FutureRoofs.people(level, roof)) {
				if (m != leader && !m.entityTags().contains(LOOKOUT) && !m.entityTags().contains(LEADER)) {
					can.add(new Job("escort", key, other.fire(), "", 0, false, until, m.getUUID().toString()));
					break;
				}
			}
		}
		String[] fetch = FETCH[random.nextInt(FETCH.length)];
		if (BuiltInRegistries.ITEM.getOptional(Identifier.parse(fetch[0])).isEmpty()) {
			fetch = FETCH[0];
		}
		can.add(new Job("fetch", key, roof.fire(), fetch[0], Integer.parseInt(fetch[1]), false, until, ""));
		Job job = can.get(random.nextInt(can.size()));
		player.setAttached(JOB, job);
		if ("raid".equals(job.kind())) {
			FutureRaids.call(level, key, 1200L + random.nextInt(1200));
		} else if ("escort".equals(job.kind())) {
			ESCORTS.put(UUID.fromString(job.who()), player.getUUID());
		}
		ZFighterNpcs.ask(player, leader, ask(level, job, roof), List.of());
	}

	/** The leader's words for {@code job}. */
	private static Component ask(ServerLevel level, Job job, FutureRoofs.Roof roof) {
		return switch (job.kind()) {
			case "hive" -> Component.translatable("talk.jaymospowers.camp.job.hive", where(roof.fire(), job.target()));
			case "raid" -> Component.translatable("talk.jaymospowers.camp.job.raid");
			case "escort" -> Component.translatable("talk.jaymospowers.camp.job.escort", where(roof.fire(), job.target()));
			default -> Component.translatable("talk.jaymospowers.camp.job.fetch", job.need(), itemName(job.item()));
		};
	}

	static Component itemName(String id) {
		Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
		return item.getName(new ItemStack(item));
	}

	/** The job's done: the fetched things taken, trust and kit given. */
	private static void pay(ServerLevel level, ServerPlayer player, LivingEntity leader, Job job) {
		if ("fetch".equals(job.kind()) || "debt".equals(job.kind())) {
			if (count(player, job.item()) < job.need()) {
				return;
			}
			take(player, job.item(), job.need());
		}
		player.removeAttached(JOB);
		if ("debt".equals(job.kind())) {
			// (what you owed the raiders who dug you out: paid, and nothing more for it)
			FutureWakeups.paid(level, player, leader);
			return;
		}
		FutureCrews.Crew crew = FutureCrews.of(leader);
		if (crew != null) {
			FutureCrews.earn(level, player, crew, REWARD, leader);
		}
		RandomSource random = level.getRandom();
		List<ItemStack> pay = new ArrayList<>();
		ItemStack cell = FutureFlashlights.battery(1 + random.nextInt(2));
		if (!cell.isEmpty()) {
			pay.add(cell);
		}
		pay.add(new ItemStack(Items.IRON_INGOT, 3 + random.nextInt(4)));
		pay.add(new ItemStack(Items.BREAD, 3 + random.nextInt(4)));
		if (random.nextInt(4) == 0) {
			ItemStack light = FutureFlashlights.flashlight(false);
			if (!light.isEmpty()) {
				pay.add(light);
			}
		}
		for (ItemStack s : pay) {
			if (!player.getInventory().add(s)) {
				player.drop(s, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		ZFighterNpcs.ask(player, leader, Component.translatable("talk.jaymospowers.camp.paid." + (1 + random.nextInt(3))), List.of());
	}

	private static int count(Player player, String id) {
		Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
		int n = 0;
		for (ItemStack s : player.getInventory()) {
			if (s.is(item)) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static void take(Player player, String id, int need) {
		Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
		for (ItemStack s : player.getInventory()) {
			if (need <= 0) {
				return;
			}
			if (s.is(item)) {
				int t = Math.min(need, s.getCount());
				s.shrink(t);
				need -= t;
			}
		}
	}

	/** Another held camp of the same crew (or one it doesn't fight), within {@link #ESCORT_RANGE}; null if none is known. */
	private static FutureRoofs.@Nullable Roof friendlyCamp(ServerLevel level, FutureRoofs.Roof from) {
		FutureRoofs.Roof best = null;
		double bestD = ESCORT_RANGE * ESCORT_RANGE;
		for (Map.Entry<Long, FutureRoofs.Roof> e : FutureRoofs.loaded()) {
			FutureRoofs.Roof r = e.getValue();
			if (r == from || r.fire().equals(from.fire()) || r.state() != FutureRoofs.HELD || !r.crewOf().people()
				|| FutureCrews.hostile(r.crewOf(), from.crewOf())) {
				continue;
			}
			double d = r.fire().distSqr(from.fire());
			if (d > 40.0 * 40.0 && d < bestD) {
				bestD = d;
				best = r;
			}
		}
		return best;
	}

	/** Which way and how far {@code to} lies from {@code from}, in words ("north-east, about 140 blocks"). */
	static Component where(BlockPos from, BlockPos to) {
		double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
		String[] dirs = {"south", "south_west", "west", "north_west", "north", "north_east", "east", "south_east"};
		int i = Math.floorMod(Math.round((float)(Math.atan2(-dx, dz) / (Math.PI / 4.0))), 8);
		int dist = Math.max(10, (int)Math.round(Math.sqrt(dx * dx + dz * dz) / 10.0) * 10);
		return Component.translatable("talk.jaymospowers.where", Component.translatable("talk.jaymospowers.dir." + dirs[i]), dist);
	}

	// ---------------------------------------------------------------- each check

	/** With the hordes' check: jobs done, an escort kept up, and a radio's broadcast. */
	static void check(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		Job job = player.getAttached(JOB);
		if (job != null && !job.done()) {
			if ("hive".equals(job.kind()) && FutureHives.cleared(level, job.target())) {
				player.setAttached(JOB, job.finished());
			} else if ("escort".equals(job.kind())) {
				Entity who = level.getEntity(UUID.fromString(job.who()));
				if (!(who instanceof Mob m) || !m.isAlive()) {
					// lost on the way
					player.removeAttached(JOB);
					ESCORTS.remove(UUID.fromString(job.who()));
				} else if (m.distanceToSqr(Vec3.atBottomCenterOf(job.target())) < ESCORT_HOME * ESCORT_HOME) {
					ESCORTS.remove(m.getUUID());
					m.setHomeTo(job.target(), (int)FutureSurvivors.LEASH);
					player.setAttached(JOB, job.finished());
				}
			}
		}
		radio(level, player, now);
	}

	/** A raid on camp {@code key} was held off: a player near with that job has done it. */
	static void held(ServerLevel level, long key, FutureRoofs.Roof roof) {
		for (ServerPlayer p : level.players()) {
			Job job = p.getAttached(JOB);
			if (job != null && job.camp() == key && "raid".equals(job.kind()) && !job.done()
				&& p.distanceToSqr(Vec3.atCenterOf(roof.fire())) < 40.0 * 40.0) {
				p.setAttached(JOB, job.finished());
			}
		}
	}

	/**
	 * From a survivor's step: an escorted one follows the one seeing them across, catching up out of their sight if left
	 * far behind (they know their own ways down). True if it was walked.
	 */
	static boolean escort(ServerLevel level, Mob man) {
		UUID by = ESCORTS.get(man.getUUID());
		if (by == null) {
			return false;
		}
		if (!(level.getEntity(by) instanceof ServerPlayer player) || player.level() != level) {
			return false;
		}
		if (man.getTarget() != null && man.getTarget().isAlive()) {
			return false;
		}
		double d = man.distanceTo(player);
		if (d > ESCORT_LAG && !watched(player, man)) {
			Vec3 behind = player.position().subtract(player.getLookAngle().multiply(2.0, 0.0, 2.0));
			BlockPos at = BlockPos.containing(behind);
			if (FutureHoldouts.clear(level, at) && FutureHoldouts.clear(level, at.above())) {
				man.snapTo(behind.x, player.getY(), behind.z, player.getYRot(), 0.0F);
				man.getNavigation().stop();
			}
		} else if (d > 3.0) {
			man.getNavigation().moveTo(player, 1.0);
		}
		man.getLookControl().setLookAt(player, 30.0F, 30.0F);
		return true;
	}

	/** From a survivor's step with nothing to fight: a lookout keeps to his crate. True if it was one. */
	static boolean post(Mob man) {
		if (!man.entityTags().contains(LOOKOUT) || !man.hasHome()) {
			return false;
		}
		BlockPos post = man.getHomePosition();
		if (man.distanceToSqr(Vec3.atBottomCenterOf(post)) > 1.0) {
			man.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 0.7);
		}
		return true;
	}

	private static boolean watched(ServerPlayer player, Mob man) {
		Vec3 to = man.getEyePosition().subtract(player.getEyePosition());
		return player.getViewVector(1.0F).dot(to.normalize()) > 0.3 && player.hasLineOfSight(man);
	}

	// ---------------------------------------------------------------- news, board, radio

	/** Something happened at {@code roof} ({@code kind}: raid, held, taken, overrun, empty, cleared, settled), {@code other} the crew it was done by or to. */
	static void news(ServerLevel level, String kind, FutureRoofs.@Nullable Roof roof, FutureCrews.@Nullable Crew other) {
		if (roof == null) {
			return;
		}
		List<String> all = new ArrayList<>(level.getAttachedOrElse(NEWS, List.of()));
		long day = level.getOverworldClockTime() / 24000L;
		all.add(day + "|" + kind + "|" + roof.crew() + "|" + (other == null ? "" : other.id) + "|" + roof.fire().getX() + "|" + roof.fire().getZ());
		while (all.size() > NEWS_KEPT) {
			all.remove(0);
		}
		level.setAttached(NEWS, all);
	}

	/** One piece of news as words, its place told from {@code from}. */
	private static @Nullable Component told(String entry, BlockPos from) {
		String[] p = entry.split("\\|", -1);
		if (p.length < 6) {
			return null;
		}
		Component crew = Component.translatable("crew.jaymospowers." + p[2]);
		Component other = p[3].isEmpty() ? Component.empty() : Component.translatable("crew.jaymospowers." + p[3]);
		BlockPos at = new BlockPos(Integer.parseInt(p[4]), from.getY(), Integer.parseInt(p[5]));
		Component place = at.distSqr(from) < 24.0 * 24.0 ? Component.translatable("talk.jaymospowers.here") : where(from, at);
		return Component.translatable("book.jaymospowers.rooftop_news." + p[1], crew, other, place);
	}

	/** The board at {@code at} (of {@code roof}, or a new one) gets the news, nearest first. */
	static void board(ServerLevel level, BlockPos at, FutureRoofs.@Nullable Roof roof) {
		List<String> all = new ArrayList<>(level.getAttachedOrElse(NEWS, List.of()));
		all.sort((a, b) -> Double.compare(dist(a, at), dist(b, at)));
		List<Component> pages = new ArrayList<>();
		pages.add(Component.translatable("book.jaymospowers.rooftop_news.cover"));
		for (int i = 0; i < Math.min(NEWS_SHOWN, all.size()); i++) {
			Component c = told(all.get(i), at);
			if (c != null) {
				pages.add(c);
			}
		}
		if (pages.size() == 1) {
			pages.add(Component.translatable("book.jaymospowers.rooftop_news.quiet"));
		}
		FutureRoofs.lectern(level, at, FutureRoofs.book("Rooftops", pages));
	}

	private static double dist(String entry, BlockPos at) {
		String[] p = entry.split("\\|", -1);
		if (p.length < 6) {
			return Double.MAX_VALUE;
		}
		return Mth.square(Integer.parseInt(p[4]) - at.getX()) + Mth.square(Integer.parseInt(p[5]) - at.getZ());
	}

	/** An overrun camp's board: its last entries, in its crew's hand. */
	static void lastEntries(ServerLevel level, FutureRoofs.Roof roof) {
		List<Component> pages = new ArrayList<>();
		String crew = roof.crew();
		int which = 1 + Math.floorMod(roof.fire().hashCode(), 2);
		for (int i = 1; i <= 3; i++) {
			pages.add(Component.translatable("book.jaymospowers.last_entries." + crew + "." + which + "." + i));
		}
		FutureRoofs.lectern(level, roof.board(), FutureRoofs.book("Log", pages));
	}

	/** A held camp's radio near {@code player} speaks, when it's time: another camp's whereabouts, some news, or static. */
	private static void radio(ServerLevel level, ServerPlayer player, long now) {
		for (Map.Entry<Long, FutureRoofs.Roof> e : FutureRoofs.loaded()) {
			FutureRoofs.Roof roof = e.getValue();
			if (roof.state() != FutureRoofs.HELD || !roof.crewOf().people() || roof.radio().equals(roof.fire())
				|| player.distanceToSqr(Vec3.atCenterOf(roof.radio())) > RADIO_NEAR * RADIO_NEAR) {
				continue;
			}
			Long next = RADIO.get(e.getKey());
			RandomSource random = level.getRandom();
			if (next == null) {
				RADIO.put(e.getKey(), now + 200 + random.nextInt(RADIO_EVERY));
				continue;
			}
			if (now < next) {
				continue;
			}
			RADIO.put(e.getKey(), now + RADIO_EVERY + random.nextInt(RADIO_SPREAD));
			Mob operator = FutureRoofs.nearestPerson(level, roof, Vec3.atCenterOf(roof.radio()));
			if (operator == null || operator.distanceToSqr(Vec3.atCenterOf(roof.radio())) > 12.0 * 12.0) {
				continue;
			}
			BlockPos r = roof.radio();
			level.playSound(null, r, SoundEvents.SCULK_CLICKING, SoundSource.BLOCKS, 1.0F, 1.8F);
			level.playSound(null, r, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 0.5F, 0.6F);
			Component heard = broadcast(level, roof, random);
			Component words = Component.translatable("talk.jaymospowers.radio.relay", heard);
			com.jaymospowers.core.InWorld.say(operator, words, 0xA0E0FF, RADIO_NEAR + 8.0,
				Component.translatable("talk.jaymospowers.zfighter.says", operator.getDisplayName(), words));
		}
	}

	/** What the radio carries: where another camp is (by its own voice), the latest news, or static. */
	private static Component broadcast(ServerLevel level, FutureRoofs.Roof here, RandomSource random) {
		int roll = random.nextInt(3);
		if (roll == 0) {
			List<FutureRoofs.Roof> others = new ArrayList<>();
			for (Map.Entry<Long, FutureRoofs.Roof> e : FutureRoofs.loaded()) {
				if (!e.getValue().fire().equals(here.fire()) && e.getValue().state() == FutureRoofs.HELD) {
					others.add(e.getValue());
				}
			}
			if (!others.isEmpty()) {
				FutureRoofs.Roof o = others.get(random.nextInt(others.size()));
				return Component.translatable("talk.jaymospowers.radio.camp." + o.crew(), where(here.fire(), o.fire()));
			}
		} else if (roll == 1) {
			List<String> all = level.getAttachedOrElse(NEWS, List.of());
			if (!all.isEmpty()) {
				Component c = told(all.get(all.size() - 1), here.fire());
				if (c != null) {
					return c;
				}
			}
		}
		return Component.translatable("talk.jaymospowers.radio.static." + (1 + random.nextInt(STATIC_LINES)));
	}
}
