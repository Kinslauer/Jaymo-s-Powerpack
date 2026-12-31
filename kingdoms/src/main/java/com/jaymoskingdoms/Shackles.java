package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * (0.7.584) What holds a captive, seen. Andy (2026-11-05): "there should be some kind of visible chain or yoke around the
 * slaves/ prisoners necks that stops them from going too far. chans can be broken with rocks or flint and repeatedly
 * slamming, and the rope can be sawed through similarly."
 * <p>
 * A player put in a camp's shackle ({@link StoryHard#shackle}) is collared and tied ({@link #tie}) to a stake driven in
 * beside them: an iron collar on a chain to a stone post, or a rope noose to a wooden one. The tether is synced to
 * everyone, so every client draws the collar and the line from neck to stake ({@code ShackleTether}). It's the same leash
 * {@link StoryHard#CHAIN_REACH} the chains always had.
 * <p>
 * Getting it off besides the lockpick and the slip in the dark: a <b>chain</b> is beaten apart with a rock (flint, a
 * flint shard, cobble or any stone held and used) in {@link #CHAIN_SLAMS} loud slams, each heard by any captor within
 * {@link #HEAR_RANGE} at {@link #HEARD_CHANCE}; a <b>rope</b> is sawn through with anything sharp (flint, a shard, a
 * blade, shears) in {@link #ROPE_STROKES} strokes, each seen by a watching captor at {@link #SEEN_CHANCE}. Caught, the
 * captive has acted up ({@link CaptiveConduct#actUp}). Through, they're free and hunted as from a picked lock. A knife
 * (Andy, 2026-12-03: lifted off a captor leaning over a captive faking sick, {@link FeignSick}) saws a chain as well, as
 * many strokes as the slams but quiet: only a captor watching may see it.
 * <p>
 * The post itself is a way out too. A captive can break it down with their hands or a tool ({@link #POST_BREAKS} times
 * through, each as loud as a slam), and a post that is gone for any other reason (burnt with the camp, blown up, broken by
 * someone else) holds nobody: {@link StoryHard} lets them go as soon as it sees the post isn't {@link #standing}.
 */
public final class Shackles {
	/** Slams a chain takes to break (a rock), and strokes a rope takes to saw through; the time (ticks) between each. */
	static final int CHAIN_SLAMS = 24, ROPE_STROKES = 16, SLAM_COOLDOWN = 10, STROKE_COOLDOWN = 8;
	/** How many times a captive has to break through their own post before it comes down. */
	static final int POST_BREAKS = 3;
	/** A slam's chance to crack a flint or a rock in the hand. */
	static final float ROCK_CRACK = 0.08F;
	/** How far (blocks) a slam carries to a captor, and the chance one hears each; a saw stroke's chance to be seen. */
	static final double HEAR_RANGE = 14.0;
	static final float HEARD_CHANCE = 0.15F, SEEN_CHANCE = 0.3F;
	/** How much of the hearing chance is left in a noisy round's din ({@link CaptorRounds#loud}). */
	static final float DIN = 0.3F;
	/** The chance a captive is tied with rope rather than chained. */
	static final float ROPE_CHANCE = 0.4F;

	/** The stake a captive is tied to, and whether by rope (else chain). */
	public record Tether(BlockPos stake, boolean rope) {
		static final Codec<Tether> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("stake").forGetter(Tether::stake),
			Codec.BOOL.fieldOf("rope").forGetter(Tether::rope)
		).apply(i, Tether::new));
		static final StreamCodec<RegistryFriendlyByteBuf, Tether> STREAM_CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Tether::stake, ByteBufCodecs.BOOL, Tether::rope, Tether::new);
	}

	/** On a shackled player: their tether. Saved, kept through death, synced to everyone (they draw it). */
	public static final AttachmentType<Tether> TETHER = AttachmentRegistry.create(JaymosKingdoms.id("captive_tether"),
		builder -> builder.persistent(Tether.CODEC).copyOnDeath().syncWith(Tether.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/**
	 * What a slam or a stroke with a tool is worth, and (Andy, 2026-12-03: something to do while held, CaptiveHands) a bare
	 * hand's worrying at the knot or rocking the stake: far less each time.
	 */
	static final int STROKE = 10, KNOT = 3, STAKE = 2;

	/** Player → the work done on their tether so far ({@link #STROKE} for each slam or stroke). */
	private static final Map<UUID, Integer> WORN = new HashMap<>();

	private Shackles() {
	}

	static void register() {
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel) || hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.PASS;
			}
			Tether tether = sp.getAttached(TETHER);
			if (tether == null || !StoryHard.shackled(sp)) {
				return InteractionResult.PASS;
			}
			ItemStack held = sp.getMainHandItem();
			if (sp.getCooldowns().isOnCooldown(held)) {
				return InteractionResult.FAIL;
			}
			// ((Andy, 2026-12-03) a knife saws through a chain too, slowly and quietly: FeignSick)
			if (tether.rope() ? cutter(held) : rock(held) || saw(held)) {
				if (!KneelFirst.ready(sp, tether.rope() ? "rope" : "chain")) {
					// (Andy, 2026-11-14) the chain is beaten and the rope sawn from a kneel ({@link KneelFirst}); standing, the
					// rock or blade does what it otherwise would
					return InteractionResult.PASS;
				}
				work(sp, tether, held);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
			Tether tether = player.getAttached(TETHER);
			if (tether == null || !tether.stake().equals(pos)) {
				return true;
			}
			// (one tied there some other way, by a lead, can't take the post down; one in a camp's shackle can, blow by blow)
			return player instanceof ServerPlayer sp && StoryHard.shackled(sp) && crack(sp, tether, state);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> WORN.clear());
	}

	/** {@code player}, just shackled at {@code at}: collared and tied to a stake driven in beside them. */
	static void tie(ServerPlayer player, BlockPos at, RandomSource random) {
		ServerLevel level = player.level();
		boolean rope = random.nextFloat() < ROPE_CHANCE;
		BlockPos stake = stakeSpot(level, at);
		if (stake == null && standing(level, at.below())) {
			stake = at.below();
		} else {
			if (stake == null) {
				// (no room beside them and nothing under them: the post goes in at their feet, so there's always one to hold them)
				stake = at.below();
			}
			level.setBlock(stake, rope ? Blocks.SPRUCE_FENCE.defaultBlockState() : Blocks.COBBLESTONE_WALL.defaultBlockState(), 3);
		}
		player.setAttached(TETHER, new Tether(stake, rope));
		WORN.remove(player.getUUID());
	}

	/** Whether there's still something at {@code post} to be tied to. One that isn't loaded counts as standing. */
	static boolean standing(ServerLevel level, BlockPos post) {
		if (!Loaded.made(level, post)) {
			return true;
		}
		BlockState there = level.getBlockState(post);
		return !there.isAir() && !there.canBeReplaced();
	}

	/**
	 * {@code player} has broken through their own post once: it splits, as loud as a slam on the chain, and holds until the
	 * wear is enough ({@link #advance}). True once it comes down, and they're loose.
	 */
	private static boolean crack(ServerPlayer player, Tether tether, BlockState post) {
		ServerLevel level = player.level();
		BlockPos at = tether.stake();
		level.playSound(null, at, post.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.2F, 0.7F + player.getRandom().nextFloat() * 0.2F);
		if (caught(player, false)) {
			CaptiveConduct.actUp(player, "slam");
		}
		int need = (tether.rope() ? ROPE_STROKES : CHAIN_SLAMS) * STROKE;
		return advance(player, tether, (need + POST_BREAKS - 1) / POST_BREAKS, "breaking", "post");
	}

	/** Called by Powers (reflection): {@code player} is collared or roped to a stake (their nanites can't come apart). */
	public static boolean tethered(net.minecraft.world.entity.player.Player player) {
		return player.getAttached(TETHER) != null;
	}

	/** On one of Powers' people kept chained (a Rustfall miner at his post): their chain stays through a restart. */
	public static final String CHAINED_TAG = "jaymoskingdoms_kept_chained";

	/**
	 * Called by Powers (reflection): {@code body} (anyone but a player) is collared and chained to {@code stake}, seen by all,
	 * and stays so till {@link #unchain}. Powers keeps them near it.
	 */
	public static void chain(net.minecraft.world.entity.LivingEntity body, BlockPos stake) {
		body.addTag(CHAINED_TAG);
		body.setAttached(TETHER, new Tether(stake, false));
	}

	/** Called by Powers (reflection): the chain put on by {@link #chain} comes off. */
	public static void unchain(net.minecraft.world.entity.LivingEntity body) {
		body.removeTag(CHAINED_TAG);
		body.removeAttached(TETHER);
	}

	/** The collar comes off (the shackle's gone, however). */
	static void untie(ServerPlayer player) {
		player.removeAttached(TETHER);
		WORN.remove(player.getUUID());
	}

	/** A free spot beside {@code at} (sides, then corners) on firm ground for the stake, or null. */
	static BlockPos stakeSpot(ServerLevel level, BlockPos at) {
		int[][] around = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
		for (int[] d : around) {
			BlockPos p = at.offset(d[0], 0, d[1]);
			if (!Loaded.made(level, p)) {
				// (reading land that isn't made yet holds the whole server up till it is)
				continue;
			}
			BlockState here = level.getBlockState(p);
			if ((here.isAir() || here.canBeReplaced()) && here.getFluidState().isEmpty()
				&& level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
				return p;
			}
		}
		return null;
	}

	/** A rock to beat a chain with: flint, a flint shard, cobble or any stone. */
	static boolean rock(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.is(Items.FLINT) || stack.is(ItemTags.STONE_TOOL_MATERIALS) || stack.is(ItemTags.STONE_CRAFTING_MATERIALS)) {
			return true;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return path.contains("flint_shard") || path.contains("rock") || path.contains("pebble") || path.equals("stone");
	}

	/** Something sharp to saw a rope with: flint, a flint shard, a blade, shears. */
	static boolean cutter(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.is(Items.FLINT) || stack.is(Items.SHEARS) || stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)) {
			return true;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return path.contains("flint_shard") || path.contains("knife") || path.contains("dagger") || path.contains("blade")
			|| path.contains("cleaver") || path.contains("machete") || path.contains("saw");
	}

	/** A blade that saws at a chain's links: a knife, a dagger or a saw. */
	static boolean saw(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return path.contains("knife") || path.contains("dagger") || path.endsWith("saw");
	}

	/** One slam on the chain, or one stroke of the saw on the rope (or of a knife on the chain). */
	private static void work(ServerPlayer player, Tether tether, ItemStack held) {
		ServerLevel level = player.level();
		RandomSource random = player.getRandom();
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		double nx = player.getX(), ny = player.getEyeY() - 0.3, nz = player.getZ();
		boolean sawing = tether.rope() || !rock(held);
		if (sawing) {
			player.getCooldowns().addCooldown(held, STROKE_COOLDOWN);
			if (tether.rope()) {
				level.playSound(null, nx, ny, nz, SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.35F, 0.7F + random.nextFloat() * 0.2F);
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.STRING))), nx, ny, nz, 3, 0.1, 0.05, 0.1, 0.02);
			} else {
				level.playSound(null, nx, ny, nz, SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 0.4F, 1.4F + random.nextFloat() * 0.2F);
				level.sendParticles(ParticleTypes.CRIT, nx, ny, nz, 1, 0.05, 0.05, 0.05, 0.02);
			}
			if (held.isDamageableItem()) {
				held.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
			}
		} else {
			player.getCooldowns().addCooldown(held, SLAM_COOLDOWN);
			level.playSound(null, nx, ny, nz, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 1.3F, 0.7F + random.nextFloat() * 0.3F);
			level.playSound(null, nx, ny, nz, SoundEvents.STONE_HIT, SoundSource.PLAYERS, 0.9F, 0.8F);
			level.sendParticles(ParticleTypes.CRIT, nx, ny, nz, 4, 0.1, 0.05, 0.1, 0.1);
			if (!held.isDamageableItem() && random.nextFloat() < ROCK_CRACK) {
				held.shrink(1);
				level.playSound(null, nx, ny, nz, SoundEvents.STONE_BREAK, SoundSource.PLAYERS, 0.8F, 1.2F);
			} else if (held.isDamageableItem()) {
				held.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
			}
		}
		if (caught(player, sawing)) {
			CaptiveConduct.actUp(player, sawing ? "saw" : "slam");
		}
		advance(player, tether, STROKE, tether.rope() ? "sawing" : sawing ? "chain_sawing" : "slamming", tether.rope() ? "cut" : sawing ? "sawn" : "broken");
	}

	/**
	 * {@code points} more work on {@code player}'s tether ({@code what}: the progress line's key; {@code how}: how it's off, for
	 * {@link StoryHard#free}). A tool and a bare hand add to the same wear. True once it gives.
	 */
	static boolean advance(ServerPlayer player, Tether tether, int points, String what, String how) {
		ServerLevel level = player.level();
		int need = (tether.rope() ? ROPE_STROKES : CHAIN_SLAMS) * STROKE;
		int done = WORN.merge(player.getUUID(), points, Integer::sum);
		if (done >= need) {
			WORN.remove(player.getUUID());
			level.playSound(null, player.getX(), player.getEyeY() - 0.3, player.getZ(), tether.rope() ? SoundEvents.LEAD_BREAK : SoundEvents.CHAIN_BREAK,
				SoundSource.PLAYERS, 1.0F, 0.9F);
			StoryHard.free(player, how);
			return true;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.shackle." + what, done * 100 / need).withStyle(ChatFormatting.GRAY));
		return false;
	}

	/** Whether a captor hears the slam (any within {@link #HEAR_RANGE}) or sees the sawing (one watching). */
	private static boolean caught(ServerPlayer player, boolean sawing) {
		if (!CaptiveConduct.behaving(player)) {
			return false;
		}
		RandomSource random = player.getRandom();
		if (sawing) {
			return CaptiveConduct.watched(player) && random.nextFloat() < SEEN_CHANCE || CampNights.barkDraws(player);
		}
		int camp = StoryHard.shackleCamp(player);
		// ((Andy, 2026-12-03) those called away to a round don't hear it, and the din of a noisy one covers it: CaptorRounds; the
		// camp's sleepers don't, but it may wake them, and the watch beast barks at it: CampNights)
		CampNights.noise(player.level(), player.position(), true);
		if (CampNights.barkDraws(player)) {
			return true;
		}
		int hearers = player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(HEAR_RANGE),
			m -> m.isAlive() && CaptiveConduct.captor(m, camp) && !CaptorRounds.away(m) && !m.isSleeping() && !CampNights.asleep(m)).size();
		float chance = CaptorRounds.loud(player) ? HEARD_CHANCE * DIN : HEARD_CHANCE;
		for (int i = 0; i < hearers; i++) {
			if (random.nextFloat() < chance) {
				return true;
			}
		}
		return false;
	}
}
