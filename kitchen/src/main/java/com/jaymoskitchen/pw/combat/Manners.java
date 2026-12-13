package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fighting manners (Hellish Quart picks, Andy, 2026-12-12: the two rapier schools, and two ways of moving): how a string
 * is fought, chosen for each kind of weapon on its string page and kept in the string picks ({@link StringPicks#PICKS},
 * under {@link #KEY}), so a saved stance ({@link StringStances}) keeps its manner and wearing it puts the manner back.
 * <ul>
 * <li><b>Italian</b> (rapiers): longer and harder. Reaches further and lands harder, but recovers slower.</li>
 * <li><b>Destreza</b> (rapiers): the Spanish circle. Recovers faster, a little lighter, and every blow after the first
 * steps around the foe, always the same way round.</li>
 * <li><b>Ginga</b> (bare hands, claws, daggers, rapiers): the rocking step. Each blow after the first rocks to the other
 * side, and the hands come a little quicker.</li>
 * <li><b>Drunken sway</b> (any weapon): blows from odd angles. The string's own swings come in no order, each lurching a
 * step a different way, a little harder and a little slower. A swing picked into a place still comes where it was put.</li>
 * </ul>
 */
public final class Manners {
	/** Where a kind's manner is kept among the string picks: this, then the kind ({@link #kindKey}). */
	public static final String KEY = "~manner/";
	/** How often each player's manner is looked at again (ticks). */
	static final int CHECK_EVERY = 10;
	/** How far each manner's step goes (blocks a tick, as a push). */
	static final double AROUND = 0.34, ROCK = 0.3, LURCH = 0.28;

	public enum Manner {
		PLAIN(1.0F, 1.0F, 0.0, Step.NONE),
		ITALIAN(1.15F, 0.9F, 0.5, Step.NONE, WeaponKind.RAPIER),
		DESTREZA(0.95F, 1.12F, 0.0, Step.AROUND, WeaponKind.RAPIER),
		GINGA(1.0F, 1.08F, 0.0, Step.ROCK, null, WeaponKind.FIST, WeaponKind.CLAW, WeaponKind.DAGGER, WeaponKind.RAPIER),
		DRUNKEN(1.05F, 0.95F, 0.0, Step.LURCH);

		/** How hard its blows land (times plain), how quick they come and recover (times the weapon's), and how much further they reach (blocks). */
		public final float damage, speed;
		public final double reach;
		final Step step;
		/** The kinds it fits ({@code null} for bare hands), or none listed for any. */
		private final @Nullable WeaponKind[] kinds;

		Manner(float damage, float speed, double reach, Step step, @Nullable WeaponKind... kinds) {
			this.damage = damage;
			this.speed = speed;
			this.reach = reach;
			this.step = step;
			this.kinds = kinds;
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		public Component displayName() {
			return Component.translatable("manner." + JaymosPowers.MOD_ID + "." + key());
		}

		/** Whether it can be fought in with the weapon kind {@code kind} ({@code null} for bare hands). */
		public boolean fits(@Nullable WeaponKind kind) {
			if (this == PLAIN || this.kinds.length == 0) {
				return true;
			}
			for (WeaponKind fits : this.kinds) {
				if (fits == kind) {
					return true;
				}
			}
			return false;
		}
	}

	enum Step { NONE, AROUND, ROCK, LURCH }

	/** Client to server: fight {@code kind}'s string ({@link #kindKey}) in the manner at {@code manner} ({@link Manner}'s place). */
	public record Pick(String kind, int manner) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("string_manner"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Pick::kind, ByteBufCodecs.VAR_INT,
			Pick::manner, Pick::new);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	private static final Identifier SPEED_ID = JaymosPowers.id("manner_speed");
	private static final Identifier REACH_ID = JaymosPowers.id("manner_reach");
	/** The manner each player's weapon modifiers were last set for. */
	private static final Map<UUID, Manner> APPLIED = new HashMap<>();
	/** Which side each player's last rocking step went (1 left, -1 right). */
	private static final Map<UUID, Integer> SIDE = new HashMap<>();

	private Manners() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, ctx) -> set(ctx.player(), payload.kind(), payload.manner()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				apply(player);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			APPLIED.remove(handler.player.getUUID());
			SIDE.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			APPLIED.clear();
			SIDE.clear();
		});
	}

	/** The kind a manner is kept for with {@code stack} in hand: its weapon kind, {@code fist} for bare hands, or null for anything else. */
	public static @Nullable String kindKey(ItemStack stack) {
		if (stack.isEmpty()) {
			return "fist";
		}
		WeaponKind kind = WeaponKind.of(stack);
		return kind == null ? null : kind == WeaponKind.FIST ? "fist" : kind.name().toLowerCase(Locale.ROOT);
	}

	/** The weapon kind {@code kindKey} names ({@code null} for bare hands, or for a key that is no kind). */
	static @Nullable WeaponKind kindOf(String kindKey) {
		if (kindKey.equals("fist")) {
			return null;
		}
		try {
			return WeaponKind.valueOf(kindKey.toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** The manner {@code player} chose for {@code kindKey}'s string ({@link Manner#PLAIN} for none). Either side. */
	public static Manner chosen(Player player, String kindKey) {
		List<Integer> saved = player.getAttachedOrElse(StringPicks.PICKS, Map.of()).get(KEY + kindKey);
		Manner[] all = Manner.values();
		if (saved == null || saved.isEmpty() || saved.get(0) < 0 || saved.get(0) >= all.length) {
			return Manner.PLAIN;
		}
		Manner manner = all[saved.get(0)];
		return manner.fits(kindOf(kindKey)) ? manner : Manner.PLAIN;
	}

	/** The manner {@code player} fights in with what's in hand just now. Either side. */
	public static Manner of(Player player) {
		String key = kindKey(player.getMainHandItem());
		// (only with combat mode on: Fights)
		return key == null || !Fights.ours(player) || !open(player, key) ? Manner.PLAIN : chosen(player, key);
	}

	/** Whether {@code player} may fight {@code kindKey}'s string in a manner: as their string is theirs to pick. */
	public static boolean open(Player player, String kindKey) {
		return kindKey.equals(StringPicks.FISTS) || StringPicks.open(player, kindKey);
	}

	/** The manners that fit {@code kindKey}'s string, plain first. */
	public static List<Manner> fitting(String kindKey) {
		WeaponKind kind = kindOf(kindKey);
		List<Manner> out = new java.util.ArrayList<>();
		for (Manner manner : Manner.values()) {
			if ((kindKey.equals("fist") || kind != null) && manner.fits(kind)) {
				out.add(manner);
			}
		}
		return out;
	}

	/** How hard {@code player}'s blow lands for their manner (times plain). */
	public static float damage(Player player) {
		return of(player).damage;
	}

	/** Whether {@code player}'s string comes in no order (the drunken sway). */
	public static boolean drunk(Player player) {
		return of(player) == Manner.DRUNKEN;
	}

	/** {@code player}'s {@code blow}th blow of the string (from 1) starts: their manner's step, from the second on. */
	public static void swung(ServerPlayer player, int blow, boolean lunge) {
		Manner manner = of(player);
		if (lunge || blow < 2 || manner.step == Step.NONE || !player.onGround()) {
			return;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		switch (manner.step) {
			case AROUND -> StepBlows.step(player, facing, 0.15, 1.0, AROUND);
			case ROCK -> {
				int side = -SIDE.getOrDefault(player.getUUID(), -1);
				SIDE.put(player.getUUID(), side);
				StepBlows.step(player, facing, 0.0, side, ROCK);
			}
			case LURCH -> {
				double angle = player.getRandom().nextDouble() * Math.PI * 2.0;
				StepBlows.step(player, facing, Math.cos(angle), Math.sin(angle), LURCH);
			}
			default -> {
			}
		}
	}

	private static void set(ServerPlayer player, String kindKey, int at) {
		Manner[] all = Manner.values();
		if (!player.isAlive() || at < 0 || at >= all.length || !open(player, kindKey) || !fitting(kindKey).contains(all[at])) {
			return;
		}
		Map<String, List<Integer>> picks = new HashMap<>(player.getAttachedOrElse(StringPicks.PICKS, Map.of()));
		if (all[at] == Manner.PLAIN) {
			picks.remove(KEY + kindKey);
		} else {
			picks.put(KEY + kindKey, List.of(at));
		}
		player.setAttached(StringPicks.PICKS, Map.copyOf(picks));
		apply(player);
	}

	/** Sets {@code player}'s swing speed and reach for the manner they fight in with what's in hand. */
	private static void apply(ServerPlayer player) {
		Manner manner = player.isAlive() ? of(player) : Manner.PLAIN;
		AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
		// (already set, unless a respawn has taken the modifiers away since)
		boolean set = speed != null && speed.hasModifier(SPEED_ID);
		if (APPLIED.get(player.getUUID()) == manner && set == (manner.speed != 1.0F)) {
			return;
		}
		APPLIED.put(player.getUUID(), manner);
		if (speed != null) {
			speed.removeModifier(SPEED_ID);
			if (manner.speed != 1.0F) {
				speed.addTransientModifier(new AttributeModifier(SPEED_ID, manner.speed - 1.0F, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
		AttributeInstance reach = player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
		if (reach != null) {
			reach.removeModifier(REACH_ID);
			if (manner.reach != 0.0) {
				reach.addTransientModifier(new AttributeModifier(REACH_ID, manner.reach, AttributeModifier.Operation.ADD_VALUE));
			}
		}
	}
}
