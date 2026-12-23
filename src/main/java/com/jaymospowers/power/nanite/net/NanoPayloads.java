package com.jaymospowers.power.nanite.net;

import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Messages from a player's game to the world (client to server). The server always
 * double-checks them, so a modified client can't do anything a normal one couldn't.
 */
public final class NanoPayloads {
	private NanoPayloads() {
	}

	/** "Turn me into the block at this spot" (sent on a double-crouch). */
	public record Disguise(BlockPos pos) implements CustomPacketPayload {
		public static final Type<Disguise> TYPE = new Type<>(id("disguise"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Disguise> CODEC =
			StreamCodec.composite(BlockPos.STREAM_CODEC, Disguise::pos, Disguise::new);

		@Override
		public Type<Disguise> type() {
			return TYPE;
		}
	}

	/** A simple request with no extra data, like "snap to the grid" or "change back". */
	public record Action(int action) implements CustomPacketPayload {
		public static final int SNAP = 0;
		public static final int UNDISGUISE = 1;
		public static final int SQUEEZE = 2;
		public static final int EXPEL = 3;
		// (4 and 5 were the ball's: the ball is gone, Andy 2026-12-10)
		/** Come apart into the scout swarm (crouch + jump). */
		public static final int SWARM = 6;
		/** Pull back together out of the swarm (crouch + jump again). */
		public static final int UNSWARM = 7;
		/** Spread out into the shield wall (the wall key went down). */
		public static final int WALL = 8;
		/** Pull the wall back in (the wall key came up). */
		public static final int UNWALL = 9;
		/** Suit up, or take the suit off (the suit key). */
		public static final int SUIT = 10;
		/** Light the thrusters (jump twice quickly in the air, or jump while gliding). */
		public static final int THRUST = 11;
		/** Cut the thrusters (jump twice quickly while flying on them). */
		public static final int UNTHRUST = 12;
		/** Go back to your own skin (double-tap crouch while copying someone's). */
		public static final int UNMIMIC = 13;
		/** Let go of the grapple arm's hold. */
		public static final int UNGRAPPLE = 14;
		/** The grapple arm has reeled you up to a wall: the six legs take hold of it, if they're open. */
		public static final int GRAPPLE_ARRIVED = 15;
		/** Stop copying a mob: back to your own body. */
		public static final int UNMOB = 16;
		/** Crouch + punch with kinetic charge stored: let it all out as a blast. */
		public static final int KINETIC = 17;
		/** Send a decoy out, or (one already out) call it back. */
		public static final int DECOY = 18;
		/** The size key: giant (or, crouching, tiny), or back to your own size. */
		public static final int SIZE = 19;
		// (20 was the ball key)
		/** The glider key: open the glider in mid-air (no fall needed first). */
		public static final int GLIDE = 21;
		/** The kinetic blast key: let the charge out (no crouch needed). */
		public static final int KINETIC_KEY = 22;
		/** The bridge key: stretch a bridge across the gap in front of you. */
		public static final int BRIDGE = 23;
		/** The legs form key or wheel slot: your lower half into nanites, or back (Andy's pick l1). */
		public static final int LEGS = 24;
		/** The power wheel's giant: grow (whether or not crouch is held). */
		public static final int SIZE_GIANT = 25;
		/** The power wheel's tiny: shrink (whether or not crouch is held). */
		public static final int SIZE_TINY = 26;
		/** In the legs form: rise up onto six legs, or settle back down (Andy's pick r1). */
		public static final int RISE = 27;
		// (28 was the ball's bowling)
		/** A scan pulse went out (your game draws it): where powers cost energy, the world takes its cost. */
		public static final int SCAN = 29;
		/** The suit key with an enchanted book in hand: the suit soaks up its enchantments (see SuitEnchants). */
		public static final int SOAK = 30;
		/** (Andy's nanite pick Q9) Upload your stack: once every power is open, the swarm keeps a copy of you as you are now. */
		public static final int UPLOAD = 31;
		/** Left mouse held long enough: the long punch (Andy's picks p1 to p7). */
		public static final int PUNCH = 32;
		/** Still held after a long punch landed: the barrage starts (pick b1). */
		public static final int BARRAGE = 33;
		/** Let go: the barrage stops. */
		public static final int UNBARRAGE = 34;
		/** (Andy's nanite suit pick x1) put the four legs out of your back, or draw them in (from your own body: into the legs form with them out). */
		public static final int BACK_LEGS = 35;
		/** (pick x5) the legs' all-out switch, on or off. */
		public static final int ALL_OUT = 36;
		/** (pick x7) holding attack on the foe in the legs' reach that your crosshair is on: the legs take hold and pull. */
		public static final int TUG = 37;
		/** Let go of the attack key: the legs let go of their tug. */
		public static final int UNTUG = 38;
		/** (pick r2) your game has you hanging on the legs on a wall or under a ceiling, or not any more. */
		public static final int HANG = 39;
		public static final int UNHANG = 40;
		/** Call the suit's helmet on or off by itself (SuitCall); chest, legs and boots follow. */
		public static final int SUIT_HELMET = 70;
		public static final int SUIT_CHEST = 71;
		public static final int SUIT_LEGS = 72;
		public static final int SUIT_BOOTS = 73;
		/** The gloves by themselves, and the flight set (just the boots and gloves, for flying and thrusting). */
		public static final int SUIT_GLOVES = 74;
		public static final int SUIT_FLIGHT = 75;
		public static final int DART = 76;
		/** (Andy's nanite suit picks a1, f9) the pod: your swarm called out of its chamber to you, sent to the friend you aim at, called back. */
		public static final int POD_CALL = 77;
		public static final int POD_SEND = 78;
		public static final int POD_RECALL = 79;
		/** (Andy's nanite mob picks u1 to u10) The Unbound: into it, its stream on and off, right click down and up, into three and back. */
		public static final int UNBOUND = 80;
		public static final int UNBOUND_FIRE = 81;
		public static final int UNBOUND_UNFIRE = 82;
		public static final int UNBOUND_AIM = 83;
		public static final int UNBOUND_UNAIM = 84;
		public static final int UNBOUND_SPLIT = 85;
		/** Crouch + the suit key with something nanites grow on in hand: fed to them (see Upgrades). */
		public static final int FEED = 86;
		/** The wheel's Growth page: feed a track from anywhere in your inventory (this plus the track's order, five of them). */
		public static final int GROW = 87;
		/** Sprint pressed while gliding on the elytra inside you: a boost (see server.ElytraServer). */
		public static final int ELYTRA_BOOST = 92;
		/** The grapple arm has hold of a mob: a double-click (pull it to you), letting go of the button, one click held (it holds you). */
		public static final int YANK_PULL = 93;
		public static final int UNYANK = 94;
		public static final int YANK_HOLD = 95;
		/** The building platform: raise it under you, or take it in; take it in; slide it a block (plus the way's number, 0 to 3). */
		public static final int PLATFORM = 96;
		public static final int UNPLATFORM = 97;
		public static final int PLATFORM_SLIDE = 98;
		/** Riding the Lattice as the scout swarm: get on, and get off (98 to 101 are the platform's slides). */
		public static final int LATTICE_RIDE = 102;
		public static final int LATTICE_OFF = 103;
		/** The visor's threat arrows switched on, or off (they start off): the world only looks for threats for those who want them. */
		public static final int THREATS_ON = 104;
		public static final int THREATS_OFF = 105;
		/** Sharing your energy with the friend you're looking at, or stopping (see server ShareServer). */
		public static final int SHARE = 106;

		public static final Type<Action> TYPE = new Type<>(id("action"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, Action::action, Action::new);

		@Override
		public Type<Action> type() {
			return TYPE;
		}
	}

	/** Player to world: which gestures this player has switched on (Gestures bits); sent on joining and on any change. */
	public record GestureBits(int bits) implements CustomPacketPayload {
		public static final Type<GestureBits> TYPE = new Type<>(id("gestures"));
		public static final StreamCodec<RegistryFriendlyByteBuf, GestureBits> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, GestureBits::bits, GestureBits::new);

		@Override
		public Type<GestureBits> type() {
			return TYPE;
		}
	}

	/** How the suit looks beside its colors, as the player picked it (see Looks: every part, packed). */
	public record LookPick(int packed) implements CustomPacketPayload {
		public static final Type<LookPick> TYPE = new Type<>(id("suit_looks"));
		public static final StreamCodec<RegistryFriendlyByteBuf, LookPick> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, LookPick::packed, LookPick::new);

		@Override
		public Type<LookPick> type() {
			return TYPE;
		}
	}

