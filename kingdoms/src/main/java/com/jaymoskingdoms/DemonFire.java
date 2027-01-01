package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Warlocks;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Master of the Abyss's fire (Black Panther pick A8, after the mod's own story: "sign and get hellfire power, and reapers
 * hunt you every night until you beat him; refuse, beat him and get a cleaner blue-fire version with no curse"). Only a
 * Warlock whose pact is with him ({@link Demon#ABYSS}) has either.
 * <ul>
 * <li><b>Hellfire</b> ({@link #HELL}): a yes at midnight ({@link MidnightBargain}). Their spells hit {@link #POWER} harder and
 * set what they strike alight. From that night, at every nightfall {@link #REAPERS} of his reapers come up near them and hunt
 * them until dawn, until they beat him on his throne (Jaymo's Powers' {@code ZFighterDemonThrone}, read through
 * {@link PowersCompat#demonLordBeaten}). The fire stays.</li>
 * <li><b>The blue flame</b> ({@link #SOUL}): a no to him at midnight ({@link #REFUSED}), then beating him anyway: the bargain is
 * made without the words, the same fire in blue, and no hunt.</li>
 * </ul>
 * Without Jaymo's Powers there is no throne: no hunt is sent and the blue flame can't be won. {@link #fire} is what the
 * hellfire chains read.
 */
public final class DemonFire {
	// ---- tuning ----
	/** How much harder a fire-bearing Warlock's spells hit, and how long what they strike burns (seconds). */
	static final float POWER = 1.2F;
	static final int BURN_SECONDS = 4;
	/** Reapers sent each nightfall; how far off they come up (blocks); how high or low the scan for ground reaches. */
	static final int REAPERS = 3;
	static final int SPAWN_NEAR = 14, SPAWN_FAR = 22, SPAWN_RISE = 6;
	/** The hours the hunt runs (day time): from nightfall to dawn. */
	static final long NIGHTFALL = 13000L, DAWN = 23000L;
	/** The reapers' health and strength. */
	static final double REAPER_HEALTH = 30.0;
	static final int REAPER_STRENGTH = 1;
	/** The colours: hellfire, the blue flame. */
	static final int HELL_COLOR = 0xFF4A1A, SOUL_COLOR = 0x4FB8E0;
	static final String HELL = "hell", SOUL = "soul";
	static final String REAPER_TAG = "jaymoskingdoms.abyss_reaper";
	static final int TICK_EVERY = 20;

	/** "hell" or "soul" once given; kept through death. */
	static final AttachmentType<String> FIRE = AttachmentRegistry.create(JaymosKingdoms.id("demon_fire"), b -> b.persistent(Codec.STRING).copyOnDeath());
	/** This Warlock said no to the Master of the Abyss at midnight. */
	static final AttachmentType<Boolean> REFUSED = AttachmentRegistry.create(JaymosKingdoms.id("demon_refused"), b -> b.persistent(Codec.BOOL).copyOnDeath());
	/** The last day (overworld) the reapers were sent; whether the hunt's end has been felt. */
	static final AttachmentType<Long> HUNTED = AttachmentRegistry.create(JaymosKingdoms.id("demon_hunted"), b -> b.persistent(Codec.LONG).copyOnDeath());
	static final AttachmentType<Boolean> HUNT_OVER = AttachmentRegistry.create(JaymosKingdoms.id("demon_hunt_over"), b -> b.persistent(Codec.BOOL).copyOnDeath());

	/** The reapers out, by the player they hunt. */
	private static final Map<UUID, List<Mob>> OUT = new HashMap<>();

	private DemonFire() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(DemonFire::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> OUT.clear());
		ServerLivingEntityEvents.AFTER_DAMAGE.register(DemonFire::struck);
	}

	/** "hell", "soul", or "" ({@code player}'s spells carry no fire). The hellfire chains read it. */
	public static String fire(Player player) {
		String f = player.getAttached(FIRE);
		return f == null || Warlocks.demon(player) != Demon.ABYSS ? "" : f;
	}

	/** How much harder {@code player}'s pact spells hit for the fire (1 without it). */
	public static float power(Player player) {
		return fire(player).isEmpty() ? 1.0F : POWER;
	}

	/** The bargain was sealed at midnight: a Warlock of the Abyss takes hellfire. The gift lines for the scene's end. */
	static List<Component> signed(ServerPlayer player) {
		if (Warlocks.demon(player) != Demon.ABYSS) {
			return List.of();
		}
		player.setAttached(FIRE, HELL);
		player.removeAttached(REFUSED);
		List<Component> out = new ArrayList<>();
		out.add(Component.translatable("story.jaymoskingdoms.midnight_bargain.gift.hellfire").withStyle(ChatFormatting.RED));
		if (PowersCompat.demonThrone() && !PowersCompat.demonLordBeaten(player)) {
			out.add(Component.translatable("story.jaymoskingdoms.midnight_bargain.gift.hunted").withStyle(ChatFormatting.DARK_RED));
		}
		return out;
	}

	/** A no at midnight: kept, for a Warlock of the Abyss who goes and beats him anyway. */
	static List<Component> refused(ServerPlayer player) {
		if (Warlocks.demon(player) == Demon.ABYSS && !MidnightBargain.made(player)) {
			player.setAttached(REFUSED, true);
		}
		return List.of();
	}

	// ---- the fire on what they strike ----------------------------------------------------------------------------------

	private static void struck(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
		if (blocked || taken <= 0.0F || !source.is(DamageTypes.INDIRECT_MAGIC) || !(source.getEntity() instanceof ServerPlayer caster) || victim == caster
			|| !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		String f = fire(caster);
		if (f.isEmpty()) {
			return;
		}
		victim.igniteForSeconds(BURN_SECONDS);
		Fx.burst(level, victim.getX(), victim.getY() + victim.getBbHeight() * 0.5, victim.getZ(), f.equals(SOUL) ? SOUL_COLOR : HELL_COLOR, 0.6F, 10,
			victim.getBbWidth() * 0.4, victim.getBbHeight() * 0.3, victim.getBbWidth() * 0.4);
	}

	// ---- the hunt, and the throne ------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % TICK_EVERY != 0) {
			return;
		}
		long clock = server.overworld().getOverworldClockTime();
		long t = Math.floorMod(clock, 24000L), day = Math.floorDiv(clock, 24000L);
		boolean night = t >= NIGHTFALL && t < DAWN;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Classes.is(player, PlayerClass.WARLOCK) || Warlocks.demon(player) != Demon.ABYSS || !PowersCompat.demonThrone()) {
				continue;
			}
			boolean beaten = PowersCompat.demonLordBeaten(player);
			String f = fire(player);
			if (f.isEmpty() && beaten && Boolean.TRUE.equals(player.getAttached(REFUSED)) && !MidnightBargain.made(player)) {
				won(player);
				continue;
			}
			if (!f.equals(HELL)) {
				continue;
			}
			if (beaten) {
				if (!Boolean.TRUE.equals(player.getAttached(HUNT_OVER))) {
					player.setAttached(HUNT_OVER, true);
					player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.demon_fire.hunt_over").withStyle(ChatFormatting.GOLD));
					recall(player);
				}
				continue;
			}
			Long last = player.getAttached(HUNTED);
			if (night && (last == null || last != day) && player.isAlive() && !player.isSpectator() && !player.isCreative()) {
				player.setAttached(HUNTED, day);
				send(player);
			}
		}
		// dawn, a beaten lord or a lost quarry: the reapers go back down
		for (Iterator<Map.Entry<UUID, List<Mob>>> it = OUT.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, List<Mob>> e = it.next();
			ServerPlayer quarry = server.getPlayerList().getPlayer(e.getKey());
			e.getValue().removeIf(mob -> {
				if (mob.isRemoved() || !mob.isAlive()) {
					return true;
				}
				if (!night || quarry == null) {
					sink(mob);
					return true;
				}
				if (quarry.level() == mob.level() && mob.getTarget() != quarry && quarry.isAlive()) {
					mob.setTarget(quarry);
				}
				return false;
			});
			if (e.getValue().isEmpty()) {
				it.remove();
			}
		}
	}

	/** Nightfall: his reapers come up out of the ground round {@code player}. */
	private static void send(ServerPlayer player) {
		ServerLevel level = player.level();
		RandomSource random = level.getRandom();
		List<Mob> out = OUT.computeIfAbsent(player.getUUID(), k -> new ArrayList<>());
		for (int i = 0; i < REAPERS; i++) {
			BlockPos at = ground(level, player, random);
			if (at == null || !(EntityTypes.WITHER_SKELETON.create(level, EntitySpawnReason.EVENT) instanceof Mob mob)) {
				continue;
			}
			mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			if (!level.noCollision(mob)) {
				continue;
			}
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_HOE));
			mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
			mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(REAPER_HEALTH);
			mob.setHealth((float) REAPER_HEALTH);
			mob.addEffect(new MobEffectInstance(MobEffects.STRENGTH, MobEffectInstance.INFINITE_DURATION, REAPER_STRENGTH - 1, false, false));
			mob.setCustomName(Component.translatable("entity.jaymoskingdoms.abyss_reaper"));
			mob.addTag(REAPER_TAG);
			mob.setTarget(player);
			level.addFreshEntity(mob);
			out.add(mob);
			Vec3 feet = mob.position();
			Fx.pool(level, feet.add(0.0, 0.05, 0.0), 0.9F, HELL_COLOR, 30);
			level.sendParticles(Fx.miasma(0x1A0F0A, 1.2F), feet.x, feet.y + 0.8, feet.z, 18, 0.3, 0.8, 0.3, 0.01);
			level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.WITHER_SKELETON_AMBIENT, SoundSource.HOSTILE, 1.0F, 0.6F);
		}
		if (!out.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.demon_fire.hunted").withStyle(ChatFormatting.DARK_RED));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0F, 0.5F);
		}
	}

	/** Open ground {@link #SPAWN_NEAR} to {@link #SPAWN_FAR} blocks from {@code player}, near their height; null if none was found. */
	private static @Nullable BlockPos ground(ServerLevel level, ServerPlayer player, RandomSource random) {
		for (int tries = 0; tries < 8; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double r = SPAWN_NEAR + random.nextDouble() * (SPAWN_FAR - SPAWN_NEAR);
			BlockPos column = BlockPos.containing(player.getX() + Math.cos(angle) * r, player.getY(), player.getZ() + Math.sin(angle) * r);
			if (!Loaded.made(level, column)) {
				continue;
			}
			for (int dy = SPAWN_RISE; dy >= -SPAWN_RISE; dy--) {
				BlockPos pos = column.above(dy);
				if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir() && level.getFluidState(pos.below()).isEmpty()
					&& level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
					return pos;
				}
			}
		}
		return null;
	}

	/** A reaper goes back down into the ground. */
	private static void sink(Mob mob) {
		if (mob.level() instanceof ServerLevel level) {
			Fx.pool(level, mob.position().add(0.0, 0.05, 0.0), 0.8F, HELL_COLOR, 20);
			level.sendParticles(Fx.miasma(0x1A0F0A, 1.0F), mob.getX(), mob.getY() + 0.8, mob.getZ(), 12, 0.3, 0.6, 0.3, 0.01);
		}
		mob.discard();
	}

	/** Every reaper out after {@code player} goes back down. */
	private static void recall(ServerPlayer player) {
		List<Mob> out = OUT.remove(player.getUUID());
		if (out != null) {
			out.stream().filter(m -> !m.isRemoved()).forEach(DemonFire::sink);
		}
	}

	/** One who refused him beat him anyway: the bargain is made without the words, in blue flame. */
	private static void won(ServerPlayer player) {
		player.setAttached(FIRE, SOUL);
		player.removeAttached(REFUSED);
		player.setAttached(MidnightBargain.MADE, true);
		ClassTrees.give(player, PlayerClass.WARLOCK, ClassTrees.XP_DEBT * 3);
		ServerLevel level = player.level();
		Fx.blast(level, player.position().add(0.0, 1.0, 0.0), 1.4F, SOUL_COLOR);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.demon_fire.blue").withStyle(ChatFormatting.AQUA));
	}
}
