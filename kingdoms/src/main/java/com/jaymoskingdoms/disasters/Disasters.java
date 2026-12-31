package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.6.12) Natural disasters, stage 1: storm fronts ({@link Storms}) and tornadoes ({@link Tornadoes}), the instruments
 * that watch for them ({@link Instruments}), two game rules, and the op command {@code /kingdom disaster}. (0.7.31)
 * Stage 2, the land's own: sandstorms, blizzards, wildfires, floods and hail ({@link Calamities}).
 */
public final class Disasters {
	/** {@code jaymoskingdoms:disaster_damage}: whether tornadoes tear up blocks. */
	public static GameRule<Boolean> DISASTER_DAMAGE;
	/** {@code jaymoskingdoms:disaster_days}: on average, a disaster this many days apart (0: none). */
	public static GameRule<Integer> DISASTER_DAYS;
	static final int DEFAULT_DAYS = 6;
	/** {@code jaymoskingdoms:weather_fronts}: rain, snow and thunder fall only under the drifting storm cells ({@link Storms#frontsOnly}),
	 * never everywhere at once. Andy picked it on the four-mods page (2026-12-24). Off brings vanilla's world-wide rain back beside the cells. */
	public static GameRule<Boolean> WEATHER_FRONTS;

	public static Block STORM_BELL, WEATHERVANE;
	/** Blocks no disaster breaks (obsidian, iron doors and bars, concrete and a few more), so a shelter of them lasts. */
	public static final net.minecraft.tags.TagKey<Block> STORM_PROOF = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
		com.jaymoskingdoms.JaymosKingdoms.id("storm_proof"));
	/** (0.7.31) The sand a sandstorm piles up, in layers like snow. */
	public static Block SAND_LAYER, RED_SAND_LAYER;
	/** The ash a volcano lets fall, in layers like snow ({@link Volcanoes}). */
	public static Block ASH_LAYER;
	public static Item STORM_BELL_ITEM, WEATHERVANE_ITEM, BAROMETER;
	/** (0.7.31) The almanac: use it to read what disasters are foretold near you. */
	public static Item ALMANAC;
	/** (Disasterpiece picks, n-chaser) What storms leave behind, that the storm-chaser buys ({@code StormChasers}): a great
	 * hailstone, out of giant hail; a fulgurite, sand a storm's bolt fused to glass. */
	public static Item HAILSTONE, FULGURITE;
	/** The client's storm-cloud and funnel particles (spawned by the client only, from its copy of the storms). */
	public static SimpleParticleType STORM_CLOUD, FUNNEL;
	/** (0.7.31) The client's blowing sand, snow and hail (stage 2, {@link Calamities}). */
	public static SimpleParticleType GUST;

	private Disasters() {
	}

	public static void register() {
		DISASTER_DAMAGE = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MISC).buildAndRegister(JaymosKingdoms.id("disaster_damage"));
		DISASTER_DAYS = GameRuleBuilder.forInteger(DEFAULT_DAYS).category(GameRuleCategory.MISC).buildAndRegister(JaymosKingdoms.id("disaster_days"));
		WEATHER_FRONTS = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MISC).buildAndRegister(JaymosKingdoms.id("weather_fronts"));
		STORM_CLOUD = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("storm_cloud"), FabricParticleTypes.simple(true));
		FUNNEL = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("funnel"), FabricParticleTypes.simple(true));
		GUST = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosKingdoms.id("gust"), FabricParticleTypes.simple(true));
		SAND_LAYER = block("sand_layer", SandLayerBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
			.strength(0.2F).sound(SoundType.SAND).replaceable().forceSolidOff().pushReaction(net.minecraft.world.level.material.PushReaction.POPPED));
		RED_SAND_LAYER = block("red_sand_layer", SandLayerBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE)
			.strength(0.2F).sound(SoundType.SAND).replaceable().forceSolidOff().pushReaction(net.minecraft.world.level.material.PushReaction.POPPED));
		ASH_LAYER = block("ash_layer", SandLayerBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY)
			.strength(0.1F).sound(SoundType.SAND).replaceable().forceSolidOff().pushReaction(net.minecraft.world.level.material.PushReaction.POPPED));
		STORM_BELL = block("storm_bell", Instruments.StormBell::new, BlockBehaviour.Properties.of().mapColor(MapColor.GOLD)
			.strength(3.0F).sound(SoundType.ANVIL).noOcclusion().requiresCorrectToolForDrops());
		WEATHERVANE = block("weathervane", Instruments.Weathervane::new, BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
			.strength(2.0F).sound(SoundType.COPPER).noOcclusion());
		STORM_BELL_ITEM = blockItem("storm_bell", STORM_BELL);
		WEATHERVANE_ITEM = blockItem("weathervane", WEATHERVANE);
		ResourceKey<Item> barometer = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("barometer"));
		BAROMETER = Registry.register(BuiltInRegistries.ITEM, barometer, new Item(new Item.Properties().setId(barometer).stacksTo(1)));
		ResourceKey<Item> almanac = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("almanac"));
		ALMANAC = Registry.register(BuiltInRegistries.ITEM, almanac, new Almanac(new Item.Properties().setId(almanac).stacksTo(1)));
		ResourceKey<Item> hailstone = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("great_hailstone"));
		HAILSTONE = Registry.register(BuiltInRegistries.ITEM, hailstone, new Item(new Item.Properties().setId(hailstone).stacksTo(16)));
		ResourceKey<Item> fulgurite = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("fulgurite"));
		FULGURITE = Registry.register(BuiltInRegistries.ITEM, fulgurite, new Item(new Item.Properties().setId(fulgurite).stacksTo(16)
			.rarity(net.minecraft.world.item.Rarity.UNCOMMON)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.insertAfter(Items.FLINT, HAILSTONE);
			output.insertAfter(HAILSTONE, FULGURITE);
		});
		LastBell.register();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			output.insertAfter(Items.CLOCK, BAROMETER);
			output.insertAfter(BAROMETER, ALMANAC);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(output -> {
			output.insertAfter(Items.DAYLIGHT_DETECTOR, STORM_BELL_ITEM);
			output.insertAfter(STORM_BELL_ITEM, WEATHERVANE_ITEM);
		});
		StormNet.register();
		Shockwaves.register();
		Snowfall.register();
		SnowGround.register();
		SnowSounds.register();
		Calamities.register();
		ServerTickEvents.END_SERVER_TICK.register(Storms::tick);
		ServerTickEvents.END_SERVER_TICK.register(Calamities::tick);
		ServerTickEvents.END_SERVER_TICK.register(Downpours::tick);
		// the great disasters (medieval picks): every block they change shares one budget a tick
		RedSky.register();
		FireSmog.register();
		ServerTickEvents.END_SERVER_TICK.register(FireSmog::tick);
		JaymosKingdoms.LOGGER.debug("great disaster attachments: {} {} {} {} {}", Doomsday.STATE, Volcanoes.SAVED, HighGround.FITTED, Bolides.VEIL_UNTIL, Tsunamis.UNDRAINED);
		ServerTickEvents.START_SERVER_TICK.register(server -> BlockBudget.refill());
		ServerTickEvents.END_SERVER_TICK.register(Signs::tick);
		ServerTickEvents.END_SERVER_TICK.register(Earthquakes::work);
		ServerTickEvents.END_SERVER_TICK.register(Volcanoes::tick);
		ServerTickEvents.END_SERVER_TICK.register(Tsunamis::tick);
		ServerTickEvents.END_SERVER_TICK.register(Hurricanes::tick);
		ServerTickEvents.END_SERVER_TICK.register(Avalanches::tick);
		ServerTickEvents.END_SERVER_TICK.register(StormHorns::tick);
		ServerTickEvents.END_SERVER_TICK.register(Shockwaves::tick);
		ServerTickEvents.END_SERVER_TICK.register(Bolides::tick);
		ServerTickEvents.END_SERVER_TICK.register(Wreckage::tick);
		ServerTickEvents.END_SERVER_TICK.register(LastDay::tick);
		ServerTickEvents.END_SERVER_TICK.register(Doomsday::tick);
		ServerTickEvents.END_SERVER_TICK.register(HighGround::tick);
		ServerTickEvents.END_SERVER_TICK.register(RedSky::tick);
		// (0.7.31) floods drain before the world is saved
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			Calamities.clear(server.overworld());
			Tsunamis.stop(server.overworld());
			Earthquakes.stopping(server.overworld());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			Storms.clear();
			FireSmog.clear();
			Volcanoes.clear();
			Hurricanes.clear();
			Avalanches.clear();
			Bolides.clear();
			Wreckage.clear();
			LastDay.clear();
			Earthquakes.clearWork();
			StormHorns.clear();
			Shockwaves.clear();
		});
	}

	private static Block block(String name, java.util.function.Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	private static Item blockItem(String name, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}

	/**
	 * {@code /kingdom disaster storm|thunder|supercell|dust_devil|tornado|monster|clear} (ops): a storm cell right
	 * overhead (and {@code snow <grade> [seconds]}, {@link Snowfall}),
	 * overhead, or a tornado touching down 60 blocks ahead of you (under a supercell of its own); or clear them all.
	 * {@code sky}: the next shock and slide of a falling world's last day come now ({@link LastDay}).
	 * {@code doom start|stop}: the world's ending, now, or passing (the test switch, {@link Doomsday}).
	 */
	public static LiteralArgumentBuilder<CommandSourceStack> command() {
		return Commands.literal("disaster").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("storm").executes(c -> cell(c, Storm.RAIN)))
			.then(Commands.literal("thunder").executes(c -> cell(c, Storm.THUNDER)))
			.then(Commands.literal("supercell").executes(c -> cell(c, Storm.SUPERCELL)))
			.then(Commands.literal("dust_devil").executes(c -> tornado(c, Tornado.DUST_DEVIL)))
			.then(Commands.literal("tornado").executes(c -> tornado(c, Tornado.TORNADO)))
			.then(Commands.literal("monster").executes(c -> tornado(c, Tornado.MONSTER)))
			.then(Commands.literal("sandstorm").executes(c -> land(c, "sandstorm")))
			.then(Commands.literal("blizzard").executes(c -> land(c, "blizzard")))
			.then(Commands.literal("wildfire").executes(c -> land(c, "wildfire")))
			.then(Commands.literal("flood").executes(c -> land(c, "flood")))
			.then(Commands.literal("hail").executes(c -> land(c, "hail")))
			.then(Commands.literal("quake").executes(c -> land(c, "quake")))
			.then(Commands.literal("snow")
				.then(Commands.argument("grade", com.mojang.brigadier.arguments.StringArgumentType.word())
					.suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(Snowfall.NAMES, b))
					.executes(c -> snow(c, 600))
					.then(Commands.argument("seconds", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 86400))
						.executes(c -> snow(c, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "seconds"))))))
			.then(Commands.literal("forecast").executes(c -> {
				ServerPlayer p = c.getSource().getPlayerOrException();
				if (!(p.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
					return 0;
				}
				Calamities.foretellNow(level, p);
				c.getSource().sendSuccess(() -> Component.translatable("disaster.jaymoskingdoms.foretold"), true);
				return 1;
			}))
			.then(Commands.literal("doom")
				.then(Commands.literal("start").executes(c -> {
					Doomsday.opStart(c.getSource().getServer());
					c.getSource().sendSuccess(() -> Component.translatable("disaster.jaymoskingdoms.doom.start"), true);
					return 1;
				}))
				.then(Commands.literal("stop").executes(c -> {
					Doomsday.opStop(c.getSource().getServer());
					c.getSource().sendSuccess(() -> Component.translatable("disaster.jaymoskingdoms.doom.stop"), true);
					return 1;
				})))
			.then(Commands.literal("sky").executes(c -> {
				if (LastDay.into(com.jaymoskingdoms.SkyTalk.left(c.getSource().getServer().overworld())) < 0.0F) {
					c.getSource().sendFailure(Component.literal("Nothing is in its last day over the Overworld: /incursion start home, then /incursion near 80."));
					return 0;
				}
				LastDay.now();
				c.getSource().sendSuccess(() -> Component.literal("What a falling world does to the land on its last day comes now: a shock, and a slide if you're in the mountains."), true);
				return 1;
			}))
			.then(Commands.literal("clear").executes(c -> {
				Storms.clear();
				Calamities.clear(c.getSource().getServer().overworld());
				Tsunamis.clear(c.getSource().getServer().overworld());
				Volcanoes.calm(c.getSource().getServer().overworld());
				Hurricanes.clear();
				Avalanches.clear();
				Bolides.clear();
				Wreckage.clear();
				Snowfall.force(c.getSource().getServer(), Snowfall.NONE, 0);
				c.getSource().sendSuccess(() -> Component.translatable("disaster.jaymoskingdoms.cleared"), true);
				return 1;
			}));
	}

	/** {@code snow <grade> [seconds]}: that grade of snow everywhere cold for a while (600 s unless told); {@code none} ends it. */
	private static int snow(CommandContext<CommandSourceStack> c, int seconds) {
		String name = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "grade");
		int grade = java.util.Arrays.asList(Snowfall.NAMES).indexOf(name);
		if (grade < 0) {
			c.getSource().sendFailure(Component.translatable("disaster.jaymoskingdoms.snow.unknown", name));
			return 0;
		}
		Snowfall.force(c.getSource().getServer(), grade, grade == Snowfall.NONE ? 0 : seconds);
		c.getSource().sendSuccess(() -> Component.translatable("disaster.jaymoskingdoms.snow." + name), true);
		return 1;
	}

	private static int cell(CommandContext<CommandSourceStack> c, int kind) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		if (!(p.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
			c.getSource().sendFailure(Component.translatable("disaster.jaymoskingdoms.overworld"));
			return 0;
		}
		Storm s = Storms.form(level, p.position(), kind, level.getRandom(), false);
		s.spawned = true;
		c.getSource().sendSuccess(() -> Component.translatable("disaster.jaymoskingdoms.formed"), true);
		return 1;
	}

	/** (0.7.31) One of stage 2's, by you (a wildfire upwind, a flood on the nearest water, hail on a storm coming in). */
	private static int land(CommandContext<CommandSourceStack> c, String kind) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		if (!(p.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
			c.getSource().sendFailure(Component.translatable("disaster.jaymoskingdoms.overworld"));
			return 0;
		}
		if (!Calamities.start(level, p, kind, level.getRandom())) {
			c.getSource().sendFailure(Component.translatable("disaster.jaymoskingdoms.cant." + kind));
			return 0;
		}
		c.getSource().sendSuccess(() -> Component.translatable("disaster.jaymoskingdoms.formed"), true);
		return 1;
	}

	private static int tornado(CommandContext<CommandSourceStack> c, int size) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		if (!(p.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
			c.getSource().sendFailure(Component.translatable("disaster.jaymoskingdoms.overworld"));
			return 0;
		}
		tornadoAt(level, p, size);
		c.getSource().sendSuccess(() -> Component.translatable("disaster.jaymoskingdoms.formed"), true);
		return 1;
	}

	/** A tornado of {@code size} 60 blocks ahead of {@code p}, under a supercell coming their way (a dust devil has none). */
	private static void tornadoAt(ServerLevel level, ServerPlayer p, int size) {
		Vec3 look = p.getLookAngle().multiply(1.0, 0.0, 1.0);
		look = look.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : look.normalize();
		Vec3 at = p.position().add(look.scale(60.0));
		Storm storm = null;
		if (size != Tornado.DUST_DEVIL) {
			storm = Storms.form(level, at, Storm.SUPERCELL, level.getRandom(), false);
			storm.spawned = true;
			// it comes your way
			double speed = Math.sqrt(storm.vx * storm.vx + storm.vz * storm.vz);
			storm.vx = -look.x * speed;
			storm.vz = -look.z * speed;
		}
		Tornadoes.spawn(level, size, storm, at.x, at.z, level.getRandom());
	}

	/**
	 * Andy (2026-11-24): a patron's colossus hunting someone "should also summon a random natural disaster as it chases, like
	 * tornado earthquake or tsunami" ({@link com.jaymoskingdoms.colossus.Colossi}). One of those three, by chance, on
	 * {@code target} in the Overworld: a tornado ahead of them, a quake under them, or a wave on the nearest shore (only
	 * with a sea in reach). Which one came ("tornado", "quake", "tsunami"), or null if none could.
	 */
	public static @Nullable String wrath(ServerPlayer target) {
		if (!(target.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
			return null;
		}
		List<String> kinds = new ArrayList<>(List.of("tornado", "quake"));
		if (Tsunamis.coastNear(level, target.blockPosition()) != null) {
			kinds.add("tsunami");
		}
		java.util.Collections.shuffle(kinds, new java.util.Random(level.getRandom().nextLong()));
		for (String kind : kinds) {
			if (kind.equals("tornado")) {
				tornadoAt(level, target, Tornado.TORNADO);
				return kind;
			}
			if (Calamities.start(level, target, kind, level.getRandom())) {
				return kind;
			}
		}
		return null;
	}
}
