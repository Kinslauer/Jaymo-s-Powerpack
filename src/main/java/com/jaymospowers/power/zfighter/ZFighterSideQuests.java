package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.player.Player;

/**
 * (0.17.61, Andy's NOEA picks) Side quests: short jobs a master or the Keeper hands out, as many again as you like (a few
 * a day). Sneak and right-click one holding anything: with a job done he pays out, with goods to hand over he takes
 * them, with room for more he sets you one. Three kinds: defeat a number of hostile creatures ({@link #FOES}; the party
 * members within {@link ZFighterSagas#PARTY_RANGE} blocks of the one who struck the blow count too), hand over goods
 * ({@link #DELIVER}), and win sparring bouts against the Sparring Dummy ({@link #SPAR}). A master also pays reputation with
 * his kingdom (told to Jaymo's Kingdoms through {@link ZFighterKingdoms#changeReputation}, only if it is loaded). When a
 * job can't be offered (too many, or enough for today) and Kingdoms is loaded, the same gesture opens that villager's
 * own town errands instead. Jobs are saved on the player ({@link #DATA}) and told to his client.
 * <p>
 * (Z Fighter beat sheet, J1-J4) A master's job has a place and a person ({@link ZFighterJobs}): the foes are a named
 * villager's trouble at their home, and only those count; goods go to someone he names, who uses them in front of you
 * (one delivery in three a timed run on foot); a sparring job is won against his pupils ({@link ZFighterPupils}). A done
 * job is paid when you go back to a master: he shows you a trick ({@link ZFighterTricks}) and the TP comes with it, and the
 * kingdom's thanks come later, from the person you helped. No chat lines: the jobs are set, handed in and paid in speech
 * bubbles. The Keeper's jobs (no town round him) stay as they were: foes anywhere, goods to him, the Sparring Dummy.
 */
public final class ZFighterSideQuests {
	public static final int FOES = 0, DELIVER = 1, SPAR = 2, ESCORT = 3;
	public static final int KINDS = 4;

	// ---- tuning ----
	/** Jobs held at once, and jobs finished in a day (game days) before the next one waits. */
	public static final int MAX_JOBS = 3;
	static final int DAILY_CAP = 8;
	static final long DAY = 24000L;
	/** Foes to defeat (min, max). */
	static final int FOES_MIN = 8, FOES_MAX = 16;
	/** Goods to hand over: the items, how many (a share of a stack), and TP for each one. */
	public static final String[] GOODS = {"minecraft:wheat", "minecraft:iron_ingot", "minecraft:cooked_beef", "minecraft:gold_ingot", "minecraft:coal",
		"minecraft:bread"};
	static final int[] GOODS_COUNT = {32, 12, 16, 8, 32, 24};
	static final int[] GOODS_TP = {3, 12, 8, 14, 3, 4};
	/** Bouts to win (min, max), and TP for each. */
	static final int SPAR_MIN = 1, SPAR_MAX = 2;
	static final int SPAR_TP = 80;
	/** TP: a base and then so much for each foe. */
	static final int FOES_BASE_TP = 40, FOES_TP = 6;
	/** Reputation with the master's kingdom for a job (only with Jaymo's Kingdoms). */
	static final int REPUTATION = 25;
	/** The kingdom must be within this many blocks of him to think better of him. */
	static final double REPUTATION_RANGE = 600.0;
	/** TP for an escort done ({@link ZFighterEscorts}). */
	static final int ESCORT_TP = 220;
	/** (J1) A trouble job pays as a foes job of this many. */
	static final int TROUBLE_WORTH = 12;
	/** A job's item prize (a Hermit Bean) comes up one time in this many. */
	static final int BEAN_ONE_IN = 6;

	/** {@link Job#flags}: the trouble's foes are out; the timed run went cold; the person has had their say. */
	static final int SPAWNED = 1, COLD = 2, SEEN_TO = 4;

