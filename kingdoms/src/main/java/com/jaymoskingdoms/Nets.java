package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Nets (fifth edition's restrained, and the net weapon, Andy's pick B6). A weighted net is thrown ({@link ThrownNet}) and
 * spent in the throwing, like every throw. Whoever it lands on, a player or anyone else, moves at a crawl and swings badly
 * ({@link UpperHand}: bad footing for them, the upper hand for whoever strikes them) until they get free:
 * <ul>
 * <li>a Might save ({@link Saves.Kind#GRAB}) comes round every {@link #SAVE_EVERY} ticks;</li>
 * <li>a blade cuts it: use a sword, axe, dagger or shears on yourself (right-click in the air) or on someone netted, and the
 * net falls apart into string;</li>
 * <li>or it rots off by itself after {@link #MOST} ticks.</li>
 * <li>A netted player can also struggle: every fresh press of jump, sneak or a walk key, or a swing at nothing, is a heave
 * (one counts each {@link #HEAVE_GAP} ticks); {@link #HEAVES_MOST} heaves tear the net, fewer with more Might, down to
 * {@link #HEAVES_LEAST}. Stop heaving and the tear slips back. The same goes for webs and roots and for Rogues' spell net
 * ({@code rogues:net_trap}). The net jerks on each heave, and netted NPCs thrash in theirs (only for the look).</li>
 * </ul>
 * The weaponsmith sells nets (data trade {@code weaponsmith/net}); guards making an arrest throw one at a crook who has run
 * past arm's reach ({@link Arrests}), and an orc keeping goblin slaves nets one running off ({@link Slaves}). A guard or
 * slaver has one net a day ({@link #spare}).
 */
public final class Nets {
	/** A net's hold lasts at the longest this long (ticks); a Might save comes round this often (ticks). */
	static final int MOST = 20 * 40, SAVE_EVERY = 60;
	/** Netted: slowness level (0 is the first). */
	static final int CRAWL = 4;
	/** A guard or slaver throws a net from this far to this far (blocks). */
	public static final double THROW_NEAR = 3.5, THROW_FAR = 12.0;
	/** The wait between throws of a player's (ticks). */
	static final int THROW_COOLDOWN = 20;
	/** Cutting a net costs the blade this much wear. */
	static final int CUT_WEAR = 1;
	/** A day in ticks (a guard or slaver has a net a day). */
	static final long DAY = 24000L;

	public static Item NET;

	/** The game day a guard or slaver last threw its net. Saved: a restart doesn't hand them another. */
	private static final AttachmentType<Long> THROWN_DAY = AttachmentRegistry.create(JaymosKingdoms.id("net_day"), b -> b.persistent(Codec.LONG));
	/** The game time a rope net closed over this entity, synced to every client so the draped net is drawn on them. */
	public static final AttachmentType<Long> NETTED_AT = AttachmentRegistry.create(JaymosKingdoms.id("netted_at"),
		b -> b.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** The game time this entity last heaved at its net (a player's heave, an NPC's thrash), synced to every client so the net jerks. */
	public static final AttachmentType<Long> HEAVED_AT = AttachmentRegistry.create(JaymosKingdoms.id("net_heaved_at"),
		b -> b.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** How far a netted player has torn their net, 0 to 100; present only while they are in one, synced to them for the struggle bar. */
	public static final AttachmentType<Integer> TORN = AttachmentRegistry.create(JaymosKingdoms.id("net_torn"),
		b -> b.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** Heaves that tear a net for the weakest; full Might needs only {@link #HEAVES_LEAST}. */
	static final int HEAVES_MOST = 20, HEAVES_LEAST = 10;
	/** At most one heave counts in this many ticks. */
	static final int HEAVE_GAP = 4;
	/** Left alone this long (ticks), the tear slips back one heave, and another every {@link #SLIP_EVERY} ticks after. */
	static final int SLIP_AFTER = 20, SLIP_EVERY = 10;
	/** A netted NPC thrashes every this many ticks and up to {@link #THRASH_SPREAD} more. */
	static final int THRASH_EVERY = 12, THRASH_SPREAD = 14;
	/** Rogues' spell net (Warlord and Ranger's Throw Net). */
	private static final Identifier NET_TRAP = Identifier.fromNamespaceAndPath("rogues", "net_trap");

	/** Player → server: a heave against the net they are in. */
	public record Heave() implements CustomPacketPayload {
		public static final Type<Heave> TYPE = new Type<>(JaymosKingdoms.id("net_heave"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Heave> CODEC = StreamCodec.unit(new Heave());

		@Override
		public Type<Heave> type() {
			return TYPE;
		}
	}

	/** A player's struggle against one net. */
	private static final class Tear {
		int heaves;
		long lastHeave = Long.MIN_VALUE / 2, lastSlip;
	}

	private static final class Hold {
		long until, nextSave, nextThrash;
		boolean rope;
		final Tear tear = new Tear();
	}

	private static final Map<LivingEntity, Hold> HOLDS = new WeakHashMap<>();
	/** Players in Rogues' spell net, and their struggle against it. */
	private static final Map<Player, Tear> TRAPPED = new WeakHashMap<>();
	private static @Nullable Holder<MobEffect> netTrap;
	private static boolean lookedForTrap;

	private Nets() {
	}

	static void register() {
		ThrownNet.register();
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("net"));
		NET = Registry.register(BuiltInRegistries.ITEM, key, new NetItem(new Item.Properties().setId(key).stacksTo(16)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(NET));
		ServerTickEvents.END_SERVER_TICK.register(Nets::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HOLDS.clear();
			TRAPPED.clear();
		});
		PayloadTypeRegistry.serverboundPlay().register(Heave.TYPE, Heave.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Heave.TYPE, (payload, context) -> heave(context.player()));
		// bad footing for the netted, the upper hand against them
		UpperHand.add((attacker, target) -> netted(target) ? 1 : netted(attacker) ? -1 : 0);
		// a blade used in the air frees yourself; used on someone netted frees them
		UseItemCallback.EVENT.register((player, world, hand) -> {
			if (!world.isClientSide() && netted(player) && cut(player, player, player.getItemInHand(hand))) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (!world.isClientSide() && entity instanceof LivingEntity other && netted(other) && cut(player, other, player.getItemInHand(hand))) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	/** Whether {@code who} is held in a net just now. */
	public static boolean netted(LivingEntity who) {
		Hold h = HOLDS.get(who);
		return h != null && who.level().getGameTime() < h.until;
	}

	/** A rope net lands on {@code who}: it crawls and swings badly until it is free. Returns false for one it cannot hold (a boss spends one of its {@link Legendary} resistances first). */
	public static boolean catchIn(LivingEntity who, @Nullable LivingEntity by) {
		return catchIn(who, by, true);
	}

	/** Restrained in a net ({@code rope} true) or in webs/roots ({@code rope} false). Only a rope net draws the draped rope mesh. */
	public static boolean catchIn(LivingEntity who, @Nullable LivingEntity by, boolean rope) {
		if (!(who.level() instanceof ServerLevel level) || who instanceof Player p && p.isSpectator() || Legendary.shrugs(who)) {
			return false;
		}
		Hold h = new Hold();
		h.until = level.getGameTime() + MOST;
		h.nextSave = level.getGameTime() + SAVE_EVERY;
		h.rope = rope;
		h.nextThrash = level.getGameTime() + THRASH_EVERY;
		HOLDS.put(who, h);
		if (rope) {
			who.setAttached(NETTED_AT, level.getGameTime());
		}
		if (who instanceof Player) {
			who.setAttached(TORN, 0);
		}
		who.setSprinting(false);
		who.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25, CRAWL, true, false, false), by);
		level.playSound(null, who.getX(), who.getY(), who.getZ(), rope ? SoundEvents.WOOL_PLACE : SoundEvents.COBWEB_PLACE, SoundSource.PLAYERS, 1.0F, 0.75F);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, rope ? Items.STRING : Items.COBWEB), who.getX(), who.getY(0.5), who.getZ(), 14, 0.3, 0.5, 0.3, 0.05);
		if (who instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		return true;
	}

	/** Frees {@code who} from a net, as it falls apart (a save, a cut, or a cure). */
	public static void free(LivingEntity who, boolean cut) {
		Hold h = HOLDS.remove(who);
		who.removeAttached(NETTED_AT);
		who.removeAttached(HEAVED_AT);
		if (!(who instanceof Player p && TRAPPED.containsKey(p))) {
			who.removeAttached(TORN);
		}
		if (h == null || !(who.level() instanceof ServerLevel level)) {
			return;
		}
		who.removeEffect(MobEffects.SLOWNESS);
		level.playSound(null, who.getX(), who.getY(), who.getZ(), cut ? SoundEvents.SHEEP_SHEAR : SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.9F, 1.1F);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.STRING), who.getX(), who.getY(0.5), who.getZ(), 8, 0.3, 0.4, 0.3, 0.05);
		who.spawnAtLocation(level, new ItemStack(Items.STRING, 1 + who.getRandom().nextInt(2)));
	}

	/** Whether {@code stack} is a blade that cuts a net. */
	static boolean blade(ItemStack stack) {
		return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ClassPerks.LIGHT_BLADES) || stack.is(Items.SHEARS);
	}

	/** {@code by} cuts {@code who} out of their net with {@code stack}; false if it isn't a blade. */
	private static boolean cut(Player by, LivingEntity who, ItemStack stack) {
		if (!blade(stack)) {
			return false;
		}
		if (stack.isDamageableItem()) {
			stack.hurtAndBreak(CUT_WEAR, by, by.getUsedItemHand() == InteractionHand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND);
		}
		free(who, true);
		return true;
	}

	/** Heaves that tear a net for {@code player}: {@link #HEAVES_MOST} with no Might, down to {@link #HEAVES_LEAST} at the top. */
	static int needed(Player player) {
		return Math.round(HEAVES_MOST - (HEAVES_MOST - HEAVES_LEAST) * Saves.share(player, Saves.Kind.GRAB.stat));
	}

	/** {@code player} heaves at the net they are in (a fresh key press or a swing at nothing, sent by their client). */
	static void heave(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator()) {
			return;
		}
		Hold h = HOLDS.get(player);
		boolean inNet = h != null && netted(player);
		Tear t = inNet ? h.tear : trapped(player) ? TRAPPED.computeIfAbsent(player, p -> new Tear()) : null;
		if (t == null) {
			return;
		}
		long now = level.getGameTime();
		if (now - t.lastHeave < HEAVE_GAP) {
			return;
		}
		t.lastHeave = now;
		t.lastSlip = now;
		t.heaves++;
		player.setAttached(HEAVED_AT, now);
		boolean rope = !inNet || h.rope;
		level.playSound(null, player.getX(), player.getY(), player.getZ(), rope ? SoundEvents.LEAD_TIED : SoundEvents.COBWEB_PLACE,
			SoundSource.PLAYERS, 0.45F, 0.6F + player.getRandom().nextFloat() * 0.3F);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, rope ? Items.STRING : Items.COBWEB), player.getX(), player.getY(0.5),
			player.getZ(), 2, 0.3, 0.4, 0.3, 0.03);
		if (t.heaves < needed(player)) {
			showTorn(player, t);
		} else if (inNet) {
			free(player, false);
		} else {
			tearTrap(player);
		}
	}

	/** Sets {@code player}'s struggle bar to how far {@code t} has torn their net (only when it changes). */
	private static void showTorn(Player player, Tear t) {
		int torn = Math.min(100, Math.round(100.0F * t.heaves / needed(player)));
		Integer was = player.getAttached(TORN);
		if (was == null || was != torn) {
			player.setAttached(TORN, torn);
		}
	}

	/** Left alone, the tear in {@code who}'s net slips back a heave at a time. */
	private static void slip(LivingEntity who, Tear t, long now) {
		if (t.heaves > 0 && now - t.lastHeave >= SLIP_AFTER && now - t.lastSlip >= SLIP_EVERY) {
			t.heaves--;
			t.lastSlip = now;
			if (who instanceof Player player) {
				showTorn(player, t);
			}
		}
	}

	/** Rogues' spell net, looked up once (absent without Rogues). */
	private static @Nullable Holder<MobEffect> netTrap() {
		if (!lookedForTrap) {
			lookedForTrap = true;
			netTrap = BuiltInRegistries.MOB_EFFECT.get(NET_TRAP).orElse(null);
		}
		return netTrap;
	}

	/** Whether {@code who} is in Rogues' spell net. */
	private static boolean trapped(LivingEntity who) {
		Holder<MobEffect> trap = netTrap();
		return trap != null && who.hasEffect(trap);
	}

	/** {@code player} tears Rogues' spell net off. */
	private static void tearTrap(Player player) {
		Holder<MobEffect> trap = netTrap();
		TRAPPED.remove(player);
		player.removeAttached(HEAVED_AT);
		if (!netted(player)) {
			player.removeAttached(TORN);
		}
		if (trap == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		player.removeEffect(trap);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.9F, 1.1F);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.STRING), player.getX(), player.getY(0.5), player.getZ(), 8, 0.3, 0.4,
			0.3, 0.05);
	}

	/** Keeps the struggle going for players in Rogues' spell net (the net itself is Rogues' effect, which still wears off as before). */
	private static void trapTick(MinecraftServer server) {
		if (netTrap() == null) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Tear t = TRAPPED.get(player);
			if (!trapped(player)) {
				if (t != null) {
					TRAPPED.remove(player);
					if (!netted(player)) {
						player.removeAttached(TORN);
					}
				}
				continue;
			}
			if (t == null) {
				TRAPPED.put(player, t = new Tear());
			}
			if (!netted(player)) {
				slip(player, t, player.level().getGameTime());
				showTorn(player, t);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		trapTick(server);
		if (HOLDS.isEmpty()) {
			return;
		}
		for (Map.Entry<LivingEntity, Hold> e : new ArrayList<>(HOLDS.entrySet())) {
			LivingEntity who = e.getKey();
			Hold h = e.getValue();
			if (who == null || !who.isAlive() || who.isRemoved() || !(who.level() instanceof ServerLevel level)) {
				if (who != null) {
					who.removeAttached(NETTED_AT);
					who.removeAttached(HEAVED_AT);
					who.removeAttached(TORN);
				}
				HOLDS.remove(who);
				continue;
			}
			long now = level.getGameTime();
			if (now >= h.until) {
				free(who, false);
				continue;
			}
			if (now % 10 == 0) {
				who.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25, CRAWL, true, false, false));
			}
			slip(who, h.tear, now);
			if (!(who instanceof Player) && now >= h.nextThrash) {
				// an NPC or a beast thrashes in its net, only for the look: its way out is still the save below
				h.nextThrash = now + THRASH_EVERY + who.getRandom().nextInt(THRASH_SPREAD);
				who.setAttached(HEAVED_AT, now);
				if (who.getRandom().nextBoolean()) {
					level.playSound(null, who.getX(), who.getY(), who.getZ(), h.rope ? SoundEvents.LEAD_TIED : SoundEvents.COBWEB_PLACE,
						SoundSource.NEUTRAL, 0.3F, 0.6F + who.getRandom().nextFloat() * 0.3F);
				}
			}
			if (now >= h.nextSave) {
				h.nextSave = now + SAVE_EVERY;
				// a mob with a blade in hand saws at the net too
				boolean sawing = who instanceof Mob && blade(who.getMainHandItem()) && who.getRandom().nextBoolean();
				if (sawing || Saves.resist(who, Saves.Kind.GRAB)) {
					free(who, sawing);
				}
			}
		}
	}

	/** Whether a guard or slaver has its net to throw today; if so, it is spent. */
	public static boolean spare(Mob thrower) {
		long day = thrower.level().getGameTime() / DAY;
		Long last = thrower.getAttached(THROWN_DAY);
		if (last != null && last == day) {
			return false;
		}
		thrower.setAttached(THROWN_DAY, day);
		return true;
	}

	/** {@code thrower} (a guard or slaver) throws a net at {@code target} if it has one today and the target is in range and in sight. */
	public static boolean guardThrow(ServerLevel level, Mob thrower, LivingEntity target) {
		double d = thrower.distanceTo(target);
		if (d < THROW_NEAR || d > THROW_FAR || !thrower.hasLineOfSight(target) || netted(target) || !spare(thrower)) {
			return false;
		}
		Vec3 from = thrower.getEyePosition();
		Vec3 to = target.getBoundingBox().getCenter();
		ThrownNet.throwAt(level, thrower, target, from, to);
		thrower.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return true;
	}

	/** A net in hand: use it to throw it. */
	static final class NetItem extends Item {
		NetItem(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(net.minecraft.world.level.Level level, Player player, InteractionHand hand) {
			if (level instanceof ServerLevel server) {
				Vec3 look = player.getLookAngle();
				ThrownNet.throwFrom(server, player, look.scale(ThrownNet.THROW_SPEED).add(0.0, ThrownNet.THROW_LOFT, 0.0)
					.add(player.getDeltaMovement().multiply(1.0, 0.0, 1.0)));
			}
			ItemStack held = player.getItemInHand(hand);
			player.getCooldowns().addCooldown(held, THROW_COOLDOWN);
			held.consume(1, player);
			return InteractionResult.SUCCESS;
		}
	}
}
