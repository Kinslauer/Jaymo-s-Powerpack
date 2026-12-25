package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Brightness;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The ancestral dream (Andy's Black Panther pick D3: "part of our awakening dreams"), a third kind of {@link DreamCall}. Eat a
 * spirit bloom ({@link #BLOOM}) and go to bed the same night: as sleep takes you the view lifts as in any call, and you start
 * up into a mirage of the spirit savanna built round where you lie (Andy, 2026-12-01: "Mirage round the bed"): acacias, an
 * oasis and crystal spires, all display shapes ({@link #MIRAGE_TAG}), no block of the world changed. The Green Huntsman sets
 * the trial: spirit panthers ({@link SpiritPanther}) come out of the grass at you in {@link #WAVES} waves, the last one great.
 * <ul>
 * <li>Put the last of them down within {@link #TRIAL_TICKS}: you are found worthy. A powerless dreamer wakes their power
 * ({@link Powers#awaken}); everyone gets the Huntsman's tread ({@link #TREAD_TICKS} of speed, night eyes and a light step).</li>
 * <li>A blow that would leave you at {@link #WAKE_HEALTH} or less, or the time running out, wakes you with nothing: the
 * dream never kills.</li>
 * <li>Eat a bloom again inside it and you wake where you lay, the trial left.</li>
 * </ul>
 * Blooms are found in the grass of the savannas ({@link #BLOOM_CHANCE} a tuft broken there).
 */
public final class AncestralDream {
	// ---- tuning ----
	/** Ticks asleep before the call comes, and how long the view lifts first. */
	static final int ASLEEP_TICKS = 20, PAN_TICKS = 40;
	/** The trial: how long you have, the panthers in each wave, the wait between waves (ticks). */
	static final int TRIAL_TICKS = 20 * 120, BETWEEN_WAVES = 60;
	static final int[] WAVES = {2, 3, 1};
	/** The mirage's reach round the bed (blocks), and how far off the panthers come out of it. */
	static final double MIRAGE = 9.0, PANTHERS_FROM = 8.0;
	/** A blow that would leave the dreamer this low or lower wakes them instead. */
	static final float WAKE_HEALTH = 4.0F;
	/** The Huntsman's tread: how long (ticks: a day). */
	static final int TREAD_TICKS = 24000;
	/** A tuft of grass broken in a savanna gives up a bloom this often. */
	static final float BLOOM_CHANCE = 0.03F;
	static final int GOLD = 0xE8C060, SPIRIT = 0xA8D8FF;
	public static final String MIRAGE_TAG = "jaymospowers.dream_mirage";

	/** The night (day number) a bloom was eaten for; the dream comes if they sleep that night. */
	public static final AttachmentType<Long> BLOOMED = AttachmentRegistry.create(JaymosPowers.id("spirit_bloom_night"),
		builder -> builder.persistent(Codec.LONG));

	public static Item BLOOM;

	private static final class Dream {
		final ServerLevel level;
		final Vec3 bed;
		final long panUntil;
		boolean inside;
		long ends, nextWave;
		int wave;
		final List<Entity> mirage = new ArrayList<>();
		final List<SpiritPanther> panthers = new ArrayList<>();

		Dream(ServerLevel level, Vec3 bed, long panUntil) {
			this.level = level;
			this.bed = bed;
			this.panUntil = panUntil;
		}
	}

	private static final Map<UUID, Dream> DREAMS = new HashMap<>();

	private AncestralDream() {
	}

	public static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("spirit_bloom"));
		BLOOM = Registry.register(BuiltInRegistries.ITEM, key, new Bloom(new Item.Properties().setId(key)
			.food(new FoodProperties(1, 0.6F, true))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> output.accept(BLOOM));
		SpiritPanther.init();
		ServerTickEvents.END_SERVER_TICK.register(AncestralDream::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			DREAMS.values().forEach(AncestralDream::clear);
			DREAMS.clear();
		});
		// the dream never kills
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player && DREAMS.get(player.getUUID()) instanceof Dream d && d.inside
				&& player.getHealth() - amount <= WAKE_HEALTH) {
				wake(player, d, false, "message.jaymospowers.ancestral.felled");
				return false;
			}
			return true;
		});
		// a mirage or a panther left from before a restart goes
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if ((entity.entityTags().contains(MIRAGE_TAG) || entity instanceof SpiritPanther) && !owned(entity)) {
				entity.discard();
			}
		});
		// blooms in the savanna grass
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel server && !player.isCreative() && (state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS))
				&& level.getBiome(pos).is(BiomeTags.IS_SAVANNA) && level.getRandom().nextFloat() < BLOOM_CHANCE) {
				ItemEntity drop = new ItemEntity(server, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(BLOOM));
				drop.setDefaultPickUpDelay();
				server.addFreshEntity(drop);
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("powerdebug")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("dream").then(Commands.literal("ancestral").executes(c -> {
				// the dream now, awake or not (for testing)
				ServerPlayer player = c.getSource().getPlayerOrException();
				Dream d = new Dream(player.level(), player.position(), player.level().getGameTime());
				DREAMS.put(player.getUUID(), d);
				c.getSource().sendSuccess(() -> Component.literal("The ancestral dream comes."), false);
				return 1;
			})))));
	}

	private static boolean owned(Entity e) {
		for (Dream d : DREAMS.values()) {
			if (d.mirage.contains(e) || d.panthers.contains(e)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code player} is in, or about to go into, an ancestral dream (the other calls leave them be). */
	public static boolean dreaming(ServerPlayer player) {
		return DREAMS.containsKey(player.getUUID());
	}

	/** Whether {@code player} ate a bloom for tonight. */
	public static boolean readied(ServerPlayer player) {
		Long night = player.getAttached(BLOOMED);
		return night != null && night == night(player.level());
	}

	private static long night(ServerLevel level) {
		// a night is counted from the noon before it, so a bloom eaten in the evening and slept on after midnight still counts
		return (level.getOverworldClockTime() + 12000L) / 24000L;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!DREAMS.containsKey(player.getUUID()) && player.isSleeping() && player.getSleepTimer() >= ASLEEP_TICKS && readied(player)) {
				player.removeAttached(BLOOMED);
				DREAMS.put(player.getUUID(), new Dream(player.level(), player.position(), player.level().getGameTime() + PAN_TICKS));
				ServerPlayNetworking.send(player, new DreamCall.Dream(DreamCall.ANCESTRAL, DreamCall.PAN, PAN_TICKS));
			}
		}
		// walks a copy: step() can wake() a dreamer whose trial ran out, and wake() takes them out of DREAMS
		for (Map.Entry<UUID, Dream> e : new ArrayList<>(DREAMS.entrySet())) {
			Dream d = e.getValue();
			if (DREAMS.get(e.getKey()) != d) {
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !player.isAlive() || player.level() != d.level) {
				clear(d);
				DREAMS.remove(e.getKey(), d);
				continue;
			}
			if (!step(player, d)) {
				DREAMS.remove(e.getKey(), d);
			}
		}
	}

	/** One tick of a dream; false when it's over. */
	private static boolean step(ServerPlayer player, Dream d) {
		ServerLevel level = d.level;
		long now = level.getGameTime();
		if (!d.inside) {
			if (now < d.panUntil) {
				return true;
			}
			enter(player, d);
			return true;
		}
		if (d.panthers.isEmpty() || d.panthers.stream().noneMatch(LivingEntity::isAlive)) {
			d.panthers.clear();
			if (d.wave >= WAVES.length) {
				worthy(player, d);
				return false;
			}
			if (d.nextWave == 0L) {
				d.nextWave = now + (d.wave == 0 ? 20 : BETWEEN_WAVES);
			} else if (now >= d.nextWave) {
				d.nextWave = 0L;
				wave(player, d);
			}
		} else {
			for (SpiritPanther p : d.panthers) {
				if (p.isAlive()) {
					p.setTarget(player);
				}
			}
		}
		if (now % 10 == 0) {
			level.sendParticles(MagicFx.mote(GOLD, 0.6F), d.bed.x, d.bed.y + 1.5, d.bed.z, 6, MIRAGE * 0.5, 1.0, MIRAGE * 0.5, 0.0);
		}
		if (now >= d.ends) {
			wake(player, d, false, "message.jaymospowers.ancestral.faded");
			return false;
		}
		return true;
	}

	/** Into the dream: the dreamer starts up into the savanna. */
	private static void enter(ServerPlayer player, Dream d) {
		ServerLevel level = d.level;
		d.inside = true;
		d.ends = level.getGameTime() + TRIAL_TICKS;
		if (player.isSleeping()) {
			player.stopSleeping();
		}
		ServerPlayNetworking.send(player, new DreamCall.Dream(DreamCall.NONE, DreamCall.INSIDE, 0));
		mirage(level, d);
		player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, TRIAL_TICKS, 0, false, false));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.5F);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.ancestral.enter").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
	}

	/** The spirit savanna round the bed: acacias, an oasis, crystal spires. Display shapes only. */
	private static void mirage(ServerLevel level, Dream d) {
		RandomSource random = level.getRandom();
		Vec3 c = d.bed;
		for (int i = 0; i < 4; i++) {
			double a = Math.PI * 0.5 * i + random.nextDouble() * 0.8;
			Vec3 at = c.add(Math.cos(a) * MIRAGE, 0.0, Math.sin(a) * MIRAGE);
			// an acacia: a leaning trunk and a flat crown
			shape(level, d, at, Blocks.ACACIA_LOG.defaultBlockState(), new Vector3f(0.6F, 4.5F, 0.6F), new Quaternionf().rotateZ(0.15F), false);
			shape(level, d, at.add(0.6, 4.4, 0.0), Blocks.ACACIA_LEAVES.defaultBlockState(), new Vector3f(4.5F, 1.0F, 4.0F), null, false);
		}
		for (int i = 0; i < 3; i++) {
			double a = Math.PI * 2.0 * i / 3.0 + 0.7;
			Vec3 at = c.add(Math.cos(a) * (MIRAGE - 2.5), 0.0, Math.sin(a) * (MIRAGE - 2.5));
			// a crystal spire, glowing
			shape(level, d, at, Blocks.AMETHYST_BLOCK.defaultBlockState(), new Vector3f(0.9F, 3.5F + random.nextFloat() * 2.0F, 0.9F),
				new Quaternionf().rotateY(random.nextFloat()).rotateX(0.1F), true);
		}
		// the oasis: a pool ringed in sand, off to one side
		Vec3 pool = c.add(MIRAGE * 0.55, 0.0, -MIRAGE * 0.35);
		shape(level, d, pool.add(-0.5, 0.0, -0.5), Blocks.SAND.defaultBlockState(), new Vector3f(5.0F, 0.06F, 4.0F), null, false);
		shape(level, d, pool, Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState(), new Vector3f(3.6F, 0.08F, 2.6F), null, true);
	}

	/** One display shape, its corner at {@code at}, sized and turned as given. */
	private static void shape(ServerLevel level, Dream d, Vec3 at, BlockState state, Vector3f size, Quaternionf turn, boolean glow) {
		Display.BlockDisplay shape = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		shape.setBlockState(state);
		shape.setTransformation(new Transformation(new Vector3f(-size.x * 0.5F, 0.0F, -size.z * 0.5F), turn, size, null));
		if (glow) {
			shape.setBrightnessOverride(Brightness.FULL_BRIGHT);
		}
		shape.setPos(at.x, at.y, at.z);
		shape.addTag(MIRAGE_TAG);
		level.addFreshEntity(shape);
		d.mirage.add(shape);
	}

	/** The next wave comes out of the grass at the edge of the mirage. */
	private static void wave(ServerPlayer player, Dream d) {
		ServerLevel level = d.level;
		int count = WAVES[d.wave];
		boolean great = d.wave == WAVES.length - 1;
		d.wave++;
		for (int i = 0; i < count; i++) {
			SpiritPanther p = SpiritPanther.TYPE.create(level, EntitySpawnReason.EVENT);
			if (p == null) {
				continue;
			}
			double a = level.getRandom().nextDouble() * Math.PI * 2.0;
			p.snapTo(d.bed.x + Math.cos(a) * PANTHERS_FROM, d.bed.y, d.bed.z + Math.sin(a) * PANTHERS_FROM, (float) Math.toDegrees(a) + 90.0F, 0.0F);
			p.setGreat(great);
			p.setTarget(player);
			level.addFreshEntity(p);
			d.panthers.add(p);
			MagicFx.blast(level, p.getX(), p.getY() + 0.6, p.getZ(), 1.0F, SPIRIT);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), great ? SoundEvents.RAVAGER_ROAR : SoundEvents.OCELOT_AMBIENT,
			SoundSource.HOSTILE, 1.0F, great ? 1.4F : 0.5F);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.ancestral.wave." + d.wave).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
	}

	/** Found worthy. */
	private static void worthy(ServerPlayer player, Dream d) {
		clear(d);
		player.removeEffect(MobEffects.NIGHT_VISION);
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, TREAD_TICKS, 0));
		player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, TREAD_TICKS, 0));
		player.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, TREAD_TICKS, 0));
		ServerLevel level = d.level;
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), 4.0F, GOLD);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8F, 1.0F);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.ancestral.worthy").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
		if (Powers.of(player) == null) {
			Powers.awaken(player);
		}
	}

	/** Woken with nothing. */
	private static void wake(ServerPlayer player, Dream d, boolean quiet, String key) {
		clear(d);
		DREAMS.remove(player.getUUID());
		player.removeEffect(MobEffects.NIGHT_VISION);
		ServerPlayNetworking.send(player, new DreamCall.Dream(DreamCall.NONE, DreamCall.INSIDE, 0));
		if (!quiet) {
			player.sendSystemMessage(Component.translatable(key).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			d.level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 0.5F);
		}
	}

	private static void clear(Dream d) {
		d.mirage.forEach(Entity::discard);
		d.mirage.clear();
		for (SpiritPanther p : d.panthers) {
			if (p.isAlive()) {
				d.level.sendParticles(MagicFx.mote(SPIRIT, 1.0F), p.getX(), p.getY() + 0.5, p.getZ(), 10, 0.4, 0.3, 0.4, 0.02);
			}
			p.discard();
		}
		d.panthers.clear();
	}

	/** The spirit bloom: eaten for tonight's dream, or inside it to wake. */
	public static final class Bloom extends Item {
		Bloom(Properties properties) {
			super(properties);
		}

		@Override
		public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
			if (entity instanceof ServerPlayer player) {
				Dream d = DREAMS.get(player.getUUID());
				if (d != null) {
					wake(player, d, false, "message.jaymospowers.ancestral.woke");
				} else if (HeavyBlood.is(player)) {
					// (no dream comes to a blood that takes no power, the Solmeri's: the bloom is left uneaten)
					HeavyBlood.tell(player);
					return stack;
				} else {
					player.setAttached(BLOOMED, night(player.level()));
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.ancestral.eaten").withStyle(ChatFormatting.GOLD));
				}
			}
			return super.finishUsingItem(stack, level, entity);
		}
	}
}
