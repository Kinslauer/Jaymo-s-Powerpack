package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

/** The per-player nanite state, stored on the player and synced to everyone nearby. */
public final class NanoAttachments {
	private NanoAttachments() {
	}

	public static final AttachmentType<NanoState> STATE = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "state"),
		builder -> builder
			.initializer(() -> NanoState.DEFAULT)
			.persistent(NanoState.CODEC)
			.copyOnDeath()
			.syncWith(NanoState.STREAM_CODEC, AttachmentSyncPredicate.all())
	);

	/**
	 * Kinetic charge: how much hit energy the nanites are holding (0 to KineticRules.MAX, half hearts), synced so everyone
	 * sees the glow. Gone on death.
	 */
	public static final AttachmentType<Integer> CHARGE = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "charge"),
		builder -> builder
			.initializer(() -> 0)
			.persistent(com.mojang.serialization.Codec.INT)
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	/**
	 * Nanite energy (see EnergyRules): what's left in the pool, kept when you log out, and sent to everyone who can see
	 * you (there's no bar: it shows as how bright the light in your nanites is, and a stutter when you're nearly out).
	 * Full to begin with, and full again after dying.
	 */
	public static final AttachmentType<Float> ENERGY = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "energy"),
		builder -> builder
			.initializer(() -> EnergyRules.MAX)
			.persistent(com.mojang.serialization.Codec.FLOAT)
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.FLOAT, AttachmentSyncPredicate.all())
	);

	/**
	 * Overcharged: struck by lightning with a rod inside you, your energy went past its ceiling (see server.LightningRodServer).
	 * Sent to everyone (the sparks over your cubes), not kept when you log out.
	 */
	public static final AttachmentType<Boolean> OVERCHARGED = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "overcharged"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, AttachmentSyncPredicate.all())
	);

	public static boolean overcharged(final Player player) {
		return Boolean.TRUE.equals(player.getAttached(OVERCHARGED));
	}

	public static float energy(final Player player) {
		final Float energy = player.getAttached(ENERGY);
		return energy != null ? energy : EnergyRules.MAX;
	}

	public static void setEnergy(final Player player, final float energy) {
		final float clamped = Math.max(0.0F, Math.min(EnergyRules.top(player), energy));
		if (Math.abs(clamped - energy(player)) > 1.0E-4F || player.getAttached(ENERGY) == null) {
			player.setAttached(ENERGY, clamped);
		}
	}

	/** On the overworld: the world's settings flags (WorldPowers.FREE_PLAY), kept with the world. */
	public static final AttachmentType<Integer> WORLD_FLAGS = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "world_flags"),
		builder -> builder.initializer(() -> 0).persistent(com.mojang.serialization.Codec.INT)
	);

	/** On the overworld: every Nanite Cocoon in the world, by its owner's id (see server.CocoonServer). */
	public static final AttachmentType<java.util.Map<String, java.util.List<net.minecraft.core.GlobalPos>>> COCOONS_WORLD = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "cocoons_world"),
		builder -> builder.persistent(com.mojang.serialization.Codec.unboundedMap(com.mojang.serialization.Codec.STRING,
			net.minecraft.core.GlobalPos.CODEC.listOf()))
	);
	/**
	 * Where you came into each world (by the world's id): in the Nether that's the portal back, which the scan points to as
	 * home there (see server HomeServer). Kept when you log out, and after dying.
	 */
	public static final AttachmentType<java.util.Map<String, net.minecraft.core.BlockPos>> WAY_BACK = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "way_back"),
		builder -> builder
			.persistent(com.mojang.serialization.Codec.unboundedMap(com.mojang.serialization.Codec.STRING, net.minecraft.core.BlockPos.CODEC))
			.copyOnDeath()
	);

	/**
	 * What your nanites pick up, leave and eat (see pickup PickupFilter): kept, and sent to you alone (the pickup screen
	 * shows it).
	 */
	public static final AttachmentType<com.jaymospowers.power.nanite.pickup.PickupFilter> PICKUP = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "pickup"),
		builder -> builder
			.persistent(com.jaymospowers.power.nanite.pickup.PickupFilter.CODEC)
			.copyOnDeath()
			.syncWith(com.jaymospowers.power.nanite.pickup.PickupFilter.STREAM_CODEC, AttachmentSyncPredicate.targetOnly())
	);

	/**
	 * Sharing energy: on the player giving it, the entity id of the one taking it (see ShareRules). Synced so everyone sees
	 * the stream of cubes between the two; not saved (it stops when you leave).
	 */
	public static final AttachmentType<Integer> SHARING = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "sharing"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	/** The entity id of the one this player is sharing energy with, or 0. */
	public static int sharing(final net.minecraft.world.entity.Entity player) {
		return player.getAttachedOrElse(SHARING, 0);
	}

	/** Your own Nanite Cocoons: a copy of the world's list, for your energy and your own game (the scan, the beams over them). */
	public static final AttachmentType<java.util.List<net.minecraft.core.GlobalPos>> COCOONS = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "cocoons"),
		builder -> builder
			.copyOnDeath()
			.syncWith(net.minecraft.core.GlobalPos.STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list(8)), AttachmentSyncPredicate.targetOnly())
	);

	/** On the overworld: the powers switched off for everyone in this world (see WorldPowers), kept with the world. */
	public static final AttachmentType<Long> WORLD_OFF = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "world_off"),
		builder -> builder.initializer(() -> 0L).persistent(com.mojang.serialization.Codec.LONG)
	);

	/**
	 * The suit's enchantments (see SuitEnchants): kept with your nanites, through death too, and synced to everyone (the
	 * game needs them on both sides, and the suit shimmers with them).
	 */
	public static final AttachmentType<net.minecraft.world.item.enchantment.ItemEnchantments> SUIT_ENCHANTS = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_enchantments"),
		builder -> builder
			.persistent(net.minecraft.world.item.enchantment.ItemEnchantments.CODEC)
			.copyOnDeath()
			.syncWith(net.minecraft.world.item.enchantment.ItemEnchantments.STREAM_CODEC, AttachmentSyncPredicate.all())
	);

	/**
	 * The suit's enchantments switched off (in the power wheel, or left off because they clash with one that's on, see
	 * SuitEnchants): kept and synced the same way. Everything the suit has that isn't on this list is on.
	 */
	public static final AttachmentType<java.util.List<net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment>>> SUIT_OFF =
		AttachmentRegistry.create(
			Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_enchantments_off"),
			builder -> builder
				.persistent(net.minecraft.world.item.enchantment.Enchantment.CODEC.listOf())
				.copyOnDeath()
				.syncWith(net.minecraft.world.item.enchantment.Enchantment.STREAM_CODEC.apply(net.minecraft.network.codec.ByteBufCodecs.list()),
					AttachmentSyncPredicate.all())
		);

	/**
	 * What the nanites have grown from what they were fed (see {@link Upgrades}, packed), kept through death, and synced to
	 * everyone (the light in your cubes is your energy's share of what they can hold).
	 */
	public static final AttachmentType<Integer> UPGRADES = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "upgrades"),
		builder -> builder
			.persistent(com.mojang.serialization.Codec.INT)
			.copyOnDeath()
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	/** What the nanites have taken in (see {@link Inside}): kept with them, through death too; only its owner's game is told it all. */
	public static final AttachmentType<Inside> INSIDE = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "inside"),
		builder -> builder
			.persistent(Inside.CODEC)
			.copyOnDeath()
			.syncWith(Inside.STREAM_CODEC, AttachmentSyncPredicate.targetOnly())
	);
	/** How it looks to everyone (see {@link InsideLook}): worked out from INSIDE, never saved. */
	public static final AttachmentType<InsideLook> INSIDE_LOOK = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "inside_look"),
		builder -> builder.syncWith(InsideLook.STREAM_CODEC, AttachmentSyncPredicate.all())
	);

	/**
	 * How the suit looks beside its colors (see Looks: plate style, chest light, eyes, wings, cape, pattern, companion), as
	 * its owner picked: sent and synced as the colors are.
	 */
	public static final AttachmentType<Integer> LOOKS = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_looks"),
		builder -> builder
			.copyOnDeath()
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	/**
	 * The suit's colors (see SuitColors), as its owner picked them on the powers screen: sent by their game on joining
	 * and whenever they change, and synced to everyone so they all see the same suit. Not saved: it comes back on joining.
	 */
	public static final AttachmentType<Integer> SUIT_COLORS = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_colors"),
		builder -> builder
			.copyOnDeath()
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	/**
	 * The gloves (the gauntlets over the hands and forearms): a piece of their own, with no armor slot, above the four
	 * slot bits (SuitRules.bit).
	 */
	public static final int SUIT_GLOVES = 16;
	/** The flight set: just the boots and the gloves, for flying and thrusting. */
	public static final int SUIT_FLIGHT = 8 | SUIT_GLOVES;
	/** Every suit piece. */
	public static final int SUIT_ALL = 31;

	/**
	 * Which suit pieces are called on (SuitRules.bit: helmet 1, chest 2, legs 4, boots 8): all four when the suit goes on
	 * whole, or one at a time with the piece keys (SuitCall). Kept with your nanites, and synced so everyone sees which
	 * plates pour on.
	 */
	public static final AttachmentType<Integer> SUIT_PIECES = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_pieces"),
		builder -> builder
			.initializer(() -> SUIT_ALL)
			.persistent(com.mojang.serialization.Codec.INT)
			.copyOnDeath()
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	/**
	 * The last piece call, for the body's reaction (the hand up to catch the helmet, the boots' stamp): the game time
	 * times 16 plus the piece's bit (0 for the whole suit). Synced, not kept.
	 */
	public static final AttachmentType<Long> SUIT_CALL = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_call"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	// Low five bits are missing plates, the next five are dents.
	public static final AttachmentType<Integer> SKIN = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "skin"),
		builder -> builder.persistent(com.mojang.serialization.Codec.INT)
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Integer> OFFERED = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "offered_piece"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Long> GUARD_START = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "guard_start"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Long> DART_MARK = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "dart_mark"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	public static final AttachmentType<com.jaymospowers.power.nanite.server.SuitSkin> REPAIRS = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "repairs"), builder -> builder.initializer(com.jaymospowers.power.nanite.server.SuitSkin::new));

	/**
	 * (Andy's nanite suit pick r1) A torn plate's cubes on their way back to you: where they came off and the game time they
	 * started back ({@link #LOOSE_TICKS} to reach you). Synced so everyone sees them tumble back over the ground.
	 */
	public record Loose(double x, double y, double z, long start) {
		public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Loose> STREAM =
			net.minecraft.network.codec.StreamCodec.composite(
				net.minecraft.network.codec.ByteBufCodecs.DOUBLE, Loose::x, net.minecraft.network.codec.ByteBufCodecs.DOUBLE, Loose::y,
				net.minecraft.network.codec.ByteBufCodecs.DOUBLE, Loose::z, net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, Loose::start, Loose::new);
	}

	/** How long (ticks) a torn plate takes to come back to you. */
	public static final int LOOSE_TICKS = 200;
	public static final AttachmentType<Loose> LOOSE = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "loose_plate"),
		builder -> builder.syncWith(Loose.STREAM, AttachmentSyncPredicate.all()));

	public static final AttachmentType<java.util.Map<Integer, String>> ELEMENTS = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_elements"),
		builder -> builder.persistent(com.mojang.serialization.Codec.unboundedMap(
			com.mojang.serialization.Codec.STRING.xmap(Integer::valueOf, Object::toString),
			com.mojang.serialization.Codec.STRING)).copyOnDeath());

	/** Separate air store for the sealed suit (ticks, 0 to SuitSeal.AIR_MAX). Full again after dying. */
	public static final AttachmentType<Integer> AIR = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_air"),
		builder -> builder
			.initializer(() -> com.jaymospowers.power.nanite.server.SuitSeal.AIR_MAX)
			.persistent(com.mojang.serialization.Codec.INT)
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** Whether the sealed suit's air store is actively draining (drives the thin HUD bar). */
	public static final AttachmentType<Boolean> AIR_DRAINING = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_air_draining"),
		builder -> builder
			.initializer(() -> false)
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** Game time until which the suit's plates glow hot from atmospheric reentry. Synced to everyone. */
	public static final AttachmentType<Long> REENTRY_GLOW = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "reentry_glow"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** Server-only cooldown: game time until the auto-seal air-blackout rescue may fire again. */
	public static final AttachmentType<Long> AIR_REVIVE_AT = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "air_revive_at"),
		builder -> builder.persistent(com.mojang.serialization.Codec.LONG));

	public static int skin(net.minecraft.world.entity.Entity entity) {
		Integer skin = entity.getAttached(SKIN);
		return skin == null ? 0 : skin;
	}

	public static int available(net.minecraft.world.entity.Entity entity) {
		return suitPieces(entity) & ~skin(entity);
	}

	public static int suitPieces(final net.minecraft.world.entity.Entity entity) {
		final Integer pieces = entity.getAttached(SUIT_PIECES);
		return pieces != null ? pieces & SUIT_ALL : SUIT_ALL;
	}

	public static void setSuitPieces(final net.minecraft.world.entity.Entity entity, final int pieces) {
		if (suitPieces(entity) != (pieces & SUIT_ALL) || entity.getAttached(SUIT_PIECES) == null) {
			entity.setAttached(SUIT_PIECES, pieces & SUIT_ALL);
		}
	}

	public static int charge(final Player player) {
		final Integer charge = player.getAttached(CHARGE);
		return charge != null ? charge : 0;
	}

	public static void setCharge(final Player player, final int charge) {
		player.setAttached(CHARGE, Math.max(0, Math.min(KineticRules.MAX, charge)));
	}

	/**
	 * The decoy: on a player, the id of their decoy while it's out (you're see-through until it comes back); on the
	 * decoy itself (a mannequin), the id of the player it's a copy of. Synced so everyone draws both right; not saved
	 * (a decoy never outlasts the session).
	 */
	public static final AttachmentType<Integer> DECOY = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "decoy"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);
	public static final AttachmentType<Integer> DECOY_OF = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "decoy_of"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	/** Giant and tiny: which size you are (SizeRules), kept when you log out, synced so everyone knows. Back to normal on death. */
	public static final AttachmentType<Integer> SIZE = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "size"),
		builder -> builder
			.initializer(() -> 0)
			.persistent(com.mojang.serialization.Codec.INT)
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	public static int size(final Player player) {
		final Integer size = player.getAttached(SIZE);
		return size != null ? size : SizeRules.NORMAL;
	}

	/** The entity id of this player's decoy, or 0 if none is out. */
	public static int decoy(final Player player) {
		final Integer id = player.getAttached(DECOY);
		return id != null ? id : 0;
	}

	/** The entity id of the player this is a decoy of, or 0 if it isn't one. */
	public static int decoyOf(final net.minecraft.world.entity.Entity entity) {
		final Integer id = entity.getAttached(DECOY_OF);
		return id != null ? id : 0;
	}

	public static void init() {
		// Loading this class registers the attachment.
	}

	public static NanoState get(final Player player) {
		final NanoState state = player.getAttached(STATE);
		return state != null ? state : NanoState.DEFAULT;
	}

	public static void set(final Player player, final NanoState state) {
		player.setAttached(STATE, state);
	}

	/**
	 * Riding the Lattice as the scout swarm (see LatticeRideRules): the world says so, and both sides let you through Lattice
	 * while it does. Sent to you alone, not kept when you log out.
	 */
	public static final AttachmentType<Boolean> LATTICE_RIDE = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "lattice_ride"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly())
	);

	public static boolean latticeRiding(final Player player) {
		return Boolean.TRUE.equals(player.getAttached(LATTICE_RIDE));
	}
}
