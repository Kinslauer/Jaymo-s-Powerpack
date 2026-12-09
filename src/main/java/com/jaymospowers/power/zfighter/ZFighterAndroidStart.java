package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.WildRoom;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.phys.Vec3;

/**
 * (0.18.83) Life story road "Fresh off the bench" (Kingdoms calls {@link #start} through {@code PowersCompat.androidStart}).
 * You wake on the Mad Tinkerer's bench already rebuilt: the state his operation leaves ({@link ZFighterAndroid#DONE}: endless
 * ki, a food bar that never drops, mending with metal instead of bandages, the Overdrive form) is put on you directly, with no
 * operation and no test. You wake in the bench room of his tower (Kingdoms' {@code TinkererTower}, put up now if it isn't), his
 * copy at the bench beside you; without the tower (no Kingdoms or no Moog's Voyager Structures) a small workshop is raised on
 * open ground in the wild ({@link WildRoom}) and he is stood at his bench in it. A note is in your pocket: short, odd,
 * and it says nothing outright. Wake without a power and you are given the Z Fighter's (an android's ki is that power's);
 * with another power the android body is set but its ki and hunger perks wait for the Z Fighter's.
 */
public final class ZFighterAndroidStart {
	// ---- tuning ----
	/** The workshop: its size, how far from the player it is raised (blocks), the doorway's place and width. */
	static final int W = 9, D = 7, H = 4, DOOR_X = 4, DOOR_W = 2;
	static final int SITE_MIN = 60, SITE_MAX = 160;
	/** How long the Tinkerer stays at his bench (ticks). */
	static final long TINKERER_STAYS = 72000L;
	/** The blur you wake with (ticks). */
	static final int WAKE_BLUR = 60;

	private ZFighterAndroidStart() {
	}

	/**
	 * Jaymo's Kingdoms (by reflection): raises the workshop, puts {@code player} on its bench as a new android with the note in
	 * their pocket. False if no ground could be found (Kingdoms falls back to the wild).
	 */
	public static boolean start(ServerPlayer player) {
		return start(player, (level, at) -> true);
	}

