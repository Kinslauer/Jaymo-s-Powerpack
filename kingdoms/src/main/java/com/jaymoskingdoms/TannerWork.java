package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's leather picks) A tanner seen at their trade: in working hours the town's leatherworker goes the round of their
 * yard, a hide in hand, from the soaking cauldron or Kitchen's tanning vat to the drying rack and the skin rack, working
 * each a while. They go more often with someone's hides to tan ({@link LeatherTrade#hasLots}). Only for a player near.
 */
public final class TannerWork {
	/** How often towns are looked at (ticks); rounds are stepped this often (ticks). */
	static final int EVERY = 100, STEP = 10;
	/** A town is only looked at with a player this near; its folk are those this near its seat (blocks). */
	static final double WATCHED = 96.0, FOLK = 96.0;
	/** Working hours, by the time of day. */
	static final long WORK_FROM = 2000L, WORK_TO = 9000L;
	/** A tanner goes a round this often at most (ticks), half as long with hides of someone's to tan; the chance each look. */
	static final long ROUND_TICKS = 2400L;
	static final float START = 0.3F;
	/** Their yard: work spots this near their job site (blocks); a round takes in this many at most. */
	static final int YARD = 8, SPOTS = 3;
	/** Arrived this close (blocks); a spot not reached in this long is given up (ticks); worked this long (ticks). */
	static final double ARRIVE = 2.3;
	static final int LEG_TICKS = 600, WORK = 80, SWING = 20;
	static final float WALK = 0.5F;

