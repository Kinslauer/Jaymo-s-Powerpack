package com.jaymoskitchen.pw.client.power.zfighter;



/** Stand-in for Powers' ZFighterClientConfig in Kitchen's port: Vanilla+ has none of it. */
public final class ZFighterClientConfig {
	private ZFighterClientConfig() {}

	public static String get(String key, String fallback) { return fallback; }
	public static void set(String key, String value) {}
}
