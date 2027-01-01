package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Knuckles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.lang.reflect.Method;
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
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The people who hunt symbiotes (Andy's pick, 2026-12-30: "Once it's over, heavy plate and sonic fists come looking for anyone who
 * wears one. Follow them home and you'll find who they've locked up."). The Bellwardens: bell-founders who heard, under the black,
 * that a bell rung close shakes it loose, and who mean to ring the rest of it out of people, whether those people like it or not.
 *
 * <p>Once the sky breaks ({@code BlackShell.breaks} calls {@link #broke}), for {@link #HUNTS} (or till their hideout is broken) a band of
 * {@link #LEAST} to {@link #MOST} comes now and then for somebody wearing a symbiote. Their fists ring: each blow is a loud noise the
 * symbiote flinches from, and now and then one slams the ground. Somebody they bring down is left alive, but the symbiote is rung off them
 * into a canister, and they're bound and carried home over a Bellwarden's shoulder, to wake on a chain in one of the cells
 * ({@link StoryHard#shackle}, as {@link #CAMP}'s captive). Anybody who strikes them, or stands by a host after they've been told to step
 * away, is taken in the same way; a townsperson goes too, and walks home again once let out. Home is a hall dug into a hillside
 * ({@link #build}), made when somebody first comes near: a great bell, glass tanks (what they've taken is in them), a few of them on watch,
 * and the townsfolk they've locked up in its cells. Some of those are past helping by a bell: let out, the black comes up over them and they
 * fight, till they're beaten or the great bell is rung (Powers' {@code Taken}).
 *
 * <p>The symbiote's side of it is Jaymo's Powers' {@code power.web.ShellHunted}, by reflection; without Powers they never come.
 */
public final class ShellHunters {
	// ---- tuning ----
	/** How long they hunt after the sky breaks, when the first band comes, and how long between bands (and that much more at random) (ticks). */
	private static final int HUNTS = 480_000, FIRST = 6_000, BETWEEN = 24_000, SPREAD = 24_000, RETRY = 1_200;
	/** A band, and the watch at home. */
	private static final int LEAST = 3, MOST = 5, WATCH = 3;
	/** Where a band comes in from, round whoever they're after (blocks). */
	private static final double FROM = 36.0, FROM_MOST = 56.0;
	/** Their hall is this far off (blocks). */
	private static final int HALL = 300, HALL_MOST = 700;
	/** On the road they still go for one a symbiote has taken, this near (blocks). */
	private static final double NEAR = 10.0;
	/** It's built once a player is this near it (blocks across), and its watch sees this far. */
	private static final double BUILD = 90.0, SEES = 20.0;
	/** A blow (damage, every so many ticks, from this far), and the slam (every so many ticks, how far it reaches). */
	private static final float BLOW = 5.0F;
	private static final int EVERY = 22, SLAM = 220;
	private static final double REACH = 2.6, SLAM_REACH = 4.5;
	/** How long it takes to ring one off somebody who's down (ticks). */
	private static final int RINGS = 50;
	/** Binding somebody they've no symbiote to ring off (ticks), and how long whoever's struck them or sheltered a host is theirs to take (ticks). */
	private static final int BINDS = 50, WANTED_FOR = 2_400, LOOSE_FOR = 6_000;
	/** Standing this near a host (blocks) after the warning, for this many seconds, is sheltering them. */
	private static final double BESIDE = 6.0;
	private static final int PATIENCE = 12;
	/** Somebody over the shoulder: the black's time at first, the walk home at most, and how long getting nowhere before the rest of it is done in the black (ticks). */
	private static final int OUT = 300, WALK = 3_600, STUCK = 300, BLACK = 260;
	/** How far a captive's chain lets them go in the cell (blocks), and the most townsfolk they hold on paper. */
	static final double CHAIN = 2.2;
	private static final int HELD = 4;
	/** One in this many of those in the cells has gone bad. */
	private static final int BAD = 3;
	/** The "camp" a captive of theirs belongs to, in {@link StoryHard}'s shackle: no camp at all. */
	static final int CAMP = -2;
	/** A band gives up on somebody this far off (blocks). */
	private static final double LOSES = 160.0;
	/** Going home: in legs this long, and gone once nobody is this near or can see them. */
	private static final double LEG = 16.0, UNSEEN = 48.0;
	private static final double HEALTH = 40.0;
	static final String TAG = "jaymoskingdoms_bellwarden";
	private static final String WATCH_TAG = "jaymoskingdoms_bellwarden_watch", CAPTIVE = "jaymoskingdoms_bellwarden_captive",
		FREE = CAPTIVE + "_free", GONE_BAD = CAPTIVE + "_bad";

	/** A townsperson they carried off, kept till the hall is there to hold them, and where they were taken. */
	public record Held(CompoundTag body, BlockPos from) {
		static final Codec<Held> CODEC = RecordCodecBuilder.create(i -> i.group(
			CompoundTag.CODEC.fieldOf("body").forGetter(Held::body),
			BlockPos.CODEC.fieldOf("from").forGetter(Held::from)).apply(i, Held::new));
	}

	/**
	 * What's remembered on the Overworld: till when they hunt, when the next band sets out, their hall (planned, or where its floor's corner
	 * is), whether it's built or broken, what waits for its tanks and who for its cells.
	 */
	public record Hunt(long until, long next, Optional<BlockPos> hall, boolean built, boolean broken, List<String> canisters, List<Held> held) {
		public static final Codec<Hunt> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.optionalFieldOf("until", 0L).forGetter(Hunt::until),
			Codec.LONG.optionalFieldOf("next", 0L).forGetter(Hunt::next),
			BlockPos.CODEC.optionalFieldOf("hall").forGetter(Hunt::hall),
			Codec.BOOL.optionalFieldOf("built", false).forGetter(Hunt::built),
			Codec.BOOL.optionalFieldOf("broken", false).forGetter(Hunt::broken),
			Codec.STRING.listOf().optionalFieldOf("canisters", List.of()).forGetter(Hunt::canisters),
			Held.CODEC.listOf().optionalFieldOf("held", List.of()).forGetter(Hunt::held)).apply(i, Hunt::new));
		static final Hunt NONE = new Hunt(0L, 0L, Optional.empty(), false, false, List.of(), List.of());

		Hunt next(long next) {
			return new Hunt(this.until, next, this.hall, this.built, this.broken, this.canisters, this.held);
		}

		Hunt hall(@Nullable BlockPos hall, boolean built) {
			return new Hunt(this.until, this.next, Optional.ofNullable(hall), built, this.broken, this.canisters, this.held);
		}

		Hunt broken(boolean broken) {
			return new Hunt(broken ? 0L : this.until, this.next, this.hall, this.built, broken, this.canisters, this.held);
		}

		Hunt canisters(List<String> canisters) {
			return new Hunt(this.until, this.next, this.hall, this.built, this.broken, List.copyOf(canisters), this.held);
		}

		Hunt held(List<Held> held) {
			return new Hunt(this.until, this.next, this.hall, this.built, this.broken, this.canisters, List.copyOf(held));
		}

		/** Out again from {@code now}: a hall that was broken is left, and a new one is dug. */
		Hunt out(long until, long next) {
			return new Hunt(until, next, this.broken ? Optional.empty() : this.hall, this.built && !this.broken, false, this.canisters, this.held);
		}
	}

	static final AttachmentType<Hunt> HUNT = AttachmentRegistry.create(JaymosKingdoms.id("bellwarden_hunt"), b -> b.persistent(Hunt.CODEC));

	/** On a townsperson in their cells: where they were taken, and go back to. */
	static final AttachmentType<BlockPos> FROM_HOME = AttachmentRegistry.create(JaymosKingdoms.id("bellwarden_taken_from"), b -> b.persistent(BlockPos.CODEC));

	private enum Mode {
		HUNT, HOME, WATCH
	}

	/** One Bellwarden, as they are now. */
	private static final class Warden {
		final PathfinderMob mob;
		Mode mode;
		@Nullable UUID after;
		/** Who struck them, whom they'd otherwise let be. */
		@Nullable UUID struck;
		int ringing;
		long slams;
		@Nullable ItemStack carries;
		boolean spoke;
		/** Who's over their shoulder: since when, and when and where they last got anywhere. */
		@Nullable LivingEntity brings;
		long since, moved;
		@Nullable Vec3 was;

		Warden(PathfinderMob mob, Mode mode) {
			this.mob = mob;
			this.mode = mode;
		}
	}

	private static final Map<UUID, Warden> WARDENS = new HashMap<>();
	private static final List<PathfinderMob> CAPTIVES = new ArrayList<>();
	/** Anybody they've cause to take in though they wear nothing, till when (the game's time). */
	private static final Map<UUID, Long> WANTED = new HashMap<>();
	/** Seconds each has stood by a host since they were told to step away. */
	private static final Map<UUID, Integer> STOOD_BY = new HashMap<>();
	/** Players on a chain in the hall, as last seen; and those being brought there in the black, since when. */
	private static final Set<UUID> PRISONERS = new HashSet<>();
	private static final Map<UUID, Long> IN_BLACK = new HashMap<>();
	private static boolean spoken;
	/** Times the planned ground was no good with somebody standing by it. */
	private static int noGround;
	private static final Map<String, Optional<Method>> POWERS = new HashMap<>();

	private ShellHunters() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!(entity instanceof PathfinderMob mob) || level.dimension() != Level.OVERWORLD) {
				return;
			}
			if (entity.entityTags().contains(WATCH_TAG)) {
				WARDENS.computeIfAbsent(entity.getUUID(), id -> new Warden(mob, Mode.WATCH));
			} else if (entity.entityTags().contains(TAG)) {
				// (one of a band out when the server stopped: on the way home)
				WARDENS.computeIfAbsent(entity.getUUID(), id -> new Warden(mob, Mode.HOME));
			} else if (entity.entityTags().contains(CAPTIVE) && !CAPTIVES.contains(mob)) {
				CAPTIVES.add(mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			Warden warden = WARDENS.remove(entity.getUUID());
			if (warden != null && warden.carries != null) {
				// (the land behind them unloaded: it gets home with them)
				keeps(level.getServer(), warden.carries);
			}
			CAPTIVES.remove(entity);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Warden warden = WARDENS.get(entity.getUUID());
			if (warden != null && entity.level() instanceof ServerLevel level) {
				drops(level, warden);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (source.getEntity() instanceof LivingEntity by && by != entity) {
				Warden warden = WARDENS.get(entity.getUUID());
				if (warden != null && !by.entityTags().contains(TAG)) {
					warden.struck = by.getUUID();
					if (by instanceof ServerPlayer player) {
						wants(player, WANTED_FOR);
					}
				}
			}
		});
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.dimension() == Level.OVERWORLD) {
				tick(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WARDENS.clear();
			CAPTIVES.clear();
			WANTED.clear();
			STOOD_BY.clear();
			PRISONERS.clear();
			IN_BLACK.clear();
			noGround = 0;
			spoken = false;
		});
	}

	// ---- Powers' side -----------------------------------------------------------------------------------------------------

	static @Nullable Object powers(String method, Class<?>[] types, Object... args) {
		Optional<Method> m = POWERS.computeIfAbsent(method, name -> {
			try {
				return Optional.of(Class.forName("com.jaymospowers.power.web.ShellHunted").getMethod(name, types));
			} catch (ReflectiveOperationException | LinkageError e) {
				return Optional.empty();
			}
		});
		if (m.isEmpty()) {
			return null;
		}
		try {
			return m.get().invoke(null, args);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("The Bellwardens couldn't ask Powers to {}", method, e);
			return null;
		}
	}

	static boolean hunted(Entity e) {
		return Boolean.TRUE.equals(powers("hunted", new Class<?>[] {Entity.class}, e));
	}

	// ---- their coming -----------------------------------------------------------------------------------------------------

	static Hunt hunt(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(HUNT, Hunt.NONE);
	}

	static void set(MinecraftServer server, Hunt hunt) {
		server.overworld().setAttached(HUNT, hunt);
	}

	/** Whether they're out looking for people who wear one. */
	public static boolean hunting(MinecraftServer server) {
		Hunt hunt = hunt(server);
		return !hunt.broken() && server.overworld().getGameTime() < hunt.until();
	}

	/** Called by Powers (reflection): the sky has broken, and they set out. */
	public static void broke(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long now = server.overworld().getGameTime();
		set(server, hunt(server).out(now + HUNTS, now + FIRST));
	}

	private static void tick(ServerLevel level) {
		MinecraftServer server = level.getServer();
		if (!WARDENS.isEmpty()) {
			for (Warden warden : new ArrayList<>(WARDENS.values())) {
				step(level, warden);
			}
		}
		long now = level.getGameTime();
		if (now % 20 == 0) {
			captives(level);
			prisoners(level, now);
			sheltering(level, now);
		}
		if (now % 10 == 0 && !IN_BLACK.isEmpty()) {
			black(level, now);
		}
		if (now % 100 != 0) {
			return;
		}
		Hunt hunt = hunt(server);
		if (hunt.hall().isPresent() && !hunt.built() && !hunt.broken()) {
			raise(level, hunt, false);
		} else if (hunt.built() && !hunt.broken()) {
			stock(level, hunt, 0);
			cells(level);
			if (broken(level, hunt)) {
				set(server, hunt(server).broken(true));
			}
		}
		hunt = hunt(server);
		if (!hunt.held().isEmpty() && (hunt.broken() || now >= hunt.until() && !hunt.built())) {
			letsGo(level, hunt);
			hunt = hunt(server);
		}
		if (hunt.broken() || now >= hunt.until() || now < hunt.next() || out()) {
			return;
		}
		List<ServerPlayer> hosts = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (hunted(player) && !Downed.isDowned(player) && !held(player)) {
				hosts.add(player);
			}
		}
		if (hosts.isEmpty() || !band(level, hosts.get(level.getRandom().nextInt(hosts.size())))) {
			set(server, hunt.next(now + RETRY));
			return;
		}
		set(server, hunt(server).next(now + BETWEEN + level.getRandom().nextInt(SPREAD)));
	}

	/** Whether a band is out now. */
	private static boolean out() {
		return WARDENS.values().stream().anyMatch(w -> w.mode != Mode.WATCH && w.mob.isAlive() && !w.mob.isRemoved());
	}

	/** Somewhere for their hall, off from {@code at}: on land, by the map. */
	private static BlockPos plan(ServerLevel level, Vec3 at) {
		RandomSource random = level.getRandom();
		BlockPos plan = BlockPos.containing(at);
		for (int i = 0; i < 16; i++) {
			double turn = random.nextDouble() * Math.PI * 2.0, far = HALL + random.nextDouble() * (HALL_MOST - HALL);
			plan = BlockPos.containing(at.x + Math.cos(turn) * far, at.y, at.z + Math.sin(turn) * far);
			var land = Loaded.biome(level, plan);
			if (!land.is(BiomeTags.IS_OCEAN) && !land.is(BiomeTags.IS_RIVER) && !land.is(BiomeTags.IS_BEACH)) {
				break;
			}
		}
		return plan;
	}

	/** A band comes for {@code host}. False if there's nowhere for them to come from, or nobody to be them. */
	static boolean band(ServerLevel level, ServerPlayer host) {
		RandomSource random = level.getRandom();
		Hunt hunt = hunt(level.getServer());
		if (hunt.hall().isEmpty()) {
			set(level.getServer(), hunt.hall(plan(level, host.position()), false));
		}
		int many = LEAST + random.nextInt(MOST - LEAST + 1);
		Vec3 first = null;
		int came = 0;
		for (int i = 0; i < many * 3 && came < many; i++) {
			Vec3 at = first == null ? ShellNightFolk.ground(level, host.position(), FROM, FROM_MOST) : ShellNightFolk.ground(level, first, 1.0, 5.0);
			if (at == null) {
				continue;
			}
			PathfinderMob mob = warden(level, at);
			if (mob == null) {
				return false;
			}
			first = first == null ? at : first;
			Warden warden = new Warden(mob, Mode.HUNT);
			warden.after = host.getUUID();
			WARDENS.put(mob.getUUID(), warden);
			came++;
		}
		spoken = false;
		STOOD_BY.clear();
		if (came > 0) {
			level.playSound(null, first.x, first.y, first.z, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 2.5F, 0.6F);
		}
		return came > 0;
	}

	/** A Bellwarden in their plate and knuckles at {@code at}, in the world, or null without MCA. */
	private static @Nullable PathfinderMob warden(ServerLevel level, Vec3 at) {
		PathfinderMob mob = McaCompat.spawnGuard(level, at);
		if (mob == null) {
			return null;
		}
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			mob.setItemSlot(slot, ItemStack.EMPTY);
		}
		mob.setItemSlot(EquipmentSlot.HEAD, HeraldryArmour.stack("visored_great_helm"));
		mob.setItemSlot(EquipmentSlot.CHEST, HeraldryArmour.stack("plate_cuirass"));
		mob.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
		mob.setItemSlot(EquipmentSlot.FEET, HeraldryArmour.stack("plate_sabatons"));
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Knuckles.IRON));
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			mob.setDropChance(slot, 0.0F);
		}
		mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
		mob.setHealth((float)HEALTH);
		// (the plate shrugs off a good share of every blow)
		mob.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, MobEffectInstance.INFINITE_DURATION, 1, false, false));
		mob.setCustomName(Component.translatable("entity.jaymoskingdoms.bellwarden"));
		mob.setPersistenceRequired();
		mob.addTag(TAG);
		return mob;
	}

	// ---- what one of them does --------------------------------------------------------------------------------------------

	private static void step(ServerLevel level, Warden warden) {
		PathfinderMob mob = warden.mob;
		if (mob.isRemoved() || !mob.isAlive()) {
			WARDENS.remove(mob.getUUID());
			return;
		}
		if (Downed.isDowned(mob)) {
			drops(level, warden);
			return;
		}
		if (mob.getTarget() != null) {
			// (the guard's own ideas aside)
			mob.setTarget(null);
		}
		if (warden.brings != null) {
			brings(level, warden);
			return;
		}
		LivingEntity foe = foe(level, warden);
		if (foe != null && Downed.isDowned(foe)) {
			binds(level, warden, foe);
			return;
		}
		warden.ringing = 0;
		if (foe != null) {
			strikes(level, warden, foe);
			return;
		}
		if (warden.mode == Mode.HUNT) {
			// (it's off them, or they're gone)
			warden.mode = Mode.HOME;
		}
		if (warden.mode == Mode.WATCH) {
			watches(level, warden);
		} else {
			goesHome(level, warden);
		}
	}

	/** Whom {@code warden} goes for: whoever struck them, somebody they want or a taken one close by, and then whom the band came for. Nobody who's down, but to bind them. */
	private static @Nullable LivingEntity foe(ServerLevel level, Warden warden) {
		if (warden.struck != null) {
			if (level.getEntity(warden.struck) instanceof LivingEntity by && fair(by) && by.distanceTo(warden.mob) < SEES * 1.5
				&& (!Downed.isDowned(by) || takes(level, by))) {
				return by;
			}
			warden.struck = null;
		}
		if ((warden.mob.tickCount + warden.mob.getId()) % 10 == 0) {
			boolean watch = warden.mode == Mode.WATCH;
			LivingEntity near = ShellNightFolk.nearest(level, warden.mob.position(), watch ? SEES : NEAR, 6.0, e -> fair(e) && (!Downed.isDowned(e) || takes(level, e))
				&& (wanted(e) || (watch || !(e instanceof Player)) && hunted(e)) && warden.mob.hasLineOfSight(e));
			if (near != null) {
				warden.struck = near.getUUID();
				return near;
			}
		}
		if (warden.mode != Mode.HUNT || warden.after == null) {
			return null;
		}
		ServerPlayer host = level.getServer().getPlayerList().getPlayer(warden.after);
		return host != null && host.level() == level && fair(host) && host.distanceTo(warden.mob) < LOSES && (hunted(host) || wanted(host)) ? host : null;
	}

	/** Whether {@code e} is to be taken in though they wear nothing: they struck a Bellwarden, sheltered a host, or got off their chain. */
	static boolean wanted(Entity e) {
		Long until = WANTED.get(e.getUUID());
		return until != null && e.level().getGameTime() < until;
	}

	private static void wants(ServerPlayer player, int ticks) {
		if (!held(player)) {
			WANTED.merge(player.getUUID(), player.level().getGameTime() + ticks, Math::max);
		}
	}

	/** Whether {@code player} is on one of their chains, or on the way there in the black. */
	static boolean held(Player player) {
		return IN_BLACK.containsKey(player.getUUID()) || player instanceof ServerPlayer on && StoryHard.shackled(on) && StoryHard.shackleCamp(on) == CAMP;
	}

	/** Called by {@link CaptiveConduct#captor}: {@code who} is a Bellwarden. */
	static boolean warden(Entity who) {
		return who.entityTags().contains(TAG);
	}

	/** Whether {@code who} is a Bellwarden or in one of their cells: nobody who'd kneel to somebody they've brought down. */
	static boolean theirs(Entity who) {
		return !(who instanceof Player) && (who.entityTags().contains(TAG) || who.entityTags().contains(CAPTIVE));
	}

	/** Whether {@code body} is over a Bellwarden's shoulder. */
	static boolean carried(LivingEntity body) {
		return WARDENS.values().stream().anyMatch(w -> w.brings == body);
	}

	/** Whether {@code body}, who's down, is one they carry home: a player with a symbiote or whom they want, or a townsperson who isn't theirs to hold already. */
	private static boolean takes(ServerLevel level, LivingEntity body) {
		if (PowersCompat.isCarried(body)) {
			return false;
		}
		if (body instanceof ServerPlayer player) {
			return !StoryHard.shackled(player) && !PowersCompat.waking(player) && (hunted(player) || wanted(player));
		}
		return body instanceof Villager v && !v.isBaby() && !v.entityTags().contains(CAPTIVE) && !Captives.bound(v) && hunt(level.getServer()).held().size() < HELD;
	}

	private static boolean fair(LivingEntity e) {
		return e.isAlive() && !e.isRemoved() && !(e instanceof Player p && (p.isSpectator() || p.isCreative())) && !e.entityTags().contains(TAG)
			&& (!e.entityTags().contains(CAPTIVE) || hunted(e)) && !(e instanceof Player p && held(p));
	}

	private static void strikes(ServerLevel level, Warden warden, LivingEntity foe) {
		PathfinderMob mob = warden.mob;
		if (!warden.spoke && mob.distanceTo(foe) < 14.0F && foe instanceof ServerPlayer player && !spoken) {
			warden.spoke = spoken = true;
			ShellNightFolk.say(level, mob, player, "shell_hunters.found." + level.getRandom().nextInt(3), Speech.WHITE);
		}
		mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		double reach = REACH + foe.getBbWidth() * 0.5;
		if (mob.distanceTo(foe) > reach) {
			if (mob.tickCount % 10 == 0 || mob.getNavigation().isDone()) {
				mob.getNavigation().moveTo(foe, 1.2);
			}
			return;
		}
		long now = level.getGameTime();
		if (now >= warden.slams) {
			// (the first isn't at once)
			if (warden.slams != 0L) {
				mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				powers("slams", new Class<?>[] {ServerLevel.class, Vec3.class, double.class, String.class}, level, mob.position(), SLAM_REACH, TAG);
				warden.slams = now + SLAM;
				return;
			}
			warden.slams = now + SLAM / 2;
		}
		if ((mob.tickCount + mob.getId()) % EVERY == 0) {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			if (foe instanceof Villager v && v.getHealth() <= BLOW * 2.0F && !v.isBaby() && PowersCompat.knockOut(level, v, 1_200)) {
				// (none of the townsfolk dies of it)
				powers("rings", new Class<?>[] {ServerLevel.class, LivingEntity.class}, level, v);
				return;
			}
			if (foe.hurtServer(level, level.damageSources().mobAttack(mob), BLOW) && hunted(foe)) {
				powers("rings", new Class<?>[] {ServerLevel.class, LivingEntity.class}, level, foe);
			}
		}
	}

	/** {@code body} is down: one of them stands over them, rings it off into a canister if they wear one, binds them, and has them over the shoulder. */
	private static void binds(ServerLevel level, Warden warden, LivingEntity body) {
		PathfinderMob mob = warden.mob;
		mob.getLookControl().setLookAt(body, 30.0F, 30.0F);
		if (mob.distanceTo(body) > 2.2F) {
			if (mob.tickCount % 10 == 0) {
				mob.getNavigation().moveTo(body, 1.0);
			}
			return;
		}
		mob.getNavigation().stop();
		if (WARDENS.values().stream().anyMatch(w -> w != warden && w.ringing > 0 && w.mob.distanceTo(body) < 3.0F)) {
			// (another of them is at it)
			return;
		}
		boolean worn = hunted(body);
		if (warden.ringing++ % 12 == 0) {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, body.getX(), body.getY(), body.getZ(), worn ? SoundEvents.BELL_BLOCK : SoundEvents.LEAD_TIED, SoundSource.HOSTILE, 1.2F,
				worn ? 1.2F + warden.ringing * 0.01F : 0.7F);
		}
		if (warden.ringing < (worn ? RINGS : BINDS)) {
			return;
		}
		warden.ringing = 0;
		if (worn) {
			if (powers("ringsOff", new Class<?>[] {LivingEntity.class}, body) instanceof ItemStack canister && !canister.isEmpty()) {
				if (warden.mode == Mode.WATCH || warden.carries != null) {
					keeps(level.getServer(), canister);
				} else {
					warden.carries = canister;
				}
			}
			if (body instanceof ServerPlayer player) {
				ShellNightFolk.say(level, mob, player, "shell_hunters.took." + level.getRandom().nextInt(2), Speech.WHITE);
				wants(player, WANTED_FOR);
			}
		}
		boolean lifted = PowersCompat.npcLift(mob, body);
		if (lifted && body instanceof ServerPlayer player && !PowersCompat.sceneOut(player, "message.jaymoskingdoms.shell_hunters.carried", OUT)) {
			PowersCompat.npcLetGo(mob);
			lifted = false;
		}
		if (!lifted) {
			// (nothing to be done with them: left where they lie)
			WANTED.remove(body.getUUID());
		} else {
			warden.brings = body;
			warden.since = warden.moved = level.getGameTime();
			warden.was = mob.position();
		}
		warden.struck = null;
		for (Warden each : WARDENS.values()) {
			if (body.getUUID().equals(each.struck)) {
				each.struck = null;
			}
			if (each.mode == Mode.HUNT && body.getUUID().equals(each.after)) {
				each.mode = Mode.HOME;
				each.ringing = 0;
			}
		}
	}

	/** With somebody over the shoulder: on home with them, unless they're dropped on the way. */
	private static void brings(ServerLevel level, Warden warden) {
		PathfinderMob mob = warden.mob;
		LivingEntity body = warden.brings;
		long now = level.getGameTime();
		if (body == null || body.isRemoved() || !body.isAlive() || PowersCompat.npcDragging(mob) != body) {
			dropped(warden);
			return;
		}
		boolean alone = WARDENS.values().stream().noneMatch(w -> w != warden && w.mob.distanceTo(mob) < 24.0F && w.mob.isAlive() && !Downed.isDowned(w.mob));
		if (warden.struck != null && alone) {
			// (set on with nobody by to see to it: they're put down, and whoever it is gets an answer)
			dropped(warden);
			return;
		}
		Hunt hunt = hunt(level.getServer());
		BlockPos hall = hunt.hall().orElse(null);
		if (hall == null) {
			dropped(warden);
			return;
		}
		if (warden.was == null || mob.position().distanceTo(warden.was) > 1.5) {
			warden.was = mob.position();
			warden.moved = now;
		}
		if (body instanceof ServerPlayer player) {
			if (hunt.built() && (mob.position().distanceTo(door(hall)) < 3.0 || warden.mode == Mode.WATCH && onHallFloor(mob, hall))) {
				warden.brings = null;
				PowersCompat.npcLetGo(mob);
				locksUp(level, player, hall);
				PowersCompat.setDownCarried(player, 60);
				return;
			}
			if (now - warden.since > WALK || now - warden.moved > STUCK) {
				// (too far, or no way there: the rest of it goes by in the black)
				warden.brings = null;
				PowersCompat.npcLetGo(mob);
				if (PowersCompat.sceneOut(player, "message.jaymoskingdoms.shell_hunters.carried", BLACK + 40)) {
					IN_BLACK.put(player.getUUID(), now);
				}
				return;
			}
		} else if (unseen(level, mob) || hunt.built() && mob.position().distanceTo(door(hall)) < 3.0 || now - warden.moved > STUCK) {
			warden.brings = null;
			PowersCompat.npcLetGo(mob);
			if (body instanceof Villager v) {
				holds(level, v);
			}
			return;
		}
		if (mob.tickCount % 20 == 0) {
			walks(level, mob, hunt, 1.0);
		}
	}

	/** Whoever was over {@code warden}'s shoulder is down off it, and lies where they fell. */
	private static void dropped(Warden warden) {
		LivingEntity body = warden.brings;
		warden.brings = null;
		if (body == null) {
			return;
		}
		PowersCompat.npcLetGo(warden.mob);
		if (body instanceof ServerPlayer player && player.isAlive() && !player.isRemoved()) {
			PowersCompat.setDownCarried(player, 40);
			wants(player, WANTED_FOR / 2);
		}
	}

	/** Those being brought there in the black: the land round the hall is made, it's dug if it wasn't, and they're chained up in it. */
	private static void black(ServerLevel level, long now) {
		for (UUID id : new ArrayList<>(IN_BLACK.keySet())) {
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
			Hunt hunt = hunt(level.getServer());
			BlockPos hall = hunt.hall().orElse(null);
			if (player == null || !player.isAlive() || player.level() != level || hall == null || hunt.broken() || now - IN_BLACK.get(id) > BLACK) {
				// (nowhere to take them after all: they come round where they were put down)
				IN_BLACK.remove(id);
				WANTED.remove(id);
				continue;
			}
			level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(hall), 4);
			if (!hunt.built()) {
				raise(level, hunt, true);
				hunt = hunt(level.getServer());
			}
			if (hunt.built() && hunt.hall().isPresent() && level.isPositionEntityTicking(hunt.hall().get())) {
				IN_BLACK.remove(id);
				locksUp(level, player, hunt.hall().get());
			}
		}
	}

	/** {@code player} is chained up in the far cell: their weapons and tools are in the barrel by the anvil, and the chain's what holds them, not the door. */
	static void locksUp(ServerLevel level, ServerPlayer player, BlockPos hall) {
		WANTED.remove(player.getUUID());
		IN_BLACK.remove(player.getUUID());
		CaptiveCare.pullIntoPack(player);
		List<ItemStack> taken = new ArrayList<>();
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.has(DataComponents.WEAPON) || stack.has(DataComponents.TOOL) || stack.has(DataComponents.BLOCKS_ATTACKS) || stack.is(Items.BOW) || stack.is(Items.CROSSBOW)) {
				taken.add(stack.copy());
				player.getInventory().setItem(i, ItemStack.EMPTY);
			}
		}
		BlockPos store = hall.offset(STORE);
		if (!taken.isEmpty()) {
			if (!(level.getBlockEntity(store) instanceof net.minecraft.world.Container)) {
				put(level, store, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
			}
			if (level.getBlockEntity(store) instanceof net.minecraft.world.Container barrel) {
				for (int slot = 0; slot < barrel.getContainerSize() && !taken.isEmpty(); slot++) {
					if (barrel.getItem(slot).isEmpty()) {
						barrel.setItem(slot, taken.removeFirst());
					}
				}
			}
			for (ItemStack rest : taken) {
				ItemEntity lies = new ItemEntity(level, store.getX() + 0.5, store.getY() + 1.1, store.getZ() + 0.5, rest);
				lies.setUnlimitedLifetime();
				level.addFreshEntity(lies);
			}
		}
		BlockPos at = cell(hall, CHAINED);
		player.stopRiding();
		player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.<net.minecraft.world.entity.Relative>of(), 0.0F, 0.0F, true);
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
		for (BlockPos door : new BlockPos[] {at.offset(-1, 0, 2), at.offset(-1, 1, 2)}) {
			BlockState state = level.getBlockState(door);
			if (state.getBlock() instanceof DoorBlock) {
				put(level, door, state.setValue(DoorBlock.OPEN, true));
			}
		}
		StoryHard.shackle(player, at, CAMP);
		PRISONERS.add(player.getUUID());
		CaptiveCare.keptBy(player, CaptiveCare.campKeeper(level.getServer(), CAMP));
		CaptiveCare.tendTaken(player, "captured");
		JaymosKingdoms.LOGGER.info("{} was carried off to the Bellwardens' hall", player.getScoreboardName());
	}

	/** Their prisoners: one who's off the chain is theirs to catch again. */
	static void prisoners(ServerLevel level, long now) {
		WANTED.values().removeIf(until -> until <= now);
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			if (held(player)) {
				PRISONERS.add(player.getUUID());
			} else if (PRISONERS.remove(player.getUUID()) && hunt(level.getServer()).built() && !hunt(level.getServer()).broken()) {
				wants(player, LOOSE_FOR);
			}
		}
	}

	/** Once the band has said who it's here for: anybody else who stays by them is told once to step away, and then is sheltering them. */
	private static void sheltering(ServerLevel level, long now) {
		if (!spoken) {
			return;
		}
		Set<UUID> near = new HashSet<>();
		for (Warden warden : WARDENS.values()) {
			if (warden.mode != Mode.HUNT || warden.after == null || warden.brings != null || !warden.mob.isAlive() || Downed.isDowned(warden.mob)
				|| !(level.getServer().getPlayerList().getPlayer(warden.after) instanceof ServerPlayer host) || host.level() != level || !hunted(host)
				|| host.distanceTo(warden.mob) > 16.0F) {
				continue;
			}
			for (ServerPlayer by : level.players()) {
				if (by == host || !fair(by) || Downed.isDowned(by) || hunted(by) || wanted(by) || by.distanceTo(host) > BESIDE || !warden.mob.hasLineOfSight(by) || !near.add(by.getUUID())) {
					continue;
				}
				int stood = STOOD_BY.merge(by.getUUID(), 1, Integer::sum);
				if (stood == 1) {
					ShellNightFolk.say(level, warden.mob, by, "shell_hunters.warned." + level.getRandom().nextInt(2), Speech.YELLOW);
				} else if (stood >= PATIENCE) {
					STOOD_BY.remove(by.getUUID());
					ShellNightFolk.say(level, warden.mob, by, "shell_hunters.shelters." + level.getRandom().nextInt(2), Speech.RED);
					wants(by, WANTED_FOR);
				}
			}
		}
	}

	// ---- townsfolk they've carried off -------------------------------------------------------------------------------------

	/** {@code v} is gone from where they were, and remembered till there's a cell to put them in. */
	static void holds(ServerLevel level, Villager v) {
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		if (!v.saveAsPassenger(out)) {
			return;
		}
		Hunt hunt = hunt(level.getServer());
		List<Held> all = new ArrayList<>(hunt.held());
		all.add(new Held(out.buildResult(), v.blockPosition()));
		set(level.getServer(), hunt.held(all));
		v.discard();
	}

	/** One of those remembered, back in the world at {@code at}; null if they can't be. */
	private static @Nullable Villager back(ServerLevel level, Held held, BlockPos at) {
		Entity made = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), held.body()), level, EntitySpawnReason.LOAD, e -> {
			e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, e.getYRot(), 0.0F);
			return e;
		});
		if (!(made instanceof Villager v) || !level.addFreshEntity(v)) {
			return null;
		}
		v.setHealth(Math.max(v.getHealth(), v.getMaxHealth() * 0.5F));
		return v;
	}

	/** Those remembered go into the cells, now that there are some. */
	static void cells(ServerLevel level) {
		Hunt hunt = hunt(level.getServer());
		BlockPos hall = hunt.hall().orElse(null);
		if (hall == null || hunt.held().isEmpty() || !level.isPositionEntityTicking(hall)) {
			return;
		}
		set(level.getServer(), hunt.held(List.of()));
		for (Held held : hunt.held()) {
			Villager v = back(level, held, cell(hall, level.getRandom().nextInt(CHAINED)));
			if (v != null) {
				v.addTag(CAPTIVE);
				v.setAttached(FROM_HOME, held.from());
				CAPTIVES.add(v);
			}
		}
	}

	/** There'll be no cells for them: as the land where they were taken is there again, so are they. */
	private static void letsGo(ServerLevel level, Hunt hunt) {
		List<Held> still = new ArrayList<>();
		for (Held held : hunt.held()) {
			if (!level.isPositionEntityTicking(held.from())) {
				still.add(held);
			} else {
				back(level, held, held.from());
			}
		}
		if (still.size() != hunt.held().size()) {
			set(level.getServer(), hunt.held(still));
		}
	}

	/** Brought down with somebody's symbiote on them: the canister falls out. */
	private static void drops(ServerLevel level, Warden warden) {
		warden.ringing = 0;
		dropped(warden);
		if (warden.carries != null && !warden.carries.isEmpty()) {
			ItemEntity fell = new ItemEntity(level, warden.mob.getX(), warden.mob.getY() + 0.5, warden.mob.getZ(), warden.carries);
			fell.setUnlimitedLifetime();
			level.addFreshEntity(fell);
			warden.carries = null;
		}
	}

	/** On foot, in legs, toward their hall; gone once nobody could see them go. What they carry goes into its tanks. */
	private static void goesHome(ServerLevel level, Warden warden) {
		PathfinderMob mob = warden.mob;
		if (mob.tickCount % 20 != 0) {
			return;
		}
		Hunt hunt = hunt(level.getServer());
		Vec3 door = hunt.hall().map(hall -> hunt.built() ? door(hall) : Vec3.atBottomCenterOf(hall)).orElse(null);
		if (hunt.built() && door != null && mob.position().distanceTo(door) < 4.0) {
			arrives(level, warden, hunt);
			return;
		}
		if (unseen(level, mob)) {
			if (warden.carries != null) {
				keeps(level.getServer(), warden.carries);
				warden.carries = null;
			}
			WARDENS.remove(mob.getUUID());
			McaCompat.vanish(mob);
			return;
		}
		walks(level, mob, hunt, 0.9);
	}

	/** The next leg of {@code mob}'s way to the hall. */
	private static void walks(ServerLevel level, PathfinderMob mob, Hunt hunt, double speed) {
		Vec3 door = hunt.hall().map(hall -> hunt.built() ? door(hall) : Vec3.atBottomCenterOf(hall)).orElse(null);
		if (door == null) {
			return;
		}
		Vec3 way = door.subtract(mob.position()).multiply(1.0, 0.0, 1.0);
		double far = way.length();
		Vec3 to = far < LEG ? door : mob.position().add(way.normalize().scale(LEG));
		BlockPos column = BlockPos.containing(to);
		if (level.isPositionEntityTicking(column) && far >= LEG) {
			to = Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column));
		}
		mob.getNavigation().moveTo(to.x, to.y, to.z, speed);
	}

	/** Home: in, and onto the watch if there's room for them; whatever they carry goes in the tanks. */
	private static void arrives(ServerLevel level, Warden warden, Hunt hunt) {
		if (warden.carries != null) {
			keeps(level.getServer(), warden.carries);
			warden.carries = null;
		}
		long watch = WARDENS.values().stream().filter(w -> w.mode == Mode.WATCH).count();
		if (watch >= MOST) {
			WARDENS.remove(warden.mob.getUUID());
			McaCompat.vanish(warden.mob);
			return;
		}
		warden.mode = Mode.WATCH;
		warden.after = null;
		warden.mob.addTag(WATCH_TAG);
	}

	private static void watches(ServerLevel level, Warden warden) {
		PathfinderMob mob = warden.mob;
		Hunt hunt = hunt(level.getServer());
		if (hunt.hall().isEmpty() || !hunt.built() || mob.tickCount % 40 != 0) {
			return;
		}
		BlockPos hall = hunt.hall().get();
		BlockPos post = hall.offset(3 + (int)Math.floorMod(mob.getUUID().getLeastSignificantBits(), 9), 1, 6);
		if (mob.position().distanceTo(Vec3.atBottomCenterOf(post)) > 3.0) {
			mob.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 0.8);
		}
	}

	private static boolean unseen(ServerLevel level, PathfinderMob mob) {
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.isAlive() && (player.distanceTo(mob) < UNSEEN || player.distanceTo(mob) < UNSEEN * 2.0 && player.hasLineOfSight(mob))) {
				return false;
			}
		}
		return true;
	}

	/** {@code canister} is home: it waits for a tank. */
	private static void keeps(MinecraftServer server, ItemStack canister) {
		if (powers("note", new Class<?>[] {ItemStack.class}, canister) instanceof String note && !note.isEmpty()) {
			Hunt hunt = hunt(server);
			List<String> all = new ArrayList<>(hunt.canisters());
			all.add(note);
			set(server, hunt.canisters(all));
		}
	}

	// ---- the hall ---------------------------------------------------------------------------------------------------------
	// Floor's north-west corner at the hall's position; 15 by 11 inside, its stair coming down from the south.

	private static final int WIDE = 15, DEEP = 11, HIGH = 5, STAIR = 14;

	/** The watch is already home on the open floor between the cells and the stair. */
	private static boolean onHallFloor(PathfinderMob mob, BlockPos hall) {
		int x = mob.getBlockX() - hall.getX(), z = mob.getBlockZ() - hall.getZ();
		return mob.getBlockY() == hall.getY() + 1 && x >= 0 && x < WIDE && z > 3 && z < DEEP;
	}

	/** The foot of the stair, just inside the door. */
	private static Vec3 door(BlockPos hall) {
		return Vec3.atBottomCenterOf(hall.offset(7, 1, DEEP - 1));
	}

	static BlockPos cell(BlockPos hall, int which) {
		return hall.offset(2 + which * 4, 1, 1);
	}

	/** The cell with the chain in it, and the barrel a prisoner's weapons go in. */
	private static final int CHAINED = 2;
	static final BlockPos STORE = new BlockPos(13, 1, 5);
	static final int[] TANKS = {1, 3, 5, 9, 11, 13};

	/** Planned, not built: once somebody is near and the land is there (or, with {@code brought}, somebody's being carried to it in the black), it's dug. */
	private static void raise(ServerLevel level, Hunt hunt, boolean brought) {
		BlockPos plan = hunt.hall().get();
		ServerPlayer near = null;
		double by = BUILD;
		for (ServerPlayer player : level.players()) {
			double away = Math.hypot(player.getX() - plan.getX(), player.getZ() - plan.getZ());
			if (!player.isSpectator() && away < by) {
				near = player;
				by = away;
			}
		}
		if (near == null && !brought || !level.isPositionEntityTicking(plan)) {
			return;
		}
		Vec3 about = new Vec3(plan.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, plan.getX(), plan.getZ()), plan.getZ());
		Vec3 ground = null;
		for (int i = 0; i < 12 && ground == null; i++) {
			ground = ShellNightFolk.ground(level, about, 0.0, 24.0);
			if (ground != null && !room(level, BlockPos.containing(ground), near)) {
				ground = null;
			}
		}
		if (ground == null) {
			if (brought ? level.isPositionEntityTicking(plan.offset(32, 0, 32)) : by < 48.0) {
				if (++noGround >= 8) {
					// (no good: somewhere else, when they next come)
					noGround = 0;
					set(level.getServer(), hunt.hall(null, false));
				}
			}
			return;
		}
		noGround = 0;
		BlockPos hall = BlockPos.containing(ground).below(HIGH + 1);
		build(level, hall);
		set(level.getServer(), hunt(level.getServer()).hall(hall, true));
		stock(level, hunt(level.getServer()), people(level, hall));
		cells(level);
	}

	/** Whether there's land for it all at {@code top}, and nobody stands on it. */
	private static boolean room(ServerLevel level, BlockPos top, @Nullable ServerPlayer near) {
		if (near != null && near.distanceToSqr(Vec3.atBottomCenterOf(top)) < 24.0 * 24.0) {
			return false;
		}
		for (int x = -2; x <= WIDE + 2; x += 6) {
			for (int z = -2; z <= DEEP + STAIR + 2; z += 7) {
				if (!level.isPositionEntityTicking(top.offset(x, 0, z))) {
					return false;
				}
			}
		}
		return true;
	}

	/** The hall, dug in at {@code hall}: stone brick and weathered copper, a great bell over the middle of it, six tanks and three cells. */
	static void build(ServerLevel level, BlockPos hall) {
		RandomSource random = level.getRandom();
		for (int x = -1; x <= WIDE; x++) {
			for (int z = -1; z <= DEEP; z++) {
				for (int y = 0; y <= HIGH; y++) {
					boolean wall = x == -1 || x == WIDE || z == -1 || z == DEEP;
					BlockState state = y == 0 ? floor(random) : y == HIGH ? Blocks.STONE_BRICKS.defaultBlockState()
						: wall ? y == 4 ? Blocks.CUT_COPPER.waxed().weathered().defaultBlockState() : brick(random) : Blocks.AIR.defaultBlockState();
					put(level, hall.offset(x, y, z), state);
				}
			}
		}
		// three cells along the north: brick between them, bars across the front, an iron door with a lever by it
		for (int z = 0; z <= 2; z++) {
			for (int x : new int[] {0, 4, 8, 12, 13, 14}) {
				for (int y = 1; y < HIGH; y++) {
					put(level, hall.offset(x, y, z), brick(random));
				}
			}
		}
		for (int i = 0; i < 3; i++) {
			int x0 = 1 + i * 4;
			for (int y = 1; y < HIGH; y++) {
				put(level, hall.offset(x0 - 1, y, 3), Blocks.STONE_BRICKS.defaultBlockState());
				for (int x = x0; x <= x0 + 2; x++) {
					put(level, hall.offset(x, y, 3), Blocks.IRON_BARS.defaultBlockState().setValue(CrossCollisionBlock.EAST, true).setValue(CrossCollisionBlock.WEST, true));
				}
			}
			BlockState door = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
			put(level, hall.offset(x0, 1, 3), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
			put(level, hall.offset(x0, 2, 3), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
			put(level, hall.offset(x0 - 1, 2, 4), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL).setValue(LeverBlock.FACING, Direction.SOUTH));
			// (none in the cell with the chain: it's dark enough in there to work at a shackle)
			put(level, hall.offset(x0 + 1, HIGH - 1, 1), i == CHAINED ? Blocks.AIR.defaultBlockState() : Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		}
		for (int y = 1; y < HIGH; y++) {
			put(level, hall.offset(12, y, 3), Blocks.STONE_BRICKS.defaultBlockState());
		}
		for (int i = 0; i < TANKS.length; i++) {
			if (powers("tank", new Class<?>[] {boolean.class, Direction.class}, i == 2 || i == 3, Direction.NORTH) instanceof BlockState tank) {
				put(level, hall.offset(TANKS[i], 1, DEEP - 2), tank);
			}
		}
		// the great bell, hung over the middle of the floor, and light to work by
		put(level, hall.offset(7, HIGH - 1, 6), Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.CEILING));
		for (int x : new int[] {2, 7, 12}) {
			put(level, hall.offset(x, HIGH - 1, 8), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		}
		put(level, hall.offset(3, 1, 5), Blocks.SMITHING_TABLE.defaultBlockState());
		put(level, hall.offset(11, 1, 5), Blocks.ANVIL.defaultBlockState());
		put(level, hall.offset(STORE), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
		// the stair, down from the south through an open arch
		for (int x = 6; x <= 8; x++) {
			for (int y = 1; y <= 3; y++) {
				put(level, hall.offset(x, y, DEEP), Blocks.AIR.defaultBlockState());
			}
		}
		for (int k = 1; k <= STAIR; k++) {
			int z = DEEP + k, y = k - 1, land = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hall.getX() + 7, hall.getZ() + z) - hall.getY();
			if (y >= land) {
				// (out on the hillside)
				break;
			}
			for (int x = 5; x <= 9; x++) {
				for (int up = y; up <= y + 4; up++) {
					BlockPos at = hall.offset(x, up, z);
					if (x == 5 || x == 9) {
						if (up < land) {
							put(level, at, brick(random));
						}
					} else if (up > y) {
						put(level, at, Blocks.AIR.defaultBlockState());
					} else {
						put(level, at, k == 1 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
						put(level, at.below(), Blocks.STONE_BRICKS.defaultBlockState());
					}
				}
			}
		}
		level.playSound(null, hall, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 2.0F, 0.5F);
	}

	private static BlockState brick(RandomSource random) {
		int roll = random.nextInt(10);
		return (roll < 7 ? Blocks.STONE_BRICKS : roll < 9 ? Blocks.CRACKED_STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS).defaultBlockState();
	}

	private static BlockState floor(RandomSource random) {
		int roll = random.nextInt(8);
		return (roll < 5 ? Blocks.POLISHED_ANDESITE : roll < 7 ? Blocks.STONE_BRICKS : Blocks.CRACKED_STONE_BRICKS).defaultBlockState();
	}

	private static void put(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	/** The watch, and who they've locked up: how many of those there are. */
	static int people(ServerLevel level, BlockPos hall) {
		for (int i = 0; i < WATCH; i++) {
			PathfinderMob mob = warden(level, Vec3.atBottomCenterOf(hall.offset(4 + i * 3, 1, 6)));
			if (mob == null) {
				return 0;
			}
			mob.addTag(WATCH_TAG);
			WARDENS.put(mob.getUUID(), new Warden(mob, Mode.WATCH));
		}
		RandomSource random = level.getRandom();
		int many = 2 + random.nextInt(2), held = 0;
		for (int i = 0; i < many; i++) {
			PathfinderMob captive = McaCompat.talePerson(level, Vec3.atBottomCenterOf(cell(hall, i % CHAINED)), null, random.nextBoolean(), "", false);
			if (captive != null) {
				captive.addTag(CAPTIVE);
				if (held > 0 && random.nextInt(BAD) < 2 || held == 0 && random.nextInt(BAD) == 0) {
					captive.addTag(GONE_BAD);
				}
				captive.setPersistenceRequired();
				CAPTIVES.add(captive);
				held++;
			}
		}
		return held;
	}

	/** What they've brought home goes into the empty tanks; and with {@code samples}, one for each of those in the cells. */
	static void stock(ServerLevel level, Hunt hunt, int samples) {
		BlockPos hall = hunt.hall().orElse(null);
		if (hall == null || samples == 0 && hunt.canisters().isEmpty() || !level.isPositionEntityTicking(hall)) {
			return;
		}
		List<String> waiting = new ArrayList<>(hunt.canisters());
		for (int i = 0; i < samples; i++) {
			if (powers("sample", new Class<?>[] {RandomSource.class}, level.getRandom()) instanceof String note) {
				waiting.add(note);
			}
		}
		for (int i = 0; i < TANKS.length && !waiting.isEmpty(); i++) {
			if (Boolean.TRUE.equals(powers("stock", new Class<?>[] {ServerLevel.class, BlockPos.class, String.class}, level, hall.offset(TANKS[i], 1, DEEP - 2), waiting.get(0)))) {
				waiting.remove(0);
			}
		}
		set(level.getServer(), hunt(level.getServer()).canisters(waiting));
	}

	/** Those they've locked up: once out of the cell, they thank whoever's nearest and go home. */
	static void captives(ServerLevel level) {
		if (CAPTIVES.isEmpty()) {
			return;
		}
		Hunt hunt = hunt(level.getServer());
		BlockPos hall = hunt.hall().orElse(null);
		for (PathfinderMob captive : new ArrayList<>(CAPTIVES)) {
			if (captive.isRemoved() || !captive.isAlive()) {
				CAPTIVES.remove(captive);
				continue;
			}
			boolean locked = false;
			if (hall != null) {
				for (int i = 0; i < 3; i++) {
					Vec3 middle = Vec3.atBottomCenterOf(cell(hall, i));
					if (new AABB(middle, middle).inflate(1.6, 2.5, 1.6).contains(captive.position())) {
						locked = true;
					}
				}
			}
			boolean bad = captive.entityTags().contains(GONE_BAD);
			if (locked && !captive.entityTags().contains(FREE)) {
				if (bad && level.getRandom().nextInt(3) == 0) {
					// (there's something in them yet, for whoever looks before they pull the lever)
					level.sendParticles(ParticleTypes.SQUID_INK, captive.getX(), captive.getEyeY() - 0.1, captive.getZ(), 2, 0.12, 0.08, 0.12, 0.0);
				}
				continue;
			}
			if (bad) {
				// the black comes up over them, and they go for whoever's there
				captive.removeTag(GONE_BAD);
				powers("turnsBad", new Class<?>[] {ServerLevel.class, LivingEntity.class}, level, captive);
				ShellNightFolk.say(level, captive, level.getNearestPlayer(captive, 24.0) instanceof ServerPlayer player ? player : null,
					"shell_hunters.bad." + level.getRandom().nextInt(3), Speech.RED);
				continue;
			}
			if (hunted(captive)) {
				continue;
			}
			if (!captive.entityTags().contains(FREE)) {
				captive.addTag(FREE);
				ServerPlayer near = level.getNearestPlayer(captive, 24.0) instanceof ServerPlayer player ? player : null;
				ShellNightFolk.say(level, captive, near, "shell_hunters.freed." + level.getRandom().nextInt(4), Speech.GOLD);
			}
			if (unseen(level, captive)) {
				CAPTIVES.remove(captive);
				goesBack(level, captive);
			} else if (hall != null && captive.getNavigation().isDone()) {
				Vec3 out = Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hall.offset(7, 0, DEEP + STAIR + 8)));
				captive.getNavigation().moveTo(out.x, out.y, out.z, 1.0);
			}
		}
	}

	/** {@code captive} is out of everybody's sight: home, where they were taken; or gone, if they were only ever somebody in a cell. */
	private static void goesBack(ServerLevel level, PathfinderMob captive) {
		BlockPos from = captive.getAttached(FROM_HOME);
		if (from == null) {
			McaCompat.vanish(captive);
			return;
		}
		captive.removeAttached(FROM_HOME);
		captive.removeTag(CAPTIVE);
		captive.removeTag(FREE);
		level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(from), 1);
		level.getChunk(from.getX() >> 4, from.getZ() >> 4);
		captive.getNavigation().stop();
		captive.teleportTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5);
	}

	/** Nobody's on watch on their feet there, and nobody's in its cells: that's the last of them, and no more bands come. */
	private static boolean broken(ServerLevel level, Hunt hunt) {
		BlockPos hall = hunt.hall().get();
		if (!level.isPositionEntityTicking(hall) || level.getNearestPlayer(hall.getX(), hall.getY(), hall.getZ(), 64.0, false) == null) {
			return false;
		}
		boolean watched = WARDENS.values().stream().anyMatch(w -> w.mode == Mode.WATCH && w.mob.isAlive() && !Downed.isDowned(w.mob));
		return !watched && CAPTIVES.stream().allMatch(c -> c.entityTags().contains(FREE));
	}

	// ---- for operators (Powers' /blackshell), and for the tests ------------------------------------------------------------

	/** Called by Powers (reflection): a band comes for {@code player} now. */
	public static boolean tries(ServerLevel level, ServerPlayer player) {
		MinecraftServer server = level.getServer();
		long now = server.overworld().getGameTime();
		if (!hunting(server)) {
			set(server, hunt(server).out(now + HUNTS, now + BETWEEN));
		}
		return band(level, player);
	}

	/** Called by Powers (reflection): their hall is dug a little way from {@code player}, people and all. */
	public static boolean digs(ServerLevel level, ServerPlayer player) {
		Hunt hunt = hunt(level.getServer());
		if (hunt.built() && !hunt.broken()) {
			return false;
		}
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0).normalize().scale(34.0);
		BlockPos plan = BlockPos.containing(player.position().add(look));
		long now = level.getGameTime();
		set(level.getServer(), new Hunt(Math.max(hunt.until(), now + HUNTS), Math.max(hunt.next(), now + BETWEEN), Optional.of(plan), false, false, hunt.canisters(), hunt.held()));
		raise(level, hunt(level.getServer()), false);
		return hunt(level.getServer()).built();
	}

	static @Nullable BlockPos hall(MinecraftServer server) {
		return hunt(server).hall().orElse(null);
	}
}
