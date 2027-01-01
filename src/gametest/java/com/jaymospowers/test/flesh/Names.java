package com.jaymospowers.test.flesh;

import java.util.Locale;

/** Test-only: names as the census (tools/flesh/census.py: part, snake) writes them, to find what an id means. */
final class Names {
	private Names() {
	}

	static String part(final String text) {
		final String kept = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.\\-]+", "-").replaceAll("_{2,}", "_").replaceAll("^[-_]+|[-_]+$", "");
		return kept.isEmpty() ? "x" : kept;
	}

	static String snake(final String name) {
		return name.replaceAll("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", "_").toLowerCase(Locale.ROOT);
	}

	static boolean same(final String real, final String census) {
		return part(real).equals(census);
	}
}
