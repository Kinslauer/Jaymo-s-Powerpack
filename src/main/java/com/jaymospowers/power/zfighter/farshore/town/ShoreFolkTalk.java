package com.jaymospowers.power.zfighter.farshore.town;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farshore.ShoreCradle;
import com.jaymospowers.power.zfighter.farshore.ShoreTown;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.LevelData;
import org.jspecify.annotations.Nullable;

/**
 * Talking to the people of Lastlight ({@link ShoreFolk}): what each world was and how it ended, what the three peoples make of one another,
 * what lives out here, what's coming and what closes the tear. Whoever has saved one of the Far Shore's worlds is taken in (Andy's pick): a
 * house of their own, everything at half its price, and the smith's hands.
 */
public final class ShoreFolkTalk {
	private static final String KEY = "talk.jaymospowers.shore.";
	private static final int COLOR = 0xFFF0D8B8, LINES = 3;
	/** What the trader and the smith sell: what, how many, what it costs (emeralds' worth). */
	private record Sold(String item, int many, int costs) {
	}

	private static final List<Sold> STALL = List.of(new Sold("minecraft:bread", 8, 4), new Sold("minecraft:golden_carrot", 8, 14), new Sold("minecraft:torch", 32, 4),
		new Sold("minecraft:oak_boat", 1, 4), new Sold("minecraft:arrow", 32, 8), new Sold("minecraft:saddle", 1, 20));
	private static final List<Sold> FORGE = List.of(new Sold("jaymospowers:duskiron_ingot", 1, 24), new Sold("jaymospowers:tidesteel_ingot", 1, 30),
		new Sold("jaymospowers:twinsilver_ingot", 1, 30), new Sold("jaymospowers:stormglass_ingot", 1, 34), new Sold("jaymospowers:marrowsteel_ingot", 1, 34),
		new Sold("jaymospowers:gearbrass_ingot", 1, 38));
	/** What mending something in your hand costs. For one of theirs it's nothing. */
	private static final int MENDS = 16;

