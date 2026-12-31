package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.arsenal.ArsenalStanding;
import com.jaymospowers.power.chrono.future.FutureGuns;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.PatrolStart;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farwatch.FarwatchJoining;
import com.jaymospowers.power.zfighter.farwatch.FarwatchTrial;
import com.jaymospowers.power.zfighter.farwatch.PatrolCells;
import com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold;
import com.jaymospowers.power.zfighter.others.WayOut;
import com.jaymospowers.power.zfighter.others.WorldDoors;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Working for the Farwatch (Andy's picks, 2026-12-29). One of them can take a case off the board on their rock ({@link CaseRoom}), or from any
 * of them they talk to. One at a time:
 * <ul>
 * <li>{@link Kind#HIDES}: somebody from another world gone to ground where a player walked, on a day gone by. Find them, and beat them.</li>
 * <li>{@link Kind#LEFT}: something from another time in a chest there. Get it out of the day before somebody finds it.</li>
 * <li>{@link Kind#WORLDS}: somebody hiding likewise, on another world you know, today.</li>
 * <li>{@link Kind#HOME}: somebody the Patrol wants gone to ground near where you last stood on the Overworld, today: what a Rookie or an Officer
 * of theirs is given.</li>
 * <li>{@link Kind#SELF}: the evil you from the Wroth goes back to the first day your bed stood where it stands, to burn the house round it. Beat
 * them, and what they did there is undone. Fall, or leave them to it, and it's real today ({@link PastChanges}).</li>
 * </ul>
 * The Farwatch's Patrol work off the same board ({@link #may}): from Sergeant up they're given days and other worlds too, with a gate stood up for
 * them ({@link #way}), and every case closed counts toward their rank as an arrest does ({@link ZFighterPatrol#caseClosed}).
 * <p>
 * Closing them earns promotions ({@link #RANKS}): more days on the Waydial's second ring, and more later. A case left alone waits; nothing
 * happens to anybody who isn't there.
 */
public final class Cases {
	public enum Kind {
		HIDES, LEFT, WORLDS, SELF, HOME;

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}

		/** Whether it's about somebody who's there today, not on a day gone by. */
		public boolean today() {
			return this == WORLDS || this == HOME;
		}
	}

	// ---- tuning ----
	/** How many closed cases each standing takes, and how many days back its ring turns (0: all of them). */
	static final int[] RANKS = {0, 2, 5, 9}, REACH = {7, 30, 0, 0};
	/** The board has this many at once, and new ones after this long (ticks). */
	private static final int OFFERS = 3, NEW_ONES = 24000;
	/** From this far off it starts (blocks); this near somebody's found; and the house round a bed. */
	private static final double STARTS = 64.0, FOUND = 9.0, HOUSE = 12.0;
	/** How far off, on another world, from where you last stood. */
	private static final int OFF_LEAST = 50, OFF_MOST = 130;
	/** From this rank of the Patrol (Sergeant) they're given days and other worlds. */
	static final int SERGEANT = 2;
	/** A gate for a case comes out this far from it (blocks). */
	private static final double GATE_OFF = 40.0;
	/** How long till something left in the wrong time is found, once you're near it (ticks). */
	private static final int FINDS = 6000;
	/** How tough and how hard-hitting whoever's hiding is, and what each promotion adds. */
	private static final double HEALTH = 50.0, HEALTH_MORE = 15.0;
	private static final float BLOW = 5.0F, BLOW_MORE = 1.0F;
	/** The same for a new patrolman's first. */
	private static final double HEALTH_FIRST = 18.0;
	private static final float BLOW_FIRST = 2.0F;
	/** The evil you: how tough, how far off they come from, and how often they set something alight (ticks). */
	private static final double SELF_HEALTH = 80.0, SELF_FROM = 14.0;
	private static final int LIGHTS = 30;
	/** How long somebody who's given up stands there before they're fetched (ticks), and the most the board holds. */
	private static final int GIVES_UP = 60, MOST_ON = 6;
	private static final int EVERY = 5, GUIDES = 40, LINES = 3, COLOR = 0xFFE0C8B0;
	/** Nearer than this (blocks) it's "close", with no way given. */
	private static final int CLOSE = 20;
	/** On whoever a case is about: they're gone with it. */
	private static final String TAG = "jaymospowers_case", EVIDENCE = "jaymospowers_case";

	/** One case: on which day (none: today), in which world, and where (at its level's own heights). */
	public record Case(Kind kind, int day, String realm, BlockPos at) {
		static final Codec<Case> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.xmap(Kind::valueOf, Kind::name).fieldOf("kind").forGetter(Case::kind),
			Codec.INT.optionalFieldOf("day", PastVisits.NONE).forGetter(Case::day),
			Codec.STRING.optionalFieldOf("realm", "minecraft:overworld").forGetter(Case::realm),
			BlockPos.CODEC.fieldOf("at").forGetter(Case::at)).apply(i, Case::new));
	}

	/** On a player: how many they've closed, the one they're on, what the board has for them, and since when (the game's time). */
	record Desk(int closed, Optional<Case> on, List<Case> board, long since) {
		static final Desk NEW = new Desk(0, Optional.empty(), List.of(), Long.MIN_VALUE / 2);
		static final Codec<Desk> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("closed", 0).forGetter(Desk::closed),
			Case.CODEC.optionalFieldOf("on").forGetter(Desk::on),
			Case.CODEC.listOf().optionalFieldOf("board", List.of()).forGetter(Desk::board),
			Codec.LONG.optionalFieldOf("since", NEW_SINCE).forGetter(Desk::since)).apply(i, Desk::new));
	}

	private static final long NEW_SINCE = Long.MIN_VALUE / 2;
	public static final AttachmentType<Desk> DESK = AttachmentRegistry.create(JaymosPowers.id("farwatch_desk"), b -> b.persistent(Desk.CODEC).copyOnDeath());

	/** A case that's going on: whoever it's about, or the chest it's in. */
	private static final class Going {
		final Case about;
		final int began;
		@Nullable PathfinderMob who;
		boolean found;
		int slot = -1;
		/** When they're taken off to the cells (the server's tick), once they've given up. */
		int taken;
		/** What had been changed in the day before the evil you came ({@link PastChanges#mark}). */
		PastChanges.@Nullable Mark before;

		Going(Case about, int began) {
			this.about = about;
			this.began = began;
		}
	}

	private static final Map<UUID, Going> GOING = new HashMap<>();
	private static boolean making;

	private Cases() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> GOING.clear());
		ServerLivingEntityEvents.ALLOW_DEATH.register((dying, source, amount) -> !(dying instanceof PathfinderMob mob && dying.entityTags().contains(TAG)
			&& !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && givesUp(mob)));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!making && entity.entityTags().contains(TAG) && GOING.values().stream().noneMatch(going -> going.who == entity)) {
				// (left standing when the world was last saved)
				level.getServer().execute(entity::discard);
			}
		});
	}

	/** Whoever {@code mob} is, they've had enough: they give up where they'd have died, and somebody comes for them. False if they're not one to be brought in. */
	private static boolean givesUp(PathfinderMob mob) {
		for (Going going : GOING.values()) {
			if (going.who == mob && going.taken == 0 && (going.about.kind() == Kind.HIDES || going.about.kind().today())) {
				going.taken = mob.level().getServer().getTickCount() + GIVES_UP;
				mob.setHealth(1.0F);
				mob.setPermanentlyInvulnerable(true);
				mob.setTarget(null);
				mob.getNavigation().stop();
				mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				speaks(mob, "caught");
				return true;
			}
		}
		return false;
	}

	/** Another for {@code player}'s board, out of somebody in the cells ({@code farwatch.PatrolCells}): what it's called, or null if there's no room for it. */
	public static @Nullable Component lead(ServerPlayer player) {
		Desk desk = desk(player);
		if (desk.board().size() >= MOST_ON) {
			return null;
		}
		Case one = far(player) && player.getRandom().nextBoolean() ? elsewhere(player, player.getRandom()) : null;
		if (one == null) {
			one = home(player, Level.OVERWORLD, player.getRandom());
		}
		List<Case> board = new ArrayList<>(desk.board());
		board.add(one);
		player.setAttached(DESK, new Desk(desk.closed(), desk.on(), List.copyOf(board), desk.since()));
		return title(one);
	}

	static Desk desk(ServerPlayer player) {
		return player.getAttachedOrElse(DESK, Desk.NEW);
	}

	/** How many cases {@code player} has closed. */
	public static int closed(ServerPlayer player) {
		return desk(player).closed();
	}

	/** {@code player}'s standing (0-3), by the cases they've closed. */
	public static int rank(ServerPlayer player) {
		return rank(desk(player).closed());
	}

	static int rank(int closed) {
		int rank = 0;
		while (rank + 1 < RANKS.length && closed >= RANKS[rank + 1]) {
			rank++;
		}
		return rank;
	}

	/** How many days back {@code player}'s ring turns; 0 for all there are. */
	public static int reach(ServerPlayer player) {
		return REACH[rank(player)];
	}

	/** Whether {@code player} works cases at all: they're one of the Farwatch, or of its Patrol; and not one a realm wants. */
	public static boolean may(ServerPlayer player) {
		return (FarwatchJoining.joined(player) || ZFighterPatrol.member(player)) && !(ZFighterPatrol.member(player) && ZFighterPatrol.wanted(player));
	}

	/** Whether {@code player} is up against themselves over a house on a day gone by, which is burning whatever they do. */
	public static boolean burning(ServerPlayer player) {
		Going going = GOING.get(player.getUUID());
		return going != null && going.about.kind() == Kind.SELF;
	}

	/** Whether {@code player} may be given days gone by, and other worlds. */
	private static boolean far(ServerPlayer player) {
		return FarwatchJoining.joined(player) || ZFighterPatrol.standing(player) >= SERGEANT;
	}

	private static ResourceKey<Level> realm(Case one) {
		return ResourceKey.create(Registries.DIMENSION, Identifier.parse(one.realm()));
	}

	// ---------------------------------------------------------------- the board

	/** What the board has for {@code player}: what it had, or new ones if that's a day ago. */
	static CompletableFuture<Desk> board(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Desk desk = desk(player);
		long now = server.overworld().getGameTime();
		if (now - desk.since() < NEW_ONES && !desk.board().isEmpty()) {
			return CompletableFuture.completedFuture(desk);
		}
		RandomSource random = player.getRandom();
		int last = PastDays.today() - 1, reach = reach(player), first = Math.max(PastDays.first(), reach == 0 ? Integer.MIN_VALUE : last + 1 - reach);
		List<CompletableFuture<@Nullable Case>> all = new ArrayList<>();
		boolean far = far(player);
		if (far && first <= last) {
			all.add(walked(player, Kind.HIDES, PastDays.near(random.nextIntBetweenInclusive(first, last)), random.nextInt()));
			all.add(walked(player, Kind.LEFT, PastDays.near(random.nextIntBetweenInclusive(first, last)), random.nextInt()));
			if (rank(player) > 0) {
				all.add(house(player, first));
			}
		}
		if (far) {
			all.add(CompletableFuture.completedFuture(elsewhere(player, random)));
		}
		for (int i = ZFighterPatrol.standing(player) < 0 ? 2 : far ? 1 : 0; i < 2; i++) {
			all.add(CompletableFuture.completedFuture(home(player, Level.OVERWORLD, random)));
		}
		return CompletableFuture.allOf(all.toArray(CompletableFuture[]::new)).handleAsync((done, failed) -> {
			List<Case> cases = new ArrayList<>();
			for (var one : all) {
				if (!one.isCompletedExceptionally() && one.join() != null) {
					cases.add(one.join());
				}
			}
			while (cases.size() > OFFERS) {
				cases.remove(random.nextInt(cases.size()));
			}
			Desk was = desk(player), fresh = new Desk(was.closed(), was.on(), List.copyOf(cases), now);
			player.setAttached(DESK, fresh);
			return fresh;
		}, server);
	}

	/** One about somewhere a player walked on {@code day}. */
	private static CompletableFuture<@Nullable Case> walked(ServerPlayer player, Kind kind, int day, int which) {
		int[] band = {-64 + 16 * PastLand.shift(player.level().getServer().overworld()), 0};
		band[1] = band[0] + 384;
		UUID id = player.getUUID();
		return PastDays.cast(day).thenApply(cast -> {
			List<PastStore.Step> steps = cast.players().getOrDefault(id, cast.players().values().stream().findFirst().orElse(List.of())).stream()
				.filter(step -> step.y() > band[0] && step.y() < band[1] && (step.how() & PastDays.GROUND) != 0).toList();
			if (steps.isEmpty()) {
				return null;
			}
			PastStore.Step at = steps.get(Math.floorMod(which, steps.size()));
			return new Case(kind, day, "minecraft:overworld", BlockPos.containing(at.x(), at.y(), at.z()));
		});
	}

	/** The one about the house round {@code player}'s bed: the first day it stood, from {@code first} on. */
	private static CompletableFuture<@Nullable Case> house(ServerPlayer player, int first) {
		ServerPlayer.RespawnConfig config = player.getRespawnConfig();
		if (config == null || config.respawnData().dimension() != Level.OVERWORLD) {
			return CompletableFuture.completedFuture(null);
		}
		BlockPos bed = config.respawnData().pos();
		long chunk = ChunkPos.pack(bed.getX() >> 4, bed.getZ() >> 4);
		int last = PastDays.today() - 1;
		boolean now = player.level().getServer().overworld().getChunkSource().getChunkNow(bed.getX() >> 4, bed.getZ() >> 4) instanceof LevelChunk here && here.getBlockState(bed).is(BlockTags.BEDS);
		return CompletableFuture.supplyAsync(() -> {
			for (int day = first; day <= last; day++) {
				if (PastDays.near(day) == day && PastDays.found(chunk, day)) {
					PastSection then = PastDays.stood(chunk, bed.getY() >> 4, day).join();
					if (then == null ? now : then.at(bed.getX(), bed.getY(), bed.getZ()).is(BlockTags.BEDS)) {
						return new Case(Kind.SELF, day, "minecraft:overworld", bed);
					}
				}
			}
			return null;
		}, net.minecraft.util.Util.backgroundExecutor());
	}

	/** One on another world {@code player} can open a door to. */
	private static @Nullable Case elsewhere(ServerPlayer player, RandomSource random) {
		List<ResourceKey<Level>> worlds = WorldDoors.worlds(player).stream().filter(realm -> realm != Level.OVERWORLD && realm != Level.END && realm != Level.NETHER).toList();
		if (worlds.isEmpty()) {
			return null;
		}
		return off(player, Kind.WORLDS, worlds.get(random.nextInt(worlds.size())), random);
	}

	/** One on {@code realm}, today, near where {@code player} is or last stood there. */
	private static Case home(ServerPlayer player, ResourceKey<Level> realm, RandomSource random) {
		return off(player, Kind.HOME, realm, random);
	}

	private static Case off(ServerPlayer player, Kind kind, ResourceKey<Level> realm, RandomSource random) {
		Vec3 stood = Stacked.realm(player) == realm ? player.position() : WorldDoors.stood(player, realm);
		Vec3 near = stood != null ? stood : Vec3.atBottomCenterOf(player.level().getServer().overworld().getRespawnData().pos());
		double a = random.nextDouble() * Math.PI * 2.0;
		int off = random.nextIntBetweenInclusive(OFF_LEAST, OFF_MOST);
		return new Case(kind, PastVisits.NONE, realm.identifier().toString(), BlockPos.containing(near.x + Math.cos(a) * off, near.y, near.z + Math.sin(a) * off));
	}

	/** {@code player} takes the {@code index}th on the board, or, for -1, gives back the one they're on. */
	static void take(ServerPlayer player, int index) {
		Desk desk = desk(player);
		if (!may(player) || index >= desk.board().size()) {
			return;
		}
		stops(player, false);
		if (index < 0) {
			player.setAttached(DESK, new Desk(desk.closed(), Optional.empty(), desk.board(), desk.since()));
			return;
		}
		Case one = desk.board().get(index);
		List<Case> left = new ArrayList<>(desk.board());
		left.remove(index);
		on(player, one, left);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.8F);
		say(player, title(one), ChatFormatting.GOLD);
	}

	/** {@code player} is on {@code one}, with {@code left} on the board, and whatever they were on before. */
	private static void on(ServerPlayer player, Case one, List<Case> left) {
		Desk desk = desk(player);
		List<Case> board = new ArrayList<>(left);
		desk.on().ifPresent(board::add);
		player.setAttached(DESK, new Desk(desk.closed(), Optional.of(one), List.copyOf(board), desk.since()));
	}

	/** Whether a gate can be stood up to the case {@code player} is on: to its day, or its world. */
	static boolean hasWay(ServerPlayer player, Case one) {
		return one.kind() != Kind.HOME && far(player) && !PastVisits.in(player);
	}

	/** A round gate beside {@code player} to where their case is: to the day it's on, near the place, or to another world. */
	public static void way(ServerPlayer player) {
		Case one = desk(player).on().orElse(null);
		if (one == null || !may(player) || !hasWay(player, one)) {
			return;
		}
		ArsenalStanding.End near = null;
		for (int i = 0; i < 4 && near == null; i++) {
			near = ArsenalStanding.near(player, player.getYRot() + 90.0F * i);
		}
		if (near == null) {
			say(player, Component.translatable("message.jaymospowers.world_door.no_room"), ChatFormatting.GOLD);
			return;
		}
		if (one.kind() == Kind.WORLDS) {
			WorldDoors.open(player, realm(one), near);
			return;
		}
		double a = player.getRandom().nextDouble() * Math.PI * 2.0;
		Vec3 at = Vec3.atBottomCenterOf(one.at()).subtract(0.0, 16.0 * PastLand.shift(player.level().getServer().overworld()), 0.0),
			want = at.add(Math.cos(a) * GATE_OFF, 0.0, Math.sin(a) * GATE_OFF);
		// (only where somebody had been by then is there any land)
		if (!PastDays.found(ChunkPos.pack(Mth.floor(want.x) >> 4, Mth.floor(want.z) >> 4), one.day())) {
			want = at;
		}
		if (!PastVisits.gate(player, near, one.day(), want)) {
			say(player, Component.translatable("message.jaymospowers.past.busy"), ChatFormatting.GOLD);
			return;
		}
		player.level().playSound(null, near.pos().x, near.pos().y, near.pos().z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.6F);
		player.level().playSound(null, near.pos().x, near.pos().y, near.pos().z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.0F, 0.6F);
		say(player, Component.translatable("message.jaymospowers.past.opens", one.day()), ChatFormatting.GOLD);
	}

	/**
	 * {@code player} is on a case fit to be watched on ({@code farwatch.FarwatchTrial}): somebody gone to ground on one of the last days, with the gate
	 * to it stood up; or, with no day to go to, somebody near where they are now. The case, on the server's thread.
	 */
	public static CompletableFuture<Case> trial(ServerPlayer player) {
		int last = PastDays.today() - 1, first = Math.max(PastDays.first(), last + 1 - REACH[0]);
		CompletableFuture<@Nullable Case> found = first > last || PastVisits.in(player) ? CompletableFuture.completedFuture(null)
			: walked(player, Kind.HIDES, PastDays.near(player.getRandom().nextIntBetweenInclusive(first, last)), player.getRandom().nextInt());
		return found.exceptionally(failed -> null).thenApplyAsync(past -> {
			ResourceKey<Level> realm = Stacked.realm(player);
			Case one = past != null ? past : home(player, realm == SpaceFlight.DEEP_SPACE || realm == FarwatchHold.LEVEL ? Level.OVERWORLD : realm, player.getRandom());
			stops(player, false);
			on(player, one, desk(player).board());
			if (past != null) {
				way(player);
			}
			return one;
		}, player.level().getServer());
	}

	/** {@code player}'s first ({@code PatrolStart}): somebody by {@code at} on the Overworld, today, who goes easy. */
	public static void first(ServerPlayer player, BlockPos at) {
		stops(player, false);
		Case one = new Case(Kind.HOME, PastVisits.NONE, Level.OVERWORLD.identifier().toString(), at);
		on(player, one, desk(player).board());
		say(player, title(one), ChatFormatting.GOLD);
	}

	/** Whether {@code player} is on {@code one} still. */
	public static boolean on(ServerPlayer player, Case one) {
		return desk(player).on().filter(one::equals).isPresent();
	}

	public static Component title(Case one) {
		return one.kind().today() ? Component.translatable("case.jaymospowers." + one.kind().key(), WorldDoors.name(one.realm())) : Component.translatable("case.jaymospowers." + one.kind().key(), one.day());
	}

	/** How a case stands: a name for the point it's at, and what a line about it names (the way there, the day), if anything. */
	public record Stand(String at, @Nullable Component names) {
	}

	/** How the case {@code player} is on stands just now, for whoever is with them to speak of; null if they're on none. */
	public static @Nullable Stand stands(ServerPlayer player) {
		Case one = player.hasAttached(DESK) ? desk(player).on().orElse(null) : null;
		if (one == null) {
			return null;
		}
		Vec3 at = here(player, one);
		if (at == null) {
			return one.kind().today() ? new Stand("away", null) : new Stand("day", Component.literal(Integer.toString(one.day())));
		}
		Going going = GOING.get(player.getUUID());
		if (one.kind() == Kind.SELF) {
			return new Stand("self", null);
		}
		boolean thing = one.kind() == Kind.LEFT;
		if (thing && player.getInventory().contains(Cases::evidence)) {
			return new Stand("have", null);
		}
		if (!thing && going != null && going.taken > 0) {
			return new Stand("caught", null);
		}
		if (!thing && going != null && going.found) {
			return new Stand("found", null);
		}
		Vec3 to = going != null && going.who != null ? going.who.position() : at;
		return away(player, to) < CLOSE ? new Stand(thing ? "thing_near" : "near", null) : new Stand(thing ? "thing" : "search", way(player, to));
	}

	/** How far off {@code to} is over the ground (blocks). */
	private static int away(ServerPlayer player, Vec3 to) {
		double dx = to.x - player.getX(), dz = to.z - player.getZ();
		return (int) Math.sqrt(dx * dx + dz * dz);
	}

	/** "About so many blocks north." */
	private static Component way(ServerPlayer player, Vec3 to) {
		double dx = to.x - player.getX(), dz = to.z - player.getZ();
		return Component.translatable("message.jaymospowers.case.way." + Math.floorMod((int) Math.round(Math.atan2(dx, -dz) / (Math.PI / 4.0)), 8), away(player, to) / 10 * 10);
	}

	static Component text(Case one) {
		return Component.translatable("case.jaymospowers." + one.kind().key() + ".text");
	}

	// ---------------------------------------------------------------- going on

	/** Where {@code one} is, at the heights of the level {@code player} is in; null if they aren't in that day or that world. */
	private static @Nullable Vec3 here(ServerPlayer player, Case one) {
		if (one.kind().today()) {
			return Stacked.realm(player) == realm(one) ? Vec3.atBottomCenterOf(one.at()) : null;
		}
		return PastVisits.in(player) && PastVisits.day(player) == one.day()
			? Vec3.atBottomCenterOf(one.at()).subtract(0.0, 16.0 * PastLand.shift(player.level().getServer().overworld()), 0.0) : null;
	}

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			Case one = player.hasAttached(DESK) ? desk(player).on().orElse(null) : null;
			Vec3 at = one == null || !player.isAlive() || player.isSpectator() ? null : here(player, one);
			if (at == null) {
				if (GOING.containsKey(player.getUUID())) {
					stops(player, true);
				}
				continue;
			}
			Going going = GOING.get(player.getUUID());
			if (going == null) {
				if (player.position().multiply(1.0, 0.0, 1.0).distanceTo(at.multiply(1.0, 0.0, 1.0)) < STARTS && made(player.level(), at)) {
					GOING.put(player.getUUID(), going = new Going(one, now));
					starts(player, going, at);
				}
			} else {
				goes(player, going, at, now);
			}
			if (now % GUIDES == 0 && desk(player).on().isPresent() && (going == null || !going.found)) {
				guide(player, going != null && going.who != null ? going.who.position() : at, one);
			}
		}
	}

	private static boolean made(ServerLevel level, Vec3 at) {
		int x = Mth.floor(at.x), z = Mth.floor(at.z), round = WayOut.NEAR + 2;
		return Loaded.made(level, x - round, z - round, x + round, z + round);
	}

	/** Which way, and how far. */
	private static void guide(ServerPlayer player, Vec3 to, Case one) {
		say(player, away(player, to) < CLOSE ? Component.translatable("message.jaymospowers.case.near") : way(player, to), ChatFormatting.GRAY);
	}

	private static Vec3 ground(ServerPlayer player, Case one, Vec3 at) {
		ServerLevel level = player.level();
		boolean past = !one.kind().today();
		MinecraftServer server = level.getServer();
		int lo = past ? level.getMinY() : Stacked.minY(server, realm(one)), hi = past ? level.getMaxY() + 1 : Stacked.maxY(server, realm(one)) + 1;
		ArsenalStanding.End end = WayOut.find(level, lo, hi, false, at, player.getRandom().nextFloat() * 360.0F);
		return end == null ? at : end.pos();
	}

	private static void starts(ServerPlayer player, Going going, Vec3 at) {
		ServerLevel level = player.level();
		switch (going.about.kind()) {
			case HIDES, WORLDS, HOME -> {
				RandomSource random = player.getRandom();
				Vec3 spot = ground(player, going.about, at);
				going.who = somebody(() -> KingdomsCompat.call("WrothFolk", "defender",
					new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, String.class, String.class, CompoundTag.class}, null,
					level, spot, random.nextFloat() * 360.0F, random.nextBoolean(), "", "", new CompoundTag()), PatrolStart.easy(player) ? HEALTH_FIRST : HEALTH + HEALTH_MORE * rank(player));
				if (going.who != null) {
					going.who.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(PatrolStart.easy(player) ? Items.STICK : Items.IRON_SWORD));
				}
			}
			case LEFT -> {
				BlockPos chest = chest(level, BlockPos.containing(at));
				if (chest == null) {
					chest = BlockPos.containing(ground(player, going.about, at));
					level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
					PastChanges.unnote(level, chest);
				}
				if (level.getBlockEntity(chest) instanceof Container box) {
					ItemStack thing = FutureGuns.handgun(player.getRandom());
					if (thing.isEmpty()) {
						thing = new ItemStack(Items.RECOVERY_COMPASS);
					}
					CustomData.update(DataComponents.CUSTOM_DATA, thing, tag -> tag.putBoolean(EVIDENCE, true));
					int slot = 0;
					for (int i = 0; i < box.getContainerSize(); i++) {
						if (box.getItem(i).isEmpty()) {
							slot = i;
							break;
						}
					}
					box.setItem(slot, thing);
				}
			}
			case SELF -> {
				going.slot = PastVisits.LEVELS.indexOf(level.dimension());
				going.before = PastChanges.mark(going.slot);
				double a = player.getRandom().nextDouble() * Math.PI * 2.0;
				Vec3 from = ground(player, going.about, at.add(Math.cos(a) * SELF_FROM, 0.0, Math.sin(a) * SELF_FROM));
				going.who = somebody(() -> KingdomsCompat.call("WrothSoul", "twin", new Class<?>[] {ServerPlayer.class, ServerLevel.class, Vec3.class, boolean.class}, null, player, level, from, true),
					SELF_HEALTH);
				if (going.who != null) {
					going.who.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
					going.who.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH));
					speaks(going.who, "self");
				}
			}
		}
	}

	private static @Nullable PathfinderMob somebody(java.util.function.Supplier<@Nullable Object> made, double health) {
		making = true;
		try {
			if (!(made.get() instanceof PathfinderMob mob)) {
				return null;
			}
			mob.addTag(TAG);
			mob.setPersistenceRequired();
			var most = mob.getAttribute(Attributes.MAX_HEALTH);
			if (most != null) {
				most.setBaseValue(health);
				mob.setHealth(mob.getMaxHealth());
			}
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				mob.setDropChance(slot, 0.0F);
			}
			return mob;
		} finally {
			making = false;
		}
	}

	/** The nearest chest to {@code at} in the land round it that's loaded, or null. */
	private static @Nullable BlockPos chest(ServerLevel level, BlockPos at) {
		BlockPos best = null;
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity one : chunk.getBlockEntities().values()) {
					if (one instanceof RandomizableContainerBlockEntity && (best == null || one.getBlockPos().distSqr(at) < best.distSqr(at))) {
						best = one.getBlockPos();
					}
				}
			}
		}
		return best;
	}

	/** A moment of it. */
	private static void goes(ServerPlayer player, Going going, Vec3 at, int now) {
		ServerLevel level = player.level();
		if (going.about.kind() == Kind.LEFT) {
			boolean has = player.getInventory().contains(Cases::evidence);
			if (has && !going.found) {
				going.found = true;
				say(player, Component.translatable("message.jaymospowers.case.have"), ChatFormatting.GOLD);
			} else if (!has && now - going.began > FINDS) {
				stops(player, false);
				lost(player, "found");
			}
			return;
		}
		PathfinderMob mob = going.who;
		if (mob == null) {
			// (without MCA there's nobody to be found)
			return;
		}
		if (!mob.isAlive()) {
			closed(player, going);
			return;
		}
		if (going.taken > 0) {
			mob.setTarget(null);
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			if (now >= going.taken) {
				// (off to the rock)
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, mob.getX(), mob.getY() + 1.0, mob.getZ(), 60, 0.3, 0.8, 0.3, 0.05);
				level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.2F, 0.6F);
				PatrolCells.take(level.getServer(), mob, going.about.kind().key());
				mob.discard();
				closed(player, going);
			}
			return;
		}
		boolean near = mob.distanceTo(player) < FOUND && mob.hasLineOfSight(player) || mob.getLastHurtByMob() == player;
		if (going.about.kind() == Kind.SELF) {
			if (near) {
				ZFighterPatrol.brawl(level, mob, player, BLOW + 3.0F, 4);
				return;
			}
			mob.setTarget(null);
			if (mob.position().distanceTo(at) > 4.0) {
				mob.getNavigation().moveTo(at.x, at.y, at.z, 1.1);
			}
			if (now % LIGHTS < EVERY && mob.position().distanceTo(at) < HOUSE) {
				burns(level, mob, at);
			}
			return;
		}
		if (near && !going.found) {
			going.found = true;
			speaks(mob, "found");
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.HOSTILE, 1.0F, 0.8F);
		}
		if (going.found) {
			boolean easy = PatrolStart.easy(player);
			ZFighterPatrol.brawl(level, mob, player, easy ? BLOW_FIRST : BLOW + BLOW_MORE * rank(player), easy ? 0 : Math.min(4, 1 + rank(player)));
		}
	}

	/** They set light to something of the house. */
	private static void burns(ServerLevel level, PathfinderMob mob, Vec3 at) {
		RandomSource random = mob.getRandom();
		for (int i = 0; i < 24; i++) {
			BlockPos pos = BlockPos.containing(at).offset(random.nextInt(11) - 5, random.nextInt(6) - 1, random.nextInt(11) - 5);
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && state.ignitedByLava() && !state.hasBlockEntity()) {
				level.setBlockAndUpdate(pos, BaseFireBlock.getState(level, pos));
				level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 1.0F, 0.9F);
				mob.swing(net.minecraft.world.InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				return;
			}
		}
	}

	private static void speaks(PathfinderMob mob, String what) {
		ZFighterKingdoms.say(mob, Component.translatable("talk.jaymospowers.case." + what + "." + mob.getRandom().nextInt(LINES)), COLOR, 48.0);
	}

	static boolean evidence(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(EVIDENCE, false);
	}

	// ---------------------------------------------------------------- how it ends

	/** {@code player} is on their way out of a day: what they were to bring is taken off them, and that's the case closed if they walked. */
	static void leaves(ServerPlayer player, boolean walks) {
		boolean had = false;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (evidence(player.getInventory().getItem(i))) {
				had = true;
				player.getInventory().setItem(i, ItemStack.EMPTY);
			}
		}
		Going going = GOING.get(player.getUUID());
		if (had && walks && going != null && going.about.kind() == Kind.LEFT) {
			closed(player, going);
		}
	}

	/** It's over for now: whoever it was about goes. {@code left}: {@code player} went, or fell, with it still going on. */
	private static void stops(ServerPlayer player, boolean left) {
		Going going = GOING.remove(player.getUUID());
		if (going == null) {
			return;
		}
		if (going.who != null) {
			going.who.discard();
		}
		if (left) {
			FarwatchTrial.left(player);
		}
		if (left && going.about.kind() == Kind.SELF && going.who != null) {
			// (what they'd done by then is done)
			lost(player, "burnt");
		}
	}

	private static void lost(ServerPlayer player, String how) {
		Desk desk = desk(player);
		player.setAttached(DESK, new Desk(desk.closed(), Optional.empty(), desk.board(), desk.since()));
		say(player, Component.translatable("message.jaymospowers.case.lost." + how), ChatFormatting.RED);
	}

	private static void closed(ServerPlayer player, Going going) {
		GOING.remove(player.getUUID());
		if (going.before != null && going.slot >= 0) {
			BlockPos bed = going.about.at().below(16 * PastLand.shift(player.level().getServer().overworld()));
			PastChanges.undo(player.level(), going.slot, going.before, bed, (int) HOUSE + 12);
		}
		Desk desk = desk(player);
		int before = rank(desk.closed()), after = rank(desk.closed() + 1);
		player.setAttached(DESK, new Desk(desk.closed() + 1, Optional.empty(), desk.board(), desk.since()));
		player.giveExperiencePoints(60);
		boolean joined = FarwatchJoining.joined(player), promoted = joined && after > before;
		if (promoted && after == 2) {
			Snuffer.give(player);
		}
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.0F, promoted ? 1.4F : 1.0F);
		level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.4, 0.8, 0.4, 0.04);
		// (and it's an arrest to the Patrol's way of counting, for one of theirs)
		Component ranked = ZFighterPatrol.caseClosed(player);
		say(player, promoted ? Component.translatable("message.jaymospowers.case.promoted." + after) : ranked != null ? ranked
			: Component.translatable("message.jaymospowers.case.closed", desk.closed() + 1), ChatFormatting.GOLD);
		FarwatchTrial.closed(player);
	}

	/** Whether {@code who} is somebody a case is about. */
	static boolean about(Entity who) {
		return who.entityTags().contains(TAG);
	}

	/** Whoever's in {@code player}'s case has been put out of the world some other way (a snuffer): that's the end of it. */
	public static void gone(ServerPlayer player, Entity who) {
		Going going = GOING.get(player.getUUID());
		if (going != null && going.who == who) {
			closed(player, going);
		}
	}

	private static void say(ServerPlayer player, Component words, ChatFormatting colour) {
		player.sendOverlayMessage(words.copy().withStyle(colour));
	}

	/** {@code /past case <kind>}: one to try, and {@code /past case closed <many>}: how many have been closed. */
	static LiteralArgumentBuilder<CommandSourceStack> command() {
		var command = Commands.literal("case").then(Commands.literal("closed").then(Commands.argument("many", IntegerArgumentType.integer(0, 1000)).executes(c -> {
			ServerPlayer player = c.getSource().getPlayerOrException();
			Desk desk = desk(player);
			player.setAttached(DESK, new Desk(IntegerArgumentType.getInteger(c, "many"), desk.on(), List.of(), NEW_SINCE));
			return 1;
		})));
		for (Kind kind : Kind.values()) {
			command.then(Commands.literal(kind.key()).executes(c -> {
				CommandSourceStack source = c.getSource();
				put(source.getPlayerOrException(), kind).thenAccept(one -> {
					if (one == null) {
						source.sendFailure(Component.literal("There's no case like that to be had: no day, bed or world for it."));
					} else {
						source.sendSuccess(() -> title(one).copy().append(" (" + one.at().toShortString() + ")"), false);
					}
				});
				return 1;
			}));
		}
		return command;
	}

	/** (An operator's) {@code player} is on a case of {@code kind} from now on, or null if there's none to be had. */
	static CompletableFuture<@Nullable Case> put(ServerPlayer player, Kind kind) {
		int last = PastDays.today() - 1, first = PastDays.first();
		CompletableFuture<@Nullable Case> one = switch (kind) {
			case HIDES, LEFT -> first > last ? CompletableFuture.completedFuture(null) : walked(player, kind, PastDays.near(player.getRandom().nextIntBetweenInclusive(first, last)), player.getRandom().nextInt());
			case WORLDS -> CompletableFuture.completedFuture(elsewhere(player, player.getRandom()));
			case HOME -> CompletableFuture.completedFuture(home(player, Level.OVERWORLD, player.getRandom()));
			case SELF -> house(player, first);
		};
		return one.thenApplyAsync(found -> {
			if (found != null) {
				stops(player, false);
				Desk desk = desk(player);
				player.setAttached(DESK, new Desk(desk.closed(), Optional.of(found), desk.board(), desk.since()));
			}
			return found;
		}, player.level().getServer());
	}

}
