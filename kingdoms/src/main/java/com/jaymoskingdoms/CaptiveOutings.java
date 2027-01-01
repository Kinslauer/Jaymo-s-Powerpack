package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.forms.Lasso;
import com.jaymoskingdoms.player.gear.Crude;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A captive taken off their stake for a while on a rope (the collar's lead) by one of the camp, who holds the other end:
 * the rope is drawn from his hand ({@link Lasso#HOLDER}, {@code LassoRope}) and the chain's reach hangs from him
 * ({@link StoryHard#moveAnchor}, {@link #reach}). Andy (captive escapes, 2026-12-03):
 * <ul>
 * <li><b>By the fire</b> ({@link #fire}): a kind one who believes a captive faking sick ({@link FeignSick}) walks them to the
 * camp's fire and lets them sit there off the chain for {@link #FIRE_TICKS}, under watch. Straying past {@link #FIRE_RING}
 * where anyone of the camp sees it is acting up ("ran"), and back to the stake; past {@link #FIRE_SLIP} unseen, they're
 * gone.</li>
 * <li><b>Put to work</b>: each morning after the dawn search ({@link CampNights}), one captive of each camp (a player:
 * villagers held there aren't led out) is taken off the stake by one guard to haul water or wood near the camp for
 * {@link #WORK_TICKS}. He hands them a bucket (to fill at water) or a blunt hatchet (to chop at trees), and walks them back
 * to the camp's stores with each load ({@link Camps#deposit}). Idling at the work for {@link #SLACK_TICKS} gets the slap
 * ("slacked"), and so does coming back short of {@link #WATER_LOADS} buckets or {@link #WOOD_LOGS} logs.</li>
 * <li><b>Chances</b>: at the work and by the fire he turns away to drink now and then ({@link #TURN_TICKS}), and sees
 * nothing ({@link #turnedAway}). Then the hatchet can be pocketed (he curses it lost, and the dawn search may find it:
 * axes are contraband), and anything sharp, kneeling, saws through the lead in {@link #LEAD_STROKES} strokes. Loose at work
 * is escaped like any other: the camp hunts them once it sees them ({@link StoryHard#free}).</li>
 * </ul>
 * Their guard downed or killed, the rope drops and they're free. The outing is saved on the player ({@link #OUT}); after a
 * restart they're walked back to the stake.
 */
public final class CaptiveOutings {
	/** The kinds of outing. */
	static final String FIRE = "fire", WATER = "water", WOOD = "wood";
	/** How much chain a captive on the lead has from the guard's feet (blocks), and at the work. */
	static final double LEAD_REACH = 2.5, WORK_REACH = 4.5;
	/** By the fire: how far from their spot they may go, and how far is gone. */
	static final double FIRE_RING = 5.0, FIRE_SLIP = 9.0;
	/** How long by the fire, and at work (ticks). */
	static final int FIRE_TICKS = 2400, WORK_TICKS = 2400;
	/** How long the guard tries to reach where he's going before giving it up (ticks). */
	static final int WALK = 600;
	/** The hours (of the day's 24000) the morning's work may start in. */
	static final long WORK_FROM = 300L, WORK_TO = 3000L;
	/** How far round the camp's middle he looks for water and trees, and how far from the middle a tree must be. */
	static final int SITE_RANGE = 24, TREE_LEAST = 6;
	/** How far (blocks) from the captive a guard can be called to take them. */
	static final double GUARD_RANGE = 32.0;
	/** He turns away to drink every so often at the work (ticks: least, and up to this much more), for this long. */
	static final int TURN_LEAST = 400, TURN_MORE = 200, TURN_TICKS = 160;
	/** Strokes to saw through the lead, the time between them, and the chance a captor watching sees each. */
	static final int LEAD_STROKES = 8, STROKE_COOLDOWN = 8;
	static final float SEEN_CHANCE = 0.3F;
	/** Idle at the work this long (ticks) and it's the slap. */
	static final int SLACK_TICKS = 600;
	/** A load of wood (logs) to carry back, and what a morning's work should bring. */
	static final int LOAD_LOGS = 4, WOOD_LOGS = 6, WATER_LOADS = 2;
	/** How many uses the blunt hatchet has left. */
	static final int HATCHET_USES = 16;
	/** How close the guard must get (blocks) to where he's going. */
	static final double ARRIVE = 2.0;
	/** Lines for each kind of thing said. */
	static final int LINES = 3;
	/** The hotbar's slots (the hand's reach). */
	static final int HOTBAR = 9;
	/** The mark on the camp's bucket and hatchet. */
	static final String TOOL = "jaymoskingdoms_camp_tool";

	/** Where a captive is out: the kind, their stake and its rope or chain, the chain's anchor, the guard's UUID. */
	record Out(String kind, BlockPos stake, boolean rope, BlockPos anchor, String guard) {
		static final Codec<Out> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("kind").forGetter(Out::kind),
			BlockPos.CODEC.fieldOf("stake").forGetter(Out::stake),
			Codec.BOOL.fieldOf("rope").forGetter(Out::rope),
			BlockPos.CODEC.fieldOf("anchor").forGetter(Out::anchor),
			Codec.STRING.fieldOf("guard").forGetter(Out::guard)
		).apply(i, Out::new));
	}

	/** On a captive player off their stake: where they belong. Saved, kept through death. */
	static final AttachmentType<Out> OUT = AttachmentRegistry.create(JaymosKingdoms.id("captive_outing"),
		builder -> builder.persistent(Out.CODEC).copyOnDeath());

	/** What a trip is doing: walking to the site, at it, carrying a load to the stores, walking back to the stake. */
	private enum Stage { TO_SITE, AT_SITE, TO_STORES, HOME }

	/** Where the hatchet is: in the hand (hotbar, off hand), pocketed, or nowhere on them. */
	private enum Where { HAND, POCKET, GONE }

	/** An outing under way. Not saved (the {@link #OUT} is). */
	private static final class Trip {
		final Mob guard;
		final String kind;
		final BlockPos site, stores;
		final long until;
		Stage stage = Stage.TO_SITE;
		long stageSince, nextTurn, turnUntil, lastWork, lastStroke;
		int strokes, loads, logs;
		boolean slapped, ranOff;
		Where hatchet = Where.HAND;
		boolean hiddenUnseen, hiddenSeen;

		Trip(Mob guard, String kind, BlockPos site, BlockPos stores, long now, long until) {
			this.guard = guard;
			this.kind = kind;
			this.site = site;
			this.stores = stores;
			this.until = until;
			this.stageSince = now;
			this.lastWork = now;
		}

		boolean rope() {
			return stage != Stage.AT_SITE || !FIRE.equals(kind);
		}
	}

	/** Captive → their trip. */
	private static final Map<UUID, Trip> TRIPS = new HashMap<>();
	/** The guards on a trip just now. */
	private static final Set<Mob> GUARDS = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Camp → the day it last put someone to work. */
	private static final Map<Integer, Long> WORKED = new HashMap<>();

	private CaptiveOutings() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CaptiveOutings::tick);
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel) || hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.PASS;
			}
			Trip trip = TRIPS.get(sp.getUUID());
			if (trip == null || !trip.rope() || !Shackles.cutter(sp.getMainHandItem())) {
				return InteractionResult.PASS;
			}
			if (!KneelFirst.ready(sp, "rope")) {
				return InteractionResult.PASS;
			}
			saw(sp, trip);
			return InteractionResult.SUCCESS;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			Trip trip = TRIPS.get(player.getUUID());
			if (trip != null && WOOD.equals(trip.kind) && state.is(BlockTags.LOGS)) {
				trip.lastWork = level.getGameTime();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			// (the outings stay saved on the players: they're walked back after the restart)
			TRIPS.clear();
			GUARDS.clear();
			WORKED.clear();
		});
	}

	// ---- asked by the rest of the camp ----------------------------------------------------------------------------------

	/** {@code player} is off their stake on an outing. */
	static boolean out(ServerPlayer player) {
		return player.hasAttached(OUT);
	}

	/** {@code m} has a captive out on a rope: nobody calls him elsewhere. */
	public static boolean busy(Mob m) {
		return GUARDS.contains(m);
	}

	/** {@code m}, with a captive out, has turned away to drink: he sees nothing ({@link CaptiveConduct#watched}). */
	static boolean turnedAway(Mob m) {
		if (!GUARDS.contains(m)) {
			return false;
		}
		for (Trip t : TRIPS.values()) {
			if (t.guard == m) {
				return t.turnUntil > m.level().getGameTime();
			}
		}
		return false;
	}

	/** The chain's reach for {@code player} while out ({@link CaptiveConduct#reach}), or NaN if they aren't. */
	static double reach(ServerPlayer player) {
		Trip trip = TRIPS.get(player.getUUID());
		if (trip == null) {
			return Double.NaN;
		}
		if (trip.stage == Stage.AT_SITE) {
			// (by the fire no chain at all: a far line, and FIRE_RING kept by watching)
			return FIRE.equals(trip.kind) ? FIRE_SLIP + 4.0 : WORK_REACH;
		}
		return LEAD_REACH;
	}

	/** {@code player}, out chopping wood, may break {@code state} (no acting up for it). */
	static boolean mayBreak(ServerPlayer player, BlockState state) {
		Trip trip = TRIPS.get(player.getUUID());
		return trip != null && WOOD.equals(trip.kind) && (state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES));
	}

	// ---- starting out ---------------------------------------------------------------------------------------------------

	/**
	 * (From {@link FeignSick}) kind {@code guard} takes sick {@code player} off the chain to sit by the camp's fire. False if
	 * there's no lit fire at the camp, or they can't be taken.
	 */
	static boolean fire(ServerLevel level, ServerPlayer player, Mob guard) {
		if (!free(player)) {
			return false;
		}
		BlockPos center = middle(level, player);
		BlockPos fire = center == null ? null : Firesides.findFire(level, center);
		BlockPos seat = fire == null ? null : beside(level, fire, player.blockPosition());
		if (seat == null) {
			return false;
		}
		start(level, player, guard, FIRE, seat, seat, level.getGameTime() + FIRE_TICKS + WALK);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.outing.fire").withStyle(ChatFormatting.GRAY));
		return true;
	}

	/** {@code player} can be taken off the stake: tied there and keeping their place, with nobody at them. */
	private static boolean free(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && CaptiveConduct.behaving(player) && CaptiveConduct.settled(player) && !Downed.isDowned(player)
			&& player.hasAttached(Shackles.TETHER) && !player.hasAttached(OUT) && Lasso.holderOf(player) == null && !CaptiveLeads.posted(player.getUUID())
			&& player.level() == Factions.level(player.level().getServer())
			// (Andy's camp raid pick c1) not from a camp that lost a captive in the last two days
			&& !CampWatch.wary(player.level().getServer(), StoryHard.shackleCamp(player));
	}

	/** The middle of the camp holding {@code player}, or null. */
	private static @Nullable BlockPos middle(ServerLevel level, ServerPlayer player) {
		Camps.CampData data = Camps.data(level.getServer(), StoryHard.shackleCamp(player));
		return data == null ? null : data.center();
	}

	/** Takes {@code player} off the stake on {@code guard}'s rope, for {@code kind} at {@code site}. */
	private static void start(ServerLevel level, ServerPlayer player, Mob guard, String kind, BlockPos site, BlockPos stores, long until) {
		Shackles.Tether tether = player.getAttached(Shackles.TETHER);
		StoryHard.Shackle shackle = player.getAttached(StoryHard.SHACKLE);
		if (tether == null || shackle == null) {
			return;
		}
		player.setAttached(OUT, new Out(kind, tether.stake(), tether.rope(), shackle.at(), guard.getStringUUID()));
		player.removeAttached(Shackles.TETHER);
		long now = level.getGameTime();
		Trip trip = new Trip(guard, kind, site, stores, now, until);
		trip.nextTurn = Long.MAX_VALUE;
		TRIPS.put(player.getUUID(), trip);
		GUARDS.add(guard);
		lead(player, trip, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LEAD_UNTIED, SoundSource.PLAYERS, 1.0F, 0.9F);
		guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
	}

	/** Each morning, after the dawn search: one captive of each camp put to work. */
	private static void mornings(MinecraftServer server, ServerLevel level, long now) {
		long dayTime = level.getOverworldClockTime() % 24000L;
		if (dayTime < WORK_FROM || dayTime >= WORK_TO) {
			return;
		}
		long day = level.getOverworldClockTime() / 24000L;
		Map<Integer, List<ServerPlayer>> byCamp = new HashMap<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			int camp = StoryHard.shackleCamp(p);
			if (camp >= 0 && WORKED.getOrDefault(camp, -1L) != day) {
				byCamp.computeIfAbsent(camp, k -> new ArrayList<>()).add(p);
			}
		}
		RandomSource random = level.getRandom();
		for (Map.Entry<Integer, List<ServerPlayer>> e : byCamp.entrySet()) {
			List<ServerPlayer> held = e.getValue();
			if (held.stream().anyMatch(p -> CampNights.searching(p) || out(p))) {
				// (the dawn search isn't done, or one of them's out already)
				continue;
			}
			List<ServerPlayer> fit = new ArrayList<>(held.stream().filter(p -> free(p) && !FeignSick.curled(p)).toList());
			if (fit.isEmpty()) {
				continue;
			}
			ServerPlayer player = fit.get(random.nextInt(fit.size()));
			Mob guard = guard(player, e.getKey());
			if (guard == null) {
				continue;
			}
			WORKED.put(e.getKey(), day);
			BlockPos center = middle(level, player);
			if (center == null) {
				continue;
			}
			boolean water = random.nextBoolean();
			BlockPos site = water ? water(level, center) : tree(level, center);
			if (site == null) {
				water = !water;
				site = water ? water(level, center) : tree(level, center);
			}
			if (site == null) {
				continue;
			}
			Faction f = Factions.get(server, e.getKey());
			BlockPos stores = f != null && !f.holdings().storage().isEmpty() ? f.holdings().storage().getFirst() : center;
			start(level, player, guard, water ? WATER : WOOD, site, stores, now + WORK_TICKS);
			ItemStack tool = water ? new ItemStack(Items.BUCKET) : hatchet();
			mark(tool);
			if (!player.getInventory().add(tool)) {
				player.drop(tool, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			Trip trip = TRIPS.get(player.getUUID());
			if (trip != null) {
				// (wherever it landed is where he handed it)
				trip.hatchet = hatchetOn(player);
			}
			say(level, guard, "work." + (water ? WATER : WOOD), Speech.WHITE);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.outing." + (water ? WATER : WOOD)).withStyle(ChatFormatting.GRAY));
		}
	}

	/** One of camp {@code camp} near {@code player}, up and about and wanted nowhere else, to take them out. */
	private static @Nullable Mob guard(ServerPlayer player, int camp) {
		Mob best = null;
		double bestD = Double.MAX_VALUE;
		for (Mob m : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(GUARD_RANGE), m -> fitGuard(m, camp))) {
			double d = m.distanceToSqr(player);
			if (d < bestD) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	private static boolean fitGuard(Mob m, int camp) {
		return m.isAlive() && !m.isRemoved() && !m.isBaby() && !m.isNoAi() && !Downed.isDowned(m) && !m.isSleeping() && !CampNights.asleep(m)
			&& !Captives.bound(m) && Temperaments.humanoid(m) && m.getTarget() == null && CaptiveConduct.captor(m, camp) && !CaptorRounds.away(m)
			&& !CaptorRounds.busy(m) && !Comrades.busy(m) && !CaptiveConduct.dealing(m) && !HuntingParties.out(m) && !CampPosts.away(m) && !CampNights.claimed(m)
			&& !FeignSick.busy(m) && !GUARDS.contains(m);
	}

	/** A spot on a shore by still water within {@link #SITE_RANGE} of {@code center}, the nearest; or null. */
	private static @Nullable BlockPos water(ServerLevel level, BlockPos center) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(center.offset(-SITE_RANGE, -6, -SITE_RANGE), center.offset(SITE_RANGE, 6, SITE_RANGE))) {
			if (!Loaded.made(level, p)) {
				continue;
			}
			FluidState fluid = level.getFluidState(p);
			if (!fluid.is(FluidTags.WATER) || !fluid.isSource() || !level.getBlockState(p.above()).isAir()) {
				continue;
			}
			double d = p.distSqr(center);
			if (d >= bestD || !Loaded.made(level, p.getX() - 1, p.getZ() - 1, p.getX() + 1, p.getZ() + 1)) {
				continue;
			}
			BlockPos shore = beside(level, p, center);
			if (shore != null) {
				bestD = d;
				best = shore;
			}
		}
		return best;
	}

	/** A spot at the foot of a tree (a log with leaves over it) within {@link #SITE_RANGE} of {@code center}, the nearest; or null. */
	private static @Nullable BlockPos tree(ServerLevel level, BlockPos center) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(center.offset(-SITE_RANGE, -6, -SITE_RANGE), center.offset(SITE_RANGE, 6, SITE_RANGE))) {
			if (!Loaded.made(level, p) || !level.getBlockState(p).is(BlockTags.LOGS) || level.getBlockState(p.below()).is(BlockTags.LOGS)) {
				continue;
			}
			double d = p.distSqr(center);
			if (d >= bestD || d < TREE_LEAST * TREE_LEAST || !Loaded.made(level, p.getX() - 1, p.getZ() - 1, p.getX() + 1, p.getZ() + 1) || !leafy(level, p)) {
				continue;
			}
			BlockPos foot = beside(level, p, center);
			if (foot != null) {
				bestD = d;
				best = foot;
			}
		}
		return best;
	}

	/** Leaves over the log at {@code base} (a tree, not a camp's timber). */
	private static boolean leafy(ServerLevel level, BlockPos base) {
		for (int up = 2; up <= 7; up++) {
			BlockPos p = base.above(up);
			if (level.getBlockState(p).is(BlockTags.LEAVES)) {
				return true;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (level.getBlockState(p.relative(d)).is(BlockTags.LEAVES)) {
					return true;
				}
			}
		}
		return false;
	}

	/** A spot to stand beside {@code at} (the side nearest {@code toward} first), or null. */
	private static @Nullable BlockPos beside(ServerLevel level, BlockPos at, BlockPos toward) {
		List<BlockPos> around = new ArrayList<>();
		for (int dy = 1; dy >= -1; dy--) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				around.add(at.relative(d).above(dy));
			}
		}
		around.sort((a, b) -> Double.compare(a.distSqr(toward), b.distSqr(toward)));
		for (BlockPos p : around) {
			if (standable(level, p)) {
				return p;
			}
		}
		return null;
	}

	private static boolean standable(ServerLevel level, BlockPos p) {
		return level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
			&& level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty() && level.getFluidState(p).isEmpty();
	}

	// ---- the camp's tools -----------------------------------------------------------------------------------------------

	/** A blunt hatchet: a stone axe with {@link #HATCHET_USES} left in it. */
	private static ItemStack hatchet() {
		ItemStack axe = Crude.stack(Items.STONE_AXE);
		axe.setDamageValue(Math.max(0, axe.getMaxDamage() - HATCHET_USES));
		axe.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymoskingdoms.blunt_hatchet"));
		return axe;
	}

	private static void mark(ItemStack stack) {
		CompoundTag tag = new CompoundTag();
		tag.putBoolean(TOOL, true);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
	}

	private static boolean marked(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().contains(TOOL);
	}

	/** Where the camp's hatchet is on {@code player}. */
	private static Where hatchetOn(ServerPlayer player) {
		Inventory inv = player.getInventory();
		if (marked(player.getOffhandItem()) && player.getOffhandItem().is(ItemTags.AXES)) {
			return Where.HAND;
		}
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(ItemTags.AXES) && marked(s)) {
				return i < HOTBAR ? Where.HAND : Where.POCKET;
			}
		}
		return Where.GONE;
	}

	/** Takes the first of {@code player}'s things that {@code which} holds for; whether there was one. */
	private static boolean take(ServerPlayer player, java.util.function.Predicate<ItemStack> which) {
		Inventory inv = player.getInventory();
		if (which.test(player.getOffhandItem())) {
			player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			return true;
		}
		for (int i = 0; i < 36; i++) {
			if (which.test(inv.getItem(i))) {
				inv.setItem(i, ItemStack.EMPTY);
				return true;
			}
		}
		return false;
	}

	/** How many logs {@code player} carries. */
	private static int logs(ServerPlayer player) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (s.is(ItemTags.LOGS)) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static boolean carriesWater(ServerPlayer player) {
		return player.getInventory().hasAnyMatching(s -> s.is(Items.WATER_BUCKET)) || player.getOffhandItem().is(Items.WATER_BUCKET);
	}

	// ---- under way ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % 20L == 0L) {
			mornings(server, level, now);
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (p.hasAttached(OUT) && !TRIPS.containsKey(p.getUUID())) {
					// (out when the server stopped, or their trip lost: walked back by their guard, if he's about)
					resume(level, p);
				}
			}
		}
		for (Iterator<Map.Entry<UUID, Trip>> it = TRIPS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Trip> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Trip trip = e.getValue();
			if (player == null) {
				// (gone from the game: their outing stays saved, and is ended when they're back)
				GUARDS.remove(trip.guard);
				trip.guard.getNavigation().stop();
				it.remove();
				continue;
			}
			if (!step(level, player, trip, now)) {
				GUARDS.remove(trip.guard);
				it.remove();
			}
		}
	}

	/** One tick of {@code player}'s trip; false once it's over. */
	private static boolean step(ServerLevel level, ServerPlayer player, Trip trip, long now) {
		Mob guard = trip.guard;
		Out out = player.getAttached(OUT);
		if (out == null || !StoryHard.shackled(player)) {
			// (got loose some other way)
			player.removeAttached(OUT);
			unlead(player);
			guard.getNavigation().stop();
			return false;
		}
		if (!guard.isAlive() || Downed.isDowned(guard) || Captives.bound(guard)) {
			// (their guard downed or killed: the rope drops, and they're loose)
			unlead(player);
			player.removeAttached(OUT);
			StoryHard.free(player, "lead_dropped");
			return false;
		}
		if (guard.isRemoved() || guard.level() != player.level() || guard.distanceTo(player) > GUARD_RANGE || !player.isAlive()
			|| Downed.isDowned(player) || CaptiveConduct.doomed(player)) {
			// (he's gone from about them, or something's happened to them: they're put back on the stake as they are)
			home(level, player, trip, out);
			return false;
		}
		if (!CaptiveConduct.settled(player)) {
			// (being dealt with, or out cold from it: all wait, and the one dealing with it is let be)
			trip.stageSince = now;
			trip.lastWork = now;
			return true;
		}
		if (trip.rope() && now % 2L == 0L) {
			StoryHard.moveAnchor(player, guard.blockPosition());
		}
		boolean late = now >= trip.until;
		switch (trip.stage) {
			case TO_SITE -> {
				if (late) {
					stage(level, player, trip, Stage.HOME, now);
				} else if (walk(guard, trip.site, now, trip)) {
					stage(level, player, trip, Stage.AT_SITE, now);
				}
			}
			case AT_SITE -> {
				if (FIRE.equals(trip.kind)) {
					if (!byTheFire(level, player, trip, now)) {
						return false;
					}
				} else {
					atWork(level, player, trip, now, late);
				}
			}
			case TO_STORES -> {
				if (walk(guard, trip.stores, now, trip)) {
					unload(level, player, trip);
					stage(level, player, trip, late ? Stage.HOME : Stage.TO_SITE, now);
				}
			}
			case HOME -> {
				if (walk(guard, out.stake(), now, trip) || now - trip.stageSince > WALK) {
					home(level, player, trip, out);
					return false;
				}
			}
		}
		if (trip.stage != Stage.HOME && !FIRE.equals(trip.kind)) {
			watchHatchet(player, trip, now);
		}
		return true;
	}

	/** {@code guard} walks for {@code to}; true once he's there (or he's tried long enough: he goes on from where he is). */
	private static boolean walk(Mob guard, BlockPos to, long now, Trip trip) {
		Vec3 at = Vec3.atBottomCenterOf(to);
		if (guard.position().distanceToSqr(at) <= ARRIVE * ARRIVE) {
			guard.getNavigation().stop();
			return true;
		}
		if (now - trip.stageSince > WALK) {
			return true;
		}
		if ((now - trip.stageSince) % 10L == 0L || guard.getNavigation().isDone()) {
			guard.getNavigation().moveTo(at.x, at.y, at.z, 0.7);
		}
		return false;
	}

	private static void stage(ServerLevel level, ServerPlayer player, Trip trip, Stage stage, long now) {
		boolean roped = trip.rope();
		trip.stage = stage;
		trip.stageSince = now;
		trip.lastWork = now;
		if (stage == Stage.AT_SITE) {
			trip.nextTurn = now + TURN_LEAST + level.getRandom().nextInt(TURN_MORE);
			if (FIRE.equals(trip.kind)) {
				StoryHard.moveAnchor(player, trip.site);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.outing.at_fire").withStyle(ChatFormatting.GRAY));
			}
		} else {
			trip.nextTurn = Long.MAX_VALUE;
			trip.turnUntil = 0L;
		}
		if (roped != trip.rope()) {
			lead(player, trip, trip.rope());
			level.playSound(null, player.getX(), player.getY(), player.getZ(), trip.rope() ? SoundEvents.LEAD_TIED : SoundEvents.LEAD_UNTIED,
				SoundSource.PLAYERS, 0.8F, 1.0F);
		}
	}

	/** The rope from {@code trip}'s guard's hand to {@code player}, or off. */
	private static void lead(ServerPlayer player, Trip trip, boolean on) {
		if (on) {
			player.setAttached(Lasso.HOLDER, trip.guard.getId());
			StoryHard.moveAnchor(player, trip.guard.blockPosition());
		} else {
			unlead(player);
		}
	}

	private static void unlead(ServerPlayer player) {
		if (Lasso.holderOf(player) == null) {
			player.removeAttached(Lasso.HOLDER);
		}
	}

	/** The guard at the site: turning away to drink now and then, or keeping an eye on them. */
	private static void mind(ServerLevel level, ServerPlayer player, Trip trip, long now) {
		Mob guard = trip.guard;
		if (now >= trip.nextTurn) {
			trip.turnUntil = now + TURN_TICKS;
			trip.nextTurn = now + TURN_TICKS + TURN_LEAST + level.getRandom().nextInt(TURN_MORE);
			say(level, guard, "drink", Speech.WHITE);
		}
		if (trip.turnUntil > now) {
			// back turned, a flask tipped up
			Vec3 away = guard.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
			guard.getLookControl().setLookAt(guard.getX() + away.x * 4.0, guard.getEyeY() + 0.6, guard.getZ() + away.z * 4.0);
			float yaw = (float) (Math.toDegrees(Math.atan2(away.z, away.x)) - 90.0);
			guard.setYRot(yaw);
			guard.yBodyRot = yaw;
			if ((trip.turnUntil - now) % 40L == 0L) {
				level.playSound(null, guard.getX(), guard.getEyeY(), guard.getZ(), SoundEvents.GENERIC_DRINK, SoundSource.NEUTRAL, 0.6F, 0.9F);
			}
		} else {
			guard.getLookControl().setLookAt(player);
		}
	}

	/** By the fire, off the chain. False once it's over. */
	private static boolean byTheFire(ServerLevel level, ServerPlayer player, Trip trip, long now) {
		Mob guard = trip.guard;
		mind(level, player, trip, now);
		double off = player.position().subtract(Vec3.atBottomCenterOf(trip.site)).horizontalDistance();
		if (off > FIRE_RING) {
			Mob seer = CaptiveConduct.watcher(player);
			if (seer != null) {
				// (seen straying: that's acting up, and back to the stake)
				CaptiveConduct.actUpTo(player, "ran", seer);
				trip.ranOff = true;
				stage(level, player, trip, Stage.HOME, now);
				return true;
			}
			if (off > FIRE_SLIP) {
				// (off into the dark while nobody looked)
				player.removeAttached(OUT);
				StoryHard.free(player, "fire_slipped");
				guard.getNavigation().stop();
				return false;
			}
		}
		if (now - trip.stageSince >= FIRE_TICKS) {
			say(level, guard, "fire_done", Speech.WHITE);
			stage(level, player, trip, Stage.HOME, now);
		}
		return true;
	}

	/** At the water or the trees. */
	private static void atWork(ServerLevel level, ServerPlayer player, Trip trip, long now, boolean late) {
		mind(level, player, trip, now);
		boolean loaded;
		if (WATER.equals(trip.kind)) {
			loaded = carriesWater(player);
		} else {
			int logs = logs(player);
			if (logs > trip.logs) {
				trip.lastWork = now;
			}
			trip.logs = logs;
			loaded = logs >= LOAD_LOGS;
		}
		if (loaded || late) {
			stage(level, player, trip, loaded || trip.logs > 0 ? Stage.TO_STORES : Stage.HOME, now);
			return;
		}
		if (now - trip.lastWork > SLACK_TICKS && trip.turnUntil <= now) {
			// (stood about: the slap)
			trip.slapped = true;
			trip.lastWork = now;
			CaptiveConduct.actUpTo(player, "slacked", trip.guard);
		}
	}

	/** At the stores: he takes the load off them. */
	private static void unload(ServerLevel level, ServerPlayer player, Trip trip) {
		Faction f = Factions.get(level.getServer(), StoryHard.shackleCamp(player));
		if (WATER.equals(trip.kind)) {
			while (take(player, s -> s.is(Items.WATER_BUCKET))) {
				trip.loads++;
				ItemStack bucket = new ItemStack(Items.BUCKET);
				mark(bucket);
				player.getInventory().add(bucket);
				level.playSound(null, trip.stores, SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 0.8F, 1.0F);
			}
		} else {
			Inventory inv = player.getInventory();
			for (int i = 0; i < 36; i++) {
				ItemStack s = inv.getItem(i);
				if (s.is(ItemTags.LOGS)) {
					trip.loads += s.getCount();
					if (f != null) {
						Camps.deposit(level, f, s.copy());
					}
					inv.setItem(i, ItemStack.EMPTY);
				}
			}
			trip.logs = 0;
			level.playSound(null, trip.stores, SoundEvents.WOOD_PLACE, SoundSource.NEUTRAL, 0.8F, 0.9F);
		}
		trip.guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
	}

	/** Where the hatchet goes, and whether he saw it go there. */
	private static void watchHatchet(ServerPlayer player, Trip trip, long now) {
		if (!WOOD.equals(trip.kind)) {
			return;
		}
		Where where = hatchetOn(player);
		if (where == trip.hatchet) {
			return;
		}
		trip.hatchet = where;
		if (where == Where.HAND) {
			trip.hiddenUnseen = false;
			trip.hiddenSeen = false;
			return;
		}
		if (CaptiveConduct.watched(player)) {
			trip.hiddenSeen = true;
		} else if (!trip.hiddenSeen) {
			trip.hiddenUnseen = true;
		}
	}

	/** Sawing at the lead with something sharp: {@link #LEAD_STROKES} strokes and it parts. */
	private static void saw(ServerPlayer player, Trip trip) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now - trip.lastStroke < STROKE_COOLDOWN) {
			return;
		}
		trip.lastStroke = now;
		RandomSource random = player.getRandom();
		ItemStack held = player.getMainHandItem();
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		double nx = player.getX(), ny = player.getEyeY() - 0.3, nz = player.getZ();
		level.playSound(null, nx, ny, nz, SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.35F, 0.7F + random.nextFloat() * 0.2F);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.STRING))),
			nx, ny, nz, 3, 0.1, 0.05, 0.1, 0.02);
		if (held.isDamageableItem()) {
			held.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
		}
		Mob seer = CaptiveConduct.watcher(player);
		if (seer != null && random.nextFloat() < SEEN_CHANCE) {
			// (seen at it: dealt with, and walked straight back to the stake)
			trip.strokes = 0;
			CaptiveConduct.actUpTo(player, "saw", seer);
			if (trip.stage != Stage.HOME) {
				stage(level, player, trip, Stage.HOME, now);
			}
			return;
		}
		trip.strokes++;
		if (trip.strokes < LEAD_STROKES) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.outing.sawing", trip.strokes * 100 / LEAD_STROKES)
				.withStyle(ChatFormatting.GRAY));
			return;
		}
		// through: the rope parts, and they're loose (the camp hunts them once it sees: StoryHard)
		level.playSound(null, nx, ny, nz, SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 1.0F, 0.9F);
		unlead(player);
		player.removeAttached(OUT);
		GUARDS.remove(trip.guard);
		TRIPS.remove(player.getUUID());
		trip.guard.getNavigation().stop();
		StoryHard.free(player, "lead_cut");
	}

	/** Back on the stake: the tether and the chain's anchor as they were, and the camp's tools taken back. */
	private static void home(ServerLevel level, ServerPlayer player, Trip trip, Out out) {
		trip.guard.getNavigation().stop();
		putBack(level, player, out);
		if (FIRE.equals(trip.kind)) {
			return;
		}
		Mob guard = trip.guard;
		boolean alive = guard.isAlive() && !guard.isRemoved();
		if (WATER.equals(trip.kind)) {
			takeBucket(player);
		} else {
			Where where = hatchetOn(player);
			if (where == Where.HAND || !trip.hiddenUnseen) {
				// (in his hand, or he saw where it went)
				if (where == Where.GONE) {
					for (ItemEntity dropped : level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(GUARD_RANGE), i -> marked(i.getItem()))) {
						dropped.discard();
					}
				} else {
					take(player, s -> s.is(ItemTags.AXES) && marked(s));
					if (where == Where.POCKET && alive && trip.hiddenSeen) {
						CaptiveConduct.actUpTo(player, "pocketed", guard);
						trip.slapped = true;
					}
				}
			} else if (alive) {
				// (he never saw it go: he swears he must have dropped it somewhere)
				say(level, guard, "hatchet_lost", Speech.YELLOW);
			}
		}
		if (!alive || trip.slapped || trip.ranOff) {
			return;
		}
		boolean shortOf = WATER.equals(trip.kind) ? trip.loads < WATER_LOADS : trip.loads < WOOD_LOGS;
		if (shortOf) {
			CaptiveConduct.actUpTo(player, "slacked", guard);
		} else {
			say(level, guard, "work_done", Speech.WHITE);
		}
	}

	/** The camp's bucket back off {@code player}. */
	private static void takeBucket(ServerPlayer player) {
		if (!take(player, s -> s.is(Items.WATER_BUCKET) || s.is(Items.BUCKET) && marked(s))) {
			take(player, s -> s.is(Items.BUCKET));
		}
	}

	/** {@code player} tied to their stake again, the chain hung from where it was. */
	private static void putBack(ServerLevel level, ServerPlayer player, Out out) {
		unlead(player);
		player.removeAttached(OUT);
		BlockState stake = level.getBlockState(out.stake());
		if (stake.is(BlockTags.FENCES) || stake.is(BlockTags.WALLS)) {
			player.setAttached(Shackles.TETHER, new Shackles.Tether(out.stake(), out.rope()));
		} else {
			// (the stake's gone meanwhile: a new one driven in)
			Shackles.tie(player, out.anchor(), level.getRandom());
		}
		StoryHard.moveAnchor(player, out.anchor());
		level.playSound(null, player.getX(), player.getY(), player.getZ(), out.rope() ? SoundEvents.LEAD_TIED : SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS,
			1.0F, 0.9F);
	}

	/** {@code player} still out but with no trip under way (a restart): their guard walks them back, or they're put back. */
	private static void resume(ServerLevel level, ServerPlayer player) {
		Out out = player.getAttached(OUT);
		if (out == null) {
			return;
		}
		Entity found = null;
		try {
			found = level.getEntity(UUID.fromString(out.guard()));
		} catch (IllegalArgumentException e) {
			// (not a UUID: put straight back)
		}
		long now = level.getGameTime();
		Trip trip;
		if (found instanceof Mob guard && guard.isAlive() && !Downed.isDowned(guard) && guard.distanceTo(player) < GUARD_RANGE && !GUARDS.contains(guard)) {
			trip = new Trip(guard, out.kind(), out.anchor(), out.anchor(), now, now);
			trip.stage = Stage.HOME;
			trip.nextTurn = Long.MAX_VALUE;
			// (what the morning brought is lost with the trip: nobody's slapped for it)
			trip.slapped = true;
			TRIPS.put(player.getUUID(), trip);
			GUARDS.add(guard);
			lead(player, trip, true);
		} else {
			// (nobody to walk them: back on their stake as they are, the camp's tools left with the stores)
			putBack(level, player, out);
			if (WATER.equals(out.kind())) {
				takeBucket(player);
			} else if (WOOD.equals(out.kind())) {
				take(player, s -> s.is(ItemTags.AXES) && marked(s));
			}
		}
	}

	private static void say(ServerLevel level, Mob guard, String kind, int color) {
		Speech.say(level, guard, Dialects.trShared(guard, "speech.jaymoskingdoms.outing." + kind + "." + level.getRandom().nextInt(LINES)), color, 16.0);
	}
}
