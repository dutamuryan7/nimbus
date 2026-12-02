package com.nimbusmod.client;

/** Preview: fake time, rain and cloud speed, client only. The real world is left alone. */
public final class NimbusPreview {
	public static boolean active;
	/** Fake time of day, 0..23999 (0 = 06:00). */
	public static int timeOfDay;
	/** Rain the Rain button aims for; {@link #rainLevel()} eases towards it. */
	public static boolean rain;
	private static float rainLevel;
	private static long rainNanos;
	/** Cloud speed multiplier during Preview (1, 4, 16). */
	public static int speed = 1;
	/** Extra cloud travel from Preview speed. Never reset, so the clouds don't jump back. */
	private static double extraTicks;
	private static long lastNanos;

	private NimbusPreview() {
	}

	/** Cloud time in ticks, called once per frame. */
	public static double cloudTicks(long gameTime, float partialTicks) {
		long now = System.nanoTime();
		if (active && speed > 1 && lastNanos != 0) {
			extraTicks += Math.min(0.25, (now - lastNanos) / 1e9) * 20.0 * (speed - 1);
		}
		lastNanos = now;
		return gameTime + partialTicks + extraTicks;
	}

	/** Start from the world's real rain so nothing jumps. */
	public static void startRain(float real) {
		rainLevel = real;
		rainNanos = System.nanoTime();
	}

	/** Fake rain, 0.01 per tick like vanilla (empty to full in 5 s). */
	public static float rainLevel() {
		long now = System.nanoTime();
		float step = (float) Math.min(0.25, (now - rainNanos) / 1e9) * 20f * 0.01f;
		rainNanos = now;
		float target = rain ? 1f : 0f;
		rainLevel += Math.max(-step, Math.min(step, target - rainLevel));
		return rainLevel;
	}

	/** Total world ticks with the time of day swapped for the Preview time. */
	public static long fakeTicks(long real) {
		return real - Math.floorMod(real, 24000L) + timeOfDay;
	}
}
