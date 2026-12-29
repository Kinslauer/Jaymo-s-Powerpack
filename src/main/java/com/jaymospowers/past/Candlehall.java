package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.power.arsenal.ArsenalStanding;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.others.WorldDoors;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The last place there is (Andy, 2026-12-29: "The candlehall should be at the end of time with oskar there as well keeping"): a hall
 * ({@link CandleLand}) with a candle for every world down the middle, dark if the world's lost, and one for every day that's kept along the walls,
 * in order. Oskar keeps it, the old one, whatever has become of him before then.
 * <ul>
 * <li>A Keeper's Waydial opens on it ({@link Cases}), and whoever has once been there can come again.</li>
 * <li>Touch a day's candle and a gate opens to that day; a world's, and a door opens to it, if you could open one yourself.</li>
 * </ul>
 */
public final class Candlehall {
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("candlehall"));
	/** Where a door comes out. */
	public static final Vec3 DOOR = new Vec3(0.5, CandleLand.FLOOR + 1, 3.5);
	/** The standing that opens it. */
	private static final int KEEPER = 3;
	/** The worlds with a candle, in the order they stand; any other that's found comes after. */
	private static final List<String> WORLDS = List.of("minecraft:overworld", "jaymospowers:hush", "jaymospowers:wroth", "jaymospowers:aether", "jaymospowers:cloud_sea",
		"minecraft:the_nether", "minecraft:the_end", "jaymospowers:the_beneath", "jaymospowers:moon", "jaymospowers:rustfall", "jaymospowers:glacia", "jaymospowers:cinder",
		"jaymospowers:maw", "jaymospowers:verdant_world", "jaymospowers:giant_ring", "jaymospowers:black_reef", "jaymospowers:solmere", "jaymospowers:halfday", "jaymospowers:fathom",
		"jaymospowers:twain", "jaymospowers:cullet", "jaymospowers:longbone", "jaymospowers:works");
	private static final DyeColor[] WAX = {DyeColor.GREEN, DyeColor.LIME, DyeColor.RED, DyeColor.YELLOW, DyeColor.LIGHT_BLUE, DyeColor.ORANGE, DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.WHITE,
		DyeColor.BROWN, DyeColor.CYAN, DyeColor.ORANGE, DyeColor.BLACK, DyeColor.GREEN, DyeColor.BLUE, DyeColor.GRAY, DyeColor.YELLOW, DyeColor.PINK, DyeColor.BLUE, DyeColor.LIME, DyeColor.LIGHT_GRAY,
		DyeColor.WHITE, DyeColor.BROWN};
	private static final int LOOKS = 20, SEES = 72, LINES = 3, COLOR = 0xFFFFD890, SPEAKS = 900;
	private static final String TAG = "jaymospowers_candle_keeper", KEY = "talk.jaymospowers.candlehall.";

	private static @Nullable PathfinderMob keeper;
	private static boolean making;

	private Candlehall() {
	}

	static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("candlehall"), CandleLand.CODEC);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> keeper = null);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!making && entity.entityTags().contains(TAG) && entity != keeper) {
				level.getServer().execute(entity::discard);
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.dimension() != LEVEL || player.isSpectator() || !(level.getBlockState(hit.getBlockPos()).getBlock() instanceof CandleBlock)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer one && hand == InteractionHand.MAIN_HAND) {
				touches(one, hit.getBlockPos());
			}
			return InteractionResult.SUCCESS;
		});
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, holder) -> level.dimension() != LEVEL || player.isCreative()
			|| !(state.getBlock() instanceof CandleBlock) && !(level.getBlockState(pos.above()).getBlock() instanceof CandleBlock));
	}

	/** Whether {@code player} has the standing for it. */
	public static boolean opens(ServerPlayer player) {
		return Cases.rank(player) >= KEEPER;
	}

	/** Every world that has a candle, in order. */
	private static List<ResourceKey<Level>> worlds(MinecraftServer server) {
		List<ResourceKey<Level>> all = new ArrayList<>();
		for (String id : WORLDS) {
			ResourceKey<Level> realm = ResourceKey.create(Registries.DIMENSION, Identifier.parse(id));
			// (one that isn't in this pack keeps its stand, with nothing on it)
			all.add(realm);
		}
		server.levelKeys().stream().filter(realm -> !all.contains(realm) && WorldDoors.outside(realm) && realm != LEVEL).sorted(java.util.Comparator.comparing(realm -> realm.identifier().toString()))
			.limit(CandleLand.MANY - all.size()).forEach(all::add);
		return all;
	}

	private static boolean lost(MinecraftServer server, ResourceKey<Level> realm) {
		for (int i = 0; i < ZFighterSpace.DESTS.length; i++) {
			if (ZFighterSpace.DESTS[i].level() == realm && LostWorlds.is(server, i)) {
				return true;
			}
		}
		return false;
	}

	static void tick(MinecraftServer server) {
		ServerLevel level = server.getLevel(LEVEL);
		if (level == null || server.getTickCount() % LOOKS != 0 || level.players().isEmpty()) {
			return;
		}
		List<ResourceKey<Level>> worlds = worlds(server);
		for (int i = 0; i < worlds.size(); i++) {
			BlockPos at = CandleLand.world(i);
			if (near(level, at)) {
				ResourceKey<Level> realm = worlds.get(i);
				set(level, at, Stacked.level(server, realm) == null ? null : Blocks.DYED_CANDLE.pick(WAX[i % WAX.length]).defaultBlockState().setValue(CandleBlock.CANDLES, 1).setValue(CandleBlock.LIT, !lost(server, realm)));
			}
		}
		// (only the stretch of wall that somebody can see)
		int days = PastDays.today() - PastDays.first();
		for (int i = 0; i < days; i++) {
			BlockPos at = CandleLand.day(i);
			if (at == null) {
				break;
			}
			if (near(level, at)) {
				set(level, at, Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 1 + Math.floorMod(i * 7, 3)).setValue(CandleBlock.LIT, PastDays.near(PastDays.first() + i) == PastDays.first() + i));
			}
		}
		keeps(level);
		if (level.getRandom().nextInt(4) == 0) {
			BlockPos great = CandleLand.GREAT;
			level.sendParticles(ParticleTypes.FLAME, great.getX() + 0.5, great.getY() + 14.5, great.getZ() + 0.5, 12, 0.3, 0.8, 0.3, 0.01);
		}
	}

	private static boolean near(ServerLevel level, BlockPos at) {
		return level.isLoaded(at) && level.players().stream().anyMatch(player -> Math.abs(player.getZ() - at.getZ()) < SEES);
	}

	private static void set(ServerLevel level, BlockPos at, @Nullable BlockState state) {
		BlockState to = state == null ? Blocks.AIR.defaultBlockState() : state;
		if (level.getBlockState(at) != to) {
			level.setBlock(at, to, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	// ---------------------------------------------------------------- the candles

	private static void touches(ServerPlayer player, BlockPos pos) {
		MinecraftServer server = player.level().getServer();
		int index = CandleLand.world(pos), day = CandleLand.day(pos);
		List<ResourceKey<Level>> worlds = worlds(server);
		if (index >= 0 && index < worlds.size()) {
			ResourceKey<Level> realm = worlds.get(index);
			Component name = WorldDoors.name(realm.identifier().toString());
			if (lost(server, realm)) {
				say(player, Component.translatable("message.jaymospowers.candlehall.out", name));
			} else if (!WorldDoors.worlds(player).contains(realm)) {
				say(player, Component.translatable("message.jaymospowers.candlehall.burns", name));
			} else if (WorldDoors.open(player, realm, WorldDoors.DIAL)) {
				say(player, name);
			}
			return;
		}
		if (day < 0) {
			return;
		}
		int which = PastDays.first() + day;
		if (PastDays.near(which) != which) {
			say(player, Component.translatable("message.jaymospowers.candlehall.burnt"));
			return;
		}
		ArsenalStanding.End near = ArsenalStanding.near(player);
		if (near == null) {
			say(player, Component.translatable("message.jaymospowers.world_door.no_room"));
		} else if (PastVisits.gate(player, near, which)) {
			player.level().playSound(null, pos, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.0F, 0.6F);
			say(player, Component.translatable("message.jaymospowers.past.opens", which));
		} else {
			say(player, Component.translatable("message.jaymospowers.past.busy"));
		}
	}

	private static void say(ServerPlayer player, Component words) {
		player.sendOverlayMessage(words.copy().withStyle(ChatFormatting.GOLD));
	}

	// ---------------------------------------------------------------- its keeper

	/** The old Oskar's about his table, or going along the candles near it. */
	private static void keeps(ServerLevel level) {
		Vec3 home = Vec3.atBottomCenterOf(CandleLand.TABLE).add(0.0, 0.0, -4.0);
		ServerPlayer near = null;
		for (ServerPlayer player : level.players()) {
			if (player.position().distanceTo(home) < SEES && (near == null || player.position().distanceTo(home) < near.position().distanceTo(home))) {
				near = player;
			}
		}
		if (near == null) {
			if (keeper != null) {
				keeper.discard();
				keeper = null;
			}
			return;
		}
		if (keeper == null || keeper.isRemoved() || !keeper.isAlive()) {
			if (!level.isLoaded(BlockPos.containing(home))) {
				return;
			}
			making = true;
			try {
				Object body = KingdomsCompat.call("FarwatchFolk", "spawn", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, String.class, String.class, boolean.class, String.class}, null,
					level, home, 180.0F, "oskar_old", Component.translatable("entity.jaymospowers.farwatch.oskar").getString(), false, "earthling");
				if (!(body instanceof PathfinderMob mob)) {
					return;
				}
				mob.addTag(TAG);
				mob.setPermanentlyInvulnerable(true);
				keeper = mob;
			} finally {
				making = false;
			}
			return;
		}
		if (keeper.distanceTo(near) < 7.0) {
			keeper.getNavigation().stop();
			keeper.getLookControl().setLookAt(near, 30.0F, 30.0F);
			if (level.getServer().getTickCount() % SPEAKS < LOOKS) {
				ZFighterKingdoms.say(keeper, Component.translatable(KEY + "bark." + level.getRandom().nextInt(LINES)), COLOR, 24.0);
			}
		} else if (level.getRandom().nextInt(6) == 0) {
			Vec3 to = home.add((level.getRandom().nextInt(2) * 2 - 1) * (level.getRandom().nextInt(3) + 6), 0.0, level.getRandom().nextInt(30) - 15);
			keeper.getNavigation().moveTo(to.x, to.y, to.z, 0.7);
		}
	}

	/** {@code player} talks to {@code npc}. False if that isn't him. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (!npc.entityTags().contains(TAG)) {
			return false;
		}
		menu(player, npc, "hello." + npc.getRandom().nextInt(LINES));
		return true;
	}

	private static void menu(ServerPlayer player, LivingEntity npc, String words) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (String about : new String[] {"place", "candles", "laugh", "ends", "boy", "great"}) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt." + about, true, () -> menu(player, npc, about)));
		}
		options.add(ZFighterNpcs.Option.of(KEY + "opt.home", true, () -> home(player)));
		ZFighterNpcs.ask(player, npc, Component.translatable(KEY + words), options);
	}

	/** He sees {@code player} out: to where they last stood in the Overworld. */
	static void home(ServerPlayer player) {
		if (player.level().dimension() != LEVEL) {
			return;
		}
		ServerLevel to = player.level().getServer().overworld();
		Vec3 at = WorldDoors.stood(player, Level.OVERWORLD);
		player.teleportTo(to, at.x, at.y, at.z, Set.of(), player.getYRot(), 0.0F, true);
		player.resetFallDistance();
		to.playSound(null, at.x, at.y, at.z, SoundEvents.CANDLE_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 1.2F);
	}
}
