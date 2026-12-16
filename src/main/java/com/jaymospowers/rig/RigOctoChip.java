package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * When a Rig stops obeying its wearer (Andy's nanite suit picks c3, c4, 2026-12-16).
 * <ul>
 * <li><b>The control chip</b> (c4): every Octo Core carries one, fitted at the Rig Forge (built with it; a refit fits a new
 * one). A heavy lightning or electric hit can burn it, rarely: first it crackles for {@link #CRACKLE_TICKS} (stow the arms and
 * it settles), then it burns, and the arms' Mind fights whoever is near, friend or foe, until a Forge refit fits a new one.
 * The wearer's own commands do nothing meanwhile.</li>
 * <li><b>Pairing</b> (c3): a nanite host's swarm got onto someone's Octo Core arms or Rig (a dart, a torn piece; see the
 * nanite side, NanitePairing): for {@link #PAIR_TICKS} the arms or the suit's gauntlets stop obeying their wearer and turn on
 * them, for the host.</li>
 * </ul>
 */
public final class RigOctoChip {
	// ===== the knobs ================================================================================================
	/** A hit this big (half hearts) of the electric kind can burn the chip; lightning always counts as heavy. */
	public static final float HEAVY = 6.0F;
	/** The chance a heavy lightning strike, or a heavy electric hit, starts the chip crackling. */
	public static final float LIGHTNING_CHANCE = 0.25F, ELECTRIC_CHANCE = 0.1F;
	/** How long the chip crackles before it burns (ticks). */
	public static final int CRACKLE_TICKS = 60;
	/** A burnt chip's arms: how often they strike, how hard, how far they reach (blocks). */
	public static final int RAGE_EVERY = 20;
	public static final float RAGE_DAMAGE = 3.0F;
	public static final double RAGE_REACH = 4.5;
	/** Pairing: how long a Rig stays turned (ticks), how often it strikes its own wearer, and how hard. */
	public static final int PAIR_TICKS = 400, PAIR_EVERY = 20;
	public static final float PAIR_DAMAGE = 2.0F;
	// ================================================================================================================

	/** The Octo Core's chip: missing = fitted and whole, true = burnt. */
	public static DataComponentType<Boolean> BURNT;

	/** Wearer -> game time its crackling chip burns. */
	private static final Map<UUID, Long> CRACKLING = new HashMap<>();
	/** Wearer -> who paired their Rig, and until when. */
	private static final Map<UUID, Pair> PAIRED = new HashMap<>();

	private record Pair(UUID owner, long until) {
	}

	private RigOctoChip() {
	}

	static void init() {
		BURNT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("rig_octo_chip_burnt"),
			DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
		ServerTickEvents.END_SERVER_TICK.register(RigOctoChip::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && !blocked) {
				struck(player, source, taken, player.getRandom().nextFloat());
			}
		});
	}

	// ---------------------------------------------------------------- the chip (c4)

	/** Whether {@code core}'s chip is burnt. */
	public static boolean burnt(final ItemStack core) {
		return BURNT != null && !core.isEmpty() && Boolean.TRUE.equals(core.get(BURNT));
	}

	/** Whether {@code player} wears an Octo Core with a burnt chip (both sides). */
	public static boolean burnt(final Player player) {
		return RigOcto.wears(player) && burnt(Rig.core(player));
	}

	/** A new chip in {@code core} (the Rig Forge's refit). */
	public static void fit(final ItemStack core) {
		if (BURNT != null && !core.isEmpty()) {
			core.remove(BURNT);
		}
	}

	/** Whether {@code source} is a lightning or electric hit (lightning, or a damage kind named for sparks, shocks, volts or storms). */
	public static boolean electric(final DamageSource source) {
		if (source.is(DamageTypeTags.IS_LIGHTNING)) {
			return true;
		}
		final String name = source.getMsgId().toLowerCase(java.util.Locale.ROOT);
		return name.contains("electr") || name.contains("shock") || name.contains("spark") || name.contains("volt")
			|| name.contains("tesla") || name.contains("thunder") || name.contains("storm");
	}

	/** {@code player} took {@code damage} from {@code source}; {@code roll} in [0, 1) decides (rarely) whether the chip starts to crackle. */
	public static boolean struck(final ServerPlayer player, final DamageSource source, final float damage, final float roll) {
		if (!RigOcto.wears(player) || burnt(player) || CRACKLING.containsKey(player.getUUID()) || !electric(source)) {
			return false;
		}
		final boolean lightning = source.is(DamageTypeTags.IS_LIGHTNING);
		if (!lightning && damage < HEAVY || roll >= (lightning ? LIGHTNING_CHANCE : ELECTRIC_CHANCE)) {
			return false;
		}
		CRACKLING.put(player.getUUID(), player.level().getGameTime() + CRACKLE_TICKS);
		if (player.connection != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.chip_crackle").withStyle(ChatFormatting.GOLD));
		}
		crackle(player, 1.0F);
		return true;
	}

	/** Whether {@code player}'s chip is crackling. */
	public static boolean crackling(final Player player) {
		return CRACKLING.containsKey(player.getUUID());
	}

	private static void crackle(final ServerPlayer player, final float volume) {
		final ServerLevel level = player.level();
		final Vec3 back = player.position().add(0.0, player.getBbHeight() * 0.7, 0.0).subtract(player.getLookAngle().multiply(0.4, 0.0, 0.4));
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, back.x, back.y, back.z, 6, 0.25, 0.25, 0.25, 0.05);
		level.playSound(null, back.x, back.y, back.z, SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.PLAYERS, volume * 0.6F,
			1.6F + player.getRandom().nextFloat() * 0.4F);
	}

	/** The crackle ran out with the arms still out: the chip burns (public for tests). */
	public static void burn(final ServerPlayer player) {
		CRACKLING.remove(player.getUUID());
		final ItemStack core = Rig.core(player);
		if (BURNT == null || core.isEmpty()) {
			return;
		}
		core.set(BURNT, true);
		final ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 1.4, player.getZ(), 8, 0.3, 0.2, 0.3, 0.01);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8F, 1.4F);
		if (player.connection != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.chip_burnt").withStyle(ChatFormatting.RED));
		}
	}

	// ---------------------------------------------------------------- pairing (c3)

	/**
	 * {@code owner}'s nanites got onto {@code wearer}'s Octo Core arms or Rig: for {@link #PAIR_TICKS} they stop obeying
	 * {@code wearer} and turn on them. False if {@code wearer} wears no Rig (or is the owner).
	 */
	public static boolean pair(final ServerPlayer wearer, final ServerPlayer owner) {
		if (wearer == owner || !Rig.wearsAny(wearer)) {
			return false;
		}
		final boolean fresh = !paired(wearer);
		PAIRED.put(wearer.getUUID(), new Pair(owner.getUUID(), wearer.level().getGameTime() + PAIR_TICKS));
		if (fresh) {
			final ServerLevel level = wearer.level();
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, wearer.getX(), wearer.getY() + 1.2, wearer.getZ(), 14, 0.4, 0.5, 0.4, 0.05);
			level.playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 1.6F);
			if (wearer.connection != null) {
				wearer.sendOverlayMessage(Component.translatable("message.jaymospowers.rig.paired").withStyle(ChatFormatting.LIGHT_PURPLE));
			}
			if (owner.connection != null) {
				owner.sendOverlayMessage(Component.translatable("message.jaymospowers.rig.paired_by", wearer.getDisplayName())
					.withStyle(ChatFormatting.LIGHT_PURPLE));
			}
		}
		return true;
	}

	/** Whether {@code player}'s Rig is turned by someone's nanites now. */
	public static boolean paired(final Player player) {
		final Pair pair = PAIRED.get(player.getUUID());
		return pair != null && player.level().getGameTime() < pair.until();
	}

	/** Whether {@code player}'s Rig won't answer them: a burnt chip, or paired. Their Rig keys do nothing meanwhile. */
	public static boolean disobeys(final Player player) {
		return burnt(player) || paired(player);
	}

	/** Says why the Rig won't answer (a refused key). */
	static void refuse(final ServerPlayer player) {
		player.sendOverlayMessage(Component.translatable(paired(player) ? "message.jaymospowers.rig.paired"
			: "message.jaymospowers.rig_octo.chip_burnt").withStyle(ChatFormatting.RED));
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(final MinecraftServer server) {
		final long now = server.overworld().getGameTime();
		for (Iterator<Map.Entry<UUID, Long>> it = CRACKLING.entrySet().iterator(); it.hasNext();) {
			final Map.Entry<UUID, Long> e = it.next();
			final ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !RigOcto.wears(player)) {
				it.remove();
			} else if (!RigOcto.out(player)) {
				// stowed in time: it settles
				it.remove();
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.chip_settled").withStyle(ChatFormatting.GRAY));
			} else if (player.level().getGameTime() >= e.getValue()) {
				it.remove();
				burn(player);
			} else if (player.level().getGameTime() % 4 == 0) {
				crackle(player, 0.7F);
			}
		}
		PAIRED.entrySet().removeIf(e -> {
			final ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			return player == null || player.level().getGameTime() >= e.getValue().until();
		});
		if (now % 4 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			tickPlayer(player);
		}
	}

	/** A Rig that won't answer its wearer acts on its own (public for tests, which can't join a player to the list). */
	public static void tickPlayer(final ServerPlayer player) {
		if (player.isSpectator() || !player.isAlive()) {
			return;
		}
		final long now = player.level().getGameTime();
		if (paired(player)) {
			final Pair pair = PAIRED.get(player.getUUID());
			if (now % PAIR_EVERY < 4) {
				turnOn(player, player.level().getServer() == null ? null : player.level().getServer().getPlayerList().getPlayer(pair.owner()));
			}
		} else if (burnt(player) && now % RAGE_EVERY < 4) {
			rage(player);
		}
	}

	/** Paired: the arms (or the suit's gauntlets) strike their own wearer, for whoever paired them. */
	static void turnOn(final ServerPlayer player, @Nullable final ServerPlayer owner) {
		if (RigOcto.wears(player)) {
			RigOcto.forceOut(player);
			RigMoves.start(player, RigOcto.MOVE_LANCE);
		}
		final ServerLevel level = player.level();
		final DamageSource source = owner != null ? player.damageSources().playerAttack(owner) : player.damageSources().generic();
		player.setInvulnerableTime(0);
		player.hurtServer(level, source, PAIR_DAMAGE);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1.0, player.getZ(), 4, 0.3, 0.4, 0.3, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.8F, 0.8F);
	}

	/** Burnt: the arms come out by themselves and strike the nearest living thing, friend or foe (never the wearer). */
	static void rage(final ServerPlayer player) {
		if (!RigOcto.wears(player) || RigOctoArms.working(player) == 0) {
			return;
		}
		RigOcto.forceOut(player);
		final LivingEntity target = player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RAGE_REACH),
				e -> e != player && e.isAlive() && !e.isSpectator() && e.distanceToSqr(player) <= RAGE_REACH * RAGE_REACH)
			.stream().min((a, b) -> Double.compare(a.distanceToSqr(player), b.distanceToSqr(player))).orElse(null);
		crackle(player, 0.5F);
		if (target == null) {
			return;
		}
		RigMoves.start(player, RigOcto.MOVE_LANCE);
		RigOctoWield.strike(player, target, RAGE_DAMAGE);
	}

	/** Forgets {@code player} (tests, a death). */
	public static void forget(final UUID player) {
		CRACKLING.remove(player);
		PAIRED.remove(player);
	}
}
