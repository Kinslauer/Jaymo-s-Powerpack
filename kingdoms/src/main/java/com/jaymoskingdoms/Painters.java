package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A town's painter (Andy, 2026-12-10; picks p-villager, p-studio, p-works, p-buy, p-fame). The wealthiest third of the
 * realms (as with the speakeasies, {@link Underworld#richest}) put up a studio; a studio brings a painter
 * ({@link TownTrades}), an MCA villager who works at the easel by day and finishes a new work every
 * {@link #WORK_TICKS} (two days), hung on the studio's walls for sale, up to {@link #MOST}. Each is one of a kind
 * ({@link Artworks.Work}).
 *
 * <p>Buying: use a work on the studio wall to hear its price, and again within {@link #CONFIRM_TICKS} to pay it. The
 * coins go to the realm's storehouse, and every sale makes the painter better known ({@link Artworks#sold}). A painter
 * who dies makes all their works worth more ({@link Artworks#died}).
 */
public final class Painters {
	/** The studio's catalogue id. */
	public static final String STUDIO = "studio";
	/** A new work this often (Andy's answer: every 2 days), while fewer than this many hang for sale. */
	static final long WORK_TICKS = 48000L;
	static final int MOST = 6;
	/** The painter is at work this near the studio's middle. */
	static final double AT_STUDIO = 4.0;
	static final float WALK = 0.5F;
	/** A second use this soon buys. */
	static final long CONFIRM_TICKS = 100L;
	/** Tries at finding a free bit of studio wall for a new work. */
	static final int HANG_TRIES = 60;
	/** The biggest work a studio wall takes (blocks). */
	static final int STUDIO_W = 4, STUDIO_H = 3;

	/** When each painter last finished a work (game time). */
	static final AttachmentType<Long> LAST = AttachmentRegistry.create(JaymosKingdoms.id("painter_last_work"), b -> b.persistent(Codec.LONG));
	/** Andy's answers: a commission costs half again the grade's studio price, paid up front, and is ready in 3 days. */
	static final float COMMISSION_FACTOR = 1.5F;
	static final long COMMISSION_DAYS = 3L;
	/** Andy's answer: a painter knows their stolen work hung or held this near, any grade, cleaned or not. */
	static final double KNOWS_RANGE = 8.0;
	/** A stolen work a player hung is laid at their door if they are this near it when the painter sees it. */
	static final double HANGER_NEAR = 16.0;
	public static final String COMMISSION = "commission_", COLLECT = "collect_work";

	/** A commission: the grade, and the day it is ready. */
	record Commission(int grade, long ready) {
		static final Codec<Commission> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("grade").forGetter(Commission::grade),
			Codec.LONG.fieldOf("ready").forGetter(Commission::ready)
		).apply(i, Commission::new));
	}

	/** A painter's commissions: player UUID → what they asked for. On the painter. */
	static final AttachmentType<Map<String, Commission>> COMMISSIONS = AttachmentRegistry.create(JaymosKingdoms.id("painter_commissions"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Commission.CODEC)));
	/** Stolen works each painter has already cried over (painter → work keys). */
	private static final Map<UUID, java.util.Set<String>> CRIED = new HashMap<>();
	/** Player → (the work they asked the price of, until when a second use buys it). */
	private static final Map<UUID, Asked> ASKED = new HashMap<>();

	private record Asked(UUID painting, long until) {
	}

	private Painters() {
	}

	static void register() {
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel level)
				|| !(entity instanceof Painting painting) || sp.isShiftKeyDown() || sp.isSpectator()) {
				return InteractionResult.PASS;
			}
			Artworks.Hang h = painting.getAttached(Artworks.HANG);
			if (h == null || !h.forSale() || h.work().isEmpty()) {
				return InteractionResult.PASS;
			}
			buy(level, sp, painting, h.work().get(), h.realm());
			return InteractionResult.SUCCESS;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager v && is(v) && v.level() instanceof ServerLevel level) {
				Artworks.died(level.getServer(), v.getUUID());
				Faction f = Theft.lawAt(level, v.blockPosition());
				if (f != null) {
					TownCrier.town(level, f, "painter_died", v.getName());
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Painters::knows);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ASKED.clear();
			CRIED.clear();
		});
	}

	/** {@code v} is a town's painter. */
	static boolean is(Villager v) {
		return !v.isBaby() && Professions.PAINTER != null && v.getVillagerData().profession().value() == Professions.PAINTER;
	}

	/** Only the wealthiest third of the realms put up a studio (Andy's answer, like the speakeasies). */
	static boolean mayBuild(MinecraftServer server, Faction f) {
		return Underworld.richest(server).contains(f.id());
	}

	/** {@code f} keeps a painter: it has a studio standing. */
	static boolean wanted(MinecraftServer server, Faction f) {
		return CivicHalls.hasBuilding(server, f.id(), STUDIO);
	}

	// ---- the day's work ---------------------------------------------------------------------------------------------

	/** By day (from {@link Jobs}): the painter goes to the studio, works at the easel, and now and then finishes a work. */
	static void work(ServerLevel level, Faction f, Villager v, long now) {
		if (v.isSleeping()) {
			return;
		}
		Works.Built studio = CivicHalls.nearestBuilt(level.getServer(), f, STUDIO, v.blockPosition());
		if (studio == null) {
			return;
		}
		BlockPos middle = CivicHalls.center(studio);
		if (v.position().distanceToSqr(Vec3.atBottomCenterOf(middle)) > AT_STUDIO * AT_STUDIO) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(middle, WALK, 1));
			return;
		}
		BlockPos easel = easel(level, studio);
		if (easel != null) {
			v.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(easel));
			if (level.getRandom().nextFloat() < 0.4F) {
				v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, easel, SoundEvents.BRUSH_GENERIC, SoundSource.NEUTRAL, 0.5F, 1.2F);
			}
		}
		Long last = v.getAttached(LAST);
		if (last != null && now - last < WORK_TICKS) {
			return;
		}
		if (forSale(level, studio) >= MOST) {
			return;
		}
		Painting done = Artworks.hangIn(level, studio.min(), studio.max(), HANG_TRIES,
			() -> Artworks.pick(level, level.getRandom(), STUDIO_W, STUDIO_H),
			variant -> new Artworks.Work(v.getUUID(), v.getName().getString(), Artworks.roll(level.getRandom(), variant).ordinal(),
				now / 24000L, f.id(), false), f.id(), true);
		if (done != null) {
			v.setAttached(LAST, now);
			level.playSound(null, done.blockPosition(), SoundEvents.PAINTING_PLACE, SoundSource.NEUTRAL, 1.0F, 1.0F);
		}
	}

	/** The studio's easel, if it still stands. */
	private static @Nullable BlockPos easel(ServerLevel level, Works.Built studio) {
		for (BlockPos p : BlockPos.betweenClosed(studio.min(), studio.max())) {
			if (Easel.BLOCK != null && level.getBlockState(p).is(Easel.BLOCK)) {
				return p.immutable();
			}
		}
		return null;
	}

	/** How many works hang for sale in {@code studio}. */
	private static int forSale(ServerLevel level, Works.Built studio) {
		AABB box = new AABB(Vec3.atLowerCornerOf(studio.min()), Vec3.atLowerCornerOf(studio.max()).add(1.0, 1.0, 1.0));
		return level.getEntitiesOfClass(Painting.class, box, p -> {
			Artworks.Hang h = p.getAttached(Artworks.HANG);
			return h != null && h.forSale();
		}).size();
	}

	// ---- buying -------------------------------------------------------------------------------------------------------

	private static void buy(ServerLevel level, ServerPlayer player, Painting painting, Artworks.Work work, int realm) {
		MinecraftServer server = level.getServer();
		Faction f = realm < 0 ? null : Factions.get(server, realm);
		long price = Artworks.studioPrice(server, work);
		long now = level.getGameTime();
		Asked asked = ASKED.get(player.getUUID());
		if (asked == null || !asked.painting().equals(painting.getUUID()) || asked.until() < now) {
			ASKED.put(player.getUUID(), new Asked(painting.getUUID(), now + CONFIRM_TICKS));
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.painter.price", Artworks.title(painting),
				Artworks.gradeName(work), Artworks.painterName(work), Money.text(f, price)).withStyle(ChatFormatting.GOLD));
			return;
		}
		ASKED.remove(player.getUUID());
		if (!Money.charge(player, f, price)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.painter.short", Money.text(f, price)).withStyle(ChatFormatting.RED));
			return;
		}
		ItemStack stack = Artworks.stack(painting.getVariant(), work);
		painting.discard();
		if (!player.getInventory().add(stack) && !stack.isEmpty()) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		if (f != null) {
			ServerLevel stores = Factions.level(server);
			for (ItemStack coins : Money.stacks(server, f, price)) {
				Storage.put(stores, f, coins);
			}
		}
		Artworks.sold(server, work.painter());
		level.playSound(null, painting.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.painter.bought", Artworks.title(painting), Money.textPaid(f, price))
			.withStyle(ChatFormatting.GOLD));
	}

	// ---- commissions ---------------------------------------------------------------------------------------------------

	/** The grade a commission button asks for ({@code commission_sketch}...), or null if {@code action} isn't one. */
	static Artworks.@Nullable Grade commissionGrade(String action) {
		if (!action.startsWith(COMMISSION)) {
			return null;
		}
		for (Artworks.Grade g : Artworks.Grade.values()) {
			if (action.equals(COMMISSION + g.key())) {
				return g;
			}
		}
		return null;
	}

	private static @Nullable Commission commission(Villager v, ServerPlayer player) {
		return v.getAttachedOrElse(COMMISSIONS, Map.<String, Commission>of()).get(player.getUUID().toString());
	}

	/** A painter offers to take a commission from one who has none waiting with them. */
	static boolean offersCommission(ServerPlayer player, LivingEntity v) {
		return v instanceof Villager villager && is(villager) && commission(villager, player) == null;
	}

	/** One whose commission is ready may collect it. */
	static boolean offersCollect(ServerPlayer player, LivingEntity v) {
		if (!(v instanceof Villager villager) || !is(villager) || !(v.level() instanceof ServerLevel level)) {
			return false;
		}
		Commission c = commission(villager, player);
		return c != null && level.getGameTime() / 24000L >= c.ready();
	}

	/** What a commission of {@code grade} from {@code v} costs (milli): half again the studio price, their fame and all. */
	static long commissionPrice(MinecraftServer server, Villager v, Artworks.Grade grade) {
		return (long)(Artworks.studioPrice(server, new Artworks.Work(v.getUUID(), "", grade.ordinal(), 0L, -1, false)) * COMMISSION_FACTOR);
	}

	/** {@code player} asks {@code v} for a work of {@code grade}, paid up front. What the painter says. */
	static @Nullable Component commission(ServerPlayer player, LivingEntity v, Artworks.Grade grade) {
		if (!(v instanceof Villager painter) || !(player.level() instanceof ServerLevel level) || !offersCommission(player, v)) {
			return null;
		}
		MinecraftServer server = level.getServer();
		Faction f = Theft.lawAt(level, v.blockPosition());
		long price = commissionPrice(server, painter, grade);
		if (!Money.charge(player, f, price)) {
			return Component.translatable("message.jaymoskingdoms.painter.commission.short", Artworks.gradeName(grade), Money.text(f, price));
		}
		if (f != null) {
			ServerLevel stores = Factions.level(server);
			for (ItemStack coins : Money.stacks(server, f, price)) {
				Storage.put(stores, f, coins);
			}
		}
		long ready = level.getGameTime() / 24000L + COMMISSION_DAYS;
		Map<String, Commission> all = new HashMap<>(painter.getAttachedOrElse(COMMISSIONS, Map.<String, Commission>of()));
		all.put(player.getUUID().toString(), new Commission(grade.ordinal(), ready));
		painter.setAttached(COMMISSIONS, Map.copyOf(all));
		return Component.translatable("message.jaymoskingdoms.painter.commission.taken", Artworks.gradeName(grade), Money.textPaid(f, price), COMMISSION_DAYS);
	}

	/** {@code player} collects a finished commission from {@code v}. What the painter says. */
	static @Nullable Component collect(ServerPlayer player, LivingEntity v) {
		if (!(v instanceof Villager painter) || !(player.level() instanceof ServerLevel level) || !offersCollect(player, v)) {
			return null;
		}
		Commission c = commission(painter, player);
		Artworks.Grade grade = Artworks.Grade.of(c.grade());
		// (a fine work or better is never a quick mob portrait)
		Holder<PaintingVariant> variant = grade == Artworks.Grade.SKETCH ? Artworks.pick(level, level.getRandom(), 4, 4)
			: Artworks.variant(level, Artworks.MASTERS.get(level.getRandom().nextInt(Artworks.MASTERS.size())));
		if (variant == null) {
			return null;
		}
		Faction f = Theft.lawAt(level, v.blockPosition());
		Artworks.Work work = new Artworks.Work(painter.getUUID(), painter.getName().getString(), grade.ordinal(), level.getGameTime() / 24000L,
			f == null ? -1 : f.id(), false);
		ItemStack stack = Artworks.stack(variant, work);
		Component title = Artworks.title(stack);
		if (!player.getInventory().add(stack) && !stack.isEmpty()) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		Map<String, Commission> all = new HashMap<>(painter.getAttachedOrElse(COMMISSIONS, Map.<String, Commission>of()));
		all.remove(player.getUUID().toString());
		painter.setAttached(COMMISSIONS, Map.copyOf(all));
		Artworks.sold(level.getServer(), painter.getUUID());
		return Component.translatable("message.jaymoskingdoms.painter.commission.done." + level.getRandom().nextInt(3), title);
	}

	// ---- a painter knows their own work ------------------------------------------------------------------------------

	/**
	 * (Andy's answer) A painter who sees a work of theirs that was ever stolen, held by a player or hung within
	 * {@link #KNOWS_RANGE}, any grade, cleaned or not, cries thief: the theft is laid at that player's door.
	 */
	private static void knows(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % 40 != 7 || Professions.PAINTER == null) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || player.isCreative()) {
				continue;
			}
			// (a sculptor knows their own stolen statue in a hand the same way: Sculptors)
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(HANGER_NEAR), x -> is(x) || Sculptors.is(x))) {
				if (v.isSleeping() || !v.isAlive()) {
					continue;
				}
				for (ItemStack held : List.of(player.getMainHandItem(), player.getOffhandItem())) {
					Artworks.Work w = Artworks.work(held);
					if (w != null && w.stolen() && w.painter().equals(v.getUUID()) && v.distanceTo(player) <= KNOWS_RANGE && v.hasLineOfSight(player)) {
						cryThief(level, v, player, w, Artworks.title(held));
					}
				}
				for (HangingEntity p : level.getEntitiesOfClass(HangingEntity.class, v.getBoundingBox().inflate(KNOWS_RANGE), Artworks::isPicture)) {
					Artworks.Hang h = p.getAttached(Artworks.HANG);
					Artworks.Work w = h == null ? null : h.work().orElse(null);
					if (w != null && w.stolen() && w.painter().equals(v.getUUID()) && h.hungBy().filter(player.getUUID()::equals).isPresent()
						&& v.hasLineOfSight(p)) {
						cryThief(level, v, player, w, Artworks.title(p));
					}
				}
			}
		}
	}

	private static void cryThief(ServerLevel level, Villager painter, ServerPlayer player, Artworks.Work w, Component title) {
		String key = player.getUUID() + "|" + w.day() + "|" + w.grade() + "|" + w.realm();
		if (!CRIED.computeIfAbsent(painter.getUUID(), u -> new java.util.HashSet<>()).add(key)) {
			return;
		}
		String who = Sculptors.is(painter) ? "sculptor" : "painter";
		Speech.say(level, painter, Component.translatable("message.jaymoskingdoms." + who + ".knows." + level.getRandom().nextInt(3), title), Speech.RED, 16.0);
		Faction f = Theft.lawAt(level, painter.blockPosition());
		if (f == null) {
			return;
		}
		List<LivingEntity> seen = new ArrayList<>(Theft.crimeWitnesses(level, f, player));
		if (!seen.contains(painter)) {
			seen.add(painter);
		}
		Theft.Weight weight = switch (w.gradeOf()) {
			case SKETCH -> Theft.Weight.LIGHT;
			case FINE -> Theft.Weight.MEDIUM;
			case MASTER -> Theft.Weight.HEAVY;
		};
		Theft.commit(player, level, f, Theft.Crime.PAINTING, weight, true, seen);
	}

	// ---- the studio ----------------------------------------------------------------------------------------------------

	/**
	 * A painter's studio (9 x 11): walls a block taller than a house's, kept bare for hanging work, big windows only at the
	 * front for the north light, an easel by the windows with a stool, a table of pigments, a chest of canvases, and
	 * lanterns kept low, off the walls. Regional roof and walls follow {@link JobHalls.Region#of}.
	 */
	static Blueprint design(Buildings.Kit k) {
		JobHalls.Region region = JobHalls.Region.of(k);
		int w = 9, d = 11;
		Buildings.Sketch s = new Buildings.Sketch(STUDIO, w, d, 12);
		Palette p = k.p;
		boolean stoneWalls = region == JobHalls.Region.COLD || region == JobHalls.Region.DRY;
		for (int x = 0; x < w; x++) {
			for (int z = 1; z < d; z++) {
				boolean edge = x == 0 || x == w - 1 || z == 1 || z == d - 1;
				boolean corner = (x == 0 || x == w - 1) && (z == 1 || z == d - 1);
				s.set(x, 0, z, edge ? p.wall() : p.floor());
				if (!edge) {
					continue;
				}
				for (int y = 1; y <= 4; y++) {
					BlockState wall = corner ? p.log() : region == JobHalls.Region.BLOSSOM ? k.infill : stoneWalls ? Buildings.Sketch.weathered(p, x, y, z, k.salt) : p.planks();
					s.set(x, y, z, wall);
				}
			}
		}
		// a step at the door
		for (int x = 3; x <= 5; x++) {
			s.set(x, 0, 0, k.road);
		}
		s.door(4, 1, 1, Direction.NORTH, k.door);
		// the north light: the front wall is mostly window; the other three walls stay whole for the work
		for (int x : new int[] {1, 2, 3, 5, 6, 7}) {
			s.set(x, 2, 1, k.pane);
			s.set(x, 3, 1, k.pane);
		}
		s.set(4, 3, 1, k.pane);
		if (region == JobHalls.Region.DRY) {
			s.flat(0, w - 1, 1, d - 1, 5, p.wall(), p.slab());
		} else if (region == JobHalls.Region.WET) {
			s.hip(0, w - 1, 1, d - 1, 5, k.roofStairs, k.roofSlab);
		} else {
			s.gable(0, w - 1, 1, d - 1, 5, k.roofStairs, k.roofSlab, region == JobHalls.Region.BLOSSOM ? k.infill : stoneWalls ? p.wall() : p.planks());
		}
		// the easel near the windows, its canvas to the room, with a stool behind it
		s.set(2, 1, 3, Easel.facing(Direction.SOUTH));
		s.set(2, 1, 2, Buildings.Sketch.stair(k.woodStairs, Direction.NORTH));
		// pigments and brushes on a table, canvases in a chest, a runner on the floor, lanterns on the table, the chest and in a corner
		s.set(6, 1, 3, Buildings.Sketch.top(p.woodSlab()));
		s.set(7, 1, 3, Blocks.CRAFTING_TABLE.defaultBlockState());
		s.set(7, 1, 5, Buildings.Sketch.facing(Blocks.CHEST, Direction.WEST));
		s.set(4, 1, 5, k.carpet);
		s.set(4, 1, 6, k.carpet);
		s.set(6, 2, 3, Blocks.LANTERN.defaultBlockState());
		s.set(7, 2, 5, Blocks.LANTERN.defaultBlockState());
		s.set(1, 1, 9, Blocks.LANTERN.defaultBlockState());
		return s.done();
	}
}