	/**
	 * The same, (Tiv: every player's start their own) on ground {@code free} says is nobody else's start; with none in reach,
	 * up to twice as far out.
	 */
	public static boolean start(ServerPlayer player, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = player.level().dimension() == Level.OVERWORLD ? player.level() : server.overworld();
		RandomSource random = player.getRandom();
		try {
			// (Andy, 2026-12-03: "Fresh off the bench" wakes you in his tower, Kingdoms' TinkererTower, put up now if it isn't)
			if (com.jaymospowers.compat.KingdomsCompat.call("TinkererTower", "wake", new Class<?>[] {MinecraftServer.class}, null, server) instanceof BlockPos wake) {
				BlockPos post = TinkererVisits.towerPost(server);
				if (post != null && level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(post).inflate(24.0),
					e -> e.isAlive() && e.entityTags().contains(ZFighterAndroid.TAG)).isEmpty()) {
					Entity npc = ZFighterAndroid.tinkerer(level, Vec3.atBottomCenterOf(post), 90.0F);
					if (npc != null) {
						npc.addTag(TinkererVisits.TOWER_TAG);
						npc.addTag(ZFighterAndroid.UNTIL_TAG + (level.getGameTime() + TinkererVisits.TOWER_SHIFT));
					}
				}
				wake(player, level, Vec3.atBottomCenterOf(wake));
				return true;
			}
			BlockPos near = player.level() == level ? player.blockPosition() : level.getRespawnData().pos();
			BlockPos origin = WildRoom.find(level, near, SITE_MIN, SITE_MAX, W, D, H, random, free);
			if (origin == null) {
				origin = WildRoom.find(level, near, SITE_MAX, SITE_MAX * 2, W, D, H, random, free);
			}
			if (origin == null) {
				return false;
			}
			build(level, origin, random);
			tinkerer(level, origin, random);
			wake(player, level, new Vec3(origin.getX() + 4.5, origin.getY() + 0.5, origin.getZ() + 3.5));
			return true;
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't build the Tinkerer's workshop for {}", player.getGameProfile().name(), e);
			return false;
		}
	}

	/** {@code player} wakes at {@code at}: rebuilt, the note in their pocket, a moment's blur. */
	private static void wake(ServerPlayer player, ServerLevel level, Vec3 at) {
		player.teleportTo(level, at.x, at.y, at.z, Set.of(), 180.0F, 0.0F, true);
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
		rebuild(player);
		// (D6) his note ends on a lead: a name, and a farm; and the opening: his face leaning in over you, (wave 6, q2) once
		// they've pressed Begin Journey, so it isn't spent behind the loading screen
		player.getInventory().placeItemBackInInventory(note(ZFighterOldFace.lead(player)), Prediction.SERVER_ONLY);
		ZFighterOpenings.afterBegin(player, () -> ZFighterOldFace.opening(player));
		// (D5) and he looks in on you ten days on, as on anyone he's rebuilt
		ZFighterMemory.note(player, ZFighterRebuildBeats.REBUILT_AT, Long.toString(level.getGameTime()));
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, WAKE_BLUR, 0, true, false, false));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 1.4F);
		level.sendParticles(MagicFx.CRACKLE, player.getX(), player.getY() + 1.0, player.getZ(), 30, 0.4, 0.7, 0.4, 0.2);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.android_start.wake").withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
	}

	/** Puts the rebuilt state on {@code player} directly: the Z Fighter's power if they have none, then the android body. */
	private static void rebuild(ServerPlayer player) {
		if (Powers.of(player) == null) {
			Powers.set(player, ZFighterPower.INSTANCE);
		}
		ZFighterAndroid.setStage(player, ZFighterAndroid.DONE);
		ZFighterBranchForms.grant(player, ZFighterBranchForms.OVERDRIVE);
		ZFighterPower.Live live = ZFighterPower.live(player);
		live.ki = ZFighterPower.maxKi(player);
		player.getFoodData().setFoodLevel(20);
		player.setHealth(player.getMaxHealth());
		ZFighterPower.refresh(player, live);
	}

	private static void build(ServerLevel level, BlockPos o, RandomSource random) {
		WildRoom.Style style = new WildRoom.Style(Blocks.POLISHED_ANDESITE.defaultBlockState(), Blocks.CUT_COPPER.waxed().unaffected().defaultBlockState(),
			Blocks.SMOOTH_STONE.defaultBlockState(), Blocks.CUT_COPPER.waxed().unaffected().defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState());
		WildRoom.shell(level, o, W, D, H, style, DOOR_X, DOOR_W, random);
		// a lamp-lit skylight and barred windows
		for (int z : new int[] {2, 4}) {
			WildRoom.set(level, o, 0, 1, z, Blocks.IRON_BARS.defaultBlockState());
			WildRoom.set(level, o, W - 1, 1, z, Blocks.IRON_BARS.defaultBlockState());
		}
		WildRoom.set(level, o, 4, H, 3, Blocks.REDSTONE_LAMP.defaultBlockState().setValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT, true));
		WildRoom.set(level, o, 4, H, 2, Blocks.REDSTONE_BLOCK.defaultBlockState());
		// the bench you woke on (two smooth slabs with a lamp at its head) and the tools round it
		WildRoom.set(level, o, 4, 0, 3, Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
		WildRoom.set(level, o, 4, 0, 4, Blocks.SMOOTH_STONE_SLAB.defaultBlockState());
		WildRoom.set(level, o, 4, 0, 2, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
		WildRoom.set(level, o, 1, 0, 1, Blocks.SMITHING_TABLE.defaultBlockState());
		WildRoom.set(level, o, 2, 0, 1, Blocks.GRINDSTONE.defaultBlockState());
		WildRoom.set(level, o, 3, 0, 1, Blocks.ANVIL.defaultBlockState());
		WildRoom.set(level, o, 7, 0, 1, Blocks.BLAST_FURNACE.defaultBlockState());
		WildRoom.set(level, o, 6, 0, 1, Blocks.CAULDRON.defaultBlockState());
		WildRoom.set(level, o, 1, 0, 5, Blocks.COPPER_BLOCK.waxed().unaffected().defaultBlockState());
		WildRoom.set(level, o, 1, 1, 5, Blocks.LIGHTNING_ROD.waxed().unaffected().defaultBlockState());
		WildRoom.set(level, o, 7, 0, 5, Blocks.IRON_BLOCK.defaultBlockState());
		WildRoom.set(level, o, 7, 1, 5, Blocks.LIGHTNING_ROD.waxed().unaffected().defaultBlockState());
		WildRoom.set(level, o, 7, 0, 3, Blocks.BARREL.defaultBlockState());
		level.playSound(null, o.getX() + 4, o.getY(), o.getZ() + 3, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.6F, 0.8F);
	}

	/** The Mad Tinkerer, held at his bench: an MCA villager with Kingdoms and MCA, else the old frozen trader. */
	private static void tinkerer(ServerLevel level, BlockPos o, RandomSource random) {
		Entity npc = ZFighterAndroid.tinkerer(level, Vec3.atBottomCenterOf(o.offset(6, 0, 3)), 90.0F);
		if (npc == null) {
			return;
		}
		npc.addTag(ZFighterAndroid.UNTIL_TAG + (level.getGameTime() + TINKERER_STAYS));
	}

	/** The note in your pocket: short, odd lines (lang {@code book.jaymospowers.android_note.pageN}), and {@code lead} last. */
	private static ItemStack note(Component lead) {
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		List<Filterable<Component>> pages = List.of(
			Filterable.passThrough(Component.translatable("book.jaymospowers.android_note.page1")),
			Filterable.passThrough(Component.translatable("book.jaymospowers.android_note.page2")),
			Filterable.passThrough(Component.translatable("book.jaymospowers.android_note.page3")),
			Filterable.passThrough(lead));
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Note"), "T.", 3, pages, true));
		return book;
	}
}