	private static final Identifier RAW_HIDE = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "raw_hide");
	private static final Identifier[] WORK_BLOCKS = {
		Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "tanning_vat"), Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "drying_rack"),
		Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "skin_rack")};

	/** What's done at a spot. */
	enum Work {
		SOAK, SCRAPE, HANG
	}

	record Spot(BlockPos at, Work work) {
	}

	static final class Round {
		final Villager who;
		final List<Spot> spots;
		int spot;
		long legFrom, arrived = -1L;
		@Nullable EquipmentSlot slot;

		Round(Villager who, List<Spot> spots, long now) {
			this.who = who;
			this.spots = spots;
			this.legFrom = now;
		}
	}

	private static final Map<UUID, Round> ROUNDS = new HashMap<>();
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private TannerWork() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TannerWork::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ROUNDS.clear();
			LAST.clear();
		});
	}

	/** {@code e} is going the round of their yard ({@link Routines#idle}, {@link Comrades#busy} leave them to it). */
	public static boolean busy(net.minecraft.world.entity.Entity e) {
		return ROUNDS.containsKey(e.getUUID());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % STEP == 0 && !ROUNDS.isEmpty()) {
			for (Round r : new ArrayList<>(ROUNDS.values())) {
				if (!step(level, r, now)) {
					end(r);
				}
			}
		}
		if (now % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		if (t < WORK_FROM || t >= WORK_TO) {
			return;
		}
		RandomSource random = level.getRandom();
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !Loaded.made(level, f.seat()) || !level.isPositionEntityTicking(f.seat())
				|| !watched(level, f.seat())) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(FOLK), v -> v.isAlive() && !v.isBaby()
				&& v.getVillagerData().profession().is(VillagerProfession.LEATHERWORKER) && !busy(v))) {
				long every = LeatherTrade.hasLots(level, v.getUUID()) ? ROUND_TICKS / 2 : ROUND_TICKS;
				Long last = LAST.get(v.getUUID());
				if (last != null && now - last < every || random.nextFloat() >= START || !free(v, t)) {
					continue;
				}
				List<Spot> spots = yard(level, v, random);
				if (spots.isEmpty()) {
					continue;
				}
				LAST.put(v.getUUID(), now);
				Round r = new Round(v, spots, now);
				ROUNDS.put(v.getUUID(), r);
				hold(r);
				walk(v, spots.getFirst().at());
			}
		}
	}

	private static boolean free(Villager v, long t) {
		return Routines.free(v, t) && !Routines.busy(v) && !WaterChores.busy(v) && !Downed.isDowned(v) && !Captives.bound(v) && v.getTarget() == null;
	}

	private static boolean watched(ServerLevel level, BlockPos at) {
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.blockPosition().closerThan(at, WATCHED)) {
				return true;
			}
		}
		return false;
	}

	/** The work spots round {@code v}'s job site (cauldrons, a tanning vat, the racks), a few of them in a shuffled order. */
	private static List<Spot> yard(ServerLevel level, Villager v, RandomSource random) {
		Optional<GlobalPos> site = v.getBrain().getMemory(MemoryModuleType.JOB_SITE);
		BlockPos middle = site.isPresent() && site.get().dimension() == level.dimension() ? site.get().pos() : v.blockPosition();
		List<Block> vat = new ArrayList<>(), racks = new ArrayList<>();
		for (int i = 0; i < WORK_BLOCKS.length; i++) {
			Block b = BuiltInRegistries.BLOCK.getOptional(WORK_BLOCKS[i]).orElse(null);
			if (b != null) {
				(i == 0 ? vat : racks).add(b);
			}
		}
		List<Spot> found = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(middle.offset(-YARD, -2, -YARD), middle.offset(YARD, 2, YARD))) {
			BlockState s = level.getBlockState(p);
			Work w = s.is(Blocks.WATER_CAULDRON) || s.is(Blocks.CAULDRON) || vat.contains(s.getBlock()) ? Work.SOAK
				: racks.contains(s.getBlock()) ? (random.nextBoolean() ? Work.HANG : Work.SCRAPE) : null;
			if (w != null) {
				found.add(new Spot(p.immutable(), w));
			}
		}
		java.util.Collections.shuffle(found, new java.util.Random(random.nextLong()));
		return found.size() > SPOTS ? new ArrayList<>(found.subList(0, SPOTS)) : found;
	}

	private static boolean step(ServerLevel level, Round r, long now) {
		Villager who = r.who;
		if (!who.isAlive() || who.isRemoved() || who.level() != level || Downed.isDowned(who) || Captives.bound(who) || who.getTarget() != null
			|| who.hurtTime > 0 || who.isSleeping() || McaCompat.panicking(who) || Frights.afraid(who.getUUID())) {
			return false;
		}
		Spot spot = r.spots.get(r.spot);
		if (r.arrived < 0) {
			if (who.position().distanceToSqr(Vec3.atCenterOf(spot.at())) > (ARRIVE + 1) * (ARRIVE + 1)) {
				if (now - r.legFrom > LEG_TICKS) {
					return false;
				}
				walk(who, spot.at());
				return true;
			}
			r.arrived = now;
			who.getNavigation().stop();
		}
		who.getLookControl().setLookAt(Vec3.atCenterOf(spot.at()));
		long worked = now - r.arrived;
		if (worked % SWING < STEP) {
			work(level, r, spot);
		}
		if (worked < WORK) {
			return true;
		}
		r.spot++;
		if (r.spot >= r.spots.size()) {
			return false;
		}
		r.legFrom = now;
		r.arrived = -1L;
		walk(who, r.spots.get(r.spot).at());
		return true;
	}

	/** A stroke of the work: a swing, its sound, a little of what it throws up. */
	private static void work(ServerLevel level, Round r, Spot spot) {
		r.who.swing(r.slot == EquipmentSlot.OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		BlockPos at = spot.at();
		double x = at.getX() + 0.5, y = at.getY() + 1.0, z = at.getZ() + 0.5;
		switch (spot.work()) {
			case SOAK -> {
				level.playSound(null, at, SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 0.35F, 0.8F + level.getRandom().nextFloat() * 0.2F);
				level.sendParticles(ParticleTypes.SPLASH, x, y, z, 6, 0.25, 0.05, 0.25, 0.0);
			}
			case SCRAPE -> {
				level.playSound(null, at, SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 0.35F, 0.7F + level.getRandom().nextFloat() * 0.2F);
				level.sendParticles(ParticleTypes.CRIT, x, y - 0.3, z, 3, 0.2, 0.2, 0.2, 0.0);
			}
			case HANG -> level.playSound(null, at, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.5F, 0.9F);
		}
	}

	private static void end(Round r) {
		ROUNDS.remove(r.who.getUUID());
		if (r.slot != null && WorkScenes.isMarked(r.who.getItemBySlot(r.slot))) {
			r.who.setItemSlot(r.slot, ItemStack.EMPTY);
		}
	}

	private static void walk(Villager v, BlockPos to) {
		BehaviorUtils.setWalkAndLookTargetMemories(v, to, WALK, 1);
	}

	/** A hide in their hand for the round (Kitchen's raw hide, else leather): an empty hand only. */
	private static void hold(Round r) {
		Villager who = r.who;
		EquipmentSlot slot = who.getMainHandItem().isEmpty() ? EquipmentSlot.MAINHAND : who.getOffhandItem().isEmpty() ? EquipmentSlot.OFFHAND : null;
		if (slot == null) {
			return;
		}
		Item hide = BuiltInRegistries.ITEM.getOptional(RAW_HIDE).orElse(Items.LEATHER);
		who.setItemSlot(slot, WorkScenes.marked(hide));
		who.setDropChance(slot, 0.0F);
		r.slot = slot;
	}
}
