package com.jaymospowers.power.chrono.future;

/**
 * The Kaiju Busters' three forms (Andy, 2026-12-05: of the Rim mod's big rigs, only the three with Thundercloud, Sting Blades
 * and Drill Fists). Each is its own entity type on {@link KaijuBuster}, in a Rim rig's shape (CC0, ported, renamed and
 * repainted by {@code tools/rim_port.py --busters}), and each has one signature move ({@link KaijuBuster#signature}).
 */
public enum BusterKind {
	/** Three arms and a storm: Thundercloud calls lightning down all round its foe. Steel blue. */
	TEMPEST("tempest_buster", 900.0, 34.0, 0.2, 160),
	/** The quickest: Sting Blades, a lunge that runs its foe through twice. Copper. */
	STINGER("stinger_buster", 760.0, 38.0, 0.27, 100),
	/** The heaviest: Drill Fists, a harpoon that drags its foe in and drills that grind it down. Sea teal. */
	DRILL("drill_buster", 1100.0, 30.0, 0.18, 140);

	public final String id;
	public final double health, damage, speed;
	/** Ticks between its signature moves. */
	public final int cooldown;

	BusterKind(String id, double health, double damage, double speed, int cooldown) {
		this.id = id;
		this.health = health;
		this.damage = damage;
		this.speed = speed;
		this.cooldown = cooldown;
	}
}
