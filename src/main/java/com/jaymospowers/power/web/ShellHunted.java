package com.jaymospowers.power.web;

import com.jaymospowers.core.wounds.Tripped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The symbiote's side of the people who hunt it once the sky has broken (Andy's pick, 2026-12-30: "Once it's over, heavy plate and
 * sonic fists come looking for anyone who wears one. Follow them home and you'll find who they've locked up."). The hunters themselves,
 * their bands and their hideout are Jaymo's Kingdoms' {@code ShellHunters}, which calls these by reflection.
 */
public final class ShellHunted {
	// ---- tuning ----
	/** A ringing blow is a loud noise this far round whoever it lands on (blocks). */
	private static final double RING = 4.0;
	/** It hangs half off whoever's hit, its powers gone, for this long; then no blow can do that to it again for this long (ticks). */
	private static final int SLACK = 60, HOLDS_ON = 100;
	/** What being rung off into their glass costs the symbiote: bond, and how hard it takes it. */
	private static final int RUNG_BOND = 15, RUNG_TRUST = 30, RUNG_HUNGER = 20;

	private ShellHunted() {
	}

	/** Whether the hunters are after {@code e}: a player wearing a symbiote, or anybody one has taken. */
	public static boolean hunted(Entity e) {
		if (!e.isAlive()) {
			return false;
		}
		if (e instanceof Player player) {
			return !player.isSpectator() && !player.isCreative() && WebSymbiote.isBonded(player);
		}
		return WebInhabit.isHost(e);
	}

	/** A bell-metal blow lands on {@code on}: it rings, and the symbiote in them flinches from it as from any loud noise. */
	public static void rings(ServerLevel level, LivingEntity on) {
		Vec3 at = on.position().add(0.0, on.getBbHeight() * 0.6, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 1.4F, 1.6F + level.getRandom().nextFloat() * 0.2F);
		level.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		WebSymbiote.noise(level, at, RING);
		if (on instanceof ServerPlayer player && player.isAlive()) {
			WebSymbioteJar.ring(player, SLACK, HOLDS_ON);
		}
	}

	/** The slam: everyone within {@code reach} of {@code at} is knocked flat (or stumbles), but for the hunters and whoever they hold (tagged {@code hunterTag} or longer). */
	public static void slams(ServerLevel level, Vec3 at, double reach, String hunterTag) {
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.HOSTILE, 1.6F, 0.8F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 1.2F, 1.4F);
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.2, at.z, 2, 0.6, 0.0, 0.6, 0.0);
		com.jaymospowers.core.fx.MagicFx.ring(level, at.add(0.0, 0.1, 0.0), (float) reach, 0xC9B07A);
		com.jaymospowers.core.Shakes.around(level, at, reach * 3.0, 0.9F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(reach, 2.0, reach),
			e -> e.isAlive() && e.entityTags().stream().noneMatch(tag -> tag.startsWith(hunterTag)) && e.position().distanceTo(at) <= reach)) {
			Tripped.knockDown(e, 40);
		}
		WebSymbiote.noise(level, at, reach);
	}

	/**
	 * {@code body} is down and a hunter stands over them: their symbiote is rung off into a sealed canister, which the hunter takes
	 * away. Empty if they wear none.
	 */
	public static ItemStack ringsOff(LivingEntity body) {
		if (body instanceof Mob host && host.level() instanceof ServerLevel level && WebInhabit.isHost(host)) {
			WebSymbioteStrain strain = WebSymbioteStrains.of(host);
			host.removeAttached(Taken.TAKEN);
			WebInhabit.loosen(level, host);
			level.playSound(null, host.getX(), host.getY(), host.getZ(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 1.5F, 1.2F);
			return WebSymbioteCanister.sealed(strain.id(), 20, WebSymbiote.SATIETY_MAX / 2, "");
		}
		if (!(body instanceof ServerPlayer player) || !WebSymbiote.isBonded(player)) {
			return ItemStack.EMPTY;
		}
		WebSymbioteState state = WebSymbiote.state(player);
		WebSymbioteMind.addTrust(player, -RUNG_TRUST);
		ItemStack sealed = WebSymbioteCanister.sealed(state.strain(), Math.max(0, state.bond() - RUNG_BOND), state.satiety(), player.getUUID().toString());
		WebSymbiote.whisper(player, "canister.rip." + (1 + player.getRandom().nextInt(3)));
		WebSymbiote.withdraw(player).discard();
		WebSymbioteHunger.sealedAway(player, RUNG_HUNGER);
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 1.5F, 1.2F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.HOSTILE, 1.0F, 0.7F);
		level.sendParticles(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.4, 0.6, 0.4, 0.08);
		return sealed;
	}

	/** Let out of their cell, {@code captive} turns out to have gone bad: the black comes up over them and they fight, till they're beaten or a bell is rung by them. */
	public static void turnsBad(ServerLevel level, LivingEntity captive) {
		if (captive instanceof Mob mob) {
			Taken.take(level, mob, Taken.LOCKED_UP);
		}
	}

	/** What {@code canister} holds, in a line the hunters can remember it by ({@link #stock}); empty if it holds none. */
	public static String note(ItemStack canister) {
		WebSymbioteJar.Jarred held = canister.get(WebSymbioteJar.JARRED);
		return held == null ? "" : held.strain() + "," + held.bond() + "," + held.satiety() + "," + held.keeper();
	}

	/** One they rang off somebody in their cells, as a {@link #note}. */
	public static String sample(net.minecraft.util.RandomSource random) {
		return random.nextInt(WebSymbioteStrain.values().length) + "," + 20 + "," + WebSymbiote.SATIETY_MAX / 2 + ",";
	}

	/** The symbiote lab's glass tank, or its incubator, facing {@code facing}. */
	public static BlockState tank(boolean incubator, Direction facing) {
		BlockState state = (incubator ? WebSymbioteLab.INCUBATOR : WebSymbioteLab.CONTAINMENT_TANK).defaultBlockState();
		return state.hasProperty(HorizontalDirectionalBlock.FACING) ? state.setValue(HorizontalDirectionalBlock.FACING, facing) : state;
	}

	/** Puts what a {@link #note} tells of into the tank at {@code pos}; false if there's no empty tank there. */
	public static boolean stock(ServerLevel level, BlockPos pos, String note) {
		if (!(level.getBlockEntity(pos) instanceof WebSymbioteLab.LabBlockEntity tank) || tank.hasStored()) {
			return false;
		}
		String[] parts = note.split(",", 4);
		tank.store(new WebSymbioteJar.Jarred(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), parts[3]), true);
		return true;
	}
}
