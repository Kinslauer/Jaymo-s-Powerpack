package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Formations;
import com.jaymoskingdoms.player.faith.Commandments;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The call to arms (Andy's Villager Legion pick r2, its idea only): the ruler of a realm, or one of its lords, sneaks and
 * rings a town's bell, and the town's grown folk take up the realm's levy kit for a day.
 * <ul>
 * <li><b>Who may call.</b> A player who wears the crown ({@link Crowns#rules}) or holds a lord's rank ({@link Wars#isLord})
 * in the realm that holds the town: the town itself if it's a kingdom or fiefdom, else the realm above it, up the line of
 * overlords. A plain use of the bell still just rings it ({@link AlarmBells} answers that), and so does a sneaking one by
 * anybody else. The same town can't be called again for {@link #COOLDOWN} after it was called or stood down.</li>
 * <li><b>Who answers.</b> The town's grown folk on its land within {@link #REACH} of the bell, nearest first: not children
 * or elders ({@link OldAge#elder}), nobody already in the town's service (its guards, archers, builders, ruler: a
 * {@link Worker} role), no MCA guard, hired blade, recruit or company soldier, nobody following someone, told to stay or under orders,
 * and nobody busy as the town's catch-up leaves them be ({@link TownCatchUp#busy}: down, bound, jailed, asleep, of a band
 * or a caravan). MCA's draft holds: a woman answers only if she'd take a guard's trade ({@link WomenAtArms#mayGuard}) and
 * never under a noble tyrant's law ({@link NobleTyrants#menOnlyAt}). At most {@link #MOST}, and never more than half of
 * those who could.</li>
 * <li><b>For a day.</b> Each takes up a guard's trade for {@link #DAY} ticks (MCA's guard, so MCA has them fight), is raised
 * in the realm's tree at {@link Ranks#MILITIA} and puts on its levy kit ({@link Ranks#kit}: the levy's leather, its spear
 * or hatchet in hand, its shield). A piece the realm's stores hold is drawn from them ({@link Storage#take}); one they
 * lack the levy makes do without the stores, and it isn't the stores' afterwards. They gather at the bell, then follow
 * whoever called them, and take that player's orders ({@link Followers#takesOrders}), so formations and the quick orders
 * reach them, without being anybody's hired help or company.</li>
 * <li><b>Stood down.</b> When the day is out, or when the same player sneak-rings the town's bell again, each hands back
 * the kit (what came from the stores goes back into them, if they still have it; the rest is gone), takes their old trade
 * back and goes about their day.</li>
 * </ul>
 * Saved on each villager ({@link #CALLED}), and who called which town till when on the Overworld ({@link #MUSTERS},
 * {@link #STOOD}), so a restart or a town left unloaded keeps the day. Kept every {@link #EVERY} ticks, only while
 * someone called is loaded. Needs MCA.
 */
public final class CallToArms {
	/** How long the levy serves (ticks); a town can't be called again this soon after its last call or standing down. */
	static final long DAY = 24000L, COOLDOWN = 2400L;
	/** The most who answer one call; how far from the bell they're looked for (blocks). */
	static final int MOST = 12;
	static final double REACH = 80.0;
	/** Gathered: this near the bell (blocks), or this long after the call (ticks); then they follow the caller if within this. */
	static final double GATHERED = 5.0, FOLLOW_REACH = 96.0;
	static final long GATHER_FOR = 20L * 30;
	/** How often the levy is kept (ticks); its pace to the bell. */
	static final int EVERY = 60;
	static final float PACE = 0.7F;
	/** The places the levy's kit is put on, in the order {@link Called#kit} keeps them. */
	static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
	static final int MAIN = 3;

	/**
	 * On a townsperson called to arms: who called them, the realm they serve, their town, when, till when, the trade they
	 * left (a registry id) and the clothes they had on, the bell they gather at, whether they've gathered, the kit put on
	 * (by {@link #SLOTS}, empty where nothing was), and which of its pieces came from the realm's stores (a bit each).
	 */
	public record Called(UUID caller, int realm, int town, long at, long until, String job, String clothes, long bell, boolean gathered,
		List<ItemStack> kit, int drawn) {
		static final Codec<Called> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("caller").forGetter(Called::caller),
			Codec.INT.fieldOf("realm").forGetter(Called::realm),
			Codec.INT.fieldOf("town").forGetter(Called::town),
			Codec.LONG.fieldOf("at").forGetter(Called::at),
			Codec.LONG.fieldOf("until").forGetter(Called::until),
			Codec.STRING.optionalFieldOf("job", "").forGetter(Called::job),
			Codec.STRING.optionalFieldOf("clothes", "").forGetter(Called::clothes),
			Codec.LONG.fieldOf("bell").forGetter(Called::bell),
			Codec.BOOL.optionalFieldOf("gathered", false).forGetter(Called::gathered),
			ItemStack.OPTIONAL_CODEC.listOf().optionalFieldOf("kit", List.of()).forGetter(Called::kit),
			Codec.INT.optionalFieldOf("drawn", 0).forGetter(Called::drawn)).apply(i, Called::new));

		Called gather() {
			return new Called(this.caller, this.realm, this.town, this.at, this.until, this.job, this.clothes, this.bell, true, this.kit, this.drawn);
		}

		ItemStack piece(int i) {
			return i < this.kit.size() ? this.kit.get(i) : ItemStack.EMPTY;
		}
	}

	/** On a villager called to arms. Saved. */
	public static final AttachmentType<Called> CALLED = AttachmentRegistry.create(JaymosKingdoms.id("called_to_arms"),
		builder -> builder.persistent(Called.CODEC));
	/** (Overworld) A muster under way: "caller|town" → till when. Saved. */
	static final AttachmentType<Map<String, Long>> MUSTERS = AttachmentRegistry.create(JaymosKingdoms.id("call_to_arms_musters"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	/** (Overworld) A muster stood down early: "caller|town" → when; everyone it called before then stands down too. Saved. */
	static final AttachmentType<Map<String, Long>> STOOD = AttachmentRegistry.create(JaymosKingdoms.id("call_to_arms_stood"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** Loaded villagers called to arms; when each town was last called or stood down (server memory). */
	private static final Map<UUID, Villager> LOADED = new HashMap<>();
	private static final Map<Integer, Long> LAST = new HashMap<>();

	private CallToArms() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("call to arms attachments: {} {} {}", CALLED, MUSTERS, STOOD);
		if (!McaCompat.LOADED) {
			return;
		}
		// (registered before AlarmBells: a call to arms is the bell's answer, not an alarm)
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(world instanceof ServerLevel level) || !(player instanceof ServerPlayer sp) || sp.isSpectator()
				|| !sp.isShiftKeyDown() || !level.getBlockState(hit.getBlockPos()).is(Blocks.BELL)) {
				return InteractionResult.PASS;
			}
			return ring(level, sp, hit.getBlockPos()) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && v.hasAttached(CALLED)) {
				LOADED.put(v.getUUID(), v);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> LOADED.remove(entity.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			LAST.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(CallToArms::tick);
	}

	// ---- who they are --------------------------------------------------------------------------------------------------

	/** {@code e} is serving a call to arms. */
	public static boolean called(@Nullable Entity e) {
		return e != null && e.hasAttached(CALLED);
	}

	/** {@code e} answered {@code player}'s call to arms: they take that player's orders ({@link Followers#takesOrders}). */
	public static boolean calledBy(Entity e, Player player) {
		Called c = e.getAttached(CALLED);
		return c != null && c.caller().equals(player.getUUID());
	}

	private static String key(UUID caller, int town) {
		return caller + "|" + town;
	}

	/** The realm that holds {@code town}: the town if it's a realm, else the first standing realm up its line of overlords. */
	static @Nullable Faction holder(MinecraftServer server, Faction town) {
		Faction at = town;
		for (int hop = 0; hop < 4 && at != null; hop++) {
			if (at.type().isRealm() && !at.fallen()) {
				return at;
			}
			at = at.overlord() >= 0 ? Factions.get(server, at.overlord()) : null;
		}
		return null;
	}

	/** Whether {@code player} wears the crown of, or is a lord in, a realm on {@code town}'s line (the town and its overlords). */
	static boolean may(MinecraftServer server, Faction town, UUID player) {
		Faction at = town;
		for (int hop = 0; hop < 4 && at != null; hop++) {
			if (at.type().isRealm() && !at.fallen() && (Crowns.rules(server, at, player) || Wars.isLord(at, player))) {
				return true;
			}
			at = at.overlord() >= 0 ? Factions.get(server, at.overlord()) : null;
		}
		return false;
	}

	// ---- the bell ------------------------------------------------------------------------------------------------------

	/** {@code player} sneaks and rings the bell at {@code bell}: a call to arms, or the levy stood down. False if it's neither. */
	private static boolean ring(ServerLevel level, ServerPlayer player, BlockPos bell) {
		MinecraftServer server = level.getServer();
		Faction town = Factions.at(server, level, bell);
		if (town == null || town.fallen() || town.type() == FactionType.BARBARIAN || !may(server, town, player.getUUID())) {
			return false;
		}
		Faction realm = holder(server, town);
		if (realm == null) {
			return false;
		}
		swing(level, bell);
		ServerLevel store = Factions.level(server);
		long now = level.getGameTime();
		String key = key(player.getUUID(), town.id());
		Long until = store.getAttachedOrElse(MUSTERS, Map.of()).get(key);
		if (until != null && until > now) {
			standDownAll(level, store, player, town, key, now);
			return true;
		}
		Long last = LAST.get(town.id());
		if (last != null && now - last < COOLDOWN) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.call_to_arms.lately", town.name()).withStyle(ChatFormatting.GRAY));
			return true;
		}
		LAST.put(town.id(), now);
		int n = call(level, player, town, realm, bell, now);
		if (n == 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.call_to_arms.none", town.name()).withStyle(ChatFormatting.GRAY));
			return true;
		}
		Map<String, Long> musters = new HashMap<>(store.getAttachedOrElse(MUSTERS, Map.of()));
		musters.values().removeIf(t -> t <= now);
		musters.put(key, now + DAY);
		store.setAttached(MUSTERS, Map.copyOf(musters));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.call_to_arms.called", n, town.name()).withStyle(ChatFormatting.GOLD));
		return true;
	}

	/** The bell swung, as a hand on it would (its people hear it; those called are kept from hiding, {@link #keep}). */
	private static void swing(ServerLevel level, BlockPos bell) {
		if (level.getBlockState(bell).getBlock() instanceof BellBlock block && block.attemptToRing(level, bell, null)) {
			return;
		}
		level.playSound(null, bell, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0F, 1.0F);
	}

	/** The levy {@code player} raised in {@code town} stands down: those loaded now, the rest when next seen. */
	private static void standDownAll(ServerLevel level, ServerLevel store, ServerPlayer player, Faction town, String key, long now) {
		Map<String, Long> musters = new HashMap<>(store.getAttachedOrElse(MUSTERS, Map.of()));
		musters.remove(key);
		musters.values().removeIf(t -> t <= now);
		store.setAttached(MUSTERS, Map.copyOf(musters));
		Map<String, Long> stood = new HashMap<>(store.getAttachedOrElse(STOOD, Map.of()));
		// (a stand-down older than a day can't touch anyone still serving)
		stood.values().removeIf(t -> t < now - DAY);
		stood.put(key, now);
		store.setAttached(STOOD, Map.copyOf(stood));
		LAST.put(town.id(), now);
		for (Villager v : new ArrayList<>(LOADED.values())) {
			Called c = v.getAttached(CALLED);
			if (c != null && c.caller().equals(player.getUUID()) && c.town() == town.id() && v.level() instanceof ServerLevel at) {
				standDown(at, v, c);
			}
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.call_to_arms.stood_down", town.name()).withStyle(ChatFormatting.GOLD));
	}

	// ---- the call ------------------------------------------------------------------------------------------------------

	/** {@code town}'s folk near {@code bell} answer {@code player}'s call, for {@code realm}; how many did. One search. */
	private static int call(ServerLevel level, ServerPlayer player, Faction town, Faction realm, BlockPos bell, long now) {
		MinecraftServer server = level.getServer();
		Vec3 at = Vec3.atCenterOf(bell);
		List<Villager> could = new ArrayList<>(level.getEntitiesOfClass(Villager.class, new AABB(bell).inflate(REACH, 24.0, REACH),
			v -> answers(level, v) && sameTown(server, level, v, town)));
		if (could.isEmpty()) {
			return 0;
		}
		could.sort(Comparator.comparingDouble(v -> v.distanceToSqr(at)));
		int most = Math.min(MOST, Math.max(1, could.size() / 2));
		int n = 0;
		for (Villager v : could) {
			if (n >= most) {
				break;
			}
			// (a Truth villager won't follow where their commandments forbid, and says so)
			if (!Commandments.refusesCommand(v, player, "follow") && muster(level, v, player, town, realm, bell, now)) {
				n++;
			}
		}
		return n;
	}

	/**
	 * (Andy's camp raid picks r2, r3) {@code v} answers {@code player}'s raid on a camp as the levy answers a call to arms:
	 * {@code town}'s, for {@code realm}, gathering at {@code at}; false if they can't or won't.
	 */
	static boolean raise(ServerLevel level, Villager v, ServerPlayer player, Faction town, Faction realm, BlockPos at) {
		return answers(level, v) && !Commandments.refusesCommand(v, player, "follow") && muster(level, v, player, town, realm, at, level.getGameTime());
	}

	private static boolean sameTown(MinecraftServer server, ServerLevel level, Villager v, Faction town) {
		Faction here = Factions.at(server, level, v.blockPosition());
		return here != null && here.id() == town.id();
	}

	/** Whether {@code v} may answer a call to arms just now (the town's land aside). */
	private static boolean answers(ServerLevel level, Villager v) {
		if (!v.isAlive() || v.isBaby() || called(v) || OldAge.elder(v) || v instanceof Worker w && w.role() >= 0) {
			return false;
		}
		if (McaCompat.isGuard(v) || McaBridge.mercenary(v) || Company.soldier(v) || v.hasAttached(Ranks.RANK) || Rulers.is(v) || Crewmen.tagged(v)
			|| Drifters.is(v) || v.hasAttached(RivalParties.PARTY) || v.hasAttached(Loans.TAKEN)) {
			return false;
		}
		if (McaCompat.following(v) != null || McaCompat.staying(v) || v.hasAttached(Followers.ORDER) || Formations.inRanks(v) || TownCatchUp.busy(level, v)
			|| Possession.held(v)) {
			return false;
		}
		// MCA's draft holds for the levy: most women keep their trade, and under a noble tyrant's law all of them do
		return !McaCompat.female(v) || WomenAtArms.mayGuard(v.getUUID()) && !NobleTyrants.menOnlyAt(v);
	}

	/** {@code v} takes up arms for {@code realm} at {@code player}'s call. False if they couldn't. */
	private static boolean muster(ServerLevel level, Villager v, ServerPlayer player, Faction town, Faction realm, BlockPos bell, long now) {
		String clothes = McaBridge.clothes(v);
		String job = McaBridge.toArms(v);
		if (job == null) {
			return false;
		}
		Ranks.enlist(v, realm);
		v.setAttached(Ranks.RANK, Ranks.MILITIA);
		List<ItemStack> kit = McaBridge.levy(level, v);
		int drawn = 0;
		for (int i = 0; i < kit.size(); i++) {
			ItemStack piece = kit.get(i);
			if (!piece.isEmpty() && !Storage.take(level, realm, s -> s.is(piece.getItem()) && !s.isEnchanted(), 1).isEmpty()) {
				drawn |= 1 << i;
			}
		}
		Ranks.apply(v);
		v.setAttached(CALLED, new Called(player.getUUID(), realm.id(), town.id(), now, now + DAY, job, clothes, bell.asLong(), false, List.copyOf(kit), drawn));
		LOADED.put(v.getUUID(), v);
		// (the bell sends a town's people indoors: not those it called)
		v.getBrain().eraseMemory(MemoryModuleType.HEARD_BELL_TIME);
		walk(v, Vec3.atBottomCenterOf(bell));
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.7F, 1.0F);
		return true;
	}

	private static void walk(Villager v, Vec3 to) {
		v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, PACE, 2));
	}

	// ---- the day ---------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (LOADED.isEmpty() || server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel store = Factions.level(server);
		long now = store.getGameTime();
		Map<String, Long> stood = store.getAttachedOrElse(STOOD, Map.of());
		for (Villager v : new ArrayList<>(LOADED.values())) {
			Called c = v.getAttached(CALLED);
			if (c == null || !v.isAlive() || v.isRemoved() || !(v.level() instanceof ServerLevel level)) {
				LOADED.remove(v.getUUID());
				continue;
			}
			Long down = stood.get(key(c.caller(), c.town()));
			Faction realm = Factions.get(server, c.realm());
			if (now >= c.until() || down != null && down >= c.at() || realm == null || realm.fallen()) {
				standDown(level, v, c);
				continue;
			}
			keep(level, v, c, now);
		}
	}

	/** One of the levy kept: their weapon in hand, gathered at the bell, then following whoever called them. */
	private static void keep(ServerLevel level, Villager v, Called c, long now) {
		v.getBrain().eraseMemory(MemoryModuleType.HEARD_BELL_TIME);
		ItemStack weapon = c.piece(MAIN);
		if (!weapon.isEmpty() && v.getMainHandItem().isEmpty()) {
			McaBridge.toHand(v, weapon.getItem());
		}
		if (c.gathered() || v.isSleeping() || v.getTarget() != null) {
			// (gathered: whatever orders the caller gives now are theirs to give)
			return;
		}
		Vec3 bell = Vec3.atBottomCenterOf(BlockPos.of(c.bell()));
		boolean there = v.position().distanceToSqr(bell) <= GATHERED * GATHERED;
		ServerPlayer caller = level.getServer().getPlayerList().getPlayer(c.caller());
		if ((there || now - c.at() >= GATHER_FOR) && caller != null && caller.level() == level && !caller.isSpectator()
			&& caller.distanceToSqr(v) <= FOLLOW_REACH * FOLLOW_REACH) {
			v.setAttached(CALLED, c.gather());
			McaCompat.follow(v, caller);
			return;
		}
		if (!there) {
			walk(v, bell);
		}
	}

	/** {@code v} stands down: the kit handed back, their old trade and clothes back, the caller's orders and ranks left. */
	static void standDown(ServerLevel level, Villager v, Called c) {
		LOADED.remove(v.getUUID());
		Formations.leave(v);
		Followers.Order order = v.getAttached(Followers.ORDER);
		if (order != null && order.by().equals(c.caller())) {
			v.removeAttached(Followers.ORDER);
		}
		Faction realm = Factions.get(level.getServer(), c.realm());
		for (int i = 0; i < SLOTS.length; i++) {
			ItemStack issued = c.piece(i);
			if (issued.isEmpty()) {
				continue;
			}
			ItemStack back = McaBridge.takeBack(v, SLOTS[i], issued.getItem());
			if (!back.isEmpty() && (c.drawn() & 1 << i) != 0 && realm != null && !realm.fallen()) {
				ItemStack left = Storage.put(level, realm, back);
				if (!left.isEmpty()) {
					v.spawnAtLocation(level, left);
				}
			}
		}
		v.removeAttached(Ranks.RANK);
		v.removeAttached(Ranks.REALM);
		AttributeInstance health = v.getAttribute(Attributes.MAX_HEALTH), damage = v.getAttribute(Attributes.ATTACK_DAMAGE);
		if (health != null) {
			health.removeModifier(Ranks.HEALTH_ID);
			if (v.getHealth() > v.getMaxHealth()) {
				v.setHealth(v.getMaxHealth());
			}
		}
		if (damage != null) {
			damage.removeModifier(Ranks.DAMAGE_ID);
		}
		v.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		McaCompat.clearGuardEnemy(v);
		McaBridge.fromArms(v, c.job(), c.clothes());
		v.removeAttached(CALLED);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.5F, 0.8F);
	}
}