	/** On a player: how many of the Far Shore's worlds they've had a hand in saving. */
	public static final AttachmentType<Integer> SAVED = AttachmentRegistry.create(JaymosPowers.id("far_shore_saved"), b -> b.persistent(Codec.INT).copyOnDeath());
	/** On Halfday: whose each house that stood empty is (its place in {@link ShoreTown#HOUSES}), by their id. */
	public static final AttachmentType<Map<String, String>> HOUSES = AttachmentRegistry.create(JaymosPowers.id("shore_houses"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)));

	private ShoreFolkTalk() {
	}

	/** (So its attachments are there before any world is read.) */
	public static void init() {
	}

	/** Whether {@code player} is one of theirs. */
	public static boolean takenIn(ServerPlayer player) {
		return player.getAttachedOrElse(SAVED, 0) > 0;
	}

	/** {@code player} had a hand in saving one of the Far Shore's worlds. */
	public static void saved(ServerPlayer player) {
		player.setAttached(SAVED, player.getAttachedOrElse(SAVED, 0) + 1);
		if (player.getAttachedOrElse(SAVED, 0) == 1) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.shore.taken_in").withStyle(net.minecraft.ChatFormatting.GOLD));
		}
	}

	private static Component line(LivingEntity npc, String what) {
		return Component.translatable(KEY + what + "." + npc.getRandom().nextInt(LINES));
	}

	static void say(PathfinderMob mob, String what) {
		ZFighterKingdoms.say(mob, line(mob, what), COLOR, 32.0);
	}

	/** {@code player} talks to {@code npc}. False if they aren't one of the town's. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		ShoreFolk.Who who = ShoreFolk.who(npc);
		if (who == null) {
			return false;
		}
		if (ShoreFolk.cross(player)) {
			ZFighterNpcs.ask(player, npc, line(npc, "cross"), List.of());
			return true;
		}
		menu(player, npc, who, first(player, npc, who));
		return true;
	}

	private static Component first(ServerPlayer player, LivingEntity npc, ShoreFolk.Who who) {
		MinecraftServer server = player.level().getServer();
		Incursion.State state = Incursion.state(server);
		if (ShoreFolk.homeless(server)) {
			return Component.translatable(KEY + who.does + ".lost");
		}
		if (state.on() && state.target() == ShoreWorld.HALFDAY.dest()) {
			return line(npc, state.closing() ? "ours.closing" : "ours.seen");
		}
		if (state.on() && ShoreWorld.is(state.target())) {
			return Component.translatable(KEY + "theirs." + npc.getRandom().nextInt(LINES), world(state.target()));
		}
		if (FarShore.daysLeft(server) > 0) {
			return line(npc, "tear.first");
		}
		if (!who.does.equals("folk") && !who.does.equals("thrower")) {
			return Component.translatable(KEY + who.does + (takenIn(player) ? ".first.ours" : ".first"));
		}
		return takenIn(player) ? line(npc, "first.ours") : line(npc, who.people.key() + ".first");
	}

	private static Component world(int dest) {
		return Component.translatable("space.jaymospowers.dest." + com.jaymospowers.power.zfighter.ZFighterSpace.DESTS[dest].key());
	}

	private static void menu(ServerPlayer player, LivingEntity npc, ShoreFolk.Who who, Component words) {
		if (!npc.isAlive()) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		Incursion.State state = Incursion.state(server);
		String people = who.people.key();
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		if (state.on() && ShoreWorld.is(state.target())) {
			options.add(says(player, npc, who, "help", state.target() == ShoreWorld.HALFDAY.dest() ? "help.ours" : "help.theirs"));
		}
		switch (who.does) {
			case "keeper" -> {
				if (takenIn(player) && mine(player) < 0 && !ShoreFolk.homeless(server)) {
					options.add(ZFighterNpcs.Option.of(KEY + "opt.house", true, () -> house(player, npc, who)));
				}
				options.add(says(player, npc, who, "town", "keeper.town"));
			}
			case "smith" -> {
				options.add(ZFighterNpcs.Option.of(KEY + "opt.metals", true, () -> sells(player, npc, who, FORGE, Component.translatable(KEY + "smith.metals"))));
				options.add(ZFighterNpcs.Option.of(KEY + "opt.mend", true, () -> mends(player, npc, who)));
			}
			case "trader" -> options.add(ZFighterNpcs.Option.of(KEY + "opt.buy", true, () -> sells(player, npc, who, STALL, Component.translatable(KEY + "trader.buy"))));
			case "reader" -> {
				options.add(ZFighterNpcs.Option.of(KEY + "opt.worlds", true, () -> worlds(player, npc, who, Component.translatable(KEY + "reader.worlds"))));
				options.add(says(player, npc, who, "falls", ShoreCradle.stayed(server) ? "reader.falls.stayed" : "reader.falls"));
			}
			default -> {
			}
		}
		options.add(says(player, npc, who, "world", people + ".world"));
		options.add(says(player, npc, who, "end", people + ".end"));
		options.add(says(player, npc, who, "others", people + ".others"));
		if (FarShore.daysLeft(server) > 0) {
			options.add(says(player, npc, who, "closing", "tear.closing"));
			options.add(says(player, npc, who, "stay", "tear.stay"));
		} else {
			options.add(says(player, npc, who, "tear", "tear"));
		}
		ZFighterNpcs.ask(player, npc, words, options);
	}

	private static ZFighterNpcs.Option says(ServerPlayer player, LivingEntity npc, ShoreFolk.Who who, String ask, String answer) {
		return ZFighterNpcs.Option.of(KEY + "opt." + ask, true, () -> menu(player, npc, who, Component.translatable(KEY + answer)));
	}

	/** What the reader knows of each of the six: what it's like, and what hunts there. */
	private static void worlds(ServerPlayer player, LivingEntity npc, ShoreFolk.Who who, Component words) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (ShoreWorld world : ShoreWorld.values()) {
			boolean gone = LostWorlds.is(player.level().getServer(), world.dest());
			options.add(new ZFighterNpcs.Option(world(world.dest()), true,
				() -> worlds(player, npc, who, Component.translatable(KEY + (gone ? "reader.gone" : "reader.world." + world.key), world(world.dest())))));
		}
		options.add(ZFighterNpcs.Option.of(KEY + "opt.other", true, () -> menu(player, npc, who, Component.translatable(KEY + "reader.other"))));
		ZFighterNpcs.ask(player, npc, words, options);
	}

	// ---------------------------------------------------------------- what's sold

	private static long price(ServerPlayer player, int costs) {
		return KingdomsMoney.worth(costs) / (takenIn(player) ? 2 : 1);
	}

	private static void sells(ServerPlayer player, LivingEntity npc, ShoreFolk.Who who, List<Sold> all, Component words) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (Sold one : all) {
			Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(one.item));
			long price = price(player, one.costs);
			ItemStack goods = new ItemStack(item, one.many);
			options.add(new ZFighterNpcs.Option(Component.translatable(KEY + "opt.one", one.many, goods.getHoverName(), KingdomsMoney.text(player, price)), KingdomsMoney.canPay(player, price), () -> {
				if (!npc.isAlive() || !KingdomsMoney.charge(player, price)) {
					return;
				}
				player.getInventory().placeItemBackInInventory(goods.copy(), Prediction.SERVER_ONLY);
				player.level().playSound(null, npc.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.0F);
				sells(player, npc, who, all, Component.translatable(KEY + "sold"));
			}));
		}
		options.add(ZFighterNpcs.Option.of(KEY + "opt.other", true, () -> menu(player, npc, who, Component.translatable(KEY + "sold.done"))));
		ZFighterNpcs.ask(player, npc, words, options);
	}

	/** What's in {@code player}'s hand is made as good as new. */
	private static void mends(ServerPlayer player, LivingEntity npc, ShoreFolk.Who who) {
		ItemStack held = player.getMainHandItem();
		if (!held.isDamaged()) {
			menu(player, npc, who, Component.translatable(KEY + "smith.whole"));
			return;
		}
		long price = takenIn(player) ? 0L : KingdomsMoney.worth(MENDS);
		ZFighterNpcs.ask(player, npc, price == 0L ? Component.translatable(KEY + "smith.mend.ours", held.getHoverName())
			: Component.translatable(KEY + "smith.mend", held.getHoverName(), KingdomsMoney.text(player, price)), List.of(ZFighterNpcs.Option.of(KEY + "opt.mend.do", KingdomsMoney.canPay(player, price), () -> {
				if (npc.isAlive() && player.getMainHandItem() == held && held.isDamaged() && KingdomsMoney.charge(player, price)) {
					held.setDamageValue(0);
					player.level().playSound(null, npc.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.7F, 1.0F);
					menu(player, npc, who, Component.translatable(KEY + "smith.mended"));
				}
			}), ZFighterNpcs.Option.of(KEY + "opt.other", true, () -> menu(player, npc, who, Component.translatable(KEY + "sold.done")))));
	}

	// ---------------------------------------------------------------- a house of your own

	/** Which house is {@code player}'s, or -1. */
	static int mine(ServerPlayer player) {
		ServerLevel level = player.level().getServer().getLevel(ShoreWorld.HALFDAY.level());
		if (level == null) {
			return -1;
		}
		for (Map.Entry<String, String> house : level.getAttachedOrElse(HOUSES, Map.of()).entrySet()) {
			if (house.getValue().equals(player.getStringUUID())) {
				return Integer.parseInt(house.getKey());
			}
		}
		return -1;
	}

	private static void house(ServerPlayer player, LivingEntity npc, ShoreFolk.Who who) {
		if (!(npc.level() instanceof ServerLevel level) || mine(player) >= 0) {
			return;
		}
		Map<String, String> whose = level.getAttachedOrElse(HOUSES, Map.of());
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (int i = 0; i < ShoreTown.HOUSES.size(); i++) {
			ShoreTown.House house = ShoreTown.HOUSES.get(i);
			if (house.empty() && !whose.containsKey(String.valueOf(i))) {
				int which = i;
				options.add(ZFighterNpcs.Option.of(KEY + "opt.house." + house.kind(), true, () -> {
					if (npc.isAlive() && mine(player) < 0 && !level.getAttachedOrElse(HOUSES, Map.of()).containsKey(String.valueOf(which))) {
						give(level, player, which);
						menu(player, npc, who, Component.translatable(KEY + "keeper.house.given"));
					}
				}));
			}
		}
		ZFighterNpcs.ask(player, npc, Component.translatable(KEY + (options.isEmpty() ? "keeper.house.none" : "keeper.house")), options);
	}

	/** House {@code which} is {@code player}'s: the boards come off, a door goes in, and they wake there from now on. */
	static void give(ServerLevel level, ServerPlayer player, int which) {
		Map<String, String> whose = new HashMap<>(level.getAttachedOrElse(HOUSES, Map.of()));
		whose.put(String.valueOf(which), player.getStringUUID());
		level.setAttached(HOUSES, Map.copyOf(whose));
		ShoreTown.House house = ShoreTown.HOUSES.get(which);
		door(level, house);
		player.setRespawnPosition(new ServerPlayer.RespawnConfig(LevelData.RespawnData.of(level.dimension(), house.bed(), 0.0F, 0.0F), false), false);
	}

	private static void door(ServerLevel level, ShoreTown.House house) {
		Block door = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(house.wants()));
		if (!(door instanceof DoorBlock)) {
			return;
		}
		BlockPos at = house.door();
		level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		BlockState low = door.defaultBlockState().setValue(DoorBlock.FACING, house.in());
		level.setBlock(at, low, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		level.setBlock(at.above(), low.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
		level.playSound(null, at, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0F, 0.8F);
	}
}
