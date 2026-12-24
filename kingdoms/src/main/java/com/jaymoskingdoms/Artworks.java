package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gamerules.GameRules;
import org.jspecify.annotations.Nullable;

/**
 * Works of art (Andy, 2026-12-10: "a painter that comes out with random paintings that sell for tons, you can also steal
 * them and turn a serious profit after a fence"). The pictures are 44 of Too Many Paintings' (axperty, MIT; their art
 * under our own ids and titles, {@code licenses/too-many-paintings-MIT.txt}): {@code jaymoskingdoms:art_*}. They are left
 * out of the placeable tag, so hanging a plain painting never gives one away: they come only from a painter
 * ({@link Painters}) or off someone's wall ({@link HungWorks}).
 *
 * <p>Every work is one of a kind ({@link Work}): who painted it, its grade, the day it was finished and the realm it was
 * painted in. The work rides on the painting item ({@link #WORK}) and on the hung painting ({@link #HANG}, with whose wall
 * it hangs on, whether it is for sale and which player hung it), so it survives being taken down and hung again.
 *
 * <p>A sculptor's statue ({@link Statues}, {@link Sculptors}) is a work too: the same {@link Work} rides on the statue item
 * and on the statue block standing in a yard or a court, with the sculptor in the painter's place, and is sold, offered,
 * stolen and fenced the same ways.
 *
 * <p>Prices (Andy's answers): a masterwork 150 coins at the studio, a fine work a third of that, a sketch a tenth; a painter
 * who has sold more fetches more, and a dead one's works jump ({@link #fame}). Nobles pay half again over the studio
 * price ({@link #noblePrice}); a fence pays 60% of what a noble would ({@link #fencePrice}).
 */
public final class Artworks {
	/** A work's grade, and its studio price in coins before fame. */
	public enum Grade {
		SKETCH(15), FINE(50), MASTER(150);

		final int coins;

		Grade(int coins) {
			this.coins = coins;
		}

		static Grade of(int i) {
			return values()[Math.max(0, Math.min(values().length - 1, i))];
		}

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** Grades by chance (Andy's answer): 60% sketch, 30% fine, 10% masterwork. */
	static final float SKETCH_CHANCE = 0.6F, FINE_CHANCE = 0.3F;
	/** Nobles pay this much over the studio price; a fence this share of a noble's price; a fence cleans one for this share. */
	static final float NOBLE_FACTOR = 1.5F, FENCE_SHARE = 0.6F, CLEAN_SHARE = 0.3F;
	/** Fame: each work a painter has sold adds this share to their prices, up to this much; a dead painter's are worth this much more. */
	static final float FAME_PER_SALE = 0.02F, FAME_MOST = 1.0F, DEAD_FACTOR = 1.5F;

	/** The old masters (and the four Andy kept though nobody could say who painted them first). */
	static final List<String> MASTERS = List.of("afternoon", "american", "ancient_days", "balcony", "cafe", "creation", "desperate", "french",
		"garden", "lady", "lisa", "meninas", "milkmaid", "narcissus", "school", "scream", "self_portrait", "starry_night", "swing", "wave",
		"wheat_field", "squares", "benda", "morning", "rain", "rider");
	/** Mob portraits: quick pieces between real works, always sketches (Andy's pick, round two's suggestion). */
	static final List<String> MOBS = List.of("allay", "bee", "cow", "drowned", "enderman", "ghast", "pig", "sheep", "skeleton", "slime",
		"snow_golem", "spider", "stray", "villager", "wither_skeleton", "zombie", "zombie_pigman", "steve");
	/** A painter turns out a mob portrait this often instead of a real work. */
	static final float MOB_CHANCE = 0.3F;
	static final String PREFIX = "art_";

	/**
	 * One work: who painted it (and their name), its grade, the day it was finished, the realm it was painted in, and
	 * whether it has ever been stolen (cleaning takes the mark off, never this: its painter still knows, {@link Painters}).
	 */
	public record Work(UUID painter, String painterName, int grade, long day, int realm, boolean stolen) {
		public static final Codec<Work> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("painter").forGetter(Work::painter),
			Codec.STRING.fieldOf("name").forGetter(Work::painterName),
			Codec.INT.fieldOf("grade").forGetter(Work::grade),
			Codec.LONG.fieldOf("day").forGetter(Work::day),
			Codec.INT.optionalFieldOf("realm", -1).forGetter(Work::realm),
			Codec.BOOL.optionalFieldOf("stolen", false).forGetter(Work::stolen)
		).apply(i, Work::new));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Work> STREAM_CODEC = StreamCodec.composite(
			UUIDUtil.STREAM_CODEC, Work::painter, ByteBufCodecs.STRING_UTF8, Work::painterName, ByteBufCodecs.VAR_INT, Work::grade,
			ByteBufCodecs.VAR_LONG, Work::day, ByteBufCodecs.VAR_INT, Work::realm, ByteBufCodecs.BOOL, Work::stolen, Work::new);

