package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEgg;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Soft things thrown splat (Andy, 2026-12-18: "thrown slime should splat, so should eggs and other interactions that make
 * sense"; his picks). Thrown with a held Q (Hold Drop to Throw KKP, {@code HoldDropSplatMixin}), each is gone where it
 * lands, with a splash and a sound of its own, and leaves a mark on a block that fades over a minute or two, sooner in
 * rain (the client's {@code SplatMark}):
 * <ul>
 * <li><b>Slimeballs</b>: a green splash and a squelch; whoever it hits is slowed and jumps short for about
 * {@link #STICKY_TICKS}; a green smear on a block.</li>
 * <li><b>Honey bottles</b> shatter with a glass sound and stick like slime; <b>glass bottles</b> just shatter.</li>
 * <li><b>Ink sacs and glow ink</b>: a dark (or glowing) splat; a player hit in the head sees ink blots for a few seconds
 * ({@link #INKED}, the client's {@code InkScreen}).</li>
 * <li><b>Soft food</b> (berries, melon slices, rotten flesh, raw meat, spider eyes): a wet squish and a small smear. An
 * animal that eats it is fed instead, as Hold Drop to Throw always did.</li>
 * <li><b>Clay balls and mud</b>: a splat and a smear.</li>
 * <li><b>Magma cream</b> sizzles and sets whoever it hits alight briefly.</li>
 * </ul>
 * Eggs and snowballs are the game's own throws already: an egg cracks (1 in 8 hatch a chick) and a snowball puffs. None
 * of these lands a blow (a snow golem's snowballs aside): animals and camps don't turn on you, but a townsperson hit says something and stays wary of you
 * for a while (Kingdoms' {@code Splatted}). That goes for a thrown egg or snowball too.
 */
public final class Splats {
	/** How long a sticky splat (slime, honey) slows them and cuts their jump (ticks), and by how much (shares). */
	static final int STICKY_TICKS = 60;
	static final double STICKY_SPEED = -0.35, STICKY_JUMP = -0.5;
	/** How long magma cream sets them alight (seconds). */
	static final float MAGMA_FIRE = 2.0F;
	/** A thing that struck at or above this share of a body's height struck the head. */
	static final float HEAD_FROM = 0.78F;

	/** What a splat is like: its mark's colour (0: leaves none), its mark's size, whether it sticks, its sound. */
	public enum Kind {
		SLIME(0x5FB648, 0.5F, true, SoundEvents.SLIME_SQUISH_SMALL),
		HONEY(0xE0A030, 0.5F, true, SoundEvents.GLASS_BREAK),
		GLASS(0, 0.0F, false, SoundEvents.GLASS_BREAK),
		INK(0x15151C, 0.55F, false, SoundEvents.SLIME_SQUISH_SMALL),
		GLOW_INK(0x40E0C8, 0.55F, false, SoundEvents.SLIME_SQUISH_SMALL),
		BERRY(0x8A1A2E, 0.3F, false, SoundEvents.SLIME_SQUISH_SMALL),
		MELON(0xD64A3C, 0.3F, false, SoundEvents.SLIME_SQUISH_SMALL),
		FLESH(0x7E2A26, 0.3F, false, SoundEvents.SLIME_SQUISH_SMALL),
		ROT(0x6B5A3A, 0.3F, false, SoundEvents.SLIME_SQUISH_SMALL),
		CLAY(0x9CA2AE, 0.45F, false, SoundEvents.MUD_HIT),
		MUD(0x3E3833, 0.55F, false, SoundEvents.MUD_HIT),
		MAGMA(0, 0.0F, false, SoundEvents.LAVA_EXTINGUISH);

		final int color;
		final float size;
		final boolean sticky;
		final SoundEvent sound;

		Kind(int color, float size, boolean sticky, SoundEvent sound) {
			this.color = color;
			this.size = size;
			this.sticky = sticky;
			this.sound = sound;
		}
	}

	/** When a player was last hit in the head by ink (game time): their client blots the screen. Synced to them only. */
	public static final AttachmentType<Long> INKED = AttachmentRegistry.create(JaymosPowers.id("inked"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));

	/** A splat's mark on a block, for the players near it to draw. {@code face}: the side it lies on ({@link Direction#get3DDataValue}). */
	public record Mark(double x, double y, double z, int face, int color, float size) implements CustomPacketPayload {
		public static final Type<Mark> TYPE = new Type<>(JaymosPowers.id("splat_mark"));
		public static final StreamCodec<ByteBuf, Mark> CODEC = StreamCodec.composite(
			ByteBufCodecs.DOUBLE, Mark::x, ByteBufCodecs.DOUBLE, Mark::y, ByteBufCodecs.DOUBLE, Mark::z,
			ByteBufCodecs.VAR_INT, Mark::face, ByteBufCodecs.INT, Mark::color, ByteBufCodecs.FLOAT, Mark::size, Mark::new);

		@Override
		public Type<Mark> type() {
			return TYPE;
		}
	}

	private static final Identifier STICKY_SPEED_ID = JaymosPowers.id("splat_sticky_speed"), STICKY_JUMP_ID = JaymosPowers.id("splat_sticky_jump");
	/** Bodies a sticky splat holds: until when (game time). */
	private static final Map<LivingEntity, Long> STUCK = new WeakHashMap<>();

	private Splats() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Mark.TYPE, Mark.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Splats::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(Splats::eggOrSnowball);
	}

	/** What {@code stack} splats as, or null if it doesn't splat. */
	public static @Nullable Kind kind(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		Item item = stack.getItem();
		if (item == Items.SLIME_BALL) {
			return Kind.SLIME;
		}
		if (item == Items.HONEY_BOTTLE) {
			return Kind.HONEY;
		}
		if (item == Items.GLASS_BOTTLE) {
			return Kind.GLASS;
		}
		if (item == Items.INK_SAC) {
			return Kind.INK;
		}
		if (item == Items.GLOW_INK_SAC) {
			return Kind.GLOW_INK;
		}
		if (item == Items.SWEET_BERRIES || item == Items.GLOW_BERRIES) {
			return Kind.BERRY;
		}
		if (item == Items.MELON_SLICE) {
			return Kind.MELON;
		}
		if (item == Items.ROTTEN_FLESH) {
			return Kind.ROT;
		}
		if (item == Items.BEEF || item == Items.PORKCHOP || item == Items.MUTTON || item == Items.CHICKEN || item == Items.RABBIT
			|| item == Items.COD || item == Items.SALMON || item == Items.SPIDER_EYE || stack.is(ItemTags.MEAT) && isRaw(stack)) {
			return Kind.FLESH;
		}
		if (item == Items.CLAY_BALL) {
			return Kind.CLAY;
		}
		if (item == Items.MUD) {
			return Kind.MUD;
		}
		if (item == Items.MAGMA_CREAM) {
			return Kind.MAGMA;
		}
		return null;
	}

	/** A meat that's raw by its name (a mod's raw venison, ...): cooked meat doesn't splat. */
	private static boolean isRaw(ItemStack stack) {
		String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return path.startsWith("raw_") || path.contains("_raw");
	}

	/**
	 * {@code thrown}, carrying {@code stack}, struck {@code target}: it splats on them, unless it's food for an animal that
	 * eats it (fed, as before). True if it splatted (and the thrown thing is gone).
	 */
	public static boolean onEntity(Entity thrown, ItemStack stack, Entity target, Vec3 hit) {
		Kind kind = kind(stack);
		if (kind == null || !(thrown.level() instanceof ServerLevel level) || target instanceof Animal animal && animal.isFood(stack)) {
			return false;
		}
		Entity owner = thrown instanceof Projectile projectile ? projectile.getOwner() : null;
		burst(level, kind, stack, hit);
		if (target instanceof LivingEntity living && living.isAlive()) {
			if (kind.sticky) {
				stick(living);
			}
			if (kind == Kind.MAGMA) {
				living.igniteForSeconds(MAGMA_FIRE);
			}
			if ((kind == Kind.INK || kind == Kind.GLOW_INK) && living instanceof ServerPlayer player
				&& hit.y >= player.getY() + player.getBbHeight() * HEAD_FROM) {
				player.setAttached(INKED, level.getGameTime());
			}
			if (owner instanceof ServerPlayer by && !(living instanceof Player)) {
				KingdomsCompat.call("Splatted", "by", new Class<?>[] {ServerPlayer.class, LivingEntity.class}, null, by, living);
			}
		}
		thrown.discard();
		return true;
	}

	/** {@code thrown}, carrying {@code stack}, struck a block: it splats there, leaving its mark. True if it splatted. */
	public static boolean onBlock(Entity thrown, ItemStack stack, BlockHitResult hit) {
		Kind kind = kind(stack);
		if (kind == null || !(thrown.level() instanceof ServerLevel level)) {
			return false;
		}
		Vec3 at = hit.getLocation();
		burst(level, kind, stack, at);
		if (kind.color != 0) {
			Direction face = hit.getDirection();
			float size = kind.size * (0.85F + level.getRandom().nextFloat() * 0.3F);
			Mark mark = new Mark(at.x, at.y, at.z, face.get3DDataValue(), kind.color, size);
			for (ServerPlayer player : PlayerLookup.tracking(level, hit.getBlockPos())) {
				ServerPlayNetworking.send(player, mark);
			}
		}
		thrown.discard();
		return true;
	}

	/** Its splash and its sound where it burst. */
	private static void burst(ServerLevel level, Kind kind, ItemStack stack, Vec3 at) {
		level.playSound(null, at.x, at.y, at.z, kind.sound, SoundSource.NEUTRAL, 0.8F, 0.9F + level.getRandom().nextFloat() * 0.3F);
		ParticleOptions bits = switch (kind) {
			case SLIME -> ParticleTypes.ITEM_SLIME;
			case INK, GLOW_INK -> kind == Kind.INK ? ParticleTypes.SQUID_INK : ParticleTypes.GLOW_SQUID_INK;
			case MAGMA -> ParticleTypes.SMOKE;
			default -> new ItemParticleOption(ParticleTypes.ITEM, ItemStackTemplate.fromNonEmptyStack(stack.copyWithCount(1)));
		};
		level.sendParticles(bits, at.x, at.y, at.z, 10, 0.12, 0.12, 0.12, 0.08);
		if (kind == Kind.HONEY || kind == Kind.GLASS) {
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.GLASS_BOTTLE), at.x, at.y, at.z, 8, 0.1, 0.1, 0.1, 0.1);
		}
		if (kind == Kind.HONEY) {
			level.sendParticles(ParticleTypes.FALLING_HONEY, at.x, at.y, at.z, 6, 0.15, 0.1, 0.15, 0.0);
		}
		if (kind == Kind.MAGMA) {
			level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 6, 0.1, 0.1, 0.1, 0.02);
		}
	}

	/** A sticky splat holds {@code body}: slower and jumping short for {@link #STICKY_TICKS}. */
	static void stick(LivingEntity body) {
		STUCK.put(body, body.level().getGameTime() + STICKY_TICKS);
		modifier(body, Attributes.MOVEMENT_SPEED, STICKY_SPEED_ID, STICKY_SPEED);
		modifier(body, Attributes.JUMP_STRENGTH, STICKY_JUMP_ID, STICKY_JUMP);
	}

	private static void tick(MinecraftServer server) {
		if (STUCK.isEmpty()) {
			return;
		}
		for (Map.Entry<LivingEntity, Long> entry : List.copyOf(STUCK.entrySet())) {
			LivingEntity body = entry.getKey();
			if (!body.isAlive() || body.isRemoved() || body.level().getGameTime() >= entry.getValue()) {
				STUCK.remove(body);
				modifier(body, Attributes.MOVEMENT_SPEED, STICKY_SPEED_ID, 0.0);
				modifier(body, Attributes.JUMP_STRENGTH, STICKY_JUMP_ID, 0.0);
			} else if (body.tickCount % 10 == 0 && body.level() instanceof ServerLevel level) {
				level.sendParticles(ParticleTypes.ITEM_SLIME, body.getX(), body.getY(0.3), body.getZ(), 2, 0.2, 0.2, 0.2, 0.0);
			}
		}
	}

	private static void modifier(LivingEntity body, Holder<Attribute> attribute, Identifier id, double amount) {
		AttributeInstance instance = body.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (amount == 0.0) {
			if (instance.getModifier(id) != null) {
				instance.removeModifier(id);
			}
			return;
		}
		instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	/**
	 * A thrown egg or snowball lands no blow on a creature either (the game's own hurt them for nothing, which angered
	 * them): a townsperson is only cross. A blaze still takes a snowball's hurt.
	 */
	private static boolean eggOrSnowball(LivingEntity target, DamageSource source, float amount) {
		Entity direct = source.getDirectEntity();
		// (only a player's: a snow golem's snowballs still draw monsters onto it)
		if (amount > 0.0F || !(direct instanceof ThrownEgg || direct instanceof Snowball) || target instanceof Player
			|| !(source.getEntity() instanceof ServerPlayer by)) {
			return true;
		}
		KingdomsCompat.call("Splatted", "by", new Class<?>[] {ServerPlayer.class, LivingEntity.class}, null, by, target);
		return false;
	}
}
