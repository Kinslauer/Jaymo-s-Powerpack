package com.jaymospowers.rig;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * (0.11.87) The Mind's scan (level 3; Helm and Core): a sweep round the wearer that, on their screen only, makes hostile
 * mobs and other players glow and marks chests and ores on the HUD for a few seconds (client: {@code RigScanClient}).
 * The Mind sums up what it found, in its own voice, and says what the target (the lock, else the nearest hostile) is
 * weak to. With no power: hold B. With one: the Rig key's Scan.
 * <p>It also weighs what it found and names the heaviest threat ({@link #threat}, rated 1 to {@link #THREAT_MAX} on the HUD).
 * The Helm's <b>sonar</b> ({@link #sonar}, a Rig menu pick) pings the stone for ore only, out to {@link #SONAR_RANGE}, and
 * leaves the creatures a scan lit as they are.
 */
public final class RigScan {
	/** Charge, cooldown (ticks). */
	public static final int SCAN_COST = 80, SCAN_COOLDOWN = 200;
	/** How far it sees creatures, and blocks (a cube this many blocks each way). */
	static final double ENTITY_RANGE = 32.0;
	static final int BLOCK_RANGE = 12;
	/** The most it marks (nearest first). */
	static final int MAX_ENTITIES = 48, MAX_BLOCKS = 96;
	/** The sonar: charge, cooldown (ticks), reach (a cube this many blocks each way), the most ores it marks. */
	public static final int SONAR_COST = 60, SONAR_COOLDOWN = 300;
	static final int SONAR_RANGE = 24, SONAR_MAX = 128;
	/** The threat rating's top, and the weight at which each step past 1 begins (max health + 4x attack + armour). */
	public static final int THREAT_MAX = 5;
	static final double[] THREAT_STEPS = {30.0, 60.0, 120.0, 240.0};

	/** When each player's sonar is ready again (game time). */
	private static final java.util.Map<java.util.UUID, Long> SONAR_READY = new java.util.HashMap<>();

	private record Found(BlockPos pos, int kind, double distance) {
	}

	private RigScan() {
	}

	static void scan(ServerPlayer player, RigActives.State state) {
		if (state.scanCooldown > 0) {
			return;
		}
		if (!Rig.spend(player, SCAN_COST)) {
			RigMind.empty(player);
			return;
		}
		state.scanCooldown = SCAN_COOLDOWN;
		RigMoves.start(player, RigMoves.SCAN);
		ServerLevel level = player.level();

		List<Integer> ids = new ArrayList<>();
		List<Integer> kinds = new ArrayList<>();
		int hostiles = 0, players = 0;
		LivingEntity nearest = null;
		double nearestDistance = Double.MAX_VALUE;
		List<LivingEntity> seen = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(ENTITY_RANGE),
			e -> e != player && e.isAlive() && !e.isSpectator() && (e instanceof Player || e instanceof Enemy));
		seen.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		for (LivingEntity entity : seen) {
			double distance = entity.distanceToSqr(player);
			if (distance > ENTITY_RANGE * ENTITY_RANGE) {
				continue;
			}
			boolean isPlayer = entity instanceof Player;
			if (isPlayer) {
				players++;
			} else {
				hostiles++;
				if (distance < nearestDistance) {
					nearestDistance = distance;
					nearest = entity;
				}
			}
			if (ids.size() < MAX_ENTITIES) {
				ids.add(entity.getId());
				kinds.add(isPlayer ? RigNet.FOUND_PLAYER : RigNet.FOUND_HOSTILE);
			}
		}

		List<Found> found = blocks(level, player.blockPosition(), BLOCK_RANGE, false);
		int chests = 0, ores = 0;
		for (Found f : found) {
			if (f.kind() == RigNet.FOUND_ORE) {
				ores++;
			} else {
				chests++;
			}
		}
		List<Long> blocks = new ArrayList<>();
		for (int i = 0; i < found.size() && i < MAX_BLOCKS; i++) {
			blocks.add(found.get(i).pos().asLong());
			kinds.add(found.get(i).kind());
		}
		// the heaviest threat among the hostiles it saw
		LivingEntity worst = null;
		double worstWeight = 0.0;
		for (LivingEntity entity : seen) {
			if (entity instanceof Enemy && entity.distanceToSqr(player) <= ENTITY_RANGE * ENTITY_RANGE && weight(entity) > worstWeight) {
				worstWeight = weight(entity);
				worst = entity;
			}
		}
		ServerPlayNetworking.send(player, new RigNet.Scan(ids, blocks, kinds, false, worst == null ? -1 : worst.getId(), worst == null ? 0 : rating(worstWeight)));
		// the hostiles it found are tagged: missiles find them and the suit hits them harder ({@link RigStrikes})
		List<Integer> hostile = new ArrayList<>();
		for (int i = 0; i < ids.size(); i++) {
			if (kinds.get(i) == RigNet.FOUND_HOSTILE) {
				hostile.add(ids.get(i));
			}
		}
		RigStrikes.tag(player, hostile);

		// the sweep, on the wearer's screen: a ring of sparks going out, and a low hum everyone near hears
		for (int i = 0; i < 32; i++) {
			double a = i * Math.PI * 2.0 / 32.0;
			level.sendParticles(player, ParticleTypes.ELECTRIC_SPARK, true, false, player.getX() + Math.cos(a) * 1.2, player.getY() + 0.9,
				player.getZ() + Math.sin(a) * 1.2, 0, Math.cos(a), 0.0, Math.sin(a), 0.6);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.5F, 1.8F);

		// the Mind's summary, and the target's weakness
		if (hostiles + players + chests + ores == 0) {
			RigMind.tell(player, Rig.core(player), "scan_none");
		} else {
			RigMind.tell(player, Rig.core(player), "scan", hostiles, players, chests, ores);
		}
		LivingEntity target = RigActives.locked(player);
		if (target == null) {
			target = nearest;
		}
		if (target != null) {
			player.sendSystemMessage(Component.translatable("rig.jaymospowers.scan.weak", target.getDisplayName(), Math.round(target.getHealth()),
				Math.round(target.getMaxHealth()), Component.translatable("rig.jaymospowers.weak." + weakness(target))).withStyle(ChatFormatting.DARK_AQUA));
		}
	}

	/** Chests and ores (or ores only) in a cube {@code range} blocks each way round {@code centre}, nearest first. */
	private static List<Found> blocks(ServerLevel level, BlockPos centre, int range, boolean oresOnly) {
		List<Found> found = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-range, -range, -range), centre.offset(range, range, range))) {
			BlockState block = level.getBlockState(pos);
			if (block.isAir()) {
				continue;
			}
			int kind;
			if (block.is(ConventionalBlockTags.ORES)) {
				kind = RigNet.FOUND_ORE;
			} else if (!oresOnly && (block.is(ConventionalBlockTags.CHESTS) || block.is(ConventionalBlockTags.BARRELS) || block.getBlock() instanceof ShulkerBoxBlock)) {
				kind = RigNet.FOUND_CHEST;
			} else {
				continue;
			}
			found.add(new Found(pos.immutable(), kind, pos.distSqr(centre)));
		}
		found.sort(Comparator.comparingDouble(Found::distance));
		return found;
	}

	/**
	 * The Helm's sonar: a ping through the stone that marks the ores out to {@link #SONAR_RANGE} (Helm and Core). The
	 * creatures a scan lit stay lit.
	 */
	static void sonar(ServerPlayer player) {
		if (!Rig.wears(player, Rig.Piece.HELM) || Rig.core(player).isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig.night_needs"));
			return;
		}
		long now = player.level().getGameTime();
		Long ready = SONAR_READY.get(player.getUUID());
		if (ready != null && now < ready) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig.sonar_wait", (ready - now + 19) / 20));
			return;
		}
		if (!Rig.spend(player, SONAR_COST)) {
			RigMind.empty(player);
			return;
		}
		SONAR_READY.put(player.getUUID(), now + SONAR_COOLDOWN);
		ServerLevel level = player.level();
		List<Found> found = blocks(level, player.blockPosition(), SONAR_RANGE, true);
		List<Long> blocks = new ArrayList<>();
		List<Integer> kinds = new ArrayList<>();
		for (int i = 0; i < found.size() && i < SONAR_MAX; i++) {
			blocks.add(found.get(i).pos().asLong());
			kinds.add(RigNet.FOUND_ORE);
		}
		ServerPlayNetworking.send(player, new RigNet.Scan(List.of(), blocks, kinds, true, -1, 0));
		// the ping: a ring of sparks along the ground going out, and a bright knock everyone near hears
		for (int i = 0; i < 40; i++) {
			double a = i * Math.PI * 2.0 / 40.0;
			level.sendParticles(player, ParticleTypes.ELECTRIC_SPARK, true, false, player.getX() + Math.cos(a) * 0.8, player.getY() + 0.1,
				player.getZ() + Math.sin(a) * 0.8, 0, Math.cos(a), 0.0, Math.sin(a), 0.9);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 2.0F);
		RigMind.tell(player, Rig.core(player), found.isEmpty() ? "sonar_none" : "sonar", found.size());
	}

	static void forget(java.util.UUID id) {
		SONAR_READY.remove(id);
	}

	/** How heavy a threat {@code e} is: its health, four times its blow, and its armour. */
	static double weight(LivingEntity e) {
		double attack = e.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? e.getAttributeValue(Attributes.ATTACK_DAMAGE) : 0.0;
		return e.getMaxHealth() + 4.0 * attack + e.getArmorValue();
	}

	/** A threat's weight as a rating, 1 to {@link #THREAT_MAX}. */
	static int rating(double weight) {
		int r = 1;
		for (double step : THREAT_STEPS) {
			if (weight >= step) {
				r++;
			}
		}
		return Math.min(THREAT_MAX, r);
	}

	/** What the Mind says {@code target} is weak to (lang {@code rig.jaymospowers.weak.<it>}). */
	static String weakness(LivingEntity target) {
		if (target instanceof Player) {
			return "player";
		}
		if (target instanceof Creeper) {
			return "creeper";
		}
		if (target instanceof Enderman) {
			return "water";
		}
		EntityType<?> type = target.getType();
		if (is(type, EntityTypeTags.SENSITIVE_TO_SMITE)) {
			return "smite";
		}
		if (is(type, EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)) {
			return "bane";
		}
		if (is(type, EntityTypeTags.FREEZE_HURTS_EXTRA_TYPES)) {
			return "freeze";
		}
		if (is(type, EntityTypeTags.SENSITIVE_TO_IMPALING)) {
			return "impaling";
		}
		if (is(type, EntityTypeTags.ILLAGER)) {
			return "illager";
		}
		return "none";
	}

	private static boolean is(@Nullable EntityType<?> type, TagKey<EntityType<?>> tag) {
		return type != null && type.builtInRegistryHolder().is(tag);
	}
}
