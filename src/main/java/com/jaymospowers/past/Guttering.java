package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.aether.sky.SkyPockets;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.chrono.future.Future;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Guttering (Andy's picks, 2026-12-29): where whoever's put out by one of the Farwatch's snuffers goes ({@link Snuffer}). They wake among the
 * wreckage of worlds that fell ({@link GutterLand}), with something huge eating its way through ({@link WorldMoth}). What's been put out before
 * is there too. A player has to find the way out: the one candle still burning, far off across the plates. Nothing is lost there: whoever falls,
 * or is beaten, comes to where they last stood, and the third time one of the Farwatch walks them out.
 */
public final class Guttering {
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("guttering"));
	// ---- tuning ----
	/** Every visit has ground of its own, this far apart (blocks). */
	static final int PIECE = 2048;
	/** Every visit's ground is south of this; north of it is {@link #edge the edge}. */
	public static final int EDGE = -PIECE;
	/** How far off the candle is, least and most, and the moth, as you wake (blocks). */
	private static final double OFF_LEAST = 130.0, OFF_MOST = 180.0, BEHIND = 75.0, OUT = 2.6;
	/** How long it can take to get you there and the moth waits (ticks), how light you are there, and how often it's found you before you're fetched. */
	private static final int LATEST = 400, MOTH_WAITS = 200, FETCHED = 3;
	private static final double LIGHTER = -0.45, HIGHER = 0.1;
	/** The most of what's been put out that's remembered, and how many of them are about at a time. */
	private static final int KNOWN = 40, ABOUT = 5;
	private static final Identifier LIGHT = JaymosPowers.id("guttering");
	private static final String TAG = "jaymospowers_guttering";

	/** On a player who's there: where they were put out. */
	public static final AttachmentType<Future.Return> LEFT = AttachmentRegistry.create(JaymosPowers.id("guttering_left"), b -> b.persistent(Future.Return.CODEC).copyOnDeath());
	/** On its level: who's been put out, the last ones, and how many visits there have been. */
	public static final AttachmentType<List<CompoundTag>> PUT_OUT = AttachmentRegistry.create(JaymosPowers.id("guttering_put_out"), b -> b.persistent(CompoundTag.CODEC.listOf()));
	public static final AttachmentType<Integer> VISITS = AttachmentRegistry.create(JaymosPowers.id("guttering_visits"), b -> b.persistent(Codec.INT));

	private static final class Visit {
		final BlockPos from, candle;
		final int began;
		boolean there;
		int came, found;
		Vec3 stood;
		@Nullable WorldMoth moth;
		final List<Mob> about = new ArrayList<>();

		Visit(BlockPos from, BlockPos candle, int began) {
			this.from = from;
			this.candle = candle;
			this.began = began;
			this.stood = Vec3.atBottomCenterOf(from);
		}
	}

	private static final Map<UUID, Visit> IN = new HashMap<>();

	private Guttering() {
	}

	static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("guttering"), GutterLand.CODEC);
		WorldMoth.init();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> IN.clear());
		ServerLivingEntityEvents.ALLOW_DEATH.register(PastVisits.FIRST, (entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer player)) {
				return true;
			}
			if (in(player) && !edge(player)) {
				player.setHealth(player.getMaxHealth() * 0.6F);
				player.clearFire();
				found(player);
				return false;
			}
			if (Snuffer.puts(source.getEntity(), player)) {
				return !sends(player);
			}
			return true;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("guttering")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> sends(c.getSource().getPlayerOrException()) ? 1 : 0)
			.then(Commands.literal("out").executes(c -> {
				out(c.getSource().getPlayerOrException(), "out");
				return 1;
			}))));
	}

	public static boolean in(ServerPlayer player) {
		return player.level().dimension() == LEVEL;
	}

	/**
	 * Whether {@code player} is on its edge, which somebody else has the keeping of (Jaymo's Kingdoms, where the Spared's prison hangs): no candle,
	 * no moth, and nothing here has a say in what becomes of them.
	 */
	static boolean edge(ServerPlayer player) {
		return in(player) && player.getZ() < EDGE;
	}

	// ---------------------------------------------------------------- put out

	/** {@code mob} is put out: gone from where it was, and to be met there. */
	static void sends(ServerLevel level, Mob mob) {
		ServerLevel there = level.getServer().getLevel(LEVEL);
		mob.stopRiding();
		mob.ejectPassengers();
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		if (there != null && mob.saveAsPassenger(out)) {
			List<CompoundTag> all = new ArrayList<>(there.getAttachedOrElse(PUT_OUT, List.of()));
			all.add(out.buildResult());
			while (all.size() > KNOWN) {
				all.removeFirst();
			}
			there.setAttached(PUT_OUT, List.copyOf(all));
		}
		mob.discard();
	}

	/** {@code player} is put out. False if they can't be (there's no such place). */
	public static boolean sends(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerLevel there = server.getLevel(LEVEL);
		if (there == null || in(player) || IN.containsKey(player.getUUID()) || PastVisits.in(player)) {
			return false;
		}
		player.setAttached(LEFT, new Future.Return(player.level().dimension(), player.position(), player.getYRot(), player.getXRot()));
		player.setHealth(Math.max(player.getHealth(), player.getMaxHealth() * 0.6F));
		player.clearFire();
		player.stopRiding();
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0, false, false, false));
		player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 80, 4, false, false, false));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CANDLE_EXTINGUISH, SoundSource.PLAYERS, 2.0F, 0.5F);
		begins(there, player);
		return true;
	}

	private static void begins(ServerLevel there, ServerPlayer player) {
		int visit = there.getAttachedOrElse(VISITS, 0);
		there.setAttached(VISITS, visit + 1);
		// (out along one row and back along the next, never two in one place)
		int x = (visit % 1000 - 500) * PIECE, z = visit / 1000 * PIECE;
		double a = player.getRandom().nextDouble() * Math.PI * 2.0, off = Mth.lerp(player.getRandom().nextDouble(), OFF_LEAST, OFF_MOST);
		BlockPos from = GutterLand.near(x, z), candle = GutterLand.near(Mth.floor(from.getX() + Math.cos(a) * off), Mth.floor(from.getZ() + Math.sin(a) * off));
		IN.put(player.getUUID(), new Visit(from, candle, there.getServer().getTickCount()));
	}

	// ---------------------------------------------------------------- there

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		ServerLevel there = server.getLevel(LEVEL);
		if (there == null) {
			return;
		}
		for (ServerPlayer player : List.copyOf(there.players())) {
			if (!IN.containsKey(player.getUUID()) && !edge(player)) {
				// (they were there when the server stopped)
				begins(there, player);
			}
		}
		for (UUID id : List.copyOf(IN.keySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			Visit visit = IN.get(id);
			if (player == null || visit.there && !in(player)) {
				ends(visit);
				IN.remove(id);
				if (player != null) {
					light(player, false);
					player.removeAttached(LEFT);
				}
			} else if (!visit.there) {
				arrives(there, player, visit, now);
			} else {
				goes(there, player, visit, now);
			}
		}
	}

	private static void arrives(ServerLevel there, ServerPlayer player, Visit visit, int now) {
		BlockPos at = visit.from;
		if ((now - visit.began) % 20 == 0) {
			there.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(at), 3);
			there.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(visit.candle), 1);
		}
		boolean made = Loaded.made(there, at.getX() - 16, at.getZ() - 16, at.getX() + 16, at.getZ() + 16) && Loaded.made(there, visit.candle);
		if (!made && now - visit.began < LATEST || !player.isAlive()) {
			return;
		}
		// the one candle
		BlockPos.betweenClosed(visit.candle.offset(-1, 0, -1), visit.candle.offset(1, 3, 1)).forEach(pos -> there.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
		there.setBlock(visit.candle, Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
		there.setBlock(visit.candle.above(), Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.LIT, true).setValue(CandleBlock.CANDLES, 1), Block.UPDATE_CLIENTS);
		visit.there = true;
		visit.came = now;
		player.teleportTo(there, visit.stood.x, visit.stood.y, visit.stood.z, Set.of(), player.getYRot(), 0.0F, true);
		player.resetFallDistance();
		light(player, true);
		there.playSound(null, at, SoundEvents.CANDLE_EXTINGUISH, SoundSource.AMBIENT, 1.5F, 0.4F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.guttering.wake").withStyle(ChatFormatting.GRAY));
	}

	private static void goes(ServerLevel there, ServerPlayer player, Visit visit, int now) {
		if (player.onGround()) {
			visit.stood = player.position();
		}
		if (player.getY() < there.getMinY() + 4) {
			player.hurtServer(there, there.damageSources().fall(), 4.0F);
			if (in(player) && player.getY() < there.getMinY() + 4) {
				found(player);
			}
			return;
		}
		light(player, true);
		Vec3 candle = Vec3.atBottomCenterOf(visit.candle);
		if (player.position().distanceTo(candle) < OUT) {
			out(player, "out");
			return;
		}
		if (now % 10 == 0) {
			for (int up = 2; up < 60; up += 3) {
				there.sendParticles(player, ParticleTypes.END_ROD, true, true, candle.x, candle.y + up, candle.z, 1, 0.05, 0.6, 0.05, 0.0);
			}
		}
		if (now % 40 == 0 && now - visit.came > 80) {
			double dx = candle.x - player.getX(), dz = candle.z - player.getZ();
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.guttering.way", Component.translatable("message.jaymospowers.guttering.way."
				+ Math.floorMod((int) Math.round(Math.atan2(dx, -dz) / (Math.PI / 4.0)), 8))).withStyle(ChatFormatting.GRAY));
		}
		if (visit.moth == null && now - visit.came > MOTH_WAITS) {
			visit.moth = moth(there, player, candle);
		}
		if (visit.moth != null && !player.isSpectator()) {
			visit.moth.after(there, player);
		}
		if (now % 100 == 0) {
			about(there, player, visit, candle);
		}
	}

	private static @Nullable WorldMoth moth(ServerLevel there, ServerPlayer player, Vec3 candle) {
		Vec3 back = player.position().subtract(candle).multiply(1.0, 0.0, 1.0).normalize().scale(BEHIND);
		WorldMoth moth = new WorldMoth(WorldMoth.TYPE, there);
		moth.snapTo(player.getX() + back.x, player.getY() + 6.0, player.getZ() + back.z, 0.0F, 0.0F);
		there.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_NEARBY_CLOSEST, SoundSource.HOSTILE, 2.0F, 0.5F);
		return there.addFreshEntity(moth) ? moth : null;
	}

	/** Some of those who were put out before stand about on the way. */
	private static void about(ServerLevel there, ServerPlayer player, Visit visit, Vec3 candle) {
		visit.about.removeIf(mob -> mob.isRemoved() || !mob.isAlive() || mob.distanceTo(player) > 90.0);
		List<CompoundTag> all = there.getAttachedOrElse(PUT_OUT, List.of());
		if (all.isEmpty() || visit.about.size() >= Math.min(ABOUT, all.size())) {
			return;
		}
		Vec3 way = candle.subtract(player.position()).multiply(1.0, 0.0, 1.0);
		Vec3 at = player.position().add(way.normalize().scale(Math.min(way.length(), 34.0))).add(player.getRandom().nextGaussian() * 12.0, 0.0, player.getRandom().nextGaussian() * 12.0);
		BlockPos on = GutterLand.near(Mth.floor(at.x), Mth.floor(at.z));
		if (!Loaded.made(there, on) || there.getBlockState(on.below()).isAir()) {
			return;
		}
		Entity one = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, there.registryAccess(), all.get(player.getRandom().nextInt(all.size()))), there,
			EntitySpawnReason.LOAD, e -> {
				e.setUUID(UUID.randomUUID());
				e.snapTo(on.getX() + 0.5, on.getY(), on.getZ() + 0.5, player.getRandom().nextFloat() * 360.0F, 0.0F);
				return e;
			});
		if (one instanceof Mob mob) {
			mob.addTag(TAG);
			for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
				mob.setDropChance(slot, 0.0F);
			}
			mob.setHealth(mob.getMaxHealth() * 0.5F);
			if (there.addFreshEntity(mob)) {
				mob.setTarget(player);
				visit.about.add(mob);
			}
		}
	}

	/** You're light there. */
	private static void light(LivingEntity player, boolean there) {
		SkyPockets.set(player, Attributes.GRAVITY, LIGHT, there ? LIGHTER : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		SkyPockets.set(player, Attributes.JUMP_STRENGTH, LIGHT, there ? HIGHER : 0.0, AttributeModifier.Operation.ADD_VALUE);
		SkyPockets.set(player, Attributes.SAFE_FALL_DISTANCE, LIGHT, there ? 12.0 : 0.0, AttributeModifier.Operation.ADD_VALUE);
	}

	/** {@code player} fell off, or was beaten: back to where they last stood, with the moth a way off again; the third time, they're fetched. */
	private static void found(ServerPlayer player) {
		Visit visit = IN.get(player.getUUID());
		if (visit == null) {
			return;
		}
		if (++visit.found >= FETCHED) {
			out(player, "fetched");
			return;
		}
		ServerLevel there = player.level();
		Vec3 at = visit.stood;
		if (there.getBlockState(BlockPos.containing(at).below()).isAir()) {
			at = Vec3.atBottomCenterOf(GutterLand.near(Mth.floor(at.x), Mth.floor(at.z)));
			if (there.getBlockState(BlockPos.containing(at).below()).isAir()) {
				// (eaten)
				there.setBlockAndUpdate(BlockPos.containing(at).below(), Blocks.END_STONE.defaultBlockState());
			}
		}
		if (visit.moth != null) {
			visit.moth.discard();
			visit.moth = null;
			visit.came = there.getServer().getTickCount();
		}
		player.setDeltaMovement(Vec3.ZERO);
		player.teleportTo(there, at.x, at.y, at.z, Set.of(), player.getYRot(), 0.0F, true);
		player.resetFallDistance();
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, false, false));
	}

	/** {@code player} is out of it, where they were put out. */
	static void out(ServerPlayer player, String how) {
		if (!in(player)) {
			return;
		}
		Visit visit = IN.remove(player.getUUID());
		if (visit != null) {
			ends(visit);
		}
		MinecraftServer server = player.level().getServer();
		Future.Return left = player.getAttached(LEFT);
		ServerLevel to = left == null ? null : server.getLevel(left.dimension());
		Vec3 at = left == null ? null : left.pos();
		if (to == null || PastVisits.gone(to.dimension()) || to.dimension() == LEVEL) {
			to = server.overworld();
			at = Vec3.atBottomCenterOf(to.getRespawnData().pos());
		}
		player.removeAttached(LEFT);
		light(player, false);
		player.setDeltaMovement(Vec3.ZERO);
		player.teleportTo(to, at.x, at.y, at.z, Set.of(), player.getYRot(), 0.0F, true);
		player.resetFallDistance();
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, false, false));
		to.playSound(null, at.x, at.y, at.z, SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 1.0F, 0.7F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.guttering." + how).withStyle(ChatFormatting.GRAY));
	}

	private static void ends(Visit visit) {
		if (visit.moth != null) {
			visit.moth.discard();
		}
		visit.about.forEach(Entity::discard);
	}
}
