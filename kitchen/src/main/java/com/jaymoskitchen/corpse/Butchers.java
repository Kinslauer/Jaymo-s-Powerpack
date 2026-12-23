package com.jaymoskitchen.corpse;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.KingdomsMoney;
import com.jaymoskitchen.net.Payloads;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.4.32) Butcher villagers (vanilla's and MCA's) butcher passive animals for you, for emeralds. Bring one a body (in
 * your arms or your pocket, or dragged up to them) and right-click them: a screen shows what it costs. Pay, and they take the body, walk out
 * back (to a butcher block nearby, or somewhere out of the way behind their smoker), chop it up, and walk back to hand
 * you the cuts. Each butcher has a skill of their own, from about what you'd get on a butcher block up to three times
 * that, and it has nothing to do with their price or trade level: you only know how good one is once you've heard it in
 * gossip ({@link #gossip}, which Jaymo's Kingdoms' townsfolk tell), or, if you're experienced with butchering yourself
 * ({@link #setExperienced}), from the cuts they hand you.
 */
public final class Butchers {
	/** A butcher's skill, fixed for each one: anywhere between these, evenly spread. */
	private static final float MIN_SKILL = 1.0F, MAX_SKILL = 3.0F;
	/**
	 * Silver coins per job (before 0.5.53: emeralds, one for one) for a small body and for a big carcass (a cow, a horse), times what this butcher thinks they're
	 * worth (1x to {@code MAX_ASKING}x, their own, unrelated to how good they are).
	 */
	private static final float PRICE_SMALL = 1.0F, PRICE_BIG = 2.0F;
	private static final float MAX_ASKING = 3.0F;
	/** A heart of liking takes this share off the price, down to this share of it; dislike puts it up to this share. */
	static final float LIKED_OFF_PER_HEART = 0.005F, LIKED_LEAST = 0.5F, DISLIKED_MOST = 1.5F;
	/** Gossip: butchers within this of whoever's talking are their own village's; further, up to the next, word travels. */
	private static final double LOCAL_RADIUS = 64.0;
	private static final double FAR_RADIUS = 3000.0;
	/** How close you must stand to strike the deal. */
	private static final double DEAL_REACH_SQ = 6.0 * 6.0;
	/** Out back: a butcher block within this many blocks, or else a spot this far from his smoker, away from you. */
	private static final int BLOCK_SEARCH = 14;
	private static final int[] OUT_BACK_DISTANCES = {9, 7, 12, 5};
	private static final int[] OUT_BACK_ANGLES = {0, 35, -35, 70, -70, 110, -110, 180};
	/** Walking speed (of his usual), how close is there, and how long he tries before making do where he stands. */
	private static final float WALK_SPEED = 0.6F;
	private static final int ARRIVED = 2;
	private static final int NUDGE_EVERY = 40;
	private static final int OUT_TICKS = 600;
	/** The chopping: this long, a cleaver stroke every so often. */
	private static final int CHOP_TICKS = 100;
	private static final int CHOP_EVERY = 16;
	/** (0.5.51) Worked on a meat hook: it's bled out first, so it takes this long. */
	private static final int HOOK_CHOP_TICKS = 300;
	/** Coming back: hands them over this close; gives up following after this long and waits for you to come by. */
	private static final double HAND_OVER_SQ = 2.5 * 2.5;
	private static final int BACK_TICKS = 900;
	/** Waiting with your cuts: comes over when you're this close again. */
	private static final double NOTICE_SQ = 20.0 * 20.0;

	private static final int OUT = 0, CHOP = 1, BACK = 2, WAIT = 3;

	/**
	 * Work for the town (Andy's "villagers visibly doing their jobs", row 4): in working hours a butcher with a free meat
	 * hook near their workstation fetches a carcass lying about (the herd's surplus a farmer killed, anything not a
	 * player's kill), hangs it, and works it with the hook's own steps through the day: bled, head off, skinned, gutted,
	 * three cuts. What comes off goes to the town's stores ({@link #setStock}), else a chest by the hook.
	 */
	private static final UUID TOWN = new UUID(0L, 0L);
	private static final int FETCH = 4, DRESS = 5;
	/** A villager's working hours (vanilla's schedule), in ticks of the day. */
	private static final long WORK_FROM = 2000L, WORK_TO = 9000L;
	/** How often idle butchers near players look for town work, and how far from a player. */
	private static final int LOOK_EVERY = 100;
	private static final double LOOK_RADIUS = 64.0;
	/** A carcass this close to the hook is the town's to fetch. */
	private static final int FETCH_REACH = 20;
	/** Picked up from this close; after this long, from over a pen's fence; then given up on. */
	private static final double TAKE_UP_SQ = 2.5 * 2.5, OVER_FENCE_SQ = 5.0 * 5.0;
	private static final int FETCH_TICKS = 600;
	/**
	 * A step of the hook's work this often (the first soon after it's hung), a stroke of the blade in between: about ten
	 * steps fill a working day. Given up on after this long.
	 */
	private static final int DRESS_EVERY = 600, DRESS_FIRST = 60;
	private static final int DRESS_STROKE_EVERY = 60;
	private static final int DRESS_TICKS = 12000;
	/** A chest this close to the hook takes what the town's stores don't. */
	private static final int STORE_REACH = 4;
	/** Marks the blade put in a butcher's hand for the hook's work, so only that is taken back. */
	private static final String WORK_MARK = "jaymoskitchen_work";
	/** Carcasses a butcher couldn't get to (fenced in, out of reach), and the block each lay on: left until moved. */
	private static final java.util.Map<UUID, BlockPos> UNREACHABLE = new java.util.HashMap<>();
	/** Where the cuts of town work go (Jaymo's Kingdoms sets this by reflection: the butcher's town's stores). */
	private static java.util.function.@Nullable BiFunction<Villager, ItemStack, ItemStack> stock;

	/** One job: whose body it was, the cuts (worked out when the deal was struck), and how far along it is. */
	public record Job(UUID owner, List<ItemStackTemplate> cuts, float skill, int phase, BlockPos spot, int ticks, Optional<UUID> body) {
		public static final Codec<Job> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Job::owner),
			ItemStackTemplate.CODEC.listOf().fieldOf("cuts").forGetter(Job::cuts),
			Codec.FLOAT.fieldOf("skill").forGetter(Job::skill),
			Codec.INT.fieldOf("phase").forGetter(Job::phase),
			BlockPos.CODEC.fieldOf("spot").forGetter(Job::spot),
			Codec.INT.fieldOf("ticks").forGetter(Job::ticks),
			UUIDUtil.CODEC.optionalFieldOf("body").forGetter(Job::body)
		).apply(i, Job::new));

		Job next(int phase) {
			return new Job(owner, cuts, skill, phase, spot, 0, body);
		}

		Job tick() {
			return new Job(owner, cuts, skill, phase, spot, ticks + 1, body);
		}
	}

	/** The job a butcher is on, saved with him (so a restart mid-job doesn't lose your cuts). Server only. */
	public static final AttachmentType<Job> JOB = AttachmentRegistry.create(JaymosKitchen.id("butcher_job"),
		builder -> builder.persistent(Job.CODEC));

	/** The butchers a player has heard about or seen at work (so the screen tells them how good they are). Kept for life. */
	public static final AttachmentType<List<UUID>> KNOWN = AttachmentRegistry.create(JaymosKitchen.id("known_butchers"),
		builder -> builder.persistent(UUIDUtil.CODEC.listOf()).copyOnDeath());

	/** Where a butcher was last seen, and by what name, for gossip about far-off butchers. */
	public record Seen(String name, BlockPos pos) {
		public static final Codec<Seen> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("name").forGetter(Seen::name),
			BlockPos.CODEC.fieldOf("pos").forGetter(Seen::pos)
		).apply(i, Seen::new));
	}

	/** Every butcher this dimension has seen loaded (by villager id), saved with the level. */
	public static final AttachmentType<Map<String, Seen>> LEDGER = AttachmentRegistry.create(JaymosKitchen.id("butcher_ledger"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Seen.CODEC)));

	/** Who is experienced with butchering (and so judges a butcher's skill from their cuts). Nobody, unless a mod says. */
	private static java.util.function.Predicate<Player> EXPERIENCED = player -> false;

	/** Butchers on a job in loaded chunks. */
	private static final Set<Villager> BUSY = new HashSet<>();

	private Butchers() {
	}

	/** A carcass a butcher couldn't get to, still lying where he gave up on it (moved since: it's tried again). */
	private static boolean unreachable(CorpseEntity c) {
		BlockPos at = UNREACHABLE.get(c.getUUID());
		if (at == null) {
			return false;
		}
		if (at.equals(c.blockPosition())) {
			return true;
		}
		UNREACHABLE.remove(c.getUUID());
		return false;
	}

	public static void register() {
		if (!com.jaymoskitchen.butchery.Butchery.on()) {
			// (Vanilla+: no butchering, so no butcher villagers taking bodies either)
			return;
		}
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> UNREACHABLE.clear());
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof CorpseEntity && entity.isRemoved() && entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()) {
				UNREACHABLE.remove(entity.getUUID());
			}
		});
		UseEntityCallback.EVENT.register(Butchers::onUse);
		ServerTickEvents.END_SERVER_TICK.register(Butchers::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager villager && villager.hasAttached(JOB)) {
				BUSY.add(villager);
			}
			if (isButcher(entity)) {
				note(level, (Villager) entity);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager villager && villager.level() instanceof ServerLevel level) {
				Job job = villager.getAttached(JOB);
				if (job != null) {
					// the cuts were paid for: they're left where he fell (and the body, being his work now, with him)
					for (ItemStack cut : stacks(job)) {
						villager.spawnAtLocation(level, cut, 0.5F);
					}
					if (!job.owner().equals(TOWN)) {
						discardBody(level, job);
					}
					// (the town's carcass stays where it is, on the hook or where he fell)
					putBlade(villager, null);
					villager.removeAttached(JOB);
				}
				forget(level, villager);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Payloads.ButcherDeal.TYPE, (payload, ctx) -> deal(ctx.player(), payload.villager()));
	}

	/** A grown villager whose trade is butchering (vanilla's butcher; MCA's villagers share the profession). */
	public static boolean isButcher(Entity entity) {
		return com.jaymoskitchen.butchery.Butchery.on() && entity instanceof Villager villager && !villager.isBaby()
			&& villager.getVillagerData().profession().is(VillagerProfession.BUTCHER);
	}

	/** How much more a butcher gets out of a body than you would on a block: 1x to 3x, born with it. */
	public static float skill(UUID butcher) {
		return MIN_SKILL + traits(butcher).nextFloat() * (MAX_SKILL - MIN_SKILL);
	}

	public static float skill(Villager villager) {
		return skill(villager.getUUID());
	}

	/** What they ask for their work: their own idea of their worth, nothing to do with their skill. */
	private static float asking(UUID butcher) {
		java.util.Random traits = traits(butcher);
		traits.nextFloat();
		return 1.0F + traits.nextFloat() * (MAX_ASKING - 1.0F);
	}

	private static java.util.Random traits(UUID id) {
		return new java.util.Random(id.getMostSignificantBits() ^ id.getLeastSignificantBits() ^ 0x5DEECE66DL);
	}

	/** 0 (clumsy) to 4 (master), a fifth of butchers each, for the screen and for gossip. */
	public static int tier(float skill) {
		return Mth.clamp((int) ((skill - MIN_SKILL) / ((MAX_SKILL - MIN_SKILL) / 5.0F)), 0, 4);
	}

	public static int price(Villager butcher, boolean big) {
		return Math.max(1, Math.round(asking(butcher.getUUID()) * (big ? PRICE_BIG : PRICE_SMALL)));
	}

	/**
	 * Andy's leather picks: what {@code butcher} asks {@code player}, cheaper the better they like them, dearer the less
	 * ({@link #setLiking}: Jaymo's Kingdoms' hearts); without a liking it's their own price.
	 */
	public static int price(Villager butcher, boolean big, Player player) {
		int hearts = LIKING == null ? 0 : LIKING.applyAsInt(butcher, player);
		float share = Mth.clamp(1.0F - hearts * LIKED_OFF_PER_HEART, LIKED_LEAST, DISLIKED_MOST);
		return Math.max(1, Math.round(asking(butcher.getUUID()) * (big ? PRICE_BIG : PRICE_SMALL) * share));
	}

	/** How much {@code butcher} likes {@code player} (hearts), from Jaymo's Kingdoms; null without it. */
	private static java.util.function.@Nullable ToIntBiFunction<Villager, Player> LIKING;

	/** For Jaymo's Kingdoms (by reflection): how much a butcher likes a player, in MCA hearts. */
	public static void setLiking(java.util.function.ToIntBiFunction<Villager, Player> liking) {
		LIKING = liking;
	}

	/**
	 * (0.4.32) For Jaymo's Kingdoms' skill tree (by reflection): who counts as experienced with butchering (the first
	 * Survival perk). They tell a butcher's skill from the cuts handed back after a job, and know that butcher from then on.
	 */
	public static void setExperienced(java.util.function.Predicate<Player> experienced) {
		EXPERIENCED = experienced;
	}

	/**
	 * For Jaymo's Kingdoms (by reflection): where a butcher's town work goes. {@code into} takes the butcher and a stack and
	 * returns what didn't fit (that goes in a chest by the hook, or at their feet).
	 */
	public static void setStock(java.util.function.BiFunction<Villager, ItemStack, ItemStack> into) {
		stock = into;
	}

	/** Whether {@code entity} is a butcher at a job just now (a customer's or the town's). */
	public static boolean butchering(Entity entity) {
		return entity instanceof Villager villager && villager.hasAttached(JOB);
	}

	/**
	 * For Jaymo's Kingdoms (by reflection): whether a carcass left at {@code at} now would be fetched and worked on a hook,
	 * that is, it's working hours and a butcher nearby has a free meat hook within reach of it.
	 */
	public static boolean wantsCarcass(ServerLevel level, BlockPos at) {
		if (!workingHours(level)) {
			return false;
		}
		for (Villager butcher : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(at).inflate(FETCH_REACH + BLOCK_SEARCH),
			v -> isButcher(v) && v.isAlive())) {
			BlockPos hook = freeHook(level, butcher);
			if (hook != null && hook.closerThan(at, FETCH_REACH)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code player} has heard how good this butcher is (or seen for themselves). */
	public static boolean knows(Player player, UUID butcher) {
		return player.getAttachedOrElse(KNOWN, List.of()).contains(butcher);
	}

	private static void learn(Player player, UUID butcher) {
		List<UUID> known = player.getAttachedOrElse(KNOWN, List.of());
		if (!known.contains(butcher)) {
			List<UUID> more = new ArrayList<>(known);
			more.add(butcher);
			player.setAttached(KNOWN, more);
		}
	}

	private static void note(ServerLevel level, Villager butcher) {
		Map<String, Seen> ledger = level.getAttachedOrElse(LEDGER, Map.of());
		String id = butcher.getUUID().toString();
		Seen seen = new Seen(butcher.getDisplayName().getString(), butcher.blockPosition());
		Seen was = ledger.get(id);
		if (was == null || !was.name().equals(seen.name()) || !was.pos().closerThan(seen.pos(), 16.0)) {
			Map<String, Seen> more = new HashMap<>(ledger);
			more.put(id, seen);
			level.setAttached(LEDGER, more);
		}
	}

	private static void forget(ServerLevel level, Villager villager) {
		Map<String, Seen> ledger = level.getAttachedOrElse(LEDGER, Map.of());
		if (ledger.containsKey(villager.getUUID().toString())) {
			Map<String, Seen> less = new HashMap<>(ledger);
			less.remove(villager.getUUID().toString());
			level.setAttached(LEDGER, less);
		}
	}

	/**
	 * A bit of gossip about a butcher, for {@code listener} from {@code speaker} (Jaymo's Kingdoms' townsfolk call this, by
	 * reflection): trash talk or praise for one of their own village's butchers, or word of a master far off, or of one to
	 * steer clear of. The listener knows that butcher's skill from then on. Ones they haven't heard of come first. Null if
	 * there's nothing to tell.
	 */
	public static @Nullable Component gossip(ServerPlayer listener, Entity speaker) {
		if (!(speaker.level() instanceof ServerLevel level)) {
			return null;
		}
		List<UUID> local = new ArrayList<>();
		for (Villager butcher : level.getEntitiesOfClass(Villager.class, speaker.getBoundingBox().inflate(LOCAL_RADIUS),
			v -> v != speaker && isButcher(v) && v.isAlive())) {
			note(level, butcher);
			local.add(butcher.getUUID());
		}
		Map<String, Seen> ledger = level.getAttachedOrElse(LEDGER, Map.of());
		List<UUID> far = new ArrayList<>();
		for (Map.Entry<String, Seen> entry : ledger.entrySet()) {
			UUID id = UUID.fromString(entry.getKey());
			double d = Math.sqrt(entry.getValue().pos().distSqr(speaker.blockPosition()));
			int tier = tier(skill(id));
			// only the best and the worst are talked about far from home
			if (d > LOCAL_RADIUS && d <= FAR_RADIUS && !local.contains(id) && (tier <= 1 || tier >= 3)) {
				far.add(id);
			}
		}
		List<UUID> fresh = new ArrayList<>(local);
		fresh.addAll(far);
		fresh.removeIf(id -> knows(listener, id));
		List<UUID> pool = fresh.isEmpty() ? local : fresh;
		if (pool.isEmpty()) {
			return null;
		}
		UUID chosen = pool.get(speaker.getRandom().nextInt(pool.size()));
		learn(listener, chosen);
		int tier = tier(skill(chosen));
		int variant = speaker.getRandom().nextInt(2);
		if (local.contains(chosen) && level.getEntity(chosen) instanceof Villager butcher) {
			return Component.translatable("gossip.jaymoskitchen.butcher.local." + tier + "." + variant, butcher.getDisplayName());
		}
		Seen seen = ledger.get(chosen.toString());
		if (seen == null) {
			return null;
		}
		Vec3 off = Vec3.atCenterOf(seen.pos()).subtract(speaker.position());
		int blocks = Math.max(100, (int) Math.round(off.horizontalDistance() / 100.0) * 100);
		Component way = Component.translatable("gossip.jaymoskitchen.dir." + compass(off));
		return Component.translatable("gossip.jaymoskitchen.butcher.far." + (tier >= 3 ? "good" : "bad") + "." + variant,
			seen.name(), blocks, way);
	}

	/** n, ne, e, se, s, sw, w or nw, for a horizontal offset (north is -z). */
	private static String compass(Vec3 off) {
		String[] points = {"s", "sw", "w", "nw", "n", "ne", "e", "se"};
		double degrees = Math.toDegrees(Math.atan2(-off.x, off.z));
		return points[Math.floorMod((int) Math.round(degrees / 45.0), 8)];
	}

	/** Right-clicking a butcher with a body on you opens the deal; going back to one holding your cuts collects them. */
	private static InteractionResult onUse(Player player, net.minecraft.world.level.Level level, InteractionHand hand, Entity entity,
		net.minecraft.world.phys.@Nullable EntityHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !isButcher(entity)) {
			return InteractionResult.PASS;
		}
		Villager butcher = (Villager) entity;
		ItemStack held = player.getMainHandItem();
		// (leather picks) a carcass dragged up to them counts as brought, as one in your arms does
		boolean carrying = CorpseEntity.carriedBy(player) != null || CorpseEntity.draggedBy(player) != null;
		boolean pocketed = held.is(Corpses.CORPSE_ITEM) && held.has(Corpses.CORPSE_DATA);
		if (level.isClientSide()) {
			// the job lives on the server, so the client can't tell a pickup from a trade: only a body on you is ours
			return carrying || pocketed ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		ServerLevel server = (ServerLevel) level;
		Job job = butcher.getAttached(JOB);
		if (job != null && job.owner().equals(player.getUUID()) && (job.phase() == BACK || job.phase() == WAIT)) {
			handOver(server, butcher, job, player);
			return InteractionResult.SUCCESS_SERVER;
		}
		if (!carrying && !pocketed) {
			return InteractionResult.PASS;
		}
		if (job != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.butcher.busy", butcher.getDisplayName()));
			return InteractionResult.SUCCESS_SERVER;
		}
		CorpseEntity body = offered(server, player);
		if (body == null) {
			return InteractionResult.SUCCESS_SERVER;
		}
		if (!body.isButcherable()) {
			butcher.playSound(SoundEvents.VILLAGER_NO);
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.butcher.wont", butcher.getDisplayName()));
			return InteractionResult.SUCCESS_SERVER;
		}
		note(server, butcher);
		boolean known = knows(player, butcher.getUUID());
		float skill = skill(butcher);
		EntityType<?> type = body.sourceType();
		Component what = type != null ? type.getDescription() : Component.translatable("message.jaymoskitchen.butcher.carcass");
		// how good they are stays hidden until you've heard (or seen)
		// (0.5.56) the price is made here, in the coin of the land, with one of that coin to draw beside it
		ServerPlayer payer = (ServerPlayer) player;
		long cost = KingdomsMoney.worth(price(butcher, body.isBigCarcass(), player));
		ServerPlayNetworking.send(payer, new Payloads.OpenButcher(butcher.getId(), butcher.getDisplayName(), what,
			known ? skill : 0.0F, known ? tier(skill) : -1, KingdomsMoney.text(payer, cost), KingdomsMoney.icon(payer), cost,
			// (0.5.56) 'have' is the cost when the same rule the charge uses would take it (foreign coin at the going rate), else nothing
			KingdomsMoney.canPay(payer, cost) ? cost : 0L));
		return InteractionResult.SUCCESS_SERVER;
	}

	/**
	 * The body the player is offering: the one in their arms, or (not yet in the world) the one in the bag in their hand.
	 * Null if there's none.
	 */
	private static @Nullable CorpseEntity offered(ServerLevel level, Player player) {
		CorpseEntity carried = CorpseEntity.carriedBy(player);
		if (carried != null) {
			return carried;
		}
		CorpseEntity dragged = CorpseEntity.draggedBy(player);
		if (dragged != null) {
			return dragged;
		}
		ItemStack held = player.getMainHandItem();
		CorpseData data = held.is(Corpses.CORPSE_ITEM) ? held.get(Corpses.CORPSE_DATA) : null;
		if (data == null) {
			return null;
		}
		CorpseEntity body = new CorpseEntity(Corpses.CORPSE, level);
		body.restore(data);
		return body;
	}

	/** The player said yes on the screen: check it all again, take the coins and the body, and send him out back. */
	private static void deal(ServerPlayer player, int villagerId) {
		ServerLevel level = player.level();
		if (!(level.getEntity(villagerId) instanceof Villager butcher) || !isButcher(butcher) || !butcher.isAlive()
			|| butcher.hasAttached(JOB) || butcher.distanceToSqr(player) > DEAL_REACH_SQ) {
			return;
		}
		CorpseEntity dragged = CorpseEntity.draggedBy(player);
		boolean fromBag = CorpseEntity.carriedBy(player) == null && dragged == null;
		CorpseEntity body = offered(level, player);
		if (body == null || !body.isButcherable()) {
			return;
		}
		float skill = skill(butcher);
		int price = price(butcher, body.isBigCarcass(), player);
		// (0.5.56) paid in the coin of the land through Jaymo's Kingdoms' money (purses and bundles count; emeralds without Kingdoms)
		long cost = KingdomsMoney.worth(price);
		if (!KingdomsMoney.charge(player, cost)) {
			butcher.playSound(SoundEvents.VILLAGER_NO);
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.butcher.cant_pay", KingdomsMoney.text(player, cost)));
			return;
		}

		// the body changes hands: from your arms (or your drag) to his, or out of the bag and into his arms
		if (dragged == body) {
			body.stopDrag();
		}
		if (fromBag) {
			player.getMainHandItem().consume(1, player);
			body.snapTo(butcher.getX(), butcher.getY(), butcher.getZ(), butcher.getYRot(), 0.0F);
			level.addFreshEntity(body);
		}
		body.handTo(butcher);

		List<ItemStackTemplate> cuts = new ArrayList<>();
		for (ItemStack drop : body.butcheredDrops()) {
			int count = scaled(drop.getCount(), skill, butcher);
			while (count > 0) {
				int n = Math.min(count, drop.getMaxStackSize());
				cuts.add(ItemStackTemplate.fromNonEmptyStack(drop.copyWithCount(n)));
				count -= n;
			}
		}
		butcher.setAttached(JOB, new Job(player.getUUID(), cuts, skill, OUT, outBack(level, butcher, player), 0, Optional.of(body.getUUID())));
		BUSY.add(butcher);
		butcher.playSound(SoundEvents.VILLAGER_YES);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 1.0F, 0.9F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.butcher.taken", butcher.getDisplayName()));
	}

	/** {@code count} times the skill, the fraction left over a chance at one more. */
	private static int scaled(int count, float skill, Villager butcher) {
		float exact = count * skill;
		int whole = (int) exact;
		return whole + (butcher.getRandom().nextFloat() < exact - whole ? 1 : 0);
	}

	/**
	 * Where he goes to do it: a butcher block nearby if there is one he can reach, otherwise somewhere out of the way on
	 * the far side of his smoker (or of him, if he has none) from you. Where he stands, if there's nowhere better.
	 */
	private static BlockPos outBack(ServerLevel level, Villager butcher, Player player) {
		BlockPos home = butcher.blockPosition();
		// (0.5.51) a meat hook near his shop first: he hangs it there and works it (and its blood runs into the grate)
		BlockPos hookSpot = null;
		for (BlockPos pos : BlockPos.betweenClosed(home.offset(-BLOCK_SEARCH, -4, -BLOCK_SEARCH), home.offset(BLOCK_SEARCH, 4, BLOCK_SEARCH))) {
			if (com.jaymoskitchen.butchery.Butchery.isHook(level.getBlockState(pos))) {
				BlockPos stand = beside(level, pos);
				if (stand != null && (hookSpot == null || stand.distSqr(home) < hookSpot.distSqr(home)) && reachable(butcher, stand, 1)) {
					hookSpot = stand;
				}
			}
		}
		if (hookSpot != null) {
			return hookSpot;
		}
		BlockPos block = null;
		for (BlockPos pos : BlockPos.betweenClosed(home.offset(-BLOCK_SEARCH, -4, -BLOCK_SEARCH), home.offset(BLOCK_SEARCH, 4, BLOCK_SEARCH))) {
			if (Corpses.isButcherBlock(level.getBlockState(pos)) && (block == null || pos.distSqr(home) < block.distSqr(home))) {
				block = pos.immutable();
			}
		}
		if (block != null && reachable(butcher, block, ARRIVED)) {
			return block;
		}

		BlockPos anchor = butcher.getBrain().getMemory(MemoryModuleType.JOB_SITE)
			.filter(site -> site.dimension() == level.dimension() && site.pos().closerThan(home, 32.0))
			.map(GlobalPos::pos).orElse(home);
		Vec3 away = Vec3.atBottomCenterOf(anchor).subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 0.01) {
			away = Vec3.directionFromRotation(0.0F, butcher.getYRot());
		}
		away = away.normalize();
		for (int distance : OUT_BACK_DISTANCES) {
			for (int angle : OUT_BACK_ANGLES) {
				Vec3 dir = away.yRot(angle * Mth.DEG_TO_RAD);
				int x = Mth.floor(anchor.getX() + 0.5 + dir.x * distance);
				int z = Mth.floor(anchor.getZ() + 0.5 + dir.z * distance);
				for (int dy : new int[] {0, 1, -1, 2, -2, 3, -3}) {
					BlockPos spot = new BlockPos(x, anchor.getY() + dy, z);
					if (standable(level, spot) && reachable(butcher, spot, 1)) {
						return spot;
					}
				}
			}
		}
		return home;
	}

	/** (0.5.51) A spot to stand at a meat hook to work what hangs on it: beside where it hangs, on the ground. */
	private static @Nullable BlockPos beside(ServerLevel level, BlockPos hook) {
		for (int down = 1; down <= 3; down++) {
			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos spot = hook.below(down).relative(side);
				if (standable(level, spot)) {
					return spot;
				}
			}
		}
		return null;
	}

	/** (0.5.51) The meat hook he stands by at {@code spot}, if he chose one. */
	private static @Nullable BlockPos hookBy(ServerLevel level, BlockPos spot) {
		for (BlockPos pos : BlockPos.betweenClosed(spot.offset(-1, 0, -1), spot.offset(1, 3, 1))) {
			if (com.jaymoskitchen.butchery.Butchery.isHook(level.getBlockState(pos))) {
				return pos.immutable();
			}
		}
		return null;
	}

	private static boolean standable(ServerLevel level, BlockPos pos) {
		BlockState below = level.getBlockState(pos.below());
		return below.isFaceSturdy(level, pos.below(), Direction.UP)
			&& level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getFluidState(pos).isEmpty()
			&& level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
	}

	private static boolean reachable(Villager butcher, BlockPos pos, int within) {
		Path path = butcher.getNavigation().createPath(pos, within);
		return path != null && path.canReach();
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY == 0) {
			lookForWork(server);
		}
		if (BUSY.isEmpty()) {
			return;
		}
		for (Villager butcher : List.copyOf(BUSY)) {
			Job job = butcher.getAttached(JOB);
			if (butcher.isRemoved() || job == null || !(butcher.level() instanceof ServerLevel level)) {
				// unloaded (picked up again when it loads), dead, or done
				BUSY.remove(butcher);
				continue;
			}
			step(level, butcher, job.tick());
		}
	}

	private static void step(ServerLevel level, Villager butcher, Job job) {
		if (job.phase() != WAIT && butcher.isSleeping()) {
			butcher.stopSleeping();
		}
		CorpseEntity body = job.body().map(level::getEntity).filter(e -> e instanceof CorpseEntity).map(e -> (CorpseEntity) e).orElse(null);
		switch (job.phase()) {
			case OUT -> {
				if (body != null && body.carrier() != butcher) {
					// dropped on the way (or the world was reloaded): picked back up
					body.handTo(butcher);
				}
				walkTo(butcher, new WalkTarget(job.spot(), WALK_SPEED, ARRIVED));
				if (butcher.blockPosition().closerThan(job.spot(), ARRIVED + 1.0) || job.ticks() > OUT_TICKS) {
					job = job.next(CHOP);
					BlockPos hook = body != null ? hookBy(level, job.spot()) : null;
					if (hook != null && Hanging.hangable(body) && job.owner().equals(TOWN)) {
						// the town's: up on the hook, worked a step at a time through the day
						body.hangOn(hook);
						level.playSound(null, hook, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
						job = job.next(DRESS);
					} else if (hook != null && Hanging.hangable(body)) {
						// (0.5.51) up on the hook, bled as he works it
						body.hangOn(hook);
						body.startBleeding(HOOK_CHOP_TICKS);
					}
				}
			}
			case CHOP -> {
				butcher.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				butcher.getNavigation().stop();
				boolean hung = body != null && body.hook() != null;
				if (body != null && !hung && body.carrier() != butcher) {
					body.handTo(butcher);
				}
				if (hung) {
					butcher.getLookControl().setLookAt(body);
				}
				if (job.ticks() % CHOP_EVERY == 0) {
					butcher.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					Vec3 at = body != null ? body.position() : butcher.position();
					play(level, at, job.ticks() % (CHOP_EVERY * 2) == 0 ? SoundEvents.AXE_STRIP.value() : SoundEvents.VILLAGER_WORK_BUTCHER,
						0.8F + butcher.getRandom().nextFloat() * 0.3F);
					level.sendParticles(ParticleTypes.CRIT, at.x, at.y + 0.3, at.z, 6, 0.3, 0.1, 0.3, 0.1);
					if (body != null) {
						body.jolt(true);
					}
				}
				if (job.ticks() >= (hung ? HOOK_CHOP_TICKS : CHOP_TICKS)) {
					Vec3 at = body != null ? body.position() : butcher.position();
					level.sendParticles(ParticleTypes.CRIT, at.x, at.y + 0.3, at.z, 20, 0.4, 0.2, 0.4, 0.2);
					play(level, at, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F);
					if (job.owner().equals(TOWN)) {
						// (no hook to hang it on after all: chopped up the old way, for the town)
						List<ItemStack> cuts = new ArrayList<>();
						if (body != null) {
							for (ItemStack drop : body.butcheredDrops()) {
								cuts.add(drop.copyWithCount(scaled(drop.getCount(), job.skill(), butcher)));
							}
						}
						discardBody(level, job);
						store(level, butcher, job.spot(), cuts);
						endTownJob(butcher);
						return;
					}
					discardBody(level, job);
					job = new Job(job.owner(), job.cuts(), job.skill(), BACK, job.spot(), 0, Optional.empty());
				}
			}
			case FETCH -> {
				if (body == null || body.hook() != null || body.dragger() != null || body.carrier() != null && body.carrier() != butcher) {
					// gone, or someone else has it
					endTownJob(butcher);
					return;
				}
				walkTo(butcher, new WalkTarget(body.blockPosition(), WALK_SPEED, 1));
				double d = butcher.distanceToSqr(body);
				if (d <= TAKE_UP_SQ || job.ticks() > FETCH_TICKS && d <= OVER_FENCE_SQ) {
					body.handTo(butcher);
					job = job.next(OUT);
				} else if (job.ticks() > FETCH_TICKS) {
					UNREACHABLE.put(body.getUUID(), body.blockPosition());
					endTownJob(butcher);
					return;
				}
			}
			case DRESS -> {
				butcher.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				butcher.getNavigation().stop();
				if (body == null || body.isRemoved() || body.hook() == null || job.ticks() > DRESS_TICKS) {
					// done (the last cut takes it), taken down by someone, or left too long: what he has goes to the town
					store(level, butcher, job.spot(), stacks(job));
					endTownJob(butcher);
					return;
				}
				butcher.getLookControl().setLookAt(body);
				putBlade(butcher, Hanging.knifeNext(body) ? knife() : cleaver());
				boolean draining = body.butcherStage() == Hanging.BLEEDING;
				if (job.ticks() % DRESS_EVERY == DRESS_FIRST) {
					butcher.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					List<ItemStack> off = new ArrayList<>();
					boolean more = Hanging.dressStep(body, level, Math.round(job.skill()), off::add);
					List<ItemStackTemplate> cuts = new ArrayList<>(job.cuts());
					for (ItemStack stack : off) {
						if (!stack.isEmpty()) {
							cuts.add(ItemStackTemplate.fromNonEmptyStack(stack));
						}
					}
					job = new Job(job.owner(), cuts, job.skill(), DRESS, job.spot(), job.ticks(), more ? job.body() : Optional.empty());
				} else if (!draining && job.ticks() % DRESS_STROKE_EVERY == 0) {
					// working at it between steps: trimming, turning it on the hook
					butcher.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					if (butcher.getRandom().nextInt(3) == 0) {
						play(level, body.position(), SoundEvents.VILLAGER_WORK_BUTCHER, 0.9F + butcher.getRandom().nextFloat() * 0.2F);
					}
					body.jolt(false);
				}
			}
			case BACK -> {
				Player owner = level.getPlayerByUUID(job.owner());
				if (owner == null || !owner.isAlive() || owner.distanceToSqr(butcher) > NOTICE_SQ * 4.0 || job.ticks() > BACK_TICKS) {
					// gone off, or can't get to them: he hangs on to the cuts until they come by
					butcher.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
					job = job.next(WAIT);
				} else if (owner.distanceToSqr(butcher) <= HAND_OVER_SQ) {
					handOver(level, butcher, job, owner);
					return;
				} else {
					walkTo(butcher, new WalkTarget(owner, WALK_SPEED, 1));
				}
			}
			default -> {
				// waiting with the cuts, going about his day; comes over when they're back
				if (job.ticks() % 20 == 0) {
					Player owner = level.getPlayerByUUID(job.owner());
					if (owner != null && owner.isAlive() && owner.distanceToSqr(butcher) <= NOTICE_SQ) {
						job = job.next(BACK);
					}
				}
			}
		}
		butcher.setAttached(JOB, job);
	}

	private static boolean workingHours(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return t >= WORK_FROM && t < WORK_TO;
	}

	/** Idle butchers near players, in working hours, take up the town's work if there's a carcass and a free hook. */
	private static void lookForWork(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty() || !workingHours(level)) {
				continue;
			}
			Set<Villager> seen = new HashSet<>();
			for (ServerPlayer player : level.players()) {
				for (Villager butcher : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(LOOK_RADIUS),
					v -> isButcher(v) && v.isAlive() && !v.hasAttached(JOB) && !v.isSleeping() && v.getTradingPlayer() == null)) {
					if (seen.add(butcher)) {
						townWork(level, butcher);
					}
				}
			}
		}
	}

	private static void townWork(ServerLevel level, Villager butcher) {
		BlockPos hook = freeHook(level, butcher);
		if (hook == null) {
			return;
		}
		BlockPos stand = beside(level, hook);
		if (stand == null) {
			return;
		}
		Set<UUID> claimed = new HashSet<>();
		for (Villager other : BUSY) {
			Job job = other.getAttached(JOB);
			if (job != null) {
				job.body().ifPresent(claimed::add);
			}
		}
		CorpseEntity carcass = null;
		for (CorpseEntity c : level.getEntitiesOfClass(CorpseEntity.class, new net.minecraft.world.phys.AABB(hook).inflate(FETCH_REACH),
			c -> !c.isRemoved() && townCarcass(c) && !claimed.contains(c.getUUID()) && !unreachable(c))) {
			if (carcass == null || c.distanceToSqr(butcher) < carcass.distanceToSqr(butcher)) {
				carcass = c;
			}
		}
		if (carcass == null || !reachable(butcher, stand, 1)) {
			return;
		}
		butcher.setAttached(JOB, new Job(TOWN, List.of(), skill(butcher), FETCH, stand, 0, Optional.of(carcass.getUUID())));
		BUSY.add(butcher);
	}

	/** A carcass for the town: a passive animal's, fresh, hangable, lying loose, and not a player's kill. */
	private static boolean townCarcass(CorpseEntity c) {
		return c.isButcherable() && Hanging.hangable(c) && c.butcherStage() == Hanging.FRESH && !c.killedByPlayer()
			&& c.carrier() == null && c.dragger() == null && c.hook() == null;
	}

	/** The nearest meat hook to a butcher's workstation (within {@link #BLOCK_SEARCH}) with nothing on it or coming to it. */
	private static @Nullable BlockPos freeHook(ServerLevel level, Villager butcher) {
		BlockPos home = butcher.blockPosition();
		BlockPos site = butcher.getBrain().getMemory(MemoryModuleType.JOB_SITE)
			.filter(s -> s.dimension() == level.dimension() && s.pos().closerThan(home, 32.0))
			.map(GlobalPos::pos).orElse(home);
		Set<BlockPos> taken = new HashSet<>();
		for (Villager other : BUSY) {
			Job job = other.getAttached(JOB);
			if (job != null && other.level() == level) {
				BlockPos h = hookBy(level, job.spot());
				if (h != null) {
					taken.add(h);
				}
			}
		}
		BlockPos best = null;
		for (BlockPos pos : BlockPos.betweenClosed(site.offset(-BLOCK_SEARCH, -4, -BLOCK_SEARCH), site.offset(BLOCK_SEARCH, 4, BLOCK_SEARCH))) {
			if (com.jaymoskitchen.butchery.Butchery.isHook(level.getBlockState(pos)) && !taken.contains(pos)
				&& (best == null || pos.distSqr(site) < best.distSqr(site))) {
				BlockPos at = pos.immutable();
				if (level.getEntitiesOfClass(CorpseEntity.class, new net.minecraft.world.phys.AABB(at).inflate(3.0), c -> at.equals(c.hook())).isEmpty()) {
					best = at;
				}
			}
		}
		return best;
	}

	/** The town's cuts: into its stores, then a chest by the hook, then at the butcher's feet. */
	private static void store(ServerLevel level, Villager butcher, BlockPos spot, List<ItemStack> cuts) {
		BlockPos hook = hookBy(level, spot);
		BlockPos near = hook != null ? hook : spot;
		for (ItemStack cut : cuts) {
			ItemStack left = cut;
			if (stock != null && !left.isEmpty()) {
				left = stock.apply(butcher, left);
			}
			for (BlockPos pos : BlockPos.betweenClosed(near.offset(-STORE_REACH, -STORE_REACH, -STORE_REACH), near.offset(STORE_REACH, STORE_REACH, STORE_REACH))) {
				if (left.isEmpty()) {
					break;
				}
				if (level.getBlockEntity(pos) instanceof net.minecraft.world.Container chest
					&& !(level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity)) {
					left = into(chest, left);
				}
			}
			if (!left.isEmpty()) {
				butcher.spawnAtLocation(level, left, 0.5F);
			}
		}
		play(level, butcher.position(), SoundEvents.VILLAGER_WORK_BUTCHER, 1.0F);
	}

	/** Puts {@code stack} into {@code chest} (topping up like stacks, then empty slots); returns what didn't fit. */
	private static ItemStack into(net.minecraft.world.Container chest, ItemStack stack) {
		ItemStack left = stack.copy();
		for (int slot = 0; slot < chest.getContainerSize() && !left.isEmpty(); slot++) {
			ItemStack there = chest.getItem(slot);
			if (there.isEmpty() ? chest.canPlaceItem(slot, left) : ItemStack.isSameItemSameComponents(there, left)) {
				int room = Math.min(chest.getMaxStackSize(left), left.getMaxStackSize()) - there.getCount();
				int n = Math.min(room, left.getCount());
				if (n > 0) {
					if (there.isEmpty()) {
						chest.setItem(slot, left.split(n));
					} else {
						there.grow(n);
						left.shrink(n);
					}
					chest.setChanged();
				}
			}
		}
		return left;
	}

	private static void endTownJob(Villager butcher) {
		putBlade(butcher, null);
		butcher.removeAttached(JOB);
		BUSY.remove(butcher);
		butcher.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
	}

	/**
	 * {@code blade} in the butcher's hand for the hook's work (null takes back what the work put there). Only into an
	 * empty hand or one holding a work prop (this mod's, or Jaymo's Kingdoms' tool of the trade), so nothing of theirs is lost.
	 */
	private static void putBlade(Villager butcher, net.minecraft.world.item.@Nullable Item blade) {
		ItemStack held = butcher.getMainHandItem();
		if (blade == null) {
			if (marked(held, WORK_MARK)) {
				butcher.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			}
			return;
		}
		if (held.is(blade) || !held.isEmpty() && !marked(held, WORK_MARK) && !marked(held, "jaymoskingdoms_work")) {
			return;
		}
		ItemStack stack = new ItemStack(blade);
		net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
		tag.putBoolean(WORK_MARK, true);
		stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
		butcher.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, stack);
	}

	private static boolean marked(ItemStack stack, String mark) {
		net.minecraft.world.item.component.CustomData data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(mark, false);
	}

	private static net.minecraft.world.item.Item cleaver() {
		return item("jaymospowers:iron_cleaver", net.minecraft.world.item.Items.IRON_AXE);
	}

	private static net.minecraft.world.item.Item knife() {
		return item("jaymoskitchen:iron_knife", net.minecraft.world.item.Items.SHEARS);
	}

	private static net.minecraft.world.item.Item item(String id, net.minecraft.world.item.Item fallback) {
		net.minecraft.resources.Identifier key = net.minecraft.resources.Identifier.tryParse(id);
		return key == null ? fallback : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(key).orElse(fallback);
	}

	private static void walkTo(Villager butcher, WalkTarget target) {
		butcher.getBrain().setMemory(MemoryModuleType.WALK_TARGET, target);
		// in case his brain isn't the kind that walks to a walk target (some other mod's villager): steer him directly
		if (butcher.tickCount % NUDGE_EVERY == 0 && butcher.getNavigation().isDone()) {
			BlockPos to = target.getTarget().currentBlockPosition();
			if (!butcher.blockPosition().closerThan(to, target.getCloseEnoughDist() + 1.0)) {
				butcher.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, WALK_SPEED);
			}
		}
	}

	/** The cuts go into the owner's pockets (what doesn't fit, at their feet), and the job's done. */
	private static void handOver(ServerLevel level, Villager butcher, Job job, Player owner) {
		for (ItemStack cut : stacks(job)) {
			owner.getInventory().placeItemBackInInventory(cut, Prediction.SERVER_ONLY);
		}
		butcher.removeAttached(JOB);
		BUSY.remove(butcher);
		butcher.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		butcher.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		butcher.playSound(SoundEvents.VILLAGER_YES);
		play(level, owner.position(), SoundEvents.ITEM_PICKUP, 1.0F);
		// only someone who knows butchering can tell from the cuts how good a job it was
		if (EXPERIENCED.test(owner)) {
			learn(owner, butcher.getUUID());
			owner.sendOverlayMessage(Component.translatable("message.jaymoskitchen.butcher.judged", butcher.getDisplayName(),
				String.format(java.util.Locale.ROOT, "%.1f", job.skill())));
		} else {
			owner.sendOverlayMessage(Component.translatable("message.jaymoskitchen.butcher.done", butcher.getDisplayName()));
		}
	}

	private static List<ItemStack> stacks(Job job) {
		List<ItemStack> stacks = new ArrayList<>();
		for (ItemStackTemplate cut : job.cuts()) {
			stacks.add(cut.create());
		}
		return stacks;
	}

	private static void discardBody(ServerLevel level, Job job) {
		job.body().map(level::getEntity).filter(e -> e instanceof CorpseEntity).ifPresent(Entity::discard);
	}

	private static void play(ServerLevel level, Vec3 at, SoundEvent sound, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.NEUTRAL, 1.0F, pitch);
	}
}
