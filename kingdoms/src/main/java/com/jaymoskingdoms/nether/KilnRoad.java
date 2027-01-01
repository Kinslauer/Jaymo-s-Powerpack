package com.jaymoskingdoms.nether;

import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Stacked;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Kiln Road (docs/Deepborn-and-Flame-Avatar-Cities-Plan.md, its Nether half): bridgeheads the Emberborn kept where pack
 * trains crossed the lava near the Nether's fortresses, and the Flame Avatars who still live and work in them.
 * <ul>
 * <li>While a player walks a Nether fortress, now and then a bridgehead rises out of sight near it, built at once
 * ({@link KilnRoadBuild}): one to each stretch of the Nether ({@link #SPACING}). Its people are an avatar camp
 * ({@link AvatarCamps#settleAt}): a cleric at the common oven's hearth and a tinkerer at his bench first, with burning
 * steeds in the hot stable. They take in an Emberborn, rest them at the hearth and fight Hornkin and piglins as every
 * camp does.</li>
 * <li>The span at the road's far end fell with a train still on it. Its winch has lost a pin; a spare hangs in the
 * tollhouse beside the shift tally ({@link #pin}). Use the winch holding it and the repair span comes down across the
 * lava for everyone, for good ({@link Bridgehead#mended}, saved with the Nether).</li>
 * <li>Across it, on the far landing, the tally's reverse: the same kiln crew signing for shifts after their names went
 * on the roll of the consumed. A rider on a burning steed can leave by the lava-side gate instead.</li>
 * </ul>
 * The fortress itself is left alone: its wart, blaze rods and vanilla fights stay where they were. Ops:
 * {@code /kingdom kilnroad found | info}.
 */
public final class KilnRoad {
	// ---- tuning ----
	/** How often (ticks) each player in a fortress may see a bridgehead rise, and the chance it does. */
	static final int FOUND_EVERY = 20 * 20;
	static final float FOUND_CHANCE = 0.5F;
	/** One bridgehead to this stretch of the Nether (blocks between them). */
	static final double SPACING = 384.0;
	/** It rises this far from the player (blocks, flat). */
	static final int SITE_MIN = 56, SITE_MAX = 112, SITE_TRIES = 10;
	/** The marker on the spare winch pin. */
	static final String PIN_TAG = "jaymoskingdoms_winch_pin";
	/** Burning steeds in the hot stable when it rises. */
	static final int STEEDS = 2;
	/** The classes of its first people, in the order of {@link KilnRoadBuild.Layout#posts}. */
	static final List<PlayerClass> FIRST = List.of(PlayerClass.CLERIC, PlayerClass.TINKERER, PlayerClass.WARLORD, PlayerClass.BRUTE,
		PlayerClass.SORCERER);

	/** A bridgehead: its centre (deck level), the way the road runs out, its winch, its camp's id, and whether its span is down. */
	public record Bridgehead(int id, BlockPos center, Direction road, BlockPos winch, int camp, boolean mended) {
		public static final Codec<Bridgehead> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(Bridgehead::id),
				BlockPos.CODEC.fieldOf("center").forGetter(Bridgehead::center),
				Direction.CODEC.fieldOf("road").forGetter(Bridgehead::road),
				BlockPos.CODEC.fieldOf("winch").forGetter(Bridgehead::winch),
				Codec.INT.fieldOf("camp").forGetter(Bridgehead::camp),
				Codec.BOOL.fieldOf("mended").forGetter(Bridgehead::mended))
			.apply(i, Bridgehead::new));

		Bridgehead withMended() {
			return new Bridgehead(id, center, road, winch, camp, true);
		}
	}

	/** Every bridgehead (on the Nether). */
	public static final AttachmentType<List<Bridgehead>> ROADS = AttachmentRegistry.create(JaymosKingdoms.id("kiln_roads"),
		builder -> builder.persistent(Bridgehead.CODEC.listOf()));

	private static final String[] NAMES = {"Kiln Road", "Pin Crossing", "Tally Bridge", "Hot Stable Road", "Long Span"};

	private KilnRoad() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(KilnRoad::tick);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp
			&& level instanceof ServerLevel server ? useWinch(server, sp, hit.getBlockPos()) : InteractionResult.PASS);
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("kilnroad").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("found").executes(KilnRoad::foundHere))
				.then(Commands.literal("info").executes(KilnRoad::info)))));
	}

	static List<Bridgehead> roads(ServerLevel nether) {
		List<Bridgehead> all = nether.getAttached(ROADS);
		return all == null ? List.of() : all;
	}

	private static void put(ServerLevel nether, Bridgehead road) {
		List<Bridgehead> all = new ArrayList<>(roads(nether));
		all.removeIf(r -> r.id() == road.id());
		all.add(road);
		nether.setAttached(ROADS, List.copyOf(all));
	}

	// ---- rising ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel nether = Stacked.level(server, Level.NETHER);
		if (nether == null || nether.getGameTime() % FOUND_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : Stacked.players(server, Level.NETHER)) {
			if (!player.isSpectator() && player.isAlive() && nether.getRandom().nextFloat() < FOUND_CHANCE
				&& FortressHaunts.inFortress(nether, player.blockPosition())) {
				tryFound(nether, player);
			}
		}
	}

	private static void tryFound(ServerLevel nether, ServerPlayer player) {
		for (Bridgehead r : roads(nether)) {
			if (r.center().closerThan(player.blockPosition(), SPACING)) {
				return;
			}
		}
		RandomSource random = nether.getRandom();
		for (int i = 0; i < SITE_TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int dist = SITE_MIN + random.nextInt(SITE_MAX - SITE_MIN);
			BlockPos at = player.blockPosition().offset((int)(Math.cos(angle) * dist), 0, (int)(Math.sin(angle) * dist));
			if (found(nether, at, player.getBlockY(), false, null) != null) {
				return;
			}
		}
	}

	/**
	 * A bridgehead near {@code at}, built and peopled; null if there's no fit ground. {@code anywhere}: an op's, not hidden.
	 * {@code facing}: the way the road runs out (null: chosen at random).
	 */
	static @Nullable Bridgehead found(ServerLevel nether, BlockPos at, int nearY, boolean anywhere, @Nullable Direction facing) {
		BlockPos site = NetherForts.nearSite(nether, at.getX(), at.getZ(), nearY, KilnRoadBuild.RADIUS, anywhere, false);
		if (site == null) {
			return null;
		}
		RandomSource random = nether.getRandom();
		Direction road = facing != null ? facing : Direction.from2DDataValue(random.nextInt(4));
		// the road runs on past the levelled square: all of it must be made ground, and away from the fortress' halls
		BlockPos tip = site.relative(road, KilnRoadBuild.FAR);
		BlockPos side = site.relative(road.getClockWise(), KilnRoadBuild.RADIUS);
		if (!com.jaymoskingdoms.Loaded.made(nether, tip.relative(road.getClockWise(), 8))
			|| !com.jaymoskingdoms.Loaded.made(nether, tip.relative(road.getCounterClockWise(), 8))
			|| !com.jaymoskingdoms.Loaded.made(nether, side) || FortressHaunts.inFortress(nether, site) || FortressHaunts.inFortress(nether, tip)) {
			return null;
		}
		for (Bridgehead r : roads(nether)) {
			if (r.center().closerThan(site, SPACING)) {
				return null;
			}
		}
		for (AvatarCamps.Camp c : AvatarCamps.camps(nether)) {
			if (c.center().closerThan(site, AvatarCamps.CAMP_SPACING)) {
				return null;
			}
		}
		String name = NAMES[random.nextInt(NAMES.length)];
		KilnRoadBuild.Layout layout = KilnRoadBuild.build(nether, site, road, random, pin(), tally(name), reverse(name));
		AvatarCamps.Camp camp = AvatarCamps.settleAt(nether, layout.hearth(), name, layout.posts(), FIRST);
		int id = roads(nether).stream().mapToInt(Bridgehead::id).max().orElse(0) + 1;
		Bridgehead made = new Bridgehead(id, site, road, layout.winch(), camp == null ? -1 : camp.id(), false);
		put(nether, made);
		for (int i = 0; i < STEEDS && i < layout.stalls().size(); i++) {
			PowersCompat.burningSteed(nether, Vec3.atBottomCenterOf(layout.stalls().get(i)));
		}
		JaymosKingdoms.LOGGER.info("A bridgehead of the Kiln Road, {}, rose at {}", name, site);
		return made;
	}

	// ---- the winch -------------------------------------------------------------------------------------------------------

	/** The spare winch pin, as it hangs in the tollhouse. */
	static ItemStack pin() {
		ItemStack pin = new ItemStack(Items.IRON_INGOT);
		pin.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymoskingdoms.winch_pin"));
		pin.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(
			Component.translatable("item.jaymoskingdoms.winch_pin.lore").withStyle(ChatFormatting.GRAY))));
		CompoundTag tag = new CompoundTag();
		tag.putBoolean(PIN_TAG, true);
		pin.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return pin;
	}

	/** Whether {@code stack} is a spare winch pin. */
	static boolean isPin(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(PIN_TAG, false);
	}

	private static InteractionResult useWinch(ServerLevel level, ServerPlayer player, BlockPos at) {
		if (!level.getBlockState(at).is(Blocks.GRINDSTONE) || !Stacked.at(level, at, Level.NETHER)) {
			return InteractionResult.PASS;
		}
		for (Bridgehead road : roads(level)) {
			if (!road.winch().equals(at)) {
				continue;
			}
			if (road.mended()) {
				return InteractionResult.PASS;
			}
			ItemStack held = player.getMainHandItem();
			if (!isPin(held)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.kiln_road.no_pin").withStyle(ChatFormatting.GOLD));
				return InteractionResult.SUCCESS;
			}
			held.consume(1, player);
			mend(level, road);
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	/** The pin goes in and the repair span comes down across the gap, for everyone. */
	static void mend(ServerLevel level, Bridgehead road) {
		KilnRoadBuild.mend(level, road.center(), road.road());
		put(level, road.withMended());
		BlockPos edge = road.center().relative(road.road(), KilnRoadBuild.GAP_FROM + 3);
		level.playSound(null, road.winch(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.5F, 0.6F);
		level.playSound(null, edge, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1.0F, 0.5F);
		level.sendParticles(ParticleTypes.LAVA, edge.getX() + 0.5, edge.getY() + 0.5, edge.getZ() + 0.5, 20, 2.0, 0.3, 2.0, 0.0);
		for (ServerPlayer near : level.players()) {
			if (near.blockPosition().closerThan(road.center(), 48.0)) {
				near.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.kiln_road.mended").withStyle(ChatFormatting.GOLD));
			}
		}
	}

	// ---- the tally -------------------------------------------------------------------------------------------------------

	/** The shift tally on the tollhouse lectern. */
	private static ItemStack tally(String name) {
		return book(name + ": Shift Tally", "the tollhouse", "front.0", "front.1", "front.2");
	}

	/** Its reverse, on the far landing. */
	private static ItemStack reverse(String name) {
		return book(name + ": Tally, Reverse", "the far landing", "reverse.0", "reverse.1", "reverse.2");
	}

	private static ItemStack book(String title, String author, String... pages) {
		List<Filterable<Component>> text = new ArrayList<>();
		for (String page : pages) {
			text.add(Filterable.passThrough(Component.translatable("book.jaymoskingdoms.kiln_road.tally." + page)));
		}
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), author, 0, text, true));
		return book;
	}

	// ---- commands (operators; debug: plain text) -------------------------------------------------------------------------

	private static int foundHere(CommandContext<CommandSourceStack> c) {
		ServerLevel level = c.getSource().getLevel();
		if (!Stacked.at(level, BlockPos.containing(c.getSource().getPosition()), Level.NETHER)) {
			c.getSource().sendFailure(Component.literal("The Kiln Road is in the Nether."));
			return 0;
		}
		Vec3 look = Vec3.directionFromRotation(0.0F, c.getSource().getRotation().y);
		BlockPos at = BlockPos.containing(c.getSource().getPosition().add(look.scale(24.0)));
		Bridgehead made = found(level, at, at.getY(), true, Direction.getApproximateNearest(look.x, 0.0, look.z));
		if (made == null) {
			c.getSource().sendFailure(Component.literal("No fit ground near here for a bridgehead (it needs about 25 by 37 blocks, away from other camps and roads)."));
			return 0;
		}
		c.getSource().sendSuccess(() -> Component.literal("Bridgehead #" + made.id() + " at " + made.center().toShortString() + ", road to the "
			+ made.road().getName()), true);
		return 1;
	}

	private static int info(CommandContext<CommandSourceStack> c) {
		ServerLevel nether = Stacked.level(c.getSource().getServer(), Level.NETHER);
		if (nether == null) {
			return 0;
		}
		for (Bridgehead r : roads(nether)) {
			c.getSource().sendSuccess(() -> Component.literal("#" + r.id() + " at " + r.center().toShortString() + ", road " + r.road().getName()
				+ ", camp #" + r.camp() + (r.mended() ? ", span down" : ", span out")), false);
		}
		return roads(nether).size();
	}
}
