package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A town's sculptor (after Andy's Legacy of Iberia pick m1, "a sculptor in bigger towns carves statues you can place").
 * The painter's twin in stone ({@link Painters}): only a bigger town (from {@link #FROM_SIZE} people, where the painter's
 * studio wants a rich one) lays out a sculptor's yard; a yard brings a sculptor ({@link TownTrades}), an MCA villager who
 * works at the yard's stonecutter by day and finishes a statue every {@link #WORK_TICKS} (two days), stood in the yard for
 * sale against its walls, up to {@link #MOST}. Each is one of a kind ({@link Statues}, {@link Artworks.Work}).
 *
 * <p>Buying: use a statue standing in the yard to hear its price, and again within {@link #CONFIRM_TICKS} to pay it, in
 * the town's own coin. The price is a painting's of the same grade ({@link Artworks#studioPrice}); the coins go to the
 * realm's storehouse and every sale makes the sculptor better known ({@link Artworks#sold}); a dead sculptor's works are
 * worth more ({@link Artworks#died}), and a sculptor knows their own stolen work held in a hand ({@link Painters}).
 */
public final class Sculptors {
	/** The yard's catalogue id. */
	public static final String YARD = "sculptor_yard";
	/** Only a town this big (people) lays out a yard. */
	static final int FROM_SIZE = 32;
	/** A new statue this often (as the painter's works), while fewer than this many stand for sale. */
	static final long WORK_TICKS = 48000L;
	static final int MOST = 4;
	/** The sculptor is at work this near the yard's middle. */
	static final double AT_YARD = 4.5;
	static final float WALK = 0.5F;
	/** A second use this soon buys. */
	static final long CONFIRM_TICKS = 100L;

	/** When each sculptor last finished a statue (game time). */
	static final AttachmentType<Long> LAST = AttachmentRegistry.create(JaymosKingdoms.id("sculptor_last_work"), b -> b.persistent(Codec.LONG));
	/** Player → (the statue they asked the price of, until when a second use buys it). */
	private static final Map<UUID, Asked> ASKED = new HashMap<>();

	private record Asked(BlockPos pos, long until) {
	}

	private Sculptors() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager v && is(v) && v.level() instanceof ServerLevel level) {
				Artworks.died(level.getServer(), v.getUUID());
				Faction f = Theft.lawAt(level, v.blockPosition());
				if (f != null) {
					TownCrier.town(level, f, "sculptor_died", v.getName());
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ASKED.clear());
	}

	/** {@code v} is a town's sculptor. */
	static boolean is(Villager v) {
		return !v.isBaby() && Professions.SCULPTOR != null && v.getVillagerData().profession().value() == Professions.SCULPTOR;
	}

	/** {@code f} keeps a sculptor: it has a yard standing. */
	static boolean wanted(MinecraftServer server, Faction f) {
		return CivicHalls.hasBuilding(server, f.id(), YARD);
	}

	// ---- the day's work ---------------------------------------------------------------------------------------------

	/** By day (from {@link Jobs}): the sculptor goes to the yard, chisels at the stonecutter, and now and then finishes a statue. */
	static void work(ServerLevel level, Faction f, Villager v, long now) {
		if (v.isSleeping()) {
			return;
		}
		Works.Built yard = CivicHalls.nearestBuilt(level.getServer(), f, YARD, v.blockPosition());
		if (yard == null) {
			return;
		}
		BlockPos middle = CivicHalls.center(yard);
		if (v.position().distanceToSqr(Vec3.atBottomCenterOf(middle)) > AT_YARD * AT_YARD) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(middle, WALK, 1));
			return;
		}
		BlockPos bench = bench(level, yard);
		if (bench != null) {
			v.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(bench));
			if (level.getRandom().nextFloat() < 0.4F) {
				v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, bench, SoundEvents.STONE_HIT, SoundSource.NEUTRAL, 0.6F, 1.3F);
			}
		}
		Long last = v.getAttached(LAST);
		if (last != null && now - last < WORK_TICKS) {
			return;
		}
		if (forSale(level, yard) >= MOST) {
			return;
		}
		Artworks.Work work = new Artworks.Work(v.getUUID(), v.getName().getString(), Statues.rollGrade(level.getRandom()).ordinal(), now / 24000L, f.id(), false);
		ItemStack statue = Statues.stack(level, Statues.roll(level.getRandom()), work, f);
		BlockPos done = Statues.standIn(level, yard.min().above(), floor(yard).above(), statue, f.id(), true, false);
		if (done != null) {
			v.setAttached(LAST, now);
			level.playSound(null, done, SoundEvents.STONE_PLACE, SoundSource.NEUTRAL, 1.0F, 0.8F);
		}
	}

	/** The far corner of the yard's floor (its paving's level): what stands in it stands one above. */
	private static BlockPos floor(Works.Built yard) {
		return new BlockPos(yard.max().getX(), yard.min().getY(), yard.max().getZ());
	}

	/** The yard's stonecutter, if it still stands (looked for on the floor's level only). */
	private static @Nullable BlockPos bench(ServerLevel level, Works.Built yard) {
		for (BlockPos p : BlockPos.betweenClosed(yard.min().above(), floor(yard).above())) {
			if (level.getBlockState(p).is(Blocks.STONECUTTER)) {
				return p.immutable();
			}
		}
		return null;
	}

	/** How many statues stand for sale in {@code yard} (on its floor). */
	private static int forSale(ServerLevel level, Works.Built yard) {
		int n = 0;
		for (BlockPos p : BlockPos.betweenClosed(yard.min().above(), floor(yard).above())) {
			if (level.getBlockState(p).getBlock() instanceof Statue && level.getBlockEntity(p) instanceof Statue.Entity e && e.forSale()) {
				n++;
			}
		}
		return n;
	}

	// ---- buying -------------------------------------------------------------------------------------------------------

	/** {@code player} used the statue {@code e} for sale at {@code pos}: its price, then (used again soon) the sale. */
	static void buy(ServerLevel level, ServerPlayer player, BlockPos pos, Statue.Entity e) {
		ItemStack stack = e.stack();
		Artworks.Work work = Artworks.work(stack);
		if (work == null) {
			return;
		}
		MinecraftServer server = level.getServer();
		Faction f = e.realm() < 0 ? null : Factions.get(server, e.realm());
		long price = Artworks.studioPrice(server, work);
		long now = level.getGameTime();
		Asked asked = ASKED.get(player.getUUID());
		if (asked == null || !asked.pos().equals(pos) || asked.until() < now) {
			ASKED.put(player.getUUID(), new Asked(pos.immutable(), now + CONFIRM_TICKS));
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.sculptor.price", stack.getHoverName(),
				Statues.gradeName(work), Artworks.painterName(work), Money.text(f, price)).withStyle(ChatFormatting.GOLD));
			return;
		}
		ASKED.remove(player.getUUID());
		if (!Money.charge(player, f, price)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.painter.short", Money.text(f, price)).withStyle(ChatFormatting.RED));
			return;
		}
		ItemStack bought = stack.copy();
		Component title = bought.getHoverName();
		e.setStack(ItemStack.EMPTY);
		level.removeBlock(pos, false);
		if (!player.getInventory().add(bought) && !bought.isEmpty()) {
			player.drop(bought, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		if (f != null) {
			ServerLevel stores = Factions.level(server);
			for (ItemStack coins : Money.stacks(server, f, price)) {
				Storage.put(stores, f, coins);
			}
		}
		Artworks.sold(server, work.painter());
		level.playSound(null, pos, SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.painter.bought", title, Money.textPaid(f, price)).withStyle(ChatFormatting.GOLD));
	}

	// ---- the yard ------------------------------------------------------------------------------------------------------

	/**
	 * A sculptor's yard (11 x 12): a paved yard behind a low wall with a gap for a gate, where the finished statues stand
	 * for sale against the walls, and at the back an open-fronted workshop under a roof: the stonecutter, blocks of white
	 * calcite and plain stone waiting to be carved, a chest of chisels and a lantern. Regional roof and walls follow
	 * {@link JobHalls.Region#of}.
	 */
	static Blueprint design(Buildings.Kit k) {
		JobHalls.Region region = JobHalls.Region.of(k);
		int w = 11, d = 12, shop = 7;
		Buildings.Sketch s = new Buildings.Sketch(YARD, w, d, 12);
		Palette p = k.p;
		boolean stoneWalls = region == JobHalls.Region.COLD || region == JobHalls.Region.DRY;
		for (int x = 0; x < w; x++) {
			for (int z = 1; z < d; z++) {
				boolean edge = x == 0 || x == w - 1 || z == 1 || z == d - 1;
				// (the yard paved like the town's lanes, the workshop floored)
				s.set(x, 0, z, edge ? p.wall() : z >= shop ? p.floor() : p.path());
			}
		}
		// a step at the gate
		for (int x = 3; x <= 7; x++) {
			s.set(x, 0, 0, k.road);
		}
		// the yard's low wall: two high, capped, with a gap for the gate at the front
		for (int z = 1; z < shop; z++) {
			for (int x : new int[] {0, w - 1}) {
				s.set(x, 1, z, p.wall());
				s.set(x, 2, z, k.wallTop);
			}
		}
		for (int x = 0; x < w; x++) {
			if (x >= 4 && x <= 6) {
				continue;
			}
			s.set(x, 1, 1, p.wall());
			s.set(x, 2, 1, k.wallTop);
		}
		// the workshop: side and back walls up to the roof, its front open to the yard but for the corner posts
		for (int z = shop; z < d; z++) {
			for (int y = 1; y <= 4; y++) {
				for (int x : new int[] {0, w - 1}) {
					boolean post = z == shop || z == d - 1;
					s.set(x, y, z, post ? p.log() : region == JobHalls.Region.BLOSSOM ? k.infill : stoneWalls ? Buildings.Sketch.weathered(p, x, y, z, k.salt) : p.planks());
				}
			}
		}
		for (int x = 1; x < w - 1; x++) {
			for (int y = 1; y <= 4; y++) {
				s.set(x, y, d - 1, region == JobHalls.Region.BLOSSOM ? k.infill : stoneWalls ? Buildings.Sketch.weathered(p, x, y, d - 1, k.salt) : p.planks());
			}
		}
		if (region == JobHalls.Region.DRY) {
			s.flat(0, w - 1, shop, d - 1, 5, p.wall(), p.slab());
		} else if (region == JobHalls.Region.WET) {
			s.hip(0, w - 1, shop, d - 1, 5, k.roofStairs, k.roofSlab);
		} else {
			s.gable(0, w - 1, shop, d - 1, 5, k.roofStairs, k.roofSlab, region == JobHalls.Region.BLOSSOM ? k.infill : stoneWalls ? p.wall() : p.planks());
		}
		// the stonecutter with a block being worked beside it, stone waiting by the back wall, a chest of chisels, lanterns
		s.set(3, 1, 8, Buildings.Sketch.facing(Blocks.STONECUTTER, Direction.NORTH));
		s.set(5, 1, 8, Blocks.CALCITE.defaultBlockState());
		s.set(2, 1, 10, Blocks.CALCITE.defaultBlockState());
		s.set(3, 1, 10, Blocks.STONE.defaultBlockState());
		s.set(2, 2, 10, Blocks.STONE.defaultBlockState());
		s.set(4, 1, 10, Buildings.Sketch.top(Blocks.SMOOTH_STONE_SLAB.defaultBlockState()));
		s.set(8, 1, 10, Buildings.Sketch.facing(Blocks.CHEST, Direction.NORTH));
		s.set(9, 1, 10, Blocks.CRAFTING_TABLE.defaultBlockState());
		s.set(5, 2, 8, Blocks.LANTERN.defaultBlockState());
		s.set(9, 2, 10, Blocks.LANTERN.defaultBlockState());
		return s.done();
	}
}
