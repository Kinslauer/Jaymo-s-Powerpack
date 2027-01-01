package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.ArmourKind;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.power.darktide.DarktideBlade;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Only send the point of contact. Each viewer chooses a spark budget and whether to hold a pose. */
public record Contact(int first, int second, Vec3 at, int effect) implements CustomPacketPayload {
	// The high bit of the existing count byte marks ink, including binds without entity ids.
	private static final int INK = 0x80;

	public int count() {
		return effect & (INK - 1);
	}

	public boolean ink() {
		return (effect & INK) != 0;
	}

	private static boolean water(LivingEntity body) {
		Swing swing = Swing.of(body);
		return DarktideBlade.is(swing != null && swing.state != Swing.State.IDLE ? swing.striker() : body.getMainHandItem());
	}

	public static void splash(ServerLevel level, Vec3 at) {
		new Contact(-1, -1, at, INK | 6).send(level);
	}

	public static final Type<Contact> TYPE = new Type<>(JaymosPowers.id("fight_contact"));
	/**
	 * A blade or shield meeting a guard, one cut picked at random each time (Andy, 2027-01-01: "put over our blocking and
	 * parrying for more variations"): seven blocks and seven parries cut from a freeflow combat showcase (vault
	 * Assets/skyrim-freeflow), with the two older parry rings. Never for a guard of bare arms or fists.
	 */
	private static final SoundEvent PARRY = SoundEvent.createVariableRangeEvent(JaymosPowers.id("guard.parry")),
		BLOCK = SoundEvent.createVariableRangeEvent(JaymosPowers.id("guard.block"));
	private static final StreamCodec<RegistryFriendlyByteBuf, Contact> CODEC = CustomPacketPayload.codec((p, buf) -> {
		buf.writeVarInt(p.first);
		buf.writeVarInt(p.second);
		buf.writeDouble(p.at.x);
		buf.writeDouble(p.at.y);
		buf.writeDouble(p.at.z);
		buf.writeByte(p.effect);
	}, buf -> new Contact(buf.readVarInt(), buf.readVarInt(), new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readUnsignedByte()));

	@Override
	public Type<Contact> type() {
		return TYPE;
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
	}

	private void send(ServerLevel level) {
		for (ServerPlayer viewer : PlayerLookup.around(level, this.at, 32)) {
			ServerPlayNetworking.send(viewer, this);
		}
	}

	/** Two blades grinding at {@code at}: a few sparks, and no pose held for them. */
	static void grind(LivingEntity a, LivingEntity b, Vec3 at) {
		new Contact(-1, -1, at, water(a) || water(b) ? INK | 3 : 3).send((ServerLevel) a.level());
	}

	private static boolean fist(LivingEntity body) {
		Swing swing = Swing.of(body);
		return swing != null && swing.style == Style.FIST;
	}

	static void wall(LivingEntity owner, Vec3 at) {
		new Contact(owner.getId(), owner.getId(), at, fist(owner) ? 0 : water(owner) ? INK | 4 : 4).send((ServerLevel) owner.level());
	}

	static void edges(LivingEntity attacker, LivingEntity defender, Vec3 at, boolean parry) {
		edges(attacker, defender, at, parry, false);
	}

	/** {@code guarded}: the blow met {@code defender}'s raised guard (blocked, or parried when {@code parry}), not a blade mid-stroke. */
	static void edges(LivingEntity attacker, LivingEntity defender, Vec3 at, boolean parry, boolean guarded) {
		if (!FightModules.HIT_FEEL || !(defender.level() instanceof ServerLevel level)) {
			return;
		}
		boolean arms = Guard.bare(defender) || Evade.shouldered(defender);
		boolean fist = arms || fist(attacker) || fist(defender);
		int count = parry ? 12 : 8;
		boolean wet = water(attacker) || !arms && water(defender);
		new Contact(attacker.getId(), defender.getId(), at, wet ? INK | count : fist ? 0 : count).send(level);
		if (arms) {
			// (a blow taken on the forearms: a dull leathery thud, never a punch landing)
			level.playSound(null, at.x, at.y, at.z, SoundEvents.WOOL_HIT, SoundSource.PLAYERS, 0.9F, parry ? 0.85F : 0.55F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.7F, parry ? 1.1F : 0.75F);
			return;
		}
		if (fist) {
			// (knuckles on knuckles, or on a blade's flat: no ring, no sparks)
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.7F, parry ? 1.3F : 1.0F);
			return;
		}
		Style style = Style.of(attacker.getMainHandItem());
		float pitch = (parry ? 1.8F : 1.35F) - (style == null ? 0.2F : style.drag * 0.45F);
		Swing stroke = Swing.of(attacker);
		if (parry && stroke != null) {
			pitch += Math.min(0.6F, stroke.riposteDepth * 0.08F);
		}
		if (guarded) {
			// the cut leads; heavier weapons land it a little lower
			float drag = style == null ? 0.2F : style.drag;
			float bend = 1.0F - 0.08F * drag + 0.06F * (defender.getRandom().nextFloat() * 2.0F - 1.0F);
			level.playSound(null, at.x, at.y, at.z, parry ? PARRY : BLOCK, SoundSource.PLAYERS, parry ? 0.9F : 0.75F, bend);
		}
		level.playSound(null, at.x, at.y, at.z, style == Style.STAFF ? SoundEvents.WOOD_HIT : SoundEvents.ANVIL_HIT,
			SoundSource.PLAYERS, guarded ? 0.3F : 0.65F, pitch);
	}

	static void body(Swing swing, LivingEntity target, int part, Vec3 at) {
		EquipmentSlot slot = switch (part) {
			case Dismember.HEAD -> EquipmentSlot.HEAD;
			case Dismember.LEFT_LEG, Dismember.RIGHT_LEG -> EquipmentSlot.LEGS;
			default -> EquipmentSlot.CHEST;
		};
		ArmourKind armour = ArmourKind.worn(target, slot);
		boolean metal = armour == ArmourKind.PLATE || armour == ArmourKind.MAIL || ArmourKind.metalBody(target);
		boolean blunt = swing.style == Style.MACE || swing.style == Style.HAMMER || swing.style == Style.STAFF;
		ServerLevel level = (ServerLevel) target.level();
		new Contact(swing.owner.getId(), target.getId(), at, DarktideBlade.is(swing.striker()) ? INK | 6 : metal ? 6 : 0).send(level);
		level.playSound(null, at.x, at.y, at.z, metal ? SoundEvents.METAL_HIT : armour == ArmourKind.CLOTH ? SoundEvents.WOOL_HIT
			: blunt ? SoundEvents.IRON_GOLEM_ATTACK : SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.85F, 1.35F - 0.55F * swing.style.drag);
	}
}
