package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.RoadWord;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.graveyard.blocks.AltarBlock;
import com.jaymoskingdoms.graveyard.entities.HordeGraveyardEntity;
import com.jaymoskingdoms.graveyard.entities.LichEntity;
import com.jaymoskingdoms.graveyard.init.TGBlocks;
import com.jaymoskingdoms.graveyard.init.TGEntities;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Unlit's head and their rite (Andy's picks h1-h3, 2026-12-18).
 * <ul>
 * <li><b>The reading list</b> (h1): every Deacon carries one and drops it when they fall. Used, it becomes a map marked with
 * the place the rite is being readied: their altar if they hold one, else the crypt that has the most of the dead brought
 * in to it.</li>
 * <li><b>The rite</b> (h2): the dead their processions bring home and the bodies sold them are counted to each crypt
 * ({@link UnlitCrypts#brought}). A crypt holding {@link #FRAGMENT_BODIES} has read a piece of the staff out of them. Once
 * a player is in the Dread, their altar is manned and stands, three crypts have their pieces and {@link #RITE_BODIES}
 * dead are counted in all, on a night the rite ends: their master (The Graveyard's lich) rises at the altar. Every player
 * in the land hears the bell toll, those near are struck blind with dread, the dead brought in are spent, and the word
 * goes round. Clear their crypts, or their altar, and it never comes.</li>
 * <li><b>Its dead walk out</b>: the lich itself is a caster that keeps to its altar (The Graveyard's own boss), so while it
 * lives its dead do the walking: each night a horde of its corrupted come out on the nearest town ({@link #march}),
 * seen arriving from the altar's side if a player is near the town. Kill it and the word goes round of that too.</li>
 * <li><b>The censer</b> (h3): a Deacon carries a censer (a Lantern Warden's lantern, the wick cut, grave-incense smoking in
 * it) and drops it, with the list, when they fall; the one who keeps the crypt drops its cell key ({@link Unlit}).</li>
 * </ul>
 */
public final class UnlitRite {
	// ---- tuning ----
	/** The dead a crypt must hold to have read a piece of the staff; the pieces the rite needs; the dead it needs in all. */
	static final int FRAGMENT_BODIES = 3, FRAGMENTS = 3, RITE_BODIES = 9;
	/** How often (ticks) the rite is looked at. */
	static final int LOOK_EVERY = 600;
	/** The night (time of day) the rite may end in, and the dead march out in. */
	static final int NIGHT_FROM = 13500, NIGHT_TO = 21500, MARCH_FROM = 14000, MARCH_TO = 16000;
	/** How far round a held altar's rite room (blocks) its altar block is looked for. */
	static final int ALTAR_SEARCH = 20, ALTAR_SEARCH_UP = 8;
	/** Those this near the altar as it rises are blinded with dread (blocks), for so long (ticks). */
	static final double DREAD_NEAR = 64.0;
	static final int DREAD_TICKS = 300;
	/** The town the dead march on is within this of the altar; they come in sight this far out from it; how many come. */
	static final double MARCH_REACH = 800.0, MARCH_OUT = 48.0;
	static final int MARCH_SIZE = 6;
	/** The custom data key of a reading list (the crypt it was carried from). */
	static final String LIST_KEY = "jaymoskingdoms_unlit_list";

	/** The risen master: its id, its altar, and the day its dead last marched. */
	record Risen(String lich, BlockPos altar, long marched) {
		static final Codec<Risen> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("lich").forGetter(Risen::lich),
				BlockPos.CODEC.fieldOf("altar").forGetter(Risen::altar),
				Codec.LONG.fieldOf("marched").forGetter(Risen::marched))
			.apply(i, Risen::new));
	}

	/** On the Overworld: the master, risen. Saved. */
	static final AttachmentType<Risen> RISEN = AttachmentRegistry.create(JaymosKingdoms.id("unlit_risen"), b -> b.persistent(Risen.CODEC));

	private UnlitRite() {
	}

	public static void register() {
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (!isList(stack)) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server && player instanceof ServerPlayer reader) {
				read(server, reader, hand, stack);
			}
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % LOOK_EVERY == 0) {
				look(Factions.level(server));
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof LichEntity && entity.level() instanceof ServerLevel level) {
				ServerLevel world = Factions.level(level.getServer());
				Risen r = world.getAttached(RISEN);
				if (r != null && r.lich().equals(entity.getUUID().toString())) {
					world.removeAttached(RISEN);
					RoadWord.word(level, "unlit_master_fallen", "", "", "", "", entity.blockPosition(), 0);
				}
			}
		});
	}

	// ---- the reading list (h1) ------------------------------------------------------------------------------------------

	/** A Deacon's reading list, carried from the crypt {@code holds}. */
	static ItemStack list(long holds) {
		ItemStack list = new ItemStack(Items.PAPER);
		CompoundTag tag = new CompoundTag();
		tag.putLong(LIST_KEY, holds);
		list.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		list.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.unlit_reading_list").withStyle(style -> style.withItalic(false)));
		list.set(DataComponents.LORE, new ItemLore(List.of(
			Component.translatable("item.jaymoskingdoms.unlit_reading_list.lore.0").withStyle(style -> style.withItalic(true).withColor(ChatFormatting.GRAY)),
			Component.translatable("item.jaymoskingdoms.unlit_reading_list.lore.1").withStyle(style -> style.withItalic(false).withColor(ChatFormatting.DARK_GRAY)))));
		return list;
	}

	static boolean isList(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return stack.is(Items.PAPER) && data != null && data.copyTag().contains(LIST_KEY);
	}

	/** {@code player} reads the list: it's worked into a map marked with where the rite is readied. */
	private static void read(ServerLevel level, ServerPlayer player, InteractionHand hand, ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		long from = data == null ? 0L : data.copyTag().getLongOr(LIST_KEY, 0L);
		BlockPos at = ritePlace(level, from);
		if (at == null || level != Factions.level(level.getServer())) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.unlit.list_struck"));
			return;
		}
		ItemStack map = MapItem.create(level, at.getX(), at.getZ(), (byte)2, true, true);
		MapItem.renderBiomePreviewMap(level, map);
		MapItemSavedData.addTargetDecoration(map, at, "+", MapDecorationTypes.RED_X);
		map.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.unlit_marked_map").withStyle(style -> style.withItalic(false)));
		map.set(DataComponents.LORE, new ItemLore(List.of(
			Component.translatable("item.jaymoskingdoms.unlit_marked_map.lore").withStyle(style -> style.withItalic(true).withColor(ChatFormatting.GRAY)))));
		stack.shrink(1);
		if (stack.isEmpty()) {
			player.setItemInHand(hand, map);
		} else if (!player.getInventory().add(map)) {
			player.spawnAtLocation(level, map);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/**
	 * Where the rite is readied: their altar, if they hold one, else the crypt the most dead are brought in to (the one the list
	 * came from on a tie); null if they hold nothing.
	 */
	static @Nullable BlockPos ritePlace(ServerLevel level, long from) {
		UnlitCrypts.Held best = null;
		for (UnlitCrypts.Held h : UnlitCrypts.held(level)) {
			if (!h.standing() || h.times() == 0) {
				continue;
			}
			if (h.altar()) {
				return h.rite();
			}
			if (best == null || h.bodies() > best.bodies() || h.bodies() == best.bodies() && h.key() == from) {
				best = h;
			}
		}
		return best == null ? null : best.rite();
	}

	// ---- the censer (h3) ---------------------------------------------------------------------------------------------------

	/** A Deacon's censer: a Lantern Warden's lantern, the wick cut, grave-incense smoking in it. */
	static ItemStack censer() {
		ItemStack censer = new ItemStack(Items.SOUL_LANTERN);
		censer.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.unlit_censer").withStyle(style -> style.withItalic(false)));
		censer.set(DataComponents.LORE, new ItemLore(List.of(
			Component.translatable("item.jaymoskingdoms.unlit_censer.lore").withStyle(style -> style.withItalic(true).withColor(ChatFormatting.GRAY)))));
		return censer;
	}

	// ---- the rite (h2) -----------------------------------------------------------------------------------------------------

	/** The pieces of the staff read out of their dead (crypts holding {@link #FRAGMENT_BODIES}), and the dead counted in all. */
	static int[] progress(ServerLevel level) {
		int pieces = 0, dead = 0;
		for (UnlitCrypts.Held h : UnlitCrypts.standing(level)) {
			dead += h.bodies();
			if (h.bodies() >= FRAGMENT_BODIES) {
				pieces++;
			}
		}
		return new int[] { Math.min(FRAGMENTS, pieces), dead };
	}

	private static long timeOfDay(ServerLevel level) {
		return Math.floorMod(level.getOverworldClockTime(), 24000L);
	}

	private static void look(ServerLevel level) {
		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			return;
		}
		Risen risen = level.getAttached(RISEN);
		if (risen != null) {
			march(level, risen);
			return;
		}
		long time = timeOfDay(level);
		if (time < NIGHT_FROM || time > NIGHT_TO || !dread(level)) {
			return;
		}
		int[] p = progress(level);
		if (p[0] < FRAGMENTS || p[1] < RITE_BODIES) {
			return;
		}
		for (UnlitCrypts.Held h : UnlitCrypts.held(level)) {
			if (h.altar() && h.standing() && h.times() > 0 && Loaded.made(level, h.rite())) {
				BlockPos altar = altarBlock(level, h.rite());
				if (altar != null && rise(level, altar)) {
					return;
				}
			}
		}
	}

	/** Some player is in the Dread or past it. */
	private static boolean dread(ServerLevel level) {
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			if (WorldTiers.of(p).ordinal() >= Unlit.Rank.HIEROPHANT.tier) {
				return true;
			}
		}
		return false;
	}

	/** The Graveyard's altar block near {@code rite}, or null. */
	private static @Nullable BlockPos altarBlock(ServerLevel level, BlockPos rite) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(rite.offset(-ALTAR_SEARCH, -ALTAR_SEARCH_UP, -ALTAR_SEARCH), rite.offset(ALTAR_SEARCH, ALTAR_SEARCH_UP, ALTAR_SEARCH))) {
			if (level.getBlockState(p).is(TGBlocks.ALTAR.get())) {
				double d = p.distSqr(rite);
				if (d < bestD) {
					best = p.immutable();
					bestD = d;
				}
			}
		}
		return best;
	}

	/** The rite ends: the master rises at {@code altar}. False if it couldn't be made. */
	private static boolean rise(ServerLevel level, BlockPos altar) {
		LichEntity lich = TGEntities.LICH.get().create(level, EntitySpawnReason.TRIGGERED);
		if (lich == null) {
			return false;
		}
		BlockState state = level.getBlockState(altar);
		if (state.hasProperty(AltarBlock.BLOODY)) {
			level.setBlockAndUpdate(altar, state.setValue(AltarBlock.BLOODY, true));
		}
		Direction facing = Direction.NORTH;
		BlockPos above = altar.above();
		lich.setYRot(facing.toYRot());
		lich.setYBodyRot(facing.toYRot());
		lich.setYHeadRot(facing.toYRot());
		lich.snapTo(above.getX() + 0.5, above.getY() + 0.55, above.getZ() + 0.5, 0.0F, 0.0F);
		lich.onSummoned(facing, above);
		lich.setPersistenceRequired();
		lich.setInvisible(true);
		level.addFreshEntity(lich);
		level.setAttached(RISEN, new Risen(lich.getUUID().toString(), altar, level.getOverworldClockTime() / 24000L));
		UnlitCrypts.spend(level);
		// (the land hears it: a bell tolling far off for everyone, dread for those near)
		for (ServerPlayer p : level.players()) {
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BELL_RESONATE, SoundSource.AMBIENT, 1.2F, 0.5F);
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT, 1.0F, 0.6F);
			if (p.distanceToSqr(Vec3.atCenterOf(altar)) <= DREAD_NEAR * DREAD_NEAR && !p.isCreative()) {
				p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, DREAD_TICKS));
			}
		}
		RoadWord.word(level, "unlit_master", "", "", "", "", altar, 0);
		JaymosKingdoms.LOGGER.info("The Unlit's rite is done: their master rises at {}", altar.toShortString());
		return true;
	}

	/**
	 * While the master lives, once a night its dead march on the nearest town: a horde of its corrupted, come in sight
	 * {@link #MARCH_OUT} from the town on the altar's side if a player is near there, else up over the altar if that's in
	 * sight.
	 */
	private static void march(ServerLevel level, Risen r) {
		long time = timeOfDay(level);
		long day = level.getOverworldClockTime() / 24000L;
		if (time < MARCH_FROM || time > MARCH_TO || r.marched() >= day) {
			return;
		}
		Faction town = Captives.nearestSettlement(level.getServer(), r.altar());
		if (town == null || town.seat().distSqr(r.altar()) > MARCH_REACH * MARCH_REACH) {
			return;
		}
		Vec3 seat = Vec3.atCenterOf(town.seat());
		Vec3 toward = Vec3.atCenterOf(r.altar()).subtract(seat).multiply(1.0, 0.0, 1.0);
		if (toward.lengthSqr() < 1.0) {
			return;
		}
		Vec3 out = seat.add(toward.normalize().scale(MARCH_OUT));
		BlockPos from = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(out));
		if (!Loaded.made(level, from) || level.getNearestPlayer(from.getX(), from.getY(), from.getZ(), 128.0, false) == null) {
			from = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, r.altar());
			if (!Loaded.made(level, from) || level.getNearestPlayer(from.getX(), from.getY(), from.getZ(), 128.0, false) == null) {
				return;
			}
		}
		level.setAttached(RISEN, new Risen(r.lich(), r.altar(), day));
		RandomSource random = level.getRandom();
		for (int i = 0; i < MARCH_SIZE; i++) {
			EntityType<? extends HordeGraveyardEntity> type = switch (i == 0 ? 0 : random.nextInt(4)) {
				case 0, 1 -> TGEntities.CORRUPTED_VINDICATOR.get();
				case 2 -> TGEntities.CORRUPTED_PILLAGER.get();
				default -> TGEntities.GHOUL.get();
			};
			HordeGraveyardEntity m = type.create(level, EntitySpawnReason.PATROL);
			if (m == null) {
				continue;
			}
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				from.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2));
			m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			m.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.PATROL, null);
			if (i == 0) {
				m.setPatrolLeader(true);
				m.setHordeCaptain(true);
			}
			m.setPatrolTarget(town.seat());
			level.addFreshEntityWithPassengers(m);
		}
		level.playSound(null, from, SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 1.5F, 0.5F);
		JaymosKingdoms.LOGGER.debug("The Unlit's master sends its dead on {}", town.name());
	}
}