		public Grade gradeOf() {
			return Grade.of(grade);
		}

		Work asStolen() {
			return new Work(painter, painterName, grade, day, realm, true);
		}
	}

	/**
	 * A hung painting: the work it is (none for a plain painting), the realm whose wall it hangs on (-1: nobody's, or a
	 * player's), whether it is on a studio wall for sale, the player who hung it (theirs to take down), and the stolen mark
	 * the item carried when they hung it (hanging a stolen work up at home doesn't wash the mark off).
	 */
	record Hang(Optional<Work> work, int realm, boolean forSale, Optional<UUID> hungBy, Optional<StolenGoods.Mark> stolen) {
		static final Codec<Hang> CODEC = RecordCodecBuilder.create(i -> i.group(
			Work.CODEC.optionalFieldOf("work").forGetter(Hang::work),
			Codec.INT.optionalFieldOf("realm", -1).forGetter(Hang::realm),
			Codec.BOOL.optionalFieldOf("for_sale", false).forGetter(Hang::forSale),
			UUIDUtil.CODEC.optionalFieldOf("hung_by").forGetter(Hang::hungBy),
			StolenGoods.Mark.CODEC.optionalFieldOf("stolen").forGetter(Hang::stolen)
		).apply(i, Hang::new));
	}

	/**
	 * (Andy's Immersive Paintings picks i1, i2, i5) A canvas off our easel while Immersive Paintings is loaded
	 * ({@link ImmersiveArt}): the size it was stretched to and, once its painter has put a picture of their own on it, that
	 * picture (set for good from then on), its name, and the frame, material and depth it was last hung with. A blank
	 * {@code motive}: not painted yet.
	 */
	public record Canvas(int width, int height, String motive, String name, String frame, String material, int depth) {
		public static final Codec<Canvas> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("width").forGetter(Canvas::width),
			Codec.INT.fieldOf("height").forGetter(Canvas::height),
			Codec.STRING.optionalFieldOf("motive", "").forGetter(Canvas::motive),
			Codec.STRING.optionalFieldOf("name", "").forGetter(Canvas::name),
			Codec.STRING.optionalFieldOf("frame", "").forGetter(Canvas::frame),
			Codec.STRING.optionalFieldOf("material", "").forGetter(Canvas::material),
			Codec.INT.optionalFieldOf("depth", 0).forGetter(Canvas::depth)
		).apply(i, Canvas::new));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Canvas> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Canvas::width, ByteBufCodecs.VAR_INT, Canvas::height, ByteBufCodecs.STRING_UTF8, Canvas::motive,
			ByteBufCodecs.STRING_UTF8, Canvas::name, ByteBufCodecs.STRING_UTF8, Canvas::frame, ByteBufCodecs.STRING_UTF8, Canvas::material,
			ByteBufCodecs.VAR_INT, Canvas::depth, Canvas::new);

		static Canvas blank(int width, int height) {
			return new Canvas(width, height, "", "", "", "", 0);
		}

		public boolean painted() {
			return !motive.isEmpty();
		}
	}

	/** A painter's fame: works sold, and whether they have died. */
	record Fame(int sales, boolean dead) {
		static final Codec<Fame> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("sales", 0).forGetter(Fame::sales),
			Codec.BOOL.optionalFieldOf("dead", false).forGetter(Fame::dead)
		).apply(i, Fame::new));
	}

	public static DataComponentType<Work> WORK;
	/** A canvas off our easel, on the item ({@link Canvas}). */
	public static DataComponentType<Canvas> CANVAS;
	/** The same, on a hung Immersive Paintings picture. */
	static final AttachmentType<Canvas> HUNG_CANVAS = AttachmentRegistry.create(JaymosKingdoms.id("hung_canvas"), b -> b.persistent(Canvas.CODEC));
	static final AttachmentType<Hang> HANG = AttachmentRegistry.create(JaymosKingdoms.id("hung_work"), b -> b.persistent(Hang.CODEC));
	/** Painter UUID → fame. On the overworld. */
	static final AttachmentType<Map<String, Fame>> FAME = AttachmentRegistry.create(JaymosKingdoms.id("painter_fame"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Fame.CODEC)));

	private Artworks() {
	}

	static void register() {
		WORK = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("work"),
			DataComponentType.<Work>builder().persistent(Work.CODEC).networkSynchronized(Work.STREAM_CODEC).build());
		CANVAS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("canvas"),
			DataComponentType.<Canvas>builder().persistent(Canvas.CODEC).networkSynchronized(Canvas.STREAM_CODEC).build());
		if (ImmersiveArt.LOADED) {
			ImmersiveArt.register();
		}
	}

	/** A picture on a wall that the art trade, theft and the swap know: a vanilla painting, or an Immersive Paintings one. */
	static boolean isPicture(@Nullable Entity entity) {
		return entity instanceof Painting || ImmersiveArt.LOADED && ImmersiveArt.isPicture(entity);
	}

	/** How many blocks {@code picture} covers (a lift and a swap go by it). */
	static int blocks(HangingEntity picture) {
		if (picture instanceof Painting p) {
			return Math.max(1, p.getVariant().value().width()) * Math.max(1, p.getVariant().value().height());
		}
		return ImmersiveArt.LOADED ? ImmersiveArt.blocks(picture) : 1;
	}

	/** The item {@code picture} comes down as: the work it is, its picture, its name, and (for an Immersive one) frame and depth. */
	static ItemStack takenDown(HangingEntity picture) {
		ItemStack stack;
		if (picture instanceof Painting p) {
			Work work = work(picture);
			stack = work != null ? stack(p.getVariant(), work) : new ItemStack(Items.PAINTING);
		} else {
			stack = ImmersiveArt.LOADED ? ImmersiveArt.takenDown(picture) : ItemStack.EMPTY;
		}
		if (picture.getCustomName() != null && !stack.isEmpty()) {
			stack.set(DataComponents.CUSTOM_NAME, picture.getCustomName());
		}
		return stack;
	}

	// ---- the pictures -----------------------------------------------------------------------------------------------

	/** {@code variant} is one of ours (a work, not a plain painting). */
	static boolean isArt(@Nullable Holder<PaintingVariant> variant) {
		return variant != null && variant.unwrapKey().map(k -> k.identifier().getNamespace().equals(JaymosKingdoms.MOD_ID)
			&& k.identifier().getPath().startsWith(PREFIX)).orElse(false);
	}

	static boolean isMob(Holder<PaintingVariant> variant) {
		return variant.unwrapKey().map(k -> MOBS.contains(k.identifier().getPath().substring(PREFIX.length()))).orElse(false);
	}

	/** One of the pictures by name, if the data pack has it. */
	static @Nullable Holder<PaintingVariant> variant(ServerLevel level, String name) {
		return level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT)
			.get(ResourceKey.create(Registries.PAINTING_VARIANT, JaymosKingdoms.id(PREFIX + name))).orElse(null);
	}

	/** A picture a painter might paint next: now and then a mob portrait, else an old master; none bigger than {@code w} by {@code h}. */
	static @Nullable Holder<PaintingVariant> pick(ServerLevel level, RandomSource random, int w, int h) {
		List<String> from = random.nextFloat() < MOB_CHANCE ? MOBS : MASTERS;
		List<Holder<PaintingVariant>> fits = new ArrayList<>();
		for (String name : from) {
			Holder<PaintingVariant> v = variant(level, name);
			if (v != null && v.value().width() <= w && v.value().height() <= h) {
				fits.add(v);
			}
		}
		return fits.isEmpty() ? null : fits.get(random.nextInt(fits.size()));
	}

	/** The grade a new work of {@code variant} comes out: a mob portrait is a sketch, the rest by chance. */
	static Grade roll(RandomSource random, Holder<PaintingVariant> variant) {
		if (isMob(variant)) {
			return Grade.SKETCH;
		}
		float r = random.nextFloat();
		return r < SKETCH_CHANCE ? Grade.SKETCH : r < SKETCH_CHANCE + FINE_CHANCE ? Grade.FINE : Grade.MASTER;
	}

	/** The painting item for a work: the picture, and the work on it (none for a plain painting). */
	static ItemStack stack(Holder<PaintingVariant> variant, @Nullable Work work) {
		ItemStack stack = new ItemStack(Items.PAINTING);
		stack.set(DataComponents.PAINTING_VARIANT, variant);
		if (work != null) {
			stack.set(WORK, work);
		}
		return stack;
	}

	/**
	 * The work a painting, a statue ({@link Statues}) or a canvas off our easel ({@link ImmersiveArt}) carries, or null for
	 * a plain one or anything else.
	 */
	static @Nullable Work work(ItemStack stack) {
		return WORK == null || !stack.is(Items.PAINTING) && !Statues.isStatue(stack) && !ImmersiveArt.isItem(stack) ? null : stack.get(WORK);
	}

	static @Nullable Work work(HangingEntity painting) {
		Hang h = painting.getAttached(HANG);
		return h == null ? null : h.work().orElse(null);
	}

	static boolean masterwork(ItemStack stack) {
		Work w = work(stack);
		return w != null && w.gradeOf() == Grade.MASTER;
	}

	// ---- hanging ------------------------------------------------------------------------------------------------------

	/**
	 * Hangs a work somewhere indoors in the box {@code min}..{@code max}: a free bit of wall out of the sky, a picture from
	 * {@code pick} that fits there, the work {@code work} makes of it. Null if no spot was found in {@code tries}.
	 */
	static @Nullable Painting hangIn(ServerLevel level, BlockPos min, BlockPos max, int tries, Supplier<@Nullable Holder<PaintingVariant>> pick,
		Function<Holder<PaintingVariant>, Work> work, int realm, boolean forSale) {
		RandomSource random = level.getRandom();
		int sx = max.getX() - min.getX() + 1, sy = max.getY() - min.getY() + 1, sz = max.getZ() - min.getZ() + 1;
		for (int t = 0; t < tries; t++) {
			BlockPos pos = new BlockPos(min.getX() + random.nextInt(sx), min.getY() + random.nextInt(sy), min.getZ() + random.nextInt(sz));
			if (!Loaded.made(level, pos) || !Loaded.made(level, pos.offset(-3, 0, -3), pos.offset(3, 0, 3)) || !level.getBlockState(pos).isAir() || level.canSeeSky(pos)) {
				continue;
			}
			int turn = random.nextInt(4);
			for (int i = 0; i < 4; i++) {
				Direction facing = Direction.from2DDataValue((turn + i) % 4);
				if (!level.getBlockState(pos.relative(facing.getOpposite())).isSolidRender()) {
					continue;
				}
				Holder<PaintingVariant> variant = pick.get();
				if (variant == null) {
					return null;
				}
				Painting painting = new Painting(level, pos, facing, variant);
				if (!painting.survives()) {
					continue;
				}
				painting.setAttached(HANG, new Hang(Optional.of(work.apply(variant)), realm, forSale, Optional.empty(), Optional.empty()));
				level.addFreshEntity(painting);
				return painting;
			}
		}
		return null;
	}

	/** A player hung {@code painting} from {@code stack}: it is theirs, and keeps the work the item carried. */
	public static void placed(Entity entity, ItemStack stack, net.minecraft.world.entity.player.@Nullable Player player) {
		if (!(entity instanceof HangingEntity painting) || !isPicture(entity) || entity.level().isClientSide()) {
			return;
		}
		Work work = work(stack);
		if (work == null && player == null) {
			return;
		}
		painting.setAttached(HANG, new Hang(Optional.ofNullable(work), -1, false, Optional.ofNullable(player).map(Entity::getUUID),
			Optional.ofNullable(StolenGoods.STOLEN == null ? null : stack.get(StolenGoods.STOLEN))));
		if (player instanceof ServerPlayer sp) {
			// (hung in the gap one they lifted unseen just left: PaintingTheft's swap)
			PaintingTheft.hungUp(painting, sp);
		}
	}

	/**
	 * {@code painting} was broken ({@code breaker}: who or what broke it): drops the item ourselves when it is a work, or
	 * when a player tore it off a realm's wall (a theft, {@link PaintingTheft}). True if done here.
	 */
	public static boolean dropped(HangingEntity painting, ServerLevel level, @Nullable Entity breaker) {
		Hang h = painting.getAttached(HANG);
		boolean torn = breaker instanceof ServerPlayer sp && PaintingTheft.owner(level, painting, sp) != null;
		if (h == null && !torn) {
			return false;
		}
		Work work = h == null ? null : h.work().orElse(null);
		if (work == null && !torn && (h == null || h.stolen().isEmpty())) {
			return false;
		}
		ItemStack stack = takenDown(painting);
		if (h != null && h.stolen().isPresent() && StolenGoods.STOLEN != null) {
			stack.set(StolenGoods.STOLEN, h.stolen().get());
		}
		if (torn) {
			PaintingTheft.torn(level, (ServerPlayer)breaker, painting, stack);
		}
		if (!level.getGameRules().get(GameRules.ENTITY_DROPS)) {
			return true;
		}
		painting.playSound(net.minecraft.sounds.SoundEvents.PAINTING_BREAK, 1.0F, 1.0F);
		if (breaker instanceof net.minecraft.world.entity.player.Player p && p.hasInfiniteMaterials() && work == null) {
			return true;
		}
		painting.spawnAtLocation(level, stack);
		return true;
	}

	// ---- worth ----------------------------------------------------------------------------------------------------------

	static Fame fame(MinecraftServer server, UUID painter) {
		return server.overworld().getAttachedOrElse(FAME, Map.<String, Fame>of()).getOrDefault(painter.toString(), new Fame(0, false));
	}

	private static void setFame(MinecraftServer server, UUID painter, Fame fame) {
		Map<String, Fame> all = new HashMap<>(server.overworld().getAttachedOrElse(FAME, Map.<String, Fame>of()));
		all.put(painter.toString(), fame);
		server.overworld().setAttached(FAME, Map.copyOf(all));
	}

	/** A work by {@code painter} was sold from their studio. */
	static void sold(MinecraftServer server, UUID painter) {
		Fame f = fame(server, painter);
		setFame(server, painter, new Fame(f.sales() + 1, f.dead()));
	}

	/** {@code painter} died: their works are worth more from now on. */
	static void died(MinecraftServer server, UUID painter) {
		Fame f = fame(server, painter);
		if (!f.dead()) {
			setFame(server, painter, new Fame(f.sales(), true));
		}
	}

	/** What {@code work} costs at its painter's studio (milli). */
	static long studioPrice(MinecraftServer server, Work work) {
		Fame f = fame(server, work.painter());
		float factor = (1.0F + Math.min(FAME_MOST, f.sales() * FAME_PER_SALE)) * (f.dead() ? DEAD_FACTOR : 1.0F);
		return (long)(Money.worth(work.gradeOf().coins) * factor);
	}

	/** What a noble pays for {@code work} (milli). */
	static long noblePrice(MinecraftServer server, Work work) {
		return (long)(studioPrice(server, work) * NOBLE_FACTOR);
	}

	/** What a fence pays for {@code work}, stolen (milli). */
	static long fencePrice(MinecraftServer server, Work work) {
		return (long)(noblePrice(server, work) * FENCE_SHARE);
	}

	/** What a fence asks to clean the mark off {@code work} (milli). */
	static long cleanCut(MinecraftServer server, Work work) {
		return (long)(noblePrice(server, work) * CLEAN_SHARE);
	}

	/** A work's grade, by name ("a sketch", "a fine work", "a masterwork"). */
	public static Component gradeName(Work work) {
		return Component.translatable("art.jaymoskingdoms.grade." + work.gradeOf().key());
	}

	static Component gradeName(Grade grade) {
		return Component.translatable("art.jaymoskingdoms.grade." + grade.key());
	}

	/** Who painted it (or "an unknown hand", for an old work nobody can put a name to). */
	public static Component painterName(Work work) {
		return work.painterName().isBlank() ? Component.translatable("art.jaymoskingdoms.unknown_hand") : Component.literal(work.painterName());
	}

	/** The title of a painting item's picture, for speech. */
	static Component title(ItemStack stack) {
		Canvas c = CANVAS == null ? null : stack.get(CANVAS);
		if (c != null && !c.name().isBlank()) {
			return Component.literal(c.name());
		}
		Holder<PaintingVariant> v = stack.get(DataComponents.PAINTING_VARIANT);
		return v == null ? stack.getHoverName() : v.value().title().orElse(stack.getHoverName());
	}

	static Component title(HangingEntity picture) {
		if (picture instanceof Painting painting) {
			return painting.getVariant().value().title().orElse(Component.translatable("entity.minecraft.painting"));
		}
		Canvas c = picture.getAttached(HUNG_CANVAS);
		return c != null && !c.name().isBlank() ? Component.literal(c.name()) : Component.translatable("entity.minecraft.painting");
	}
}
