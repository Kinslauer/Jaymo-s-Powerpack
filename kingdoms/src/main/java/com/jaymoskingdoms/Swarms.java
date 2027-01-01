package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.skills.Classes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The Swarm (Andy's nanite picks B2 to B7, Q2, Q3, Q8, Q9 and Q12, 2026-12-09): a body part nanite and a mind kept as a stack.
 * <ul>
 * <li><b>How it wakes</b> (B3, B4): in a Tinkerer who dies with the Mad Tinkerer's nanites in them (the swarm kept a copy),
 * in anyone who dies with wild nanites in them (out of a falling star: Andy's nanite mob pick s4, 2026-12-22), or in a Tinkerer
 * who has opened every nanite power (Jaymo's Powers' {@code NaniteBody.mastered}). It never brings a body back: it opens the
 * heritage for later lives. That waking is kept on the world, not the body, so it outlasts the end of a life (a new life wipes
 * everything that is the body's).</li>
 * <li><b>The stack</b> (Q8, Q9): whenever someone with the nanites in them dies, the swarm keeps a copy of who they were (MCA's look
 * and name); once every power is open they can upload one by hand too (the nanite wheel). A new life of one the Swarm woke in
 * starts from the newest copy: their old look and name, still free to change in the creator; levels, calling and things start
 * over as in any new life. Their life story's birthplace is the stack ({@code born.stack}).</li>
 * <li><b>The body</b> (B6, Q3): born with the starter nanite powers (Powers), growing into the rest without being a Tinkerer;
 * no need of food or water (their swarm runs on minerals instead); an iron ingot pressed in mends them a little.</li>
 * <li><b>Never passed on</b> (Q2): see {@link VillagerHeritage#passed}.</li>
 * <li><b>Folk notice</b> (B7, Q12): a Swarm passes for human, until someone sees them change shape: most are startled, the
 * Truth's faithful call it shapeshifting, and folk by a druid's grove (or near an old druid) take it for a druid's wild shape.</li>
 * </ul>
 */
public final class Swarms {
	// ---- tuning ----
	/** How often food is topped up (ticks). */
	static final int FED_EVERY = 40;
	/** An iron ingot's mending (health), and how soon another (ticks). */
	static final float IRON_MEND = 4.0F;
	static final int IRON_AGAIN = 60;
	/** Who sees a body change shape (blocks); how far an old druid or a grove makes folk think "druid" (blocks). */
	static final double SEEN = 16.0, DRUID_NEAR = 24.0;
	/** Lines for each reaction ({@code swarm.jaymoskingdoms.seen.<kind>.N}). */
	static final int LINES = 3;
	/** Speech colours: startled, shapeshifter, druid. */
	static final int STARTLED = 0xFFFFFF, SHIFTER = 0xFF6655, DRUID = 0x8FD36B;

	/** One player's stack: whether the Swarm woke in them, the copy taken at death and the one uploaded by hand (with when). */
	record Stack(boolean woke, Optional<CompoundTag> death, long deathAt, Optional<CompoundTag> upload, long uploadAt) {
		static final Stack NONE = new Stack(false, Optional.empty(), 0L, Optional.empty(), 0L);
		static final Codec<Stack> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("woke", false).forGetter(Stack::woke),
			CompoundTag.CODEC.optionalFieldOf("death").forGetter(Stack::death),
			Codec.LONG.optionalFieldOf("death_at", 0L).forGetter(Stack::deathAt),
			CompoundTag.CODEC.optionalFieldOf("upload").forGetter(Stack::upload),
			Codec.LONG.optionalFieldOf("upload_at", 0L).forGetter(Stack::uploadAt)).apply(i, Stack::new));

		/** The newest copy, or null. */
		@Nullable CompoundTag newest() {
			if (this.death.isPresent() && (this.upload.isEmpty() || this.deathAt >= this.uploadAt)) {
				return this.death.get();
			}
			return this.upload.orElse(null);
		}
	}

	/** On the Overworld: player (UUID) to their stack. Saved with the world, so a new life finds it. */
	static final AttachmentType<Map<String, Stack>> STACKS = AttachmentRegistry.create(JaymosKingdoms.id("swarm_stacks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Stack.CODEC)));
	/** On a villager: the players it has seen change shape (it reacts once each). Saved. */
	static final AttachmentType<List<String>> SAW = AttachmentRegistry.create(JaymosKingdoms.id("swarm_saw"),
		builder -> builder.persistent(Codec.STRING.listOf()));

	private static final Map<UUID, Long> MENDED = new HashMap<>();

	private Swarms() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Swarms::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer dead) {
				died(dead);
			}
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (player instanceof ServerPlayer sp && is(sp) && sp.getItemInHand(hand).is(Items.IRON_INGOT) && mend(sp)) {
				sp.getItemInHand(hand).consume(1, sp);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	/** Whether {@code player} is of the Swarm. */
	public static boolean is(Player player) {
		return Heritage.is(player, Heritage.Kind.SWARM);
	}

	// ---- the stack -----------------------------------------------------------------------------------------------------

	private static Stack stack(MinecraftServer server, UUID id) {
		return Factions.level(server).getAttachedOrElse(STACKS, Map.of()).getOrDefault(id.toString(), Stack.NONE);
	}

	private static void put(MinecraftServer server, UUID id, Stack stack) {
		ServerLevel overworld = Factions.level(server);
		Map<String, Stack> all = new HashMap<>(overworld.getAttachedOrElse(STACKS, Map.of()));
		all.put(id.toString(), stack);
		overworld.setAttached(STACKS, Map.copyOf(all));
	}

	/** Someone died: with the nanites in them, the swarm keeps a copy (Q8); a Tinkerer so, or anyone wild nanites took, the Swarm wakes in them (B3, s4). */
	private static void died(ServerPlayer dead) {
		if (!PowersCompat.hostsTock(dead)) {
			return;
		}
		MinecraftServer server = dead.level().getServer();
		Stack was = stack(server, dead.getUUID());
		CompoundTag face = McaCompat.faceOf(dead);
		boolean woke = was.woke() || Classes.is(dead, Classes.PlayerClass.TINKERER) || PowersCompat.wildNanites(dead);
		put(server, dead.getUUID(), new Stack(woke, face != null ? Optional.of(face) : was.death(), face != null ? server.overworld().getGameTime() : was.deathAt(),
			was.upload(), was.uploadAt()));
		if (woke) {
			Heritage.unlock(dead, Heritage.Kind.SWARM);
		}
	}

	/** (From {@link Heritage#unlockChecks}) A Tinkerer who has opened every nanite power: the Swarm wakes in them (B4). */
	static void unlockCheck(ServerPlayer player) {
		if (Heritage.unlocked(player, Heritage.Kind.SWARM) || !Classes.is(player, Classes.PlayerClass.TINKERER) || !PowersCompat.nanitesMastered(player)) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		Stack was = stack(server, player.getUUID());
		put(server, player.getUUID(), new Stack(true, was.death(), was.deathAt(), was.upload(), was.uploadAt()));
		Heritage.unlock(player, Heritage.Kind.SWARM);
	}

	/** ({@code /kingdom heritage unlock <players> swarm}) The Swarm woke in {@code player}: kept on the world for their later lives. */
	static void wake(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Stack was = stack(server, player.getUUID());
		put(server, player.getUUID(), new Stack(true, was.death(), was.deathAt(), was.upload(), was.uploadAt()));
	}

	/** (Jaymo's Powers, the nanite wheel; every power open) {@code player} uploads their stack as they are now. False without MCA's look. */
	public static boolean upload(ServerPlayer player) {
		CompoundTag face = McaCompat.faceOf(player);
		if (face == null) {
			return false;
		}
		MinecraftServer server = player.level().getServer();
		Stack was = stack(server, player.getUUID());
		put(server, player.getUUID(), new Stack(was.woke(), was.death(), was.deathAt(), Optional.of(face), server.overworld().getGameTime()));
		return true;
	}

	/**
	 * (From {@link LifeStory#reincarnateAnew}, after MCA's creator is owed anew) A new life: if the Swarm woke in the old one it
	 * is open again ({@link Heritage#UNLOCKED} was wiped with the body), and they start from the newest copy of the stack.
	 */
	static void newLife(ServerPlayer player) {
		Stack stack = stack(player.level().getServer(), player.getUUID());
		if (!stack.woke()) {
			return;
		}
		Heritage.unlockQuietly(player, Heritage.Kind.SWARM);
		CompoundTag face = stack.newest();
		if (face != null) {
			McaCompat.wearFace(player, face);
		}
	}

	// ---- the body ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % FED_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (is(player) && player.isAlive()) {
				// (Q3) no need of food: the swarm runs on minerals (Jaymo's Powers)
				player.getFoodData().setFoodLevel(20);
				player.getFoodData().setSaturation(5.0F);
			}
		}
	}

	/** (B6) An iron ingot pressed in: the swarm mends a little of the body. False if there's nothing to mend, or too soon. */
	private static boolean mend(ServerPlayer player) {
		long now = player.level().getGameTime();
		Long last = MENDED.get(player.getUUID());
		if (player.getHealth() >= player.getMaxHealth() || last != null && now - last < IRON_AGAIN && now >= last) {
			return false;
		}
		MENDED.put(player.getUUID(), now);
		player.heal(IRON_MEND);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.4F, 1.8F);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.2F);
		return true;
	}

	// ---- folk notice ---------------------------------------------------------------------------------------------------

	/**
	 * (Jaymo's Powers, when a nanite body changes shape) Grown villagers who see it happen react once each, by their faith and
	 * where they live (Q12): startled; the Truth's faithful, "shapeshifter"; by a grove or an old druid, "a druid's wild shape".
	 */
	public static void morphed(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || player.isSpectator()) {
			return;
		}
		String id = player.getUUID().toString();
		boolean druidNear = !level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(DRUID_NEAR), Groves::is).isEmpty();
		Boolean grove = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SEEN), v -> v.isAlive() && !v.isBaby())) {
			List<String> saw = v.getAttachedOrElse(SAW, List.of());
			if (saw.contains(id) || !v.hasLineOfSight(player)) {
				continue;
			}
			java.util.ArrayList<String> now = new java.util.ArrayList<>(saw);
			now.add(id);
			v.setAttached(SAW, List.copyOf(now));
			if (grove == null) {
				grove = druidNear || Groves.isGrove(level, player.blockPosition());
			}
			String kind = grove ? "druid" : Faiths.of(v) == Patron.TRUTH ? "shifter" : "startled";
			int colour = grove ? DRUID : "shifter".equals(kind) ? SHIFTER : STARTLED;
			Speech.say(level, v, Component.translatable("swarm.jaymoskingdoms.seen." + kind + "." + v.getRandom().nextInt(LINES)), colour, SEEN);
		}
	}
}