	/** The suit's colors as the player picked them (see SuitColors: plates and lights, packed). */
	public record SuitColorPick(int packed) implements CustomPacketPayload {
		public static final Type<SuitColorPick> TYPE = new Type<>(id("suit_colors"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SuitColorPick> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, SuitColorPick::packed, SuitColorPick::new);

		@Override
		public Type<SuitColorPick> type() {
			return TYPE;
		}
	}

	/** Flip one of the /nano switches (feature bit, on or off). */
	public record Toggle(long feature, boolean on) implements CustomPacketPayload {
		public static final Type<Toggle> TYPE = new Type<>(id("toggle"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Toggle> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_LONG, Toggle::feature, ByteBufCodecs.BOOL, Toggle::on, Toggle::new);

		@Override
		public Type<Toggle> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: someone with a nanite body hit a wall while gliding (speed in blocks per
	 * second, and which way they were flying). Their cubes splat out farther the faster they hit.
	 */
	public record Splat(int entityId, float speed, float dirX, float dirZ) implements CustomPacketPayload {
		public static final Type<Splat> TYPE = new Type<>(id("splat"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Splat> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Splat::entityId,
			ByteBufCodecs.FLOAT, Splat::speed,
			ByteBufCodecs.FLOAT, Splat::dirX,
			ByteBufCodecs.FLOAT, Splat::dirZ,
			Splat::new
		);

		@Override
		public Type<Splat> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: someone with a nanite body just made a superhero landing ({@code power} 0 to 1, by how far they
	 * fell; {@code radius}: how far the shockwave reached, in blocks). They drop to one knee and their legs burst out.
	 */
	/** A soft landing (the cushion, instead of a hard fall): the body gives at the knees and a few cubes splash out (power 0 to 1). */
	public record SoftLanding(int entityId, float power) implements CustomPacketPayload {
		public static final Type<SoftLanding> TYPE = new Type<>(id("soft_landing"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SoftLanding> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SoftLanding::entityId,
			ByteBufCodecs.FLOAT, SoftLanding::power,
			SoftLanding::new
		);

		@Override
		public Type<SoftLanding> type() {
			return TYPE;
		}
	}

	public record Slam(int entityId, float power, float radius) implements CustomPacketPayload {
		public static final Type<Slam> TYPE = new Type<>(id("slam"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Slam> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Slam::entityId,
			ByteBufCodecs.FLOAT, Slam::power,
			ByteBufCodecs.FLOAT, Slam::radius,
			Slam::new
		);

		@Override
		public Type<Slam> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: someone let their kinetic charge out as a blast ({@code power} 0 to 1, how full it was;
	 * {@code reach} how far it went, in blocks; {@code spread} how wide, in degrees either side of where they looked;
	 * {@code flame}: Flame set it alight). Their body flashes violet as the light rushes out.
	 */
	public record Blast(int entityId, float power, float reach, float spread, boolean flame) implements CustomPacketPayload {
		public static final Type<Blast> TYPE = new Type<>(id("blast"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Blast> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Blast::entityId,
			ByteBufCodecs.FLOAT, Blast::power,
			ByteBufCodecs.FLOAT, Blast::reach,
			ByteBufCodecs.FLOAT, Blast::spread,
			ByteBufCodecs.BOOL, Blast::flame,
			Blast::new
		);

		@Override
		public Type<Blast> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: a decoy has gone back to the player it's a copy of ({@code ownerId}): it fell to pieces at
	 * ({@code x}, {@code y}, {@code z}) and its cubes fly back from there. {@code torn}: it was torn apart (rather than
	 * called back or out of time).
	 */
	/** World to players: the powers switched off for everyone in this world (feature bits; see WorldPowers). */
	/** What this world's owner has set for everyone: the powers switched off, and the world's flags (see WorldPowers). */
	public record WorldOff(long off, int flags) implements CustomPacketPayload {
		public static final Type<WorldOff> TYPE = new Type<>(id("world_off"));
		public static final StreamCodec<RegistryFriendlyByteBuf, WorldOff> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_LONG, WorldOff::off, ByteBufCodecs.VAR_INT, WorldOff::flags, WorldOff::new);

		@Override
		public Type<WorldOff> type() {
			return TYPE;
		}
	}

	public record DecoyBack(int ownerId, float x, float y, float z, boolean torn) implements CustomPacketPayload {
		public static final Type<DecoyBack> TYPE = new Type<>(id("decoy_back"));
		public static final StreamCodec<RegistryFriendlyByteBuf, DecoyBack> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, DecoyBack::ownerId,
			ByteBufCodecs.FLOAT, DecoyBack::x,
			ByteBufCodecs.FLOAT, DecoyBack::y,
			ByteBufCodecs.FLOAT, DecoyBack::z,
			ByteBufCodecs.BOOL, DecoyBack::torn,
			DecoyBack::new
		);

		@Override
		public Type<DecoyBack> type() {
			return TYPE;
		}
	}

	/** "Spell this out with my body" ({@code /nano say}, {@code /nano emote}, the emote key); the world cleans it again. */
	public record Say(String text) implements CustomPacketPayload {
		public static final Type<Say> TYPE = new Type<>(id("say"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Say> CODEC =
			StreamCodec.composite(ByteBufCodecs.stringUtf8(64), Say::text, Say::new);

		@Override
		public Type<Say> type() {
			return TYPE;
		}
	}

	/** "Copy this player's (or mannequin's) skin" (sent on a double-crouch while looking at them). */
	/** Copy the mob with this id (double-tap crouch while looking at it). */
	public record CopyMob(int entityId) implements CustomPacketPayload {
		public static final Type<CopyMob> TYPE = new Type<>(id("copy_mob"));
		public static final StreamCodec<RegistryFriendlyByteBuf, CopyMob> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, CopyMob::entityId, CopyMob::new);

		@Override
		public Type<CopyMob> type() {
			return TYPE;
		}
	}

	public record Mimic(int entityId) implements CustomPacketPayload {
		public static final Type<Mimic> TYPE = new Type<>(id("mimic"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Mimic> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, Mimic::entityId, Mimic::new);

		@Override
		public Type<Mimic> type() {
			return TYPE;
		}
	}

	/** Player to world: the grapple arm at a far mob, to grab it (see YankRules). */
	public record Yank(int entityId) implements CustomPacketPayload {
		public static final Type<Yank> TYPE = new Type<>(id("yank"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Yank> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, Yank::entityId, Yank::new);

		@Override
		public Type<Yank> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: this player's grapple arm has had hold of this mob since this tick (the world's clock), or, with a mob
	 * of -1, has let go of it.
	 */
	public record YankArm(int playerId, int entityId, long start) implements CustomPacketPayload {
		public static final Type<YankArm> TYPE = new Type<>(id("yank_arm"));
		public static final StreamCodec<RegistryFriendlyByteBuf, YankArm> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, YankArm::playerId,
			ByteBufCodecs.VAR_INT, YankArm::entityId,
			ByteBufCodecs.VAR_LONG, YankArm::start,
			YankArm::new
		);

		@Override
		public Type<YankArm> type() {
			return TYPE;
		}
	}

	/** Right-clicked a far block with an empty hand: the grapple arm grabs this spot (the world checks it can see it). */
	public record Grapple(Vec3 point) implements CustomPacketPayload {
		public static final Type<Grapple> TYPE = new Type<>(id("grapple"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Grapple> CODEC =
			StreamCodec.composite(Vec3.STREAM_CODEC, Grapple::point, Grapple::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: a block dug with a nano tool broke and what it dropped went straight into the digger's inventory;
	 * their other arm grabs it from where it popped out ({@code x}, {@code y}, {@code z}), see DropGrab and GrabLook.
	 */
	public record Grab(int playerId, float x, float y, float z, java.util.List<ItemStack> items) implements CustomPacketPayload {
		public static final Type<Grab> TYPE = new Type<>(id("grab"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Grab> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Grab::playerId,
			ByteBufCodecs.FLOAT, Grab::x,
			ByteBufCodecs.FLOAT, Grab::y,
			ByteBufCodecs.FLOAT, Grab::z,
			ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(3)), Grab::items,
			Grab::new
		);

		@Override
		public Type<Grab> type() {
			return TYPE;
		}
	}

	/** "Switch this suit enchantment on (or off)" (from the power wheel; see SuitEnchanting.toggle). */
	public record SuitEnchant(net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment, boolean on)
		implements CustomPacketPayload {
		public static final Type<SuitEnchant> TYPE = new Type<>(id("suit_enchant"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SuitEnchant> CODEC = StreamCodec.composite(
			net.minecraft.world.item.enchantment.Enchantment.STREAM_CODEC, SuitEnchant::enchantment, ByteBufCodecs.BOOL, SuitEnchant::on, SuitEnchant::new);

		@Override
		public Type<SuitEnchant> type() {
			return TYPE;
		}
	}

	/**
	 * Player to world, about what's inside their nanites (see com.jaymospowers.power.nanite.form.Inside): take in what's held,
	 * take one out for real, form one in the hand (value: its kind), the "Keep things with nanites" switch (value: 1 on),
	 * open the pocket, or the suit key pressed while crouching (whichever of those fits what's in the hand, or the suit).
	 */
	public record InsideAct(int act, int value) implements CustomPacketPayload {
		public static final int TAKE_IN = 0;
		public static final int TAKE_OUT = 1;
		public static final int FORM = 2;
		public static final int KEEP = 3;
		public static final int POCKET = 4;
		public static final int KEY = 5;

		public static final Type<InsideAct> TYPE = new Type<>(id("inside"));
		public static final StreamCodec<RegistryFriendlyByteBuf, InsideAct> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, InsideAct::act, ByteBufCodecs.VAR_INT, InsideAct::value, InsideAct::new);

		@Override
		public Type<InsideAct> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: a digital firework (a boost on the elytra inside, see FireworkLook): a stream of the player's cubes
	 * shoots from where they boosted to where it bursts ({@code ticks} from now) into a picture, and streams back to them.
	 */
	public record Firework(int playerId, net.minecraft.world.phys.Vec3 from, net.minecraft.world.phys.Vec3 at, int ticks) implements CustomPacketPayload {
		public static final Type<Firework> TYPE = new Type<>(id("firework"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Firework> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Firework::playerId, net.minecraft.world.phys.Vec3.STREAM_CODEC, Firework::from,
			net.minecraft.world.phys.Vec3.STREAM_CODEC, Firework::at, ByteBufCodecs.VAR_INT, Firework::ticks, Firework::new);

		@Override
		public Type<Firework> type() {
			return TYPE;
		}
	}

	/**
	 * A thing going into a player's nanites ({@code in}), coming out ({@code out}, into their hand when {@code toHand}), or
	 * both at once (a swap), for everyone's game to show (TakeLook): lifting off the palm and spiralling up the arm into
	 * them, or pouring down the arm and printing in the hand.
	 */
	public record InsideFx(int playerId, net.minecraft.world.item.ItemStack in, net.minecraft.world.item.ItemStack out, boolean offHand, boolean toHand)
		implements CustomPacketPayload {
		public static final Type<InsideFx> TYPE = new Type<>(id("inside_fx"));
		public static final StreamCodec<RegistryFriendlyByteBuf, InsideFx> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, InsideFx::playerId, net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC, InsideFx::in,
			net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC, InsideFx::out, ByteBufCodecs.BOOL, InsideFx::offHand,
			ByteBufCodecs.BOOL, InsideFx::toHand, InsideFx::new);

		@Override
		public Type<InsideFx> type() {
			return TYPE;
		}
	}

	/** World to players: this player just soaked an enchanted book into their suit (its light pours into them, see SoakLook). */
	public record Soak(int playerId, boolean mainHand) implements CustomPacketPayload {
		public static final Type<Soak> TYPE = new Type<>(id("soak"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Soak> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, Soak::playerId, ByteBufCodecs.BOOL, Soak::mainHand, Soak::new);

		@Override
		public Type<Soak> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: this player's nanites grew a level from {@code item}. Everyone's game shows it (UpgradeLook): it lifts
	 * out above them, a ring of light, its cubes reshuffle, a chime, and the new level floats up.
	 */
	public record UpgradeFx(int playerId, ItemStack item, int level) implements CustomPacketPayload {
		public static final Type<UpgradeFx> TYPE = new Type<>(id("upgrade_fx"));
		public static final StreamCodec<RegistryFriendlyByteBuf, UpgradeFx> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, UpgradeFx::playerId, ItemStack.OPTIONAL_STREAM_CODEC, UpgradeFx::item, ByteBufCodecs.VAR_INT, UpgradeFx::level,
			UpgradeFx::new);

		@Override
		public Type<UpgradeFx> type() {
			return TYPE;
		}
	}

	/**
	 * Tock (the nanites' AI) asks your game to do something only it can: send out a scan pulse ({@link #SCAN}, asked for in chat),
	 * or show how a power works on a tip card the first time it's useful ({@link #TEACH}, {@code arg} the power's feature bit).
	 */
	public record TockOrder(int what, long arg) implements CustomPacketPayload {
		/** {@link #OPENED}: a power just opened to you ({@code arg} its bit): Tock shows it if awake, else the card alone. */
		public static final int SCAN = 0, TEACH = 1, OPENED = 2;
		public static final Type<TockOrder> TYPE = new Type<>(id("tock_order"));
		public static final StreamCodec<RegistryFriendlyByteBuf, TockOrder> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, TockOrder::what, ByteBufCodecs.VAR_LONG, TockOrder::arg, TockOrder::new);

		@Override
		public Type<TockOrder> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: a player's back legs did something worth drawing ({@link #STRIKE} a blow at {@code target},
	 * {@link #BRACE} a hold against a push, {@link #BURST} burst apart into loose cubes, {@link #TUG} a pull at {@code target},
	 * {@link #CRISIS} burst out by themselves to save them); {@code leg} is which leg (0 to 5).
	 */
	public record LegFx(int playerId, int kind, int leg, int target) implements CustomPacketPayload {
		public static final int STRIKE = 0, BRACE = 1, BURST = 2, TUG = 3, CRISIS = 4;
		public static final Type<LegFx> TYPE = new Type<>(id("leg_fx"));
		public static final StreamCodec<RegistryFriendlyByteBuf, LegFx> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, LegFx::playerId,
			ByteBufCodecs.VAR_INT, LegFx::kind,
			ByteBufCodecs.VAR_INT, LegFx::leg,
			ByteBufCodecs.VAR_INT, LegFx::target,
			LegFx::new
		);

		@Override
		public Type<LegFx> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: a swarm streaming between a body ({@code entityId}) and a Nanite Chamber's spot (or a pod): into it
	 * ({@code into}, out of the body), or out of it into the body (Andy's nanite suit pick v1: "an animation of nanites spilling
	 * into/out of the chamber").
	 */
	public record Spill(int entityId, float x, float y, float z, boolean into) implements CustomPacketPayload {
		public static final Type<Spill> TYPE = new Type<>(id("spill"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Spill> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Spill::entityId,
			ByteBufCodecs.FLOAT, Spill::x,
			ByteBufCodecs.FLOAT, Spill::y,
			ByteBufCodecs.FLOAT, Spill::z,
			ByteBufCodecs.BOOL, Spill::into,
			Spill::new
		);

		@Override
		public Type<Spill> type() {
			return TYPE;
		}
	}

	/** A nanite spider's strand of cubes: from the spider to whoever it reels in (entity ids), when it was shot and for how long it pulls (ticks). */
	public record Strand(int from, int to, int shoot, int total) implements CustomPacketPayload {
		public static final Type<Strand> TYPE = new Type<>(id("strand"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Strand> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Strand::from,
			ByteBufCodecs.VAR_INT, Strand::to,
			ByteBufCodecs.VAR_INT, Strand::shoot,
			ByteBufCodecs.VAR_INT, Strand::total,
			Strand::new
		);

		@Override
		public Type<Strand> type() {
			return TYPE;
		}
	}

	/** World to players: an arrow just slipped through someone's nanite body (see ArrowRules): where, and which way it was going. */
	public record ArrowThrough(int entityId, int arrowId, float x, float y, float z, float dirX, float dirY, float dirZ) implements CustomPacketPayload {
		public static final Type<ArrowThrough> TYPE = new Type<>(id("arrow_through"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ArrowThrough> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ArrowThrough::entityId,
			ByteBufCodecs.VAR_INT, ArrowThrough::arrowId,
			ByteBufCodecs.FLOAT, ArrowThrough::x,
			ByteBufCodecs.FLOAT, ArrowThrough::y,
			ByteBufCodecs.FLOAT, ArrowThrough::z,
			ByteBufCodecs.FLOAT, ArrowThrough::dirX,
			ByteBufCodecs.FLOAT, ArrowThrough::dirY,
			ByteBufCodecs.FLOAT, ArrowThrough::dirZ,
			ArrowThrough::new
		);

		@Override
		public Type<ArrowThrough> type() {
			return TYPE;
		}
	}

	/** World to players: someone's lava shell came up, came down, or cracked (out of energy; see server.LavaShellServer). */
	public record LavaShell(int entityId, int state) implements CustomPacketPayload {
		public static final int DOWN = 0;
		public static final int UP = 1;
		public static final int CRACKED = 2;
		public static final Type<LavaShell> TYPE = new Type<>(id("lava_shell"));
		public static final StreamCodec<RegistryFriendlyByteBuf, LavaShell> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, LavaShell::entityId,
			ByteBufCodecs.VAR_INT, LavaShell::state,
			LavaShell::new
		);

		@Override
		public Type<LavaShell> type() {
			return TYPE;
		}
	}

	/** Player to world: throw a swarm shot, at this entity if your game had one under the crosshair (else -1; see SwarmShotRules). */
	public record SwarmShot(int entityId) implements CustomPacketPayload {
		public static final Type<SwarmShot> TYPE = new Type<>(id("swarm_shot"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SwarmShot> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, SwarmShot::entityId, SwarmShot::new);

		@Override
		public Type<SwarmShot> type() {
			return TYPE;
		}
	}

	/**
	 * World to players: a swarm shot starts something new ({@code phase}: SwarmShotRules.FLY, STING, BACK or GONE), where it is
	 * and where it's headed, what it's bringing back (three things at most, to draw), and what its thrower's enchantments give
	 * it (SwarmShotRules.flags). Players' games fly it in between.
	 */
	public record SwarmFx(int swarm, int ownerId, int targetId, byte phase, net.minecraft.world.phys.Vec3 at, net.minecraft.world.phys.Vec3 point,
		java.util.List<net.minecraft.world.item.ItemStack> carried, int flags) implements CustomPacketPayload {
		public static final Type<SwarmFx> TYPE = new Type<>(id("swarm_fx"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SwarmFx> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SwarmFx::swarm,
			ByteBufCodecs.VAR_INT, SwarmFx::ownerId,
			ByteBufCodecs.VAR_INT, SwarmFx::targetId,
			ByteBufCodecs.BYTE, SwarmFx::phase,
			net.minecraft.world.phys.Vec3.STREAM_CODEC, SwarmFx::at,
			net.minecraft.world.phys.Vec3.STREAM_CODEC, SwarmFx::point,
			net.minecraft.world.item.ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(3)), SwarmFx::carried,
			ByteBufCodecs.VAR_INT, SwarmFx::flags,
			SwarmFx::new
		);

		@Override
		public Type<SwarmFx> type() {
			return TYPE;
		}
	}

	/** Where home is, sent as you scan (see server HomeServer): what kind of home, and the block it's at. */
	public record Home(int kind, BlockPos pos) implements CustomPacketPayload {
		public static final Type<Home> TYPE = new Type<>(id("home"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Home> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, Home::kind, BlockPos.STREAM_CODEC, Home::pos, Home::new);

		@Override
		public Type<Home> type() {
			return TYPE;
		}
	}

	/** The creatures near you that are after you, nearest first (see server ThreatServer): for the visor's threat arrows. */
	public record Threats(java.util.List<Integer> ids) implements CustomPacketPayload {
		public static final Type<Threats> TYPE = new Type<>(id("threats"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Threats> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)), Threats::ids, Threats::new);

		@Override
		public Type<Threats> type() {
			return TYPE;
		}
	}

	/** A player started drawing in a drop: the thread of cubes between them (see server PullServer, client PullLook). */
	public record Pull(int player, int item) implements CustomPacketPayload {
		public static final Type<Pull> TYPE = new Type<>(id("pull"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Pull> CODEC =
			StreamCodec.composite(ByteBufCodecs.VAR_INT, Pull::player, ByteBufCodecs.VAR_INT, Pull::item, Pull::new);

		@Override
		public Type<Pull> type() {
			return TYPE;
		}
	}

	/** What your nanites pick up, leave and eat, as set in the pickup screen. */
	public record PickupSet(com.jaymospowers.power.nanite.pickup.PickupFilter filter) implements CustomPacketPayload {
		public static final Type<PickupSet> TYPE = new Type<>(id("pickup_set"));
		public static final StreamCodec<RegistryFriendlyByteBuf, PickupSet> CODEC = com.jaymospowers.power.nanite.pickup.PickupFilter.STREAM_CODEC
			.map(PickupSet::new, PickupSet::filter);

		@Override
		public Type<PickupSet> type() {
			return TYPE;
		}
	}

	/** Your nanites ate some junk: how much of that kind today (the junk screen shows it). */
	public record JunkAte(net.minecraft.world.item.Item item, int today) implements CustomPacketPayload {
		public static final Type<JunkAte> TYPE = new Type<>(id("junk_ate"));
		public static final StreamCodec<RegistryFriendlyByteBuf, JunkAte> CODEC = StreamCodec.composite(
			ByteBufCodecs.registry(net.minecraft.core.registries.Registries.ITEM), JunkAte::item, ByteBufCodecs.VAR_INT, JunkAte::today, JunkAte::new);

		@Override
		public Type<JunkAte> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Pull.TYPE, Pull.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PickupSet.TYPE, PickupSet.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(JunkAte.TYPE, JunkAte.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Home.TYPE, Home.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Threats.TYPE, Threats.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SwarmShot.TYPE, SwarmShot.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SwarmFx.TYPE, SwarmFx.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ArrowThrough.TYPE, ArrowThrough.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LavaShell.TYPE, LavaShell.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Spill.TYPE, Spill.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LegFx.TYPE, LegFx.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TockOrder.TYPE, TockOrder.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Splat.TYPE, Splat.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Strand.TYPE, Strand.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Grab.TYPE, Grab.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Soak.TYPE, Soak.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(InsideAct.TYPE, InsideAct.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(InsideFx.TYPE, InsideFx.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Firework.TYPE, Firework.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(YankArm.TYPE, YankArm.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(UpgradeFx.TYPE, UpgradeFx.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Slam.TYPE, Slam.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SoftLanding.TYPE, SoftLanding.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Blast.TYPE, Blast.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(DecoyBack.TYPE, DecoyBack.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(WorldOff.TYPE, WorldOff.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Disguise.TYPE, Disguise.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Action.TYPE, Action.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Toggle.TYPE, Toggle.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SuitEnchant.TYPE, SuitEnchant.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(GestureBits.TYPE, GestureBits.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SuitColorPick.TYPE, SuitColorPick.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(LookPick.TYPE, LookPick.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Say.TYPE, Say.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Mimic.TYPE, Mimic.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CopyMob.TYPE, CopyMob.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Grapple.TYPE, Grapple.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Yank.TYPE, Yank.CODEC);
	}

	private static Identifier id(final String path) {
		return Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, path);
	}
}
