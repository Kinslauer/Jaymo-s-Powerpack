package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.pod.SpaceSolo;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Fighting on a sigil wreath, any of the nine: bolts of its light from both hands ({@link #BOLT}), a shield of it all round you
 * ({@link #SHIELD}) and throwing yourself aside ({@link #SLIP}). Out in deep space it's ships you fight ({@link SpaceSolo}: the bolts find
 * the one you've locked on to, and a slip shakes off a lock on you or a bolt that follows you). They do for a fight on the ground too.
 * No bolt goes out through the shield: throwing one lets it down.
 */
public final class WreathDuel {
	public static final String BOLT = "wreath_bolt", SHIELD = "wreath_shield", SLIP = "wreath_slip";

	// ---- tuning ----
	/** What a pair of bolts and a slip take of the wreath's charge, and what the shield takes to raise, every second, and for each point of harm it stops. */
	static final int BOLT_COST = 10, SLIP_COST = 12, SHIELD_COST = 20, SHIELD_DRAIN = 5;
	static final float SHIELD_HARM = 7.0F;
	/** A pair of bolts at somebody rather than a ship: how far, and how hard. */
	static final double BOLT_RANGE = 48.0;
	static final float BOLT_HURT = 5.0F, BOLT_SHIP = 1.0F;
	/** How fast a slip throws you, flying and on your feet (blocks a tick). */
	static final double SLIP_FLYING = 2.6, SLIP_AFOOT = 0.85;
	/** The shield's shape is sent again this often, and stands a little longer (ticks). */
	static final int SHOWN_EVERY = 40, SHOWN_FOR = 60;

	/** Whose shield is up, and for how long now (ticks). */
	private static final Map<UUID, Integer> UP = new HashMap<>();

	/** Server to client: thrown aside, this way, on top of how you fly. */
	public record Slip(float x, float y, float z) implements CustomPacketPayload {
		public static final Type<Slip> TYPE = new Type<>(JaymosPowers.id("wreath_slip"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Slip> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeFloat(p.x);
			buf.writeFloat(p.y);
			buf.writeFloat(p.z);
		}, buf -> new Slip(buf.readFloat(), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<Slip> type() {
			return TYPE;
		}
	}

	private WreathDuel() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Slip.TYPE, Slip.CODEC);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && stops(player, source, amount)));
	}

	static void clear() {
		UP.clear();
	}

	static boolean owns(String move) {
		return BOLT.equals(move) || SHIELD.equals(move) || SLIP.equals(move);
	}

	/** {@code move} cast from the bar; whether it went. */
	static boolean cast(ServerPlayer player, SigilWreath wreath, ItemStack stack, String move) {
		if (SHIELD.equals(move) && UP.containsKey(player.getUUID())) {
			down(player);
			return true;
		}
		int price = SigilWreaths.price(player, wreath, BOLT.equals(move) ? BOLT_COST : SLIP.equals(move) ? SLIP_COST : SHIELD_COST);
		if (!player.isCreative() && SigilWreaths.charge(stack) < price) {
			SigilWreaths.tooLow(player, stack);
			return false;
		}
		boolean went = switch (move) {
			case BOLT -> bolts(player, wreath);
			case SLIP -> slip(player, wreath);
			default -> up(player, wreath);
		};
		if (went && !player.isCreative()) {
			SigilWreaths.addCharge(stack, -price);
		}
		return went;
	}

	// ---- bolts --------------------------------------------------------------------------------------------------------

	private static boolean bolts(ServerPlayer player, SigilWreath wreath) {
		float strength = SigilWreaths.strength(player);
		// (somebody close by before a ship far off)
		LivingEntity foe = WreathWork.mark(player, BOLT_RANGE);
		if (foe != null) {
			Vec3 to = foe.getBoundingBox().getCenter(), side = to.subtract(player.getEyePosition()).cross(new Vec3(0.0, 1.0, 0.0));
			side = side.lengthSqr() < 1.0E-4 ? Vec3.ZERO : side.normalize().scale(0.5);
			MagicFx.beam(player.level(), WreathWork.chest(player).add(side), to, 0.12F, wreath.color, 4);
			MagicFx.beam(player.level(), WreathWork.chest(player).subtract(side), to, 0.12F, wreath.color, 4);
			MagicFx.blast(player.level(), to, 0.9F, wreath.color);
			if (foe.hurtServer(player.level(), WreathWork.magic(player), BOLT_HURT * strength)) {
				WreathWork.push(foe, player.getLookAngle().scale(0.25));
			}
		} else if (!SpaceSolo.bolts(player, wreath.ordinal(), BOLT_SHIP * strength)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.no_target").withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (UP.containsKey(player.getUUID())) {
			down(player);
		}
		WreathWork.sound(player.level(), player.position(), SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.8F, 1.7F);
		return true;
	}

	// ---- a slip -------------------------------------------------------------------------------------------------------

	private static boolean slip(ServerPlayer player, SigilWreath wreath) {
		Input keys = player.getLastClientInput();
		boolean flying = WreathFlight.flying(player);
		Vec3 look = flying ? player.getLookAngle() : Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
		right = right.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F) : right.normalize();
		Vec3 up = right.cross(look).normalize(), way = Vec3.ZERO;
		way = way.add(right.scale((keys.right() ? 1.0 : 0.0) - (keys.left() ? 1.0 : 0.0)));
		if (flying) {
			way = way.add(up.scale((keys.jump() ? 1.0 : 0.0) - (keys.shift() ? 1.0 : 0.0)));
		} else if (keys.backward()) {
			way = way.subtract(look);
		}
		if (way.lengthSqr() < 0.01) {
			// (no way held: one side or the other)
			way = right.scale(player.getRandom().nextBoolean() ? 1.0 : -1.0);
		}
		way = way.normalize();
		int shaken = SpaceSolo.slip(player);
		if (flying) {
			way = way.scale(SLIP_FLYING);
			if (ServerPlayNetworking.canSend(player, Slip.TYPE)) {
				ServerPlayNetworking.send(player, new Slip((float) way.x, (float) way.y, (float) way.z));
			}
		} else {
			WreathWork.push(player, way.scale(SLIP_AFOOT).add(0.0, player.onGround() ? 0.22 : 0.0, 0.0));
		}
		Vec3 at = WreathWork.chest(player);
		MagicFx.ring(player.level(), at, way.normalize(), 1.6F, wreath.color, 8);
		WreathWork.motes(player.level(), player, wreath.color, 10);
		WreathWork.sound(player.level(), at, SoundEvents.ENDER_DRAGON_FLAP, 0.7F, 1.7F);
		if (shaken > 0) {
			WreathWork.sound(player.level(), at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.4F);
		}
		return true;
	}

	// ---- the shield ---------------------------------------------------------------------------------------------------

	/** Whether {@code player}'s shield is up. */
	public static boolean shielded(ServerPlayer player) {
		return UP.containsKey(player.getUUID());
	}

	private static boolean up(ServerPlayer player, SigilWreath wreath) {
		UP.put(player.getUUID(), 0);
		WreathShapes.round(player.level(), WreathShapes.SHIELD, player, wreath.color, SHOWN_FOR);
		WreathWork.sound(player.level(), player.position(), SoundEvents.BEACON_POWER_SELECT, 0.7F, 1.6F);
		return true;
	}

	private static void down(ServerPlayer player) {
		UP.remove(player.getUUID());
		WreathShapes.round(player.level(), WreathShapes.SHIELD, player, 0, 0);
		WreathWork.sound(player.level(), player.position(), SoundEvents.BEACON_DEACTIVATE, 0.5F, 1.7F);
	}

	/** Whether the shield takes this blow in {@code player}'s place: whatever somebody or something throws at them, never the world's own harm (a fall, fire, hunger). */
	private static boolean stops(ServerPlayer player, DamageSource source, float amount) {
		if (!UP.containsKey(player.getUUID()) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
			|| source.getEntity() == null && source.getDirectEntity() == null && !source.is(DamageTypeTags.IS_EXPLOSION)) {
			return false;
		}
		SigilWreath wreath = SigilWreaths.working(player);
		if (wreath == null) {
			return false;
		}
		ItemStack stack = SigilWreaths.worn(player, wreath);
		int cost = player.isCreative() ? 0 : SigilWreaths.price(player, wreath, Mth.ceil(amount * SHIELD_HARM));
		boolean holds = SigilWreaths.charge(stack) >= cost;
		SigilWreaths.addCharge(stack, -cost);
		Vec3 from = source.getSourcePosition(), chest = WreathWork.chest(player);
		Vec3 out = from == null || from.distanceToSqr(chest) < 0.01 ? player.getLookAngle() : from.subtract(chest).normalize();
		MagicFx.ring(player.level(), chest.add(out.scale(1.5)), out, 0.9F, wreath.color, 7);
		WreathWork.sound(player.level(), chest, holds ? SoundEvents.AMETHYST_BLOCK_HIT : SoundEvents.GLASS_BREAK, 1.1F, holds ? 0.8F : 1.3F);
		if (!holds) {
			down(player);
		}
		return holds;
	}

	/** Every server tick: nothing while no shield is up. */
	static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Integer>> it = UP.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Integer> entry = it.next();
			ServerPlayer player = WreathBeam.find(server, entry.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			int up = entry.getValue() + 1;
			entry.setValue(up);
			SigilWreath wreath = SigilWreaths.working(player);
			boolean stands = wreath != null && player.isAlive() && !player.isSpectator() && !Downed.isDowned(player);
			if (stands && up % 20 == 0 && !player.isCreative()) {
				ItemStack stack = SigilWreaths.worn(player, wreath);
				SigilWreaths.addCharge(stack, -SigilWreaths.price(player, wreath, SHIELD_DRAIN));
				stands = SigilWreaths.charge(stack) > 0;
			}
			if (!stands) {
				it.remove();
				WreathShapes.round(player.level(), WreathShapes.SHIELD, player, 0, 0);
				WreathWork.sound(player.level(), player.position(), SoundEvents.BEACON_DEACTIVATE, 0.5F, 1.7F);
			} else if (up % SHOWN_EVERY == 0) {
				WreathShapes.round(player.level(), WreathShapes.SHIELD, player, wreath.color, SHOWN_FOR);
			}
		}
	}

	static List<String> moves() {
		return List.of(BOLT, SHIELD, SLIP);
	}
}
