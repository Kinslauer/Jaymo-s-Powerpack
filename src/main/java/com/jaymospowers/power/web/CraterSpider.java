package com.jaymospowers.power.web;

import com.jaymospowers.core.AwakeningDeeds;
import com.jaymospowers.core.Powers;
import com.jaymospowers.tinkering.Tinkering;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.spider.CaveSpider;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A crater spider: a cave spider shut in a glass jar (glass or glass panes on its four sides and below, open at the lid)
 * that is fed a lump of meteoric iron through the lid (the lump used on it). It stays a cave spider underneath, marked with
 * {@link #TAG} and a name. Its bite wakes a Web Slinger in the making ({@link AwakeningDeeds#wake}); anyone else is only
 * poisoned and sickened ({@link #POISON_TICKS}, {@link #NAUSEA_TICKS}).
 * <p>(Black Panther port, row C7) <b>Wild ones:</b> the star iron a fallen star leaves soaks into the caves under it. Every
 * fallen star is remembered ({@link #STARS}); now and then ({@link #WILD_CHANCE} each {@link #WILD_EVERY} ticks) a player in
 * the dark underground within {@link #WILD_NEAR} of one meets a crater spider that came to it on its own: a cave spider
 * with the same mark, out of sight a little way off. Never more than one about a player at once.
 */
public final class CraterSpider {
	public static final String TAG = "jaymospowers_crater_spider";
	public static final int POISON_TICKS = 200;
	public static final int NAUSEA_TICKS = 160;
	/** Wild ones: how often a player is rolled (ticks), the chance, how near a fallen star (blocks, sideways), how far off it turns up. */
	static final int WILD_EVERY = 600;
	static final float WILD_CHANCE = 0.06F;
	static final double WILD_NEAR = 64.0;
	static final int WILD_MIN = 10, WILD_MAX = 20, WILD_TRIES = 12;
	/** The darkness it wants (block light at most), and how many fallen stars a level remembers (the oldest go first). */
	static final int WILD_DARK = 7, MAX_STARS = 48;

	/** The fallen stars of a level. Saved. */
	public static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<java.util.List<BlockPos>> STARS =
		net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(com.jaymospowers.JaymosPowers.id("crater_spider_stars"),
			builder -> builder.persistent(BlockPos.CODEC.listOf()));

	private CraterSpider() {
	}

	public static boolean is(Entity entity) {
		return entity instanceof CaveSpider && entity.entityTags().contains(TAG);
	}

	public static void register() {
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (!(world instanceof ServerLevel level) || !(entity instanceof CaveSpider spider) || is(spider) || !spider.isAlive()
				|| !player.getItemInHand(hand).is(Tinkering.METEORIC_IRON) || !jarred(level, spider.blockPosition())) {
				return InteractionResult.PASS;
			}
			if (!player.isCreative()) {
				player.getItemInHand(hand).shrink(1);
			}
			spider.addTag(TAG);
			spider.setCustomName(Component.translatable("entity.jaymospowers.crater_spider"));
			spider.setPersistenceRequired();
			level.playSound(null, spider.getX(), spider.getY(), spider.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 1.0F, 0.6F);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, spider.getX(), spider.getY() + 0.3, spider.getZ(), 20, 0.2, 0.2, 0.2, 0.1);
			return InteractionResult.SUCCESS;
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (!(entity instanceof ServerPlayer player) || !player.isAlive() || damageTaken <= 0.0F || !is(source.getEntity())
				|| source.is(DamageTypeTags.IS_PROJECTILE)) {
				return;
			}
			if (Powers.of(player) == null && AwakeningDeeds.wake(player, "web")) {
				return;
			}
			player.addEffect(new MobEffectInstance(MobEffects.POISON, POISON_TICKS, 0));
			player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, NAUSEA_TICKS, 0));
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(CraterSpider::tick);
	}

	/** A star came down at {@code star} ({@code FallingStars}): remembered, for the wild ones. */
	public static void fallen(ServerLevel level, BlockPos star) {
		java.util.List<BlockPos> stars = new java.util.ArrayList<>(level.getAttachedOrElse(STARS, java.util.List.of()));
		if (stars.size() >= MAX_STARS) {
			stars.remove(0);
		}
		stars.add(star.immutable());
		level.setAttached(STARS, stars);
	}

	private static void tick(net.minecraft.server.MinecraftServer server) {
		if (server.getTickCount() % WILD_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive() || player.isSpectator() || player.isCreative()) {
				continue;
			}
			ServerLevel level = player.level();
			java.util.List<BlockPos> stars = level.getAttached(STARS);
			if (stars == null || stars.isEmpty() || level.getRandom().nextFloat() >= WILD_CHANCE || !underground(level, player.blockPosition())
				|| !nearStar(stars, player)) {
				continue;
			}
			if (!level.getEntitiesOfClass(CaveSpider.class, player.getBoundingBox().inflate(48.0), CraterSpider::is).isEmpty()) {
				continue;
			}
			wild(level, player);
		}
	}

	private static boolean nearStar(java.util.List<BlockPos> stars, ServerPlayer player) {
		for (BlockPos star : stars) {
			double dx = star.getX() + 0.5 - player.getX(), dz = star.getZ() + 0.5 - player.getZ();
			if (dx * dx + dz * dz <= WILD_NEAR * WILD_NEAR && player.getY() < star.getY()) {
				return true;
			}
		}
		return false;
	}

	/** In a cave: no sky overhead, and dark. */
	private static boolean underground(ServerLevel level, BlockPos pos) {
		return !level.canSeeSky(pos) && level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos) <= WILD_DARK
			&& level.getBrightness(net.minecraft.world.level.LightLayer.SKY, pos) == 0;
	}

	/** A wild crater spider on a dark cave floor a little way off the player. */
	private static void wild(ServerLevel level, ServerPlayer player) {
		net.minecraft.util.RandomSource random = level.getRandom();
		for (int i = 0; i < WILD_TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double far = WILD_MIN + random.nextDouble() * (WILD_MAX - WILD_MIN);
			BlockPos.MutableBlockPos pos = BlockPos.containing(player.getX() + Math.cos(angle) * far, player.getY() + 4, player.getZ() + Math.sin(angle) * far).mutable();
			if (!com.jaymospowers.core.Loaded.made(level, pos)) {
				continue;
			}
			for (int down = 0; down < 10; down++, pos.move(0, -1, 0)) {
				if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir() && level.getBlockState(pos.below()).isSolid()
					&& underground(level, pos)) {
					CaveSpider spider = net.minecraft.world.entity.EntityTypes.CAVE_SPIDER.create(level, net.minecraft.world.entity.EntitySpawnReason.NATURAL);
					if (spider == null) {
						return;
					}
					spider.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
					spider.addTag(TAG);
					spider.setCustomName(Component.translatable("entity.jaymospowers.crater_spider"));
					level.addFreshEntity(spider);
					level.sendParticles(ParticleTypes.ELECTRIC_SPARK, spider.getX(), spider.getY() + 0.3, spider.getZ(), 8, 0.2, 0.2, 0.2, 0.05);
					return;
				}
			}
		}
	}

	/** Glass (or a glass pane) on the four sides and below {@code pos}: a jar, open at the lid. */
	private static boolean jarred(ServerLevel level, BlockPos pos) {
		for (Direction direction : new Direction[] {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN}) {
			if (!glass(level.getBlockState(pos.relative(direction)))) {
				return false;
			}
		}
		return true;
	}

	private static boolean glass(BlockState state) {
		return state.is(BlockTags.IMPERMEABLE) || state.getBlock() instanceof IronBarsBlock && !state.is(Blocks.IRON_BARS);
	}
}
