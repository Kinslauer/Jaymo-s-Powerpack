package com.jaymospowers.power.nanite.chamber;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.Minerals;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.power.nanite.server.SuitEnchanting;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Leaving the swarm at home (Andy's nanite suit picks v1 and v2): pour your nanites into a Nanite Chamber with an empty hand and
 * they rest there, out of you. Nothing a thief, a captor or a new life does to you reaches them there: what they are (the powers
 * they've opened, their minerals, Tock's memory of you, the suit's enchantments) goes in with them and comes back out when you take
 * them back by hand, or call them to you by pod ({@link NanitePod}). Redstone fed to the chamber charges them meanwhile: it goes
 * into their mineral store, and they come back with a full pool.
 *
 * <p>Who rests where is kept on the world ({@link #HOMES}, on the overworld), never on the player, so a new life's wipe can't
 * take it. Only the owner can take a swarm out, and a chamber with a swarm in it can't be broken in survival.
 */
public final class NaniteChamber {
	private NaniteChamber() {
	}

	/** Where a swarm is ({@link Home#where}, and the {@link #POD} its owner sees): resting in its chamber, on a friend, or flying. */
	public static final int NONE = 0, HOME = 1, LENT = 2, FLYING = 3;
	/** How near a chamber counts as at it (blocks), for the air store's refill (Andy's pick l2). */
	public static final int NEAR = 3;
	/** What redstone is worth to a resting swarm (energy points, the same as eating it), and a block of it. */
	static final float DUST = 30.0F, BLOCK = 270.0F;

	/**
	 * A swarm out of its host: its chamber, where it is now, the Nanites it would be as an item (carrying the suit's enchantments),
	 * the host's nanite marks as they were when it left them, the charge fed to it since, and the friend wearing it if it's lent.
	 */
	public record Home(ResourceKey<Level> dimension, BlockPos pos, int where, ItemStack swarm, CompoundTag marks, float charge,
		Optional<UUID> friend) {
		public static final Codec<Home> CODEC = RecordCodecBuilder.create(i -> i.group(
			Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Home::dimension),
			BlockPos.CODEC.fieldOf("pos").forGetter(Home::pos),
			Codec.INT.fieldOf("where").forGetter(Home::where),
			ItemStack.OPTIONAL_CODEC.optionalFieldOf("swarm", ItemStack.EMPTY).forGetter(Home::swarm),
			CompoundTag.CODEC.optionalFieldOf("marks", new CompoundTag()).forGetter(Home::marks),
			Codec.FLOAT.optionalFieldOf("charge", 0.0F).forGetter(Home::charge),
			UUIDUtil.CODEC.optionalFieldOf("friend").forGetter(Home::friend)
		).apply(i, Home::new));

		public Home where(final int where, final Optional<UUID> friend) {
			return new Home(this.dimension, this.pos, where, this.swarm, this.marks, this.charge, friend);
		}

		Home grown(final int upgrades) {
			final ItemStack swarm = this.swarm.isEmpty() ? new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.NANITES) : this.swarm.copy();
			swarm.set(com.jaymospowers.power.nanite.item.NanoItems.UPGRADES, upgrades);
			return new Home(this.dimension, this.pos, this.where, swarm, this.marks, this.charge, this.friend);
		}

		Home charged(final float charge) {
			return new Home(this.dimension, this.pos, this.where, this.swarm, this.marks, charge, this.friend);
		}
	}

	/** Every swarm resting out of its host, by owner: kept on the overworld. */
	static final AttachmentType<Map<UUID, Home>> HOMES = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "chamber_homes"),
		builder -> builder.persistent(Codec.unboundedMap(UUIDUtil.STRING_CODEC, Home.CODEC)));

	/** Where your swarm is, if it's out of you ({@link #HOME}, {@link #LENT}, {@link #FLYING}; none: 0): for the wheel's pod page. */
	public static final AttachmentType<Integer> POD = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "chamber_pod"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	static void init() {
		// a chamber with a swarm in it can't be broken in survival (by its owner or anyone else): its nanites come out first
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
			if (!state.is(Chambers.CHAMBER_BLOCK) || !state.getValue(NaniteChamberBlock.FULL) || player.isCreative()) {
				return true;
			}
			player.sendOverlayMessage(Txt.t("chamber.sealed", "A swarm rests in it. Its owner has to take it out first"));
			return false;
		});
		ServerTickEvents.END_SERVER_TICK.register(NaniteChamber::tick);
	}

	// ---- the homes ---------------------------------------------------------------------------------------------------------

	static Map<UUID, Home> homes(final MinecraftServer server) {
		return server.overworld().getAttachedOrElse(HOMES, Map.of());
	}

	public static @Nullable Home home(final MinecraftServer server, final UUID owner) {
		return homes(server).get(owner);
	}

	static void put(final MinecraftServer server, final UUID owner, final @Nullable Home home) {
		final Map<UUID, Home> next = new HashMap<>(homes(server));
		if (home == null) {
			next.remove(owner);
		} else {
			next.put(owner, home);
		}
		server.overworld().setAttached(HOMES, Map.copyOf(next));
		final ServerPlayer player = server.getPlayerList().getPlayer(owner);
		if (player != null) {
			sync(player);
		}
	}

	/** The owner of the swarm resting in the chamber at {@code pos} in {@code level}, or null. */
	static @Nullable UUID owner(final ServerLevel level, final BlockPos pos) {
		for (Map.Entry<UUID, Home> e : homes(level.getServer()).entrySet()) {
			final Home home = e.getValue();
			if (home.where() == HOME && home.pos().equals(pos) && home.dimension() == level.dimension()) {
				return e.getKey();
			}
		}
		return null;
	}

	/** Where {@code player}'s swarm is, as their own game knows it (0: in them, or none). */
	public static int status(final Player player) {
		return player.getAttachedOrElse(POD, NONE);
	}

	private static void sync(final ServerPlayer player) {
		final Home home = home(player.level().getServer(), player.getUUID());
		final int now = home == null ? NONE : home.where();
		if (status(player) != now) {
			if (now == NONE) {
				player.removeAttached(POD);
			} else {
				player.setAttached(POD, now);
			}
		}
	}

	/**
	 * Every two seconds: each player's own game told where their swarm is (a new life wipes what's on them, never this), and
	 * a swarm left "flying" by a stop (the server shut mid-flight) put back in its chamber.
	 */
	private static void tick(final MinecraftServer server) {
		if (server.getTickCount() % 40 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			sync(player);
		}
		for (Map.Entry<UUID, Home> e : homes(server).entrySet()) {
			if (e.getValue().where() == FLYING && !NanitePod.flying(e.getKey())) {
				rest(server, e.getKey(), e.getValue());
			}
		}
	}

	/** {@code owner}'s swarm back in its chamber, resting (a flight cut short, a friend who fell). */
	static void rest(final MinecraftServer server, final UUID owner, final Home home) {
		put(server, owner, home.where(HOME, Optional.empty()));
		final ServerLevel level = server.getLevel(home.dimension());
		if (level != null) {
			setFull(level, home.pos(), true);
		}
	}

	// ---- at the chamber ----------------------------------------------------------------------------------------------------

	/** Whether {@code player} stands at a Nanite Chamber (within {@link #NEAR} blocks): any chamber, full or empty. */
	public static boolean near(final Player player) {
		// (only loaded land is looked at: on 2026-12-18 the suit's seal asked this beside land still being made, and
		// reading a block there loaded its chunk while the whole server waited 6.4 s)
		final Level level = player.level();
		final BlockPos at = player.blockPosition();
		final int minX = at.getX() - NEAR, maxX = at.getX() + NEAR, minZ = at.getZ() - NEAR, maxZ = at.getZ() + NEAR;
		for (int cx = SectionPos.blockToSectionCoord(minX); cx <= SectionPos.blockToSectionCoord(maxX); cx++) {
			for (int cz = SectionPos.blockToSectionCoord(minZ); cz <= SectionPos.blockToSectionCoord(maxZ); cz++) {
				final LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				final int x0 = Math.max(minX, SectionPos.sectionToBlockCoord(cx)), x1 = Math.min(maxX, SectionPos.sectionToBlockCoord(cx, 15));
				final int z0 = Math.max(minZ, SectionPos.sectionToBlockCoord(cz)), z1 = Math.min(maxZ, SectionPos.sectionToBlockCoord(cz, 15));
				for (BlockPos pos : BlockPos.betweenClosed(x0, at.getY() - 2, z0, x1, at.getY() + 2, z1)) {
					if (chunk.getBlockState(pos).is(Chambers.CHAMBER_BLOCK)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** An empty hand on a chamber: your swarm in (it's empty), or your own back out (it holds yours). */
	static void use(final ServerPlayer player, final ServerLevel level, final BlockPos pos) {
		final UUID owner = owner(level, pos);
		if (owner == null) {
			pourIn(player, level, pos);
		} else if (owner.equals(player.getUUID())) {
			final Home home = home(level.getServer(), owner);
			if (home != null) {
				takeBack(player, home, Vec3.atCenterOf(pos), false);
			}
		} else {
			player.sendOverlayMessage(Txt.t("chamber.not_yours", "Someone else's swarm rests in here"));
		}
	}

	/** {@code player}'s swarm poured out of them into the empty chamber at {@code pos}. */
	public static boolean pourIn(final ServerPlayer player, final ServerLevel level, final BlockPos pos) {
		final NanoState state = NanoAttachments.get(player);
		final Home away = home(level.getServer(), player.getUUID());
		if (!state.absorbed()) {
			player.sendOverlayMessage(away != null ? Txt.t("chamber.already_out", "Your swarm is out of you already")
				: Txt.t("chamber.nothing_in_you", "There are no nanites in you to pour in"));
			return false;
		}
		if (com.jaymospowers.power.nanite.wild.WildNanites.wild(player)) {
			// (wild ones won't go in: only the Mad Tinkerer can settle them, at a chamber, Andy's pick f7)
			player.sendOverlayMessage(Txt.t("chamber.wild_wont_go", "The wild nanites won't go in. The Mad Tinkerer might settle them"));
			return false;
		}
		if (state.form() != NanoForm.HUMAN || com.jaymospowers.power.nanite.form.BackLegs.out(player)) {
			player.sendOverlayMessage(Txt.t("chamber.change_back", "Change back into yourself first"));
			return false;
		}
		if (!FormRules.roomToStand(player)) {
			player.sendOverlayMessage(Txt.t("nano_server.no_room_to_change_back", "No room to change back here"));
			return false;
		}
		// (the suit's enchantments go in on the swarm, as they do when the nanites are taken out as an item)
		final ItemStack swarm = SuitEnchanting.expelled(player);
		NanoServer.setForm(player, state.withSuited(false).withAbsorbed(false));
		final Home home = new Home(level.dimension(), pos.immutable(), HOME, swarm, marks(player), 0.0F, Optional.empty());
		put(level.getServer(), player.getUUID(), home);
		setFull(level, pos, true);
		stream(level, player, Vec3.atCenterOf(pos), true);
		level.playSound(null, pos, NanoSounds.EXPEL, SoundSource.BLOCKS, 0.9F, 0.9F);
		player.sendOverlayMessage(Txt.t("chamber.poured_in", "Your swarm pours into the chamber. It's home"));
		NaniteBody.event("[nanotech] {} left their swarm in a chamber at {}", player.getScoreboardName(), pos);
		return true;
	}

	/**
	 * {@code player}'s swarm back in them from {@code home}, coming from {@code from} (its chamber, or the pod that brought it):
	 * whatever a new life took off them comes back with it, the charge goes into the mineral store, and the pool is full.
	 */
	public static boolean takeBack(final ServerPlayer player, final Home home, final Vec3 from, final boolean byPod) {
		if (NanoAttachments.get(player).absorbed()) {
			player.sendOverlayMessage(Txt.t("chamber.full_already", "There's a swarm in you already"));
			return false;
		}
		final MinecraftServer server = player.level().getServer();
		restore(player, home.marks());
		NanoServer.setForm(player, NanoAttachments.get(player).withSuited(false).withAbsorbed(true));
		SuitEnchanting.absorbed(player, home.swarm());
		player.setAttached(Minerals.STORE, Math.min(Minerals.MOST, Minerals.store(player) + home.charge()));
		NanoAttachments.setEnergy(player, EnergyRules.max(player));
		put(server, player.getUUID(), null);
		if (!byPod) {
			final ServerLevel level = server.getLevel(home.dimension());
			if (level != null) {
				setFull(level, home.pos(), false);
			}
			stream(player.level(), player, from, false);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.ABSORB, SoundSource.PLAYERS, 1.0F, 1.0F);
		NaniteBody.event("[nanotech] {} took their swarm back{}", player.getScoreboardName(), byPod ? " by pod" : "");
		return true;
	}

	/** What redstone in hand is worth to a resting swarm (0: it isn't redstone). */
	public static float chargeWorth(final ItemStack stack) {
		return stack.is(Items.REDSTONE) ? DUST : stack.is(Items.REDSTONE_BLOCK) ? BLOCK : 0.0F;
	}

	/** Redstone fed to the chamber at {@code pos}: the swarm resting in it charged (up to its mineral store's most). */
	public static void feed(final ServerPlayer player, final ServerLevel level, final BlockPos pos, final ItemStack stack) {
		final UUID owner = owner(level, pos);
		final Home home = owner == null ? null : home(level.getServer(), owner);
		if (home == null) {
			player.sendOverlayMessage(Txt.t("chamber.empty", "It's empty: there's no swarm in it to charge"));
			return;
		}
		if (home.charge() >= Minerals.MOST - 1.0E-3F) {
			player.sendOverlayMessage(Txt.t("chamber.charged_full", "The swarm in it is fully charged"));
			return;
		}
		final float charge = Math.min(Minerals.MOST, home.charge() + chargeWorth(stack));
		put(level.getServer(), owner, home.charged(charge));
		if (!player.getAbilities().instabuild) {
			stack.shrink(1);
		}
		level.playSound(null, pos, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.7F, 1.3F);
		player.sendOverlayMessage(Txt.t("chamber.charged", "Charged: %s of %s", Math.round(charge), Math.round(Minerals.MOST)));
	}

	/** What nanites grow on, fed to the chamber at {@code pos}: the swarm resting in it grows (Andy's pick u1, see Upgrades). */
	public static void grow(final ServerPlayer player, final ServerLevel level, final BlockPos pos, final ItemStack stack) {
		final UUID owner = owner(level, pos);
		final Home home = owner == null ? null : home(level.getServer(), owner);
		if (home == null || home.where() != HOME) {
			player.sendOverlayMessage(Txt.t("chamber.nobody_to_feed", "It's empty: there's no swarm in it to feed"));
			return;
		}
		final com.jaymospowers.power.nanite.server.UpgradeServer.Grown grown = com.jaymospowers.power.nanite.server.UpgradeServer.feed(player, stack,
			home.swarm().getOrDefault(com.jaymospowers.power.nanite.item.NanoItems.UPGRADES, 0));
		if (grown == null) {
			return;
		}
		put(level.getServer(), owner, home.grown(grown.packed()));
		level.playSound(null, pos, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.9F, 0.9F);
		com.jaymospowers.power.nanite.server.UpgradeServer.tell(player, grown);
	}

	static void setFull(final ServerLevel level, final BlockPos pos, final boolean full) {
		final BlockState state = level.getBlockState(pos);
		if (state.is(Chambers.CHAMBER_BLOCK) && state.getValue(NaniteChamberBlock.FULL) != full) {
			level.setBlock(pos, state.setValue(NaniteChamberBlock.FULL, full), net.minecraft.world.level.block.Block.UPDATE_ALL);
		}
	}

	/** The swarm drawn streaming between {@code body} and {@code at}: into the chamber ({@code into}), or out of it into them. */
	public static void stream(final Level level, final Entity body, final Vec3 at, final boolean into) {
		if (!(level instanceof ServerLevel server)) {
			return;
		}
		final NanoPayloads.Spill spill = new NanoPayloads.Spill(body.getId(), (float) at.x, (float) at.y, (float) at.z, into);
		for (ServerPlayer seer : PlayerLookup.around(server, at, 64.0)) {
			ServerPlayNetworking.send(seer, spill);
		}
	}

	// ---- what goes in with the swarm -----------------------------------------------------------------------------------------

	/** Every saved nanite mark on {@code player} (the swarm's own namespace), as it is now. */
	@SuppressWarnings("unchecked")
	static CompoundTag marks(final ServerPlayer player) {
		final CompoundTag out = new CompoundTag();
		if (!(player instanceof net.fabricmc.fabric.impl.attachment.AttachmentTargetImpl target) || target.fabric_getAttachments() == null) {
			return out;
		}
		final RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		for (Map.Entry<AttachmentType<?>, ?> e : List.copyOf(target.fabric_getAttachments().entrySet())) {
			final AttachmentType<Object> type = (AttachmentType<Object>) e.getKey();
			if (!NaniteBody.MOD_ID.equals(type.identifier().getNamespace()) || !type.isPersistent() || e.getValue() == null) {
				continue;
			}
			type.persistenceCodec().encodeStart(ops, e.getValue()).result().ifPresent(tag -> out.put(type.identifier().toString(), tag));
		}
		return out;
	}

	/** {@code marks} put back on {@code player}, each only where they no longer have it (a new life took it). */
	@SuppressWarnings("unchecked")
	static void restore(final ServerPlayer player, final CompoundTag marks) {
		final RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		for (String key : marks.keySet()) {
			final Identifier id = Identifier.tryParse(key);
			final AttachmentType<Object> type = id == null ? null
				: (AttachmentType<Object>) net.fabricmc.fabric.impl.attachment.AttachmentRegistryImpl.get(id);
			final Tag tag = marks.get(key);
			if (type == null || tag == null || !type.isPersistent() || player.hasAttached(type)) {
				continue;
			}
			type.persistenceCodec().parse(ops, tag).result().ifPresent(value -> player.setAttached(type, value));
		}
	}
}
