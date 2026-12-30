package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Rested;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Wounds;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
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
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What Ommer, the living world, makes of whoever walks on it. It comes up ({@link OuterMind}) once by itself, and after that for anybody who
 * kneels still with empty hands. It talks, lets them rest (as good as a night's sleep and a healer), tells them of worlds they haven't found,
 * and would like to see the things its first people took away with them: for three it gives a cutting of itself, for all of them two hearts.
 * It feels what's done to it: digging, and killing what lives on it, and past enough of that it throws them about and won't speak to them
 * for two days. What it thinks of each player is kept on them ({@link #KEPT}).
 */
public final class OuterMinds {
	// ---- tuning ----
	/** How long somebody kneels (ticks), and how long they've been on their feet there before it comes up by itself. */
	private static final int KNEELS = 30, FIRST = 200;
	/** How sore it can be before it says so, and before it's had enough; what a block and a beast of its own cost, and a blow in the face; how long one point takes to stop hurting, and how long it won't speak (ticks). */
	private static final int SAYS = 60, ENOUGH = 150, BEAST = 12;
	static final int STRUCK = 40;
	private static final long EASES = 160L, DAY = 24000L, WON_T = DAY * 2;
	/** How long a rest is (ticks), and how far somebody can stir in it (blocks). */
	private static final int RESTS = 160;
	private static final double STIRS = 0.8;
	/** What it would like to see, and how many it has seen before it gives a cutting; the health it leaves in whoever brings them all. */
	private static final String[] WANTS = {"candle", "bell", "clock", "cake", "painting", "book", "apple", "saddle"};
	private static final int CUTTING_AFTER = 3;
	private static final double HEART = 4.0;

	private static final String KEY = "talk.jaymospowers.ommer.";
	private static final Identifier HEARTS = JaymosPowers.id("ommers_heart");
	/** On a player: "met", "seen" (what they've brought, a bit to each), "sore" and "sore_at", "cross" (till when), "rested", "cutting" and "told" (when last). */
	private static final AttachmentType<Map<String, Long>> KEPT = AttachmentRegistry.create(JaymosPowers.id("ommer"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	/** Somebody lying still: since when they have, where, and what comes after. */
	private record Rest(long from, Vec3 at, Level level, Consumer<ServerPlayer> then) {
	}

	private static final Map<UUID, Integer> KNEELING = new HashMap<>(), WALKED = new HashMap<>();
	private static final Map<UUID, Rest> RESTING = new HashMap<>();
	public static Item CUTTING;

	private OuterMinds() {
	}

	static void init() {
		OuterMind.init();
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("ommers_cutting"));
		CUTTING = Registry.register(BuiltInRegistries.ITEM, key, new Cutting(new Item.Properties().setId(key).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(CUTTING));
		ServerTickEvents.END_SERVER_TICK.register(OuterMinds::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			KNEELING.clear();
			WALKED.clear();
			RESTING.clear();
			AFTER.clear();
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (player instanceof ServerPlayer digs && !player.isCreative() && OuterWorld.of(player) == OuterWorld.OMMER && state.getDestroySpeed(level, pos) > 0.2F) {
				hurts(digs, 1);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer player && !(entity instanceof Player) && !player.isCreative() && OuterWorld.of(entity) == OuterWorld.OMMER) {
				hurts(player, BEAST);
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> heart(now));
	}

	// ---------------------------------------------------------------- what it thinks of them

	private static long kept(Player player, String what) {
		return player.getAttachedOrElse(KEPT, Map.of()).getOrDefault(what, 0L);
	}

	private static void keep(ServerPlayer player, String what, long value) {
		Map<String, Long> all = new HashMap<>(player.getAttachedOrElse(KEPT, Map.of()));
		all.put(what, value);
		player.setAttached(KEPT, Map.copyOf(all));
	}

	/** The time as everything here is counted: the game's, and never 0. */
	private static long now(ServerPlayer player) {
		return player.level().getGameTime() + 1L;
	}

	private static boolean since(ServerPlayer player, String what, long ticks) {
		long was = kept(player, what);
		return was == 0L || now(player) - was >= ticks;
	}

	static boolean cross(ServerPlayer player) {
		return kept(player, "cross") > now(player);
	}

	/** How sore {@code player} has left it. */
	static long sore(ServerPlayer player) {
		return Math.max(0L, kept(player, "sore") - (now(player) - kept(player, "sore_at")) / EASES);
	}

	/** How many of the things it wanted {@code player} has brought it. */
	static int seen(Player player) {
		return Long.bitCount(kept(player, "seen"));
	}

	/** {@code player} has hurt it, by {@code much}. */
	static void hurts(ServerPlayer player, int much) {
		long was = sore(player), is = was + much;
		keep(player, "sore", is);
		keep(player, "sore_at", now(player));
		if (was < SAYS && is >= SAYS) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.ommer.flinch"));
			player.level().playSound(null, player.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.NEUTRAL, 1.6F, 0.6F);
		}
		if (is >= ENOUGH) {
			// (and it starts again from sore, so that somebody who goes on is thrown again)
			keep(player, "cross", now(player) + WON_T);
			keep(player, "sore", (long) SAYS + 40L);
			throwsOff(player);
		}
	}

	private static void throwsOff(ServerPlayer player) {
		ServerLevel level = player.level();
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MOSS_BLOCK.defaultBlockState()), player.getX(), player.getY() + 0.2, player.getZ(), 140, 2.0, 0.4, 2.0, 0.4);
		level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.NEUTRAL, 1.4F, 0.5F);
		player.hurtServer(level, level.damageSources().generic(), 6.0F);
		player.push((player.getRandom().nextDouble() - 0.5) * 2.4, 1.5, (player.getRandom().nextDouble() - 0.5) * 2.4);
		player.needsSync = true;
		for (OuterMind mind : level.getEntitiesOfClass(OuterMind.class, player.getBoundingBox().inflate(32.0))) {
			mind.leaves();
		}
	}

	// ---------------------------------------------------------------- when it comes

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			rests(player);
			UUID id = player.getUUID();
			if (OuterWorld.of(player) != OuterWorld.OMMER || !player.isAlive() || player.isSpectator() || player.isPassenger() || !player.onGround()) {
				KNEELING.remove(id);
				if (OuterWorld.of(player) != OuterWorld.OMMER) {
					WALKED.remove(id);
				}
				continue;
			}
			boolean kneels = player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-3 && !RESTING.containsKey(id);
			int held = kneels ? KNEELING.merge(id, 1, Integer::sum) : 0;
			if (!kneels) {
				KNEELING.remove(id);
			}
			if (held == KNEELS || kept(player, "met") == 0L && WALKED.merge(id, 1, Integer::sum) == FIRST) {
				comes(player);
			}
		}
	}

	/** It comes up in front of {@code player} and says something; null if there's no good ground for it, or it won't. */
	static @Nullable OuterMind comes(ServerPlayer player) {
		ServerLevel level = player.level();
		for (OuterMind mind : level.getEntitiesOfClass(OuterMind.class, new AABB(player.blockPosition()).inflate(20.0))) {
			if (!mind.leaving()) {
				greets(player, mind);
				return mind;
			}
		}
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		double ahead = look.lengthSqr() < 1.0E-4 ? 0.0 : Math.atan2(look.z, look.x);
		for (int i = 0; i < 12; i++) {
			double turn = ahead + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 0.5;
			int x = (int) Math.floor(player.getX() + Math.cos(turn) * 6.0), z = (int) Math.floor(player.getZ() + Math.sin(turn) * 6.0);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (Math.abs(y - player.getY()) > 4.0) {
				continue;
			}
			OuterMind mind = OuterMind.TYPE.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (mind == null) {
				return null;
			}
			mind.snapTo(x + 0.5, y, z + 0.5, (float) Math.toDegrees(turn) + 90.0F, 0.0F);
			mind.yBodyRot = mind.yHeadRot = mind.getYRot();
			level.addFreshEntity(mind);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MOSS_BLOCK.defaultBlockState()), x + 0.5, y + 0.3, z + 0.5, 160, 1.8, 0.4, 1.8, 0.2);
			level.playSound(null, mind.blockPosition(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.NEUTRAL, 2.0F, 0.4F);
			AFTER.put(player.getUUID(), new Later(mind, now(player) + 34L));
			return mind;
		}
		return null;
	}

	/** It speaks once it's up. */
	private record Later(OuterMind mind, long at) {
	}

	private static final Map<UUID, Later> AFTER = new HashMap<>();

	// ---------------------------------------------------------------- what it says

	static void greets(ServerPlayer player, OuterMind mind) {
		if (cross(player)) {
			ZFighterNpcs.ask(player, mind, Component.translatable(KEY + "cross"), List.of());
			mind.talks();
			return;
		}
		String hello = kept(player, "met") == 0L ? "hello.first" : sore(player) >= SAYS ? "sore" : seen(player) >= WANTS.length ? "hello.friend" : "hello." + player.getRandom().nextInt(3);
		keep(player, "met", now(player));
		menu(player, mind, Component.translatable(KEY + hello));
	}

	private static void menu(ServerPlayer player, OuterMind mind, Component words) {
		mind.talks();
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(option("rest", () -> rest(player, mind)));
		options.add(option("news", () -> menu(player, mind, news(player))));
		options.add(option("want", () -> wants(player, mind)));
		for (String about : new String[] {"who", "them", "alone"}) {
			options.add(option(about, () -> menu(player, mind, Component.translatable(KEY + about))));
		}
		ZFighterNpcs.ask(player, mind, words, options);
	}

	private static ZFighterNpcs.Option option(String key, Runnable pick, Object... args) {
		return ZFighterNpcs.Option.of(KEY + "opt." + key, true, pick, args);
	}

	/** A world {@code player} hasn't found, which now they have: one a day. */
	private static Component news(ServerPlayer player) {
		if (!since(player, "told", DAY)) {
			return Component.translatable(KEY + "news.later");
		}
		List<OuterWorld> left = new ArrayList<>();
		for (OuterWorld world : OuterWorld.values()) {
			if (!Outer.knows(player, world)) {
				left.add(world);
			}
		}
		if (left.isEmpty()) {
			return Component.translatable(KEY + "news.none");
		}
		OuterWorld world = left.get(player.getRandom().nextInt(left.size()));
		Outer.find(player, world);
		keep(player, "told", now(player));
		return Component.translatable(KEY + "news", world.title(), world.galaxy.title());
	}

	/** Which of {@link #WANTS} it would like next of {@code player}, or -1. */
	static int wanted(Player player) {
		long seen = kept(player, "seen");
		int from = Math.floorMod(player.getUUID().hashCode(), WANTS.length);
		for (int i = 0; i < WANTS.length; i++) {
			int which = (from + i) % WANTS.length;
			if ((seen >> which & 1L) == 0L) {
				return which;
			}
		}
		return -1;
	}

	static Item item(int which) {
		return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(WANTS[which]));
	}

	private static void wants(ServerPlayer player, OuterMind mind) {
		int which = wanted(player);
		if (which < 0) {
			menu(player, mind, Component.translatable(KEY + "want.all"));
			return;
		}
		mind.talks();
		Component name = Component.translatable(KEY + "thing." + WANTS[which]);
		boolean has = player.getInventory().contains(stack -> stack.is(item(which)));
		ZFighterNpcs.ask(player, mind, Component.translatable(KEY + "want", name), List.of(
			ZFighterNpcs.Option.of(KEY + "opt.give", has, () -> menu(player, mind, given(player, which)), name),
			option("later", () -> menu(player, mind, Component.translatable(KEY + "want.no")))));
	}

	/** {@code player} gives it one of what it wanted; what it says to that. */
	static Component given(ServerPlayer player, int which) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(item(which))) {
				stack.shrink(1);
				keep(player, "seen", kept(player, "seen") | 1L << which);
				net.minecraft.network.chat.MutableComponent words = Component.translatable(KEY + "thanks." + WANTS[which]);
				if (seen(player) == CUTTING_AFTER) {
					player.getInventory().placeItemBackInInventory(new ItemStack(CUTTING), Prediction.SERVER_ONLY);
					words.append(Component.translatable(KEY + "cutting"));
				} else if (seen(player) == WANTS.length) {
					heart(player);
					words.append(Component.translatable(KEY + "heart"));
				}
				return words;
			}
		}
		return Component.translatable(KEY + "want.no");
	}

	/** Its own little bit of life in whoever has brought it everything. */
	private static void heart(ServerPlayer player) {
		AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
		if (health != null && seen(player) >= WANTS.length) {
			health.addOrReplacePermanentModifier(new AttributeModifier(HEARTS, HEART, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	// ---------------------------------------------------------------- resting

	private static void rest(ServerPlayer player, OuterMind mind) {
		if (!since(player, "rested", DAY / 2)) {
			menu(player, mind, Component.translatable(KEY + "rest.again"));
			return;
		}
		mind.talks();
		ZFighterNpcs.ask(player, mind, Component.translatable(KEY + "rest"), List.of());
		lies(player, one -> {
			keep(one, "rested", now(one));
			if (mind.isAlive() && !mind.leaving() && mind.level() == one.level()) {
				menu(one, mind, Component.translatable(KEY + "rested"));
			}
		});
	}

	/** {@code player} lies still a while, and is whole again. */
	private static void lies(ServerPlayer player, Consumer<ServerPlayer> then) {
		RESTING.put(player.getUUID(), new Rest(now(player), player.position(), player.level(), then));
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, RESTS - 20, 0, true, false));
		player.level().playSound(null, player.blockPosition(), SoundEvents.MOSS_PLACE, SoundSource.NEUTRAL, 1.4F, 0.6F);
	}

	private static void rests(ServerPlayer player) {
		Later later = AFTER.get(player.getUUID());
		if (later != null && now(player) >= later.at) {
			AFTER.remove(player.getUUID());
			if (later.mind.isAlive() && !later.mind.leaving() && later.mind.level() == player.level() && later.mind.distanceTo(player) < 16.0) {
				greets(player, later.mind);
			}
		}
		Rest rest = RESTING.get(player.getUUID());
		if (rest == null) {
			return;
		}
		long gone = now(player) - rest.from;
		if (!player.isAlive() || player.level() != rest.level || player.hurtTime > 0 || player.position().distanceTo(rest.at) > STIRS || gone < 0L) {
			RESTING.remove(player.getUUID());
			player.removeEffect(MobEffects.BLINDNESS);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.ommer.broken"));
			return;
		}
		if (gone % 8L == 0L) {
			player.level().sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, player.getX(), player.getY() + 1.0, player.getZ(), 6, 1.2, 0.8, 1.2, 0.0);
			MagicFx.burst(player.level(), player.getX(), player.getY() + 0.2, player.getZ(), 0xF2C0CA, 0.5F, 4, 1.0, 0.1, 1.0);
		}
		if (gone >= RESTS) {
			RESTING.remove(player.getUUID());
			whole(player);
			rest.then.accept(player);
		}
	}

	/** As after a healer and a night's sleep: every wound closed, fed, nothing bad left in them, and what they've trained is theirs. */
	static void whole(ServerPlayer player) {
		Wounds.healAll(player);
		player.getFoodData().eat(20, 1.0F);
		List<Holder<MobEffect>> bad = new ArrayList<>();
		for (MobEffectInstance effect : player.getActiveEffects()) {
			if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
				bad.add(effect.getEffect());
			}
		}
		bad.forEach(player::removeEffect);
		player.clearFire();
		player.resetStat(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.TIME_SINCE_REST));
		Rested.slept(player, 1.0F);
		player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	/** A piece of it to take along: held against any ground, once a day, it's as good as lying on Ommer. */
	private static final class Cutting extends Item {
		Cutting(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (player instanceof ServerPlayer one) {
				if (!since(one, "cutting", DAY)) {
					one.sendOverlayMessage(Component.translatable("message.jaymospowers.ommer.tired"));
				} else if (!one.onGround()) {
					one.sendOverlayMessage(Component.translatable("message.jaymospowers.ommer.ground"));
				} else if (!RESTING.containsKey(one.getUUID())) {
					lies(one, rested -> keep(rested, "cutting", now(rested)));
				}
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
			lines.accept(Component.translatable("item.jaymospowers.ommers_cutting.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
		}
	}
}
