package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.Counterspell;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Fields;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.player.skills.Rangers;
import com.jaymoskingdoms.fight.stealth.TrailReading;
import com.jaymoskingdoms.fight.combat.Will;
import com.jaymoskingdoms.monsters.FrostArenas;
import com.jaymoskingdoms.monsters.GreatLairs;
import com.jaymoskingdoms.monsters.ImpWarrens;
import com.jaymoskingdoms.monsters.TrollHolds;
import io.netty.buffer.ByteBuf;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * A Hunter's senses (RPG classes, patch 1, row W6; the idea after the Witcher add-on, nothing of it copied). Holding the
 * Ranger's track key (the class key, J, or the second class's key for a Ranger taken second; a tap still reads the ground,
 * {@link Rangers#key}) the Hunter's world dims, drawn on their own screen only ({@code HunterWaysClient}), and while it is
 * held, for them alone:
 * <ul>
 * <li>the trails show: every print of the monsters they hunt as far and as old as the best tracker reads
 * ({@link TrailReading}), and a monster contract's tracks as a torch shows them ({@code Contracts});</li>
 * <li>blood shows: each stain near is marked with a mote ({@link HunterLink#stains});</li>
 * <li>lairs show: a troll hold, a burrow-imp warren, a frost giant's cave, a great lair and a contract's lair near stand out
 * as a column of motes;</li>
 * <li>the foes in sight as the sense starts are laid open ("Exposed"): {@link #EXPOSED} more harm taken from anyone for
 * {@link #EXPOSE_TICKS}, kept on the server, with a small rune over each that only the Hunter sees;</li>
 * <li>the hunter's charm hums, a sound only, when magic is near: a caster ({@code Will}'s casters), a great lair (the
 * enchanted ones), or a spell laid on the ground ({@link Fields}).</li>
 * </ul>
 * No text is put on the screen.
 */
public final class HunterSenses {
	/** How far the foes in sight are laid open (blocks), how long (ticks), and how much more harm they take (a share). */
	static final double SIGHT = 24.0;
	static final int EXPOSE_TICKS = 100;
	static final float EXPOSED = 0.15F;
	/** While held, the trails, blood and lairs are shown this often (ticks), and the charm listens this often. */
	static final int SHOW_EVERY = 10, HUM_EVERY = 30;
	/** How far blood is marked (blocks), and the most stains at once. */
	static final double BLOOD_REACH = 20.0;
	static final int BLOOD_MOST = 40;
	/** How far a lair shows (blocks), and how far magic is heard by the charm. */
	static final double LAIR_REACH = 64.0, MAGIC_REACH = 16.0;
	/** Colours: the open foe's rune, blood, a lair. */
	static final int EXPOSED_COLOUR = 0xE8C060, BLOOD_COLOUR = 0xB01818, LAIR_COLOUR = 0xC0644E;

	/** Player → server: the senses taken up (true) or let go. */
	public record Sense(boolean on) implements CustomPacketPayload {
		public static final Type<Sense> TYPE = new Type<>(JaymosKingdoms.id("hunter_sense"));
		public static final StreamCodec<ByteBuf, Sense> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Sense::on, Sense::new);

		@Override
		public Type<Sense> type() {
			return TYPE;
		}
	}

	/** The Hunters with their senses up. */
	private static final Set<UUID> SENSING = new HashSet<>();
	/** The foes laid open, until when (game time). */
	private static final Map<LivingEntity, Long> OPEN = new WeakHashMap<>();

	private HunterSenses() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Sense.TYPE, Sense.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Sense.TYPE, (payload, context) -> sense(context.player(), payload.on()));
		ServerTickEvents.END_SERVER_TICK.register(HunterSenses::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENSING.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SENSING.clear();
			OPEN.clear();
		});
	}

	/** Whether {@code player} holds their senses now (server). */
	public static boolean sensing(Player player) {
		return SENSING.contains(player.getUUID());
	}

	public static void sense(ServerPlayer player, boolean on) {
		if (!on) {
			SENSING.remove(player.getUUID());
			return;
		}
		if (!Rangers.hunter(player) || !player.isAlive() || player.isSpectator() || !SENSING.add(player.getUUID())) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		for (LivingEntity foe : CombatArts.foes(level, player, player.getBoundingBox().inflate(SIGHT))) {
			if (foe.distanceToSqr(player) <= SIGHT * SIGHT && player.hasLineOfSight(foe)) {
				OPEN.put(foe, now + EXPOSE_TICKS);
				level.sendParticles(player, Fx.rune(EXPOSED_COLOUR, 0.7F), true, false, foe.getX(), foe.getY() + foe.getBbHeight() + 0.5, foe.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			}
		}
		hear(player, SoundEvents.WARDEN_HEARTBEAT, 0.5F, 1.4F);
		show(level, player);
	}

	/** {@code amount} on {@code target}: more while it is laid open. */
	static float dealt(LivingEntity target, float amount) {
		if (OPEN.isEmpty()) {
			return amount;
		}
		Long until = OPEN.get(target);
		return until != null && until > target.level().getGameTime() ? amount * (1.0F + EXPOSED) : amount;
	}

	private static void tick(MinecraftServer server) {
		if (!OPEN.isEmpty() && server.getTickCount() % 20 == 0) {
			OPEN.entrySet().removeIf(e -> !e.getKey().isAlive() || e.getValue() <= e.getKey().level().getGameTime());
		}
		if (SENSING.isEmpty()) {
			return;
		}
		for (UUID id : List.copyOf(SENSING)) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || !player.isAlive() || !Rangers.hunter(player)) {
				SENSING.remove(id);
				continue;
			}
			ServerLevel level = player.level();
			if ((player.tickCount + player.getId()) % SHOW_EVERY == 0) {
				show(level, player);
			}
			if ((player.tickCount + player.getId()) % HUM_EVERY == 0 && magicNear(level, player)) {
				hear(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8F, 0.55F);
			}
		}
	}

	/** The trails, blood and lairs about {@code player}, shown to them alone. */
	private static void show(ServerLevel level, ServerPlayer player) {
		TrailReading.read(level, player, TrailReading.READ_RANGE.length - 1, e -> e instanceof LivingEntity living && Rangers.favoured(player, living));
		for (Vec3 stain : HunterLink.stains(level, player.position(), BLOOD_REACH, BLOOD_MOST)) {
			level.sendParticles(player, Fx.mote(BLOOD_COLOUR, 0.7F), true, false, stain.x, stain.y + 0.15, stain.z, 1, 0.05, 0.05, 0.05, 0.0);
		}
		ServerLevel overworld = Factions.level(level.getServer());
		if (level == overworld) {
			for (var kind : List.of(TrollHolds.HOLDS, ImpWarrens.WARRENS, FrostArenas.ARENAS)) {
				for (long held : overworld.getAttachedOrElse(kind, List.<Long>of())) {
					lair(level, player, BlockPos.of(held));
				}
			}
		}
		for (GreatLairs.Lair lair : GreatLairs.standing(level)) {
			lair(level, player, lair.at());
		}
	}

	/** A lair at {@code at}, if it's near {@code player}: a column of motes over it that only they see. */
	static void lair(ServerLevel level, ServerPlayer player, BlockPos at) {
		if (Raids.horizontal(at, player.blockPosition()) > LAIR_REACH * LAIR_REACH || !Loaded.made(level, at)) {
			return;
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
		double y = Math.min(top, Math.max(at.getY(), player.getY() - 8.0));
		level.sendParticles(player, Fx.mote(LAIR_COLOUR, 2.0F), true, false, at.getX() + 0.5, y + 2.0, at.getZ() + 0.5, 8, 0.3, 2.0, 0.3, 0.01);
	}

	/** Whether magic is near {@code player}: a caster, a great lair, or a spell laid on the ground. */
	private static boolean magicNear(ServerLevel level, ServerPlayer player) {
		if (Fields.nearest(level, player.position(), MAGIC_REACH) != null) {
			return true;
		}
		for (GreatLairs.Lair lair : GreatLairs.standing(level)) {
			if (lair.at().distSqr(player.blockPosition()) <= MAGIC_REACH * MAGIC_REACH * 4.0) {
				return true;
			}
		}
		return !level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(MAGIC_REACH),
			e -> e != player && e.isAlive() && (Will.caster(e) || Counterspell.casting(e))).isEmpty();
	}

	/** A sound only {@code player} hears. */
	private static void hear(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
		player.connection.send(new ClientboundSoundPacket(Holder.direct(sound), SoundSource.PLAYERS, player.getX(), player.getEyeY(), player.getZ(),
			volume, pitch, player.getRandom().nextLong()));
	}
}
