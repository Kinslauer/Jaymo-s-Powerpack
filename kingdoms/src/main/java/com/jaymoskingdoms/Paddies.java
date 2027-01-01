package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The blossom folk's paddies and fields, as the wild boar ({@link com.jaymoskingdoms.beasts.WildBoar}) find them: the
 * nearest plants to root up that no lamp shines on ({@link #nearest}), the digging itself ({@link #dig}), and the folk who
 * come out next day and plant again what was dug ({@link #tick}). What's been dug is saved, so a field is set right
 * however long after.
 */
public final class Paddies {
	/** How far from a blossom settlement's seat its fields lie, its farmsteads' too. */
	static final int FIELDS = 80;
	/** A plant in lamplight this bright or brighter is left alone. */
	public static final int LIT = 10;
	/** How far above and below itself a boar looks. */
	static final int HIGH = 16;
	/** Looked at this often (ticks), by day ({@link #FROM} to {@link #TILL}). */
	static final int EVERY = 20;
	static final long FROM = 1000L, TILL = 11000L;
	/** How many are out planting at once, how far they come, how near they have to get, and how long they try (ticks). */
	static final int HANDS = 3, TRY_TICKS = 400;
	static final double COME = 40.0, REACH = 4.5;
	/** What's remembered at most. */
	static final int MOST = 256;
	static final float WALK = 0.55F, SAY_CHANCE = 0.3F;
	static final double SPEECH_RANGE = 12.0;
	static final int LINES = 3;

	/** A plant rooted up, and what stood there. */
	record Dug(BlockPos pos, BlockState plant) {
		static final Codec<Dug> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("pos").forGetter(Dug::pos),
			BlockState.CODEC.fieldOf("plant").forGetter(Dug::plant)).apply(i, Dug::new));
	}

	private record Hand(UUID who, long until) {
	}

	/** Every plant rooted up and not planted again yet. On the overworld. */
	static final AttachmentType<List<Dug>> DUG = AttachmentRegistry.create(JaymosKingdoms.id("paddies_dug"), b -> b.persistent(Dug.CODEC.listOf()));

	/** Who is on their way to plant which. */
	private static final Map<BlockPos, Hand> OUT = new HashMap<>();

	private Paddies() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY == 0) {
				tick(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OUT.clear());
	}

	/** {@code f} is one of the blossom folk's own places. */
	static boolean blossom(ServerLevel level, Faction f) {
		return !f.fallen() && (BlossomClans.of(level.getServer(), f) != null || f.type() == FactionType.VILLAGE && BlossomVillages.blossom(level, f));
	}

	// ---- the boar ---------------------------------------------------------------------------------------------------------

	/** The nearest plant of a blossom settlement's fields within {@code range} of {@code from} that no lamp keeps, or null. Loaded land only. */
	public static @Nullable BlockPos nearest(ServerLevel level, BlockPos from, int range) {
		if (level != Factions.level(level.getServer())) {
			return null;
		}
		List<BlockPos> seats = new ArrayList<>();
		for (Faction f : Factions.all(level.getServer())) {
			if (flat(f.seat(), from) <= (long)(FIELDS + range) * (FIELDS + range) && blossom(level, f)) {
				seats.add(f.seat());
			}
		}
		if (seats.isEmpty()) {
			return null;
		}
		BlockPos best = null;
		double bestD = (double)range * range;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int cx = SectionPos.blockToSectionCoord(from.getX() - range); cx <= SectionPos.blockToSectionCoord(from.getX() + range); cx++) {
			for (int cz = SectionPos.blockToSectionCoord(from.getZ() - range); cz <= SectionPos.blockToSectionCoord(from.getZ() + range); cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				LevelChunkSection[] sections = chunk.getSections();
				for (int i = 0; i < sections.length; i++) {
					int bottom = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
					// (a section with no plant in it is passed over whole)
					if (bottom > from.getY() + HIGH || bottom + 15 < from.getY() - HIGH || sections[i].hasOnlyAir()
						|| !sections[i].maybeHas(s -> s.getBlock() instanceof CropBlock)) {
						continue;
					}
					for (int n = 0; n < 4096; n++) {
						int x = n & 15, z = n >> 4 & 15, y = n >> 8;
						if (!(sections[i].getBlockState(x, y, z).getBlock() instanceof CropBlock)) {
							continue;
						}
						at.set(SectionPos.sectionToBlockCoord(cx) + x, bottom + y, SectionPos.sectionToBlockCoord(cz) + z);
						double d = at.distSqr(from);
						if (d < bestD && level.getBrightness(LightLayer.BLOCK, at) < LIT && seats.stream().anyMatch(s -> flat(s, at) <= (long)FIELDS * FIELDS)) {
							bestD = d;
							best = at.immutable();
						}
					}
				}
			}
		}
		return best;
	}

	private static long flat(BlockPos a, BlockPos b) {
		long dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
		return dx * dx + dz * dz;
	}

	/** Roots up the plant at {@code pos}: nothing is left of it, tilled ground is turned to dirt, and the folk will see to it. */
	public static void dig(ServerLevel level, BlockPos pos) {
		BlockState plant = level.getBlockState(pos);
		if (!(plant.getBlock() instanceof CropBlock crop)) {
			return;
		}
		level.destroyBlock(pos, false);
		if (level.getBlockState(pos.below()).is(Blocks.FARMLAND)) {
			level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
		}
		List<Dug> dug = new ArrayList<>(level.getAttachedOrElse(DUG, List.of()));
		dug.removeIf(d -> d.pos().equals(pos));
		dug.add(new Dug(pos.immutable(), crop.getStateForAge(0)));
		if (dug.size() > MOST) {
			dug.removeFirst();
		}
		level.setAttached(DUG, List.copyOf(dug));
	}

	// ---- setting it right --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		List<Dug> dug = level.getAttachedOrElse(DUG, List.of());
		if (dug.isEmpty()) {
			OUT.clear();
			return;
		}
		long t = Royals.timeOfDay(level), now = level.getGameTime();
		if (t < FROM || t >= TILL) {
			OUT.clear();
			return;
		}
		List<Dug> left = new ArrayList<>(dug);
		Set<UUID> busy = new HashSet<>();
		OUT.values().removeIf(h -> now >= h.until());
		OUT.values().forEach(h -> busy.add(h.who()));
		for (Iterator<Dug> it = left.iterator(); it.hasNext();) {
			Dug d = it.next();
			if (!level.isPositionEntityTicking(d.pos())) {
				OUT.remove(d.pos());
				continue;
			}
			if (!open(level, d)) {
				// (somebody has built or planted there since)
				OUT.remove(d.pos());
				it.remove();
				continue;
			}
			// (whoever is by it already, rather than whoever was sent: one may be stuck behind a fence)
			Villager by = free(level, d.pos(), REACH, Set.of(), t);
			if (by != null) {
				if (plant(level, by, d)) {
					it.remove();
				}
				OUT.remove(d.pos());
				continue;
			}
			Hand hand = OUT.get(d.pos());
			if (hand == null) {
				if (OUT.size() < HANDS) {
					Villager v = free(level, d.pos(), COME, busy, t);
					if (v != null) {
						OUT.put(d.pos(), new Hand(v.getUUID(), now + TRY_TICKS));
						busy.add(v.getUUID());
					}
				}
				continue;
			}
			if (!(level.getEntity(hand.who()) instanceof Villager v) || !v.isAlive() || !free(v, t)) {
				OUT.remove(d.pos());
				continue;
			}
			TaleScenes.walkTo(v, Vec3.atBottomCenterOf(d.pos()), WALK);
		}
		if (left.size() != dug.size()) {
			level.setAttached(DUG, List.copyOf(left));
		}
	}

	/** Nothing has been put where it was: bare, or a paddy's own water. */
	private static boolean open(ServerLevel level, Dug d) {
		BlockState there = level.getBlockState(d.pos());
		boolean wet = d.plant().getFluidState().is(FluidTags.WATER);
		return wet ? there.is(Blocks.WATER) && there.getFluidState().isSource() : there.isAir();
	}

	/** {@code v} has the time: their own hours, or a farmer's working ones. */
	private static boolean free(Villager v, long t) {
		return Routines.freeOf(v, t) || Routines.idle(v) && !Meals.eating(v) && !Visitors.is(v)
			&& (v instanceof Worker w && w.role() >= 0 ? w.role() == Folk.FARMER && !w.isCarrying() : v.getVillagerData().profession().is(VillagerProfession.FARMER));
	}

	private static @Nullable Villager free(ServerLevel level, BlockPos pos, double range, Set<UUID> busy, long t) {
		Villager best = null;
		double bestD = range * range;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(range, Math.min(range, HIGH), range), v -> v.isAlive() && !v.isBaby())) {
			double d = v.distanceToSqr(Vec3.atCenterOf(pos));
			if (d < bestD && !busy.contains(v.getUUID()) && !StreetFolk.guard(v) && free(v, t)) {
				bestD = d;
				best = v;
			}
		}
		return best;
	}

	/** Plants it again; false if it's too dark to just now. */
	private static boolean plant(ServerLevel level, Villager v, Dug d) {
		if (level.getRawBrightness(d.pos(), 0) < 8) {
			return false;
		}
		BlockPos under = d.pos().below();
		if (!d.plant().getFluidState().is(FluidTags.WATER) && level.getBlockState(under).is(Blocks.DIRT)) {
			level.setBlockAndUpdate(under, Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, 7));
		}
		if (!d.plant().canSurvive(level, d.pos())) {
			// (the bed itself is gone: nothing will grow there)
			return true;
		}
		level.setBlock(d.pos(), d.plant(), Block.UPDATE_ALL);
		v.getLookControl().setLookAt(Vec3.atCenterOf(d.pos()));
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, d.pos(), SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 0.8F, 1.0F);
		if (v.getRandom().nextFloat() < SAY_CHANCE) {
			Speech.say(level, v, Component.translatable("talk.jaymoskingdoms.paddy.dug." + v.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
		}
		return true;
	}
}
