package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.ThrownWeapon;
import com.jaymospowers.core.Fractures;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Non-lethal knockouts for NPCs: toggled in the character menu, used with a blunt weapon (or from stealth with a thrown
 * rock / blunt weapon to the head) to knock an NPC out cold for over half an in-game day and up to 15 minutes instead of
 * killing them. Unconscious NPCs ragdoll with their eyes shut and emit floating sleep Zs.
 */
public final class Knockout {
	/** NPC knockout duration (ticks): 10 to 15 minutes (half to three-quarters of an in-game day). */
	public static final int NPC_MIN_TICKS = 20 * 60 * 10;
	public static final int NPC_MAX_TICKS = 20 * 60 * 15;
	/** Kingdoms' blunt weapon family tag, checked alongside {@link Fractures#blunt}. */
	private static final TagKey<Item> FORM_BLUNT = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("jaymoskingdoms", "form_blunt"));

	/** Whether this player's blunt blows knock NPCs unconscious instead of killing them. Persistent, synced to owner. */
	public static final AttachmentType<Boolean> NON_LETHAL = AttachmentRegistry.create(JaymosPowers.id("non_lethal"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** Floating sleep Z particle rendered above unconscious NPCs. */
	public static final SimpleParticleType SLEEP_Z = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id("sleep_z"),
		FabricParticleTypes.simple());

	/** Client -> server: flip the player's non-lethal knockout mode. */
	public record Toggle() implements CustomPacketPayload {
		public static final Type<Toggle> TYPE = new Type<>(JaymosPowers.id("non_lethal_toggle"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Toggle> CODEC = StreamCodec.unit(new Toggle());

		@Override
		public Type<Toggle> type() {
			return TYPE;
		}
	}

	private Knockout() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Toggle.TYPE, Toggle.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Toggle.TYPE, (payload, context) -> context.server().execute(() -> {
			Player player = context.player();
			if (isNonLethal(player)) {
				player.removeAttached(NON_LETHAL);
			} else {
				player.setAttached(NON_LETHAL, true);
			}
		}));
	}

	/** Whether {@code player} has non-lethal knockout mode switched on. */
	public static boolean isNonLethal(Player player) {
		return Boolean.TRUE.equals(player.getAttached(NON_LETHAL));
	}

	/** Random NPC unconscious duration: 10 to 15 minutes ({@link #NPC_MIN_TICKS} to {@link #NPC_MAX_TICKS}). */
	public static int npcTicks(RandomSource random) {
		return NPC_MIN_TICKS + random.nextInt(NPC_MAX_TICKS - NPC_MIN_TICKS + 1);
	}

	/** Whether {@code stack} is a blunt weapon capable of knocking an NPC out. */
	public static boolean isBlunt(ItemStack stack) {
		return !stack.isEmpty() && (Fractures.blunt(stack) || stack.is(FORM_BLUNT));
	}

	/**
	 * Whether a blow from {@code source} on {@code target} is a player's non-lethal blunt attack on an NPC: the target is
	 * a non-boss mob that can be knocked out, the attacker has non-lethal mode on, and the blow came from a blunt weapon.
	 */
	public static boolean nonLethalHit(LivingEntity target, DamageSource source) {
		if (!(target instanceof Mob mob) || mob.getType().builtInRegistryHolder().is(ConventionalEntityTypeTags.BOSSES)) {
			return false;
		}
		if (!(source.getEntity() instanceof Player attacker) || !isNonLethal(attacker)) {
			return false;
		}
		if (source.getDirectEntity() == attacker) {
			return isBlunt(attacker.getMainHandItem());
		}
		if (source.getDirectEntity() instanceof ThrownWeapon thrown) {
			return isBlunt(thrown.getPickupItemStackOrigin());
		}
		return false;
	}

	/**
	 * Whether {@code body} can be choked out cold (Shift + right click's spare; was the Takedowns window's non-lethal half, picks page "Rebind and takedowns
	 * windows"): a living mob that isn't a boss, as {@link #nonLethalHit} takes. Players are left to the Quiet Word hold.
	 */
	public static boolean chokeable(LivingEntity body) {
		return body instanceof Mob mob && mob.isAlive() && !mob.getType().builtInRegistryHolder().is(ConventionalEntityTypeTags.BOSSES);
	}

	/**
	 * Choked out cold (a takedown's knockout): one on their feet goes down where they stand and sleeps it off, as a
	 * non-lethal blunt blow leaves them; one already down has their wounds stopped and is out cold, not dead. True if they're out.
	 */
	public static boolean chokedOut(net.minecraft.server.level.ServerLevel level, LivingEntity body, net.minecraft.world.phys.@Nullable Vec3 from) {
		if (Downed.isDowned(body)) {
			if (Downed.outCold(body)) {
				return true;
			}
			body.removeAttached(Downed.WOUNDS);
		}
		return Downed.knockOut(level, body, npcTicks(level.getRandom()), true, "message.jaymospowers.downed.knocked_out", true, from);
	}
}