	/**
	 * A job: its kind, what it asks (goods: which), how many, how many so far, and who gave it (a name). (J1-J2) The person
	 * it's for ({@code who}, a UUID, or {@link ZFighterJobs#PUPILS}; their name), the place (a block, as a long), the
	 * trouble there ({@link ZFighterJobs#TROUBLES}, -1 none), the game time a timed run must be done by (0: not timed),
	 * the {@link #SPAWNED}/{@link #COLD}/{@link #SEEN_TO} flags, and the town ({@code -1} none).
	 */
	public record Job(int kind, int param, int need, int have, String giver, String who, String whoName, long place, int trouble, long until,
		int flags, int town) {
		public static final Codec<Job> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("kind").forGetter(Job::kind),
			Codec.INT.optionalFieldOf("param", 0).forGetter(Job::param),
			Codec.INT.fieldOf("need").forGetter(Job::need),
			Codec.INT.optionalFieldOf("have", 0).forGetter(Job::have),
			Codec.STRING.optionalFieldOf("giver", "").forGetter(Job::giver),
			Codec.STRING.optionalFieldOf("who", "").forGetter(Job::who),
			Codec.STRING.optionalFieldOf("who_name", "").forGetter(Job::whoName),
			Codec.LONG.optionalFieldOf("place", 0L).forGetter(Job::place),
			Codec.INT.optionalFieldOf("trouble", -1).forGetter(Job::trouble),
			Codec.LONG.optionalFieldOf("until", 0L).forGetter(Job::until),
			Codec.INT.optionalFieldOf("flags", 0).forGetter(Job::flags),
			Codec.INT.optionalFieldOf("town", -1).forGetter(Job::town)).apply(i, Job::new));
		public static final StreamCodec<ByteBuf, Job> STREAM_CODEC = StreamCodec.of((buf, job) -> {
			ByteBufCodecs.VAR_INT.encode(buf, job.kind);
			ByteBufCodecs.VAR_INT.encode(buf, job.param);
			ByteBufCodecs.VAR_INT.encode(buf, job.need);
			ByteBufCodecs.VAR_INT.encode(buf, job.have);
			ByteBufCodecs.STRING_UTF8.encode(buf, job.giver);
			ByteBufCodecs.STRING_UTF8.encode(buf, job.who);
			ByteBufCodecs.STRING_UTF8.encode(buf, job.whoName);
			ByteBufCodecs.VAR_LONG.encode(buf, job.place);
			ByteBufCodecs.VAR_INT.encode(buf, job.trouble + 1);
			ByteBufCodecs.VAR_LONG.encode(buf, job.until);
			ByteBufCodecs.VAR_INT.encode(buf, job.flags);
			ByteBufCodecs.VAR_INT.encode(buf, job.town + 1);
		}, buf -> new Job(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
			ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
			ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf) - 1,
			ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf) - 1));

		/** A plain job (no person, no place). */
		Job(int kind, int param, int need, int have, String giver) {
			this(kind, param, need, have, giver, "", "", 0L, -1, 0L, 0, -1);
		}

		Job with(int count) {
			return new Job(kind, param, need, count, giver, who, whoName, place, trouble, until, flags, town);
		}

		Job flag(int flag) {
			return new Job(kind, param, need, have, giver, who, whoName, place, trouble, until, flags | flag, town);
		}

		boolean has(int flag) {
			return (flags & flag) != 0;
		}

		public boolean done() {
			return have >= need;
		}

		/** Whether it's for a person (a real villager, or a master's pupils). */
		public boolean personal() {
			return !who.isEmpty();
		}
	}

	/** The jobs he holds, the day (game time / a day) last counted and how many he finished that day. */
	public record Data(List<Job> jobs, long day, int today) {
		public static final Data NONE = new Data(List.of(), -1L, 0);
		public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
			Job.CODEC.listOf().optionalFieldOf("jobs", List.of()).forGetter(Data::jobs),
			Codec.LONG.optionalFieldOf("day", -1L).forGetter(Data::day),
			Codec.INT.optionalFieldOf("today", 0).forGetter(Data::today)).apply(i, Data::new));
		public static final StreamCodec<ByteBuf, Data> STREAM_CODEC = StreamCodec.composite(
			Job.STREAM_CODEC.apply(ByteBufCodecs.list()), Data::jobs,
			ByteBufCodecs.VAR_LONG, Data::day,
			ByteBufCodecs.VAR_INT, Data::today,
			Data::new);
	}

	public static final AttachmentType<Data> DATA = AttachmentRegistry.create(JaymosPowers.id("zfighter_jobs"),
		builder -> builder.persistent(Data.CODEC).copyOnDeath().syncWith(Data.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	private ZFighterSideQuests() {
	}

	public static Data of(Player player) {
		Data data = player.getAttached(DATA);
		return data == null ? Data.NONE : data;
	}

	/** The line for a job. */
	public static Component describe(Job job) {
		Component line = switch (job.kind()) {
			case DELIVER -> job.personal()
				? Component.translatable(job.until() > 0L ? "saga.jaymospowers.job.deliver_run" : "saga.jaymospowers.job.deliver_to", job.need(), item(job.param()), job.whoName())
				: Component.translatable("saga.jaymospowers.job.deliver", job.need(), item(job.param()));
			case SPAR -> job.personal() ? Component.translatable("saga.jaymospowers.job.spar_pupils", job.need(), job.giver())
				: Component.translatable("saga.jaymospowers.job.spar", job.need());
			case ESCORT -> Component.translatable("saga.jaymospowers.job.escort." + Math.floorMod(job.param(), ZFighterEscorts.VARIANTS));
			default -> job.trouble() >= 0 ? Component.translatable("saga.jaymospowers.job.trouble." + job.trouble(), job.whoName())
				: Component.translatable("saga.jaymospowers.job.foes", job.need());
		};
		return job.done() ? Component.translatable("saga.jaymospowers.job.paid_by", line) : line;
	}

	static Component item(int goods) {
		Identifier id = Identifier.tryParse(GOODS[Math.floorMod(goods, GOODS.length)]);
		Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(id);
		return new ItemStack(item).getHoverName();
	}

	// ---------------------------------------------------------------- the gesture

	/** A master or the Keeper is spoken to: goods handed over, a job paid, a new one set. True if anything was said or done. */
	static boolean talk(ServerPlayer player, Entity giver, boolean keeper) {
		Data data = of(player);
		long day = player.level().getServer().overworld().getGameTime() / DAY;
		if (data.day() != day) {
			data = new Data(data.jobs(), day, 0);
			player.setAttached(DATA, data);
		}
		boolean acted = false;
		// (J4) a job done is paid first, one at a time: the trick, and the TP with it
		for (Job job : data.jobs()) {
			if (job.done()) {
				pay(player, giver, job);
				return true;
			}
		}
		// (J3) a sparring job: he calls one of his pupils
		for (Job job : data.jobs()) {
			if (job.kind() == SPAR && job.personal() && giver instanceof net.minecraft.world.entity.LivingEntity master && ZFighterPupils.call(player, master)) {
				return true;
			}
		}
		// goods first (a job with a person: they're handed to that person, not to him)
		for (Job job : new ArrayList<>(data.jobs())) {
			if (job.kind() == DELIVER && !job.personal()) {
				int gave = take(player, GOODS[job.param()], job.need() - job.have());
				if (gave > 0) {
					acted = true;
					Job now = job.with(job.have() + gave);
					ZFighterTales.tell(player, giver, Component.translatable("jobs.jaymospowers.took", gave, item(job.param()), now.have(), now.need()));
					replace(player, job, now);
					if (now.done()) {
						pay(player, giver, now);
					}
				}
			}
		}
		if (acted) {
			return true;
		}
		data = of(player);
		if (data.jobs().size() >= MAX_JOBS || data.today() >= DAILY_CAP) {
			if (!data.jobs().isEmpty()) {
				ZFighterTales.tell(player, giver, Component.translatable("jobs.jaymospowers.busy", data.jobs().size()));
				return true;
			}
			return false;
		}
		Job job = roll(player, giver, data);
		if (job.kind() == ESCORT && !ZFighterEscorts.begin(player, giver, job.param())) {
			// nowhere to take anyone from here: a fight job instead
			job = new Job(FOES, 0, FOES_MIN + player.level().getRandom().nextInt(FOES_MAX - FOES_MIN + 1), 0, job.giver());
		}
		if (!keeper) {
			// (J1-J3) a master's job has a place and a person
			job = ZFighterJobs.dress(player, giver, job);
		}
		List<Job> next = new ArrayList<>(data.jobs());
		next.add(job);
		player.setAttached(DATA, new Data(List.copyOf(next), data.day(), data.today()));
		ZFighterTales.tell(player, giver, ZFighterJobs.setLine(job));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.2F);
		return true;
	}

	/** A new job, never the same as one he already holds. */
	private static Job roll(ServerPlayer player, Entity giver, Data data) {
		var random = player.level().getRandom();
		String name = giver.getDisplayName().getString();
		for (int tries = 0; ; tries++) {
			int kind = random.nextInt(KINDS);
			Job job;
			if (kind == DELIVER) {
				int goods = random.nextInt(GOODS.length);
				job = new Job(DELIVER, goods, Math.max(1, GOODS_COUNT[goods] - random.nextInt(Math.max(1, GOODS_COUNT[goods] / 4))), 0, name);
			} else if (kind == ESCORT) {
				if (!ZFighterEscorts.available(player)) {
					continue;
				}
				job = new Job(ESCORT, random.nextInt(ZFighterEscorts.VARIANTS), 1, 0, name);
			} else if (kind == SPAR) {
				job = new Job(SPAR, 0, SPAR_MIN + random.nextInt(SPAR_MAX - SPAR_MIN + 1), 0, name);
			} else {
				job = new Job(FOES, 0, FOES_MIN + random.nextInt(FOES_MAX - FOES_MIN + 1), 0, name);
			}
			boolean twin = false;
			for (Job held : data.jobs()) {
				twin |= held.kind() == job.kind() && held.param() == job.param();
			}
			if (!twin || tries > 8) {
				return job;
			}
		}
	}

	static int take(ServerPlayer player, String id, int want) {
		int taken = 0;
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize() && taken < want; i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && id.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())) {
				int n = Math.min(want - taken, stack.getCount());
				stack.shrink(n);
				taken += n;
			}
		}
		return taken;
	}

	/** Gives up job {@code index} (from the Story screen). */
	static void abandon(ServerPlayer player, int index) {
		Data data = of(player);
		if (index < 0 || index >= data.jobs().size()) {
			return;
		}
		List<Job> next = new ArrayList<>(data.jobs());
		Job gone = next.remove(index);
		if (gone.kind() == ESCORT) {
			ZFighterEscorts.abandon(player);
		}
		player.setAttached(DATA, new Data(List.copyOf(next), data.day(), data.today()));
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_job_dropped", describe(gone)).withStyle(ChatFormatting.GRAY));
	}

	// ---------------------------------------------------------------- progress

	/** {@code player} (or a party member beside him) has defeated a hostile creature: it counts for every foes job. */
	static void foeFell(ServerPlayer player) {
		for (Job job : new ArrayList<>(of(player).jobs())) {
			if (job.kind() == FOES && job.trouble() < 0 && !job.done()) {
				advance(player, job);
			}
		}
	}

	/** {@code owner} won a bout against the Sparring Dummy (the party members beside him are credited too). */
	static void sparWon(ServerPlayer owner) {
		for (ServerPlayer player : ZFighterSagas.neighbours(owner)) {
			for (Job job : new ArrayList<>(of(player).jobs())) {
				if (job.kind() == SPAR && !job.personal() && !job.done()) {
					advance(player, job);
				}
			}
		}
	}

	/** (J3) {@code player} beat one of a master's pupils: their sparring job counts it. */
	static void pupilBeaten(ServerPlayer player) {
		for (Job job : new ArrayList<>(of(player).jobs())) {
			if (job.kind() == SPAR && job.personal() && !job.done()) {
				advance(player, job);
				return;
			}
		}
	}

	private static void advance(ServerPlayer player, Job job) {
		Job now = job.with(job.have() + 1);
		replace(player, job, now);
		if (now.done()) {
			finished(player, now);
		} else if (now.have() % 4 == 0 || now.need() - now.have() <= 2) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.zfighter_job_progress", describe(now), now.have(), now.need())
				.withStyle(ChatFormatting.AQUA));
		}
	}

	/** The escort under way ended ({@link ZFighterEscorts}): done, its job pays; failed, it goes. */
	static void escortEnded(ServerPlayer player, boolean done) {
		for (Job job : new ArrayList<>(of(player).jobs())) {
			if (job.kind() == ESCORT) {
				if (done) {
					advance(player, job);
				} else {
					Data data = of(player);
					List<Job> next = new ArrayList<>(data.jobs());
					next.remove(job);
					player.setAttached(DATA, new Data(List.copyOf(next), data.day(), data.today()));
				}
				return;
			}
		}
	}

	static void replace(ServerPlayer player, Job old, Job now) {
		Data data = of(player);
		List<Job> next = new ArrayList<>(data.jobs());
		int at = next.indexOf(old);
		if (at >= 0) {
			next.set(at, now);
			player.setAttached(DATA, new Data(List.copyOf(next), data.day(), data.today()));
		}
	}

	/**
	 * The job is done (its count is in): it waits to be paid at a master. A job with a person has had its ending already,
	 * where it happened; any other is told by a word on the screen.
	 */
	static void finished(ServerPlayer player, Job job) {
		if (!job.personal()) {
			player.sendOverlayMessage(Component.translatable("jobs.jaymospowers.done", describe(job.with(0))).withStyle(ChatFormatting.AQUA));
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 1.6F);
	}

	/**
	 * (J4) {@code giver} pays for a job done: it goes, he shows a trick and the TP comes with it. A timed run that went
	 * cold pays half and teaches nothing. The kingdom's reputation comes now only for a job with nobody to thank you
	 * (else from the person you helped, later: {@link ZFighterJobs#thank}).
	 */
	private static void pay(ServerPlayer player, Entity giver, Job job) {
		Data data = of(player);
		List<Job> next = new ArrayList<>(data.jobs());
		next.remove(job);
		player.setAttached(DATA, new Data(List.copyOf(next), data.day(), data.today() + 1));
		int tp = switch (job.kind()) {
			case DELIVER -> 50 + GOODS_TP[job.param()] * job.need();
			case SPAR -> SPAR_TP * job.need();
			case ESCORT -> ESCORT_TP;
			default -> job.trouble() >= 0 ? FOES_BASE_TP + FOES_TP * TROUBLE_WORTH : FOES_BASE_TP + FOES_TP * job.need();
		};
		boolean cold = job.has(COLD);
		if (cold) {
			tp /= 2;
		}
		ZFighterTraining.grant(player, tp);
		// (L1) a job done, for the Keeper's next blessing
		ZFighterBlessing.deed(player, "job");
		// (Awakening pick) any quest done gives a power trial's swap back
		com.jaymospowers.core.trials.PowerTrials.questDone(player);
		Component trick = !cold && giver instanceof net.minecraft.world.entity.LivingEntity master ? ZFighterTricks.show(player, master) : null;
		ZFighterTales.tell(player, giver, trick != null ? Component.translatable("jobs.jaymospowers.paid.trick", trick)
			: Component.translatable(cold ? "jobs.jaymospowers.paid.cold" : "jobs.jaymospowers.paid"));
		player.sendOverlayMessage(Component.translatable("jobs.jaymospowers.tp", tp).withStyle(ChatFormatting.GOLD));
		if (player.level().getRandom().nextInt(BEAN_ONE_IN) == 0) {
			ZFighterSagas.give(player, new ItemStack(ZFighterItems.HERMIT_BEAN));
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.6F);
		if (ZFighterKingdoms.present() && !(job.personal() && job.town() >= 0 && job.kind() != SPAR)) {
			// his name with the nearest kingdom goes up a little
			ZFighterKingdoms.Settlement nearest = null;
			double best = Double.MAX_VALUE;
			for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(player.level().getServer())) {
				double d = s.seat().distSqr(player.blockPosition());
				if (s.realm() && d < best && d < REPUTATION_RANGE * REPUTATION_RANGE) {
					best = d;
					nearest = s;
				}
			}
			if (nearest != null) {
				ZFighterKingdoms.changeReputation(player, nearest, REPUTATION);
			}
		}
	}
}
