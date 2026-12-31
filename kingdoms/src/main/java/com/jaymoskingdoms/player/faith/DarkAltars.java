package com.jaymoskingdoms.player.faith;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Healing;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Karma;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.StoryScenes;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.forms.Lasso;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The dark altar (Andy's pick A10, q68): the Ash Whisperer's altars lie in hidden places, in the caves near grim camps
 * ({@link #raise}, when a camp is founded). Any shrine given to the Ash Whisperer with no sky above it is one. Lead a
 * living captive there on your rope, carry them, or lay them bound beside it, and kneel (the kneel or pray expression on
 * the ] wheel, {@link Crowd#expressed}): a letterbox beat asks whether you give them to the dark, and a shadow takes them
 * (no gore: they are simply gone). It's a murder's blood on your Karma; the Ash Whisperer's sworn win great favour, anyone
 * sworn to a light patron loses as much, and whoever gives gets a dark gift ({@link #gift}).
 */
public final class DarkAltars {
	/** How close to the altar you kneel, and how close the captive must be to it (blocks). */
	static final double KNEEL_REACH = 3.5, CAPTIVE_REACH = 4.5;
	/** Favour won by the Whisperer's sworn and lost by a light patron's, and the blood on your Karma (a murder's, as Justice counts it). */
	static final int FAVOUR = 25;
	static final float BLOOD = 12.0F;
	/** The dark gifts last a day (ticks). */
	static final int GIFT_TICKS = 24000;
	/** How far from a new camp an altar is looked for, and how deep under the ground's top it must lie (blocks). */
	static final int SEEK_NEAR = 10, SEEK_FAR = 40, MIN_DEPTH = 8;

	/** The offer a kneel opened, each player: the altar and who lies on it. */
	private record Offer(BlockPos altar, UUID captive) {
	}

	private static final Map<UUID, Offer> OFFERS = new HashMap<>();

	private DarkAltars() {
	}

	public static void register() {
		StoryScenes.outcome("dark_altar.give", (player, playing) -> {
			give(player);
			return List.of();
		});
		StoryScenes.outcome("dark_altar.spare", (player, playing) -> {
			OFFERS.remove(player.getUUID());
			return List.of();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OFFERS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OFFERS.clear());
	}

	/** Whether the block at {@code pos} is a dark altar: a shrine given to the Ash Whisperer, with no sky above it. */
	static boolean altar(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.is(Healing.SHRINE) && state.getValue(Shrine.DEDICATION).patron() == Patron.ASH_WHISPERER && !level.canSeeSky(pos.above());
	}

	/** (Crowd, the kneel or pray expression) {@code player} knelt: at a dark altar with a captive, the beat begins. */
	public static void knelt(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos altar = nearAltar(level, player);
		if (altar == null || StoryScenes.playing(player)) {
			return;
		}
		LivingEntity captive = captive(level, player, altar);
		if (captive == null) {
			level.playSound(null, altar, SoundEvents.SOUL_ESCAPE.value(), SoundSource.BLOCKS, 0.6F, 0.6F);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.dark_altar.empty"));
			return;
		}
		OFFERS.put(player.getUUID(), new Offer(altar.immutable(), captive.getUUID()));
		Vec3 at = Vec3.atCenterOf(altar);
		if (!StoryScenes.play(player, "dark_altar", at)) {
			// (a game that can't show the film: the offer is made at once)
			give(player);
		}
	}

	private static @Nullable BlockPos nearAltar(ServerLevel level, ServerPlayer player) {
		BlockPos feet = player.blockPosition();
		int r = (int)Math.ceil(KNEEL_REACH);
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-r, -2, -r), feet.offset(r, 2, r))) {
			if (Vec3.atCenterOf(pos).distanceToSqr(player.position()) <= KNEEL_REACH * KNEEL_REACH && altar(level, pos)) {
				return pos.immutable();
			}
		}
		return null;
	}

	/** A living captive {@code player} brought: on their rope, carried, or lying bound beside the altar. Never a player. */
	private static @Nullable LivingEntity captive(ServerLevel level, ServerPlayer player, BlockPos altar) {
		Vec3 at = Vec3.atCenterOf(altar);
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(altar).inflate(CAPTIVE_REACH + 2.0),
			m -> m.isAlive() && Temperaments.humanoid(m))) {
			boolean ours = player.getUUID().equals(Lasso.holderOf(mob));
			boolean brought = ours || PowersCompat.carried(mob) && mob.distanceToSqr(player) <= 9.0
				|| (Lasso.hogtied(mob) || Captives.bound(mob)) && mob.position().distanceToSqr(at) <= CAPTIVE_REACH * CAPTIVE_REACH;
			double d = mob.position().distanceToSqr(at);
			if (brought && d <= (CAPTIVE_REACH + 2.0) * (CAPTIVE_REACH + 2.0) && d < bestDist) {
				best = mob;
				bestDist = d;
			}
		}
		return best;
	}

	/** The shadow takes the captive {@code player} offered. */
	private static void give(ServerPlayer player) {
		Offer offer = OFFERS.remove(player.getUUID());
		if (offer == null) {
			return;
		}
		ServerLevel level = player.level();
		Entity found = level.getEntity(offer.captive());
		if (!(found instanceof LivingEntity captive) || !captive.isAlive() || !altar(level, offer.altar())
			|| captive.position().distanceToSqr(Vec3.atCenterOf(offer.altar())) > 64.0) {
			return;
		}
		Vec3 c = captive.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 40, 0.4, 0.6, 0.4, 0.02);
		level.sendParticles(ParticleTypes.SOUL, c.x, c.y, c.z, 16, 0.3, 0.5, 0.3, 0.03);
		level.playSound(null, captive.getX(), captive.getY(), captive.getZ(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 0.5F, 0.4F);
		level.playSound(null, captive.getX(), captive.getY(), captive.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 1.2F, 0.5F);
		Lasso.letGo(captive);
		// a shadow folds over them, and when it lifts there's no one there
		captive.discard();
		Karma.blood(player, BLOOD, "dark_altar");
		Patron sworn = Patrons.of(player);
		if (sworn == Patron.ASH_WHISPERER) {
			Patrons.gain(player, FAVOUR);
		} else if (sworn != null && Karma.lightGod(sworn)) {
			Patrons.lose(player, FAVOUR);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.dark_altar.forsaken", Patrons.coloured(sworn)));
		}
		Patrons.met(player, Patron.ASH_WHISPERER, offer.altar());
		gift(player, level.getRandom());
	}

	/** The dark gift: one of the Whisperer's three, for a day (eyes for the dark, ash-proof skin, or a cutpurse's hand). */
	private static void gift(ServerPlayer player, RandomSource random) {
		int which = random.nextInt(3);
		switch (which) {
			case 0 -> player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, GIFT_TICKS, 0, false, false, true));
			case 1 -> player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, GIFT_TICKS, 0, false, false, true));
			default -> player.addEffect(new MobEffectInstance(MobEffects.LUCK, GIFT_TICKS, 1, false, false, true));
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.dark_altar.gift." + which));
		player.level().playSound(null, player.blockPosition(), SoundEvents.WITHER_AMBIENT, SoundSource.PLAYERS, 0.3F, 1.8F);
	}

	/**
	 * (GrimSites, a camp founded at {@code centre}) the Ash Whisperer's altar is set in a cave near it: a shrine given to
	 * them on blackstone, with soul candles about it. Nothing if no cave is found in the loaded ground.
	 */
	public static void raise(ServerLevel level, BlockPos centre) {
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < 40; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int reach = SEEK_NEAR + random.nextInt(SEEK_FAR - SEEK_NEAR);
			int x = centre.getX() + (int)Math.round(Math.cos(angle) * reach);
			int z = centre.getZ() + (int)Math.round(Math.sin(angle) * reach);
			// (the 3x3 cave() reads and build() writes, and the blocks next to it that those writes update)
			if (!Loaded.made(level, x - 2, z - 2, x + 2, z + 2)) {
				continue;
			}
			int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z);
			for (int y = top - MIN_DEPTH; y > Math.max(level.getMinY() + 4, top - 48); y--) {
				BlockPos feet = new BlockPos(x, y, z);
				if (cave(level, feet)) {
					build(level, feet, random);
					JaymosKingdoms.LOGGER.info("The Ash Whisperer's altar lies hidden at {}", feet);
					return;
				}
			}
		}
	}

	/** Room for an altar at {@code feet}: solid stone under a 3 by 3 floor, two blocks of air over it, no sky. */
	private static boolean cave(ServerLevel level, BlockPos feet) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos p = feet.offset(dx, 0, dz);
				if (!level.getBlockState(p.below()).isSolidRender() || !level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()
					|| !level.getFluidState(p).isEmpty() || level.canSeeSky(p)) {
					return false;
				}
			}
		}
		return true;
	}

	private static void build(ServerLevel level, BlockPos feet, RandomSource random) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				level.setBlock(feet.offset(dx, -1, dz), (dx == 0 && dz == 0 ? Blocks.CHISELED_POLISHED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE).defaultBlockState(), 2);
			}
		}
		level.setBlock(feet, TempleBuildings.altar(Patron.ASH_WHISPERER), 3);
		BlockState candle = Blocks.DYED_CANDLE.pick(net.minecraft.world.item.DyeColor.BLACK).defaultBlockState().setValue(CandleBlock.CANDLES, 1 + random.nextInt(3)).setValue(CandleBlock.LIT, true);
		for (int[] o : new int[][] {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
			if (random.nextInt(4) != 0) {
				level.setBlock(feet.offset(o[0], 0, o[1]), candle, 2);
			}
		}
	}
}
